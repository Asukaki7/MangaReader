#import "MRDiscoveryViewController.h"
#import "MRBookCell.h"

@interface MRSourceDetailViewController : UIViewController
@property (nonatomic, strong) ComposeAppNativeSourceBook *book;
@property (nonatomic, copy) dispatch_block_t importBook;
@property (nonatomic, strong) UIButton *importButton;
@property (nonatomic, strong) UILabel *progressLabel;
- (void)showImporting:(BOOL)importing message:(nullable NSString *)message;
@end

@implementation MRSourceDetailViewController

- (void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor = UIColor.systemBackgroundColor;
    self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemClose
                                                                                         target:self action:@selector(close)];
    self.title = @"作品详情";

    UIScrollView *scroll = [[UIScrollView alloc] init];
    scroll.translatesAutoresizingMaskIntoConstraints = NO;
    [self.view addSubview:scroll];

    NSMutableArray<UIView *> *rows = [NSMutableArray array];
    UILabel *title = [self labelWithText:self.book.title style:UIFontTextStyleTitle1];
    title.accessibilityTraits |= UIAccessibilityTraitHeader;
    [rows addObject:title];
    if (self.book.author.length > 0) {
        UILabel *author = [self labelWithText:self.book.author style:UIFontTextStyleSubheadline];
        author.textColor = UIColor.secondaryLabelColor;
        [rows addObject:author];
    }
    if (self.book.summary.length > 0) {
        [rows addObject:[self labelWithText:self.book.summary style:UIFontTextStyleBody]];
    }

    if (self.importBook != nil) {
        UIButtonConfiguration *configuration = [UIButtonConfiguration filledButtonConfiguration];
        configuration.title = @"导入到书架";
        self.importButton = [UIButton buttonWithConfiguration:configuration primaryAction:nil];
        [self.importButton addTarget:self action:@selector(importTapped) forControlEvents:UIControlEventTouchUpInside];
        [rows addObject:self.importButton];
        self.progressLabel = [self labelWithText:nil style:UIFontTextStyleFootnote];
        self.progressLabel.textColor = UIColor.secondaryLabelColor;
        [rows addObject:self.progressLabel];
    }
    if (self.book.sourceUrl != nil) {
        UIButtonConfiguration *configuration = [UIButtonConfiguration borderedButtonConfiguration];
        configuration.title = self.importBook != nil ? @"打开来源页面" : @"打开正版页面";
        UIButton *button = [UIButton buttonWithConfiguration:configuration primaryAction:nil];
        [button addTarget:self action:@selector(openSource) forControlEvents:UIControlEventTouchUpInside];
        [rows addObject:button];
    }

    UIStackView *stack = [[UIStackView alloc] initWithArrangedSubviews:rows];
    stack.axis = UILayoutConstraintAxisVertical;
    stack.spacing = 14;
    stack.translatesAutoresizingMaskIntoConstraints = NO;
    [scroll addSubview:stack];
    [NSLayoutConstraint activateConstraints:@[
        [scroll.leadingAnchor constraintEqualToAnchor:self.view.safeAreaLayoutGuide.leadingAnchor],
        [scroll.trailingAnchor constraintEqualToAnchor:self.view.safeAreaLayoutGuide.trailingAnchor],
        [scroll.topAnchor constraintEqualToAnchor:self.view.safeAreaLayoutGuide.topAnchor],
        [scroll.bottomAnchor constraintEqualToAnchor:self.view.safeAreaLayoutGuide.bottomAnchor],
        [stack.leadingAnchor constraintEqualToAnchor:scroll.contentLayoutGuide.leadingAnchor constant:22],
        [stack.trailingAnchor constraintEqualToAnchor:scroll.contentLayoutGuide.trailingAnchor constant:-22],
        [stack.topAnchor constraintEqualToAnchor:scroll.contentLayoutGuide.topAnchor constant:18],
        [stack.bottomAnchor constraintEqualToAnchor:scroll.contentLayoutGuide.bottomAnchor constant:-22],
        [stack.widthAnchor constraintEqualToAnchor:scroll.frameLayoutGuide.widthAnchor constant:-44],
    ]];
}

- (UILabel *)labelWithText:(NSString *)text style:(UIFontTextStyle)style {
    UILabel *label = [[UILabel alloc] init];
    label.font = [UIFont preferredFontForTextStyle:style];
    label.adjustsFontForContentSizeCategory = YES;
    label.numberOfLines = 0;
    label.text = text;
    return label;
}

- (void)showImporting:(BOOL)importing message:(NSString *)message {
    self.importButton.enabled = !importing;
    UIButtonConfiguration *configuration = self.importButton.configuration;
    configuration.showsActivityIndicator = importing;
    self.importButton.configuration = configuration;
    self.progressLabel.text = message;
    self.progressLabel.hidden = message.length == 0;
}

- (void)importTapped {
    if (self.importBook != nil) {
        self.importBook();
    }
}

- (void)openSource {
    NSURL *url = self.book.sourceUrl;
    NSString *scheme = url.scheme.lowercaseString;
    if ([scheme isEqualToString:@"https"] || [scheme isEqualToString:@"http"]) {
        [UIApplication.sharedApplication openURL:url options:@{} completionHandler:nil];
    }
}

- (void)close {
    [self dismissViewControllerAnimated:YES completion:nil];
}

@end

@interface MRDiscoveryViewController () <UICollectionViewDelegateFlowLayout, UISearchResultsUpdating, UISearchControllerDelegate>
@property (nonatomic, strong) ComposeAppNativeDiscoverySession *session;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, strong) ComposeAppNativeDiscoveryState *state;
@property (nonatomic, copy) MROpenBookHandler openBook;
@property (nonatomic, strong) NSCache<NSURL *, UIImage *> *coverCache;
@property (nonatomic, strong) UIBarButtonItem *sourceItem;
@property (nonatomic, strong) UIBarButtonItem *sortItem;
@property (nonatomic, weak) MRSourceDetailViewController *detail;
@property (nonatomic, strong) ComposeAppNativeSourceBook *pendingDetail;
@end

@implementation MRDiscoveryViewController

- (instancetype)initWithOpenBook:(MROpenBookHandler)openBook {
    UICollectionViewFlowLayout *layout = [[UICollectionViewFlowLayout alloc] init];
    layout.minimumInteritemSpacing = 14;
    layout.minimumLineSpacing = 18;
    layout.sectionInset = UIEdgeInsetsMake(12, 0, 20, 0);
    layout.sectionInsetReference = UICollectionViewFlowLayoutSectionInsetFromLayoutMargins;
    self = [super initWithCollectionViewLayout:layout];
    if (self) {
        _openBook = [openBook copy];
        _coverCache = [[NSCache alloc] init];
        _coverCache.totalCostLimit = 24 * 1024 * 1024;
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.collectionView.backgroundColor = UIColor.systemGroupedBackgroundColor;
    self.collectionView.layoutMargins = UIEdgeInsetsMake(0, 18, 0, 18);
    self.collectionView.alwaysBounceVertical = YES;
    self.collectionView.keyboardDismissMode = UIScrollViewKeyboardDismissModeOnDrag;
    [self.collectionView registerClass:MRBookCell.class forCellWithReuseIdentifier:@"SourceBook"];
    [self registerForTraitChanges:@[UITraitPreferredContentSizeCategory.class] withHandler:^(MRDiscoveryViewController *controller, UITraitCollection *previous) {
        [controller.collectionViewLayout invalidateLayout];
    }];

    UISearchController *search = [[UISearchController alloc] initWithSearchResultsController:nil];
    search.searchBar.placeholder = @"搜索书名 / 作者";
    search.searchResultsUpdater = self;
    search.delegate = self;
    search.obscuresBackgroundDuringPresentation = NO;
    search.hidesNavigationBarDuringPresentation = NO;
    self.definesPresentationContext = YES;
    self.navigationItem.searchController = search;
    self.navigationItem.hidesSearchBarWhenScrolling = NO;
    self.navigationItem.preferredSearchBarPlacement = UINavigationItemSearchBarPlacementStacked;

    UIMenu *emptyMenu = [UIMenu menuWithChildren:@[]];
    self.sourceItem = [[UIBarButtonItem alloc] initWithTitle:@"书源" menu:emptyMenu];
    self.sourceItem.accessibilityLabel = @"切换书源";
    self.sortItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"arrow.up.arrow.down"] menu:emptyMenu];
    self.sortItem.accessibilityLabel = @"排序";
    self.navigationItem.rightBarButtonItems = @[self.sortItem, self.sourceItem];

    self.session = [[ComposeAppNativeDiscoverySession alloc] init];
    __weak typeof(self) weakSelf = self;
    self.observation = [self.session observeCallback:^(ComposeAppNativeDiscoveryState *state) {
        [weakSelf applyState:state];
    }];
}

- (void)dealloc {
    [self.observation cancel];
    [self.session close];
}

- (void)applyState:(ComposeAppNativeDiscoveryState *)state {
    BOOL sourceChanged = ![self.state.sourceId isEqualToString:state.sourceId];
    BOOL booksChanged = ![state.books isEqualToArray:self.state.books] || state.loading != self.state.loading;
    self.state = state;
    [self configureMenus];
    if (booksChanged) {
        [self.collectionView reloadData];
    }
    self.navigationItem.prompt = state.loadingMore ? @"正在加载更多" : nil;
    if (sourceChanged) {
        [self.collectionView setContentOffset:CGPointMake(0, -self.collectionView.adjustedContentInset.top) animated:NO];
    }
    if (state.loading) {
        self.contentUnavailableConfiguration = [UIContentUnavailableConfiguration loadingConfiguration];
    } else if (state.error != nil || state.books.count == 0) {
        UIContentUnavailableConfiguration *configuration = [UIContentUnavailableConfiguration emptyConfiguration];
        configuration.image = [UIImage systemImageNamed:state.error == nil ? @"books.vertical" : @"wifi.exclamationmark"];
        configuration.text = state.error == nil ? @"没有找到作品" : @"无法加载书源";
        configuration.secondaryText = state.error;
        if (state.error != nil) {
            configuration.button = [UIButtonConfiguration borderedButtonConfiguration];
            configuration.button.title = @"重试";
            __weak typeof(self) weakSelf = self;
            configuration.buttonProperties.primaryAction = [UIAction actionWithHandler:^(__kindof UIAction *action) {
                [weakSelf.session retry];
            }];
        }
        self.contentUnavailableConfiguration = configuration;
    } else {
        self.contentUnavailableConfiguration = nil;
    }

    [self.detail showImporting:state.importing message:state.importMessage];
    if (state.feedback != nil && self.view.window != nil) {
        ComposeAppImportFeedback *feedback = state.feedback;
        [self.session consumeFeedback];
        if (self.detail != nil) {
            [self.detail dismissViewControllerAnimated:YES completion:^{
                [self presentFeedback:feedback];
            }];
        } else {
            [self presentFeedback:feedback];
        }
    }
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    if (self.state.feedback != nil) {
        [self applyState:self.state];
    }
}

- (void)configureMenus {
    NSMutableArray<UIAction *> *sources = [NSMutableArray array];
    __weak typeof(self) weakSelf = self;
    for (ComposeAppSourceTab *source in self.state.sources) {
        BOOL selected = [source.id isEqualToString:self.state.sourceId];
        UIAction *action = [UIAction actionWithTitle:source.name image:nil identifier:nil handler:^(__kindof UIAction *item) {
            if (![source.id isEqualToString:weakSelf.state.sourceId]) {
                weakSelf.navigationItem.searchController.searchBar.text = @"";
                [weakSelf.session selectSourceId:source.id];
            }
        }];
        action.state = selected ? UIMenuElementStateOn : UIMenuElementStateOff;
        [sources addObject:action];
        if (selected) {
            self.sourceItem.title = source.name;
        }
    }
    self.sourceItem.menu = [UIMenu menuWithTitle:@"书源" children:sources];

    UIAction *sourceSort = [UIAction actionWithTitle:self.state.sourceSortLabel image:nil identifier:nil handler:^(__kindof UIAction *action) {
        [weakSelf.session sortByTitleEnabled:NO];
    }];
    UIAction *titleSort = [UIAction actionWithTitle:@"书名排序" image:nil identifier:nil handler:^(__kindof UIAction *action) {
        [weakSelf.session sortByTitleEnabled:YES];
    }];
    sourceSort.state = self.state.sortByTitle ? UIMenuElementStateOff : UIMenuElementStateOn;
    titleSort.state = self.state.sortByTitle ? UIMenuElementStateOn : UIMenuElementStateOff;
    self.sortItem.menu = [UIMenu menuWithTitle:@"排序" children:@[sourceSort, titleSort]];
}

- (void)presentFeedback:(ComposeAppImportFeedback *)feedback {
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:feedback.imported != nil ? @"已加入书架" : @"导入失败"
                                                                   message:feedback.message preferredStyle:UIAlertControllerStyleAlert];
    if (feedback.imported != nil) {
        MROpenBookHandler openBook = self.openBook;
        [alert addAction:[UIAlertAction actionWithTitle:@"立即阅读" style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) {
            dispatch_async(dispatch_get_main_queue(), ^{
                openBook(feedback.imported.bookId, feedback.imported.kind == ComposeAppSourceKind.novel);
            });
        }]];
    }
    [alert addAction:[UIAlertAction actionWithTitle:@"好" style:UIAlertActionStyleCancel handler:nil]];
    [self presentViewController:alert animated:YES completion:nil];
}

- (void)updateSearchResultsForSearchController:(UISearchController *)searchController {
    [self.session searchQuery:searchController.searchBar.text ?: @""];
}

- (NSInteger)collectionView:(UICollectionView *)collectionView numberOfItemsInSection:(NSInteger)section {
    return self.state.loading ? 0 : (NSInteger)self.state.books.count;
}

- (UICollectionViewCell *)collectionView:(UICollectionView *)collectionView cellForItemAtIndexPath:(NSIndexPath *)indexPath {
    MRBookCell *cell = [collectionView dequeueReusableCellWithReuseIdentifier:@"SourceBook" forIndexPath:indexPath];
    ComposeAppNativeSourceBook *book = self.state.books[(NSUInteger)indexPath.item];
    NSString *detail = book.author;
    if (book.rank > 0) {
        detail = book.author.length > 0 ? [NSString stringWithFormat:@"第 %d 名 · %@", book.rank, book.author]
                                       : [NSString stringWithFormat:@"第 %d 名", book.rank];
    }
    [cell configureWithTitle:book.title detail:detail isNovel:book.isNovel highlighted:NO coverURL:book.coverUrl cache:self.coverCache];
    return cell;
}

- (void)collectionView:(UICollectionView *)collectionView willDisplayCell:(UICollectionViewCell *)cell forItemAtIndexPath:(NSIndexPath *)indexPath {
    if (indexPath.item + 4 >= (NSInteger)self.state.books.count && !self.state.loadingMore) {
        __weak typeof(self) weakSelf = self;
        dispatch_async(dispatch_get_main_queue(), ^{ [weakSelf.session loadMore]; });
    }
}

- (CGSize)collectionView:(UICollectionView *)collectionView layout:(UICollectionViewLayout *)layout sizeForItemAtIndexPath:(NSIndexPath *)indexPath {
    return [MRBookCell itemSizeForCollectionView:collectionView spacing:((UICollectionViewFlowLayout *)layout).minimumInteritemSpacing];
}

- (void)collectionView:(UICollectionView *)collectionView didSelectItemAtIndexPath:(NSIndexPath *)indexPath {
    ComposeAppNativeSourceBook *book = self.state.books[(NSUInteger)indexPath.item];
    [collectionView deselectItemAtIndexPath:indexPath animated:YES];
    UISearchController *search = self.navigationItem.searchController;
    if (search.isActive) {
        self.pendingDetail = book;
        search.active = NO;
    } else {
        [self showBook:book];
    }
}

- (void)didDismissSearchController:(UISearchController *)searchController {
    ComposeAppNativeSourceBook *book = self.pendingDetail;
    self.pendingDetail = nil;
    if (book != nil) {
        [self showBook:book];
    }
}

- (void)showBook:(ComposeAppNativeSourceBook *)book {
    MRSourceDetailViewController *detail = [[MRSourceDetailViewController alloc] init];
    detail.book = book;
    for (ComposeAppSourceTab *source in self.state.sources) {
        if ([source.id isEqualToString:self.state.sourceId] && source.supportsImport) {
            ComposeAppNativeDiscoverySession *session = self.session;
            detail.importBook = ^{ [session importBookItem:book]; };
            break;
        }
    }

    UINavigationController *navigation = [[UINavigationController alloc] initWithRootViewController:detail];
    navigation.modalPresentationStyle = UIModalPresentationPageSheet;
    navigation.sheetPresentationController.detents = @[UISheetPresentationControllerDetent.mediumDetent, UISheetPresentationControllerDetent.largeDetent];
    navigation.sheetPresentationController.prefersGrabberVisible = YES;
    [detail loadViewIfNeeded];
    [detail showImporting:self.state.importing message:self.state.importMessage];
    self.detail = detail;
    [self presentViewController:navigation animated:YES completion:nil];
}

@end
