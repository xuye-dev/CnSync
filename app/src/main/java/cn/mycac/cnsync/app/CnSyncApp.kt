package cn.mycac.cnsync.app

import android.app.Application
import com.topjohnwu.superuser.Shell

/** 应用入口：配置 root 命令环境并创建应用级依赖。 */
class CnSyncApp : Application() {

    /** 应用级依赖。 */
    lateinit var container: AppContainer
        private set

    /** 只创建依赖，后台广播唤起进程时由接收方判断是否恢复。 */
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    private companion object {
        init {
            Shell.enableVerboseLogging = false
            Shell.setDefaultBuilder(Shell.Builder.create().setTimeout(10))
        }
    }
}
