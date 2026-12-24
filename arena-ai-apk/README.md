# Arena AI — Custom APK

A lightweight, custom-branded Android APK for **Arena AI** (`https://arena.ai`).

It is a native Android shell (single `WebView` activity, no heavy dependencies)
with its own launcher icon, app name and package id — `com.openforwaste.arenaai` —
so it installs next to the browser / official apps and keeps you signed in like
the Arena website does.

> This is an unofficial, personal wrapper app. It is not affiliated with or
> endorsed by Arena AI. All AI responses, accounts and features come from
> arena.ai itself.

## Features

- Full-screen Arena AI in a WebView — chat, image/voice input, history, login
  cookies all work and persist between launches (sign in once).
- Uploads: attach images/files from your phone storage or gallery
  (system file picker, multiple files supported).
- Downloads: tap a download link in Arena and it opens with the system handler.
- Slim on-screen toolbar: Back · Forward · Reload · Home · Share · Settings
  (can be hidden in Settings — handy for Android TV / remote D-pad use).
- Desktop mode toggle (switches the user-agent to a desktop browser).
- Settings screen: change the start URL, toggle desktop mode / toolbar /
  JavaScript, clear cookies & cache, reset defaults.
- Progress bar while pages load, friendly offline/error screen with Retry.
- Works on phones **and** Android TV boxes (no touchscreen / leanback
  requirement; D-pad navigation works in the WebView).
- No third-party dependencies, no tracking, no ads. ~1 activity + 1 settings
  screen in plain Java against the Android framework.

## Download the APK

Prebuilt, sideloadable APKs are attached to
[GitHub Releases](https://github.com/openforwaste-ai/Arena-AI-APK/releases)
on this repository (`Arena-AI-v1.0.0.apk`).

To install: download the APK on your phone/TV, allow **Install via unknown
apps** for your browser/files app when prompted, then tap the APK.

> Release APKs here are signed with the project's debug key for personal
> sideloading. For published/distributed builds, create your own keystore —
> see [Build & signing](#build--signing) below.

## Build & signing

Requirements: JDK 17 and the Android SDK (platform 35).

```bash
git clone https://github.com/openforwaste-ai/Arena-AI-APK.git
cd Arena-AI-APK
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Release build (signed with your own keystore):

```bash
# 1. Generate a keystore (once, keep it safe — this is your app signature)
keytool -genkeypair -v -keystore arena-ai.keystore -alias arenaai \
  -keyalg RSA -keysize 2048 -validity 10000

# 2. Create keystore.properties (git-ignored — never commit passwords)
cat > keystore.properties <<'EOF'
storeFile=../arena-ai.keystore
storePassword=YOUR_STORE_PASSWORD
keyAlias=arenaai
keyPassword=YOUR_KEY_PASSWORD
EOF

./gradlew :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

### GitHub Actions

Pushing to `main` (or running **Actions → Build Arena AI APK → Run workflow**)
builds `app-debug.apk` and uploads it as a workflow artifact named
`Arena-AI-APK`. Download it from the run's **Artifacts** section.

## Customise it

| What | Where |
| --- | --- |
| App name shown on launcher | `app/src/main/res/values/strings.xml` → `app_name` |
| Package id (`applicationId`) | `app/build.gradle.kts` (`applicationId`, `namespace`) + move the Java package folder |
| Start URL (`https://arena.ai`) | Settings in-app, or `Prefs.DEFAULT_HOME_URL` in `Prefs.java` |
| Launcher icon | `app/src/main/res/drawable/ic_launcher_foreground.xml` + `values/colors.xml` |
| Version | `app/build.gradle.kts` → `versionCode` / `versionName` (bump both per release) |
| Colours / theme | `app/src/main/res/values/colors.xml` + `themes.xml` |

## Project layout

```
app/src/main/java/com/openforwaste/arenaai/
  MainActivity.java      WebView shell, toolbar, uploads, downloads
  SettingsActivity.java  Home URL, desktop mode, toolbar, clear data
  Prefs.java             SharedPreferences helpers + defaults
app/src/main/res/        Icon (adaptive), theme, strings
.github/workflows/       build-apk.yml — builds the APK on GitHub
```

## License

MIT — see [LICENSE](LICENSE). Use it, fork it, rebrand it.
