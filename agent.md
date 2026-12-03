# Reader · Agent Memory

> 本文件是项目的「架构北极星」。当上下文打满或新成员（含 AI Agent）介入时，先读这里。
> 任何 PR 涉及【新增模块 / 新增 expect / 改变路由 / 改变表结构 / 引入新依赖】必须同步更新对应小节。

最近更新：默认 iOS 界面已完成 UIKit 切换，书库文件操作已接入 Objective-C。

## iOS 原生化分支

- `iosApp/iosApp/Native/` 由 Objective-C 管理 UIKit Scene、标签、书架、发现、历史、设置、下载和漫画／小说阅读器。漫画正文使用 ImageIO / PDFKit，小说用 TextKit 排版，位置信息以 UTF-16 字符偏移在 iOS 屏幕尺寸变化时恢复。
- `composeApp/src/iosMain/kotlin/app/reader/nativeui/` 提供页面状态、可取消观察及现有读写操作。Room 继续管理 `Documents/reader.db`，书源、授权、导入编排、下载和阅读进度仍复用共享逻辑。原生小说保存自己的分页锚点，Room 中的阅读位置和历史仍能由旧入口读取。
- `MRBookFileBackend` 执行 UIKit 宿主的书库文件读写，沿用 `Documents/books` 和原数据格式。文件访问由 Kotlin IO dispatcher 调度，使用 Foundation 原子写入，并检查相对路径是否留在书库。
- Android 使用原有 Compose 导航。iOS 最低版本仍为 18.2，iOS 26 及以上的系统标签栏和工具栏使用 Liquid Glass。完整阶段状态、数据兼容与发布门槛见 [原生 iOS 迁移计划](docs/design-ios-native-migration.md)。

---

## 1. 项目愿景与范围

- 一款基于 Kotlin Multiplatform + Compose Multiplatform 的**漫画 / 小说 / 视频**三合一阅读器。
- **iOS 一等公民**，在迁移分支逐步使用 Objective-C / UIKit。Android 继续使用 Compose UI。
- 当前阶段：**先做漫画与小说**；视频/动漫播放（M9）远期。
- 资源来源：**MVP 仅本地导入**（PDF / `.cbz/.zip` / 图片夹 / `.txt` / `.epub`）；远程刮削留作插件化接口预留，由 M6/M7 接入。

支持平台矩阵：

| Platform | Status | Build target |
|---|---|---|
| iOS (arm64 / sim-arm64) | First-class | `iosApp` shared scheme |
| Android | Secondary | `:composeApp:assembleDebug` |
| Desktop / Web | 不在范围内 | — |

## 2. 技术栈与版本

| 领域 | 技术 | 版本 | 说明 |
|---|---|---|---|
| 语言 | Kotlin Multiplatform | 2.3.20 | K2 编译器 |
| UI | Compose Multiplatform | 1.10.3 | Material 3 |
| Material3 | `org.jetbrains.compose.material3` | 1.10.0-alpha05 | 多平台版本 |
| 导航 | `org.jetbrains.androidx.navigation:navigation-compose` | 2.9.2 | KMP |
| DI | Koin | 4.2.0 | M0 引入，M1 启用 |
| 协程 | kotlinx-coroutines | 1.10.2 | |
| 序列化 | kotlinx-serialization-json | 1.10.0 | |
| 图片 | Coil 3 | 3.0.4 | KMP |
| 持久化 | Room KMP | 2.7.1 | M1 落地，KSP 2.3.7 |
| SQLite | SQLite Bundled | 2.5.0 | Room 底层引擎 |
| 网络 | Ktor Client | 3.4.2 | M7 落地（Android OkHttp / iOS Darwin 引擎，引擎走平台依赖自动发现） |
| 网络测试 | Ktor MockEngine | 3.4.2 | commonTest 覆盖远程源下载边界 |
| 协程测试 | kotlinx-coroutines-test | 1.10.2 | commonTest 使用 `runTest` 验证 suspend 下载逻辑 |
| 远程图片 | Coil 3 + coil-network-ktor3 / Ktor + FileVault | 3.0.4 / 3.4.2 | 封面走 Coil；远程漫画正文图片 M8 走自建缓存、预取与并发去重 |
| 压缩包 | okio + 自实现 ZIP | — | M1 落地 |
| EPUB | 自实现轻量解析（计划） | — | M1 引入 |
| AGP | Android Gradle Plugin | 8.11.2 | compileSdk 36 |

依赖统一通过 `gradle/libs.versions.toml` 管理，新增依赖务必登记到 `[versions]` 与 `[libraries]`。

## 3. 目录与模块图

```
composeApp/src/
├─ commonMain/kotlin/app/reader/
│  ├─ MangaReaderApp.kt           # Compose 根入口（主题 + 导航宿主）
│  ├─ core/                       # 通用工具 / 平台 expect
│  │   ├─ Platform.kt             # expect Platform / currentPlatform()
│  │   ├─ DocumentPicker.kt       # expect 文件选择器（单文件 + 多文件）
│  │   ├─ FileVault.kt            # expect 文件存储
│  │   ├─ PdfRenderer.kt          # expect PDF 渲染
│  │   ├─ NovelTextDecoder.kt     # expect TXT 编码探测与解码
│  │   ├─ ReaderDeviceController.kt # expect 阅读器常亮/亮度/Haptics
│  │   ├─ CopyMangaAuth.kt        # expect CopyManga 官方 WebView 授权入口
│  │   └─ network/HttpClientFactory.kt # buildHttpClient（Ktor，M7，引擎自动发现）
│  ├─ designsystem/               # 主题、色板、字体、组件库
│  │   ├─ Theme.kt
│  │   ├─ Color.kt
│  │   ├─ Type.kt
│  │   ├─ BriefSnackbarEffect.kt  # 缓存加入/删除等轻操作的 1.4 秒短反馈
│  │   └─ CoverCard.kt            # 书架/发现页共用封面网格卡片骨架
│  ├─ navigation/                 # NavHost、路由、底栏
│  │   ├─ Routes.kt
│  │   └─ RootNav.kt
│  ├─ data/
│  │   ├─ db/
│  │   │   ├─ ReaderDatabase.kt   # Room 数据库定义
│  │   │   ├─ DatabaseBuilder.kt  # expect 数据库构建器
│  │   │   ├─ DatabaseMigrations.kt # Room 1→2 来源字段迁移
│  │   │   ├─ dao/                # BookDao, ChapterDao, ProgressDao, BookmarkDao, ReadingHistoryDao
│  │   │   └─ entity/             # BookEntity, ChapterEntity, ProgressEntity, BookmarkEntity, ReadingHistoryEntity
│  │   ├─ importer/               # 导入流水线
│  │   │   ├─ BookImporter.kt     # 统一接口 + ImportResult
│  │   │   ├─ ImportOrchestrator.kt # 编排器（单文件 + 批量图片）
│  │   │   ├─ PdfImporter.kt
│  │   │   ├─ CbzImporter.kt
│  │   │   ├─ ImageFolderImporter.kt # 单图 + 多图批量导入
│  │   │   ├─ TxtImporter.kt
│  │   │   └─ BitmapEncoder.kt    # expect 位图编码
│  │   ├─ repository/
│  │   │   ├─ JsonPreferencesRepository.kt # FileVault JSON 偏好仓库泛型基类
│  │   │   ├─ BookRepository.kt
│  │   │   ├─ RemoteMangaDownloadRepository.kt # 应用级后台下载、任务状态、完整章节索引与按章/整本删除
│  │   │   ├─ RemoteMangaUpdateRepository.kt # 书架首帧后轻量探测、更新备注持久化与重复探测去重
│  │   │   ├─ MangaReaderPreferencesRepository.kt # 漫画阅读模式偏好
│  │   │   ├─ NovelReaderPreferencesRepository.kt # 小说排版偏好
│  │   │   ├─ OpdsPreferencesRepository.kt # OPDS Feed URL 配置
│  │   │   ├─ ReadingExperienceRepository.kt # 历史与书签体验聚合
│  │   │   └─ ReaderDeviceControlsRepository.kt # 阅读器常亮/亮度偏好（漫画小说共享、持久化）
│  │   └─ source/                  # 书源插件化（M6 骨架 / M7 远程源）
│  │       ├─ BookSource.kt        # 统一书源接口 + 分页/远程漫画/授权/排行/轻量追更能力 + SourceCapability
│  │       ├─ RemoteMangaImageLoader.kt # 远程漫画图片 Ktor 下载 + 内存 LRU + FileVault 磁盘缓存 + 同页并发去重
│  │       ├─ RemoteMangaManifestRepository.kt # 远程漫画章节图片列表 FileVault JSON 缓存
│  │       ├─ SourceRegistry.kt    # 书源注册中心
│  │       ├─ SourceImporter.kt    # 源内容 → ImportOrchestrator 落地 + 来源去重
│  │       └─ remote/              # GutendexSource / SfacgSource / ChingWinSource / CopyMangaSource / ManwaYuSource / VomicMhSource / BaoziManhuaSource / OpdsSource（M7/M7+ 远程源）
│  ├─ di/                         # Koin 模块
│  │   ├─ AppModule.kt
│  │   ├─ DatabaseModule.kt
│  │   ├─ ImportModule.kt
│  │   ├─ NetworkModule.kt         # M7 全局 HttpClient
│  │   ├─ RepositoryModule.kt
│  │   ├─ SourceModule.kt          # 书源/注册中心/导入器（Gutendex、SF、漫蛙2、vomic漫+、包子漫画+、青文/CopyManga 正版入口与 OPDS）
│  │   └─ ViewModelModule.kt
│  ├─ domain/
│  │   └─ model/                  # Book, BookType, Chapter, ReadingProgress, MangaReadingMode, NovelReaderTheme, SourceBook/SourceKind/CoverRef
│  └─ feature/
│      ├─ library/                # 书架
│      │   ├─ LibraryScreen.kt    # FAB 导入菜单 + 后台缓存图标 + 新章节备注
│      │   ├─ LibraryViewModel.kt
│      │   └─ component/BookCoverCard.kt
│      ├─ discovery/              # 发现（M6）
│      │   ├─ DiscoveryScreen.kt  # 源切换 + 搜索 + 源站排行/书名排序 + 目录网格 + 详情底部弹层导入
│      │   ├─ DiscoveryViewModel.kt
│      │   └─ component/
│      │       ├─ SourceBookCard.kt # 发现页书目卡片（复用 CoverCard）
│      │       └─ SourceCover.kt    # 封面渲染：远程图(Coil) / 打包图(decodeToImageBitmap) / 首字 monogram 兜底
│      ├─ history/                # 历史
│      │   ├─ HistoryScreen.kt    # 最近阅读列表
│      │   └─ HistoryViewModel.kt # 历史流与打开类型判断
│      ├─ settings/               # 设置与离线下载管理
│      │   ├─ SettingsScreen.kt
│      │   ├─ OfflineDownloadsScreen.kt
│      │   └─ OfflineDownloadsViewModel.kt
│      ├─ settings/               # 设置
│      │   ├─ SettingsScreen.kt    # 全局阅读偏好 + OPDS 配置入口
│      │   └─ SettingsViewModel.kt # 漫画/小说默认阅读偏好、OPDS 配置持久化
│      └─ reader/
│         ├─ component/
│         │   ├─ CompactReaderSlider.kt # 阅读器沉浸式蒙层紧凑滑块
│         │   ├─ ReadingDeviceControls.kt # 常亮与亮度控制
│         │   └─ ReaderRecoveryState.kt   # 阅读器错误/空内容恢复状态
│         ├─ manga/               # 漫画阅读器（M2/M3/M7++）
│         │   ├─ MangaReaderScreen.kt    # 横翻 / 韩漫竖滚 / 双页平铺 + 章节目录 + 沉浸式阅读
│         │   ├─ MangaReaderViewModel.kt # 页面/章节加载 / 进度持久化 / PDF 渲染 / 模式偏好
│         │   └─ component/
│         │       ├─ ZoomableImage.kt    # 双指缩放 + 双击切换 + 平移
│         │       └─ ReaderChrome.kt     # 顶栏/底栏 + AnimatedVisibility
│         └─ novel/               # 小说阅读器（M4）
│             ├─ NovelReaderScreen.kt    # 视口分页 + 翻页 + 阅读控制栏
│             └─ NovelReaderViewModel.kt # TXT 加载 / 进度持久化 / 排版偏好
├─ androidMain/kotlin/app/reader/
│  ├─ MainActivity.kt
│  └─ core/                       # Platform, DocumentPicker, FileVault, PdfRenderer, CopyMangaAuth actual
│  └─ data/                       # DatabaseBuilder, BitmapEncoder, CbzImporter, ImportOrchestrator actual
└─ iosMain/kotlin/app/reader/
   ├─ MainViewController.kt
   └─ core/                       # Platform, DocumentPicker, FileVault, PdfRenderer, CopyMangaAuth actual
   └─ data/                       # DatabaseBuilder, BitmapEncoder, CbzImporter, ImportOrchestrator actual
```

依赖方向：`feature → domain → data → core/designsystem`；`navigation` 仅依赖 `feature` 的公开屏幕。所有平台特定代码经由 `expect/actual` 注入，避免在 `feature` 层直接依赖平台 API。

```mermaid
flowchart LR
  UI[Compose Screens<br/>feature/*] --> VM[ScreenStateHolder]
  VM --> UC[UseCases<br/>domain]
  UC --> Repo[Repositories<br/>data]
  Repo --> SrcReg[SourceRegistry]
  Repo --> Db[(Room KMP M1)]
  SrcReg --> Local[LocalSource]
  SrcReg --> Remote[RemoteSource M6+]
  Local --> Pdf[PdfPageRenderer<br/>expect/actual]
  Local --> Fs[FileVault<br/>expect/actual]
```

## 4. 关键抽象与 expect/actual 清单

当前（M0–M1）：

| 抽象 | 位置 | iOS 实现 | Android 实现 |
|---|---|---|---|
| `Platform` / `currentPlatform()` | `core/Platform.kt` | UIDevice systemVersion | Build.VERSION.SDK_INT |
| `PdfPageRenderer` | `core/PdfRenderer.kt` | `PDFKit` | `android.graphics.pdf.PdfRenderer` |
| `rememberDocumentPickerLauncher` | `core/DocumentPicker.kt` | `UIDocumentPickerViewController` (单选) | SAF `OpenDocument` |
| `rememberMultiDocumentPickerLauncher` | `core/DocumentPicker.kt` | `UIDocumentPickerViewController` (多选) | SAF `OpenMultipleDocuments` |
| `FileVault` | `core/FileVault.kt` | `NSFileManager` Documents | `Context.filesDir` |
| `DatabaseBuilder` | `data/db/DatabaseBuilder.kt` | Room + SQLite Bundled | Room + SQLite Bundled |
| `BitmapEncoder` | `data/importer/BitmapEncoder.kt` | CoreGraphics | Android Bitmap |
| `decodeNovelText` | `core/NovelTextDecoder.kt` | `NSString` UTF/GB18030 解码 | JVM Charset UTF/GB18030 解码 |
| `ReaderDeviceController` | `core/ReaderDeviceController.kt` | `UIScreen` / `UIApplication` / `UIImpactFeedbackGenerator` | Window flags/attributes + View haptics |
| `rememberCopyMangaAuthLauncher` | `core/CopyMangaAuth.kt` | `WKWebView` + Compose Dialog 读取同源 `localStorage["user"].token` | Android `WebView` + Compose Dialog 读取同源 `localStorage["user"].token` |
| `currentTimeMillis()` | `data/importer/ImportOrchestrator.kt` | `NSDate` | `System.currentTimeMillis()` |

计划新增（M2+）：

| 抽象 | 计划里程碑 | iOS | Android |
|---|---|---|---|
| `VideoEngine` | M9 | `AVPlayer` | ExoPlayer |

> M6 Source 插件化**未新增任何 expect/actual**：早期 Mock 源曾用 commonMain 打包资源验证闭环，M7++ 已移除；真实源继续复用 `ImportOrchestrator` 与 `SourceImporter` 落地或走正版外链。
>
> M7 网络层**同样未新增 expect/actual**：Ktor `HttpClient { }` 从 classpath 自动发现引擎——androidMain 提供 `ktor-client-okhttp`、iosMain 提供 `ktor-client-darwin`，`buildHttpClient()` 全在 commonMain。

## 5. 数据库 Schema 概览（M7+ 更新）

实体（Room KMP，`ReaderDatabase`）：

- `BookEntity(id: String PK, title, type, coverPath?, filePath, totalPages, addedAt, lastReadAt, sourceId?, sourceBookId?, sourceUrl?)` — 唯一索引 `(sourceId, sourceBookId)`
- `ChapterEntity(id: String PK, bookId FK→books CASCADE, title, index, filePath, pageCount)` — 索引 bookId
- `ProgressEntity(bookId: String PK FK→books CASCADE, chapterId?, currentPage, totalPages, lastReadAt)` — 索引 bookId
- `BookmarkEntity(id: Long PK auto, bookId FK→books CASCADE, chapterId?, page, note, createdAt)` — 索引 bookId
- `ReadingHistoryEntity(id: Long PK auto, bookId FK→books CASCADE, startPage, endPage, startedAt, endedAt)` — 索引 bookId

迁移记录：

| 版本 | 日期 | 变更 |
|---|---|---|
| 1 | 2026-04-30 | M1 首版：5 张表 |
| 2 | 2026-06-15 | M7+：`books` 增加 `sourceId/sourceBookId/sourceUrl`，建立来源唯一索引，用于下载去重与来源回链 |

## 6. 路线图与状态

- [x] **M0 基础架构** · 2026-04-30 · 模块/主题/三标签底栏/导航跑通；空书架可见
- [x] **M1 本地导入 + 书架** · 2026-04-30 · Room/Koin DI、DocumentPicker/PdfPageRenderer/FileVault expect、PDF/CBZ/图片/TXT 导入流水线、多图片批量导入、封面网格、FAB 菜单（导入文件 / 导入图片文件夹）
- [x] **M2 漫画阅读器 v1** · 2026-04-30 · HorizontalPager + reverseLayout RTL、ZoomableImage 双指缩放/双击、ReaderChrome 顶底栏 AnimatedVisibility、进度防抖持久化、PDF 按需渲染
- [x] **M3 漫画阅读器 v2** · 2026-05-18 · 韩漫 LazyColumn 竖滚、双页 spread pager 自动两页切换、设置页全局默认模式、阅读器内单本模式覆盖、FileVault JSON 偏好持久化
- [x] **M4 小说阅读器** · 2026-05-28 · TXT 正文加载、UTF-8/UTF-16/GB18030 编码兼容、按视口实时分页、字号 12–28、行距调节、米黄/夜间/OLED/护眼绿主题、章节标题识别与连续分页、字数百分比进度、进度防抖持久化
- [x] **M5 体验完善** · 2026-05-29 · 历史列表、30 分钟阅读会话合并、漫画/小说书签切换、最近阅读排序、书架进度同步、阅读器常亮、自定义亮度、翻页轻触感与书签中触感、漫画/小说加载失败重试与返回恢复、PDF 单页渲染失败局部重试
- [x] **M6 Source 插件化（骨架）** · 2026-05-29 · 统一 `BookSource` 接口 + `SourceKind` + `SourceRegistry` 注册中心、「发现」Tab（源切换/搜索/详情导入/立即阅读）、`SourceImporter` 复用导入流水线落地；MockNovel/MockManga 仅用于早期验证，M7++ 已移除
- [x] **M7 真实站点接入（首个远程源）** · 2026-06-04 · Ktor 3.4.2 网络层（HttpClientFactory + NetworkModule）、`PagedBookSource`/`SourcePage` 分页能力、`CoverRef`(Bundled/Remote) 封面抽象 + 远程封面 Coil 渲染、Gutendex 古登堡公有领域小说源（搜索/分页/下载 .txt + 下载前校验重定向/HTML/状态码 + 去 Gutenberg 协议头尾）、发现页搜索防抖 + 下拉加载更多；复用 M6 错误态/重试与导入流水线
- [x] **（后续）M7+ 更多源** · 2026-06-22 · 可配置 OPDS 漫画源（Komga/Kavita 合规路径）、设置页 Feed URL、OPDS entry/cover/acquisition/next 解析、Room v2 来源字段、发现页导入前查重、已存在时直接跳本地书；Gutendex Range 分片下载兼容服务器忽略 Range 返回 200 OK 整包正文，长度校验通过后安全回退；中文轻小说接入 SF 轻小说公开免费章节源，全量公开章节按章节文件落地，小说阅读器按当前章节分页/进度/书签，补齐章节目录弹层与首尾边界翻页，青文正版外链源与 `Re:0` 原作官网继续作为正版兜底
- [x] **M7++ 漫画章节模式（阅读器侧）** · 2026-06-23 · 漫画阅读器复用 `chapters` 表表达目录，支持章节目录、上一章/下一章、横翻/双页首尾边界跨章；修复边界页监听闭包过期与初始回放污染页码的问题；`SourceContent.ChapteredImagePages` + `ImportOrchestrator.importImageChapters()` 已准备好远程漫画源的章节化落地
- [x] **M7++ CopyManga 漫画发现入口** · 2026-06-23 · 参考本地 `/Users/asukaki/code/Daily/copymanga-copy20`（APK 经 `jadx` 反编译）接入 `/api/v3/recs` 与 `/api/v3/search/comic` 元数据；详情/章节/图片接口在未授权环境返回 `code=210` 官方 App 限制提示，因此 `CopyMangaSource.supportsImport=false`，只提供正版页面跳转，不抓取受限制图片
- [x] **M7++ CopyManga 应用内授权与内容接入** · 2026-06-24 · 设置页提供官方页面 WebView 登录入口，读取同源 `localStorage["user"]` 中的 token 并保存为 FileVault JSON 偏好；有授权时 CopyManga 导入作品/章节快照，阅读器按章节懒加载图片页；无授权或接口返回 `code=210` / `show_app=true` 时给出中文提示，不暴露 token、不整本下载图片
- [x] **M7++ 中文在线漫画导入源** · 2026-06-24 · 参考本地 `/Users/asukaki/code/Daily/copymanga-copy20` 的 `tachiyomi-zh.manwayuplus` 规则，接入漫蛙2 `/api/cate`、`/api/search`、`/api/comic/{id}/chapters`、`/api/comic/image/{chapterId}`；发现页在线目录/搜索可持续更新，导入时输出 `RemoteMangaSnapshot`，书架只保存作品与章节快照；阅读器打开某章时才请求该章图片列表，具体图片字节在页面渲染时按页加载
- [x] **M7++ 已导入在线漫画差量追更** · 2026-06-25 · 基于 `books.sourceId/sourceBookId` 和远程章节 `filePath`，书架长按在线漫画可手动“检查更新”；重新拉取 `RemoteMangaSnapshot` 后只追加缺失章节，并更新已有章节标题/页数/顺序，同时保留 `ChapterEntity.id` 以免破坏阅读进度和书签
- [x] **M7++ Mihon 漫画 Source 契约吸收** · 2026-06-26 · 参考本地 `/Users/asukaki/code/Daily/mihon`，保留 KMP 内置源 / 手工 port adapter 路线，不接 Android APK extension 运行时；新增 `SourceCapability` 与 `AuthenticatableSource`，把分页目录、远程漫画、授权、导入、外链能力统一暴露给发现页/书架；CopyManga 通过授权能力预检，漫蛙2/青文等源由接口组合自动推导能力
- [x] **M7++ copymanga-copy20 其他漫画站点 adapter** · 2026-06-26 · 继续参考本地 `/Users/asukaki/code/Daily/copymanga-copy20` 的 Tachiyomi 扩展反编译结果，新增 `vomic漫+` 与 `包子漫画+`：`vomic漫+` 按扩展的 `/pics/login` 账号密码登录流程换取 `Authorization: Bearer <token>`，设置页只提供登录/清除授权入口，公共层只保存 token、不保存账号密码；`包子漫画+` 使用 JSON 目录 + 网页章节页解析，必要时按扩展同款 app-bypass header 兜底最新章节图片；两者都输出 `RemoteMangaSnapshot`，导入阶段只写作品/章节快照，阅读时按章懒加载图片
- [x] **M8 漫画阅读性能优化** · 2026-06-26 · 分支 `codex/manga-reader-performance`；导入仍只保存远程漫画章节快照，阅读阶段落地 `RemoteMangaImageRequest` 契约、`RemoteMangaImageLoader` 内存 LRU/磁盘缓存/同页并发去重、章节 manifest FileVault JSON 缓存、横翻/竖滚/双页预取、章末下一章 manifest + 前 2 页预热，以及设置页“清理漫画图片缓存”入口；验证 `testDebugUnitTest`、`compileKotlinMetadata`、`compileKotlinIosSimulatorArm64` 与 `git diff --check`
- [x] **M8+ 远程漫画离线下载管理** · 2026-07-21 · 分支 `codex/offline-manga-downloads`；书架长按在线漫画可选择部分章节或缓存整本，章节所有图片成功落盘后才写入 FileVault JSON 完整性索引；设置页新增离线下载路由，支持按章节或整本删除，删除书架记录时同步清理对应下载；本地导入和章节化小说继续复用原有离线文件，不复制第二份内容
- [x] **M8+ 后台缓存任务收口** · 2026-07-21 · 分支 `codex/background-manga-downloads`；下载生命周期从 `LibraryViewModel.viewModelScope` 提升到 Koin 单例 `RemoteMangaDownloadRepository` 的应用级 `CoroutineScope`，选择章节后立即关闭弹窗；书架右上角显示缓存进行中图标并可进入管理页查看章节/页进度，下载期间禁止清理或删除同一本书，失败状态在管理页保留。任务可跨页面继续，但应用进程被系统终止后不会自动恢复
- [x] **M8+ 缓存交互去重与短反馈** · 2026-07-21 · 分支 `codex/download-cache-ux`；缓存加入与删除统一使用约 1.4 秒短 Snackbar；章节选择读取完整下载索引，已缓存章节显示“已缓存”并禁用勾选，“缓存整本”只提交未缓存章节；Repository 下载入口再次按索引过滤，防止 UI 状态竞争造成重复网络请求
- [x] **M8++ 发现页排行榜与默认排序** · 2026-07-21 · 分支 `codex/discovery-ranking-sort`；新增 `RankedCatalogSource` 能力，只为源站明确返回推荐/人气/热度顺序的目录显示榜单与连续名次：拷贝漫画为推荐榜、漫蛙2为人气榜、vomic漫+ 为热度榜；默认保留跨分页源站顺序，可切换书名排序，搜索时明确显示“源站相关度”，没有排行契约的源不伪造榜单
- [x] **M7++ 启动时轻量追更提示** · 2026-07-21 · 分支 `codex/lightweight-manga-update-check`，顺序修复分支 `codex/fix-copymanga-latest-check`；书架先渲染本地数据，进入后延迟 800ms 由应用级 Repository 串行探测，且每个应用进程最多执行一次。新增 `LightweightRemoteMangaUpdateSource` 契约；CopyManga 先用 `limit=1&offset=0` 读取章节总数，再以最后一个 offset 读取真正最新章，至多传输两条元数据，不调用 `fetchContent()`、不拉取整本目录或正文。只有发现不同远端章节才写入 FileVault JSON 备注并保留首次发现时间，重复探测不刷新时间；手动追平或删除书籍时清除备注
- [x] **在线漫画源入口修复** · 2026-12-02 · 拷贝使用 `copy5000.com`，Vomic 目录、登录和阅读统一使用 `api.vomicmh.com` 的 HTTPS 接口，包子迁移到 `tw.webmota.com`，漫蛙使用 `manwauu.cc` 直连，避免旧域名重定向影响目录 POST。保留源 ID 和章节标识，包子旧书架章节链接按路径交给当前域名解析。
- [ ] **M7++ 平台定时追更与通知** · 待办 · 当前只在每次应用进程启动后的首次书架加载时探测一次；跨进程定时检查仍需设计网络条件、失败退避、Android WorkManager、iOS BGTask 和用户通知入口
- [ ] **（远期）M9 视频/动漫播放** · `expect VideoEngine`

## 7. 设计语言

- 双主题：浅色（米黄纸面 `#F7F5EE` + 墨黑文字 `#14141A`）/ 深色（OLED 黑 `#14141A` + 米色文字）
- 强调色：朱砂红 `#C0392B`（用于行动按钮、当前进度高亮）
- 字号体系：HIG 风 17sp body、22sp title、32sp display；阅读器内字号独立可调（M4 用 12–28sp）
- 圆角：组件 12dp，封面 14dp，按钮 10dp
- 间距栅格：4 / 8 / 12 / 16 / 24 dp
- 动效：
  - 顶层导航 280ms `tween`（slide+fade）
  - chrome 显隐 220ms `easeInOut`
  - 阅读器翻页：跟手为主，松手 220–280ms 衔接
- 触感（M5 起）：翻页边界轻微 `light` 反馈；切书签 `medium`

## 8. 决策日志（ADR 简版）

| 日期 | 决策 | 理由 |
|---|---|---|
| 2026-04-30 | 优先 iOS，保留 Android | 用户主诉求 iOS；Android 作为共享层验证场，零额外成本 |
| 2026-04-30 | 选 navigation-compose 2.9.2 而非 Navigation 3 | 2.9.2 已稳定且 KMP 文档/示例最多；Nav3 仍 alpha |
| 2026-04-30 | DI 选 Koin 而非 Hilt/kotlin-inject | Koin 4.2 KMP 一等公民、零编译期配置、上手快 |
| 2026-04-30 | 持久化推迟到 M1 | M0 没有数据需要存，避免引入 KSP/Room 复杂性 |
| 2026-04-30 | EPUB 自实现 | 避免引入大型 Java-only 库（如 epublib），保持 commonMain 纯净 |
| 2026-04-30 | 包名根迁移到 `app.reader` | 摆脱模板默认 `org.example.project`，与项目主题一致 |
| 2026-04-30 | Room KMP 2.7.1 + SQLite Bundled 2.5.0 | KMP 官方持久化方案，SQLite Bundled 避免平台 SQLite 版本差异 |
| 2026-04-30 | 导入流水线 BookImporter 接口 + ImportOrchestrator 编排 | 各格式独立实现，编排器统一入口，便于扩展新格式 |
| 2026-04-30 | 多图片批量导入使用 `rememberMultiDocumentPickerLauncher` | 漫画常以文件夹形式存储，需支持多选图片合并为一本；Android 用 `OpenMultipleDocuments`，iOS 用 `allowsMultipleSelection = true` |
| 2026-04-30 | FAB 改为 DropdownMenu 选择菜单 | 区分「导入文件」（单文件）和「导入图片文件夹」（多图片），避免混淆 |
| 2026-04-30 | M2 翻页用 HorizontalPager + reverseLayout 实现 RTL | Compose Foundation 原生支持，无需自定义手势；reverseLayout 一行切换阅读方向 |
| 2026-04-30 | M2 缩放用 rememberTransformableState + graphicsLayer | 避免引入第三方缩放库；scale > 1x 时消费拖拽阻止翻页，1x 时放行给 Pager |
| 2026-04-30 | M2 Chrome 设计：半透明黑底 + AnimatedVisibility 220ms | 匹配 §7 设计规范；3 秒无操作自动隐藏，单击中央区域切换 |
| 2026-04-30 | M2 进度持久化防抖 500ms | 避免快速翻页时频繁写库，平衡实时性与性能 |
| 2026-05-18 | M3 阅读模式抽象为 `MangaReadingMode` | 横翻、韩漫竖滚、双页平铺是同一漫画阅读器的视图策略，统一状态便于进度与偏好复用 |
| 2026-05-18 | M3 模式偏好用 FileVault JSON 持久化 | 避免为轻量 UI 偏好改 Room schema；支持全局默认与单本覆盖，后续可迁移到独立设置存储 |
| 2026-05-18 | M3 双页用 spread pager 自动两页切换 | 双页模式的核心单位是 spread 而非 page；Pager 页码映射为 `spread * 2`，保留底部 page 级进度 |
| 2026-05-28 | M4 小说分页放在 Compose 层按视口实时计算 | 页容量由屏幕尺寸、字号、行距共同决定；不把分页结果写入数据库，避免旋转屏幕或偏好变更后出现过期页码 |
| 2026-05-28 | M4 小说偏好继续用 FileVault JSON 持久化 | 字号、行距、主题属于轻量 UI 偏好，不需要 Room schema 迁移；与 M3 漫画偏好策略保持一致 |
| 2026-05-28 | M4 TXT 解码抽象为 `decodeNovelText` expect/actual | commonMain 没有跨平台 Charset；Android 用 JVM Charset，iOS 用 NSString，覆盖 UTF BOM 与 GB18030/GBK 中文 TXT |
| 2026-05-28 | M5 历史与书签复用 Room v1 既有表 | `bookmarks` 与 `reading_history` 已在 M1 schema 中存在，本次只补 DAO 查询、Repository 聚合与 UI，不做 schema migration |
| 2026-06-22 | 小说跨章翻页改为边界占位页 | `HorizontalPager` 到首尾时不稳定暴露 over-scroll 剩余拖动量；插入上一章/下一章虚拟页后，跨章切换变成普通 pager settle 事件，手势路径更确定 |
| 2026-06-22 | 漫画章节模式先复用 `ChapterEntity` | 小说章节、远程漫画章节本质都是「目录项 + 有序资源集合」；先复用既有 `chapters` 表避免新增 schema，后续如需章节封面/更新时间再扩展字段 |
| 2026-06-23 | 移除 Demo/Mock 示例源 | 真实站点、OPDS 和用户配置源已经成为发现页主路径，继续保留 Mock 源会干扰后续源排序和真实能力判断；示例图片资源与 `data/source/mock` 一并移除 |
| 2026-06-23 | 远程漫画源新增 `ChapteredImagePages` payload | CopyManga/Tachiyomi 类源的基本形态是作品详情、章节列表、章节图片页；导入层把每章写入独立目录并登记 `chapters` 表，漫画阅读器按章节加载，避免把多章节漫画压成一个无目录图片夹 |
| 2026-06-23 | 章节边界翻页监听必须区分边界页与普通初始回放 | `snapshotFlow { pagerState.settledPage }` 去掉 `drop(1)` 后才能在已经停到边界页时触发跨章，但普通内容页的初始回放会把程序化跳页回写成旧页；因此边界页立即处理，普通初始回放跳过，并把 `hasNextBoundaryPage/pagerPageCount` 等状态纳入 `LaunchedEffect` key |
| 2026-06-23 | CopyManga 先做正版入口，不抓取正文图片 | 本地 `copymanga-copy20` 反编译确认接口路径，但详情/章节/图片接口在未授权环境返回 `code=210` 官方 App 限制提示；第一性原理上“能列出元数据”不等于“可以复制受限制图片进本地书架”，所以仅接入推荐/搜索元数据与正版页面跳转 |
| 2026-06-24 | CopyManga 通过官方登录态授权后接入内容 | 本地参考扩展通过 WebView 登录官方页面并读取同源 `localStorage["user"]` 内的 token；用户不需要手动找 token，也不绕过官方限制。token 仅保存到 FileVault JSON 偏好，不显示在 UI/错误/日志；授权后只导入 `RemoteMangaSnapshot` 章节快照，图片列表按章读取、图片字节按页懒加载；无授权、`code=210` 或 `show_app=true` 统一给出重新登录提示 |
| 2026-06-23 | 中文在线漫画源先接漫蛙2 | OPDS/自建库路径稳定但需要用户先建库，不符合“在线持续更新”的目标；本地 `copymanga-copy20` 中 `vomic漫+` 需要登录，`CopyManga` 详情/章节受官方限制，`漫蛙2+` 明确免登录且 API 为 JSON，因此优先落地 `ManwaYuSource` |
| 2026-06-24 | 远程漫画导入改为书架快照，不下载章节图片 | 第一性原理上，“导入到书架”是建立本地索引，不应该复制远程漫画的全量图片资源；漫蛙2改为 `RemoteMangaSnapshot`，导入阶段只请求作品详情与章节目录并写入 `BookEntity/ChapterEntity`。`ChapterEntity.filePath` 对远程漫画表示源站章节 id，阅读器打开某章时通过 `RemoteMangaSource.loadRemoteMangaPages()` 请求该章图片列表，具体图片字节继续延迟到页面渲染时加载 |
| 2026-06-24 | 远程漫画快照导入仍保留进度与打点 | 远程快照导入的耗时只应来自作品详情、章节目录和本地元数据写入；`ImportProgress` 用于暴露这些轻量阶段，若之后又出现长时间 loading，可以直接判断是否误回到了“导入时下载图片”的错误路径 |
| 2026-06-26 | Mihon Source 生态只吸收契约，不接 APK extension 运行时 | Mihon 的核心收益是 `Source/SManga/SChapter/Page` 契约与 extension 分发，但 APK classloader、签名信任和 Android CookieManager 都是 Android-only；本项目 iOS 一等公民，因此 v1 只支持 KMP 内置源或手工 port adapter，不直接运行 Mihon/Tachiyomi extension APK |
| 2026-06-26 | Mihon 模型映射到现有远程漫画快照 | `source + manga.url` 映射为 `sourceId + sourceBookId`，`SChapter.url` 映射为 `RemoteMangaChapter.id` 并继续存入 `ChapterEntity.filePath`，`Page.imageUrl` 映射为 `RemoteMangaPage.request`；不新增数据库字段，不在浏览列表阶段 upsert 非书架 manga，只在导入时建立本地书架快照 |
| 2026-06-26 | 登录态按源声明，不做全局 CookieManager 复制 | CopyManga 继续使用官方 WebView 读取同源 token 并存入 FileVault JSON；后续登录源通过 `AuthenticatableSource` 暴露授权状态与中文提示。发现页导入前先做授权预检，避免把平台 cookie/token 细节扩散到 UI 或通用导入层 |
| 2026-06-26 | copymanga-copy20 其他站点按 adapter 移植，不运行 APK | `vomic漫+` 的扩展实际是账号登录换 Bearer token，公共层只保存 token，不保存账号密码；`包子漫画+` 没有用户 token 模型，按网页/API 结构解析并保留 app-bypass header 作为图片页兜底。两者继续复用 `sourceId + sourceBookId` 与 `RemoteMangaChapter.id -> ChapterEntity.filePath`，不新增数据库字段 |
| 2026-06-26 | M8 远程漫画提速只发生在阅读阶段 | 第一性原理上，导入在线漫画是建立本地索引，不应该在导入阶段复制整章图片；本轮把阅读阶段的 `RemoteMangaPage.load` 升级为 `RemoteMangaPage.request`，source 只返回 URL/header，阅读器统一用 Ktor + FileVault 做图片缓存、同页并发去重、预取和 manifest 缓存。暂不改 Room schema，不先切 Coil；Coil 重构作为后续可选 ADR |
| 2026-07-21 | 主动离线下载与导入语义分离，完整性索引使用 FileVault JSON | 导入仍只建立书架与章节快照，避免默认复制整本远程内容；只有用户在书架明确选择章节或整本时才主动下载。下载索引不放进 `remote-cache`，只在一章全部图片可读取后记录完成，设置页可按章/整本删除；该状态不参与阅读进度，因此不改 Room schema |
| 2026-07-21 | 缓存任务生命周期由应用级 Repository 持有，不绑定页面 ViewModel | 网络请求本身是 suspend，不会阻塞 UI 线程；原问题是任务与等待弹窗都绑定书架页面。把任务提升到 Koin 单例后，切换 Tab 或进入设置不会取消下载，UI 只订阅 `StateFlow` 显示状态。当前边界是进程内后台任务；若要支持应用被系统挂起或杀死后继续，需要后续引入 Android WorkManager 与 iOS background URLSession 的平台调度层 |
| 2026-07-21 | 已完成章节以下载索引为唯一去重依据，UI 与 Repository 双层防重 | 单页磁盘缓存可能只是阅读预取或半章数据，不能等价于“章节已完整缓存”；只有完整章节索引中的 `chapterId` 才标记为已缓存。UI 禁用这些章节并从整本任务排除，Repository 在真正下载前再次过滤，以覆盖弹窗打开期间状态变化的竞争窗口 |
| 2026-07-21 | 排行榜必须来自书源明确排序语义，默认保留源站顺序 | `SourceBook` 没有可比较的跨站热度分数，本地按标题或返回位置伪造“总榜”会误导用户；因此用 `RankedCatalogSource` 显式声明推荐/人气/热度榜，发现页只为这些源按原始跨分页顺序编号。搜索默认保留源站相关度，普通目录只称“源站顺序”，同时提供独立书名排序 |
| 2026-07-21 | 书架追更探测与章节拉取严格分离 | 首屏卡顿的根因不是 suspend 语法，而是进入页面时执行了多少磁盘与网络工作；因此本地 books 先完成首帧，800ms 后才由应用级 Scope 串行执行轻量探测，并用进程级门闩保证每次启动最多一次。只有实现 `LightweightRemoteMangaUpdateSource` 且存在可靠单条元数据接口的源参与；不允许用完整章节目录冒充轻量检查。CopyManga 的 offset 从第一章开始，因此先读取 total 再请求最后一个 offset；备注记录本机首次发现时间，同一远端章节重复探测不写盘、不刷新时间 |
| 2026-05-28 | M5 阅读历史按 30 分钟合并为一次会话 | 历史的核心语义是“连续阅读行为”而不是每次翻页；合并窗口可减少噪音，同时保留 startPage/endPage |
| 2026-05-28 | M5 书架进度使用进入书架时的 progress 快照 | 避免阅读器内每次进度 upsert 都通过全量 `progress` Flow 触发书架列表重算；书架重新进入时读取最新进度即可 |
| 2026-05-28 | M5 阅读器退出前 flush 未落库进度 | 翻页保存有 500ms debounce，返回或页面销毁前需要立即落库，避免快速退出丢失历史和进度 |
| 2026-05-28 | M5 阅读器设备能力收敛为 `ReaderDeviceController` | 常亮、亮度和触感都依赖平台 UI API，用一个 expect/actual 控制器集中管理，避免 feature 层直接依赖 UIKit/Android Window |
| 2026-05-29 | M5 错误恢复优先在阅读器边界收敛 | 漫画/小说加载失败、空内容和 PDF 单页渲染失败都属于用户可感知中断，先提供重试与返回路径，避免无限 loading 或无动作死路 |
| 2026-05-29 | M5 设备控制偏好提升到 `ReaderDeviceControlsRepository` 共享持久化 | review 发现原实现在 Screen 层用 `rememberSaveable` 管理常亮/亮度、绕过 ViewModel/Repository 且漫画小说逐行重复（A1）；改为共享 Repository（FileVault JSON，同 M3/M4 策略）跨会话持久化，两端一致、消除重复 |
| 2026-05-29 | 修复 iOS 亮度锁定 Bug：`SideEffect`→`LaunchedEffect` + iOS `null` 不干预 | review 发现 `ReaderDeviceEffect` 用无依赖 `SideEffect` 每帧写系统亮度，叠加 iOS 把 `setScreenBrightness(null)` 解释为"写回快照亮度"，导致未开自定义亮度时系统亮度被锁死、控制中心调不动（X1）；改为仅在状态变化时下发，iOS `null` 仅在曾覆盖过时恢复一次、之后不干预 |
| 2026-05-29 | 韩漫竖滚模式不接翻页触感 | review 发现竖滚 `firstVisibleItemIndex` 连续变化会持续触发 `performHaptic(LIGHT)`、滚动时手机一直震（Q1）；触感仅保留给横翻/双页的离散翻页，竖滚走无触感的 `onPageChanged` |
| 2026-05-29 | M6 骨架优先：仅 Mock 源、内存目录、复用导入流水线 | 用最小代价验证插件化闭环；不引入 Ktor、不改 schema，真实站点与导入去重/来源回链留 M7 |
| 2026-05-29 | 统一 `BookSource` 接口 + `SourceKind`、`SourceContent` 密封类 | 漫画/小说源共用注册中心与发现页；密封类（Novel/Manga）在类型层面排除非法组合，并天然映射 `ImportOrchestrator` 的 import / importImages 两个入口 |
| 2026-05-29 | Mock 漫画图片用 ImageMagick 生成的内置 `composeResources` PNG | commonMain `Res.readBytes` 运行时读取打包资源可靠，避免手写 PNG 编码器的出错风险；小说示例正文内置为字符串。导入后阅读器按 page_* 列举即可读 |
| 2026-05-29 | 发现页补全错误态、导入反馈收敛为一次性事件 | M6 review 发现 `DiscoveryViewModel` 只有 loading/empty 两态、缺错误重试（M7 联网即无限转圈），且 `message`/`justImported` 分离管理会让「立即阅读」跳到与提示不一致的书、相同文案反馈丢失；补 try-catch + `errorMessage` + `retry()`（复用 `ReaderRecoveryState`），并合并为带 `seq` 的 `ImportFeedback` + 单一 `consumeFeedback()` |
| 2026-06-03 | M6 结构债清理（为 M7 联网铺路） | review 标记的可扩展性/复用项：①`SourceBook`/`SourceKind` 移到 `domain/model`，修正 feature→domain→data 依赖方向（`BookSource` 接口与 `SourceContent` 留在 data）；②`SourceContent` 由按阅读类别（Novel/Manga）改为按 payload 形态（`SingleFile`/`ImagePages`），与 `SourceBook.kind` 解耦，未来 EPUB/PDF 无需新增分支；③三个偏好仓库抽 `JsonPreferencesRepository<T>` 泛型基类，收敛 json/mutex/ensureLoaded/update 模板；④书架/发现页封面卡抽 `designsystem/CoverCard` 骨架，统一圆角/比例/标题排版，消除重复 |
| 2026-06-03 | M6 发现页可见内容优化：渲染真实封面 + 丰富目录 | `coverResource` 此前是死字段（建模并打包 PNG 却只显示占位图标）；新增 `SourceCover` 用 `Res.readBytes` + `decodeToImageBitmap` 渲染打包封面，小说无封面则按标题哈希生成"首字 + 渐变底" monogram 封面，网格整齐有质感；详情弹层加封面预览。早期离线验证源改为数据驱动并补齐错误处理；封面解码走纯 Compose，不依赖 Coil 对 compose-resource URI 的支持 |
| 2026-06-04 | M7 首个真实远程源选 Gutendex（Project Gutenberg）而非 MangaDex/ppcat | 拒绝逆向 ppcat 加密 store（闭源 App 逆向 + 盗版源站）；MangaDex 内容为未授权汉化、属同性质灰区；Gutendex 公有领域零版权风险、无 auth、纯 .txt 直喂现有小说管线，让 M7 聚焦网络层本身。漫画的合规路径是 OPDS→自建 Komga，列为后续 |
| 2026-06-04 | M7 网络层 source-agnostic：Ktor 引擎走平台依赖、不加 expect | `HttpClient { }` 从 classpath 自动发现引擎（Android OkHttp / iOS Darwin），`buildHttpClient()` 全在 commonMain；锁 Ktor 3.4.2（成熟稳定、规避 iOS klib ABI 风险）。封面引用抽象为 `CoverRef`(Bundled/Remote) 以统一打包资源与远程 URL；分页用可选 `PagedBookSource` 能力接口（Mock 不实现即单页，Gutendex 实现即下拉加载）；搜索 350ms 防抖避免每键一请求；Gutendex 下载链接 http→https 重写规避 Android 明文策略/iOS ATS；导入按 id 重取 formats（避免 SourceBook 携带源特定下载字段） |
| 2026-06-15 | M7+ 来源字段进入 `books` 表而非单独映射表 | 去重与来源回链是“本地书”自身属性；放在 `books` 上能用 `(sourceId, sourceBookId)` 唯一索引直接防重复，同时本地导入保持 null，不影响既有数据 |
| 2026-06-15 | M7+ `SourceImporter` 先查重再下载 | 远程正文/漫画包可能很大，先按来源引用命中本地书可以避免重复网络下载与重复入库；Snackbar 仍提供「立即阅读」跳到已有书 |
| 2026-06-15 | M7+ OPDS 作为可配置自建源接入 | 漫画真实源走 Komga/Kavita 等自建 OPDS，不内置灰色站点；设置页保存 Feed URL，`OpdsSource` 解析 Atom/OPDS 基础子集（entry/link/cover/acquisition/next） |
| 2026-06-15 | M7+ 收尾：阅读器滑块与远程源导入先做有效性约束 | 阅读页蒙层高度来自默认 Slider 与设备控制纵向堆叠，改用 `CompactReaderSlider` 并压缩漫画/小说底栏层级；Gutendex 单本详情 URL 必须带尾斜杠，正文下载需把 302 的 `http://.../cache/...` Location 升级为 https，并保留 Gutenberg cache 直达 URL 兜底；iOS URLSession 对 Gutenberg 大文本整包 GET 会 `NSURLErrorDomain -1005`，改为 HEAD 后 64KB Range 分片下载；漫画翻页是高频动作，取消轻触感，只保留书签等明确操作反馈；OPDS 是自建源，只提供 Komga/Kavita 的可填写 URL 模板，不内置公共盗版源 |
| 2026-06-15 | 小说阅读器不再启动时全量分页 | 文件读取/解码仍沿用现有 `FileVault.read` + `decodeNovelText` 全文 String 路径，但 UI 分页不再对整本书一次性排版；`NovelPaginationCache` 只补齐当前页和后续 20 页，页数先基于已分页字符数估算，读到末尾后再收敛为准确值；小说翻页同样属于高频阅读动作，取消轻触感 |
| 2026-06-18 | Gutendex Range 下载只在首片 200 OK 且长度匹配时回退整包正文 | HTTP Range 的第一性原理是“客户端请求局部，服务器可以选择不支持并返回完整表示”；因此 `206 Partial Content` 仍是正常快路径，但首个 Range 请求收到 `200 OK` 且正文长度等于 HEAD 的 `Content-Length` 时可安全导入。若中途分片返回 200 或长度不匹配，继续失败并给出可重试/换书的友好提示，避免错位拼接或截断正文 |
| 2026-06-18 | 中文轻小说源先做正版外链，不抓取受版权保护正文 | `Re:0` 中文版正文属于出版社/电子书平台授权内容，第一性原理上“能搜索到页面”不等于“可复制正文进本地书架”。因此 `ChingWinSource` 只解析青文公开书目、封面和价格，发现页按钮改为“打开正版页面”；导入能力由 `BookSource.supportsImport` 显式声明。搜索失败且 query 命中 `Re:0` 别名时，兜底给原作官网书籍页，供确认日文卷次与官方信息 |
| 2026-06-18 | 中文轻小说导入先选 SF 轻小说公开免费章节，跳过 VIP/锁章 | 参考 `Light-Novel-Yuedu-Source` 的 `SF轻小说(m)` 搜索、目录和正文规则，用公开章节验证搜索→下载→导入→书架阅读闭环。导入时只接受目录中未锁的公开章节，避免绕过付费内容；若没有公开章节或正文为空，给出可换书/稍后重试的友好提示。青文与原作官网仍作为正版信息兜底 |
| 2026-06-18 | 远程小说源新增 `ChapteredNovel`，本地 TXT 保留为单文件导入 | 站点/订阅源天然有目录和章节，第一性原理上应该保留章节边界；继续合并成单 TXT 会导致分页、进度条和书签都只能按整本计算。`SourceContent.ChapteredNovel` 会把每章写入独立文件并登记 `chapters` 表，阅读器按当前章节加载、分页和保存 `chapterId + page`。本地 TXT 仍保留给用户已有单文件，不强制迁移 |
| 2026-06-18 | SF 轻小说从章节上限改为全量公开章节导入 | 移除前 5 章卡控，按目录顺序下载所有未锁公开章节；VIP/锁章继续跳过，单章下载失败转为中文错误提示。早期已导入的 SF 单 TXT 旧书若没有章节记录，重新导入时会自动替换为章节化版本，避免来源唯一索引挡住升级 |

## 9. 维护约定

1. **每个里程碑结束** → 在 §6 把对应任务勾掉并写一行变更摘要；在 §8 追加决策记录。
2. **新增 expect** → 在 §4 表格登记并写明 iOS/Android 实现策略。
3. **新增依赖** → 在 §2 表格登记版本，并在 `libs.versions.toml` 同步。
4. **改路由** → 修改 §3 的目录树与 `app/reader/navigation/Routes.kt`；如有深链需在本节补充清单。
5. **改 Schema** → 在 §5 更新实体清单，并在迁移表追加版本号。
6. **更新本文件「最近更新」**（首行）以快速对齐当前阶段。
7. **下一次内容更新评估** → M6 Source 插件化开始实现时必须更新 §3/§4/§6/§8；若只调整 M5 已有体验 UI 文案或样式且不改变模块边界，可只在 commit 说明中记录。
8. **Feature 分支隔离** → 新 feature 必须从最新且可用的 `main` 创建独立分支；完成 review 和对应测试后再合并。`main` 禁止直接承载开发中的 feature，始终保持可构建、可测试、可运行。

---

## 附录 A：构建与运行

- Android：`./gradlew :composeApp:assembleDebug`
- iOS：在 Xcode 打开 `iosApp/iosApp.xcodeproj` 运行；或使用 KMM 插件直接 Run。
- 首次同步可能下载 Compose 1.10.3 / Kotlin 2.3.20 工具链，建议预留约 10 分钟。
