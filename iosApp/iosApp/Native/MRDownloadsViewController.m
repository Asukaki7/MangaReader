#import "MRDownloadsViewController.h"
@import ComposeApp;

@interface MRDownloadsViewController ()
@property (nonatomic, strong) ComposeAppNativeDownloadsSession *session;
@property (nonatomic, strong) ComposeAppNativeReaderObservation *observation;
@property (nonatomic, strong) ComposeAppNativeDownloadsState *state;
@end

@implementation MRDownloadsViewController

- (instancetype)init {
    return [super initWithStyle:UITableViewStyleInsetGrouped];
}

- (void)viewDidLoad {
    [super viewDidLoad];
    [self.tableView registerClass:UITableViewCell.class forCellReuseIdentifier:@"Download"];
    self.session = [[ComposeAppNativeDownloadsSession alloc] init];
    __weak typeof(self) weakSelf = self;
    self.observation = [self.session observeCallback:^(ComposeAppNativeDownloadsState *state) {
        [weakSelf applyState:state];
    }];
}

- (void)dealloc {
    [self.observation cancel];
    [self.session close];
}

- (void)applyState:(ComposeAppNativeDownloadsState *)state {
    self.state = state;
    [self.tableView reloadData];
    if (state.books.count == 0 && !self.hasTaskSection) {
        UIContentUnavailableConfiguration *empty = [UIContentUnavailableConfiguration emptyConfiguration];
        empty.image = [UIImage systemImageNamed:@"arrow.down.circle"];
        empty.text = @"还没有主动下载的漫画";
        empty.secondaryText = @"在书架长按在线漫画可选择离线缓存。";
        self.contentUnavailableConfiguration = empty;
    } else {
        self.contentUnavailableConfiguration = nil;
    }
    if (state.message.length > 0 && self.view.window != nil && self.presentedViewController == nil) {
        [self.session clearMessage];
        UIAlertController *alert = [UIAlertController alertControllerWithTitle:nil message:state.message preferredStyle:UIAlertControllerStyleAlert];
        [alert addAction:[UIAlertAction actionWithTitle:@"好" style:UIAlertActionStyleDefault handler:nil]];
        [self presentViewController:alert animated:YES completion:nil];
    }
}

- (BOOL)hasTaskSection {
    return self.state.task != nil && self.state.task.status != ComposeAppMangaDownloadStatus.succeeded;
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView {
    return (NSInteger)self.state.books.count + (self.hasTaskSection ? 1 : 0);
}

- (ComposeAppDownloadedMangaBook *)bookInSection:(NSInteger)section {
    return self.state.books[(NSUInteger)(section - (self.hasTaskSection ? 1 : 0))];
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
    return self.hasTaskSection && section == 0 ? @"下载任务" : [self bookInSection:section].title;
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
    if (self.hasTaskSection && section == 0) {
        return 1;
    }
    return (NSInteger)[self bookInSection:section].chapters.count + 1;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)path {
    UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"Download" forIndexPath:path];
    UIListContentConfiguration *content = [cell defaultContentConfiguration];
    cell.accessoryView = nil;
    cell.selectionStyle = UITableViewCellSelectionStyleNone;
    if (self.hasTaskSection && path.section == 0) {
        ComposeAppMangaDownloadTaskState *task = self.state.task;
        content.text = task.bookTitle;
        if (task.isRunning) {
            NSString *progress = [NSString stringWithFormat:@"章节 %d/%d", task.completedChapters, task.totalChapters];
            if (task.totalPages > 0) {
                progress = [progress stringByAppendingFormat:@" · 页面 %d/%d", task.completedPages, task.totalPages];
            }
            if (task.currentChapterTitle.length > 0) {
                progress = [progress stringByAppendingFormat:@" · %@", task.currentChapterTitle];
            }
            content.secondaryText = progress;
            UIActivityIndicatorView *indicator = [[UIActivityIndicatorView alloc] initWithActivityIndicatorStyle:UIActivityIndicatorViewStyleMedium];
            [indicator startAnimating];
            cell.accessoryView = indicator;
        } else {
            content.secondaryText = task.errorMessage ?: @"下载失败";
        }
    } else {
        ComposeAppDownloadedMangaBook *book = [self bookInSection:path.section];
        if (path.row == (NSInteger)book.chapters.count) {
            content.text = @"删除整本缓存";
            content.textProperties.color = UIColor.systemRedColor;
            cell.selectionStyle = UITableViewCellSelectionStyleDefault;
        } else {
            ComposeAppDownloadedMangaChapter *chapter = book.chapters[(NSUInteger)path.row];
            content.text = chapter.title;
            content.secondaryText = [NSString stringWithFormat:@"%d 页", chapter.pageCount];
        }
    }
    cell.contentConfiguration = content;
    return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)path {
    [tableView deselectRowAtIndexPath:path animated:YES];
    if (self.state.deleting || (self.hasTaskSection && path.section == 0)) {
        return;
    }
    ComposeAppDownloadedMangaBook *book = [self bookInSection:path.section];
    if (path.row != (NSInteger)book.chapters.count) {
        return;
    }
    NSString *bookID = book.bookId;
    ComposeAppNativeDownloadsSession *session = self.session;
    UIAlertController *confirm = [UIAlertController alertControllerWithTitle:@"删除整本缓存？"
        message:book.title preferredStyle:UIAlertControllerStyleAlert];
    [confirm addAction:[UIAlertAction actionWithTitle:@"删除" style:UIAlertActionStyleDestructive handler:^(UIAlertAction *action) {
        [session deleteBookBookId:bookID];
    }]];
    [confirm addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:nil]];
    [self presentViewController:confirm animated:YES completion:nil];
}

- (UISwipeActionsConfiguration *)tableView:(UITableView *)tableView trailingSwipeActionsConfigurationForRowAtIndexPath:(NSIndexPath *)path {
    if (self.state.deleting || (self.hasTaskSection && path.section == 0)) {
        return nil;
    }
    ComposeAppDownloadedMangaBook *book = [self bookInSection:path.section];
    if (path.row >= (NSInteger)book.chapters.count) {
        return nil;
    }
    NSString *bookID = book.bookId;
    NSString *chapterID = book.chapters[(NSUInteger)path.row].chapterId;
    ComposeAppNativeDownloadsSession *session = self.session;
    UIContextualAction *delete = [UIContextualAction contextualActionWithStyle:UIContextualActionStyleDestructive title:@"删除缓存"
        handler:^(UIContextualAction *action, UIView *sourceView, void (^completion)(BOOL)) {
            [session deleteChapterBookId:bookID chapterId:chapterID];
            completion(YES);
        }];
    UISwipeActionsConfiguration *configuration = [UISwipeActionsConfiguration configurationWithActions:@[delete]];
    configuration.performsFirstActionWithFullSwipe = NO;
    return configuration;
}

@end
