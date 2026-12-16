# 内存扫描本地库：在 root 提取进程中以只读方式扫描国服游戏堆。
LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := memscan
LOCAL_SRC_FILES := memscan.cpp heap.cpp
LOCAL_CPPFLAGS := -std=c++20 -O2 -Wall -Wextra -fvisibility=hidden
LOCAL_LDLIBS := -llog
include $(BUILD_SHARED_LIBRARY)
