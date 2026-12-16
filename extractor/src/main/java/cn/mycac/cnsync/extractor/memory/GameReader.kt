package cn.mycac.cnsync.extractor.memory

/** 安卓堆指针工具：游戏堆指针的最高字节带 0xB4 标记，读取前需去掉。 */
internal object Pointers {
    private const val TAG_BYTE = 0xB4L
    private const val ADDRESS_MASK = 0x00FF_FFFF_FFFF_FFFFL

    /** 是否为带堆标记的指针。 */
    fun isTagged(value: Long): Boolean = (value ushr 56) == TAG_BYTE

    /** 去掉标记得到实际地址。 */
    fun untag(value: Long): Long = value and ADDRESS_MASK
}

/** 游戏内的玩家或部落编号，内存顺序为 {高位, 低位}。 */
internal data class GameId(val high: Int, val low: Int) {

    /** 换算为游戏显示的标签：值 = 低位 × 256 + 高位，按 14 个标签字符进制展开。 */
    fun toTag(): String {
        var value = low.toLong() * 256 + high
        val out = StringBuilder()
        while (value > 0) {
            out.append(TAG_CHARS[(value % 14).toInt()])
            value /= 14
        }
        return "#" + out.reverse()
    }

    companion object {
        private const val TAG_CHARS = "0289PYLQGRJCUV"
    }
}

/**
 * 读取游戏对象中的编号与字符串。
 *
 * 字符串对象为 {-1, 长度, 内容}，7 字节以内直接内嵌，否则为指向内容的带标记指针。
 * 国服审核未通过的玩家名字会被清空为长度 0，只有玩家名字允许读出空串。
 */
internal class GameReader(private val memory: GameMemory) {

    /** 读取带标记指针指向的编号对象，格式不符时返回空。 */
    fun idAt(pointer: Long): GameId? {
        if (!Pointers.isTagged(pointer)) return null
        val data = memory.read(Pointers.untag(pointer), 8) ?: return null
        val high = data.getInt(0)
        val low = data.getInt(4)
        if (high !in 0..255 || low <= 0) return null
        return GameId(high, low)
    }

    /** 读取带标记指针指向的编号并换算为标签。 */
    fun tagAt(pointer: Long): String? = idAt(pointer)?.toTag()

    /** 读取位于指定地址的字符串对象；allowEmpty 为真时长度 0 返回空串。 */
    fun stringAt(address: Long, allowEmpty: Boolean = false): String? {
        val head = memory.read(address, 16) ?: return null
        if (head.getInt(0) != -1) return null
        val length = head.getInt(4)
        if (allowEmpty && length == 0) return ""
        if (length !in 1..MAX_STRING) return null
        val bytes = if (length <= INLINE_LIMIT) {
            ByteArray(length).also { head.position(8); head.get(it) }
        } else {
            val pointer = head.getLong(8)
            if (!Pointers.isTagged(pointer)) return null
            val body = memory.read(Pointers.untag(pointer), length) ?: return null
            ByteArray(length).also { body.get(it) }
        }
        return String(bytes, Charsets.UTF_8)
    }

    /** 读取带标记指针指向的字符串对象。 */
    fun stringVia(pointer: Long, allowEmpty: Boolean = false): String? =
        if (Pointers.isTagged(pointer)) stringAt(Pointers.untag(pointer), allowEmpty) else null

    /** 读取 {数组指针, 长度, 容量} 形式的列表头，返回元素地址（已去标记）。 */
    fun listVia(pointer: Long, maxSize: Int): List<Long>? {
        if (!Pointers.isTagged(pointer)) return null
        val head = memory.read(Pointers.untag(pointer), 16) ?: return null
        val size = head.getInt(8)
        val capacity = head.getInt(12)
        if (size !in 0..maxSize || capacity < size) return null
        if (size == 0) return emptyList()
        return elements(head.getLong(0), size)
    }

    /** 读取 {起始, 结束, 容量} 三指针形式的向量，返回元素地址（已去标记）。 */
    fun vectorAt(address: Long, maxSize: Int): List<Long>? {
        val head = memory.read(address, 24) ?: return null
        val begin = head.getLong(0)
        val end = head.getLong(8)
        if (begin == 0L && end == 0L) return emptyList()
        if (!Pointers.isTagged(begin) || !Pointers.isTagged(end)) return null
        val bytes = Pointers.untag(end) - Pointers.untag(begin)
        if (bytes < 0 || bytes % 8 != 0L || bytes / 8 > maxSize) return null
        if (bytes == 0L) return emptyList()
        return elements(begin, (bytes / 8).toInt())
    }

    /** 读取指针数组，任一元素不是带标记指针即视为结构异常。 */
    private fun elements(arrayPointer: Long, size: Int): List<Long>? {
        if (!Pointers.isTagged(arrayPointer)) return null
        val data = memory.read(Pointers.untag(arrayPointer), size * 8) ?: return null
        return List(size) { index ->
            val value = data.getLong(index * 8)
            if (!Pointers.isTagged(value)) return null
            Pointers.untag(value)
        }
    }

    companion object {
        private const val MAX_STRING = 200
        private const val INLINE_LIMIT = 7
    }
}
