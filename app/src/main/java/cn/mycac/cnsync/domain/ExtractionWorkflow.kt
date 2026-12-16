package cn.mycac.cnsync.domain

import cn.mycac.cnsync.data.credential.CredentialStore
import cn.mycac.cnsync.data.network.ApiResult
import cn.mycac.cnsync.data.network.ReportApi
import cn.mycac.cnsync.data.records.RecordStore
import cn.mycac.cnsync.data.settings.SettingsStore
import cn.mycac.cnsync.extractor.ExtractorClient
import cn.mycac.cnsync.model.ClanRole
import cn.mycac.cnsync.model.ExtractError
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractRecord
import cn.mycac.cnsync.model.ExtractionResult
import cn.mycac.cnsync.model.FailureInfo
import cn.mycac.cnsync.model.LeagueSnapshot
import cn.mycac.cnsync.model.MemberSnapshot
import cn.mycac.cnsync.model.RecordStatus
import kotlinx.coroutines.flow.first
import java.util.UUID

/** 进度中的一步：done 为已完成，否则为进行中。 */
data class ProgressStep(val text: String, val done: Boolean)

/**
 * 提取、校验、上传与记录的完整流程。
 *
 * 只提交通过校验的数据。网络或服务器暂时故障、部落战触发限流时保留正文待重传。
 * 部落战按场上传并分别保存结果，一场上传失败不影响其余场次。
 */
class ExtractionWorkflow(
    private val extractor: ExtractorClient,
    private val api: ReportApi,
    private val credentials: CredentialStore,
    private val settings: SettingsStore,
    private val records: RecordStore,
    private val builder: ReportBuilder,
    private val game: GameInfo,
    private val appVersion: String,
) {

    /** 执行一次提取并上传，按上报顺序返回各条记录。 */
    suspend fun run(kind: ExtractKind, onProgress: (List<ProgressStep>) -> Unit): List<ExtractRecord> {
        onProgress(listOf(ProgressStep("读取游戏内存", false)))
        return submit(extractor.extract(kind), onProgress)
    }

    /** 使用已读取的快照上传，避免离开结算页面后丢失历史场次。 */
    suspend fun submit(result: ExtractionResult, onProgress: (List<ProgressStep>) -> Unit = {}): List<ExtractRecord> {
        val kind = result.kind
        val base = ExtractRecord(
            id = UUID.randomUUID().toString(),
            kind = kind,
            createdAtMillis = System.currentTimeMillis(),
            status = RecordStatus.EXTRACT_FAILED,
            stats = result.stats,
            gameVersion = game.versionName(),
            appVersion = appVersion,
            serverUrl = credentials.serverUrl.first(),
        )
        result.error?.let { return listOf(save(base.copy(failure = FailureCatalog.extract(it, result.detail)))) }
        val record = when (kind) {
            ExtractKind.MEMBERS -> if (result.members.isEmpty()) {
                save(base.copy(failure = FailureCatalog.extract(ExtractError.NO_MEMBER_DATA)))
            } else {
                members(base, result, onProgress)
            }
            ExtractKind.WAR -> return wars(base, result, onProgress)
            ExtractKind.LEAGUE -> result.league?.let { league(base, it, onProgress) }
                ?: save(base.copy(failure = FailureCatalog.extract(ExtractError.NO_LEAGUE_DATA)))
        }
        return listOf(record)
    }

    /** 重新上传一条待重传记录，原样发送保存的正文。 */
    suspend fun retry(record: ExtractRecord): ExtractRecord {
        val payload = record.payloadJson ?: return record
        val uploaded = upload(record, payload)
        records.update(uploaded)
        return uploaded
    }

    /** 成员名单：选定部落、校验人数与首领后上传。 */
    private suspend fun members(base: ExtractRecord, result: ExtractionResult, onProgress: (List<ProgressStep>) -> Unit): ExtractRecord {
        val allowed = settings.current().device?.clans?.map { it.tag }.orEmpty()
        val chosen = result.members.firstOrNull { it.clanTag in allowed } ?: result.members.first()
        val snapshot = chosen.copy(members = chosen.members.distinctBy { it.tag })
        val record = base.copy(clanTag = snapshot.clanTag, clanName = snapshot.clanName, members = snapshot)
        val readStep = ProgressStep("读取游戏内存 · 找到 ${snapshot.members.size} 人", true)
        onProgress(listOf(readStep, ProgressStep("校验人数", false)))

        mismatch(snapshot)?.let { return save(record.copy(failure = it)) }
        onProgress(listOf(readStep, ProgressStep("校验人数 · 与游戏显示 ${snapshot.displayedCount} 人一致", true), ProgressStep("上传到服务器", false)))
        return save(upload(record, builder.members(snapshot, base.createdAtMillis)))
    }

    /** 人数与游戏显示不一致或首领不是恰好一人时返回失败原因。 */
    internal fun mismatch(snapshot: MemberSnapshot): FailureInfo? {
        if (snapshot.members.size != snapshot.displayedCount) {
            return FailureCatalog.countMismatch(snapshot.members.size, snapshot.displayedCount)
        }
        val leaders = snapshot.members.count { it.role == ClanRole.LEADER }
        return if (leaders != 1) FailureCatalog.leaderInvalid(leaders) else null
    }

    /** 部落战逐场提交，按设备范围确定本方，并为每场保留独立的重传正文。 */
    private suspend fun wars(
        base: ExtractRecord,
        result: ExtractionResult,
        onProgress: (List<ProgressStep>) -> Unit,
    ): List<ExtractRecord> {
        if (result.wars.isEmpty()) {
            return listOf(save(base.copy(failure = FailureCatalog.extract(ExtractError.NO_WAR_DATA))))
        }
        val allowed = settings.current().device?.clans.orEmpty().map { it.tag }.toSet()
        val total = result.wars.size
        val readStep = ProgressStep("读取游戏内存 · 找到 ${total} 场部落战", true)
        return result.wars.mapIndexed { index, war ->
            val snapshot = if (war.clan.tag !in allowed && war.opponent.tag in allowed) {
                war.copy(clan = war.opponent, opponent = war.clan)
            } else {
                war
            }
            val record = base.copy(
                id = if (index == 0) base.id else UUID.randomUUID().toString(),
                clanTag = snapshot.clan.tag,
                clanName = snapshot.clan.name,
                war = snapshot,
            )
            if (snapshot.clan.tag !in allowed) {
                return@mapIndexed save(record.copy(failure = FailureCatalog.warOutsideScope()))
            }
            val checkStep = ProgressStep("${snapshot.state.label} · 对阵 ${snapshot.opponent.name} · ${snapshot.attacks.size} 刀", true)
            onProgress(listOf(readStep, checkStep, ProgressStep("上传到服务器 · ${index + 1}/$total", false)))
            save(upload(record, builder.war(snapshot, base.createdAtMillis)))
        }
    }

    /** 联赛：上报分组、赛季名单与当前查看那一轮。 */
    private suspend fun league(base: ExtractRecord, snapshot: LeagueSnapshot, onProgress: (List<ProgressStep>) -> Unit): ExtractRecord {
        val own = snapshot.clans.firstOrNull { it.tag == snapshot.ownClanTag }
        val record = base.copy(clanTag = snapshot.ownClanTag, clanName = own?.name, league = snapshot)
        val readStep = ProgressStep("读取游戏内存 · 同组 ${snapshot.clans.size} 个部落", true)
        onProgress(listOf(readStep, ProgressStep("核对当前轮", false)))
        val viewed = snapshot.viewed
        val checkStep = if (viewed != null) {
            ProgressStep("核对第 ${viewed.roundNumber} 轮 · ${viewed.clan.lineup.size} 对 ${viewed.opponent.lineup.size} 人、${viewed.attacks.size} 刀", true)
        } else {
            ProgressStep("${snapshot.viewedSkipReason ?: "未取得当前轮"} · 只上报分组与名单", true)
        }
        onProgress(listOf(readStep, checkStep, ProgressStep("上传到服务器", false)))
        return save(upload(record, builder.league(snapshot, base.createdAtMillis)))
    }

    /** 上传正文并按结果更新记录状态。 */
    private suspend fun upload(record: ExtractRecord, payload: String): ExtractRecord {
        val credential = credentials.current()
            ?: return record.copy(status = RecordStatus.PENDING_RETRY, payloadJson = payload, failure = FailureCatalog.noCredential())
        // 旧版没有记录目标站点，不能推定当前服务器就是原站点。
        if (record.serverUrl != credential.serverUrl) {
            return record.copy(status = RecordStatus.PENDING_RETRY, payloadJson = payload, failure = FailureCatalog.serverChanged(record.serverUrl))
        }
        val attempt = record.copy(attempts = record.attempts + 1)
        val response = when (record.kind) {
            ExtractKind.MEMBERS -> api.postMembers(credential, payload)
            ExtractKind.WAR -> api.postWar(credential, payload)
            ExtractKind.LEAGUE -> api.postLeague(credential, payload)
        }
        return when (response) {
            is ApiResult.Success -> attempt.copy(
                status = RecordStatus.UPLOADED,
                batchId = response.value.batchId,
                duplicate = response.value.duplicate,
                batchStatus = response.value.status,
                failure = null,
                payloadJson = null,
            )
            is ApiResult.Failure -> {
                val retryable = response.retryable || (record.kind == ExtractKind.WAR && response.status == 429)
                attempt.copy(
                    status = if (retryable) RecordStatus.PENDING_RETRY else RecordStatus.REJECTED,
                    payloadJson = if (retryable) payload else null,
                    failure = FailureCatalog.upload(response, record.clanTag),
                )
            }
        }
    }

    /** 写入本机记录并按保留条数裁剪。 */
    private suspend fun save(record: ExtractRecord): ExtractRecord {
        records.add(record, settings.current().retention)
        return record
    }
}
