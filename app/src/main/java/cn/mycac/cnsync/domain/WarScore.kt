package cn.mycac.cnsync.domain

import cn.mycac.cnsync.model.ClanWarSnapshot
import kotlin.math.roundToLong

/** 部落战一方的星数、摧毁率与已用进攻次数。 */
data class WarSideScore(val stars: Int, val destructionPercentage: Double, val attacks: Int)

/**
 * 按游戏规则计算部落战比分：每个基地只取最好一刀的星数与摧毁率，摧毁率为合计除以参战人数。
 *
 * 只用于本机显示，服务器入库时按同一规则重新计算。
 */
object WarScore {

    /** 返回（本方, 对手）的比分。 */
    fun of(war: ClanWarSnapshot): Pair<WarSideScore, WarSideScore> {
        val ownTags = war.clan.lineup.map { it.tag }.toSet()
        val best = war.attacks.groupBy { it.defenderTag }.mapValues { (_, attacks) ->
            attacks.maxOf { it.stars } to attacks.maxOf { it.destructionPercentage }
        }

        /** 进攻方得分来自对方基地。 */
        fun side(attackerIsOwn: Boolean): WarSideScore {
            val defended = best.filterKeys { (it in ownTags) != attackerIsOwn }.values
            val destruction = defended.sumOf { it.second } * 100.0 / war.teamSize
            return WarSideScore(
                stars = defended.sumOf { it.first },
                destructionPercentage = destruction.roundToLong() / 100.0,
                attacks = war.attacks.count { (it.attackerTag in ownTags) == attackerIsOwn },
            )
        }
        return side(true) to side(false)
    }
}
