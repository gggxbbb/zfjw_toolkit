# 03 — 教务同步可控性与全局操作手感

**What to build:** 为教务同步 WebView 增加网页后退和刷新操作。当前模块等待满 10 秒且还有后续模块时，允许用户手动跳过当前项。补充校外网络与 VPN 排查提示、顶栏同步状态角标、首页可关闭的异常提示条、下拉刷新和详情字段复制功能。

**Blocked by:** None

**Status:** ready-for-agent

**完成版本** 2.4.0

**Spec:** `../spec.md` §1、§5

## 实施要点

### 1. 教务同步 WebView 控制栏与单项跳过（`CaptureScreen.kt`）
- 在 `CampusCapture` 暴露 `canGoBack`、`goBack()`、`reload()`。
- 交互态（`controller.interactive && result == null && failure == null`）在顶栏 `actions` 增加「网页后退」（按 `canGoBack` 启用）与「刷新页面」。
- `CampusCapture` 使用单调时钟独立记录当前模块的网络等待时间。同一模块收到进度消息时保留起始时间，切换模块或重新发起请求时重新计时。排除等待用户操作的时间。
- 仅当前台同步满足 `stage == BrowserStage.Fetching && inProgress && position < queue.lastIndex`、当前模块处于 `SyncStep.Active` 且已等待满 10 秒时，`SyncProgress` 才显示「响应较慢？跳过此项继续」按钮。
- 点击按钮时，`CampusCapture.skipCurrent()` 再次核对当前请求和上述条件，调用 `skip("已手动跳过")` 继续下一项。
- `CaptureError` 在网络失败/超时时补充辅助说明：`若当前在校外网络，请确认是否需要连接校园 VPN 或稍后重试`。

### 2. 静默同步异常的可见性（`SyncStatusUi.kt`, `HomeScreens.kt`）
- `SyncStatusButton` 使用 Material 3 `BadgedBox`，在 `NeedsAuth`（Warning 色）或 `PartialOrFailed`（Danger 色）时显示清晰的状态圆点角标。
- 首页顶部新增可单次会话关闭的紧凑异常提示条：
  - `NeedsAuth`：`数字徐医登录已过期，离线数据仍可查看` + 「去登录」+ 关闭；
  - `PartialOrFailed`：`部分教务数据同步失败` + 「查看」+ 关闭；
  - 状态变更或恢复时自动重置关闭状态。

### 3. 首页下拉刷新与详情页关键字段复制（`HomeScreens.kt`, `ToolkitModel.kt`, `BackgroundSync.kt`, `Components.kt`, `TimetableScreen.kt`, `AcademicScreens.kt`）
- 首页使用 Material 3 `PullToRefreshBox` 包裹 `LazyVerticalGrid`：
  - 已绑定宿舍电表时触发 `model.refreshDormElectricityNow()`；
  - 教务数据通过独立入口 `ToolkitModel.refreshAcademicNow()` 手动刷新，复用现有同步与保存逻辑。仅自动任务受 `autoOnLaunch`、`keepSessionAlive` 和自动同步间隔约束。
  - 手动刷新要求教务会话可用、网络已连接且符合 `wifiOnly` 设置。前台采集或后台同步期间禁止重复启动教务任务。宿舍电量和教务数据分别判断刷新条件。
  - 两项均无可执行任务且没有刷新正在进行时，打开同步状态面板，提示用户登录或检查网络。刷新指示器随实际任务结束而关闭。
- `Components.kt` 的 `SheetInfoRow` 新增可选参数 `copyable: Boolean = false`。点击可复制的行时，使用 `LocalClipboardManager` 复制字段值，并通过 Snackbar 提示 `已复制$label`。
- 为上课地点、任课教师、考试时间、考试地点与课程代码启用 `copyable = true`。

## 验收清单

- [x] 教务同步顶栏支持网页后退与刷新。有后续模块时，当前模块等待满 10 秒可跳过。进度消息保留计时，切换模块重新计时。单模块任务和最后一项均隐藏跳过按钮。
- [x] 登录过期或部分同步失败时，顶栏显示角标。首页提示条可关闭，也可直达处理页。
- [x] 下拉刷新独立于自动同步、会话保活及自动同步间隔。已检查 Wi-Fi 限制、离线、会话过期和任务互斥。刷新指示器跟随实际任务状态，列表滚动与下拉手势可分别操作。
- [x] 课次、考试、成绩详情中的 5 个字段可复制到剪贴板，复制后显示 Snackbar。
- [x] `SyncStatusUiTest`、`HomeAndTimetableTest`、`CaptureScreenTest` 等测试通过。
- [x] 窄屏、宽屏和明暗主题的模拟器检查通过。

## Comments

2026-12-25 使用数字徐医公开登录页验证网页后退和刷新。在 Android 16 模拟器上关闭自动同步和会话保活，启用 Wi-Fi 限制。下拉刷新在移动网络和离线时分别提示连接 Wi-Fi 和检查网络。恢复 Wi-Fi 后，教务检查启动并提示重新登录。登录后的教务数据采集与真实电表在线查询需要有效账号和绑定信息。
