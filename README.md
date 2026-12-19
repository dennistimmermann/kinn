# Chin 0.1.0

A standalone navigation overlay for Android 12 and later (built against API 36, tested on a Pixel 11 Pro running Android 17). An AccessibilityService draws a pure-black bar with white Back, Home and Recents keys **exactly over Android's own three-button navigation bar**, plus touch-through rounded corners at the inner edge of the bar. Whenever Android hides its bar (immersive fullscreen), Chin hides too, so it never covers app content. No network permission, no screen reading, no gesture injection.

## Use

1. Keep Android's three-button navigation on. Install the APK, open Chin, tap *Open Accessibility settings* and enable Chin.
2. Tap the triangle, circle and square for Back, Home and Recents. Hold the square to hide Chin for 15 seconds (escape hatch for anything it covers). A failed action triggers the same pause.
3. *Show navigation bar* off removes the overlay; disabling Chin in Accessibility stops the service. Android's navigation is never changed.

## Behaviour (verified on the Pixel)

- Shown exactly when Android's bar is shown: hidden in immersive apps (portrait and landscape), back when they leave fullscreen. When a tap brings the bar back, Chin follows within 1–3 frames; when an app brings it back on its own (timer, no touch) Android's bar can show for ~100 ms first. A swipe to peek at the bars in an immersive app shows Android's own bar only (no signal reports it).
- Portrait: bar covers the native 122 px bar exactly, button positions match the native ones within a few pixels; native buttons are hidden underneath (no duplicates).
- Landscape: follows the native bar to the right (rotation 90°, keys Recents/Home/Back top to bottom) or left edge (270°), including direct 90°↔270° flips.
- Keyboard: lays out above the bar; Chin's Back hides it. The native IME buttons (hide keyboard, switch keyboard) are covered; use the keyboard's own globe/space-bar switcher.
- Hidden while the screen is off and on the lock screen; returns after unlock, after app updates and after the service is re-enabled.

## Limits

- **No space of its own:** Chin is exactly as thick as Android's bar and relies on it for layout space. Reserving space in immersive apps would need root: overlays can't change other apps' layout, and `cmd overlay fabricate` (to fake a bottom display cutout) answers `must be root to fabricate overlays through the shell` on Android 17; Shizuku has the same shell UID.
- Visibility: Chin reads the service's own window metrics, which carry the nav bar's real visibility (its overlays sit above the bar and always see it hidden). It re-reads them on window-state/content-change accessibility events (throttled to 100 ms, no content access) and, while hidden, every frame for 1 s after any touch, seen through a 1 px window in the screen's rounded top-left corner (`FLAG_WATCH_OUTSIDE_TOUCH`, timing only). Per-frame checks all the time cost ~12 % of a core, so they are limited to after touches.
- The corner masks reach above the bar and paint over the two bottom corners of the app (touches pass through).
- Chin's bar intercepts taps in its rectangle; the corner masks pass touches through. It can cover system surfaces that sit over the nav area (e.g. the native keyboard switcher).
- Corner radius follows the display's bottom-left corner (32 dp fallback).

## Build

`tools/build.sh` builds on the VM (`ssh compute`: JDK 25, Android SDK platform 36 in ~/android-sdk) and puts `chin-debug.apk` and `chin-probe-debug.apk` in `dist/`; `--clean` removes the VM build dir afterwards. Anywhere else with a JDK 17–25 and `ANDROID_HOME` set (platform 36): `./gradlew assembleDebug`. Gradle 9.9.4 (wrapper), AGP 9.5.3 with built-in Kotlin.

Debug builds are signed with `~/.android/debug.keystore` (persistent on this Mac); keep it to install updates over existing installs. Install with `adb install -r dist/chin-debug.apk`; adb installs passed with Play Protect left on (the Play Protect block applies to the browser/Files install path).

## Probe

`probe/` is a test app that shows and logs (`adb logcat -s ChinProbe`) the insets it receives and draws a red border at its bounds. `adb shell am start -n studio.facta.chin.probe/.Probe --ez immersive true --ez edge true --es cutout shortEdges`.
