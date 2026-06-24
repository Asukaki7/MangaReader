package app.reader.data.repository

import app.reader.data.db.dao.BookmarkDao
import app.reader.data.db.dao.ReadingHistoryDao
import app.reader.data.db.dao.ReadingHistoryWithBook
import app.reader.data.db.entity.BookmarkEntity
import app.reader.data.db.entity.ReadingHistoryEntity
import app.reader.domain.model.BookType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val HISTORY_SESSION_MERGE_WINDOW_MS = 30L * 60L * 1000L

data class ReaderBookmark(
    val id: Long,
    val bookId: String,
    val chapterId: String?,
    val page: Int,
    val note: String,
    val createdAt: Long,
)

data class ReadingHistoryItem(
    val id: Long,
    val bookId: String,
    val bookTitle: String,
    val bookType: BookType,
    val startPage: Int,
    val endPage: Int,
    val startedAt: Long,
    val endedAt: Long,
)

class ReadingExperienceRepository(
    private val bookmarkDao: BookmarkDao,
    private val readingHistoryDao: ReadingHistoryDao,
) {

    fun observeRecentHistory(limit: Int = 50): Flow<List<ReadingHistoryItem>> =
        readingHistoryDao.observeRecentWithBook(limit).map { rows ->
            rows.map { row -> row.toDomain() }
        }

    fun observeBookmarks(bookId: String): Flow<List<ReaderBookmark>> =
        bookmarkDao.observeByBook(bookId).map { bookmarks ->
            bookmarks.map { it.toDomain() }
        }

    suspend fun toggleBookmark(
        bookId: String,
        chapterId: String?,
        page: Int,
        note: String,
        createdAt: Long,
    ) {
        val safePage = page.coerceAtLeast(0)
        val existing = bookmarkDao.getByBookChapterAndPage(bookId, chapterId, safePage)
        if (existing != null) {
            bookmarkDao.deleteById(existing.id)
        } else {
            bookmarkDao.insert(
                BookmarkEntity(
                    bookId = bookId,
                    chapterId = chapterId,
                    page = safePage,
                    note = note,
                    createdAt = createdAt,
                ),
            )
        }
    }

    suspend fun recordReadingPosition(
        bookId: String,
        page: Int,
        timestamp: Long,
    ) {
        val safePage = page.coerceAtLeast(0)

        val latest = readingHistoryDao.latestByBook(bookId)
        if (latest != null && timestamp - latest.endedAt <= HISTORY_SESSION_MERGE_WINDOW_MS) {
            readingHistoryDao.update(
                latest.copy(
                    endPage = safePage,
                    endedAt = timestamp,
                ),
            )
        } else {
            readingHistoryDao.insert(
                ReadingHistoryEntity(
                    bookId = bookId,
                    startPage = safePage,
                    endPage = safePage,
                    startedAt = timestamp,
                    endedAt = timestamp,
                ),
            )
        }
    }
}

private fun BookmarkEntity.toDomain() = ReaderBookmark(
    id = id,
    bookId = bookId,
    chapterId = chapterId,
    page = page,
    note = note,
    createdAt = createdAt,
)

private fun ReadingHistoryWithBook.toDomain() = ReadingHistoryItem(
    id = id,
    bookId = bookId,
    bookTitle = bookTitle,
    bookType = try {
        BookType.valueOf(bookType)
    } catch (_: Exception) {
        BookType.PDF
    },
    startPage = startPage,
    endPage = endPage,
    startedAt = startedAt,
    endedAt = endedAt,
)
