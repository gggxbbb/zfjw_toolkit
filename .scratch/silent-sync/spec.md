# 启动静默同步、会话保活与顶栏同步状态指示器规范

## 1. 背景与核心目标

当前徐医工具箱的教务数据采集（[CaptureScreen.kt](../../android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/CaptureScreen.kt)）全部依赖用户手动点进同步页在前台触发 WebView；同时徐州医科大学教务链路采用 `authserver.xzhmu.edu.cn`（CAS）→ `ehall.xzhmu.edu.cn`（办事大厅）→ `jwpt.xzhmu.edu.cn`（正方教务）三段认证，其中 `jwpt` 会话空闲时极易超时失效。

本规范旨在不影响日常查课体验的前提下，引入两项可独立控制的后台能力及三层配套 UI：

1. **启动时后台静默同步（方案 A：静默拉取 + 暂存待核对）**：在应用启动（或距上次成功同步超过设定间隔）时于后台静默检查教务更新；无变化时不打扰用户，发现成绩/教学计划/考表/课表变化时暂存待核对结果并在首页与顶栏温和提示，严格遵守 [0001-campus-sync.md](../../docs/adr/0001-campus-sync.md)“用户确认后在 Room 中保存”的原则。
2. **启动时静默检测并刷新登录态（会话保活）**：在启动时以最小代价探测 `jwpt.xzhmu.edu.cn` 会话活性；若 `jwpt` 超时但 CAS 仍有效，则通过隐藏 `ehall` + `portal.js` 握手无感重签 Cookie 并 `CookieManager.flush()`；若 CAS 也已过期，仅在顶栏温和提醒。

---

## 2. 核心体验与工程红线

1. **绝不复用全局 `LocalBusy`**：
   - `MainActivity.kt` 中的 `LocalBusy` 会禁用顶部返回、底栏切换与设备物理返回键。
   - 后台静默同步与登录态刷新必须由独立的 `BackgroundSyncState` 驱动（托管于 `ToolkitModel`），同步期间用户可正常浏览课表、考表、成绩和设置，完全零阻塞。
2. **登录过期绝不自动弹窗打断**：
   - 后台探测或静默同步若被重定向到 `authserver.xzhmu.edu.cn` 或 `login_slogin`，立即安静中止后台任务，将状态置为 `NeedsAuth`，**禁止**自动拉起全屏登录页或中断用户当前阅读。
3. **无网/弱网静默降级**：
   - 启动时若无网络连接（或未满足“仅 Wi-Fi 联网”条件），静默跳过并记录 `Offline` / 未触发原因，不在首页弹出错误弹窗或红色警告条。
4. **合并去重与防抖冷却**：
   - 若本次启动已满足自动数据同步条件并触发 `DataSync`，本身就会经过认证与 Cookie 刷新流程，**不重复**触发独立的 `SessionKeepAlive`；
   - 单独的 `SessionKeepAlive` 内置短冷却（默认 **45 分钟**），避免短时间反复切回应用造成高频请求或耗电；
   - 若本机从未登录过（`CookieManager` 在 `xzhmu.edu.cn` 域名下无任何有效 Cookie），直接跳过探测与静默同步，标记会话状态为 `NotSignedIn`。
   - 明确告知用户边界：学校 CAS 存在服务端最大有效期上限，应用文案须表述为“保持登录态 / 刷新会话”，而非“永久免登录”。
5. **前台与后台互斥**：
   - 一旦用户主动进入 `CaptureScreen` 或点击重试/登录，立即取消正在运行的后台静默任务并接管 Cookie 与后续状态；前台手动同步完成后，同步刷新 `BackgroundSyncState` 中的各模块时间戳与 `SessionStatus.Valid`。
6. **零 Room Schema 破坏**：
   - `ToolkitDatabase` 版本与实体表定义保持原样。新增设置项与持久化时间戳复用 `settings` 表，注册进 `ToolkitStore.kt` 的 `preferenceLabels`，完整备份按当前格式校验。

---

## 3. 后台状态机与数据结构设计

### 3.1 设置项定义（`ToolkitStore.kt` & `Backup.kt`）

在 `ToolkitStore.kt` 新增设置键并注册到 `preferenceLabels`：

| 常量名 | Key | 类型 | 默认值 | 说明 |
| :--- | :--- | :--- | :--- | :--- |
| `autoSyncOnLaunchFlag` | `"sync.auto_on_launch"` | `Boolean` | `false` | 启动时自动静默同步开关（首次手动同步成功后可引导开启） |
| `autoSyncIntervalHoursKey` | `"sync.auto_interval_hours"` | `Int` | `12` | 静默同步冷却间隔（支持 `0`=每次启动、`6`、`12`、`24`） |
| `keepSessionAliveFlag` | `"sync.keep_session_alive"` | `Boolean` | `false` | 启动时静默检测并刷新数字徐医 Cookie |
| `backgroundSyncWifiOnlyFlag` | `"sync.wifi_only"` | `Boolean` | `false` | 限制静默同步与登录态刷新仅在 Wi-Fi 下执行 |
| `lastSilentSyncAtKey` | `"sync.last_silent_at"` | `Long` | `0L` | 上次成功静默检查教务数据的时间戳（epoch 秒） |

> 完整备份包含上述五个键。`Backup.kt` 按布尔值、0/6/12/24 小时间隔和非负整数时间戳校验相应字段。

### 3.2 后台状态模型（托管于 `ToolkitModel`）

```kotlin
internal enum class SyncIndicatorStatus {
    Idle,               // 常态无更新
    RefreshingSession,  // 正在静默刷新登录态（顶栏保持安静，不展开文字胶囊）
    SyncingData,        // 正在静默采集四项数据
    UpToDate,           // 刚刚完成检查且无变化（首页展示 2 秒后自动收敛为 Idle）
    PendingReview,      // 方案 A：拉取到新变化，已暂存等待用户核对保存
    NeedsAuth,          // 检测到登录态过期，需用户主动点开重新登录
    PartialOrFailed,    // 部分或全部模块失败（如校内服务异常）
    Offline,            // 本次启动因无网或非 Wi-Fi 跳过
}

internal enum class SessionHealth { Unknown, NotSignedIn, Valid, Expired }

internal data class ModuleSyncState(
    val kind: CaptureKind,
    val status: SyncStep,           // Pending / Active / Complete / Skipped
    val checkedAt: Long? = null,
    val summary: String = "",       // 例如 "无变化" / "新增 2 条成绩" / "调整 1 次课"
)

internal data class PendingSyncReview(
    val capturedAt: Long,
    val batch: CaptureBatch,
    val timetableReview: TimetableReview?,
    val hasGradeChanges: Boolean,
    val hasPlanChanges: Boolean,
    val hasExamChanges: Boolean,
    val timetableChangeCount: Int,
    val issues: List<String>,
) {
    val hasAnyUpdate: Boolean
        get() = hasGradeChanges || hasPlanChanges || hasExamChanges ||
            timetableChangeCount > 0 || (timetableReview != null && timetableReview.term == null)
}
```

### 3.3 启动调度与差异判定规则

1. **启动触发时机**：在 `MainActivity` 首次加载 `ToolkitData` 完成（`data != null`）且应用进入前台后，由 `ToolkitModel` 调度一次启动检查（内部维护内存级 `lastKeepAliveAttemptElapsedMs` 防抖）：
   - 检查是否有 `xzhmu.edu.cn` Cookie；若无，置 `sessionHealth = NotSignedIn`，直接结束。
   - 检查网络与 `wifi_only` 约束；若不满足，置 `Offline` 并结束。
   - 判断 `autoSyncOnLaunchFlag` 且 `(now - lastSilentSyncAt) >= intervalHours * 3600`：
     - 满足 → 启动 `DataSync` 后台隐藏 WebView 队列（抓取 `Grades` / `Plan` / `Exams` / `Timetable`）；
     - 不满足但 `keepSessionAliveFlag` 开启且距上次探活 ≥ 45 分钟 → 启动 `SessionKeepAlive`（访问轻量 `jwpt` 检查页，若被送回 `ehall` 则注入 `portal.js` 握手并在进入 `jwpt` 后 `CookieManager.flush()`，不拉取业务列表）。
2. **后台隐藏 WebView 生命周期**：
   - 使用 Application Context 创建无窗口依赖的轻量调度器（或托管在 Activity 可感知但脱离路由栈的独立视图容器中，销毁时确保 `stopLoading()` + `destroy()`），并复用现有 `assets/capture/*.js` 脚本与解析逻辑，保证解析口径 100% 一致。
   - **重要**：任何脚本抛出 `action`（例如需要用户点击选择教学计划、需要输入验证码或登录）或跳转 `authHost` 时，后台任务**不展示页面**，而是：
     - 若为登录验证（`authHost` / `login_slogin`）→ 标记 `NeedsAuth` + `SessionHealth.Expired`；
     - 后台教学计划采集优先按已确认保存的培养方案标识精确匹配当前选项。已保存的方案无法匹配，或从未保存标识且存在多个可选方案时，`plan.js` 发出 `action`，后台跳过教学计划并提示在前台选择。
3. **方案 A 差异比对与静默更新**：
   - 拉取完成拿到 `CaptureBatch` 后，在 `Dispatchers.IO` 与当前 `ToolkitStore` 数据逐项比对：
     - **成绩**：`batch.grades` 与最新一次 `GradeSnapshot` 对比（课程 key、分数、学分、修读条目集合是否有差异）；
     - **教学计划**：`batch.plan` 与 `data.rawPlan` 对比；
     - **考表**：`batch.exams` 与同 `term` 已有 `ExamSchedule` 的考试列表对比；
     - **课表**：复用 `diffTimetable(latest?.sessions, captured.sessions)`，若差异非空或属于尚未设置开学周一的新学期（`term == null`），判定为有更新。
   - **完全无变化**：仅静默更新已检查时间戳（如考表/课表 `checkedAt`、`lastSilentSyncAt`），指示器短暂显示 `UpToDate`（2 秒）后恢复 `Idle`。
   - **存在任意变化**：封装 `PendingSyncReview` 存入 `ToolkitModel.pendingSync`，指示器切为常驻 `PendingReview`，首页顶部出现非打扰待核对通知条；**未经用户点击核对与保存，绝不写入新成绩快照、新课表快照或新考表**。

---

## 4. 三层配套 UI 规范

所有视觉元素严格沿用 [Theme.kt](../../android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/Theme.kt) 与 [Components.kt](../../android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/Components.kt) 中的 `ToolkitCard`、`StatusPill`、`ToolkitBottomSheet`、`Meaning` 语义色与 `tnum` 排版。

### 4.1 第 1 层：顶栏可变形态同步指示器（`SyncStatusButton`）

- **首页顶栏形态（Morphing Pill）**：使用 `AnimatedContent` + `Modifier.animateContentSize()`，放在首页 `ToolkitScreen` 的 `actions` 位置（取代目前静态的 `IconButton(Icons.Rounded.Sync)`）：
  - `Idle` / `Offline`：紧凑圆形 `IconButton`（`Icons.Rounded.Sync`）。
  - `RefreshingSession`：保持 `Icons.Rounded.Sync`（可配极轻旋转或保持安静），**不展开文字胶囊**，避免每次启动闪烁扰民。
  - `SyncingData`：`Surface(CircleShape, surfaceContainerHigh)` 胶囊，内含 `14.dp` `CircularProgressIndicator` + 等宽数字计数（如 `2/4`）。
  - `UpToDate`：`Meaning.Success` 胶囊 `✓ 已是最新`，展示 2 秒后自动收拢回 `Idle`。
  - `PendingReview`：`Meaning.Info`（或 `Success`）高亮胶囊，如 `● 2 项更新`（可点击打开同步状态抽屉）。
  - `NeedsAuth`：`Meaning.Warning` 琥珀色胶囊 `🔒 需登录`。
  - `PartialOrFailed`：`Meaning.Danger` 红色胶囊 `同步异常`（或红色警示徽标）。
- **日程（课表 / 考表）与学业顶栏形态（Compact Icon）**：
  - 由于课表顶栏已有 `5/7天切换` 与 `⋮ 更多`，学业顶栏已有 `数据管理`，这些页面的同步按钮保留为紧凑图标尺寸：
    - `SyncingData`：同步图标外圈叠加 `20.dp` 细 `CircularProgressIndicator`；
    - `PendingReview` / `NeedsAuth` / `PartialOrFailed`：图标右上角叠加 `8.dp` 对应语义色小圆点（Info 蓝 / Warning 琥珀 / Danger 红）；
  - 点击动作统一改为打开 **同步状态中心 BottomSheet**（若完全 `Idle` 且用户习惯直达，BottomSheet 内主按钮一键进同步页，或长按/次按钮直接同步）。
- **无障碍**：每种状态动态生成精确中文 `contentDescription`（例如 `"正在后台同步第 2 项，共 4 项，点击查看详情"`、`"数字徐医登录已过期，点击处理"`）。

### 4.2 第 2 层：同步状态中心（`SyncStatusSheet`）

基于 `ToolkitBottomSheet("教务数据同步", ...)` 实现：

1. **顶部总览**：左侧显示上次成功同步相对时间（如 `今天 14:58 · 3 分钟前` 或 `尚未同步`），右侧用 `StatusPill` 展示当前总状态。
2. **数字徐医会话状态条**：
   - `Valid`：Success 柔和容器条，`数字徐医会话有效 · 刚刚已刷新`（或 `X 分钟前检查`）；
   - `Expired`：Warning 柔和容器条，`数字徐医登录已过期，离线数据仍可正常查看`；
   - `NotSignedIn`：Neutral 容器条，`尚未登录数字徐医，点击下方开始首次同步`。
3. **4 模块状态清单**：依次列出 `成绩` / `教学计划` / `考表` / `课表` 四张紧凑行卡片，显示各自图标、状态 `StatusPill`（无变化 / 新增 X 条 / 调整 X 次 / 进行中 / 失败跳过）。
4. **上下文操作区（底部固定 Footer）**：
   - `PendingReview`：主按钮 `核对并保存更新`（直接进入带预填 `PendingSyncReview` 的核对视图，复用 `CaptureReviewContent` 展示独立的新增/取消/调整标签与开学周一设置），次按钮 `重新同步全部`；
   - `NeedsAuth`：主按钮 `去登录数字徐医`（直接打开 `CaptureScreen` 登录态修复流程）；
   - `PartialOrFailed`：展示失败明细 + 主按钮 `重试同步` + 次按钮 `重新登录数字徐医`；
   - `SyncingData` / `RefreshingSession`：主按钮 `切至前台查看` / 次按钮 `取消后台同步`；
   - `Idle` / `UpToDate` / `Offline`：主按钮 `立即同步全部` + 次文字按钮 `自动同步设置`（跳转到设置页）。

### 4.3 第 3 层：首页非打扰待核对通知条（方案 A）

当 `model.pendingSync != null` 且存在更新时，在首页内容流顶部（焦点 Hero 卡上方）以 `AnimatedVisibility` 展示一张紧凑的提示卡片：

- 左侧带同步更新图标与摘要标题，例如 `检测到教务数据更新`；
- 中部以 `FlowRow` 展示结构化差异标签：
  - 若有课表变化，直接复用 `ChangeTotals` 展示独立分色的 `新增 X`、`取消 Y`、`调整 Z` 胶囊；
  - 若有新成绩/考表/教学计划，补充对应 `StatusPill`（如 `新成绩`、`考表更新`）；
- 底部/右侧紧凑操作行：主按钮 `去核对`（直接打开带暂存数据的核对页确认并落库）+ 文字按钮 `稍后`（仅收起首页条，右上角 `PendingReview` 胶囊仍保留以便随时找回）。

---

## 5. 设置页配套 UI（`SettingsScreens.kt`）

在设置页中，在「外观与显示」与「学业目标」之间新增 `SettingsGroup("同步与会话")`：

1. **`启动时自动静默同步`**（`SettingsRow` + `Switch`，图标 `Icons.Rounded.Sync`）：
   - 副标题：`打开应用时在后台检查教务更新，发现变化后提醒核对`
2. **`自动同步间隔`**（`SettingsRow` 点击弹出 `ToolkitPickerSheet`，图标 `Icons.Rounded.Schedule`）：
   - 仅当开启 `启动时自动静默同步` 时可交互，选项：`每次启动` / `每 6 小时` / `每 12 小时（推荐）` / `每 24 小时`
3. **`启动时静默刷新登录态`**（`SettingsRow` + `Switch`，图标 `Icons.Rounded.Key` 或 `VerifiedUser`）：
   - 副标题：`后台轻量化检测并续期数字徐医 Cookie，减少手动重登；过期时仅温和提醒`
4. **`仅在 Wi-Fi 下后台联网`**（`SettingsRow` + `Switch`，图标 `Icons.Rounded.Wifi`）：
   - 副标题：`限制上述静默同步与登录态刷新仅在连接 Wi-Fi 时执行`

---

## 6. 建议的后续实施拆分

本规范后续落地时，建议拆分为 3 个独立工单：

1. **`01-sync-settings-and-state`** 为 `ToolkitStore.kt` 和 `Backup.kt` 新增设置键和当前备份格式，定义 `ToolkitModel` 的 `BackgroundSyncState`，实现 Wi-Fi、Cookie 和冷却检查，并验证调度和 Room 备份。
2. **`02-headless-capture-and-diff`**：将 `CaptureScreen.kt` 中的 WebView 采集引擎与解析流程抽离为可复用的后台无头执行器（支持 `DataSync` 与轻量 `SessionKeepAlive`）、方案 A 差异比对引擎与 `PendingSyncReview` 暂存及转前台核对入口。
3. **`03-sync-indicator-and-settings-ui`**：实现顶栏 `SyncStatusButton`、同步状态中心 `SyncStatusSheet`、首页待核对通知条、设置页「同步与会话」分组及多场景模拟器 UI 验收。
