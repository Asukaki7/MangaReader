#import "MRShelfViewController.h"
#import "MRBookCell.h"
@import UniformTypeIdentifiers;

@interface MRShelfViewController () <UICollectionViewDelegateFlowLayout, UISearchResultsUpdating, UISearchControllerDelegate, UIDocumentPickerDelegate>
@property (nonatomic, strong) ComposeAppNativeReaderBridge *bridge;
@property (nonatomic, copy) MROpenBookHandler openBook;
@property (nonatomic, copy) dispatch_block_t openDownloads;
@property (nonatomic, copy) dispatch_block_t manageShelf;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, strong) ComposeAppNativeShelfState *shelf;
@property (nonatomic, copy) NSString *loadError;
@property (nonatomic, copy) NSArray<ComposeAppNativeShelfItem *> *visibleItems;
@property (nonatomic, strong) NSCache<NSURL *, UIImage *> *coverCache;
@property (nonatomic, strong) UIBarButtonItem *importItem;
@property (nonatomic, strong) UIBarButtonItem *downloadsItem;
@property (nonatomic, assign, getter=isImporting) BOOL importing;
@property (nonatomic, copy) dispatch_block_t pendingSearchSelection;
@end

@implementation MRShelfViewController

- (instancetype)initWithBridge:(ComposeAppNativeReaderBridge *)bridge
                      openBook:(MROpenBookHandler)openBook
                 openDownloads:(dispatch_block_t)openDownloads
                   manageShelf:(dispatch_block_t)manageShelf {
    UICollectionViewFlowLayout *layout = [[UICollectionViewFlowLayout alloc] init];
    layout.minimumInteritemSpacing = 14;
    layout.minimumLineSpacing = 18;
    layout.sectionInset = UIEdgeInsetsMake(12, 0, 20, 0);
    self = [super initWithCollectionViewLayout:layout];
    if (self) {
        _bridge = bridge;
        _openBook = [openBook copy];
        _openDownloads = [openDownloads copy];
        _manageShelf = [manageShelf copy];
        _visibleItems = @[];
        _coverCache = [[NSCache alloc] init];
        _coverCache.totalCostLimit = 24 * 1024 * 1024;
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.collectionView.backgroundColor = UIColor.systemGroupedBackgroundColor;
    self.collectionView.alwaysBounceVertical = YES;
    self.collectionView.keyboardDismissMode = UIScrollViewKeyboardDismissModeOnDrag;
    self.collectionView.layoutMargins = UIEdgeInsetsMake(0, 18, 0, 18);
    ((UICollectionViewFlowLayout *)self.collectionViewLayout).sectionInsetReference = UICollectionViewFlowLayoutSectionInsetFromLayoutMargins;
    [self.collectionView registerClass:MRBookCell.class forCellWithReuseIdentifier:@"Book"];
    [self registerForTraitChanges:@[UITraitPreferredContentSizeCategory.class] withHandler:^(MRShelfViewController *shelf, UITraitCollection *previousTraits) {
        [shelf.collectionViewLayout invalidateLayout];
    }];
    [self setUpNavigation];
    [self loadShelf];
}

- (void)viewWillTransitionToSize:(CGSize)size withTransitionCoordinator:(id<UIViewControllerTransitionCoordinator>)coordinator {
    [super viewWillTransitionToSize:size withTransitionCoordinator:coordinator];
    [coordinator animateAlongsideTransition:^(id<UIViewControllerTransitionCoordinatorContext> context) {
        [self.collectionViewLayout invalidateLayout];
    } completion:nil];
}

- (void)dealloc {
    [self.observation cancel];
}

- (void)setUpNavigation {
    UISearchController *search = [[UISearchController alloc] initWithSearchResultsController:nil];
    search.searchResultsUpdater = self;
    search.delegate = self;
    search.obscuresBackgroundDuringPresentation = NO;
    search.searchBar.placeholder = @"搜索书架";
    self.navigationItem.searchController = search;
    self.navigationItem.hidesSearchBarWhenScrolling = NO;
    self.navigationItem.preferredSearchBarPlacement = UINavigationItemSearchBarPlacementStacked;
    self.definesPresentationContext = YES;

    UIBarButtonItemStyle importStyle = UIBarButtonItemStylePlain;
    if (@available(iOS 26.0, *)) {
        importStyle = UIBarButtonItemStyleProminent;
    }
    self.importItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"plus"]
                                                      style:importStyle
                                                     target:self
                                                     action:@selector(presentImportPicker)];
    self.importItem.accessibilityLabel = @"导入文件";
    self.downloadsItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"arrow.down.circle"]
                                                         style:UIBarButtonItemStylePlain
                                                        target:self
                                                        action:@selector(showDownloads)];
    self.downloadsItem.accessibilityLabel = @"离线下载";

    __weak typeof(self) weakSelf = self;
    UIAction *manage = [UIAction actionWithTitle:@"管理书架" image:[UIImage systemImageNamed:@"slider.horizontal.3"]
                                     identifier:nil handler:^(__kindof UIAction *action) {
        __strong typeof(weakSelf) self = weakSelf;
        if (self != nil) {
            self.manageShelf();
        }
    }];
    UIMenu *menu = [UIMenu menuWithChildren:@[manage]];
    UIBarButtonItem *more = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"ellipsis"] menu:menu];
    more.accessibilityLabel = @"更多书架操作";
    self.navigationItem.rightBarButtonItems = @[self.importItem, self.downloadsItem, more];
}

- (void)loadShelf {
    [self.observation cancel];
    self.loadError = nil;
    [self updateVisibleItems];

    __weak typeof(self) weakSelf = self;
    self.observation = [self.bridge observeShelfOnResult:^(ComposeAppNativeShelfState *state, NSString *error) {
        [weakSelf applyState:state error:error];
    }];
}

- (void)applyState:(ComposeAppNativeShelfState *)state error:(NSString *)error {
    self.loadError = error;
    if (state != nil) {
        self.shelf = state;
        self.downloadsItem.image = [UIImage systemImageNamed:state.downloading ? @"arrow.down.circle.fill" : @"arrow.down.circle"];
        self.downloadsItem.accessibilityValue = state.downloading ? @"正在后台缓存" : nil;
    }
    [self updateVisibleItems];
}

- (void)updateSearchResultsForSearchController:(UISearchController *)searchController {
    [self updateVisibleItems];
}

- (void)updateVisibleItems {
    NSString *query = [self.navigationItem.searchController.searchBar.text stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
    NSArray<ComposeAppNativeShelfItem *> *items = self.shelf.items ?: @[];
    if (query.length > 0) {
        items = [items filteredArrayUsingPredicate:[NSPredicate predicateWithBlock:^BOOL(ComposeAppNativeShelfItem *item, NSDictionary *bindings) {
            return [item.title localizedStandardContainsString:query];
        }]];
    }
    self.visibleItems = items;
    [self.collectionView reloadData];

    if (items.count > 0) {
        self.contentUnavailableConfiguration = nil;
        return;
    }
    if (self.isImporting || (self.shelf == nil && self.loadError == nil)) {
        self.contentUnavailableConfiguration = [UIContentUnavailableConfiguration loadingConfiguration];
        return;
    }
    if (self.loadError == nil && query.length > 0) {
        UIContentUnavailableConfiguration *search = [UIContentUnavailableConfiguration searchConfiguration];
        search.text = @"找不到作品";
        search.secondaryText = @"试试其他书名。";
        self.contentUnavailableConfiguration = search;
        return;
    }

    UIContentUnavailableConfiguration *configuration = [UIContentUnavailableConfiguration emptyConfiguration];
    configuration.image = [UIImage systemImageNamed:@"books.vertical"];
    configuration.text = self.loadError == nil ? @"书架还没有作品" : @"无法读取书架";
    configuration.secondaryText = self.loadError ?: @"从「文件」导入漫画或小说，也可以去「发现」添加。";
    configuration.button = [UIButtonConfiguration borderedButtonConfiguration];
    configuration.button.title = self.loadError == nil ? @"导入文件" : @"重试";
    __weak typeof(self) weakSelf = self;
    configuration.buttonProperties.primaryAction = [UIAction actionWithHandler:^(__kindof UIAction *action) {
        if (weakSelf.loadError == nil) {
            [weakSelf presentImportPicker];
        } else {
            [weakSelf loadShelf];
        }
    }];
    self.contentUnavailableConfiguration = configuration;
}

- (void)showDownloads {
    self.openDownloads();
}

- (void)presentImportPicker {
    if (self.isImporting || self.presentedViewController != nil) {
        return;
    }

    NSMutableArray<UTType *> *types = [@[UTTypePDF, UTTypeZIP, UTTypePlainText, UTTypeImage] mutableCopy];
    UTType *cbz = [UTType typeWithFilenameExtension:@"cbz"];
    if (cbz != nil) {
        [types addObject:cbz];
    }

    UIDocumentPickerViewController *picker = [[UIDocumentPickerViewController alloc] initForOpeningContentTypes:types asCopy:YES];
    picker.delegate = self;
    [self presentViewController:picker animated:YES completion:nil];
}

- (void)documentPicker:(UIDocumentPickerViewController *)controller didPickDocumentsAtURLs:(NSArray<NSURL *> *)urls {
    NSURL *url = urls.firstObject;
    if (url == nil || self.isImporting) {
        return;
    }

    self.importing = YES;
    self.importItem.enabled = NO;
    [self updateVisibleItems];

    __weak typeof(self) weakSelf = self;
    [self.bridge importFileUrl:url completion:^(NSString *error) {
        [weakSelf finishImportWithError:error picker:controller];
    }];
}

- (void)finishImportWithError:(NSString *)error picker:(UIDocumentPickerViewController *)picker {
    self.importing = NO;
    self.importItem.enabled = YES;
    [self updateVisibleItems];
    if (error == nil) {
        return;
    }

    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"导入失败"
                                                                   message:error
                                                            preferredStyle:UIAlertControllerStyleAlert];
    [alert addAction:[UIAlertAction actionWithTitle:@"好" style:UIAlertActionStyleDefault handler:nil]];
    id<UIViewControllerTransitionCoordinator> transition = picker.transitionCoordinator;
    dispatch_block_t showAlert = ^{
        [self presentViewController:alert animated:YES completion:nil];
    };
    if (picker.isBeingDismissed && [transition animateAlongsideTransition:nil completion:^(id<UIViewControllerTransitionCoordinatorContext> context) {
        showAlert();
    }]) {
        return;
    }
    if (self.presentedViewController == picker) {
        [picker dismissViewControllerAnimated:YES completion:showAlert];
    } else {
        showAlert();
    }
}

- (NSInteger)collectionView:(UICollectionView *)collectionView numberOfItemsInSection:(NSInteger)section {
    return (NSInteger)self.visibleItems.count;
}

- (__kindof UICollectionViewCell *)collectionView:(UICollectionView *)collectionView cellForItemAtIndexPath:(NSIndexPath *)indexPath {
    MRBookCell *cell = [collectionView dequeueReusableCellWithReuseIdentifier:@"Book" forIndexPath:indexPath];
    ComposeAppNativeShelfItem *item = self.visibleItems[(NSUInteger)indexPath.item];
    NSURL *coverURL = nil;
    if (item.coverPath.length > 0) {
        NSURL *candidate = [NSURL URLWithString:item.coverPath];
        NSString *scheme = candidate.scheme.lowercaseString;
        if (([scheme isEqualToString:@"http"] || [scheme isEqualToString:@"https"]) && candidate.host.length > 0) {
            coverURL = candidate;
        } else if (scheme == nil) {
            coverURL = [self.bridge localCoverUrlRelativePath:item.coverPath];
        }
    }
    [cell configureWithItem:item coverURL:coverURL cache:self.coverCache];
    return cell;
}

- (CGSize)collectionView:(UICollectionView *)collectionView
                  layout:(UICollectionViewLayout *)collectionViewLayout
  sizeForItemAtIndexPath:(NSIndexPath *)indexPath {
    CGFloat width = MAX(1.0, CGRectGetWidth(collectionView.layoutMarginsGuide.layoutFrame));
    BOOL isAccessibilitySize = UIContentSizeCategoryIsAccessibilityCategory(self.traitCollection.preferredContentSizeCategory);
    CGFloat minimumWidth = isAccessibilitySize ? 210.0 : 132.0;
    CGFloat spacing = ((UICollectionViewFlowLayout *)collectionViewLayout).minimumInteritemSpacing;
    CGFloat columns = MAX(1.0, MIN(6.0, floor((width + spacing) / (minimumWidth + spacing))));
    CGFloat itemWidth = floor((width - (columns - 1.0) * spacing) / columns);
    UIFont *title = [UIFont preferredFontForTextStyle:UIFontTextStyleHeadline];
    UIFont *detail = [UIFont preferredFontForTextStyle:UIFontTextStyleCaption1];
    CGFloat itemHeight = ceil(itemWidth * 1.32 + title.lineHeight * 2.0 + detail.lineHeight + 12.0);
    return CGSizeMake(itemWidth, itemHeight);
}

- (void)collectionView:(UICollectionView *)collectionView didSelectItemAtIndexPath:(NSIndexPath *)indexPath {
    [collectionView deselectItemAtIndexPath:indexPath animated:YES];
    ComposeAppNativeShelfItem *item = self.visibleItems[(NSUInteger)indexPath.item];
    // 书架仍由搜索控制器持有时，先结束搜索再打开全屏阅读器。
    UISearchController *search = self.navigationItem.searchController;
    MROpenBookHandler openBook = self.openBook;
    BOOL isNovel = item.kind == ComposeAppNativeReaderKind.novel;
    if (search.isActive) {
        self.pendingSearchSelection = ^{
            openBook(item.bookId, isNovel);
        };
        search.active = NO;
    } else {
        openBook(item.bookId, isNovel);
    }
}

- (void)didDismissSearchController:(UISearchController *)searchController {
    dispatch_block_t selectBook = self.pendingSearchSelection;
    self.pendingSearchSelection = nil;
    if (selectBook != nil) {
        selectBook();
    }
}

@end
