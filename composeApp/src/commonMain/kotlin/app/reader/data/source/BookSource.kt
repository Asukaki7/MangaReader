package app.reader.data.source

import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import kotlinx.serialization.Serializable

/**
 * 可落地为本地书籍的内容字节，按 **payload 形态** 建模（而非阅读类别）。
 *
 * 阅读类别（漫画/小说）已由 [SourceBook.kind] 表达；此处只关心"怎么落地"：
 * - [SingleFile]：单个文件（txt/epub/pdf/cbz 等，由 [app.reader.data.importer.ImportOrchestrator]
 *   按扩展名分发到对应 importer）。
 * - [ChapteredNovel]：远程小说源已天然按章节提供正文，直接落为多章节 TXT 文件。
 * - [ImagePages]：有序图片页集合（漫画图片夹）。
 * - [ChapteredImagePages]：远程漫画源天然按章节给出图片页，直接落为章节目录。
 * - [RemoteMangaSnapshot]：远程漫画源只保存作品与章节快照，阅读到某章时再按章请求图片列表。
 *
 * 这样本地单文件和远程章节化内容都能保留各自结构，不把所有小说强行压成一个大 TXT。
 */
sealed interface SourceContent {
    /** 单文件内容；[fileName] 的扩展名决定 importer 路由（如 .txt → TxtImporter）。 */
    data class SingleFile(val fileName: String, val bytes: ByteArray) : SourceContent

    /** 章节化小说；每章会独立写入 FileVault，并登记到 chapters 表。 */
    data class ChapteredNovel(val title: String, val chapters: List<TextChapter>) : SourceContent

    data class TextChapter(
        val id: String,
        val title: String,
        val body: String,
    )

    /** 有序图片页；[pages] 为 (文件名, 字节)，文件名建议 page_01.png 零填充以保证页序。 */
    data class ImagePages(val title: String, val pages: List<Pair<String, ByteArray>>) : SourceContent

    /** 章节化漫画；每章会独立写入 FileVault，并登记到 chapters 表。 */
    data class ChapteredImagePages(val title: String, val chapters: List<ImageChapter>) : SourceContent

    data class ImageChapter(
        val id: String,
        val title: String,
        val pages: List<Pair<String, ByteArray>>,
    )

    /** 远程漫画书架快照；导入阶段不下载图片页，阅读器打开章节时再请求该章节资源。 */
    data class RemoteMangaSnapshot(
        val title: String,
        val chapters: List<RemoteMangaChapter>,
    ) : SourceContent

    data class RemoteMangaChapter(
        val id: String,
        val title: String,
        /** 源侧声明的图片页数，用于目录与进度估算；未知或不可信时保留 0。 */
        val pageCountHint: Int = 0,
    )
}

/** 远程漫画图片请求。source 只声明 URL 与必要 header，不直接下载图片字节。 */
@Serializable
data class RemoteMangaImageRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

/** 远程漫画某一页。图片字节由阅读器侧统一缓存、预取和下载。 */
@Serializable
data class RemoteMangaPage(
    val id: String,
    val fileName: String,
    val request: RemoteMangaImageRequest,
)

/**
 * 可按章节懒加载图片页的远程漫画源。
 *
 * 导入书架只写入 [SourceContent.RemoteMangaSnapshot]；阅读器打开某一章时调用
 * [loadRemoteMangaPages] 获取该章页列表，具体图片字节继续延迟到页面渲染时加载。
 * 下载过程由阅读器侧统一处理，避免各个 source 重复实现缓存和并发控制。
 */
interface RemoteMangaSource : BookSource {
    suspend fun loadRemoteMangaPages(sourceBookId: String, sourceChapterId: String): List<RemoteMangaPage>
}

/** 只包含更新提示所需的最新章节元数据，不包含章节目录或正文。 */
data class RemoteMangaLatestChapter(
    val id: String,
    val title: String,
)

/**
 * 支持轻量更新探测的远程漫画源。
 *
 * 实现必须使用单条最新章节元数据或等价的轻量接口，不能在这里调用 [BookSource.fetchContent]
 * 或下载完整章节目录。书架依赖这个契约保证首帧之后的后台检查不会退化为整本更新。
 */
interface LightweightRemoteMangaUpdateSource : RemoteMangaSource {
    suspend fun fetchLatestChapter(
        sourceBookId: String,
        localLatestChapterId: String,
    ): RemoteMangaLatestChapter?
}

/**
 * 需要登录态或授权态的书源。
 *
 * 契约只描述"当前是否具备授权"和"缺少授权时应该提示什么"；
 * 具体 token、cookie 或 WebView 状态仍由各个源自己维护，避免把 Android CookieManager
 * 之类的平台实现泄漏到 KMP 公共层。
 */
interface AuthenticatableSource : BookSource {
    val authorizationRequiredMessage: String

    suspend fun isAuthorized(): Boolean
}

/**
 * 发现页与书架可以依赖的源能力，而不是反复通过类型判断散落业务规则。
 */
enum class SourceCapability {
    /** 可导入到本地书架。 */
    IMPORT,

    /** 支持目录/搜索分页。 */
    PAGED_CATALOG,

    /** 远程漫画按章节取页列表、按页懒加载图片字节。 */
    REMOTE_MANGA,

    /** 导入或阅读前需要授权。 */
    AUTH_REQUIRED,

    /** 源站目录明确提供推荐、人气或热度顺序。 */
    RANKED_CATALOG,

    /** 可通过轻量元数据接口探测最新章节，不拉取完整章节目录。 */
    LIGHTWEIGHT_UPDATE_CHECK,

    /** 只提供正版/外部页面入口，不把正文或图片导入本地。 */
    EXTERNAL_LINK_ONLY,
}

/**
 * 统一书源接口。
 *
 * 真实远程源、OPDS 源与正版外链入口都实现本接口并注册到 [SourceRegistry]；
 * 是否允许导入由 [supportsImport] 显式表达，避免把只可外部阅读的内容误抓进本地书架。
 */
interface BookSource {
    val id: String
    val name: String
    val kind: SourceKind
    val supportsImport: Boolean
        get() = true

    /** 源的全部书目，发现页默认展示。 */
    suspend fun catalog(): List<SourceBook>

    /** 按关键词搜索；简单源可在 catalog 上做本地包含匹配。 */
    suspend fun search(query: String): List<SourceBook>

    /** 拉取某本书的可落地内容；远程源通常在这里下载正文、章节或图片资源。 */
    suspend fun fetchContent(book: SourceBook): SourceContent
}

/** 一页书目结果 + 下一页游标（[nextToken] 为 null 表示没有更多）。 */
data class SourcePage(
    val books: List<SourceBook>,
    val nextToken: String? = null,
)

/**
 * 支持分页的书源（可选能力）。
 *
 * 发现页检测到此能力时启用"下拉加载更多"，否则按 [BookSource.catalog]/[BookSource.search] 单页展示。
 */
interface PagedBookSource : BookSource {
    /** 加载一页；[query] 为空表示目录浏览；[nextToken] 为上一页返回的游标，null 表示首页。 */
    suspend fun loadPage(query: String, nextToken: String?): SourcePage
}

/**
 * 目录首页由源站明确按推荐、人气或热度排序的书源。
 *
 * 这里只声明排序语义，不伪造跨站分数；发现页按返回顺序显示连续名次。
 */
interface RankedCatalogSource : BookSource {
    val rankingLabel: String
}

fun BookSource.sourceCapabilities(): Set<SourceCapability> = buildSet {
    if (supportsImport) {
        add(SourceCapability.IMPORT)
    } else {
        add(SourceCapability.EXTERNAL_LINK_ONLY)
    }
    if (this@sourceCapabilities is PagedBookSource) {
        add(SourceCapability.PAGED_CATALOG)
    }
    if (this@sourceCapabilities is RemoteMangaSource) {
        add(SourceCapability.REMOTE_MANGA)
    }
    if (this@sourceCapabilities is AuthenticatableSource) {
        add(SourceCapability.AUTH_REQUIRED)
    }
    if (this@sourceCapabilities is RankedCatalogSource) {
        add(SourceCapability.RANKED_CATALOG)
    }
    if (this@sourceCapabilities is LightweightRemoteMangaUpdateSource) {
        add(SourceCapability.LIGHTWEIGHT_UPDATE_CHECK)
    }
}
