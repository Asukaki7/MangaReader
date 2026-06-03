package app.reader.data.source.mock

import app.reader.data.source.BookSource
import app.reader.data.source.SourceContent
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind

/**
 * Mock 小说源：内置 2 本示例小说，正文来自 [SampleAssets]，全程无网络。
 *
 * 导入时把正文字符串编码为 UTF-8 字节、文件名以 .txt 结尾，交给 TxtImporter 落地。
 */
class MockNovelSource : BookSource {
    override val id: String = "mock-novel"
    override val name: String = "示例小说源"
    override val kind: SourceKind = SourceKind.NOVEL

    private val books: List<SourceBook> = listOf(
        SourceBook(
            sourceId = id,
            id = "n1",
            title = "山海拾遗",
            author = "佚名",
            summary = "演示用的志怪短篇，含三章，用于验证章节识别与连续分页。",
            kind = SourceKind.NOVEL,
        ),
        SourceBook(
            sourceId = id,
            id = "n2",
            title = "星轨日记",
            author = "佚名",
            summary = "科幻随笔，演示小说阅读器的排版、主题与进度。",
            kind = SourceKind.NOVEL,
        ),
    )

    override suspend fun catalog(): List<SourceBook> = books

    override suspend fun search(query: String): List<SourceBook> =
        books.filter { book ->
            book.title.contains(query, ignoreCase = true) ||
                book.author?.contains(query, ignoreCase = true) == true
        }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val text = when (book.id) {
            "n1" -> SampleAssets.novelGazetteer
            else -> SampleAssets.novelStarlog
        }
        return SourceContent.SingleFile(
            fileName = "${book.title}.txt",
            bytes = text.encodeToByteArray(),
        )
    }
}
