package app.reader.domain.model

enum class NovelReaderTheme {
    PAPER,
    NIGHT,
    OLED,
    GREEN,
}

fun NovelReaderTheme.label(): String = when (this) {
    NovelReaderTheme.PAPER -> "米黄"
    NovelReaderTheme.NIGHT -> "夜间"
    NovelReaderTheme.OLED -> "OLED"
    NovelReaderTheme.GREEN -> "护眼绿"
}
