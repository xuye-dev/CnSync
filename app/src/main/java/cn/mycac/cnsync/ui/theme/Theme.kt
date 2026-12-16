package cn.mycac.cnsync.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 安卓应用的深色主题配色。
 * 统一定义界面层级、操作和状态颜色。
 */
object Palette {
    val Bg = Color(0xFF131516)
    val Bg2 = Color(0xFF191B1D)
    val Panel = Color(0xFF202225)
    val Panel2 = Color(0xFF2A3031)
    val Line = Color(0xFF363A3B)
    val Line2 = Color(0xFF484D4E)
    val Ink = Color(0xFFF3F5F3)
    val Muted = Color(0xFFA1A6A5)
    val Fire = Color(0xFFC0F95C)
    val OnAccent = Color(0xFF152100)
    val Fire2 = Color(0xFFC0F95C)
    val Gold = Color(0xFFC0F95C)
    val Win = Color(0xFFC0F95C)
    val Lose = Color(0xFFFF8C79)
    val SwitchOff = Color(0xFF363A3B)

    /** 主按钮与选中态的强调色。 */
    val FireGradient = Brush.horizontalGradient(listOf(Fire, Fire2))
}

/** 统一面板与按钮的圆角。 */
fun cutShape(size: Dp = 6.dp) = RoundedCornerShape(size)

/** 常用文字样式，字体使用系统自带字体。 */
object Type {
    val Display = TextStyle(fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Palette.Ink)
    val Body = TextStyle(fontSize = 14.sp, lineHeight = 22.sp, color = Palette.Ink)
    val Small = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, color = Palette.Muted)
    val Tiny = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, color = Palette.Muted)
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Palette.Muted)
    val Number = TextStyle(fontWeight = FontWeight.Bold, color = Palette.Ink, fontFeatureSettings = "tnum")
}

/** 应用主题：深色底，Material 组件仅用于少量系统交互。 */
@Composable
fun CnSyncTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Fire,
            secondary = Palette.Fire2,
            background = Palette.Bg,
            surface = Palette.Panel,
            onBackground = Palette.Ink,
            onSurface = Palette.Ink,
            error = Palette.Lose,
        ),
        content = content,
    )
}
