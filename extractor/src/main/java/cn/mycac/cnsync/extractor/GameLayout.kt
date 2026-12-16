package cn.mycac.cnsync.extractor

/** 国服游戏包名，应用启动与提取服务共用。 */
const val GAME_PACKAGE = "com.tencent.tmgp.supercell.clashofclans"

/**
 * 国服游戏内存结构偏移，2026-12-08 按国服 19.100.1 核对；部落战部分 2026-12-09 在准备日核对。
 *
 * 游戏大版本更新后若提取失败或人数不符，需重新核对版本兼容性。
 */
internal object GameLayout {

    /**
     * 成员条目：位于成员对象起点 +0x28。
     *
     * +0x00、+0x08 为两个相同的玩家编号指针，+0x10 为名字字符串指针，
     * +0x18 起为 int32：职位、经验等级……，第 13 个整数（+0x48）为大本营等级减 1。
     */
    object MemberEntry {
        const val OBJECT_OFFSET = 0x28L
        const val ID = 0x00
        const val ID_COPY = 0x08
        const val NAME = 0x10
        const val ROLE = 0x18
        const val EXP_LEVEL = 0x1c
        const val TOWN_HALL_MINUS_ONE = 0x48
        const val SIZE = 0x50
    }

    /**
     * 部落资料对象：+0x00 指向部落头部，+0x08 指向当前成员列表 {数组, 长度, 容量}。
     *
     * 部落头部：+0x00 编号指针，+0x08 名称字符串指针，+0x10 徽章编码，+0x18 成员人数（游戏显示的 37/50），+0x48 部落等级。
     */
    object ClanHeader {
        const val ID = 0x00
        const val NAME = 0x08
        const val BADGE = 0x10
        const val MEMBER_COUNT = 0x18
        const val LEVEL = 0x48
        // 段位在基础资料之后单独读取，缺失时仍保留完整成员名单。
        const val WAR_LEAGUE = 0x70
        const val SIZE = 0x50
    }

    /**
     * 联赛分组对象：+0x00 分组头部，+0x08 起部落向量 {起始, 结束, 容量}，+0x20 本方部落，+0x28 起每场汇总向量。
     *
     * 汇总共 n×(n−1)/2 场（8 个部落为 7 轮 × 4 场）。
     */
    object Group {
        const val HEADER = 0x00
        const val CLANS = 0x08
        const val OWN_CLAN = 0x20
        const val SUMMARIES = 0x28
        const val SIZE = 0x40
    }

    /** 分组头部：+0x18 当前轮（从 1 起），+0x1c 总轮数，+0x2c 每轮人数，+0x40 赛季开始时间（Unix 秒）。 */
    object GroupHeader {
        const val CURRENT_ROUND = 0x18
        const val ROUND_COUNT = 0x1c
        const val TEAM_SIZE = 0x2c
        const val CLAN_COUNT = 0x30
        const val SEASON_START = 0x40
        const val SIZE = 0x48
    }

    /** 分组中的部落：+0x08 编号指针，+0x10 内嵌名称字符串，+0x20 徽章编码，+0x24 部落等级，+0x28 赛季名单列表。 */
    object GroupClan {
        const val ID = 0x08
        const val NAME = 0x10
        const val BADGE = 0x20
        const val LEVEL = 0x24
        const val ROSTER = 0x28
        const val SIZE = 0x30
    }

    /**
     * 每场汇总：+0x00、+0x08 为 A、B 部落编号指针；+0x10 轮次（从 0 起），+0x14 状态（2 为已结束）；
     * +0x18 起依次为 A 星数、A 摧毁合计、A 进攻数、B 星数、B 摧毁合计、B 进攻数。
     */
    object RoundSummary {
        const val CLAN_A = 0x00
        const val CLAN_B = 0x08
        const val ROUND_INDEX = 0x10
        const val STATE = 0x14
        const val SCORES = 0x18
        const val STATE_ENDED = 2
        const val SIZE = 0x30
    }

    /**
     * 战争对象（联赛当前查看那一轮与部落战通用）：+0x08 状态（4 准备日、5 战斗日、6 已结束），
     * +0x0c 时间（准备日为开战时间，其余为结束时间，Unix 秒），+0x20、+0x28 为双方，+0x48 起为进攻向量。
     * 部落战中 A 方为本部落，战斗日固定 24 小时。
     */
    object War {
        const val STATE = 0x08
        const val TIME = 0x0c
        const val SIDE_A = 0x20
        const val SIDE_B = 0x28
        const val ATTACKS = 0x48
        const val STATE_PREPARATION = 4
        const val STATE_IN_WAR = 5
        const val STATE_ENDED = 6
        const val BATTLE_SECONDS = 24 * 3600L
        const val SIZE = 0x60
    }

    /**
     * 战争一方：+0x38 指向部落信息，+0x40 指向参战名单列表。
     *
     * 部落信息：+0x00 编号指针，+0x08 名称字符串，+0x18 徽章编码（与部落头部同一编码），+0x1c 部落等级。
     */
    object WarSide {
        const val INFO = 0x38
        const val MEMBERS = 0x40
        const val SIZE = 0x48
        const val INFO_ID = 0x00
        const val INFO_NAME = 0x08
        const val INFO_BADGE = 0x18
        const val INFO_LEVEL = 0x1c
        const val INFO_SIZE = 0x20
    }

    /**
     * 参战成员对象（分组赛季名单与战争参战名单结构相同、对象不同）：+0x38 玩家编号指针，
     * +0x48 内嵌名字字符串，+0x6c 大本营等级减 1，+0xc0 本轮标记（3 上场、1 替补、-1 仅在赛季名单），
     * +0xc4 名单内实力排序（部落战中即地图位置减 1）。分组赛季名单里的大本营是较早记录的值，战争参战名单里的是当前值。
     */
    object WarMember {
        const val ID = 0x38
        const val NAME = 0x48
        const val TOWN_HALL_MINUS_ONE = 0x6c
        const val LINEUP_FLAG = 0xc0
        const val RANK = 0xc4
        const val FLAG_IN_LINEUP = 3
        const val SIZE = 0xc8
    }

    /** 进攻记录：+0x20 进攻方编号指针，+0x30 防守方编号指针，+0x58 起 int32：星数、新增星数、摧毁率、用时。 */
    object Attack {
        const val ATTACKER = 0x20
        const val DEFENDER = 0x30
        const val STARS = 0x58
        const val DESTRUCTION = 0x60
        const val DURATION = 0x64
        const val SIZE = 0x68
    }
}
