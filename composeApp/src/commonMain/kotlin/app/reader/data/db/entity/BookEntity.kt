package app.reader.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "books",
    indices = [
        Index(
            value = ["sourceId", "sourceBookId"],
            unique = true,
        ),
    ],
)
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val type: String,
    val coverPath: String? = null,
    val filePath: String,
    val totalPages: Int = 0,
    val addedAt: Long = 0L,
    val lastReadAt: Long = 0L,
    val sourceId: String? = null,
    val sourceBookId: String? = null,
    val sourceUrl: String? = null,
)
