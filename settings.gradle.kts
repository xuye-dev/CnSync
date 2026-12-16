// 国服同步助手工程：应用壳、数据模型、数据层与 root 提取四个模块。
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // libsu 只发布在 JitPack，限定分组避免其他依赖误从此处解析。
        maven("https://jitpack.io") {
            content { includeGroup("com.github.topjohnwu.libsu") }
        }
    }
}

rootProject.name = "CnSync"
include(":app", ":core:model", ":core:data", ":extractor")
