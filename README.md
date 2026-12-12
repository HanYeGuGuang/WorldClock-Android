# WorldClock 世界时钟（Android）

Android 世界时钟：通过各国 NTP 授时服务器校准时间（断网自动回退系统时间），显示 13 个城市的当前时间与日期，每秒刷新。纯 Java 实现，不依赖任何第三方库。

其他平台在各自的仓库：

- [WorldClock-iOS](https://github.com/HanYeGuGuang/WorldClock-iOS) —— iOS（SwiftUI）
- [WorldClock-Linux](https://github.com/HanYeGuGuang/WorldClock-Linux) —— Linux 终端版（C）
- [WorldClock-Windows](https://github.com/HanYeGuGuang/WorldClock-Windows) —— Windows 桌面版（Win32）

## 功能

- 本机时间大字显示（含时区 ID）
- 13 个城市/地区的时间与日期：北京、东京、首尔、新加坡、迪拜、莫斯科、伦敦、巴黎、纽约、芝加哥、洛杉矶、悉尼、奥克兰
- 每个城市显示 `UTC±HH:MM` 偏移，自动跟随夏令时
- NTP 网络校时：内置 23 个授时服务器，可手动选择，启动时校时并每 10 分钟自动重校
- 状态栏显示当前使用的服务器、时差与网络延迟；校时失败不影响使用
- 深色界面，纯 Java 实现，不依赖任何第三方库

## 下载安装

安装包和源码包都在 [Releases](https://github.com/HanYeGuGuang/WorldClock-Android/releases/latest) 页面，仓库里不存二进制文件。

最新版本 **v2.0**：

- `WorldClock-2.0-debug.apk` — 安装包（debug 签名，可直接安装，141 KB）
- `WorldClock-2.0-source.zip` — 完整工程源码压缩包（含 gradlew，176 KB）

下载直链：

```text
https://github.com/HanYeGuGuang/WorldClock-Android/releases/download/v2.0/WorldClock-2.0-debug.apk
https://github.com/HanYeGuGuang/WorldClock-Android/releases/download/v2.0/WorldClock-2.0-source.zip
```

安装：把 APK 传到手机后点击安装（需允许「安装未知来源应用」），或用 adb：

```bash
adb install -r WorldClock-2.0-debug.apk
```

> **注意**：v2.0 的包名已从 `com.example.worldclock` 改为 `com.hanyeguguang.worldclock`，两个版本会被系统视为两个不同应用。装过 v1.x 的机器请先卸载旧版，否则桌面会出现两个「世界时钟」。

## 权限说明

- `android.permission.INTERNET` —— 仅用于 UDP 向 NTP 服务器请求时间；无网络时自动使用系统时间，应用照常运行
- 无其它权限，不采集、不上传任何数据

## 编译

环境要求：JDK 17+、Android SDK（platform 34、build-tools 34.0.0）。

```bash
# 在项目根目录（含 build.gradle 的目录）创建 local.properties
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

也可以直接用 Android Studio 打开本仓库（File → Open），等待 Gradle Sync 完成后点击运行。

## 工程结构

```text
build.gradle                 根构建脚本（AGP 8.5.2）
settings.gradle              仓库与模块声明
gradle.properties            JVM 参数、AndroidX 开关
gradlew / gradlew.bat        Gradle Wrapper 启动脚本
gradle/wrapper/              wrapper jar 与配置
app/build.gradle             应用模块：applicationId / SDK 版本 / Java 17
app/src/main/AndroidManifest.xml
app/src/main/java/com/hanyeguguang/worldclock/MainActivity.java   界面、城市列表、自动校时调度
app/src/main/java/com/hanyeguguang/worldclock/NtpClient.java      SNTP 客户端（UDP 123）
app/src/main/res/mipmap-*/   启动图标（48~192 px）
```

## 技术要点

- `NtpClient`：发送 48 字节 SNTP 请求，读取服务器接收/发送时间戳（含 2036 年纪元回绕处理），用 `((t1-t0)+(t2-t3))/2` 算时差、`(t3-t0)-(t2-t1)` 算往返延迟；校验响应 mode 与 stratum，异常一律返回 null
- `MainActivity`：`Handler` 对齐整秒刷新，另有一条 10 分钟周期的自动校时任务；`onPause` 停止，`onResume` 恢复
- 校时服务器选择保存在 `SharedPreferences`，默认「自动」（按列表顺序逐个尝试直到成功）
- 界面用 `LinearLayout` / `TextView` / `Spinner` 代码构建，无 XML 布局
- `minSdk 21`、`targetSdk 34`、`compileSdk 34`、`versionCode 3`、`versionName 2.0`

## 版本历史

- **v2.0**（2026-12-12）：包名迁移为 `com.hanyeguguang.worldclock`（需卸载旧版）；城市时间、NTP 校时与自动同步逻辑重写，刷新与失败回退更稳定；iOS / Linux / Windows 端拆分为独立仓库
- **v1.1**（2026-12-11）：新增 NTP 网络校时、服务器选择与 10 分钟自动同步；新增 INTERNET 权限
- **v1.0**（2026-12-11）：首个版本，纯本地时区换算

## 许可

个人练习项目，可自由使用与修改。