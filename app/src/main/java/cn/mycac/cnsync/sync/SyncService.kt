package cn.mycac.cnsync.sync

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import cn.mycac.cnsync.MainActivity
import cn.mycac.cnsync.ui.navigation.Destination
import cn.mycac.cnsync.R
import cn.mycac.cnsync.ui.common.container
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 切入游戏后保持任务运行，通知显示本次进度。
 * 闹钟与立即同步共用一个服务，不允许任务重叠。
 */
class SyncService : LifecycleService() {
    private var task: Job? = null

    /** 先显示可返回助手的通知，再启动耗时操作。 */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (task?.isActive == true) return START_NOT_STICKY
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("sync", "自动同步", NotificationManager.IMPORTANCE_LOW))
        val back = PendingIntent.getActivity(this, 4, MainActivity.intent(this, Destination.Progress), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = Notification.Builder(this, "sync").setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(back).setOnlyAlertOnce(true).setContentTitle("国服同步助手")
        startForeground(204, note.setContentText("准备同步").build())
        val preview = intent?.getBooleanExtra("preview", false) == true
        task = lifecycleScope.launch {
            val lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cnsync:daily")
            lock.acquire(240_000)
            val observer = launch {
                container.sync.state.collect {
                    if (it.running) manager.notify(204, note.setContentText(it.messages[it.stage]).setProgress(6, it.stage, false).build())
                }
            }
            try {
                if (intent == null) container.sync.restoreScript()
                else if (!intent.getBooleanExtra("scheduled", false) || container.daily.plan.value.enabled) {
                    container.sync.run(preview)
                }
            } finally {
                observer.cancel()
                if (lock.isHeld) lock.release()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    companion object {
        /** 只有本机页面或本机闹钟可请求启动。 */
        fun start(context: Context, preview: Boolean = false, scheduled: Boolean = false) {
            val intent = Intent(context, SyncService::class.java)
                .putExtra("preview", preview).putExtra("scheduled", scheduled)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
