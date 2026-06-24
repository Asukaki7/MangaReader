package app.reader.feature.library

/** 书架封面来源：本地 FileVault 相对路径或可直接交给 Coil 的远程 URL。 */
internal sealed interface LibraryCover {
    data class Local(val relativePath: String) : LibraryCover
    data class Remote(val url: String) : LibraryCover
}

internal fun String?.toLibraryCover(): LibraryCover? {
    val value = this?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return if (value.startsWith("http://") || value.startsWith("https://")) {
        LibraryCover.Remote(value)
    } else {
        LibraryCover.Local(value)
    }
}
