// 游戏堆只读访问：按地址读取、分块遍历可读写的 scudo 区域。
#pragma once

#include <cstddef>
#include <cstdint>
#include <algorithm>
#include <unistd.h>
#include <vector>

/** 一段可读写的堆区域 [start, end)。 */
struct Region {
    uint64_t start;
    uint64_t end;
};

/**
 * 打开的游戏进程内存。
 *
 * 通过 /proc/<pid>/mem 按位置读取，不写入、不附加调试；析构时关闭文件。
 */
class Heap {
public:
    /** 打开指定进程，失败时 ok() 为假。 */
    explicit Heap(int pid);
    ~Heap();
    Heap(const Heap &) = delete;
    Heap &operator=(const Heap &) = delete;

    /** 是否成功打开内存文件并读到堆区域。 */
    bool ok() const { return fd_ >= 0 && !regions_.empty(); }

    /** 单遍扫描的总字节数。 */
    uint64_t total_bytes() const;

    /** 读满 len 字节，成功返回真。 */
    bool read(uint64_t address, void *out, size_t len) const;

    /** 遍历全部 8 字节对齐位置，visit(地址, 数据) 可读取 window 字节。 */
    template <typename Visit>
    void sweep(size_t window, Visit &&visit) const {
        if (window < 8 || window > kMaxWindow) return;
        std::vector<uint8_t> buffer(kChunk + kMaxWindow);
        for (const Region &region : regions_) {
            for (uint64_t base = region.start; base < region.end; base += kChunk) {
                size_t want = static_cast<size_t>(std::min<uint64_t>(region.end - base, kChunk + window));
                ssize_t got = pread64(fd_, buffer.data(), want, static_cast<off64_t>(base));
                if (got < static_cast<ssize_t>(window)) break;
                size_t last = std::min(static_cast<size_t>(got) - window, kChunk - 8);
                for (size_t offset = 0; offset <= last; offset += 8) visit(base + offset, buffer.data() + offset);
                if (static_cast<size_t>(got) < want) break;
            }
        }
    }

    /** 每块读取 16 MB，另多读一段重叠区以检查跨块对象。 */
    static constexpr size_t kChunk = 16u << 20;
    static constexpr size_t kMaxWindow = 0x100;

private:
    int fd_ = -1;
    std::vector<Region> regions_;
};

/** 堆指针最高字节带 0xB4 标记。 */
inline bool tagged(uint64_t value) { return (value >> 56) == 0xB4; }

/** 去掉标记得到实际地址。 */
inline uint64_t untag(uint64_t value) { return value & 0x00FFFFFFFFFFFFFFULL; }
