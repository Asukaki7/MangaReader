#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

@interface MRSettingsViewController : UITableViewController
- (instancetype)initWithOpenDownloads:(dispatch_block_t)openDownloads;
@end

NS_ASSUME_NONNULL_END
