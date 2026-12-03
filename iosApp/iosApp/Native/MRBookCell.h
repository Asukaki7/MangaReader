#import <UIKit/UIKit.h>
@import ComposeApp;

NS_ASSUME_NONNULL_BEGIN

@interface MRBookCell : UICollectionViewCell

- (void)configureWithItem:(ComposeAppNativeShelfItem *)item
                 coverURL:(nullable NSURL *)coverURL
                    cache:(NSCache<NSURL *, UIImage *> *)cache;

@end

NS_ASSUME_NONNULL_END
