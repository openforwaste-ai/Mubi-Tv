#!/usr/bin/env bash
# Builds every Mubi TV DEX provider (.cs3) from mubidex/src/*.kt and
# (re)generates the external-repo manifest files in mubidex/dist/.
#
# Requires: kotlinc on PATH (or $KOTLIN_HOME), a JDK (17+), Android SDK
# (platforms + build-tools containing d8) via $ANDROID_HOME, plus
# curl, python3 and unzip. Dependency jars are downloaded from
# jitpack.io / repo1.maven.org into mubidex/.build/deps (cached).
#
# The Plugin base class is recompiled read-only from the app's own
# shim source (app/src/full/.../plugins/Plugin.kt) so extension
# signatures always match the runtime exactly; the shim classes are
# kept OUT of the produced .dex files (they are provided by the app
# at runtime via the parent classloader).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC_DIR="$ROOT/mubidex/src"
WORK="$ROOT/mubidex/.build"
DIST="$ROOT/mubidex/dist"
DEPS="$WORK/deps"
SHIM_SRC="$ROOT/app/src/full/java/com/lagradost/cloudstream3/plugins/Plugin.kt"
REPO_SLUG="${GITHUB_REPOSITORY:-openforwaste-ai/Nuvio}"
BRANCH="${MUBIDEX_BRANCH:-arena/e7af0ab3-nuvio}"
RAW_BASE="https://raw.githubusercontent.com/$REPO_SLUG/$BRANCH/mubidex/dist"
CS_VERSION="v4.8.0"
NICEHTTP_VERSION="0.4.18"

mkdir -p "$WORK" "$DIST" "$DEPS"
rm -f "$DIST"/*.cs3

log() { echo "[mubidex] $*"; }
die() { echo "[mubidex] ERROR: $*" >&2; exit 1; }

# ---------------- toolchain ----------------
KOTLINC="$(command -v kotlinc || true)"
if [ -z "$KOTLINC" ] && [ -n "${KOTLIN_HOME:-}" ] && [ -x "${KOTLIN_HOME}/bin/kotlinc" ]; then
  KOTLINC="$KOTLIN_HOME/bin/kotlinc"
fi
[ -n "$KOTLINC" ] && [ -x "$KOTLINC" ] || die "kotlinc not found (install Kotlin compiler or set KOTLIN_HOME)"
KOTLIN_HOME_RESOLVED="$(cd "$(dirname "$KOTLINC")/.." && pwd)"
STDLIB_JAR="$KOTLIN_HOME_RESOLVED/lib/kotlin-stdlib.jar"
[ -f "$STDLIB_JAR" ] || die "kotlin-stdlib.jar not found next to kotlinc ($STDLIB_JAR)"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
find_android_jar() { ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -n 1; }
find_d8() { ls "$SDK"/build-tools/*/d8 2>/dev/null | sort -V | tail -n 1; }
ANDROID_JAR="$(find_android_jar || true)"
D8="$(find_d8 || true)"
if [ -z "$ANDROID_JAR" ] || [ -z "$D8" ]; then
  SDKMANAGER="$(ls "$SDK"/cmdline-tools/*/bin/sdkmanager 2>/dev/null | head -n 1 || true)"
  if [ -n "$SDKMANAGER" ]; then
    log "Installing Android platform/build-tools via sdkmanager..."
    yes | "$SDKMANAGER" --licenses >/dev/null 2>&1 || true
    "$SDKMANAGER" "platforms;android-34" "build-tools;34.0.0" >/dev/null
    ANDROID_JAR="$(find_android_jar || true)"
    D8="$(find_d8 || true)"
  fi
fi
[ -n "$ANDROID_JAR" ] || die "android.jar not found under $SDK/platforms"
[ -n "$D8" ] || die "d8 not found under $SDK/build-tools"
log "kotlinc:    $KOTLINC"
log "android.jar: $ANDROID_JAR"
log "d8:          $D8"
log "SDK=$SDK platforms=[$(ls "$SDK/platforms" 2>/dev/null | tr '\n' ' ')] build-tools=[$(ls "$SDK/build-tools" 2>/dev/null | tr '\n' ' ')]"

# ---------------- dependency downloads ----------------
fetch() { curl -fsSL --retry 3 --max-time 180 -o "$2" "$1"; }
is_zip() { [ -f "$1" ] && [ "$(head -c 2 "$1" | od -An -tx1 | tr -d ' \n')" = "504b" ]; }

# Print candidate artifact filenames for a jitpack coordinateURL base
# ($1 = base url with trailing /, $2 = artifactId, $3 = version):
#  1) from Gradle module metadata (.module JSON), jvm variants first
#  2) from the jitpack directory listing HTML
jitpack_candidates() {
  local base="$1" art="$2" ver="$3"
  local mm="$DEPS/.gmm-$art-$ver.json"
  if curl -fsSL --max-time 60 -o "$mm" "${base}${art}-${ver}.module" 2>/dev/null; then
    log "jitpack: GMM found for $art-$ver at $base"
    python3 - "$mm" <<'PYEOF'
import json, sys
try:
    d = json.load(open(sys.argv[1], encoding="utf-8"))
except Exception:
    sys.exit(0)
out = []
for v in d.get("variants", []):
    attrs = v.get("attributes", {}) or {}
    plat = attrs.get("org.jetbrains.kotlin.platform.type", "")
    for f in v.get("files", []):
        fn = f.get("name", "")
        if fn.endswith("-sources.jar") or fn.endswith("-javadoc.jar"):
            continue
        if fn.endswith(".jar"):
            score = 0 if plat == "jvm" else (1 if "jvm" in fn else 2)
            out.append((score, fn))
        elif fn.endswith(".aar"):
            out.append((3, fn))
for _, fn in sorted(out):
    print(fn)
PYEOF
  fi
  local listing="$DEPS/.listing-$art-$ver.html"
  if curl -fsSL --max-time 60 -o "$listing" "$base" 2>/dev/null; then
    local nlinks
    nlinks="$(grep -c 'href=' "$listing" || true)"
    log "jitpack: listing fetched for $base ($nlinks links)"
    grep -oE 'href="[^"]+"' "$listing" | sed 's/^href="//; s/"$//' | grep -E '\.(jar|aar)$' | grep -vE 'sources|javadoc' || true
  else
    log "jitpack: listing fetch FAILED for $base"
  fi
}

# Try downloading each candidate filename from $1 (base url) into $2 (out jar).
# $3 is an anchor class path (e.g. com/foo/Bar.class) that the jar must
# contain to be accepted (guards against metadata-only stub jars).
try_candidates() {
  local base="$1" out="$2" anchor="$3"; shift 3
  local f tmp code size jarfile
  for f in "$@"; do
    [ -z "$f" ] && continue
    tmp="$DEPS/.dl-$RANDOM"
    code="$(curl -sSL --max-time 180 -o "$tmp" -w '%{http_code}' "${base}${f}" 2>/dev/null || echo ERR)"
    size="$(stat -c%s "$tmp" 2>/dev/null || echo 0)"
    log "jitpack: ${base}${f} -> HTTP $code (${size}B)"
    if [ "$code" = "200" ] && is_zip "$tmp"; then
      jarfile="$tmp"
      if [[ "$f" == *.aar ]]; then
        rm -rf "$DEPS/.aarx"; mkdir -p "$DEPS/.aarx"
        if (cd "$DEPS/.aarx" && unzip -oq "$tmp" classes.jar); then
          jarfile="$DEPS/.aarx/classes.jar"
        else
          rm -f "$tmp"; continue
        fi
      fi
      if [ -n "$anchor" ] && ! unzip -l "$jarfile" 2>/dev/null | grep -q " $anchor\$"; then
        log "jitpack: $f lacks anchor $anchor - skipping"
        rm -f "$tmp"; continue
      fi
      if ! mv "$jarfile" "$out" 2>/dev/null; then cp "$jarfile" "$out"; fi
      rm -f "$tmp"
      return 0
    fi
    rm -f "$tmp"
  done
  return 1
}

# $1 out jar, $2 artifactId, $3 version, $4 primary base url,
# $5 alternate base url (may be ""), $6 alternate artifactId (may be ""),
# $7 anchor class path, rest: fallback filenames relative to primary base.
fetch_jitpack() {
  local out="$1" art="$2" ver="$3" base1="$4" base2="$5" alt_art="$6" anchor="$7"; shift 7
  local -a cands=()
  local line
  while IFS= read -r line; do [ -n "$line" ] && cands+=("$line"); done < <(jitpack_candidates "$base1" "$art" "$ver")
  local f
  for f in "$@"; do cands+=("$f"); done
  if try_candidates "$base1" "$out" "$anchor" "${cands[@]}"; then return 0; fi
  if [ -n "$base2" ]; then
    local -a cands2=()
    while IFS= read -r line; do [ -n "$line" ] && cands2+=("$line"); done < <(jitpack_candidates "$base2" "$alt_art" "$ver")
    cands2+=("$alt_art-$ver-jvm.jar" "$alt_art-$ver.jar" "$alt_art-$ver.aar")
    if try_candidates "$base2" "$out" "$anchor" "${cands2[@]}"; then return 0; fi
  fi
  return 1
}

fetch_maven() { # $1 url $2 out
  fetch "$1" "$2" || die "download failed: $1"
}

CS_JAR="$DEPS/cloudstream.jar"
if [ ! -f "$CS_JAR" ]; then
  fetch_jitpack "$CS_JAR" "library" "$CS_VERSION" \
    "https://jitpack.io/com/github/recloudstream/cloudstream/library/$CS_VERSION/" \
    "https://jitpack.io/com/github/recloudstream/cloudstream/library-jvm/$CS_VERSION/" \
    "library-jvm" "com/lagradost/cloudstream3/metaproviders/TmdbProvider.class" \
    "library-$CS_VERSION-jvm.jar" "library-jvm-$CS_VERSION.jar" "library-$CS_VERSION.jar" \
    "library-$CS_VERSION.aar" "library-android-$CS_VERSION.aar" \
    || die "could not download cloudstream library $CS_VERSION from jitpack"
fi
NICE_JAR="$DEPS/nicehttp.jar"
if [ ! -f "$NICE_JAR" ]; then
  fetch_jitpack "$NICE_JAR" "NiceHttp" "$NICEHTTP_VERSION" \
    "https://jitpack.io/com/github/Blatzar/NiceHttp/$NICEHTTP_VERSION/" \
    "" "" "com/lagradost/nicehttp/Requests.class" \
    "NiceHttp-$NICEHTTP_VERSION-jvm.jar" "NiceHttp-$NICEHTTP_VERSION.jar" "NiceHttp-$NICEHTTP_VERSION.aar" \
    || die "could not download NiceHttp $NICEHTTP_VERSION from jitpack"
fi
JSOUP_JAR="$DEPS/jsoup.jar"
[ -f "$JSOUP_JAR" ] || fetch_maven "https://repo1.maven.org/maven2/org/jsoup/jsoup/1.15.3/jsoup-1.15.3.jar" "$JSOUP_JAR"
OKHTTP_JAR="$DEPS/okhttp.jar"
[ -f "$OKHTTP_JAR" ] || fetch_maven "https://repo1.maven.org/maven2/com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar" "$OKHTTP_JAR"
OKIO_JAR="$DEPS/okio.jar"
[ -f "$OKIO_JAR" ] || fetch_maven "https://repo1.maven.org/maven2/com/squareup/okio/okio-jvm/3.6.0/okio-jvm-3.6.0.jar" "$OKIO_JAR"
COROUTINES_JAR="$DEPS/coroutines.jar"
[ -f "$COROUTINES_JAR" ] || fetch_maven "https://repo1.maven.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.8.1/kotlinx-coroutines-core-jvm-1.8.1.jar" "$COROUTINES_JAR"

ANN_JAR="$(ls "$KOTLIN_HOME_RESOLVED"/lib/annotations-*.jar 2>/dev/null | head -n 1 || true)"
log "deps: cloudstream=$(stat -c%s "$CS_JAR")B nicehttp=$(stat -c%s "$NICE_JAR")B jsoup=$(stat -c%s "$JSOUP_JAR")B okhttp=$(stat -c%s "$OKHTTP_JAR")B okio=$(stat -c%s "$OKIO_JAR")B coroutines=$(stat -c%s "$COROUTINES_JAR")B"

CP="$CS_JAR:$NICE_JAR:$JSOUP_JAR:$OKHTTP_JAR:$OKIO_JAR:$COROUTINES_JAR:$STDLIB_JAR:$ANDROID_JAR"
[ -n "$ANN_JAR" ] && CP="$CP:$ANN_JAR"

# ---------------- compile shim ----------------
SHIM_CLASSES="$WORK/shim-classes"
rm -rf "$SHIM_CLASSES"; mkdir -p "$SHIM_CLASSES"
log "Compiling Plugin shim from app sources (read-only)..."
"$KOTLINC" -cp "$CP" -d "$SHIM_CLASSES" "$SHIM_SRC"

D8_CP_ARGS=()
for j in "$CS_JAR" "$NICE_JAR" "$JSOUP_JAR" "$OKHTTP_JAR" "$OKIO_JAR" "$COROUTINES_JAR" "$STDLIB_JAR" "$SHIM_CLASSES" "$ANN_JAR"; do
  [ -n "$j" ] && D8_CP_ARGS+=(--classpath "$j")
done

# ---------------- build providers ----------------
META="$WORK/meta.tsv"; : > "$META"
shopt -s nullglob
SRCS=("$SRC_DIR"/*.kt)
[ ${#SRCS[@]} -gt 0 ] || die "no provider sources in $SRC_DIR"
for src in "${SRCS[@]}"; do
  slug="$(basename "$src" .kt)"
  plugin_class="$(grep -oE 'class [A-Za-z0-9_]+Plugin' "$src" | head -n 1 | awk '{print $2}')"
  display="$(grep -oE 'override var name = "[^"]+"' "$src" | head -n 1 | sed 's/.*"\(.*\)"/\1/')"
  [ -n "$plugin_class" ] || die "no Plugin class found in $src"
  [ -n "$display" ] || die "no provider display name in $src"

  cls="$WORK/classes-$slug"; rm -rf "$cls"; mkdir -p "$cls"
  log "[$slug] compiling..."
  "$KOTLINC" -cp "$SHIM_CLASSES:$CP" -d "$cls" "$src"

  dexdir="$WORK/dex-$slug"; rm -rf "$dexdir"; mkdir -p "$dexdir"
  mapfile -t class_files < <(find "$cls" -name '*.class' | sort)
  [ ${#class_files[@]} -gt 0 ] || die "no classes produced for $slug"
  log "[$slug] dexing..."
  "$D8" --min-api 21 --lib "$ANDROID_JAR" "${D8_CP_ARGS[@]}" --output "$dexdir" "${class_files[@]}"
  [ -f "$dexdir/classes.dex" ] || die "d8 produced no classes.dex for $slug"

  log "[$slug] packaging $slug.cs3..."
  python3 - "$DIST/$slug.cs3" "$dexdir/classes.dex" "com.nuvio.mubi.$plugin_class" "$display" <<'PY'
import json, sys, zipfile
out, dex, plugin_class, name = sys.argv[1:5]
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
    z.writestr("manifest.json", json.dumps({"name": name, "pluginClassName": plugin_class, "version": 10}))
PY
  printf '%s\t%s\n' "$slug" "$display" >> "$META"
done

# ---------------- repo manifests ----------------
log "Generating repo manifests..."
python3 - "$DIST" "$META" "$RAW_BASE" <<'PY'
import json, os, sys
dist, meta_path, raw_base = sys.argv[1], sys.argv[2], sys.argv[3]
plugins = []
with open(meta_path, encoding="utf-8") as fh:
    for line in fh:
        line = line.rstrip("\n")
        if not line:
            continue
        slug, display = line.split("\t", 1)
        cs3 = os.path.join(dist, slug + ".cs3")
        plugins.append({
            "name": display,
            "internalName": slug,
            "description": f"Mubi TV DEX provider for {display}",
            "version": 10,
            "apiVersion": 1,
            "status": 1,
            "authors": ["Mubi TV"],
            "tvTypes": ["Movie", "TvSeries"],
            "url": f"{raw_base}/{slug}.cs3",
            "fileSize": os.path.getsize(cs3),
        })
with open(os.path.join(dist, "plugins.json"), "w", encoding="utf-8") as fh:
    json.dump(plugins, fh, indent=2)
    fh.write("\n")
manifest = {
    "name": "Mubi TV DEX",
    "description": "Mubi TV site providers as DEX (.cs3) CloudStream extensions (VidBolt + VidLink).",
    "manifestVersion": 1,
    "pluginLists": ["plugins.json"],
}
with open(os.path.join(dist, "manifest.json"), "w", encoding="utf-8") as fh:
    json.dump(manifest, fh, indent=2)
    fh.write("\n")
print(f"[mubidex] {len(plugins)} providers written")
PY

log "Done. External repo manifest: $RAW_BASE/manifest.json"
