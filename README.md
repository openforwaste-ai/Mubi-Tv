<div align="center">

# Nuvio TV Cinema

An unofficial fork of [Nuvio TV](https://github.com/NuvioMedia/NuvioTV) with a cinema-style interface for Android TV, inspired by the Apple TV app.

[Download the latest APK](https://github.com/gadgetcue/NuvioTV-Cinema/releases/latest) · [Changelog](CHANGELOG.md)

</div>

## Screenshots

| Home | Details |
| --- | --- |
| ![Home](docs/mockups/tv-home.png) | ![Details](docs/mockups/tv-detail.png) |
| ![Sidebar](docs/mockups/tv-sidebar.png) | ![Search](docs/mockups/tv-search.png) |
| ![Home rows](docs/mockups/tv-home-rows.png) | ![Settings](docs/mockups/tv-settings.png) |

### Mockups

Apple TV-inspired mockups built from the latest app screenshots (based on Nuvio TV, GPL-3.0).

![Cinema TV mockup](docs/mockups/banners/nuviotv-tv-mockup-cinema.png)

![Cinema banner](docs/mockups/banners/nuviotv-telegram-banner-cinema-1280x720.png)

| | | |
| --- | --- | --- |
| ![1](docs/mockups/social/nuviotv-ig-01.png)<br>Cinema home with full-bleed hero | ![2](docs/mockups/social/nuviotv-ig-02.png) | ![3](docs/mockups/social/nuviotv-ig-03.png) |
| ![4](docs/mockups/social/nuviotv-ig-04.png) | ![5](docs/mockups/social/nuviotv-ig-05.png) | ![6](docs/mockups/social/nuviotv-ig-06.png) |

Light versions: [docs/mockups/social](docs/mockups/social) (`nuviotv-ig-light-*`).

## What the fork adds

- Cinema View: full-screen hero, glass surfaces and spring-based focus motion.
- Redesigned detail, search, sources, settings and player screens.
- Lighter drawing and a 64 MiB disk cache limit for low-memory TVs.

Bring your own sources. The app ships with no content.

## Install

| APK | For |
| --- | --- |
| `armeabi-v7a-en-hi` | Smallest build. 32-bit TVs, English and Hindi only |
| `armeabi-v7a` | 32-bit TVs, all languages |
| `arm64-v8a` | 64-bit TVs, all languages |

The package name is `com.nuvio.tv` and the builds are signed with this fork's own key. Uninstall any other app with that package name first. The in-app updater is off.

## Build from source

Copy `local.example.properties` to `local.properties`, fill in your own values, then run:

```bash
./gradlew :app:assembleFullRelease
```

## Credits

- Cinema fork by [@gadgetcue](https://github.com/gadgetcue).
- Nuvio TV and everything it is built on is the work of [NuvioMedia and its contributors](https://github.com/NuvioMedia/NuvioTV/graphs/contributors).

- The design is inspired by the Apple TV app. This project is not affiliated with Apple.

Please report problems with this fork here, not to NuvioMedia.

## License

[GNU General Public License v3.0](LICENSE), the same as the original.
