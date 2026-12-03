package app.reader.nativeui

import app.reader.core.FileVault
import app.reader.core.readAsPickedFile
import app.reader.data.importer.ImportOrchestrator
import app.reader.data.repository.BookRepository
import app.reader.data.repository.ReadingExperienceRepository
import app.reader.data.repository.RemoteMangaDownloadRepository
import app.reader.data.repository.RemoteMangaUpdateRepository
import app.reader.domain.model.BookType
import app.reader.startIosReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.mp.KoinPlatform
import platform.Foundation.NSURL

enum class NativeReaderKind { MANGA, NOVEL }

class NativeShelfItem internal constructor(
    val bookId: String,
    val title: String,
    val kind: NativeReaderKind,
    val coverPath: String?,
    val currentPage: Int,
    val latestChapterTitle: String?,
    val supportsRemoteActions: Boolean,
)

class NativeShelfState internal constructor(
    val items: List<NativeShelfItem>,
    val downloading: Boolean,
)

class NativeHistoryItem internal constructor(
    val bookId: String,
    val title: String,
    val kind: NativeReaderKind,
    val startPage: Int,
    val endPage: Int,
    val endedAtMillis: Long,
)

class NativeReaderObservation internal constructor(private val job: Job) {
    fun cancel() = job.cancel()
}

/** UIKit 只接收自己的展示模型。协程、数据库与文件仓库留在 Kotlin 边界内。 */
class NativeReaderBridge {
    init {
        startIosReader()
    }

    private val koin = KoinPlatform.getKoin()
    private val books: BookRepository by koin.inject()
    private val readingExperience: ReadingExperienceRepository by koin.inject()
    private val updates: RemoteMangaUpdateRepository by koin.inject()
    private val downloads: RemoteMangaDownloadRepository by koin.inject()
    private val importer: ImportOrchestrator by koin.inject()
    private val vault: FileVault by koin.inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun observeShelf(onResult: (NativeShelfState?, String?) -> Unit): NativeReaderObservation = observe(
        combine(
            books.observeAllBooks().onEach(updates::enqueueCheck),
            updates.notes,
            downloads.taskState.map { it?.isRunning == true }.distinctUntilChanged(),
        ) { books, notes, downloading ->
            NativeShelfState(
                items = books.map { book ->
                    NativeShelfItem(
                        bookId = book.id,
                        title = book.title,
                        kind = book.type.toReaderKind(),
                        coverPath = book.coverPath,
                        currentPage = book.currentPage,
                        latestChapterTitle = notes[book.id]?.latestChapterTitle,
                        supportsRemoteActions = book.type == BookType.REMOTE_MANGA &&
                            !book.sourceId.isNullOrBlank() && !book.sourceBookId.isNullOrBlank(),
                    )
                },
                downloading = downloading,
            )
        },
        onResult,
    )

    fun observeHistory(onResult: (List<NativeHistoryItem>?, String?) -> Unit): NativeReaderObservation = observe(
        readingExperience.observeRecentHistory().map { entries ->
            entries.map { entry ->
                NativeHistoryItem(
                    bookId = entry.bookId,
                    title = entry.bookTitle,
                    kind = entry.bookType.toReaderKind(),
                    startPage = entry.startPage,
                    endPage = entry.endPage,
                    endedAtMillis = entry.endedAt,
                )
            }
        },
        onResult,
    )

    fun importFile(url: NSURL, completion: (String?) -> Unit) = runImport(completion) {
        val file = url.readAsPickedFile() ?: return@runImport "无法读取所选文件，请重试"
        importer.import(file.name, file.data).fold(
            onSuccess = { null },
            onFailure = { it.message ?: "导入失败，请重试" },
        )
    }

    fun importImages(urls: List<NSURL>, title: String, completion: (String?) -> Unit) = runImport(completion) {
        val files = urls.map { url ->
            val file = url.readAsPickedFile() ?: return@runImport "无法读取所选照片，请重试"
            file.name to file.data
        }
        if (files.isEmpty()) return@runImport "请选择要导入的照片"
        importer.importImages(files, title.trim().ifBlank { "照片漫画" }).fold(
            onSuccess = { null },
            onFailure = { it.message ?: "照片导入失败，请重试" },
        )
    }

    private fun runImport(completion: (String?) -> Unit, import: suspend () -> String?) {
        scope.launch {
            val error = try {
                withContext(Dispatchers.IO) { import() }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                error.message ?: "导入失败，请重试"
            }
            completion(error)
        }
    }

    fun localCoverUrl(relativePath: String): NSURL? {
        if (relativePath.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return runCatching { NSURL.fileURLWithPath(vault.absolutePath(relativePath)) }.getOrNull()
    }

    private fun <T> observe(upstream: Flow<T>, onResult: (T?, String?) -> Unit): NativeReaderObservation =
        NativeReaderObservation(
            scope.launch {
                upstream.catch { error ->
                    onResult(null, error.message ?: "读取失败，请重试")
                }.collect { state -> onResult(state, null) }
            },
        )
}

private fun BookType.toReaderKind(): NativeReaderKind = when (this) {
    BookType.TXT, BookType.EPUB -> NativeReaderKind.NOVEL
    else -> NativeReaderKind.MANGA
}
