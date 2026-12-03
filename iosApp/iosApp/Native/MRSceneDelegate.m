#import "MRSceneDelegate.h"
#import "MRRootTabBarController.h"
@import ComposeApp;

@implementation MRSceneDelegate

- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session options:(UISceneConnectionOptions *)connectionOptions {
    if ([scene isKindOfClass:UIWindowScene.class]) {
        [self connectWindowToScene:(UIWindowScene *)scene];
    }
}

- (void)connectWindowToScene:(UIWindowScene *)scene {
    if (self.window != nil) {
        return;
    }

    self.window = [[UIWindow alloc] initWithWindowScene:scene];
#if DEBUG
    // 两套入口共享同一个 App 容器，便于验证同一份数据和复现界面差异。
    if ([NSProcessInfo.processInfo.arguments containsObject:@"--compose-ui"]) {
        self.window.rootViewController = [ComposeAppMainViewControllerKt MainViewController];
    } else
#endif
    {
        self.window.rootViewController = [[MRRootTabBarController alloc] init];
    }
    [self.window makeKeyAndVisible];
}

@end
