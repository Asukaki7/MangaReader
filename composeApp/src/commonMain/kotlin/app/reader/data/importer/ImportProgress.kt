package app.reader.data.importer

/**
 * 导入过程的可观测状态。
 *
 * [current]/[total] 按「可计数的最小工作单元」表达：远程漫画按图片页，章节化小说按章节。
 * 当 total 为 0 时表示当前阶段无法预估总量，UI 应展示不确定进度。
 */
data class ImportProgress(
    val phase: ImportPhase,
    val message: String,
    val current: Int = 0,
    val total: Int = 0,
) {
    val fraction: Float?
        get() {
            if (total <= 0) return null
            return current.coerceIn(0, total).toFloat() / total
        }

    val counterText: String?
        get() {
            if (total <= 0) return null
            return "${current.coerceIn(0, total)}/$total"
        }
}

enum class ImportPhase {
    PREPARING,
    FETCHING_CONTENT,
    DOWNLOADING,
    WRITING,
    SAVING,
    DONE,
}

internal fun reportImportProgress(
    progress: ImportProgress,
    onProgress: (ImportProgress) -> Unit,
) {
    val counter = progress.counterText?.let { " $it" }.orEmpty()
    println("[ImportProgress][${progress.phase}] ${progress.message}$counter")
    onProgress(progress)
}
