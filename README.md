# MangaReader

基于 Kotlin Multiplatform + Compose Multiplatform 的漫画 / 小说阅读器，当前目标平台为 iOS 与 Android。iOS 是一等公民，Android 用同一份 Compose UI 作为共享验证端。

## 当前能力

- 本地导入：PDF、CBZ/ZIP、图片集合、TXT。
- 漫画阅读：横向翻页、RTL、韩漫竖滚、双页平铺、缩放、进度记忆。
- 小说阅读：TXT 编码兼容、实时分页、字号/行距/主题、字数百分比进度。
- 阅读体验：历史、书签、常亮、自定义亮度、触感、错误恢复。
- 发现页：Mock 源、Gutendex 公有领域小说源、可配置 OPDS 漫画源。
- M7+：远程来源回链、下载去重、OPDS（Komga/Kavita）Feed URL 配置。

## 构建

当前本机默认 Java 可能不可用，建议显式指定 Homebrew OpenJDK：

```shell
JAVA_HOME=/opt/homebrew/opt/openjdk ./gradlew :composeApp:compileDebugKotlinAndroid :composeApp:compileKotlinIosSimulatorArm64
```

Android Debug 包：

```shell
JAVA_HOME=/opt/homebrew/opt/openjdk ./gradlew :composeApp:assembleDebug
```

iOS 可在 Xcode 打开 `iosApp/iosApp.xcodeproj` 运行；Xcode Run Script 已内置 JDK 查找逻辑。

## OPDS 配置

在 App 的「设置」页填写自建服务的 OPDS Feed URL。常见格式：

- Komga：`https://<host>/opds/v1.2/catalog`
- Kavita：`https://<host>/api/opds/<api-key>`

配置后进入「发现」页切换到 OPDS 源，即可浏览目录、导入漫画包，并在重复导入时直接跳转到已存在的本地书。

## 项目说明

项目结构和阶段目标以 [agent.md](agent.md) 为准。新增模块、路由、schema 或依赖时，需要同步更新该文件。
