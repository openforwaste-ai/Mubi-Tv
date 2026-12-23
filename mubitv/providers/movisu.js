// Movisu (movisu.app) — Mubi TV provider #9
//
//_movisu is a TMDB-frontend site: detail pages are
// details.html?movie={tmdbId} and details.html?tv={tmdbId}
// (SSR-verified live 2026-12-21; page title is exactly
// "Watch {TMDB title} ({year}) Online Now | Movisu"). Its watch
// page player is JS-driven and did not expose its backend embed
// to fetching ("Unavailable"/server load failure), so direct
// streams resolve through the proven ID-addressed backends below.
// Playback resolves through public ID-addressed JSON backends:
//   VidBolt  https://vidbolt.xyz/api/resolve?type=movie&id={id}
//             https://vidbolt.xyz/api/resolve?type=tv&id={id}&season={s}&episode={e}
//             (+ &only={server} fallbacks: orion/callisto/vega/quantum/quasar)
//   VidLink  https://enc-dec.app/api/enc-vidlink?text={tmdbId}  -> encoded id
//             https://vidlink.pro/api/b/movie/{encId}?multiLang=1
//             https://vidlink.pro/api/b/tv/{encId}/{s}/{e}?multiLang=1
//             -> {stream:{qualities:{360:{url,...},480:{...},...},captions:[...]}}
// (Resolver patterns mirror existing open-source integrations:
// CrunchyMe's server farm, VidSrcWin's Bolt source, TMDB-Embed-API's
// VidLink provider. All verified against live endpoints 2026-12-21.)
//
// STRICT MATCHING (house rule for all Mubi TV providers):
//  - Content is addressed by TMDB ID directly. NO title search is ever
//    performed, so results can never drift to a different movie/show.
//  - Before any stream is returned, the TMDB ID is verified against
//    the TMDB API (entity exists, media type matches, and for series
//    the exact season/episode exists) using the app's TMDB key.
//  - The Movisu page title is cross-checked against the TMDB title.
//  - If any check fails or cannot be performed, return [] (fail
//    closed). Only the play backends' stream payloads are read —
//    trailers/promos are never touched.

var SITE = 'https://movisu.app';
var VIDBOLT_BASE = 'https://vidbolt.xyz';
var VIDLINK_BASE = 'https://vidlink.pro';
var ENC_BASE = 'https://enc-dec.app';
var UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 ' +
    '(KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36';
var FALLBACK_SERVERS = ['orion', 'callisto', 'vega', 'quantum', 'quasar'];

function normalizeTitle(s) {
    if (!s) return '';
    return String(s)
        .toLowerCase()
        .replace(/&amp;/g, 'and')
        .replace(/[^a-z0-9]+/g, ' ')
        .trim()
        .replace(/\s+/g, ' ');
}

function resolveAgainst(base, raw) {
    var u = String(raw || '').trim();
    if (!u) return '';
    if (/^https?:\/\//i.test(u)) return u;
    if (u.indexOf('//') === 0) return 'https:' + u;
    if (u.charAt(0) === '/') return base + u;
    return base + '/' + u;
}

function qualityFromMaster(master) {
    if (!master || typeof master !== 'string') return '';
    var m = master.match(/RESOLUTION=\d+x(\d+)/) ||
        master.match(/<Representation[^>]*\bheight="(\d+)"/i);
    if (!m) return '';
    var h = parseInt(m[1], 10);
    if (h >= 2000) return '2160p';
    if (h >= 1000) return '1080p';
    if (h >= 700) return '720p';
    if (h >= 450) return '480p';
    return h > 0 ? h + 'p' : '';
}

function qualityLabel(q) {
    var s = String(q || '').trim();
    if (!s) return '';
    if (s.toLowerCase() === '4k') return '4K';
    if (/^\d+$/.test(s)) return s + 'p';
    return s;
}

function formatBytes(n) {
    var b = parseInt(n, 10);
    if (!b || isNaN(b) || b <= 0) return '';
    var gb = b / (1024 * 1024 * 1024);
    if (gb >= 1) return (Math.round(gb * 10) / 10) + ' GB';
    var mb = b / (1024 * 1024);
    return Math.round(mb) + ' MB';
}

function parseVidBolt(json, origin) {
    var out = [];
    if (!json || typeof json !== 'object') return out;
    var stream = json.stream;
    if (!stream || !Array.isArray(stream.sources)) return out;
    for (var i = 0; i < stream.sources.length; i++) {
        var src = stream.sources[i];
        if (!src || typeof src !== 'object') continue;
        var url = resolveAgainst(origin, src.url);
        if (!/^https?:\/\//i.test(url)) continue;
        var master = (typeof src.master === 'string') ? src.master : '';
        var lower = url.toLowerCase();
        var isDash = (src.kind && String(src.kind).toLowerCase() === 'dash') ||
            lower.indexOf('.mpd') !== -1 || master.indexOf('<MPD') !== -1;
        var isHls = (src.kind && String(src.kind).toLowerCase() === 'hls') ||
            lower.indexOf('.m3u8') !== -1 || master.indexOf('#EXTM3U') !== -1;
        if (!isDash && !isHls && !/\.(mp4|mkv|webm)(\?|#|$)/i.test(lower)) continue;

        var quality = (src.quality && String(src.quality).trim()) ||
            qualityFromMaster(master) || '';
        var label = (src.label && String(src.label).trim()) || qualityLabel(quality);
        var lang = (src.language && String(src.language).trim()) || '';
        var name = 'Movisu VidBolt' + (label ? ' ' + label : '') + (lang ? ' ' + lang : '');
        var item = {
            name: name,
            title: name,
            url: url,
            provider: 'Movisu',
            type: isDash ? 'DASH' : (isHls ? 'HLS' : 'MP4'),
            headers: { 'Referer': origin + '/', 'Origin': origin, 'Accept': '*/*' }
        };
        if (quality) item.quality = quality;
        if (lang) item.language = lang;
        out.push(item);
    }
    return out;
}

// VidLink payload: {stream:{qualities:{"360":{url,type,...},...},
// captions:[{url,language,type},...]}}. Qualities are direct files
// (mp4) or HLS/DASH by entry type; captions become subtitles.
function parseVidLink(json) {
    var out = [];
    if (!json || typeof json !== 'object') return out;
    var stream = json.stream;
    if (!stream || !stream.qualities || typeof stream.qualities !== 'object') return out;

    var captions = [];
    if (Array.isArray(stream.captions)) {
        for (var c = 0; c < stream.captions.length; c++) {
            var cap = stream.captions[c];
            if (!cap || !cap.url) continue;
            captions.push({
                url: String(cap.url),
                language: cap.language ? String(cap.language) : 'Unknown',
                type: (cap.type && String(cap.type).toLowerCase() === 'vtt') ? 'vtt' : 'srt'
            });
        }
    }

    var keys = Object.keys(stream.qualities);
    for (var i = 0; i < keys.length; i++) {
        var entry = stream.qualities[keys[i]];
        if (!entry || !entry.url) continue;
        var url = String(entry.url).trim();
        if (!/^https?:\/\//i.test(url)) continue;
        var etype = (entry.type && String(entry.type).toLowerCase()) || '';
        var elower = url.toLowerCase();
        var type = (etype === 'hls' || elower.indexOf('.m3u8') !== -1) ? 'HLS' :
            ((etype === 'dash' || elower.indexOf('.mpd') !== -1) ? 'DASH' : 'MP4');
        var quality = qualityLabel(keys[i]);
        var size = formatBytes(entry.size);
        var name = 'Movisu VidLink' + (quality ? ' ' + quality : (etype ? ' ' + etype.toUpperCase() : ''));
        if (entry.codecName) name += ' ' + String(entry.codecName).toUpperCase();
        var item = {
            name: name,
            title: name,
            url: url,
            provider: 'Movisu',
            type: type,
            headers: { 'Referer': VIDLINK_BASE + '/', 'Origin': VIDLINK_BASE, 'Accept': '*/*' }
        };
        if (quality) item.quality = quality;
        if (size) item.size = size;
        if (captions.length) item.subtitles = captions;
        out.push(item);
    }
    return out;
}

async function fetchJson(url, origin) {
    var res = await fetch(url, {
        headers: {
            'Accept': 'application/json',
            'Referer': origin + '/',
            'Origin': origin,
            'User-Agent': UA
        }
    }).catch(function () { return null; });
    if (!res || !res.ok) return null;
    return await res.json().catch(function () { return null; });
}

async function verifyIdentity(tmdbId, isTv, season, episode) {
    var key = '';
    try {
        if (typeof __get_tmdb_api_key === 'function') key = __get_tmdb_api_key() || '';
    } catch (e) { /* fall through: fail closed below */ }
    if (!key) return null;

    var typePath = isTv ? 'tv' : 'movie';
    var res = await fetch(
        'https://api.themoviedb.org/3/' + typePath + '/' + tmdbId + '?api_key=' + key,
        { headers: { 'Accept': 'application/json' } }
    ).catch(function () { return null; });
    if (!res || !res.ok) return null;
    var j = await res.json().catch(function () { return null; });
    if (!j || !j.id || String(j.id) !== String(tmdbId)) return null;

    var title = isTv ? j.name : j.title;
    if (!title) return null;

    if (isTv) {
        var sres = await fetch(
            'https://api.themoviedb.org/3/tv/' + tmdbId + '/season/' + season +
            '?api_key=' + key,
            { headers: { 'Accept': 'application/json' } }
        ).catch(function () { return null; });
        if (!sres || !sres.ok) return null;
        var sj = await sres.json().catch(function () { return null; });
        var eps = (sj && Array.isArray(sj.episodes)) ? sj.episodes : [];
        var found = false;
        for (var i = 0; i < eps.length; i++) {
            if (eps[i] && eps[i].episode_number === episode) { found = true; break; }
        }
        if (!found) return null;
    }

    return { title: title };
}

async function verifySiteTitle(tmdbId, isTv, tmdbTitle) {
    var pageUrl = SITE + '/details.html?' + (isTv ? 'tv=' : 'movie=') + tmdbId;
    var res = await fetch(pageUrl, {
        headers: { 'Accept': 'text/html', 'Referer': SITE + '/', 'User-Agent': UA }
    }).catch(function () { return null; });
    if (!res || !res.ok) return false;
    var html = await res.text().catch(function () { return ''; });
    if (!html) return false;

    var candidates = [];
    var m = html.match(/<title[^>]*>([^<]*)<\/title>/i);
    if (m) candidates.push(m[1]);
    var og = html.match(/property="og:title"\s+content="([^"]*)"/i) ||
        html.match(/content="([^"]*)"\s+property="og:title"/i);
    if (og) candidates.push(og[1]);

    var want = normalizeTitle(tmdbTitle);
    if (!want) return false;
    for (var i = 0; i < candidates.length; i++) {
        var got = normalizeTitle(candidates[i]);
        if (got && (got.indexOf(want) !== -1 || want.indexOf(got) !== -1)) return true;
    }
    return false;
}

async function resolveVidBolt(id, isTv, s, e) {
    var base = VIDBOLT_BASE + '/api/resolve?type=' + (isTv ? 'tv' : 'movie') + '&id=' + id;
    if (isTv) base += '&season=' + s + '&episode=' + e;
    var json = await fetchJson(base, VIDBOLT_BASE);
    var items = parseVidBolt(json, VIDBOLT_BASE);
    if (items.length) return items;
    for (var i = 0; i < FALLBACK_SERVERS.length; i++) {
        var j2 = await fetchJson(base + '&only=' + FALLBACK_SERVERS[i], VIDBOLT_BASE);
        var items2 = parseVidBolt(j2, VIDBOLT_BASE);
        if (items2.length) return items2;
    }
    return [];
}

async function resolveVidLink(id, isTv, s, e) {
    var encRes = await fetch(
        ENC_BASE + '/api/enc-vidlink?text=' + encodeURIComponent(String(id)),
        { headers: { 'Accept': 'application/json', 'User-Agent': UA } }
    ).catch(function () { return null; });
    if (!encRes || !encRes.ok) return [];
    var encJson = await encRes.json().catch(function () { return null; });
    var encId = encJson && encJson.result ? String(encJson.result) : '';
    if (!encId) return [];

    var url = isTv
        ? VIDLINK_BASE + '/api/b/tv/' + encId + '/' + s + '/' + e + '?multiLang=1'
        : VIDLINK_BASE + '/api/b/movie/' + encId + '?multiLang=1';
    var json = await fetchJson(url, VIDLINK_BASE);
    return parseVidLink(json);
}

async function getStreams(tmdbId, mediaType, season, episode) {
    try {
        var id = parseInt(tmdbId, 10);
        if (!id || isNaN(id)) return [];
        var mt = String(mediaType || '').toLowerCase();
        var isTv = (mt === 'tv' || mt === 'series' || mt === 'show');
        if (!isTv && mt !== 'movie') return [];
        var s = (season === null || season === undefined) ? null : parseInt(season, 10);
        var e = (episode === null || episode === undefined) ? null : parseInt(episode, 10);
        if (isTv && (s === null || e === null || isNaN(s) || isNaN(e) || s < 0 || e < 1)) return [];

        // 1) Verify identity against TMDB (exists, type match, episode exists).
        var identity = await verifyIdentity(id, isTv, s, e);
        if (!identity) return [];

        // 2) Cross-check the Movisu page title for this ID.
        var titleOk = await verifySiteTitle(id, isTv, identity.title);
        if (!titleOk) return [];

        // 3) Resolve streams for this exact TMDB ID from the play
        //    backends (no search involved), in parallel.
        var results = await Promise.all([
            resolveVidBolt(id, isTv, s, e).catch(function () { return []; }),
            resolveVidLink(id, isTv, s, e).catch(function () { return []; })
        ]);
        var merged = [];
        var seen = {};
        for (var r = 0; r < results.length; r++) {
            var list = results[r] || [];
            for (var i = 0; i < list.length; i++) {
                if (seen[list[i].url]) continue;
                seen[list[i].url] = true;
                merged.push(list[i]);
            }
        }
        return merged;
    } catch (err) {
        return [];
    }
}

module.exports = { getStreams: getStreams };
