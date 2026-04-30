package app.reader.core

import androidx.compose.runtime.Composable

// 文件选择结果
data class PickedFile(
    val name: String,
    val data: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PickedFile) return false
        return name == other.name && data.contentEquals(other.data)
    }

    override fun hashCode(): Int = 31 * name.hashCode() + data.contentHashCode()
}

// 支持的文件类型
enum class PickerFileType(val mimeTypes: List<String>, val utTypes: List<String>) {
    PDF(listOf("application/pdf"), listOf("com.adobe.pdf")),
    CBZ(listOf("application/zip", "application/x-cbz"), listOf("public.zip-archive", "com.pkware.zip-archive")),
    IMAGE(listOf("image/*"), listOf("public.image")),
    TXT(listOf("text/plain"), listOf("public.plain-text")),
}

// 各平台实现文件选择器（单文件）
@Composable
expect fun rememberDocumentPickerLauncher(
    types: List<PickerFileType>,
    onResult: (PickedFile?) -> Unit,
): () -> Unit

// 多文件选择器（用于批量导入图片）
@Composable
expect fun rememberMultiDocumentPickerLauncher(
    types: List<PickerFileType>,
    onResult: (List<PickedFile>?) -> Unit,
): () -> Unit
