#import <UIKit/UIKit.h>
@import ComposeApp;

NS_ASSUME_NONNULL_BEGIN

@interface MRReaderViewController : UIViewController

- (void)installChromeWithClose:(dispatch_block_t)close bookmark:(dispatch_block_t)bookmark;
- (void)applyChromeDark:(BOOL)dark barTint:(nullable UIColor *)barTint;
- (void)setControlsMenu:(UIMenu *)menu;
- (void)updateBookmark:(BOOL)bookmarked enabled:(BOOL)enabled;
- (void)updatePosition:(NSInteger)index
                 total:(NSInteger)total
              reversed:(BOOL)reversed
           hasChapters:(BOOL)hasChapters
       previousChapter:(nullable dispatch_block_t)previousChapter
           nextChapter:(nullable dispatch_block_t)nextChapter;
- (void)previewPage:(NSInteger)page;
- (void)jumpToPage:(NSInteger)page;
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
