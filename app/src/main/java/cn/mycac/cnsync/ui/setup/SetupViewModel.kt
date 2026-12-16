package cn.mycac.cnsync.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.domain.VerifyResult
import cn.mycac.cnsync.model.DeviceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 首次设置状态。 */
data class SetupState(
    val gameVersion: String? = null,
    val root: Boolean? = null,
    val checkingRoot: Boolean = false,
    val overlay: Boolean = false,
    val serverUrl: String = "",
    val input: String = "",
    val verifying: Boolean = false,
    val error: String? = null,
    val device: DeviceInfo? = null,
) {
    /** 当前所在步骤，三步都完成时为 0。 */
    val currentStep: Int
        get() = when {
            root != true -> 1
            !overlay -> 2
            device == null -> 3
            else -> 0
        }
}

/** 首次设置：root、悬浮窗与上报凭证三步。 */
class SetupViewModel(private val container: AppContainer) : ViewModel() {

    private val mutable = MutableStateFlow(SetupState())
    val state: StateFlow<SetupState> = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = container.credentials.hint.first() != null
            if (saved) {
                val device = container.settings.current().device
                val server = container.credentials.serverUrl.first()
                mutable.update { it.copy(device = device, serverUrl = server) }
            }
        }
    }

    /** 回到页面时刷新游戏与权限状态。 */
    fun refresh() {
        mutable.update { it.copy(gameVersion = container.game.versionName(), overlay = container.permissions.overlayGranted()) }
        checkRoot()
    }

    /** 请求 root 授权。 */
    fun checkRoot() {
        if (mutable.value.checkingRoot) return
        mutable.update { it.copy(checkingRoot = true) }
        viewModelScope.launch {
            val granted = container.permissions.requestRoot()
            mutable.update { it.copy(root = granted, checkingRoot = false) }
        }
    }

    /** 记录手动填写的服务器地址。 */
    fun onServerUrl(value: String) = mutable.update { it.copy(serverUrl = value, error = null) }

    /** 修改输入的凭证。 */
    fun onInput(value: String) = mutable.update { it.copy(input = value.trim(), error = null) }

    /** 验证并保存凭证。 */
    fun verify() {
        val form = mutable.value
        if (form.serverUrl.isBlank() || form.input.isEmpty() || form.verifying) return
        mutable.update { it.copy(verifying = true, error = null) }
        viewModelScope.launch {
            when (val result = container.session.verifyAndSave(form.serverUrl, form.input)) {
                is VerifyResult.Saved -> mutable.update { it.copy(verifying = false, device = result.device, input = "") }
                VerifyResult.Invalid -> mutable.update {
                    it.copy(verifying = false, error = "凭证无效或已被作废。请让部落首领在管理端重新生成，再粘贴到这里。")
                }
                is VerifyResult.Unreachable -> mutable.update { it.copy(verifying = false, error = "${result.message}，设置未保存。") }
            }
        }
    }

    /** 完成设置：默认打开悬浮按钮。 */
    fun finish() = container.overlay.setEnabled(true)
}
