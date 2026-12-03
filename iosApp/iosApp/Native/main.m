#import "MRSceneDelegate.h"
#import "MRBookFileBackend.h"

@interface MRAppDelegate : UIResponder <UIApplicationDelegate>
@end

@implementation MRAppDelegate

- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary<UIApplicationLaunchOptionsKey, id> *)launchOptions {
    [ComposeAppFileVault_iosKt installNativeFileBackendBackend:[[MRBookFileBackend alloc] init]];
    [NSNotificationCenter.defaultCenter addObserver:self
                                          selector:@selector(restoreLegacyScene:)
                                              name:UISceneWillConnectNotification
                                            object:nil];
    return YES;
}

- (void)restoreLegacyScene:(NSNotification *)notification {
    UIWindowScene *scene = notification.object;
    if (![scene isKindOfClass:UIWindowScene.class] ||
        ![scene.session.role isEqualToString:UIWindowSceneSessionRoleApplication] ||
        [scene.delegate isKindOfClass:MRSceneDelegate.class]) {
        return;
    }

    // 覆盖升级时，UIKit 可以恢复旧 SwiftUI 会话，其中的 delegate 仍指向旧入口。
    MRSceneDelegate *delegate = [[MRSceneDelegate alloc] init];
    scene.delegate = delegate;
    [delegate connectWindowToScene:scene];
}

@end

int main(int argc, char *argv[]) {
    @autoreleasepool {
        return UIApplicationMain(argc, argv, nil, NSStringFromClass(MRAppDelegate.class));
    }
}
