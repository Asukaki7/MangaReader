package app.reader.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

actual fun decodeNovelText(data: ByteArray): NovelTextDecodeResult {
    data.decodeByBom()?.let { return it }

    decodeStrict(data, StandardCharsets.UTF_8)?.let {
        return NovelTextDecodeResult(text = it, encoding = "UTF-8")
    }

    // GB18030 向下兼容 GBK/GB2312，是中文网络小说 TXT 最常见的非 UTF-8 编码。
    decodeStrict(data, Charset.forName("GB18030"))?.let {
        return NovelTextDecodeResult(text = it, encoding = "GB18030")
    }

    return NovelTextDecodeResult(
        text = data.toString(StandardCharsets.UTF_8),
        encoding = "UTF-8(replacement)",
    )
}

private fun ByteArray.decodeByBom(): NovelTextDecodeResult? {
    if (size >= 3 && this[0] == 0xEF.toByte() && this[1] == 0xBB.toByte() && this[2] == 0xBF.toByte()) {
        return NovelTextDecodeResult(
            text = copyOfRange(3, size).toString(StandardCharsets.UTF_8),
            encoding = "UTF-8 BOM",
        )
    }
    if (size >= 2 && this[0] == 0xFF.toByte() && this[1] == 0xFE.toByte()) {
        return NovelTextDecodeResult(
            text = copyOfRange(2, size).toString(StandardCharsets.UTF_16LE),
            encoding = "UTF-16LE BOM",
        )
    }
    if (size >= 2 && this[0] == 0xFE.toByte() && this[1] == 0xFF.toByte()) {
        return NovelTextDecodeResult(
            text = copyOfRange(2, size).toString(StandardCharsets.UTF_16BE),
            encoding = "UTF-16BE BOM",
        )
    }
    return null
}

private fun decodeStrict(data: ByteArray, charset: Charset): String? =
    try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(data))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }
