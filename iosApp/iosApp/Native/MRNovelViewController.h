#import "MRReaderViewController.h"

NS_ASSUME_NONNULL_BEGIN

@interface MRNovelViewController : MRReaderViewController
- (instancetype)initWithBookID:(NSString *)bookID close:(dispatch_block_t)close;
@end

NS_ASSUME_NONNULL_END
