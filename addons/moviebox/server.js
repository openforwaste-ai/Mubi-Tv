// MovieBox addon for Nuvio / Stremio (moviesonline.online backend).
//
// Original zero-dependency implementation. Speaks the Stremio addon protocol
// (manifest / catalog / meta / stream) and resolves playback through the
// public MovieBox BFF API (h5-api.aoneroom.com) that powers
// moviesonline.online. Deploy server.js anywhere Node runs (Vercel, Render,
// a VPS, Termux...) and install <deployment>/manifest.json in Nuvio.

const http = require("http");
const crypto = require("crypto");

const API = "https://h5-api.aoneroom.com";
const SITE = process.env.MOVIEBOX_SITE || "https://moviesonline.online";
const UA =
  "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/152.0.0.0 Safari/537.36";
const CINEMETA = "https://v3-cinemeta.strem.io";

// ---------------------------------------------------------------------------
// tiny HTTP helpers
// ---------------------------------------------------------------------------

function commonHeaders(referer, extra = {}) {
  return {
    "User-Agent": UA,
    Accept: "application/json",
    "X-Client-Info": '{"timezone":"Africa/Lagos"}',
    Origin: SITE,
    Referer: referer || SITE + "/",
    ...extra,
  };
}

async function fetchJson(url, { method = "GET", headers = {}, body = null, timeoutMs = 15000 } = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const resp = await fetch(url, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
      signal: controller.signal,
      redirect: "follow",
    });
    const text = await resp.text();
    let data = null;
    try {
      data = JSON.parse(text);
    } catch {
      data = null;
    }
    return { ok: resp.ok, status: resp.status, headers: resp.headers, data };
  } finally {
    clearTimeout(timer);
  }
}

// ---------------------------------------------------------------------------
// anonymous JWT for the BFF search endpoint (same flow the website uses:
// search-suggest with an X-Client-Token returns an anonymous token in the
// x-user response header).
// ---------------------------------------------------------------------------

let jwtCache = { token: null, expiresAt: 0 };

function clientToken() {
  const e = String(Math.floor(Date.now() / 1000));
  const reversed = e.split("").reverse().join("");
  const md5 = crypto.createHash("md5").update(reversed).digest("hex");
  return `${e},${md5}`;
}

function jwtExpiry(token) {
  try {
    const payload = JSON.parse(Buffer.from(token.split(".")[1], "base64url").toString("utf8"));
    return typeof payload.exp === "number" ? payload.exp * 1000 : 0;
  } catch {
    return 0;
  }
}

async function mintJwt() {
  const r = await fetchJson(`${API}/wefeed-h5api-bff/subject/search-suggest`, {
    method: "POST",
    headers: commonHeaders(SITE + "/", {
      Authorization: "",
      "Content-Type": "application/json",
      "X-Client-Token": clientToken(),
      "X-Request-Lang": "en",
    }),
    body: { keyword: "movie", perPage: 10 },
    timeoutMs: 10000,
  });
  if (!r.ok) return null;
  const xuser = r.headers.get("x-user");
  if (!xuser) return null;
  try {
    const token = JSON.parse(xuser).token;
    return token && typeof token === "string" ? token : null;
  } catch {
    return null;
  }
}

async function ensureJwt(force = false) {
  const weekMs = 7 * 24 * 3600 * 1000;
  if (
    !force &&
    jwtCache.token &&
    (!jwtCache.expiresAt || jwtCache.expiresAt - Date.now() > weekMs)
  ) {
    return jwtCache.token;
  }
  const token = await mintJwt();
  if (token) {
    jwtCache = { token, expiresAt: jwtExpiry(token) };
    return token;
  }
  return jwtCache.token;
}

// ---------------------------------------------------------------------------
// MovieBox API calls
// ---------------------------------------------------------------------------

async function searchSubjects(keyword, page = 1) {
  let token = await ensureJwt();
  for (let attempt = 0; attempt < 2; attempt++) {
    if (!token) break;
    const r = await fetchJson(`${API}/wefeed-h5api-bff/subject/search`, {
      method: "POST",
      headers: commonHeaders(SITE + "/", {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
        "X-Request-Lang": "en",
      }),
      body: { keyword, page, perPage: 0, subjectType: 0 },
      timeoutMs: 12000,
    });
    if (r.status === 401 || r.status === 403) {
      token = await ensureJwt(true);
      continue;
    }
    if (!r.ok || !r.data) return [];
    const items = r.data?.data?.items;
    return Array.isArray(items) ? items : [];
  }
  return [];
}

async function fetchTrending(page = 1, perPage = 30) {
  const r = await fetchJson(
    `${API}/wefeed-h5api-bff/subject/trending?page=${page}&perPage=${perPage}`,
    { headers: commonHeaders() }
  );
  if (!r.ok || !r.data) return [];
  const items = r.data?.data?.subjectList || r.data?.data || [];
  return Array.isArray(items) ? items : [];
}

async function fetchDetail(detailPath) {
  const r = await fetchJson(
    `${API}/wefeed-h5api-bff/detail?detailPath=${encodeURIComponent(detailPath)}`,
    { headers: commonHeaders() }
  );
  if (!r.ok || !r.data?.data?.subject) return null;
  return r.data.data; // { subject, resource, stars }
}

function normalizeQualities(streams) {
  return (streams || [])
    .map((s) => ({
      resolution: parseInt(s.resolutions || s.resolution || 0, 10) || 0,
      size: parseInt(s.size || 0, 10) || 0,
      url: s.url || "",
      vipLocked: !!s.vipLocked,
      codec: s.codecName || "",
    }))
    .filter((q) => q.url && !q.vipLocked)
    .sort((a, b) => b.resolution - a.resolution);
}

// Playback links are rate-limited upstream (~1 successful call per few
// minutes per IP), so cache resolved qualities briefly.
const linksCache = new Map();
const LINKS_TTL_MS = 60 * 60 * 1000;

async function fetchLinks(detailPath, season = 0, episode = 0) {
  const cacheKey = `${detailPath}|${season}|${episode}`;
  const cached = linksCache.get(cacheKey);
  if (cached && Date.now() - cached.at < LINKS_TTL_MS) return cached.qualities;

  const detail = await fetchDetail(detailPath);
  if (!detail) return [];
  const subject = detail.subject;
  const isTv = subject.subjectType === 2;
  const se = isTv ? Math.max(parseInt(season, 10) || 1, 1) : 0;
  const ep = isTv ? Math.max(parseInt(episode, 10) || 1, 1) : 0;
  const playReferer = `${SITE}/play/${detailPath}`;

  let qualities = [];
  const playResp = await fetchJson(
    `${API}/wefeed-h5api-bff/subject/play?subjectId=${subject.subjectId}&se=${se}&ep=${ep}&detailPath=${encodeURIComponent(detailPath)}`,
    { headers: commonHeaders(playReferer), timeoutMs: 20000 }
  );
  qualities = normalizeQualities(playResp.data?.data?.streams || []);

  if (qualities.length === 0) {
    // Fallback: the /download source served through the site proxy
    // (1080P may come back VIP-locked there; we filter those out).
    const dlResp = await fetchJson(
      `${SITE}/wefeed-h5api-bff/subject/download?subjectId=${subject.subjectId}&se=${se}&ep=${ep}&detailPath=${encodeURIComponent(detailPath)}`,
      { headers: commonHeaders(playReferer), timeoutMs: 20000 }
    );
    qualities = normalizeQualities(dlResp.data?.data?.downloads || []);
  }

  if (qualities.length > 0) {
    linksCache.set(cacheKey, { at: Date.now(), qualities });
  }
  return qualities;
}

// ---------------------------------------------------------------------------
// Cinemeta (IMDb) resolution for tt... ids
// ---------------------------------------------------------------------------

async function cinemetaMeta(type, imdbId) {
  const r = await fetchJson(`${CINEMETA}/meta/${type}/${imdbId}.json`, { timeoutMs: 10000 });
  if (!r.ok || !r.data?.meta) return null;
  return r.data.meta;
}

function normalizeTitle(title) {
  return String(title || "")
    .toLowerCase()
    .replace(/[^a-z0-9 ]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function subjectYear(s) {
  const rel = String(s.releaseDate || "");
  const m = rel.match(/(\d{4})/);
  if (m) return parseInt(m[1], 10);
  const y = parseInt(s.year || 0, 10);
  return y || null;
}

async function findDetailPathByTitle(title, year, wantTv) {
  const results = await searchSubjects(title, 1);
  if (!results.length) return null;
  const wanted = normalizeTitle(title);
  let best = null;
  let bestScore = -1;
  for (const s of results) {
    if (!s.detailPath) continue;
    const isTv = s.subjectType === 2;
    if (wantTv !== null && isTv !== wantTv) continue;
    let score = 0;
    if (normalizeTitle(s.title) === wanted) score += 4;
    else if (normalizeTitle(s.title).startsWith(wanted) || wanted.startsWith(normalizeTitle(s.title))) score += 2;
    const sy = subjectYear(s);
    if (year && sy) {
      if (sy === year) score += 3;
      else if (Math.abs(sy - year) === 1) score += 1;
      else score -= 2;
    }
    if (score > bestScore) {
      bestScore = score;
      best = s;
    }
  }
  return best?.detailPath || null;
}

// ---------------------------------------------------------------------------
// Stremio shapes
// ---------------------------------------------------------------------------

function toPreview(s, typeOverride) {
  if (!s) return null;
  const tv = s.subjectType === 2;
  const type = typeOverride || (tv ? "series" : "movie");
  const year = subjectYear(s);
  const cover = typeof s.cover === "string" ? s.cover : s.cover?.url || "";
  const genres = String(s.genre || "")
    .split(",")
    .map((g) => g.trim())
    .filter(Boolean)
    .slice(0, 6);
  return {
    id: `mb:${s.detailPath}`,
    type,
    name: s.title || "",
    poster: cover || undefined,
    releaseInfo: year ? String(year) : undefined,
    year: year || undefined,
    genres: genres.length ? genres : undefined,
    imdbRating: s.imdbRatingValue ? String(s.imdbRatingValue) : undefined,
    description: s.description || undefined,
  };
}

async function getCatalog(type, search, skip) {
  const page = Math.floor((skip || 0) / 30) + 1;
  let items = [];
  if (search && search.trim()) {
    const results = await searchSubjects(search.trim(), page);
    items = results
      .map((s) => toPreview(s))
      .filter((m) => m && m.name && m.type === type);
  } else {
    const results = await fetchTrending(page, 60);
    items = results
      .map((s) => toPreview(s))
      .filter((m) => m && m.name && m.type === type);
  }
  return { metas: items.filter(Boolean) };
}

async function getMeta(type, id) {
  let detailPath = null;
  if (id.startsWith("mb:")) {
    detailPath = id.slice(3).split(":")[0];
  } else if (id.startsWith("tt")) {
    const cinemeta = await cinemetaMeta(type, id);
    const title = cinemeta?.name;
    const year = parseInt(cinemeta?.year || cinemeta?.releaseInfo || 0, 10) || null;
    if (!title) return null;
    detailPath = await findDetailPathByTitle(title, year, type === "series");
    if (!detailPath) return null;
  } else {
    return null;
  }

  const detail = await fetchDetail(detailPath);
  if (!detail) return null;
  const subject = detail.subject;
  const isTv = subject.subjectType === 2;
  const year = subjectYear(subject);
  const metaType = isTv ? "series" : "movie";

  const meta = {
    id: `mb:${detailPath}`,
    type: metaType,
    name: subject.title || "",
    poster: subject.cover?.url || undefined,
    background: subject.cover?.url || undefined,
    description: subject.description || undefined,
    releaseInfo: year ? String(year) : undefined,
    year: year || undefined,
    genres: String(subject.genre || "")
      .split(",")
      .map((g) => g.trim())
      .filter(Boolean)
      .slice(0, 8),
    cast: (detail.stars || []).map((s) => s.name).filter(Boolean),
    imdbRating: subject.imdbRatingValue ? String(subject.imdbRatingValue) : undefined,
  };
  if (detail.stars?.length) {
    meta.cast = detail.stars.map((s) => s.name).filter(Boolean);
  }

  if (isTv) {
    const videos = [];
    for (const season of detail.resource?.seasons || []) {
      const se = parseInt(season.se, 10) || 1;
      const maxEp = parseInt(season.maxEp, 10) || 0;
      for (let ep = 1; ep <= maxEp; ep++) {
        videos.push({
          id: `mb:${detailPath}:${se}:${ep}`,
          season: se,
          episode: ep,
          title: `Episode ${ep}`,
        });
      }
    }
    meta.videos = videos;
  }
  return { meta };
}

async function getStreams(type, id) {
  let detailPath = null;
  let season = 0;
  let episode = 0;

  if (id.startsWith("mb:")) {
    const parts = id.slice(3).split(":");
    detailPath = parts[0];
    if (parts.length >= 3) {
      season = parseInt(parts[1], 10) || 0;
      episode = parseInt(parts[2], 10) || 0;
    }
  } else if (id.startsWith("tt")) {
    const segments = id.split(":");
    const imdbId = segments[0];
    if (segments.length >= 3) {
      season = parseInt(segments[1], 10) || 0;
      episode = parseInt(segments[2], 10) || 0;
    }
    const cinemeta = await cinemetaMeta(type, imdbId);
    const title = cinemeta?.name;
    const year = parseInt(cinemeta?.year || cinemeta?.releaseInfo || 0, 10) || null;
    if (!title) return { streams: [] };
    detailPath = await findDetailPathByTitle(title, year, type === "series");
    if (!detailPath) return { streams: [] };
  } else {
    return { streams: [] };
  }

  const qualities = await fetchLinks(detailPath, season, episode);
  const streams = qualities.map((q) => {
    const sizeMb = q.size ? `${(q.size / 1e6).toFixed(2)} MB` : "";
    return {
      name: "MovieBox",
      description: [q.resolution ? `${q.resolution}p` : "", "MP4", sizeMb].filter(Boolean).join(" • "),
      url: q.url,
      behaviorHints: {
        notWebReady: true,
        proxyHeaders: {
          request: {
            Referer: SITE + "/",
            "User-Agent": UA,
          },
        },
      },
    };
  });
  return { streams };
}

const manifest = {
  id: "org.nuvio.moviebox",
  version: "1.0.0",
  name: "MovieBox (moviesonline)",
  description:
    "Movies & series from moviesonline.online via the MovieBox backend. Direct MP4 streams up to 1080p.",
  resources: ["catalog", "meta", "stream"],
  types: ["movie", "series"],
  idPrefixes: ["tt", "mb:"],
  catalogs: [
    {
      type: "movie",
      id: "mb-top-movies",
      name: "MovieBox Movies",
      extra: [{ name: "search", isRequired: false }],
    },
    {
      type: "series",
      id: "mb-top-series",
      name: "MovieBox Series",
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
