package app.reader.data.source

/** 源提供的内容类别，决定一键导入时走哪条落地路径（漫画走图片、小说走文本）。 */
enum class SourceKind { MANGA, NOVEL }

/**
 * 「发现」页中的一本书，仅包含元数据，不含正文/图片字节。
 *
 * @param sourceId 所属书源的 id
 * @param id 在该源内的唯一标识
 * @param coverResource 内置 Compose Resource 路径（如 "files/manga_sample/page_01.png"），可空；
 *        发现页用它显示封面，缺失时回退占位图标。
 */
data class SourceBook(
    val sourceId: String,
    val id: String,
    val title: String,
    val author: String? = null,
    val summary: String? = null,
    val coverResource: String? = null,
    val kind: SourceKind,
)

/**
 * 可落地为本地书籍的内容字节。
 *
 * 用密封接口区分漫画/小说，在类型层面排除非法组合，并天然对应
 * [app.reader.data.importer.ImportOrchestrator] 的两个入口（import / importImages）。
 */
sealed interface SourceContent {
    /** 小说：单个文本文件的字节 + 文件名（必须以 .txt 结尾，命中 TxtImporter）。 */
    data class Novel(val fileName: String, val bytes: ByteArray) : SourceContent

    /** 漫画：按页顺序排列的 (文件名, 字节) 列表 + 书名；文件名建议 page_01.png 零填充以保证页序。 */
    data class Manga(val title: String, val pages: List<Pair<String, ByteArray>>) : SourceContent
}

/**
 * 统一书源接口。
 *
 * M6 骨架阶段仅有 Mock 实现，数据全部来自内存/内置资源，不涉及网络；
 * M7 接入真实站点时由各站点实现本接口并注册到 [SourceRegistry]。
 */
interface BookSource {
    val id: String
    val name: String
    val kind: SourceKind

    /** 源的全部书目，发现页默认展示。 */
    suspend fun catalog(): List<SourceBook>

    /** 按关键词搜索；Mock 实现可在 catalog 上做本地包含匹配。 */
    suspend fun search(query: String): List<SourceBook>

    /** 拉取某本书的可落地内容；Mock 走内置资源 / 程序生成。 */
    suspend fun fetchContent(book: SourceBook): SourceContent
}
