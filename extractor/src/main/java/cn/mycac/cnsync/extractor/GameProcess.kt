package cn.mycac.cnsync.extractor

import java.io.File

/** 定位国服游戏主进程；包名固定，不接受外部输入。 */
internal object GameProcess {

    /** 返回游戏主进程号，未运行时返回空。 */
    fun findPid(): Int? {
        val dirs = File("/proc").listFiles() ?: return null
        return dirs.asSequence()
            .mapNotNull { it.name.toIntOrNull() }
            .firstOrNull { pid -> commandLine(pid) == GAME_PACKAGE }
    }

    /** 读取进程命令行的第一个参数。 */
    private fun commandLine(pid: Int): String? = try {
        File("/proc/$pid/cmdline").readBytes().takeWhile { it != 0.toByte() }.toByteArray().toString(Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }
}
