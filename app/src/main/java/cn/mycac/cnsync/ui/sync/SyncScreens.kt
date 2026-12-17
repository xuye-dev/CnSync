package cn.mycac.cnsync.ui.sync

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.mycac.cnsync.sync.Plan
import cn.mycac.cnsync.ui.common.ScreenColumn
import cn.mycac.cnsync.ui.common.appContainer
import cn.mycac.cnsync.ui.components.*
import cn.mycac.cnsync.ui.theme.*
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 保存每日计划前核对凭证与系统的精确闹钟权限。 */
@Composable
fun ScheduleScreen(onBack: () -> Unit, onSetup: () -> Unit) {
    val app = appContainer()
    val context = LocalContext.current
    val stored by app.daily.plan.collectAsStateWithLifecycle()
    var enabled by rememberSaveable { mutableStateOf(stored.enabled) }
    var minutes by rememberSaveable { mutableStateOf(stored.minutes) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var permitted by remember { mutableStateOf(app.daily.permitted()) }
    var issue by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val draft = Plan(enabled, minutes)
    LifecycleResumeEffect(Unit) {
        permitted = app.daily.permitted()
        onPauseOrDispose {}
    }
    if (pickingTime) {
        TimeWheelDialog(
            initialMinutes = minutes,
            onDismiss = { pickingTime = false },
            onConfirm = {
                minutes = it
                pickingTime = false
            },
        )
    }
    ScreenColumn {
        TopTitle("定时同步", "", onBack = onBack) { Text("24 小时制", style = Type.Tiny) }
        KeyValueList {
            SettingRow("每天执行", "按手机本地时间", trailing = { CnSwitch(enabled) { enabled = it } })
        }
        Text(draft.display, style = Type.Number.copy(fontSize = 64.sp, color = Palette.Fire, fontWeight = FontWeight.Normal),
            modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "调整同步时间") { pickingTime = true }.padding(vertical = 30.dp))
        Text("点击时间调整小时和分钟", style = Type.Small)
        KeyValueList {
            KeyValueRow("手机时区", ZoneId.systemDefault().id)
            ListDivider()
            KeyValueRow("下次同步", if (enabled) draft.next().format(DateTimeFormatter.ofPattern("MM-dd HH:mm")) else "定时任务已关闭", Palette.Fire)
        }
        if (enabled && !permitted) {
            Tip("请先允许精确闹钟，授权后返回保存计划。")
            CnButton("允许精确闹钟", Modifier.fillMaxWidth(), ButtonKind.GHOST) {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }
        }
        SectionHeader("执行顺序")
        listOf(
            "检查原状态" to "通过 root（超级权限）停止运行中的爱玩。",
            "同步成员" to "无论爱玩是否运行，都会重启游戏，再进入我的部落核对人数与首领。",
            "读取部落战" to "从对战日志读取最近一场部落战。参加联赛期间仍会补录，联赛轮次需手动提取。",
            "逐场上报" to "保留详情页快照，逐场上传，沿用服务器查重。",
            "恢复原状态" to "仅恢复同步前在运行的爱玩脚本，自动点击“开始运行”并核对状态。",
        ).forEachIndexed { index, (title, body) -> StepCard(index + 1, StepState.PENDING, title, body) }
        if (issue.isNotBlank()) Tip(issue, TipKind.ERROR)
        CnButton("保存计划", Modifier.fillMaxWidth()) {
            scope.launch {
                if (enabled && app.credentials.current() == null) {
                    issue = "请先配置上报凭证，再开启定时上传。"
                } else if (!app.daily.save(draft)) {
                    issue = "计划尚未保存，请检查精确闹钟授权。"
                } else {
                    Toast.makeText(context, "计划已保存", Toast.LENGTH_SHORT).show()
                    onBack()
                }
            }
        }
        CnButton("设备与凭证设置", Modifier.fillMaxWidth(), ButtonKind.GHOST, onClick = onSetup)
        Tip("请保持云手机开机、游戏可登录并允许助手后台运行。锁屏或未知弹窗会中止本次任务，不会盲目点击。")
    }
}

/** 显示本次真实进度，离开页面不影响前台服务中的任务。 */
@Composable
fun ProgressScreen(onBack: () -> Unit, onRecords: () -> Unit) {
    val app = appContainer()
    val state by app.sync.state.collectAsStateWithLifecycle()
    val titles = listOf("检查设备与爱玩", "重启国服游戏", "同步成员", "读取对战日志", "逐场核对与上报", "恢复原状态")
    ScreenColumn {
        TopTitle("同步进度", "", onBack = onBack) {
            Text(if (state.running) "${state.stage + 1} / 6" else "任务结果", style = Type.Tiny)
        }
        Text(when {
            state.running -> if (state.preview) "只读预览进行中" else "正在同步"
            state.failed != null -> "本次未完成"
            state.result.isNotBlank() -> if (state.preview) "只读预览完成" else "同步完成"
            else -> "尚未启动任务"
        }, style = Type.Display.copy(fontSize = 28.sp))
        if (state.preview) Tip("本次仅导航与读取，不发送数据，不生成已上传记录。")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            titles.forEachIndexed { index, _ ->
                Spacer(Modifier.weight(1f).height(4.dp).panel(
                    color = if (state.failed == index) Palette.Lose else if (state.messages[index].isNotBlank()) Palette.Fire else Palette.Line,
                ))
            }
        }
        titles.forEachIndexed { index, title ->
            val message = state.messages[index]
            val done = message.isNotBlank() && (!state.running || state.stage > index) && state.failed != index
            StepCard(index + 1, when {
                done -> StepState.DONE
                state.running && state.stage == index -> StepState.CURRENT
                else -> StepState.PENDING
            }, title, message.ifBlank { "等待执行" })
        }
        if (state.result.isNotBlank()) Tip(state.result, if (state.failed != null) TipKind.ERROR else TipKind.GOOD)
        if (state.running) {
            CnButton("停止本次同步", Modifier.fillMaxWidth(), ButtonKind.DANGER) { app.sync.cancel() }
            Text("停止后仍会尝试恢复爱玩，已完成的上传保留在记录中。", style = Type.Small)
        }
        CnButton("查看同步记录", Modifier.fillMaxWidth(), ButtonKind.GHOST, onClick = onRecords)
    }
}
