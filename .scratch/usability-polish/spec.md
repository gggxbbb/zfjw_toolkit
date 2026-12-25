# 徐医工具箱易用性改进规范（Usability Polish）

## 1. 背景、设计原则与技术约束

在完成 `ui-v3`（扁平 3-Tab 悬浮胶囊、去网格周课表、原位成绩工作台）、`silent-sync` 与 Windows 桌面端共享架构（基线版本 `2.3.0` / `versionCode=14`）之后，日常高频使用与异常路径上仍存在若干明确的体验摩擦：

- 已绑定宿舍电表后，打开详情页需要下滑一整屏以上才能看到电量概览与近 7 日用电趋势；
- 成绩页在搜索或筛选「不及格」时，早先学期的命中记录仍默认折叠；开启「仅看学位课」后，学期表头 GPA 与学分仍展示全量课程口径；
- 课表 5 天视图会直接隐藏周六/周日的课次与考试而没有任何提示；设置开学日期时 `DatePicker` 禁用周二至周日却无说明与快捷预设；
- 教务更新只能通过首页「我知道了」一次性全部标为已读，详情弹窗内无法单条确认、无法直达对应页面，误关后也没有历史回看入口；
- 教务同步 WebView 在交互态缺少后退/刷新控制，单模块响应缓慢时只能硬等 60 秒超时，后台登录过期或部分失败在首页不够显眼；
- 课程进度页缺少筛选、排序与点击定位课表周次；目标预测卡片无法原位修改 GPA 目标；Android 端缺少长按图标快捷方式与桌面微件。

### 设计原则与技术约束

1. **零数据结构与备份格式破坏**：
   - 复用现有 Room 数据库表，保持数据库结构和版本不变。在 `ToolkitDao` 中为历史更新页面增加限量查询，备份导出继续通过 `changes()` 读取全部记录。
   - 不修改 `xzhmu-toolkit-backup` JSON 备份结构，保持与已有备份双向兼容。
2. **Android / Windows Desktop 共享编译边界**：
   - `desktop/build.gradle.kts` 直接编译 `android/app/src/main/kotlin` 下除 `Android*.kt`、`MainActivity.kt`、`CalendarServices.kt`、`CalendarSettings.kt`、`SystemCalendar.kt`、`CaptureScreen.kt`、`HeadlessCapture.kt`、`GradeTrendChart.kt` 外的全部源码；
   - 共享 UI 改动仅使用 Compose 跨平台 API（如 `LocalClipboardManager`、Material 3 `PullToRefreshBox`、`BadgedBox`），**禁止在共享文件中直接引入 `android.*`**；
   - 仅 Android 具备的能力（静态 App Shortcuts、桌面微件 `AppWidgetProvider`）严格隔离在 `Android*.kt`、`MainActivity.kt`、`AndroidManifest.xml` 与 `android/app/src/main/res/` 下，不影响桌面端构建。
3. **Material 3、无障碍与多形态适配**：
   - 颜色、排版与形状取自 `MaterialTheme` 与既有语义色（`Meaning`）；数值展示保持 `fontFeatureSettings = "tnum"`；
   - 所有新增交互控件（图标按钮、提示条、筛选芯片、复制行、跳过按钮）均提供清晰的 `contentDescription`；
   - 变更需同时适配窄屏手机（< 840 dp，底部悬浮导航）、宽屏/横屏（≥ 840 dp 或宽 ≥ 600 dp 且高 < 480 dp，侧边 `NavigationRail`）及明暗主题。

---

## 2. 分阶段路线图总览

| 阶段 | 主题 | 对应工单 | 核心价值 | 影响范围 | 风险 |
| --- | --- | --- | --- | --- | --- |
| **Phase 1** | 高频路径重排与防错修复 | [`issues/01-high-frequency-ux-and-safety.md`](issues/01-high-frequency-ux-and-safety.md) | 解决查电费、查成绩、防漏周末课/考、设开学日期 4 类最直观摩擦 | 共享 UI 层 | 低 |
| **Phase 2** | 教务更新闭环与跨页联动 | [`issues/02-updates-loop-and-cross-page-links.md`](issues/02-updates-loop-and-cross-page-links.md) | 打通更新已读/跳转/历史回看、课程进度筛选跳转、原位改目标、快照检索 | 共享 UI + Store 只读查询 | 低 |
| **Phase 3** | 教务同步可控性与全局手感 | [`issues/03-capture-control-and-global-ergonomics.md`](issues/03-capture-control-and-global-ergonomics.md) | 解决同步卡住/验证码难刷、静默失效难感知，补齐下拉刷新与字段复制 | Android Capture + 共享 UI | 中 |
| **Phase 4** | Android 系统级入口 | [`issues/04-android-shortcuts-and-widget.md`](issues/04-android-shortcuts-and-widget.md) | 长按图标直达高频页（Shortcuts）+ 桌面微件（下节课/宿舍电量） | 仅 Android | 中 |

### 版本节奏建议

当前基线为 `android/version.properties`：`versionName=2.3.0`、`versionCode=14`。

- **Phase 1–3** 属于面向用户的显著界面与交互升级（向后兼容），完成后可发布 **`v2.4.0`**（`versionCode=15`）；
- **Phase 4**（Shortcuts + 桌面微件）可合并至 `v2.4.0`，也可作为独立 **`v2.5.0`**（`versionCode=16`）迭代（当前工单标记为 `needs-triage`，由维护者确认排期）。

---

## 3. Phase 1 详细设计：高频路径重排与防错修复

### 3.1 宿舍电量页信息层级重构与一键粘贴引导

- **涉及文件**：`android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/DormElectricity.kt`
- **现状问题**：`DormElectricitySettingsScreen` 即使在 `snapshot.configured == true` 时，仍将「企业微信账号接入（含空输入框）」「自动刷新策略」「目标宿舍与自动重绑」「低电量预警」排在最前面，用户必须下滑一整屏以上才能看到真正高频查看的电量概览、近 7 日用电柱状图与月度统计。
- **改进设计**：
  1. **已绑定状态阅读优先重排**（`snapshot.configured == true`）：
     1. 电量概览与预测卡片（卡片标题行右侧提供「立即刷新」图标按钮，避免下滑找按钮）；
     2. 近 7 日用电柱状图与逐日明细；
     3. 月度用电统计（点击展开逐日明细 Sheet）；
     4. 下沉的「配置与预警」分组区域：自动刷新策略、目标宿舍与自动重绑、低电量预警、企业微信账号接入/重新绑定、清除宿舍电量配置。
  2. **未绑定状态降低接入成本**（`snapshot.configured == false`）：
     - 保持「企业微信账号接入」置顶；
     - 在链接输入框旁增加「从剪贴板粘贴」按钮（使用 Compose 跨平台 `LocalClipboardManager` 读取纯文本并填入输入框；若文本能通过 `parseWanxiaoLink` 基础校验则自动清除旧错误并突出主按钮）；
     - 若剪贴板为空或无文本，通过 Snackbar 给出明确提示（`剪贴板中没有可用链接`）；
     - 在卡片内增加可折叠的「如何获取链接？」指引：
       1. 打开企业微信进入宿舍水电查询页面；
       2. 点击右上角菜单并选择「复制链接」；
       3. 回到本页点击「从剪贴板粘贴」并查询。

### 3.2 成绩页筛选自动展开、学位课口径统一与快捷搜索

- **涉及文件**：`android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/AcademicScreens.kt`
- **现状问题**：
  1. 学期卡片默认仅展开最新一个学期（`expanded[semester] ?: (semester == records.keys.first())`），搜索或点击「不及格」筛选时，更早学期的命中课程仍被折叠；
  2. 开启「仅看学位课」后，学期卡片表头仍读取 `realSemesters[semester]`（全量课程），导致卡片头部 GPA、学分与内部过滤出的课程列表口径不一致；
  3. 窄屏下搜索框排在 GPA Hero、目标预测、概览、趋势图、分布图之后，查刚出的一门新成绩滚动距离过长；「查看已隐藏」按钮即使无隐藏记录也长期占用位置。
- **改进设计**：
  1. **筛选命中自动展开**：
     - 当 `matchingTerm.isNotEmpty() || failingOnly` 时，默认展开所有命中学期（可用独立的临时折叠集合记录用户在筛选期间手动收起的学期，清空筛选后恢复常规的 `expanded` 状态）。
  2. **统一「仅看学位课」学期表头口径**：
     - 学期卡片表头改为读取 `val totals = semesters[semester]`（随 `degreeOnly` 动态变化）；
     - 当 `degreeOnly == true` 时，表头胶囊文案明确标注为 `学位 GPA ${display(totals?.gpa)}`；全量模式维持 `GPA ${display(totals?.gpa)}`；
     - 筛选时副标题维持「筛选命中 X 门」，非筛选时使用 `totals?.count`。
  3. **快捷直达搜索与噪音收敛**：
     - `AcademicScreen` 顶栏 `actions` 增加「搜索课程」图标按钮（`Icons.Rounded.Search`），点击后通过共享 `LazyListState` 滚动至 `filters` 项并借助 `FocusRequester` 自动聚焦输入框；
     - `查看已隐藏` 按钮仅在 `val hiddenCount = data.recordOverrides.patches.count { it.deleted }` 大于 0 时展示，文案显示 `已隐藏 ($hiddenCount)`。

### 3.3 课表 5 天视图周末安排提醒与开学日期引导

- **涉及文件**：`android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/TimetableScreen.kt`
- **现状问题**：
  1. 处于 5 天视图时，周六/周日的课次和考试会被直接隐藏，遇到调休补课、周末见习或周末考试时容易漏看；
  2. `TermSettingsDialog` 的 `DatePicker` 仅允许选择周一，但未给出文案说明，也缺乏快捷选项，用户点击 9 月 1 日（非周一）无效时容易误以为卡死；
  3. 假期或尚未开学时，`WeekTitle` 不容易直接区分当前周与学期外状态。
- **改进设计**：
  1. **5 天视图周末安排提醒**：
     - 抽取纯函数计算当前展示周（`week`）周六与周日（`day in 6..7`）的课次数与考试数：`weekendClassCount` 与 `weekendExamCount`（便于单元测试）；
     - 当 `days == 5` 且两者之和 > 0 时：
       - 顶栏 `5天` 切换胶囊上叠加状态提示点（含考试时用 `Meaning.Warning` 强调色，仅含课程时用 `primary`），并更新 `contentDescription` 包含周末安排数量；
       - 在周课表网格顶部展示一条紧凑可点击的轻提示条（如 `本周周末有 1 场考试、2 次课 · 切换 7 天视图`），点击直接调用 `model.setting(showTimetableWeekendsFlag, true)`。
  2. **开学日期选择器说明与快捷预设**：
     - `TermSettingsDialog` 进入 `DatePicker` 视图时，顶部增加清晰提示文案：`请点选第一教学周的周一（周二至周日不可选）`；
     - 在主面板日期按钮下方增加 3 个 `AssistChip` 快捷预设：`上周一`、`本周一`、`下周一`（基于 `campusZone` 当前日期与 `TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)` 计算），点击直接填入日期并清除错误提示。
  3. **假期 / 未开学态副标题说明**：
     - 在 `WeekTitle` 中，当 `actualWeek != null && actualWeek !in 1..term.weeks` 时，在副标题中显示紧凑状态胶囊或文字：`尚未开学`（`actualWeek < 1`）或 `假期中`（`actualWeek > term.weeks`）。

### 3.4 设置页分割线一致性

- **涉及文件**：`android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/CalendarSettings.kt`
- **改进设计**：为 `CalendarSettings` 中除首行外的所有 `SettingsRow`（授予日历权限、重试日历同步、各类别提醒、导出 ICS 文件）统一补齐 `divider = true`，与 `SettingsScreens.kt` 其他分组样式一致。

---

## 4. Phase 2 详细设计：教务更新闭环与跨页联动

### 4.1 教务更新细化已读、详情直达与历史回看

- **涉及文件**：`ToolkitStore.kt`、`HomeScreens.kt`、`HomeUpdates.kt`、`SyncStatusUi.kt`
- **现状问题**：当前仅首页卡片上的「我知道了」可一次性标为已读（与 `README.md` 描述的“打开详情后自动标为已读”存在偏差）；单条更新弹窗无法跳转到对应业务页，也无法单独标为已读；一旦误点「我知道了」，已保存在 `academic_changes` 表中的变更记录再无界面入口可查。
- **改进设计**：
  1. **只读历史查询（零 Schema 变动）**：
     - 在 `ToolkitDao` 中增加 `recentChanges(limit: Int)`，执行 `SELECT * FROM academic_changes ORDER BY capturedAt DESC, id ASC LIMIT :limit`。同一时间的记录按 `id` 升序排列。
     - `ToolkitStore.recentChanges(limit: Int = 100)` 将条数上限传给 DAO，返回保留 `isRead` 的 `List<StoredChange>`。历史更新页面默认查询最近 100 条记录，再在这 100 条记录内按模块筛选。
  2. **详情弹窗操作闭环**：
     - `HomeDetail.Update` 底部增加操作区：
       - 主按钮「前往查看」：按 `change.kind` 路由：
         - `CaptureKind.Timetable` 打开 `Destination.Timetable`。若对应学期存在，先设置 `model.selectedTerm = change.term`，再用 `change.afterSession?.week ?: change.beforeSession?.week` 确定目标周。新增和调整的课次定位到变更后的周次，取消的课次定位到原周次。两项周次均为空时保留当前周。
         - `CaptureKind.Exams`：打开 `Destination.Exams`；
         - `CaptureKind.Grades` / `CaptureKind.Plan`：打开 `Destination.Grades`；
       - 次按钮「标为已读」：仅在该条未读时显示，调用 `model.update({ markChangesRead(listOf(change.id)) })` 并关闭弹窗。
     - `HomeDetail.Updates`（「查看全部 X 项更新」弹窗）增加底部 `footer`，提供「全部标为已读」按钮（针对当前展示的未读 ID 列表）。
     - `HomeDetail.Course` 与 `HomeDetail.Examination` 中附带的变更提示框（`SheetNoticeBox`）补充「标为已读」操作按钮（或提供开关/明确操作，避免用户未读完就误消；若维持点击详情自动标已读，则需在界面上给出轻量提示“已标为已读，可在同步面板查看历史”——**方案推荐在详情内显式「标为已读」+ 跳转按钮，同时同步更新 `README.md` 描述以保持一致**）。
  3. **历史教务更新回看入口**：
     - 在 `SyncStatusView`（同步状态弹窗与全屏同步进度页）增加「查看历史更新记录」入口；
     - 点击弹出底部弹窗 `HistoryUpdatesSheet`，按时间倒序展示最近 100 条教务变更，顶部提供模块筛选芯片（`全部 / 课表 / 考表 / 成绩 / 教学计划`），每行标注已读/未读胶囊与发生时间，点击仍可进入详情并直达对应页面。

### 4.2 课程进度页：状态筛选、排序与点击直达课表

- **涉及文件**：`CourseProgress.kt`、`CourseProgressScreen.kt`、`ToolkitApp.kt`
- **改进设计**：
  1. **扩展 `CourseSchedule` 模型**：
     - 在 `CourseProgress.kt` 中保存或派生 `nextSessionWeek(now: LocalDateTime): Int?`（返回下一节尚未到达下课时间的课次周次）与 `lastSessionWeek: Int`（最后一节课所在周次）。
  2. **筛选与排序控件**：
     - 筛选芯片：`全部`、`进行中`（`daysUntilEnd(now) != null`）、`有见习`（`observership != null`）、`已结课`（`daysUntilEnd(now) == null`）；
     - 排序切换芯片/按钮：`按结课倒计时`（进行中课程按 `daysUntilEnd` 升序排列，已结课沉底） / `按开课时间`（维持现有默认排序）。
  3. **点击跳转课表对应周**：
     - `CourseProgressScreen` 接收 `onOpenWeek: (Int) -> Unit` 回调（由 `ToolkitApp` 设置 `model.selectedTerm = termId`、`model.selectedWeek = week` 并返回 `Timetable`）；
     - 点击课程卡片即可跳转定位至该课程下一节课所在周（若已结课则定位至最后一节课所在周），并在卡片上提供清晰的 `contentDescription`（如 `定位至第 X 周课表`）。

### 4.3 课表页发现性增强与历史快照检索

- **涉及文件**：`TimetableScreen.kt`
- **改进设计**：
  1. **提升课表工具入口发现性**：
     - 在课表顶栏右侧保留 `5/7天` 切换与「课程进度」，新增「更多（`Icons.Rounded.MoreVert`）」图标按钮（`contentDescription = "课表更多选项"`），打开与 `WeekTitle` 相同的周次与课表工具面板（包含「切换学期」「学期设置」「显示非本周课程」「历史快照与对比」「查看完整考表」），保留 `WeekTitle` 快捷选周体验。
     - 确认窄屏顶栏宽度在 `360 dp` 下不会挤压标题导致严重截断；若空间紧凑，可将工具图标与标题布局按可用宽度自适应，确保主要操作可达。
  2. **历史快照详情支持搜索与周次筛选**：
     - 在 `selected != null`（查看单份历史课表快照）页面顶部增加：
       - 搜索输入框（按课程名、教师、地点过滤）；
       - 周次筛选芯片行（`全部周次` + 快照中包含的各周次，支持横向滚动）。

### 4.4 目标预测原位修改 GPA 目标

- **涉及文件**：`SettingsScreens.kt`、`TargetScreen.kt`
- **改进设计**：
  - 将 `SettingsScreens.kt` 内 `if (editGoals)` 的弹窗逻辑抽离为可复用的 `@Composable internal fun GpaGoalsEditorSheet(data: ToolkitData, model: ToolkitModel, dismiss: () -> Unit)`；
  - 在 `TargetScreen.kt` 的 `GoalPrediction` 展开区域「目标 GPA」一行右侧增加轻量 `TextButton("修改目标")`，点击直接弹出 `GpaGoalsEditorSheet`，保存后 `TargetAnalysis` 与预测值立即重算。

---

## 5. Phase 3 详细设计：教务同步可控性与全局手感

### 5.1 教务同步 WebView 控制栏与单项跳过

- **涉及文件**：`android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/CaptureScreen.kt`
- **改进设计**：
  1. **交互态 WebView 控制栏**：
     - 在 `CampusCapture` 暴露 `val canGoBack: Boolean`（在页面开始/结束/切换时刷新状态）、`fun goBack()` 与 `fun reload()`；
     - 当 `controller.interactive && result == null && failure == null` 时，在顶栏 `actions` 增加：
       - 「网页后退」（`Icons.AutoMirrored.Rounded.ArrowBack`，仅 `canGoBack` 时启用）；
       - 「刷新页面」（`Icons.Rounded.Refresh`，调用 `controller.reload()`）。
  2. **单项响应慢支持手动跳过**：
     - `CampusCapture` 使用单调时钟记录当前模块开始等待的时间。同一模块收到进度消息时保留起始时间，切换模块或重新发起请求时重新计时。等待用户操作的时间不计入网络等待时间。
     - 仅当前台同步满足 `stage == BrowserStage.Fetching && inProgress && position < queue.lastIndex`、当前模块处于 `SyncStep.Active` 且已等待满 10 秒时，`SyncProgress` 才显示「响应较慢？跳过此项继续」按钮。
     - 点击按钮时，`CampusCapture.skipCurrent()` 再次核对当前请求和上述条件，调用 `skip("已手动跳过")` 继续下一项。单模块任务和队列最后一项均按现有超时规则处理。
  3. **网络错误排查提示**：
     - 在 `CaptureError` 遇到连接失败或超时提示时，附加一行辅助说明：`若当前在校外网络，请确认是否需要连接校园 VPN 或稍后重试`。

### 5.2 静默同步异常的非侵入式可见性

- **涉及文件**：`SyncStatusUi.kt`、`HomeScreens.kt`
- **改进设计**：
  1. **顶栏同步图标状态角标**：
     - 在 `SyncStatusButton` 中，当状态为 `SyncIndicatorStatus.NeedsAuth`（`Meaning.Warning` 强调色）或 `SyncIndicatorStatus.PartialOrFailed`（`Meaning.Danger` 强调色）时，使用 Material 3 `BadgedBox` 在图标右上角展示高对比度圆点角标。
  2. **首页可暂时关闭的异常提示条**：
     - 当 `model.backgroundSync.status` 为 `NeedsAuth` 或 `PartialOrFailed` 且当前会话未被用户手动关闭时，在首页内容顶部显示一条紧凑横幅：
       - `NeedsAuth`：`数字徐医登录已过期，离线数据仍可查看` + 「去登录」按钮 + 关闭按钮；
       - `PartialOrFailed`：`部分教务数据同步失败` + 「查看」按钮 + 关闭按钮；
     - 状态恢复为正常或变化（如从 `PartialOrFailed` 变为 `NeedsAuth`）时重置关闭状态。

### 5.3 首页下拉刷新与详情页关键字段复制

- **涉及文件**：`HomeScreens.kt`、`ToolkitModel.kt`、`BackgroundSync.kt`、`Components.kt`、`TimetableScreen.kt`、`AcademicScreens.kt`
- **改进设计**：
  1. **首页下拉刷新**：
     - 使用 Material 3 `PullToRefreshBox` 包裹首页 `LazyVerticalGrid`；
     - 刷新状态绑定 `isRefreshing = model.dormRefreshing || model.backgroundSync.status in setOf(SyncIndicatorStatus.SyncingData, SyncIndicatorStatus.RefreshingSession)`；
     - 下拉触发时：
       - 若已绑定宿舍电表，调用 `model.refreshDormElectricityNow()`；
       - 教务数据通过 `ToolkitModel.refreshAcademicNow()` 手动刷新。该入口独立于 `autoOnLaunch`、`keepSessionAlive` 和自动同步间隔，复用现有数据同步与保存逻辑。应用进入前台时仍由 `checkBackgroundOnForeground()` 调度自动任务。
       - 手动刷新要求教务会话可用、网络已连接且符合 `wifiOnly` 设置。前台采集或后台同步期间禁止重复启动教务任务。宿舍电量和教务数据分别判断刷新条件。
       - 两项均无可执行任务且没有刷新正在进行时，打开同步状态面板，提示用户登录或检查网络。刷新指示器随实际任务结束而关闭。
  2. **详情页关键字段一键复制**：
     - 在 `Components.kt` 的 `SheetInfoRow` 增加可选参数 `copyable: Boolean = false`；
     - 开启后整行支持点击，右侧展示轻量 `Icons.Rounded.ContentCopy` 图标（带 `contentDescription = "复制$label"`），点击使用 `LocalClipboardManager.current.setText(AnnotatedString(value))` 复制并弹出 Snackbar `已复制$label`；
     - 在以下高频字段开启 `copyable = true`：
       - `SessionDetails`：上课地点、任课教师；
       - `ExamDetails`：考试时间、考试地点；
       - 成绩详情 Sheet：课程代码（若有展示行，补充展示课程代码或对现有字段开启复制）。

---

## 6. Phase 4 详细设计：Android 系统级入口（仅 Android）

### 6.1 静态 App Shortcuts（长按桌面图标直达）

- **涉及文件**：
  - 新增 `android/app/src/main/res/xml/shortcuts.xml`
  - 修改 `android/app/src/main/AndroidManifest.xml`（在 `MainActivity` 下声明 `android.app.shortcuts` `<meta-data>`）
  - 修改 `android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/MainActivity.kt`、`ToolkitApp.kt`
- **设计方案**：
  - 提供 3 个静态快捷方式：`课表`（`Destination.Timetable`）、`考表`（`Destination.Exams`）、`宿舍电量`（`Destination.DormElectricity`）；
  - 通过自定义 Intent Action 或 Extra（如 `icu.gxb.xzhmu_toolkit.extra.DESTINATION`）传递目标路由；
  - `MainActivity` 保留 `launchMode="singleTop"`，在 `onCreate` 与 `onNewIntent` 中更新可观察的目标路由状态，待 `ToolkitApp` 的 `model.data != null` 加载完成后消费并导航（一次消费后清空，防止配置变更重复跳转）。

### 6.2 Android 桌面小组件（今日日程 + 宿舍电量）

- **技术选型**：
  - **推荐方案**：原生 `AppWidgetProvider` + `RemoteViews`（结合 Material 3 动态配色 XML 资源 `values-night/`、`values-v31/`）。
    - 优点：零新增第三方依赖（不引入 Glance 与额外运行时）、APK 体积增量极小、与 Room + `ElectricityHistory` 本地读取直接对接、兼容 `minSdk 24` 到 Android 16。
  - **备选方案**：Jetpack Glance（仅在未来需要多尺寸复杂交互列表微件时再考虑引入）。
- **微件规格**：
  - 尺寸：默认 `4×2`，最小 `3×2`，支持横向/纵向缩放；
  - 信息布局：
    - 左侧/主区：复用 `homeAgenda()` 展示「当前/下一节课」（课程名、起止时间、地点、倒计时）；当天无课时展示「明日首节课 / 假期中」；
    - 右侧/副区：若 48 小时内存在考试，优先展示最近一场考试倒计时；否则若已绑定宿舍电表，展示当前余额与预计可用天数（低电量/耗尽态高亮强调）；
  - 刷新机制：
    - 系统 `updatePeriodMillis` 设为 30 分钟（`1800000`）；
    - 应用内完成教务同步保存或宿舍电量刷新后，调用 `ToolkitWidgetUpdater.refresh(context)` 主动触发微件更新；
  - 点击交互：主区点击打开 `Destination.Timetable`，考试/电量副区分别直达 `Destination.Exams` / `Destination.DormElectricity`。

---

## 7. 测试、多端验证与发布规范

### 7.1 单元测试与逻辑抽取

| 测试文件 | 新增覆盖点 |
| --- | --- |
| `TimetableLayoutTest.kt` | 抽取并测试周六/周日课程与考试计数纯函数（含 5 天/7 天、跨周边界、无周末安排） |
| `CourseProgressTest.kt` | `CourseSchedule.nextSessionWeek(now)` 与 `lastSessionWeek` 计算；筛选（进行中/有见习/已结课）与结课倒计时排序 |
| `AcademicTest.kt` | 学位课学期聚合口径与筛选命中自动展开状态推导 |
| `HomeAgendaTest.kt` | 如有涉及首页异常横幅显示优先级，补充对应纯函数断言 |
| `StartupSyncSchedulerTest.kt` | 手动刷新在自动同步和会话保活均关闭、自动同步间隔未到时仍可执行。覆盖会话过期、离线、仅限 Wi-Fi 和采集任务互斥条件 |

### 7.2 Android 仪器化测试

| 测试文件 | 覆盖场景 |
| --- | --- |
| `DormElectricityTest.kt` | 已绑定时概览/图表位于配置项上方且标题行可刷新；未绑定时显示「从剪贴板粘贴」与获取链接折叠指引 |
| `AcademicScreenTest.kt` | 搜索与「不及格」筛选自动展开命中学期；「仅看学位课」表头 GPA 与学分口径一致；顶栏搜索按钮可滚至并聚焦；无隐藏记录时不显示「已隐藏」入口 |
| `HomeAndTimetableTest.kt` | 5 天视图周末有课/考时显示角标与切换提示条并可一键切换 7 天；`TermSettingsDialog` 显示周一说明与快捷芯片；历史快照搜索与周筛选；详情页字段复制 |
| `HomeUpdatesTest.kt` | 验证单条及全部标为已读、历史更新筛选和详情跳转。跨周调课定位到新周次，取消课次定位到原周次 |
| `OnlineCaptureTest.kt` | 在真实 Room 数据库中写入超过 100 条变更，包含相同时间的记录。验证默认查询的数量、顺序、已读状态及备份中的完整记录 |
| `CaptureScreenTest.kt` | 验证等待满 10 秒后可跳过有后续模块的当前项，同一模块的进度消息保持计时，切换模块重新计时，单项任务和最后一项隐藏按钮 |
| `CourseProgressUiTest.kt` | 状态筛选芯片、排序切换与点击卡片跳转课表对应周 |
| `SyncStatusUiTest.kt` | `NeedsAuth` / `PartialOrFailed` 角标与首页异常提示条（含关闭与恢复重置）、下拉刷新期间的指示器及无可执行任务时的同步状态面板 |

### 7.3 跨端构建与真机验证命令

```powershell
# Android 单元测试、Debug APK 与仪器化测试包构建
cd android
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug

# 连接设备或启动模拟器后运行仪器化测试
.\gradlew.bat :app:connectedDebugAndroidTest

# 回到仓库根目录验证 Windows Desktop 共享源码编译与单测
cd ..
.\android\gradlew.bat -p desktop test
```

### 7.4 视觉与交互验收矩阵（按 `AGENTS.md`）

- **屏幕尺寸**：窄屏手机（~360–412 dp）、宽屏平板/折叠屏（≥ 840 dp）；
- **主题模式**：浅色模式与深色模式（同时核查动态配色与徐医蓝主题）；
- **重点核查项**：
  - 滚动流畅度与嵌套滚动无冲突（重点检查首页 `PullToRefreshBox` 与 `LazyVerticalGrid`）；
  - 顶部栏、底部悬浮导航、手势导航条（`navigationBars`）与软键盘（`ime`）内边距无遮挡；
  - 所有弹窗底部操作区（`footer`）在窄屏与大字号下可达、可滚动；
  - 新增控件无障碍标签完整且朗读顺畅。

### 7.5 提交与发版规范

- 遵循 Conventional Commits 1.0.0，按独立能力拆分提交（例如：`feat(dorm): 重排宿舍电量页并支持剪贴板一键粘贴`、`fix(grades): 修复筛选折叠与学位课学期表头口径`、`feat(timetable): 增加 5 天视图周末安排提醒与开学日期预设` 等）；
- 完成阶段功能与修复提交后，单独创建 `chore(release): 2.4.0` 提交更新 `android/version.properties` 与 `CHANGELOG.md`，并打对应 `v2.4.0` 标签触发 GitHub Actions 发布。
