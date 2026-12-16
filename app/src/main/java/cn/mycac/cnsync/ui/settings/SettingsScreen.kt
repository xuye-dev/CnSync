package cn.mycac.cnsync.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.mycac.cnsync.BuildConfig
import cn.mycac.cnsync.data.settings.FabSize
import cn.mycac.cnsync.ui.common.ScreenColumn
import cn.mycac.cnsync.ui.common.appContainer
import cn.mycac.cnsync.ui.components.ButtonKind
import cn.mycac.cnsync.ui.components.ButtonRow
import cn.mycac.cnsync.ui.components.CnButton
import cn.mycac.cnsync.ui.components.CnSwitch
import cn.mycac.cnsync.ui.components.ConfirmDialog
import cn.mycac.cnsync.ui.components.InputBox
import cn.mycac.cnsync.ui.components.KeyValueClan
import cn.mycac.cnsync.ui.components.KeyValueList
import cn.mycac.cnsync.ui.components.KeyValueRow
import cn.mycac.cnsync.ui.components.ListDivider
import cn.mycac.cnsync.ui.components.SectionHeader
import cn.mycac.cnsync.ui.components.Segmented
import cn.mycac.cnsync.ui.components.SettingRow
import cn.mycac.cnsync.ui.components.TopTitle
import cn.mycac.cnsync.ui.components.panel
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type

/** 待确认的危险操作。 */
private enum class Pending { CLEAR_CREDENTIAL, CLEAR_RECORDS }

/** 07 设置。 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pending by remember { mutableStateOf<Pending?>(null) }
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val daily = appContainer().daily
    val autoStart by daily.autoStart.collectAsStateWithLifecycle()
    val settings = state.settings
    val ui = state.ui

    Box(Modifier.fillMaxSize()) {
        ScreenColumn {
            TopTitle("设", "置")

            SectionHeader("定时同步")
            KeyValueList {
                SettingRow(
                    "开机自启动",
                    if (autoStart) "重启后自动恢复已开启的定时任务" else "重启后需手动打开助手恢复定时任务",
                    trailing = { CnSwitch(autoStart, onChange = daily::setAutoStart) },
                )
            }

            SectionHeader("设备与凭证")
            if (ui.replacing) {
                Column(Modifier.fillMaxWidth().panel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("新的上报凭证", style = Type.Small)
                    InputBox(ui.input, viewModel::onInput, "cnr_", error = ui.error != null, masked = true)
                    Text(ui.error ?: "由部落首领在管理端“国服上报设备”中生成，只显示一次。验证通过后替换旧凭证。", style = Type.Tiny.copy(color = if (ui.error != null) Palette.Lose else Palette.Muted))
                    ButtonRow {
                        CnButton("取消", Modifier.weight(1f), ButtonKind.GHOST, small = true) { viewModel.setReplacing(false) }
                        CnButton(if (ui.verifying) "验证中…" else "验证并替换", Modifier.weight(1f), small = true, enabled = !ui.verifying) { viewModel.replace() }
                    }
                }
            } else {
                KeyValueList {
                    KeyValueRow("设备名称", settings.device?.name ?: "未填写凭证", bold = true)
                    ListDivider()
                    KeyValueRow("上报凭证", state.tokenHint ?: "未填写")
                    settings.device?.clans?.forEach { clan ->
                        ListDivider()
                        KeyValueClan("可上报部落", clan.name, clan.tag)
                    }
                    ListDivider()
                    SettingRow(if (state.tokenHint == null) "填写凭证" else "更换凭证", "粘贴管理员新生成的凭证", onClick = { viewModel.setReplacing(true) })
                    if (state.tokenHint != null) {
                        ListDivider()
                        SettingRow("清除凭证", "清除后不能上报，需重新填写", danger = true, onClick = { pending = Pending.CLEAR_CREDENTIAL })
                    }
                }
            }

            SectionHeader("服务器")
            KeyValueList {
                KeyValueRow("地址", if (BuildConfig.USES_DEFAULT_SERVER) "本站（内置）" else BuildConfig.SERVER_URL)
                ListDivider()
                val last = settings.connection?.let { "上次：${it.message}" + if (it.ok) " · ${it.latencyMillis} 毫秒" else "" } ?: "尚未测试"
                SettingRow("测试连接", last, trailing = {
                    CnButton(if (ui.testing) "测试中" else "测试", kind = ButtonKind.GHOST, small = true, enabled = !ui.testing && state.tokenHint != null) {
                        viewModel.testConnection()
                    }
                })
            }

            SectionHeader("悬浮按钮")
            KeyValueList {
                KeyValueRow("在游戏上方显示") { CnSwitch(settings.overlayEnabled) { viewModel.setOverlay(it) } }
                ListDivider()
                KeyValueRow("大小") { Segmented(FabSize.entries.map { it to it.label }, settings.fabSize, viewModel::setFabSize) }
                ListDivider()
                KeyValueRow("不透明度") { Segmented(listOf(100, 80, 60).map { it to "$it%" }, settings.fabOpacity, viewModel::setOpacity) }
                ListDivider()
                SettingRow("重置位置", "回到屏幕右上角", onClick = viewModel::resetPosition)
            }

            SectionHeader("权限")
            KeyValueList {
                val root = ui.root
                KeyValueRow("root 授权", if (root == true) "✓ 已授权" else if (root == null) "… 检查中" else "✕ 未授权", if (root == true) Palette.Win else Palette.Lose)
                ListDivider()
                KeyValueRow("悬浮窗权限", if (ui.overlay) "✓ 已开启" else "✕ 未开启", if (ui.overlay) Palette.Win else Palette.Lose)
                ListDivider()
                SettingRow("打开系统设置", "调整悬浮窗等系统权限", onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                })
            }

            SectionHeader("记录")
            KeyValueList {
                KeyValueRow("保留最近") { Segmented(listOf(20, 50, 100).map { it to "$it 条" }, settings.retention, viewModel::setRetention) }
                ListDivider()
                SettingRow("清空本机记录", "只删本机，已上传的数据不受影响", danger = true, onClick = { pending = Pending.CLEAR_RECORDS })
            }

            SectionHeader("关于")
            KeyValueList {
                KeyValueRow("APP 版本", BuildConfig.VERSION_NAME)
                ListDivider()
                KeyValueRow("已核对的游戏版本", "国服 ${BuildConfig.VERIFIED_GAME_VERSION}")
                ListDivider()
                val current = ui.gameVersion
                when {
                    current == null -> KeyValueRow("当前游戏版本", "未安装", Palette.Lose)
                    current == BuildConfig.VERIFIED_GAME_VERSION -> KeyValueRow("当前游戏版本", "国服 $current · 一致", Palette.Win)
                    else -> KeyValueRow("当前游戏版本", "国服 $current · 不一致", Palette.Gold)
                }
            }
            Text("游戏版本与已核对版本不一致时仍可提取，但若人数不符或读取异常，请联系管理员核对内存结构。", style = Type.Tiny)
        }

        when (pending) {
            Pending.CLEAR_CREDENTIAL -> ConfirmDialog(
                title = "清除上报凭证？",
                body = "清除后本机无法上报，悬浮按钮会隐藏。之后需要重新填写管理员生成的凭证。若设备不再使用，请同时让部落首领在管理端作废该凭证。",
                confirm = "清除",
                onConfirm = {
                    pending = null
                    viewModel.clearCredential()
                },
                onDismiss = { pending = null },
            )
            Pending.CLEAR_RECORDS -> ConfirmDialog(
                title = "清空本机记录？",
                body = "只删除本机的提取记录，待重传的结果也会删除；已上传到服务器的数据不受影响。",
                confirm = "清空",
                onConfirm = {
                    pending = null
                    viewModel.clearRecords()
                },
                onDismiss = { pending = null },
            )
            null -> Unit
        }
    }
}
