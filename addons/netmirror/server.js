// NetMirror addon for Nuvio / Stremio (netmirror.movie backend).
//
// Original zero-dependency implementation of the NewTV API protocol that
// powers netmirror.movie: the API host rotates behind bootstrap domains
// (checknewtv.php hands out a base64 token_hash), and every call carries the
// Ott catalog header (nf = Netflix, pv = Prime Video, hs = Hotstar).
// Deploy server.js anywhere Node runs and install <deployment>/manifest.json
// in Nuvio.
//
// Note: upstream rate-limits aggressively per IP and sometimes answers
// player.php with an interstitial placeholder video instead of the title.
// That is server-side behaviour, independent of client; a fresh host IP and
// spaced-out plays work best.

const http = require("http");

const OTT = process.env.NETMIRROR_OTT || "nf";
const CINEMETA = "https://v3-cinemeta.strem.io";
const UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:136.0) Gecko/20100101 Firefox/136.0 /OS.GatuNewTV v1.0";

const BOOTSTRAP_DOMAINS = [
  "https://netmirror.movie",
  "https://mobiledetects.com",
  "https://mobiledetects.app",
  "https://mobiledetect.art",
  "https://mobiledetect.cc",
  "https://mobiledetect.click",
  "https://mobiledetect.ink",
  "https://mobiledetect.live",
  "https://mobiledetect.pro",
  "https://mobiledetect.shop",
  "https://mobiledetect.site",
  "https://mobiledetect.space",
  "https://mobiledetect.store",
  "https://mobiledetect.vip",
  "https://mobiledetect.wiki",
  "https://mobiledetect.xyz",
  "https://mobiledetects.art",
  "https://mobiledetects.cc",
  "https://mobiledetects.info",
  "https://mobiledetects.ink",
  "https://mobiledetects.live",
  "https://mobiledetects.pro",
  "https://mobiledetects.store",
  "https://mobiledetects.top",
  "https://mobiledetects.xyz",
];

function baseHeaders(extra = {}) {
  return {
    "Cache-Control": "no-cache, no-store, must-revalidate",
    Pragma: "no-cache",
    Expires: "0",
    "X-Requested-With": "NetmirrorNewTV v1.0",
    "User-Agent": UA,
    Accept: "application/json, text/plain, */*",
    ...extra,
  };
}

function apiHeaders(extra = {}) {
  return baseHeaders({ Ott: OTT, ...extra });
}

async function fetchJson(url, { headers = {}, timeoutMs = 15000 } = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const resp = await fetch(url, { headers, signal: controller.signal, redirect: "follow" });
    const text = await resp.text();
    let data = null;
    try {
      data = JSON.parse(text);
    } catch {
      data = null;
    }
    return { ok: resp.ok, status: resp.status, data };
  } finally {
    clearTimeout(timer);
  }
}

// ---------------------------------------------------------------------------
// API base resolution (checknewtv.php -> base64 token_hash)
// ---------------------------------------------------------------------------

let apiBaseCache = { url: null, at: 0 };
const API_BASE_TTL_MS = 60 * 60 * 1000;

async function resolveApiUrl() {
  if (apiBaseCache.url && Date.now() - apiBaseCache.at < API_BASE_TTL_MS) {
    return apiBaseCache.url;
  }
  for (const base of BOOTSTRAP_DOMAINS) {
    try {
      const r = await fetchJson(`${base}/checknewtv.php`, { headers: baseHeaders(), timeoutMs: 8000 });
      const tokenHash = r.data?.token_hash;
      if (tokenHash && typeof tokenHash === "string") {
        const decoded = Buffer.from(tokenHash.trim(), "base64").toString("utf8").trim().replace(/\/+$/, "");
        if (decoded) {
          apiBaseCache = { url: decoded, at: Date.now() };
          return decoded;
        }
      }
    } catch {
      // try next bootstrap domain
    }
  }
  throw new Error("Failed to resolve NetMirror API base URL");
}

async function apiGet(pathAndQuery, extraHeaders = {}) {
  const apiBase = await resolveApiUrl();
  const r = await fetchJson(`${apiBase}${pathAndQuery}`, { headers: apiHeaders(extraHeaders) });
  if (!r.ok || !r.data) throw new Error(`NetMirror API ${r.status} for ${pathAndQuery}`);
  return { data: r.data, apiBase };
}

// post.php responses are cached briefly; catalog enrichment fans out a lot.
const postCache = new Map();
const POST_TTL_MS = 10 * 60 * 1000;

async function fetchPost(id) {
  const cached = postCache.get(id);
  if (cached && Date.now() - cached.at < POST_TTL_MS) return cached.data;
  const { data } = await apiGet(`/newtv/post.php?id=${encodeURIComponent(id)}`, {
    Lastep: "",
    Usertoken: "",
  });
  postCache.set(id, { at: Date.now(), data });
  return data;
}

function buildPosterUrl(template, id) {
  if (!template || !id) return undefined;
  const t = String(template);
  if (t.includes("------------------")) return t.replace("------------------", String(id));
  return `${t.replace(/\/+$/, "")}/${id}.jpg`;
}

function parseSeasonEpisode(epItem, seasonFallback) {
  const info = Array.isArray(epItem.info) ? epItem.info : [];
  let episode = String(epItem.ep || "").replace("E", "").trim();
  let epNum = parseInt(episode, 10);
  if (Number.isNaN(epNum)) {
    const fromInfo = info.find((s) => /^E\d+$/.test(String(s).trim()));
    epNum = fromInfo ? parseInt(fromInfo.slice(1), 10) : null;
  }
  let season = String(epItem.s || "").replace("S", "").trim();
  let seNum = parseInt(season, 10);
  if (Number.isNaN(seNum)) {
    const fromInfo = info.find((s) => /^S\d+$/.test(String(s).trim()));
    seNum = fromInfo ? parseInt(fromInfo.slice(1), 10) : seasonFallback;
  }
  if (seNum === null || seNum === undefined || Number.isNaN(seNum)) seNum = seasonFallback ?? null;
  return { season: seNum, episode: epNum };
}

async function fetchSeasonEpisodes(seasonId, seasonNumber) {
  const episodes = [];
  let page = 1;
  while (page <= 4) {
    const { data } = await apiGet(
      `/newtv/episodes.php?id=${encodeURIComponent(seasonId)}&page=${page}`
    );
    const list = Array.isArray(data.episodes) ? data.episodes : [];
    for (const ep of list) {
      if (!ep || !ep.id) continue;
      const { season, episode } = parseSeasonEpisode(ep, seasonNumber);
      episodes.push({
        id: `nm:${ep.id}`,
        season: season ?? seasonNumber ?? 1,
        episode: episode ?? episodes.length + 1,
        title: ep.t && String(ep.t).trim() ? String(ep.t) : `Episode ${episode ?? episodes.length + 1}`,
        overview: ep.ep_desc || undefined,
      });
    }
    if (data.nextPageShow !== 1 && data.nextPageShow !== "1") break;
    page++;
  }
  return episodes;
}

function isSeriesPost(post) {
  if (Array.isArray(post.season) && post.season.length > 0) return true;
  const type = String(post.type || "").toLowerCase();
  if (type === "tv" || type === "series") return true;
  if (Array.isArray(post.episodes) && post.episodes.some((e) => e && (e.s || e.ep))) return true;
  return false;
}

function normalizeTitle(title) {
  return String(title || "")
    .toLowerCase()
    .replace(/[^a-z0-9 ]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

// ---------------------------------------------------------------------------
// Cinemeta resolution for tt... ids
// ---------------------------------------------------------------------------

async function cinemetaMeta(type, imdbId) {
  const r = await fetchJson(`${CINEMETA}/meta/${type}/${imdbId}.json`, { timeoutMs: 10000 });
  if (!r.ok || !r.data?.meta) return null;
  return r.data.meta;
}

async function searchPosts(query) {
  const { data, apiBase } = await apiGet(
    `/newtv/search.php?s=${encodeURIComponent(query)}`
  );
  return { data, apiBase };
}

async function resolvePostIdByTitle(title, year, wantSeries) {
  const { data } = await searchPosts(title);
  const results = Array.isArray(data.searchResult) ? data.searchResult : [];
  if (!results.length) return null;
  const wanted = normalizeTitle(title);
  const candidates = results.slice(0, 5);
  let best = null;
  let bestScore = -1;
  for (const item of candidates) {
    if (!item.id) continue;
    let score = 0;
    if (normalizeTitle(item.t) === wanted) score += 4;
    else if (normalizeTitle(item.t).startsWith(wanted) || wanted.startsWith(normalizeTitle(item.t))) score += 2;
    try {
      const post = await fetchPost(item.id);
      const postTitle = post.title || post.title_name || item.t;
      if (normalizeTitle(postTitle) === wanted) score += 2;
      const postYear = parseInt(post.year || 0, 10);
      if (year && postYear) {
        if (postYear === year) score += 3;
        else if (Math.abs(postYear - year) === 1) score += 1;
        else score -= 2;
      }
      if (wantSeries !== null) {
        const series = isSeriesPost(post);
        if (series === wantSeries) score += 2;
        else score -= 3;
      }
      if (score > bestScore) {
        bestScore = score;
        best = { id: item.id, post };
      }
    } catch {
      // keep searching other candidates
    }
  }
  return best;
}

// ---------------------------------------------------------------------------
// Stremio shapes
// ---------------------------------------------------------------------------

function postTitle(post, fallbackId) {
  return post.title || post.title_name || fallbackId || "";
}

async function getCatalog(type, search, skip) {
  const wantSeries = type === "series";
  if (search && search.trim()) {
    const { data } = await searchPosts(search.trim());
    const referer = data.img_referer || "";
    const template = data.imgcdn || data.detailsimgcdn || "";
    const items = (Array.isArray(data.searchResult) ? data.searchResult : [])
      .filter((i) => i && i.id && i.t)
      .slice(skip || 0, (skip || 0) + 40)
      .map((i) => ({
        id: `nm:${i.id}`,
        type,
        name: i.t,
        poster: buildPosterUrl(template, i.id),
        posterShape: "poster",
      }));
    return { metas: items };
  }

  // No search: homepage categories from main.php, enriched via post.php so
  // previews carry real titles/years (main.php only returns numeric ids).
  const { data: main } = await apiGet("/newtv/main.php", {
    Page: "all",
    Recentplay: "",
    Watchlist: "",
    Usertoken: "",
  });
  const categories = Array.isArray(main.post) ? main.post : [];
  const ids = [];
  for (const cat of categories.slice(0, 2)) {
    for (const raw of String(cat.ids || "").split(",")) {
      const id = raw.trim();
      if (id) ids.push(id);
      if (ids.length >= 30) break;
    }
    if (ids.length >= 30) break;
  }
  const posts = await Promise.all(
    ids.map(async (id) => {
      try {
        return { id, post: await fetchPost(id) };
      } catch {
        return null;
      }
    })
  );
  const metas = [];
  for (const entry of posts) {
    if (!entry) continue;
    const { id, post } = entry;
    const series = isSeriesPost(post);
    if (series !== wantSeries) continue;
    const year = parseInt(post.year || 0, 10) || null;
    metas.push({
      id: `nm:${id}`,
      type,
      name: postTitle(post, id),
      poster: buildPosterUrl(post.main_poster, id),
      posterShape: "poster",
      releaseInfo: year ? String(year) : undefined,
      year: year || undefined,
      description: post.desc || undefined,
    });
  }
  // If type filtering removed everything (type field unreliable), fall back
  // to returning the enriched items for the requested type anyway.
  if (metas.length === 0) {
    for (const entry of posts) {
      if (!entry) continue;
      const { id, post } = entry;
      const year = parseInt(post.year || 0, 10) || null;
      metas.push({
        id: `nm:${id}`,
        type,
        name: postTitle(post, id),
        poster: buildPosterUrl(post.main_poster, id),
        posterShape: "poster",
        releaseInfo: year ? String(year) : undefined,
        year: year || undefined,
        description: post.desc || undefined,
      });
    }
  }
  return { metas: metas.slice(skip || 0, (skip || 0) + 40) };
}

async function getMeta(type, id) {
  let postId = null;
  if (id.startsWith("nm:")) {
    postId = id.slice(3).split(":")[0];
  } else if (id.startsWith("tt")) {
    const imdbId = id.split(":")[0];
    const cinemeta = await cinemetaMeta(type, imdbId);
    const title = cinemeta?.name;
    const year = parseInt(cinemeta?.year || cinemeta?.releaseInfo || 0, 10) || null;
    if (!title) return null;
    const resolved = await resolvePostIdByTitle(title, year, type === "series");
    if (!resolved) return null;
    postId = resolved.id;
  } else {
    return null;
  }

  const post = await fetchPost(postId);
  if (!post) return null;
  const series = isSeriesPost(post);
  const year = parseInt(post.year || 0, 10) || null;
  const castStr =
    (post.cast && String(post.cast).trim()) ||
    (Array.isArray(post.moredetails)
      ? post.moredetails.find((m) => String(m.k || "").toLowerCase() === "cast")?.v
      : "") ||
    "";
  const genreStr =
    (post.genre && String(post.genre).trim()) ||
    (Array.isArray(post.moredetails)
      ? post.moredetails.find((m) => String(m.k || "").toLowerCase().includes("genre"))?.v
      : "") ||
    "";
  const ratingRaw =
    String(post.match || "").replace("IMDb ", "").trim() ||
    (Array.isArray(post.moredetails)
      ? String(post.moredetails.find((m) => String(m.k || "").toLowerCase().includes("rating"))?.v || "").replace("IMDb ", "").trim()
      : "");

  const meta = {
    id: `nm:${postId}`,
    type: series ? "series" : "movie",
    name: postTitle(post, postId),
    poster: buildPosterUrl(post.main_poster, postId),
    posterShape: "poster",
    background: buildPosterUrl(post.main_poster, postId),
    description: post.desc || undefined,
    releaseInfo: year ? String(year) : undefined,
    year: year || undefined,
    genres: genreStr
      ? genreStr.split(",").map((g) => g.trim()).filter(Boolean).slice(0, 8)
      : undefined,
    cast: castStr
      ? castStr.split(",").map((c) => c.trim()).filter(Boolean)
      : undefined,
    imdbRating: ratingRaw || undefined,
  };

  if (series) {
    const videos = [];
    if (Array.isArray(post.season) && post.season.length > 0) {
      for (const seasonItem of post.season) {
        if (!seasonItem || !seasonItem.id) continue;
        const seasonNumber = parseInt(String(seasonItem.s || "").replace("S", ""), 10) || null;
        try {
          const eps = await fetchSeasonEpisodes(seasonItem.id, seasonNumber);
          videos.push(...eps);
        } catch {
          // skip broken season
        }
      }
    } else if (Array.isArray(post.episodes)) {
      for (const ep of post.episodes) {
        if (!ep || !ep.id) continue;
        const { season, episode } = parseSeasonEpisode(ep, 1);
        videos.push({
          id: `nm:${ep.id}`,
          season: season ?? 1,
          episode: episode ?? videos.length + 1,
          title: ep.t && String(ep.t).trim() ? String(ep.t) : `Episode ${episode ?? videos.length + 1}`,
          overview: ep.ep_desc || undefined,
        });
      }
    }
    videos.sort((a, b) => (a.season - b.season) || (a.episode - b.episode));
    meta.videos = videos;
  }
  return { meta };
}

async function resolvePlayerLink(postId) {
  const { data, apiBase } = await apiGet(
    `/newtv/player.php?id=${encodeURIComponent(postId)}`,
    { Usertoken: "" }
  );
  const link = data?.video_link;
  if (!link || typeof link !== "string") return null;
  return {
    url: link,
    referer: data.referer && typeof data.referer === "string" ? data.referer : apiBase,
  };
}

async function getStreams(type, id) {
  let playId = null;

  if (id.startsWith("nm:")) {
    // nm:{movieOrEpisodePostId} — meta video ids already point at the
    // playable post id, exactly what player.php expects.
    playId = id.slice(3).split(":")[0];
  } else if (id.startsWith("tt")) {
    const segments = id.split(":");
    const imdbId = segments[0];
    const season = segments.length >= 3 ? parseInt(segments[1], 10) : null;
    const episode = segments.length >= 3 ? parseInt(segments[2], 10) : null;
    const cinemeta = await cinemetaMeta(type, imdbId);
    const title = cinemeta?.name;
    const year = parseInt(cinemeta?.year || cinemeta?.releaseInfo || 0, 10) || null;
    if (!title) return { streams: [] };
    const resolved = await resolvePostIdByTitle(title, year, type === "series");
    if (!resolved) return { streams: [] };

    if (type === "series" && season !== null && episode !== null) {
      const post = resolved.post;
      let found = null;
      if (Array.isArray(post.season) && post.season.length > 0) {
        for (const seasonItem of post.season) {
          if (!seasonItem || !seasonItem.id) continue;
          const seasonNumber = parseInt(String(seasonItem.s || "").replace("S", ""), 10) || null;
          const eps = await fetchSeasonEpisodes(seasonItem.id, seasonNumber).catch(() => []);
          found = eps.find((e) => e.season === season && e.episode === episode);
          if (found) break;
        }
      } else if (Array.isArray(post.episodes)) {
        for (const ep of post.episodes) {
          if (!ep || !ep.id) continue;
          const parsed = parseSeasonEpisode(ep, 1);
          if (parsed.season === season && parsed.episode === episode) {
            found = { id: `nm:${ep.id}` };
            break;
          }
        }
      }
      if (!found) return { streams: [] };
      playId = found.id.slice(3);
    } else {
      playId = resolved.id;
    }
  } else {
    return { streams: [] };
  }

  if (!playId) return { streams: [] };
  const resolved = await resolvePlayerLink(playId).catch(() => null);
  if (!resolved) return { streams: [] };
  return {
    streams: [
      {
        name: "NetMirror",
        description: "NewTV",
        url: resolved.url,
        behaviorHints: {
          notWebReady: true,
          proxyHeaders: {
            request: {
              Referer: resolved.referer,
              "User-Agent": UA,
            },
          },
        },
      },
    ],
  };
}

const manifest = {
  id: "org.nuvio.netmirror",
  version: "1.0.0",
  name: OTT === "nf" ? "NetMirror (Netflix)" : `NetMirror (${OTT})`,
  description:
    "Movies & series from netmirror.movie via the NewTV API. Set NETMIRROR_OTT=pv or hs on the server for Prime Video / Hotstar catalogs.",
  resources: ["catalog", "meta", "stream"],
  types: ["movie", "series"],
  idPrefixes: ["tt", "nm:"],
  catalogs: [
    {
      type: "movie",
      id: "nm-top-movies",
      name: "NetMirror Movies",
      extra: [{ name: "search", isRequired: false }],
    },
    {
      type: "series",
      id: "nm-top-series",
      name: "NetMirror Series",
      extra: [{ name: "search", isRequired: false }],
    },
  ],
  behaviorHints: { configurable: false },
};

// ---------------------------------------------------------------------------
// HTTP plumbing
// ---------------------------------------------------------------------------

function sendJson(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    "Content-Type": "application/json",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "*",
    "Cache-Control": status === 200 ? "max-age=60, stale-while-revalidate=300" : "no-cache",
  });
  res.end(body);
}

async function handle(req, res) {
  try {
    if (req.method === "OPTIONS") {
      res.writeHead(204, {
        "Access-Control-Allow-Origin": "*",
        "Access-Control-Allow-Methods": "GET, OPTIONS",
        "Access-Control-Allow-Headers": "*",
      });
      return res.end();
    }
    const url = new URL(req.url, "http://addon.local");
    const path = url.pathname;

    if (path === "/" || path === "/manifest.json") {
      if (path === "/") {
        const host = req.headers.host || "localhost";
        return sendJson(res, 200, {
          name: manifest.name,
          manifest: `https://${host}/manifest.json`,
          hint: "Install this manifest URL in Nuvio/Stremio under Addons.",
        });
      }
      return sendJson(res, 200, manifest);
    }

    let m;
    if ((m = path.match(/^\/catalog\/([^/]+)\/([^/]+)\.json$/))) {
      const type = decodeURIComponent(m[1]);
      const search = url.searchParams.get("search") || "";
      const skip = parseInt(url.searchParams.get("skip") || "0", 10) || 0;
      const data = await getCatalog(type, search, skip);
      return sendJson(res, 200, data);
    }

    if ((m = path.match(/^\/meta\/([^/]+)\/(.+)\.json$/))) {
      const type = decodeURIComponent(m[1]);
      const id = decodeURIComponent(m[2]);
      const data = await getMeta(type, id);
      if (!data) return sendJson(res, 404, { meta: null });
      return sendJson(res, 200, data);
    }

    if ((m = path.match(/^\/stream\/([^/]+)\/(.+)\.json$/))) {
      const type = decodeURIComponent(m[1]);
      const id = decodeURIComponent(m[2]);
      const data = await getStreams(type, id);
      return sendJson(res, 200, data);
    }

    return sendJson(res, 404, { error: "not found" });
  } catch (err) {
    return sendJson(res, 500, { error: String(err && err.message ? err.message : err) });
  }
}

module.exports = handle;

if (require.main === module) {
  const port = parseInt(process.env.PORT || "7000", 10);
  http.createServer(handle).listen(port, () => {
    console.log(`${manifest.name} addon listening on port ${port}`);
    console.log(`Install: http://localhost:${port}/manifest.json`);
  });
}
