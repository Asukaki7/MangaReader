package app.reader.data.source.mock

import app.reader.data.source.BookSource
import app.reader.data.source.SourceContent
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind

/**
 * Mock 小说源：书目与正文由 [SampleAssets.sampleNovels] 数据驱动，全程无网络。
 *
 * 导入时把正文字符串编码为 UTF-8 字节、文件名以 .txt 结尾，交给 TxtImporter 落地。
 */
class MockNovelSource : BookSource {
    override val id: String = "mock-novel"
    override val name: String = "示例小说源"
    override val kind: SourceKind = SourceKind.NOVEL

    private val novelsById = SampleAssets.sampleNovels.associateBy { it.id }

    private val books: List<SourceBook> = SampleAssets.sampleNovels.map { novel ->
        SourceBook(
            sourceId = id,
            id = novel.id,
            title = novel.title,
            author = novel.author,
            summary = novel.summary,
            kind = SourceKind.NOVEL,
        )
    }

    override suspend fun catalog(): List<SourceBook> = books

    override suspend fun search(query: String): List<SourceBook> =
        books.filter { book ->
            book.title.contains(query, ignoreCase = true) ||
                book.author?.contains(query, ignoreCase = true) == true
        }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        // 未知 id 显式报错，而非静默落到某本书的正文。
        val novel = novelsById[book.id]
            ?: error("未找到示例小说：${book.id}")
        return SourceContent.SingleFile(
            fileName = "${novel.title}.txt",
            bytes = novel.body.encodeToByteArray(),
        )
    }
}
