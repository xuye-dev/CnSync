package cn.mycac.cnsync.domain

import cn.mycac.cnsync.model.AppJson
import cn.mycac.cnsync.model.ClanWarSnapshot
import cn.mycac.cnsync.model.LeagueReportBody
import cn.mycac.cnsync.model.LeagueSnapshot
import cn.mycac.cnsync.model.MemberSnapshot
import cn.mycac.cnsync.model.MembersReportBody
import cn.mycac.cnsync.model.ReportAttack
import cn.mycac.cnsync.model.ReportGroupClan
import cn.mycac.cnsync.model.ReportLineupMember
import cn.mycac.cnsync.model.ReportMember
import cn.mycac.cnsync.model.ReportRosterMember
import cn.mycac.cnsync.model.ReportRound
import cn.mycac.cnsync.model.ReportRoundSide
import cn.mycac.cnsync.model.ReportWarAttack
import cn.mycac.cnsync.model.ReportWarClan
import cn.mycac.cnsync.model.WarClan
import cn.mycac.cnsync.model.WarReportBody
import cn.mycac.cnsync.model.ViewedRound
import cn.mycac.cnsync.model.WarSide
import java.time.Instant

/** 把提取快照转换为上报接口正文（JSON 文本）。 */
class ReportBuilder(private val appVersion: String) {

    /** 成员名单正文。 */
    fun members(snapshot: MemberSnapshot, extractedAtMillis: Long): String = AppJson.encodeToString(
        MembersReportBody.serializer(),
        MembersReportBody(
            clanTag = snapshot.clanTag,
            clanName = snapshot.clanName,
            clanLevel = snapshot.clanLevel,
            badgeCode = snapshot.badgeCode,
            leagueName = snapshot.league?.apiValue,
            memberCount = snapshot.displayedCount,
            members = snapshot.members.map { ReportMember(it.tag, it.name, it.role.apiValue, it.townHallLevel) },
            extractedAt = iso(extractedAtMillis),
            appVersion = appVersion,
        ),
    )

    /** 部落战正文：双方部落、完整名单与每刀。 */
    fun war(snapshot: ClanWarSnapshot, extractedAtMillis: Long): String = AppJson.encodeToString(
        WarReportBody.serializer(),
        WarReportBody(
            clanTag = snapshot.clan.tag,
            state = snapshot.state.apiValue,
            teamSize = snapshot.teamSize,
            startAt = iso(snapshot.startAtEpochSeconds * 1000),
            endAt = iso(snapshot.endAtEpochSeconds * 1000),
            clan = warClan(snapshot.clan),
            opponent = warClan(snapshot.opponent),
            attacks = snapshot.attacks.map {
                ReportWarAttack(it.order, it.attackerTag, it.defenderTag, it.stars, it.destructionPercentage.toDouble(), it.durationSeconds)
            },
            extractedAt = iso(extractedAtMillis),
            appVersion = appVersion,
        ),
    )

    /** 部落战一方的部落资料与名单。 */
    private fun warClan(clan: WarClan) = ReportWarClan(
        tag = clan.tag,
        name = clan.name,
        badgeCode = clan.badgeCode,
        clanLevel = clan.level,
        members = clan.lineup.map { ReportLineupMember(it.tag, it.name, it.townHallLevel, it.mapPosition) },
    )

    /** 联赛正文：分组、赛季名单，以及当前查看那一轮（准备日或非本方对战时不含轮次）。 */
    fun league(snapshot: LeagueSnapshot, extractedAtMillis: Long): String = AppJson.encodeToString(
        LeagueReportBody.serializer(),
        LeagueReportBody(
            clanTag = snapshot.ownClanTag,
            season = snapshot.season,
            state = snapshot.groupState.apiValue,
            roundCount = snapshot.roundCount,
            clans = snapshot.clans.map { clan ->
                ReportGroupClan(
                    tag = clan.tag,
                    name = clan.name,
                    badgeCode = clan.badgeCode,
                    clanLevel = clan.level,
                    members = clan.roster.takeIf { it.isNotEmpty() }?.map {
                        ReportRosterMember(it.tag, it.name, it.townHallLevel)
                    },
                )
            },
            rounds = listOfNotNull(snapshot.viewed?.let { round(it, snapshot.teamSize) }),
            extractedAt = iso(extractedAtMillis),
            appVersion = appVersion,
        ),
    )

    /** 一轮的双方阵容、比分与每刀。 */
    private fun round(round: ViewedRound, teamSize: Int) = ReportRound(
        roundNumber = round.roundNumber,
        state = round.state.apiValue,
        teamSize = teamSize,
        startAt = round.startAtEpochSeconds?.let { iso(it * 1000) },
        endAt = round.endAtEpochSeconds?.let { iso(it * 1000) },
        clan = side(round.clan),
        opponent = side(round.opponent),
        attacks = round.attacks.map {
            ReportAttack(it.attackerTag, it.defenderTag, it.stars, it.destructionPercentage.toDouble(), it.durationSeconds)
        },
    )

    /** 一方的比分与阵容。 */
    private fun side(side: WarSide) = ReportRoundSide(
        tag = side.tag,
        name = side.name,
        stars = side.stars,
        destructionPercentage = side.destructionPercentage,
        attacks = side.attacks,
        members = side.lineup.map { ReportLineupMember(it.tag, it.name, it.townHallLevel, it.mapPosition) },
    )

    /** 带 Z 的 ISO 8601 时间。 */
    private fun iso(millis: Long): String = Instant.ofEpochMilli(millis).toString()
}
