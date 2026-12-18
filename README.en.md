# ModAVDLauncher

[简体中文](README.md) | **English**

The app list launcher for [ModAVD](https://github.com/ModAVD/ModAVD) (`com.modavd.applist`). Starting the instance or pressing Home opens a grid of apps sorted by name. The grid refreshes as you install or remove apps. Press Home again to scroll to the top. Back leaves the grid open. There is no clock page, search or widgets.

Long-press an app icon to open its shortcuts, view app info or uninstall it. Preinstalled system apps cannot be uninstalled.

## Change the background

The launcher draws a mountain sunset by default. Long-press an empty area to open **Home screen background**.

- Choose **Change wallpaper…** and set a **home screen** wallpaper in Android. You can also change it in Android Settings. Changing only the lock screen wallpaper leaves the home screen unchanged.
- Choose **Show current wallpaper** to see a wallpaper you had set before installing the launcher.
- Choose **Restore mountain backdrop** to bring back the mountains and keep your Android wallpaper intact.

The launcher remembers the home screen wallpaper ID. It never reads or replaces the wallpaper image.

## Build

The [manifest](launcher/AndroidManifest.xml) and [source](launcher/src/) are under `launcher/`. The app supports Android 8.0 (API 26) and later and targets API 35.

On Windows, install PowerShell 5.1 or later, JDK 17 or later, and the Android SDK packages `build-tools;36.1.0` and `platforms;android-36`. Set `ANDROID_HOME` and run the following command at the repository root. No Gradle is required.

```powershell
.\build.ps1 -SdkRoot $env:ANDROID_HOME
```

The current version is `1.3.0` (`versionCode=4`). The default output is `out\com.modavd.applist_4.apk`. If you omit `-KeyStore`, the first build generates a development key under `keys\` in the output directory. Set `-OutDir` to keep both the build and development key in a temporary directory. Test on a new instance because a development build cannot replace a release signed with a different key.

## Signing and distribution with ModAVD

1. Bump `versionName` in the manifest and increment the launcher's own `versionCode` by one. For user-visible changes, add a [two-line change note](changelog.d/README.md). Bump the minor version for an addition or removal and the patch version for fixes or changes only. Bump the major version only when the maintainer decides to.
2. After merging into `main`, the maintainer runs the [Release workflow](.github/workflows/release.yml) from `main` with the new version without `v` (for example `1.3.0`). CI signs with the official key shared with the host input method, verifies the certificate, and publishes the APK plus `SHA256SUMS.txt` as a GitHub Release. Signing secrets are managed by the organization and are not needed for development builds.
3. ModAVD packages the APK from that Release at the tag pinned in `tools/pubrel/config/components.json`. ModAVDManager reads the launcher's version and checksum from the installed package's `modavd-manifest.json`; no manager constant needs changing.

The matching manager installs the launcher as Home on the first boot. Existing instances switch on a cold boot only if the manager's record and Android's default Home still agree on µLauncher or Pixel Launcher. Taking over a running instance or completing an interrupted setup skips migration. See [ModAVD/ModAVD#385](https://github.com/ModAVD/ModAVD/issues/385).

## Verify the release APK

From a checkout or extracted source archive of the matching commit, use Python 3.10 or later and PowerShell 7 (`pwsh`). Download the APK and `SHA256SUMS.txt` from the same GitHub Release into this directory. The first command checks the actual APK. The second runs the verifier's unit tests.

```powershell
python -I scripts/verify_release_apk.py --release-apk .\com.modavd.applist_4.apk --checksums .\SHA256SUMS.txt --sdk-root $env:ANDROID_HOME
python -I scripts/test_verify_release_apk.py
```

The verifier checks the filename, SHA-256 of the entire release APK, manifest package and versions, v2 and v3 signatures, and a single signing certificate. The release certificate SHA-256 is `d18cca3c1982149349f164d28e02490b2eb694e44d56834fa02a1062eb42e823`.

It then rebuilds with a temporary development key and compares all entry names and uncompressed bytes. The two APKs may differ in signing blocks, compression and ZIP timestamps. The rebuild needs no release key and cleans up its temporary files on exit. CI uses Temurin 25.0.4.1+1, build-tools 36.1.0, Android 36 revision 2, and `TZ=CET-1` with a fixed DEX ZIP timestamp. Rebuilds with the same tooling and signing key are intended to be byte-identical; verification of an official APK without its signing key compares uncompressed entries instead.

## Contributing and license

Report issues in [ModAVD/ModAVD](https://github.com/ModAVD/ModAVD/issues). Submit launcher pull requests here and follow the [contribution guide](https://github.com/ModAVD/ModAVD/blob/main/CONTRIBUTING.en.md).

Based on [android-app-list](https://github.com/alexeygrigorev/android-app-list) by Alexey Grigorev and distributed under the [MIT License](LICENSE). See [NOTICE](NOTICE) for attribution and changes. The APK uses only the Android SDK and contains no third-party libraries.
