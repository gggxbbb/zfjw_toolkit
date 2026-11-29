# 01 — 设计系统与 4-Tab 导航底座

**What to build:** 建立统一的设计系统（徐医蓝明暗 M3 色板、动态配色设置开关、扩展语义色、10 色课表柔和色板、等宽数字排版、`material-icons-extended`、公共容器与 `ModalBottomSheet` 组件），并将主导航从 5 Tab 重组为 4 Tab（`首页` / `日程` / `学业` / `设置`）且支持平滑转场动效。

**Blocked by:** None — can start immediately.

**Status:** ready-for-agent

**Spec:** `../spec.md` §2、§3、§4

## 实施要点

- 在 `android/app/build.gradle.kts` 中新增 `implementation("androidx.compose.material:material-icons-extended")`。
- 在 `ToolkitStore.kt` 新增 `dynamicColorFlag = "ui.dynamic_color"`，注册到 `preferenceLabels`（`"系统动态配色"`），并在 `ToolkitData` 中暴露 `dynamicColorEnabled: Boolean`（默认 `true`），确保不改 Room Schema 且完整接入 JSON 备份导出与恢复。
- 新建 `Theme.kt`：定义徐医蓝（`#0B319C` 派生）`XzhmuLightColorScheme` / `XzhmuDarkColorScheme`、`LocalExtendedColors`（Success / Warning / Info）、`TimetablePalette`（10 组明暗配对莫兰迪色板）、开启 `tnum` 的 `XzhmuTypography` 与阶梯圆角 `XzhmuShapes`；`ToolkitTheme(dynamicColor = ...)` 支持在设置开关与系统版本间切换。
- 升级 `Components.kt`：实现 `ToolkitScreen`、`HeroCard`、`BentoStatTile`、`StatusPill`、`SettingsGroup` / `SettingsRow`、`ToolkitBottomSheet`、`ToolkitPickerSheet`、`EmptyStateCard`、`AnimatedNumericText` 等基础组件；保留过渡期必要的兼容包装避免后续工单未动前编译中断。
- 修改 `MainActivity.kt`：重组为 4 个顶层导航项（`Home` / `Schedule` / `Academic` / `Settings`），配置 `Icons.Outlined.*` / `Icons.Rounded.*` 双态图标；在 `ToolkitModel` 管理 `Schedule` 与 `Academic` 的子分段切换状态以支持首页直达；为 `NavHost` 配置轻量转场动效。
- 同步更新 `docs/adr/0002-material-you.md` 说明品牌色与动态配色的共存机制。

## 验收清单

- [x] `android/app/build.gradle.kts` 引入 `material-icons-extended`，`./gradlew testDebugUnitTest assembleDebug` 编译通过。
- [x] `ToolkitStore.kt` 的 `dynamicColorFlag` 已加入 `preferenceLabels`，Room Schema 未发生非预期变化，单元测试或数据库测试可验证该设置写入、备份导出与恢复。
- [x] `Theme.kt` 完整提供徐医蓝明暗色板、动态色切换逻辑、`LocalExtendedColors`、10 色课表柔和色板与 `tnum` 等宽数字排版。
- [x] `Components.kt` 提供完整的 `ModalBottomSheet` 底座、语义胶囊、Bento 磁贴、设置分组容器与空状态组件，且所有交互图标具备中文 `contentDescription`。
- [x] `MainActivity.kt` 完成 4-Tab 导航重组（窄屏底栏 / 宽屏侧边栏自适应），`Schedule` 与 `Academic` 内部子分段切换及首页跨 Tab 跳转可正常保存状态，转场动效流畅无闪烁。
- [x] `docs/adr/0002-material-you.md` 已同步更新。

## Comments

- 更新 `build.gradle.kts`、`Theme.kt`、`Components.kt`、`MainActivity.kt`、`HomeScreens.kt`、`AcademicScreens.kt` 与 `SettingsScreens.kt`，接入主题、语义色、公共组件及四个主入口。
- 更新 `ToolkitStore.kt`、`Backup.kt`、`ToolkitDatabaseTest.kt`、`ToolkitNavigationTest.kt` 与 `docs/adr/0002-material-you.md`。
- `gradlew.bat testDebugUnitTest assembleDebug` 通过。Android 16 模拟器通过两项设备测试，覆盖真实 Room 备份恢复及导航与分段状态。约 1280dp 宽屏通过导航复验。
- `git diff --exit-code -- android/app/schemas` 通过。
- 界面打磨调整 `ToolkitCard` 与 `SettingsGroup` 的深色容器，统一顶部应用栏，移除进度条尾端的圆点和间隙。Android 编译与单元测试通过。
