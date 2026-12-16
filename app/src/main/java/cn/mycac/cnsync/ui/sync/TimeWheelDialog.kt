package cn.mycac.cnsync.ui.sync

import android.view.ViewGroup
import android.widget.NumberPicker
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import cn.mycac.cnsync.ui.components.ButtonKind
import cn.mycac.cnsync.ui.components.ButtonRow
import cn.mycac.cnsync.ui.components.CnButton
import cn.mycac.cnsync.ui.components.panel
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type

/** 滚动时只更新弹窗里的选值，确认后才写回页面草稿。 */
@Composable
internal fun TimeWheelDialog(initialMinutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var hour by rememberSaveable { mutableIntStateOf(initialMinutes / 60) }
    var minute by rememberSaveable { mutableIntStateOf(initialMinutes % 60) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().panel().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("选择同步时间", style = Type.Display.copy(fontSize = 20.sp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TimeWheel("小时", 23, hour, Modifier.weight(1f)) { hour = it }
                Text(":", modifier = Modifier.padding(top = 18.dp), style = Type.Number.copy(fontSize = 24.sp, color = Palette.Fire))
                TimeWheel("分钟", 59, minute, Modifier.weight(1f)) { minute = it }
            }
            ButtonRow {
                CnButton("取消", Modifier.weight(1f), ButtonKind.GHOST, onClick = onDismiss)
                CnButton("确定", Modifier.weight(1f)) { onConfirm(hour * 60 + minute) }
            }
        }
    }
}

/** 用双位数字循环选取一个时间分量，避免点击滚轮时弹出键盘。 */
@Composable
private fun TimeWheel(label: String, maximum: Int, selected: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = Type.Small)
        AndroidView(
            factory = { context ->
                NumberPicker(context).apply {
                    contentDescription = label
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    minValue = 0
                    maxValue = maximum
                    displayedValues = Array(maximum + 1) { it.toString().padStart(2, '0') }
                    wrapSelectorWheel = true
                    value = selected
                    setOnValueChangedListener { _, _, next -> onChange(next) }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
