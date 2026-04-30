package app.reader.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import app.reader.data.db.entity.ReadingHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingHistoryDao {

    @Query("SELECT * FROM reading_history ORDER BY endedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<ReadingHistoryEntity>>

    @Insert
    suspend fun insert(entry: ReadingHistoryEntity)

    @Query("DELETE FROM reading_history WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: String)
}
