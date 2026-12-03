#import "MRRootTabBarController.h"
#import "MRHistoryViewController.h"
#import "MRShelfViewController.h"

@interface MRRootTabBarController ()
@property (nonatomic, strong) ComposeAppNativeReaderBridge *bridge;
@end

@implementation MRRootTabBarController

- (void)viewDidLoad {
    [super viewDidLoad];

    self.bridge = [[ComposeAppNativeReaderBridge alloc] init];
    self.mode = UITabBarControllerModeTabSidebar;

    __weak typeof(self) weakSelf = self;
    MROpenBookHandler openBook = ^(NSString *bookID, BOOL isNovel) {
        [weakSelf openBook:bookID isNovel:isNovel];
    };
    dispatch_block_t openDownloads = ^{
        [weakSelf openDownloads];
    };

    self.tabs = @[
        [[UITab alloc] initWithTitle:@"书架" image:[UIImage systemImageNamed:@"books.vertical"]
                          identifier:@"shelf" viewControllerProvider:^UIViewController *(UITab *tab) {
            MRShelfViewController *shelf = [[MRShelfViewController alloc] initWithBridge:weakSelf.bridge
                                                                              openBook:openBook
                                                                         openDownloads:openDownloads
                                                                           manageShelf:^{
                [weakSelf openShelfManagement];
            }];
            return [weakSelf navigationWithRoot:shelf title:tab.title];
        }],
        [[UITab alloc] initWithTitle:@"发现" image:[UIImage systemImageNamed:@"safari"]
                          identifier:@"discovery" viewControllerProvider:^UIViewController *(UITab *tab) {
            UIViewController *content = [ComposeAppNativeComposeScreens.shared discoveryOnOpenManga:^(NSString *bookID) {
                openBook(bookID, NO);
            } onOpenNovel:^(NSString *bookID) {
                openBook(bookID, YES);
            }];
            return [weakSelf navigationWithRoot:content title:tab.title];
        }],
        [[UITab alloc] initWithTitle:@"历史" image:[UIImage systemImageNamed:@"clock"]
                          identifier:@"history" viewControllerProvider:^UIViewController *(UITab *tab) {
            MRHistoryViewController *history = [[MRHistoryViewController alloc] initWithBridge:weakSelf.bridge
                                                                                      openBook:openBook];
            return [weakSelf navigationWithRoot:history title:tab.title];
        }],
        [[UITab alloc] initWithTitle:@"设置" image:[UIImage systemImageNamed:@"gearshape"]
                          identifier:@"settings" viewControllerProvider:^UIViewController *(UITab *tab) {
            UIViewController *content = [ComposeAppNativeComposeScreens.shared settingsOnOpenDownloads:openDownloads];
            return [weakSelf navigationWithRoot:content title:tab.title];
        }],
    ];
}

- (UINavigationController *)navigationWithRoot:(UIViewController *)root title:(NSString *)title {
    root.title = title;
    UINavigationController *navigation = [[UINavigationController alloc] initWithRootViewController:root];
    navigation.navigationBar.prefersLargeTitles = YES;
    return navigation;
}

- (UINavigationController *)currentNavigation {
    UIViewController *selected = self.selectedTab.viewController;
    return [selected isKindOfClass:UINavigationController.class] ? (UINavigationController *)selected : nil;
}

- (void)openBook:(NSString *)bookID isNovel:(BOOL)isNovel {
    if (self.presentedViewController != nil) {
        return;
    }

    __weak typeof(self) weakSelf = self;
    dispatch_block_t closeReader = ^{
        [weakSelf dismissViewControllerAnimated:YES completion:nil];
    };
    UIViewController *reader = isNovel
        ? [ComposeAppNativeComposeScreens.shared novelBookId:bookID onClose:closeReader]
        : [ComposeAppNativeComposeScreens.shared mangaBookId:bookID onClose:closeReader];
    // 过渡期由原阅读器保存进度后关闭，避免交互式下拉绕过原有退出逻辑。
    reader.modalPresentationStyle = UIModalPresentationFullScreen;
    [self presentViewController:reader animated:YES completion:nil];
}

- (void)openShelfManagement {
    __weak typeof(self) weakSelf = self;
    UIViewController *content = [ComposeAppNativeComposeScreens.shared manageShelfOnOpenManga:^(NSString *bookID) {
        [weakSelf openBook:bookID isNovel:NO];
    } onOpenNovel:^(NSString *bookID) {
        [weakSelf openBook:bookID isNovel:YES];
    } onOpenDownloads:^{
        [weakSelf openDownloads];
    }];
    [self pushContent:content title:@"管理书架"];
}

- (void)openDownloads {
    [self pushContent:[ComposeAppNativeComposeScreens.shared downloads] title:@"离线下载"];
}

- (void)pushContent:(UIViewController *)content title:(NSString *)title {
    content.title = title;
    content.navigationItem.largeTitleDisplayMode = UINavigationItemLargeTitleDisplayModeNever;
    content.hidesBottomBarWhenPushed = YES;
    [self.currentNavigation pushViewController:content animated:YES];
}

@end
