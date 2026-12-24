# Tile extension contract

The launcher home screen is a Metro-style tile canvas. Tiles come from three
sources, all rendered through the same pipeline:

1. **Built-in tiles** — defined in `app/src/main/res/xml/builtin_tiles.xml`.
2. **Extension APKs** — separate apps (like Tachiyomi extensions) that declare
   tile providers. Installing one adds its tiles to the launcher with no
   launcher update. See `sampletiles/`, `clocktile/` and `mediatile/` for
   working examples (`clocktile/` shows an activity-less extension that keeps
   its tile live with a self-rescheduling minute alarm and renders a large
   `largeState` value; `mediatile/` renders the current track's album art as
   the tile background via `STATE_ART`, titles the card with the player app
   via `STATE_TITLE`, and keeps showing the last track — tapping it opens
   that player — when nothing is playing. It also provides play/pause and
   next-track control tiles that dispatch to the active session).
3. **Pinned apps** — any launcher app, pinned from the all-apps page
   (swipe up, long-press an app).

## Providing tiles from a separate APK

### 1. Declare a provider receiver in the manifest

```xml
<receiver
    android:name=".MyTileReceiver"
    android:exported="true">
    <intent-filter>
        <action android:name="com.donk.carlauncher.action.TILE_PROVIDER" />
        <action android:name="com.donk.carlauncher.action.REQUEST_TILE_STATE" />
    </intent-filter>
    <meta-data
        android:name="com.donk.carlauncher.tiles"
        android:resource="@xml/tiles" />
</receiver>
```

The launcher discovers providers with `PackageManager.queryBroadcastReceivers`
on the `TILE_PROVIDER` action — that action is never actually broadcast, it is
only a discovery marker. `REQUEST_TILE_STATE` is broadcast (explicitly, per
provider package) whenever the launcher wants fresh state, and reaches the
receiver even when your app process is dead.

### 2. Define tiles in `res/xml/tiles.xml`

```xml
<tiles>
    <tile
        id="counter"
        label="Counter"
        color="#E94560"
        icon="@drawable/ic_counter"
        width="2"
        height="2">
        <intent
            package="com.example.app"
            class="com.example.app.MainActivity" />
    </tile>
</tiles>
```

| Attribute | Required | Meaning |
|-----------|----------|---------|
| `id` | yes | Unique within your package. Combined as `<your.package>/<id>`. |
| `label` | no | Tile text (defaults to `id`). |
| `color` | no | `#RRGGBB` literal or `@color/...` reference in your package. |
| `icon` | no | `@drawable/...` reference in your package; loaded by the launcher. |
| `width` / `height` | no | Default size in grid units, 1–4 (default 1x1). Users can re-size later. |
| `largeState` | no | `true` renders the state text as the tile's content: centered and auto-sized to fill the tile at whatever size and shape it currently has, re-scaling freely when the user resizes it (falls back to the normal look until the first state arrives). Meant for value-first tiles such as a clock. |
| `view` | no | Fully-qualified class name of a content view in your APK (see "Hosted content views" below). When present, your view renders the tile's content instead of the launcher's generic rendering. |
| `<intent>` | no | What happens on tap. `action` alone fires an implicit intent; `package`+`class` fires an explicit component (with `ACTION_MAIN`/`CATEGORY_LAUNCHER` when no action is given). Omit it for a tile that does nothing on tap. |

Users add your tiles from the **Tile gallery** — the first entry on the
all-apps page (swipe up on the home screen). Nothing is added automatically.

**App-associated tiles:** if a tile's `<intent>` names an explicit
`package`+`class` that is an installed app's launcher activity, the tile is
treated as that app's tile: it is hidden from the Tile gallery, and
long-pressing the app on the all-apps page pins this tile (with its size,
color, icon and live state) instead of a generic app tile. Use an action-only
or package-only intent if you want the tile to stay in the gallery.

### Hosted content views (optional)

A tile can own its rendering and animation entirely by naming a content view
class in its XML:

```xml
<tile
    id="media"
    label="Media"
    color="#E64A19"
    width="2"
    height="2"
    view="com.example.mediatile.MediaTileContentView">
    <intent action="com.example.mediatile.action.OPEN" />
</tile>
```

The class must extend `android.view.View` (a `(Context)` constructor) and
implement `com.donk.carlauncher.tileapi.TileContentView` from the shared
`tileapi` library module (`implementation project(":tileapi")`). The launcher
loads the class from your APK with a parent-first class loader — so the
`tileapi` interface is one identical class on both sides — instantiates it
with your package's context, hosts it inside the tile (match-parent), and
calls `onTileState(TileContentState)` on every bind with the latest pushed
state plus the tile's `label` and `color`. See `mediatile/` (album art card
with a slide transition) and `clocktile/` (per-digit roll) for working
examples. Tiles without a `view` attribute keep the launcher's generic
rendering, which also serves as the fallback if the class fails to load.

The launcher keeps the tile chrome: background color, glass/press effects,
edit-mode badge, and click/long-press handling. Your view should not consume
touches.

**Trust model:** a hosted view runs inside the launcher process. A crash in
your view takes the launcher down with it, and any installed app can declare
itself a provider — so only install extensions you trust. Keep `onTileState`
defensive and non-blocking.

### 3. Push dynamic state (optional)

Send an implicit broadcast — the launcher's receiver is context-registered, so
it receives these even in the background:

```kotlin
context.sendBroadcast(
    Intent("com.donk.carlauncher.action.TILE_STATE")
        .putExtra("com.donk.carlauncher.extra.PROVIDER", context.packageName)
        .putExtra("com.donk.carlauncher.extra.TILE_ID", "counter")
        .putExtra("com.donk.carlauncher.extra.STATE_TEXT", "Count: 42")
        .putExtra("com.donk.carlauncher.extra.STATE_TITLE", "My App") // optional
        .putExtra("com.donk.carlauncher.extra.ENABLED", true) // optional, default true
        .putExtra("com.donk.carlauncher.extra.STATE_ART", jpegBytes) // optional
)
```

`STATE_TEXT` shows as a small line above the tile label (`largeState="true"`
tiles show it big instead); `ENABLED=false` dims the tile. `STATE_TITLE`
optionally replaces the XML label as the tile's title, with `STATE_TEXT`
staying the subtitle above it like on every other tile (see `mediatile/`,
which titles the card with the player app's name and subtitles it with
"Artist — Title"). When the launcher broadcasts
`com.donk.carlauncher.action.REQUEST_TILE_STATE` (explicit, `setPackage` to
your package), respond with the current state the same way.

`STATE_ART` is an optional compressed image (JPEG/PNG byte array) drawn as the
tile's background, center-cropped — meant for artwork such as album art (see
`mediatile/` for a working example). Scale it to at most 512px per side before
sending to stay well under the broadcast size limit. While art is present the
tile drops its icon and draws the text over a bottom scrim: with `STATE_TITLE`
the `STATE_TEXT` subtitle sits above the title, without one the tile falls
back to the legacy look (`STATE_TEXT` as the label, XML label when empty);
without art the tile looks exactly as before.

## Notes and limits

- No launcher activity is needed: extensions declare only the provider
  receiver. The launcher's state requests carry
  `FLAG_INCLUDE_STOPPED_PACKAGES`, so a freshly installed extension that was
  never started still answers. The launcher also refreshes on any package
  change broadcast.
- Any app can send `TILE_STATE` broadcasts for any tile. On a headunit where
  the user controls what is installed this is acceptable; signature
  verification can be added later if needed.
- Tile icons and colors are loaded from the provider package at discovery
  time; a broken provider is skipped without affecting other tiles.
- The layout (which tiles are placed, their sizes and grid positions) is stored
  by the launcher as JSON in shared preferences; uninstalling a provider simply
  removes its tiles from the canvas.
