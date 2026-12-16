package cn.mycac.cnsync.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.data.settings.ConnectionCheck
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 可上报部落卡片：人数取本机最近一次读到的名单。 */
data class ClanCard(val tag: String, val name: String, val region: String, val members: Int?)

/** 两项系统权限的当前状态，root 为空表示尚未检查。 */
data class PermissionState(val root: Boolean? = null, val overlay: Boolean = false)

/** 首页状态。 */
data class HomeState(
    val permissions: PermissionState = PermissionState(),
    val hasCredential: Boolean = false,
    val deviceName: String? = null,
    val connection: ConnectionCheck? = null,
    val overlayEnabled: Boolean = false,
    val clans: List<ClanCard> = emptyList(),
    val recent: List<ExtractRecord> = emptyList(),
) {
    /** 尚未满足的条件数。 */
    val missing: Int get() = listOf(permissions.root == true, permissions.overlay, hasCredential).count { !it }
}

/** 首页：汇总权限、凭证、可上报部落与最近记录。 */
class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val permissions = MutableStateFlow(PermissionState(container.permissions.rootKnown(), container.permissions.overlayGranted()))

    val state: StateFlow<HomeState> = combine(
        permissions,
        container.settings.settings,
        container.credentials.hint,
        container.records.records,
    ) { permission, settings, hint, records ->
        HomeState(
            permissions = permission,
            hasCredential = hint != null,
            deviceName = settings.device?.name,
            connection = settings.connection,
            overlayEnabled = settings.overlayEnabled,
            clans = settings.device?.clans.orEmpty().map { clan ->
                val latest = records.firstOrNull { it.kind == ExtractKind.MEMBERS && it.clanTag == clan.tag && it.members != null }
                ClanCard(clan.tag, clan.name, clan.region, latest?.members?.members?.size)
            },
            recent = records.take(3),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    init {
        viewModelScope.launch { container.records.load() }
    }

    /** 回到页面时重新检查权限并同步悬浮服务。 */
    fun refresh() {
        viewModelScope.launch {
            val root = container.permissions.requestRoot()
            permissions.value = PermissionState(root, container.permissions.overlayGranted())
            container.overlay.sync()
        }
    }

    /** 打开或关闭悬浮按钮。 */
    fun setOverlay(enabled: Boolean) = container.overlay.setEnabled(enabled)
}
