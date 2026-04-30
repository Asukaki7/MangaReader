package app.reader.data.importer

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

actual fun extractZipEntries(data: ByteArray): List<Pair<String, ByteArray>> {
    val result = mutableListOf<Pair<String, ByteArray>>()
    ZipInputStream(ByteArrayInputStream(data)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            if (!entry.isDirectory) {
                val bytes = zis.readBytes()
                result.add(entry.name to bytes)
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
    return result
}
