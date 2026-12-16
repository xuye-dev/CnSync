package cn.mycac.cnsync.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import cn.mycac.cnsync.ui.common.container
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 每天按照手机本地时间执行一次。
 * 每次重新计算下一次本地时刻，跨时区或夏令时不使用固定毫秒间隔。
 */
data class Plan(val enabled: Boolean = false, val minutes: Int = 300) {
    val display: String get() = "%02d:%02d".format(minutes / 60, minutes % 60)

    /** 选择今天尚未到达的时刻，否则使用明天。 */
    fun next(now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime {
        val time = java.time.LocalTime.of(minutes / 60, minutes % 60)
        val today = now.toLocalDate().atTime(time).atZone(now.zone)
        return if (today > now) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }
}

/**
 * 单一计划和系统闹钟共用一个标识。
 * 精确闹钟未获授权时提示用户授权，避免显示虚假的定时状态。
 */
class DailyPlan(private val context: Context) {
    private val prefs = context.getSharedPreferences("daily_sync", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    val plan = MutableStateFlow(Plan(prefs.getBoolean("on", false), prefs.getInt("minutes", Plan().minutes)))

    val autoStart = MutableStateFlow(prefs.getBoolean("auto_start", true))

    /** 关闭自启动只影响下次开机，不取消本次开机期间的定时任务。 */
    fun setAutoStart(enabled: Boolean) {
        prefs.edit().putBoolean("auto_start", enabled).apply()
        autoStart.value = enabled
    }

    /** 手机重启后，关闭自启动的用户需先手动进入助手才恢复后台计划。 */
    fun canRestoreInBackground(): Boolean = autoStart.value ||
        prefs.getInt("opened_boot", -1) == bootCount()

    /** 记录本次已手动打开，允许随后改时区及应用更新时重排闹钟。 */
    fun onAppOpened() {
        prefs.edit().putInt("opened_boot", bootCount()).apply()
        restore()
    }

    /** 按设备的开机次数区分同一开机周期内的应用进程重建。 */
    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -2)

    /** 检查系统闹钟授权。 */
    fun permitted() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** 存储后替换旧计划，停用时同时撤销闹钟。 */
    fun save(value: Plan): Boolean {
        require(value.minutes in 0..1439)
        if (value.enabled && !permitted()) return false
        val alarm = PendingIntent.getBroadcast(
            context, 17, Intent(context, PlanReceiver::class.java).setAction(RUN),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            if (value.enabled) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, value.next().toInstant().toEpochMilli(), alarm)
            } else {
                alarms.cancel(alarm)
            }
        } catch (_: SecurityException) {
            return false
        }
        prefs.edit().putBoolean("on", value.enabled).putInt("minutes", value.minutes).apply()
        plan.value = value
        return true
    }

    /** 应用恢复时重新核对系统授权，权限撤销后关闭失效计划。 */
    fun restore() {
        val current = plan.value
        if (!save(current) && current.enabled) save(current.copy(enabled = false))
    }

    companion object {
        const val RUN = "cn.mycac.cnsync.DAILY"
    }
}

/**
 * 重启、更新、改时区或重新授权后恢复下一次计划。
 * 只有本应用的闹钟回调会真正启动同步。
 */
class PlanReceiver : BroadcastReceiver() {
    /** 先排入下一次执行，避免本次失败影响次日。 */
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.container
        if (intent.action == DailyPlan.RUN) {
            val current = app.daily.plan.value
            if (current.enabled && app.daily.save(current)) SyncService.start(context, scheduled = true)
            return
        }
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && !app.daily.autoStart.value) return
        if (!app.daily.canRestoreInBackground()) return
        app.daily.restore()
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            app.overlay.sync()
        }
    }
}
