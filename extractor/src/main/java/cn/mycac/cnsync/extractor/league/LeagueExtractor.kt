package cn.mycac.cnsync.extractor.league

import cn.mycac.cnsync.extractor.GameLayout.Attack
import cn.mycac.cnsync.extractor.GameLayout.Group
import cn.mycac.cnsync.extractor.GameLayout.GroupClan as GroupClanLayout
import cn.mycac.cnsync.extractor.GameLayout.GroupHeader
import cn.mycac.cnsync.extractor.GameLayout.RoundSummary as SummaryLayout
import cn.mycac.cnsync.extractor.GameLayout.War
import cn.mycac.cnsync.extractor.GameLayout.WarMember
import cn.mycac.cnsync.extractor.GameLayout.WarSide as WarSideLayout
import cn.mycac.cnsync.extractor.Outcome
import cn.mycac.cnsync.extractor.memory.GameMemory
import cn.mycac.cnsync.extractor.memory.GameReader
import cn.mycac.cnsync.extractor.memory.Pointers
import cn.mycac.cnsync.model.ExtractError
import cn.mycac.cnsync.model.GroupClan
import cn.mycac.cnsync.model.GroupState
import cn.mycac.cnsync.model.LeagueSnapshot
import cn.mycac.cnsync.model.LineupEntry
import cn.mycac.cnsync.model.RosterEntry
import cn.mycac.cnsync.model.RoundState
import cn.mycac.cnsync.model.RoundSummary
import cn.mycac.cnsync.model.SideScore
import cn.mycac.cnsync.model.ViewedRound
import cn.mycac.cnsync.model.WarAttack
import cn.mycac.cnsync.model.WarSide
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

/**
 * 从联赛相关内存中提取分组、赛季名单、全部轮次比分汇总与当前查看那一轮的明细。
 *
 * 本地库一遍全堆扫描找到分组对象与战争对象，其余全部顺指针读取，不使用堆中零散的旧对象。
 */
internal class LeagueExtractor(
    private val memory: GameMemory,
    private val reader: GameReader,
) {

    /** 参战名单中的一人。 */
    private data class Participant(
        val tag: String,
        val name: String,
        val townHallLevel: Int,
        val flag: Int,
        val rank: Int,
    )

    /** 战争对象中的一方。 */
    private data class Side(val tag: String, val name: String, val participants: List<Participant>)

    /** 当前查看那一轮的战争对象。 */
    private data class WarObject(val address: Long, val state: Int, val time: Long, val a: Side, val b: Side)

    /** 执行提取。 */
    fun extract(): Outcome<LeagueSnapshot> {
        val (groups, wars) = memory.scanLeague()
        if (groups.isEmpty()) return Outcome.Failure(ExtractError.NO_LEAGUE_DATA)

        val group = groups.firstNotNullOfOrNull(::readGroup)
            ?: return structureChanged("group", groups.size)
        val groupTags = group.clans.map { it.tag }.toSet()
        val war = wars.mapNotNull(::readWar).firstOrNull { it.a.tag in groupTags && it.b.tag in groupTags }

        val viewed = war?.let { buildViewed(group, it) }
        if (viewed is Outcome.Failure) return viewed
        val viewedRound = (viewed as? Outcome.Success)?.value

        return Outcome.Success(
            group.copy(
                clans = war?.let { currentTownHalls(group.clans, it) } ?: group.clans,
                groupState = groupState(group.summaries, war),
                viewed = viewedRound?.first,
                viewedSkipReason = viewedRound?.second ?: if (war == null) "没有读到当前查看的轮次" else null,
            ),
            rawEntries = groups.size + wars.size,
        )
    }

    /** 读取分组对象，组装不含当前轮明细的快照。 */
    private fun readGroup(address: Long): LeagueSnapshot? {
        val data = memory.read(address, Group.SIZE) ?: return null
        val header = memory.read(Pointers.untag(data.getLong(Group.HEADER)), GroupHeader.SIZE) ?: return null
        val roundCount = header.getInt(GroupHeader.ROUND_COUNT)
        val teamSize = header.getInt(GroupHeader.TEAM_SIZE)
        val currentRound = header.getInt(GroupHeader.CURRENT_ROUND)
        val seasonStart = header.getInt(GroupHeader.SEASON_START).toLong() and 0xFFFF_FFFFL
        if (roundCount !in 1..7 || teamSize !in 1..50 || currentRound !in 0..roundCount) return null
        if (seasonStart !in 1_600_000_000L..2_200_000_000L) return null

        val clanObjects = reader.vectorAt(address + Group.CLANS, 8) ?: return null
        if (header.getInt(GroupHeader.CLAN_COUNT) != clanObjects.size) return null
        val ownObject = Pointers.untag(data.getLong(Group.OWN_CLAN))
        val clans = clanObjects.map { readGroupClan(it) ?: return null }
        val ownTag = clans[clanObjects.indexOf(ownObject).takeIf { it >= 0 } ?: return null].tag

        val summaries = (reader.vectorAt(address + Group.SUMMARIES, 28) ?: return null)
            .map { readSummary(it) ?: return null }

        return LeagueSnapshot(
            season = SEASON_FORMAT.format(Instant.ofEpochSecond(seasonStart)),
            groupState = GroupState.IN_WAR,
            roundCount = roundCount,
            currentRound = currentRound,
            teamSize = teamSize,
            ownClanTag = ownTag,
            clans = clans,
            summaries = summaries.sortedBy { it.roundNumber },
        )
    }

    /** 读取分组中的一个部落及其赛季名单。 */
    private fun readGroupClan(address: Long): GroupClan? {
        val data = memory.read(address, GroupClanLayout.SIZE) ?: return null
        val tag = reader.tagAt(data.getLong(GroupClanLayout.ID)) ?: return null
        val name = reader.stringAt(address + GroupClanLayout.NAME) ?: return null
        val roster = (reader.listVia(data.getLong(GroupClanLayout.ROSTER), MAX_ROSTER) ?: return null)
            .map { readParticipant(it) ?: return null }
            .distinctBy { it.tag }
            .map { RosterEntry(it.tag, it.name, it.townHallLevel) }
        val level = data.getInt(GroupClanLayout.LEVEL)
        if (level !in CLAN_LEVEL_RANGE) return null
        return GroupClan(
            tag = tag,
            name = name,
            badgeCode = data.getInt(GroupClanLayout.BADGE).toLong() and 0xFFFF_FFFFL,
            level = level,
            roster = roster,
        )
    }

    /** 读取一场比分汇总。 */
    private fun readSummary(address: Long): RoundSummary? {
        val data = memory.read(address, SummaryLayout.SIZE) ?: return null
        val a = reader.tagAt(data.getLong(SummaryLayout.CLAN_A)) ?: return null
        val b = reader.tagAt(data.getLong(SummaryLayout.CLAN_B)) ?: return null
        val index = data.getInt(SummaryLayout.ROUND_INDEX)
        if (index !in 0..6) return null
        val scores = IntArray(6) { data.getInt(SummaryLayout.SCORES + it * 4) }
        if (scores.any { it < 0 }) return null
        return RoundSummary(
            roundNumber = index + 1,
            ended = data.getInt(SummaryLayout.STATE) == SummaryLayout.STATE_ENDED,
            a = SideScore(a, scores[0], scores[1], scores[2]),
            b = SideScore(b, scores[3], scores[4], scores[5]),
        )
    }

    /** 读取参战成员对象（赛季名单与参战名单通用）；大本营等级不在合理范围视为结构变化。 */
    private fun readParticipant(address: Long): Participant? {
        val data = memory.read(address, WarMember.SIZE) ?: return null
        val tag = reader.tagAt(data.getLong(WarMember.ID)) ?: return null
        val name = reader.stringAt(address + WarMember.NAME, allowEmpty = true) ?: return null
        val townHall = data.getInt(WarMember.TOWN_HALL_MINUS_ONE) + 1
        if (townHall !in TOWN_HALL_RANGE) return null
        return Participant(tag, name, townHall, data.getInt(WarMember.LINEUP_FLAG), data.getInt(WarMember.RANK))
    }

    /** 读取战争对象的状态、时间与双方参战名单。 */
    private fun readWar(address: Long): WarObject? {
        val data = memory.read(address, War.SIZE) ?: return null
        val a = readSide(Pointers.untag(data.getLong(War.SIDE_A))) ?: return null
        val b = readSide(Pointers.untag(data.getLong(War.SIDE_B))) ?: return null
        return WarObject(
            address = address,
            state = data.getInt(War.STATE),
            time = data.getInt(War.TIME).toLong() and 0xFFFF_FFFFL,
            a = a,
            b = b,
        )
    }

    /** 读取战争一方：部落标签、名称与参战名单。 */
    private fun readSide(address: Long): Side? {
        val data = memory.read(address, WarSideLayout.SIZE) ?: return null
        val info = Pointers.untag(data.getLong(WarSideLayout.INFO))
        val tag = reader.tagAt(memory.long(info + WarSideLayout.INFO_ID) ?: return null) ?: return null
        val name = reader.stringAt(info + WarSideLayout.INFO_NAME) ?: return null
        val participants = (reader.listVia(data.getLong(WarSideLayout.MEMBERS), MAX_ROSTER) ?: return null)
            .map { readParticipant(it) ?: return null }
        return Side(tag, name, participants)
    }

    /**
     * 组装当前查看那一轮：成功时返回（明细, 跳过原因），明细为空表示本轮不上报阵容。
     *
     * 准备日阵容在内存中尚无上场标记，不上报；阵容人数、进攻归属或进攻次数对不上时要求重新打开该轮。
     */
    private fun buildViewed(group: LeagueSnapshot, war: WarObject): Outcome<Pair<ViewedRound?, String?>> {
        val own = group.ownClanTag
        val (ownSide, opponentSide) = when (own) {
            war.a.tag -> war.a to war.b
            war.b.tag -> war.b to war.a
            else -> return Outcome.Success(null to "当前查看的不是本方对战", 0)
        }
        val summary = group.summaries.firstOrNull { setOf(it.a.tag, it.b.tag) == setOf(ownSide.tag, opponentSide.tag) }
            ?: return structureChanged("summary", 0)
        val state = when {
            summary.ended || war.state == War.STATE_ENDED -> RoundState.WAR_ENDED
            war.state == War.STATE_IN_WAR -> RoundState.IN_WAR
            war.state == War.STATE_PREPARATION ->
                return Outcome.Success(null to "第 ${summary.roundNumber} 轮为准备日，阵容未定，开战后再提取", 0)
            else -> return structureChanged("war_state_${war.state}", 0)
        }

        val ownLineup = lineup(ownSide)
        val opponentLineup = lineup(opponentSide)
        if (ownLineup.size != group.teamSize || opponentLineup.size != group.teamSize) {
            return incomplete(summary.roundNumber, "lineup", "${ownLineup.size}/${opponentLineup.size}/${group.teamSize}")
        }
        val ownTags = ownLineup.map { it.tag }.toSet()
        val opponentTags = opponentLineup.map { it.tag }.toSet()

        val attacks = (reader.vectorAt(war.address + War.ATTACKS, MAX_ATTACKS) ?: return structureChanged("attacks", 0))
            .map { readAttack(it) ?: return structureChanged("attack", 0) }
        val ownAttacks = attacks.count { it.attackerTag in ownTags && it.defenderTag in opponentTags }
        val opponentAttacks = attacks.count { it.attackerTag in opponentTags && it.defenderTag in ownTags }
        if (ownAttacks + opponentAttacks != attacks.size || attacks.map { it.attackerTag }.toSet().size != attacks.size) {
            return incomplete(summary.roundNumber, "attack_owner", attacks.size.toString())
        }

        val (ownScore, opponentScore) = if (summary.a.tag == own) summary.a to summary.b else summary.b to summary.a
        if (ownScore.attacks != ownAttacks || opponentScore.attacks != opponentAttacks) {
            return incomplete(summary.roundNumber, "attack_count", "$ownAttacks/${ownScore.attacks}")
        }

        val viewed = ViewedRound(
            roundNumber = summary.roundNumber,
            state = state,
            endAtEpochSeconds = war.time,
            clan = side(ownSide, ownScore, ownLineup, group.teamSize),
            opponent = side(opponentSide, opponentScore, opponentLineup, group.teamSize),
            attacks = attacks,
        )
        return Outcome.Success(viewed to null, 0)
    }

    /** 本轮双方的赛季名单改用参战名单中的当前大本营等级，其他部落保留分组名单中的记录。 */
    private fun currentTownHalls(clans: List<GroupClan>, war: WarObject): List<GroupClan> {
        val current = (war.a.participants + war.b.participants).associate { it.tag to it.townHallLevel }
        return clans.map { clan ->
            clan.copy(roster = clan.roster.map { entry ->
                current[entry.tag]?.let { entry.copy(townHallLevel = it) } ?: entry
            })
        }
    }

    /** 本轮上场成员按实力排序得到地图位置，替补不占位。 */
    private fun lineup(side: Side): List<LineupEntry> =
        side.participants
            .filter { it.flag == WarMember.FLAG_IN_LINEUP }
            .distinctBy { it.tag }
            .sortedBy { it.rank }
            .mapIndexed { index, member -> LineupEntry(member.tag, member.name, member.townHallLevel, index + 1) }

    /** 组装一方的比分与阵容，摧毁率为摧毁合计除以每轮人数并保留两位小数。 */
    private fun side(side: Side, score: SideScore, lineup: List<LineupEntry>, teamSize: Int) = WarSide(
        tag = side.tag,
        name = side.name,
        stars = score.stars,
        destructionPercentage = (score.destructionSum * 100.0 / teamSize).roundToLong() / 100.0,
        attacks = score.attacks,
        lineup = lineup,
    )

    /** 读取一刀记录。 */
    private fun readAttack(address: Long): WarAttack? {
        val data = memory.read(address, Attack.SIZE) ?: return null
        val attacker = reader.tagAt(data.getLong(Attack.ATTACKER)) ?: return null
        val defender = reader.tagAt(data.getLong(Attack.DEFENDER)) ?: return null
        val stars = data.getInt(Attack.STARS)
        val destruction = data.getInt(Attack.DESTRUCTION)
        val duration = data.getInt(Attack.DURATION)
        if (stars !in 0..3 || destruction !in 0..100 || duration !in 0..300) return null
        return WarAttack(attacker, defender, stars, destruction, duration)
    }

    /** 分组状态：全部场次结束为已结束；尚无任何结束场次且当前轮在准备日为准备中；其余为进行中。 */
    private fun groupState(summaries: List<RoundSummary>, war: WarObject?): GroupState = when {
        summaries.isNotEmpty() && summaries.all { it.ended } -> GroupState.ENDED
        summaries.none { it.ended || it.a.attacks > 0 || it.b.attacks > 0 } &&
            (war == null || war.state == War.STATE_PREPARATION) -> GroupState.PREPARATION
        else -> GroupState.IN_WAR
    }

    /** 结构与核对结果不符。 */
    private fun structureChanged(stage: String, raw: Int) =
        Outcome.Failure(ExtractError.STRUCTURE_CHANGED, mapOf("stage" to stage), raw)

    /** 当前轮数据不完整，需在游戏中重新点开该轮。 */
    private fun incomplete(round: Int, stage: String, value: String) =
        Outcome.Failure(ExtractError.LEAGUE_INCOMPLETE, mapOf("round" to round.toString(), "stage" to stage, "value" to value))

    companion object {
        private const val MAX_ROSTER = 60
        private val TOWN_HALL_RANGE = 1..20
        private val CLAN_LEVEL_RANGE = 1..50
        private const val MAX_ATTACKS = 100
        private val SEASON_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneOffset.UTC)
    }
}
