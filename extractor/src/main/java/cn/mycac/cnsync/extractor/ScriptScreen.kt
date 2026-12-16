package cn.mycac.cnsync.extractor

import android.graphics.Rect
import android.util.Xml
import org.xmlpull.v1.XmlPullParser

/**
 * 只识别爱玩引擎页面和脚本配置窗口各自的开始按钮。
 * 在内存中解析当前界面，忽略其他应用、不可用控件及存在歧义的结果。
 */
internal object ScriptScreen {
    const val PACKAGE = "com.awcocxb"
    private const val ENGINE = "$PACKAGE/com.core.app.ScriptActivity"
    private val boundsPattern = Regex("""\[(\d+),(\d+)]\[(\d+),(\d+)]""")

    /** 区分应用页面和独立的脚本配置浮窗。 */
    fun matchesWindow(window: String, confirm: Boolean): Boolean =
        window.endsWith(if (confirm) " $PACKAGE}" else " $ENGINE}")

    /** 排除退出后残留的服务与悬浮球，也排除等待用户确认的配置窗口。 */
    fun state(windows: String): StepResult {
        val overlays = windows.split("Window #").filter {
            it.contains("package=$PACKAGE appop=SYSTEM_ALERT_WINDOW") && it.contains("isOnScreen=true")
        }
        if (overlays.any { !it.contains("NOT_FOCUSABLE") }) return StepResult.WAIT
        return if (overlays.any { it.contains("KEEP_SCREEN_ON") && it.contains("NOT_TOUCHABLE") }) {
            StepResult.RUNNING
        } else StepResult.WAIT
    }

    /** 提取唯一可点击的开始按钮，允许脚本配置页附带英文翻译。 */
    fun startButton(dump: String, confirm: Boolean): Rect? {
        val start = dump.indexOf("<hierarchy")
        val end = dump.indexOf("</hierarchy>")
        if (start < 0 || end <= start) return null
        val parser = Xml.newPullParser()
        parser.setInput(dump.substring(start, end + "</hierarchy>".length).reader())
        val id = if (confirm) "button_ui" else "btnrun"
        var found: Rect? = null
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "node") continue
            if (parser.getAttributeValue(null, "package") != PACKAGE ||
                parser.getAttributeValue(null, "class") != "android.widget.Button" ||
                parser.getAttributeValue(null, "resource-id")?.substringAfterLast('/') != id ||
                parser.getAttributeValue(null, "text")?.lineSequence()?.firstOrNull()?.trim() != "开始运行" ||
                parser.getAttributeValue(null, "enabled") != "true" ||
                parser.getAttributeValue(null, "clickable") != "true"
            ) continue
            if (found != null) return null
            val bounds = boundsPattern.matchEntire(parser.getAttributeValue(null, "bounds").orEmpty()) ?: return null
            val (left, top, right, bottom) = bounds.groupValues.drop(1).map { it.toInt() }
            found = Rect(left, top, right, bottom).takeUnless { it.isEmpty } ?: return null
        }
        return found
    }
}
