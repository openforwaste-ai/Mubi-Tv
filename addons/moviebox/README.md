# MovieBox addon (moviesonline.online)

Stremio/Nuvio addon for <https://moviesonline.online/> (the "MovieBox"
platform). Zero-dependency Node server in `server.js`.

## What it does

**Stream-only addon:** it provides no catalogs/homepage content and no meta —
Nuvio only asks it for playback streams when you open a movie/episode from
another addon's catalog, and it answers those requests.

- Streams: direct MP4 links (up to 1080p) per quality, resolved fresh via
  the backend's `/subject/play` endpoint (with `/subject/download` as
  fallback), including the `Referer` the CDN requires (sent via
  `behaviorHints.proxyHeaders`, which Nuvio forwards to the player).
- Also answers stream requests for IMDb ids (`tt...`) coming from other
  addons' catalogs by matching titles through Cinemeta.

## Deploy

See [`../README.md`](../README.md). After deploying, install
`https://<your-deployment>/manifest.json` in Nuvio under Addons.

## Notes

- The upstream `/subject/play` endpoint rate-limits to roughly one
  successful call per 2–3 minutes per IP, so resolved links are cached
  in-memory for an hour. If a stream comes back empty, wait a couple of
  minutes and retry — don't spam play.
- Signed CDN URLs expire after a few hours; the addon re-resolves them on
  each cache miss.
- `MOVIEBOX_SITE` env var switches the frontend origin (default
  `https://moviesonline.online`). The backend API is shared across the
  MovieBox mirror sites.
