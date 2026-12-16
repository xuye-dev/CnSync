package cn.mycac.cnsync.domain

import android.content.Context
import android.content.pm.PackageManager
import cn.mycac.cnsync.extractor.GAME_PACKAGE

/**
 * 查询国服游戏的安装状态和版本。
 */
class GameInfo(context: Context) {

    private val appContext = context.applicationContext

    /** 是否已安装国服游戏。 */
    fun installed(): Boolean = versionName() != null

    /** 国服游戏版本号，未安装时为空。 */
    fun versionName(): String? = try {
        appContext.packageManager.getPackageInfo(PACKAGE, 0).versionName
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    companion object {
        /** 国服游戏包名。 */
        const val PACKAGE = GAME_PACKAGE
    }
}
