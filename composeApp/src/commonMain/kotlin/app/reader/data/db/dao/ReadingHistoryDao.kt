package app.reader.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import app.reader.data.db.entity.ReadingHistoryEntity
import kotlinx.coroutines.flow.Flow

data class ReadingHistoryWithBook(
    val id: Long,
    val bookId: String,
    val startPage: Int,
    val endPage: Int,
    val startedAt: Long,
    val endedAt: Long,
    val bookTitle: String,
    val bookType: String,
)

@Dao
interface ReadingHistoryDao {

    @Query("SELECT * FROM reading_history ORDER BY endedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<ReadingHistoryEntity>>

    @Query(
        """
        SELECT
            reading_history.id AS id,
            reading_history.bookId AS bookId,
            reading_history.startPage AS startPage,
            reading_history.endPage AS endPage,
            reading_history.startedAt AS startedAt,
            reading_history.endedAt AS endedAt,
            books.title AS bookTitle,
            books.type AS bookType
        FROM reading_history
        INNER JOIN books ON books.id = reading_history.bookId
        ORDER BY reading_history.endedAt DESC
        LIMIT :limit
        """,
    )
    fun observeRecentWithBook(limit: Int = 50): Flow<List<ReadingHistoryWithBook>>

    @Query("SELECT * FROM reading_history WHERE bookId = :bookId ORDER BY endedAt DESC LIMIT 1")
    suspend fun latestByBook(bookId: String): ReadingHistoryEntity?

    @Insert
    suspend fun insert(entry: ReadingHistoryEntity)

    @Update
    suspend fun update(entry: ReadingHistoryEntity)

    @Query("DELETE FROM reading_history WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: String)
}
