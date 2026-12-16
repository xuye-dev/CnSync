package cn.mycac.cnsync.extractor.memory

import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 本地内存扫描库的 JNI 声明，只能在 root 进程中使用。 */
internal object NativeMemory {
    init {
        System.loadLibrary("memscan")
    }

    @JvmStatic external fun nativeOpen(pid: Int): Long
    @JvmStatic external fun nativeClose(handle: Long)
    @JvmStatic external fun nativeHeapBytes(handle: Long): Long
    @JvmStatic external fun nativeRead(handle: Long, address: Long, length: Int): ByteArray?
    @JvmStatic external fun nativeScanMemberEntries(handle: Long): LongArray
    @JvmStatic external fun nativeScanLeague(handle: Long): LongArray
    @JvmStatic external fun nativeFindReferences(handle: Long, targets: LongArray): LongArray
}

/**
 * 只读打开的游戏进程内存。
 *
 * 全堆扫描与按地址读取由本地库完成，本类只负责句柄生命周期与结果转换。
 */
internal class GameMemory private constructor(private val handle: Long) : Closeable {

    /** 单遍扫描覆盖的堆字节数。 */
    val heapBytes: Long = NativeMemory.nativeHeapBytes(handle)

    /** 读取指定长度的小端数据，读不满时返回空。 */
    fun read(address: Long, length: Int): ByteBuffer? {
        if (address <= 0 || length <= 0) return null
        val bytes = NativeMemory.nativeRead(handle, address, length) ?: return null
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    }

    /** 读取一个 8 字节值。 */
    fun long(address: Long): Long? = read(address, 8)?.getLong(0)

    /** 全堆扫描成员条目地址。 */
    fun scanMemberEntries(): List<Long> = NativeMemory.nativeScanMemberEntries(handle).toList()

    /** 一遍全堆扫描，返回（联赛分组对象地址, 战争对象地址）。 */
    fun scanLeague(): Pair<List<Long>, List<Long>> {
        val raw = NativeMemory.nativeScanLeague(handle)
        val groups = raw.first().toInt()
        return raw.slice(1..groups) to raw.drop(1 + groups)
    }

    /** 查找指向目标地址集合的带标记指针，返回（指针所在地址, 目标地址）。 */
    fun findReferences(targets: Collection<Long>): List<Pair<Long, Long>> {
        if (targets.isEmpty()) return emptyList()
        val raw = NativeMemory.nativeFindReferences(handle, targets.toLongArray())
        return List(raw.size / 2) { raw[it * 2] to raw[it * 2 + 1] }
    }

    /** 关闭内存文件并释放本地句柄。 */
    override fun close() = NativeMemory.nativeClose(handle)

    companion object {
        /** 打开指定进程，无权限或读不到堆区域时返回空。 */
        fun open(pid: Int): GameMemory? = NativeMemory.nativeOpen(pid).takeIf { it != 0L }?.let(::GameMemory)
    }
}
