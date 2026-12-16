package cn.mycac.cnsync.domain

import cn.mycac.cnsync.data.network.ApiResult
import cn.mycac.cnsync.model.ExtractError
import cn.mycac.cnsync.model.FailureInfo
import cn.mycac.cnsync.model.FailureStage

/**
 * 失败原因与提示文案。
 *
 * 提取阶段的失败都不上传；上传阶段以服务器返回的错误代码与字段类型判断，按上报契约给出处理建议。
 */
object FailureCatalog {

    /** 本机判定的成员人数不符。 */
    const val CODE_COUNT_MISMATCH = "count_mismatch"

    /** 本机判定的首领人数异常。 */
    const val CODE_LEADER = "leader_count_invalid"

    /** 尚未保存上报凭证。 */
    const val CODE_NO_CREDENTIAL = "credential_missing"

    /** 提取阶段失败。 */
    fun extract(error: ExtractError, detail: Map<String, String> = emptyMap()): FailureInfo {
        val (title, message) = when (error) {
            ExtractError.GAME_NOT_RUNNING -> "游戏未运行" to "请先打开国服游戏，停在“我的部落”成员页、部落战或联赛页面，再点提取。"
            ExtractError.NO_MEMBER_DATA -> "没有读到成员数据" to "刚登录时游戏还没加载成员。请先打开“我的部落”成员页，再点提取。"
            ExtractError.COUNT_MISMATCH -> countMismatch(detail)
            ExtractError.NO_LEAGUE_DATA -> "没有读到联赛数据" to "请先打开联赛页面；需要往轮数据时，在游戏中点开该轮后再提取。"
            ExtractError.LEAGUE_INCOMPLETE -> "联赛数据不完整" to
                "第 ${detail["round"] ?: "当前"} 轮的阵容或进攻还没加载完整。请在游戏中点开该轮后再提取。"
            ExtractError.NO_WAR_DATA -> "没有读到部落战数据" to "请先在游戏中打开部落战页面，再点提取。"
            ExtractError.WAR_IS_LEAGUE -> "当前是联赛" to "读到的是联赛对战，不是部落战。请改用“提取联赛”。"
            ExtractError.WAR_INCOMPLETE -> "部落战数据不完整" to "部落战名单或进攻还没加载完整。请在游戏中重新打开部落战页面再提取。"
            ExtractError.STRUCTURE_CHANGED -> "读取结果异常" to "游戏可能已更新，内存结构发生变化。本次没有上传，请联系管理员核对后更新 APP。"
            ExtractError.ROOT_UNAVAILABLE -> "root 授权已失效" to "请在云手机后台重新为本 APP 授予 root，再回到游戏提取。"
        }
        return FailureInfo(FailureStage.EXTRACT, error.name.lowercase(), title, message, detail)
    }

    /** 人数不符的提示。 */
    fun countMismatch(read: Int, displayed: Int): FailureInfo = FailureInfo(
        FailureStage.EXTRACT,
        CODE_COUNT_MISMATCH,
        "人数不符",
        "读到 $read 人，游戏显示 $displayed 人。请重新打开成员页再提取。",
        mapOf("read" to read.toString(), "displayed" to displayed.toString()),
    )

    /** 首领不是恰好一人。 */
    fun leaderInvalid(count: Int): FailureInfo = FailureInfo(
        FailureStage.EXTRACT,
        CODE_LEADER,
        "首领人数异常",
        "名单中读到 $count 名首领。请重新打开成员页再提取。",
        mapOf("leaders" to count.toString()),
    )

    /** 避免自动上传其他账号残留且不在设备范围内的部落战。 */
    fun warOutsideScope() = FailureInfo(
        FailureStage.EXTRACT,
        "clan_not_allowed",
        "部落不在可上报范围",
        "本机保存的设备范围不含对战双方，请在设置中测试连接以刷新可上报部落。",
    )

    /** 尚未填写凭证。 */
    fun noCredential(): FailureInfo = FailureInfo(
        FailureStage.UPLOAD,
        CODE_NO_CREDENTIAL,
        "尚未填写上报凭证",
        "提取结果已保存在本机。请回到助手填写凭证后重新上传。",
    )

    /** 保留旧站点的待重传记录，切回后仍可继续上传。 */
    fun serverChanged(serverUrl: String?) = FailureInfo(
        FailureStage.UPLOAD,
        "server_changed",
        if (serverUrl.isNullOrBlank()) "记录缺少服务器地址" else "上报服务器已更换",
        if (serverUrl.isNullOrBlank()) "无法确认原服务器，请重新提取。" else "请切回原服务器后重试。要上传到当前服务器，请重新提取。",
    )

    /** 上传阶段失败。 */
    fun upload(failure: ApiResult.Failure, clanTag: String?): FailureInfo {
        val detailType = failure.details.firstOrNull()?.type
        val (title, message) = when (failure.code) {
            "network_error" -> "无法连接服务器" to "${failure.message}。提取结果已保存在本机记录中，网络恢复后可重新上传。"
            "clan_not_allowed" -> "部落不在可上报范围" to
                "读到的部落 ${clanTag ?: ""} 不在本设备凭证的范围内。如需上报，请联系部落首领调整凭证。"
            "report_token_invalid", "report_token_missing" -> "凭证已作废" to "本设备凭证无效或已被部落首领作废。请索取新凭证，在设置中更换。"
            "membership_expired" -> "部落会员已到期" to "请联系首领续费后重新上报。其他有效部落仍可上报。"
            "membership_pending" -> "部落会员待开通" to "请联系首领开通部落会员后重新上报。"
            "rate_limited" -> "上报太频繁" to "请求过于频繁，请 1 分钟后再试。"
            "too_many_pending_reports" -> "待审核上报过多" to "待审核上报已达上限，请等待管理员审核后再上报。"
            "validation_error" -> "上报内容不符合要求" to validationHint(detailType)
            "database_unavailable", "internal_error" -> "服务器暂时不可用" to "提取结果已保存在本机，稍后可重新上传。"
            else -> "服务器拒绝" to failure.message
        }
        val detail = buildMap {
            put("error", failure.message)
            failure.status?.let { put("status", it.toString()) }
            failure.details.take(3).forEachIndexed { index, item -> put("field${index + 1}", "${item.field} ${item.type}".trim()) }
        }
        return FailureInfo(FailureStage.UPLOAD, failure.code, title, message, detail)
    }

    /** 校验失败的处理建议，与上报契约中的建议一致。 */
    private fun validationHint(type: String?): String = when (type) {
        "json_invalid" -> "上传内容损坏，请重新提取。"
        "missing", "extra_forbidden" -> "APP 版本与服务器不匹配，请联系管理员更新 APP。"
        "extracted_at_out_of_range", "round_time_invalid" -> "请校准设备时间后重新提取。"
        "member_count_mismatch", "leader_count_invalid" -> "请重新打开成员页再提取。"
        "duplicate_member" -> "请重新打开页面再提取。"
        "duplicate_group_clan", "clan_not_in_group", "round_out_of_range", "duplicate_round", "invalid_opponent" -> "请重新打开联赛页再提取。"
        "lineup_size_mismatch", "duplicate_map_position", "attack_member_unknown", "attack_count_mismatch", "round_inconsistent" ->
            "请在游戏中点开该轮后再提取。"
        "clan_tag_mismatch", "map_position_invalid", "attack_order_invalid", "too_many_attacks", "attacks_in_preparation",
        "war_time_invalid", "war_inconsistent" -> "请在游戏中重新打开部落战页面再提取。"
        else -> "提取结果异常，请重新提取。"
    }

    /** 根据排查数值生成人数不符提示。 */
    private fun countMismatch(detail: Map<String, String>): Pair<String, String> =
        "人数不符" to "读到 ${detail["read"] ?: "?"} 人，游戏显示 ${detail["displayed"] ?: "?"} 人。请重新打开成员页再提取。"
}
