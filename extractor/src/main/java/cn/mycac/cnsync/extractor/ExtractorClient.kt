package cn.mycac.cnsync.extractor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import cn.mycac.cnsync.model.AppJson
import cn.mycac.cnsync.model.ExtractError
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractionResult
import cn.mycac.cnsync.model.ScanStats
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 应用进程一侧的提取入口：检查 root、绑定 root 提取服务并调用固定动作。
 *
 * 服务连接在首次提取时建立并复用；root 失效或服务断开时下次调用重新绑定。
 */
class ExtractorClient(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()

    @Volatile
    private var service: IExtractor? = null

    /** 当前是否已获得 root 授权；首次调用会触发授权请求，此前被拒时重新请求。 */
    suspend fun requestRoot(): Boolean = withContext(Dispatchers.IO) {
        Shell.getCachedShell()?.takeIf { !it.isRoot }?.let { shell ->
            try {
                shell.close()
            } catch (_: java.io.IOException) {
                // 关闭失败不影响重新请求。
            }
        }
        runCatching { Shell.getShell().isRoot }.getOrDefault(false)
    }

    /** 不触发授权请求，仅返回已知的授权状态。 */
    fun knownRootState(): Boolean? = Shell.isAppGrantedRoot()

    /** 复用同一服务串行执行一个受限的页面动作。 */
    suspend fun step(step: SyncStep): StepResult = mutex.withLock {
        if (!requestRoot()) return@withLock StepResult.ERROR
        val bound = service ?: bind()?.also { service = it } ?: return@withLock StepResult.ERROR
        withContext(Dispatchers.IO) {
            try {
                StepResult.valueOf(bound.performStep(step.name))
            } catch (_: android.os.RemoteException) {
                service = null
                StepResult.ERROR
            }
        }
    }

    /** 执行一次提取；root 不可用或服务连接失败时返回 ROOT_UNAVAILABLE。 */
    suspend fun extract(kind: ExtractKind): ExtractionResult = mutex.withLock {
        if (!requestRoot()) return@withLock rootUnavailable(kind)
        val bound = service ?: bind()?.also { service = it } ?: return@withLock rootUnavailable(kind)
        val json = withContext(Dispatchers.IO) {
            runCatching {
                when (kind) {
                    ExtractKind.MEMBERS -> bound.extractMembers()
                    ExtractKind.WAR -> bound.extractWar()
                    ExtractKind.LEAGUE -> bound.extractLeague()
                }
            }.getOrNull()
        }
        if (json == null) {
            service = null
            return@withLock rootUnavailable(kind)
        }
        AppJson.decodeFromString(ExtractionResult.serializer(), json)
    }

    /** 在主线程绑定 root 服务，超时返回空。 */
    private suspend fun bind(): IExtractor? = withContext(Dispatchers.Main) {
        withTimeoutOrNull(BIND_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                        if (continuation.isActive) continuation.resume(IExtractor.Stub.asInterface(binder))
                    }

                    override fun onServiceDisconnected(name: ComponentName) {
                        service = null
                    }
                }
                RootService.bind(Intent(appContext, ExtractorRootService::class.java), connection)
                continuation.invokeOnCancellation { RootService.unbind(connection) }
            }
        }
    }

    /** root 不可用的结果。 */
    private fun rootUnavailable(kind: ExtractKind) =
        ExtractionResult(kind, error = ExtractError.ROOT_UNAVAILABLE, stats = ScanStats(0, 0))

    private companion object {
        const val BIND_TIMEOUT_MILLIS = 20_000L
    }
}
