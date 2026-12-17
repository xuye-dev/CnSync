package cn.mycac.cnsync.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * POST /reports/members 正文，字段与服务端上报契约一一对应。
 *
 * 未取得的可选字段为空时不输出。
 */
@Serializable
data class MembersReportBody(
    @SerialName("clan_tag") val clanTag: String,
    @SerialName("clan_name") val clanName: String,
    @SerialName("clan_level") val clanLevel: Int,
    @SerialName("badge_code") val badgeCode: Long,
    @SerialName("league_name") val leagueName: String? = null,
    @SerialName("member_count") val memberCount: Int,
    val members: List<ReportMember>,
    @SerialName("extracted_at") val extractedAt: String,
    @SerialName("app_version") val appVersion: String? = null,
)

/** 成员名单中的一人。 */
@Serializable
data class ReportMember(
    val tag: String,
    val name: String,
    val role: String,
    @SerialName("town_hall_level") val townHallLevel: Int,
)

/**
 * POST /reports/league 正文。
 *
 * 只上报本方参与的对战；轮次可只含当前查看那一轮。
 */
@Serializable
data class LeagueReportBody(
    @SerialName("clan_tag") val clanTag: String,
    val season: String,
    val state: String,
    @SerialName("round_count") val roundCount: Int,
    val clans: List<ReportGroupClan>,
    val rounds: List<ReportRound>,
    @SerialName("extracted_at") val extractedAt: String,
    @SerialName("app_version") val appVersion: String? = null,
)

/** 分组中的一个部落及赛季名单。 */
@Serializable
data class ReportGroupClan(
    val tag: String,
    val name: String,
    @SerialName("badge_code") val badgeCode: Long,
    @SerialName("clan_level") val clanLevel: Int,
    val members: List<ReportRosterMember>? = null,
)

/** 赛季名单中的一人。 */
@Serializable
data class ReportRosterMember(
    val tag: String,
    val name: String,
    @SerialName("town_hall_level") val townHallLevel: Int,
)

/** 本方某一轮的对战。 */
@Serializable
data class ReportRound(
    @SerialName("round_number") val roundNumber: Int,
    val state: String,
    @SerialName("team_size") val teamSize: Int,
    @SerialName("start_at") val startAt: String? = null,
    @SerialName("end_at") val endAt: String? = null,
    val clan: ReportRoundSide,
    val opponent: ReportRoundSide,
    val attacks: List<ReportAttack>,
)

/** 一轮中的一方：比分与阵容。 */
@Serializable
data class ReportRoundSide(
    val tag: String,
    val name: String,
    val stars: Int,
    @SerialName("destruction_percentage") val destructionPercentage: Double,
    val attacks: Int,
    val members: List<ReportLineupMember>,
)

/** 阵容中的一人。 */
@Serializable
data class ReportLineupMember(
    val tag: String,
    val name: String,
    @SerialName("town_hall_level") val townHallLevel: Int,
    @SerialName("map_position") val mapPosition: Int,
)

/** 一刀结果；顺序由服务器按进攻者沿用或顺延。 */
@Serializable
data class ReportAttack(
    @SerialName("attacker_tag") val attackerTag: String,
    @SerialName("defender_tag") val defenderTag: String,
    val stars: Int,
    @SerialName("destruction_percentage") val destructionPercentage: Double,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
)

/**
 * POST /reports/war 正文：本部落当前部落战的双方部落、参战名单与每刀。
 *
 * 比分不上报，由服务器按每个基地的最好成绩计算。
 */
@Serializable
data class WarReportBody(
    @SerialName("clan_tag") val clanTag: String,
    val state: String,
    @SerialName("team_size") val teamSize: Int,
    @SerialName("start_at") val startAt: String,
    @SerialName("end_at") val endAt: String,
    val clan: ReportWarClan,
    val opponent: ReportWarClan,
    val attacks: List<ReportWarAttack>,
    @SerialName("extracted_at") val extractedAt: String,
    @SerialName("app_version") val appVersion: String? = null,
)

/** 部落战一方：部落资料与完整参战名单。 */
@Serializable
data class ReportWarClan(
    val tag: String,
    val name: String,
    @SerialName("badge_code") val badgeCode: Long,
    @SerialName("clan_level") val clanLevel: Int,
    val members: List<ReportLineupMember>,
)

/** 部落战的一刀，带游戏内进攻顺序。 */
@Serializable
data class ReportWarAttack(
    val order: Int,
    @SerialName("attacker_tag") val attackerTag: String,
    @SerialName("defender_tag") val defenderTag: String,
    val stars: Int,
    @SerialName("destruction_percentage") val destructionPercentage: Double,
    @SerialName("duration_seconds") val durationSeconds: Int,
)

/** GET /reports/device 返回的设备信息。 */
@Serializable
data class DeviceInfo(
    val name: String,
    val clans: List<DeviceClan>,
)

/** 设备可上报的国服部落。 */
@Serializable
data class DeviceClan(
    val region: String,
    val tag: String,
    val name: String,
    val alias: String = "",
    @SerialName("last_war") val lastWar: LastWar? = null,
)

/**
 * 服务器已知的最近到期部落战。
 * 未提供该信息时仍从游戏日志发现最近的战报。
 */
@Serializable
data class LastWar(
    @SerialName("opponent_tag") val opponentTag: String,
    @SerialName("end_at") val endAt: String,
    val status: String,
)

/** 上报成功响应：新批次 201，复用相同批次 200。 */
@Serializable
data class ReportAccepted(
    @SerialName("batch_id") val batchId: Long,
    val status: String,
    val duplicate: Boolean,
    @SerialName("received_at") val receivedAt: String,
)

/** 统一错误响应外层。 */
@Serializable
data class ApiErrorEnvelope(val error: ApiErrorBody)

/** 错误代码、可直接显示的提示与字段明细。 */
@Serializable
data class ApiErrorBody(
    val code: String,
    val message: String = "",
    val details: List<ApiErrorDetail> = emptyList(),
    @SerialName("request_id") val requestId: String? = null,
)

/** 校验失败的字段位置与类型。 */
@Serializable
data class ApiErrorDetail(
    val field: String = "",
    val type: String = "",
)
