package app.reader.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import app.reader.data.db.entity.BookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @Query("SELECT * FROM books ORDER BY lastReadAt DESC, addedAt DESC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: String): BookEntity?

    @Query("SELECT * FROM books WHERE sourceId = :sourceId AND sourceBookId = :sourceBookId LIMIT 1")
    suspend fun getBySourceRef(sourceId: String, sourceBookId: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity)

    @Update
    suspend fun update(book: BookEntity)

    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :id")
    suspend fun updateCoverPath(id: String, coverPath: String)

    @Query(
        """
        UPDATE books
        SET title = :title,
            totalPages = :totalPages,
            coverPath = :coverPath,
            sourceUrl = :sourceUrl
        WHERE id = :id
        """,
    )
    suspend fun updateRemoteSnapshotMetadata(
        id: String,
        title: String,
        totalPages: Int,
        coverPath: String?,
        sourceUrl: String?,
    )

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM books")
    suspend fun count(): Int
}
