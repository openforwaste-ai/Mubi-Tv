# Mubi TV — plugin repository

Our own NuvioJS plugin providers, grouped like other plugin repos
(phisher, All-in-One-Nuvio). Install in Nuvio via Plugins → Add
repository, using this folder's `manifest.json` URL once published.

**Matching rule (every provider):** streams are only returned after a
strict identity check — the provider addresses content by TMDB ID
directly and verifies the returned stream metadata (title + year +
type, and season/episode for series) against TMDB before yielding
anything. No confident match = no streams. Never random titles,
trailers, or promos.

## Providers

| # | Provider | Site | Status |
|---|----------|------|--------|
| 1 | WolfTV | wolftv.st | ✅ created (`providers/wolftv.js`) |
| 2 | CineBros | cinebros.net | ✅ created (`providers/cinebros.js`) |
| 3 | CineVids | cinevids.org | ✅ created (`providers/cinevids.js`) |
| 4 | Reelix | reelix.ac | ✅ created (`providers/reelix.js`) |
| 5 | FPrime | fprime.at | ✅ created (`providers/fprime.js`) |
| 6 | Zenox | zenox.pw | ✅ created (`providers/zenox.js`) |
| 7 | CineJoy | cinejoy.pk | ✅ created (`providers/cinejoy.js`) |
| 8 | AllFlix | allflix.org | ✅ created (`providers/allflix.js`) — tested first: TMDB-ID routes + SSR titles verified; site backend = BingeAPI embeds |
| 9 | Movisu | movisu.app | ✅ created (`providers/movisu.js`) — tested first: SSR detail titles + TMDB-ID routes verified; player backend not exposed to fetching |
| 10 | Daoban | daoban.lol | ✅ created (`providers/daoban.js`) — tested first: SSR detail titles + TMDB-ID routes verified; internal servers not exposed to fetching |

Removed after review (unlikely to work as intended): Cyneva
(dead VidLink leg + unverified Vidy), BingeBang (no site
verification possible), Vivarium (JS-only site; title check
unreliable).
