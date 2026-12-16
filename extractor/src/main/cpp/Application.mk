# 云手机为 arm64，只构建 arm64-v8a；使用静态 C++ 运行库避免额外依赖。
APP_ABI := arm64-v8a
APP_PLATFORM := android-26
APP_STL := c++_static
