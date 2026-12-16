package cn.mycac.cnsync.extractor

import android.os.SystemClock
import cn.mycac.cnsync.extractor.league.LeagueExtractor
import cn.mycac.cnsync.extractor.members.MemberExtractor
import cn.mycac.cnsync.extractor.war.WarExtractor
import cn.mycac.cnsync.extractor.memory.GameMemory
import cn.mycac.cnsync.extractor.memory.GameReader
import cn.mycac.cnsync.model.AppJson
import cn.mycac.cnsync.model.ExtractError
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractionResult
import cn.mycac.cnsync.model.ScanStats

/**
 * 在 root 进程中执行一次提取并序列化结果。
 *
 * 每次调用重新定位游戏进程并打开只读内存文件，结束即关闭；同一时间只执行一次提取。
 */
internal class ExtractionEngine {

    private val lock = Any()

    /** 执行指定类型的提取，返回 ExtractionResult 的 JSON 文本。 */
    fun run(kind: ExtractKind): String = synchronized(lock) {
        AppJson.encodeToString(ExtractionResult.serializer(), extract(kind))
    }

    /** 打开游戏内存并分派到对应提取器，任何异常都转为结构异常而不终止服务。 */
    private fun extract(kind: ExtractKind): ExtractionResult {
        val started = SystemClock.elapsedRealtime()
        val pid = GameProcess.findPid()
            ?: return failure(kind, ExtractError.GAME_NOT_RUNNING, emptyMap(), stats(0, started, 0))
        return try {
            val opened = GameMemory.open(pid)
                ?: return failure(kind, ExtractError.ROOT_UNAVAILABLE, mapOf("stage" to "open_memory"), stats(0, started, 0))
            opened.use { memory ->
                val reader = GameReader(memory)
                when (kind) {
                    ExtractKind.MEMBERS -> finish(kind, MemberExtractor(memory, reader).extract(), memory, started) {
                        stats -> ExtractionResult(kind, members = this, stats = stats)
                    }
                    ExtractKind.WAR -> finish(kind, WarExtractor(memory, reader).extract(), memory, started) {
                        stats -> ExtractionResult(kind, wars = this, stats = stats)
                    }
                    ExtractKind.LEAGUE -> finish(kind, LeagueExtractor(memory, reader).extract(), memory, started) {
                        stats -> ExtractionResult(kind, league = this, stats = stats)
                    }
                }
            }
        } catch (error: Exception) {
            failure(kind, ExtractError.STRUCTURE_CHANGED, mapOf("exception" to error.javaClass.simpleName), stats(0, started, 0))
        }
    }

    /** 把提取结果与扫描统计组装为返回值。 */
    private inline fun <T> finish(
        kind: ExtractKind,
        outcome: Outcome<T>,
        memory: GameMemory,
        started: Long,
        success: T.(ScanStats) -> ExtractionResult,
    ): ExtractionResult {
        val stats = stats(memory.heapBytes, started, outcome.rawEntries)
        return when (outcome) {
            is Outcome.Success -> outcome.value.success(stats)
            is Outcome.Failure -> failure(kind, outcome.error, outcome.detail, stats)
        }
    }

    /** 计算本次扫描统计。 */
    private fun stats(bytes: Long, started: Long, raw: Int) =
        ScanStats(bytes, SystemClock.elapsedRealtime() - started, raw)

    /** 组装失败结果。 */
    private fun failure(kind: ExtractKind, error: ExtractError, detail: Map<String, String>, stats: ScanStats) =
        ExtractionResult(kind, error = error, detail = detail, stats = stats)
}
