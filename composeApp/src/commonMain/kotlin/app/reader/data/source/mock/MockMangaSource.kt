package app.reader.data.source.mock

import app.reader.data.source.BookSource
import app.reader.data.source.SourceContent
import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import mangareader.composeapp.generated.resources.Res

/**
 * Mock 漫画源：内置 1 本示例漫画，页面图片来自打包的 composeResources，全程无网络。
 *
 * 导入时按页序读取打包 PNG 字节，文件名零填充为 page_01.png… 交给 ImageFolderImporter，
 * 落地后阅读器按 page_* 列举即可翻页。
 */
class MockMangaSource : BookSource {
    override val id: String = "mock-manga"
    override val name: String = "示例漫画源"
    override val kind: SourceKind = SourceKind.MANGA

    private val books: List<SourceBook> = listOf(
        SourceBook(
            sourceId = id,
            id = "m1",
            title = "色谱漫游",
            author = "佚名",
            summary = "6 页彩色示例漫画，用于验证发现 → 导入 → 漫画阅读器翻页的完整链路。",
            cover = CoverRef.Bundled(SampleAssets.MANGA_COVER),
            kind = SourceKind.MANGA,
        ),
    )

    override suspend fun catalog(): List<SourceBook> = books

    override suspend fun search(query: String): List<SourceBook> =
        books.filter { it.title.contains(query, ignoreCase = true) }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val pages = SampleAssets.mangaPages.mapIndexed { index, path ->
            val fileName = "page_${(index + 1).toString().padStart(2, '0')}.png"
            fileName to Res.readBytes(path)
        }
        return SourceContent.ImagePages(title = book.title, pages = pages)
    }
}
