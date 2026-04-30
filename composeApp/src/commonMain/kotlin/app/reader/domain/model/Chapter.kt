package app.reader.domain.model

data class Chapter(
    val id: String,
    val bookId: String,
    val title: String,
    val index: Int,
    val filePath: String,
    val pageCount: Int = 0,
)
