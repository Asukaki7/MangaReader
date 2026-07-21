# MangaReader 协作约定

## 语言与代码风格

- 所有回答使用简体中文；技术关键词、API、class 和工具名可保留英文。
- 文档说明、上下文描述、代码注释和 `.md` 文档使用中文。
- 代码优先保证易读性；只在复杂边界、关键决策和非显然逻辑处补充有信息量的中文注释。
- 分析问题时可以使用第一性原理，但结论必须落到可验证的代码路径、状态或命令。

## Git 分支工作流

- `main` 始终保持可构建、可测试、可运行；禁止直接在 `main` 上开发新 feature。
- 每个新 feature 从最新且干净的 `main` 创建独立分支，默认使用 `codex/<feature-name>` 命名；一个分支只承载一个清晰目标。
- bugfix、重构和发布工程改动也优先使用独立分支，避免把无关改动混入同一提交历史。
- 开发完成后先自行 review，处理阻断问题，再运行与风险匹配的测试。测试失败、review 未收口或工作区不干净时不得合并到 `main`。
- 合并前确认分支基于当前 `main`。历史未分叉时优先使用 `git merge --ff-only`；已经分叉时先更新 feature 分支、解决冲突并重新验证，再合并。
- 合并后再次确认 `main` 工作区干净且 HEAD 指向已验证提交。是否 push 到远端由用户明确决定，不默认执行。
- 不删除用户分支、不重写共享历史；需要 rebase、force push 或删除分支时先确认影响范围。

## 最小验证基线

- 所有变更至少执行 `git diff --check`。
- commonMain、Android 或数据层改动优先执行 `:composeApp:testDebugUnitTest` 和相关 Kotlin 编译任务。
- iOS/KMP 公共代码改动执行 `:composeApp:compileKotlinIosSimulatorArm64`；iOS 工程或发布配置改动使用 shared scheme 运行一次无签名 Simulator 构建。
- 里程碑、模块边界、依赖、路由、Schema 或架构决策变化时同步更新 `agent.md`。
