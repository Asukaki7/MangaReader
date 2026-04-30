package app.reader.data.db

import androidx.room.Room
import androidx.room.RoomDatabase
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask

actual fun createDatabaseBuilder(): RoomDatabase.Builder<ReaderDatabase> {
    val paths = NSFileManager.defaultManager.URLsForDirectory(
        NSDocumentDirectory,
        NSUserDomainMask,
    )
    val documentsUrl = paths.first() as NSURL
    val documentsPath = requireNotNull(documentsUrl.path) { "Documents directory path is null" }
    val dbPath = "$documentsPath/$DB_NAME"
    return Room.databaseBuilder<ReaderDatabase>(name = dbPath)
}
