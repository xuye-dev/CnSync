package cn.mycac.cnsync.extractor

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 每个标记只保留局部的亮度采样，不包含账号信息。
 * 坐标以 1280 × 720 横屏为参照，居中面板与贴边控件分开换算。
 */
internal enum class Mark(
    val x: Int, val y: Int, val w: Int, val h: Int, val threshold: Int, sample: String,
) {
    WELCOME(511, 68, 270, 50, 18, "UlFSUlJSUlJSUVJRUlJSUlR5VCNUVD9VH05OVFRVVFRVvILnVVWb3QAUABweV1VVVwBD8lZW+QBWFKK4mx9WVlfgV9xXWFNQARUH9w4ZV1haAVpSWloXvJEVAAEACFpaXFtbVltcW09bP1tcW1tbW11dXV1dXVxcXFxcXV1dXV0="),
    CONFIRM(580, 568, 148, 65, 18, "ydTU1NTU1NTU1NTU1NTU0rDh4eHh4eHh4eHh4eHh4eGw2NjY2NjY2NjY2NjY2NjYsMvLy8vLaI6m78vLy8vLy7C9vb29vWl+61y9vb29vaitpKSkpKSkpKSkpKSkpKSmopaWlpaWlpaWlpaWlpaWmFuQkJCQkJCQkJCQkJCQkFs="),
    RELOAD(302, 443, 174, 38, 18, "GxsbGxsbGxsbGxsbGxsbGybZG97XG97eGxsbxRsbhBu63LobG3eyshsbG7kbG1ZVG9Ub1xs53t4bnRveG8AbGxveG9cbG94wG2sbMt4bGxsb1RvXGz/eG94bGxvXzF+ztbW1UBsbG9cbGxveuRsbGxsbGxsbGxsbGxsbGxsbGxs="),
    CLOSE(1099, 36, 42, 42, 34, "dBFS3+Xl5OXl5uXd0Qx0eTGMo6ShpqOlpqGhpaWmVw5So5+dEv37+535+wuAnlciUWGNiY8Q+/79/Q2LjXpVIk9mXWBhPfr8/fsRYWBhViJOal9cD/r6NSb8/RJhZFglQVRdWllbXFhbV1taWGpJDz0NRkpVVFVVVVVWTEsXKUc="),
    CLAN_TAB(310, 36, 126, 53, 28, "5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn6Oro5+nn5uXn5+fn5+fn56TLPeJwWyvo4+fn5+fn5+d8F0ogc3BU9t7n5+fn5+fn5tLh29KSxcXn5+fn5+fn5+Xp6Ofn5+Xn5+fn5+fn5+fn5+fn5+fn5+fn5+c="),
    CLAN_OFF(310, 36, 126, 53, 24, "cnJycnJycnJycnJycnJycnJycnJycnJycnJycnJycnJycnJycXVtcnJxcG1ycnJycnJyclajH8s0OBPQcHJycnJycnJBDCUPOFsr5G5ycnJycnJycGlwamlMYWFxcnJycnJycnNzcnJzc3JzcXJycnJycnJycnJycnJycnJycnI="),
    LOGS(346, 465, 178, 49, 29, "kba2t7e3t7e3t7e3t7a267Hh4+Pj4+Pj4+Pj4+Pj48qvqbfb29nZ1tra29va2tvcr6pLzs4YT3NG72uIeeHNzq+ovsHB2EeB+nKsgXSiwaiOcD6kpBNuI2NkEy0vI6KkoZSUlZWVlJWUlZSVlJSUkzSXl5eXl5aXl5eXl5eYmFc="),
    BACK(81, 33, 35, 56, 34, "k6Oinp6enp6enp6enZ+kwnahmpqampqZnJiXmpqanql2oZqbmZybnRj97lyYm56pdqGampkR/Pv91xGYl5yeqXahmpo78f7+7xubmpibnql2oZqbnJmaE67+/k+Ymp6pdqGam5qampuamJubm5meqXSimZqampqampqam5ucoK8="),
    REGULAR(192, 106, 435, 50, 25, "mpeXl5eXl5eXl5eXl5eXl8rAysrKysrKysrKysrKysrIhMjIyMjFzcnIyMjIyMjIxcbFxcXFxaqXasXFxcXFxba3t7e3t7RPG0e3t7e3t7cCt7e3t7e6bCI8tre3t7e3uLe3t7e3t7e3t7e3t7e3t7a3t7e3t7e3t7e3t7e3t7c="),
    REGULAR_OFF(192, 106, 435, 50, 23, "pKKioqKioqKioqKioqKiop+Sn5+fn5+fn5+fn5+fn5+ahpqampqXnJqampqampqalZKVlZWVl56BXJWVlZWVlX18fHx8fH1BEj19fHx8fHwCfXx8fHx9SRg0fHx8fHx8fXx8fHx8fHx8fHx8fHx8fH19fX19fX19fX19fX19fX0="),
    OTHER(654, 106, 432, 50, 24, "b25vbm9ub25vbm9ub25vb8vKysrKysrKysrKysrKysqxB8nJycnIy8vNycnJycnJCsbGxsbGde6EfMbGxsbGxn+1t7e3tzGmZyW3t7e3t7eKtre3t7dUGA8nt7e3t7e3tba3t7e3t7e3t7e3t7e3t7e3t7e3t7e3t7e3t7e3t7c="),
    SUMMARY(155, 181, 192, 46, 29, "S0tKRUtLS0tLS0tLS0tLS2z/+ftKSkpKSkpKSkpKSkry4fX9S0lOREVLKy0uS0lDwuZ7+0quIbiJ5lRw985d3y1rPNBJcyrwBh6GkLHqmYofxcTxO+8yAD4C8MX08T7ZJx8XFjoCKwMAAC4gDhAAATo6Ojo6Ojo6Ojo6Ojo6Ojo="),
    DETAIL(922, 282, 202, 52, 27, "0P39/f39/f7+/v7+/v7+/fP8/fz8/fz8/Pz8/Pz8/PHxsaj8+/v9/f35/f37+/zs6quU+/v7bsuBUOv8+/v66eS4bPr6+te+bYXSffr6+uThKxbi4uIN4g9jGiHi4uHi5+Hk4+Pj4+Pj4+Li4uLi5KTq6urq6enp6enp6enp6aY="),
    CAMP(31, 577, 114, 123, 32, "xMTExcTFxMXExMLExcXFxMLCwcBlboFqZ2g7XMLCwsLBwcB1VHWdhrRzalLBwcHBv7+/inDGsczOrJuQhL+/v76+vb5lUJKXp4OxNr6+vr69vby6aKOepZx5fHS9vb29u7u7u7taH7Hj5Lu7u7u7u7m5ubm5ubm5ubm5ubm5ubk="),
    MAP(558, 590, 162, 66, 35, "3dfY2NjY2NjY2NjY2NjY287m5ubm5ubm5ubm5ubm5ubG39/g39/f39/f39/f39/gutnZ2dXUys1p163Z2dnY2KjNzs7NsO3ASdjezMzNyrKYmJmZnA6bCpkNLpmZmZiZlJSUlJSUlJSUlJSUlJSTlJuXl5eXl5eXl5eXl5eXl5s="),
    CHAT(22, 337, 67, 68, 34, "wcHBwX+O3d7i41tvdHdlx8DAwcCBidze4uVcb3R6Zbq/v7+/Fb7V3eLlW250dcW9vr6+vb9LxMRt/v78//7+/ry8vLy7vru8j/39Df0M/w27u7u7u7u7u7gx/////v//urq6urq6urq6urkju7q6ure5uLi4uLi4uLi4uLi4uLg="),
    BUILD(1144, 583, 117, 110, 40, "xsbGxsbGycfGxsbGxsbHxsTFx5P82/h4o8bHxsXExMXHy83Szs3OwnZz087Lx8PAz9XBxsfGtFpp1dzb19HHxNDY2Gq7eGRLen962dnSyMHFzNDT1dbW1tYzb0E3x8G9vb/Bw8XGxsbFxcPBv768vLq6urq48/rmura6urq6urs="),
    LEVEL(13, 17, 43, 44, 52, "ERkcIh0cHDCpFBkYFxIREh0eHXSenJ2hpaustLYvFhEYP66ZfWFJQ02irKWBrNM2EZKVmfv+Q/r+tA38/IOjryCdk5bK/P37/t9l/Px/oNh12NGY+/77/P+taPz7jry7IRMOgjgnIB8nZIw2O5MLMkNLDMDeaRWNhsAOMslYf1g=");

    val light: ByteArray = Base64.decode(sample, Base64.DEFAULT)
}

/**
 * 每帧最多返回一个已经匹配到的点击目标。
 * WAIT 表示当前画面无法确认，不允许盲点。
 */
internal data class ScreenAction(val result: StepResult, val x: Int = 0, val y: Int = 0)

/**
 * 先验证页面标志，再在预期区域搜索按钮。
 * 只操作本部落页面，不进入对战地图或任何编辑、退出部落按钮。
 */
internal class GameScreen(private val frame: Bitmap) {
    private val scale = min(frame.width / 1280f, frame.height / 720f)
    private val wait = ScreenAction(StepResult.WAIT)
    private val ready = ScreenAction(StepResult.READY)
    private val pixels = IntArray(frame.width * frame.height).also {
        frame.getPixels(it, 0, frame.width, 0, 0, frame.width, frame.height)
    }

    /** 根据目标步骤选择可执行操作，已经打开的页直接复用。 */
    fun next(step: SyncStep): ScreenAction {
        if (step == SyncStep.MEMBERS) {
            locate(Mark.RELOAD, 4, 4)?.let { return it }
            if (locate(Mark.WELCOME, 4, 4) != null) return locate(Mark.CONFIRM, 4, 4) ?: wait
        }
        val close = locate(Mark.CLOSE)
        if (close != null) {
            if (step == SyncStep.RETURN_HOME) return close
            val clanTab = locate(Mark.CLAN_TAB)
            val logs = locate(Mark.LOGS, 110, 16)
            val regular = locate(Mark.REGULAR)
            val other = locate(Mark.OTHER)
            val history = locate(Mark.SUMMARY)
            if (step == SyncStep.MEMBERS) {
                if (logs != null && clanTab != null) return ready
                if (history != null || other != null) return locate(Mark.BACK) ?: wait
                return locate(Mark.CLAN_OFF) ?: wait
            }
            if (clanTab == null) return wait
            if (logs != null) return logs
            if (other != null) return locate(Mark.REGULAR_OFF) ?: wait
            if (regular != null && history != null) {
                return locate(Mark.DETAIL, 18, 14) ?: ScreenAction(StepResult.NO_DETAIL)
            }
            return wait
        }
        val camp = locate(Mark.CAMP)
        if (camp != null && locate(Mark.MAP) != null) {
            return if (step == SyncStep.HISTORY) ready else camp
        }
        if (locate(Mark.CHAT) != null && locate(Mark.BUILD) != null && locate(Mark.LEVEL) != null) {
            if (step == SyncStep.RETURN_HOME) return ready
            if (step == SyncStep.MEMBERS) {
                return ScreenAction(StepResult.MOVED, (64 * scale).roundToInt(), (78 * scale).roundToInt())
            }
        }
        return wait
    }

    /** 在预期位置附近对比 16 × 8 个亮度点，用最接近的匹配中心作为点击点。 */
    private fun locate(mark: Mark, rangeX: Int = 12, rangeY: Int = 10): ScreenAction? {
        val corner = mark in listOf(Mark.CAMP, Mark.BUILD, Mark.CHAT, Mark.LEVEL)
        val originX = when {
            mark == Mark.BUILD -> frame.width - 1280 * scale
            corner -> 0f
            else -> (frame.width - 1280 * scale) / 2
        }
        val originY = when (mark) {
            Mark.BUILD, Mark.CAMP -> frame.height - 720 * scale
            Mark.LEVEL -> 0f
            else -> (frame.height - 720 * scale) / 2
        }
        val x = originX + mark.x * scale
        val y = originY + mark.y * scale
        var best = mark.threshold * 128
        var found: ScreenAction? = null
        val xs = IntArray(16) { (x + (it + .5f) * mark.w * scale / 16).toInt() }
        val ys = IntArray(8) { (y + (it + .5f) * mark.h * scale / 8).toInt() }
        val stride = if (rangeX <= 4 && rangeY <= 4) 1 else 2
        for (row in -rangeY..rangeY step stride) {
            val dy = (row * scale).roundToInt()
            if (ys.first() + dy < 0 || ys.last() + dy >= frame.height) continue
            for (col in -rangeX..rangeX step stride) {
                val dx = (col * scale).roundToInt()
                if (xs.first() + dx < 0 || xs.last() + dx >= frame.width) continue
                var error = 0
                for (i in 0 until 128) {
                    val pixel = pixels[(ys[i / 16] + dy) * frame.width + xs[i % 16] + dx]
                    val light = (Color.red(pixel) * 3 + Color.green(pixel) * 6 + Color.blue(pixel)) / 10
                    error += abs(light - (mark.light[i].toInt() and 255))
                    if (error >= best) break
                }
                if (error < best) {
                    best = error
                    found = ScreenAction(StepResult.MOVED, (x + mark.w * scale / 2).roundToInt() + dx, (y + mark.h * scale / 2).roundToInt() + dy)
                }
            }
        }
        return found
    }
}
