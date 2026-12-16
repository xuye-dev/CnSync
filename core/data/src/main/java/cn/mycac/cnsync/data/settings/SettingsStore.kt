package cn.mycac.cnsync.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cn.mycac.cnsync.model.AppJson
import cn.mycac.cnsync.model.DeviceInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 悬浮按钮尺寸。 */
enum class FabSize(val label: String, val dp: Int) { SMALL("小", 34), MEDIUM("中", 42), LARGE("大", 50) }

/** 最近一次测试连接的结果。 */
data class ConnectionCheck(val ok: Boolean, val latencyMillis: Long, val message: String, val atMillis: Long)

/**
 * 本机设置快照。
 *
 * 悬浮按钮位置以屏幕像素保存，x 为负表示尚未拖动、使用默认的右上角。
 */
data class AppSettings(
    val overlayEnabled: Boolean = false,
    val fabSize: FabSize = FabSize.MEDIUM,
    val fabOpacity: Int = 100,
    val fabX: Int = -1,
    val fabY: Int = -1,
    val retention: Int = 50,
    val device: DeviceInfo? = null,
    val connection: ConnectionCheck? = null,
)

/** 本机设置的读写，基于 DataStore。 */
class SettingsStore(context: Context) {

    private val store = context.applicationContext.settingsStore

    /** 设置变化流。 */
    val settings: Flow<AppSettings> = store.data.map { prefs ->
        AppSettings(
            overlayEnabled = prefs[OVERLAY] ?: false,
            fabSize = prefs[FAB_SIZE]?.let { name -> FabSize.entries.firstOrNull { it.name == name } } ?: FabSize.MEDIUM,
            fabOpacity = prefs[FAB_OPACITY] ?: 100,
            fabX = prefs[FAB_X] ?: -1,
            fabY = prefs[FAB_Y] ?: -1,
            retention = prefs[RETENTION] ?: 50,
            device = prefs[DEVICE]?.let { runCatching { AppJson.decodeFromString(DeviceInfo.serializer(), it) }.getOrNull() },
            connection = prefs[CHECK_AT]?.let {
                ConnectionCheck(prefs[CHECK_OK] ?: false, prefs[CHECK_LATENCY] ?: 0, prefs[CHECK_MESSAGE] ?: "", it)
            },
        )
    }

    /** 当前设置。 */
    suspend fun current(): AppSettings = settings.first()

    /** 开关悬浮按钮。 */
    suspend fun setOverlayEnabled(enabled: Boolean) {
        store.edit { it[OVERLAY] = enabled }
    }

    /** 设置悬浮按钮尺寸。 */
    suspend fun setFabSize(size: FabSize) {
        store.edit { it[FAB_SIZE] = size.name }
    }

    /** 设置悬浮按钮不透明度（百分比）。 */
    suspend fun setFabOpacity(percent: Int) {
        store.edit { it[FAB_OPACITY] = percent }
    }

    /** 保存悬浮按钮位置。 */
    suspend fun setFabPosition(x: Int, y: Int) {
        store.edit {
            it[FAB_X] = x
            it[FAB_Y] = y
        }
    }

    /** 记录保留条数。 */
    suspend fun setRetention(count: Int) {
        store.edit { it[RETENTION] = count }
    }

    /** 缓存凭证对应的设备信息；为空时清除。 */
    suspend fun setDevice(device: DeviceInfo?) {
        store.edit {
            if (device == null) it.remove(DEVICE) else it[DEVICE] = AppJson.encodeToString(DeviceInfo.serializer(), device)
        }
    }

    /** 保存测试连接结果。 */
    suspend fun setConnection(check: ConnectionCheck) {
        store.edit {
            it[CHECK_OK] = check.ok
            it[CHECK_LATENCY] = check.latencyMillis
            it[CHECK_MESSAGE] = check.message
            it[CHECK_AT] = check.atMillis
        }
    }

    private companion object {
        val OVERLAY = booleanPreferencesKey("overlay_enabled")
        val FAB_SIZE = stringPreferencesKey("fab_size")
        val FAB_OPACITY = intPreferencesKey("fab_opacity")
        val FAB_X = intPreferencesKey("fab_x")
        val FAB_Y = intPreferencesKey("fab_y")
        val RETENTION = intPreferencesKey("retention")
        val DEVICE = stringPreferencesKey("device")
        val CHECK_OK = booleanPreferencesKey("check_ok")
        val CHECK_LATENCY = longPreferencesKey("check_latency")
        val CHECK_MESSAGE = stringPreferencesKey("check_message")
        val CHECK_AT = longPreferencesKey("check_at")
    }
}
