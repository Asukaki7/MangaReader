package app.reader.core

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFStringConvertEncodingToNSStringEncoding
import platform.CoreFoundation.kCFStringEncodingGB_18030_2000
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSStringEncoding
import platform.Foundation.NSUTF16BigEndianStringEncoding
import platform.Foundation.NSUTF16LittleEndianStringEncoding
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual fun decodeNovelText(data: ByteArray): NovelTextDecodeResult {
    data.decodeByBom()?.let { return it }

    decodeWithEncoding(data, NSUTF8StringEncoding)?.let {
        return NovelTextDecodeResult(text = it, encoding = "UTF-8")
    }

    val gb18030 = CFStringConvertEncodingToNSStringEncoding(kCFStringEncodingGB_18030_2000.toUInt())
    decodeWithEncoding(data, gb18030)?.let {
        return NovelTextDecodeResult(text = it, encoding = "GB18030")
    }

    return NovelTextDecodeResult(
        text = data.decodeToString(),
        encoding = "UTF-8(replacement)",
    )
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun ByteArray.decodeByBom(): NovelTextDecodeResult? {
    if (size >= 3 && this[0] == 0xEF.toByte() && this[1] == 0xBB.toByte() && this[2] == 0xBF.toByte()) {
        return decodeWithEncoding(copyOfRange(3, size), NSUTF8StringEncoding)
            ?.let { NovelTextDecodeResult(text = it, encoding = "UTF-8 BOM") }
    }
    if (size >= 2 && this[0] == 0xFF.toByte() && this[1] == 0xFE.toByte()) {
        return decodeWithEncoding(copyOfRange(2, size), NSUTF16LittleEndianStringEncoding)
            ?.let { NovelTextDecodeResult(text = it, encoding = "UTF-16LE BOM") }
    }
    if (size >= 2 && this[0] == 0xFE.toByte() && this[1] == 0xFF.toByte()) {
        return decodeWithEncoding(copyOfRange(2, size), NSUTF16BigEndianStringEncoding)
            ?.let { NovelTextDecodeResult(text = it, encoding = "UTF-16BE BOM") }
    }
    return null
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun decodeWithEncoding(data: ByteArray, encoding: NSStringEncoding): String? {
    if (data.isEmpty()) return ""

    val nsData = data.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = data.size.toULong())
    }
    return NSString.create(data = nsData, encoding = encoding)?.toString()
}
