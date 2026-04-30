package app.reader.core

import androidx.compose.ui.graphics.ImageBitmap

// PDF 页面渲染器：按页渲染 PDF 为 ImageBitmap
interface PdfPageRenderer {
    val pageCount: Int
    fun renderPage(pageIndex: Int, width: Int): ImageBitmap?
    fun close()
}

expect fun createPdfRenderer(data: ByteArray): PdfPageRenderer?
