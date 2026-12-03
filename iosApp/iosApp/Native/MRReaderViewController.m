#import "MRReaderViewController.h"

@interface MRReaderChapterList : UITableViewController
@property (nonatomic, copy) NSArray<NSString *> *titles;
@property (nonatomic, assign) NSUInteger selected;
@property (nonatomic, copy) void (^open)(NSUInteger);
@end

@implementation MRReaderChapterList

- (void)viewDidLoad {
    [super viewDidLoad];
    self.title = @"章节目录";
    [self.tableView registerClass:UITableViewCell.class forCellReuseIdentifier:@"Chapter"];
    self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemClose
                                                                                         target:self action:@selector(close)];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    if (self.selected < self.titles.count) {
        [self.tableView scrollToRowAtIndexPath:[NSIndexPath indexPathForRow:(NSInteger)self.selected inSection:0]
                             atScrollPosition:UITableViewScrollPositionMiddle animated:NO];
    }
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
    return (NSInteger)self.titles.count;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)path {
    UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"Chapter" forIndexPath:path];
    UIListContentConfiguration *content = [cell defaultContentConfiguration];
    content.text = self.titles[(NSUInteger)path.row];
    cell.contentConfiguration = content;
    cell.accessoryType = ((NSUInteger)path.row == self.selected) ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
    return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)path {
    void (^open)(NSUInteger) = self.open;
    [self dismissViewControllerAnimated:YES completion:^{ open((NSUInteger)path.row); }];
}

- (void)close {
    [self dismissViewControllerAnimated:YES completion:nil];
}

@end

// 阅读进度滑块：支持点按轨道任意位置立即跳转并顺势拖动，外观在纯黑与浅色主题下均克制清晰。
@interface MRPageSlider : UISlider
@property (nonatomic, assign) BOOL trackingTrack;
@property (nonatomic, readonly) BOOL activelyTracking;
- (void)applyDarkStyle:(BOOL)dark;
@end

static UIImage *MRSliderTrackImage(UIColor *color) {
    CGSize size = CGSizeMake(8.0, 4.0);
    UIGraphicsImageRenderer *renderer = [[UIGraphicsImageRenderer alloc] initWithSize:size];
    UIImage *image = [renderer imageWithActions:^(UIGraphicsImageRendererContext *context) {
        [color setFill];
        [[UIBezierPath bezierPathWithRoundedRect:CGRectMake(0.0, 0.0, size.width, size.height) cornerRadius:2.0] fill];
    }];
    return [image resizableImageWithCapInsets:UIEdgeInsetsMake(0.0, 2.0, 0.0, 2.0)];
}

static UIImage *MRSliderThumbImage(BOOL dark, BOOL highlighted) {
    CGFloat canvas = 24.0;
    CGFloat diameter = highlighted ? 18.0 : 15.0;
    CGFloat origin = (canvas - diameter) / 2.0;
    UIGraphicsImageRenderer *renderer = [[UIGraphicsImageRenderer alloc] initWithSize:CGSizeMake(canvas, canvas)];
    return [renderer imageWithActions:^(UIGraphicsImageRendererContext *context) {
        CGContextRef cg = context.CGContext;
        CGRect circle = CGRectMake(origin, origin, diameter, diameter);
        UIColor *shadow = [UIColor colorWithWhite:0.0 alpha:dark ? 0.50 : 0.24];
        CGContextSetShadowWithColor(cg, CGSizeMake(0.0, 1.0), 3.0, shadow.CGColor);
        [UIColor.whiteColor setFill];
        [[UIBezierPath bezierPathWithOvalInRect:circle] fill];
        if (!dark) {
            CGContextSetShadowWithColor(cg, CGSizeZero, 0.0, NULL);
            [[UIColor colorWithWhite:0.0 alpha:0.14] setStroke];
            UIBezierPath *border = [UIBezierPath bezierPathWithOvalInRect:CGRectInset(circle, 0.25, 0.25)];
            border.lineWidth = 0.5;
            [border stroke];
        }
    }];
}

@implementation MRPageSlider

- (BOOL)activelyTracking {
    return self.isTracking || self.trackingTrack;
}

- (void)applyDarkStyle:(BOOL)dark {
    UIColor *active = dark ? [UIColor colorWithWhite:1.0 alpha:0.92] : [UIColor colorWithWhite:0.12 alpha:0.88];
    UIColor *inactive = dark ? [UIColor colorWithWhite:1.0 alpha:0.22] : [UIColor colorWithWhite:0.0 alpha:0.14];
    [self setMinimumTrackImage:MRSliderTrackImage(active) forState:UIControlStateNormal];
    [self setMaximumTrackImage:MRSliderTrackImage(inactive) forState:UIControlStateNormal];
    [self setThumbImage:MRSliderThumbImage(dark, NO) forState:UIControlStateNormal];
    [self setThumbImage:MRSliderThumbImage(dark, YES) forState:UIControlStateHighlighted];
}

- (CGRect)trackRectForBounds:(CGRect)bounds {
    CGRect rect = [super trackRectForBounds:bounds];
    CGFloat height = 4.0;
    rect.origin.y = floor((CGRectGetHeight(bounds) - height) / 2.0);
    rect.size.height = height;
    return rect;
}

- (BOOL)pointInside:(CGPoint)point withEvent:(UIEvent *)event {
    return CGRectContainsPoint(CGRectInset(self.bounds, -10.0, -10.0), point);
}

- (float)valueForPoint:(CGPoint)point {
    CGRect track = [self trackRectForBounds:self.bounds];
    CGFloat width = CGRectGetWidth(track);
    if (width <= 0.0 || self.maximumValue <= self.minimumValue) {
        return self.minimumValue;
    }
    CGFloat ratio = (point.x - CGRectGetMinX(track)) / width;
    ratio = MAX(0.0, MIN(1.0, ratio));
    if (self.effectiveUserInterfaceLayoutDirection == UIUserInterfaceLayoutDirectionRightToLeft) {
        ratio = 1.0 - ratio;
    }
    return self.minimumValue + (float)ratio * (self.maximumValue - self.minimumValue);
}

- (BOOL)beginTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
    if (!self.enabled || self.maximumValue <= self.minimumValue) {
        return NO;
    }
    CGPoint point = [touch locationInView:self];
    CGRect track = [self trackRectForBounds:self.bounds];
    CGRect thumb = [self thumbRectForBounds:self.bounds trackRect:track value:self.value];
    self.trackingTrack = !CGRectContainsPoint(CGRectInset(thumb, -14.0, -14.0), point);
    if (self.trackingTrack) {
        [self setValue:[self valueForPoint:point] animated:NO];
        [self sendActionsForControlEvents:UIControlEventValueChanged];
        return YES;
    }
    return [super beginTrackingWithTouch:touch withEvent:event];
}

- (BOOL)continueTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
    if (self.trackingTrack) {
        CGPoint point = [touch locationInView:self];
        [self setValue:[self valueForPoint:point] animated:NO];
        [self sendActionsForControlEvents:UIControlEventValueChanged];
        return YES;
    }
    return [super continueTrackingWithTouch:touch withEvent:event];
}

- (void)endTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
    if (self.trackingTrack) {
        if (touch != nil) {
            CGPoint point = [touch locationInView:self];
            [self setValue:[self valueForPoint:point] animated:NO];
            [self sendActionsForControlEvents:UIControlEventValueChanged];
        }
        self.trackingTrack = NO;
        return;
    }
    [super endTrackingWithTouch:touch withEvent:event];
}

- (void)cancelTrackingWithEvent:(UIEvent *)event {
    if (self.trackingTrack) {
        self.trackingTrack = NO;
        return;
    }
    [super cancelTrackingWithEvent:event];
}

@end

@interface MRReaderViewController ()
@property (nonatomic, strong) UIBarButtonItem *closeItem;
@property (nonatomic, strong) UIBarButtonItem *bookmarkItem;
@property (nonatomic, strong) UIBarButtonItem *menuItem;
@property (nonatomic, strong) UIView *bottomChrome;
@property (nonatomic, strong) UIVisualEffectView *bottomBlur;
@property (nonatomic, strong) UIView *bottomTintView;
@property (nonatomic, strong) UIView *bottomSeparator;
@property (nonatomic, strong) UIButton *previousChapterButton;
@property (nonatomic, strong) UIButton *nextChapterButton;
@property (nonatomic, strong) UIButton *positionButton;
@property (nonatomic, strong) UILabel *leadingBoundLabel;
@property (nonatomic, strong) UILabel *trailingBoundLabel;
@property (nonatomic, strong) MRPageSlider *pageSlider;
@property (nonatomic, copy) dispatch_block_t previousChapter;
@property (nonatomic, copy) dispatch_block_t nextChapter;
@property (nonatomic, strong) ComposeAppReaderDeviceControls *deviceControls;
@property (nonatomic, strong) NSNumber *savedBrightness;
@property (nonatomic, weak) UIScreen *brightnessScreen;
@property (nonatomic, strong) NSNumber *savedIdleTimer;
@property (nonatomic, assign) BOOL chromeHidden;
@property (nonatomic, assign) BOOL chromeDark;
@property (nonatomic, strong) UIColor *chromeBarTint;
@property (nonatomic, assign) BOOL scrubbingSlider;
@property (nonatomic, assign) NSInteger lastScrubbedPage;
@property (nonatomic, assign) NSInteger displayedPage;
@property (nonatomic, assign) NSInteger displayedTotal;
@end

@implementation MRReaderViewController

- (void)viewDidLoad {
    [super viewDidLoad];
    self.lastScrubbedPage = NSNotFound;
    self.navigationItem.largeTitleDisplayMode = UINavigationItemLargeTitleDisplayModeNever;
    NSNotificationCenter *notifications = NSNotificationCenter.defaultCenter;
    [notifications addObserver:self selector:@selector(background:) name:UIApplicationDidEnterBackgroundNotification object:nil];
    [notifications addObserver:self selector:@selector(foreground:) name:UIApplicationDidBecomeActiveNotification object:nil];
}

- (void)viewDidLayoutSubviews {
    [super viewDidLayoutSubviews];
    if (self.bottomChrome != nil && self.view.subviews.lastObject != self.bottomChrome) {
        [self.view bringSubviewToFront:self.bottomChrome];
    }
}

- (UIStatusBarStyle)preferredStatusBarStyle {
    return self.chromeDark ? UIStatusBarStyleLightContent : UIStatusBarStyleDarkContent;
}

- (void)installChromeWithClose:(dispatch_block_t)close bookmark:(dispatch_block_t)bookmark {
    self.closeItem = [[UIBarButtonItem alloc] initWithPrimaryAction:[UIAction actionWithTitle:@"关闭阅读器"
        image:[UIImage systemImageNamed:@"xmark"] identifier:nil handler:^(__kindof UIAction *action) { close(); }]];
    self.closeItem.accessibilityLabel = @"关闭阅读器";
    self.bookmarkItem = [[UIBarButtonItem alloc] initWithPrimaryAction:[UIAction actionWithTitle:@"添加书签"
        image:[UIImage systemImageNamed:@"bookmark"] identifier:nil handler:^(__kindof UIAction *action) { bookmark(); }]];
    self.menuItem = [[UIBarButtonItem alloc] initWithImage:[UIImage systemImageNamed:@"ellipsis"]
                                                     menu:[UIMenu menuWithChildren:@[]]];
    self.menuItem.accessibilityLabel = @"阅读选项";
    if (@available(iOS 26.0, *)) {
        self.closeItem.hidesSharedBackground = YES;
        self.bookmarkItem.hidesSharedBackground = YES;
        self.menuItem.hidesSharedBackground = YES;
    }
    self.navigationItem.leftBarButtonItem = self.closeItem;
    self.navigationItem.rightBarButtonItems = @[self.menuItem, self.bookmarkItem];

    [self installBottomChrome];
}

- (void)installBottomChrome {
    if (self.bottomChrome != nil) return;

    UIView *container = [[UIView alloc] initWithFrame:CGRectZero];
    container.translatesAutoresizingMaskIntoConstraints = NO;
    container.hidden = YES;

    UIVisualEffectView *blur = [[UIVisualEffectView alloc] initWithEffect:[UIBlurEffect effectWithStyle:UIBlurEffectStyleSystemChromeMaterialDark]];
    blur.translatesAutoresizingMaskIntoConstraints = NO;
    [container addSubview:blur];

    UIView *tintView = [[UIView alloc] initWithFrame:CGRectZero];
    tintView.translatesAutoresizingMaskIntoConstraints = NO;
    tintView.userInteractionEnabled = NO;
    [container addSubview:tintView];

    UIView *separator = [[UIView alloc] initWithFrame:CGRectZero];
    separator.translatesAutoresizingMaskIntoConstraints = NO;
    separator.userInteractionEnabled = NO;
    [container addSubview:separator];

    UIView *content = [[UIView alloc] initWithFrame:CGRectZero];
    content.translatesAutoresizingMaskIntoConstraints = NO;
    [container addSubview:content];

    UIButton *previousButton = [self makeChapterButtonWithTitle:@"上一章" imageName:@"chevron.backward" imageTrailing:NO action:@selector(previousChapterTapped)];
    previousButton.accessibilityLabel = @"上一章";
    previousButton.hidden = YES;

    UIButton *nextButton = [self makeChapterButtonWithTitle:@"下一章" imageName:@"chevron.forward" imageTrailing:YES action:@selector(nextChapterTapped)];
    nextButton.accessibilityLabel = @"下一章";
    nextButton.hidden = YES;

    UIButtonConfiguration *positionConfig = [UIButtonConfiguration plainButtonConfiguration];
    positionConfig.contentInsets = NSDirectionalEdgeInsetsMake(4.0, 10.0, 4.0, 10.0);
    positionConfig.titleTextAttributesTransformer = ^NSDictionary<NSAttributedStringKey, id> *(NSDictionary<NSAttributedStringKey, id> *incoming) {
        NSMutableDictionary *attributes = [incoming mutableCopy];
        attributes[NSFontAttributeName] = [UIFont monospacedDigitSystemFontOfSize:14.0 weight:UIFontWeightSemibold];
        return attributes;
    };
    UIButton *positionButton = [UIButton buttonWithConfiguration:positionConfig primaryAction:nil];
    positionButton.translatesAutoresizingMaskIntoConstraints = NO;
    [positionButton addTarget:self action:@selector(positionTapped) forControlEvents:UIControlEventTouchUpInside];
    positionButton.enabled = NO;
    UIView *headerRow = [[UIView alloc] initWithFrame:CGRectZero];
    headerRow.translatesAutoresizingMaskIntoConstraints = NO;
    [headerRow addSubview:previousButton];
    [headerRow addSubview:positionButton];
    [headerRow addSubview:nextButton];

    UILabel *leadingLabel = [[UILabel alloc] initWithFrame:CGRectZero];
    leadingLabel.translatesAutoresizingMaskIntoConstraints = NO;
    leadingLabel.font = [UIFont monospacedDigitSystemFontOfSize:12.0 weight:UIFontWeightMedium];
    leadingLabel.textAlignment = NSTextAlignmentRight;
    [leadingLabel setContentHuggingPriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
    [leadingLabel setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];

    UILabel *trailingLabel = [[UILabel alloc] initWithFrame:CGRectZero];
    trailingLabel.translatesAutoresizingMaskIntoConstraints = NO;
    trailingLabel.font = [UIFont monospacedDigitSystemFontOfSize:12.0 weight:UIFontWeightMedium];
    trailingLabel.textAlignment = NSTextAlignmentLeft;
    [trailingLabel setContentHuggingPriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
    [trailingLabel setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];

    MRPageSlider *slider = [[MRPageSlider alloc] initWithFrame:CGRectZero];
    slider.translatesAutoresizingMaskIntoConstraints = NO;
    slider.continuous = YES;
    slider.accessibilityLabel = @"阅读进度";
    slider.accessibilityIdentifier = @"ReaderPageSlider";
    [slider addTarget:self action:@selector(sliderTouchDown:) forControlEvents:UIControlEventTouchDown];
    [slider addTarget:self action:@selector(sliderChanged:) forControlEvents:UIControlEventValueChanged];
    [slider addTarget:self action:@selector(sliderTouchEnded:)
     forControlEvents:UIControlEventTouchUpInside | UIControlEventTouchUpOutside | UIControlEventTouchCancel];

    UIStackView *sliderRow = [[UIStackView alloc] initWithArrangedSubviews:@[leadingLabel, slider, trailingLabel]];
    sliderRow.translatesAutoresizingMaskIntoConstraints = NO;
    sliderRow.axis = UILayoutConstraintAxisHorizontal;
    sliderRow.alignment = UIStackViewAlignmentCenter;
    sliderRow.spacing = 10.0;

    [content addSubview:headerRow];
    [content addSubview:sliderRow];
    [self.view addSubview:container];

    NSLayoutConstraint *maxWidth = [content.widthAnchor constraintLessThanOrEqualToConstant:640.0];
    NSLayoutConstraint *preferredWidth = [content.widthAnchor constraintEqualToAnchor:container.safeAreaLayoutGuide.widthAnchor constant:-32.0];
    preferredWidth.priority = UILayoutPriorityDefaultHigh;
    [NSLayoutConstraint activateConstraints:@[
        [container.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
        [container.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
        [container.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],

        [blur.leadingAnchor constraintEqualToAnchor:container.leadingAnchor],
        [blur.trailingAnchor constraintEqualToAnchor:container.trailingAnchor],
        [blur.topAnchor constraintEqualToAnchor:container.topAnchor],
        [blur.bottomAnchor constraintEqualToAnchor:container.bottomAnchor],

        [tintView.leadingAnchor constraintEqualToAnchor:container.leadingAnchor],
        [tintView.trailingAnchor constraintEqualToAnchor:container.trailingAnchor],
        [tintView.topAnchor constraintEqualToAnchor:container.topAnchor],
        [tintView.bottomAnchor constraintEqualToAnchor:container.bottomAnchor],

        [separator.leadingAnchor constraintEqualToAnchor:container.leadingAnchor],
        [separator.trailingAnchor constraintEqualToAnchor:container.trailingAnchor],
        [separator.topAnchor constraintEqualToAnchor:container.topAnchor],
        [separator.heightAnchor constraintEqualToConstant:0.5],

        [content.centerXAnchor constraintEqualToAnchor:container.safeAreaLayoutGuide.centerXAnchor],
        [content.leadingAnchor constraintGreaterThanOrEqualToAnchor:container.safeAreaLayoutGuide.leadingAnchor constant:16.0],
        [content.trailingAnchor constraintLessThanOrEqualToAnchor:container.safeAreaLayoutGuide.trailingAnchor constant:-16.0],
        maxWidth,
        preferredWidth,
        [content.topAnchor constraintEqualToAnchor:container.topAnchor constant:8.0],
        [content.bottomAnchor constraintEqualToAnchor:container.safeAreaLayoutGuide.bottomAnchor constant:-6.0],

        [headerRow.leadingAnchor constraintEqualToAnchor:content.leadingAnchor],
        [headerRow.trailingAnchor constraintEqualToAnchor:content.trailingAnchor],
        [headerRow.topAnchor constraintEqualToAnchor:content.topAnchor],
        [headerRow.heightAnchor constraintGreaterThanOrEqualToConstant:28.0],

        [previousButton.leadingAnchor constraintEqualToAnchor:headerRow.leadingAnchor],
        [previousButton.centerYAnchor constraintEqualToAnchor:headerRow.centerYAnchor],
        [nextButton.trailingAnchor constraintEqualToAnchor:headerRow.trailingAnchor],
        [nextButton.centerYAnchor constraintEqualToAnchor:headerRow.centerYAnchor],
        [positionButton.centerXAnchor constraintEqualToAnchor:headerRow.centerXAnchor],
        [positionButton.centerYAnchor constraintEqualToAnchor:headerRow.centerYAnchor],
        [positionButton.topAnchor constraintEqualToAnchor:headerRow.topAnchor],
        [positionButton.bottomAnchor constraintEqualToAnchor:headerRow.bottomAnchor],
        [positionButton.leadingAnchor constraintGreaterThanOrEqualToAnchor:previousButton.trailingAnchor constant:8.0],
        [nextButton.leadingAnchor constraintGreaterThanOrEqualToAnchor:positionButton.trailingAnchor constant:8.0],

        [sliderRow.leadingAnchor constraintEqualToAnchor:content.leadingAnchor],
        [sliderRow.trailingAnchor constraintEqualToAnchor:content.trailingAnchor],
        [sliderRow.topAnchor constraintEqualToAnchor:headerRow.bottomAnchor constant:2.0],
        [sliderRow.bottomAnchor constraintEqualToAnchor:content.bottomAnchor],
        [sliderRow.heightAnchor constraintEqualToConstant:36.0],
        [leadingLabel.widthAnchor constraintGreaterThanOrEqualToConstant:22.0],
        [trailingLabel.widthAnchor constraintGreaterThanOrEqualToConstant:22.0],
    ]];

    self.bottomChrome = container;
    self.bottomBlur = blur;
    self.bottomTintView = tintView;
    self.bottomSeparator = separator;
    self.previousChapterButton = previousButton;
    self.nextChapterButton = nextButton;
    self.positionButton = positionButton;
    self.leadingBoundLabel = leadingLabel;
    self.trailingBoundLabel = trailingLabel;
    self.pageSlider = slider;
}

- (UIButton *)makeChapterButtonWithTitle:(NSString *)title imageName:(NSString *)imageName
                           imageTrailing:(BOOL)imageTrailing action:(SEL)action {
    UIButtonConfiguration *configuration = [UIButtonConfiguration plainButtonConfiguration];
    configuration.title = title;
    configuration.image = [UIImage systemImageNamed:imageName
                                  withConfiguration:[UIImageSymbolConfiguration configurationWithPointSize:11.0 weight:UIImageSymbolWeightSemibold]];
    configuration.imagePlacement = imageTrailing ? NSDirectionalRectEdgeTrailing : NSDirectionalRectEdgeLeading;
    configuration.imagePadding = 3.0;
    configuration.contentInsets = NSDirectionalEdgeInsetsMake(4.0, 2.0, 4.0, 2.0);
    configuration.titleTextAttributesTransformer = ^NSDictionary<NSAttributedStringKey, id> *(NSDictionary<NSAttributedStringKey, id> *incoming) {
        NSMutableDictionary *attributes = [incoming mutableCopy];
        attributes[NSFontAttributeName] = [UIFont systemFontOfSize:13.0 weight:UIFontWeightMedium];
        return attributes;
    };
    UIButton *button = [UIButton buttonWithConfiguration:configuration primaryAction:nil];
    button.translatesAutoresizingMaskIntoConstraints = NO;
    [button addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
    return button;
}

- (void)applyChromeDark:(BOOL)dark barTint:(UIColor *)barTint {
    self.chromeDark = dark;
    self.chromeBarTint = barTint;
    UIUserInterfaceStyle style = dark ? UIUserInterfaceStyleDark : UIUserInterfaceStyleLight;
    self.overrideUserInterfaceStyle = style;
    self.navigationController.overrideUserInterfaceStyle = style;
    [self setNeedsStatusBarAppearanceUpdate];

    UIColor *foreground = dark ? [UIColor colorWithWhite:1.0 alpha:0.94] : [UIColor colorWithWhite:0.12 alpha:0.94];
    UIColor *secondary = dark ? [UIColor colorWithWhite:1.0 alpha:0.68] : [UIColor colorWithWhite:0.12 alpha:0.65];
    UIColor *muted = dark ? [UIColor colorWithWhite:1.0 alpha:0.46] : [UIColor colorWithWhite:0.12 alpha:0.46];
    UIColor *hairline = dark ? [UIColor colorWithWhite:1.0 alpha:0.12] : [UIColor colorWithWhite:0.0 alpha:0.10];
    UIColor *surfaceTint = dark
        ? [UIColor colorWithRed:0.07 green:0.07 blue:0.08 alpha:0.74]
        : [(barTint ?: UIColor.systemBackgroundColor) colorWithAlphaComponent:0.80];
    UIBlurEffect *blurEffect = [UIBlurEffect effectWithStyle:dark ? UIBlurEffectStyleSystemChromeMaterialDark : UIBlurEffectStyleSystemChromeMaterialLight];

    UINavigationBarAppearance *appearance = [[UINavigationBarAppearance alloc] init];
    [appearance configureWithTransparentBackground];
    appearance.backgroundEffect = blurEffect;
    appearance.backgroundColor = surfaceTint;
    appearance.shadowColor = hairline;
    appearance.titleTextAttributes = @{ NSForegroundColorAttributeName: foreground };
    self.navigationItem.standardAppearance = appearance;
    self.navigationItem.compactAppearance = appearance;
    self.navigationItem.scrollEdgeAppearance = appearance;
    self.navigationController.navigationBar.tintColor = foreground;

    self.bottomBlur.effect = blurEffect;
    self.bottomTintView.backgroundColor = surfaceTint;
    self.bottomSeparator.backgroundColor = hairline;
    self.positionButton.tintColor = foreground;
    self.previousChapterButton.tintColor = secondary;
    self.nextChapterButton.tintColor = secondary;
    self.leadingBoundLabel.textColor = muted;
    self.trailingBoundLabel.textColor = muted;
    [self.pageSlider applyDarkStyle:dark];
}

- (void)setControlsMenu:(UIMenu *)menu {
    self.menuItem.menu = menu;
}

- (void)updateBookmark:(BOOL)bookmarked enabled:(BOOL)enabled {
    self.bookmarkItem.image = [UIImage systemImageNamed:bookmarked ? @"bookmark.fill" : @"bookmark"];
    self.bookmarkItem.accessibilityLabel = bookmarked ? @"移除书签" : @"添加书签";
    self.bookmarkItem.enabled = enabled;
}

- (void)updatePosition:(NSInteger)index
                 total:(NSInteger)total
              reversed:(BOOL)reversed
           hasChapters:(BOOL)hasChapters
       previousChapter:(dispatch_block_t)previousChapter
           nextChapter:(dispatch_block_t)nextChapter {
    self.displayedTotal = total;
    self.previousChapter = previousChapter;
    self.nextChapter = nextChapter;

    BOOL visible = total > 0;
    self.bottomChrome.hidden = !visible;
    self.previousChapterButton.hidden = !hasChapters;
    self.nextChapterButton.hidden = !hasChapters;
    self.previousChapterButton.enabled = previousChapter != nil;
    self.nextChapterButton.enabled = nextChapter != nil;
    self.previousChapterButton.alpha = previousChapter != nil ? 1.0 : 0.32;
    self.nextChapterButton.alpha = nextChapter != nil ? 1.0 : 0.32;

    self.pageSlider.semanticContentAttribute = reversed
        ? UISemanticContentAttributeForceRightToLeft
        : UISemanticContentAttributeForceLeftToRight;
    NSString *firstText = visible ? @"1" : @"";
    NSString *lastText = visible ? [NSString stringWithFormat:@"%ld", (long)total] : @"";
    self.leadingBoundLabel.text = reversed ? lastText : firstText;
    self.trailingBoundLabel.text = reversed ? firstText : lastText;

    if (!self.scrubbingSlider) {
        NSInteger clamped = visible ? MAX(0, MIN(index, total - 1)) : 0;
        self.displayedPage = clamped;
        self.lastScrubbedPage = clamped;
        self.pageSlider.minimumValue = 0.0f;
        self.pageSlider.maximumValue = total > 1 ? (float)(total - 1) : 1.0f;
        self.pageSlider.enabled = total > 1;
        self.pageSlider.alpha = total > 1 ? 1.0 : 0.35;
        self.pageSlider.value = total > 1 ? (float)clamped : 1.0f;
        [self refreshPositionReadoutForPage:clamped total:total];
    }
}

- (void)refreshPositionReadoutForPage:(NSInteger)page total:(NSInteger)total {
    NSString *title = total > 0 ? [NSString stringWithFormat:@"%ld / %ld", (long)page + 1, (long)total] : @"";
    NSString *accessibility = total > 0 ? [NSString stringWithFormat:@"第 %ld 页，共 %ld 页", (long)page + 1, (long)total] : nil;
    UIButtonConfiguration *config = self.positionButton.configuration;
    config.title = title;
    [UIView performWithoutAnimation:^{
        self.positionButton.configuration = config;
        [self.positionButton layoutIfNeeded];
    }];
    self.positionButton.enabled = total > 1;
    self.positionButton.accessibilityLabel = accessibility;
    self.pageSlider.accessibilityValue = accessibility;
}

- (NSInteger)sliderTargetPage {
    if (self.displayedTotal <= 1) return 0;
    NSInteger rounded = (NSInteger)lroundf(self.pageSlider.value);
    return MAX(0, MIN(rounded, self.displayedTotal - 1));
}

- (void)sliderTouchDown:(MRPageSlider *)slider {
    self.scrubbingSlider = YES;
    self.lastScrubbedPage = self.displayedPage;
}

- (void)sliderChanged:(MRPageSlider *)slider {
    if (self.displayedTotal <= 1) return;
    NSInteger target = [self sliderTargetPage];
    self.displayedPage = target;
    [self refreshPositionReadoutForPage:target total:self.displayedTotal];
    if (slider.activelyTracking) {
        self.scrubbingSlider = YES;
        if (target != self.lastScrubbedPage) {
            self.lastScrubbedPage = target;
            [self previewPage:target];
        }
    } else {
        self.lastScrubbedPage = target;
        [self jumpToPage:target];
    }
}

- (void)sliderTouchEnded:(MRPageSlider *)slider {
    if (self.displayedTotal <= 1) {
        self.scrubbingSlider = NO;
        return;
    }
    NSInteger target = [self sliderTargetPage];
    self.scrubbingSlider = NO;
    self.lastScrubbedPage = target;
    self.displayedPage = target;
    slider.value = (float)target;
    [self refreshPositionReadoutForPage:target total:self.displayedTotal];
    [self jumpToPage:target];
}

- (void)positionTapped {
    NSInteger total = self.displayedTotal;
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"跳转页码"
        message:[NSString stringWithFormat:@"输入 1 至 %ld 的页码", (long)total] preferredStyle:UIAlertControllerStyleAlert];
    [alert addTextFieldWithConfigurationHandler:^(UITextField *field) {
        field.keyboardType = UIKeyboardTypeNumberPad;
        field.placeholder = [NSString stringWithFormat:@"%ld", (long)self.displayedPage + 1];
    }];
    __weak UIAlertController *weakAlert = alert;
    __weak typeof(self) weakSelf = self;
    [alert addAction:[UIAlertAction actionWithTitle:@"跳转" style:UIAlertActionStyleDefault handler:^(UIAlertAction *action) {
        NSString *text = weakAlert.textFields.firstObject.text;
        NSScanner *scanner = text.length > 0 ? [NSScanner scannerWithString:text] : nil;
        NSInteger requested = 0;
        if ([scanner scanInteger:&requested] && scanner.isAtEnd && requested >= 1 && requested <= total) {
            [weakSelf jumpToPage:requested - 1];
        }
    }]];
    [alert addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
    [self presentViewController:alert animated:YES completion:nil];
}

- (void)previewPage:(NSInteger)page {
}

- (void)jumpToPage:(NSInteger)page {
}

- (void)previousChapterTapped {
    if (self.previousChapter != nil) self.previousChapter();
}

- (void)nextChapterTapped {
    if (self.nextChapter != nil) self.nextChapter();
}
- (void)showChapterTitles:(NSArray<NSString *> *)titles selected:(NSUInteger)selected open:(void (^)(NSUInteger))open {
    MRReaderChapterList *list = [[MRReaderChapterList alloc] initWithStyle:UITableViewStyleInsetGrouped];
    list.titles = titles;
    list.selected = selected;
    list.open = open;
    UINavigationController *navigation = [[UINavigationController alloc] initWithRootViewController:list];
    navigation.modalPresentationStyle = UIModalPresentationPageSheet;
    [self presentViewController:navigation animated:YES completion:nil];
}

- (void)showLoading:(BOOL)loading error:(NSString *)error retry:(dispatch_block_t)retry {
    if (error.length > 0) {
        UIContentUnavailableConfiguration *configuration = [UIContentUnavailableConfiguration emptyConfiguration];
        configuration.image = [UIImage systemImageNamed:@"book.closed"];
        configuration.text = @"无法打开正文";
        configuration.secondaryText = error;
        configuration.button = [UIButtonConfiguration borderedButtonConfiguration];
        configuration.button.title = @"重试";
        configuration.buttonProperties.primaryAction = [UIAction actionWithHandler:^(__kindof UIAction *action) { retry(); }];
        self.contentUnavailableConfiguration = configuration;
    } else {
        self.contentUnavailableConfiguration = loading ? [UIContentUnavailableConfiguration loadingConfiguration] : nil;
    }
}

- (void)viewWillAppear:(BOOL)animated {
    [super viewWillAppear:animated];
    [self.navigationController setToolbarHidden:YES animated:NO];
    [self.navigationController setNavigationBarHidden:self.chromeHidden animated:NO];
    [self applyChromeDark:self.chromeDark barTint:self.chromeBarTint];
    [self applyBottomChromeVisibilityAnimated:NO];
    if (self.bottomChrome != nil) {
        [self.view bringSubviewToFront:self.bottomChrome];
    }
    [self applyDeviceControls:self.deviceControls];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    [self applyDeviceControls:self.deviceControls];
}

- (void)viewWillDisappear:(BOOL)animated {
    [super viewWillDisappear:animated];
    [self restoreDeviceControls];
}

- (void)applyDeviceControls:(ComposeAppReaderDeviceControls *)controls {
    self.deviceControls = controls;
    UIScreen *screen = self.view.window.windowScene.screen;
    if (controls == nil || screen == nil || UIApplication.sharedApplication.applicationState == UIApplicationStateBackground) {
        return;
    }
    UIApplication *app = UIApplication.sharedApplication;
    if (self.savedIdleTimer == nil) {
        self.savedIdleTimer = @(app.isIdleTimerDisabled);
    }
    app.idleTimerDisabled = controls.keepScreenOn;
    if (controls.brightnessOverrideEnabled) {
        if (self.savedBrightness == nil) {
            self.savedBrightness = @(screen.brightness);
            self.brightnessScreen = screen;
        }
        screen.brightness = controls.brightness;
    } else if (self.savedBrightness != nil) {
        self.brightnessScreen.brightness = self.savedBrightness.doubleValue;
        self.savedBrightness = nil;
    }
}

- (void)restoreDeviceControls {
    if (self.savedBrightness != nil) {
        self.brightnessScreen.brightness = self.savedBrightness.doubleValue;
        self.savedBrightness = nil;
    }
    if (self.savedIdleTimer != nil) {
        UIApplication.sharedApplication.idleTimerDisabled = self.savedIdleTimer.boolValue;
        self.savedIdleTimer = nil;
    }
}

- (void)background:(NSNotification *)notification {
    [self appDidEnterBackground];
    [self restoreDeviceControls];
}

- (void)foreground:(NSNotification *)notification {
    if (self.view.window != nil && self.presentedViewController == nil) {
        [self applyDeviceControls:self.deviceControls];
    }
}

- (void)appDidEnterBackground {
}

- (void)toggleChrome {
    self.chromeHidden = !self.chromeHidden;
    [self.navigationController setNavigationBarHidden:self.chromeHidden animated:YES];
    [self applyBottomChromeVisibilityAnimated:YES];
}

- (void)applyBottomChromeVisibilityAnimated:(BOOL)animated {
    if (self.bottomChrome == nil) return;
    BOOL hidden = self.chromeHidden;
    self.bottomChrome.userInteractionEnabled = !hidden;
    CGFloat offset = UIAccessibilityIsReduceMotionEnabled() ? 0.0 : MAX(88.0, CGRectGetHeight(self.bottomChrome.bounds));
    CGAffineTransform targetTransform = hidden ? CGAffineTransformMakeTranslation(0.0, offset) : CGAffineTransformIdentity;
    CGFloat targetAlpha = hidden ? 0.0 : 1.0;
    if (!animated) {
        self.bottomChrome.transform = targetTransform;
        self.bottomChrome.alpha = targetAlpha;
        return;
    }
    [UIView animateWithDuration:0.24 delay:0.0 options:UIViewAnimationOptionCurveEaseInOut | UIViewAnimationOptionBeginFromCurrentState animations:^{
        self.bottomChrome.transform = targetTransform;
        self.bottomChrome.alpha = targetAlpha;
    } completion:nil];
}

- (UIMenu *)deviceMenuWithControls:(ComposeAppReaderDeviceControls *)controls setAwake:(void (^)(BOOL))setAwake
                  setBrightness:(void (^)(float))setBrightness resetBrightness:(dispatch_block_t)resetBrightness {
    BOOL awake = controls.keepScreenOn;
    float brightness = controls.brightnessOverrideEnabled ? controls.brightness : (float)self.view.window.windowScene.screen.brightness;
    UIAction *keepAwake = [UIAction actionWithTitle:@"屏幕常亮" image:[UIImage systemImageNamed:@"light.max"] identifier:nil
        handler:^(__kindof UIAction *action) { setAwake(!awake); }];
    keepAwake.state = awake ? UIMenuElementStateOn : UIMenuElementStateOff;
    UIAction *brighter = [UIAction actionWithTitle:@"提高亮度" image:nil identifier:nil
        handler:^(__kindof UIAction *action) { setBrightness(MIN(1.0f, brightness + 0.1f)); }];
    UIAction *darker = [UIAction actionWithTitle:@"降低亮度" image:nil identifier:nil
        handler:^(__kindof UIAction *action) { setBrightness(MAX(0.05f, brightness - 0.1f)); }];
    UIAction *system = [UIAction actionWithTitle:@"跟随系统亮度" image:nil identifier:nil
        handler:^(__kindof UIAction *action) { resetBrightness(); }];
    system.state = controls.brightnessOverrideEnabled ? UIMenuElementStateOff : UIMenuElementStateOn;
    return [UIMenu menuWithTitle:@"设备控制" children:@[keepAwake, brighter, darker, system]];
}

@end
