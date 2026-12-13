# dynablocks — android client

fast fullscreen client for https://dynablocks.org on the system webview (no geckoview).
kotlin, minSdk 33, targetSdk 35.

## build

    ./gradlew assembleDebug   # -> app/build/outputs/apk/debug/app-debug.apk

## how it works

- `MainActivity.kt` — immersive landscape webview, keep-screen-on, cookies
  persisted (flushed on page finish / pause), `LOAD_DEFAULT` cache mode so
  http caching (etag / cache-control) works exactly like chrome. only
  `dynablocks.org` and its subdomains load in-app, other top-level links go to
  the browser. renderer crashes rebuild the webview instead of killing the app.
- `assets/dbx.js` — injected with `addDocumentStartJavaScript` (runs before any
  page script, only on dynablocks.org origins):
  - fps measured with its own rAF loop, 1s windows
  - webgl canvases get a smaller backing store (`scale` × what the page asked
    for, floor 50%). `canvas.width/height` still return the page's values and
    css size is pinned, so on-screen size and touch math don't change.
    `gl.viewport/scissor` are scaled only while the default framebuffer is
    bound, so render targets stay full size.
  - dynamic mode: drops resolution when fps < ~57 for 2s, raises it by 5%
    after 5s at 59+. if a drop doesn't raise fps (cpu/js bound) it's undone and
    held for 20s, so quality isn't lost for nothing.
- settings (gear top-right, or back on the first page): dynamic resolution,
  manual scale (= ceiling when dynamic is on), fps counter.

## performance apis used (and why only these)

- `appCategory="game"` + game mode config: battery game mode caps scale at 70%.
  system downscaling is off since we scale ourselves.
- `GameManager.setGameState` loading hints during page loads.
- thermal status listener: moderate → max 80%, severe → max 60%.
- `RENDERER_PRIORITY_IMPORTANT` so the renderer isn't killed while visible.

skipped: `PerformanceHintManager` (webview renders in a sandboxed process we
can't add threads from), sustained performance mode (lowers peak clocks, not
supported on most pixels), forcing a hardware layer on the webview (adds a copy).
