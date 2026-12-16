package cn.mycac.cnsync.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.mycac.cnsync.extractor.StepResult
import cn.mycac.cnsync.extractor.SyncStep
import cn.mycac.cnsync.sync.Plan
import cn.mycac.cnsync.ui.common.ScreenColumn
import cn.mycac.cnsync.ui.common.appContainer
import cn.mycac.cnsync.ui.components.*
import cn.mycac.cnsync.ui.theme.*
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

/** 按真实计划、权限和同步结果展示控制台。 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onSetup: () -> Unit,
    onRecords: () -> Unit,
    onSchedule: () -> Unit,
    onSettings: () -> Unit,
    onSync: (Boolean) -> Unit,
    onProgress: () -> Unit,
) {
    val app = appContainer()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val plan by app.daily.plan.collectAsStateWithLifecycle()
    val sync by app.sync.state.collectAsStateWithLifecycle()
    val last by app.sync.last.collectAsStateWithLifecycle()
    var script by remember { mutableStateOf("待检查") }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(state.permissions.root, sync.running, resumed) {
        if (!resumed) return@LaunchedEffect
        if (state.permissions.root != true || sync.running) {
            script = if (sync.running) "同步中" else "待授权"
            return@LaunchedEffect
        }
        script = "检查中"
        while (true) {
            script = when (app.extractor.step(SyncStep.SCRIPT_STATE)) {
                StepResult.RUNNING -> "运行中"
                StepResult.STOPPED -> "未运行"
                StepResult.WAIT -> "待确认"
                else -> "未确认"
            }
            delay(3_000)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dialSize = (maxHeight * .42f).coerceIn(190.dp, 280.dp)
        Column(Modifier.fillMaxSize()) {
            ScreenColumn(Modifier.weight(1f)) {
                TopTitle("同步控制台", "") {
                    Text("设置", style = Type.Body.copy(color = Palette.Muted), modifier = Modifier.clickable(onClick = onSettings).padding(8.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.clans.firstOrNull()?.name ?: "尚未绑定部落", style = Type.Body.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f).clickable(onClick = onSetup))
                    Text(if (state.hasCredential && state.permissions.root == true) "● 设备就绪" else "● 待完成设置",
                        style = Type.Small.copy(color = if (state.hasCredential && state.permissions.root == true) Palette.Win else Palette.Muted))
                }
                Text("推荐分辨率 720×1280 · 屏幕密度 320 DPI", style = Type.Small)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ScheduleDial(plan, dialSize, onSchedule) }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("定时任务", style = Type.Body, modifier = Modifier.weight(1f))
                    CnSwitch(plan.enabled && app.daily.permitted()) {
                        if (!it) app.daily.save(plan.copy(enabled = false)) else onSchedule()
                    }
                }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight().panel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("同步顺序", style = Type.Small)
                        Text("成员 → 部落战", style = Type.Body.copy(fontWeight = FontWeight.Bold))
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().panel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("爱玩 COC", style = Type.Small)
                        Text(script, style = Type.Body.copy(color = Palette.Fire, fontWeight = FontWeight.Bold))
                    }
                }
                SettingRow("上次同步", last.ifBlank { "暂无同步记录" }, onClick = onRecords)
                if (sync.running || sync.result.isNotBlank()) {
                    SettingRow(if (sync.running) "同步正在进行" else "最近任务", if (sync.running) sync.messages[sync.stage] else sync.result, onClick = onProgress)
                }
                CnButton("只读预览 · 不上传", Modifier.fillMaxWidth(), ButtonKind.GHOST, small = true, enabled = !sync.running) { onSync(true) }
                Text("同步和只读预览会重启游戏，联赛暂不自动同步。", style = Type.Tiny)
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                ButtonRow {
                    CnButton(if (sync.running) "查看同步进度" else "立即同步", Modifier.weight(1f)) {
                        if (sync.running) onProgress() else onSync(false)
                    }
                    CnButton(if (state.overlayEnabled) "关闭手动提取" else "手动提取", Modifier.weight(1f), ButtonKind.GHOST, enabled = !sync.running) {
                        if (state.hasCredential && state.permissions.overlay && state.permissions.root == true) viewModel.setOverlay(!state.overlayEnabled) else onSetup()
                    }
                }
            }
        }
    }
}

/** 用二十四小时刻度展示用户设置的每日时刻。 */
@Composable
private fun ScheduleDial(plan: Plan, diameter: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = ZonedDateTime.now(); delay(30_000) } }
    Box(Modifier.size(diameter).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val radius = size.minDimension / 2 - 3.dp.toPx()
            drawCircle(Palette.Line, radius, style = Stroke(1.dp.toPx()))
            repeat(96) { i ->
                val angle = Math.PI * 2 * i / 96 - Math.PI / 2
                val outer = radius - 9.dp.toPx()
                val inner = outer - (if (i % 4 == 0) 10.dp.toPx() else 4.dp.toPx())
                drawLine(if (i % 4 == 0) Palette.Muted else Palette.Line,
                    Offset(center.x + cos(angle).toFloat() * inner, center.y + sin(angle).toFloat() * inner),
                    Offset(center.x + cos(angle).toFloat() * outer, center.y + sin(angle).toFloat() * outer), 1.dp.toPx())
            }
            val angle = Math.PI * 2 * plan.minutes / 1440 - Math.PI / 2
            drawLine(Palette.Fire,
                Offset(center.x + cos(angle).toFloat() * (radius - 24.dp.toPx()), center.y + sin(angle).toFloat() * (radius - 24.dp.toPx())),
                Offset(center.x + cos(angle).toFloat() * (radius + 4.dp.toPx()), center.y + sin(angle).toFloat() * (radius + 4.dp.toPx())), 3.dp.toPx(), StrokeCap.Round)
        }
        Text("00", style = Type.Tiny, modifier = Modifier.align(Alignment.TopCenter))
        Text("06", style = Type.Tiny, modifier = Modifier.align(Alignment.CenterEnd))
        Text("12", style = Type.Tiny, modifier = Modifier.align(Alignment.BottomCenter))
        Text("18", style = Type.Tiny, modifier = Modifier.align(Alignment.CenterStart))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("每日同步", style = Type.Small)
            Text(plan.display, style = Type.Number.copy(fontSize = 48.sp, color = Palette.Fire, fontWeight = FontWeight.Normal))
            Text(if (plan.enabled) plan.next(now).format(DateTimeFormatter.ofPattern("MM-dd HH:mm")) + " 执行" else "定时任务已关闭", style = Type.Tiny)
        }
    }
}
