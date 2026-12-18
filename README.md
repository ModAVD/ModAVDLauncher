# ModAVDLauncher

**简体中文** | [English](README.en.md)

[ModAVD](https://github.com/ModAVD/ModAVD) 的应用列表桌面（`com.modavd.applist`）。开机或按主页键直接显示按名称排序的应用网格。安装、卸载应用后，网格会自动刷新。再按主页键回到顶部，按返回键会停留在桌面。没有时钟页、搜索和小部件。

长按应用图标，可以打开应用自带的快捷方式、应用信息，或卸载应用（预装的系统应用不能卸载）。

## 更换背景

首次打开会看到暮色山景。长按桌面空白处，打开「桌面背景」。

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

当前版本为 `1.3.0`（`versionCode=4`），默认输出 `out\com.modavd.applist_4.apk`。省略 `-KeyStore` 时，脚本首次构建会在输出目录的 `keys\` 下生成开发密钥。指定 `-OutDir` 可以把产物和开发密钥一起放到临时目录。开发签名的 APK 不能覆盖正式签名的版本，请用新建的测试实例验证。

## 签名与随包分发

1. 更新清单的 `versionName`，并把桌面自己的 `versionCode` 加一。用户看得见的改动加一份[两行更新说明](changelog.d/README.md)。有新增或移除就升第二位，只有修复或变更就升第三位；第一位由维护者决定。
2. 合进 `main` 后，维护者从 `main` 触发 [Release 工作流](.github/workflows/release.yml)，输入不带 `v` 的新版本（例如 `1.3.0`）。CI 用与宿主输入法相同的正式密钥签名并校验证书，将 APK 和 `SHA256SUMS.txt` 附在 GitHub Release 上。签名密钥由组织管理，开发构建不需要正式密钥。
3. ModAVD 根据 `tools/pubrel/config/components.json` 钉住的 tag，从对应 Release 取 APK 组装整包。管理器从整包的 `modavd-manifest.json` 读桌面版本和校验信息，不用同步改管理器常量。

配套管理器在首次开机时安装桌面并设为主页。老实例重新开机时，只有记录和安卓默认主页仍指向同一个 µLauncher 或 Pixel 桌面时才会迁移。接管运行中的实例、补做开机设置时都跳过迁移。详见 [ModAVD/ModAVD#385](https://github.com/ModAVD/ModAVD/issues/385)。

## 核对正式 APK

在对应提交的检出目录或源码归档解压目录中，使用 Python 3.10 以上和 PowerShell 7（`pwsh`）运行以下命令。把同一个 GitHub Release 的 APK 和 `SHA256SUMS.txt` 下载到该目录。第一条验证实际 APK，第二条只运行校验脚本的单元测试。

```powershell
python -I scripts/verify_release_apk.py --release-apk .\com.modavd.applist_4.apk --checksums .\SHA256SUMS.txt --sdk-root $env:ANDROID_HOME
python -I scripts/test_verify_release_apk.py
```

校验脚本核对文件名、正式 APK 整体的 SHA-256、清单里的包名和版本号、v2 和 v3 签名以及唯一的签名证书。正式证书的 SHA-256 为 `d18cca3c1982149349f164d28e02490b2eb694e44d56834fa02a1062eb42e823`。

随后用临时开发密钥重编，逐项比对解压后的文件名和内容。两份 APK 的签名块、压缩方式和 ZIP 时间戳可以不同。重编无需正式密钥，临时产物随校验结束清理。CI 使用 Temurin 25.0.4.1+1、build-tools 36.1.0、Android 36 revision 2 和 `TZ=CET-1`，并固定 DEX 在 ZIP 中的时间。同工具链、同签名密钥的重编目标是字节一致；用开发密钥核正式 APK 时，只比较解压后的条目。

## 参与和许可

请在 [ModAVD/ModAVD](https://github.com/ModAVD/ModAVD/issues) 提交问题。桌面代码的改动在本仓库提 PR，参与说明见[贡献指南](https://github.com/ModAVD/ModAVD/blob/main/CONTRIBUTING.md)。

基于 Alexey Grigorev 的 [android-app-list](https://github.com/alexeygrigorev/android-app-list)，采用 [MIT 许可](LICENSE)。上游来源和改动见 [NOTICE](NOTICE)。APK 仅使用 Android SDK，不包含第三方库。
