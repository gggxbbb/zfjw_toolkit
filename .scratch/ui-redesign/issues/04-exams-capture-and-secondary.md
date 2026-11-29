# 04 — 考表、同步采集与次级页面统一及全量验收

**What to build:** 完成考表倒计时重构、同步采集分步进度与可操作恢复页、设置分组卡（含动态配色开关）、数据管理筛选/FAB/BottomSheet 编辑器、数据与备份分卡重构，并执行全量自动化测试与多形态模拟器/设备视觉验收。

**Blocked by:** 01, 02, 03

**Status:** ready-for-agent

**Spec:** `../spec.md` §5.3、§5.6、§7

## 实施要点

- **考表页（`HomeScreens.kt` 中的 `ExamsScreen`）**：
  - 顶部紧凑学期与场次摘要条（可切换学期，保留 `"同步考表"` 按钮）。
  - 即将考试卡片右侧新增倒计时圆角块（`今天` / `明天` / `X 天`，按紧迫度着 Warning/Danger 语义色），左侧展示考试方式徽章、图标化时间与地点、备注条。
  - 「时间待定」中性标签，「已结束」默认可折叠且柔和降对比度展示。
- **同步采集流程（`CaptureScreen.kt`）**：
  - `SyncProgress` 升级为多步状态清单（实时展示 `成绩 / 教学计划 / 考表 / 课表` 的待开始、进行中、已完成、跳过状态）。
  - WebView 交互登录阶段顶部提示栏带图标与柔和容器；核对总览使用带图标成果卡与彩色课表变动统计；失败页提供清晰错误信息与明确可采取操作（重试 / 重新登录数字徐医 / 成绩页支持 HTML 导入）。
- **设置页（`SettingsScreens.kt`）**：
  - 使用 `SettingsGroup` / `SettingsRow` 重组为「外观与显示」（含 Android 12+「跟随系统动态配色」开关与预览色点）、「学业目标」（点击弹出 `ModalBottomSheet` 编辑 4 项 GPA 阈值）、「数据与备份」、「关于」（应用图标徽章、版本与提交信息、外链）。课表始终显示在「日程」，并随教务数据同步。
- **数据管理页（`ManagementScreen.kt`）**：
  - 顶部分段切换 + 圆角搜索栏 + 状态筛选胶囊（`全部 / 学位课 / 已修改 / 手动新增 / 已隐藏`）+ 右下角 FAB 承载新增成绩/计划课程；列表项展示彩色状态徽标；`GradeEditor` / `PlanEditor` / `PlanInfoEditor` 全面迁至带 `imePadding()` 的 `ModalBottomSheet`，删除/隐藏确认保留带 `error` 按钮的 `AlertDialog`。
- **数据与备份页（`SettingsScreens.kt`）**：
  - JSON 完整备份与 CSV 成绩导出分卡展示；导入预览高亮冲突明细；「替换本机数据」使用危险轮廓按钮并在二次确认 `AlertDialog` 中强化警示。
- **测试与多形态验收**：
  - 更新或补充 `ToolkitNavigationTest.kt`、`ToolkitDatabaseTest.kt`（含 `dynamicColorFlag` 持久化与备份往返），跑通单元与真机/模拟器测试；
  - 在 Android 模拟器或真机上验证窄屏（~360–412dp）、宽屏（≥840dp）、浅色/深色主题、动态配色/徐医蓝品牌主题切换，检查滚动、系统栏内边距、软键盘遮挡与操作区可达性。

## 验收清单

- [x] 考表倒计时计算准确，已结束分组可折叠，`"同步考表"` 路径与 `ToolkitNavigationTest` 兼容。
- [x] 同步采集分步进度清晰，同步失败页可采取重试/重登/导入等操作。
- [x] 设置页动态配色开关在 Android 12+ 可实时在「系统动态色」与「徐医蓝品牌色」间切换，并随完整备份正确导出与恢复（真实数据库验证通过）。
- [x] 数据管理页所有编辑器在窄屏弹出软键盘时不遮挡输入框，筛选胶囊与 FAB 工作正常。
- [x] `./gradlew testDebugUnitTest assembleDebug` 与 Android Instrumented 测试（`ToolkitDatabaseTest`、`ToolkitNavigationTest`）全部通过。
- [x] 已在 Android 模拟器或设备完成窄屏、宽屏、浅色、深色、品牌色/动态色组合的真实界面走查，确认无截断、无重叠、无系统栏内边距问题并留存验证记录/截图。

## Comments

- 更新 `HomeScreens.kt`、`CaptureScreen.kt`、`SettingsScreens.kt` 与 `ManagementScreen.kt`，新增考试倒计时、同步步骤与恢复操作、设置与备份分组、数据筛选及编辑抽屉。更新 `MainActivity.kt`、`Components.kt` 和 `AcademicScreens.kt` 以使用统一组件。
- 更新 `ToolkitStore.kt`、`Backup.kt` 与 `spec.md`。日程始终提供课表，批量同步包含课表。旧备份可以恢复课表，新备份保存当前可用设置。Room 数据库定义与版本保持原样。
- 新增 `SecondaryScreensTest.kt`，更新 `ToolkitNavigationTest.kt`、`ToolkitDatabaseTest.kt`。`gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过。模拟器通过 6 项 Android 设备测试，覆盖课表和考表入口、设置、编辑、数据保存与备份恢复。
- Windows 保留了 Gradle UTP 结果服务使用的 TCP 端口，`connectedDebugAndroidTest` 在启动测试服务时终止。使用 `adb shell am instrument` 在 Android 16 模拟器运行同一测试包并通过全部用例。
- 在约 411dp 和 960dp 宽度完成浅色、深色、系统动态色、徐医蓝的 8 组检查，验证了设置布局、系统栏内边距和输入法弹出时的编辑操作。模拟器验证了四项同步的进度清单、断网重试、重新进入数字徐医登录页及 HTML 文件选择。截图保存在 `.verify/ui-redesign/`。
- 界面打磨在四项模块进入采集前显示带无障碍名称的加载指示器。
