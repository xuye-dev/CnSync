// 全堆扫描使用的特征偏移，与 Kotlin 端 GameLayout.kt 的同名对象一一对应；修改时两处同步。
#pragma once

#include <cstdint>

namespace layout {

// 成员条目：两个相同的编号指针、名字指针，+0x18 职位、+0x1c 经验等级、+0x48 大本营等级减 1。
namespace member_entry {
constexpr int kId = 0x00;
constexpr int kIdCopy = 0x08;
constexpr int kName = 0x10;
constexpr int kRole = 0x18;
constexpr int kExpLevel = 0x1c;
constexpr int kTownHallMinusOne = 0x48;
constexpr int kSize = 0x50;
}  // namespace member_entry

// 联赛分组对象：+0x00 头部，+0x08 部落向量，+0x20 本方部落，+0x28 每场汇总向量。
namespace group {
constexpr int kClans = 0x08;
constexpr int kOwnClan = 0x20;
constexpr int kSummaries = 0x28;
constexpr int kSize = 0x40;
}  // namespace group

// 战争对象：+0x08 状态，+0x0c 时间，+0x20、+0x28 双方；每方 +0x38 部落信息、+0x40 参战名单。
namespace war {
constexpr int kState = 0x08;
constexpr int kTime = 0x0c;
constexpr int kSideA = 0x20;
constexpr int kSideB = 0x28;
constexpr int kSize = 0x60;
constexpr int kSideInfo = 0x38;
constexpr int kSideMembers = 0x40;
constexpr int kInfoName = 0x08;
}  // namespace war

}  // namespace layout
