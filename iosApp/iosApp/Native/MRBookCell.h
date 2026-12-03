#import <UIKit/UIKit.h>
@import ComposeApp;

NS_ASSUME_NONNULL_BEGIN

@interface MRBookCell : UICollectionViewCell

- (void)configureWithItem:(ComposeAppNativeShelfItem *)item
                 coverURL:(nullable NSURL *)coverURL
                    cache:(NSCache<NSURL *, UIImage *> *)cache;

- (void)configureWithTitle:(NSString *)title
                    detail:(nullable NSString *)detail
                   isNovel:(BOOL)isNovel
               highlighted:(BOOL)highlighted
                  coverURL:(nullable NSURL *)coverURL
                     cache:(NSCache<NSURL *, UIImage *> *)cache;

+ (CGSize)itemSizeForCollectionView:(UICollectionView *)collectionView
                           spacing:(CGFloat)spacing;

@end

NS_ASSUME_NONNULL_END
