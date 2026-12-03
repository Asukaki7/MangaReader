# MangaReader 原生 iOS 迁移计划

## 迁移目标

- 用 Objective-C 和 UIKit 实现 iOS 启动、导航、书架、发现、历史、设置、导入和阅读器。让系统负责标签栏、导航栏、菜单、表单、搜索和过渡动画。
- 保留当前最低系统版本 iOS 18.2。iOS/iPadOS 26 及以上使用系统 Liquid Glass，iOS 18.2 沿用该系统版本的 UIKit 外观。iPad 根据窗口尺寸适配标签栏和侧边栏。
- 按功能迁移，先复用经过验证的 Room、书源和文件业务，最后让 iOS target 脱离 Compose、Kotlin/Native 和 Gradle。Android 继续使用 KMP 与 Compose，并保持现有功能和测试。
- 以同一 App 的覆盖升级作为发布路径。已有藏书、阅读位置、书签、历史、本地文件、缓存和设置继续可用。

## 现状与方案

iOS 旧入口是 `iOSApp.swift → ContentView.swift → ComposeUIViewController → RootNav`。书架、发现、历史、设置、下载和两个阅读器都由 Compose 渲染。平台层已经使用 iOS 的文件选择器、Core Graphics PDF 渲染、WKWebView 和设备控制 API，但导航与控件在 Compose 中绘制。数据库当前是 Room Schema 2，iOS 将其保存在 `Documents/reader.db`，导入内容与偏好由 FileVault 保存在 `Documents/books`。

分两次切换职责。第一次让 UIKit 管理体验，保留 Kotlin 作为唯一数据写入方。第二次在 native UI 功能验收后迁移业务和存储，再移除 iOS 对 Kotlin 的构建依赖。这样可以用同一批数据分别验证交互变化和存储变化，也能在任一阶段单独回退。

```mermaid
flowchart LR
    subgraph A[过渡阶段]
        UI[Objective-C UIKit 页面] --> Bridge[面向 Objective-C 的 iOS 接口]
        Legacy[尚待迁移的 Compose 页面] --> Repo[共享 Repository]
        Bridge --> Repo
        Repo --> Data[(Room 与现有文件)]
    end
    subgraph B[最终阶段]
        Native[Objective-C UIKit 页面] --> Service[原生 Objective-C 服务]
        Service --> NativeData[(兼容的 SQLite 与现有文件)]
        Android[Android Compose] --> KMP[KMP Repository]
    end
```

### 过渡接口

- `NativeReaderBridge` 为 UIKit 提供书架、历史、文件导入和本地封面地址。发现、设置、离线下载和两类阅读会话各自使用可释放的接口。UIKit 在主线程接收状态，页面销毁时取消观察并清理会话。
- `MRBookFileBackend` 用 Objective-C 与 Foundation 执行书库文件的原子写入、读取、列目录与删除。宿主启动时注册到 FileVault，继续使用 `Documents/books` 下的旧版目录和字节格式。
- Room、入库编排、远程书源、授权和下载业务仍复用 Kotlin。UIKit 向现有 API 提交书籍、章节和进度，业务 ID 和 Schema 保持兼容。

## 实施阶段

| 阶段 | 交付 | 进入下一阶段的条件 |
| --- | --- | --- |
| 0 · 基线 | 固定 main 基线，记录各书源和文件格式、现有构建配置、真实使用路径以及测试样本。建立含旧数据的模拟器升级样本。 | 旧版可构建，升级样本覆盖本地内容、远程章节、历史、书签、下载、偏好与登录。 |
| 1 · 原生入口和首批页面 | 将 Swift 宿主替换为 Objective-C 的 `UIApplicationDelegate` 和 `UIWindowSceneDelegate`。用 `UITabBarController`、`UITab` 和 `UINavigationController` 建立书架、发现、历史和设置入口。迁移书架网格、封面、按书名搜索、单文件导入、阅读历史与跳转。发现、设置、离线下载、书架管理及阅读器由过渡页面交付。 | 普通 iPhone 和 iPad 模拟器通过无签名构建与启动，导航、旧数据读取、导入、打开阅读器和正常退出通过。旧页面入口可用于同容器数据对照。 |
| 2 · 原生发现、设置和剩余书架功能 | 使用 `UISearchController`、系统菜单、`UICollectionView` 和 `UISheetPresentationController` 完成源切换、搜索、分页、排序和作品详情。设置与离线下载采用原生列表。补齐 `PHPicker` 多图导入、上下文菜单、删除、手动追更和按章缓存。 | Mock、Gutendex、SF 轻小说、青文、CopyManga、漫蛙、VomicMh、包子漫画与 OPDS 的可用功能通过对照。支持授权的源验证登录、过期、取消及重试。缓存进度、下载去重、部分失败和退出后再进入与基线一致。 |
| 3 · 原生漫画阅读器 | 本地 PDF 接入 PDFKit，CBZ/图片/远程漫画通过统一页面模型进入原生阅读器。用 `UIScrollView` 和 `UICollectionView` 处理缩放、分页、竖滚、RTL 和双页；用系统工具条承载章节、页码、书签、亮度和常亮。远程解码用 ImageIO，保留按需加载、离线优先、预取和缓存去重。 | 长章、跨章、断网、离线、授权失效和清单刷新均可恢复。旋转、双页及后台退回时阅读位置可恢复。用同一套样本对照首图延迟和峰值内存。 |
| 4 · 原生小说阅读器 | 用 TextKit 建立排版，支持本地 TXT 和章节化来源、字体、行距、主题、目录和书签。分页重算沿用字符偏移定位，后台退回和退出时保存会话。同步覆盖当前已发布格式的真实行为。 | 验证 GB18030、UTF 编码、长章、旋转、动态字体和不同窗口宽度下的进度一致性。EPUB 现有路径须先对照当前实际支持范围。 |
| 5 · 原生数据和书源 | 实现 Objective-C 导入、书库和阅读会话、书源/授权、时间与设备控制、缓存/追更和偏好服务。使用 `sqlite3`、`NSFileManager`、`NSURLSession`、PDFKit、ImageIO 与 WebKit。先用固定契约样本对照原 Kotlin 实现，再切换唯一数据写入方。移除过渡 Compose 页面、`ComposeApp` framework 接入和 iOS 构建的 Gradle 脚本。 | 弱网、授权、文件损坏、取消、系统杀进程后重启和数据升级通过；无 JDK 环境可构建 iOS，链接产物无 Kotlin/Compose。Android 独立回归通过。 |
| 6 · 发布准备 | 验证真机性能、iPad 不同窗口尺寸、系统辅助功能与旧版升级，执行签名归档和内测。将发布开关与数据兼容门槛纳入回滚流程。 | 使用旧版本数据覆盖升级，下载、历史、书签和阅读位置可复验。以真实可安装产物完成回滚演练后再决定发布。 |

默认 iOS 入口已使用 UIKit 承载阶段 1 至 4 的界面。书架「导入」菜单支持文件和照片，书籍长按菜单承载删除、查更新与按章缓存。漫画使用 ImageIO 和 PDFKit，小说使用 TextKit。阶段 5 已切换文件存储操作，SQLite 写入和书源服务继续保持 Kotlin 所有权。Debug scheme 可用 `--compose-ui` 启动旧界面做同容器对照。

### 原生体验规则

- 使用 Apple SDK 构建，导航栏、标签栏、菜单和搜索采用 UIKit 默认材质。正文、书封和列表使用语义化系统颜色。自定义阅读控制只有系统工具条无法表达时才使用 `UIGlassEffect`，并受可用性检查保护。 [Apple Liquid Glass 接入指南](https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass) · [Apple UIKit 设计与实现](https://developer.apple.com/videos/play/wwdc2025/284/)
- 书架按可用窗口宽度和动态字体决定列数。覆盖普通 iPhone、横屏、iPad 紧凑窗口与侧边栏、深色模式、放大字体、VoiceOver、降低透明度和减少动态效果。
- 阅读内容视为主层。导航、目录与操作通过系统栏和菜单出现。翻页、缩放、滚动和返回手势保证可访问，也需要验证彼此的优先级。

### 覆盖升级与回退

1. 保留现有 bundle identifier、签名团队和应用数据容器。旧 SwiftUI 版可能留下系统 Scene 会话，由新 App 在应用 Scene 连接时接管。首批阶段无需移动数据库和文件，Room 执行原有 Schema 1 → 2 迁移。 [Apple UIScene 连接通知](https://developer.apple.com/documentation/uikit/uiscene/willconnectnotification)
2. 用脱敏样本固化五张表和路径契约。样本包含 `books`、`chapters`、`progress`、`bookmarks` 和 `reading_history` 的数据，以及 Room 标识、索引、约束、WAL、时间戳和源书 ID。覆盖文件目录、偏好 JSON、离线下载索引、远程清单和登录凭据；凭据不进入日志或测试仓库。
3. 数据层切换前，在副本上验证原生实现可读取 Schema 1 与 2。写入阶段以 v2 现有表与文件格式为兼容基线，精确对齐外键、事务、级联、错误语义和并发。对旧库做一致性快照时使用 SQLite 备份 API 或确认 WAL 已完成 checkpoint；文件目录中的 JSON 更新采用原子替换。
4. 书籍导入与缓存落地使用可重入流程，校验索引和文件提交顺序，失败和重启后可修复。显式离线下载优先保留并验证，临时图片缓存可在确认没有索引依赖后重建。
5. 正式切换前保留可发布的上一版 UI 及数据路径，通过构建开关或修复发布回退。用更高构建号重新发布上一个数据兼容版本，并在样本上验证回退后读取阶段内新增数据。待回滚窗口结束再考虑清理兼容代码。

## 验证与完成标准

| 范围 | 核验内容 |
| --- | --- |
| 工程 | `git diff --check`、`:composeApp:testDebugUnitTest`、`:composeApp:compileKotlinIosSimulatorArm64`、`iosApp` shared scheme 无签名 Simulator 构建。移除 Kotlin 后以 Xcode 原生测试和 Android 验证代替 iOS Kotlin 检查。 |
| 兼容 | 同容器覆盖安装、空库、Schema 1 和 2、已有设置重复启动、读取与新增混合场景。核对记录数量、书籍及章节 ID、阅读位置、书签、历史和离线重开。 |
| 体验 | 普通 iPhone、iPad 分栏、iOS 18.2 和带 Liquid Glass 的系统、深浅色、超大字体、VoiceOver、横竖屏。阅读器阶段增加断网、慢网、授权、后台和大文件。 |
| 性能 | 固定设备和样本记录冷启动、书架首屏、漫画首图、翻页掉帧与峰值内存。用同机实测结果设定正式发布阈值。 |
| 发布 | 使用正式 bundle identifier 的上一版覆盖升级，进行签名归档、真机冒烟和可回退性验证。 |

代码入口可从 [Objective-C 界面](../iosApp/iosApp/Native)、[iOS 迁移桥接层](../composeApp/src/iosMain/kotlin/app/reader/nativeui) 和 [Room Schema](../composeApp/schemas/app.reader.data.db.ReaderDatabase) 追溯。

### 阶段 1 实测

- Xcode 27.2 的 `iosApp` shared scheme 无签名构建通过。iPhone 18 Pro 与 iPad Pro 13 英寸的 iOS/iPadOS 27.2 模拟器均已启动并显示系统工具栏和标签栏。
- iPhone 上覆盖安装从 `main` 构建的旧 SwiftUI / Compose 版本。新版恢复现有 Scene、读出 Schema 2 中的样本藏书、进度和书签，书架搜索后打开并退出阅读器，历史写回原数据库。Debug Compose 入口复验能读取同一份藏书。
- iPhone 上从系统「文件」选择 TXT 并导入，书架实时出现新增作品。Kotlin iOS Simulator 编译与 Android/KMP 的 80 个单测通过。
- iOS 18.2、Schema 1 升级样本、真实远程源与离线缓存、签名产物和真机仍需按上方矩阵验收。

### 阶段 2 至 5 实测

- iPhone 18 Pro 模拟器通过原生设置、OPDS 配置与持久化、分页、搜索、排序、详情和 CBZ 导入。系统照片选择器可批量导入，书库使用原生文件读写。
- 漫画原生界面验证翻页、书签、书架实时进度和重新打开定位；PDF 样本从系统文件导入并用 PDFKit 显示；TextKit 小说通过内容显示、翻页、字号重排和阅读历史检查。
- 使用独立测试容器，从版本库内的 Room Schema 1 创建含藏书、进度、书签、历史和 TXT 的样本。启动后验证 Schema 2 标识、数据记录和旧页码。旧缓存样本覆盖漫画直接读取、长按选择章节、新增离线索引和下载管理列表。
- `git diff --check`、Android/KMP 80 个单测、Kotlin iOS Simulator 编译和共享 scheme 无签名构建通过。后续仍需验证真实书源授权和弱网、完整阅读模式矩阵、iOS 18.2、签名包及真机。
