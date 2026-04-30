package app.reader.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase

// Android 平台通过 Context 获取数据库路径
lateinit var appContext: Context

actual fun createDatabaseBuilder(): RoomDatabase.Builder<ReaderDatabase> {
    val dbFile = appContext.getDatabasePath(DB_NAME)
    return Room.databaseBuilder<ReaderDatabase>(
        context = appContext,
        name = dbFile.absolutePath,
    )
}
