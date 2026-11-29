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
