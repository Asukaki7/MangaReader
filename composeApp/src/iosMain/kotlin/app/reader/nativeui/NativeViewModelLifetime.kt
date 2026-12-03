package app.reader.nativeui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import app.reader.startIosReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import org.koin.core.parameter.ParametersDefinition

// 直接创建的原生页面没有 Compose 的 ViewModelStoreOwner，由 UIKit 路由显式释放。
internal class NativeViewModelLifetime<T : ViewModel>(val viewModel: T) {
    private val store = ViewModelStore().apply { put("model", viewModel) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun <S> observe(flow: Flow<S>, callback: (S) -> Unit): NativeReaderObservation =
        NativeReaderObservation(scope.launch { flow.collect(callback) })

    fun close() {
        scope.cancel()
        store.clear()
    }
}

internal inline fun <reified T : ViewModel> nativeViewModel(noinline parameters: ParametersDefinition? = null): NativeViewModelLifetime<T> {
    startIosReader()
    return NativeViewModelLifetime(KoinPlatform.getKoin().get<T>(parameters = parameters))
}
