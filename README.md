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

当前版本为 `1.1.0`（`versionCode=2`），默认输出 `out\com.modavd.applist_2.apk`。省略 `-KeyStore` 时，脚本首次构建会在输出目录的 `keys\` 下生成开发密钥。指定 `-OutDir` 可以把产物和开发密钥一起放到临时目录。开发签名的 APK 不能覆盖正式签名的版本，请用新建的测试实例验证。

## 签名与随包分发

维护者在本机用与宿主输入法相同的正式密钥签名，向构建脚本传入 `-KeyStore`、`-KeyAlias`、`-KeyPassFile`，并用 `-OutDir` 指定新目录。指定的密钥文件不存在或该目录已有同名 APK 时，签名构建会停止。密钥和口令文件留在仓库外。

1. 更新桌面时，递增清单的 `versionCode` 并更新 `versionName`。保留正式签名的 APK，在 `release/` 记录文件名和 SHA-256。当前版本见 [1.1.0.SHA256SUMS.txt](release/1.1.0.SHA256SUMS.txt)。
2. 先把源码和校验表推到本仓库。主仓在 `tools/pubrel/config/launcher.json` 记录对应的完整提交号、版本号和版本码，在同目录的 `components.SHA256SUMS.txt` 固定这份 APK 的文件名和 SHA-256。同步第三方说明、随包许可和 macOS 的可选组件清单。
3. 核对 [ModAVDManager](https://github.com/ModAVD/ModAVDManager) 的 `internal/root/root.go`。其中的 `LauncherAPKName`、`LauncherAPKSize`、`LauncherVersionCode` 和 `LauncherVersion` 应与这份 APK 一致。
4. 在主仓的本机发版配置中，`LauncherRepo` 指向包含该提交的仓库，`LauncherApk` 指向这份正式 APK。桌面独立编号，打整包时沿用原文件。

配套管理器在首次开机时安装桌面并设为主页。老实例重新开机时，只有记录和安卓默认主页仍指向同一个 µLauncher 或 Pixel 桌面时才会迁移。接管运行中的实例、补做开机设置时都跳过迁移。详见 [ModAVD/ModAVD#385](https://github.com/ModAVD/ModAVD/issues/385)。

## 核对正式 APK

在对应提交的检出目录或源码归档解压目录中，使用 Python 3.10 以上和 PowerShell 7（`pwsh`）运行以下命令。第一条验证实际 APK，第二条只运行校验脚本的单元测试。

```powershell
python -I scripts/verify_release_apk.py --release-apk .\out\release\com.modavd.applist_2.apk --sdk-root $env:ANDROID_HOME
python -I scripts/test_verify_release_apk.py
```

校验脚本核对文件名、正式 APK 整体的 SHA-256、清单里的包名和版本号、v2 和 v3 签名以及唯一的签名证书。正式证书的 SHA-256 为 `d18cca3c1982149349f164d28e02490b2eb694e44d56834fa02a1062eb42e823`。

随后用临时开发密钥重编，逐项比对解压后的文件名和内容。两份 APK 的签名块、压缩方式和 ZIP 时间戳可以不同。重编无需正式密钥，临时产物随校验结束清理。本版实测使用 JDK 21 和 Android 36 平台修订版 2。正式 APK 于 2026-12-13 重新签名（原签名件丢失），用的是 JDK 25.0.4 和 build-tools 36.1.0。

## 参与和许可

请在 [ModAVD/ModAVD](https://github.com/ModAVD/ModAVD/issues) 提交问题。桌面代码的改动在本仓库提 PR，参与说明见[贡献指南](https://github.com/ModAVD/ModAVD/blob/main/CONTRIBUTING.md)。

基于 Alexey Grigorev 的 [android-app-list](https://github.com/alexeygrigorev/android-app-list)，采用 [MIT 许可](LICENSE)。上游来源和改动见 [NOTICE](NOTICE)。APK 仅使用 Android SDK，不包含第三方库。
