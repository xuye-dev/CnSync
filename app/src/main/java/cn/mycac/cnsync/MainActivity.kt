package cn.mycac.cnsync

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import cn.mycac.cnsync.ui.common.container
import cn.mycac.cnsync.ui.navigation.AppNavigation
import cn.mycac.cnsync.ui.navigation.Destination
import cn.mycac.cnsync.ui.theme.CnSyncTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 唯一的界面入口；悬浮窗通过附加参数打开指定页面。 */
class MainActivity : ComponentActivity() {

    private var request by mutableStateOf<Destination?>(null)

    /** 读取是否已保存凭证后再决定起始页。 */
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        container.daily.onAppOpened()
        container.overlay.sync()
        request = destinationOf(intent)
        lifecycleScope.launch {
            val startAtSetup = container.credentials.hint.first() == null
            setContent {
                CnSyncTheme {
                    AppNavigation(startAtSetup, request) { request = null }
                }
            }
        }
    }

    /** 已打开时再次由悬浮窗唤起。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        request = destinationOf(intent)
    }

    companion object {
        private const val EXTRA_DESTINATION = "destination"
        private const val EXTRA_RECORD_ID = "record_id"

        /** 打开指定页面的意图。 */
        fun intent(context: Context, destination: Destination): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .apply {
                    when (destination) {
                        is Destination.Record -> putExtra(EXTRA_DESTINATION, "record").putExtra(EXTRA_RECORD_ID, destination.id)
                        Destination.Settings -> putExtra(EXTRA_DESTINATION, "settings")
                        Destination.Setup -> putExtra(EXTRA_DESTINATION, "setup")
                        Destination.Progress -> putExtra(EXTRA_DESTINATION, "progress")
                    }
                }

        /** 从意图附加参数解析要打开的页面。 */
        private fun destinationOf(intent: Intent?): Destination? = when (intent?.getStringExtra(EXTRA_DESTINATION)) {
            "record" -> intent.getStringExtra(EXTRA_RECORD_ID)?.let { Destination.Record(it) }
            "settings" -> Destination.Settings
            "setup" -> Destination.Setup
            "progress" -> Destination.Progress
            else -> null
        }
    }
}
