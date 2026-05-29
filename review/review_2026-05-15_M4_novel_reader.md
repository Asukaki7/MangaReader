# M4 小说阅读器 - 代码变更 Review

> 审查日期：2026-05-15
> 审查基准：agent.md M4 里程碑定义
> 审查视角：产品经理 + QA 工程师

---

## 变更概览

| 文件 | 变更类型 | 说明 |
|------|----------|------|
| `agent.md` | 修改 | 更新 M4 状态为已完成，补充决策记录 |
| `NovelReaderScreen.kt` | 重写 | 从占位符实现为完整小说阅读器（645 行） |
| `NovelReaderViewModel.kt` | 新增 | TXT 加载 / 进度持久化 / 排版偏好 |
| `NovelReaderPreferencesRepository.kt` | 新增 | 小说排版偏好 FileVault JSON 持久化 |
| `NovelReaderTheme.kt` | 新增 | 主题枚举定义 |
| `SettingsScreen.kt` | 修改 | 增加小说默认排版设置 UI |
| `SettingsViewModel.kt` | 修改 | 增加小说偏好管理方法 |
| `RootNav.kt` | 修改 | 注入 NovelReaderViewModel |
| `ViewModelModule.kt` | 修改 | 注册 NovelReaderViewModel |
| `RepositoryModule.kt` | 修改 | 注册 NovelReaderPreferencesRepository |

---

## 一、产品视角：需求覆盖度评估

对照 agent.md 中 M4 的需求定义：

| 需求项 | 状态 | 实现说明 |
|--------|------|----------|
| TXT 正文加载 | ✅ | FileVault 读取 + UTF-8 解码 |
| 按视口实时分页 | ✅ | TextMeasurer + 二分查找，响应字号/行距/屏幕尺寸变化 |
| 字号 12–28sp | ✅ | Repository 层 coerceIn(12, 28) 约束 |
| 行距调节 | ✅ | 1.2x–2.2x 范围，步进 0.1 |
| 米黄/夜间/OLED/护眼绿主题 | ✅ | 4 套 NovelPalette 配色方案 |
| 章节标题识别与连续分页 | ✅ | 正则匹配「第X章/节/回/卷/集/部」+ "Chapter N" |
| 字数百分比进度 | ✅ | 基于字符偏移量 / 总字符数计算 |
| 进度防抖持久化 | ✅ | 500ms debounce + Room ProgressEntity |

**产品结论：M4 需求全部覆盖，功能闭环完整。**

---

## 二、QA 视角：风险点与潜在缺陷

### 🔴 高优先级

#### 1. 编码兼容性缺失

**位置**：`NovelReaderViewModel.kt:86`

```kotlin
text = bytes.decodeToString().normalizeNovelText()
```

`decodeToString()` 硬编码 UTF-8。大量中文网络小说 TXT 文件使用 GBK/GB2312 编码，直接 UTF-8 解码会产生乱码。

- **影响范围**：非 UTF-8 编码的 TXT 文件全部无法正常阅读
- **复现场景**：从网上下载任意 GBK 编码的 TXT 小说 → 导入 → 打开 → 全文乱码
- **建议**：增加编码探测逻辑（BOM 检测 + 启发式 chardet），或至少在解码失败时给出明确提示

#### 2. 大文件分页性能风险（主线程阻塞）

**位置**：`NovelReaderScreen.kt:316-329`

```kotlin
val pages = remember(...) {
    paginateNovelText(...)
}
```

`paginateNovelText` 在 Compose `remember` 中同步执行。对于大型小说（5MB+，约 200 万字）：
- 每页需要约 10-15 次 `TextMeasurer.measure()` 二分搜索
- 2000+ 页意味着 20000+ 次 measure 调用
- **全部在主线程执行**，会导致 UI 冻结数秒甚至 ANR

- **影响范围**：大文件首次打开、字号/行距变更时卡顿
- **复现场景**：导入 5MB+ TXT → 打开 → 观察到明显卡顿或 ANR
- **建议**：将分页计算移至协程（ViewModel 层），增加 loading 状态；或采用增量分页策略（只计算当前页附近的页面，按需扩展）

#### 3. 字号/行距变更后阅读位置丢失

**位置**：`NovelReaderViewModel.kt:96-103`

当用户调整字号或行距时，页面总数变化，当前 `currentPage` 索引虽然做了 `coerceIn` 保护，但没有基于字符偏移量重新定位。

- **复现场景**：用户在第 50 页（字号 16sp），调大字号到 24sp，页数从 100 变为 200，但 currentPage 仍为 50——实际阅读位置已经向前偏移了约 50%
- **影响范围**：每次调整排版偏好都会丢失阅读位置
- **建议**：持久化 `characterOffset`（当前页起始字符位置）而非仅 `pageIndex`，偏好变更后根据 offset 重新定位到正确页

---

### 🟡 中优先级

#### 4. BOM 字符未处理

**位置**：`NovelReaderViewModel.kt:148-151`

```kotlin
private fun String.normalizeNovelText(): String =
    replace("\r\n", "\n")
        .replace('\r', '\n')
        .trim()
```

未去除 UTF-8 BOM（`﻿`）。Windows 记事本保存的 TXT 文件通常带 BOM，会在首页第一行显示一个不可见字符或乱码符号。

- **建议**：在 `trim()` 前增加 `.removePrefix("﻿")`

#### 5. 内存占用风险

整本小说以 `String` 形式常驻 `StateFlow`（`state.text`）。一本 10MB 的 TXT 在 Kotlin Native 中作为 String 约占 20MB+ 内存。对于旧款 iOS 设备（如 iPhone SE 2），可能触发内存警告。

- **建议**：M5 阶段考虑分章加载或内存映射方案

#### 6. `NovelReaderTheme.label()` 重复定义

该函数在两处有完全相同的实现：
- `NovelReaderScreen.kt:768`
- `SettingsScreen.kt:135`

违反 DRY 原则，后续修改主题名称时容易遗漏一处。

- **建议**：提取到 `NovelReaderTheme` 的扩展函数，放在 domain 层或 designsystem 层

#### 7. Slider 精度问题

对于页数很多的小说（1000+ 页），底部 Slider 的精度非常低——手指微小移动就跳过几十页，用户很难精确定位到目标页。

- **建议**：考虑增加页码输入框，或在 Slider 拖动时显示预览页码 tooltip

---

### 🟢 低优先级 / 建议项

#### 8. Screen 文件过大

`NovelReaderScreen.kt` 达到 645 行，包含了分页算法、数据模型（`NovelPage`、`NovelPalette`、`NovelChapterMarker`）、章节检测逻辑等。

- **建议**：将分页算法拆分到 `NovelPaginator.kt`，数据模型拆分到独立文件，提升可维护性和可测试性

#### 9. 章节检测正则的局限性

当前正则覆盖了主流中文章节格式和英文 "Chapter N"，但不支持：
- 纯数字章节标题（如 "001"、"1."）
- 日文小说格式（如 "第一話"）
- 自定义分隔符（如 "====" 分隔的章节）

不是 bug，但会影响部分小说的章节识别体验。可在后续迭代中扩展。

#### 10. 横屏适配

内容区域 padding 固定为 `horizontal = 24.dp, vertical = 68.dp`。横屏时：
- 垂直空间被过多占用
- 水平方向文字行过长（超过 40 字/行），影响阅读舒适度

---

## 三、架构合理性评估

| 维度 | 评价 | 说明 |
|------|------|------|
| 分层架构 | ✅ 合理 | 严格遵循 feature → domain → data → core 依赖方向 |
| DI 注册 | ✅ 完整 | Koin module 正确注册 ViewModel 和 Repository |
| 偏好持久化 | ✅ 一致 | 与 M3 漫画偏好策略一致（FileVault JSON），决策合理 |
| 进度持久化 | ✅ 复用 | 复用 Room ProgressEntity，防抖策略与漫画阅读器一致 |
| 路由集成 | ✅ 正确 | `parametersOf(bookId)` 注入 ViewModel，导航正确 |
| 状态管理 | ✅ 清晰 | StateFlow + collectAsState，单向数据流 |
| agent.md 同步 | ✅ 完整 | §3 目录树、§6 路线图、§8 决策日志均已更新 |

**架构结论：整体设计合理，与现有代码风格和架构约定保持一致。无架构违规。**

---

## 四、测试建议

### 功能测试用例

| # | 场景 | 步骤 | 预期结果 |
|---|------|------|----------|
| 1 | 基础阅读 | 导入 UTF-8 TXT → 打开 → 翻页 → 关闭 → 重新打开 | 进度恢复到上次阅读位置 |
| 2 | 字号调节 | 阅读中打开设置 → 调整字号到最小/最大 | 即时生效，不越界 |
| 3 | 行距调节 | 调整行距到 1.2x / 2.2x 边界 | 即时生效，不越界 |
| 4 | 主题切换 | 依次切换 4 种主题 | 背景色、文字色、chrome 色正确变化 |
| 5 | 偏好持久化 | 修改字号+主题 → 杀进程 → 重新打开 | 偏好保持 |
| 6 | 大文件 | 导入 5MB+ TXT → 打开 | 观察加载时间和翻页流畅度 |
| 7 | 编码测试 | 导入 GBK 编码 TXT → 打开 | 当前预期：乱码（已知问题） |
| 8 | 空文件 | 导入 0 字节 TXT → 打开 | 显示"没有可显示的正文" |
| 9 | 章节识别 | 导入含「第X章」格式的小说 → 翻页 | 顶栏章节标题正确切换 |
| 10 | 设置页联动 | 设置页修改小说默认排版 → 进入阅读器 | 阅读器使用新偏好 |
| 11 | 进度百分比 | 翻到最后一页 | 显示 100% |
| 12 | Chrome 自动隐藏 | 点击屏幕显示 chrome → 等待 3.5s | chrome 自动隐藏 |

### 兼容性测试

- iOS 15+ / iOS 17+（主要目标）
- iPhone SE 2（小屏 + 低内存）
- iPad（大屏横屏场景）

---

## 五、总结

本次 M4 变更**功能完整度高、架构合理、代码质量良好**，完整实现了 TXT 小说阅读器的核心功能闭环。代码风格与现有 M1-M3 保持一致，DI/路由/持久化策略延续了已有决策。

### 合入前建议解决

1. **GBK 编码兼容**（问题 #1）—— 影响用户导入体验的核心路径
2. **偏好变更后位置丢失**（问题 #3）—— 影响阅读连续性体验

### 可延后至 M5 处理

- 大文件分页性能优化（问题 #2）
- BOM 字符处理（问题 #4）
- 内存优化（问题 #5）
- 代码重复消除（问题 #6）
- Slider 精度优化（问题 #7）
- Screen 文件拆分（问题 #8）
