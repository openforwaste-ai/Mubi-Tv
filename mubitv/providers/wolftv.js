// WolfTV (wolftv.st) — Mubi TV provider #1
//
// WolfTV is a TMDB-frontend site: every title page is addressed by its
// TMDB ID (/movie/{tmdbId}, /tv/{tmdbId}) and playback goes through the
// VidBolt embed's JSON resolve API:
//   https://vidbolt.xyz/api/resolve?type=movie&id={tmdbId}
//   https://vidbolt.xyz/api/resolve?type=tv&id={tmdbId}&season={s}&episode={e}
// whose response carries stream.sources[] ({url, kind, quality,
// language, label, master}). This mirrors the resolver used by existing
// open-source VidBolt integrations (CrunchyMe, VidSrcWin "Bolt").
//
// STRICT MATCHING (house rule for all Mubi TV providers):
//  - Content is addressed by TMDB ID directly. NO title search is ever
//    performed, so results can never drift to a different movie/show.
//  - Before any stream is returned, the TMDB ID is verified against
//    the TMDB API (entity exists, media type matches, and for series
//    the exact season/episode exists) using the app's TMDB key.
//  - The WolfTV page title is cross-checked against the TMDB title.
//  - If any check fails or cannot be performed, return [] (fail
//    closed). Trailers/promos are never touched: only the play
//    endpoint's stream sources are read.

var VIDBOLT_BASE = 'https://vidbolt.xyz';
var REFERER = VIDBOLT_BASE + '/';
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

function resolveUrl(raw) {
    var u = String(raw || '').trim();
    if (!u) return '';
    if (/^https?:\/\//i.test(u)) return u;
    if (u.indexOf('//') === 0) return 'https:' + u;
    if (u.charAt(0) === '/') return VIDBOLT_BASE + u;
    return VIDBOLT_BASE + '/' + u;
}

function qualityFromMaster(master) {
    // Lightweight extraction from an inline HLS/DASH master when the
    // source carries no explicit quality label.
    if (!master || typeof master !== 'string') return '';
    var m = master.match(/RESOLUTION=\d+x(\d+)/);
    if (m) {
        var h = parseInt(m[1], 10);
        if (h >= 2000) return '2160p';
        if (h >= 1000) return '1080p';
        if (h >= 700) return '720p';
        if (h >= 450) return '480p';
        if (h > 0) return h + 'p';
    }
    var m2 = master.match(/<Representation[^>]*\bheight="(\d+)"/i);
    if (m2) {
        var h2 = parseInt(m2[1], 10);
        if (h2 >= 2000) return '2160p';
        if (h2 >= 1000) return '1080p';
        if (h2 >= 700) return '720p';
        if (h2 >= 450) return '480p';
        if (h2 > 0) return h2 + 'p';
    }
    return '';
}

function parseSources(json) {
    var out = [];
    if (!json || typeof json !== 'object') return out;
    var stream = json.stream;
    if (!stream || !Array.isArray(stream.sources)) return out;
    var seen = {};
    for (var i = 0; i < stream.sources.length; i++) {
        var src = stream.sources[i];
        if (!src || typeof src !== 'object') continue;
        var url = resolveUrl(src.url);
        if (!/^https?:\/\//i.test(url)) continue;
        var master = (typeof src.master === 'string') ? src.master : '';
        var lower = url.toLowerCase();
        var isDash = (src.kind && String(src.kind).toLowerCase() === 'dash') ||
            lower.indexOf('.mpd') !== -1 || master.indexOf('<MPD') !== -1;
        var isHls = (src.kind && String(src.kind).toLowerCase() === 'hls') ||
            lower.indexOf('.m3u8') !== -1 || master.indexOf('#EXTM3U') !== -1;
        // Only accept direct media playlist/file URLs. Subtitle-only or
        // page-like entries are skipped; nothing trailer-shaped exists
        // on this endpoint by construction.
        if (!isDash && !isHls && !/\.(mp4|mkv|webm)(\?|#|$)/i.test(lower)) continue;
        if (seen[url]) continue;
        seen[url] = true;

        var quality = (src.quality && String(src.quality).trim()) ||
            qualityFromMaster(master) || '';
        var label = (src.label && String(src.label).trim()) || quality;
        var name = 'WolfTV' + (label ? ' ' + label : '');
        if (src.language && String(src.language).trim()) {
            name += ' ' + String(src.language).trim();
        }

        var item = {
            name: name,
            title: name,
            url: url,
            provider: 'WolfTV',
            type: isDash ? 'DASH' : (isHls ? 'HLS' : 'MP4'),
            headers: {
                'Referer': REFERER,
                'Origin': VIDBOLT_BASE,
                'Accept': '*/*'
            }
        };
        if (quality) item.quality = quality;
        if (src.language && String(src.language).trim()) {
            item.language = String(src.language).trim();
        }
        out.push(item);
    }
    return out;
}

async function fetchJson(url) {
    var res = await fetch(url, {
        headers: {
            'Accept': 'application/json',
            'Referer': REFERER,
            'Origin': VIDBOLT_BASE
        }
    });
    if (!res || !res.ok) return null;
    return await res.json();
}

async function verifyIdentity(tmdbId, isTv, season, episode) {
    // Returns {title, year} from TMDB when the ID verifies, else null.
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
    var dateStr = isTv ? j.first_air_date : j.release_date;
    var year = '';
    if (typeof dateStr === 'string' && dateStr.length >= 4) year = dateStr.slice(0, 4);
    if (!title) return null;

    if (isTv) {
        // The exact episode must exist in TMDB's season listing.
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

    return { title: title, year: year };
}

async function verifySiteTitle(tmdbId, isTv, tmdbTitle) {
    // Cross-check: the WolfTV page for this TMDB ID must carry the same
    // title in its <title>/og:title. Soft on year (site <title> formats
    // vary) but hard on title containment. Any fetch failure fails closed.
    var pageUrl = 'https://wolftv.st/' + (isTv ? 'tv/' : 'movie/') + tmdbId;
    var res = await fetch(pageUrl, {
        headers: { 'Accept': 'text/html', 'Referer': 'https://wolftv.st/' }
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

        // 2) Cross-check the WolfTV page title for this ID.
        var titleOk = await verifySiteTitle(id, isTv, identity.title);
        if (!titleOk) return [];

        // 3) Resolve streams for this exact TMDB ID (no search involved).
        var base = VIDBOLT_BASE + '/api/resolve?type=' + (isTv ? 'tv' : 'movie') +
            '&id=' + id;
        if (isTv) base += '&season=' + s + '&episode=' + e;

        var json = await fetchJson(base).catch(function () { return null; });
        var items = parseSources(json);
        if (items.length) return items;

        // 4) Fall back through VidBolt's named servers.
        for (var i = 0; i < FALLBACK_SERVERS.length; i++) {
            var j2 = await fetchJson(base + '&only=' + FALLBACK_SERVERS[i])
                .catch(function () { return null; });
            var items2 = parseSources(j2);
            if (items2.length) return items2;
        }
        return [];
    } catch (err) {
        return [];
    }
}

module.exports = { getStreams: getStreams };
