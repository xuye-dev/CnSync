package cn.mycac.cnsync.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 本机记录的最终状态。 */
@Serializable
enum class RecordStatus {
    /** 服务器已接收或复用原有批次。 */
    @SerialName("uploaded")
    UPLOADED,

    /** 提取阶段失败，未上传。 */
    @SerialName("extract_failed")
    EXTRACT_FAILED,

    /** 服务器拒绝。 */
    @SerialName("rejected")
    REJECTED,

    /** 网络或服务器暂时故障，提取结果已保存，可重新上传。 */
    @SerialName("pending_retry")
    PENDING_RETRY,
}

/** 失败发生的阶段。 */
@Serializable
enum class FailureStage {
    @SerialName("extract")
    EXTRACT,

    @SerialName("upload")
    UPLOAD,
}

/**
 * 失败原因：提取阶段为 ExtractError 名称，上传阶段为服务器错误代码或网络错误。
 *
 * 详情只含人数、字段位置等排查数值，不含凭证与上报正文。
 */
@Serializable
data class FailureInfo(
    val stage: FailureStage,
    val code: String,
    val title: String,
    val message: String,
    val detail: Map<String, String> = emptyMap(),
)

/**
 * 一次提取与上传的本机记录。
 *
 * 待重传记录保存上报正文以便原样重发；记录中不保存上报凭证。
 */
@Serializable
data class ExtractRecord(
    val id: String,
    val kind: ExtractKind,
    val createdAtMillis: Long,
    val status: RecordStatus,
    val clanTag: String? = null,
    val clanName: String? = null,
    val members: MemberSnapshot? = null,
    val war: ClanWarSnapshot? = null,
    val league: LeagueSnapshot? = null,
    val stats: ScanStats? = null,
    val failure: FailureInfo? = null,
    val batchId: Long? = null,
    val duplicate: Boolean = false,
    val batchStatus: String? = null,
    val attempts: Int = 0,
    val payloadJson: String? = null,
    val gameVersion: String? = null,
    val appVersion: String,
    val serverUrl: String? = null,
)
