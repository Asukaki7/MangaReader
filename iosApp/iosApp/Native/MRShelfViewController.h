#import <UIKit/UIKit.h>
@import ComposeApp;

NS_ASSUME_NONNULL_BEGIN

typedef void (^MROpenBookHandler)(NSString *bookID, BOOL isNovel);

@interface MRShelfViewController : UICollectionViewController

- (instancetype)initWithBridge:(ComposeAppNativeReaderBridge *)bridge
                      openBook:(MROpenBookHandler)openBook
                 openDownloads:(dispatch_block_t)openDownloads
                   manageShelf:(dispatch_block_t)manageShelf;

@end

NS_ASSUME_NONNULL_END
