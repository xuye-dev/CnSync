package cn.mycac.cnsync.extractor

import android.content.Intent
import android.os.IBinder
import cn.mycac.cnsync.model.ExtractKind
import com.topjohnwu.superuser.ipc.RootService

/**
 * 以 root 身份运行的固定提取服务。
 *
 * 仅开放提取与固定的同步步骤，拒绝外部命令和坐标，不写游戏内存。
 */
class ExtractorRootService : RootService() {

    private val engine = ExtractionEngine()

    /** 返回固定动作的 Binder 接口。 */
    override fun onBind(intent: Intent): IBinder = object : IExtractor.Stub() {
        /** 仅接受列举的本机操作。 */
        override fun performStep(step: String): String = runCatching {
            GameNavigation.execute(SyncStep.valueOf(step)).name
        }.getOrDefault(StepResult.ERROR.name)

        override fun extractMembers(): String = engine.run(ExtractKind.MEMBERS)

        override fun extractLeague(): String = engine.run(ExtractKind.LEAGUE)

        override fun extractWar(): String = engine.run(ExtractKind.WAR)
    }
}
