package app.reader.data.repository

import app.reader.data.db.dao.BookDao
import app.reader.data.db.dao.ChapterDao
import app.reader.data.db.dao.ProgressDao
import app.reader.data.db.entity.BookEntity
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.db.entity.ProgressEntity
import app.reader.domain.model.Book
import app.reader.domain.model.BookType
import app.reader.domain.model.Chapter
import app.reader.domain.model.ReadingProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class BookRepository(
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val progressDao: ProgressDao,
) {
    fun observeAllBooks(): Flow<List<Book>> =
        combine(bookDao.observeAll(), progressDao.observeAll()) { books, progress ->
            val progressByBook = progress.associateBy { it.bookId }
            books.map { book -> book.toDomain(progressByBook[book.id]) }
                .sortedWith(compareByDescending<Book> { it.lastReadAt }.thenByDescending { it.addedAt })
        }

    fun observeAllBooksRaw(): Flow<List<BookEntity>> = bookDao.observeAll()

    suspend fun getBook(id: String): Book? = bookDao.getById(id)?.toDomain()

    suspend fun getBookBySourceRef(sourceId: String, sourceBookId: String): Book? =
        bookDao.getBySourceRef(sourceId, sourceBookId)?.toDomain()

    suspend fun insertBook(book: BookEntity) = bookDao.upsert(book)

    suspend fun deleteBook(id: String) = bookDao.deleteById(id)

    suspend fun updateBook(book: BookEntity) = bookDao.update(book)

    suspend fun updateBookCoverPath(id: String, coverPath: String) =
        bookDao.updateCoverPath(id, coverPath)

    suspend fun updateRemoteSnapshotMetadata(
        id: String,
        title: String,
        totalPages: Int,
        coverPath: String?,
        sourceUrl: String?,
    ) = bookDao.updateRemoteSnapshotMetadata(
        id = id,
        title = title,
        totalPages = totalPages,
        coverPath = coverPath,
        sourceUrl = sourceUrl,
    )

    fun observeChapters(bookId: String): Flow<List<ChapterEntity>> =
        chapterDao.observeByBook(bookId)

    suspend fun getChapters(bookId: String): List<ChapterEntity> =
        chapterDao.getByBook(bookId)

    suspend fun insertChapters(chapters: List<ChapterEntity>) =
        chapterDao.upsertAll(chapters)

    fun observeProgress(bookId: String): Flow<ProgressEntity?> =
        progressDao.observe(bookId)

    suspend fun updateProgress(progress: ProgressEntity) =
        progressDao.upsert(progress)
}

private fun BookEntity.toDomain(progress: ProgressEntity? = null) = Book(
    id = id,
    title = title,
    type = try { BookType.valueOf(type) } catch (_: Exception) { BookType.PDF },
    coverPath = coverPath,
    filePath = filePath,
    totalPages = progress?.totalPages ?: totalPages,
    currentPage = progress?.currentPage ?: 0,
    addedAt = addedAt,
    lastReadAt = maxOf(lastReadAt, progress?.lastReadAt ?: 0L),
    sourceId = sourceId,
    sourceBookId = sourceBookId,
    sourceUrl = sourceUrl,
)
