# Digital Diary

A private diary app for Android, written in Java. Entries are grouped by month and stored on the device in a Room (SQLite) database. The app opens behind an all-black PIN lock screen, locks again whenever it leaves the foreground, and backs up to encrypted `.ddbackup` files that you save wherever you like through the system file picker.

Current version: **5.1**. Android 5.0 (API 21) or newer.

## Highlights

- **Hidden PIN lock.** An all-black lock screen with invisible zones, a growing lockout after wrong PINs, a security question to reset a forgotten PIN, Lock now, and an optional disguised app icon (Notes, Calculator or Weather).
- **Writing.** Entries by month, with mood, favourites, #tags, word count, writing prompts, automatic drafts, on-device dictation (Android 13+) and an optional daily reminder to write.
- **Finding things.** Search with filters, a calendar of the days you wrote, "On this day" and statistics with streaks.
- **Your look.** Light, dark or system theme and eight colour palettes (Indigo, Wallpaper, Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine, Dracula).
- **Encrypted backups.** Password-protected `.ddbackup` files that merge cleanly on import, with an in-app backup reminder.
- **Private by design.** No internet access, no accounts, no sync, and no screenshots of the diary. The microphone is used only for dictation, and the only notification is the daily reminder you can switch on, which never shows diary text.

The full list is in [docs/FEATURES.md](docs/FEATURES.md).

## Quick start

```sh
./gradlew installDebug
adb shell am start -n io.github.satyanshs.digitaldiary/.LauncherDefault
```

You need JDK 17 and Android SDK platform 35. Requirements, tests, lint, screenshots in debug builds and release builds are covered in [docs/BUILDING.md](docs/BUILDING.md).

## Documentation

| Document | What it covers |
|---|---|
| [docs/FEATURES.md](docs/FEATURES.md) | Everything the app does, by area, and its permissions |
| [docs/BUILDING.md](docs/BUILDING.md) | Requirements, building, installing, tests, lint, Android Studio |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Project structure, classes, database, navigation, threading, tests and how to make common changes |
| [docs/SECURITY.md](docs/SECURITY.md) | Threat model, PIN storage, lockout, screen protection, the `.ddbackup` format, data on the device |
| [docs/LIMITATIONS.md](docs/LIMITATIONS.md) | Known issues and limitations |
| [docs/MIGRATING.md](docs/MIGRATING.md) | Moving your diary from the old app (v1.0/v2.0) |
| [CHANGELOG.md](CHANGELOG.md) | What changed in each version |
