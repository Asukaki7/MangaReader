#import "MRMangaViewController.h"
@import ImageIO;
@import PDFKit;

@interface MRMangaTile : UIView <UIScrollViewDelegate>
@property (nonatomic, strong) UIScrollView *zoom;
@property (nonatomic, strong) UIImageView *image;
@property (nonatomic, strong) UIActivityIndicatorView *activity;
@property (nonatomic, strong) UIButton *retryButton;
@property (nonatomic, strong) UITapGestureRecognizer *doubleTap;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, copy) dispatch_block_t retry;
@property (nonatomic, assign) NSUInteger revision;
- (void)reset;
- (void)finishWithImage:(UIImage *)image;
@end

@implementation MRMangaTile

- (instancetype)init {
    self = [super initWithFrame:CGRectZero];
    if (self) {
        _zoom = [[UIScrollView alloc] initWithFrame:self.bounds];
        _zoom.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
        _zoom.maximumZoomScale = 3.0;
        _zoom.delegate = self;
        _zoom.bouncesZoom = NO;
        _zoom.showsHorizontalScrollIndicator = NO;
        _zoom.showsVerticalScrollIndicator = NO;
        _zoom.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;

        _image = [[UIImageView alloc] initWithFrame:_zoom.bounds];
        _image.contentMode = UIViewContentModeScaleAspectFit;
        [_zoom addSubview:_image];
        [self addSubview:_zoom];
        _doubleTap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(toggleZoom:)];
        _doubleTap.numberOfTapsRequired = 2;
        [_zoom addGestureRecognizer:_doubleTap];

        _activity = [[UIActivityIndicatorView alloc] initWithActivityIndicatorStyle:UIActivityIndicatorViewStyleMedium];
        _activity.color = UIColor.whiteColor;
        _activity.translatesAutoresizingMaskIntoConstraints = NO;
        [self addSubview:_activity];

        UIButtonConfiguration *configuration = [UIButtonConfiguration filledButtonConfiguration];
        configuration.title = @"重试本页";
        _retryButton = [UIButton buttonWithConfiguration:configuration primaryAction:nil];
        _retryButton.translatesAutoresizingMaskIntoConstraints = NO;
        [_retryButton addTarget:self action:@selector(retryTapped) forControlEvents:UIControlEventTouchUpInside];
        [self addSubview:_retryButton];
        [NSLayoutConstraint activateConstraints:@[
            [_activity.centerXAnchor constraintEqualToAnchor:self.centerXAnchor],
            [_activity.centerYAnchor constraintEqualToAnchor:self.centerYAnchor],
            [_retryButton.centerXAnchor constraintEqualToAnchor:self.centerXAnchor],
            [_retryButton.centerYAnchor constraintEqualToAnchor:self.centerYAnchor],
        ]];
        _retryButton.hidden = YES;
    }
    return self;
}

- (void)dealloc {
    [self.observation cancel];
}

- (void)layoutSubviews {
    [super layoutSubviews];
    if (self.zoom.zoomScale <= 1.0) {
        self.image.frame = self.zoom.bounds;
        self.zoom.contentSize = self.zoom.bounds.size;
    }
}

- (void)reset {
    [self.observation cancel];
    self.observation = nil;
    self.revision += 1;
    self.retry = nil;
    [self.zoom setZoomScale:1.0 animated:NO];
    self.image.image = nil;
    self.retryButton.hidden = YES;
    [self.activity stopAnimating];
}

- (void)finishWithImage:(UIImage *)image {
    [self.activity stopAnimating];
    self.image.image = image;
    self.retryButton.hidden = image != nil;
}

- (UIView *)viewForZoomingInScrollView:(UIScrollView *)scrollView {
    return self.image;
}

- (void)toggleZoom:(UITapGestureRecognizer *)tap {
    if (self.image.image == nil) return;
    if (self.zoom.zoomScale > 1.0) {
        [self.zoom setZoomScale:1.0 animated:YES];
        return;
    }
    CGPoint center = [tap locationInView:self.image];
    CGSize size = CGSizeMake(CGRectGetWidth(self.zoom.bounds) / 2.0, CGRectGetHeight(self.zoom.bounds) / 2.0);
    [self.zoom zoomToRect:CGRectMake(center.x - size.width / 2, center.y - size.height / 2, size.width, size.height) animated:YES];
}

- (void)retryTapped {
    if (self.retry != nil) {
        self.retry();
    }
}

@end

@interface MRMangaPageCell : UICollectionViewCell
@property (nonatomic, strong) UIStackView *stack;
@property (nonatomic, copy) NSArray<MRMangaTile *> *tiles;
@end

@implementation MRMangaPageCell

- (instancetype)initWithFrame:(CGRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        _tiles = @[[[MRMangaTile alloc] init], [[MRMangaTile alloc] init]];
        _stack = [[UIStackView alloc] initWithArrangedSubviews:_tiles];
        _stack.axis = UILayoutConstraintAxisHorizontal;
        _stack.distribution = UIStackViewDistributionFillEqually;
        _stack.frame = self.contentView.bounds;
        _stack.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
        [self.contentView addSubview:_stack];
    }
    return self;
}

- (void)prepareForReuse {
    [super prepareForReuse];
    for (MRMangaTile *tile in self.tiles) [tile reset];
}

@end

static UIImage *MRMangaImageFromURL(NSURL *url, CGFloat targetWidth) {
    if (url == nil) return nil;
    CGImageSourceRef source = CGImageSourceCreateWithURL((__bridge CFURLRef)url, NULL);
    if (source == NULL) return nil;

    NSDictionary *metadata = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0, NULL));
    CGFloat width = [metadata[(__bridge NSString *)kCGImagePropertyPixelWidth] doubleValue];
    CGFloat height = [metadata[(__bridge NSString *)kCGImagePropertyPixelHeight] doubleValue];
    // 长条页按目标宽度估算解码尺寸，避免按最长边缩成细条，也限制单页像素预算。
    CGFloat ratio = width > 0 && height > 0 ? MAX(1.0, height / width) : 1.6;
    CGFloat pixels = MIN(5400.0, MAX(1200.0, targetWidth * ratio));
    NSDictionary *options = @{
        (__bridge NSString *)kCGImageSourceCreateThumbnailFromImageAlways: @YES,
        (__bridge NSString *)kCGImageSourceCreateThumbnailWithTransform: @YES,
        (__bridge NSString *)kCGImageSourceShouldCacheImmediately: @YES,
        (__bridge NSString *)kCGImageSourceThumbnailMaxPixelSize: @(pixels),
    };
    CGImageRef result = CGImageSourceCreateThumbnailAtIndex(source, 0, (__bridge CFDictionaryRef)options);
    CFRelease(source);
    if (result == NULL) return nil;
    UIImage *image = [UIImage imageWithCGImage:result];
    CGImageRelease(result);
    return image;
}

@interface MRMangaViewController () <UICollectionViewDataSource, UICollectionViewDelegateFlowLayout>
@property (nonatomic, copy) NSString *bookID;
@property (nonatomic, copy) dispatch_block_t closeAction;
@property (nonatomic, strong) ComposeAppNativeMangaSession *session;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, strong) ComposeAppMangaReaderUiState *state;
@property (nonatomic, strong) UICollectionView *pages;
@property (nonatomic, strong) UICollectionViewFlowLayout *layout;
@property (nonatomic, strong) UITapGestureRecognizer *chromeTap;
@property (nonatomic, strong) NSMutableDictionary<NSNumber *, NSNumber *> *ratios;
@property (nonatomic, strong) NSCache<NSString *, UIImage *> *decodedPages;
@property (nonatomic, strong) dispatch_queue_t pdfQueue;
// PDFDocument 及其页面只在 pdfQueue 访问。
@property (nonatomic, strong) PDFDocument *pdf;
@property (nonatomic, assign) CGSize lastSize;
@property (nonatomic, assign) BOOL restoringPage;
@property (nonatomic, assign) BOOL closing;
@end

@implementation MRMangaViewController

- (instancetype)initWithBookID:(NSString *)bookID close:(dispatch_block_t)close {
    self = [super initWithNibName:nil bundle:nil];
    if (self) {
        _bookID = [bookID copy];
        _closeAction = [close copy];
        _ratios = [NSMutableDictionary dictionary];
        _decodedPages = [[NSCache alloc] init];
        _decodedPages.totalCostLimit = 42 * 1024 * 1024;
        _pdfQueue = dispatch_queue_create("com.mangareader.pdf", DISPATCH_QUEUE_SERIAL);
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor = UIColor.blackColor;
    __weak typeof(self) weakSelf = self;
    [self installChromeWithClose:^{ [weakSelf closeReader]; } bookmark:^{ [weakSelf.session bookmark]; }];
    [self applyChromeDark:YES barTint:nil];
    self.layout = [[UICollectionViewFlowLayout alloc] init];
    self.layout.scrollDirection = UICollectionViewScrollDirectionHorizontal;
    self.pages = [[UICollectionView alloc] initWithFrame:CGRectZero collectionViewLayout:self.layout];
    self.pages.translatesAutoresizingMaskIntoConstraints = NO;
    self.pages.showsHorizontalScrollIndicator = NO;
    self.pages.backgroundColor = UIColor.blackColor;
    self.pages.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;
    self.pages.dataSource = self;
    self.pages.delegate = self;
    self.pages.prefetchingEnabled = NO;
    [self.pages registerClass:MRMangaPageCell.class forCellWithReuseIdentifier:@"MangaPage"];
    [self.view addSubview:self.pages];
    [NSLayoutConstraint activateConstraints:@[
        [self.pages.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
        [self.pages.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
        [self.pages.topAnchor constraintEqualToAnchor:self.view.topAnchor],
        [self.pages.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
    ]];
    self.chromeTap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(toggleChrome)];
    self.chromeTap.cancelsTouchesInView = NO;
    [self.pages addGestureRecognizer:self.chromeTap];

    self.session = [[ComposeAppNativeMangaSession alloc] initWithBookId:self.bookID];
    self.observation = [self.session observeCallback:^(ComposeAppMangaReaderUiState *state) {
        [weakSelf applyState:state];
    }];
}

- (void)dealloc {
    [self.observation cancel];
    [self.session close];
}

- (BOOL)isVertical {
    return self.state.readingMode == ComposeAppMangaReadingMode.vertical;
}

- (BOOL)isDouble {
    return self.state.readingMode == ComposeAppMangaReadingMode.doublePage;
}

- (BOOL)reversesPaging {
    return !self.isVertical && self.state.isRtl;
}

- (NSInteger)pagesPerItem {
    return self.isDouble ? 2 : 1;
}

- (NSInteger)itemCount {
    NSInteger amount = self.state.totalPages;
    NSInteger step = self.pagesPerItem;
    return (amount + step - 1) / step;
}

- (NSInteger)logicalGroupForDisplayItem:(NSInteger)item {
    return self.reversesPaging ? self.itemCount - 1 - item : item;
}

- (void)viewDidLayoutSubviews {
    [super viewDidLayoutSubviews];
    CGSize size = self.pages.bounds.size;
    if (!CGSizeEqualToSize(size, self.lastSize)) {
        self.lastSize = size;
        [self.layout invalidateLayout];
        [self restorePage];
    }
}

- (void)applyState:(ComposeAppMangaReaderUiState *)state {
    ComposeAppMangaReaderUiState *old = self.state;
    BOOL chapterChanged = old != nil && !((old.currentChapterId == nil && state.currentChapterId == nil) ||
        [old.currentChapterId isEqualToString:state.currentChapterId]);
    BOOL sourceChanged = old == nil || chapterChanged ||
        ![old.remotePages isEqualToArray:state.remotePages] || ![old.imagePaths isEqualToArray:state.imagePaths] ||
        old.isPdf != state.isPdf;
    BOOL reload = sourceChanged || old.totalPages != state.totalPages ||
        old.readingMode != state.readingMode || old.isRtl != state.isRtl || old.isLoading != state.isLoading;
    self.state = state;
    self.title = state.currentChapterTitle.length > 0 ? state.currentChapterTitle : state.bookTitle;
    [self applyDeviceControls:state.deviceControls];
    if (sourceChanged) {
        [self.ratios removeAllObjects];
        [self.decodedPages removeAllObjects];
    }
    if (reload) {
        self.layout.scrollDirection = self.isVertical ? UICollectionViewScrollDirectionVertical : UICollectionViewScrollDirectionHorizontal;
        self.layout.minimumLineSpacing = 0;
        self.layout.minimumInteritemSpacing = 0;
        self.pages.pagingEnabled = !self.isVertical;
        [self.layout invalidateLayout];
        [self.pages reloadData];
        [self restorePage];
        if (!state.isLoading && state.errorMessage == nil && state.totalPages > 0 && (sourceChanged || old.isLoading)) {
            [self.session setPageIndex:state.currentPage];
        }
    }
    __weak typeof(self) weakSelf = self;
    [self showLoading:state.isLoading error:state.errorMessage retry:^{ [weakSelf.session retry]; }];
    [self configureControls];
}

- (void)restorePage {
    [self scrollToLogicalPage:self.state.currentPage];
}

- (void)scrollToLogicalPage:(NSInteger)page {
    CGSize size = self.pages.bounds.size;
    if (self.state.isLoading || self.itemCount == 0 || size.width <= 0 || size.height <= 0) return;
    self.restoringPage = YES;
    [self.pages layoutIfNeeded];
    NSInteger item = [self logicalGroupForDisplayItem:page / self.pagesPerItem];
    if (item >= 0 && item < self.itemCount) {
        UICollectionViewScrollPosition position = self.isVertical ? UICollectionViewScrollPositionTop : UICollectionViewScrollPositionCenteredHorizontally;
        [self.pages scrollToItemAtIndexPath:[NSIndexPath indexPathForItem:item inSection:0] atScrollPosition:position animated:NO];
    }
    self.restoringPage = NO;
}

- (void)configureControls {
    ComposeAppMangaReaderUiState *state = self.state;
    BOOL ready = !state.isLoading && state.totalPages > 0;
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
                   total:ready ? state.totalPages : 0
                reversed:self.reversesPaging
             hasChapters:hasChapters
         previousChapter:previousChapter
             nextChapter:nextChapter];

    UIAction *toc = [UIAction actionWithTitle:@"章节目录" image:[UIImage systemImageNamed:@"list.bullet"] identifier:nil
        handler:^(__kindof UIAction *action) { [weakSelf openChapters]; }];
    if (state.chapterToc.count == 0) toc.attributes = UIMenuElementAttributesDisabled;
    UIAction *direction = [UIAction actionWithTitle:@"从右向左翻页" image:nil identifier:nil
        handler:^(__kindof UIAction *action) { [weakSelf.session toggleDirection]; }];
    direction.state = state.isRtl ? UIMenuElementStateOn : UIMenuElementStateOff;
    if (self.isVertical) direction.attributes = UIMenuElementAttributesDisabled;

    NSArray *modes = @[ComposeAppMangaReadingMode.horizontal, ComposeAppMangaReadingMode.vertical, ComposeAppMangaReadingMode.doublePage];
    NSArray *titles = @[@"横向翻页", @"韩漫竖滚", @"双页平铺"];
    NSMutableArray<UIAction *> *choices = [NSMutableArray array];
    [modes enumerateObjectsUsingBlock:^(ComposeAppMangaReadingMode *mode, NSUInteger index, BOOL *stop) {
        UIAction *choice = [UIAction actionWithTitle:titles[index] image:nil identifier:nil
            handler:^(__kindof UIAction *action) { [weakSelf.session setModeMode:mode]; }];
        choice.state = mode == state.readingMode ? UIMenuElementStateOn : UIMenuElementStateOff;
        [choices addObject:choice];
    }];
    if (state.hasBookModeOverride) {
        [choices addObject:[UIAction actionWithTitle:@"使用默认模式" image:nil identifier:nil
            handler:^(__kindof UIAction *action) { [weakSelf.session resetMode]; }]];
    }
    UIMenu *modesMenu = [UIMenu menuWithTitle:@"阅读模式" children:choices];
    UIMenu *device = [self deviceMenuWithControls:state.deviceControls
        setAwake:^(BOOL awake) { [weakSelf.session setKeepAwakeEnabled:awake]; }
        setBrightness:^(float brightness) { [weakSelf.session setBrightnessValue:brightness]; }
        resetBrightness:^{ [weakSelf.session resetBrightness]; }];
    [self setControlsMenu:[UIMenu menuWithChildren:@[toc, modesMenu, direction, device]]];
}

- (void)moveBy:(NSInteger)delta {
    NSInteger group = self.state.currentPage / self.pagesPerItem + delta;
    if (group < 0) {
        [self.session previousChapter];
    } else if (group >= self.itemCount) {
        [self.session nextChapter];
    } else {
        [self jumpToPage:group * self.pagesPerItem];
    }
}

- (void)previewPage:(NSInteger)page {
    if (page < 0 || page >= self.state.totalPages || self.state.isLoading) return;
    [self scrollToLogicalPage:page];
}

- (void)jumpToPage:(NSInteger)page {
    if (page < 0 || page >= self.state.totalPages || self.state.isLoading) return;
    [self scrollToLogicalPage:page];
    [self.session setPageIndex:(int32_t)page];
}

- (void)openChapters {
    NSMutableArray<NSString *> *titles = [NSMutableArray array];
    for (ComposeAppMangaChapterTocItem *chapter in self.state.chapterToc) [titles addObject:chapter.title];
    if (titles.count == 0) return;
    __weak typeof(self) weakSelf = self;
    [self showChapterTitles:titles selected:(NSUInteger)self.state.currentChapterIndex open:^(NSUInteger index) {
        [weakSelf.session setChapterIndex:(int32_t)index];
    }];
}

- (NSInteger)collectionView:(UICollectionView *)collectionView numberOfItemsInSection:(NSInteger)section {
    return self.state.isLoading ? 0 : self.itemCount;
}

- (UICollectionViewCell *)collectionView:(UICollectionView *)collectionView cellForItemAtIndexPath:(NSIndexPath *)path {
    MRMangaPageCell *cell = [collectionView dequeueReusableCellWithReuseIdentifier:@"MangaPage" forIndexPath:path];
    NSInteger page = [self logicalGroupForDisplayItem:path.item] * self.pagesPerItem;
    BOOL second = self.isDouble && page + 1 < self.state.totalPages;
    for (NSUInteger slot = 0; slot < cell.tiles.count; slot++) {
        MRMangaTile *tile = cell.tiles[slot];
        tile.hidden = slot > 0 && !second;
        if (tile.hidden) continue;
        [self.chromeTap requireGestureRecognizerToFail:tile.doubleTap];
        NSInteger index = second && self.reversesPaging ? page + 1 - (NSInteger)slot : page + (NSInteger)slot;
        [self loadTile:tile page:index refresh:NO];
    }
    return cell;
}

- (CGSize)collectionView:(UICollectionView *)collectionView layout:(UICollectionViewLayout *)layout sizeForItemAtIndexPath:(NSIndexPath *)path {
    CGSize size = collectionView.bounds.size;
    if (self.isVertical) {
        NSNumber *aspect = self.ratios[@(path.item)];
        size.height = ceil(size.width * (aspect != nil ? aspect.doubleValue : 1.42));
    }
    return size;
}

- (void)loadTile:(MRMangaTile *)tile page:(NSInteger)index refresh:(BOOL)refresh {
    [tile reset];
    tile.image.isAccessibilityElement = YES;
    tile.image.accessibilityLabel = [NSString stringWithFormat:@"漫画第 %ld 页", (long)index + 1];
    __weak typeof(self) weakSelf = self;
    __weak MRMangaTile *weakTile = tile;
    tile.retry = ^{ [weakSelf loadTile:weakTile page:index refresh:YES]; };
    NSUInteger revision = tile.revision;
    NSString *key = [NSString stringWithFormat:@"%@:%ld", self.state.currentChapterId ?: @"", (long)index];
    UIImage *cache = refresh ? nil : [self.decodedPages objectForKey:key];
    if (cache != nil) {
        [tile finishWithImage:cache];
        return;
    }
    [tile.activity startAnimating];

    void (^show)(UIImage *) = ^(UIImage *image) {
        MRMangaTile *visible = weakTile;
        if (visible == nil || visible.revision != revision) return;
        [visible finishWithImage:image];
        if (image != nil) [weakSelf rememberImage:image key:key page:index];
    };
    CGFloat width = CGRectGetWidth(self.pages.bounds) / self.pagesPerItem;
    CGFloat pixels = MAX(800.0, width * self.view.window.windowScene.screen.scale);
    if (self.state.isPdf) {
        NSURL *pdfURL = self.session.pdfUrl;
        dispatch_async(self.pdfQueue, ^{
            __strong typeof(weakSelf) self = weakSelf;
            if (self == nil) return;
            if (self.pdf == nil) self.pdf = [[PDFDocument alloc] initWithURL:pdfURL];
            PDFPage *page = [self.pdf pageAtIndex:(NSUInteger)index];
            CGRect bounds = [page boundsForBox:kPDFDisplayBoxCropBox];
            CGSize size = CGSizeMake(pixels, bounds.size.width > 0 ? MIN(5400.0, pixels * bounds.size.height / bounds.size.width) : pixels);
            UIImage *image = [page thumbnailOfSize:size forBox:kPDFDisplayBoxCropBox];
            dispatch_async(dispatch_get_main_queue(), ^{ show(image); });
        });
        return;
    }

    tile.observation = [self.session pageUrlIndex:(int32_t)index refresh:refresh onResult:^(NSURL *url) {
        dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
            UIImage *image = MRMangaImageFromURL(url, pixels);
            dispatch_async(dispatch_get_main_queue(), ^{ show(image); });
        });
    }];
}

- (void)rememberImage:(UIImage *)image key:(NSString *)key page:(NSInteger)page {
    NSUInteger cost = (NSUInteger)(image.size.width * image.size.height * image.scale * image.scale * 4.0);
    [self.decodedPages setObject:image forKey:key cost:cost];
    if (image.size.width > 0 && self.ratios[@(page)] == nil) {
        self.ratios[@(page)] = @(MAX(0.6, MIN(8.0, image.size.height / image.size.width)));
        if (self.isVertical && !self.pages.isDragging && !self.pages.isDecelerating) {
            [self.layout invalidateLayout];
        }
    }
}

- (void)scrollViewWillEndDragging:(UIScrollView *)scrollView withVelocity:(CGPoint)velocity targetContentOffset:(inout CGPoint *)target {
    if (self.state.isLoading || self.itemCount == 0) return;
    CGFloat travel = self.isVertical ? velocity.y : velocity.x;
    if (self.reversesPaging) travel = -travel;
    NSInteger group = self.state.currentPage / self.pagesPerItem;
    BOOL atNext = group + 1 == self.itemCount && travel > 0.7 && self.state.currentChapterIndex + 1 < self.state.chapterCount;
    BOOL atPrevious = group == 0 && travel < -0.7 && self.state.currentChapterIndex > 0;
    if (atNext || atPrevious) {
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
    if (self.restoringPage || self.state.isLoading || self.itemCount == 0) return;
    CGPoint point = CGPointMake(CGRectGetMidX(self.pages.bounds), CGRectGetMidY(self.pages.bounds));
    NSIndexPath *path = [self.pages indexPathForItemAtPoint:point];
    if (path != nil) {
        NSInteger page = [self logicalGroupForDisplayItem:path.item] * self.pagesPerItem;
        if (page != self.state.currentPage) {
            [self.session setPageIndex:(int32_t)page];
        }
    }
}

- (void)appDidEnterBackground {
    [self.session flush];
}

- (void)closeReader {
    if (self.closing) return;
    self.closing = YES;
    [self.session finishCompletion:self.closeAction];
}

@end
