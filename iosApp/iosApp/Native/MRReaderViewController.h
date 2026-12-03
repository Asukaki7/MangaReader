#import <UIKit/UIKit.h>
@import ComposeApp;

NS_ASSUME_NONNULL_BEGIN

@interface MRReaderViewController : UIViewController

- (void)installChromeWithClose:(dispatch_block_t)close bookmark:(dispatch_block_t)bookmark;
- (void)setControlsMenu:(UIMenu *)menu;
- (void)updateBookmark:(BOOL)bookmarked enabled:(BOOL)enabled;
- (void)updatePosition:(NSInteger)index total:(NSInteger)total previous:(nullable dispatch_block_t)previous
                  next:(nullable dispatch_block_t)next;
- (void)jumpToPage:(NSInteger)page;
- (void)pageTurnFeedback;
- (void)showChapterTitles:(NSArray<NSString *> *)titles selected:(NSUInteger)selected open:(void (^)(NSUInteger index))open;
- (void)showLoading:(BOOL)loading error:(nullable NSString *)error retry:(dispatch_block_t)retry;
- (void)applyDeviceControls:(ComposeAppReaderDeviceControls *)controls;
- (UIMenu *)deviceMenuWithControls:(ComposeAppReaderDeviceControls *)controls
                       setAwake:(void (^)(BOOL))setAwake
                  setBrightness:(void (^)(float))setBrightness
                resetBrightness:(dispatch_block_t)resetBrightness;
- (void)toggleChrome;
- (void)appDidEnterBackground;
@end

NS_ASSUME_NONNULL_END
