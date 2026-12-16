package cn.mycac.cnsync.domain

import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractRecord
import cn.mycac.cnsync.model.LeagueSnapshot
import cn.mycac.cnsync.model.RecordStatus

/**
 * 本赛季联赛轮次的取得情况。
 *
 * 已取得为本机成功上报过的轮次；应取得为本部落已结束的轮次加上本次查看的轮次。
 */
data class LeagueProgress(val obtained: Set<Int>, val missing: Set<Int>) {

    companion object {
        /** 计算一条联赛记录对应赛季的轮次情况；非联赛记录返回空。 */
        fun of(record: ExtractRecord, records: List<ExtractRecord>): LeagueProgress? {
            val league = record.league ?: return null
            val obtained = records.asSequence()
                .filter { it.kind == ExtractKind.LEAGUE && it.status == RecordStatus.UPLOADED && it.createdAtMillis <= record.createdAtMillis }
                .mapNotNull { it.league?.takeIf { other -> other.season == league.season && other.ownClanTag == league.ownClanTag }?.viewed?.roundNumber }
                .toSet()
                .let { if (record.status == RecordStatus.UPLOADED) it + listOfNotNull(league.viewed?.roundNumber) else it }
            return LeagueProgress(obtained, expected(league) - obtained)
        }

        /** 本部落应取得的轮次。 */
        private fun expected(league: LeagueSnapshot): Set<Int> {
            val ended = league.summaries
                .filter { it.ended && (it.a.tag == league.ownClanTag || it.b.tag == league.ownClanTag) }
                .map { it.roundNumber }
            return (ended + listOfNotNull(league.viewed?.roundNumber)).toSet()
        }
    }
}
