package cn.mycac.cnsync.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 提取类型：成员名单、部落战或联赛。 */
@Serializable
enum class ExtractKind(val label: String) {
    @SerialName("members")
    MEMBERS("成员名单"),

    @SerialName("war")
    WAR("部落战"),

    @SerialName("league")
    LEAGUE("联赛"),
}

/** 游戏内职位，内存值 1、2、3、4 依次为成员、首领、长老、副首领。 */
@Serializable
enum class ClanRole(val memoryValue: Int, val apiValue: String, val label: String, val rank: Int) {
    @SerialName("member")
    MEMBER(1, "member", "成员", 3),

    @SerialName("leader")
    LEADER(2, "leader", "首领", 0),

    @SerialName("admin")
    ADMIN(3, "admin", "长老", 2),

    @SerialName("coLeader")
    CO_LEADER(4, "coLeader", "副首领", 1);

    companion object {
        /** 按内存中的职位值换算，未知值返回空。 */
        fun fromMemory(value: Int): ClanRole? = entries.firstOrNull { it.memoryValue == value }
    }
}

/**
 * 国服部落联赛段位，编号取自游戏段位表，与成员个人段位和入部落要求独立。
 * 明确区分游戏中的未排名和无法识别的编号。
 */
@Serializable
enum class ClanLeague(val memoryValue: Int, val apiValue: String, val label: String) {
    UNRANKED(0, "Unranked", "未排名"),
    BRONZE_III(1, "Bronze League III", "铜杯联赛 3"),
    BRONZE_II(2, "Bronze League II", "铜杯联赛 2"),
    BRONZE_I(3, "Bronze League I", "铜杯联赛 1"),
    SILVER_III(4, "Silver League III", "银杯联赛 3"),
    SILVER_II(5, "Silver League II", "银杯联赛 2"),
    SILVER_I(6, "Silver League I", "银杯联赛 1"),
    GOLD_III(7, "Gold League III", "金杯联赛 3"),
    GOLD_II(8, "Gold League II", "金杯联赛 2"),
    GOLD_I(9, "Gold League I", "金杯联赛 1"),
    CRYSTAL_III(10, "Crystal League III", "水晶杯联赛 3"),
    CRYSTAL_II(11, "Crystal League II", "水晶杯联赛 2"),
    CRYSTAL_I(12, "Crystal League I", "水晶杯联赛 1"),
    MASTER_III(13, "Master League III", "大师杯联赛 3"),
    MASTER_II(14, "Master League II", "大师杯联赛 2"),
    MASTER_I(15, "Master League I", "大师杯联赛 1"),
    CHAMPION_III(16, "Champion League III", "冠军杯联赛 3"),
    CHAMPION_II(17, "Champion League II", "冠军杯联赛 2"),
    CHAMPION_I(18, "Champion League I", "冠军杯联赛 1"),
    TITAN_III(19, "Titan League III", "泰坦杯联赛 3"),
    TITAN_II(20, "Titan League II", "泰坦杯联赛 2"),
    TITAN_I(21, "Titan League I", "泰坦杯联赛 1"),
    LEGEND(22, "Legend League", "传奇杯联赛");

    companion object {
        /** 未收录的编号不上报，避免覆盖服务器已有段位。 */
        fun fromMemory(value: Int): ClanLeague? = entries.firstOrNull { it.memoryValue == value }
    }
}

/**
 * 一次内存扫描的统计，用于记录详情中的排查信息。
 *
 * 字节数为单遍扫描的堆大小，用时包含全部扫描与指针读取。
 */
@Serializable
data class ScanStats(
    val scannedBytes: Long,
    val elapsedMillis: Long,
    val rawEntries: Int = 0,
)

/**
 * “我的部落”成员页提取结果。
 *
 * 成员只取部落资料当前成员列表中的条目，显示人数取部落头部的人数字段。
 */
@Serializable
data class MemberSnapshot(
    val clanTag: String,
    val clanName: String,
    val clanLevel: Int,
    val badgeCode: Long,
    val displayedCount: Int,
    val members: List<ClanMember>,
    val league: ClanLeague? = null,
)

/** 成员名单中的一人。 */
@Serializable
data class ClanMember(
    val tag: String,
    val name: String,
    val role: ClanRole,
    val townHallLevel: Int,
)

/** 联赛分组状态，与上报接口取值一致。 */
@Serializable
enum class GroupState(val apiValue: String) {
    @SerialName("preparation")
    PREPARATION("preparation"),

    @SerialName("inWar")
    IN_WAR("inWar"),

    @SerialName("ended")
    ENDED("ended"),
}

/** 单轮战争状态，与上报接口取值一致。 */
@Serializable
enum class RoundState(val apiValue: String, val label: String) {
    @SerialName("preparation")
    PREPARATION("preparation", "准备日"),

    @SerialName("inWar")
    IN_WAR("inWar", "进行中"),

    @SerialName("warEnded")
    WAR_ENDED("warEnded", "已结束"),
}

/**
 * 联赛页提取结果：分组、赛季名单、全部轮次比分汇总，以及当前查看那一轮的明细。
 *
 * 游戏同一时间只保留当前查看那一轮的阵容与每刀，往轮需在游戏中点开后再提取。
 */
@Serializable
data class LeagueSnapshot(
    val season: String,
    val groupState: GroupState,
    val roundCount: Int,
    val currentRound: Int,
    val teamSize: Int,
    val ownClanTag: String,
    val clans: List<GroupClan>,
    val summaries: List<RoundSummary>,
    val viewed: ViewedRound? = null,
    val viewedSkipReason: String? = null,
)

/** 分组中的一个部落及其赛季名单。 */
@Serializable
data class GroupClan(
    val tag: String,
    val name: String,
    val badgeCode: Long,
    val level: Int,
    val roster: List<RosterEntry>,
)

/** 赛季名单中的一人及其大本营等级。 */
@Serializable
data class RosterEntry(val tag: String, val name: String, val townHallLevel: Int)

/**
 * 某轮某场的比分汇总，A、B 两方顺序与游戏内保存一致。
 *
 * 摧毁合计为每个基地最高摧毁率之和，除以每轮人数即为摧毁率。
 */
@Serializable
data class RoundSummary(
    val roundNumber: Int,
    val ended: Boolean,
    val a: SideScore,
    val b: SideScore,
)

/** 一方在一场中的星数、摧毁合计与已用进攻次数。 */
@Serializable
data class SideScore(
    val tag: String,
    val stars: Int,
    val destructionSum: Int,
    val attacks: Int,
)

/** 当前查看那一轮的双方阵容与每刀明细。 */
@Serializable
data class ViewedRound(
    val roundNumber: Int,
    val state: RoundState,
    val startAtEpochSeconds: Long? = null,
    val endAtEpochSeconds: Long? = null,
    val clan: WarSide,
    val opponent: WarSide,
    val attacks: List<WarAttack>,
)

/** 一方的阵容与比分。 */
@Serializable
data class WarSide(
    val tag: String,
    val name: String,
    val stars: Int,
    val destructionPercentage: Double,
    val attacks: Int,
    val lineup: List<LineupEntry>,
)

/** 阵容中的一人、大本营等级及地图位置。 */
@Serializable
data class LineupEntry(val tag: String, val name: String, val townHallLevel: Int, val mapPosition: Int)

/** 一刀结果。 */
@Serializable
data class WarAttack(
    val attackerTag: String,
    val defenderTag: String,
    val stars: Int,
    val destructionPercentage: Int,
    val durationSeconds: Int,
)

/**
 * 部落战页提取结果：双方部落、完整参战名单与每刀。
 *
 * 游戏内存只保存一个时间：准备日为开战时间，之后为结束时间；另一个按战斗日 24 小时推算。
 */
@Serializable
data class ClanWarSnapshot(
    val state: RoundState,
    val teamSize: Int,
    val startAtEpochSeconds: Long,
    val endAtEpochSeconds: Long,
    val clan: WarClan,
    val opponent: WarClan,
    val attacks: List<ClanWarAttack>,
)

/** 部落战一方：部落资料与按地图位置排列的参战名单。 */
@Serializable
data class WarClan(
    val tag: String,
    val name: String,
    val badgeCode: Long,
    val level: Int,
    val lineup: List<LineupEntry>,
)

/** 部落战的一刀，order 为游戏内进攻先后（从 1 起）。 */
@Serializable
data class ClanWarAttack(
    val order: Int,
    val attackerTag: String,
    val defenderTag: String,
    val stars: Int,
    val destructionPercentage: Int,
    val durationSeconds: Int,
)

/** 提取阶段的失败原因。 */
@Serializable
enum class ExtractError {
    @SerialName("game_not_running")
    GAME_NOT_RUNNING,

    @SerialName("no_member_data")
    NO_MEMBER_DATA,

    @SerialName("count_mismatch")
    COUNT_MISMATCH,

    @SerialName("no_league_data")
    NO_LEAGUE_DATA,

    @SerialName("league_incomplete")
    LEAGUE_INCOMPLETE,

    @SerialName("no_war_data")
    NO_WAR_DATA,

    @SerialName("war_is_league")
    WAR_IS_LEAGUE,

    @SerialName("war_incomplete")
    WAR_INCOMPLETE,

    @SerialName("structure_changed")
    STRUCTURE_CHANGED,

    @SerialName("root_unavailable")
    ROOT_UNAVAILABLE,
}

/**
 * root 服务返回的提取结果，经 AIDL 以 JSON 文本传回。
 *
 * 成功时恰有一类快照，部落战可同时包含本场和已结束的场次；失败时给出原因与排查数值。
 */
@Serializable
data class ExtractionResult(
    val kind: ExtractKind,
    val members: List<MemberSnapshot> = emptyList(),
    val wars: List<ClanWarSnapshot> = emptyList(),
    val league: LeagueSnapshot? = null,
    val error: ExtractError? = null,
    val detail: Map<String, String> = emptyMap(),
    val stats: ScanStats,
)
