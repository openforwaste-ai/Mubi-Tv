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
| 2 | Cyneva | cyneva.space | ✅ created (`providers/cyneva.js`) |
| 3 | CineBros | cinebros.net | ✅ created (`providers/cinebros.js`) |
| 4 | CineVids | cinevids.org | ✅ created (`providers/cinevids.js`) |
| 5 | Reelix | reelix.ac | ✅ created (`providers/reelix.js`) |
| 6 | FPrime | fprime.at | ✅ created (`providers/fprime.js`) |
| 7 | Zenox | zenox.pw | ✅ created (`providers/zenox.js`) |
| 8 | BingeBang | bingebang.sx | ✅ created (`providers/bingebang.js`) — VPN-free: never contacts the site (geo-blocked in IN), TMDB-ID backends only |
| 9 | CineJoy | cinejoy.pk | ✅ created (`providers/cinejoy.js`) |
| 10 | Vivarium | vivarium.st | ✅ created (`providers/vivarium.js`) |
