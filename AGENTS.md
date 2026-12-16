# 国服同步助手开发约定

- 使用简体中文。此仓库独立管理安卓客户端，禁止带入网站源码、私有工程历史、内部调试桥、设备数据或服务端资料。
- 应用逻辑在 `app/`，数据结构在 `core/model/`，网络和存储在 `core/data/`，设备端读取在 `extractor/`。保持现有分层，功能名称使用“部落战”和“联赛”。
- 版本依赖统一见 `gradle/libs.versions.toml`。调整工具版本时同步核对构建脚本、工作流和 README。使用 JDK 21 和仓库自带的 Gradle 包装脚本。
- 改动后运行 `./gradlew :app:assembleDebug :app:assembleRelease`。不得在源码、日志、构建缓存或附件中保存设备凭证和签名机密。未经授权不得更换正式包名或证书。
- 外部贡献和主分支构建不得读取发布机密。发布环境 `release` 只允许受保护的 `v*` 标签。仅签名步骤可使用 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD`。签名材料另做离线备份。
- 发版时在 `app/build.gradle.kts` 同步更新 `versionName`（显示版本）与递增的 `versionCode`（内部版本号），在 `CHANGELOG.md` 顶部添加对应的二级标题和更新说明。
- 使用 `python3 .github/release.py v主版本.次版本.修订号` 核对正式版本。主分支检查通过并获得维护者明确授权后，才可在对应提交创建并推送同名标签。不得覆盖历史标签。核验发布页附件、文件校验值和签名证书后再宣布发布成功。
- 提交前检查差异、忽略规则和文件内容。交付说明末尾附“更新日志：”，只列实际变化。
