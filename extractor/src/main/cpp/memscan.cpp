// 内存扫描的 JNI 入口：只读打开游戏进程，提供按地址读取、三类对象的特征扫描与指针反查。
#include <jni.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <vector>

#include "heap.h"
#include "layout.h"

namespace {

/** 读取 8 字节值。 */
bool read_u64(const Heap &heap, uint64_t address, uint64_t &out) { return heap.read(address, &out, 8); }

/** 带标记指针指向的编号对象是否合法：高位 0～255、低位为正。 */
bool read_id(const Heap &heap, uint64_t pointer, int32_t (&id)[2]) {
    if (!tagged(pointer) || !heap.read(untag(pointer), id, 8)) return false;
    return id[0] >= 0 && id[0] <= 255 && id[1] > 0;
}

/** 位于 address 的字符串对象是否合法：{-1, 长度 1～100}，长度超过 7 时内容为带标记指针；玩家名字允许长度 0。 */
bool string_ok(const Heap &heap, uint64_t address, bool allow_empty = false) {
    int32_t head[2];
    if (!heap.read(address, head, 8) || head[0] != -1 || head[1] < (allow_empty ? 0 : 1) || head[1] > 100) return false;
    if (head[1] <= 7) return true;
    uint64_t body = 0;
    uint8_t probe = 0;
    return read_u64(heap, address + 8, body) && tagged(body) && heap.read(untag(body), &probe, 1);
}

/** 读取对齐位置上的 int32 与 uint64。 */
inline int32_t i32(const uint8_t *data, int offset) {
    int32_t value;
    memcpy(&value, data + offset, 4);
    return value;
}

inline uint64_t u64(const uint8_t *data, int offset) {
    uint64_t value;
    memcpy(&value, data + offset, 8);
    return value;
}

/** 成员条目特征：两个相同编号指针、名字指针、合法职位、经验等级与大本营等级。 */
bool member_entry(const Heap &heap, const uint8_t *data) {
    using namespace layout::member_entry;
    uint64_t id = u64(data, kId), copy = u64(data, kIdCopy), name = u64(data, kName);
    if (!tagged(id) || !tagged(copy) || !tagged(name)) return false;
    int32_t role = i32(data, kRole), exp = i32(data, kExpLevel), town_hall = i32(data, kTownHallMinusOne) + 1;
    if (role < 1 || role > 4 || exp < 1 || exp > 600 || town_hall < 1 || town_hall > 20) return false;
    int32_t a[2], b[2];
    if (!read_id(heap, id, a) || !read_id(heap, copy, b) || a[0] != b[0] || a[1] != b[1]) return false;
    return string_ok(heap, untag(name), true);
}

/** 联赛分组特征：8 个带标记指针，部落向量 2～8 项，汇总向量 n×(n−1)/2 项，本方部落在部落向量中。 */
bool league_group(const Heap &heap, const uint8_t *data) {
    using namespace layout::group;
    for (int index = 0; index < 8; ++index) {
        if (!tagged(u64(data, index * 8))) return false;
    }
    uint64_t clan_begin = untag(u64(data, kClans)), clan_end = untag(u64(data, kClans + 8)), clan_cap = untag(u64(data, kClans + 16));
    uint64_t sum_begin = untag(u64(data, kSummaries)), sum_end = untag(u64(data, kSummaries + 8)), sum_cap = untag(u64(data, kSummaries + 16));
    if (clan_end < clan_begin || clan_cap < clan_end || sum_end < sum_begin || sum_cap < sum_end) return false;
    if ((clan_end - clan_begin) % 8 || (sum_end - sum_begin) % 8) return false;
    uint64_t clans = (clan_end - clan_begin) / 8;
    if (clans < 2 || clans > 8 || (sum_end - sum_begin) / 8 != clans * (clans - 1) / 2) return false;
    uint64_t elements[8];
    if (!heap.read(clan_begin, elements, clans * 8)) return false;
    uint64_t own = untag(u64(data, kOwnClan));
    return std::any_of(elements, elements + clans, [own](uint64_t value) { return untag(value) == own; });
}

/** 战争一方特征：部落信息含合法编号与名称，参战名单为带标记指针。 */
bool war_side(const Heap &heap, uint64_t side) {
    using namespace layout::war;
    uint64_t info = 0, members = 0, id_pointer = 0;
    if (!read_u64(heap, side + kSideInfo, info) || !read_u64(heap, side + kSideMembers, members)) return false;
    if (!tagged(info) || !tagged(members) || !read_u64(heap, untag(info), id_pointer)) return false;
    int32_t id[2];
    return read_id(heap, id_pointer, id) && string_ok(heap, untag(info) + kInfoName);
}

/** 战争对象特征：合法状态与时间，双方均符合战争一方特征。 */
bool war_object(const Heap &heap, const uint8_t *data) {
    using namespace layout::war;
    int32_t state = i32(data, kState);
    uint32_t time = static_cast<uint32_t>(i32(data, kTime));
    if (state < 1 || state > 10 || time < 1600000000u || time > 2200000000u) return false;
    uint64_t a = u64(data, kSideA), b = u64(data, kSideB);
    return tagged(a) && tagged(b) && war_side(heap, untag(a)) && war_side(heap, untag(b));
}

/** 把地址列表转为 Java long 数组。 */
jlongArray to_java(JNIEnv *env, const std::vector<uint64_t> &values) {
    jlongArray array = env->NewLongArray(static_cast<jsize>(values.size()));
    if (array && !values.empty()) {
        env->SetLongArrayRegion(array, 0, static_cast<jsize>(values.size()), reinterpret_cast<const jlong *>(values.data()));
    }
    return array;
}

Heap *from_handle(jlong handle) { return reinterpret_cast<Heap *>(handle); }

}  // namespace

extern "C" {

/** 打开游戏进程内存，失败返回 0。 */
JNIEXPORT jlong JNICALL Java_cn_mycac_cnsync_extractor_memory_NativeMemory_nativeOpen(JNIEnv *, jclass, jint pid) {
    auto *heap = new Heap(pid);
    if (!heap->ok()) {
        delete heap;
        return 0;
    }
    return reinterpret_cast<jlong>(heap);
}

/** 关闭内存文件并释放句柄。 */
JNIEXPORT void JNICALL Java_cn_mycac_cnsync_extractor_memory_NativeMemory_nativeClose(JNIEnv *, jclass, jlong handle) {
    delete from_handle(handle);
}

/** 单遍扫描的总字节数。 */
JNIEXPORT jlong JNICALL Java_cn_mycac_cnsync_extractor_memory_NativeMemory_nativeHeapBytes(JNIEnv *, jclass, jlong handle) {
    return static_cast<jlong>(from_handle(handle)->total_bytes());
}

/** 按地址读取 length 字节，读不满返回 null。 */
JNIEXPORT jbyteArray JNICALL Java_cn_mycac_cnsync_extractor_memory_NativeMemory_nativeRead(
    JNIEnv *env, jclass, jlong handle, jlong address, jint length) {
    if (length <= 0 || length > (1 << 20)) return nullptr;
    std::vector<uint8_t> buffer(static_cast<size_t>(length));
    if (!from_handle(handle)->read(static_cast<uint64_t>(address), buffer.data(), buffer.size())) return nullptr;
    jbyteArray array = env->NewByteArray(length);
    if (array) env->SetByteArrayRegion(array, 0, length, reinterpret_cast<const jbyte *>(buffer.data()));
    return array;
}

/** 全堆扫描成员条目，返回条目地址。 */
JNIEXPORT jlongArray JNICALL Java_cn_mycac_cnsync_extractor_memory_NativeMemory_nativeScanMemberEntries(
    JNIEnv *env, jclass, jlong handle) {
    const Heap &heap = *from_handle(handle);
    std::vector<uint64_t> found;
    heap.sweep(layout::member_entry::kSize, [&](uint64_t address, const uint8_t *data) {
        if (member_entry(heap, data)) found.push_back(address);
    });
    return to_java(env, found);
}

/** 一遍全堆扫描联赛分组与战争对象，返回 [分组数, 分组地址…, 战争对象地址…]。 */
JNIEXPORT jlongArray JNICALL Java_cn_mycac_cnsync_extractor_memory_NativeMemory_nativeScanLeague(
    JNIEnv *env, jclass, jlong handle) {
    const Heap &heap = *from_handle(handle);
    std::vector<uint64_t> groups, wars;
    size_t window = std::max(layout::group::kSize, layout::war::kSize);
    heap.sweep(window, [&](uint64_t address, const uint8_t *data) {
        if (league_group(heap, data)) groups.push_back(address);
        if (war_object(heap, data)) wars.push_back(address);
    });
    std::vector<uint64_t> out;
    out.reserve(1 + groups.size() + wars.size());
    out.push_back(groups.size());
    out.insert(out.end(), groups.begin(), groups.end());
    out.insert(out.end(), wars.begin(), wars.end());
    return to_java(env, out);
}

/** 查找指向目标地址集合的带标记指针，返回扁平的 [指针所在地址, 目标地址, …]。 */
JNIEXPORT jlongArray JNICALL Java_cn_mycac_cnsync_extractor_memory_NativeMemory_nativeFindReferences(
    JNIEnv *env, jclass, jlong handle, jlongArray targets) {
    const Heap &heap = *from_handle(handle);
    jsize count = env->GetArrayLength(targets);
    std::vector<uint64_t> sorted(static_cast<size_t>(count));
    env->GetLongArrayRegion(targets, 0, count, reinterpret_cast<jlong *>(sorted.data()));
    std::sort(sorted.begin(), sorted.end());
    sorted.erase(std::unique(sorted.begin(), sorted.end()), sorted.end());
    std::vector<uint64_t> hits;
    if (!sorted.empty()) {
        uint64_t low = sorted.front(), high = sorted.back();
        heap.sweep(8, [&](uint64_t address, const uint8_t *data) {
            uint64_t value = u64(data, 0);
            if (!tagged(value)) return;
            uint64_t target = untag(value);
            if (target < low || target > high || !std::binary_search(sorted.begin(), sorted.end(), target)) return;
            hits.push_back(address);
            hits.push_back(target);
        });
    }
    return to_java(env, hits);
}

}  // extern "C"
