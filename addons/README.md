# Nuvio addons

These two folders are standalone **Stremio addons** (the same addon system
Nuvio uses for Cinemeta/Torrentio/etc.). They replace scraper plugins:
instead of running inside the app, each addon is a tiny HTTP server that
Nuvio talks to over the network, so it can be fixed/updated on the server
without an app update.

| Folder | Site | Backend |
| --- | --- | --- |
| [`moviebox/`](moviebox/README.md) | moviesonline.online | MovieBox BFF API (`h5-api.aoneroom.com`) |
| [`netmirror/`](netmirror/README.md) | netmirror.movie | NewTV API (rotating host via `checknewtv.php`) |

> The old NetMirror CloudStream **plugin** (`netmirror-extension/` +
> `cloudstream-repo/`) has been removed from this repo. Use the addon
> below instead.

## Why a deployed server?

A Stremio addon must answer HTTP requests (`/manifest.json`,
`/catalog/...`, `/meta/...`, `/stream/...`) from the user's device, so it
needs to be running somewhere reachable. Both addons are single-file,
zero-dependency Node 18+ servers (`server.js` only, no `npm install`
needed), which deploy for free in about two minutes:

### Option A — Vercel (recommended)

1. Push/fork this repo to your GitHub.
2. At <https://vercel.com/new> import the repo.
3. Set **Root Directory** to `addons/moviebox` (or `addons/netmirror`).
4. Deploy. Your manifest URL is:
   `https://<your-project>.vercel.app/manifest.json`
5. In Nuvio: **Addons → Add** → paste the manifest URL.

### Option B — Render / any Node host

1. New Web Service from this repo.
2. Build command: *(leave empty)* — there are no dependencies.
3. Start command: `node addons/moviebox/server.js`
   (Render sets `PORT` automatically).
4. Install `https://<your-service>.onrender.com/manifest.json` in Nuvio.

### Option C — your own machine / VPS / Termux

```bash
cd addons/moviebox
node server.js        # listens on $PORT (default 7000)
```

Then install `http://<host>:7000/manifest.json` in Nuvio (same network)
or put it behind HTTPS.

Both addons also supply streams for titles browsed through other addons:
when Nuvio asks for streams of an IMDb id (`tt...`), the addon looks the
title up via Cinemeta and matches it against the site's own search.
