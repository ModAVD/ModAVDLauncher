# ModAVDLauncher

[简体中文](README.md) | **English**

The app list launcher for [ModAVD](https://github.com/ModAVD/ModAVD) (`com.modavd.applist`). Starting the instance or pressing Home opens a grid of apps sorted by name. The grid refreshes as you install or remove apps. Press Home again to scroll to the top. Back leaves the grid open. There is no clock page, search or widgets.

## Change the background

The launcher draws a mountain sunset by default. Long-press an empty area or any icon to open **Home screen background**.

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

The current version is `1.1.0` (`versionCode=2`). The default output is `out\com.modavd.applist_2.apk`. If you omit `-KeyStore`, the first build generates a development key under `keys\` in the output directory. Set `-OutDir` to keep both the build and development key in a temporary directory. Test on a new instance because a development build cannot replace a release signed with a different key.

## Signing and distribution with ModAVD

The maintainer signs locally with the same release key as the host input method, passing `-KeyStore`, `-KeyAlias`, `-KeyPassFile` and a fresh `-OutDir` to the build script. A signing build stops if the specified keystore is missing or the output APK already exists. Keep the keystore and password file outside the repository.

1. For a new version, increment `versionCode` and update `versionName` in the manifest. Keep the signed APK and record its filename and SHA-256 in `release/`. See [1.1.0.SHA256SUMS.txt](release/1.1.0.SHA256SUMS.txt) for the current version.
2. Push the sources and checksum file here first. In the main repository, record the full commit ID, version name and code in `tools/pubrel/config/launcher.json`. Pin the APK filename and SHA-256 in `components.SHA256SUMS.txt` alongside it. Update the third-party notices, bundled licenses and optional macOS component lock.
3. Check `internal/root/root.go` in [ModAVDManager](https://github.com/ModAVD/ModAVDManager). Its `LauncherAPKName`, `LauncherAPKSize`, `LauncherVersionCode` and `LauncherVersion` must match that APK.
4. In the main repository's local release configuration, set `LauncherRepo` to a checkout containing that commit and `LauncherApk` to the signed APK. The launcher has its own version and the package reuses that exact file.

The matching manager installs the launcher as Home on the first boot. Existing instances switch on a cold boot only if the manager's record and Android's default Home still agree on µLauncher or Pixel Launcher. Taking over a running instance or completing an interrupted setup skips migration. See [ModAVD/ModAVD#385](https://github.com/ModAVD/ModAVD/issues/385).

## Verify the release APK

From a checkout or extracted source archive of the matching commit, use Python 3.10 or later and PowerShell 7 (`pwsh`). The first command checks the actual APK. The second runs the verifier's unit tests.

```powershell
python -I scripts/verify_release_apk.py --release-apk .\out\release\com.modavd.applist_2.apk --sdk-root $env:ANDROID_HOME
python -I scripts/test_verify_release_apk.py
```

The verifier checks the filename, SHA-256 of the entire release APK, manifest package and versions, v2 and v3 signatures, and a single signing certificate. The release certificate SHA-256 is `d18cca3c1982149349f164d28e02490b2eb694e44d56834fa02a1062eb42e823`.

It then rebuilds with a temporary development key and compares all entry names and uncompressed bytes. The two APKs may differ in signing blocks, compression and ZIP timestamps. The rebuild needs no release key and cleans up its temporary files on exit. This version was verified with JDK 21 and Android 36 platform revision 2. The release APK was re-signed on 2026-12-13 because the original signed file was lost, using JDK 25.0.4 and build-tools 36.1.0.

## Contributing and license

Report issues in [ModAVD/ModAVD](https://github.com/ModAVD/ModAVD/issues). Submit launcher pull requests here and follow the [contribution guide](https://github.com/ModAVD/ModAVD/blob/main/CONTRIBUTING.en.md).

Based on [android-app-list](https://github.com/alexeygrigorev/android-app-list) by Alexey Grigorev and distributed under the [MIT License](LICENSE). See [NOTICE](NOTICE) for attribution and changes. The APK uses only the Android SDK and contains no third-party libraries.
