package app.reader.data.db

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

internal const val DB_NAME = "reader.db"

// 各平台提供 RoomDatabase.Builder 的创建方式
expect fun createDatabaseBuilder(): RoomDatabase.Builder<ReaderDatabase>

fun buildReaderDatabase(): ReaderDatabase {
    return createDatabaseBuilder()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addMigrations(MIGRATION_1_2)
        .build()
}
