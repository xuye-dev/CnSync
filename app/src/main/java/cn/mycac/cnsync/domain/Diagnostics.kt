package cn.mycac.cnsync.domain

import cn.mycac.cnsync.model.ExtractRecord
import java.util.Locale

/** 失败记录的排查信息，界面显示与“复制排查信息”共用；不含任何凭证。 */
object Diagnostics {

    private val labels = mapOf(
        "read" to "读到人数",
        "displayed" to "游戏显示",
        "leaders" to "首领人数",
        "stage" to "失败环节",
        "round" to "轮次",
        "value" to "读取数值",
        "status" to "HTTP 状态",
        "error" to "最后错误",
        "field1" to "问题字段",
        "field2" to "问题字段",
        "field3" to "问题字段",
    )

    /** 排查信息的键值行。 */
    fun rows(record: ExtractRecord, verifiedVersion: String): List<Pair<String, String>> = buildList {
        add("类型" to record.kind.label)
        record.clanTag?.let { add("部落" to it) }
        record.failure?.let { failure ->
            add("错误代码" to failure.code)
            failure.detail.forEach { (key, value) -> add((labels[key] ?: key) to value) }
        }
        record.stats?.let { stats ->
            if (stats.rawEntries > 0) add("去重前条目" to stats.rawEntries.toString())
            if (stats.scannedBytes > 0) add("扫描内存" to "${stats.scannedBytes / (1024 * 1024)} MB · ${seconds(stats.elapsedMillis)} 秒")
        }
        if (record.attempts > 0) add("尝试次数" to record.attempts.toString())
        add("游戏版本" to (record.gameVersion?.let { "国服 $it" } ?: "未安装"))
        add("已核对版本" to "国服 $verifiedVersion")
        add("APP 版本" to record.appVersion)
    }

    /** 复制到剪贴板的纯文本。 */
    fun text(record: ExtractRecord, verifiedVersion: String): String = buildString {
        appendLine("国服同步助手排查信息")
        appendLine("时间：${RecordPresenter.dayTime(record.createdAtMillis)}")
        record.failure?.let { appendLine("结果：${it.title}（${it.message}）") }
        rows(record, verifiedVersion).forEach { (label, value) -> appendLine("$label：$value") }
    }.trimEnd()

    /** 毫秒换算为一位小数的秒。 */
    fun seconds(millis: Long): String = String.format(Locale.ROOT, "%.1f", millis / 1000.0)
}
