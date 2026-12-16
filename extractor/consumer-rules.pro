# root 进程通过类名启动提取服务，并经 Binder 调用 AIDL 接口，二者不可被混淆或移除。
-keep class cn.mycac.cnsync.extractor.ExtractorRootService { *; }
-keep class cn.mycac.cnsync.extractor.IExtractor** { *; }
# 本地库按 JNI 命名查找方法，声明类与方法名不可改动。
-keepclasseswithmembernames class cn.mycac.cnsync.extractor.memory.NativeMemory {
    native <methods>;
}
