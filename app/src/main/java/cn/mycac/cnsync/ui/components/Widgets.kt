package cn.mycac.cnsync.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type
import cn.mycac.cnsync.ui.theme.cutShape

/** 步骤状态：已完成、当前、待完成。 */
enum class StepState { DONE, CURRENT, PENDING }

/** 首次设置的步骤卡片。 */
@Composable
fun StepCard(number: Int, state: StepState, title: String, body: String, content: @Composable ColumnScope.() -> Unit = {}) {
    val border = if (state == StepState.CURRENT) Palette.Fire2.copy(alpha = 0.5f) else Palette.Line
    Row(Modifier.fillMaxWidth().panel(border = border).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val badge = when (state) {
            StepState.DONE -> Modifier.panel(Palette.Win, Color.Transparent, cutShape(6.dp))
            StepState.CURRENT -> Modifier.panel(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Palette.Fire, Palette.Fire2)), Color.Transparent, cutShape(6.dp))
            StepState.PENDING -> Modifier.panel(Palette.Panel2, Color.Transparent, cutShape(6.dp))
        }
        Box(badge.size(30.dp), contentAlignment = Alignment.Center) {
            Text(
                number.toString(),
                style = Type.Body.copy(
                    fontWeight = FontWeight.Bold,
                    color = when (state) {
                        StepState.DONE -> Color(0xFF08110F)
                        StepState.CURRENT -> Palette.OnAccent
                        StepState.PENDING -> Palette.Muted
                    },
                ),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Type.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Text(body, style = Type.Small, modifier = Modifier.padding(bottom = 6.dp))
            content()
        }
    }
}

/** 单行输入框：等宽字体，聚焦为橙色描边，error 为红色描边；masked 时遮挡凭证中段。 */
@Composable
fun InputBox(value: String, onChange: (String) -> Unit, placeholder: String, error: Boolean = false, masked: Boolean = false, enabled: Boolean = true) {
    val state = remember { TextFieldState(value) }
    val latest by rememberUpdatedState(onChange)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { latest(it) } }
    LaunchedEffect(value) { if (value != state.text.toString()) state.setTextAndPlaceCursorAtEnd(value) }
    val border = if (error) Palette.Lose else Palette.Fire2
    BasicTextField(
        state = state,
        enabled = enabled,
        lineLimits = TextFieldLineLimits.SingleLine,
        outputTransformation = if (masked) TokenMask else null,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (masked) KeyboardType.Password else KeyboardType.Uri),
        textStyle = Type.Mono.copy(color = Palette.Ink),
        cursorBrush = SolidColor(Palette.Fire2),
        modifier = Modifier.fillMaxWidth().background(Palette.Bg2).border(1.dp, border).padding(horizontal = 12.dp, vertical = 11.dp),
        decorator = { inner ->
            if (state.text.isEmpty()) Text(placeholder, style = Type.Mono)
            inner()
        },
    )
}

/** 首次设置与更换服务器共用输入项，避免地址和凭证提示不一致。 */
@Composable
fun ServerFields(
    serverUrl: String, onServerUrl: (String) -> Unit,
    token: String, onToken: (String) -> Unit,
    verifying: Boolean, error: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("服务器地址", style = Type.Small)
        InputBox(serverUrl, onServerUrl, "请填写 HTTPS 地址", enabled = !verifying)
        Text("上报凭证", style = Type.Small)
        InputBox(token, onToken, "cnr_", error = error, masked = true, enabled = !verifying)
    }
}

/** 凭证输入的遮挡显示：只露出前 8 位与后 5 位，长度不变。 */
private object TokenMask : OutputTransformation {
    /** 把中段替换为等长的圆点。 */
    override fun TextFieldBuffer.transformOutput() {
        if (length > 13) replace(8, length - 5, "·".repeat(length - 13))
    }
}

/** 记录条目的左侧色条与右侧状态颜色。 */
enum class RecordTone(val color: Color) { OK(Palette.Win), FAIL(Palette.Lose), PENDING(Palette.Gold) }

/** 记录列表中的一条。 */
@Composable
fun RecordRow(title: String, subtitle: String, status: String, tone: RecordTone, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).panel(border = Color.Transparent).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(tone.color))
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 10.dp, bottom = 10.dp)) {
            Text(title, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(status, style = Type.Small.copy(color = tone.color), modifier = Modifier.padding(horizontal = 12.dp))
    }
}

/** 底部导航项。 */
enum class NavTab(val glyph: String, val label: String) { HOME("⌂", "首页"), RECORDS("☰", "记录"), SETTINGS("⚙", "设置") }

/** 底部导航栏。 */
@Composable
fun BottomNav(current: NavTab, onSelect: (NavTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Palette.Bg2)
            .drawBehind { drawLine(Palette.Line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
            .navigationBarsPadding(),
    ) {
        NavTab.entries.forEach { tab ->
            val on = tab == current
            Column(
                Modifier
                    .weight(1f)
                    .clickable { onSelect(tab) }
                    .drawBehind { if (on) drawRect(Palette.Fire, size = size.copy(height = 2.dp.toPx())) }
                    .padding(top = 10.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val color = if (on) Palette.Fire2 else Palette.Muted
                Text(tab.glyph, style = Type.Body.copy(fontSize = 18.sp, color = color))
                Text(tab.label, style = Type.Small.copy(color = color))
            }
        }
    }
}

/** 表格的一列定义。 */
data class TableColumn(val title: String, val weight: Float, val alignEnd: Boolean = false)

/** 成员与进攻表格：表头灰字，行间细线。 */
@Composable
fun DataTable(columns: List<TableColumn>, rows: List<List<@Composable () -> Unit>>) {
    Column(Modifier.fillMaxWidth().panel(border = Color.Transparent)) {
        TableLine(columns, strong = true) { index -> Text(columns[index].title, style = Type.Small) }
        rows.forEach { cells -> TableLine(columns, strong = false) { index -> cells[index]() } }
    }
}

/** 表格一行。 */
@Composable
private fun TableLine(columns: List<TableColumn>, strong: Boolean, cell: @Composable (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawLine(if (strong) Palette.Line2 else Palette.Line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        columns.forEachIndexed { index, column ->
            Box(Modifier.weight(column.weight), contentAlignment = if (column.alignEnd) Alignment.CenterEnd else Alignment.CenterStart) {
                cell(index)
            }
        }
    }
}

/** 表格单元格：主文字加可选的等宽小字。 */
@Composable
fun TableCell(text: String, sub: String? = null, alignEnd: Boolean = false, color: Color = Palette.Ink) {
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(text, style = Type.Small.copy(color = color), textAlign = if (alignEnd) TextAlign.End else TextAlign.Start)
        if (sub != null) Text(sub, style = Type.Mono.copy(fontSize = 10.sp))
    }
}

/** 表格下方的“展开全部”。 */
@Composable
fun MoreRow(text: String, onClick: () -> Unit) {
    Text(
        text,
        textAlign = TextAlign.Center,
        style = Type.Small,
        modifier = Modifier.fillMaxWidth().background(Palette.Panel).clickable(onClick = onClick).padding(8.dp),
    )
}

/** 比分条：左右两方的星数与说明，中间 VS。 */
@Composable
fun ScoreCard(leftStars: Int, leftCaption: String, rightStars: Int, rightCaption: String) {
    Row(Modifier.fillMaxWidth().panel().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(leftStars.toString(), style = Type.Number.copy(fontSize = 26.sp, color = if (leftStars >= rightStars) Palette.Win else Palette.Ink))
            Text(leftCaption, style = Type.Tiny)
        }
        Text("VS", style = Type.Small, modifier = Modifier.padding(horizontal = 8.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(rightStars.toString(), style = Type.Number.copy(fontSize = 26.sp, color = if (rightStars > leftStars) Palette.Win else Palette.Ink))
            Text(rightCaption, style = Type.Tiny, textAlign = TextAlign.End)
        }
    }
}

/** 记录汇总的一格。 */
@Composable
fun RowScope.SummaryCell(value: Int, label: String, color: Color) {
    Column(Modifier.weight(1f).panel().padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(value.toString(), style = Type.Number.copy(fontSize = 22.sp, color = color))
        Text(label, style = Type.Tiny)
    }
}

/** 半透明遮罩上的确认弹窗。 */
@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB803050A))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .panel(border = Palette.Lose.copy(alpha = 0.4f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(18.dp),
        ) {
            Text(title, style = Type.Display.copy(fontSize = 22.sp, color = Palette.Lose))
            Spacer(Modifier.height(6.dp))
            Text(body, style = Type.Body.copy(fontSize = 13.sp, color = Palette.Muted))
            Spacer(Modifier.height(14.dp))
            ButtonRow {
                CnButton("取消", Modifier.weight(1f), ButtonKind.GHOST, onClick = onDismiss)
                CnButton(confirm, Modifier.weight(1f), ButtonKind.DANGER, onClick = onConfirm)
            }
        }
    }
}
