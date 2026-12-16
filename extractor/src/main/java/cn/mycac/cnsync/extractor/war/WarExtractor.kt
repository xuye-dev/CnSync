package cn.mycac.cnsync.extractor.war

import cn.mycac.cnsync.extractor.GameLayout.Attack
import cn.mycac.cnsync.extractor.GameLayout.Group
import cn.mycac.cnsync.extractor.GameLayout.GroupClan
import cn.mycac.cnsync.extractor.GameLayout.War
import cn.mycac.cnsync.extractor.GameLayout.WarMember
import cn.mycac.cnsync.extractor.GameLayout.WarSide
import cn.mycac.cnsync.extractor.Outcome
import cn.mycac.cnsync.extractor.memory.GameMemory
import cn.mycac.cnsync.extractor.memory.GameReader
import cn.mycac.cnsync.extractor.memory.Pointers
import cn.mycac.cnsync.model.ClanWarAttack
import cn.mycac.cnsync.model.ClanWarSnapshot
import cn.mycac.cnsync.model.ExtractError
import cn.mycac.cnsync.model.LineupEntry
import cn.mycac.cnsync.model.RoundState
import cn.mycac.cnsync.model.WarClan

/**
 * 提取已加载的各场部落战，保留双方部落、徽章、部落等级、完整参战名单与每刀。
 *
 * 与联赛共用一遍全堆扫描；双方都属于同一联赛分组的战争对象是联赛轮次，不在此提取。
 * 名单人数、地图位置、进攻归属与每人刀数任一对不上都不提供该场。
 */
internal class WarExtractor(
    private val memory: GameMemory,
    private val reader: GameReader,
) {

    /** 一个可读的战争对象。 */
    private data class WarObject(val address: Long, val state: Int, val time: Long, val a: WarClan, val b: WarClan)

    /** 按双方标签和结束时间区分场次，同场多个副本优先保留进度最完整的一份。 */
    fun extract(): Outcome<List<ClanWarSnapshot>> {
        val (groups, wars) = memory.scanLeague()
        val objects = wars.mapNotNull(::readWar)
        if (objects.isEmpty()) {
            return if (wars.isEmpty()) Outcome.Failure(ExtractError.NO_WAR_DATA) else structureChanged("war", wars.size)
        }
        val leagueGroups = groups.mapNotNull(::groupTags)
        val regular = objects.filterNot { war -> leagueGroups.any { war.a.tag in it && war.b.tag in it } }
        if (regular.isEmpty()) return Outcome.Failure(ExtractError.WAR_IS_LEAGUE, rawEntries = objects.size)
        val results = regular.map { snapshot(it, wars.size) }
        val snapshots = results.mapNotNull { (it as? Outcome.Success)?.value }
            .groupBy { setOf(it.clan.tag, it.opponent.tag) to it.endAtEpochSeconds }
            .values.map { copies -> copies.maxWith(compareBy({ it.state }, { it.attacks.size })) }
            .sortedBy { it.endAtEpochSeconds }
        if (snapshots.isEmpty()) return results.filterIsInstance<Outcome.Failure>().first()
        return Outcome.Success(snapshots, rawEntries = wars.size)
    }

    /** 独立校验每一场，避免把一场的进攻记录配到另一场的名单上。 */
    private fun snapshot(war: WarObject, raw: Int): Outcome<ClanWarSnapshot> {
        val state = when (war.state) {
            War.STATE_PREPARATION -> RoundState.PREPARATION
            War.STATE_IN_WAR -> RoundState.IN_WAR
            War.STATE_ENDED -> RoundState.WAR_ENDED
            else -> return structureChanged("war_state_${war.state}", raw)
        }
        val teamSize = war.a.lineup.size
        if (teamSize == 0 || war.b.lineup.size != teamSize) {
            return incomplete("lineup", "${war.a.lineup.size}/${war.b.lineup.size}")
        }
        val owners = (war.a.lineup.map { it.tag to war.a.tag } + war.b.lineup.map { it.tag to war.b.tag }).toMap()
        if (owners.size != teamSize * 2) return incomplete("duplicate_member", owners.size.toString())

        val attacks = (reader.vectorAt(war.address + War.ATTACKS, MAX_ATTACKS) ?: return structureChanged("attacks", raw))
            .mapIndexed { index, address -> readAttack(address, index + 1) ?: return structureChanged("attack", raw) }
        if (state == RoundState.PREPARATION && attacks.isNotEmpty()) return incomplete("attacks_in_preparation", attacks.size.toString())
        val crossSide = attacks.all { owners[it.attackerTag] != null && owners[it.defenderTag] != null && owners[it.attackerTag] != owners[it.defenderTag] }
        val perAttacker = attacks.groupingBy { it.attackerTag }.eachCount().values.maxOrNull() ?: 0
        if (!crossSide || perAttacker > ATTACKS_PER_MEMBER) return incomplete("attack_owner", attacks.size.toString())

        val (start, end) = if (state == RoundState.PREPARATION) war.time to war.time + War.BATTLE_SECONDS else war.time - War.BATTLE_SECONDS to war.time
        return Outcome.Success(
            ClanWarSnapshot(
                state = state,
                teamSize = teamSize,
                startAtEpochSeconds = start,
                endAtEpochSeconds = end,
                clan = war.a,
                opponent = war.b,
                attacks = attacks,
            ),
            rawEntries = raw,
        )
    }

    /** 读取联赛分组中全部部落的标签，用于排除联赛轮次。 */
    private fun groupTags(address: Long): Set<String>? {
        val clans = reader.vectorAt(address + Group.CLANS, MAX_GROUP_CLANS) ?: return null
        return clans.map { clan -> reader.tagAt(memory.long(clan + GroupClan.ID) ?: return null) ?: return null }.toSet()
    }

    /** 读取战争对象的状态、时间与双方。 */
    private fun readWar(address: Long): WarObject? {
        val data = memory.read(address, War.SIZE) ?: return null
        val a = readSide(Pointers.untag(data.getLong(War.SIDE_A))) ?: return null
        val b = readSide(Pointers.untag(data.getLong(War.SIDE_B))) ?: return null
        val time = data.getInt(War.TIME).toLong() and 0xFFFF_FFFFL
        return WarObject(address, data.getInt(War.STATE), time, a, b)
    }

    /** 读取一方的部落资料与参战名单；地图位置必须恰为 1 至人数，大本营与部落等级超出合理范围视为结构变化。 */
    private fun readSide(address: Long): WarClan? {
        val data = memory.read(address, WarSide.SIZE) ?: return null
        val info = Pointers.untag(data.getLong(WarSide.INFO))
        val infoData = memory.read(info, WarSide.INFO_SIZE) ?: return null
        val tag = reader.tagAt(infoData.getLong(WarSide.INFO_ID)) ?: return null
        val name = reader.stringAt(info + WarSide.INFO_NAME) ?: return null
        val level = infoData.getInt(WarSide.INFO_LEVEL)
        if (level !in CLAN_LEVEL_RANGE) return null
        val lineup = (reader.listVia(data.getLong(WarSide.MEMBERS), MAX_MEMBERS) ?: return null)
            .map { readMember(it) ?: return null }
            .sortedBy { it.mapPosition }
        if (lineup.map { it.mapPosition } != (1..lineup.size).toList()) return null
        return WarClan(
            tag = tag,
            name = name,
            badgeCode = infoData.getInt(WarSide.INFO_BADGE).toLong() and 0xFFFF_FFFFL,
            level = level,
            lineup = lineup,
        )
    }

    /** 读取一名参战成员，地图位置为名单内排序加 1。 */
    private fun readMember(address: Long): LineupEntry? {
        val data = memory.read(address, WarMember.SIZE) ?: return null
        val tag = reader.tagAt(data.getLong(WarMember.ID)) ?: return null
        val name = reader.stringAt(address + WarMember.NAME, allowEmpty = true) ?: return null
        val townHall = data.getInt(WarMember.TOWN_HALL_MINUS_ONE) + 1
        if (townHall !in TOWN_HALL_RANGE) return null
        return LineupEntry(tag, name, townHall, data.getInt(WarMember.RANK) + 1)
    }

    /** 读取一刀记录，顺序为进攻向量中的位置。 */
    private fun readAttack(address: Long, order: Int): ClanWarAttack? {
        val data = memory.read(address, Attack.SIZE) ?: return null
        val attacker = reader.tagAt(data.getLong(Attack.ATTACKER)) ?: return null
        val defender = reader.tagAt(data.getLong(Attack.DEFENDER)) ?: return null
        val stars = data.getInt(Attack.STARS)
        val destruction = data.getInt(Attack.DESTRUCTION)
        val duration = data.getInt(Attack.DURATION)
        if (stars !in 0..3 || destruction !in 0..100 || duration !in 0..300) return null
        return ClanWarAttack(order, attacker, defender, stars, destruction, duration)
    }

    /** 结构与核对结果不符。 */
    private fun structureChanged(stage: String, raw: Int) =
        Outcome.Failure(ExtractError.STRUCTURE_CHANGED, mapOf("stage" to stage), raw)

    /** 名单或进攻还没加载完整，需在游戏中重新打开部落战。 */
    private fun incomplete(stage: String, value: String) =
        Outcome.Failure(ExtractError.WAR_INCOMPLETE, mapOf("stage" to stage, "value" to value))

    companion object {
        private const val MAX_MEMBERS = 50
        private const val MAX_GROUP_CLANS = 8
        private const val ATTACKS_PER_MEMBER = 2
        private const val MAX_ATTACKS = 2 * ATTACKS_PER_MEMBER * MAX_MEMBERS
        private val TOWN_HALL_RANGE = 1..20
        private val CLAN_LEVEL_RANGE = 1..50
    }
}
