package app.reader.core

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import platform.CoreFoundation.CFDataRef
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGDataProviderCreateWithCFData
import platform.CoreGraphics.CGDataProviderRelease
import platform.CoreGraphics.CGPDFDocumentCreateWithProvider
import platform.CoreGraphics.CGPDFDocumentGetNumberOfPages
import platform.CoreGraphics.CGPDFDocumentGetPage
import platform.CoreGraphics.CGPDFDocumentRef
import platform.CoreGraphics.CGPDFDocumentRelease
import platform.CoreGraphics.CGPDFPageGetBoxRect
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGPDFMediaBox
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual fun createPdfRenderer(data: ByteArray): PdfPageRenderer? {
    if (data.isEmpty()) return null
    val nsData = data.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = data.size.toULong())
    }
    val cfData = CFBridgingRetain(nsData)?.reinterpret<kotlinx.cinterop.CPointed>()
    @Suppress("UNCHECKED_CAST")
    val provider = CGDataProviderCreateWithCFData(cfData as CFDataRef?)
    val document = CGPDFDocumentCreateWithProvider(provider)
    CGDataProviderRelease(provider)
    if (document == null) return null
    return IosPdfPageRenderer(document)
}

@OptIn(ExperimentalForeignApi::class)
private class IosPdfPageRenderer(
    private val document: CGPDFDocumentRef,
) : PdfPageRenderer {

    override val pageCount: Int
        get() = CGPDFDocumentGetNumberOfPages(document).toInt()

    override fun renderPage(pageIndex: Int, width: Int): ImageBitmap? {
        val page = CGPDFDocumentGetPage(document, (pageIndex + 1).toULong()) ?: return null
        val mediaBox = CGPDFPageGetBoxRect(page, kCGPDFMediaBox)
        val pdfWidth = mediaBox.useContents { size.width }
        val pdfHeight = mediaBox.useContents { size.height }
        val scale = width.toDouble() / pdfWidth
        val height = (pdfHeight * scale).toInt()

        val colorSpace = CGColorSpaceCreateDeviceRGB()
        // BGRA with premultiplied alpha
        val bitmapInfo = kCGBitmapByteOrder32Little or 1u // kCGImageAlphaPremultipliedFirst = 1
        val context = CGBitmapContextCreate(
            data = null,
            width = width.toULong(),
            height = height.toULong(),
            bitsPerComponent = 8u,
            bytesPerRow = (width * 4).toULong(),
            space = colorSpace,
            bitmapInfo = bitmapInfo,
        ) ?: return null

        CGContextTranslateCTM(context, 0.0, height.toDouble())
        CGContextScaleCTM(context, scale, -1.0 * scale)
        CGContextDrawPDFPage(context, page)

        val rawData = CGBitmapContextGetData(context) ?: run {
            CGContextRelease(context)
            return null
        }

        val byteCount = width * height * 4
        val pixels = ByteArray(byteCount)
        pixels.usePinned { pinned ->
            memcpy(pinned.addressOf(0), rawData, byteCount.toULong())
        }
        CGContextRelease(context)

        val imageInfo = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
        val skiaImage = org.jetbrains.skia.Image.makeRaster(imageInfo, pixels, width * 4)
        return skiaImage.toComposeImageBitmap()
    }

    override fun close() {
        CGPDFDocumentRelease(document)
    }
}
