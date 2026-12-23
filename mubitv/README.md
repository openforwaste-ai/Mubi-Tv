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
| 9 | Atlantic | atlantic.bz | ✅ created (`providers/atlantic.js`) — from BestFreeStreaming list; tested: SSR titles verified |
| 10 | Nexa | nexa.mov | ✅ created (`providers/nexa.js`) — from BestFreeStreaming list; tested: watch-page titles verified |
| 11 | Nova | novahd.cc | ✅ created (`providers/nova.js`) — `/m/{id}`, `/s/{id}`; SSR title verified |
| 12 | FlyStream | flystream.net | ✅ created (`providers/flystream.js`) — `/movie/{id}`, `/tv/{id}`; SSR title verified |
| 13 | Cinevu | cinevu.icu | ✅ created (`providers/cinevu.js`) — `details.html?type=&id=`; SSR title verified |
| 14 | Ghostflix | ghostflix.st | ✅ created (`providers/ghostflix.js`) — `/movie/{id}`, `/tv/{id}`; SSR title verified |
| 15 | Flickbuff | flickbuff.co | ✅ created (`providers/flickbuff.js`) — `/movie|tv/detail/{id}`; SSR title verified |
| 16 | Dulo | dulo.foo | ✅ created (`providers/dulo.foo.js`) — `/title/movie|tv/{id}/`; SSR title verified |
| 17 | Vexo | vexo.surf | ✅ created (`providers/vexo.js`) — `/movie/{id}` verified; `/tv/{id}` assumed |
| 18 | Rive | rivestream.app | ✅ created (`providers/rive.js`) — `/detail?type=&id=`; SSR title verified |
| 19 | MovieNerds | movienerds.site | ✅ created (`providers/movienerds.js`) — `/movie/{id}` verified; `/tv/{id}` assumed |
| 20 | Flixeo | flixeo.tv | ✅ created (`providers/flixeo.js`) — `/movie|tv/{id}/{slug}`; SSR title verified |
| 21 | Rivo | rivo.st | ✅ created (`providers/rivo.js`) — `/movie|tv/{id}-{slug}`; SSR title verified |
| 22 | Sinya | sinya.st | ✅ created (`providers/sinya.js`) — `/m|s/{slug}-{id}`; SSR title verified |
| 23 | BoredFlix | boredflix.to | ✅ created (`providers/boredflix.js`) — `/movie|tv/{id}/{slug}`; SSR title verified |
| 24 | Flixbaba | flixbaba.cx | ✅ created (`providers/flixbaba.js`) — `/movie|tv/{id}/{slug}`; SSR title verified |
| 25 | Filmex | filmex.to | ✅ created (`providers/filmex.js`) — `/movie|tv/{id}-{slug}-{year}`; SSR title verified |

Removed after review (unlikely to work as intended): Cyneva
(dead VidLink leg + unverified Vidy), BingeBang (no site
verification possible), Vivarium (JS-only site; title check
unreliable), Movisu and Daoban (backends fully opaque to
fetching; least likely to work).

Screening (2026-12-21): the full bestfreestreaming.org list was
checked site by site — TMDB-ID-addressable detail route plus an
SSR page-title test (Avengers: Infinity War, TMDB 299536).
Passing sites became providers 11–25 above. Rejected: generic
page titles that never contain the work's title (Cineshine,
Cineruv, Watched, Redflix, Freekz/bCine, Flaxfer); slug-only URLs
with no TMDB ID (2Flix, Movish, MooPlay, MoviesJoy, RidoMovies,
SolarMovie, YesMovies); internal numeric IDs instead of TMDB IDs
(CornClick, StreamingUnity, VidPlay, TheFlixBay, HydraHD, NEPU);
JS-only shells with no SSR title (Flixer, NetPrime); bot-cookie
verification walls (NOXX, AZMovies); no TMDB route found / site
unreachable to fetching (Nuuh, ZetMoon, ZXCStream).
