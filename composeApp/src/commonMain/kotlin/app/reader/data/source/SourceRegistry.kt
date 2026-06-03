package app.reader.data.source

import app.reader.domain.model.SourceKind

/**
 * 书源注册中心：内存持有全部书源，按类别 / id 查询。
 *
 * M6 骨架仅注册 Mock 源；M7 接入真实站点时在此聚合更多 [BookSource] 实现。
 */
class SourceRegistry(
    private val sources: List<BookSource>,
) {
    fun all(): List<BookSource> = sources

    fun byKind(kind: SourceKind): List<BookSource> = sources.filter { it.kind == kind }

    fun byId(id: String): BookSource? = sources.firstOrNull { it.id == id }
}
