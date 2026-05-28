package app.reader.core

data class NovelTextDecodeResult(
    val text: String,
    val encoding: String,
)

/**
 * 小说 TXT 的编码来源复杂，commonMain 不直接依赖平台 Charset/NSString。
 * actual 实现按 BOM、严格 UTF-8、GB18030 的顺序尝试，最后保底返回平台默认的 UTF-8 替换解码。
 */
expect fun decodeNovelText(data: ByteArray): NovelTextDecodeResult
