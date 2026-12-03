#import "MRShelfViewController.h"

NS_ASSUME_NONNULL_BEGIN

@interface MRHistoryViewController : UITableViewController

- (instancetype)initWithBridge:(ComposeAppNativeReaderBridge *)bridge openBook:(MROpenBookHandler)openBook;

@end

NS_ASSUME_NONNULL_END
