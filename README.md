# MangaReader

面向 iOS 和 Android 的漫画与小说阅读器。iOS 使用 Objective-C / UIKit，Android 使用 Compose Multiplatform，两端目前共享 Kotlin 书源、导入和数据库逻辑。

## 当前能力

- 本地导入：PDF、CBZ/ZIP、图片集合、TXT。
- 漫画阅读：横向翻页、RTL、韩漫竖滚、双页平铺、缩放、进度记忆。
- 小说阅读：TXT 编码兼容、实时分页、字号/行距/主题、字数百分比进度。
- 阅读体验：历史、书签、常亮、自定义亮度、触感、错误恢复。
- 发现页：多个在线漫画与小说源、Gutendex 公有领域小说源，以及可配置的 OPDS 漫画源。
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

iOS 在 Xcode 中打开 `iosApp/iosApp.xcodeproj`，运行 `iosApp` scheme 即可体验原生界面和阅读器。最低版本为 iOS 18.2，iOS 26 及以上由系统渲染 Liquid Glass。Debug scheme 可以添加启动参数 `--compose-ui`，用于对照原 Compose 界面和同一份数据。 [iOS 迁移计划](docs/design-ios-native-migration.md)

## OPDS 配置

在 App 的「设置」页填写自建服务的 OPDS Feed URL。常见格式：

- Komga：`https://<host>/opds/v1.2/catalog`
- Kavita：`https://<host>/api/opds/<api-key>`

配置后进入「发现」页切换到 OPDS 源，即可浏览目录、导入漫画包，并在重复导入时直接跳转到已存在的本地书。

## 项目说明

项目结构和阶段目标以 [agent.md](agent.md) 为准。新增模块、路由、schema 或依赖时，需要同步更新该文件。
