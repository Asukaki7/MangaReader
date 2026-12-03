#import "MRReaderViewController.h"

@interface MRReaderChapterList : UITableViewController
@property (nonatomic, copy) NSArray<NSString *> *titles;
@property (nonatomic, assign) NSUInteger selected;
@property (nonatomic, copy) void (^open)(NSUInteger);
@end

@implementation MRReaderChapterList

- (void)viewDidLoad {
    [super viewDidLoad];
    self.title = @"章节目录";
    [self.tableView registerClass:UITableViewCell.class forCellReuseIdentifier:@"Chapter"];
    self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemClose
                                                                                         target:self action:@selector(close)];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    if (self.selected < self.titles.count) {
        [self.tableView scrollToRowAtIndexPath:[NSIndexPath indexPathForRow:(NSInteger)self.selected inSection:0]
                             atScrollPosition:UITableViewScrollPositionMiddle animated:NO];
    }
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
    return (NSInteger)self.titles.count;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)path {
    UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"Chapter" forIndexPath:path];
    UIListContentConfiguration *content = [cell defaultContentConfiguration];
    content.text = self.titles[(NSUInteger)path.row];
    cell.contentConfiguration = content;
    cell.accessoryType = ((NSUInteger)path.row == self.selected) ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
    return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)path {
    void (^open)(NSUInteger) = self.open;
    [self dismissViewControllerAnimated:YES completion:^{ open((NSUInteger)path.row); }];
}

- (void)close {
    [self dismissViewControllerAnimated:YES completion:nil];
}

@end

@interface MRReaderViewController ()
@property (nonatomic, strong) UIBarButtonItem *bookmarkItem;
@property (nonatomic, strong) UIBarButtonItem *menuItem;
@property (nonatomic, strong) UIBarButtonItem *positionItem;
@property (nonatomic, strong) UIBarButtonItem *previousItem;
@property (nonatomic, strong) UIBarButtonItem *nextItem;
@property (nonatomic, copy) dispatch_block_t previous;
@property (nonatomic, copy) dispatch_block_t next;
@property (nonatomic, strong) ComposeAppReaderDeviceControls *deviceControls;
@property (nonatomic, strong) NSNumber *savedBrightness;
@property (nonatomic, weak) UIScreen *brightnessScreen;
@property (nonatomic, strong) NSNumber *savedIdleTimer;
@property (nonatomic, assign) BOOL chromeHidden;
@property (nonatomic, assign) NSInteger displayedPage;
@property (nonatomic, assign) NSInteger displayedTotal;
@end

@implementation MRReaderViewController

- (void)viewDidLoad {
    [super viewDidLoad];
    self.navigationItem.largeTitleDisplayMode = UINavigationItemLargeTitleDisplayModeNever;
    NSNotificationCenter *notifications = NSNotificationCenter.defaultCenter;
    [notifications addObserver:self selector:@selector(background:) name:UIApplicationDidEnterBackgroundNotification object:nil];
    [notifications addObserver:self selector:@selector(foreground:) name:UIApplicationDidBecomeActiveNotification object:nil];
}

- (void)installChromeWithClose:(dispatch_block_t)close bookmark:(dispatch_block_t)bookmark {
    self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemClose
        primaryAction:[UIAction actionWithHandler:^(__kindof UIAction *action) { close(); }] menu:nil];
    self.navigationItem.leftBarButtonItem.accessibilityLabel = @"关闭阅读器";
    self.bookmarkItem = [[UIBarButtonItem alloc] initWithPrimaryAction:[UIAction actionWithTitle:@"添加书签"
        image:[UIImage systemImageNamed:@"bookmark"] identifier:nil handler:^(__kindof UIAction *action) { bookmark(); }]];
    self.menuItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"ellipsis"]
                                                     menu:[UIMenu menuWithChildren:@[]]];
    self.menuItem.accessibilityLabel = @"阅读选项";
    self.navigationItem.rightBarButtonItems = @[self.menuItem, self.bookmarkItem];

    self.previousItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"chevron.backward"]
                                                        style:UIBarButtonItemStylePlain target:self action:@selector(previousTapped)];
    self.previousItem.accessibilityLabel = @"上一页";
    self.nextItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"chevron.forward"]
                                                    style:UIBarButtonItemStylePlain target:self action:@selector(nextTapped)];
    self.nextItem.accessibilityLabel = @"下一页";
    self.positionItem = [[UIBarButtonItem alloc] initWithTitle:@"" style:UIBarButtonItemStylePlain target:self action:@selector(positionTapped)];
    self.positionItem.enabled = NO;
    self.toolbarItems = @[self.previousItem, [UIBarButtonItem flexibleSpaceItem], self.positionItem,
                          [UIBarButtonItem flexibleSpaceItem], self.nextItem];
}

- (void)setControlsMenu:(UIMenu *)menu {
    self.menuItem.menu = menu;
}

- (void)updateBookmark:(BOOL)bookmarked enabled:(BOOL)enabled {
    self.bookmarkItem.image = [UIImage systemImageNamed:bookmarked ? @"bookmark.fill" : @"bookmark"];
    self.bookmarkItem.accessibilityLabel = bookmarked ? @"移除书签" : @"添加书签";
    self.bookmarkItem.enabled = enabled;
}

- (void)updatePosition:(NSInteger)index total:(NSInteger)total previous:(dispatch_block_t)previous next:(dispatch_block_t)next {
    self.displayedPage = index;
    self.displayedTotal = total;
    self.positionItem.enabled = total > 1;
    self.previous = previous;
    self.next = next;
    self.previousItem.enabled = previous != nil;
    self.nextItem.enabled = next != nil;
    self.positionItem.title = total > 0 ? [NSString stringWithFormat:@"%ld / %ld", (long)index + 1, (long)total] : @"";
    self.positionItem.accessibilityLabel = total > 0 ? [NSString stringWithFormat:@"第 %ld 页，共 %ld 页", (long)index + 1, (long)total] : nil;
}

- (void)positionTapped {
    NSInteger total = self.displayedTotal;
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"跳转页码"
        message:[NSString stringWithFormat:@"输入 1 至 %ld 的页码", (long)total] preferredStyle:UIAlertControllerStyleAlert];
    [alert addTextFieldWithConfigurationHandler:^(UITextField *field) {
        field.keyboardType = UIKeyboardTypeNumberPad;
        field.placeholder = [NSString stringWithFormat:@"%ld", (long)self.displayedPage + 1];
    }];
    __weak UIAlertController *weakAlert = alert;
    __weak typeof(self) weakSelf = self;
    [alert addAction:[UIAlertAction actionWithTitle:@"跳转" style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) {
        NSString *text = weakAlert.textFields.firstObject.text;
        NSScanner *scanner = text.length > 0 ? [NSScanner scannerWithString:text] : nil;
        NSInteger requested = 0;
        if ([scanner scanInteger:&requested] && scanner.isAtEnd && requested >= 1 && requested <= total) {
            [weakSelf jumpToPage:requested - 1];
        }
    }]];
    [alert addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
    [self presentViewController:alert animated:YES completion:nil];
}

- (void)jumpToPage:(NSInteger)page {
}

- (void)pageTurnFeedback {
    UISelectionFeedbackGenerator *feedback = [UISelectionFeedbackGenerator feedbackGeneratorForView:self.view];
    [feedback selectionChanged];
}

- (void)previousTapped {
    if (self.previous != nil) self.previous();
}

- (void)nextTapped {
    if (self.next != nil) self.next();
}

- (void)showChapterTitles:(NSArray<NSString *> *)titles selected:(NSUInteger)selected open:(void (^)(NSUInteger))open {
    MRReaderChapterList *list = [[MRReaderChapterList alloc] initWithStyle:UITableViewStyleInsetGrouped];
    list.titles = titles;
    list.selected = selected;
    list.open = open;
    UINavigationController *navigation = [[UINavigationController alloc] initWithRootViewController:list];
    navigation.modalPresentationStyle = UIModalPresentationPageSheet;
    [self presentViewController:navigation animated:YES completion:nil];
}

- (void)showLoading:(BOOL)loading error:(NSString *)error retry:(dispatch_block_t)retry {
    if (error.length > 0) {
        UIContentUnavailableConfiguration *configuration = [UIContentUnavailableConfiguration emptyConfiguration];
        configuration.image = [UIImage systemImageNamed:@"book.closed"];
        configuration.text = @"无法打开正文";
        configuration.secondaryText = error;
        configuration.button = [UIButtonConfiguration borderedButtonConfiguration];
        configuration.button.title = @"重试";
        configuration.buttonProperties.primaryAction = [UIAction actionWithHandler:^(__kindof UIAction *action) { retry(); }];
        self.contentUnavailableConfiguration = configuration;
    } else {
        self.contentUnavailableConfiguration = loading ? [UIContentUnavailableConfiguration loadingConfiguration] : nil;
    }
}

- (void)viewWillAppear:(BOOL)animated {
    [super viewWillAppear:animated];
    [self.navigationController setToolbarHidden:self.chromeHidden animated:NO];
    [self applyDeviceControls:self.deviceControls];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    [self applyDeviceControls:self.deviceControls];
}

- (void)viewWillDisappear:(BOOL)animated {
    [super viewWillDisappear:animated];
    [self restoreDeviceControls];
}

- (void)applyDeviceControls:(ComposeAppReaderDeviceControls *)controls {
    self.deviceControls = controls;
    UIScreen *screen = self.view.window.windowScene.screen;
    if (controls == nil || screen == nil || UIApplication.sharedApplication.applicationState == UIApplicationStateBackground) {
        return;
    }
    UIApplication *app = UIApplication.sharedApplication;
    if (self.savedIdleTimer == nil) {
        self.savedIdleTimer = @(app.isIdleTimerDisabled);
    }
    app.idleTimerDisabled = controls.keepScreenOn;
    if (controls.brightnessOverrideEnabled) {
        if (self.savedBrightness == nil) {
            self.savedBrightness = @(screen.brightness);
            self.brightnessScreen = screen;
        }
        screen.brightness = controls.brightness;
    } else if (self.savedBrightness != nil) {
        self.brightnessScreen.brightness = self.savedBrightness.doubleValue;
        self.savedBrightness = nil;
    }
}

- (void)restoreDeviceControls {
    if (self.savedBrightness != nil) {
        self.brightnessScreen.brightness = self.savedBrightness.doubleValue;
        self.savedBrightness = nil;
    }
    if (self.savedIdleTimer != nil) {
        UIApplication.sharedApplication.idleTimerDisabled = self.savedIdleTimer.boolValue;
        self.savedIdleTimer = nil;
    }
}

- (void)background:(NSNotification *)notification {
    [self appDidEnterBackground];
    [self restoreDeviceControls];
}

- (void)foreground:(NSNotification *)notification {
    if (self.view.window != nil && self.presentedViewController == nil) {
        [self applyDeviceControls:self.deviceControls];
    }
}

- (void)appDidEnterBackground {
}

- (void)toggleChrome {
    self.chromeHidden = !self.chromeHidden;
    [self.navigationController setNavigationBarHidden:self.chromeHidden animated:YES];
    [self.navigationController setToolbarHidden:self.chromeHidden animated:YES];
}

- (UIMenu *)deviceMenuWithControls:(ComposeAppReaderDeviceControls *)controls setAwake:(void (^)(BOOL))setAwake
                  setBrightness:(void (^)(float))setBrightness resetBrightness:(dispatch_block_t)resetBrightness {
    BOOL awake = controls.keepScreenOn;
    float brightness = controls.brightnessOverrideEnabled ? controls.brightness : (float)self.view.window.windowScene.screen.brightness;
    UIAction *keepAwake = [UIAction actionWithTitle:@"屏幕常亮" image:[UIImage systemImageNamed:@"light.max"] identifier:nil
        handler:^(__kindof UIAction *action) { setAwake(!awake); }];
    keepAwake.state = awake ? UIMenuElementStateOn : UIMenuElementStateOff;
    UIAction *brighter = [UIAction actionWithTitle:@"提高亮度" image:nil identifier:nil
        handler:^(__kindof UIAction *action) { setBrightness(MIN(1.0f, brightness + 0.1f)); }];
    UIAction *darker = [UIAction actionWithTitle:@"降低亮度" image:nil identifier:nil
        handler:^(__kindof UIAction *action) { setBrightness(MAX(0.05f, brightness - 0.1f)); }];
    UIAction *system = [UIAction actionWithTitle:@"跟随系统亮度" image:nil identifier:nil
        handler:^(__kindof UIAction *action) { resetBrightness(); }];
    system.state = controls.brightnessOverrideEnabled ? UIMenuElementStateOff : UIMenuElementStateOn;
    return [UIMenu menuWithTitle:@"设备控制" children:@[keepAwake, brighter, darker, system]];
}

@end
