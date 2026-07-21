package app.reader.data.repository

import app.reader.core.FileVault
import app.reader.data.importer.currentTimeMillis
import app.reader.data.source.AuthenticatableSource
import app.reader.data.source.LightweightRemoteMangaUpdateSource
import app.reader.data.source.RemoteMangaLatestChapter
import app.reader.data.source.SourceRegistry
import app.reader.domain.model.Book
import app.reader.domain.model.BookType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val UPDATE_INDEX_PATH = "_settings/remote_manga_updates.json"
private const val FIRST_FRAME_GRACE_PERIOD_MS = 800L
private const val CHECK_INTERVAL_MS = 250L

@Serializable
data class RemoteMangaUpdateNote(
    val bookId: String,
    val latestChapterId: String,
    val latestChapterTitle: String,
    /** 本机首次发现这个新章节的时间，不伪装成源站发布时间。 */
    val detectedAt: Long,
)

@Serializable
private data class RemoteMangaUpdateIndex(
    val notes: List<RemoteMangaUpdateNote> = emptyList(),
)

/**
 * 书架轻量更新探测器。
 *
 * 任务由应用级单例持有，页面只负责投递当前书架快照。首次网络请求前主动让出首帧时间，
 * 且逐本串行探测，避免进入书架瞬间并发请求拖慢 UI。探测结果只写提示索引，不改章节表。
 */
class RemoteMangaUpdateRepository(
    private val fileVault: FileVault,
    private val bookRepository: BookRepository,
    private val sourceRegistry: SourceRegistry,
    private val backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val noteState = MutableStateFlow<Map<String, RemoteMangaUpdateNote>>(emptyMap())
    private val bookGenerations = mutableMapOf<String, Long>()
    private val startupCheckGate = StartupUpdateCheckGate()
    private var loaded = false

    val notes = noteState.asStateFlow()

    /** 应用启动后可反复调用，但每个进程生命周期最多只会真正启动一次检查。 */
    fun enqueueCheck(books: List<Book>) {
        val candidates = books.filter { book ->
            book.type == BookType.REMOTE_MANGA &&
                !book.sourceId.isNullOrBlank() &&
                !book.sourceBookId.isNullOrBlank()
        }
        if (!startupCheckGate.tryAcquire(candidates.isNotEmpty())) return

        backgroundScope.launch {
            // 先完成书架本地数据与封面的首帧绘制，再开始磁盘读取和网络探测。
            delay(FIRST_FRAME_GRACE_PERIOD_MS)
            ensureLoaded()
            candidates.forEachIndexed { index, book ->
                try {
                    checkBook(book)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 自动检查不打断用户；手动“检查更新”仍负责显示可操作的错误。
                }
                if (index < candidates.lastIndex) delay(CHECK_INTERVAL_MS)
            }
        }
    }

    /** 手动拉取已经让本地快照追平，或书籍被删除时，清除对应提示。 */
    suspend fun clear(bookId: String) {
        mutex.withLock {
            ensureLoadedLocked()
            bookGenerations[bookId] = (bookGenerations[bookId] ?: 0L) + 1L
            persistNotesLocked(noteState.value - bookId)
        }
    }

    private suspend fun checkBook(book: Book) {
        val source = sourceRegistry.byId(book.sourceId.orEmpty()) as? LightweightRemoteMangaUpdateSource
            ?: return
        if (source is AuthenticatableSource && !source.isAuthorized()) return
        val generation = mutex.withLock { bookGenerations[book.id] ?: 0L }
        val localLatest = bookRepository.getChapters(book.id).maxByOrNull { it.index } ?: return
        val remoteLatest = source.fetchLatestChapter(
            sourceBookId = book.sourceBookId.orEmpty(),
            localLatestChapterId = localLatest.filePath,
        ) ?: return

        // 网络返回期间用户可能已手动追平；提交备注前重新确认，避免竞争导致过期提示复活。
        val currentLocalLatestId = bookRepository.getChapters(book.id)
            .maxByOrNull { it.index }
            ?.filePath
            ?: return

        if (remoteLatest.id == currentLocalLatestId) {
            // 同步清理旧版本可能错误写入的“第一章”备注，以及已经被其他路径追平的提示。
            if (noteState.value.containsKey(book.id)) clear(book.id)
            return
        }

        val existing = noteState.value[book.id]
        if (!shouldRecordRemoteMangaUpdate(currentLocalLatestId, remoteLatest, existing)) return
        mutex.withLock {
            if ((bookGenerations[book.id] ?: 0L) != generation) return@withLock
            val current = noteState.value
            val currentNote = current[book.id]
            if (!shouldRecordRemoteMangaUpdate(currentLocalLatestId, remoteLatest, currentNote)) return@withLock
            persistNotesLocked(current + (book.id to RemoteMangaUpdateNote(
                bookId = book.id,
                latestChapterId = remoteLatest.id,
                latestChapterTitle = remoteLatest.title,
                detectedAt = currentTimeMillis(),
            )))
        }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            ensureLoadedLocked()
        }
    }

    private suspend fun persistNotesLocked(next: Map<String, RemoteMangaUpdateNote>) {
        if (next == noteState.value) return
        val index = RemoteMangaUpdateIndex(next.values.sortedBy { it.bookId })
        fileVault.write(UPDATE_INDEX_PATH, json.encodeToString(index).encodeToByteArray())
        noteState.value = next
    }

    private suspend fun ensureLoadedLocked() {
        if (loaded) return
        val persisted = fileVault.read(UPDATE_INDEX_PATH)?.let { bytes ->
            runCatching {
                json.decodeFromString<RemoteMangaUpdateIndex>(bytes.decodeToString())
            }.getOrNull()
        }
        noteState.value = persisted?.notes.orEmpty().associateBy { it.bookId }
        loaded = true
    }
}

/** 同一个远端章节重复探测时保持原时间；只有发现不同的新章节才产生一次新备注。 */
internal fun shouldRecordRemoteMangaUpdate(
    localLatestChapterId: String,
    remoteLatest: RemoteMangaLatestChapter,
    existing: RemoteMangaUpdateNote?,
): Boolean = remoteLatest.id != localLatestChapterId && remoteLatest.id != existing?.latestChapterId

/** 空书架不消耗机会；第一次出现可检查作品后，本进程内后续页面进入均跳过。 */
internal class StartupUpdateCheckGate {
    private var acquired = false

    fun tryAcquire(hasCandidates: Boolean): Boolean {
        if (!hasCandidates || acquired) return false
        acquired = true
        return true
    }
}
