# 徐医工具箱

[![Release](https://img.shields.io/github/v/release/gggxbbb/zfjw_toolkit?label=Release)](https://github.com/gggxbbb/zfjw_toolkit/releases/latest)
[![Android CI](https://github.com/gggxbbb/zfjw_toolkit/actions/workflows/ci.yml/badge.svg)](https://github.com/gggxbbb/zfjw_toolkit/actions/workflows/ci.yml)
![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84)
[![License](https://img.shields.io/github/license/gggxbbb/zfjw_toolkit)](LICENSE)

专为徐州医科大学（XZHMU）学生打造的 Android 原生学业与校园生活工具箱，采用 Jetpack Compose 与 Material You 设计，本地优先、支持离线查阅。

## 核心功能

- **首页日程与动态提醒** 按校园时区展示今日课次与当前教学周。当天课程结束后，可按上午、下午、晚上预览明日安排。首页优先显示电量耗尽的宿舍电表与 48 小时内的考试。
- **教务更新** 在详情中选择“前往查看”可打开对应页面。可在课次、考试或更新详情中单独标为已读，也可在首页批量确认。同步面板的“查看历史更新记录”可按模块筛选最近 100 条更新，已读记录仍可查看。
- **每周课表与考表**：支持左右滑动翻周的周课表视图，提供 5 天 / 7 天视图切换、非本周课程显示开关、节次冲突查看，并在课表中直接叠加本周考试；保留历次课表快照并支持课表差异对比（新增、取消及时间、地点、教师变化）；完整学期考表可从首页或课表查看全部考试安排。
- **成绩分析与目标预测**：内置徐州医科大学绩点计算规则（区分总 GPA 与学位课程 GPA、同一课程多次修读按有效记录取历次最高分、免修课程不计入统计并单独展示学分、不及格与疑似异常成绩提醒）；提供学期 GPA 趋势图、成绩分布、课程检索与筛选；结合教学计划在成绩页原位展示毕业学分进度、目标绩点缺口与剩余课程平均 GPA 试算；支持手动新增、修正或隐藏成绩记录，以及导入本地成绩 HTML 文件。
- **教务同步与静默更新**：通过应用内 WebView 打开数字徐医，由用户在学校官方页面完成登录验证后自动采集并保存成绩、教学计划、当前课表和考表（多培养方案支持记忆与标识匹配）；支持在设置中配置启动时自动静默同步、同步间隔、静默刷新登录态以及仅在 Wi-Fi 下后台联网。
- **宿舍电量与低电量预警**：粘贴企业微信水电查询链接即可绑定宿舍电表（支持联网电 / IC 卡电与自动重绑），展示余额、采集时间、今日/近 7 日/月度用电与预计可用天数，识别昨日用电异常波动，并支持自定义低余额与低可用天数预警。
- **数据备份与导出**：支持导出包含历史快照、手动修改、同步变化及已读状态与应用设置的完整 JSON 备份（`xzhmu-toolkit-backup`），导入前自动校验并展示新增、重复与冲突，支持合并导入和单事务替换恢复；同时支持导出 UTF-8 BOM 中文列名的当前/历史成绩 CSV 表格。详见 [数据与备份说明](docs/data-backup.md)。
- **界面与多端适配**：应用随系统切换明暗主题，Android 12 及以上默认采用系统动态配色，可在设置中切换为徐医蓝。手机竖屏使用底部悬浮导航。窗口宽度达到 840 dp，或宽度达到 600 dp 且高度小于 480 dp 时，主导航移至侧边，页面按可用空间安排内容。

## 下载与安装

1. 前往 [GitHub Releases](https://github.com/gggxbbb/zfjw_toolkit/releases/latest) 下载最新签名安装包 `xzhmu-toolkit-<version>.apk`（可结合同页附带的 `SHA256SUMS` 校验文件完整性）。
2. 系统要求：Android 7.0（API 24）及以上；Android 12（API 31）及以上支持系统动态配色。
3. 应用内更新检查：可在「设置 → 关于 → 检查更新」检查 GitHub 上的最新稳定版。

## 快速上手

1. **同步教务数据**：打开应用后进入教务同步入口，在数字徐医页面完成学校登录验证，应用将自动读取并保存成绩、教学计划、课表和考表；若学校提供多份培养方案，按提示选择对应方案（后续自动匹配）。
2. **设置学期起止**：获取新学期课表后，在首页或课表设置第一教学周的周一日期与总教学周数，以便准确计算当前教学周与今日课次。
3. **绑定宿舍电表（可选）**：前往「设置 → 宿舍电量与预警」，粘贴企业微信水电查询链接完成绑定，即可在首页与详情页查看余额、用量与低电量提醒。
4. **个性化配置（可选）**：在「设置」中调整 GPA 目标与最低要求、自动静默同步策略及主题配色偏好。

## 隐私与数据安全

- **本地优先存储**：所有成绩快照、课表快照、考表、教学计划、宿舍电量历史与应用设置均保存在设备本地 Room 数据库中，断网亦可离线查阅，不依赖任何第三方后端服务器。
- **学校页面直连认证**：数字徐医登录验证全程由学校官方页面在应用内 WebView 中处理，应用不收集或保存用户的账号与密码。
- **最小网络访问**：应用联网仅用于用户触发或配置的学校教务同步、宿舍水电查询，以及用户主动点击的 GitHub 版本更新检查。

## Windows 桌面版（实验性）

Windows x64 桌面版使用 Compose Multiplatform，与 Android 共用学业页面、业务规则、Room 数据库定义和 JSON 备份格式。运行需要 Microsoft Edge WebView2 Runtime。应用数据保存在 `%LOCALAPPDATA%\XzhmuToolkit`，可通过「设置 → 数据与备份」导入 Android 导出的完整备份。

在仓库根目录使用 JDK 17 构建：

```powershell
.\android\gradlew.bat -p desktop createDistributable
```

构建完成后，双击 `desktop\build\compose\binaries\main\app\XzhmuToolkit\XzhmuToolkit.exe`。复制到其他电脑时，请复制整个 `XzhmuToolkit` 文件夹，其中包含运行环境。使用 `packageExe` 构建 Windows 安装包。

教务同步在独立的 WebView2 窗口打开数字徐医。日历设置支持导出 ICS，也可以在数据变更时自动更新本地课表和考表日历文件。

## 开发与构建

### 环境要求

- Android Studio
- JDK 17
- Android SDK Platform 36（`minSdk 24` / `targetSdk 36`）
- Node.js 24（仅运行教务采集脚本测试时需要）

### 常用命令

Android 工程位于 `android/` 目录，Debug 构建带有 `.dev` 应用 ID 后缀，可与正式发布版共存安装。以下命令均在 `android/` 目录下执行（Windows PowerShell / CMD 请将 `bash ./gradlew` 替换为 `.\gradlew.bat`）：

```sh
# 构建 Debug APK、运行单元测试并执行 Lint 检查
bash ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug

# 运行设备/模拟器仪器化测试（需先连接设备或启动模拟器）
bash ./gradlew :app:connectedDebugAndroidTest
```

Debug APK 输出路径为 `android/app/build/outputs/apk/debug/app-debug.apk`。

运行教务采集脚本单元测试：

```sh
cd android/app/src/test/javascript
npm ci --ignore-scripts
npm test
```

### 构建正式签名包

1. 将 [签名配置示例](android/key.properties.example) 复制为 `android/key.properties`，并填写 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`。
2. 在 `android/` 目录执行：

```sh
bash ./gradlew :app:assembleRelease
```

Release 构建默认开启代码与资源裁剪，并自动注入当前 Git 提交哈希与 UTC 构建时间，产物输出至 `android/app/build/outputs/apk/release/`。

## 版本管理与 CI/CD

- **版本配置**：版本号统一维护于 [android/version.properties](android/version.properties)。`versionName` 遵循 [语义化版本 2.0.0](https://semver.org/spec/v2.0.0.html)，每次发布需同步递增 `versionCode`。
- **持续集成**：[Android CI 工作流](.github/workflows/ci.yml) 在 PR 与推送至 `main` 时自动构建 Debug 与测试 APK、运行单元测试、Lint、Room Schema 校验及 Node.js 采集脚本测试。
- **自动发布**：推送与 `versionName` 一致的 `v*` 标签（例如 `v2.1.0` 或 `v2.1.0-rc.1`）时，CI 会构建并签名 Release APK、使用 `apksigner` 与 `apkanalyzer` 校验签名及版本号，随后自动发布包含 `xzhmu-toolkit-<version>.apk` 与 `SHA256SUMS` 的 GitHub Release（包含预发布标识的标签自动标记为 Pre-release）。
- **发布签名 Secrets**：GitHub Actions 发布签名需配置 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD`。

## 技术栈与文档索引

- **核心技术栈**：Kotlin 2.2 · Jetpack Compose & Material 3 · Room · AndroidX WebKit · Vico · Jsoup · Gson · Apache Commons CSV
- **项目文档**：
  - [领域术语（CONTEXT.md）](CONTEXT.md)
  - [架构决策记录（docs/adr）](docs/adr)：[教务同步](docs/adr/0001-campus-sync.md) · [Material You 界面](docs/adr/0002-material-you.md) · [Room 本地数据](docs/adr/0003-room.md)
  - [数据与备份说明（docs/data-backup.md）](docs/data-backup.md)
  - [更新日志（CHANGELOG.md）](CHANGELOG.md)

## 免责声明与许可证

本项目为徐州医科大学学生开源自研的非官方工具，成绩与绩点统计及预测结果仅供参考，一切学业信息请以学校教务系统官方公布为准。

本项目基于 [MIT 许可证](LICENSE) 开源。
