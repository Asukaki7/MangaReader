#import "MRNovelViewController.h"

@interface MRNovelPageCell : UICollectionViewCell
@property (nonatomic, strong) UITextView *text;
@end

@implementation MRNovelPageCell

- (instancetype)initWithFrame:(CGRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        _text = [UITextView textViewUsingTextLayoutManager:NO];
        _text.frame = self.contentView.bounds;
        _text.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
        _text.backgroundColor = UIColor.clearColor;
        _text.editable = NO;
        _text.scrollEnabled = NO;
        _text.textContainer.lineFragmentPadding = 0;
        _text.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;
        [self.contentView addSubview:_text];
    }
    return self;
}

@end

// 分页和绘制使用相同的 TextKit 参数，进度用 UTF-16 字符偏移锚定。
static NSArray<NSValue *> *MRNovelPageRanges(NSAttributedString *text, CGSize size) {
    NSTextStorage *storage = [[NSTextStorage alloc] initWithAttributedString:text];
    NSLayoutManager *layout = [[NSLayoutManager alloc] init];
    [storage addLayoutManager:layout];
    NSMutableArray<NSValue *> *ranges = [NSMutableArray array];
    NSUInteger position = 0;
    while (position < storage.length) {
        @autoreleasepool {
            NSTextContainer *container = [[NSTextContainer alloc] initWithSize:size];
            container.lineFragmentPadding = 0;
            [layout addTextContainer:container];
            NSRange glyphs = [layout glyphRangeForTextContainer:container];
            NSRange characters = [layout characterRangeForGlyphRange:glyphs actualGlyphRange:NULL];
            NSUInteger end = MIN(storage.length, NSMaxRange(characters));
            if (end <= position) {
                NSRange composed = [storage.string rangeOfComposedCharacterSequenceAtIndex:position];
                end = NSMaxRange(composed);
            }
            [ranges addObject:[NSValue valueWithRange:NSMakeRange(position, end - position)]];
            position = end;
        }
    }
    return ranges;
}

@interface MRNovelViewController () <UICollectionViewDataSource, UICollectionViewDelegateFlowLayout>
@property (nonatomic, copy) NSString *bookID;
@property (nonatomic, copy) dispatch_block_t closeAction;
@property (nonatomic, strong) ComposeAppNativeNovelSession *session;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, strong) ComposeAppNovelReaderUiState *state;
@property (nonatomic, strong) UICollectionView *pagesView;
@property (nonatomic, copy) NSAttributedString *formattedText;
@property (nonatomic, copy) NSArray<NSValue *> *pages;
@property (nonatomic, copy) NSString *chapterID;
@property (nonatomic, copy) NSString *layoutKey;
@property (nonatomic, assign) NSUInteger generation;
@property (nonatomic, assign) BOOL layingOut;
@property (nonatomic, assign) BOOL closing;
@end

@implementation MRNovelViewController

- (instancetype)initWithBookID:(NSString *)bookID close:(dispatch_block_t)close {
    self = [super initWithNibName:nil bundle:nil];
    if (self) {
        _bookID = [bookID copy];
        _closeAction = [close copy];
        _pages = @[];
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    __weak typeof(self) weakSelf = self;
    [self installChromeWithClose:^{ [weakSelf closeReader]; } bookmark:^{ [weakSelf.session bookmark]; }];
    [self applyChromeDark:(self.traitCollection.userInterfaceStyle == UIUserInterfaceStyleDark) barTint:UIColor.systemBackgroundColor];

    UICollectionViewFlowLayout *layout = [[UICollectionViewFlowLayout alloc] init];
    layout.scrollDirection = UICollectionViewScrollDirectionHorizontal;
    layout.minimumLineSpacing = 0;
    layout.minimumInteritemSpacing = 0;
    self.pagesView = [[UICollectionView alloc] initWithFrame:CGRectZero collectionViewLayout:layout];
    self.pagesView.translatesAutoresizingMaskIntoConstraints = NO;
    self.pagesView.pagingEnabled = YES;
    self.pagesView.showsHorizontalScrollIndicator = NO;
    self.pagesView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;
    self.pagesView.dataSource = self;
    self.pagesView.delegate = self;
    [self.pagesView registerClass:MRNovelPageCell.class forCellWithReuseIdentifier:@"NovelPage"];
    [self.view addSubview:self.pagesView];
    [NSLayoutConstraint activateConstraints:@[
        [self.pagesView.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
        [self.pagesView.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
        [self.pagesView.topAnchor constraintEqualToAnchor:self.view.topAnchor],
        [self.pagesView.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
    ]];
    UITapGestureRecognizer *tap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(toggleChrome)];
    tap.cancelsTouchesInView = NO;
    [self.pagesView addGestureRecognizer:tap];
    [self registerForTraitChanges:@[UITraitPreferredContentSizeCategory.class] withHandler:^(MRNovelViewController *controller, UITraitCollection *previous) {
        [controller reflowIfNeeded];
    }];
    self.session = [[ComposeAppNativeNovelSession alloc] initWithBookId:self.bookID];
    self.observation = [self.session observeCallback:^(ComposeAppNovelReaderUiState *state) {
        [weakSelf applyState:state];
    }];
}

- (void)dealloc {
    [self.observation cancel];
    [self.session close];
}

- (void)viewDidLayoutSubviews {
    [super viewDidLayoutSubviews];
    [self reflowIfNeeded];
}

- (void)applyState:(ComposeAppNovelReaderUiState *)state {
    self.state = state;
    self.title = state.currentChapterTitle.length > 0 ? state.currentChapterTitle : state.bookTitle;
    [self applyDeviceControls:state.deviceControls];
    [self reflowIfNeeded];
    [self configureControls];
    __weak typeof(self) weakSelf = self;
    [self showLoading:state.isLoading || self.layingOut error:state.errorMessage retry:^{ [weakSelf.session retry]; }];
}

- (UIEdgeInsets)pageInsets {
    UIEdgeInsets screen = self.view.window.safeAreaInsets;
    CGFloat margin = MAX(22.0, (CGRectGetWidth(self.pagesView.bounds) - 690.0) / 2.0);
    return UIEdgeInsetsMake(screen.top + 56.0, screen.left + margin, screen.bottom + 58.0, screen.right + margin);
}

- (void)reflowIfNeeded {
    ComposeAppNovelReaderUiState *state = self.state;
    if (state == nil || state.isLoading || state.errorMessage != nil || state.text.length == 0 || self.view.window == nil) {
        if (state != nil && (state.isLoading || state.errorMessage != nil) && (self.pages.count > 0 || self.layingOut)) {
            self.generation += 1;
            self.layingOut = NO;
            self.layoutKey = nil;
            self.pages = @[];
            self.formattedText = nil;
            [self.pagesView reloadData];
        }
        return;
    }
    UIEdgeInsets margins = self.pageInsets;
    CGSize bounds = self.pagesView.bounds.size;
    CGSize size = CGSizeMake(floor(bounds.width - margins.left - margins.right), floor(bounds.height - margins.top - margins.bottom));
    if (size.width < 60 || size.height < 40) {
        return;
    }
    UIFontDescriptor *descriptor = [[UIFontDescriptor preferredFontDescriptorWithTextStyle:UIFontTextStyleBody] fontDescriptorWithDesign:UIFontDescriptorSystemDesignSerif];
    UIFont *base = [UIFont fontWithDescriptor:descriptor size:state.preferences.fontSizeSp];
    UIFont *font = [[UIFontMetrics metricsForTextStyle:UIFontTextStyleBody] scaledFontForFont:base compatibleWithTraitCollection:self.traitCollection];
    NSString *key = [NSString stringWithFormat:@"%@:%g:%g:%g:%g:%@", state.currentChapterId ?: @"",
        size.width, size.height, font.pointSize, state.preferences.lineHeightMultiplier, state.preferences.theme.name];
    if ([key isEqualToString:self.layoutKey]) {
        return;
    }

    BOOL sameChapter = self.layoutKey != nil && ((self.chapterID == nil && state.currentChapterId == nil) ||
                        [self.chapterID isEqualToString:state.currentChapterId]);
    NSInteger anchor = state.hasKnownCharacterOffset ? state.currentCharacterOffset : NSNotFound;
    if (anchor == NSNotFound && sameChapter && state.currentPage < self.pages.count) {
        anchor = (NSInteger)self.pages[(NSUInteger)state.currentPage].rangeValue.location;
    }
    NSString *positionKey = [@"native-novel-location." stringByAppendingString:self.bookID];
    if (anchor == NSNotFound && !sameChapter && !state.shouldOpenAtChapterEnd) {
        NSDictionary *saved = [NSUserDefaults.standardUserDefaults dictionaryForKey:positionKey];
        if ([saved[@"chapter"] isEqualToString:state.currentChapterId ?: @""] &&
            [saved[@"page"] integerValue] == state.currentPage) {
            anchor = [saved[@"offset"] integerValue];
        }
    }

    self.layoutKey = key;
    self.chapterID = state.currentChapterId;
    self.layingOut = YES;
    self.pagesView.scrollEnabled = NO;
    NSUInteger revision = ++self.generation;
    NSInteger fallbackPage = state.currentPage;
    BOOL chapterEnd = state.shouldOpenAtChapterEnd;

    UIColor *background = UIColor.systemBackgroundColor;
    UIColor *foreground = UIColor.labelColor;
    if (state.preferences.theme == ComposeAppNovelReaderTheme.paper) {
        background = [UIColor colorWithRed:0.98 green:0.94 blue:0.86 alpha:1];
        foreground = [UIColor colorWithRed:0.18 green:0.15 blue:0.12 alpha:1];
    } else if (state.preferences.theme == ComposeAppNovelReaderTheme.green) {
        background = [UIColor colorWithRed:0.87 green:0.93 blue:0.85 alpha:1];
        foreground = [UIColor colorWithRed:0.13 green:0.23 blue:0.16 alpha:1];
    } else if (state.preferences.theme == ComposeAppNovelReaderTheme.night || state.preferences.theme == ComposeAppNovelReaderTheme.oled) {
        background = state.preferences.theme == ComposeAppNovelReaderTheme.oled ? UIColor.blackColor : [UIColor colorWithWhite:0.12 alpha:1];
        foreground = [UIColor colorWithWhite:0.86 alpha:1];
    }
    BOOL darkPage = state.preferences.theme == ComposeAppNovelReaderTheme.night || state.preferences.theme == ComposeAppNovelReaderTheme.oled;
    [self applyChromeDark:darkPage barTint:background];
    self.view.backgroundColor = background;
    self.pagesView.backgroundColor = background;
    NSMutableParagraphStyle *paragraph = [[NSMutableParagraphStyle alloc] init];
    paragraph.lineHeightMultiple = state.preferences.lineHeightMultiplier;
    paragraph.lineBreakMode = NSLineBreakByWordWrapping;
    NSAttributedString *text = [[NSAttributedString alloc] initWithString:state.text
        attributes:@{NSFontAttributeName:font, NSForegroundColorAttributeName:foreground, NSParagraphStyleAttributeName:paragraph}];

    __weak typeof(self) weakSelf = self;
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSArray<NSValue *> *ranges = MRNovelPageRanges(text, size);
        dispatch_async(dispatch_get_main_queue(), ^{
            [weakSelf publishPages:ranges text:text revision:revision offset:anchor fallbackPage:fallbackPage chapterEnd:chapterEnd];
        });
    });
}

- (void)publishPages:(NSArray<NSValue *> *)ranges text:(NSAttributedString *)text revision:(NSUInteger)revision
              offset:(NSInteger)offset fallbackPage:(NSInteger)fallbackPage chapterEnd:(BOOL)chapterEnd {
    if (revision != self.generation || self.closing) {
        return;
    }
    self.pages = ranges;
    self.formattedText = text;
    self.layingOut = NO;
    self.pagesView.scrollEnabled = YES;
    [self.pagesView.collectionViewLayout invalidateLayout];
    [self.pagesView reloadData];
    [self.pagesView layoutIfNeeded];
    if (ranges.count > 0) {
        NSUInteger target = chapterEnd ? ranges.count - 1 : MIN((NSUInteger)MAX(0, fallbackPage), ranges.count - 1);
        if (!chapterEnd && offset != NSNotFound) {
            target = ranges.count - 1;
            for (NSUInteger index = 0; index < ranges.count; index++) {
                if ((NSUInteger)offset < NSMaxRange(ranges[index].rangeValue)) {
                    target = index;
                    break;
                }
            }
        }
        [self.session setPageCountCount:(int32_t)ranges.count];
        [self showPage:(NSInteger)target];
    }
    [self configureControls];
    __weak typeof(self) weakSelf = self;
    [self showLoading:self.state.isLoading error:self.state.errorMessage retry:^{ [weakSelf.session retry]; }];
}

- (void)showPage:(NSInteger)page {
    if (page < 0 || (NSUInteger)page >= self.pages.count) {
        return;
    }
    [self.pagesView scrollToItemAtIndexPath:[NSIndexPath indexPathForItem:page inSection:0]
                         atScrollPosition:UICollectionViewScrollPositionCenteredHorizontally animated:NO];
    [self recordPage:page];
}

- (void)recordPage:(NSInteger)page {
    if (self.layingOut || page < 0 || (NSUInteger)page >= self.pages.count) {
        return;
    }
    NSUInteger offset = self.pages[(NSUInteger)page].rangeValue.location;
    [self.session setPageIndex:(int32_t)page characterOffset:(int32_t)offset];
}

- (void)configureControls {
    ComposeAppNovelReaderUiState *state = self.state;
    BOOL ready = !self.layingOut && self.pages.count > 0 && !state.isLoading;
    [self updateBookmark:state.isCurrentPageBookmarked enabled:ready];
    __weak typeof(self) weakSelf = self;
    BOOL hasChapters = state.chapterCount > 1;
    dispatch_block_t previousChapter = nil;
    dispatch_block_t nextChapter = nil;
    if (ready && state.currentChapterIndex > 0) {
        NSInteger target = state.currentChapterIndex - 1;
        previousChapter = ^{ [weakSelf.session setChapterIndex:(int32_t)target]; };
    }
    if (ready && state.currentChapterIndex + 1 < state.chapterCount) {
        NSInteger target = state.currentChapterIndex + 1;
        nextChapter = ^{ [weakSelf.session setChapterIndex:(int32_t)target]; };
    }
    [self updatePosition:state.currentPage
                   total:ready ? (NSInteger)self.pages.count : 0
                reversed:NO
             hasChapters:hasChapters
         previousChapter:previousChapter
             nextChapter:nextChapter];

    UIAction *toc = [UIAction actionWithTitle:@"章节目录" image:[UIImage systemImageNamed:@"list.bullet"] identifier:nil
                                    handler:^(__kindof UIAction *action) { [weakSelf openChapters]; }];
    if (state.chapterToc.count == 0) toc.attributes = UIMenuElementAttributesDisabled;
    NSArray *themes = @[ComposeAppNovelReaderTheme.paper, ComposeAppNovelReaderTheme.night, ComposeAppNovelReaderTheme.oled, ComposeAppNovelReaderTheme.green];
    NSArray *titles = @[@"米黄", @"夜间", @"OLED", @"护眼绿"];
    NSMutableArray *themeActions = [NSMutableArray array];
    [themes enumerateObjectsUsingBlock:^(ComposeAppNovelReaderTheme *theme, NSUInteger index, BOOL *stop) {
        UIAction *choice = [UIAction actionWithTitle:titles[index] image:nil identifier:nil
            handler:^(__kindof UIAction *action) { [weakSelf.session setThemeTheme:theme]; }];
        choice.state = theme == state.preferences.theme ? UIMenuElementStateOn : UIMenuElementStateOff;
        [themeActions addObject:choice];
    }];
    UIMenu *theme = [UIMenu menuWithTitle:@"主题" children:themeActions];
    UIAction *larger = [UIAction actionWithTitle:@"增大字号" image:nil identifier:nil handler:^(__kindof UIAction *a) { [weakSelf.session changeFontIncrease:YES]; }];
    UIAction *smaller = [UIAction actionWithTitle:@"减小字号" image:nil identifier:nil handler:^(__kindof UIAction *a) { [weakSelf.session changeFontIncrease:NO]; }];
    UIAction *moreSpace = [UIAction actionWithTitle:@"增大行距" image:nil identifier:nil handler:^(__kindof UIAction *a) { [weakSelf.session changeSpacingIncrease:YES]; }];
    UIAction *lessSpace = [UIAction actionWithTitle:@"减小行距" image:nil identifier:nil handler:^(__kindof UIAction *a) { [weakSelf.session changeSpacingIncrease:NO]; }];
    UIMenu *typography = [UIMenu menuWithTitle:@"排版" children:@[larger, smaller, moreSpace, lessSpace]];
    UIMenu *device = [self deviceMenuWithControls:state.deviceControls
        setAwake:^(BOOL awake) { [weakSelf.session setKeepAwakeEnabled:awake]; }
        setBrightness:^(float brightness) { [weakSelf.session setBrightnessValue:brightness]; }
        resetBrightness:^{ [weakSelf.session resetBrightness]; }];
    [self setControlsMenu:[UIMenu menuWithChildren:@[toc, theme, typography, device]]];
}

- (void)moveBy:(NSInteger)delta {
    NSInteger target = self.state.currentPage + delta;
    if (target >= 0 && (NSUInteger)target < self.pages.count) {
        [self jumpToPage:target];
    } else if (delta < 0) {
        [self.session previousChapter];
    } else {
        [self.session nextChapter];
    }
}

- (void)previewPage:(NSInteger)page {
    if (self.layingOut || page < 0 || (NSUInteger)page >= self.pages.count) return;
    [self.pagesView scrollToItemAtIndexPath:[NSIndexPath indexPathForItem:page inSection:0]
                         atScrollPosition:UICollectionViewScrollPositionCenteredHorizontally animated:NO];
}

- (void)jumpToPage:(NSInteger)page {
    if (self.layingOut || page < 0 || (NSUInteger)page >= self.pages.count) return;
    [self showPage:page];
}

- (void)openChapters {
    NSMutableArray<NSString *> *titles = [NSMutableArray array];
    for (ComposeAppNovelChapterTocItem *chapter in self.state.chapterToc) {
        [titles addObject:chapter.title];
    }
    if (titles.count == 0) return;
    __weak typeof(self) weakSelf = self;
    [self showChapterTitles:titles selected:(NSUInteger)self.state.currentChapterIndex open:^(NSUInteger index) {
        [weakSelf.session setChapterIndex:(int32_t)index];
    }];
}

- (NSInteger)collectionView:(UICollectionView *)collectionView numberOfItemsInSection:(NSInteger)section {
    return (NSInteger)self.pages.count;
}

- (UICollectionViewCell *)collectionView:(UICollectionView *)collectionView cellForItemAtIndexPath:(NSIndexPath *)path {
    MRNovelPageCell *cell = [collectionView dequeueReusableCellWithReuseIdentifier:@"NovelPage" forIndexPath:path];
    cell.text.textContainerInset = self.pageInsets;
    cell.text.attributedText = [self.formattedText attributedSubstringFromRange:self.pages[(NSUInteger)path.item].rangeValue];
    cell.text.accessibilityIdentifier = @"NovelPageText";
    return cell;
}

- (CGSize)collectionView:(UICollectionView *)collectionView layout:(UICollectionViewLayout *)layout sizeForItemAtIndexPath:(NSIndexPath *)path {
    return collectionView.bounds.size;
}

- (void)scrollViewWillEndDragging:(UIScrollView *)scrollView withVelocity:(CGPoint)velocity targetContentOffset:(inout CGPoint *)target {
    if (self.layingOut || self.pages.count == 0) return;
    BOOL atPrevious = self.state.currentPage == 0 && velocity.x < -0.7 && self.state.currentChapterIndex > 0;
    BOOL atNext = (NSUInteger)self.state.currentPage + 1 == self.pages.count && velocity.x > 0.7 &&
        self.state.currentChapterIndex + 1 < self.state.chapterCount;
    if (atPrevious || atNext) {
        *target = scrollView.contentOffset;
        [self moveBy:atNext ? 1 : -1];
    }
}

- (void)scrollViewDidEndDecelerating:(UIScrollView *)scrollView {
    [self recordVisiblePage];
}

- (void)scrollViewDidEndDragging:(UIScrollView *)scrollView willDecelerate:(BOOL)decelerate {
    if (!decelerate) [self recordVisiblePage];
}

- (void)recordVisiblePage {
    CGFloat width = CGRectGetWidth(self.pagesView.bounds);
    if (width > 0) {
        NSInteger page = (NSInteger)lround(self.pagesView.contentOffset.x / width);
        if (page != self.state.currentPage) {
            [self recordPage:page];
        }
    }
}

- (void)saveCharacterAnchor {
    NSInteger page = self.state.currentPage;
    if (page < 0 || (NSUInteger)page >= self.pages.count || self.layingOut) return;
    NSString *key = [@"native-novel-location." stringByAppendingString:self.bookID];
    [NSUserDefaults.standardUserDefaults setObject:@{
        @"chapter": self.state.currentChapterId ?: @"",
        @"page": @(page),
        @"offset": @(self.pages[(NSUInteger)page].rangeValue.location),
    } forKey:key];
}

- (void)appDidEnterBackground {
    [self saveCharacterAnchor];
    [self.session flush];
}

- (void)closeReader {
    if (self.closing) return;
    self.closing = YES;
    [self saveCharacterAnchor];
    [self.session finishCompletion:self.closeAction];
}

@end
