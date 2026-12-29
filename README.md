# Aurora TV Launcher

Aurora is a local-first Android TV home screen built with Kotlin and Jetpack Compose. It discovers installed launcher apps, offers a configurable favorites shelf and app grid, and uses the focused app's colors to create a subtle ambient background. No account or cloud service is required.

## Features

- D-pad friendly focus states with spring scaling, glow, and animated ambient colors.
- Featured shelf, configurable favorites, and an all-apps view.
- Landscape banner and portrait poster tile layouts.
- Optional custom wallpaper, hidden apps, favorite ordering, and tile style stored locally.
- Minimal clock, Wi-Fi status, and a quick link to Android Settings.
- Leanback-compatible launcher manifest with optional touchscreen and Leanback features.

## Build

Open the project in Android Studio (Giraffe or newer) or build from a machine with JDK 17 and Android SDK Platform 36 installed:

```sh
./gradlew assembleDebug
```

The sideloadable debug APK is `app/build/outputs/apk/debug/app-debug.apk`. To build a signed release locally, provide the signing values as environment variables and a keystore file:

```sh
export KEYSTORE_PATH=/absolute/path/to/release.jks
export STORE_PASSWORD='your-store-password'
export KEY_ALIAS='your-key-alias'
export KEY_PASSWORD='your-key-password'
./gradlew assembleRelease
```

Without those values, the release variant is intentionally unsigned. Use the CI debug APK or configure signing before distributing a release build.

## Standalone Google TV-style launcher

The `standalone-launcher` directory contains the separate `com.aurora.launcher` app. Build it with:

```sh
./gradlew -p standalone-launcher assembleDebug
```

Its debug APK is `standalone-launcher/app/build/outputs/apk/debug/app-debug.apk`; CI publishes it as the `aurora-launcher-debug-apk` artifact. After installing, choose Aurora from Android's Home app settings to make it the default launcher. Media access is used for the optional `/sdcard/Download/aurora_bg.mp4` wallpaper and `/sdcard/Download/aurora_icons/<package>.png` app icons. If no video is available, the launcher uses its dark background.

## GitHub Actions APKs

`.github/workflows/build-apk.yml` runs on pushes and manual dispatch. It uploads a downloadable Actions artifact named `aurora-tv-apk`:

- If all signing secrets are present, it builds and uploads `app-release.apk`.
- Otherwise, it builds and uploads `app-debug.apk`.
- A pushed version tag (for example `v1.0.0`) creates a GitHub Release with the signed release APK when signing secrets are configured.

The same workflow also builds and uploads the standalone launcher's `app-debug.apk` separately as `aurora-launcher-debug-apk`.

For CI release signing, create a release keystore, then add these repository **Actions secrets** under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded `.jks`/`.keystore` file (generate with `base64 -w 0 release.jks` on Linux or `base64 < release.jks` on macOS) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias in the keystore |
| `KEY_PASSWORD` | Password for that key |

Never commit the keystore or passwords. When configured, CI writes the decoded keystore only into the ephemeral runner workspace.

## Install from a USB drive

1. Download `app-debug.apk` or `app-release.apk` from the workflow run's **Artifacts** section (or from a tagged Release).
2. Copy the APK to a USB drive and connect it to the TV.
3. Use the TV file manager to open the APK. If prompted, allow that file manager to install unknown apps, then confirm installation.
4. Press **Home** and choose **Aurora TV Launcher**. Select **Always** if you want it to be the default home screen.

You can also install over USB with Android platform tools:

```sh
adb install -r app-debug.apk
```

## Optional ADB setup and app cleanup

Find the installed launcher activity and inspect Android's current HOME handler first:

```sh
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
adb shell pm list packages | grep -i aurora
```

Set Aurora as HOME only after confirming the installed package and activity name (`dev.nothinghere.aurora/.MainActivity`):

```sh
adb shell cmd package set-home-activity dev.nothinghere.aurora/.MainActivity
```

**Dry run / review before changing anything:** list third-party apps and common streaming apps present on this particular device. Package names vary by manufacturer and region; this command only lists packages and changes nothing.

```sh
adb shell pm list packages -3
adb shell pm list packages | grep -Ei 'youtube|netflix|amazonvideo|primevideo|disney|hulu|plex'
```

Android has no general package-manager dry-run for disabling apps. Do not pipe this list into a removal command or disable packages in bulk. After confirming Aurora is the working HOME launcher, choose one unwanted app that you recognize and disable only that exact package for the current user:

```sh
# Example only: use the exact installed package name you reviewed above.
adb shell pm disable-user --user 0 com.netflix.ninja
```

Undo a disable with:

```sh
adb shell pm enable com.netflix.ninja
```

Do not disable the current/default HOME app, Settings, System UI, package installer, or manufacturer/Android TV system components. If unsure whether a package is safe to disable, leave it enabled. Prefer uninstalling/turning off apps in the TV's own Settings UI when available.

## Local preferences

Aurora's settings screen can hide apps, toggle favorites, move favorites earlier/later, switch tile orientation, and choose a wallpaper from device storage. These choices remain on the device in SharedPreferences; the installed-app list is refreshed when the launcher resumes.

## License

MIT
