# 01 — 高频路径重排与防错修复

**What to build:** 优先解决日常使用中最直观的 4 类体验摩擦：宿舍电量页已绑定后阅读优先重排与剪贴板一键粘贴引导；成绩页筛选自动展开、「仅看学位课」学期表头口径统一与顶栏快捷搜索；课表 5 天视图周末隐藏安排提醒与开学日期「仅可选周一」引导/快捷预设；以及日历设置分割线一致性修复。

**Blocked by:** None — can start immediately.

**Status:** ready-for-agent

**Spec:** `../spec.md` §1、§3

## 实施要点

### 1. 宿舍电量页信息层级重构与一键粘贴（`DormElectricity.kt`）
- 当 `snapshot.configured == true` 时调整卡片顺序：
  1. 电量概览与预测（卡片标题行右侧提供「立即刷新」图标按钮）；
  2. 近 7 日用电柱状图与明细；
  3. 月度用电统计（点击打开逐日明细）；
  4. 「配置与预警」分组区域（自动刷新策略、目标宿舍与自动重绑、低电量预警、企业微信账号接入/重绑、清除宿舍电量配置）。
- 当 `snapshot.configured == false` 时，保持「企业微信账号接入」置顶，并新增：
  - 「从剪贴板粘贴」按钮（使用 Compose `LocalClipboardManager`，兼容 Android/Desktop；剪贴板为空时弹 Snackbar 提示）；
  - 可折叠的「如何获取链接？」3 步文字指引。

### 2. 成绩页筛选自动展开、学位课口径统一与快捷搜索（`AcademicScreens.kt`）
- 搜索词 `matchingTerm.isNotEmpty()` 或 `failingOnly == true` 时，默认展开所有命中的学期卡片（清空筛选后恢复常规展开状态）。
- 修复学期卡片表头统计口径：由 `realSemesters[semester]` 改为 `semesters[semester]`；开启 `degreeOnly` 时胶囊文案显示 `学位 GPA X.XX`。
- `AcademicScreen` 顶栏增加「搜索课程」图标按钮（`Icons.Rounded.Search`），点击通过 `LazyListState` 滚动至 `filters` 区域并用 `FocusRequester` 聚焦搜索框。
- `查看已隐藏` 按钮改为仅在 `hiddenCount > 0` 时显示，文案标注数量如 `已隐藏 (2)`。

### 3. 课表 5 天视图周末安排提醒与开学日期引导（`TimetableScreen.kt`）
- 抽取纯函数计算当周周六、周日（`day in 6..7`）的课次数与考试数。
- 当 `days == 5` 且周末存在课次或考试时：
  - 顶栏 `5天` 切换胶囊叠加提示点（含考试用 `Meaning.Warning`，仅含课程用 `primary`），更新无障碍 `contentDescription`；
  - 周课表顶部显示可点击轻提示条（例如 `本周周末有 1 场考试、2 次课 · 切换 7 天视图`），点击直接切到 7 天视图并保存设置。
- `TermSettingsDialog`：
  - 进入 `DatePicker` 模式时补充提示 `请点选第一教学周的周一（周二至周日不可选）`；
  - 主面板日期按钮下方增加 `上周一` / `本周一` / `下周一` 快捷预设芯片（基于 `campusZone` 当前日期）。
- `WeekTitle` 在 `actualWeek !in 1..term.weeks` 时清晰显示 `尚未开学` 或 `假期中`。

### 4. 日历设置分割线一致性（`CalendarSettings.kt`）
- 为 `CalendarSettings` 中除首行外的所有 `SettingsRow` 统一补齐 `divider = true`。

## 验收清单

- [ ] 已绑定宿舍电表时，首屏即可看到余额、预测与近 7 日用电趋势，标题行可直接刷新；配置项位于下方分组。
- [ ] 未绑定宿舍电表时，「从剪贴板粘贴」与可折叠获取指引正常工作，Desktop 端可正常编译。
- [ ] 成绩页搜索历史课程或筛选「不及格」时命中学期自动展开；「仅看学位课」表头 GPA/学分与列表一致；无隐藏记录时不显示「已隐藏」按钮。
- [ ] 课表 5 天视图下当周末有课或考试时出现提示点与顶部切换条，点击可切至 7 天视图；`TermSettingsDialog` 展示周一说明及 3 个快捷芯片。
- [ ] 日历设置分割线与 `SettingsScreens.kt` 其他分组一致。
- [ ] 单元测试（含周末安排计数纯函数）与 Android 仪器化测试通过，`.\android\gradlew.bat -p desktop test` 通过。
- [ ] 窄屏、宽屏、明暗主题真机/模拟器检查通过，无遮挡与截断。

## Comments
