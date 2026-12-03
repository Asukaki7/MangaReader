#import "MRChapterPickerViewController.h"

@interface MRChapterPickerViewController ()
@property (nonatomic, strong) ComposeAppNativeDownloadSelection *selection;
@property (nonatomic, strong) NSMutableSet<NSString *> *selectedIDs;
@property (nonatomic, copy) void (^completion)(NSSet<NSString *> *);
@property (nonatomic, strong) UIBarButtonItem *downloadItem;
@end

@implementation MRChapterPickerViewController

- (instancetype)initWithSelection:(ComposeAppNativeDownloadSelection *)selection completion:(void (^)(NSSet<NSString *> *))completion {
    self = [super initWithStyle:UITableViewStyleInsetGrouped];
    if (self) {
        _selection = selection;
        _completion = [completion copy];
        _selectedIDs = [NSMutableSet set];
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.title = @"选择缓存章节";
    [self.tableView registerClass:UITableViewCell.class forCellReuseIdentifier:@"Chapter"];
    self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemCancel target:self action:@selector(cancel)];
    self.downloadItem = [[UIBarButtonItem alloc] initWithTitle:@"开始缓存" style:UIBarButtonItemStylePlain target:self action:@selector(confirm)];
    UIBarButtonItem *all = [[UIBarButtonItem alloc] initWithTitle:@"全选" style:UIBarButtonItemStylePlain target:self action:@selector(selectAll)];
    self.navigationItem.rightBarButtonItems = @[self.downloadItem, all];
    [self updateButtons];
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
    return self.selection.title;
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
    return (NSInteger)self.selection.chapters.count;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)path {
    ComposeAppChapterEntity *chapter = self.selection.chapters[(NSUInteger)path.row];
    BOOL cached = [self.selection.cachedIds containsObject:chapter.id];
    BOOL selected = [self.selectedIDs containsObject:chapter.id];
    UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"Chapter" forIndexPath:path];
    UIListContentConfiguration *content = [cell defaultContentConfiguration];
    content.text = chapter.title;
    content.secondaryText = cached ? @"已缓存" : nil;
    cell.accessibilityTraits = selected ? UIAccessibilityTraitSelected : (cached ? UIAccessibilityTraitNotEnabled : UIAccessibilityTraitButton);
    cell.contentConfiguration = content;
    cell.accessoryType = selected ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
    cell.selectionStyle = cached ? UITableViewCellSelectionStyleNone : UITableViewCellSelectionStyleDefault;
    return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)path {
    [tableView deselectRowAtIndexPath:path animated:YES];
    NSString *chapterID = self.selection.chapters[(NSUInteger)path.row].id;
    if ([self.selection.cachedIds containsObject:chapterID]) {
        return;
    }
    if ([self.selectedIDs containsObject:chapterID]) {
        [self.selectedIDs removeObject:chapterID];
    } else {
        [self.selectedIDs addObject:chapterID];
    }
    [tableView reloadRowsAtIndexPaths:@[path] withRowAnimation:UITableViewRowAnimationNone];
    [self updateButtons];
}

- (void)selectAll {
    NSMutableSet<NSString *> *eligible = [NSMutableSet set];
    for (ComposeAppChapterEntity *chapter in self.selection.chapters) {
        if (![self.selection.cachedIds containsObject:chapter.id]) {
            [eligible addObject:chapter.id];
        }
    }
    self.selectedIDs = [eligible isEqualToSet:self.selectedIDs] ? [NSMutableSet set] : eligible;
    [self.tableView reloadData];
    [self updateButtons];
}

- (void)updateButtons {
    self.downloadItem.enabled = self.selectedIDs.count > 0;
    self.downloadItem.title = self.downloadItem.enabled
        ? [NSString stringWithFormat:@"缓存 %lu 章", (unsigned long)self.selectedIDs.count] : @"开始缓存";
}

- (void)cancel {
    [self finishWithIDs:nil];
}

- (void)confirm {
    if (self.selectedIDs.count > 0) {
        [self finishWithIDs:[self.selectedIDs copy]];
    }
}

- (void)finishWithIDs:(NSSet<NSString *> *)chapterIDs {
    void (^completion)(NSSet<NSString *> *) = self.completion;
    [self dismissViewControllerAnimated:YES completion:^{ completion(chapterIDs); }];
}

@end
