package app.reader.data.source

import app.reader.core.FileVault
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RemoteMangaManifestRepositoryTest {
    @Test
    fun cachedManifestCanBeReturnedImmediately() = runTest {
        val repository = RemoteMangaManifestRepository(FakeManifestFileVault())
        repository.write(TEST_MANIFEST_KEY, OLD_PAGES)

        val cached = repository.read(TEST_MANIFEST_KEY)

        assertEquals(OLD_PAGES, cached)
    }

    @Test
    fun refreshReplacesCachedManifest() = runTest {
        val repository = RemoteMangaManifestRepository(FakeManifestFileVault())
        repository.write(TEST_MANIFEST_KEY, OLD_PAGES)

        val refreshed = repository.refresh(TEST_MANIFEST_KEY) { NEW_PAGES }

        assertEquals(NEW_PAGES, refreshed)
        assertEquals(NEW_PAGES, repository.read(TEST_MANIFEST_KEY))
    }

    @Test
    fun refreshFailureKeepsOldManifest() = runTest {
        val repository = RemoteMangaManifestRepository(FakeManifestFileVault())
        repository.write(TEST_MANIFEST_KEY, OLD_PAGES)

        assertFailsWith<IllegalStateException> {
            repository.refresh(TEST_MANIFEST_KEY) { error("网络失败") }
        }

        assertEquals(OLD_PAGES, repository.read(TEST_MANIFEST_KEY))
    }
}

private val TEST_MANIFEST_KEY = RemoteMangaManifestKey(
    sourceId = "source/id",
    sourceBookId = "book:id",
    chapterId = "chapter/1",
)

private val OLD_PAGES = listOf(
    RemoteMangaPage(
        id = "page-1",
        fileName = "page_0001.jpg",
        request = RemoteMangaImageRequest(
            url = "https://img.example.test/old-1.jpg",
            headers = mapOf(HttpHeaders.Referrer to "https://reader.example.test/old"),
        ),
    ),
)

private val NEW_PAGES = listOf(
    RemoteMangaPage(
        id = "page-1",
        fileName = "page_0001.jpg",
        request = RemoteMangaImageRequest(
            url = "https://img.example.test/new-1.jpg",
            headers = mapOf(HttpHeaders.Referrer to "https://reader.example.test/new"),
        ),
    ),
    RemoteMangaPage(
        id = "page-2",
        fileName = "page_0002.jpg",
        request = RemoteMangaImageRequest(url = "https://img.example.test/new-2.jpg"),
    ),
)

private class FakeManifestFileVault : FileVault {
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
