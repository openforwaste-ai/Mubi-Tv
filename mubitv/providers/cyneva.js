// Cyneva (cyneva.space) — Mubi TV provider #2
//
// Cyneva is a TMDB-frontend site: title pages are addressed by TMDB ID
// (/movie/{tmdbId}, /tv/{tmdbId}) and watch pages by TMDB ID +
// season/episode (/watch/tv/{tmdbId}/{season}/{episode}). Playback is
// served by the standard public embed backends behind this family of
// sites, all addressed by TMDB ID with no key required:
//   VidBolt  JSON  https://vidbolt.xyz/api/resolve?type=movie&id={id}
//                   https://vidbolt.xyz/api/resolve?type=tv&id={id}&season={s}&episode={e}
//                   (+ &only={server} fallbacks: orion/callisto/vega/quantum/quasar)
//   Vidy     JSON  https://www.vidy.st/movie/{id}?color=DC2626
//                   https://www.vidy.st/tv/{id}/{season}/{episode}?color=DC2626
//   VidLink  JSON  https://vidlink.pro/api/b/movie/{id}?multiLang=1
//                   https://vidlink.pro/api/b/tv/{id}/{season}/{episode}?multiLang=1
// (Resolver patterns mirror existing open-source integrations:
// CrunchyMe's server farm and VidSrcWin's Bolt source.)
//
// STRICT MATCHING (house rule for all Mubi TV providers):
//  - Content is addressed by TMDB ID directly. NO title search is ever
//    performed, so results can never drift to a different movie/show.
//  - Before any stream is returned, the TMDB ID is verified against
//    the TMDB API (entity exists, media type matches, and for series
//    the exact season/episode exists) using the app's TMDB key.
//  - The Cyneva page title is cross-checked against the TMDB title.
//  - If any check fails or cannot be performed, return [] (fail
//    closed). Only the play backends' stream payloads are read —
//    trailers/promos are never touched.

var SITE = 'https://cyneva.space';
var VIDBOLT_BASE = 'https://vidbolt.xyz';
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

function isMediaUrl(u) {
    return /^https?:\/\/[^ \t\n"']+\.(m3u8|mpd|mp4|mkv|webm)([?#]|$)/i.test(u);
}

// VidBolt's documented payload: {stream:{server, sources:[{url,kind,
// quality,language,label,master}]}}. Only direct media URLs are kept.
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
        var label = (src.label && String(src.label).trim()) || quality;
        var lang = (src.language && String(src.language).trim()) || '';
        var name = 'Cyneva VidBolt' + (label ? ' ' + label : '') + (lang ? ' ' + lang : '');
        var item = {
            name: name,
            title: name,
            url: url,
            provider: 'Cyneva',
            type: isDash ? 'DASH' : (isHls ? 'HLS' : 'MP4'),
            headers: { 'Referer': origin + '/', 'Origin': origin, 'Accept': '*/*' }
        };
        if (quality) item.quality = quality;
        if (lang) item.language = lang;
        out.push(item);
    }
    return out;
}

// Generic harvest for JSON-mode backends whose payload shape is a
// nested blob of stream entries: walk the JSON, and for every object
// that carries a direct-media URL string, label it from any nearby
// quality/language/label fields. Subtitle-only entries are skipped.
function harvestJson(node, origin, serverName, out, depth) {
    if (depth > 8 || node === null || node === undefined) return;
    if (typeof node === 'string') return;
    if (Array.isArray(node)) {
        for (var i = 0; i < node.length; i++) harvestJson(node[i], origin, serverName, out, depth + 1);
        return;
    }
    if (typeof node === 'object') {
        var urlVal = '';
        var keys = Object.keys(node);
        for (var k = 0; k < keys.length; k++) {
            var v = node[keys[k]];
            if (typeof v === 'string' && isMediaUrl(v)) { urlVal = v; break; }
        }
        if (urlVal) {
            var url = resolveAgainst(origin, urlVal);
            var lower = url.toLowerCase();
            var quality = '';
            var lang = '';
            var label = '';
            for (var k2 = 0; k2 < keys.length; k2++) {
                var v2 = node[keys[k2]];
                if (typeof v2 !== 'string') continue;
                var lk = keys[k2].toLowerCase();
                if (lk === 'quality' && !quality) quality = v2.trim();
                else if ((lk === 'language' || lk === 'lang' || lk === 'audio') && !lang) lang = v2.trim();
                else if ((lk === 'label' || lk === 'name') && !label) label = v2.trim();
            }
            if (!quality && typeof node.master === 'string') quality = qualityFromMaster(node.master);
            var name = 'Cyneva ' + serverName +
                (label ? ' ' + label : (quality ? ' ' + quality : '')) +
                (lang ? ' ' + lang : '');
            var item = {
                name: name,
                title: name,
                url: url,
                provider: 'Cyneva',
                type: lower.indexOf('.mpd') !== -1 ? 'DASH' :
                    (lower.indexOf('.m3u8') !== -1 ? 'HLS' : 'MP4'),
                headers: { 'Referer': origin + '/', 'Origin': origin, 'Accept': '*/*' }
            };
            if (quality) item.quality = quality;
            if (lang) item.language = lang;
            out.push(item);
            return; // do not descend into an entry we already harvested
        }
        for (var k3 = 0; k3 < keys.length; k3++) {
            harvestJson(node[keys[k3]], origin, serverName, out, depth + 1);
        }
    }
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
    var pageUrl = SITE + '/' + (isTv ? 'tv/' : 'movie/') + tmdbId;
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

async function resolveHarvest(url, origin, serverName) {
    var json = await fetchJson(url, origin);
    if (json === null || json === undefined) return [];
    var out = [];
    harvestJson(json, origin, serverName, out, 0);
    return out;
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

        // 2) Cross-check the Cyneva page title for this ID.
        var titleOk = await verifySiteTitle(id, isTv, identity.title);
        if (!titleOk) return [];

        // 3) Resolve streams for this exact TMDB ID from the play
        //    backends (no search involved), in parallel.
        var vidyUrl = isTv
            ? 'https://www.vidy.st/tv/' + id + '/' + s + '/' + e + '?color=DC2626'
            : 'https://www.vidy.st/movie/' + id + '?color=DC2626';
        var vidlinkUrl = isTv
            ? 'https://vidlink.pro/api/b/tv/' + id + '/' + s + '/' + e + '?multiLang=1'
            : 'https://vidlink.pro/api/b/movie/' + id + '?multiLang=1';

        var results = await Promise.all([
            resolveVidBolt(id, isTv, s, e).catch(function () { return []; }),
            resolveHarvest(vidyUrl, 'https://www.vidy.st', 'Vidy').catch(function () { return []; }),
            resolveHarvest(vidlinkUrl, 'https://vidlink.pro', 'VidLink').catch(function () { return []; })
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
