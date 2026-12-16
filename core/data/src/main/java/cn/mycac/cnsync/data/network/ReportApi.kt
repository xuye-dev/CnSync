package cn.mycac.cnsync.data.network

import cn.mycac.cnsync.data.credential.ReportCredential
import cn.mycac.cnsync.model.ApiErrorDetail
import cn.mycac.cnsync.model.ApiErrorEnvelope
import cn.mycac.cnsync.model.AppJson
import cn.mycac.cnsync.model.DeviceInfo
import cn.mycac.cnsync.model.ReportAccepted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 规范化站点地址，明文仅限网络安全配置允许的本机调试地址。 */
fun normalizeServerUrl(raw: String): String? {
    val value = raw.trim()
    if (value.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
    if (!value.startsWith("https://", true) && !value.startsWith("http://", true)) return null
    val authority = value.substringAfter("://").substringBefore('/')
    if (authority.isBlank() || '@' in authority) return null
    val url = value.toHttpUrlOrNull() ?: return null
    if (url.query != null || url.fragment != null) return null
    if (!url.isHttps && url.host != "localhost" && url.host != "127.0.0.1") return null
    return url.toString().trimEnd('/').removeSuffix("/api/v1/reports").removeSuffix("/api/v1").trimEnd('/')
}

/** 上报接口调用结果。 */
sealed interface ApiResult<out T> {

    /** 请求成功。 */
    data class Success<T>(val value: T, val status: Int, val latencyMillis: Long) : ApiResult<T>

    /**
     * 请求失败：status 为空表示网络未送达。
     *
     * retryable 为真时提取结果保留待重传（网络失败、服务器暂时故障）。
     */
    data class Failure(
        val status: Int?,
        val code: String,
        val message: String,
        val details: List<ApiErrorDetail> = emptyList(),
        val retryable: Boolean = false,
    ) : ApiResult<Nothing>
}

/**
 * 国服上报接口客户端，按服务端上报契约提交数据。
 *
 * 凭证只放在 Authorization 请求头，不记录请求日志。
 */
class ReportApi(private val userAgent: String) {

    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** GET /reports/device：测试连接并取得设备名称与可上报部落。 */
    suspend fun device(credential: ReportCredential): ApiResult<DeviceInfo> =
        execute(request("/device", credential).get().build(), DeviceInfo.serializer())

    /** POST /reports/members：上报成员名单。 */
    suspend fun postMembers(credential: ReportCredential, body: String): ApiResult<ReportAccepted> =
        execute(request("/members", credential).post(body.toRequestBody(JSON)).build(), ReportAccepted.serializer())

    /** POST /reports/war：上报部落战。 */
    suspend fun postWar(credential: ReportCredential, body: String): ApiResult<ReportAccepted> =
        execute(request("/war", credential).post(body.toRequestBody(JSON)).build(), ReportAccepted.serializer())

    /** POST /reports/league：上报联赛。 */
    suspend fun postLeague(credential: ReportCredential, body: String): ApiResult<ReportAccepted> =
        execute(request("/league", credential).post(body.toRequestBody(JSON)).build(), ReportAccepted.serializer())

    /** 组装带凭证与客户端标识的请求。 */
    private fun request(path: String, credential: ReportCredential) = Request.Builder()
        .url(credential.serverUrl + "/api/v1/reports" + path)
        .header("Authorization", "Bearer ${credential.token}")
        .header("User-Agent", userAgent)
        .header("Accept", "application/json")

    /** 发送请求并按契约解析成功或错误响应。 */
    private suspend fun <T> execute(request: Request, serializer: KSerializer<T>): ApiResult<T> = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body.string()
                val latency = (System.nanoTime() - started) / 1_000_000
                if (response.isSuccessful) {
                    runCatching { ApiResult.Success(AppJson.decodeFromString(serializer, text), response.code, latency) }
                        .getOrElse { ApiResult.Failure(response.code, "invalid_response", "服务器返回内容无法识别") }
                } else {
                    val error = runCatching { AppJson.decodeFromString(ApiErrorEnvelope.serializer(), text).error }.getOrNull()
                    ApiResult.Failure(
                        status = response.code,
                        code = error?.code ?: "http_${response.code}",
                        message = error?.message?.ifBlank { null } ?: "服务器返回 ${response.code}",
                        details = error?.details.orEmpty(),
                        retryable = response.code >= 500,
                    )
                }
            }
        } catch (error: IOException) {
            ApiResult.Failure(null, "network_error", networkMessage(error), retryable = true)
        }
    }

    /** 网络异常的简短中文说明。 */
    private fun networkMessage(error: IOException): String = when (error) {
        is java.net.SocketTimeoutException -> "连接超时"
        is java.net.UnknownHostException -> "无法解析服务器地址"
        is javax.net.ssl.SSLException -> "安全连接失败"
        else -> "无法连接服务器"
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
