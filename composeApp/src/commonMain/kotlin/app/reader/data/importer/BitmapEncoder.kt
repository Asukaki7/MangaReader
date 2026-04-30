package app.reader.data.importer

import androidx.compose.ui.graphics.ImageBitmap

// 将 ImageBitmap 编码为 PNG 字节数组
// 各平台实现不同，这里提供 common 层的 expect
expect fun encodeBitmapToPng(bitmap: ImageBitmap): ByteArray?
