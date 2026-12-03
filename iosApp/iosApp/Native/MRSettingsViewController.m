#import "MRSettingsViewController.h"
@import ComposeApp;
@import WebKit;

@interface MRCopyMangaLoginViewController : UIViewController <WKNavigationDelegate>
@property (nonatomic, strong) ComposeAppNativeSettingsSession *session;
@property (nonatomic, strong) WKWebView *webView;
@property (nonatomic, strong) UIBarButtonItem *doneItem;
@property (nonatomic, assign) NSUInteger urlIndex;
@end

@implementation MRCopyMangaLoginViewController

- (void)loadView {
    WKWebViewConfiguration *configuration = [[WKWebViewConfiguration alloc] init];
    configuration.websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore;
    self.webView = [[WKWebView alloc] initWithFrame:CGRectZero configuration:configuration];
    self.webView.navigationDelegate = self;
    self.view = self.webView;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.title = @"登录拷贝漫画";
    self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemCancel
                                                                                         target:self action:@selector(cancel)];
    self.doneItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemDone
                                                                 target:self action:@selector(finish)];
    __weak typeof(self) weakSelf = self;
    UIAction *retry = [UIAction actionWithTitle:@"重试" image:[UIImage systemImageNamed:@"arrow.clockwise"] identifier:nil
                                       handler:^(__kindof UIAction *action) { [weakSelf loadEntry]; }];
    NSMutableArray<UIAction *> *actions = [NSMutableArray arrayWithObject:retry];
    if (self.session.copyMangaUrls.count > 1) {
        UIAction *next = [UIAction actionWithTitle:@"换入口" image:[UIImage systemImageNamed:@"arrow.left.arrow.right"] identifier:nil
                                         handler:^(__kindof UIAction *action) { [weakSelf nextEntry]; }];
        [actions addObject:next];
    }
    UIBarButtonItem *more = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"ellipsis"] menu:[UIMenu menuWithChildren:actions]];
    more.accessibilityLabel = @"登录选项";
    self.navigationItem.rightBarButtonItems = @[self.doneItem, more];
    [self loadEntry];
}

- (void)loadEntry {
    NSArray<NSURL *> *urls = self.session.copyMangaUrls;
    if (self.urlIndex >= urls.count) {
        self.navigationItem.prompt = @"没有可用的登录入口";
        self.doneItem.enabled = NO;
        return;
    }
    NSURL *entry = urls[self.urlIndex];
    self.navigationItem.prompt = [NSString stringWithFormat:@"正在打开 %@", entry.host];
    self.doneItem.enabled = NO;
    [self.webView loadRequest:[NSURLRequest requestWithURL:entry
                                               cachePolicy:NSURLRequestReloadIgnoringLocalCacheData
                                           timeoutInterval:20.0]];
}

- (void)nextEntry {
    self.urlIndex = (self.urlIndex + 1) % self.session.copyMangaUrls.count;
    [self loadEntry];
}

- (void)webView:(WKWebView *)webView didFinishNavigation:(WKNavigation *)navigation {
    self.navigationItem.prompt = nil;
    self.doneItem.enabled = YES;
}

- (void)webView:(WKWebView *)webView didFailNavigation:(WKNavigation *)navigation withError:(NSError *)error {
    if (error.code != NSURLErrorCancelled) {
        self.navigationItem.prompt = @"入口加载失败，可重试或换入口";
        self.doneItem.enabled = NO;
    }
}

- (void)webView:(WKWebView *)webView didFailProvisionalNavigation:(WKNavigation *)navigation withError:(NSError *)error {
    [self webView:webView didFailNavigation:navigation withError:error];
}

- (void)finish {
    self.doneItem.enabled = NO;
    self.navigationItem.leftBarButtonItem.enabled = NO;
    self.navigationController.modalInPresentation = YES;
    __weak typeof(self) weakSelf = self;
    [self.session finishCopyMangaWebView:self.webView completion:^(NSString *error) {
        if (error == nil) {
            [weakSelf dismissViewControllerAnimated:YES completion:nil];
        } else {
            weakSelf.navigationItem.prompt = error;
            weakSelf.doneItem.enabled = YES;
            weakSelf.navigationItem.leftBarButtonItem.enabled = YES;
            weakSelf.navigationController.modalInPresentation = NO;
        }
    }];
}

- (void)cancel {
    [self dismissViewControllerAnimated:YES completion:nil];
}

@end

typedef NS_ENUM(NSUInteger, MRSetting) {
    MRSettingMangaMode,
    MRSettingNovelTheme,
    MRSettingNovelSize,
    MRSettingNovelLineHeight,
    MRSettingOPDS,
    MRSettingCopyManga,
    MRSettingVomic,
    MRSettingDownloads,
    MRSettingCache,
};

@interface MRSettingsViewController ()
@property (nonatomic, strong) ComposeAppNativeSettingsSession *session;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, strong) ComposeAppNativeSettingsState *state;
@property (nonatomic, copy) dispatch_block_t openDownloads;
@end

@implementation MRSettingsViewController

- (instancetype)initWithOpenDownloads:(dispatch_block_t)openDownloads {
    self = [super initWithStyle:UITableViewStyleInsetGrouped];
    if (self) {
        _openDownloads = [openDownloads copy];
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    [self.tableView registerClass:UITableViewCell.class forCellReuseIdentifier:@"Setting"];
    self.session = [[ComposeAppNativeSettingsSession alloc] init];
    __weak typeof(self) weakSelf = self;
    self.observation = [self.session observeCallback:^(ComposeAppNativeSettingsState *state) {
        [weakSelf applyState:state];
    }];
}

- (void)dealloc {
    [self.observation cancel];
    [self.session close];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    [self showPendingMessage];
}

- (void)applyState:(ComposeAppNativeSettingsState *)state {
    self.state = state;
    [self.tableView reloadData];
    [self showPendingMessage];
}

- (void)showPendingMessage {
    NSString *message = self.state.message;
    if (message == nil || self.view.window == nil || self.presentedViewController != nil) {
        return;
    }
    [self.session clearMessage];
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:nil message:message preferredStyle:UIAlertControllerStyleAlert];
    [alert addAction:[UIAlertAction actionWithTitle:@"好" style:UIAlertActionStyleDefault handler:nil]];
    [self presentViewController:alert animated:YES completion:nil];
}

- (NSArray<NSArray<NSNumber *> *> *)sections {
    return @[
        @[@(MRSettingMangaMode), @(MRSettingNovelTheme), @(MRSettingNovelSize), @(MRSettingNovelLineHeight)],
        @[@(MRSettingOPDS), @(MRSettingCopyManga), @(MRSettingVomic)],
        @[@(MRSettingDownloads), @(MRSettingCache)],
    ];
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView {
    return (NSInteger)self.sections.count;
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
    return (NSInteger)self.sections[(NSUInteger)section].count;
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
    return @[@"阅读", @"书源", @"离线与缓存"][(NSUInteger)section];
}

- (NSArray<ComposeAppMangaReadingMode *> *)mangaModes {
    return @[ComposeAppMangaReadingMode.horizontal, ComposeAppMangaReadingMode.vertical, ComposeAppMangaReadingMode.doublePage];
}

- (NSArray<NSString *> *)mangaModeNames {
    return @[@"横向翻页", @"韩漫竖滚", @"双页平铺"];
}

- (NSArray<ComposeAppNovelReaderTheme *> *)novelThemes {
    return @[ComposeAppNovelReaderTheme.paper, ComposeAppNovelReaderTheme.night, ComposeAppNovelReaderTheme.oled, ComposeAppNovelReaderTheme.green];
}

- (NSArray<NSString *> *)novelThemeNames {
    return @[@"米黄", @"夜间", @"OLED", @"护眼绿"];
}

- (NSString *)nameForChoice:(id)choice values:(NSArray *)values names:(NSArray<NSString *> *)names {
    NSUInteger index = choice == nil ? NSNotFound : [values indexOfObject:choice];
    return index == NSNotFound ? nil : names[index];
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
    UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"Setting" forIndexPath:indexPath];
    MRSetting setting = [self.sections[(NSUInteger)indexPath.section][(NSUInteger)indexPath.row] unsignedIntegerValue];
    UIListContentConfiguration *content = [cell defaultContentConfiguration];
    cell.selectionStyle = UITableViewCellSelectionStyleDefault;
    cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
    switch (setting) {
        case MRSettingMangaMode:
            content.text = @"默认漫画模式";
            content.secondaryText = [self nameForChoice:self.state.mangaMode values:self.mangaModes names:self.mangaModeNames];
            break;
        case MRSettingNovelTheme:
            content.text = @"小说主题";
            content.secondaryText = [self nameForChoice:self.state.novelTheme values:self.novelThemes names:self.novelThemeNames];
            break;
        case MRSettingNovelSize:
            content.text = @"小说字号";
            content.secondaryText = [NSString stringWithFormat:@"%d", self.state.novelSize];
            break;
        case MRSettingNovelLineHeight:
            content.text = @"小说行距";
            content.secondaryText = [NSString stringWithFormat:@"%.1f 倍", self.state.novelLineHeight];
            break;
        case MRSettingOPDS:
            content.text = @"OPDS Feed";
            content.secondaryText = self.state.opdsUrl.length == 0 ? @"尚未配置" : self.state.opdsUrl;
            break;
        case MRSettingCopyManga:
            content.text = @"拷贝漫画";
            content.secondaryText = self.state.copyMangaAuthorized ? @"已授权" : @"未授权";
            break;
        case MRSettingVomic:
            content.text = @"vomic漫+";
            content.secondaryText = self.state.vomicSigningIn ? @"登录中" : (self.state.vomicAuthorized ? @"已授权" : @"未授权");
            break;
        case MRSettingDownloads:
            content.text = @"管理离线下载";
            content.secondaryText = self.state.downloading ? @"正在后台缓存" : nil;
            break;
        case MRSettingCache:
            content.text = @"清理全部漫画缓存";
            content.secondaryText = self.state.downloading ? @"等待后台缓存完成" : nil;
            content.textProperties.color = self.state.downloading ? UIColor.tertiaryLabelColor : UIColor.systemRedColor;
            cell.selectionStyle = self.state.downloading ? UITableViewCellSelectionStyleNone : UITableViewCellSelectionStyleDefault;
            break;
    }
    cell.contentConfiguration = content;
    return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
    [tableView deselectRowAtIndexPath:indexPath animated:YES];
    UITableViewCell *cell = [tableView cellForRowAtIndexPath:indexPath];
    ComposeAppNativeSettingsSession *session = self.session;
    MRSetting setting = [self.sections[(NSUInteger)indexPath.section][(NSUInteger)indexPath.row] unsignedIntegerValue];
    switch (setting) {
        case MRSettingMangaMode: {
            [self choose:@"默认漫画模式" values:self.mangaModes names:self.mangaModeNames current:self.state.mangaMode anchor:cell action:^(id choice) {
                [session setMangaModeMode:choice];
            }];
            break;
        }
        case MRSettingNovelTheme: {
            [self choose:@"小说主题" values:self.novelThemes names:self.novelThemeNames current:self.state.novelTheme anchor:cell action:^(id choice) {
                [session setNovelThemeTheme:choice];
            }];
            break;
        }
        case MRSettingNovelSize: {
            [self adjust:@"小说字号" value:[NSString stringWithFormat:@"%d", self.state.novelSize] anchor:cell action:^(BOOL increase) {
                [session changeNovelSizeIncrease:increase];
            }];
            break;
        }
        case MRSettingNovelLineHeight: {
            [self adjust:@"小说行距" value:[NSString stringWithFormat:@"%.1f 倍", self.state.novelLineHeight] anchor:cell action:^(BOOL increase) {
                [session changeNovelLineHeightIncrease:increase];
            }];
            break;
        }
        case MRSettingOPDS: {
            [self editOPDS];
            break;
        }
        case MRSettingCopyManga: {
            [self showAuthorizationForCopyManga:YES anchor:cell];
            break;
        }
        case MRSettingVomic: {
            if (!self.state.vomicSigningIn) {
                [self showAuthorizationForCopyManga:NO anchor:cell];
            }
            break;
        }
        case MRSettingDownloads: {
            self.openDownloads();
            break;
        }
        case MRSettingCache: {
            if (!self.state.downloading) {
                UIAlertController *confirm = [UIAlertController alertControllerWithTitle:@"清理全部漫画缓存？"
                    message:@"将移除已下载章节、图片及章节列表缓存。藏书和阅读进度会保留。" preferredStyle:UIAlertControllerStyleAlert];
                [confirm addAction:[UIAlertAction actionWithTitle:@"清理" style:UIAlertActionStyleDestructive handler:^(UIAlertAction *action) {
                    [session clearCache];
                }]];
                [confirm addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
                [self presentViewController:confirm animated:YES completion:nil];
            }
            break;
        }
    }
}

- (void)presentChoices:(UIAlertController *)alert anchor:(UIView *)anchor {
    [alert addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
    alert.popoverPresentationController.sourceView = anchor ?: self.view;
    alert.popoverPresentationController.sourceRect = (anchor ?: self.view).bounds;
    [self presentViewController:alert animated:YES completion:nil];
}

- (void)choose:(NSString *)title values:(NSArray *)values names:(NSArray<NSString *> *)names current:(id)current
        anchor:(UIView *)anchor action:(void (^)(id))apply {
    UIAlertController *sheet = [UIAlertController alertControllerWithTitle:title
        message:[self nameForChoice:current values:values names:names] preferredStyle:UIAlertControllerStyleActionSheet];
    [names enumerateObjectsUsingBlock:^(NSString *name, NSUInteger index, BOOL *stop) {
        [sheet addAction:[UIAlertAction actionWithTitle:name style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) {
            apply(values[index]);
        }]];
    }];
    [self presentChoices:sheet anchor:anchor];
}

- (void)adjust:(NSString *)title value:(NSString *)value anchor:(UIView *)anchor action:(void (^)(BOOL))apply {
    UIAlertController *sheet = [UIAlertController alertControllerWithTitle:title message:value preferredStyle:UIAlertControllerStyleActionSheet];
    [sheet addAction:[UIAlertAction actionWithTitle:@"增大" style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) { apply(YES); }]];
    [sheet addAction:[UIAlertAction actionWithTitle:@"减小" style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) { apply(NO); }]];
    [self presentChoices:sheet anchor:anchor];
}

- (void)editOPDS {
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"配置 OPDS Feed"
        message:@"填写服务的 Feed URL，留空可以移除配置。" preferredStyle:UIAlertControllerStyleAlert];
    [alert addTextFieldWithConfigurationHandler:^(UITextField *field) {
        field.text = self.state.opdsUrl;
        field.placeholder = @"https://";
        field.keyboardType = UIKeyboardTypeURL;
        field.autocapitalizationType = UITextAutocapitalizationTypeNone;
        field.autocorrectionType = UITextAutocorrectionTypeNo;
    }];
    __weak UIAlertController *weakAlert = alert;
    ComposeAppNativeSettingsSession *session = self.session;
    [alert addAction:[UIAlertAction actionWithTitle:@"保存" style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) {
        [session setOpdsUrlUrl:weakAlert.textFields.firstObject.text ?: @""];
    }]];
    [alert addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
    [self presentViewController:alert animated:YES completion:nil];
}

- (void)showAuthorizationForCopyManga:(BOOL)copyManga anchor:(UIView *)anchor {
    NSString *name = copyManga ? @"拷贝漫画" : @"vomic漫+";
    BOOL authorized = copyManga ? self.state.copyMangaAuthorized : self.state.vomicAuthorized;
    if (!authorized) {
        copyManga ? [self presentCopyMangaLogin] : [self presentVomicLogin];
        return;
    }
    UIAlertController *sheet = [UIAlertController alertControllerWithTitle:name message:@"已授权" preferredStyle:UIAlertControllerStyleActionSheet];
    ComposeAppNativeSettingsSession *session = self.session;
    [sheet addAction:[UIAlertAction actionWithTitle:@"清除授权" style:UIAlertActionStyleDestructive handler:^(UIAlertAction *action) {
        copyManga ? [session clearCopyManga] : [session clearVomic];
    }]];
    [self presentChoices:sheet anchor:anchor];
}

- (void)presentCopyMangaLogin {
    MRCopyMangaLoginViewController *login = [[MRCopyMangaLoginViewController alloc] init];
    login.session = self.session;
    UINavigationController *navigation = [[UINavigationController alloc] initWithRootViewController:login];
    [self presentViewController:navigation animated:YES completion:nil];
}

- (void)presentVomicLogin {
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"登录 vomic漫+" message:nil preferredStyle:UIAlertControllerStyleAlert];
    [alert addTextFieldWithConfigurationHandler:^(UITextField *field) {
        field.placeholder = @"账号 / 邮箱";
        field.textContentType = UITextContentTypeUsername;
        field.autocapitalizationType = UITextAutocapitalizationTypeNone;
        field.autocorrectionType = UITextAutocorrectionTypeNo;
    }];
    [alert addTextFieldWithConfigurationHandler:^(UITextField *field) {
        field.placeholder = @"密码";
        field.secureTextEntry = YES;
        field.textContentType = UITextContentTypePassword;
    }];
    __weak UIAlertController *weakAlert = alert;
    ComposeAppNativeSettingsSession *session = self.session;
    [alert addAction:[UIAlertAction actionWithTitle:@"登录" style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) {
        NSArray<UITextField *> *fields = weakAlert.textFields;
        [session loginVomicIdentity:fields.firstObject.text ?: @"" password:fields.lastObject.text ?: @""];
    }]];
    [alert addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
    [self presentViewController:alert animated:YES completion:nil];
}

@end
