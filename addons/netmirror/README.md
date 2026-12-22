# NetMirror addon (netmirror.movie)

Stremio/Nuvio addon for <https://netmirror.movie/>. Zero-dependency Node
server in `server.js` implementing the NewTV API protocol:

- The API host rotates: bootstrap domains answer `checknewtv.php` with a
  base64 `token_hash` that decodes to the current API base (cached 1h).
- Every call carries the `Ott` catalog header and the
  `X-Requested-With: NetmirrorNewTV v1.0` header the backend expects.
- **Stream-only:** no catalogs/homepage content and no meta resources — the
  addon only answers playback stream requests for titles opened from other
  addons' catalogs. Internally it resolves the title via `search.php` /
  `post.php` / `episodes.php`, then `player.php` → `video_link` + `referer`
  (forwarded to the player via `behaviorHints.proxyHeaders`).
- Also answers stream requests for IMDb ids (`tt...`) from other addons'
  catalogs by matching titles through Cinemeta + `search.php`.

This replaces the old in-app NetMirror CloudStream plugin, which has been
removed from the Nuvio repo.

## Deploy

See [`../README.md`](../README.md). After deploying, install
`https://<your-deployment>/manifest.json` in Nuvio under Addons.

### Prime Video / Hotstar catalogs

Set the environment variable `NETMIRROR_OTT` on the server:

- `nf` (default) — Netflix catalog
- `pv` — Prime Video catalog
- `hs` — Hotstar/Disney catalog

Deploy a separate instance per catalog if you want more than one.

## Known upstream behaviour

NetMirror's backend rate-limits by IP: `player.php` sometimes returns an
interstitial "too many requests" placeholder video instead of the title.
That is server-side and affects every client (website included when the
limit trips). A fresh deployment IP usually starts clean; avoid rapid
repeated plays from the same network, and if you hit the placeholder,
wait several minutes before retrying.
