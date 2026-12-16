package cn.mycac.cnsync.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mycac.cnsync.domain.ProgressStep
import cn.mycac.cnsync.domain.RecordPresenter
import cn.mycac.cnsync.domain.WarScore
import cn.mycac.cnsync.model.ExtractRecord
import cn.mycac.cnsync.model.RecordStatus
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.ui.components.ButtonKind
import cn.mycac.cnsync.ui.components.CnButton
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type
import cn.mycac.cnsync.ui.theme.cutShape

/** 悬浮按钮外圈光晕的留白。 */
val FabGlow: Dp = 10.dp

/** 悬浮按钮的外观。 */
sealed interface FabLook {
    /** 待命：显示“提取”。 */
    data object Idle : FabLook

    /** 进行中：环形进度与当前动作。 */
    data class Busy(val label: String, val progress: Float) : FabLook

    /** 上传成功。 */
    data object Ok : FabLook

    /** 失败。 */
    data object Error : FabLook
}

/** 浮层底色。 */
private val OverlayBg = Color(0xF20C111E)

/** 悬浮按钮：径向渐变圆、白色描边与外发光。 */
@Composable
fun FloatingButton(size: Dp, look: FabLook) {
    val (light, dark, glow) = when (look) {
        FabLook.Ok -> Triple(Color(0xFF8FF2E2), Color(0xFF1FA68F), Palette.Win)
        FabLook.Error -> Triple(Color(0xFFFF9AA5), Color(0xFFD22E43), Palette.Lose)
        else -> Triple(Palette.Fire2, Palette.Fire, Palette.Fire)
    }
    Box(Modifier.size(size + FabGlow * 2), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size + FabGlow * 2)) {
            val radius = size.toPx() / 2
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.7f), Color.Transparent), center, radius + FabGlow.toPx()), radius + FabGlow.toPx())
            if (look is FabLook.Busy) {
                drawCircle(Color(0xFF3A1A10), radius)
                drawArc(Palette.Fire2, -90f, 360f * look.progress, true, Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2))
                drawCircle(Palette.Fire, radius * 0.82f)
            } else {
                val start = Offset(center.x - radius * 0.3f, center.y - radius * 0.4f)
                drawCircle(Brush.radialGradient(listOf(light, dark), start, radius * 1.4f), radius)
            }
            drawCircle(Color.White.copy(alpha = 0.85f), radius + 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
        val text = when (look) {
            FabLook.Idle -> "提取"
            is FabLook.Busy -> look.label
            FabLook.Ok -> "✓"
            FabLook.Error -> "!"
        }
        val fontSize = when (look) {
            FabLook.Idle -> (size.value * 0.24f).sp
            is FabLook.Busy -> (size.value * 0.21f).sp
            else -> (size.value * 0.36f).sp
        }
        Text(text, style = Type.Body.copy(color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp))
    }
}

/** 展开菜单：提取成员、提取部落战、提取联赛、退出悬浮提取。 */
@Composable
fun ExtractMenu(onExtract: (ExtractKind) -> Unit, onExit: () -> Unit) {
    val shape = cutShape()
    Column(
        Modifier
            .width(176.dp)
            .clip(shape)
            .background(OverlayBg, shape)
            .border(1.dp, Color(0x73FF7A3D), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MenuItem("👥", "提取成员", "停在“我的部落”成员页") { onExtract(ExtractKind.MEMBERS) }
        MenuItem("⚔️", "提取部落战", "自动上传已加载的各场") { onExtract(ExtractKind.WAR) }
        MenuItem("🏆", "提取联赛", "停在联赛页面") { onExtract(ExtractKind.LEAGUE) }
        MinorItem("退出", onExit)
    }
}

/** 菜单主项。 */
@Composable
private fun MenuItem(glyph: String, title: String, hint: String, onClick: () -> Unit) {
    val shape = cutShape()
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Palette.Panel2, shape).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(glyph, style = Type.Body.copy(color = Palette.Fire2), modifier = Modifier.width(24.dp))
        Column {
            Text(title, style = Type.Body.copy(fontSize = 14.sp, lineHeight = 18.sp))
            Text(hint, style = Type.Tiny.copy(fontSize = 10.sp, lineHeight = 14.sp))
        }
    }
}

/** 菜单次要项。 */
@Composable
private fun MinorItem(text: String, onClick: () -> Unit) {
    Text(text, style = Type.Small, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp))
}

/** 结果浮层的语气。 */
enum class ToastTone(val bar: Color) { RUN(Palette.Fire2), OK(Palette.Win), ERROR(Palette.Lose) }

/** 叠在游戏上的浮层外框：左侧色条与细描边。 */
@Composable
private fun ToastFrame(tone: ToastTone, content: @Composable () -> Unit) {
    val shape = cutShape()
    Box(
        Modifier
            .width(300.dp)
            .clip(shape)
            .background(OverlayBg, shape)
            .border(1.dp, tone.bar.copy(alpha = 0.35f), shape)
            .drawBehind { drawRect(tone.bar, size = size.copy(width = 3.dp.toPx())) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column { content() }
    }
}

/** 提取中：标题与逐步进度。 */
@Composable
fun ProgressToast(kind: ExtractKind, steps: List<ProgressStep>) {
    ToastFrame(ToastTone.RUN) {
        Text("正在提取${kind.label}…", style = Type.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            steps.forEach { step ->
                Row {
                    Text(if (step.done) "✓" else "●", style = Type.Small.copy(color = if (step.done) Palette.Win else Palette.Fire2), modifier = Modifier.width(18.dp))
                    Text(step.text, style = Type.Small.copy(color = if (step.done) Palette.Ink else Palette.Fire2))
                }
            }
        }
    }
}

/** 逐场显示结果，失败时可从对应记录中单独重传。 */
@Composable
fun WarResultsToast(records: List<ExtractRecord>, onView: (ExtractRecord) -> Unit, onClose: () -> Unit) {
    val failed = records.count { it.status != RecordStatus.UPLOADED }
    val duplicates = records.count { it.duplicate }
    val title = "共 ${records.size} 场 · 新增 ${records.size - failed - duplicates} · 重复 $duplicates · 失败 $failed"
    ToastFrame(if (failed == 0) ToastTone.OK else ToastTone.ERROR) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Type.Body.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            CnButton("关闭", kind = ButtonKind.GHOST, small = true, onClick = onClose)
        }
        val height = (LocalConfiguration.current.screenHeightDp - 112).coerceAtLeast(80)
        Column(
            Modifier.padding(top = 8.dp).heightIn(max = height.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            records.forEach { record -> WarResultRow(record) { onView(record) } }
        }
    }
}

/** 点击场次可查看该场完整记录及失败原因。 */
@Composable
private fun WarResultRow(record: ExtractRecord, onClick: () -> Unit) {
    val war = record.war ?: return
    val (own, opponent) = remember(war) { WarScore.of(war) }
    val uploaded = record.status == RecordStatus.UPLOADED
    val result = if (uploaded) {
        "#${record.batchId} · ${RecordPresenter.receipt(record)}"
    } else {
        record.failure?.title ?: "未上传"
    }
    Row(
        Modifier.fillMaxWidth().clip(cutShape()).background(Palette.Panel2).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("${war.state.label} · 对阵 ${war.opponent.name}", style = Type.Body.copy(fontWeight = FontWeight.Bold))
            val score = "${war.teamSize} 对 ${war.teamSize} · ${own.stars}⭐ 比 ${opponent.stars}⭐ · ${war.attacks.size} 刀"
            Text(score, style = Type.Small.copy(color = Palette.Ink))
            Text(result, style = Type.Tiny.copy(color = if (uploaded) Palette.Win else Palette.Lose))
        }
        Text("详情", style = Type.Body.copy(color = Palette.Fire2))
    }
}

/** 结果浮层：阶段、标题、说明与操作。 */
@Composable
fun ResultToast(
    tone: ToastTone,
    stage: String?,
    title: String,
    titleColor: Color,
    body: String,
    actions: List<ToastAction>,
    onAction: (ToastAction) -> Unit,
) {
    ToastFrame(tone) {
        if (stage != null) Text(stage, style = Type.Tiny)
        Text(title, style = Type.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = titleColor), modifier = Modifier.padding(bottom = 4.dp))
        Text(body, style = Type.Small)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            actions.forEach { action -> CnButton(action.label, kind = ButtonKind.GHOST, small = true) { onAction(action) } }
        }
    }
}
