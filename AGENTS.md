# 徐医工具箱

## Agent skills

### Issue tracker

Issues 以本地 markdown 形式跟踪，位于 `.scratch/<feature-slug>/`。见 `docs/agents/issue-tracker.md`。

### Triage labels

使用默认五角色标签（needs-triage / needs-info / ready-for-agent / ready-for-human / wontfix）。见 `docs/agents/triage-labels.md`。

### Domain docs

Single-context：根级 `CONTEXT.md` + `docs/adr/`。见 `docs/agents/domain.md`。

## Android 界面

- 使用 Jetpack Compose 的 Material 3 组件和应用主题。颜色、排版和形状取自 `MaterialTheme`，交互控件提供可访问的名称。
- 大量记录按学期、日期或状态组织。课表变更使用独立的新增、取消和调整标签。同步失败时展示用户可以采取的操作。
- 修改界面后，在 Android 模拟器或设备验证窄屏、宽屏、明暗主题和受影响的操作路径。检查滚动、系统栏内边距以及操作区可达性。
- 修改数据结构或备份格式时，检查 Room 导出的数据库定义，并验证真实数据库中的写入、导出和恢复。

## 提交与发布

- 提交遵循 [Conventional Commits 1.0.0](https://www.conventionalcommits.org/zh-hans/v1.0.0/)。标题使用 `类型(可选范围): 简明说明`，例如 `fix(timetable): 修复待设置学期的课表入口`。新增功能使用 `feat`，问题修复使用 `fix`，破坏性变更使用 `!` 或 `BREAKING CHANGE:` 标记。

- 项目遵循[语义化版本 2.0.0](https://semver.org/lang/zh-CN/)（`MAJOR.MINOR.PATCH`），由 `android/version.properties` 中的 `versionName` 与 `versionCode` 维护：
  - `MAJOR`：不兼容的架构调整、存储或备份格式破坏性变更。
  - `MINOR`：向后兼容的新增功能，或面向用户的显著界面与交互升级（同时将 `PATCH` 归零）。
  - `PATCH`：向后兼容的问题修复或细节打磨。
- 功能与修复提交完成后，单独创建 `chore(release): <版本号>` 提交，在其中更新 `android/version.properties` 的 `versionName`、将 `versionCode` 加一，并在 `CHANGELOG.md` 记录该版本的变更。
- 在该发版提交上创建与 `versionName` 对应的 `v<版本号>` 标签。推送标签后，由现有 GitHub Actions 工作流发布包含签名 APK 和 `SHA256SUMS` 的 GitHub Release。
