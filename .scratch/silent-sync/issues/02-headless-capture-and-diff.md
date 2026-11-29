# 02 — 后台采集、探活与差异核对

**What to build:** 复用学校 WebView 采集流程，分别执行后台数据同步和会话探活，将发现的变化暂存并接入现有核对页。

**Blocked by:** 01

**Status:** ready-for-agent

**Spec:** `../spec.md` §2、§3.2–3.3、§4.2

## 验收清单

- [x] 应用进入前台时按调度结果执行任务。后台运行、超时、取消和销毁 WebView 独立于全局忙碌状态。
- [x] 遇到登录或人工选择时更新状态。手动采集接管会话，保持现有登录、采集和保存流程。
- [x] 成绩、教学计划、考表和课表逐项比较。无变化时仅更新已检查时间。发现变化时暂存，核对确认后以事务写入。
- [x] 构建、单元测试与真实 Room 差异验证通过。

## Comments

- 新增 `HeadlessCapture.kt`、`SilentSyncReview.kt` 与 `SilentSyncReviewTest.kt`，更新 `CaptureScreen.kt`、`MainActivity.kt`、`ToolkitStore.kt` 和教务同步说明。
- `gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过。模拟器通过 3 项设备测试，覆盖首页与课表、学业和真实 Room 差异检查，验证了无变化时仅更新检查时间、暂存内容经确认才写入及过期核对保护。
