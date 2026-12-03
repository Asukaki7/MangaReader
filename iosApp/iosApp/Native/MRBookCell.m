#import "MRBookCell.h"
@import ImageIO;

@interface MRBookCell ()
@property (nonatomic, strong) UIView *cover;
@property (nonatomic, strong) UIImageView *placeholder;
@property (nonatomic, strong) UIImageView *coverImage;
@property (nonatomic, strong) UILabel *bookTitle;
@property (nonatomic, strong) UILabel *bookDetail;
@property (nonatomic, strong) NSURLSessionDataTask *coverTask;
@property (nonatomic, assign) NSUInteger coverGeneration;
@end

@implementation MRBookCell

- (instancetype)initWithFrame:(CGRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        [self setUpViews];
    }
    return self;
}

- (void)setUpViews {
    self.cover = [[UIView alloc] init];
    self.cover.backgroundColor = UIColor.secondarySystemGroupedBackgroundColor;
    self.cover.layer.cornerRadius = 14;
    self.cover.layer.cornerCurve = kCACornerCurveContinuous;
    self.cover.clipsToBounds = YES;

    self.placeholder = [[UIImageView alloc] init];
    self.placeholder.preferredSymbolConfiguration = [UIImageSymbolConfiguration configurationWithPointSize:30
                                                                                                       weight:UIImageSymbolWeightLight];
    self.placeholder.tintColor = UIColor.tertiaryLabelColor;
    self.placeholder.contentMode = UIViewContentModeCenter;
    self.coverImage = [[UIImageView alloc] init];
    self.coverImage.contentMode = UIViewContentModeScaleAspectFit;
    self.placeholder.translatesAutoresizingMaskIntoConstraints = NO;
    self.coverImage.translatesAutoresizingMaskIntoConstraints = NO;
    [self.cover addSubview:self.placeholder];
    [self.cover addSubview:self.coverImage];
    [NSLayoutConstraint activateConstraints:@[
        [self.placeholder.centerXAnchor constraintEqualToAnchor:self.cover.centerXAnchor],
        [self.placeholder.centerYAnchor constraintEqualToAnchor:self.cover.centerYAnchor],
        [self.coverImage.leadingAnchor constraintEqualToAnchor:self.cover.leadingAnchor],
        [self.coverImage.trailingAnchor constraintEqualToAnchor:self.cover.trailingAnchor],
        [self.coverImage.topAnchor constraintEqualToAnchor:self.cover.topAnchor],
        [self.coverImage.bottomAnchor constraintEqualToAnchor:self.cover.bottomAnchor],
    ]];

    self.bookTitle = [[UILabel alloc] init];
    self.bookTitle.font = [UIFont preferredFontForTextStyle:UIFontTextStyleHeadline];
    self.bookTitle.adjustsFontForContentSizeCategory = YES;
    self.bookTitle.numberOfLines = 2;

    self.bookDetail = [[UILabel alloc] init];
    self.bookDetail.font = [UIFont preferredFontForTextStyle:UIFontTextStyleCaption1];
    self.bookDetail.adjustsFontForContentSizeCategory = YES;

    UIStackView *stack = [[UIStackView alloc] initWithArrangedSubviews:@[self.cover, self.bookTitle, self.bookDetail]];
    stack.axis = UILayoutConstraintAxisVertical;
    stack.spacing = 4;
    [stack setCustomSpacing:8 afterView:self.cover];
    stack.translatesAutoresizingMaskIntoConstraints = NO;
    [self.contentView addSubview:stack];
    [NSLayoutConstraint activateConstraints:@[
        [stack.leadingAnchor constraintEqualToAnchor:self.contentView.leadingAnchor],
        [stack.trailingAnchor constraintEqualToAnchor:self.contentView.trailingAnchor],
        [stack.topAnchor constraintEqualToAnchor:self.contentView.topAnchor],
        [stack.bottomAnchor constraintLessThanOrEqualToAnchor:self.contentView.bottomAnchor],
        [self.cover.heightAnchor constraintEqualToAnchor:self.cover.widthAnchor multiplier:1.32],
    ]];
    self.isAccessibilityElement = YES;
    self.accessibilityTraits = UIAccessibilityTraitButton;
}

- (void)prepareForReuse {
    [super prepareForReuse];
    [self resetCoverRequest];
}

- (void)dealloc {
    [self.coverTask cancel];
}

- (void)resetCoverRequest {
    [self.coverTask cancel];
    self.coverTask = nil;
    self.coverGeneration += 1;
    self.coverImage.image = nil;
    self.placeholder.hidden = NO;
}

- (void)configureWithItem:(ComposeAppNativeShelfItem *)item coverURL:(NSURL *)coverURL cache:(NSCache<NSURL *, UIImage *> *)cache {
    BOOL isNovel = item.kind == ComposeAppNativeReaderKind.novel;
    NSString *progress = item.currentPage > 0
        ? [NSString stringWithFormat:@"读到第 %ld 页", (long)item.currentPage + 1]
        : (isNovel ? @"小说" : @"漫画");
    BOOL hasUpdate = item.latestChapterTitle.length > 0;
    NSString *detail = hasUpdate ? [@"更新 · " stringByAppendingString:item.latestChapterTitle] : progress;
    [self configureWithTitle:item.title detail:detail isNovel:isNovel highlighted:hasUpdate coverURL:coverURL cache:cache];
    if (hasUpdate) {
        self.accessibilityValue = [NSString stringWithFormat:@"%@，%@", progress, detail];
    }
}

- (void)configureWithTitle:(NSString *)title
                    detail:(NSString *)detail
                   isNovel:(BOOL)isNovel
               highlighted:(BOOL)highlighted
                  coverURL:(NSURL *)coverURL
                     cache:(NSCache<NSURL *, UIImage *> *)cache {
    [self resetCoverRequest];
    self.placeholder.image = [UIImage systemImageNamed:isNovel ? @"text.book.closed" : @"book.closed"];
    self.bookTitle.text = title;
    self.bookDetail.text = detail;
    self.bookDetail.textColor = highlighted ? self.tintColor : UIColor.secondaryLabelColor;
    self.accessibilityLabel = title;
    self.accessibilityValue = detail;

    if (coverURL == nil) {
        return;
    }
    UIImage *cached = [cache objectForKey:coverURL];
    if (cached != nil) {
        self.coverImage.image = cached;
        self.placeholder.hidden = YES;
        return;
    }

    NSUInteger generation = self.coverGeneration;
    __weak typeof(self) weakSelf = self;
    void (^decodeAndDisplay)(NSData *) = ^(NSData *data) {
        UIImage *image = MRDownsampleCover(data);
        if (image == nil) {
            return;
        }
        [cache setObject:image forKey:coverURL cost:CGImageGetWidth(image.CGImage) * CGImageGetHeight(image.CGImage) * 4];
        dispatch_async(dispatch_get_main_queue(), ^{
            __strong typeof(weakSelf) self = weakSelf;
            // 滚动复用时，晚到的封面必须留给原条目。
            if (self != nil && self.coverGeneration == generation) {
                self.coverImage.image = image;
                self.placeholder.hidden = YES;
            }
        });
    };

    if (coverURL.isFileURL) {
        dispatch_async(dispatch_get_global_queue(QOS_CLASS_UTILITY, 0), ^{
            decodeAndDisplay([NSData dataWithContentsOfURL:coverURL options:NSDataReadingMappedIfSafe error:nil]);
        });
    } else {
        self.coverTask = [NSURLSession.sharedSession dataTaskWithURL:coverURL completionHandler:^(NSData *data, NSURLResponse *response, NSError *error) {
            if (error == nil && [response isKindOfClass:NSHTTPURLResponse.class] &&
                ((NSHTTPURLResponse *)response).statusCode == 200) {
                decodeAndDisplay(data);
            }
        }];
        [self.coverTask resume];
    }
}

+ (CGSize)itemSizeForCollectionView:(UICollectionView *)collectionView spacing:(CGFloat)spacing {
    CGFloat width = MAX(1.0, CGRectGetWidth(collectionView.layoutMarginsGuide.layoutFrame));
    BOOL accessibility = UIContentSizeCategoryIsAccessibilityCategory(collectionView.traitCollection.preferredContentSizeCategory);
    CGFloat minimum = accessibility ? 210.0 : 132.0;
    CGFloat columns = MAX(1.0, MIN(6.0, floor((width + spacing) / (minimum + spacing))));
    CGFloat itemWidth = floor((width - (columns - 1.0) * spacing) / columns);
    UIFont *title = [UIFont preferredFontForTextStyle:UIFontTextStyleHeadline];
    UIFont *detail = [UIFont preferredFontForTextStyle:UIFontTextStyleCaption1];
    return CGSizeMake(itemWidth, ceil(itemWidth * 1.32 + title.lineHeight * 2.0 + detail.lineHeight + 12.0));
}

static UIImage *MRDownsampleCover(NSData *data) {
    if (data.length == 0) {
        return nil;
    }
    CGImageSourceRef source = CGImageSourceCreateWithData((__bridge CFDataRef)data, NULL);
    if (source == NULL) {
        return nil;
    }
    NSDictionary *options = @{
        (__bridge NSString *)kCGImageSourceCreateThumbnailFromImageAlways: @YES,
        (__bridge NSString *)kCGImageSourceCreateThumbnailWithTransform: @YES,
        (__bridge NSString *)kCGImageSourceShouldCacheImmediately: @YES,
        (__bridge NSString *)kCGImageSourceThumbnailMaxPixelSize: @640,
    };
    CGImageRef thumbnail = CGImageSourceCreateThumbnailAtIndex(source, 0, (__bridge CFDictionaryRef)options);
    CFRelease(source);
    if (thumbnail == NULL) {
        return nil;
    }
    UIImage *image = [UIImage imageWithCGImage:thumbnail];
    CGImageRelease(thumbnail);
    return image;
}

@end
