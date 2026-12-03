package app.reader.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.interop.LocalUIViewController
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.lastPathComponent
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.UniformTypeIdentifiers.UTTypeZIP
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.concurrent.AtomicReference

@Composable
actual fun rememberDocumentPickerLauncher(
    types: List<PickerFileType>,
    onResult: (PickedFile?) -> Unit,
): () -> Unit {
    val viewController = LocalUIViewController.current
    val launcher = remember(types) {
        IosDocumentPickerLauncher(types, viewController) { files ->
            onResult(files?.firstOrNull())
        }
    }
    return { launcher.launch() }
}

@Composable
actual fun rememberMultiDocumentPickerLauncher(
    types: List<PickerFileType>,
    onResult: (List<PickedFile>?) -> Unit,
): () -> Unit {
    val viewController = LocalUIViewController.current
    val isImageOnly = types.all { it == PickerFileType.IMAGE }
    val launcher = remember<IosPickerLauncher>(types) {
        if (isImageOnly) {
            IosPhotoPickerLauncher(viewController, onResult)
        } else {
            IosDocumentPickerLauncher(types, viewController) { files -> onResult(files) }
        }
    }
    return { launcher.launch() }
}

// ── 通用 Launcher 接口 ──

private interface IosPickerLauncher {
    fun launch()
}

// ── PHPicker：图片多选（不依赖 LaunchServices，模拟器/真机均可用） ──

private class IosPhotoPickerLauncher(
    private val hostVC: UIViewController,
    private val onResult: (List<PickedFile>?) -> Unit,
) : IosPickerLauncher {
    private var retainedDelegate: Any? = null

    override fun launch() {
        val config = PHPickerConfiguration()
        config.selectionLimit = 0
        config.filter = PHPickerFilter.imagesFilter

        val delegate = createDelegate()
        retainedDelegate = delegate

        val picker = PHPickerViewController(configuration = config)
        picker.delegate = delegate

        hostVC.presentViewController(picker, animated = true, completion = null)
    }

    private fun createDelegate(): PHPickerViewControllerDelegateProtocol {
        val launcher = this
        return object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, completion = null)

                val results = didFinishPicking.filterIsInstance<PHPickerResult>()
                if (results.isEmpty()) {
                    launcher.retainedDelegate = null
                    onResult(null)
                    return
                }

                val collected = AtomicReference(emptyList<PickedFile>())
                val remaining = kotlin.concurrent.AtomicInt(results.size)

                results.forEachIndexed { index, result ->
                    val provider = result.itemProvider
                    val typeId = provider.registeredTypeIdentifiers.firstOrNull() as? String
                        ?: "public.image"

                    provider.loadDataRepresentationForTypeIdentifier(typeId) { nsData, _ ->
                        if (nsData != null) {
                            val ext = extensionForTypeId(typeId)
                            val name = "image_${(index + 1).toString().padStart(4, '0')}.$ext"
                            nsDataToByteArray(nsData)?.let { bytes ->
                                while (true) {
                                    val current = collected.value
                                    val updated = current + PickedFile(name, bytes)
                                    if (collected.compareAndSet(current, updated)) break
                                }
                            }
                        }
                        if (remaining.decrementAndGet() == 0) {
                            launcher.retainedDelegate = null
                            val files = collected.value
                            onResult(files.ifEmpty { null })
                        }
                    }
                }
            }
        }
    }
}

private fun extensionForTypeId(typeId: String): String = when {
    typeId.contains("jpeg") || typeId.contains("jpg") -> "jpg"
    typeId.contains("png") -> "png"
    typeId.contains("gif") -> "gif"
    typeId.contains("webp") -> "webp"
    typeId.contains("heic") || typeId.contains("heif") -> "heic"
    typeId.contains("bmp") -> "bmp"
    else -> "jpg"
}

// ── UIDocumentPicker：文档选择（PDF/CBZ/TXT 等） ──

private class IosDocumentPickerLauncher(
    private val types: List<PickerFileType>,
    private val hostVC: UIViewController,
    private val onResult: (List<PickedFile>?) -> Unit,
) : IosPickerLauncher {
    private var retainedDelegate: Any? = null

    override fun launch() {
        val utTypes = types.flatMap { type ->
            type.utTypes.mapNotNull { UTType.typeWithIdentifier(it) }
        }.ifEmpty {
            listOf(UTTypePDF, UTTypeZIP, UTTypeImage, UTTypePlainText)
        }

        val delegate = createDelegate()
        retainedDelegate = delegate

        val picker = UIDocumentPickerViewController(
            forOpeningContentTypes = utTypes,
            asCopy = true,
        )
        picker.allowsMultipleSelection = false
        picker.delegate = delegate

        hostVC.presentViewController(picker, animated = true, completion = null)
    }

    private fun createDelegate(): UIDocumentPickerDelegateProtocol {
        val launcher = this
        return object : NSObject(), UIDocumentPickerDelegateProtocol {
            @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
            override fun documentPicker(
                controller: UIDocumentPickerViewController,
                didPickDocumentsAtURLs: List<*>,
            ) {
                launcher.retainedDelegate = null
                val urls = didPickDocumentsAtURLs.filterIsInstance<NSURL>()
                if (urls.isEmpty()) {
                    onResult(null)
                    return
                }
                val files = urls.mapNotNull { it.readAsPickedFile() }
                onResult(files.ifEmpty { null })
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                launcher.retainedDelegate = null
                onResult(null)
            }
        }
    }
}

// ── 工具函数 ──

@OptIn(ExperimentalForeignApi::class)
internal fun NSURL.readAsPickedFile(): PickedFile? {
    val hasSecurityAccess = startAccessingSecurityScopedResource()
    try {
        val name = lastPathComponent ?: "unknown"
        val nsData = NSData.dataWithContentsOfURL(this) ?: return null
        return nsDataToByteArray(nsData)?.let { PickedFile(name, it) }
    } finally {
        if (hasSecurityAccess) stopAccessingSecurityScopedResource()
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun nsDataToByteArray(nsData: NSData): ByteArray? {
    val size = nsData.length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).also { arr ->
        arr.usePinned { pinned ->
            memcpy(pinned.addressOf(0), nsData.bytes, nsData.length)
        }
    }
}
