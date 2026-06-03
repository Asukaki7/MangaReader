package app.reader.domain.model

/** 源提供的内容类别（阅读维度），决定发现页归类与打开哪个阅读器。 */
enum class SourceKind { MANGA, NOVEL }

/**
 * 「发现」页中的一本书，仅包含元数据，不含正文/图片字节。
 *
 * @param sourceId 所属书源的 id
 * @param id 在该源内的唯一标识
 * @param coverResource 内置 Compose Resource 路径（如 "files/manga_sample/page_01.png"），可空；
 *        预留给发现页封面渲染，当前用占位图标。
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
