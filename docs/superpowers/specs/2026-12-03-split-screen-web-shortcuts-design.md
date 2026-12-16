# Split screen with web shortcuts design

## Why

The car's head unit can only show one thing through AA Bridge today: Android Auto, full screen. Android Auto blocks video and general web apps by design. The owner wants to keep Android Auto running (navigation especially) and, next to it on the same car screen, open their own web shortcuts such as YouTube, YouTube Music or Google.

Another developer has shipped a closed-source modified APK with this feature (distributed via Google Drive, no published source). The owner saw it working and wants the same behaviour in their own fork, built in the open. That mod is a behaviour reference only: nothing is taken from its APK.

## Goals

- With split screen on, the car screen shows Android Auto on one side and a web panel on the other, at the same time. Android Auto keeps running the whole time.
- The web panel starts on a grid of shortcut tiles. A tile opens its site full-panel, with Back and Close controls.
- An on-screen keyboard on the car screen, so the driver or a passenger can type (for example a YouTube search).
- A divider the driver drags to resize the two sides smoothly, plus a control to swap sides.
- After a resize, Android Auto re-fits itself to its new side so it stays sharp and fills it.
- On the phone: a Split screen on/off switch and a shortcut manager (add, edit, delete, reorder).
- Each shortcut has an icon: the site's own icon fetched automatically, a picture the owner picks, or a letter on a colour. The tile background colour can be set.

## Non-goals

- Connecting through a shared Wi-Fi network or hotspot (for example a MiFi in the car). That is a separate feature, designed next.
- More than one site open at once, tabs, or browser history beyond the page's own Back.
- Bookmark sync, downloads, file uploads, or a URL bar on the car screen. Sites come only from shortcuts.
- Split screen in the on-phone Android Auto preview (`AaPreviewActivity`).
- Making DRM video sites work (Netflix and similar refuse to play inside an app's web view).
- Multi-touch (pinch) in the web panel. Car touch reaches the panel as a single pointer today.

## Anti-goals

These count as failure even if everything works:

- Android Auto stopping or losing navigation because of anything the web panel does. Only an explicit resize re-fit or turning split screen on/off may reconnect it.
- The car screen going black during a re-fit. The last Android Auto picture stays up until the new one arrives.
- Shortcut data or icons sent anywhere except the shortcut's own site. No third-party favicon services.
- New Android permissions beyond what the app already declares (photo picking uses the system photo picker).

## Decisions made by the owner

- **Resize approach: B, "scale while dragging, then re-fit".** While the divider moves, Android Auto's existing picture is scaled live. About a second after release, Android Auto reconnects in the background for the new exact shape.
- **No driving limit.** The web panel behaves the same whether the car is moving or parked. (Offered: lock while moving, or audio-only while moving. Declined.)
- **Built from scratch in the open**, using the other mod's screenshots only to understand the behaviour.

## Approaches considered (resizing the Android Auto side)

Android Auto is told its screen size once, at session start, and cannot be resized mid-session (confirmed in the codebase: `CarSession.showAaSurface`, "No mid-session resolution/DPI renegotiation exists in AA"). So every option trades smoothness against sharpness.

| Option | What it does | Trade-off |
|---|---|---|
| A. Scale live only | Negotiate once, then scale the picture to whatever room the divider leaves. | Smooth, never reconnects. A wider Android Auto side only gets black bars; a narrow one gets small text. |
| **B. Scale, then re-fit (chosen)** | A while dragging; ~1 s after release, reconnect Android Auto for the new exact shape. | Smooth drag and a sharp, filling result. A few seconds of reconnect after each resize; navigation voice may drop briefly. |
| C. Fixed sizes with reconnect | 50/50, 60/40, 70/30 presets. | Not smooth. Dropped: not what the owner saw or wants. |

## How it works today (relevant parts)

- `CarSession` (one per car connection, USB CarbitLink, USB QDLink and wireless alike) owns a `CarDisplay`.
- `CarDisplay` owns one private `VirtualDisplay` rendering into the H.264 encoder's surface, and shows one `Presentation` on it: `CarStatusPresentation` (mode `STATUS`) or `AaCarPresentation` (mode `AA`). Car touches are dispatched to the current presentation's decor view as single-pointer `MotionEvent`s (`CarDisplay.touch`).
- `AaCarPresentation` holds a `TextureView` fed by `AaVideoDecoder`. Its layout listener already scales the video to fit whatever area it is given (FIT/FILL) and maps touches back into Android Auto's content coordinates. This is what makes live scaling (step A of option B) cheap.
- `AaServiceDiscovery.configFromSettings` builds the video config. `autoMargin(resolution, carWidth, carHeight)` already asks Android Auto to lay out inside a sub-region of a fixed 16:9-family frame to match a given aspect ratio. Feeding it the Android Auto *side's* size instead of the whole car screen is how the re-fit gets the right shape.
- `AaReconnectBus.onVideoSettingsChanged` already implements "stop the session, wait 1.5 s, reopen" for video setting changes. The re-fit reuses this path.
- Settings are SharedPreferences behind `AppSettings`. The phone UI is Jetpack Compose (`HomeScreen`, `SettingsScreen`).

## The design

### Car screen

```
┌──────────────────────────────┬┬──────────────────────────────┐
│                              ││  ✕ Close          ‹ Back     │
│        Android Auto          │⇄│                              │
│  (scaled live while dragging,││    [YT]   [YTM]   [G]        │
│   re-fit ~1 s after release) ││    YouTube Music  Google     │
│                              ││                              │
└──────────────────────────────┴┴──────────────────────────────┘
                     divider: drag to resize, tap ⇄ to swap sides
```

- A new `CarDisplay` mode, `SPLIT`, shows one new presentation (`CarSplitPresentation`) containing three views side by side: the Android Auto view, the divider, and the web panel.
- The Android Auto view reuses `AaCarPresentation`'s view logic (texture, FIT scaling, touch mapping). It should be extracted into a reusable view so both the full-screen and split presentations share it, rather than duplicated.
- **Divider.** A vertical bar with a drag handle and a ⇄ swap button. Dragging changes the split live. Each side keeps at least 30% of the screen width (owner may adjust). Swapping sides is instant and does not reconnect, because the Android Auto side's shape is unchanged.
- **Re-fit.** About 1 s after the last divider movement, if the Android Auto side's size changed, the session reconnects with a config whose margins match the new side. During the reconnect the Android Auto view keeps its last frame (and may show a small "Adjusting…" label). It must not fall back to the full-screen `STARTING` status page, which `openAndroidAuto` does today.
- **Web panel.** Starts on a grid of shortcut tiles (icon + name). Tapping one opens a `WebView` filling the panel, with a top bar: Close (stop the page, back to tiles) and Back (`WebView.goBack`, or back to tiles when there is no history). One site at a time.
- **Keyboard.** AA Bridge draws its own keyboard at the bottom of the web panel: QWERTY, a numbers/symbols page, space, backspace, enter. No autocorrect. It appears when a text field in the page takes focus and hides when the field loses focus or Enter submits. Typed text goes to the focused field via the `WebView`'s input connection. Android does not show the system keyboard on this private virtual display, which is why a custom one is needed.
- **Sound.** Web audio plays from the phone, as Android Auto audio already does, and reaches the car through the phone's Bluetooth.

### Phone

- **Home screen:** a "Split screen" row (as in the reference mod) opening a sheet with an Off/On switch and a "Shortcuts" entry. Turning it on or off while connected reconnects Android Auto once for the new shape.
- **Shortcuts screen:** list with drag-to-reorder, edit and delete, and an "Add shortcut" button. Add/Edit asks for name and URL (`https://` added when missing). The icon is fetched automatically, and can be changed to a picked picture (system photo picker, square crop) or a letter + colour. Tile background colour is settable.
- **Starting set** (deletable): YouTube (`https://m.youtube.com`), YouTube Music (`https://music.youtube.com`), Google (`https://www.google.com`).

### Data

- Shortcuts: one JSON list in app-private storage: id, name, url, icon file name (nullable), background colour, letter fallback.
- Icons: PNGs in app-private storage, resized to about 256×256.
- Icon fetch: load the page's HTML from the site itself, prefer `apple-touch-icon`, else `<link rel="icon">`, else `/favicon.ico`. On failure, use the letter + colour fallback.
- Settings (`AppSettings`): split enabled, split ratio, Android Auto side (left/right).
- Web view: cookies and storage persist across drives, so sign-ins are remembered. Mobile user agent.

## Constraints and risks

- **Re-fit timing.** The existing reconnect path waits 1.5 s, then `openAndroidAuto` waits another 2 s before the handshake. Expect roughly 4–6 s per re-fit. Rapid repeated resizes must collapse into one re-fit.
- **Margin semantics are unconfirmed.** `autoMargin`'s own notes say it is not confirmed whether Android Auto's margins mean total or per-side pixels. Split screen leans on margins much harder (narrow sides), so a wrong assumption shows up as a badly cropped Android Auto side. Validate early on the real car.
- **Narrow Android Auto layouts.** At 30% of a 1920-wide screen, Android Auto gets about 576 px of width. Android Auto may switch to its narrow/portrait-style layout (the reference mod shows this) or may refuse very narrow shapes. Validate the minimum on the real car.
- **Custom keyboard input** into a `WebView` on a virtual display is the least proven piece. Spike it first.
- **Audio focus.** Android Auto media and a playing web page both want audio focus. The expected behaviour is Android's normal focus rules: starting one pauses the other.
- **Encoder load.** Web video plus Android Auto plus encoding to H.264 at once is heavier than today. Check `PerfStats` on the Redmi Note 10S.

## Calls made in writing this up (owner to check)

- **Defaults:** Android Auto on the right (the driver's side in right-hand-drive cars, and as in the reference mod), 60% Android Auto / 40% web.
- **When Android Auto isn't showing video** (server not started, starting, not responding, or closed by the driver): the split stays up. The Android Auto side shows that status message and its buttons (for example "Open Android Auto"), and the web panel keeps working.
- **Support page** (the monthly "if the app helped you" page) still shows full-screen before anything else, as today.
- **Portrait car screens:** split screen is landscape only. On a portrait head unit the setting is ignored and Android Auto stays full screen.
- **Disconnects:** when the car link ends, the open web page closes. The next connection starts on the tiles.
- **Placement on the phone:** the Split screen row sits on the Home screen, as in the reference mod, rather than inside Settings.

## Left to the builder

- Exact visuals (colours, tile size, divider width) within the app's existing dark theme.
- Whether re-fit is triggered from the divider directly or via `AaReconnectBus`.
- Exact re-fit delay (around 1 s).
- Keyboard layout details and how focus in the page is detected.
- Test strategy. Pure logic (split ratio clamping, re-fit debounce, margin for a given side size, shortcut JSON, icon URL selection) should get JVM unit tests like the existing ones. Car-screen behaviour is verified on the Redmi Note 10S and the real car.
