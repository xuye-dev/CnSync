package cn.mycac.cnsync.app

import android.content.Context
import cn.mycac.cnsync.BuildConfig
import cn.mycac.cnsync.data.credential.CredentialStore
import cn.mycac.cnsync.data.network.ReportApi
import cn.mycac.cnsync.data.records.RecordStore
import cn.mycac.cnsync.data.settings.SettingsStore
import cn.mycac.cnsync.domain.DeviceSession
import cn.mycac.cnsync.domain.ExtractionWorkflow
import cn.mycac.cnsync.domain.GameInfo
import cn.mycac.cnsync.domain.ReportBuilder
import cn.mycac.cnsync.extractor.ExtractorClient

/**
 * 应用级依赖：存储、网络、提取与业务流程各一个实例。
 *
 * 由应用对象创建，界面与悬浮服务共用，避免重复打开存储或重复绑定 root 服务。
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** APP 版本号。 */
    val appVersion: String = BuildConfig.VERSION_NAME

    val credentials = CredentialStore(appContext)
    val settings = SettingsStore(appContext)
    val records = RecordStore(appContext)
    val game = GameInfo(appContext)
    val extractor = ExtractorClient(appContext)
    val permissions = Permissions(appContext, extractor)
    val api = ReportApi(BuildConfig.SERVER_URL, "CnSync/$appVersion")
    val session = DeviceSession(api, credentials, settings)
    val workflow = ExtractionWorkflow(extractor, api, credentials, settings, records, ReportBuilder(appVersion), game, appVersion)
    val daily = cn.mycac.cnsync.sync.DailyPlan(appContext)
    val sync = cn.mycac.cnsync.sync.AutoSync(appContext, this)
    val overlay = OverlayController(appContext, this)
}
