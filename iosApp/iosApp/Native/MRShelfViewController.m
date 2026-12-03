#import "MRShelfViewController.h"
#import "MRBookCell.h"
#import "MRChapterPickerViewController.h"
@import PhotosUI;
@import UniformTypeIdentifiers;

@interface MRShelfViewController () <UICollectionViewDelegateFlowLayout, UISearchResultsUpdating, UISearchControllerDelegate, UIDocumentPickerDelegate, PHPickerViewControllerDelegate>
@property (nonatomic, strong) ComposeAppNativeReaderBridge *bridge;
@property (nonatomic, copy) MROpenBookHandler openBook;
@property (nonatomic, copy) dispatch_block_t openDownloads;
@property (nonatomic, strong) ComposeAppNativeLibrarySession *library;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *actionsObservation;
@property (nonatomic, strong) ComposeAppNativeLibraryActionState *actions;
@property (nonatomic, weak) UINavigationController *chapterPicker;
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
                 openDownloads:(dispatch_block_t)openDownloads {
    UICollectionViewFlowLayout *layout = [[UICollectionViewFlowLayout alloc] init];
    layout.minimumInteritemSpacing = 14;
    layout.minimumLineSpacing = 18;
    layout.sectionInset = UIEdgeInsetsMake(12, 0, 20, 0);
    self = [super initWithCollectionViewLayout:layout];
    if (self) {
        _bridge = bridge;
        _openBook = [openBook copy];
        _openDownloads = [openDownloads copy];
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

    self.library = [[ComposeAppNativeLibrarySession alloc] init];
    __weak typeof(self) weakSelf = self;
    self.actionsObservation = [self.library observeCallback:^(ComposeAppNativeLibraryActionState *state) {
        weakSelf.actions = state;
        [weakSelf showLibraryAction];
    }];
}

- (void)viewWillTransitionToSize:(CGSize)size withTransitionCoordinator:(id<UIViewControllerTransitionCoordinator>)coordinator {
    [super viewWillTransitionToSize:size withTransitionCoordinator:coordinator];
    [coordinator animateAlongsideTransition:^(id<UIViewControllerTransitionCoordinatorContext> context) {
        [self.collectionViewLayout invalidateLayout];
    } completion:nil];
}

- (void)dealloc {
    [self.observation cancel];
    [self.actionsObservation cancel];
    [self.library close];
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
    __weak typeof(self) weakSelf = self;
    UIAction *file = [UIAction actionWithTitle:@"导入文件" image:[UIImage systemImageNamed:@"folder"] identifier:nil
                                      handler:^(__kindof UIAction *action) { [weakSelf presentImportPicker]; }];
    UIAction *photos = [UIAction actionWithTitle:@"导入照片" image:[UIImage systemImageNamed:@"photo.on.rectangle"] identifier:nil
                                        handler:^(__kindof UIAction *action) { [weakSelf presentPhotoPicker]; }];
    self.importItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"plus"]
                                                       menu:[UIMenu menuWithChildren:@[file, photos]]];
    self.importItem.style = importStyle;
    self.importItem.accessibilityLabel = @"导入";
    self.downloadsItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"arrow.down.circle"]
                                                         style:UIBarButtonItemStylePlain
                                                        target:self
                                                        action:@selector(showDownloads)];
    self.downloadsItem.accessibilityLabel = @"离线下载";
    self.navigationItem.rightBarButtonItems = @[self.importItem, self.downloadsItem];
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

- (void)presentPhotoPicker {
    if (self.isImporting || self.presentedViewController != nil) {
        return;
    }

    PHPickerConfiguration *configuration = [[PHPickerConfiguration alloc] init];
    configuration.selectionLimit = 0;
    configuration.selection = PHPickerConfigurationSelectionOrdered;
    configuration.filter = PHPickerFilter.imagesFilter;
    PHPickerViewController *picker = [[PHPickerViewController alloc] initWithConfiguration:configuration];
    picker.delegate = self;
    [self presentViewController:picker animated:YES completion:nil];
}

- (void)picker:(PHPickerViewController *)picker didFinishPicking:(NSArray<PHPickerResult *> *)results {
    if (results.count == 0) {
        [picker dismissViewControllerAnimated:YES completion:nil];
        return;
    }

    self.importing = YES;
    self.importItem.enabled = NO;
    [self updateVisibleItems];

    // 系统提供的 URL 只在回调期间有效，复制到本次导入的目录并按选择顺序命名。
    NSURL *directory = [NSFileManager.defaultManager.temporaryDirectory URLByAppendingPathComponent:NSUUID.UUID.UUIDString isDirectory:YES];
    NSError *directoryError = nil;
    if (![NSFileManager.defaultManager createDirectoryAtURL:directory withIntermediateDirectories:NO attributes:nil error:&directoryError]) {
        [picker dismissViewControllerAnimated:YES completion:^{
            [self finishImportWithError:directoryError.localizedDescription picker:nil];
        }];
        return;
    }

    [picker dismissViewControllerAnimated:YES completion:^{
        [self collectPhotos:results directory:directory];
    }];
}

- (void)collectPhotos:(NSArray<PHPickerResult *> *)results directory:(NSURL *)directory {
    dispatch_group_t group = dispatch_group_create();
    NSMutableDictionary<NSNumber *, NSURL *> *files = [NSMutableDictionary dictionary];
    [results enumerateObjectsUsingBlock:^(PHPickerResult *result, NSUInteger index, BOOL *stop) {
        dispatch_group_enter(group);
        [result.itemProvider loadFileRepresentationForTypeIdentifier:UTTypeImage.identifier completionHandler:^(NSURL *source, NSError *error) {
            if (source != nil) {
                NSString *extension = source.pathExtension.length > 0 ? source.pathExtension : @"jpg";
                NSString *name = [NSString stringWithFormat:@"image_%08lu.%@", (unsigned long)index + 1, extension];
                NSURL *target = [directory URLByAppendingPathComponent:name];
                if ([NSFileManager.defaultManager copyItemAtURL:source toURL:target error:nil]) {
                    @synchronized (files) {
                        files[@(index)] = target;
                    }
                }
            }
            dispatch_group_leave(group);
        }];
    }];

    dispatch_group_notify(group, dispatch_get_main_queue(), ^{
        if (files.count != results.count) {
            [NSFileManager.defaultManager removeItemAtURL:directory error:nil];
            [self finishImportWithError:@"部分照片无法读取，请重新选择。" picker:nil];
            return;
        }
        NSMutableArray<NSURL *> *ordered = [NSMutableArray arrayWithCapacity:results.count];
        for (NSUInteger index = 0; index < results.count; index++) {
            [ordered addObject:files[@(index)]];
        }
        [self.bridge importImagesUrls:ordered title:@"照片漫画" completion:^(NSString *error) {
            dispatch_async(dispatch_get_global_queue(QOS_CLASS_UTILITY, 0), ^{
                [NSFileManager.defaultManager removeItemAtURL:directory error:nil];
            });
            [self finishImportWithError:error picker:nil];
        }];
    });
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
    if (picker != nil && self.presentedViewController == picker) {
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

- (UIContextMenuConfiguration *)collectionView:(UICollectionView *)collectionView
      contextMenuConfigurationForItemsAtIndexPaths:(NSArray<NSIndexPath *> *)indexPaths point:(CGPoint)point {
    NSIndexPath *indexPath = indexPaths.firstObject;
    if (indexPath == nil) {
        return nil;
    }
    ComposeAppNativeShelfItem *book = self.visibleItems[(NSUInteger)indexPath.item];
    __weak typeof(self) weakSelf = self;
    return [UIContextMenuConfiguration configurationWithIdentifier:book.bookId previewProvider:nil
        actionProvider:^UIMenu *(NSArray<UIMenuElement *> *suggested) {
        NSMutableArray<UIAction *> *actions = [NSMutableArray array];
        if (book.supportsRemoteActions) {
            UIAction *update = [UIAction actionWithTitle:@"检查更新" image:[UIImage systemImageNamed:@"arrow.clockwise"]
                identifier:nil handler:^(__kindof UIAction *action) { [weakSelf.library checkUpdatesBookId:book.bookId]; }];
            if (weakSelf.actions.checkingBookId != nil) {
                update.attributes = UIMenuElementAttributesDisabled;
            }
            [actions addObject:update];
            [actions addObject:[UIAction actionWithTitle:@"离线缓存" image:[UIImage systemImageNamed:@"arrow.down.circle"]
                identifier:nil handler:^(__kindof UIAction *action) { [weakSelf.library prepareDownloadsBookId:book.bookId]; }]];
        }
        UIAction *delete = [UIAction actionWithTitle:@"删除作品" image:[UIImage systemImageNamed:@"trash"]
            identifier:nil handler:^(__kindof UIAction *action) { [weakSelf confirmDelete:book]; }];
        delete.attributes = UIMenuElementAttributesDestructive;
        [actions addObject:delete];
        return [UIMenu menuWithTitle:book.title children:actions];
    }];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    [self showLibraryAction];
}

- (void)showLibraryAction {
    if (self.view.window == nil || self.presentedViewController != nil) {
        return;
    }
    if (self.actions.message.length > 0) {
        UIAlertController *alert = [UIAlertController alertControllerWithTitle:nil message:self.actions.message preferredStyle:UIAlertControllerStyleAlert];
        [self.library clearMessage];
        [alert addAction:[UIAlertAction actionWithTitle:@"好" style:UIAlertActionStyleDefault handler:nil]];
        [self presentViewController:alert animated:YES completion:nil];
    } else if (self.actions.selection != nil && self.chapterPicker == nil) {
        __weak typeof(self) weakSelf = self;
        MRChapterPickerViewController *picker = [[MRChapterPickerViewController alloc] initWithSelection:self.actions.selection completion:^(NSSet<NSString *> *chapterIDs) {
            if (chapterIDs.count > 0) {
                [weakSelf.library downloadChapterIds:chapterIDs];
            }
            [weakSelf.library dismissDownloads];
        }];
        UINavigationController *navigation = [[UINavigationController alloc] initWithRootViewController:picker];
        navigation.modalPresentationStyle = UIModalPresentationPageSheet;
        navigation.modalInPresentation = YES;
        self.chapterPicker = navigation;
        [self presentViewController:navigation animated:YES completion:nil];
    }
}

- (void)confirmDelete:(ComposeAppNativeShelfItem *)book {
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"删除作品？"
        message:book.title preferredStyle:UIAlertControllerStyleAlert];
    ComposeAppNativeLibrarySession *library = self.library;
    [alert addAction:[UIAlertAction actionWithTitle:@"删除" style:UIAlertActionStyleDestructive handler:^(UIAlertAction *action) {
        [library deleteBookId:book.bookId];
    }]];
    [alert addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
    [self presentViewController:alert animated:YES completion:nil];
}

- (CGSize)collectionView:(UICollectionView *)collectionView
                  layout:(UICollectionViewLayout *)collectionViewLayout
  sizeForItemAtIndexPath:(NSIndexPath *)indexPath {
    CGFloat spacing = ((UICollectionViewFlowLayout *)collectionViewLayout).minimumInteritemSpacing;
    return [MRBookCell itemSizeForCollectionView:collectionView spacing:spacing];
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
