package cn.mycac.cnsync.extractor

import cn.mycac.cnsync.model.ExtractError

/** 单项提取的结果：成功时带数据，失败时带原因与排查数值。 */
internal sealed interface Outcome<out T> {

    /** 已在扫描中找到的原始条目数，用于排查残留数据。 */
    val rawEntries: Int

    /** 提取成功。 */
    data class Success<T>(val value: T, override val rawEntries: Int) : Outcome<T>

    /** 提取失败。 */
    data class Failure(
        val error: ExtractError,
        val detail: Map<String, String> = emptyMap(),
        override val rawEntries: Int = 0,
    ) : Outcome<Nothing>
}
