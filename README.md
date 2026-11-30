# ApkBackuper

[فارسی](README.fa.md)

An Android app that backs up the APKs of your installed apps, manages those backups, and installs APK files, including split packages (`.apks`, `.apkm`, `.xapk`).

Built with Kotlin and Jetpack Compose (Material 3). The UI is available in English and Persian.

## Features

- **Back up installed apps.** Single-APK apps are saved as `.apk`; apps made of split APKs are saved as a single `.apks` archive with `base.apk` first.
- **Batch backup.** Long-press an app to enter multi-select mode and back up several apps in one go.
- **Safe writes.** Backups are written to a temporary file, verified (size, CRC and entry checks for `.apks`), then moved into place, so a failed backup never shows up as a valid file. Free space is checked before starting.
- **Manage backups.** List, share and delete your backups, and install them again.
- **Install from other apps.** Open an `.apk`, `.apks`, `.apkm` or `.xapk` file from a file manager and ApkBackuper installs it through Android's `PackageInstaller`, including split packages.
- **Search** installed apps by name or package name.
- **Readable file names.** Backups are named `Name_Version__pkg_com.example.app.apk`, so two apps with the same display name never overwrite each other.

## Where backups are stored

1. `Download/BackApp/` (public, easy to reach from a file manager). Needs "All files access" on Android 11+.
2. If that folder is not writable, the app falls back to its private folder: `Android/data/com.devqissy.backapp/files/BackApp/`.

The app re-checks the public folder each time, so granting access later takes effect without a restart.

## Requirements

- Android 9 (API 28) or newer
- Target/compile SDK 36

## Permissions

| Permission | Why |
|---|---|
| `REQUEST_INSTALL_PACKAGES` | Install APKs ("Install unknown apps") |
| `MANAGE_EXTERNAL_STORAGE` | Save backups to `Download/BackApp/` on Android 11+ |
| `READ_/WRITE_EXTERNAL_STORAGE` | Same purpose on older Android versions |
| `QUERY_ALL_PACKAGES` | List every installed app so it can be backed up |

These permissions are restricted by Google Play policy, so this project is meant to be distributed as a plain APK (for example through GitHub Releases).

## Build

1. Open the project in Android Studio.
2. Let Gradle sync, then run the `app` configuration on a device or emulator.

Debug builds need nothing else.

### Signed release build

Create `keystore.properties` in the project root (it is git-ignored, never commit it):

```properties
storeFile=backapp-release.jks
storePassword=...
keyAlias=backapp
keyPassword=...
```

Then run:

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`. Without `keystore.properties` the release build is produced unsigned and cannot be installed.

## Project structure

```
app/src/main/java/com/devqissy/backapp/
├── MainActivity.kt          # entry point, handles incoming file intents
├── model/                   # AppInfo, BackupFileInfo, BackupState, AppFilter
├── ui/                      # Compose screens and cards, theme
├── util/
│   ├── ApkInstaller.kt      # PackageInstaller sessions, split archives
│   ├── BackupStorage.kt     # backup folders, file naming, temp cleanup
│   ├── InstallEventBus.kt   # install results from receiver to UI
│   └── AppIconLoader.kt
└── viewmodel/
    └── AppBackupViewModel.kt  # backup, install, share, delete logic
```

## Known limitations

- `.xapk` files that contain OBB data: only the APK files are installed, the OBB data is not copied.
- Only the app's APKs are backed up, not its data.

## Contributing

Issues and pull requests are welcome.
