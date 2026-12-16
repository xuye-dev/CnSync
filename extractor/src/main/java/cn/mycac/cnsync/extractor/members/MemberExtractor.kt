package cn.mycac.cnsync.extractor.members

import cn.mycac.cnsync.extractor.GameLayout.ClanHeader
import cn.mycac.cnsync.extractor.GameLayout.MemberEntry
import cn.mycac.cnsync.extractor.Outcome
import cn.mycac.cnsync.extractor.memory.GameMemory
import cn.mycac.cnsync.extractor.memory.GameReader
import cn.mycac.cnsync.extractor.memory.Pointers
import cn.mycac.cnsync.model.ClanLeague
import cn.mycac.cnsync.model.ClanMember
import cn.mycac.cnsync.model.ClanRole
import cn.mycac.cnsync.model.ExtractError
import cn.mycac.cnsync.model.MemberSnapshot

/**
 * 从“我的部落”成员页对应的内存中提取部落与成员。
 *
 * 只取部落资料当前成员列表数组里的条目，已退出成员残留在堆中的旧条目不会被计入；
 * 人数是否与游戏显示一致由调用方判断。
 */
internal class MemberExtractor(
    private val memory: GameMemory,
    private val reader: GameReader,
) {

    /** 一个已验证的成员条目。 */
    private data class Entry(val address: Long, val member: ClanMember)

    /** 一段连续的指针数组：数组起始地址与各元素指向的对象地址。 */
    private data class PointerArray(val start: Long, val objects: List<Long>)

    /** 执行提取，可能同时找到多个部落（例如查看过其他部落），全部返回。 */
    fun extract(): Outcome<List<MemberSnapshot>> {
        val entries = scanEntries()
        if (entries.isEmpty()) return Outcome.Failure(ExtractError.NO_MEMBER_DATA)
        val byObject = entries.associateBy { it.address - MemberEntry.OBJECT_OFFSET }

        val arrays = contiguousRuns(memory.findReferences(byObject.keys)).associateBy { it.start }
        val listHeads = memory.findReferences(arrays.keys)
            .mapNotNull { (slot, start) ->
                val objects = arrays.getValue(start).objects
                val head = memory.read(slot, 16) ?: return@mapNotNull null
                val size = head.getInt(8)
                if (size == objects.size && head.getInt(12) >= size) slot to objects else null
            }
            .toMap()

        val snapshots = memory.findReferences(listHeads.keys)
            .mapNotNull { (slot, listHead) ->
                val header = memory.long(slot - 8)?.takeIf(Pointers::isTagged) ?: return@mapNotNull null
                val elements = listHeads.getValue(listHead)
                readHeader(Pointers.untag(header), elements.map { byObject.getValue(it).member })
            }
            .distinctBy { it.clanTag }

        if (snapshots.isEmpty()) {
            return Outcome.Failure(
                ExtractError.STRUCTURE_CHANGED,
                mapOf("stage" to "member_list", "entries" to entries.size.toString()),
                entries.size,
            )
        }
        return Outcome.Success(snapshots, entries.size)
    }

    /** 本地库全堆扫描出候选条目后，逐个读取并换算为成员；读取失败的条目跳过。 */
    private fun scanEntries(): List<Entry> = memory.scanMemberEntries().mapNotNull { address ->
        val data = memory.read(address, MemberEntry.SIZE) ?: return@mapNotNull null
        val role = ClanRole.fromMemory(data.getInt(MemberEntry.ROLE)) ?: return@mapNotNull null
        val townHall = data.getInt(MemberEntry.TOWN_HALL_MINUS_ONE) + 1
        val id = reader.idAt(data.getLong(MemberEntry.ID)) ?: return@mapNotNull null
        val name = reader.stringVia(data.getLong(MemberEntry.NAME), allowEmpty = true) ?: return@mapNotNull null
        Entry(address, ClanMember(id.toTag(), name, role, townHall))
    }

    /** 把（指针所在地址, 目标）按地址连续分组，得到若干指针数组。 */
    private fun contiguousRuns(hits: List<Pair<Long, Long>>): List<PointerArray> {
        val runs = ArrayList<MutableList<Pair<Long, Long>>>()
        for (hit in hits.sortedBy { it.first }) {
            val last = runs.lastOrNull()
            if (last != null && hit.first - last.last().first == 8L) last += hit else runs += mutableListOf(hit)
        }
        return runs.map { run -> PointerArray(run.first().first, run.map { it.second }) }
    }

    /** 读取部落头部并组装快照，格式不符时返回空。 */
    private fun readHeader(header: Long, members: List<ClanMember>): MemberSnapshot? {
        val data = memory.read(header, ClanHeader.SIZE) ?: return null
        val tag = reader.tagAt(data.getLong(ClanHeader.ID)) ?: return null
        val name = reader.stringVia(data.getLong(ClanHeader.NAME)) ?: return null
        val count = data.getInt(ClanHeader.MEMBER_COUNT)
        if (count !in 1..50) return null
        val level = data.getInt(ClanHeader.LEVEL)
        if (level !in 1..50) return null
        val badge = data.getInt(ClanHeader.BADGE).toLong() and 0xFFFF_FFFFL
        return MemberSnapshot(
            clanTag = tag,
            clanName = name,
            clanLevel = level,
            badgeCode = badge,
            displayedCount = count,
            members = members,
            league = memory.read(header + ClanHeader.WAR_LEAGUE, Int.SIZE_BYTES)
                ?.getInt(0)?.let(ClanLeague::fromMemory),
        )
    }
}
