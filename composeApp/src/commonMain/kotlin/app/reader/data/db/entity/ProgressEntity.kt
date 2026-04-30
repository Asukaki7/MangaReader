package app.reader.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "progress",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId")],
)
data class ProgressEntity(
    @PrimaryKey val bookId: String,
    val chapterId: String? = null,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val lastReadAt: Long = 0L,
)
