package cn.mycac.cnsync.sync

import android.content.Context
import android.os.SystemClock
import cn.mycac.cnsync.BuildConfig
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.extractor.StepResult
import cn.mycac.cnsync.extractor.SyncStep
import cn.mycac.cnsync.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * 单次任务进度，预览与实际上传共用一条路径。
 * 预览不写上报记录，不调用网络接口。
 */
data class SyncState(
    val running: Boolean = false,
    val preview: Boolean = false,
    val stage: Int = 0,
    val messages: List<String> = List(6) { "" },
    val result: String = "",
    val failed: Int? = null,
)

/**
 * 串行协调游戏导航、已有提取器和逐场上报。
 * 在离开详情页之前读取快照，任何结束路径都尝试恢复爱玩。
 */
class AutoSync(context: Context, private val app: AppContainer) {
    private val preferences = context.getSharedPreferences("sync_status", Context.MODE_PRIVATE)
    val last = MutableStateFlow(preferences.getString("last", "").orEmpty())
    val state = MutableStateFlow(SyncState())
    private val extractor = app.extractor
    private var activeJob: Job? = null

    /** 取消后进入统一恢复流程，禁止继续上传。 */
    fun cancel() { activeJob?.cancel() }

    /** 更新当前步骤，同时保留已完成步骤的结果。 */
    private fun show(index: Int, message: String) {
        val next = state.value.messages.toMutableList()
        next[index] = message
        state.value = state.value.copy(stage = index, messages = next)
    }

    /** 上一次进程意外退出时仍可恢复已暂停的爱玩。 */
    suspend fun restoreScript(): Boolean {
        if (!preferences.getBoolean("restart", false)) return true
        val initial = extractor.step(SyncStep.SCRIPT_STATE)
        if (initial == StepResult.ERROR) return false
        if (initial == StepResult.STOPPED && extractor.step(SyncStep.START_SCRIPT) == StepResult.ERROR) return false
        val deadline = SystemClock.elapsedRealtime() + 45_000
        var engineStarted = initial != StepResult.STOPPED
        var confirmed = false
        var runningSince: Long? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            delay(700)
            val status = extractor.step(SyncStep.SCRIPT_STATE)
            if (status == StepResult.ERROR) return false
            if (status == StepResult.RUNNING) {
                // 引擎加载时执行进程会先出现，配置窗口稍后才显示。
                val now = SystemClock.elapsedRealtime()
                val since = runningSince ?: now
                runningSince = since
                if (now - since >= if (confirmed) 2_000L else 6_000L) {
                    return withContext(Dispatchers.IO) { preferences.edit().remove("restart").commit() }
                }
                continue
            }
            runningSince = null
            if (confirmed) continue
            val confirm = engineStarted || status == StepResult.WAIT
            val action = if (confirm) SyncStep.CONFIRM_SCRIPT else SyncStep.START_ENGINE
            when (extractor.step(action)) {
                StepResult.MOVED -> {
                    if (confirm) confirmed = true else engineStarted = true
                    if (state.value.running) show(5, if (confirm) "正在确认爱玩脚本状态" else "等待爱玩脚本配置")
                }
                StepResult.ERROR -> return false
                else -> Unit
            }
        }
        return false
    }

    /** 由前台服务启动；先确认使用条件再改变其他程序状态。 */
    suspend fun run(preview: Boolean) {
        if (state.value.running) return
        activeJob = currentCoroutineContext()[Job]
        state.value = SyncState(running = true, preview = preview)
        app.overlay.sync()
        var launched = false
        var restart = false
        var result = ""
        var failed: Int? = null
        try {
            show(0, "核对设备与权限")
            check(app.game.installed()) { "未安装国服游戏" }
            check(app.game.versionName() == BuildConfig.VERIFIED_GAME_VERSION) { "游戏版本变化，需重新核对页面" }
            check(app.permissions.requestRoot()) { "请先授予助手 root 权限" }
            if (!preview) {
                check(app.credentials.current() != null) { "请先设置上报凭证" }
                check(app.session.testConnection()?.ok == true) { "设备验证失败，请检查服务器和凭证" }
            }
            // 上次异常留下的恢复标记先单独处理，再记录本次开始时的真实状态。
            check(restoreScript()) { "上次停止的爱玩尚未恢复，停止本次任务" }
            val script = extractor.step(SyncStep.SCRIPT_STATE)
            check(script == StepResult.RUNNING || script == StepResult.STOPPED) {
                if (script == StepResult.WAIT) "爱玩正在启动或等待确认，请完成操作后重试" else "无法确认爱玩状态"
            }
            restart = script == StepResult.RUNNING
            if (restart) {
                check(withContext(Dispatchers.IO) { preferences.edit().putBoolean("restart", true).commit() }) { "无法保存爱玩状态" }
                check(extractor.step(SyncStep.STOP_SCRIPT) == StepResult.STOPPED) { "爱玩未停止" }
            }
            show(0, if (restart) "爱玩原先运行，已停止" else "爱玩未运行，跳过停止与恢复")
            show(1, "正在重启国服游戏")
            check(extractor.step(SyncStep.RESTART_GAME) == StepResult.MOVED) { "游戏重启失败" }
            launched = true
            show(1, "等待游戏加载并进入我的部落")
            navigate(SyncStep.MEMBERS, 55_000)
            show(1, "已进入我的部落")
            result = collect(preview)
        } catch (error: Exception) {
            failed = state.value.stage
            result = when (error) {
                is CancellationException -> "本次同步已停止"
                is IllegalStateException -> error.message.orEmpty()
                else -> "同步中断，请重新检查"
            }
            show(state.value.stage, result)
        } finally {
            withContext(NonCancellable) {
                show(5, "正在恢复原状态")
                if (launched) {
                    val home = runCatching {
                        // 用户可从助手页面取消任务，收尾前先让游戏重新取得焦点。
                        check(extractor.step(SyncStep.OPEN_GAME) != StepResult.ERROR)
                        navigate(SyncStep.RETURN_HOME, 6500)
                    }.getOrDefault(false)
                    if (!home) {
                        result += " · 未能返回游戏主界面"
                        failed = failed ?: 5
                    }
                }
                val restored = !restart || runCatching { restoreScript() }.getOrDefault(false)
                if (!restored) {
                    result += " · 爱玩恢复失败"
                    failed = failed ?: 5
                }
                show(5, when {
                    !restored -> "请检查爱玩并手动点击“开始运行”"
                    restart -> "爱玩脚本已恢复运行"
                    else -> "本次未停止爱玩"
                })
                state.value = state.value.copy(running = false, result = result, failed = failed)
                activeJob = null
                app.overlay.sync()
                if (!preview) {
                    last.value = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm")) + " · " + result
                    preferences.edit().putString("last", last.value).apply()
                    if (failed != null) saveIssue(failed, result)
                }
            }
        }
    }

    /** 等待目标画面，连续确认无详情，焦点丢失时不操作其他应用。 */
    private suspend fun navigate(step: SyncStep, limit: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + limit
        var missing = 0
        var moves = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            val page = extractor.step(step)
            if (page != StepResult.NO_DETAIL) missing = 0
            when (page) {
                StepResult.READY -> return true
                StepResult.NO_DETAIL -> if (++missing >= 3) return false
                StepResult.ERROR -> error("画面识别服务不可用")
                StepResult.MOVED -> check(++moves <= 8) { "页面跳转未完成" }
                StepResult.BACKGROUND -> if (step != SyncStep.MEMBERS || moves > 0) error("游戏已切到后台")
                else -> Unit
            }
            delay(if (page == StepResult.MOVED) 1250 else 600)
        }
        error(if (step == SyncStep.MEMBERS) "进入我的部落超时" else "对战日志加载超时")
    }

    /** 保留唯一且已核对的本部落，不因其他缓存名单改变上报目标。 */
    private suspend fun collect(preview: Boolean): String {
        show(2, "正在核对成员")
        val allowed = app.settings.current().device?.clans.orEmpty().associateBy { it.tag }
        var members = extractor.extract(ExtractKind.MEMBERS)
        if (members.members.isEmpty()) {
            delay(1200)
            members = extractor.extract(ExtractKind.MEMBERS)
        }
        val clan = members.members.filter { preview || it.clanTag in allowed }.singleOrNull()
            ?: error("未找到唯一可同步的本部落，请检查成员页和设备权限")
        val clean = clan.copy(members = clan.members.distinctBy { it.tag })
        check(app.workflow.mismatch(clean) == null) { "成员名单尚未完整加载" }
        if (!preview) {
            val receipt = app.workflow.submit(members.copy(members = listOf(clean))).single()
            check(receipt.status == RecordStatus.UPLOADED) { receipt.failure?.title ?: "成员上报失败" }
        }
        show(2, "${clan.clanName} · ${clan.displayedCount} 人" + if (preview) " · 核对通过" else " · 已上传")
        val last = if (preview) null else allowed[clan.clanTag]?.lastWar
        return collectWars(clan.clanTag, clan.displayedCount, last, preview)
    }

    /** 联赛只排除当前场次，始终从常规对战日志检查上一场部落战。 */
    private suspend fun collectWars(tag: String, count: Int, last: LastWar?, preview: Boolean): String {
        show(3, "检查本部落联赛分组及当前场次")
        val inLeagueBefore = inLeague(tag)
        val before = if (inLeagueBefore) emptyList() else readWars(tag)
        show(3, "从常规对战日志读取最新详情")
        val detail = navigate(SyncStep.HISTORY, 24_000)
        val league = inLeagueBefore || inLeague(tag)
        var after = if (detail || !league) readWars(tag) else emptyList()
        val expectedEnd = last?.let { Instant.parse(it.endAt).epochSecond }
        if (detail && after.none { it.state == RoundState.WAR_ENDED && it.endAtEpochSeconds >= (expectedEnd ?: 0L) }) {
            delay(1000)
            after = readWars(tag)
        }
        val now = System.currentTimeMillis() / 1000
        val active = if (league) emptyList() else (before + after).filter {
            it.state != RoundState.WAR_ENDED && it.endAtEpochSeconds > now
        }
        val latest = if (detail) after.filter { it.state == RoundState.WAR_ENDED && it.endAtEpochSeconds <= now }
            .maxByOrNull { it.endAtEpochSeconds } else null
        val matched = latest != null && last != null && latest.endAtEpochSeconds == expectedEnd &&
            latest.opponent.tag == last.opponentTag
        val history = when {
            matched && last?.status in setOf("complete", "corrected", "pending") -> null
            matched || expectedEnd == null || (latest != null && latest.endAtEpochSeconds > expectedEnd) -> latest
            else -> null
        }
        val wars = (active + listOfNotNull(history))
            .groupBy { setOf(it.clan.tag, it.opponent.tag) to it.endAtEpochSeconds }
            .values.map { copies -> copies.maxWith(compareBy({ it.state }, { it.attacks.size })) }
            .sortedBy { it.endAtEpochSeconds }
        check(wars.count { it.state != RoundState.WAR_ENDED } <= 1) { "当前场次有冲突，已停止上报" }
        val note = when {
            matched && last?.status == "pending" -> "上一场终局待审核"
            matched && last?.status == "complete" -> "上一场已完整入库"
            matched && last?.status == "corrected" -> "上一场已人工修正"
            detail -> "已打开最新详情"
            else -> "暂无可补录详情"
        }
        show(3, if (league) "联赛期间 · $note" else note)
        show(4, "核对 ${wars.size} 场部落战")
        val description = wars.joinToString("\n") {
            "${it.state.label} · ${it.opponent.name} · ${it.attacks.size} 刀"
        }
        var pending = 0
        if (wars.isNotEmpty() && !preview) {
            val reports = app.workflow.submit(ExtractionResult(ExtractKind.WAR, wars = wars, stats = ScanStats(0, 0, wars.size)))
            pending = reports.count { it.batchStatus == "pending" }
            val failed = reports.count { it.status != RecordStatus.UPLOADED }
            check(failed == 0) { "${reports.size} 场中 ${failed} 场未上传，详见记录" }
        }
        show(4, description.ifEmpty { note })
        check(last?.status != "missing" || matched) { "上一场部落战终局未匹配，请打开对应详情手动提取" }
        check(!detail || latest != null || (!league && after.isNotEmpty())) { "未读到已结束的部落战详情，请稍后重试" }
        val outcome = when {
            preview -> "未上传"
            pending > 0 -> "$pending 场待审核"
            wars.isEmpty() -> note
            else -> "已同步"
        }
        return "$count 人 · 部落战 ${wars.size} 场 · $outcome" + if (league) " · 联赛需手动提取" else ""
    }

    /** 只据本部落有效分组判断联赛，分组异常时不推断为部落战。 */
    private suspend fun inLeague(tag: String): Boolean {
        val result = extractor.extract(ExtractKind.LEAGUE)
        if (result.error == ExtractError.NO_LEAGUE_DATA) {
            show(3, "未读到联赛分组，继续核对部落对战日志")
            return false
        }
        check(result.error == null) { "联赛数据尚未确认，停止对战上报" }
        val group = result.league ?: error("联赛数据不完整，保留成员结果")
        check(group.ownClanTag == tag) { "联赛分组归属不明确" }
        return group.groupState != GroupState.ENDED
    }

    /** 区分没有场次与读取异常。 */
    private suspend fun readWars(tag: String): List<ClanWarSnapshot> {
        val result = extractor.extract(ExtractKind.WAR)
        if (result.error == ExtractError.NO_WAR_DATA || result.error == ExtractError.WAR_IS_LEAGUE) return emptyList()
        check(result.error == null) { "对战数据尚未确认，停止本轮上报" }
        return result.wars.mapNotNull { war ->
            when (tag) {
                war.clan.tag -> war
                war.opponent.tag -> war.copy(clan = war.opponent, opponent = war.clan)
                else -> null
            }
        }
    }

    /** 记录未产生正常提取记录的自动化异常。 */
    private suspend fun saveIssue(index: Int, message: String) {
        val issue = FailureInfo(FailureStage.EXTRACT, "sync_step_$index", "自动同步未完成", message)
        app.records.add(ExtractRecord(
            UUID.randomUUID().toString(), if (index < 3) ExtractKind.MEMBERS else ExtractKind.WAR,
            System.currentTimeMillis(), RecordStatus.EXTRACT_FAILED, failure = issue, appVersion = app.appVersion,
        ), app.settings.current().retention)
    }
}
