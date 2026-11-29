# 徐医工具箱

仅供徐州医科大学学生使用的 Android 学业工具箱。界面采用 Jetpack Compose 和 Material You，随系统切换明暗主题，Android 12 及以上支持系统动态配色。

## 使用方法

1. 在首页选择“同步教务数据”，在数字徐医页面完成学校的登录验证。
2. 应用读取成绩、教学计划、课表和考表。登录会话有效时，之后直接选择同步即可重新读取。
3. 核对读取结果并保存。首次保存课表时，设置第一周的周一和学期总周数。有多份教学计划时，按提示选择自己的计划。

- **首页**按当前时间展示即将开始的课程、最近考试、未来七天的课表调整和成绩提醒。
- **成绩**提供总 GPA、学位 GPA、学分、学期趋势及成绩分布。可以新增成绩、对采集记录应用手动修改，或从成绩页面导入 HTML 文件。
- **目标分析**使用成绩和教学计划计算目标绩点，可以模拟多门课程的成绩变化。
- **日程**提供每周课表、课表历史与差异，以及按学期查看的考表。课表入口可以在设置中关闭。
- **设置**可以调整 GPA 目标和最低要求。数据与备份提供完整 JSON 备份、合并导入、替换恢复及成绩 CSV 导出。详见 [数据与备份](docs/data-backup.md)。

已保存的数据可以离线查看。登录验证由学校页面处理，应用将学业数据保存在设备本地。

## 构建与测试

使用 Android Studio 打开 `android` 目录。构建需要 JDK 17 和 Android SDK Platform 36，应用支持 Android 7.0 及以上。

在 `android` 目录执行以下命令。Windows 使用 `gradlew.bat` 执行相同任务。

```sh
bash ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
bash ./gradlew :app:connectedDebugAndroidTest
```

运行设备测试前，请连接 Android 设备或启动模拟器。Debug APK 位于 `android/app/build/outputs/apk/debug/app-debug.apk`。

将 [签名配置示例](android/key.properties.example) 复制为 `android/key.properties` 并填写签名信息，再执行 `bash ./gradlew :app:assembleRelease` 构建发布包。发布包显示 Git 提交和 UTC 构建时间，输出到 `android/app/build/outputs/apk/release/`。

[GitHub Actions 工作流](.github/workflows/ci.yml) 构建 Debug APK 并运行单元测试和 Lint。主分支的签名构建使用 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD`。

领域术语见 [CONTEXT.md](CONTEXT.md)，应用结构决策见 [docs/adr](docs/adr)，版本记录见 [更新日志](CHANGELOG.md)。

## 许可证

[MIT 许可证](LICENSE)。
