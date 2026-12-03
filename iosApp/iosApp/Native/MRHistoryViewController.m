#import "MRHistoryViewController.h"

@interface MRHistoryViewController ()
@property (nonatomic, strong) ComposeAppNativeReaderBridge *bridge;
@property (nonatomic, copy) MROpenBookHandler openBook;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, copy) NSArray<ComposeAppNativeHistoryItem *> *entries;
@property (nonatomic, strong) NSDateFormatter *dateFormatter;
@end

@implementation MRHistoryViewController

- (instancetype)initWithBridge:(ComposeAppNativeReaderBridge *)bridge openBook:(MROpenBookHandler)openBook {
    self = [super initWithStyle:UITableViewStyleInsetGrouped];
    if (self) {
        _bridge = bridge;
        _openBook = [openBook copy];
        _entries = @[];
        _dateFormatter = [[NSDateFormatter alloc] init];
        _dateFormatter.dateStyle = NSDateFormatterMediumStyle;
        _dateFormatter.timeStyle = NSDateFormatterShortStyle;
        _dateFormatter.doesRelativeDateFormatting = YES;
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    [self.tableView registerClass:UITableViewCell.class forCellReuseIdentifier:@"ReadingEntry"];
    [self loadHistory];
}

- (void)dealloc {
    [self.observation cancel];
}

- (void)loadHistory {
    [self.observation cancel];
    self.contentUnavailableConfiguration = [UIContentUnavailableConfiguration loadingConfiguration];

    __weak typeof(self) weakSelf = self;
    self.observation = [self.bridge observeHistoryOnResult:^(NSArray<ComposeAppNativeHistoryItem *> *entries, NSString *error) {
        [weakSelf showEntries:entries error:error];
    }];
}

- (void)showEntries:(NSArray<ComposeAppNativeHistoryItem *> *)entries error:(NSString *)error {
    self.entries = entries ?: @[];
    [self.tableView reloadData];

    if (self.entries.count != 0) {
        self.contentUnavailableConfiguration = nil;
        return;
    }

    UIContentUnavailableConfiguration *configuration = [UIContentUnavailableConfiguration emptyConfiguration];
    configuration.image = [UIImage systemImageNamed:@"clock"];
    configuration.text = error == nil ? @"暂无阅读记录" : @"无法读取历史";
    configuration.secondaryText = error ?: @"从书架打开作品后，阅读记录会出现在这里。";
    if (error != nil) {
        configuration.button = [UIButtonConfiguration borderedButtonConfiguration];
        configuration.button.title = @"重试";
        __weak typeof(self) weakSelf = self;
        configuration.buttonProperties.primaryAction = [UIAction actionWithHandler:^(__kindof UIAction *action) {
            [weakSelf loadHistory];
        }];
    }
    self.contentUnavailableConfiguration = configuration;
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
    return (NSInteger)self.entries.count;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
    UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"ReadingEntry" forIndexPath:indexPath];
    ComposeAppNativeHistoryItem *entry = self.entries[(NSUInteger)indexPath.row];
    BOOL isNovel = entry.kind == ComposeAppNativeReaderKind.novel;
    NSDate *date = [NSDate dateWithTimeIntervalSince1970:(NSTimeInterval)entry.endedAtMillis / 1000.0];
    long startPage = (long)entry.startPage + 1;
    long endPage = (long)entry.endPage + 1;
    NSString *pages = startPage == endPage
        ? [NSString stringWithFormat:@"第 %ld 页", endPage]
        : [NSString stringWithFormat:@"第 %ld–%ld 页", startPage, endPage];

    UIListContentConfiguration *content = [cell defaultContentConfiguration];
    content.text = entry.title;
    content.secondaryText = [NSString stringWithFormat:@"%@ · %@", [self.dateFormatter stringFromDate:date], pages];
    content.image = [UIImage systemImageNamed:isNovel ? @"text.book.closed" : @"book.closed"];
    content.imageProperties.tintColor = self.view.tintColor;
    cell.contentConfiguration = content;
    cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
    return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
    [tableView deselectRowAtIndexPath:indexPath animated:YES];
    ComposeAppNativeHistoryItem *entry = self.entries[(NSUInteger)indexPath.row];
    self.openBook(entry.bookId, entry.kind == ComposeAppNativeReaderKind.novel);
}

@end
