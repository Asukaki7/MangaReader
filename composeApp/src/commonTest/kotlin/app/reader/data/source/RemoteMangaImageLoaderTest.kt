package app.reader.data.source

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.reader.core.FileVault
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class RemoteMangaImageLoaderTest {
    @Test
    fun firstLoadDownloadsAndWritesDiskThenSecondLoadHitsMemory() = runTest {
        val fileVault = FakeFileVault()
        var requestCount = 0
        var decodeCount = 0
        val bitmap = FakeImageBitmap()
        val loader = RemoteMangaImageLoader(
            client = imageClient { requestCount += 1 },
            fileVault = fileVault,
            decode = {
                decodeCount += 1
                bitmap
            },
        )

        val first = loader.load(TEST_KEY, TEST_REQUEST)
        val second = loader.load(TEST_KEY, TEST_REQUEST)

        assertSame(bitmap, first)
        assertSame(bitmap, second)
        assertEquals(1, requestCount)
        assertEquals(1, decodeCount)
        assertContentEquals(TEST_IMAGE_BYTES, fileVault.read(TEST_KEY.relativePath))
    }

    @Test
    fun newLoaderInstanceReadsExistingDiskCache() = runTest {
        val fileVault = FakeFileVault()
        fileVault.write(TEST_KEY.relativePath, TEST_IMAGE_BYTES)
        var requestCount = 0
        var decodeCount = 0
        val loader = RemoteMangaImageLoader(
            client = imageClient { requestCount += 1 },
            fileVault = fileVault,
            decode = {
                decodeCount += 1
                FakeImageBitmap()
            },
        )

        val bitmap = loader.load(TEST_KEY, TEST_REQUEST)

        assertNotNull(bitmap)
        assertEquals(0, requestCount)
        assertEquals(1, decodeCount)
    }

    @Test
    fun concurrentLoadsForSamePageShareOneNetworkRequest() = runTest {
        val fileVault = FakeFileVault()
        var requestCount = 0
        val loader = RemoteMangaImageLoader(
            client = imageClient { requestCount += 1 },
            fileVault = fileVault,
            decode = { FakeImageBitmap() },
        )

        val bitmaps = (1..5)
            .map { async { loader.load(TEST_KEY, TEST_REQUEST) } }
            .awaitAll()

        assertEquals(5, bitmaps.filterNotNull().size)
        assertEquals(1, requestCount)
    }

    @Test
    fun cancellingPrefetchDoesNotCancelSharedForegroundLoad() = runTest {
        val requestStarted = CompletableDeferred<Unit>()
        val releaseResponse = CompletableDeferred<Unit>()
        var requestCount = 0
        val loader = RemoteMangaImageLoader(
            client = HttpClient(
                MockEngine {
                    requestCount += 1
                    requestStarted.complete(Unit)
                    releaseResponse.await()
                    respond(
                        content = TEST_IMAGE_BYTES,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "image/jpeg"),
                    )
                },
            ),
            fileVault = FakeFileVault(),
            decode = { FakeImageBitmap() },
            inFlightScope = backgroundScope,
        )

        val prefetch = async { loader.prefetch(TEST_KEY, TEST_REQUEST) }
        requestStarted.await()
        val foreground = async { loader.load(TEST_KEY, TEST_REQUEST) }
        yield()

        prefetch.cancelAndJoin()
        releaseResponse.complete(Unit)

        assertNotNull(foreground.await())
        assertEquals(1, requestCount)
    }

    @Test
    fun forceRefreshFallsBackToExistingDiskCacheWhenNetworkFails() = runTest {
        val fileVault = FakeFileVault()
        fileVault.write(TEST_KEY.relativePath, TEST_IMAGE_BYTES)
        var requestCount = 0
        val loader = RemoteMangaImageLoader(
            client = HttpClient(
                MockEngine {
                    requestCount += 1
                    respondError(HttpStatusCode.InternalServerError)
                },
            ),
            fileVault = fileVault,
            decode = { FakeImageBitmap() },
        )

        val bitmap = loader.load(TEST_KEY, TEST_REQUEST, forceRefresh = true)

        assertNotNull(bitmap)
        assertEquals(1, requestCount)
    }
}

private val TEST_KEY = RemoteMangaImageCacheKey(
    sourceId = "source/id",
    sourceBookId = "book:id",
    chapterId = "chapter/1",
    pageId = "page:1",
    fileName = "page_0001.jpg",
)

private val TEST_REQUEST = RemoteMangaImageRequest(
    url = "https://img.example.test/page_0001.jpg",
    headers = mapOf(HttpHeaders.Referrer to "https://reader.example.test/"),
)

private val TEST_IMAGE_BYTES = "image-bytes".encodeToByteArray()

private fun imageClient(onRequest: () -> Unit): HttpClient = HttpClient(
    MockEngine { request ->
        onRequest()
        assertEquals(TEST_REQUEST.headers[HttpHeaders.Referrer], request.headers[HttpHeaders.Referrer])
        respond(
            content = TEST_IMAGE_BYTES,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "image/jpeg"),
        )
    },
)

private class FakeFileVault : FileVault {
    private val files = mutableMapOf<String, ByteArray>()

    override suspend fun write(relativePath: String, data: ByteArray) {
        files[relativePath] = data
    }

    override suspend fun read(relativePath: String): ByteArray? =
        files[relativePath]

    override suspend fun delete(relativePath: String): Boolean {
        val keys = files.keys.filter { it == relativePath || it.startsWith("$relativePath/") }
        keys.forEach(files::remove)
        return keys.isNotEmpty()
    }

    override suspend fun list(directory: String): List<String> =
        files.keys
            .filter { it.startsWith("$directory/") }
            .map { it.removePrefix("$directory/").substringBefore('/') }
            .distinct()

    override fun absolutePath(relativePath: String): String = "/fake/$relativePath"

    override suspend fun exists(relativePath: String): Boolean =
        files.containsKey(relativePath)
}

private class FakeImageBitmap : ImageBitmap {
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
