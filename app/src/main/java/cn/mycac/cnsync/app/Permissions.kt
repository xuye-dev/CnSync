package cn.mycac.cnsync.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import cn.mycac.cnsync.extractor.ExtractorClient

/** root 与悬浮窗两项权限的检查与系统设置入口。 */
class Permissions(private val context: Context, private val extractor: ExtractorClient) {

    /** 是否已允许在其他应用上方显示。 */
    fun overlayGranted(): Boolean = Settings.canDrawOverlays(context)

    /** 已知的 root 授权状态，不触发授权请求；未知时为空。 */
    fun rootKnown(): Boolean? = extractor.knownRootState()

    /** 请求 root 授权并返回结果。 */
    suspend fun requestRoot(): Boolean = extractor.requestRoot()

    /** 悬浮窗权限设置页。 */
    fun overlaySettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
