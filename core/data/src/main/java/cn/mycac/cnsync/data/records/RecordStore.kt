package cn.mycac.cnsync.data.records

import android.content.Context
import cn.mycac.cnsync.model.AppJson
import cn.mycac.cnsync.model.ExtractRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * 本机提取记录，按时间倒序保存在应用私有目录的 JSON 文件中。
 *
 * 超过保留条数时删除最旧的记录；记录内容不含上报凭证。
 */
class RecordStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "records.json")
    private val mutex = Mutex()
    private val serializer = ListSerializer(ExtractRecord.serializer())
    private val state = MutableStateFlow<List<ExtractRecord>>(emptyList())
    private var loaded = false

    /** 记录列表，最新在前。 */
    val records: StateFlow<List<ExtractRecord>> = state.asStateFlow()

    /** 首次使用时从文件载入。 */
    suspend fun load() = mutex.withLock { ensureLoaded() }

    /** 按编号查找记录。 */
    suspend fun find(id: String): ExtractRecord? = mutex.withLock {
        ensureLoaded()
        state.value.firstOrNull { it.id == id }
    }

    /** 新增记录并按保留条数裁剪。 */
    suspend fun add(record: ExtractRecord, retention: Int) = change { list -> (listOf(record) + list).take(retention) }

    /** 替换同编号记录。 */
    suspend fun update(record: ExtractRecord) = change { list -> list.map { if (it.id == record.id) record else it } }

    /** 删除一条记录。 */
    suspend fun delete(id: String) = change { list -> list.filterNot { it.id == id } }

    /** 按新的保留条数裁剪。 */
    suspend fun trim(retention: Int) = change { list -> list.take(retention) }

    /** 清空全部记录。 */
    suspend fun clear() = change { emptyList() }

    /** 在锁内修改并写回文件。 */
    private suspend fun change(transform: (List<ExtractRecord>) -> List<ExtractRecord>) = mutex.withLock {
        ensureLoaded()
        val next = transform(state.value)
        withContext(Dispatchers.IO) {
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(AppJson.encodeToString(serializer, next))
            temp.renameTo(file)
        }
        state.value = next
    }

    /** 载入文件；文件损坏时从空列表开始，不影响后续提取。 */
    private suspend fun ensureLoaded() {
        if (loaded) return
        state.value = withContext(Dispatchers.IO) {
            if (!file.exists()) emptyList()
            else runCatching { AppJson.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList())
        }
        loaded = true
    }
}
