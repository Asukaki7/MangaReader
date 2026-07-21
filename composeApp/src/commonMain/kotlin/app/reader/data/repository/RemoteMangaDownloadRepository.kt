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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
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

enum class MangaDownloadStatus {
    RUNNING,
    SUCCEEDED,
    FAILED,
}

data class MangaDownloadTaskState(
    val bookId: String,
    val bookTitle: String,
    val totalChapters: Int,
    val completedChapters: Int = 0,
    val currentChapterTitle: String? = null,
    val completedPages: Int = 0,
    val totalPages: Int = 0,
    val status: MangaDownloadStatus = MangaDownloadStatus.RUNNING,
    val errorMessage: String? = null,
) {
    val isRunning: Boolean
        get() = status == MangaDownloadStatus.RUNNING
}

enum class MangaDownloadEnqueueResult {
    STARTED,
    ALREADY_RUNNING,
    NO_CHAPTERS,
}

/** 远程漫画主动下载与完整性索引。索引只记录完整下载成功的章节。 */
class RemoteMangaDownloadRepository(
    private val fileVault: FileVault,
    private val imageLoader: RemoteMangaImageLoader,
    private val manifestRepository: RemoteMangaManifestRepository,
    private val sourceRegistry: SourceRegistry,
    private val backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val downloads = MutableStateFlow<List<DownloadedMangaBook>>(emptyList())
    private val _taskState = MutableStateFlow<MangaDownloadTaskState?>(null)
    private var backgroundJob: Job? = null
    private var loaded = false

    val taskState = _taskState.asStateFlow()

    /**
     * 把下载交给应用级仓库持有的 Scope。调用方可以立即关闭页面，任务不会随 ViewModel 销毁。
     */
    fun enqueueDownload(book: Book, chapters: List<ChapterEntity>): MangaDownloadEnqueueResult {
        if (backgroundJob?.isActive == true) return MangaDownloadEnqueueResult.ALREADY_RUNNING
        if (chapters.isEmpty()) return MangaDownloadEnqueueResult.NO_CHAPTERS

        _taskState.value = MangaDownloadTaskState(
            bookId = book.id,
            bookTitle = book.title,
            totalChapters = chapters.size,
        )
        backgroundJob = backgroundScope.launch {
            try {
                download(book, chapters)
                _taskState.value = _taskState.value?.copy(
                    completedChapters = chapters.size,
                    status = MangaDownloadStatus.SUCCEEDED,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _taskState.value = _taskState.value?.copy(
                    status = MangaDownloadStatus.FAILED,
                    errorMessage = e.message ?: "离线缓存失败，请稍后重试",
                )
            }
        }
        return MangaDownloadEnqueueResult.STARTED
    }

    fun observeDownloads(): Flow<List<DownloadedMangaBook>> = flow {
        ensureLoaded()
        emitAll(downloads.asStateFlow())
    }

    suspend fun downloadedChapterIds(bookId: String): Set<String> {
        ensureLoaded()
        return downloads.value
            .firstOrNull { it.bookId == bookId }
            ?.chapters
            .orEmpty()
            .mapTo(mutableSetOf()) { it.chapterId }
    }

    suspend fun download(book: Book, chapters: List<ChapterEntity>) {
        val sourceId = requireNotNull(book.sourceId) { "在线漫画缺少书源信息" }
        val sourceBookId = requireNotNull(book.sourceBookId) { "在线漫画缺少源作品信息" }
        val source = sourceRegistry.byId(sourceId) as? RemoteMangaSource
            ?: error("当前版本未注册这个在线漫画源")
        require(chapters.isNotEmpty()) { "请至少选择一个章节" }
        val downloadedChapterIds = downloadedChapterIds(book.id)
        val pendingChapters = chapters.filterNot { it.id in downloadedChapterIds }
        if (pendingChapters.isEmpty()) return

        pendingChapters.sortedBy { it.index }.forEach { chapter ->
            val manifestKey = RemoteMangaManifestKey(sourceId, sourceBookId, chapter.filePath)
            val pages = manifestRepository.read(manifestKey)
                ?: manifestRepository.refresh(manifestKey) {
                    source.loadRemoteMangaPages(sourceBookId, chapter.filePath)
                }
            require(pages.isNotEmpty()) { "《${chapter.title}》没有可下载页面" }

            pages.forEachIndexed { pageIndex, page ->
                _taskState.value = _taskState.value?.copy(
                    currentChapterTitle = chapter.title,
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
                _taskState.value = _taskState.value?.copy(completedPages = pageIndex + 1)
            }
            recordCompletedChapter(book, chapter, pages.size)
            _taskState.value = _taskState.value?.copy(
                completedChapters = (_taskState.value?.completedChapters ?: 0) + 1,
                completedPages = pages.size,
                totalPages = pages.size,
            )
        }
    }

    suspend fun deleteChapter(bookId: String, chapterId: String) {
        ensureBookIsNotDownloading(bookId)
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
        ensureBookIsNotDownloading(bookId)
        ensureLoaded()
        val book = downloads.value.firstOrNull { it.bookId == bookId } ?: return
        imageLoader.deleteBook(book.sourceId, book.sourceBookId)
        manifestRepository.deleteBook(book.sourceId, book.sourceBookId)
        updateIndex { it.filterNot { item -> item.bookId == bookId } }
    }

    suspend fun clearAll() {
        check(_taskState.value?.isRunning != true) { "后台缓存进行中，请完成后再清理" }
        imageLoader.clearCache()
        updateIndex { emptyList() }
    }

    private fun ensureBookIsNotDownloading(bookId: String) {
        val task = _taskState.value
        check(task?.isRunning != true || task.bookId != bookId) {
            "《${task?.bookTitle.orEmpty()}》正在后台缓存，请完成后再删除"
        }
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
