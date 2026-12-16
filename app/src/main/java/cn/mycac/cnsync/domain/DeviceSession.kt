package cn.mycac.cnsync.domain

import cn.mycac.cnsync.data.credential.CredentialStore
import cn.mycac.cnsync.data.credential.ReportCredential
import cn.mycac.cnsync.data.network.ApiResult
import cn.mycac.cnsync.data.network.ReportApi
import cn.mycac.cnsync.data.network.normalizeServerUrl
import cn.mycac.cnsync.data.settings.ConnectionCheck
import cn.mycac.cnsync.data.settings.SettingsStore
import cn.mycac.cnsync.model.DeviceInfo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 凭证验证结果。 */
sealed interface VerifyResult {
    /** 验证通过并已保存。 */
    data class Saved(val device: DeviceInfo) : VerifyResult

    /** 凭证格式不对、无效或已作废。 */
    data object Invalid : VerifyResult

    /** 网络或服务器问题，凭证未保存。 */
    data class Unreachable(val message: String) : VerifyResult
}

/**
 * 上报凭证与服务器连接：验证新凭证、测试连接并缓存设备信息。
 *
 * 凭证只有经服务器验证通过才保存，旧凭证在新凭证验证通过后才被替换。
 */
class DeviceSession(
    private val api: ReportApi,
    private val credentials: CredentialStore,
    private val settings: SettingsStore,
) {

    // 串行更新设备信息，避免旧站点的连接测试覆盖新配置。
    private val lock = Mutex()

    /** 用本次输入的凭证验证目标站点，通过后再一起保存。 */
    suspend fun verifyAndSave(address: String, raw: String): VerifyResult = lock.withLock {
        val server = normalizeServerUrl(address)
            ?: return VerifyResult.Unreachable("请填写完整的 HTTPS 服务器地址，去掉账号、参数和页面锚点")
        val token = raw.trim()
        if (!CredentialStore.TOKEN_PATTERN.matches(token)) return VerifyResult.Invalid
        val credential = ReportCredential(server, token)
        when (val result = api.device(credential)) {
            is ApiResult.Success -> {
                credentials.save(credential)
                settings.setDevice(result.value)
                settings.setConnection(ConnectionCheck(true, result.latencyMillis, "连接正常", System.currentTimeMillis()))
                VerifyResult.Saved(result.value)
            }
            is ApiResult.Failure -> if (result.status == 401) VerifyResult.Invalid else VerifyResult.Unreachable(result.message)
        }
    }

    /** 用已保存的凭证测试连接并刷新设备信息，返回本次结果。 */
    suspend fun testConnection(): ConnectionCheck? = lock.withLock {
        val credential = credentials.current() ?: return null
        val check = when (val result = api.device(credential)) {
            is ApiResult.Success -> {
                settings.setDevice(result.value)
                ConnectionCheck(true, result.latencyMillis, "连接正常", System.currentTimeMillis())
            }
            is ApiResult.Failure -> ConnectionCheck(
                false,
                0,
                if (result.status == 401) "凭证无效或已作废" else result.message,
                System.currentTimeMillis(),
            )
        }
        settings.setConnection(check)
        check
    }

    /** 清除凭证与设备信息。 */
    suspend fun clear() = lock.withLock {
        credentials.clear()
        settings.setDevice(null)
    }
}
