// 游戏堆只读访问的实现。
#include "heap.h"

#include <fcntl.h>
#include <unistd.h>

#include <cstdio>
#include <cstring>


Heap::Heap(int pid) {
    char path[64];
    snprintf(path, sizeof path, "/proc/%d/mem", pid);
    fd_ = open(path, O_RDONLY | O_CLOEXEC);
    if (fd_ < 0) return;
    snprintf(path, sizeof path, "/proc/%d/maps", pid);
    FILE *maps = fopen(path, "re");
    if (!maps) return;
    char line[512];
    while (fgets(line, sizeof line, maps)) {
        unsigned long start = 0, end = 0;
        char perm[8] = "", name[400] = "";
        if (sscanf(line, "%lx-%lx %7s %*s %*s %*s %399[^\n]", &start, &end, perm, name) < 3) continue;
        if (perm[0] != 'r' || perm[1] != 'w' || !strstr(name, "scudo")) continue;
        regions_.push_back({start, end});
    }
    fclose(maps);
}

Heap::~Heap() {
    if (fd_ >= 0) close(fd_);
}

uint64_t Heap::total_bytes() const {
    uint64_t total = 0;
    for (const Region &region : regions_) total += region.end - region.start;
    return total;
}

bool Heap::read(uint64_t address, void *out, size_t len) const {
    if (address == 0 || len == 0) return false;
    size_t done = 0;
    while (done < len) {
        ssize_t got = pread64(fd_, static_cast<uint8_t *>(out) + done, len - done, static_cast<off64_t>(address + done));
        if (got <= 0) return false;
        done += static_cast<size_t>(got);
    }
    return true;
}
