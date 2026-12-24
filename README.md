<div align="center">

# Mubi TV

Movies and series streaming for Android TV, by the Mubi TV team.

[Changelog](CHANGELOG.md)

</div>

## Screenshots

| Home | Details |
| --- | --- |
| ![Home](docs/mockups/mubitv-home.png) | ![Details](docs/mockups/mubitv-details.png) |
| ![Player](docs/mockups/mubitv-player.png) | ![Search](docs/mockups/mubitv-search.png) |
| ![Servers](docs/mockups/mubitv-sources.png) | ![Settings](docs/mockups/mubitv-settings.png) |

Screen mockups created for Mubi TV.

## Features

- Cinema-style interface: full-screen hero, glass surfaces and spring-based focus motion.
- Smart auto stream selection: picks the best regex-matched stream within your quality and size limits, with a grace window for slower servers. Manual selection is always available.
- Half-screen player on touch devices, with a bottom-section server picker.
- Search history with long-press delete and clear-all.
- Redesigned detail, search, sources, settings and player screens.
- Lighter drawing and a 64 MiB disk cache limit for low-memory TVs.

Bring your own sources. The app ships with no content.

## Install

| APK | For |
| --- | --- |
| `armeabi-v7a-en-hi` | Smallest build. 32-bit TVs, English and Hindi only |
| `armeabi-v7a` | 32-bit TVs, all languages |
| `arm64-v8a` | 64-bit TVs, all languages |

The package name is `com.nuvio.tv` and the builds are signed with the Mubi TV key. Uninstall any other app with that package name first. The in-app updater is off.

## Build from source

Copy `local.example.properties` to `local.properties`, fill in your own values, then run:

```bash
./gradlew :app:assembleFullRelease
```

## Credits

- Made by the Mubi TV team.

## License

[GNU General Public License v3.0](LICENSE).
