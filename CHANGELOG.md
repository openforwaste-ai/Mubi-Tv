# Nuvio TV 1.2.0-beta.8

## 16 December 2026

### New
- A title card now plays its trailer inside the card shortly after it opens. Press Up to watch it full screen with controls.

### Improved
- Card open and close rebuilt: smoother growth from the poster, artwork ready sooner, gentler paging between titles.
- Trailer cards have a softer, shaded caption area, and black bars are trimmed from YouTube thumbnails.
- "Choose a Source" page redesigned: add-on tabs with Refresh and All first, Filter at the end, and details for the focused result.
- Title pages show basic info right away when extra metadata is slow to load.

### Fixed
- Source page navigation: Left/Right moves between add-ons, Down returns to the result you left, and holding Up stops at the first result.
- Add-on donation and chat links are listed below real sources.
- The sidebar no longer flashes while a title card is closing.

### Removed
- The add-ons row on Home.

# Nuvio TV 1.2.0-beta.7

## 16 December 2026

- New Live TV tab in the sidebar, showing channels from your TV add-ons.
- Live TV favorites: hold OK on a channel to play, add or remove it, or move it left, right or first. Favorites sync with your profile settings.
- Portrait channel cards take their background color from the channel logo.
- Sidebar icons and labels, and popup menu rows, now grow on focus. Round buttons on the title page and Home banner grow more on focus.

# Nuvio TV 1.2.0-beta.6

## 14 December 2026

- Info, InSight and Continue Watching align with the left edge of the Cinema timeline. InSight uses available cast credits and chapter titles. Scrub previews track the latest seek target and refresh from the video after release on supported streams.
- The interface rechecks the fastest supported rate at the current resolution on foreground return. Playback keeps its own frame-rate matching setting.

- Catalog “See All” from Home, Search and Library now opens the Browse by Genre design with a tinted artwork header, numbered top ten and scrollable poster rows.

- The opening spinner rotates continuously. Release builds skip per-frame diagnostic logging.
- On TVs with a limited memory budget, Home uses a smaller banner, tinted controls and focused shadows. Poster prefetch waits for the active row, and moving across posters no longer triggers metadata work at every stop.

- Cinema playback shows separate played, buffered and remaining segments, a white seek marker and a frame preview on supported videos. The transport includes episode or year, source, HDR and speed when available. Sources and Episodes use rounded panels, high-contrast focus and shared scrolling.

- Search gives recent searches and suggestions room for the full pill and shadow. Vertical navigation uses Home timing in Discover, Library, Calendar, Search and category shelves.
- Cinema Library and Discover filters open from glass pills. A checkmark marks the applied choice independently of the moving focus highlight. Back cancels and returns to the filter.
- Episode descriptions highlight only on text focus, without a second shadow underneath. About, How to Watch and review panels now fade with focus.
- Title transitions fade the shelf independently and reveal nearby titles smoothly. Home reuses the banner drawing during vertical scroll and pauses button blur until scrolling settles.

- Discover reserves space for the sidebar title and filter arrows. Filter dialogs use a solid background when blur is unavailable.
- Cinema sidebar travel takes 180 ms to open and 250 ms to close. Search controls use rounded shadows. Home and detail buttons blur the artwork beneath them on Android 12 and newer.
- Reduced combined artwork, badge and HTTP disk cache limits from 350 to 64 MiB. Release builds can discard unused networking, player UI and effect code.

- Cinema artwork now casts a small resting shadow and a deeper shadow on focus. Numbered posters use a shaded corner, a separate text shadow, and a gradient that lets the poster show through.
- Browse by Collection uses the genre page’s tinted header, numbered first shelf and scrolling poster rows. Collection covers retry alternate posters and backdrops before showing a local collection symbol.
- The eighth Home banner opens movie catalogs with one Browse Movies button. Removed the info button.
- In Cinema, Back from an expanded title or trailer returns to the framed title. Press Back again to close into the original poster. Home keeps the shelf’s horizontal offset.
- Home scrolls between rows with a quick start and gradual slowdown, including when holding Up or Down.
- Discover and Calendar share Library’s margins, background and 150 ms fade. Discover uses the same poster grid and focus animation.
- The sidebar uses the profile photo by default, then the signed-in account photo or the profile initial. Sidebar overrides stay on this device per account and profile. Choosing the default restores the photo.
- Sidebar rows ease into focus. Hero and player controls share symbols and press feedback. Hero dots transition directly from the last title to the first.
- Dialogs and player lists scroll with focus. Long poster menus keep the heading visible and scroll the actions.

## 13 December 2026

- Launch shows one Nuvio wordmark on black. The spinner fades in after 600 ms, and the opening fades out over 240 ms. Removed the old square launch tile and the second profile splash.
- Cinema cards lift on focus and settle more slowly on release. Pressing Select briefly reduces the lift. Shelf scrolling keeps the next card inside the viewing margins.
- Home changes featured artwork every 10 seconds while the banner has focus. Trailer previews wait for a rendered frame before fading the artwork.
- Title pages expand from the selected card. Neighboring titles slide in separately. Back uses a faster spring to return to the card.
- The sidebar and profile panel use spring transitions. The Search keyboard slides with the results. Library tools fade over 150 ms.
- Settings lists slide and fade over 400 ms. The heading fades separately over 250 ms.
- Player controls and player navigation fade over 300 ms. Skip Intro fades over 400 ms.

## 12 December 2026

- First Cinema build: glass surfaces, home hero, rows with moods, genres and library, sidebar, Search, full-page title view, settings shell and player controls.
