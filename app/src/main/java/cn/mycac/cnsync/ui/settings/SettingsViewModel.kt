package cn.mycac.cnsync.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.data.settings.AppSettings
import cn.mycac.cnsync.data.settings.FabSize
import cn.mycac.cnsync.domain.VerifyResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 设置页中只属于本页的临时状态。 */
data class SettingsUi(
    val replacing: Boolean = false,
    val input: String = "",
    val verifying: Boolean = false,
    val error: String? = null,
    val testing: Boolean = false,
    val root: Boolean? = null,
    val overlay: Boolean = false,
    val gameVersion: String? = null,
)

/** 设置页状态。 */
data class SettingsState(val settings: AppSettings = AppSettings(), val tokenHint: String? = null, val ui: SettingsUi = SettingsUi())

/** 设置：凭证、服务器、悬浮按钮、权限、记录与版本。 */
class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val ui = MutableStateFlow(SettingsUi())

    val state: StateFlow<SettingsState> = combine(container.settings.settings, container.credentials.hint, ui) { settings, hint, local ->
        SettingsState(settings, hint, local)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsState())

    /** 回到页面时刷新权限与游戏版本。 */
    fun refresh() {
        ui.update {
            it.copy(root = container.permissions.rootKnown(), overlay = container.permissions.overlayGranted(), gameVersion = container.game.versionName())
        }
        viewModelScope.launch {
            val root = container.permissions.requestRoot()
            ui.update { it.copy(root = root) }
        }
    }

    /** 展开或收起更换凭证。 */
    fun setReplacing(on: Boolean) = ui.update { it.copy(replacing = on, input = "", error = null) }

    /** 修改输入的新凭证。 */
    fun onInput(value: String) = ui.update { it.copy(input = value.trim(), error = null) }

    /** 验证新凭证，通过后替换旧凭证。 */
    fun replace() {
        val token = ui.value.input
        if (token.isEmpty() || ui.value.verifying) return
        ui.update { it.copy(verifying = true) }
        viewModelScope.launch {
            when (val result = container.session.verifyAndSave(token)) {
                is VerifyResult.Saved -> {
                    ui.update { it.copy(verifying = false, replacing = false, input = "") }
                    container.overlay.sync()
                }
                VerifyResult.Invalid -> ui.update { it.copy(verifying = false, error = "凭证无效或已被作废，旧凭证保持不变。") }
                is VerifyResult.Unreachable -> ui.update { it.copy(verifying = false, error = "${result.message}，旧凭证保持不变。") }
            }
        }
    }

    /** 清除凭证并隐藏悬浮按钮。 */
    fun clearCredential() {
        viewModelScope.launch {
            container.daily.save(container.daily.plan.value.copy(enabled = false))
            container.session.clear()
            container.overlay.sync()
        }
    }

    /** 测试连接。 */
    fun testConnection() {
        if (ui.value.testing) return
        ui.update { it.copy(testing = true) }
        viewModelScope.launch {
            container.session.testConnection()
            ui.update { it.copy(testing = false) }
        }
    }

    /** 打开或关闭悬浮按钮。 */
    fun setOverlay(enabled: Boolean) = container.overlay.setEnabled(enabled)

    /** 悬浮按钮大小。 */
    fun setFabSize(size: FabSize) = launch { container.settings.setFabSize(size) }

    /** 悬浮按钮不透明度。 */
    fun setOpacity(percent: Int) = launch { container.settings.setFabOpacity(percent) }

    /** 悬浮按钮回到右上角。 */
    fun resetPosition() = launch { container.settings.setFabPosition(-1, -1) }

    /** 修改保留条数并立即裁剪。 */
    fun setRetention(count: Int) = launch {
        container.settings.setRetention(count)
        container.records.trim(count)
    }

    /** 清空本机记录。 */
    fun clearRecords() = launch { container.records.clear() }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
