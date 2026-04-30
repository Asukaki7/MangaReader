package app.reader.domain.model

data class ReadingProgress(
    val bookId: String,
    val chapterId: String? = null,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val lastReadAt: Long = 0L,
) {
    val progressPercent: Float
        get() = if (totalPages > 0) currentPage.toFloat() / totalPages else 0f
}
