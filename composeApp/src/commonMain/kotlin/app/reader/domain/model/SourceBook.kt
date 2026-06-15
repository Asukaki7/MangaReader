package app.reader.domain.model

/** 源提供的内容类别（阅读维度），决定发现页归类与打开哪个阅读器。 */
enum class SourceKind { MANGA, NOVEL }

/** 发现页封面引用：打包内置资源 / 远程 URL；为 null 时由 UI 生成首字 monogram。 */
sealed interface CoverRef {
    /** 打包在 composeResources 下的资源路径（如 "files/manga_sample/cover.png"）。 */
    data class Bundled(val path: String) : CoverRef

    /** 远程图片 URL（HTTPS）。 */
    data class Remote(val url: String) : CoverRef
}

/**
 * 「发现」页中的一本书，仅包含元数据，不含正文/图片字节。
 *
 * @param sourceId 所属书源的 id
 * @param id 在该源内的唯一标识
 * @param cover 封面引用（打包资源 / 远程 URL），可空；为空时发现页用首字 monogram。
 * @param sourceUrl 可回链到原始书目/详情页的 URL；自建 OPDS 源可填 feed entry 链接。
 * @param contentUrl 可选的内容下载 URL；仅供源实现导入时使用，UI 不直接展示。
 * @param contentType 可选的内容 MIME type；用于 OPDS 这类通过 link type 描述下载格式的源。
 */
data class SourceBook(
    val sourceId: String,
    val id: String,
    val title: String,
    val author: String? = null,
    val summary: String? = null,
    val cover: CoverRef? = null,
    val kind: SourceKind,
    val sourceUrl: String? = null,
    val contentUrl: String? = null,
    val contentType: String? = null,
)
