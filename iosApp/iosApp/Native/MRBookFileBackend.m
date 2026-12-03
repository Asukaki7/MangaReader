#import "MRBookFileBackend.h"

@interface MRBookFileBackend ()
@property (nonatomic, strong, readonly) NSURL *booksDirectory;
@end

@implementation MRBookFileBackend

- (instancetype)init {
    self = [super init];
    if (self) {
        NSURL *documents = [NSFileManager.defaultManager URLsForDirectory:NSDocumentDirectory inDomains:NSUserDomainMask].firstObject;
        _booksDirectory = [[documents URLByAppendingPathComponent:@"books" isDirectory:YES] URLByResolvingSymlinksInPath];
    }
    return self;
}

- (NSURL *)destinationForPath:(NSString *)path {
    if (self.booksDirectory == nil || path.length == 0 || [path hasPrefix:@"/"]) {
        return nil;
    }
    for (NSString *component in [path componentsSeparatedByString:@"/"]) {
        if (component.length == 0 || [component isEqualToString:@"."] || [component isEqualToString:@".."]) {
            return nil;
        }
    }
    NSURL *url = [[self.booksDirectory URLByAppendingPathComponent:path] URLByResolvingSymlinksInPath];
    NSString *root = [self.booksDirectory.path stringByAppendingString:@"/"];
    return [url.path hasPrefix:root] ? url : nil;
}

- (BOOL)writePath:(NSString *)path data:(NSData *)data {
    NSURL *destination = [self destinationForPath:path];
    if (destination == nil) {
        return NO;
    }
    NSFileManager *files = NSFileManager.defaultManager;
    NSURL *parent = [destination URLByDeletingLastPathComponent];
    if (![files createDirectoryAtURL:parent withIntermediateDirectories:YES attributes:nil error:nil]) {
        return NO;
    }
    return [data writeToURL:destination options:NSDataWritingAtomic error:nil];
}

- (NSData *)readPath:(NSString *)path {
    NSURL *destination = [self destinationForPath:path];
    return destination == nil ? nil : [NSData dataWithContentsOfURL:destination options:NSDataReadingMappedIfSafe error:nil];
}

- (BOOL)deletePath:(NSString *)path {
    NSURL *destination = [self destinationForPath:path];
    return destination != nil && [NSFileManager.defaultManager removeItemAtURL:destination error:nil];
}

- (NSArray<NSString *> *)listPath:(NSString *)path {
    NSString *destination = [self destinationForPath:path].path;
    return destination == nil ? @[] : [NSFileManager.defaultManager contentsOfDirectoryAtPath:destination error:nil] ?: @[];
}

- (BOOL)existsPath:(NSString *)path {
    NSString *destination = [self destinationForPath:path].path;
    return destination != nil && [NSFileManager.defaultManager fileExistsAtPath:destination];
}

- (NSString *)absolutePathPath:(NSString *)path {
    return [self destinationForPath:path].path;
}

@end
