package cn.mycac.cnsync.domain

import cn.mycac.cnsync.data.credential.CredentialStore
import cn.mycac.cnsync.data.network.ApiResult
import cn.mycac.cnsync.data.network.ReportApi
import cn.mycac.cnsync.data.settings.ConnectionCheck
import cn.mycac.cnsync.data.settings.SettingsStore
import cn.mycac.cnsync.model.DeviceInfo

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

    /** 验证并保存凭证。 */
    suspend fun verifyAndSave(raw: String): VerifyResult {
        val token = raw.trim()
        if (!CredentialStore.TOKEN_PATTERN.matches(token)) return VerifyResult.Invalid
        return when (val result = api.device(token)) {
            is ApiResult.Success -> {
                credentials.save(token)
                settings.setDevice(result.value)
                settings.setConnection(ConnectionCheck(true, result.latencyMillis, "连接正常", System.currentTimeMillis()))
                VerifyResult.Saved(result.value)
            }
            is ApiResult.Failure -> if (result.status == 401) VerifyResult.Invalid else VerifyResult.Unreachable(result.message)
        }
    }

    /** 用已保存的凭证测试连接并刷新设备信息，返回本次结果。 */
    suspend fun testConnection(): ConnectionCheck? {
        val token = credentials.token() ?: return null
        val check = when (val result = api.device(token)) {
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
        return check
    }

    /** 清除凭证与设备信息。 */
    suspend fun clear() {
        credentials.clear()
        settings.setDevice(null)
    }
}
