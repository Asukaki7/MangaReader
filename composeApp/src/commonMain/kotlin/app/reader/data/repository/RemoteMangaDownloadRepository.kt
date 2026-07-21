package app.reader.data.repository

import app.reader.core.FileVault
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.importer.currentTimeMillis
import app.reader.data.source.RemoteMangaImageCacheKey
import app.reader.data.source.RemoteMangaImageLoader
import app.reader.data.source.RemoteMangaManifestKey
import app.reader.data.source.RemoteMangaManifestRepository
import app.reader.data.source.RemoteMangaSource
import app.reader.data.source.SourceRegistry
import app.reader.domain.model.Book
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val DOWNLOAD_INDEX_PATH = "_settings/remote_manga_downloads.json"

@Serializable
data class DownloadedMangaChapter(
    val chapterId: String,
    val sourceChapterId: String,
    val title: String,
    val pageCount: Int,
    val downloadedAt: Long,
)

@Serializable
data class DownloadedMangaBook(
    val bookId: String,
    val title: String,
    val sourceId: String,
    val sourceBookId: String,
    val chapters: List<DownloadedMangaChapter> = emptyList(),
    val updatedAt: Long,
)

@Serializable
private data class RemoteMangaDownloadIndex(
    val books: List<DownloadedMangaBook> = emptyList(),
)

data class MangaDownloadProgress(
    val bookId: String,
    val chapterTitle: String,
    val completedPages: Int,
    val totalPages: Int,
)

/** 远程漫画主动下载与完整性索引。索引只记录完整下载成功的章节。 */
class RemoteMangaDownloadRepository(
    private val fileVault: FileVault,
    private val imageLoader: RemoteMangaImageLoader,
    private val manifestRepository: RemoteMangaManifestRepository,
    private val sourceRegistry: SourceRegistry,
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val downloads = MutableStateFlow<List<DownloadedMangaBook>>(emptyList())
    private val _progress = MutableStateFlow<MangaDownloadProgress?>(null)
    private var loaded = false

    val progress = _progress.asStateFlow()

    fun observeDownloads(): Flow<List<DownloadedMangaBook>> = flow {
        ensureLoaded()
        emitAll(downloads.asStateFlow())
    }

    suspend fun download(book: Book, chapters: List<ChapterEntity>) {
        val sourceId = requireNotNull(book.sourceId) { "在线漫画缺少书源信息" }
        val sourceBookId = requireNotNull(book.sourceBookId) { "在线漫画缺少源作品信息" }
        val source = sourceRegistry.byId(sourceId) as? RemoteMangaSource
            ?: error("当前版本未注册这个在线漫画源")
        require(chapters.isNotEmpty()) { "请至少选择一个章节" }

        try {
            chapters.sortedBy { it.index }.forEach { chapter ->
                val manifestKey = RemoteMangaManifestKey(sourceId, sourceBookId, chapter.filePath)
                val pages = manifestRepository.read(manifestKey)
                    ?: manifestRepository.refresh(manifestKey) {
                        source.loadRemoteMangaPages(sourceBookId, chapter.filePath)
                    }
                require(pages.isNotEmpty()) { "《${chapter.title}》没有可下载页面" }

                pages.forEachIndexed { pageIndex, page ->
                    _progress.value = MangaDownloadProgress(
                        bookId = book.id,
                        chapterTitle = chapter.title,
                        completedPages = pageIndex,
                        totalPages = pages.size,
                    )
                    val succeeded = imageLoader.download(
                        key = RemoteMangaImageCacheKey(
                            sourceId = sourceId,
                            sourceBookId = sourceBookId,
                            chapterId = chapter.filePath,
                            pageId = page.id,
                            fileName = page.fileName,
                        ),
                        request = page.request,
                    )
                    check(succeeded) { "《${chapter.title}》第 ${pageIndex + 1} 页下载失败" }
                }
                recordCompletedChapter(book, chapter, pages.size)
            }
        } finally {
            _progress.value = null
        }
    }

    suspend fun deleteChapter(bookId: String, chapterId: String) {
        ensureLoaded()
        val book = downloads.value.firstOrNull { it.bookId == bookId } ?: return
        val chapter = book.chapters.firstOrNull { it.chapterId == chapterId } ?: return
        imageLoader.deleteChapter(book.sourceId, book.sourceBookId, chapter.sourceChapterId)
        manifestRepository.deleteChapter(book.sourceId, book.sourceBookId, chapter.sourceChapterId)
        updateIndex { current ->
            current.mapNotNull { item ->
                if (item.bookId != bookId) return@mapNotNull item
                val remaining = item.chapters.filterNot { it.chapterId == chapterId }
                item.copy(chapters = remaining, updatedAt = currentTimeMillis()).takeIf { remaining.isNotEmpty() }
            }
        }
    }

    suspend fun deleteBook(bookId: String) {
        ensureLoaded()
        val book = downloads.value.firstOrNull { it.bookId == bookId } ?: return
        imageLoader.deleteBook(book.sourceId, book.sourceBookId)
        manifestRepository.deleteBook(book.sourceId, book.sourceBookId)
        updateIndex { it.filterNot { item -> item.bookId == bookId } }
    }

    suspend fun clearAll() {
        imageLoader.clearCache()
        updateIndex { emptyList() }
    }

    private suspend fun recordCompletedChapter(book: Book, chapter: ChapterEntity, pageCount: Int) {
        val sourceId = requireNotNull(book.sourceId)
        val sourceBookId = requireNotNull(book.sourceBookId)
        val now = currentTimeMillis()
        val completed = DownloadedMangaChapter(
            chapterId = chapter.id,
            sourceChapterId = chapter.filePath,
            title = chapter.title,
            pageCount = pageCount,
            downloadedAt = now,
        )
        updateIndex { current ->
            val existing = current.firstOrNull { it.bookId == book.id }
            val nextBook = DownloadedMangaBook(
                bookId = book.id,
                title = book.title,
                sourceId = sourceId,
                sourceBookId = sourceBookId,
                chapters = (existing?.chapters.orEmpty().filterNot { it.chapterId == chapter.id } + completed)
                    .sortedBy { it.title },
                updatedAt = now,
            )
            current.filterNot { it.bookId == book.id } + nextBook
        }
    }

    private suspend fun updateIndex(transform: (List<DownloadedMangaBook>) -> List<DownloadedMangaBook>) {
        mutex.withLock {
            if (!loaded) loadLocked()
            val next = transform(downloads.value).sortedBy { it.title }
            fileVault.write(
                DOWNLOAD_INDEX_PATH,
                json.encodeToString(RemoteMangaDownloadIndex(next)).encodeToByteArray(),
            )
            downloads.value = next
        }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock { if (!loaded) loadLocked() }
    }

    private suspend fun loadLocked() {
        downloads.value = try {
            fileVault.read(DOWNLOAD_INDEX_PATH)?.decodeToString()?.let {
                json.decodeFromString<RemoteMangaDownloadIndex>(it).books
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        loaded = true
    }
}
