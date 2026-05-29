# M5 阅读历史与书签 - 代码变更 Review

> 审查日期：2026-05-15
> Commit：`6e47da6` feat: 接入阅读历史和书签
> 审查基准：agent.md M5 里程碑定义
> 审查视角：产品经理 + QA 工程师

---

## 变更概览

| 文件 | 变更类型 | 说明 |
|------|----------|------|
| `agent.md` | 修改 | 更新 M5 进度、目录树、决策记录 |
| `ReadingExperienceRepository.kt` | 新增 | 历史与书签聚合 Repository，30 分钟会话合并 |
| `HistoryViewModel.kt` | 新增 | 历史列表状态管理 |
| `HistoryScreen.kt` | 重写 | 从占位符实现为完整历史列表 |
| `ReadingHistoryDao.kt` | 修改 | 新增 JOIN 查询、latestByBook、update |
| `BookDao.kt` | 修改 | 新增 updateLastReadAt |
| `BookmarkDao.kt` | 修改 | 新增 getByBookAndPage |
| `ProgressDao.kt` | 修改 | 新增 observeAll |
| `BookRepository.kt` | 修改 | combine 进度数据到书架列表 |
| `MangaReaderViewModel.kt` | 修改 | 接入书签切换 + 历史记录 |
| `MangaReaderScreen.kt` | 修改 | 传递书签状态和回调 |
| `ReaderChrome.kt` | 修改 | 顶栏增加书签按钮 |
| `NovelReaderViewModel.kt` | 修改 | 接入书签切换 + 历史记录 |
| `NovelReaderScreen.kt` | 修改 | 顶栏增加书签按钮 |
| `RootNav.kt` | 修改 | 历史页注入 ViewModel + 导航回调 |
| `RepositoryModule.kt` | 修改 | 注册 ReadingExperienceRepository |
| `ViewModelModule.kt` | 修改 | 注册 HistoryViewModel |

---

## 一、产品视角：需求覆盖度评估

对照 agent.md M5 已完成部分的需求：

| 需求项 | 状态 | 实现说明 |
|--------|------|----------|
| 阅读历史列表 | ✅ | LazyColumn + ListItem，显示书名/页码/相对时间 |
| 30 分钟阅读会话合并 | ✅ | `HISTORY_SESSION_MERGE_WINDOW_MS = 30min`，同书 30 分钟内合并为一条 |
| 漫画书签切换 | ✅ | 顶栏 Bookmark 图标，toggle 逻辑 |
| 小说书签切换 | ✅ | 同上，复用 ReadingExperienceRepository |
| 最近阅读排序 | ✅ | SQL `ORDER BY endedAt DESC` |
| 书架进度同步 | ✅ | `BookRepository.observeAllBooks()` combine 进度数据 |

**产品结论：M5 本次提交的需求项全部覆盖，功能闭环完整。**

### 产品体验补充建议（非阻塞）

| 建议 | 优先级 | 说明 |
|------|--------|------|
| 书签自定义备注 | 低 | 当前 note 自动生成为"第 X 页"，无用户输入入口 |
| 历史删除/清空 | 中 | 无法删除单条或清空全部历史 |
| 书签列表入口 | 中 | 有 toggle 能力但无集中查看书签的页面 |

---

## 二、QA 视角：风险点与潜在缺陷

### 🔴 高优先级

#### 1. `observeAllBooks()` 的 combine 导致过度刷新

**位置**：`BookRepository.kt:22-28`

```kotlin
combine(
    bookDao.observeAll(),
    progressDao.observeAll(),
) { books, progressEntries -> ... }
```

`progressDao.observeAll()` 返回所有书的进度。**任何一本书翻页（触发 progress upsert）都会导致整个书架列表重新 emit**。对于书架有 50+ 本书的用户，阅读过程中每 500ms 的进度保存都会触发书架 Flow 重新计算。

- **影响范围**：书架页性能，尤其在后台 collect 时产生不必要的 diff 计算
- **复现场景**：打开漫画阅读器快速翻页 → 观察内存/CPU（书架 Flow 持续被触发）
- **建议**：改用 `progressDao.observe(bookId)` 按需查询，或在书架页使用 `distinctUntilChanged()` + 结构化比较减少无效刷新；或者只在进入书架时一次性查询进度，不做实时 combine

#### 2. `bookmarkedPages` 多协程访问无同步保护

**位置**：`MangaReaderViewModel.kt:55` / `NovelReaderViewModel.kt:65`

```kotlin
private var bookmarkedPages: Set<Int> = emptySet()
```

该变量在 `observeBookmarks()` 协程中写入，在 `onPageChanged()`、`loadBook()` 中读取。虽然 `viewModelScope` 默认使用 `Dispatchers.Main.immediate`，在 Android 上是安全的，但：

- Kotlin Multiplatform 的 iOS 端 `Dispatchers.Main` 行为可能不同
- 如果未来有人在 `loadBook()` 中切换到 `Dispatchers.IO`，就会产生竞态

- **建议**：将 `bookmarkedPages` 改为 `MutableStateFlow<Set<Int>>`，或在 `_state` 中统一管理，避免裸 var

---

### 🟡 中优先级

#### 3. 历史记录可能丢失（debounce 内关闭阅读器）

**位置**：`MangaReaderViewModel.kt:169-190` / `NovelReaderViewModel.kt:135-155`

`recordReadingPosition` 在 500ms debounce 的 `saveJob` 内执行。如果用户翻页后立即按返回键关闭阅读器：
- `saveJob` 被 `viewModelScope` 取消
- 进度和历史都不会被写入

- **复现场景**：翻到新页 → 立即点返回 → 重新打开 → 进度未保存
- **建议**：在 ViewModel 的 `onCleared()` 中强制执行一次最终保存（不带 delay），或使用 `NonCancellable` context

#### 4. `formatRelativeTime` 不会实时更新

**位置**：`HistoryScreen.kt:103-113`

相对时间（"5 分钟前"）在 composable 渲染时计算一次，之后不会自动刷新。用户停留在历史页面 10 分钟，时间显示不会变化。

- **影响范围**：轻微 UX 不一致
- **建议**：可接受的 trade-off，或在 LazyColumn 可见时每分钟触发一次 recomposition

#### 5. 历史条目硬限制 50 条

**位置**：`ReadingHistoryDao.kt:34` / `ReadingExperienceRepository.kt:56`

```kotlin
fun observeRecentHistory(limit: Int = 50): Flow<List<ReadingHistoryItem>>
```

对于重度用户（每天读多本书），50 条可能只覆盖几天的历史。没有分页加载机制。

- **建议**：当前可接受，M5 后续可增加"加载更多"或无限滚动

#### 6. `ReadingHistoryWithBook` 定义在 DAO 文件中

**位置**：`ReadingHistoryDao.kt:10-18`

这个数据类跨越了 DAO → Repository → ViewModel 的边界。虽然是 Room JOIN 查询的常见模式，但它被 `ReadingExperienceRepository` 直接消费并转换为 domain 模型，耦合了 DAO 层的数据结构到 Repository 层。

- **建议**：可接受，但如果后续 DAO 层变更频繁，考虑将其移到独立文件

---

### 🟢 低优先级

#### 7. `Book.currentPage` 混合了元数据与阅读状态

`BookEntity.toDomain()` 现在接收 `ProgressEntity?` 参数，将 `currentPage` 注入到 `Book` domain 模型中。这使得 `Book` 同时承载了"书籍元信息"和"阅读进度"两个职责。

- **当前影响**：无功能问题，但增加了 domain 模型的认知负担
- **建议**：如果后续 Book 模型继续膨胀，考虑拆分为 `Book` + `BookWithProgress`

#### 8. 书签 note 自动生成，无自定义能力

```kotlin
note = "第 ${page + 1} 页"
```

BookmarkEntity 有 `note` 字段，但当前 UI 没有提供输入入口。自动生成的 note 信息量低（页码已经在 `page` 字段中）。

- **建议**：后续迭代可增加长按书签弹出备注输入框

#### 9. `maxOf(lastReadAt, progress?.lastReadAt ?: 0L)` 防御性逻辑

**位置**：`BookRepository.kt:60`

取 BookEntity 和 ProgressEntity 两个 lastReadAt 的最大值。这意味着两处都在维护 lastReadAt，存在数据冗余。`BookDao.updateLastReadAt` 和 `ProgressEntity.lastReadAt` 可能逐渐不同步。

- **建议**：长期应统一为单一数据源（推荐以 ProgressEntity 为准），BookEntity.lastReadAt 可在 M6 清理

---

## 三、架构合理性评估

| 维度 | 评价 | 说明 |
|------|------|------|
| 分层架构 | ✅ 合理 | `ReadingExperienceRepository` 聚合多个 DAO，feature 层不直接访问 DAO |
| DI 注册 | ✅ 完整 | Repository 和 ViewModel 均正确注册 |
| 数据库复用 | ✅ 合理 | 复用 M1 既有表，无 schema migration，决策正确 |
| 会话合并策略 | ✅ 合理 | 30 分钟窗口是业界常见做法（类似 Google Analytics session） |
| 漫画/小说一致性 | ✅ 良好 | 两个阅读器的书签和历史接入方式完全对称 |
| 路由集成 | ✅ 正确 | 历史页可导航到漫画/小说阅读器 |
| agent.md 同步 | ✅ 完整 | §3 目录树、§6 路线图、§8 决策日志均已更新 |

**架构结论：整体设计合理，`ReadingExperienceRepository` 作为聚合层是正确的抽象。无架构违规。**

---

## 四、测试建议

### 功能测试用例

| # | 场景 | 步骤 | 预期结果 |
|---|------|------|----------|
| 1 | 历史记录生成 | 打开漫画 → 翻几页 → 返回 → 进入历史 Tab | 出现一条历史记录，显示书名和页码范围 |
| 2 | 会话合并 | 打开同一本书 → 翻页 → 等 < 30 分钟 → 再翻页 | 历史中只有一条记录，endPage 更新 |
| 3 | 会话分离 | 打开书 → 翻页 → 等 > 30 分钟 → 再翻页 | 历史中出现两条记录 |
| 4 | 漫画书签 toggle | 阅读漫画 → 点击书签图标 | 图标变为实心；再点 → 变回空心 |
| 5 | 小说书签 toggle | 阅读小说 → 点击书签图标 | 同上 |
| 6 | 书签翻页联动 | 在第 5 页添加书签 → 翻到第 6 页 → 翻回第 5 页 | 书签图标恢复为实心 |
| 7 | 历史页导航 | 历史列表点击漫画条目 / 小说条目 | 分别跳转到对应阅读器 |
| 8 | 书架进度同步 | 阅读漫画到第 10 页 → 返回书架 | 书架卡片显示最新进度 |
| 9 | 空历史状态 | 首次安装，进入历史 Tab | 显示"暂无阅读记录" |
| 10 | 快速关闭 | 翻页后立即按返回 | 验证进度是否保存（当前可能丢失） |
| 11 | 多书交叉阅读 | 读书 A → 读书 B → 查看历史 | 两条独立记录，按时间倒序 |
| 12 | 删除书后历史 | 删除一本有历史的书 → 查看历史 | 该书历史条目消失（INNER JOIN 行为） |

### 边界条件

- 书签在第 0 页（首页）toggle
- 历史记录恰好 50 条时的显示
- 同一页重复 toggle 书签（快速连点）

---

## 五、总结

本次 commit 完整实现了 M5 的阅读历史和书签功能，代码结构清晰，漫画/小说两端实现对称，`ReadingExperienceRepository` 的聚合设计和 30 分钟会话合并策略都是合理的产品决策。

### 合入前建议关注

1. **`observeAllBooks()` combine 过度刷新**（问题 #1）—— 阅读时书架 Flow 被频繁触发，影响性能
2. **debounce 内关闭导致历史丢失**（问题 #3）—— 用户快速退出时进度和历史可能未保存

### 可延后处理

- `bookmarkedPages` 线程安全加固（问题 #2）
- 历史删除/清空功能
- 书签自定义备注
- `lastReadAt` 数据源统一
