package cn.mycac.cnsync.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type
import cn.mycac.cnsync.ui.theme.cutShape

/** 为切角面板添加内描边。 */
fun Modifier.panel(
    color: Color = Palette.Panel,
    border: Color = Palette.Line,
    shape: Shape = cutShape(),
): Modifier = clip(shape).background(color, shape).border(1.dp, border, shape)

/** 渐变底的切角面板。 */
fun Modifier.panel(brush: Brush, border: Color, shape: Shape = cutShape()): Modifier =
    clip(shape).background(brush, shape).border(1.dp, border, shape)

/** 页面顶部标题：前半段白字、后半段橙色，右侧可放标记。 */
@Composable
fun TopTitle(
    lead: String,
    accent: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (onBack != null) {
            Box(
                Modifier.size(32.dp, 48.dp).semantics { contentDescription = "返回" }.clickable(onClick = onBack),
                contentAlignment = Alignment.CenterStart,
            ) {
                Canvas(Modifier.size(20.dp)) {
                    val half = size.height * .4f
                    val tip = Offset(center.x - half / 2, center.y)
                    val stroke = 2.dp.toPx()
                    drawLine(Palette.Muted, tip, tip + Offset(half, -half), stroke, StrokeCap.Round)
                    drawLine(Palette.Muted, tip, tip + Offset(half, half), stroke, StrokeCap.Round)
                }
            }
        }
        Row(modifier = Modifier.weight(1f)) {
            Text(lead, style = Type.Display.copy(fontSize = 24.sp))
            Text(accent, style = Type.Display.copy(fontSize = 24.sp, color = Palette.Fire2))
        }
        trailing()
    }
}

/** 小标记：默认橙色渐变，ghost 为暗底描边。 */
@Composable
fun Chip(text: String, ghost: Boolean = false) {
    val modifier = if (ghost) Modifier.panel(Palette.Panel, Palette.Line2) else Modifier.panel(Palette.FireGradient, Color.Transparent)
    Text(
        text,
        style = Type.Small.copy(color = if (ghost) Palette.Muted else Palette.OnAccent),
        modifier = modifier.padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

/** 区块标题：左侧橙色竖条，右侧可放说明或链接。 */
@Composable
fun SectionHeader(title: String, trailing: String? = null, onTrailing: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(14.dp).background(Palette.Fire))
        Spacer(Modifier.width(8.dp))
        Text(title, style = Type.Display.copy(fontSize = 18.sp), modifier = Modifier.weight(1f))
        if (trailing != null) {
            val clickable = if (onTrailing != null) Modifier.clickable(onClick = onTrailing) else Modifier
            Text(trailing, style = Type.Small, modifier = clickable)
        }
    }
}

/** 主卡片：火光渐变底；alert 为红色警示样式。 */
@Composable
fun HeroCard(
    eyebrow: String,
    title: String,
    body: String,
    alert: Boolean = false,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val brush = Brush.linearGradient(listOf(if (alert) Color(0xFF3A0D18) else Palette.Panel2, Palette.Panel, Palette.Panel))
    val border = if (alert) Palette.Lose.copy(alpha = 0.4f) else Palette.Fire.copy(alpha = 0.35f)
    Box(Modifier.fillMaxWidth().panel(brush, border).padding(18.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Text(eyebrow, style = Type.Tiny.copy(color = if (alert) Palette.Lose else Palette.Fire2, letterSpacing = 2.sp))
            Text(title, style = Type.Display.copy(fontSize = 26.sp), modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
            Text(body, style = Type.Small)
            content()
        }
        Box(Modifier.align(Alignment.TopEnd)) { trailing() }
    }
}

/** 开关开启时为橙色，关闭时为暗蓝灰色。 */
@Composable
fun CnSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(46.dp, 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (checked) Palette.Fire else Palette.SwitchOff)
            .clickable(enabled = enabled) { onChange(!checked) },
    ) {
        Box(
            Modifier
                .padding(3.dp)
                .size(20.dp)
                .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .clip(RoundedCornerShape(10.dp))
                .background(if (checked) Palette.OnAccent else Palette.Muted),
        )
    }
}

/** 按钮样式。 */
enum class ButtonKind { PRIMARY, GHOST, DANGER }

/** 按钮按操作类型区分填充和描边，行内操作可使用小尺寸。 */
@Composable
fun CnButton(
    text: String,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    small: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val base = when (kind) {
        ButtonKind.PRIMARY -> Modifier.panel(Palette.FireGradient, Color.Transparent)
        ButtonKind.GHOST -> Modifier.panel(Palette.Panel2, Palette.Line2)
        ButtonKind.DANGER -> Modifier.panel(Palette.Lose.copy(alpha = 0.08f), Palette.Lose.copy(alpha = 0.35f))
    }
    val color = when (kind) {
        ButtonKind.PRIMARY -> Palette.OnAccent
        ButtonKind.GHOST -> Palette.Ink
        ButtonKind.DANGER -> Palette.Lose
    }
    Text(
        text,
        textAlign = TextAlign.Center,
        style = Type.Body.copy(
            color = if (enabled) color else color.copy(alpha = 0.5f),
            fontSize = if (small) 12.sp else 16.sp,
            fontWeight = if (kind == ButtonKind.PRIMARY) FontWeight.Bold else FontWeight.Medium,
            letterSpacing = if (small) 0.sp else if (kind == ButtonKind.PRIMARY) 2.sp else 1.sp,
        ),
        modifier = modifier
            .then(base)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (small) 5.dp else 12.dp),
    )
}

/** 两个等宽按钮并排。 */
@Composable
fun ButtonRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** 状态四宫格中的一格。 */
@Composable
fun StatCell(label: String, value: String, ok: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.panel().padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = Type.Tiny)
        Text(value, style = Type.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (ok) Palette.Win else Palette.Lose))
    }
}

/** 提示条的语气。 */
enum class TipKind { NORMAL, ERROR, GOOD }

/** 左侧色条提示。 */
@Composable
fun Tip(text: String, kind: TipKind = TipKind.NORMAL) {
    val (bar, bg, color) = when (kind) {
        TipKind.NORMAL -> Triple(Palette.Fire2, Palette.Fire2.copy(alpha = 0.06f), Palette.Muted)
        TipKind.ERROR -> Triple(Palette.Lose, Palette.Lose.copy(alpha = 0.08f), Color(0xFFFFC3C9))
        TipKind.GOOD -> Triple(Palette.Win, Palette.Win.copy(alpha = 0.07f), Color(0xFFBDF3EA))
    }
    Text(
        text,
        style = Type.Small.copy(color = color),
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .drawBehind { drawRect(bar, size = size.copy(width = 3.dp.toPx())) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/** 键值清单容器，行之间有分隔线。 */
@Composable
fun KeyValueList(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().panel(), content = content)
}

/** 清单中的分隔线。 */
@Composable
fun ListDivider() {
    HorizontalDivider(thickness = 1.dp, color = Palette.Line)
}

/** 键值行：左侧灰色标签，右侧右对齐的值。 */
@Composable
fun KeyValueRow(label: String, value: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = Type.Body.copy(fontSize = 13.sp, color = Palette.Muted))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() }
    }
}

/** 键值行的纯文字值。 */
@Composable
fun KeyValueRow(label: String, value: String, color: Color = Palette.Ink, bold: Boolean = false) {
    KeyValueRow(label) {
        Text(value, textAlign = TextAlign.End, style = Type.Body.copy(fontSize = 13.sp, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
    }
}

/** 键值行：名称加等宽标签两行。 */
@Composable
fun KeyValueClan(label: String, name: String, tag: String) {
    KeyValueRow(label) {
        Column(horizontalAlignment = Alignment.End) {
            Text(name, style = Type.Body.copy(fontSize = 13.sp))
            Text(tag, style = Type.Mono)
        }
    }
}

/** 设置行：标题与小字说明，右侧放箭头或控件。 */
@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = { Text("›", style = Type.Body.copy(color = Palette.Muted)) },
) {
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        Modifier.fillMaxWidth().then(clickable).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Body.copy(fontSize = 14.sp, color = if (danger) Palette.Lose else Palette.Ink))
            if (subtitle != null) Text(subtitle, style = Type.Tiny)
        }
        trailing()
    }
}

/** 分段选择：选中项为橙色渐变。 */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Text(
                label,
                style = Type.Small.copy(color = if (on) Palette.OnAccent else Palette.Muted),
                modifier = (if (on) Modifier.panel(Palette.FireGradient, Color.Transparent) else Modifier.panel(Palette.Panel, Palette.Line2))
                    .clickable { onSelect(value) }
                    .padding(horizontal = 12.dp, vertical = 3.dp),
            )
        }
    }
}
