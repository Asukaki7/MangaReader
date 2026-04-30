package app.reader.data.db

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import app.reader.data.db.dao.BookDao
import app.reader.data.db.dao.BookmarkDao
import app.reader.data.db.dao.ChapterDao
import app.reader.data.db.dao.ProgressDao
import app.reader.data.db.dao.ReadingHistoryDao
import app.reader.data.db.entity.BookEntity
import app.reader.data.db.entity.BookmarkEntity
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.db.entity.ProgressEntity
import app.reader.data.db.entity.ReadingHistoryEntity

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        ProgressEntity::class,
        BookmarkEntity::class,
        ReadingHistoryEntity::class,
    ],
    version = 1,
)
@ConstructedBy(ReaderDatabaseConstructor::class)
abstract class ReaderDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun progressDao(): ProgressDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun readingHistoryDao(): ReadingHistoryDao
}

// KSP 会为每个目标平台自动生成 actual 实现
@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object ReaderDatabaseConstructor : RoomDatabaseConstructor<ReaderDatabase>
