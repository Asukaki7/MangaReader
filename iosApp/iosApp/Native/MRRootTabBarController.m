#import "MRRootTabBarController.h"
#import "MRHistoryViewController.h"
#import "MRDiscoveryViewController.h"
#import "MRDownloadsViewController.h"
#import "MRSettingsViewController.h"
#import "MRMangaViewController.h"
#import "MRNovelViewController.h"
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
                                                                         openDownloads:openDownloads];
            return [weakSelf navigationWithRoot:shelf title:tab.title];
        }],
        [[UITab alloc] initWithTitle:@"发现" image:[UIImage systemImageNamed:@"safari"]
                          identifier:@"discovery" viewControllerProvider:^UIViewController *(UITab *tab) {
            UIViewController *content = [[MRDiscoveryViewController alloc] initWithOpenBook:openBook];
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
            UIViewController *content = [[MRSettingsViewController alloc] initWithOpenDownloads:openDownloads];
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
        ? [[MRNovelViewController alloc] initWithBookID:bookID close:closeReader]
        : [[MRMangaViewController alloc] initWithBookID:bookID close:closeReader];
    UINavigationController *navigation = [[UINavigationController alloc] initWithRootViewController:reader];
    navigation.modalPresentationStyle = UIModalPresentationFullScreen;
    [self presentViewController:navigation animated:YES completion:nil];
}

- (void)openDownloads {
    [self pushContent:[[MRDownloadsViewController alloc] init] title:@"离线下载"];
}

- (void)pushContent:(UIViewController *)content title:(NSString *)title {
    content.title = title;
    content.navigationItem.largeTitleDisplayMode = UINavigationItemLargeTitleDisplayModeNever;
    content.hidesBottomBarWhenPushed = YES;
    [self.currentNavigation pushViewController:content animated:YES];
}

@end
