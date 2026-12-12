# ModAVDLauncher

**简体中文** | [English](README.en.md)

[ModAVD](https://github.com/ModAVD/ModAVD) 的应用列表桌面（`com.modavd.applist`）。开机或按主页键直接显示按名称排序的应用网格。安装、卸载应用后，网格会自动刷新。再按主页键回到顶部，按返回键会停留在桌面。没有时钟页、搜索和小部件。

## 更换背景

首次打开会看到暮色山景。长按桌面空白处或任意图标，打开「桌面背景」。

- 选「更换系统壁纸…」，在安卓里给**主屏幕**设置壁纸。直接从安卓设置里更换也可以。只换锁屏壁纸不会改变桌面。
- 选「显示当前系统壁纸」，可以用安装桌面前已经设好的壁纸。
- 选「恢复山景背景」，桌面会重新绘制山景，安卓里的壁纸仍会保留。

桌面只记录主屏幕壁纸的编号，不读取或改写壁纸图片。

## 构建

清单在 [launcher/AndroidManifest.xml](launcher/AndroidManifest.xml)，源码在 [launcher/src/](launcher/src/)。支持 Android 8.0（API 26）及以上，目标 API 35。

在 Windows 上准备 PowerShell 5.1 或更新版本、JDK 17 或更新版本，以及 Android SDK 的 `build-tools;36.1.0` 和 `platforms;android-36`。设置 `ANDROID_HOME` 后，在仓库根目录运行以下命令，无需 Gradle。

```powershell
.\build.ps1 -SdkRoot $env:ANDROID_HOME
```

当前版本为 `1.1.0`（`versionCode=2`），默认输出 `out\com.modavd.applist_2.apk`。省略 `-KeyStore` 时，脚本首次构建会在 `out\keys\` 生成开发密钥。开发签名的 APK 不能覆盖正式签名的版本，请用新建的测试实例验证。

## 签名与随包分发

桌面尚未接入 ModAVD 的自动发版流程。维护者在本机用与宿主输入法相同的正式密钥签名，向构建脚本传入 `-KeyStore`、`-KeyAlias` 和 `-KeyPassFile`。指定的密钥文件不存在时，构建会停止。密钥和口令文件留在仓库外。

1. 更新桌面时，递增清单的 `versionCode` 并更新 `versionName`。保留正式签名的 APK，在 `release/` 记录文件名和 SHA-256。当前版本见 [1.1.0.SHA256SUMS.txt](release/1.1.0.SHA256SUMS.txt)。
2. 将同一份 APK 放入整包的 `components\`，同步主仓的 `tools/pubrel/config/components.SHA256SUMS.txt`、第三方说明和随包许可。
3. 核对 [ModAVDManager](https://github.com/ModAVD/ModAVDManager) 的 `internal/root/root.go`。其中的 `LauncherAPKName`、`LauncherAPKSize`、`LauncherVersionCode` 和 `LauncherVersion` 应与这份 APK 一致。

配套管理器在首次开机时安装桌面并设为主页。老实例重新开机时，只有记录和安卓默认主页仍指向同一个 µLauncher 或 Pixel 桌面时才会迁移。接管运行中的实例、补做开机设置时都跳过迁移。详见 [ModAVD/ModAVD#385](https://github.com/ModAVD/ModAVD/issues/385)。

## 参与和许可

请在 [ModAVD/ModAVD](https://github.com/ModAVD/ModAVD/issues) 提交问题。桌面代码的改动在本仓库提 PR，参与说明见[贡献指南](https://github.com/ModAVD/ModAVD/blob/main/CONTRIBUTING.md)。

基于 Alexey Grigorev 的 [android-app-list](https://github.com/alexeygrigorev/android-app-list)，采用 [MIT 许可](LICENSE)。上游来源和改动见 [NOTICE](NOTICE)。APK 仅使用 Android SDK，不包含第三方库。
