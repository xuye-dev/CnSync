package cn.mycac.cnsync.overlay

import cn.mycac.cnsync.domain.ProgressStep
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractRecord

/** 悬浮层的状态：空闲、展开菜单、提取中或显示结果。 */
sealed interface OverlayState {
    /** 只显示悬浮按钮。 */
    data object Idle : OverlayState

    /** 展开提取菜单。 */
    data object Menu : OverlayState

    /** 正在提取或上传。 */
    data class Running(val kind: ExtractKind, val steps: List<ProgressStep>) : OverlayState

    /** 多场部落战的独立上报结果，按上传顺序显示。 */
    data class WarResults(val records: List<ExtractRecord>) : OverlayState

    /** 本次结果，summary 为成功浮层的说明文字。 */
    data class Finished(val record: ExtractRecord, val summary: String) : OverlayState
}

/** 结果浮层上的操作。 */
enum class ToastAction(val label: String) {
    VIEW_RECORD("查看记录"),
    CLOSE("关闭"),
    DISMISS("知道了"),
    RETRY_EXTRACT("重新提取"),
    RETRY_UPLOAD("重新上传"),
    OPEN_SETTINGS("去设置"),
    OPEN_APP("回到助手"),
}
