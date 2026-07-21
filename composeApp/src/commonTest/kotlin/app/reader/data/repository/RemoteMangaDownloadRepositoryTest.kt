package app.reader.data.repository

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.reader.core.FileVault
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.source.RemoteMangaImageLoader
import app.reader.data.source.RemoteMangaImageRequest
import app.reader.data.source.RemoteMangaManifestRepository
import app.reader.data.source.RemoteMangaPage
import app.reader.data.source.RemoteMangaSource
import app.reader.data.source.SourceContent
import app.reader.data.source.SourceRegistry
import app.reader.domain.model.Book
import app.reader.domain.model.BookType
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RemoteMangaDownloadRepositoryTest {
    @Test
    fun enqueuedDownloadReturnsImmediatelyAndContinuesInRepositoryScope() = runTest {
        val requestStarted = CompletableDeferred<Unit>()
        val releaseResponse = CompletableDeferred<Unit>()
        val fileVault = FakeDownloadFileVault()
        val client = HttpClient(
            MockEngine {
                requestStarted.complete(Unit)
                releaseResponse.await()
                respond("image".encodeToByteArray(), HttpStatusCode.OK)
            },
        )
        val repository = createRepository(
            fileVault = fileVault,
            client = client,
            backgroundScope = backgroundScope,
        )

        val result = repository.enqueueDownload(TEST_BOOK, listOf(TEST_CHAPTER))
        requestStarted.await()

        assertEquals(MangaDownloadEnqueueResult.STARTED, result)
        assertTrue(repository.taskState.value?.isRunning == true)
        assertEquals(
            MangaDownloadEnqueueResult.ALREADY_RUNNING,
            repository.enqueueDownload(TEST_BOOK, listOf(TEST_CHAPTER)),
        )

        val completion = async {
            repository.taskState.filterNotNull().first { !it.isRunning }
        }
        releaseResponse.complete(Unit)

        assertEquals(MangaDownloadStatus.SUCCEEDED, completion.await().status)
    }

    @Test
    fun completeChapterIsRecordedAndCanBeDeleted() = runTest {
        val fileVault = FakeDownloadFileVault()
        val repository = createRepository(fileVault, succeed = true)

        repository.download(TEST_BOOK, listOf(TEST_CHAPTER))

        val downloaded = repository.observeDownloads().first().single()
        assertEquals(TEST_BOOK.id, downloaded.bookId)
        assertEquals(2, downloaded.chapters.single().pageCount)
        assertEquals(setOf(TEST_CHAPTER.id), repository.downloadedChapterIds(TEST_BOOK.id))
        assertTrue(fileVault.paths().any { it.contains("page-1") })

        repository.deleteChapter(TEST_BOOK.id, TEST_CHAPTER.id)

        assertTrue(repository.observeDownloads().first().isEmpty())
        assertTrue(fileVault.paths().none { it.contains("chapter-1") })
    }

    @Test
    fun completedChapterIsNotDownloadedAgain() = runTest {
        val fileVault = FakeDownloadFileVault()
        var requestCount = 0
        val client = HttpClient(
            MockEngine {
                requestCount += 1
                respond("image".encodeToByteArray(), HttpStatusCode.OK)
            },
        )
        val repository = createRepository(fileVault, client)

        repository.download(TEST_BOOK, listOf(TEST_CHAPTER))
        repository.download(TEST_BOOK, listOf(TEST_CHAPTER))

        assertEquals(2, requestCount)
    }

    @Test
    fun failedPageDoesNotMarkChapterAsDownloaded() = runTest {
        val repository = createRepository(FakeDownloadFileVault(), succeed = false)

        assertFailsWith<IllegalStateException> {
            repository.download(TEST_BOOK, listOf(TEST_CHAPTER))
        }

        assertTrue(repository.observeDownloads().first().isEmpty())
    }
}

private fun createRepository(fileVault: FileVault, succeed: Boolean): RemoteMangaDownloadRepository {
    val client = HttpClient(
        MockEngine { request ->
            if (succeed || request.url.toString().endsWith("page-1.jpg")) {
                respond("image".encodeToByteArray(), HttpStatusCode.OK)
            } else {
                respondError(HttpStatusCode.InternalServerError)
            }
        },
    )
    return createRepository(fileVault, client)
}

private fun createRepository(
    fileVault: FileVault,
    client: HttpClient,
    backgroundScope: CoroutineScope = CoroutineScope(kotlinx.coroutines.SupervisorJob()),
): RemoteMangaDownloadRepository = RemoteMangaDownloadRepository(
        fileVault = fileVault,
        imageLoader = RemoteMangaImageLoader(client, fileVault, decode = { DownloadTestBitmap() }),
        manifestRepository = RemoteMangaManifestRepository(fileVault),
        sourceRegistry = SourceRegistry(listOf(DownloadTestSource)),
        backgroundScope = backgroundScope,
    )

private val TEST_BOOK = Book(
    id = "local-book",
    title = "测试漫画",
    type = BookType.REMOTE_MANGA,
    filePath = "remote://test/book",
    sourceId = "test-source",
    sourceBookId = "source-book",
)

private val TEST_CHAPTER = ChapterEntity(
    id = "local-chapter",
    bookId = TEST_BOOK.id,
    title = "第一章",
    index = 0,
    filePath = "chapter-1",
)

private object DownloadTestSource : RemoteMangaSource {
    override val id: String = "test-source"
    override val name: String = "测试源"
    override val kind: SourceKind = SourceKind.MANGA
    override suspend fun catalog(): List<SourceBook> = emptyList()
    override suspend fun search(query: String): List<SourceBook> = emptyList()
    override suspend fun fetchContent(book: SourceBook): SourceContent = error("测试不使用")

    override suspend fun loadRemoteMangaPages(
        sourceBookId: String,
        sourceChapterId: String,
    ): List<RemoteMangaPage> = listOf(
        RemoteMangaPage("page-1", "page-1.jpg", RemoteMangaImageRequest("https://test/page-1.jpg")),
        RemoteMangaPage("page-2", "page-2.jpg", RemoteMangaImageRequest("https://test/page-2.jpg")),
    )
}

private class FakeDownloadFileVault : FileVault {
    private val files = mutableMapOf<String, ByteArray>()
    fun paths(): Set<String> = files.keys
    override suspend fun write(relativePath: String, data: ByteArray) { files[relativePath] = data }
    override suspend fun read(relativePath: String): ByteArray? = files[relativePath]
    override suspend fun delete(relativePath: String): Boolean {
        val keys = files.keys.filter { it == relativePath || it.startsWith("$relativePath/") }
        keys.forEach(files::remove)
        return keys.isNotEmpty()
    }
    override suspend fun list(directory: String): List<String> = emptyList()
    override fun absolutePath(relativePath: String): String = "/fake/$relativePath"
    override suspend fun exists(relativePath: String): Boolean = relativePath in files
}

private class DownloadTestBitmap : ImageBitmap {
    override val width: Int = 1
    override val height: Int = 1
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = true
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit
    override fun prepareToDraw() = Unit
}
