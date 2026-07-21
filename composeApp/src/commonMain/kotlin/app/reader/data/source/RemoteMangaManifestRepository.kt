package app.reader.data.source

import app.reader.core.FileVault
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val REMOTE_MANIFEST_DIRECTORY = "$REMOTE_CACHE_ROOT/manifest"

data class RemoteMangaManifestKey(
    val sourceId: String,
    val sourceBookId: String,
    val chapterId: String,
) {
    val relativePath: String
        get() = listOf(
            REMOTE_MANIFEST_DIRECTORY,
            sourceId.safeManifestSegment(),
            sourceBookId.safeManifestSegment(),
            "${chapterId.safeManifestSegment()}.json",
        ).joinToString("/")
}

/**
 * 远程漫画章节页列表缓存。
 *
 * manifest 只保存页 URL 和 header，不保存图片字节；这样打开章节时可以先用旧列表进入阅读，
 * 后台再刷新源站最新列表。图片下载和磁盘缓存仍由 [RemoteMangaImageLoader] 统一负责。
 */
class RemoteMangaManifestRepository(
    private val fileVault: FileVault,
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    suspend fun read(key: RemoteMangaManifestKey): List<RemoteMangaPage>? =
        try {
            val bytes = fileVault.read(key.relativePath) ?: return null
            json.decodeFromString<RemoteMangaChapterManifest>(bytes.decodeToString()).pages
                .takeIf { it.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    suspend fun write(key: RemoteMangaManifestKey, pages: List<RemoteMangaPage>) {
        if (pages.isEmpty()) return
        val manifest = RemoteMangaChapterManifest(pages = pages)
        fileVault.write(key.relativePath, json.encodeToString(manifest).encodeToByteArray())
    }

    suspend fun refresh(
        key: RemoteMangaManifestKey,
        load: suspend () -> List<RemoteMangaPage>,
    ): List<RemoteMangaPage> {
        val pages = load()
        write(key, pages)
        return pages
    }

    suspend fun deleteChapter(sourceId: String, sourceBookId: String, chapterId: String) {
        fileVault.delete(RemoteMangaManifestKey(sourceId, sourceBookId, chapterId).relativePath)
    }

    suspend fun deleteBook(sourceId: String, sourceBookId: String) {
        fileVault.delete(
            listOf(
                REMOTE_MANIFEST_DIRECTORY,
                sourceId.safeManifestSegment(),
                sourceBookId.safeManifestSegment(),
            ).joinToString("/"),
        )
    }
}

@Serializable
private data class RemoteMangaChapterManifest(
    val pages: List<RemoteMangaPage> = emptyList(),
)

private fun String.safeManifestSegment(): String =
    replace(Regex("""[\\/:*?"<>|]"""), "_")
        .replace(Regex("""\s+"""), "_")
        .take(96)
        .ifBlank { "unknown" }
