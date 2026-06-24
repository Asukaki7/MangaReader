package app.reader.domain.model

enum class BookType {
    PDF,
    CBZ,
    IMAGE_FOLDER,
    REMOTE_MANGA,
    TXT,
    EPUB,
}

data class Book(
    val id: String,
    val title: String,
    val type: BookType,
    val coverPath: String? = null,
    val filePath: String,
    val totalPages: Int = 0,
    val currentPage: Int = 0,
    val addedAt: Long = 0L,
    val lastReadAt: Long = 0L,
    val sourceId: String? = null,
    val sourceBookId: String? = null,
    val sourceUrl: String? = null,
)
