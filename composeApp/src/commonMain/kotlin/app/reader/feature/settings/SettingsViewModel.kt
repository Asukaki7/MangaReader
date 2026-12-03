package app.reader.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.clearCopyMangaAuthWebData
import app.reader.data.importer.currentTimeMillis
import app.reader.data.repository.CopyMangaPreferences
import app.reader.data.repository.CopyMangaPreferencesRepository
import app.reader.data.repository.MangaReaderPreferencesRepository
import app.reader.data.repository.NovelReaderPreferences
import app.reader.data.repository.NovelReaderPreferencesRepository
import app.reader.data.repository.OpdsPreferences
import app.reader.data.repository.OpdsPreferencesRepository
import app.reader.data.repository.SourceAuthPreferences
import app.reader.data.repository.SourceAuthPreferencesRepository
import app.reader.data.repository.RemoteMangaDownloadRepository
import app.reader.data.source.remote.VOMIC_MH_SOURCE_ID
import app.reader.data.source.remote.VOMIC_MH_SOURCE_NAME
import app.reader.data.source.remote.VomicMhAuthenticator
import app.reader.domain.model.MangaReadingMode
import app.reader.domain.model.NovelReaderTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val defaultMangaMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val novelPreferences: NovelReaderPreferences = NovelReaderPreferences(),
    val opdsPreferences: OpdsPreferences = OpdsPreferences(),
    val copyMangaPreferences: CopyMangaPreferences = CopyMangaPreferences(),
    val sourceAuthPreferences: SourceAuthPreferences = SourceAuthPreferences(),
    val copyMangaAuthMessage: String? = null,
    val sourceAuthMessage: String? = null,
    val remoteMangaCacheMessage: String? = null,
    val sourceAuthInProgress: Boolean = false,
    val remoteMangaDownloadInProgress: Boolean = false,
)

class SettingsViewModel(
    private val mangaPreferencesRepository: MangaReaderPreferencesRepository,
    private val novelPreferencesRepository: NovelReaderPreferencesRepository,
    private val opdsPreferencesRepository: OpdsPreferencesRepository,
    private val copyMangaPreferencesRepository: CopyMangaPreferencesRepository,
    private val sourceAuthPreferencesRepository: SourceAuthPreferencesRepository,
    private val remoteMangaDownloadRepository: RemoteMangaDownloadRepository,
    private val vomicMhAuthenticator: VomicMhAuthenticator,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            mangaPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(defaultMangaMode = preferences.defaultMode) }
            }
        }
        viewModelScope.launch {
            novelPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(novelPreferences = preferences) }
            }
        }
        viewModelScope.launch {
            opdsPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(opdsPreferences = preferences) }
            }
        }
        viewModelScope.launch {
            copyMangaPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(copyMangaPreferences = preferences) }
            }
        }
        viewModelScope.launch {
            sourceAuthPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(sourceAuthPreferences = preferences) }
            }
        }
        viewModelScope.launch {
            remoteMangaDownloadRepository.taskState.collect { task ->
                _state.update { it.copy(remoteMangaDownloadInProgress = task?.isRunning == true) }
            }
        }
    }

    fun setDefaultMangaMode(mode: MangaReadingMode) {
        viewModelScope.launch {
            mangaPreferencesRepository.setDefaultMode(mode)
        }
    }

    fun increaseNovelFontSize() {
        viewModelScope.launch {
            novelPreferencesRepository.setFontSize(_state.value.novelPreferences.fontSizeSp + 1)
        }
    }

    fun decreaseNovelFontSize() {
        viewModelScope.launch {
            novelPreferencesRepository.setFontSize(_state.value.novelPreferences.fontSizeSp - 1)
        }
    }

    fun increaseNovelLineHeight() {
        viewModelScope.launch {
            novelPreferencesRepository.setLineHeight(_state.value.novelPreferences.lineHeightMultiplier + 0.1f)
        }
    }

    fun decreaseNovelLineHeight() {
        viewModelScope.launch {
            novelPreferencesRepository.setLineHeight(_state.value.novelPreferences.lineHeightMultiplier - 0.1f)
        }
    }

    fun setNovelTheme(theme: NovelReaderTheme) {
        viewModelScope.launch {
            novelPreferencesRepository.setTheme(theme)
        }
    }

    fun setOpdsFeedUrl(url: String) {
        viewModelScope.launch {
            opdsPreferencesRepository.setFeedUrl(url)
        }
    }

    fun saveCopyMangaToken(token: String) {
        val safeToken = token.trim()
        if (safeToken.isBlank()) {
            setCopyMangaAuthMessage("未检测到拷贝漫画登录态，请先完成登录")
            return
        }
        viewModelScope.launch {
            copyMangaPreferencesRepository.saveToken(
                token = safeToken,
                authorizedAt = currentTimeMillis(),
            )
            _state.update { it.copy(copyMangaAuthMessage = "拷贝漫画授权已保存") }
        }
    }

    fun clearCopyMangaAuthorization() {
        viewModelScope.launch {
            copyMangaPreferencesRepository.clearToken()
            val clearedWebData = clearCopyMangaAuthWebData()
            val message = if (clearedWebData) {
                "已清除拷贝漫画授权和网页登录态"
            } else {
                "已清除拷贝漫画授权；网页登录态可能已为空"
            }
            _state.update { it.copy(copyMangaAuthMessage = message) }
        }
    }

    fun setCopyMangaAuthMessage(message: String) {
        _state.update { it.copy(copyMangaAuthMessage = message) }
    }

    fun clearCopyMangaAuthMessage() {
        _state.update { it.copy(copyMangaAuthMessage = null) }
    }

    fun loginVomicMh(identity: String, password: String) {
        val safeIdentity = identity.trim()
        if (safeIdentity.isBlank()) {
            setSourceAuthMessage("请输入 vomic漫+ 账号")
            return
        }
        if (password.isBlank()) {
            setSourceAuthMessage("请输入 vomic漫+ 密码")
            return
        }
        if (_state.value.sourceAuthInProgress) return

        viewModelScope.launch {
            _state.update { it.copy(sourceAuthInProgress = true, sourceAuthMessage = "正在登录 vomic漫+") }
            val outcome = runCatching {
                vomicMhAuthenticator.login(identity = safeIdentity, password = password)
            }
            outcome.fold(
                onSuccess = { session ->
                    sourceAuthPreferencesRepository.saveToken(
                        sourceId = VOMIC_MH_SOURCE_ID,
                        token = session.token,
                        authorizedAt = currentTimeMillis(),
                    )
                    val userLabel = session.userName?.let { "：$it" }.orEmpty()
                    _state.update {
                        it.copy(
                            sourceAuthInProgress = false,
                            sourceAuthMessage = "$VOMIC_MH_SOURCE_NAME 授权已保存$userLabel",
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            sourceAuthInProgress = false,
                            sourceAuthMessage = error.message?.takeIf(String::isNotBlank)
                                ?: "$VOMIC_MH_SOURCE_NAME 登录失败，请稍后重试",
                        )
                    }
                },
            )
        }
    }

    fun clearSourceAuthorization(sourceId: String, sourceName: String) {
        viewModelScope.launch {
            sourceAuthPreferencesRepository.clearToken(sourceId)
            _state.update { it.copy(sourceAuthMessage = "已清除$sourceName 授权") }
        }
    }

    fun setSourceAuthMessage(message: String) {
        _state.update { it.copy(sourceAuthMessage = message) }
    }

    fun clearSourceAuthMessage() {
        _state.update { it.copy(sourceAuthMessage = null) }
    }

    fun clearMessages() {
        _state.update {
            it.copy(copyMangaAuthMessage = null, sourceAuthMessage = null, remoteMangaCacheMessage = null)
        }
    }

    fun clearRemoteMangaCache() {
        viewModelScope.launch {
            val message = try {
                remoteMangaDownloadRepository.clearAll()
                "已清理漫画图片缓存与离线下载"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "漫画图片缓存清理失败，请稍后重试"
            }
            _state.update { it.copy(remoteMangaCacheMessage = message) }
        }
    }
}
