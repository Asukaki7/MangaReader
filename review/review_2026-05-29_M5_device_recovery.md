# M5 阅读器设备控制与错误恢复 - 代码变更 Review

> 审查日期：2026-05-29
> Commit：`10c2237` feat: 接入阅读器设备控制 ＋ `e049cbf` feat: 完成 M5 错误恢复
> 审查基准：agent.md M5 里程碑定义（§4 expect 清单、§6 路线图、§7 触感约定）
> 审查方法：5 维度并行审查（产品 / QA / 跨平台一致性 / Compose 副作用 / 架构）+ 逐条对抗性验证
> 审查视角：产品经理 + QA 工程师 + 跨平台工程师

---

## 变更概览

| 文件 | 变更类型 | 说明 |
|------|----------|------|
| `core/ReaderDeviceController.kt` | 新增 | expect 接口 + `ReaderDeviceEffect` Composable + `ReaderHapticType` |
| `core/ReaderDeviceController.android.kt` | 新增 | Window flags / screenBrightness / View haptic |
| `core/ReaderDeviceController.ios.kt` | 新增 | idleTimerDisabled / UIScreen.brightness / UIImpactFeedbackGenerator |
| `feature/reader/component/ReadingDeviceControls.kt` | 新增 | 常亮开关 + 自定义亮度开关 + 亮度 Slider |
| `feature/reader/component/ReaderRecoveryState.kt` | 新增 | 错误 / 空内容恢复 UI（标题 + 文案 + 重试 / 返回） |
| `feature/reader/manga/MangaReaderScreen.kt` | 修改 | 接入设备控制、触感、错误恢复、PDF 单页局部重试 |
| `feature/reader/manga/MangaReaderViewModel.kt` | 修改 | `errorMessage` 状态、try/catch 包裹加载、`retryLoad`、`showLoadError`、渲染异常吞错 |
| `feature/reader/manga/component/ReaderChrome.kt` | 修改 | 底栏嵌入 `ReadingDeviceControls` |
| `feature/reader/novel/NovelReaderScreen.kt` | 修改 | 接入设备控制、触感、错误恢复、`hasReadableContent` 守卫 |
| `feature/reader/novel/NovelReaderViewModel.kt` | 修改 | 同漫画的错误处理 + `retryLoad` |
| `agent.md` | 修改 | §4 登记 `ReaderDeviceController`、§6 勾选 M5、§8 追加两条决策 |

---

## 一、产品视角：需求覆盖度评估

对照 agent.md M5 本次两个 commit 应实现的 5 项需求：

| 需求项 | 状态 | 实现说明 |
|--------|------|----------|
| 阅读器常亮（keep screen on） | ✅ | `ReaderDeviceEffect` + `setKeepScreenOn`；iOS `idleTimerDisabled`、Android `FLAG_KEEP_SCREEN_ON` |
| 自定义亮度（开关 + Slider） | ✅ | `setScreenBrightness(Float?)` + `ReadingDeviceControls`，范围 coerceIn(0.05, 1f) |
| 翻页轻触感 LIGHT | ✅ | 三种漫画模式 + 小说翻页均经 `performHaptic(LIGHT)` |
| 切书签中触感 MEDIUM | ✅ | 漫画/小说书签按钮 `performHaptic(MEDIUM)` |
| 漫画/小说加载失败重试与返回 | ✅ | `errorMessage` + `ReaderRecoveryState`（重试/返回）+ `retryLoad` |
| PDF 单页渲染失败局部重试 | ✅ | `PdfPageRenderState`（Loading/Failed/Success）+ `renderAttempt++` 局部重渲，不影响整本 |

**产品结论：M5 本次两个 commit 的 6 项功能全部落地，功能闭环完整。** 以下为不影响"是否完成"判定的体验缺陷。

### 产品体验缺陷（验证后成立）

| 编号 | 缺陷 | 优先级 | 说明 |
|------|------|--------|------|
| P1 | 默认开启常亮（`keepScreenOn` 初值 `true`） | 中 | 用户一进入阅读器即强制屏幕防休眠，长时间阅读加速耗电。常亮宜"按需开启"而非"默认强制"。 |
| P2 | 设备控制偏好不跨会话保留 | 中（有取舍分歧） | 状态用 `rememberSaveable`，重启或换书后回到默认（常亮开、亮度 0.75）。**注**：是否需要跨会话持久化存在产品取舍——一种观点认为"每次会话独立、避免用户忘关常亮"是合理默认；另一种认为应与 M3/M4 排版偏好一致地持久化。建议明确产品取向。 |
| P3 | 错误文案笼统，无故障分类 | 低 | "PDF 文件无法打开""找不到这本书"等无法区分损坏/权限/磁盘满；渲染异常被 `catch(_) { null }` 完全吞掉，无日志，难排障。 |
| P4 | 亮度 Slider 不显示当前数值 | 低 | 用户无法直观感知当前亮度档位。 |

---

## 二、QA 视角：风险点与潜在缺陷

### 🔴 高优先级

#### Q1. 韩漫竖滚模式下持续触发触感（滚动时一直震动）

**位置**：`MangaReaderScreen.kt` `VerticalScrollReader` 的 `snapshotFlow { listState.firstVisibleItemIndex }` → `onPageChanged`（即带 haptic 的 `onReaderPageChanged`）

横翻/双页模式翻页是离散事件，每次翻页震一下符合预期。但 **VERTICAL 韩漫竖滚是连续滚动**，`firstVisibleItemIndex` 在滚动中会频繁递增/递减，每次变化都会调用 `onReaderPageChanged` → `performHaptic(LIGHT)`。结果是用户**竖滚浏览长条漫时手机持续震动**，体验明显异常。

- **复现**：以韩漫竖滚模式打开一本多页漫画 → 连续向下滑动 → 每滚过一张图就震一次。
- **建议**：触感应只在"离散翻页"语义下触发。竖滚模式不接 haptic，或仅在用户主动拖动 Slider / 点击翻页时触发；将 `onPageChanged`（落库）与 `onUserPageChanged`（落库 + 触感）拆开，竖滚的 `firstVisibleItemIndex` 监听只走前者。

### 🟡 中优先级

#### Q2. 错误恢复按钮无防重点击（竞态）

**位置**：`ReaderRecoveryState.kt` 的"返回""重试"按钮；`MangaReaderScreen` / `NovelReaderScreen` 的 `onBack = { viewModel.closeReader(onClose) }`

返回按钮直接 `popBackStack()`，重试按钮触发 `retryLoad()`。两者都没有防抖/禁用态。快速连点"返回"可能多次 `popBackStack` 弹栈过头；连点"重试"会叠加多个 `loadBook` 协程。

- **建议**：点击后立即禁用按钮，或 `retryLoad` 内用单 `Job` 取消上一次；返回用 `launchSingleTop` 语义或一次性标志位保护。

#### Q3. PDF 单页重试缺乏上限与诊断

**位置**：`MangaReaderScreen.kt` `PdfPage`（`renderAttempt++`）/ `MangaReaderViewModel.renderPdfPage`（`catch (_: Exception) { null }`）

单页重试无次数上限——若该页因文件损坏/内存不足而必然失败，用户可无限点击重试，每次都重新 `renderPage` 浪费资源；且异常被静默吞掉，无任何日志，无法诊断根因。

- **建议**：设重试上限（如 3 次），超限后提示"请返回后重新打开本书"并引导走全局重试；保留异常信息（至少打印日志）。

#### Q4. PDF 重试按钮布局可能在小屏溢出

**位置**：`MangaReaderScreen.kt` `PdfPage` Failed 分支（文案 + 按钮纵向排列，居中）

失败 UI 为 `Column`（文案在上、按钮在下），未做滚动/最小尺寸保护。在极小视口或横屏下，文案 + 按钮可能超出可视区。

- **建议**：用 `ReaderRecoveryState` 统一样式（已有横排按钮 + padding），或给失败态加最小高度与居中约束。

### 🟢 低优先级

#### Q5. 小说 `retryLoad` 未重置字符偏移状态

**位置**：`NovelReaderViewModel.kt` `retryLoad` → `loadBook`

`loadBook` 重置了 `text/totalPages/errorMessage` 并将 `hasKnownCharacterOffset = false`，但若 ViewModel 中另有"当前字符偏移"缓存字段未一并清零，重试后定位可能残留旧偏移。

- **建议**：`showLoadError` / `retryLoad` 路径统一清零所有与定位相关的派生状态。

#### Q6. PDF `renderAttempt` 的 remember key 含 `widthPx`，旋转即重置

**位置**：`MangaReaderScreen.kt` `var renderAttempt by remember(pageIndex, widthPx) { mutableStateOf(0) }`

屏幕旋转 → `widthPx` 变化 → `renderAttempt` 归零。**实际影响很小**（宽度变化本就需要重渲染，归零可接受），仅在"用户重试中途旋转屏幕"时丢失重试计数。归类为可接受的设计权衡。

---

## 三、跨平台一致性评估（iOS / Android actual）

> 本次首次引入 `ReaderDeviceController` 的 expect/actual，跨平台行为一致性是审查重点。

### 🔴 高优先级

#### X1. 【真实 Bug】iOS 在"未开启自定义亮度"时仍持续锁定系统亮度

**位置**：`ReaderDeviceController.kt` `ReaderDeviceEffect` 的 `SideEffect` + `ReaderDeviceController.ios.kt` `setScreenBrightness`

这是本次审查中**多个维度（跨平台 / Compose / 架构 / 产品）独立指向的同一根因问题**，确认为真实 Bug。

链路如下：
1. Screen 层 `brightnessOverride = if (brightnessOverrideEnabled) brightness else null`，**默认 `brightnessOverrideEnabled = false`，故传入 `null`**。
2. `ReaderDeviceEffect` 用 **无依赖的 `SideEffect`**，**每次成功 recomposition 都会执行** `controller.setScreenBrightness(null)`。
3. iOS 端 `setScreenBrightness(null)` 的实现是 `UIScreen.mainScreen.brightness = originalBrightness`（构造时捕获的快照），即**强制把系统亮度写回进入阅读器那一刻的值**。

**后果**：用户即便从未开启"自定义亮度"，只要在 iOS 阅读器内做任何触发重组的操作（翻页、显隐 chrome、滑动），App 就会把系统亮度打回快照值。用户通过**控制中心手动调亮度 / 自动亮度**的调节会被立刻覆盖回去——**表现为"亮度被锁死、调不动"**。

**对比 Android**：`setScreenBrightness(null)` → `screenBrightness = BRIGHTNESS_OVERRIDE_NONE`，语义是"放弃 override、交还系统"，**行为正确**。问题是 iOS 没有等价的"放弃控制"API，而当前用 `originalBrightness` 模拟，叠加 `SideEffect` 反复执行，演变成"持续锁定"。

**建议**：
- iOS 端 `setScreenBrightness(null)` 应实现为**完全不干预**（不写 `UIScreen.brightness`），仅在"曾经 override 过、现在关闭 override"的一次性切换时恢复一次快照；
- `ReaderDeviceEffect` 把 `SideEffect` 改为 `LaunchedEffect(keepScreenOn, brightnessOverride)`，**只在状态真正变化时**调用平台 API，杜绝每帧写入；
- `originalBrightness` 改为在 effect 首次运行时（用户进入阅读器时）捕获，而非 controller 构造时。

### 🟡 中优先级

#### X2. Android 自定义亮度未加 `FLAG_IGNORE_GLOBAL_SETTING` 可能被系统约束

**位置**：`ReaderDeviceController.android.kt` `setScreenBrightness`

仅设置 `window.attributes.screenBrightness`。在部分系统/省电模式下，window 级亮度可能受全局亮度策略影响。属增强项，非阻塞。

#### X3. `originalBrightness` 捕获时机偏早

**位置**：`ReaderDeviceController.ios.kt` 构造期 `private val originalBrightness = UIScreen.mainScreen.brightness`

在 controller 构造（`remember` 时刻）捕获，而非用户进入阅读器、effect 生效时刻。若两者间系统亮度已变（控制中心/自动亮度），退出时"恢复"到的可能是过期值，造成亮度跳变/闪烁。与 X1 同源，按上文方案一并修复。

#### X4. PDF 单页重试缺少触感反馈

**位置**：`MangaReaderScreen.kt` `PdfPage` Failed 分支重试按钮

其它交互（翻页/书签）都有 haptic，唯独 PDF 单页重试按钮没有。一致性细节，非阻塞。

### ✅ 已确认正确的跨平台实现

- 触感档位映射合理：Android `KEYBOARD_TAP`(LIGHT)/`LONG_PRESS`(MEDIUM)，iOS `UIImpactFeedbackStyle.Light/Medium`。
- 常亮的 `onDispose { setKeepScreenOn(false) }` 在退出时会恢复（iOS `idleTimerDisabled=false`、Android `clearFlags`），正常路径下不会泄漏常亮状态。

---

## 四、Compose 状态与副作用评估

#### C1. `SideEffect` 每次重组都写平台 API（与 X1 同根因）

**位置**：`ReaderDeviceController.kt` `ReaderDeviceEffect`

`SideEffect` 在每次成功 recomposition 后运行，导致 `setKeepScreenOn` / `setScreenBrightness` 被高频调用。对 iOS 亮度而言这是 X1 的直接成因；即便对 Android/常亮无功能问题，也属不必要的重复写入。

- **建议**：改为 `LaunchedEffect(keepScreenOn, brightnessOverride)`，只在 key 变化时执行。

#### C2. `DisposableEffect(controller)` 的 key 与状态解耦

**位置**：`ReaderDeviceController.kt` `DisposableEffect(controller)`

`onDispose` 仅以 `controller` 为 key，意味着清理只在"离开组合/controller 实例变化"时执行。对"退出阅读器恢复亮度/常亮"的目标本身是合理的；但与 C1 的 `SideEffect` 配合时存在时序耦合（先恢复再被下一帧 SideEffect 覆盖）。改为 `LaunchedEffect` 方案后这一时序问题自然消解。

#### C3.（确认/可接受）`ReaderDeviceEffect` 置于 early-return 之前

**位置**：`MangaReaderScreen.kt`（effect 在 loading/error/empty 三处 `return` 之前声明）

这是**有意且正确**的——保证 loading/error 态屏幕设置也生效。副作用是错误/空态下仍按 `keepScreenOn=true` 常亮，纯属可优化的耗电细节（见 P1），非缺陷。

---

## 五、架构合理性评估

| 维度 | 评价 | 说明 |
|------|------|------|
| `ReaderDeviceController` expect/actual 设计 | ✅ 合理 | Compose 级平台能力抽象，`@Composable expect fun remember…()` 是 KMP 惯用法；agent.md §4 已登记 |
| 组件复用 | ✅ 良好 | `ReadingDeviceControls` / `ReaderRecoveryState` 抽为通用组件，漫画/小说共用 |
| DI 一致性 | ✅ 可接受 | controller 未走 Koin，但它是 UI 副作用提供者（非数据服务），用 `remember` 绑定 Composable 生命周期是惯用做法，与 FileVault（数据层、需注入 Repository）定位不同 |
| 依赖方向 | ✅ 未违规 | 符合 §3 `feature → core` |

### 🔴 架构问题

#### A1. 设备控制状态绕过 ViewModel/Repository 分层，且两个 Screen 重复实现

**位置**：`MangaReaderScreen.kt` / `NovelReaderScreen.kt` 顶部的 `rememberSaveable` 三连（`keepScreenOn` / `brightnessOverrideEnabled` / `brightness`）

项目既有约定（agent.md §3）是 `UI → ViewModel → Repository` 单向数据流，阅读偏好（M3 漫画模式、M4 排版）均通过 Repository（FileVault JSON）持久化、ViewModel 暴露为 StateFlow。但设备控制状态**直接在 Composable 层用裸 `var` + `rememberSaveable` 管理**，绕过了 ViewModel/Repository，且漫画/小说两份**几乎逐行重复**。

- **影响**：与既有模式不一致；无法跨会话持久化（P2 的根因）；逻辑重复，后续维护两处易遗漏。
- **建议**：将设备控制偏好提升到 ViewModel 的 UiState，经一个 `DeviceControlsPreferencesRepository`（复用 FileVault JSON，与 M3/M4 一致）持久化；Screen 层只观察 + 回调。可与"是否跨会话持久化"的产品决策（P2）一并定夺。

### 🟡 架构问题

#### A2. 漫画与小说错误恢复风格不一致

**位置**：`MangaReaderScreen`（early-return 链）vs `NovelReaderScreen`（`when` 分支 + `hasReadableContent` 守卫）

两者语义等价但表达相反：漫画用三段 `if(...) { ...; return }`；小说用 `when` 分支 + 一个 `hasReadableContent` 布尔守卫（还用于 gate 顶/底栏与自动隐藏）。同时阅读会增加认知负担。

- **建议**：统一为显式状态建模（如 `sealed ReaderScreenState = Loading | Error | Empty | Readable`），两个阅读器共用同一渲染骨架。

### 🟢 文档类

- A3：agent.md §8 已追加 M5 设备控制/错误恢复两条决策，但未说明"设备状态用 `rememberSaveable` 而非 Repository 持久化"的理由与升级路径，建议补一行（与 P2/A1 呼应）。

---

## 六、测试建议

### 功能与体验测试用例

| # | 场景 | 步骤 | 预期结果 |
|---|------|------|----------|
| 1 | 常亮生效 | 进入阅读器静置超过系统熄屏时间 | 屏幕保持常亮 |
| 2 | 常亮退出恢复 | 阅读后返回书架，静置 | 屏幕按系统设置正常熄屏 |
| 3 | 自定义亮度 | 开启自定义亮度 → 拖 Slider | 屏幕亮度实时跟随，范围 5%–100% |
| 4 | **【X1】iOS 亮度不锁死** | iOS **不开**自定义亮度 → 阅读中用控制中心调亮度 → 翻页 | 亮度应保持用户在控制中心设的值（当前实现会被打回，**预期失败**） |
| 5 | 横翻翻页触感 | 横翻模式翻页 | 每次翻页一次轻触感 |
| 6 | **【Q1】竖滚触感** | 韩漫竖滚模式连续下滑 | 不应持续震动（当前实现会持续震动，**预期失败**） |
| 7 | 书签触感 | 点击书签按钮 | 一次中触感 |
| 8 | 漫画加载失败恢复 | 删除/损坏源文件后打开 | 显示恢复 UI，重试/返回可用 |
| 9 | 小说空内容 | 打开 0 字节 TXT | 显示"没有可显示的正文" + 重试/返回 |
| 10 | PDF 单页重试 | 构造单页渲染失败 | 仅该页显示重试按钮，其它页正常；点击重试可重渲 |
| 11 | 重试防抖 | 错误态快速连点重试/返回 | 不应叠加协程或弹栈过头 |
| 12 | 进程恢复 | 阅读中杀进程重进 | rememberSaveable 状态恢复（注意非跨会话持久化） |

### 兼容性

- iOS 15+/17+（X1 亮度行为务必在真机验证，模拟器不反映系统亮度）
- iPhone SE（小屏，验证 Q4 失败态布局）
- 横竖屏切换（验证 Q6 renderAttempt 重置、分页重算）

---

## 七、总结

本次两个 commit **完整实现了 M5 的设备控制（常亮/亮度/触感）与错误恢复（加载失败重试、PDF 单页局部重试）共 6 项功能，需求覆盖度 100%，功能闭环完整**。组件抽象（`ReaderDeviceController` expect/actual、`ReadingDeviceControls`、`ReaderRecoveryState`）合理，与既有设计语言一致，agent.md 同步到位。

经 5 维度对抗性验证，识别出需关注的问题如下（已剔除被驳回的伪问题，如"controller 可能返回 null""renderAttempt 触发多次渲染"等）：

### 合入/迭代前建议优先解决

1. **🔴 X1：iOS 亮度锁定 Bug** —— 未开自定义亮度时 iOS 仍持续把系统亮度锁回快照值，用户无法调节。根因是 `SideEffect` 每帧写入 + iOS `null` 语义错误。修复方案：`SideEffect → LaunchedEffect(state keys)`、iOS `null` 改为不干预、`originalBrightness` 延后捕获。**这是唯一的功能性 Bug，建议最先修。**
2. **🔴 Q1：竖滚模式持续触感** —— 拆分"落库回调"与"触感回调"，竖滚不接 haptic。
3. **🔴 A1：设备控制状态分层与去重** —— 提升到 ViewModel/Repository，消除两个 Screen 的重复。

### 可延后处理

- P1 默认常亮改 `false`、P2 跨会话持久化（需产品取舍）
- Q2 重试/返回防抖、Q3 重试上限与日志、Q4 失败态布局
- A2 统一两个阅读器的错误处理骨架
- X2/X4 Android 全局亮度 flag、PDF 重试触感
- P3/A3 错误文案分类与文档补充

### 一句话结论

> **M5 功能已按 agent.md 完成并可勾选；其中 iOS 亮度锁定（X1）是真实功能性 Bug，建议在进入 M6 前修复；其余为体验与架构优化项，可纳入后续迭代。**
