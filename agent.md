# Reader · Agent Memory

> 本文件是项目的「架构北极星」。当上下文打满或新成员（含 AI Agent）介入时，先读这里。
> 任何 PR 涉及【新增模块 / 新增 expect / 改变路由 / 改变表结构 / 引入新依赖】必须同步更新对应小节。

最近更新：M0 完成（基础架构与三标签底栏导航）

---

## 1. 项目愿景与范围

- 一款基于 Kotlin Multiplatform + Compose Multiplatform 的**漫画 / 小说 / 视频**三合一阅读器。
- **iOS 一等公民**，Android 作为附赠端共享同一份 Compose UI。
- 当前阶段：**先做漫画与小说**；视频/动漫播放（M8）远期。
- 资源来源：**MVP 仅本地导入**（PDF / `.cbz/.zip` / 图片夹 / `.txt` / `.epub`）；远程刮削留作插件化接口预留，由 M6/M7 接入。

支持平台矩阵：

| Platform | Status | Build target |
|---|---|---|
| iOS (arm64 / sim-arm64) | First-class | `:composeApp:linkPodReleaseFrameworkIosArm64` 等 |
| Android | Secondary | `:composeApp:assembleDebug` |
| Desktop / Web | 不在范围内 | — |

## 2. 技术栈与版本

| 领域 | 技术 | 版本 | 说明 |
|---|---|---|---|
| 语言 | Kotlin Multiplatform | 2.3.20 | K2 编译器 |
| UI | Compose Multiplatform | 1.10.3 | Material 3 |
| Material3 | `org.jetbrains.compose.material3` | 1.10.0-alpha05 | 多平台版本 |
| 导航 | `org.jetbrains.androidx.navigation:navigation-compose` | 2.9.2 | KMP |
| DI | Koin | 4.2.0 | M0 已引入，M1 启用 |
| 协程 | kotlinx-coroutines | 1.10.2 | |
| 序列化 | kotlinx-serialization-json | 1.10.0 | |
| 图片 | Coil 3 | 3.0.4 | KMP |
| 持久化 | Room KMP（计划） | 2.7+ | M1 引入 |
| 网络 | Ktor Client（计划） | 3.4+ | M6 引入 |
| 压缩包 | okio + 自实现 ZIP（计划） | — | M1 引入 |
| EPUB | 自实现轻量解析（计划） | — | M1 引入 |
| AGP | Android Gradle Plugin | 8.11.2 | compileSdk 36 |

依赖统一通过 `gradle/libs.versions.toml` 管理，新增依赖务必登记到 `[versions]` 与 `[libraries]`。

## 3. 目录与模块图

```
composeApp/src/
├─ commonMain/kotlin/app/reader/
│  ├─ MangaReaderApp.kt           # Compose 根入口（主题 + 导航宿主）
│  ├─ core/                       # 通用工具 / 平台 expect
│  │   └─ Platform.kt             # expect Platform / currentPlatform()
│  ├─ designsystem/               # 主题、色板、字体、组件库
│  │   ├─ Theme.kt
│  │   ├─ Color.kt
│  │   └─ Type.kt
│  ├─ navigation/                 # NavHost、路由、底栏
│  │   ├─ Routes.kt
│  │   └─ RootNav.kt
│  ├─ data/                       # （M1+）db / repository / source / pdf / importer
│  ├─ domain/                     # （M1+）model / usecase
│  └─ feature/
│      ├─ library/                # 书架（M1）
│      ├─ history/                # 历史
│      ├─ settings/               # 设置
│      ├─ importer/               # 导入向导（M1）
│      └─ reader/
│         ├─ manga/               # 漫画阅读器（M2/M3）
│         └─ novel/               # 小说阅读器（M4）
├─ androidMain/kotlin/app/reader/
│  ├─ MainActivity.kt
│  └─ core/Platform.android.kt
└─ iosMain/kotlin/app/reader/
   ├─ MainViewController.kt
   └─ core/Platform.ios.kt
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

当前（M0）：

| 抽象 | 位置 | iOS 实现 | Android 实现 |
|---|---|---|---|
| `Platform` / `currentPlatform()` | `core/Platform.kt` | UIDevice systemVersion | Build.VERSION.SDK_INT |

计划新增（M1+）：

| 抽象 | 计划里程碑 | iOS | Android |
|---|---|---|---|
| `PdfPageRenderer` | M1 | `PDFKit` | `android.graphics.pdf.PdfRenderer` |
| `pickDocument(types, callback)` | M1 | `UIDocumentPickerViewController` | SAF `OpenDocument` |
| `FileVault` | M1 | `NSFileManager` Documents | `Context.filesDir` |
| `ScreenBrightness` | M5 | `UIScreen.brightness` | Window attributes |
| `Haptics` | M5 | `UIImpactFeedbackGenerator` | `Vibrator` |
| `VideoEngine` | M8 | `AVPlayer` | ExoPlayer |

## 5. 数据库 Schema 概览（计划，M1 落地）

预留实体：

- `BookEntity(id, title, author?, coverUri?, kind: MANGA/NOVEL, sourceId, sourceItemId, addedAt, lastOpenedAt?)`
- `ChapterEntity(id, bookId, index, title, length?)`
- `ProgressEntity(bookId, chapterId, position, scale?, mode?, updatedAt)` — `position` 漫画存页码，小说存字符偏移
- `BookmarkEntity(id, bookId, chapterId, position, note?, createdAt)`
- `ReadingHistoryEntity(bookId, openedAt, durationMs)`

迁移记录：

| 版本 | 日期 | 变更 |
|---|---|---|
| — | — | M1 写入首版 |

## 6. 路线图与状态

- [x] **M0 基础架构** · 2026-04-30 · 模块/主题/三标签底栏/导航跑通；空书架可见
- [ ] **M1 本地导入 + 书架** · 引入 Room/Koin DI、`pickDocument`/`PdfPageRenderer` expect、PDF/CBZ/图片夹/TXT/EPUB 导入流水线、封面网格点开占位阅读器
- [ ] **M2 漫画阅读器 v1** · LTR/RTL 横翻、双指缩放、沉浸式、单击切 chrome、进度持久化
- [ ] **M3 漫画阅读器 v2** · 韩漫竖滚、双页平铺自动切页（全局开关 + 单本覆盖）、阅读模式记忆
- [ ] **M4 小说阅读器** · 实时分页、字号 12–28、主题（米黄/夜间/OLED/护眼绿）、行距、章节衔接、字数百分比进度
- [ ] **M5 体验完善** · 历史、书签、屏幕亮度/常亮、Haptics、错误恢复
- [ ] **M6 Source 插件化** · `MangaSource/NovelSource` 注册中心 + 「发现」Tab + Mock 源
- [ ] **M7 真实站点接入** · 待用户提供清单
- [ ] **（远期）M8 视频/动漫播放** · `expect VideoEngine`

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

## 9. 维护约定

1. **每个里程碑结束** → 在 §6 把对应任务勾掉并写一行变更摘要；在 §8 追加决策记录。
2. **新增 expect** → 在 §4 表格登记并写明 iOS/Android 实现策略。
3. **新增依赖** → 在 §2 表格登记版本，并在 `libs.versions.toml` 同步。
4. **改路由** → 修改 §3 的目录树与 `app/reader/navigation/Routes.kt`；如有深链需在本节补充清单。
5. **改 Schema** → 在 §5 更新实体清单，并在迁移表追加版本号。
6. **更新本文件「最近更新」**（首行）以快速对齐当前阶段。

---

## 附录 A：构建与运行

- Android：`./gradlew :composeApp:assembleDebug`
- iOS：在 Xcode 打开 `iosApp/iosApp.xcodeproj` 运行；或使用 KMM 插件直接 Run。
- 首次同步可能下载 Compose 1.10.3 / Kotlin 2.3.20 工具链，建议预留约 10 分钟。
