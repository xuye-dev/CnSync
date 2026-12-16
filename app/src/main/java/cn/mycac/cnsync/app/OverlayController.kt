package cn.mycac.cnsync.app

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import cn.mycac.cnsync.overlay.FloatingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 根据开关与就绪条件启动或停止悬浮服务。
 *
 * 就绪条件为：开关打开、已允许悬浮窗、已保存凭证且 root 未被明确拒绝。
 */
class OverlayController(private val context: Context, private val container: AppContainer) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 读取当前设置并同步悬浮服务。 */
    fun sync() {
        scope.launch {
            val enabled = container.settings.current().overlayEnabled
            val ready = container.permissions.overlayGranted() &&
                container.credentials.current() != null &&
                container.permissions.rootKnown() != false
            if (enabled && ready && !container.sync.state.value.running) start() else stop()
        }
    }

    /** 打开或关闭开关后同步。 */
    fun setEnabled(enabled: Boolean) {
        scope.launch {
            container.settings.setOverlayEnabled(enabled)
            sync()
        }
    }

    private fun start() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, FloatingService::class.java))
        } catch (_: IllegalStateException) {
            // 系统不允许后台启动前台服务时忽略，下次回到界面会再次同步。
        }
    }

    private fun stop() {
        context.stopService(Intent(context, FloatingService::class.java))
    }
}
