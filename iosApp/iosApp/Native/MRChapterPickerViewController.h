#import <UIKit/UIKit.h>
@import ComposeApp;

NS_ASSUME_NONNULL_BEGIN

@interface MRChapterPickerViewController : UITableViewController
- (instancetype)initWithSelection:(ComposeAppNativeDownloadSelection *)selection
                       completion:(void (^)(NSSet<NSString *> * _Nullable chapterIDs))completion;
@end

NS_ASSUME_NONNULL_END
