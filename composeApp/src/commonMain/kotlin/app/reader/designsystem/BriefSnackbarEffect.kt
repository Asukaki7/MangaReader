package app.reader.designsystem

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val BRIEF_SNACKBAR_DURATION_MS = 1_400L

/** 用于缓存加入、删除等轻量操作反馈，避免 Material 默认 Snackbar 停留过久。 */
@Composable
fun BriefSnackbarEffect(
    message: String?,
    hostState: SnackbarHostState,
    onConsumed: () -> Unit,
) {
    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        val showJob = launch {
            hostState.showSnackbar(
                message = text,
                duration = SnackbarDuration.Indefinite,
            )
        }
        // SnackbarHostState 会串行排队；从真正显示当前消息后再开始计时，避免误关前一条重要提示。
        while (showJob.isActive && hostState.currentSnackbarData?.visuals?.message != text) {
            delay(16L)
        }
        if (!showJob.isActive) {
            onConsumed()
            return@LaunchedEffect
        }
        delay(BRIEF_SNACKBAR_DURATION_MS)
        hostState.currentSnackbarData
            ?.takeIf { it.visuals.message == text }
            ?.dismiss()
        showJob.join()
        onConsumed()
    }
}
