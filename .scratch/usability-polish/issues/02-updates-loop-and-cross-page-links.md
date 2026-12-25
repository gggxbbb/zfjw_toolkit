# 02 — 教务更新闭环与跨页联动

**What to build:** 支持单独或批量确认教务更新，从更新详情跳转到对应页面，按模块查看历史。课程进度页支持筛选、排序和跳转课表。课表提供工具菜单和历史快照搜索，成绩页可直接修改 GPA 目标。

**Blocked by:** None

**Status:** ready-for-agent

**完成版本** 2.4.0

**Spec:** `../spec.md` §1、§4

## 实施要点

### 1. 教务更新细化已读、详情直达与历史回看（`ToolkitStore.kt`, `HomeScreens.kt`, `HomeUpdates.kt`, `SyncStatusUi.kt`）
- 在 `ToolkitDao` 中增加 `recentChanges(limit: Int)`，执行 `SELECT * FROM academic_changes ORDER BY capturedAt DESC, id ASC LIMIT :limit`。`ToolkitStore.recentChanges(limit: Int = 100)` 将上限传给 DAO，返回含 `isRead` 的 `List<StoredChange>`。备份导出继续通过 `changes()` 读取全部记录，保持 Room 表结构和备份格式不变。
- `HomeDetail.Update` 底部增加：
  - 点击「前往查看」打开对应页面。课表更新通过 `model.selectTimetableWeek` 设置学期和周次，再打开 `Destination.Timetable`。目标周取 `change.afterSession?.week ?: change.beforeSession?.week`。两项周次均为空时保留当前周。考表更新打开 `Destination.Exams`，成绩和教学计划更新打开 `Destination.Grades`。
  - 次按钮「标为已读」（仅未读时展示），调用 `markChangesRead(listOf(change.id))` 并关闭弹窗。
- `HomeDetail.Updates`（「查看全部 X 项更新」弹窗）增加底部 `footer` 提供「全部标为已读」。
- `HomeDetail.Course` / `HomeDetail.Examination` 附带的变更提示框补充「标为已读」操作按钮；同步核对并更新 `README.md` 对应描述。
- 在 `SyncStatusView` 增加「查看历史更新记录」入口，打开历史弹窗按时间倒序展示最近 100 条教务变更，支持按模块筛选（`全部 / 课表 / 考表 / 成绩 / 教学计划`）并区分已读/未读状态。

### 2. 课程进度页筛选、排序与点击直达课表（`CourseProgress.kt`, `CourseProgressScreen.kt`, `ToolkitApp.kt`）
- `CourseSchedule` 新增 `nextSessionWeek(now: LocalDateTime): Int?` 与 `lastSessionWeek: Int`。
- 页面顶部增加筛选芯片（`全部 / 进行中 / 有见习 / 已结课`）与排序切换（`按结课倒计时 / 按开课时间`）。
- 点击课程卡片时定位并跳转至课表对应周（有下一节课跳至该周，已结课跳至最后一次课所在周）。

### 3. 课表页发现性增强与历史快照检索（`TimetableScreen.kt`）
- 在课表顶栏增加「更多（`Icons.Rounded.MoreVert`）」图标按钮打开课表工具与周次面板（保留点击 `WeekTitle` 快捷选周）。
- 检查 `360 dp` 窄屏下顶栏标题与右侧按钮排版，确保不挤压、不裁切。
- 历史课表快照详情页（`selected != null`）顶部增加搜索框（课程名/教师/地点）与周次筛选芯片条。

### 4. 目标预测原位修改 GPA 目标（`SettingsScreens.kt`, `TargetScreen.kt`）
- 抽离共享 `@Composable internal fun GpaGoalsEditorSheet(data: ToolkitData, model: ToolkitModel, dismiss: () -> Unit)` 供设置页与目标预测卡片复用。
- 在 `GoalPrediction` 展开区「目标 GPA」右侧增加「修改目标」`TextButton`，保存后实时重算预测值。

## 验收清单

- [x] 首页和历史详情可直达对应课表周、考表或成绩页。新增和调整的课次定位到变更后的周次，取消的课次定位到原周次。支持单条和全部标为已读。
- [x] 历史页查询最近 100 条变更，保留已读状态，在结果内按模块筛选。时间相同的记录按 `id` 升序排列。备份包含全部记录。
- [x] 课程进度支持按状态筛选，按结课倒计时或开课时间排序。点按课程可跳至课表对应周。
- [x] 课表顶栏「更多」可打开学期设置、历史快照和考表等工具。历史快照详情支持搜索和周次筛选。
- [x] 在成绩页修改 GPA 目标后，所需和预计 GPA 即时更新。
- [x] `CourseProgressTest`、`HomeUpdatesTest`、`CourseProgressUiTest` 等测试通过。
- [x] 窄屏、宽屏和明暗主题的模拟器检查通过。

## Comments

2026-12-25 `OnlineCaptureTest` 在 Room 中写入 102 条变更，验证同一时间的记录排序、历史页的 100 条上限及备份的全部 102 条记录。模拟器覆盖四类更新跳转、已读操作和批量确认期间新增的未读记录。
