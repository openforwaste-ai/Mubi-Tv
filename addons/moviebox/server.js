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
  } catch (e) {
    return {
      ok: false,
      status: 0,
      headers: new Headers(),
      data: null,
      error: String((e && e.message) || e),
    };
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

async function searchPageWithToken(token, keyword, page, subjectType = 0) {
  if (!token) return null;
  const r = await fetchJson(`${API}/wefeed-h5api-bff/subject/search`, {
    method: "POST",
    headers: commonHeaders(SITE + "/", {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json",
      "X-Request-Lang": "en",
    }),
    body: { keyword, page, perPage: 0, subjectType },
    timeoutMs: 12000,
  });
  if (r.status === 401 || r.status === 403) return "UNAUTHORIZED";
  if (!r.ok || !r.data) return null;
  const items = r.data?.data?.items;
  if (!Array.isArray(items)) return null;
  return { items, hasMore: !!r.data?.data?.pager?.hasMore };
}

/**
 * Mint a fresh identity that lands in the MAJORITY rank bucket: mint up to
 * 3 candidate tokens, fetch one search page with each, keep the candidate
 * whose result order matches at least one other (majority vote). Falls
 * back to the first successfully minted token.
 */
async function calibrateMajorityJwt() {
  const candidates = [];
  for (let i = 0; i < 3; i++) {
    const tok = await mintJwt();
    if (tok) candidates.push(tok);
  }
  if (!candidates.length) return null;
  if (candidates.length === 1) return candidates[0];
  const orders = [];
  for (const tok of candidates) {
    const res = await searchPageWithToken(tok, "odyssey", 1);
    orders.push(res && res !== "UNAUTHORIZED" ? res.items.map((i) => String(i?.subjectId || "")).join(",") : null);
  }
  const counts = new Map();
  for (const sig of orders) if (sig) counts.set(sig, (counts.get(sig) || 0) + 1);
  let bestSig = null;
  let bestN = 0;
  for (const [sig, n] of counts) {
    if (n > bestN) {
      bestN = n;
      bestSig = sig;
    }
  }
  if (bestSig && bestN >= 2) {
    const idx = orders.indexOf(bestSig);
    if (idx >= 0) return candidates[idx];
  }
  return candidates[0];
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
  const token = await calibrateMajorityJwt();
  if (token) {
    jwtCache = { token, expiresAt: jwtExpiry(token) };
    return token;
  }
  return jwtCache.token;
}

// ---------------------------------------------------------------------------
// MovieBox API calls
// ---------------------------------------------------------------------------

async function searchSubjects(keyword, page = 1, subjectType = 0) {
  let token = await ensureJwt();
  for (let attempt = 0; attempt < 2; attempt++) {
    if (!token) return null;
    const res = await searchPageWithToken(token, keyword, page, subjectType);
    if (res === "UNAUTHORIZED") {
      token = await ensureJwt(true);
      continue;
    }
    return res; // { items, hasMore } or null on failure
  }
  return null;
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
  const detail = await fetchDetail(detailPath);
  if (!detail) return [];
  return fetchLinksForDetail(detail, detailPath, season, episode);
}

async function fetchLinksForDetail(detail, detailPath, season = 0, episode = 0) {
  const cacheKey = `${detailPath}|${season}|${episode}`;
  const cached = linksCache.get(cacheKey);
  if (cached && Date.now() - cached.at < LINKS_TTL_MS) return cached.qualities;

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

function titleTokens(title) {
  return normalizeTitle(title).split(" ").filter(Boolean);
}

/** 0..100 title similarity: exact (100) / same token set (92) / token
 *  containment with decent overlap (70..90) / otherwise scaled Jaccard
 *  (below the acceptance threshold). */
function titleMatchScore(wantedTitle, candidateTitle) {
  const a = normalizeTitle(wantedTitle);
  const b = normalizeTitle(candidateTitle);
  if (!a || !b) return 0;
  if (a === b) return 100;
  const ta = new Set(titleTokens(a));
  const tb = new Set(titleTokens(b));
  if (!ta.size || !tb.size) return 0;
  let inter = 0;
  for (const tok of ta) if (tb.has(tok)) inter++;
  const union = ta.size + tb.size - inter;
  const jaccard = inter / union;
  const containment = inter / Math.min(ta.size, tb.size);
  if (ta.size === tb.size && inter === ta.size) return 92;
  if (containment >= 0.8 && jaccard >= 0.5) return Math.round(70 + jaccard * 20);
  return Math.round(jaccard * 40);
}

function yearOk(year, sy) {
  if (!year || !sy) return true;
  return Math.abs(sy - year) <= 1;
}

/** Score one search/SSR subject against the wanted title. Returns a ranked
 *  candidate or null when it fails the type/title/year gates. */
function scoreCandidate(s, title, year, wantTv) {
  const typeOk = wantTv === null ? true : wantTv ? s.subjectType === 2 : s.subjectType === 1;
  if (!typeOk) return null;
  const match = titleMatchScore(title, s.title || "");
  if (match < 70) return null;
  const sy = subjectYear(s);
  // Same-work suffix variants (re-release/dub/CAM): candidate title starts
  // with the full wanted title, e.g. "Avengers Endgame: Encore" for wanted
  // "Avengers Endgame". Year may differ for those; sequel titles (Part Two
  // vs Part Three) never prefix-match.
  const prefixMatch = normalizeTitle(s.title || "").startsWith(normalizeTitle(title) + " ");
  if (!yearOk(year, sy) && !prefixMatch) return null;
  const yearBonus = year && sy ? (sy === year ? 8 : 3) : 0;
  return { detailPath: s.detailPath, title: s.title || "", year: sy, score: match + yearBonus };
}

/**
 * Rank search candidates for a Cinemeta title. Walks several BFF search
 * pages, keeps only type-matching subjects whose title actually matches
 * (score >= 70) and whose year is within +/-1. Returning nothing is
 * better than silently playing the wrong content.
 */
async function rankCandidates(title, year, wantTv, opts = {}) {
  const subjectType = opts.subjectType || 0;
  const maxPages = opts.maxPages || 10;
  const seen = new Set();
  const ranked = [];
  let consecutiveFailures = 0;
  for (let page = 1; page <= maxPages; page++) {
    let res = await searchSubjects(title, page, subjectType);
    if (res === null) {
      // Transient failures (rate limit/timeout) masquerade as empty pages;
      // retry once after a brief pause instead of abandoning the walk.
      await new Promise((r) => setTimeout(r, 400));
      res = await searchSubjects(title, page, subjectType);
    }
    if (res === null) {
      if (++consecutiveFailures >= 2) break;
      continue;
    }
    consecutiveFailures = 0;
    const results = res.items || [];
    for (const s of results) {
      if (!s.detailPath || seen.has(s.detailPath)) continue;
      seen.add(s.detailPath);
      const c = scoreCandidate(s, title, year, wantTv);
      if (c) ranked.push(c);
    }
    if (ranked.some((r) => r.score >= 100)) break;
    if (!results.length && !res.hasMore) break;
  }
  ranked.sort((x, y) => y.score - x.score);
  return ranked.slice(0, 4);
}

/**
 * Resolve a Cinemeta title to a VERIFIED MovieBox subject: the detail
 * endpoint's own title/year/type must match the request, not just the
 * search snippet. Returns { detailPath, detail } or null.
 */
async function verifyCandidates(candidates, title, year, wantTv) {
  for (const c of candidates) {
    const detail = await fetchDetail(c.detailPath);
    if (!detail) continue;
    const subject = detail.subject;
    const typeOk = wantTv === null ? true : wantTv ? subject.subjectType === 2 : subject.subjectType === 1;
    if (!typeOk) continue;
    if (titleMatchScore(title, subject.title || "") < 70) {
      console.log(`[moviebox] reject "${c.detailPath}": detail title "${subject.title}" does not match "${title}"`);
      continue;
    }
    const detailNorm = normalizeTitle(subject.title || "");
    const prefixMatch = detailNorm.startsWith(normalizeTitle(title) + " ");
    if (!yearOk(year, subjectYear(subject)) && !prefixMatch) continue;
    console.log(`[moviebox] resolved "${title}" -> "${subject.title}" (${subjectYear(subject)}) via ${c.detailPath}`);
    return { detailPath: c.detailPath, detail };
  }
  return null;
}

// --- SSR website-search fallback -------------------------------------------
// The BFF search ranking varies per anonymous JWT and sometimes buries
// popular titles beyond page 10. The website's own SSR search result pages
// (same catalog, deterministic) are the fallback.

function resolveNuxtArray(nuxt, obj) {
  if (obj === null || obj === undefined) return null;
  if (typeof obj !== "object") return obj;
  if (Array.isArray(obj)) return obj.map((v) => resolveNuxtArray(nuxt, v));
  const result = {};
  for (const [key, val] of Object.entries(obj)) {
    if (typeof val === "number" && val >= 0 && val < nuxt.length) {
      const resolved = nuxt[val];
      result[key] =
        typeof resolved === "object" && resolved !== null ? resolveNuxtArray(nuxt, resolved) : resolved;
    } else if (typeof val === "object" && val !== null) {
      result[key] = resolveNuxtArray(nuxt, val);
    } else {
      result[key] = val;
    }
  }
  return result;
}

function extractSubjectsFromNuxt(nuxt) {
  const results = [];
  const seen = new Set();
  for (let i = 0; i < nuxt.length; i++) {
    const item = nuxt[i];
    if (typeof item !== "object" || item === null || Array.isArray(item)) continue;
    const hasId = "subjectId" in item || "subjectID" in item || "detailPath" in item;
    if (!hasId || !("title" in item)) continue;
    const resolved = resolveNuxtArray(nuxt, item);
    if (!resolved?.title || !resolved?.detailPath) continue;
    const sid = String(resolved.subjectId || resolved.id || resolved.detailPath);
    if (seen.has(sid)) continue;
    seen.add(sid);
    results.push({
      title: resolved.title,
      detailPath: resolved.detailPath,
      subjectType: resolved.subjectType,
      subjectId: resolved.subjectId,
      releaseDate: resolved.releaseDate || "",
    });
  }
  return results;
}

let ssrAttempts = [];

async function ssrSearchSubjects(keyword) {
  const encoded = encodeURIComponent(keyword);
  const urls = [
    `https://netnaija.film/search-result?keyword=${encoded}`,
    `https://officialmoviebox.com/newWeb/searchResult?keyword=${encoded}`,
    `https://movieboxonline.net/search-result?keyword=${encoded}`,
    `${SITE}/search-result?keyword=${encoded}`,
    `${SITE}/search?keyword=${encoded}`,
  ];
  for (const u of urls) {
    try {
      const r = await fetch(u, {
        headers: { "User-Agent": UA, Accept: "text/html" },
        signal: AbortSignal.timeout(12000),
      });
      if (!r.ok) {
        ssrAttempts.push({ url: u, status: r.status, stage: "http" });
        continue;
      }
      const html = await r.text();
      const m = html.match(/<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)<\/script>/);
      if (!m) {
        ssrAttempts.push({ url: u, status: r.status, stage: "no-nuxt", len: html.length });
        continue;
      }
      const subjects = extractSubjectsFromNuxt(JSON.parse(m[1]));
      ssrAttempts.push({
        url: u,
        status: r.status,
        stage: "ok",
        subjects: subjects.length,
        titles: subjects.slice(0, 6).map((s) => s.title),
      });
      if (subjects.length) return subjects;
    } catch (e) {
      ssrAttempts.push({ url: u, stage: "error", error: String((e && e.message) || e) });
    }
  }
  return [];
}

async function ssrRankCandidates(title, year, wantTv) {
  const variants = [];
  const addVariant = (v) => {
    const s = String(v || "").trim();
    if (s && !variants.includes(s)) variants.push(s);
  };
  addVariant(title);
  addVariant(normalizeTitle(title));
  addVariant(title.split(":").slice(1).join(":").trim());
  const seen = new Set();
  const ranked = [];
  for (const v of variants) {
    const items = await ssrSearchSubjects(v);
    for (const s of items) {
      if (!s.detailPath || seen.has(s.detailPath)) continue;
      seen.add(s.detailPath);
      const c = scoreCandidate(s, title, year, wantTv);
      if (c) ranked.push(c);
    }
    if (ranked.length) break;
  }
  ranked.sort((x, y) => y.score - x.score);
  return ranked.slice(0, 4);
}

/**
 * Resolve a Cinemeta title to a VERIFIED MovieBox subject: the detail
 * endpoint's own title/year/type must match the request, not just the
 * search snippet. BFF search first, SSR website search as fallback.
 * Returns { detailPath, detail } or null.
 */
async function resolveVerifiedSubject(title, year, wantTv) {
  const bffCandidates = await rankCandidates(title, year, wantTv);
  const verified = await verifyCandidates(bffCandidates, title, year, wantTv);
  if (verified) return verified;
  // Type-filtered BFF walk: subjectType=1/2 ranks that media type first and
  // can surface popular titles the unfiltered ranking buries (e.g. a big
  // series drowned by movie noise, or vice versa).
  const typeFilter = wantTv === null ? 0 : wantTv ? 2 : 1;
  let typeCandidates = [];
  if (typeFilter) {
    typeCandidates = await rankCandidates(title, year, wantTv, { subjectType: typeFilter, maxPages: 10 });
    const verifiedType = await verifyCandidates(typeCandidates, title, year, wantTv);
    if (verifiedType) return verifiedType;
  }
  const ssrCandidates = await ssrRankCandidates(title, year, wantTv);
  const verifiedSsr = await verifyCandidates(ssrCandidates, title, year, wantTv);
  if (verifiedSsr) return verifiedSsr;
  const all = [...bffCandidates, ...typeCandidates, ...ssrCandidates];
  if (all.length) {
    console.log(`[moviebox] no verified subject for "${title}" (candidates: ${all.map((c) => c.title).join(", ")})`);
  }
  return null;
}

async function findDetailPathByTitle(title, year, wantTv) {
  const resolved = await resolveVerifiedSubject(title, year, wantTv);
  return resolved?.detailPath || null;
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
    const res = await searchSubjects(search.trim(), page);
    const results = res?.items || [];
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
  let resolvedDetail = null;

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
    const resolved = await resolveVerifiedSubject(title, year, type === "series");
    if (!resolved) return { streams: [] };
    detailPath = resolved.detailPath;
    resolvedDetail = resolved.detail;
  } else {
    return { streams: [] };
  }

  const qualities = resolvedDetail
    ? await fetchLinksForDetail(resolvedDetail, detailPath, season, episode)
    : await fetchLinks(detailPath, season, episode);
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

// STREAM-ONLY addon: no catalog/meta resources, so Nuvio shows no homepage
// rows for this addon. It only answers playback (stream) requests for titles
// opened from other addons/catalogs (IMDb ids via Cinemeta matching).
const manifest = {
  id: "org.nuvio.moviebox",
  version: "1.0.0",
  name: "MovieBox (moviesonline)",
  description:
    "Playback streams only (moviesonline.online / MovieBox backend): direct MP4 up to 1080p for movies & series you open in Nuvio. Provides no homepage/catalog content.",
  resources: ["stream"],
  types: ["movie", "series"],
  idPrefixes: ["tt"],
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

    // Diagnostics: raw search pages + matcher verdict for a title.
    if (path === "/debug") {
      const q = url.searchParams;
      const title = q.get("title") || "Avengers: Infinity War";
      const year = parseInt(q.get("year") || "2018", 10) || null;
      const wantTv = q.get("type") === "series";
      const stype = parseInt(q.get("stype") || "0", 10) || 0;
      const pageCount = Math.min(parseInt(q.get("pages") || "10", 10) || 10, 30);
      const pages = [];
      for (let pg = 1; pg <= pageCount; pg++) {
        const resPage = await searchSubjects(title, pg, stype).catch(() => null);
        const items = resPage?.items || [];
        pages.push(
          items.slice(0, 10).map((s) => ({
            title: s.title,
            year: subjectYear(s),
            subjectType: s.subjectType,
            detailPath: s.detailPath,
            subjectId: s.subjectId,
          }))
        );
      }
      const ranked = await rankCandidates(title, year, wantTv, { subjectType: stype, maxPages: pageCount }).catch(() => []);
      ssrAttempts = [];
      const verified = await resolveVerifiedSubject(title, year, wantTv).catch(() => null);
      return sendJson(res, 200, {
        title,
        year,
        wantTv,
        stype,
        pageCount,
        pages,
        ranked,
        verifiedPath: verified?.detailPath || null,
        verifiedTitle: verified?.detail?.subject?.title || null,
        ssrAttempts,
      });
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
