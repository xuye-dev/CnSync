package cn.mycac.cnsync.ui.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.mycac.cnsync.domain.RecordBadge
import cn.mycac.cnsync.domain.RecordPresenter
import cn.mycac.cnsync.ui.common.ScreenColumn
import cn.mycac.cnsync.ui.components.Chip
import cn.mycac.cnsync.ui.components.RecordRow
import cn.mycac.cnsync.ui.components.RecordTone
import cn.mycac.cnsync.ui.components.Segmented
import cn.mycac.cnsync.ui.components.SummaryCell
import cn.mycac.cnsync.ui.components.Tip
import cn.mycac.cnsync.ui.components.TopTitle
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type

/** 状态标签对应的色调。 */
fun RecordBadge.tone(): RecordTone = when (this) {
    RecordBadge.SUCCESS -> RecordTone.OK
    RecordBadge.NOT_UPLOADED, RecordBadge.REJECTED -> RecordTone.FAIL
    RecordBadge.PENDING -> RecordTone.PENDING
}

/** 05 记录：本机最近 N 条提取记录。 */
@Composable
fun RecordsScreen(viewModel: RecordsViewModel, onRecord: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScreenColumn {
        TopTitle("提取", "记录") { Chip("最近 ${state.retention} 条", ghost = true) }
        if (state.total > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryCell(state.total, "本机记录", Palette.Ink)
                SummaryCell(state.uploaded, "已上传", Palette.Win)
                SummaryCell(state.total - state.uploaded, "未上传", Palette.Lose)
            }
        }
        Segmented(RecordFilter.entries.map { it to it.label }, state.filter, viewModel::select)
        if (state.days.isEmpty()) {
            Tip(if (state.total == 0) "还没有提取记录。进入游戏后点悬浮“提取”，每次结果都会记在这里。" else "没有符合筛选的记录。")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.days.forEach { day ->
                    Text(day.header, style = Type.Small, modifier = Modifier.padding(top = 6.dp))
                    day.records.forEach { record ->
                        val badge = RecordPresenter.badge(record)
                        RecordRow(RecordPresenter.title(record), RecordPresenter.subtitle(record), badge.label, badge.tone()) { onRecord(record.id) }
                    }
                }
            }
        }
        if (state.total > 0) {
            Text("记录只保存在本机，超过 ${state.retention} 条自动删除最旧的；记录里不含上报凭证。", style = Type.Tiny)
        }
    }
}
