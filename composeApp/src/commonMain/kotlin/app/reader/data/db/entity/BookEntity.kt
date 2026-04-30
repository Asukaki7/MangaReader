package app.reader.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val type: String,
    val coverPath: String? = null,
    val filePath: String,
    val totalPages: Int = 0,
    val addedAt: Long = 0L,
    val lastReadAt: Long = 0L,
)
