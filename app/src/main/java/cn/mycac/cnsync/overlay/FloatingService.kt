package cn.mycac.cnsync.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import cn.mycac.cnsync.MainActivity
import cn.mycac.cnsync.R
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.domain.LeagueProgress
import cn.mycac.cnsync.domain.ProgressStep
import cn.mycac.cnsync.domain.RecordPresenter
import cn.mycac.cnsync.domain.WarScore
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractRecord
import cn.mycac.cnsync.model.RecordStatus
import cn.mycac.cnsync.ui.common.container
import cn.mycac.cnsync.ui.navigation.Destination
import cn.mycac.cnsync.ui.theme.Palette
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 游戏上方的悬浮提取：前台服务持有悬浮按钮与浮层两个窗口。
 *
 * 只在应用开关打开且条件满足时运行；提取与上传复用应用内的同一业务流程，结果写入本机记录。
 */
class FloatingService : LifecycleService(), SavedStateRegistryOwner {

    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private lateinit var app: AppContainer
    private lateinit var windowContext: Context
    private lateinit var windowManager: WindowManager
    private lateinit var fab: FabWindow
    private lateinit var panel: PanelWindow
    private val state = MutableStateFlow<OverlayState>(OverlayState.Idle)
    private val fabSize = MutableStateFlow(42)
    private var job: Job? = null

    /** 创建前台通知与两个悬浮窗口。 */
    override fun onCreate() {
        savedState.performAttach()
        savedState.performRestore(null)
        super.onCreate()
        app = container
        startInForeground()
        windowContext = overlayContext()
        windowManager = windowContext.getSystemService(WindowManager::class.java)
        fab = FabWindow(windowContext, windowManager, this, ::onFabTap, ::onFabMoved, ::onFabIdle) { FabContent() }
        panel = PanelWindow(windowContext, windowManager, this, { fab.buttonRect() }, ::onOutside) { PanelContent() }
        observeSettings()
        lifecycleScope.launch {
            state.collect { current ->
                if (current == OverlayState.Idle) panel.remove() else panel.show()
                fab.scheduleAutoCollapse()
            }
        }
    }

    /** 处理通知上的“关闭悬浮”。 */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) app.overlay.setEnabled(false)
        return START_STICKY
    }

    /** 移除窗口。 */
    override fun onDestroy() {
        panel.remove()
        fab.remove()
        super.onDestroy()
    }

    /** 屏幕旋转后重新贴边。 */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::fab.isInitialized) fab.onScreenChanged()
    }

    /** 跟随设置中的大小、不透明度与位置重置。 */
    private fun observeSettings() {
        lifecycleScope.launch {
            var shown = false
            app.settings.settings.map { Triple(it.fabSize, it.fabOpacity, it.fabX to it.fabY) }.distinctUntilChanged().collect { (size, opacity, position) ->
                fabSize.value = size.dp
                fab.setSize(size.dp)
                fab.setOpacity(opacity / 100f)
                if (!shown) {
                    fab.show(position.first, position.second)
                    shown = true
                } else if (position.first < 0) {
                    fab.reset()
                }
            }
        }
    }

    private fun onFabTap() {
        state.value = when (state.value) {
            OverlayState.Idle -> OverlayState.Menu
            OverlayState.Menu, is OverlayState.WarResults, is OverlayState.Finished -> OverlayState.Idle
            is OverlayState.Running -> return
        }
    }

    private fun onFabMoved(x: Int, y: Int) {
        lifecycleScope.launch { app.settings.setFabPosition(x, y) }
    }

    /** 无操作到时：空闲或只开着菜单时关闭菜单并允许收起，提取中与结果浮层保持展开。 */
    private fun onFabIdle(): Boolean = when (state.value) {
        OverlayState.Idle -> true
        OverlayState.Menu -> {
            state.value = OverlayState.Idle
            true
        }
        is OverlayState.Running, is OverlayState.WarResults, is OverlayState.Finished -> false
    }

    private fun onOutside() {
        if (state.value == OverlayState.Menu) state.value = OverlayState.Idle
    }

    /** 执行一次提取并显示结果。 */
    private fun extract(kind: ExtractKind) {
        if (job?.isActive == true) return
        state.value = OverlayState.Running(kind, emptyList())
        job = lifecycleScope.launch {
            val records = app.workflow.run(kind) { steps -> state.value = OverlayState.Running(kind, steps) }
            state.value = if (records.size > 1) {
                OverlayState.WarResults(records)
            } else {
                val record = records.single()
                OverlayState.Finished(record, summary(record))
            }
        }
    }

    /** 重新上传待重传的记录。 */
    private fun retryUpload(record: ExtractRecord) {
        if (job?.isActive == true) return
        state.value = OverlayState.Running(record.kind, listOf(ProgressStep("上传到服务器", false)))
        job = lifecycleScope.launch {
            val updated = app.workflow.retry(record)
            state.value = OverlayState.Finished(updated, summary(updated))
        }
    }

    /** 成功浮层的说明文字。 */
    private fun summary(record: ExtractRecord): String {
        if (record.status != RecordStatus.UPLOADED) return ""
        val note = RecordPresenter.receipt(record)
        record.members?.let { return "${it.clanName} · ${it.members.size} 人 · 批次 #${record.batchId}\n$note" }
        record.war?.let { war ->
            val (own, opponent) = WarScore.of(war)
            return "${war.state.label} · ${war.teamSize} 对 ${war.teamSize} · 对阵 ${war.opponent.name}\n" +
                "${own.stars}⭐ 比 ${opponent.stars}⭐ · ${war.attacks.size} 刀 · 批次 #${record.batchId}\n$note"
        }
        val league = record.league ?: return note
        val progress = LeagueProgress.of(record, app.records.records.value)
        val parts = buildList {
            add("本赛季同组 ${league.clans.size} 个部落")
            if (progress != null && progress.obtained.isNotEmpty()) add("取得${RecordPresenter.rounds(progress.obtained)}")
            league.viewed?.let { add("第 ${it.roundNumber} 轮 ${it.attacks.size} 刀") }
            add("批次 #${record.batchId}")
        }
        val tail = when {
            league.viewed == null -> league.viewedSkipReason ?: "本次只上报了分组与赛季名单。"
            progress != null && progress.missing.isNotEmpty() -> "${RecordPresenter.rounds(progress.missing)}未取得，可在游戏中点开该轮后再提取。"
            else -> note
        }
        return parts.joinToString(" · ") + "\n" + tail
    }

    private fun onAction(action: ToastAction, record: ExtractRecord) {
        state.value = OverlayState.Idle
        when (action) {
            ToastAction.VIEW_RECORD -> open(Destination.Record(record.id))
            ToastAction.OPEN_SETTINGS -> open(Destination.Settings)
            ToastAction.OPEN_APP -> open(if (record.failure?.code == "credential_missing") Destination.Settings else Destination.Setup)
            ToastAction.RETRY_EXTRACT -> extract(record.kind)
            ToastAction.RETRY_UPLOAD -> retryUpload(record)
            ToastAction.CLOSE, ToastAction.DISMISS -> Unit
        }
    }

    private fun open(destination: Destination) {
        startActivity(MainActivity.intent(this, destination))
    }

    /** 悬浮按钮内容。 */
    @Composable
    private fun FabContent() {
        val current by state.collectAsState()
        val size by fabSize.collectAsState()
        val look = when (val value = current) {
            OverlayState.Idle, OverlayState.Menu -> FabLook.Idle
            is OverlayState.Running -> {
                val done = value.steps.count { it.done }
                val uploading = value.steps.lastOrNull()?.text?.startsWith("上传") == true
                FabLook.Busy(if (uploading) "上传" else "读取", ((done + 0.5f) / 3f).coerceAtMost(1f))
            }
            is OverlayState.WarResults -> if (value.records.all { it.status == RecordStatus.UPLOADED }) FabLook.Ok else FabLook.Error
            is OverlayState.Finished -> if (value.record.status == RecordStatus.UPLOADED) FabLook.Ok else FabLook.Error
        }
        FloatingButton(size.dp, look)
    }

    /** 菜单或浮层内容。 */
    @Composable
    private fun PanelContent() {
        when (val current = state.collectAsState().value) {
            OverlayState.Idle -> Unit
            OverlayState.Menu -> ExtractMenu(
                onExtract = ::extract,
                onExit = {
                    state.value = OverlayState.Idle
                    app.overlay.setEnabled(false)
                },
            )
            is OverlayState.Running -> ProgressToast(current.kind, current.steps)
            is OverlayState.WarResults -> WarResultsToast(
                current.records,
                onView = { onAction(ToastAction.VIEW_RECORD, it) },
                onClose = { state.value = OverlayState.Idle },
            )
            is OverlayState.Finished -> FinishedToast(current)
        }
    }

    /** 结果浮层。 */
    @Composable
    private fun FinishedToast(finished: OverlayState.Finished) {
        val record = finished.record
        val failure = record.failure
        if (record.status == RecordStatus.UPLOADED) {
            val title = when (record.kind) {
                ExtractKind.MEMBERS -> "✓ 成员名单已上传"
                ExtractKind.WAR -> "✓ 部落战数据已上传"
                ExtractKind.LEAGUE -> "✓ 联赛数据已上传"
            }
            ResultToast(ToastTone.OK, null, title, Palette.Win, finished.summary, listOf(ToastAction.VIEW_RECORD, ToastAction.CLOSE)) { onAction(it, record) }
            return
        }
        val stage = when (record.status) {
            RecordStatus.EXTRACT_FAILED -> "提取阶段 · 未上传"
            RecordStatus.REJECTED -> "上传阶段 · 服务器拒绝"
            else -> "上传阶段 · 未送达"
        }
        val titleColor = if (failure?.code == "rate_limited") Palette.Gold else Palette.Lose
        ResultToast(ToastTone.ERROR, stage, failure?.title ?: "未上传", titleColor, failure?.message.orEmpty(), actionsFor(record)) { onAction(it, record) }
    }

    /** 根据失败原因提供相应的处理操作。 */
    private fun actionsFor(record: ExtractRecord): List<ToastAction> {
        val code = record.failure?.code
        return when (record.status) {
            RecordStatus.EXTRACT_FAILED -> when (code) {
                "count_mismatch", "leader_count_invalid", "league_incomplete", "war_incomplete" -> listOf(ToastAction.RETRY_EXTRACT, ToastAction.DISMISS)
                "structure_changed" -> listOf(ToastAction.VIEW_RECORD, ToastAction.DISMISS)
                "root_unavailable" -> listOf(ToastAction.OPEN_APP, ToastAction.DISMISS)
                else -> listOf(ToastAction.DISMISS)
            }
            RecordStatus.PENDING_RETRY -> if (code == "credential_missing") {
                listOf(ToastAction.OPEN_APP, ToastAction.DISMISS)
            } else {
                listOf(ToastAction.RETRY_UPLOAD, ToastAction.VIEW_RECORD)
            }
            RecordStatus.REJECTED -> when (code) {
                "report_token_invalid", "report_token_missing" -> listOf(ToastAction.OPEN_SETTINGS, ToastAction.DISMISS)
                "clan_not_allowed", "rate_limited", "too_many_pending_reports" -> listOf(ToastAction.DISMISS)
                else -> listOf(ToastAction.VIEW_RECORD, ToastAction.DISMISS)
            }
            RecordStatus.UPLOADED -> listOf(ToastAction.CLOSE)
        }
    }

    /** 悬浮窗口使用的上下文：Android 11 起使用窗口上下文。 */
    private fun overlayContext(): Context {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return this
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        return createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    /** 以特殊用途前台服务运行，通知可一键关闭悬浮。 */
    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "悬浮提取", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, FloatingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("悬浮提取已开启")
            .setContentText("在游戏中点“提取”上传成员、部落战或联赛数据")
            .setColor(Palette.Fire.toArgb())
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "关闭悬浮", stop)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private companion object {
        const val CHANNEL = "overlay"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "cn.mycac.cnsync.overlay.STOP"
    }
}
