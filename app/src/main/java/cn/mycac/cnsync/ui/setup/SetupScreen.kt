package cn.mycac.cnsync.ui.setup

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.mycac.cnsync.domain.GameInfo
import cn.mycac.cnsync.ui.common.appContainer
import cn.mycac.cnsync.ui.common.regionLabel
import cn.mycac.cnsync.ui.common.ScreenColumn
import cn.mycac.cnsync.ui.components.ButtonKind
import cn.mycac.cnsync.ui.components.ButtonRow
import cn.mycac.cnsync.ui.components.Chip
import cn.mycac.cnsync.ui.components.CnButton
import cn.mycac.cnsync.ui.components.ServerFields
import cn.mycac.cnsync.ui.components.KeyValueClan
import cn.mycac.cnsync.ui.components.KeyValueList
import cn.mycac.cnsync.ui.components.KeyValueRow
import cn.mycac.cnsync.ui.components.ListDivider
import cn.mycac.cnsync.ui.components.SectionHeader
import cn.mycac.cnsync.ui.components.StepCard
import cn.mycac.cnsync.ui.components.StepState
import cn.mycac.cnsync.ui.components.Tip
import cn.mycac.cnsync.ui.components.TipKind
import cn.mycac.cnsync.ui.components.TopTitle
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type

/** 02 首次设置：检测游戏、root、悬浮窗与上报凭证。 */
@Composable
fun SetupScreen(viewModel: SetupViewModel, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissions = appContainer().permissions
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    ScreenColumn {
        TopTitle("首次", "设置") {
            if (state.currentStep == 0) Chip("完成") else Chip("${state.currentStep} / 3", ghost = true)
        }
        if (state.gameVersion != null) {
            Tip("已检测到国服游戏 ${GameInfo.PACKAGE}", TipKind.GOOD)
        } else {
            Tip("未检测到国服游戏 ${GameInfo.PACKAGE}，请先安装后再提取。", TipKind.ERROR)
        }

        StepCard(
            1,
            if (state.root == true) StepState.DONE else StepState.CURRENT,
            "授予 root",
            "在云手机后台为本 APP 授予 root。APP 只执行固定的“提取”动作，不开放任意命令。",
        ) {
            when {
                state.root == true -> StatusText("✓ 已授权", true)
                state.checkingRoot -> StatusText("… 正在请求授权", null)
                else -> {
                    if (state.root == false) StatusText("✕ 未授权", false)
                    CnButton("重新检查", Modifier.fillMaxWidth().padding(top = 4.dp), ButtonKind.GHOST, small = true) { viewModel.checkRoot() }
                }
            }
        }

        StepCard(
            2,
            when {
                state.overlay -> StepState.DONE
                state.root == true -> StepState.CURRENT
                else -> StepState.PENDING
            },
            "允许悬浮窗",
            "用于在游戏上方显示“提取”按钮。",
        ) {
            if (state.overlay) {
                StatusText("✓ 已允许", true)
            } else {
                CnButton("去允许", Modifier.fillMaxWidth().padding(top = 4.dp), ButtonKind.GHOST, small = true) {
                    context.startActivity(permissions.overlaySettingsIntent())
                }
            }
        }

        if (state.device == null) {
            StepCard(
                3,
                if (state.currentStep == 3) StepState.CURRENT else StepState.PENDING,
                "设置服务器与凭证",
                "向部落首领获取服务器地址和上报凭证。请确认地址可信，再填写对应凭证。",
            ) {
                ServerFields(state.serverUrl, viewModel::onServerUrl, state.input, viewModel::onInput, state.verifying, state.error != null)
                Column(Modifier.padding(top = 8.dp)) {
                    ButtonRow {
                        CnButton("粘贴凭证", Modifier.weight(1f), ButtonKind.GHOST, small = true, enabled = !state.verifying) {
                            pasteFromClipboard(context)?.let(viewModel::onInput)
                        }
                        CnButton(if (state.verifying) "验证中…" else "验证并保存", Modifier.weight(1f), small = true,
                            enabled = !state.verifying && state.serverUrl.isNotBlank() && state.input.isNotBlank(),
                        ) {
                            viewModel.verify()
                        }
                    }
                }
            }
            state.error?.let { Tip(it, TipKind.ERROR) }
        } else {
            val device = state.device!!
            StepCard(3, StepState.DONE, "设置服务器与凭证", "凭证已验证并保存在本机。") { StatusText("✓ 已验证", true) }
            SectionHeader("凭证信息")
            KeyValueList {
                KeyValueRow("服务器", state.serverUrl)
                ListDivider()
                KeyValueRow("设备名称", device.name, bold = true)
                ListDivider()
                KeyValueRow("区服", device.clans.map { regionLabel(it.region) }.distinct().joinToString("、").ifEmpty { "国服" })
                device.clans.forEach { clan ->
                    ListDivider()
                    KeyValueClan("可上报部落", clan.name, clan.tag)
                }
            }
            CnButton("进入首页", Modifier.fillMaxWidth()) {
                viewModel.finish()
                onDone()
            }
        }
    }
}

/** 步骤卡片中的状态文字。 */
@Composable
private fun StatusText(text: String, ok: Boolean?) {
    val color = when (ok) {
        true -> Palette.Win
        false -> Palette.Lose
        null -> Palette.Muted
    }
    Text(text, style = Type.Body.copy(fontSize = 13.sp, color = color))
}

/** 读取剪贴板中的纯文本。 */
private fun pasteFromClipboard(context: Context): String? {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return null
    return clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}
