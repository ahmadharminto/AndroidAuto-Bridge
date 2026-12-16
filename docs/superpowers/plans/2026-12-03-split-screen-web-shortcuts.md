# Split Screen with Web Shortcuts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Show Android Auto and a web-shortcut panel side by side on the car screen, with a draggable divider that re-fits Android Auto after each resize.

**Architecture:** A new `CarDisplay` mode `SPLIT` shows one `CarSplitPresentation` holding an extracted `AaVideoView` (today's `AaCarPresentation` logic), a divider and a `WebPanelView` (tiles → `WebView` + custom car keyboard). The Android Auto side's size is persisted in `AppSettings`; `AaServiceDiscovery.configFromSettings` derives the margins from it, and a re-fit reuses the existing stop-and-reopen path. Shortcuts are a JSON file plus PNG icons in app-private storage, managed from new Compose screens.

**Tech Stack:** Kotlin 1.9.24, Android SDK 34 (minSdk 29), Android Views for car-side UI (as existing presentations), Jetpack Compose for phone UI, `android.webkit.WebView`, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-03-split-screen-web-shortcuts-design.md`

## Global Constraints

- No new Android permissions. Photo picking uses `ActivityResultContracts.PickVisualMedia`.
- No new runtime dependencies. Test-only: `testImplementation("org.json:json:20240303")` so `org.json` works in JVM tests.
- Each split side keeps at least 30% of the width: `MIN_FRACTION = 0.3f`.
- Defaults: Android Auto on the RIGHT, Android Auto fraction `0.6f`, split disabled.
- Re-fit fires ~1 s (`REFIT_DELAY_MS = 1000L`) after the last divider movement, and only if the Android Auto side's width changed.
- Swapping sides never reconnects Android Auto.
- Split screen applies to landscape car screens only. Portrait: ignored, Android Auto full screen.
- The monthly support page still shows full screen before anything else.
- Default shortcuts: YouTube `https://m.youtube.com`, YouTube Music `https://music.youtube.com`, Google `https://www.google.com`.
- Icons: PNG, 256×256, app-private storage. Icon fetching only contacts the shortcut's own site.
- Web view: cookies and DOM storage persist; mobile user agent (WebView default); one site at a time.
- No driving-speed limit on the web panel (owner decision).
- New user-facing strings go in `res/values/strings.xml` (English). `values-ar` is already incomplete; don't add Arabic.
- Build/test with `JAVA_HOME="/Volumes/EXT-APP-MAC-MINI/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.

## Review Focus

1. **Owner deletes every shortcut** → the list stays empty across restarts (defaults only seed when the file has never existed); the car panel shows an empty-state message, not a crash. Test in Task 1.
2. **Divider dragged repeatedly, or dragged again during a re-fit** → exactly one re-fit for the final position; the session never opens with a config that disagrees with what the presentation shows. Covered by persisting the fraction only when the re-fit fires, and `RefitTracker` tests in Task 3.
3. **Typed URL without scheme, with spaces, or garbage** (`youtube.com`, ` m.youtube.com `, `not a url`) → normalized to `https://…`, or rejected with an inline error. Test in Task 1.
4. **Site has no icon, a relative icon path, or is offline** → letter + colour fallback; relative paths resolved against the page URL. Tests in Task 2.
5. **Car disconnects / wireless handoff while a page is open or a re-fit is pending** → page closed, pending re-fit cancelled, no crash from a posted callback after release. Manual check in Task 9.

---

### Task 1: Shortcut model and store

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/shortcuts/Shortcut.kt`
- Create: `app/src/main/kotlin/dev/caraalink/shortcuts/ShortcutStore.kt`
- Modify: `app/build.gradle.kts` (dependencies block: add test-only `org.json:json:20240303`)
- Test: `app/src/test/kotlin/dev/caraalink/shortcuts/ShortcutStoreTest.kt`

**Interfaces:**
- Produces:
  - `data class Shortcut(val id: String, val name: String, val url: String, val iconFile: String?, val bgColor: Int)`
  - `object ShortcutStore`:
    - `fun load(context: Context): List<Shortcut>` (reads `filesDir/shortcuts.json`; if the file has never existed, writes and returns `defaults()`)
    - `fun save(context: Context, list: List<Shortcut>)`
    - `fun defaults(): List<Shortcut>`
    - `fun normalizeUrl(input: String): String?` (null = invalid)
    - `fun letterFor(name: String): String` (first letters of up to two words, uppercased; `"?"` for blank)
    - `internal fun toJson(list: List<Shortcut>): String`, `internal fun fromJson(json: String): List<Shortcut>`
    - `var listener: (() -> Unit)?`, called after `save` (the car panel refreshes from it)

- [ ] **Step 1: Write the failing tests**

```kotlin
class ShortcutStoreTest {
    @Test fun jsonRoundTripKeepsOrderAndFields() {
        val list = listOf(
            Shortcut("a", "YouTube", "https://m.youtube.com", "a.png", 0xFFCC0000.toInt()),
            Shortcut("b", "Google", "https://www.google.com", null, 0xFF1A73E8.toInt()),
        )
        assertEquals(list, ShortcutStore.fromJson(ShortcutStore.toJson(list)))
    }
    @Test fun emptyListRoundTripsAsEmpty() = assertEquals(emptyList<Shortcut>(), ShortcutStore.fromJson(ShortcutStore.toJson(emptyList())))
    @Test fun defaultsAreTheThreeSpecSites() =
        assertEquals(listOf("https://m.youtube.com", "https://music.youtube.com", "https://www.google.com"), ShortcutStore.defaults().map { it.url })
    @Test fun normalizeAddsHttpsAndTrims() {
        assertEquals("https://youtube.com", ShortcutStore.normalizeUrl("youtube.com"))
        assertEquals("https://m.youtube.com", ShortcutStore.normalizeUrl("  m.youtube.com  "))
        assertEquals("http://192.168.1.5:8080/x", ShortcutStore.normalizeUrl("http://192.168.1.5:8080/x"))
    }
    @Test fun normalizeRejectsGarbage() {
        assertNull(ShortcutStore.normalizeUrl("not a url"))
        assertNull(ShortcutStore.normalizeUrl(""))
        assertNull(ShortcutStore.normalizeUrl("javascript:alert(1)"))
    }
    @Test fun letterForUsesUpToTwoWords() {
        assertEquals("YM", ShortcutStore.letterFor("YouTube Music"))
        assertEquals("G", ShortcutStore.letterFor("google"))
        assertEquals("?", ShortcutStore.letterFor("  "))
    }
}
```

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew testDebugUnitTest --tests 'dev.caraalink.shortcuts.*'`
Expected: FAIL, unresolved `Shortcut` / `ShortcutStore`.

- [ ] **Step 3: Implement `Shortcut` and `ShortcutStore`; add the test dependency**

Only `http`/`https` schemes are valid; a host must exist (`java.net.URI`). "Never existed" means the JSON file is absent: an existing file containing `[]` returns empty. Ids via `UUID.randomUUID().toString()`. Default colours: YouTube `0xFFCC0000`, YouTube Music `0xFFCC0000`, Google `0xFF1A73E8`.

- [ ] **Step 4: Run tests to verify pass**

Run: `./gradlew testDebugUnitTest --tests 'dev.caraalink.shortcuts.*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/build.gradle.kts app/src/main/kotlin/dev/caraalink/shortcuts app/src/test/kotlin/dev/caraalink/shortcuts
git commit -m "Add the web shortcut model and store"
```

### Task 2: Shortcut icons

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/shortcuts/IconUrls.kt`
- Create: `app/src/main/kotlin/dev/caraalink/shortcuts/ShortcutIcons.kt`
- Test: `app/src/test/kotlin/dev/caraalink/shortcuts/IconUrlsTest.kt`

**Interfaces:**
- Consumes: `Shortcut`, `ShortcutStore` (Task 1)
- Produces:
  - `object IconUrls { fun candidates(pageUrl: String, html: String): List<String> }`: ordered apple-touch-icon(s) (largest `sizes` first), then `rel~="icon"` links, then `<origin>/favicon.ico`; all absolute; no duplicates.
  - `object ShortcutIcons`:
    - `fun fetch(context: Context, pageUrl: String): String?` (blocking; call off the main thread. Downloads page HTML (cap 512 KB), tries `candidates` in order (cap 1 MB each, 5 s timeouts), decodes, writes a 256×256 PNG, returns its file name or null)
    - `fun fromPicked(context: Context, uri: Uri): String?` (centre square crop, 256×256 PNG)
    - `fun file(context: Context, name: String): File` (in `filesDir/shortcut_icons/`)
    - `fun delete(context: Context, name: String?)`

- [ ] **Step 1: Write the failing tests**

```kotlin
class IconUrlsTest {
    @Test fun prefersLargestAppleTouchIconThenIconThenFavicon() {
        val html = """<head>
            <link rel="icon" href="/fav-32.png">
            <link rel="apple-touch-icon" sizes="120x120" href="/a120.png">
            <link rel="apple-touch-icon" sizes="180x180" href="https://cdn.example.com/a180.png">
        </head>"""
        assertEquals(
            listOf("https://cdn.example.com/a180.png", "https://m.example.com/a120.png", "https://m.example.com/fav-32.png", "https://m.example.com/favicon.ico"),
            IconUrls.candidates("https://m.example.com/watch?v=1", html),
        )
    }
    @Test fun resolvesRelativeAgainstPagePath() =
        assertEquals("https://x.com/app/i.png", IconUrls.candidates("https://x.com/app/", """<link rel="shortcut icon" href="i.png">""").first())
    @Test fun noLinksFallsBackToFaviconOnly() =
        assertEquals(listOf("https://x.com/favicon.ico"), IconUrls.candidates("https://x.com", "<html></html>"))
    @Test fun garbageHtmlDoesNotThrow() =
        assertEquals(listOf("https://x.com/favicon.ico"), IconUrls.candidates("https://x.com", "<link rel=icon href=>>><"))
}
```

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew testDebugUnitTest --tests 'dev.caraalink.shortcuts.IconUrlsTest'`
Expected: FAIL, unresolved `IconUrls`.

- [ ] **Step 3: Implement `IconUrls` (regex over `<link …>` tags; `java.net.URI.resolve`) and `ShortcutIcons`**

`ShortcutIcons` uses `HttpURLConnection` with the WebView default user agent (`WebSettings.getDefaultUserAgent(context)`) so sites serve the mobile page, `BitmapFactory` to decode (ignore undecodable `.ico`/SVG and move on), and scales to fit 256×256 centred on transparent.

- [ ] **Step 4: Run tests to verify pass**

Run: `./gradlew testDebugUnitTest --tests 'dev.caraalink.shortcuts.*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/dev/caraalink/shortcuts app/src/test/kotlin/dev/caraalink/shortcuts
git commit -m "Fetch and store web shortcut icons"
```

### Task 3: Split layout math, settings and re-fit tracking

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/split/SplitLayout.kt`
- Modify: `app/src/main/kotlin/dev/caraalink/settings/AppSettings.kt` (add split prefs)
- Modify: `app/src/main/kotlin/dev/caraalink/aa/AaServiceDiscovery.kt:149-231` (`configFromSettings` uses the split area)
- Test: `app/src/test/kotlin/dev/caraalink/split/SplitLayoutTest.kt`

**Interfaces:**
- Produces:
  - `enum class AaSide { LEFT, RIGHT }`
  - `object SplitLayout`:
    - `const val MIN_FRACTION = 0.3f`, `const val DEFAULT_AA_FRACTION = 0.6f`, `const val DIVIDER_PX = 24`, `const val REFIT_DELAY_MS = 1000L`, `const val REFIT_TOLERANCE_PX = 8`
    - `fun clamp(fraction: Float): Float` (to `[MIN_FRACTION, 1 - MIN_FRACTION]`)
    - `fun aaWidth(carWidth: Int, aaFraction: Float): Int` (`round((carWidth - DIVIDER_PX) * clamp(aaFraction))`)
    - `fun fractionAt(x: Float, carWidth: Int, aaSide: AaSide): Float` (divider centre at `x` → clamped AA fraction)
    - `fun aaArea(carWidth: Int, carHeight: Int, splitEnabled: Boolean, aaFraction: Float): Pair<Int, Int>` (full screen when disabled, portrait, or size unknown (≤0))
  - `class RefitTracker(appliedAaWidth: Int)`: `fun needsRefit(newAaWidth: Int): Boolean`, `fun applied(aaWidth: Int)`, `var inProgress: Boolean`
  - `AppSettings`: `splitEnabled(ctx): Boolean` / `setSplitEnabled(ctx, Boolean)`, `splitAaFraction(ctx): Float` / `setSplitAaFraction(ctx, Float)`, `splitAaSide(ctx): AaSide` / `setSplitAaSide(ctx, AaSide)` (keys `split_enabled`, `split_aa_fraction`, `split_aa_side`; defaults false, 0.6, RIGHT)

- [ ] **Step 1: Write the failing tests**

```kotlin
class SplitLayoutTest {
    @Test fun clampKeepsThirtyPercentEachSide() {
        assertEquals(0.3f, SplitLayout.clamp(0.1f)); assertEquals(0.7f, SplitLayout.clamp(0.95f)); assertEquals(0.6f, SplitLayout.clamp(0.6f))
    }
    @Test fun aaWidthExcludesDivider() = assertEquals(1138, SplitLayout.aaWidth(1920, 0.6f)) // (1920-24)*0.6 = 1137.6
    @Test fun fractionFromDividerDependsOnSide() {
        assertEquals(0.3f, SplitLayout.fractionAt(480f, 1920, AaSide.LEFT), 0.01f) // ~0.25, clamped
        assertEquals(0.7f, SplitLayout.fractionAt(480f, 1920, AaSide.RIGHT), 0.01f)
    }
    @Test fun areaIsFullScreenWhenDisabledPortraitOrUnknown() {
        assertEquals(1920 to 720, SplitLayout.aaArea(1920, 720, false, 0.6f))
        assertEquals(720 to 1280, SplitLayout.aaArea(720, 1280, true, 0.6f))
        assertEquals(0 to 0, SplitLayout.aaArea(0, 0, true, 0.6f))
        assertEquals(1138 to 720, SplitLayout.aaArea(1920, 720, true, 0.6f))
    }
    @Test fun marginForSplitAreaNarrowsAndroidAuto() {
        val (wm, hm) = AaServiceDiscovery.autoMargin(AaServiceDiscovery.AaResolution.R1920X1080, 1138, 720)
        assertTrue(wm > 0); assertEquals(0, hm) // 1138x720 (1.58:1) is narrower than 16:9 → crop width
    }
    @Test fun refitOnlyWhenWidthReallyChanged() {
        val t = RefitTracker(1138)
        assertFalse(t.needsRefit(1142)); assertTrue(t.needsRefit(900))
        t.applied(900); assertFalse(t.needsRefit(900))
    }
    @Test fun refitWaitsWhileOneIsInProgress() {
        val t = RefitTracker(1138); t.inProgress = true
        assertFalse(t.needsRefit(700)) // caller retries when inProgress clears
    }
}
```

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew testDebugUnitTest --tests 'dev.caraalink.split.*'`
Expected: FAIL, unresolved `SplitLayout`.

- [ ] **Step 3: Implement `SplitLayout`, `RefitTracker`, the `AppSettings` accessors, and the `configFromSettings` change**

In `configFromSettings` (non-preview only): when `AppSettings.splitEnabled` and the car is landscape, compute `(areaW, areaH) = SplitLayout.aaArea(CarScreenInfo.width, CarScreenInfo.height, true, AppSettings.splitAaFraction(ctx))` and always use `autoMargin(resolution, areaW, areaH)`, regardless of the autoCrop/FILL settings (split needs the margins to shape Android Auto). Otherwise unchanged. The fraction is read from settings both by `AaSessionProbe` (discovery) and `CarSession.showAaSurface`, so it must only change in settings at the moment a re-fit fires (Task 8).

- [ ] **Step 4: Run all unit tests**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (all existing tests too).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/dev/caraalink/split app/src/main/kotlin/dev/caraalink/settings/AppSettings.kt app/src/main/kotlin/dev/caraalink/aa/AaServiceDiscovery.kt app/src/test/kotlin/dev/caraalink/split
git commit -m "Add split layout math, settings and Android Auto margins for the split side"
```

### Task 4: Extract the Android Auto video view

Behaviour-preserving refactor so split and full-screen share one view.

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/video/AaVideoView.kt`
- Modify: `app/src/main/kotlin/dev/caraalink/video/AaCarPresentation.kt` (becomes a thin host of `AaVideoView`)
- Modify: `app/src/main/res/values/strings.xml` (`car_adjusting` = "Adjusting…")

**Interfaces:**
- Produces: `class AaVideoView(context: Context, videoWidth: Int, videoHeight: Int, widthMargin: Int, heightMargin: Int, onSurface: (Surface?) -> Unit, onTouch: (List<Triple<Int, Int, Int>>, Int, Int) -> Unit) : FrameLayout`, containing today's texture, "Starting…" label, FIT/FILL layout listener and touch mapping, all moved unchanged. Add `fun showAdjusting(show: Boolean)` (small "Adjusting…" label, string `car_adjusting`, over the last frame).

- [ ] **Step 1: Move the view code out of `AaCarPresentation.onCreate` into `AaVideoView`; `AaCarPresentation` sets `AaVideoView` plus the PerfStats HUD as content**

- [ ] **Step 2: Run all unit tests and build**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Manual check on the Redmi with the car (or the Car Preview for touch mapping)**

Android Auto full screen looks and responds exactly as before (scale, crop, touch position).

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/dev/caraalink/video app/src/main/res/values/strings.xml
git commit -m "Extract the Android Auto video view from its presentation"
```

### Task 5: Car keyboard and keyboard-aware web view (spike first)

The least proven piece (spec risk). Prove typing works before building the panel around it.

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/web/CarKeyboardView.kt`
- Create: `app/src/main/kotlin/dev/caraalink/web/CarWebView.kt`
- Create: `app/src/main/kotlin/dev/caraalink/web/WebPanelPreviewActivity.kt` (developer-only test host)
- Modify: `app/src/main/AndroidManifest.xml` (register the activity, `exported="false"`, landscape)
- Modify: `app/src/main/kotlin/dev/caraalink/diagnostics/DeveloperToolsActivity.kt` (button "Web panel preview")

**Interfaces:**
- Produces:
  - `class CarWebView(context: Context) : WebView`: `var onEditableFocus: ((Boolean) -> Unit)?`; `fun typeText(text: String)`, `fun backspace()`, `fun enter()`. Settings: JavaScript, DOM storage on; `CookieManager.setAcceptCookie(true)`.
  - `class CarKeyboardView(context: Context, target: CarWebView) : LinearLayout`: QWERTY page, numbers/symbols page (`?123` / `ABC` toggle), shift, space, backspace, enter. No autocorrect.

- [ ] **Step 1: Spike text injection in `WebPanelPreviewActivity`**

The activity shows a `CarWebView` on `https://m.youtube.com` with a `CarKeyboardView` under it, and sets `WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM` so the phone's own keyboard never appears (as on the car's virtual display). First try: `KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(chars)` dispatched with `dispatchKeyEvent`, `KEYCODE_DEL` for backspace and `KEYCODE_ENTER` for enter. Fallback if keys don't land: `evaluateJavascript` inserting into `document.activeElement` and firing `input`/`keydown` events.
Focus detection: inject a `focusin`/`focusout` listener script on `onPageFinished` that calls a `@JavascriptInterface` bridge with whether the target is an `input`, `textarea` or `contenteditable`.

- [ ] **Step 2: Verify on the Redmi (Developer Tools → Web panel preview)**

Tapping YouTube's search box shows the car keyboard. Typing `lofi`, backspace and Enter runs a search. Tapping outside hides the keyboard. The phone keyboard never appears. Record which injection method worked in the commit message.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/dev/caraalink/web app/src/main/AndroidManifest.xml app/src/main/kotlin/dev/caraalink/diagnostics/DeveloperToolsActivity.kt
git commit -m "Add the car keyboard and a keyboard-aware web view"
```

### Task 6: Web panel (tiles, site view, Back/Close)

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/web/WebPanelView.kt`
- Modify: `app/src/main/kotlin/dev/caraalink/web/WebPanelPreviewActivity.kt` (host `WebPanelView` instead of the bare web view)
- Modify: `app/src/main/res/values/strings.xml` (`web_close`, `web_back`, `web_no_shortcuts`)

**Interfaces:**
- Consumes: `ShortcutStore.load/listener`, `ShortcutIcons.file`, `ShortcutStore.letterFor` (Tasks 1–2); `CarWebView`, `CarKeyboardView` (Task 5)
- Produces: `class WebPanelView(context: Context) : FrameLayout` with `fun closeSite()` and `fun release()` (destroys the web view, unregisters the store listener).

- [ ] **Step 1: Implement**

Tiles grid: icon (PNG, or the letter on `bgColor`) + name, columns = `max(2, width / 220dp)`. Empty list shows `web_no_shortcuts` ("Add shortcuts in AA Bridge on your phone"). Tapping a tile creates one `CarWebView` loading its URL. Top bar: Close (`closeSite()`: destroy the web view, show tiles) and Back (`goBack()` if possible, else `closeSite()`). Keyboard docked at the bottom, shown by `onEditableFocus`. Links to other hosts open inside the same web view. Non-http(s) schemes (`intent:`, `market:`) are ignored. The store listener refreshes the tiles when the phone edits shortcuts.

- [ ] **Step 2: Verify on the Redmi (Web panel preview)**

The three default tiles show. YouTube opens, a video plays with sound, Back navigates, and Close returns to the tiles. Deleting all shortcuts (via a temporary `ShortcutStore.save(ctx, emptyList())` from the preview menu, or Task 10's screen if done) shows the empty message.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/dev/caraalink/web app/src/main/res/values/strings.xml
git commit -m "Add the web panel with shortcut tiles"
```

### Task 7: Split presentation and divider

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/video/CarSplitPresentation.kt`
- Create: `app/src/main/kotlin/dev/caraalink/video/SplitDividerView.kt`
- Modify: `app/src/main/kotlin/dev/caraalink/video/CarDisplay.kt` (mode `SPLIT`, `showSplit(...)`)
- Modify: `app/src/main/kotlin/dev/caraalink/video/CarStatusPresentation.kt` (extract its status column into `fun statusView(context, screen, onOpenAa): View` so the split's Android Auto side can show it)

**Interfaces:**
- Consumes: `AaVideoView` (Task 4), `WebPanelView` (Task 6), `SplitLayout`, `AaSide`, `RefitTracker`, `AppSettings` split accessors (Task 3)
- Produces:
  - `CarDisplay.Mode.SPLIT`
  - `CarDisplay.showSplit(aa: AaParams?, screen: CarScreen, onRefit: (Float) -> Unit)`, where `data class AaParams(videoWidth: Int, videoHeight: Int, widthMargin: Int, heightMargin: Int, onSurface: (Surface?) -> Unit, onTouch: (List<Triple<Int, Int, Int>>, Int, Int) -> Unit)` (move the existing `showAa` parameters into it). `aa == null` → the Android Auto side shows `statusView(screen)`.
  - `CarDisplay.setAdjusting(show: Boolean)` (forwards to `AaVideoView.showAdjusting`)
  - `CarSplitPresentation(context, display, aa: AaParams?, screen: CarScreen, onOpenAa: () -> Unit, onRefit: (Float) -> Unit)`
  - `SplitDividerView(context, onDrag: (Float) -> Unit, onDragEnd: () -> Unit, onSwap: () -> Unit)`

- [ ] **Step 1: Implement**

Layout from `AppSettings.splitAaFraction/splitAaSide`. Dragging updates an in-memory fraction (`SplitLayout.fractionAt`) and relayouts live: `AaVideoView`'s existing layout listener rescales the picture. On drag end, after `REFIT_DELAY_MS` with no further drag (`Handler.removeCallbacks`/`postDelayed`), call `onRefit(fraction)` if `RefitTracker.needsRefit(SplitLayout.aaWidth(width, fraction))`. Do **not** write the fraction to settings here; the session does that when it reconnects. Swap writes `setSplitAaSide` immediately and relayouts, with no `onRefit`. `onDetachedFromWindow` cancels pending callbacks and calls `WebPanelView.release()`. The `WebPanelView` instance is kept across `showSplit` calls (CarDisplay holds it) so a re-fit or a status change doesn't reload the open site. A real disconnect (`CarDisplay.release`) releases it.

- [ ] **Step 2: Build**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit** (verified on the car together with Task 8)

```bash
git add app/src/main/kotlin/dev/caraalink/video
git commit -m "Add the split car presentation with a draggable divider"
```

### Task 8: Car session integration

**Files:**
- Modify: `app/src/main/kotlin/dev/caraalink/link/CarSession.kt` (`openAndroidAuto` ~155-200, `showAaSurface` ~330-395, watchdog ~270-300, `release` ~108-125)

**Interfaces:**
- Consumes: `CarDisplay.showSplit`, `setAdjusting`, `AaParams` (Task 7); `AppSettings` split accessors, `SplitLayout.aaArea` (Task 3); `AaReconnectBus` (existing)
- Produces: `private fun splitActive(): Boolean` = `AppSettings.splitEnabled(ctx) && CarScreenInfo.isPortrait == false`; `private fun refit(fraction: Float)`

- [ ] **Step 1: Implement**

- Wherever the session shows a status page (`display.showStatus(x)`) or Android Auto (`display.showAa(...)`): when `splitActive()`, call `display.showSplit(aaParams or null, x, ::refit)` instead. `CarScreen.SUPPORT` always stays full screen via `showStatus`.
- `refit(fraction)`: set `tracker.inProgress = true`, `AppSettings.setSplitAaFraction(fraction)`, `display.setAdjusting(true)`, then the same stop → 1.5 s → `openAndroidAuto()` sequence as `AaReconnectBus.onVideoSettingsChanged`, but in split mode `openAndroidAuto` must not call `showStatus(STARTING)`. It keeps the split and the last frame up. On the new session's first video frame (`onEstablished`/`hasReceivedVideo`): `setAdjusting(false)`, `tracker.applied(width)`, `inProgress = false`, then if the divider's current fraction differs, refit again once.
- Turning split on/off in the phone app: `HomeScreen` triggers `AaReconnectBus.onVideoSettingsChanged`, which already reconnects. Nothing new is needed here beyond `showAaSurface` choosing split or full by `splitActive()`.
- `release()`: cancel pending re-fit callbacks. `CarDisplay.release()` already releases the web panel.

- [ ] **Step 2: Build and run unit tests**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL, all tests pass.

- [ ] **Step 3: Verify in the car (Redmi, cable then wireless), with split enabled via a temporary `adb shell` pref or Task 10**

1. Android Auto on the right at 60%, tiles on the left. Both respond to touch.
2. Drag the divider: smooth live scaling. ~1 s after release, "Adjusting…" appears over the last frame, and Android Auto comes back filling its side within ~4–6 s. Navigation continues afterwards.
3. Drag three times quickly: one re-fit.
4. ⇄ swaps sides instantly with no "Adjusting…".
5. Exit Android Auto from its own menu: its side shows "Open Android Auto". The web panel keeps working.
6. Note the narrowest side Android Auto lays out correctly. If 30% breaks Android Auto, raise `MIN_FRACTION` and note it in the spec.
7. Check `PerfStats` HUD frame rate with a YouTube video playing.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/dev/caraalink/link/CarSession.kt
git commit -m "Show Android Auto and the web panel side by side in the car"
```

### Task 9: Disconnect and edge-case hardening

**Files:**
- Modify: `app/src/main/kotlin/dev/caraalink/video/CarDisplay.kt`, `app/src/main/kotlin/dev/caraalink/link/CarSession.kt` (only as the checks below require)

- [ ] **Step 1: Verify in the car, fixing what fails**

1. Unplug the cable while a YouTube video plays: sound stops, no crash. Re-plug: the panel starts on the tiles.
2. Wireless → plug cable mid-drive (existing handoff keeps Android Auto): split comes back, with no crash from a pending re-fit.
3. Unplug during "Adjusting…": no crash, no Android Auto "Already connected" wedge on the next connection.
4. Portrait override (Settings → car orientation Portrait): Android Auto full screen, no split.
5. Support page due (Developer Tools reset): it shows full screen first, then split.

- [ ] **Step 2: Run unit tests**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 3: Commit**

```bash
git add -A app/src/main/kotlin
git commit -m "Harden split screen across disconnects and handoffs"
```

### Task 10: Phone UI: Split screen switch and shortcut manager

**Files:**
- Create: `app/src/main/kotlin/dev/caraalink/ui/SplitScreenSheet.kt`
- Create: `app/src/main/kotlin/dev/caraalink/ui/ShortcutsScreen.kt`
- Modify: `app/src/main/kotlin/dev/caraalink/ui/HomeScreen.kt` (a "Split screen" row above the telltales, like the reference mod)
- Modify: `app/src/main/kotlin/dev/caraalink/MainActivity.kt:32` (add `Screen.SHORTCUTS` and its route, back to HOME)
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `ShortcutStore`, `ShortcutIcons` (Tasks 1–2); `AppSettings.splitEnabled/setSplitEnabled` (Task 3); `AaReconnectBus.onVideoSettingsChanged` (existing)
- Produces: `@Composable fun ShortcutsScreen(onBack: () -> Unit)`, `@Composable fun SplitScreenSheet(onDismiss: () -> Unit, onOpenShortcuts: () -> Unit)`

- [ ] **Step 1: Implement**

- Home row "Split screen · On/Off" opens `SplitScreenSheet`: Off/On toggle (writes the setting, then invokes `AaReconnectBus.onVideoSettingsChanged` if set) and a "Shortcuts" row.
- `ShortcutsScreen` (uses `SubScreen`): rows with icon, name, URL, Edit and Delete. Long-press drag to reorder (or up/down arrows if drag is impractical in the Compose BOM in use). "+ Add shortcut" button.
- Add/Edit dialog: name, URL (`ShortcutStore.normalizeUrl`; null shows "Enter a web address like youtube.com"), icon preview with "Fetch from site" (runs `ShortcutIcons.fetch` on a background thread, automatically on add), "Pick picture" (`PickVisualMedia.ImageOnly` → `ShortcutIcons.fromPicked`), "Use letter", and 8 preset background colour swatches.
- Deleting a shortcut deletes its icon file.

- [ ] **Step 2: Build**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Verify on the Redmi**

Add `youtube.com` → saved as `https://youtube.com` with YouTube's icon. Add `not a url` → inline error. Pick a gallery picture → square icon. Reorder, delete all, restart the app → list stays empty. Toggle split while connected → Android Auto reconnects into split/full. Edits appear on the car panel without reconnecting.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/dev/caraalink/ui app/src/main/kotlin/dev/caraalink/MainActivity.kt app/src/main/res/values/strings.xml
git commit -m "Add the split screen switch and shortcut manager to the phone app"
```
