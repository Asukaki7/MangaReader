package app.reader.core

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer as AndroidPdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

actual fun createPdfRenderer(data: ByteArray): PdfPageRenderer? {
    return try {
        val tempFile = File.createTempFile("pdf_render_", ".pdf")
        tempFile.writeBytes(data)
        AndroidPdfPageRenderer(tempFile)
    } catch (_: Exception) {
        null
    }
}

private class AndroidPdfPageRenderer(
    private val tempFile: File,
) : PdfPageRenderer {

    private val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = AndroidPdfRenderer(pfd)

    override val pageCount: Int get() = renderer.pageCount

    override fun renderPage(pageIndex: Int, width: Int): ImageBitmap? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null
        val page = renderer.openPage(pageIndex)
        val scale = width.toFloat() / page.width
        val height = (page.height * scale).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        page.render(bitmap, null, null, AndroidPdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        page.close()
        return bitmap.asImageBitmap()
    }

    override fun close() {
        renderer.close()
        pfd.close()
        tempFile.delete()
    }
}
