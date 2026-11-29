# 01 — 扁平 3-Tab 悬浮胶囊与无嵌套导航

**What to build:** 将主导航从 4-Tab 通栏底栏重构为“零嵌套 Tab”的扁平 3-Tab 悬浮胶囊（`首页` / `课表` / `成绩`），宽屏切换为左侧紧凑 `NavigationRail`；把「设置」与 `SyncStatusButton` 统一纳入顶栏右侧；独立考表二级页并将数据管理拆分为单一职责的成绩管理与教学计划管理，彻底消除全应用内的 `ChoiceBar` 嵌套。

**Blocked by:** None — can start immediately.

**Status:** ready-for-agent

**Spec:** `../spec.md` §1、§2、§4

## 实施要点

- **扁平 3-Tab 与悬浮胶囊 Dock（`MainActivity.kt` & `Components.kt`）**：
  - 一级 `Destination` 收敛为 3 个：`Home("首页", ...)`、`Timetable("课表", ...)`、`Grades("成绩", ...)`，搭配 `Icons.Outlined.*` / `Icons.Rounded.*` 双态图标。
  - 窄屏（`< 840.dp`）用居中悬浮胶囊 `FloatingNavPill` 取代传统通栏底栏：高度 `52–54.dp`，`CircleShape`，贴底部手势条 `navigationBarsPadding() + 10.dp`，浅色模式带柔和投影与极淡 `outlineVariant` 描边，深色模式用 `surfaceContainerHigh`。预留扩展插槽支持后续成绩页开启「试算模式」时原地平滑变形。
  - 一级页面的 `Content` 与课表网格底部默认保留 `76.dp` 透明安全空间（并可叠一层轻量渐隐遮罩），避免底部内容或第 12–13 节被悬浮胶囊遮挡。
  - 宽屏（`>= 840.dp`）切换为左侧紧凑 `NavigationRail`（上部 `首页 / 课表 / 成绩`，底部锚定 `SyncStatusButton` 与 `设置` 入口）。
- **顶栏统一入口（`Components.kt`, `HomeScreens.kt`, `TimetableScreen.kt`, `AcademicScreens.kt`）**：
  - 三个一级页窄屏顶栏右侧统一放置 `SyncStatusButton` 与 `设置` 图标按钮（`Icons.Rounded.Settings`，`contentDescription = "设置"`），进入带返回键的独立 `SettingsScreen` 二级页。
- **彻底消除 `ChoiceBar` 嵌套**：
  - 移除 `ScheduleScreen`（`课表 | 考表`），`课表` 一级 Tab 直接渲染周课表；`ExamsScreen` 固定作为带返回键的独立二级页，并在 `HomeScreen` 始终提供考表直达卡片（有近期考试显示倒计时卡，无待考或全结束时显示一行紧凑入口 `考表 · 查看全部/去同步 >`）。
  - 将 `ManagementScreen` 拆分为单一职责的 `ManageGrades`（仅成绩管理）与 `ManagePlan`（仅教学计划管理），移除顶部分段 `ChoiceBar`。
  - 保留 `AcademicScreens` 过渡期对 `TargetScreen` 的可访问入口直到工单 03 完成原位合并（或提前去掉二级分段）。
- **测试同步**：更新 `ToolkitNavigationTest.kt`、`SecondaryScreensTest.kt`、`SyncStatusUiTest.kt` 中受 3-Tab、顶栏设置入口与独立考表/管理页影响的导航断言。

## 验收清单

- [x] 窄屏手机底部显示 `52–54.dp` 居中悬浮 3-Tab 胶囊，无 80dp 通栏底栏；宽屏自动切换左侧 `NavigationRail`（底部含同步与设置）。
- [x] 全应用一级页面顶栏右侧均可打开 `SyncStatusSheet` 与 `SettingsScreen`（二级页含返回键且隐藏悬浮胶囊）。
- [x] `ScheduleScreen` 与 `ManagementScreen` 的 `ChoiceBar` 均已移除；首页在有/无待考科目时均可直达独立 `ExamsScreen`。
- [x] 底部滚动与系统手势条安全内边距正常，悬浮胶囊不遮挡最后一行卡片或按钮。
- [x] `./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过，更新后的 UI 导航/次级页面/同步状态测试在模拟器通过。

## Comments

- 首页、课表和成绩使用 54 dp 悬浮胶囊或宽屏侧栏。考表、设置和两类数据管理使用独立页面。目标分析在成绩顶栏保留过渡入口，成绩范围使用筛选胶囊。
- `gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过。在 `emulator-5554` 验证导航、次级页面、同步状态以及成绩筛选。调整内容安全区后，窄屏 2 项与宽屏 2 项复验通过，渐隐微调后复验首页和课表通过。
