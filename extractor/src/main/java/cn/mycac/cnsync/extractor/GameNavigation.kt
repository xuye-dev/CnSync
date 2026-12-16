package cn.mycac.cnsync.extractor

import android.graphics.BitmapFactory
import java.util.concurrent.TimeUnit

/** 同步期间允许运行的固定动作，调用方无法传入命令、包名或坐标。 */
enum class SyncStep {
    SCRIPT_STATE, STOP_SCRIPT, START_SCRIPT, START_ENGINE, CONFIRM_SCRIPT,
    RESTART_GAME, OPEN_GAME, MEMBERS, HISTORY, RETURN_HOME,
}

/** 页面跳转要等待下一帧验证，未知页面不点击。 */
enum class StepResult { READY, WAIT, MOVED, NO_DETAIL, STOPPED, RUNNING, ERROR, BACKGROUND }

/**
 * 在已授权的本机服务中执行固定导航。
 * 游戏导航只识别游戏截图，爱玩恢复只操作已核对的开始按钮。
 */
internal object GameNavigation {
    private const val SCRIPT = ScriptScreen.PACKAGE
    private const val GAME = GAME_PACKAGE

    /** 每次只提交一个动作，调用端负责等待和超时。 */
    fun execute(step: SyncStep): StepResult = when (step) {
        SyncStep.SCRIPT_STATE -> scriptState()
        SyncStep.STOP_SCRIPT -> stopScript()
        SyncStep.START_SCRIPT -> launch(SCRIPT)
        SyncStep.START_ENGINE -> tapStart(confirm = false)
        SyncStep.CONFIRM_SCRIPT -> tapStart(confirm = true)
        SyncStep.RESTART_GAME -> launch(GAME, restartGame = true)
        SyncStep.OPEN_GAME -> if (focused()) StepResult.READY else launch(GAME)
        else -> navigate(step)
    }

    /** 运行中的脚本有独立执行进程，主程序和网页服务在退出后仍可能存活。 */
    private fun scriptState(): StepResult {
        if (scriptProcesses().none { it.second == "$SCRIPT:sc" }) return StepResult.STOPPED
        return ScriptScreen.state(output("dumpsys", "window", "windows"))
    }

    /** 取完整窗口标识，避免读取控件期间窗口变化后误触其他页面。 */
    private fun activeWindow() = output("dumpsys", "window", "displays").lineSequence()
        .map { it.trim() }.singleOrNull { it.startsWith("mCurrentFocus=Window{") }

    /** 通过标准输出读取控件位置，不在设备上保存界面内容。 */
    private fun tapStart(confirm: Boolean): StepResult {
        val window = activeWindow() ?: return StepResult.WAIT
        if (!ScriptScreen.matchesWindow(window, confirm)) return StepResult.WAIT
        val bounds = ScriptScreen.startButton(output("uiautomator", "dump", "/proc/self/fd/1"), confirm)
            ?: return StepResult.WAIT
        if (activeWindow() != window) return StepResult.WAIT
        output("input", "tap", bounds.centerX().toString(), bounds.centerY().toString())
        return StepResult.MOVED
    }

    /** 强停应用并清理同包名辅助进程，退出后再允许导航游戏。 */
    private fun stopScript(): StepResult {
        repeat(3) {
            output("am", "force-stop", SCRIPT)
            // 独立辅助进程可能在退出前拉起任务服务，清理后再次强停以取消服务重启。
            scriptProcesses().forEach { (pid, _) -> android.os.Process.killProcess(pid) }
            output("am", "force-stop", SCRIPT)
            var stopped = true
            repeat(4) {
                Thread.sleep(200)
                if (scriptProcesses().isNotEmpty()) stopped = false
            }
            if (stopped) return StepResult.STOPPED
        }
        return StepResult.ERROR
    }

    /** 检查主进程及带包名前缀的后台进程，不依赖浮窗或界面状态。 */
    private fun scriptProcesses(): List<Pair<Int, String>> = output("ps", "-A", "-o", "PID,NAME")
        .lineSequence().drop(1).mapNotNull { line ->
            val fields = line.trim().split(Regex("\\s+"), limit = 2)
            val pid = fields.firstOrNull()?.toIntOrNull() ?: return@mapNotNull null
            val name = fields.getOrNull(1)?.trim() ?: return@mapNotNull null
            if (name == SCRIPT || name.startsWith("$SCRIPT:")) pid to name else null
        }.toList()

    /** 查询本机已安装包的真实桌面组件，只启动固定包内的活动。 */
    private fun launch(pkg: String, restartGame: Boolean = false): StepResult {
        val component = output("cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN",
            "-c", "android.intent.category.LAUNCHER", pkg).lineSequence().map { it.trim() }
            .firstOrNull { it.startsWith("$pkg/") && it.matches(Regex("[A-Za-z0-9_.$/]+")) }
            ?: return StepResult.ERROR
        // 先确认启动入口，再让系统在启动前强停游戏。收尾切回游戏时保留当前画面。
        val text = if (restartGame && pkg == GAME) {
            output("am", "start", "-S", "-n", component)
        } else {
            output("am", "start", "-n", component)
        }
        return if (text.contains("Error") || text.contains("Exception")) StepResult.ERROR else StepResult.MOVED
    }

    /** 只在游戏仍持有输入焦点时操作。 */
    private fun focused() = output("dumpsys", "window").lineSequence().any {
        it.contains("mCurrentFocus=Window") && it.contains(" $GAME/")
    }

    /** 识别当前页并在触摸前再次检查输入焦点。 */
    private fun navigate(step: SyncStep): StepResult {
        if (!focused()) return StepResult.BACKGROUND
        val frame = process("screencap", "-p") { BitmapFactory.decodeStream(it) } ?: return StepResult.WAIT
        try {
            if (frame.width < frame.height) return StepResult.WAIT
            val action = GameScreen(frame).next(step)
            if (action.result != StepResult.MOVED) return action.result
            if (!focused()) return StepResult.BACKGROUND
            output("input", "tap", action.x.toString(), action.y.toString())
            return StepResult.MOVED
        } finally {
            frame.recycle()
        }
    }

    /** 只在内存中使用系统命令的结果。 */
    private fun output(vararg args: String) = process(*args) { it.bufferedReader().readText() }

    /** 每条系统操作设独立超时，关闭所有流并回收子进程。 */
    private fun <T> process(vararg args: String, read: (java.io.InputStream) -> T): T {
        val child = ProcessBuilder(*args).redirectErrorStream(true).start()
        val guard = kotlin.concurrent.thread(isDaemon = true) {
            if (!child.waitFor(8, TimeUnit.SECONDS)) child.destroyForcibly()
        }
        return try {
            child.outputStream.close()
            val value = child.inputStream.use(read)
            guard.join()
            check(child.exitValue() == 0 || args[0] == "pidof" && child.exitValue() == 1)
            value
        } finally {
            if (child.isAlive) child.destroyForcibly()
        }
    }
}
