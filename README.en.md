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

For a development build, the APK name follows the version code in the committed manifest (`out\com.modavd.applist_<versionCode>.apk`). If you omit `-KeyStore`, the first build generates a development key under `keys\` in the output directory. Set `-OutDir` to keep both the build and development key in a temporary directory. Test on a new instance because a development build cannot replace a release signed with a different key.

## Signing and distribution with ModAVD

Contributors with Write access can release by pushing a new `vX.Y.Z` tag on a merged commit of the organization repository's `main`. No version-bump PR is needed. Make sure all user-visible changes have bilingual `changelog.d/` fragments. Bump minor for an addition (`feat`) or removal (`remove`), patch for fixes (`fix`) or changes (`change`) only, and major only at the maintainer's direction.

Replace `vX.Y.Z` with the new version and run from the intended `main` commit, with `origin` pointing to the organization repository:

```sh
git tag vX.Y.Z && git push origin vX.Y.Z
```

Do not create a draft Release in the web UI to make the tag. CI accepts only tags on `main` history, uses the existing tag, and generates the notes added since the previous tag and `SHA256SUMS.txt`.

`gh release create` first creates a draft while uploading assets. If an upload fails and leaves that draft behind, delete only the draft Release (keep the existing tag), then retry the workflow.

The checkout's manifest version is for development only. Release CI derives `versionName` and `versionCode = major × 10000 + minor × 100 + patch` from the tag; `v1.4.1` would produce `com.modavd.applist_10401.apk`. CI uses the same official signing key as HostIME, verifies the certificate and uploads the APK and checksum. The package manifest supplies the version and checksum to ModAVDManager.

The matching manager installs the launcher as Home on the first boot. Existing instances switch on a cold boot only if the manager's record and Android's default Home still agree on µLauncher or Pixel Launcher. Taking over a running instance or completing an interrupted setup skips migration. See [ModAVD/ModAVD#385](https://github.com/ModAVD/ModAVD/issues/385).

## Verify the release APK

From a checkout or extracted source archive of the matching commit, use Python 3.10 or later and PowerShell 7 (`pwsh`). Download the APK and `SHA256SUMS.txt` from the same GitHub Release into this directory. The first command checks the actual APK. The second runs the verifier's unit tests.

```powershell
$tag = 'vX.Y.Z' # Use the real tag; skip the next line for a pre-tag-driven release.
python -I scripts/tag_release.py android-version $tag launcher/AndroidManifest.xml
$apk = '.\com.modavd.applist_10401.apk' # Use the actual downloaded APK filename.
python -I scripts/verify_release_apk.py --release-apk $apk --checksums .\SHA256SUMS.txt --sdk-root $env:ANDROID_HOME
python -I scripts/test_verify_release_apk.py
```

The verifier checks the filename, SHA-256 of the entire release APK, manifest package and versions, v2 and v3 signatures, and a single signing certificate. The release certificate SHA-256 is `d18cca3c1982149349f164d28e02490b2eb694e44d56834fa02a1062eb42e823`.

It then rebuilds with a temporary development key and compares all entry names and uncompressed bytes. The two APKs may differ in signing blocks, compression and ZIP timestamps. The rebuild needs no release key and cleans up its temporary files on exit. CI uses Temurin 25.0.4.1+1, build-tools 36.1.0, Android 36 revision 2, and `TZ=CET-1` with a fixed DEX ZIP timestamp. Rebuilds with the same tooling and signing key are intended to be byte-identical; verification of an official APK without its signing key compares uncompressed entries instead.

## Contributing and license

Report issues in [ModAVD/ModAVD](https://github.com/ModAVD/ModAVD/issues). Submit launcher pull requests here and follow the [contribution guide](https://github.com/ModAVD/ModAVD/blob/main/CONTRIBUTING.en.md).

Based on [android-app-list](https://github.com/alexeygrigorev/android-app-list) by Alexey Grigorev and distributed under the [MIT License](LICENSE). See [NOTICE](NOTICE) for attribution and changes. The APK uses only the Android SDK and contains no third-party libraries.
