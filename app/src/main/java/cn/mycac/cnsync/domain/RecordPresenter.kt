package cn.mycac.cnsync.domain

import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractRecord
import cn.mycac.cnsync.model.RecordStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 记录在列表中的状态标签与色调。 */
enum class RecordBadge(val label: String) { SUCCESS("成功"), NOT_UPLOADED("未上传"), REJECTED("被拒绝"), PENDING("待重传") }

/** 记录的展示文案，使用设备所在时区。 */
object RecordPresenter {

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    /** 列表标题，例如“成员名单 · 37 人”“部落战 · 30 对 30”“联赛 · 第 6 轮”。 */
    fun title(record: ExtractRecord): String = when (record.kind) {
        ExtractKind.MEMBERS -> {
            val snapshot = record.members
            when {
                snapshot == null -> "成员名单"
                snapshot.members.size != snapshot.displayedCount -> "成员名单 · ${snapshot.members.size}/${snapshot.displayedCount} 人"
                else -> "成员名单 · ${snapshot.members.size} 人"
            }
        }
        ExtractKind.WAR -> record.war?.let { "部落战 · ${it.teamSize} 对 ${it.teamSize} · ${it.state.label}" } ?: "部落战"
        ExtractKind.LEAGUE -> {
            val viewed = record.league?.viewed
            when {
                record.league == null -> "联赛"
                viewed == null -> "联赛 · 分组与名单"
                else -> "联赛 · 第 ${viewed.roundNumber} 轮"
            }
        }
    }

    /** 记录页副标题：时分与结果说明。 */
    fun subtitle(record: ExtractRecord): String = "${clock(record.createdAtMillis)} · ${detail(record)}"

    /** 首页最近记录的标题，例如“联赛第 6 轮 · 36 刀”。 */
    fun homeTitle(record: ExtractRecord): String {
        val viewed = record.league?.viewed
        return if (record.kind == ExtractKind.LEAGUE && viewed != null) {
            "联赛第 ${viewed.roundNumber} 轮 · ${viewed.attacks.size} 刀"
        } else {
            title(record)
        }
    }

    /** 展示服务器接收当时的审核状态，旧记录不猜测审核结论。 */
    fun receipt(record: ExtractRecord): String {
        val action = if (record.duplicate) "内容相同，未重复创建" else "已上传"
        return when (record.batchStatus) {
            "approved" -> "$action · 已通过"
            "pending" -> "$action · 待审核"
            else -> action
        }
    }

    /** 首页最近记录的副标题，带日期。 */
    fun homeSubtitle(record: ExtractRecord): String {
        val detail = when (record.status) {
            RecordStatus.UPLOADED -> receipt(record)
            RecordStatus.EXTRACT_FAILED -> record.failure?.let { "${it.title}，${it.message.split('。').lastOrNull(String::isNotBlank) ?: "未上传"}" }
                ?: "提取失败，未上传"
            else -> detail(record)
        }
        return "${dayTime(record.createdAtMillis)} · $detail"
    }

    /** 结果说明：批次号或失败原因。 */
    private fun detail(record: ExtractRecord): String = when (record.status) {
        RecordStatus.UPLOADED -> buildString {
            append("批次 #${record.batchId}")
            val league = record.league
            val viewed = league?.viewed
            val war = record.war
            when {
                war != null -> append(" · 对阵 ${war.opponent.name} ${war.attacks.size} 刀")
                viewed != null -> append(" · 第 ${viewed.roundNumber} 轮 ${viewed.attacks.size} 刀")
                league != null -> append(" · 分组与名单")
                else -> Unit
            }
            if (record.duplicate || record.batchStatus != null) {
                append(" · ${receipt(record)}")
            }
        }
        RecordStatus.EXTRACT_FAILED -> "${record.failure?.title ?: "提取失败"}，未上传"
        RecordStatus.REJECTED -> record.failure?.title ?: "服务器拒绝"
        RecordStatus.PENDING_RETRY -> "${record.failure?.title ?: "上传失败"}，可重新上传"
    }

    /** 状态标签。 */
    fun badge(record: ExtractRecord): RecordBadge = when (record.status) {
        RecordStatus.UPLOADED -> RecordBadge.SUCCESS
        RecordStatus.EXTRACT_FAILED -> RecordBadge.NOT_UPLOADED
        RecordStatus.REJECTED -> RecordBadge.REJECTED
        RecordStatus.PENDING_RETRY -> RecordBadge.PENDING
    }

    /** 分组日期标题，例如“今天 · 12 月 8 日”。 */
    fun dayHeader(millis: Long): String {
        val date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        val text = "${date.monthValue} 月 ${date.dayOfMonth} 日"
        return when (date) {
            today -> "今天 · $text"
            today.minusDays(1) -> "昨天 · $text"
            else -> text
        }
    }

    /** 当天日期键，用于分组。 */
    fun dayKey(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** 时分。 */
    fun clock(millis: Long): String = timeFormat.format(Instant.ofEpochMilli(millis).atZone(zone))

    /** “今天 13:20”形式的时间。 */
    fun dayTime(millis: Long): String {
        val date = dayKey(millis)
        val today = LocalDate.now(zone)
        val day = when (date) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> "${date.monthValue} 月 ${date.dayOfMonth} 日"
        }
        return "$day ${clock(millis)}"
    }

    /** 把轮次集合压缩成“第 4–6 轮”“第 1、3 轮”。 */
    fun rounds(numbers: Collection<Int>): String {
        if (numbers.isEmpty()) return "无"
        val sorted = numbers.toSortedSet().toList()
        val parts = ArrayList<String>()
        var start = sorted.first()
        var previous = start
        for (number in sorted.drop(1) + Int.MIN_VALUE) {
            if (number == previous + 1) {
                previous = number
                continue
            }
            parts += if (start == previous) "$start" else "$start–$previous"
            start = number
            previous = number
        }
        return "第 ${parts.joinToString("、")} 轮"
    }

    /** 本机已成功上报过的本赛季轮次（含本条）。 */
    fun uploadedRounds(records: List<ExtractRecord>, season: String, clanTag: String): Set<Int> =
        records.asSequence()
            .filter { it.kind == ExtractKind.LEAGUE && it.status == RecordStatus.UPLOADED }
            .mapNotNull { it.league?.takeIf { league -> league.season == season && league.ownClanTag == clanTag }?.viewed?.roundNumber }
            .toSet()

    /** 秒数格式化为“2:41”。 */
    fun duration(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)
}
