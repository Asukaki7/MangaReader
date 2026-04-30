package app.reader.data.importer

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap

actual fun encodeBitmapToPng(bitmap: ImageBitmap): ByteArray? {
    return try {
        // 使用 Skia 编码为 PNG
        val pixelMap = bitmap.toPixelMap()
        val width = pixelMap.width
        val height = pixelMap.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val color = pixelMap[x, y]
                val a = (color.alpha * 255).toInt()
                val r = (color.red * 255).toInt()
                val g = (color.green * 255).toInt()
                val b = (color.blue * 255).toInt()
                pixels[y * width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val imageInfo = org.jetbrains.skia.ImageInfo(
            width, height,
            org.jetbrains.skia.ColorType.RGBA_8888,
            org.jetbrains.skia.ColorAlphaType.PREMUL,
        )
        val byteArray = ByteArray(width * height * 4)
        for (i in pixels.indices) {
            val px = pixels[i]
            byteArray[i * 4] = (px shr 16 and 0xFF).toByte() // R
            byteArray[i * 4 + 1] = (px shr 8 and 0xFF).toByte() // G
            byteArray[i * 4 + 2] = (px and 0xFF).toByte() // B
            byteArray[i * 4 + 3] = (px shr 24 and 0xFF).toByte() // A
        }
        val skiaImage = org.jetbrains.skia.Image.makeRaster(imageInfo, byteArray, width * 4)
        val pngData = skiaImage.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)
        pngData?.bytes
    } catch (_: Exception) {
        null
    }
}
