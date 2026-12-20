# Chin 0.1.0

The app is called **Kinn** (Chin is its codename, kept for the package and code). Texts are in `res/values*/strings.xml`: British English, German, Italian, Spanish, Dutch, French, Japanese, Swedish, Danish, Norwegian Bokmål, Finnish, Polish and Portuguese (Portugal); every text gets the name from `app_name` as `%1$s`.
The app is called **Kinn** (Chin is its codename, kept for the package and code). Brand: logo mark `res/drawable/mark.xml` (coral #FF6B57 on black), wordmark in Unbounded Bold (`res/font`, OFL 1.1). Texts are in `res/values*/strings.xml`: British English, German, Italian, Spanish, Dutch, French, Japanese, Swedish, Danish, Norwegian, Finnish, Polish and Portuguese (Portugal); every text gets the name from `app_name` as `%1$s`.

A standalone navigation overlay for Android 14 and later (built against API 36, tested on a Pixel 11 Pro running Android 17). An AccessibilityService draws a pure-black bar with white Back, Home and Recents keys **exactly over Android's own three-button navigation bar**, plus touch-through rounded corners at the inner edge of the bar. Whenever Android hides its bar (immersive fullscreen), Chin hides too, so it never covers app content. No network permission, no screen reading, no gesture injection.

## Use

1. Keep Android's three-button navigation on. Install the APK and open Chin: onboarding walks through 3-button navigation, Chin's accessibility service (with a disclosure to agree to) and the optional *Smoother transitions* (Display over other apps). Steps already done show ticked; "Chin is ready" lists what's on and offers to add the Quick Settings tile.
2. Tap the triangle, circle and square for Back, Home and Recents. A failed action hides Chin for 15 seconds. The *Chin* Quick Settings tile turns Chin on and off, like *Use Chin* in the app.
3. Settings: Use Chin; Visibility (Home screen, typing, selected apps, Show Kinn: always / only in light theme / only in dark theme); Behaviour (*Button taps*); Appearance (corner radius; icon brightness, 20–100 %); Permissions (one page each, with what Chin uses it for and never does); About (version, credits, MIT licence, acknowledgements); a Ko-fi link. Disabling Chin in Accessibility stops the service; Android's navigation is never changed.

## Navigation mode

Chin needs 3-button navigation. With gesture navigation Android still reports a navigation inset (the handle) but no tappable element in it; Chin then draws nothing, and the app says so and offers *Switch to 3-button navigation* (Pixel: Settings' Navigation mode page, otherwise main Settings). Switching back restores Chin without restarting.

Force-stopping Chin (Settings › Apps › Force stop, or `adb shell am start -S`) makes Android disable its accessibility service; it must be re-enabled.

## Buttons

Chin copies Android's navigation bar: every button Android's bar reports in the window list (Back, Home, Recents, and when Android shows them the keyboard switcher, accessibility and rotate buttons), at Android's position, identified by its view id, with taps forwarded to that button. So swapped Back and Recents, the keyboard switcher and the hide-keyboard Back (Back pointing down while the keyboard is open) follow Android. Icons are Android's own: the launcher's `ic_sysbar_*` and Android's `ic_ime_switcher`, loaded at runtime; Back/Home/Recents fall back to copies bundled from a Pixel 11 Pro (`res/drawable/nav_*.xml`), buttons Chin doesn't know get a touch area but no icon. The last layout per edge is saved for the next start; before the first reading Chin uses Back/Home/Recents at 11 % margins.

Presses: Chin's bar takes touches only while shown; touch areas over its keys span the margins too, so a tap never reaches whatever is underneath, even while Chin shows on a guess (hint, hide grace). Presses are forwarded to Android's own buttons (an accessibility click or long click), so holding Home starts Circle to Search or Assistant with Android's own vibrations. If Android's button isn't found, Back/Home/Recents use Android's global actions and holding Home opens the default assistant (no app can start Circle to Search). Haptics: Chin ticks on touch-down like Android's buttons (a forwarded click doesn't vibrate them); long presses only vibrate from whoever handles them.

Setting "When you press a button" (default: Chin presses Android's button for you): "Your press goes straight to Android's button" makes the bar untouchable, so every press lands on Android's real buttons, everything they do works, but Chin shows no press, and a press in the brief moments Chin shows before Android's bar can reach the app.

## Visibility (all optional, off by default)

- *Hide on the Home screen* (on by default): hides while the default launcher is in front (this includes the recent apps view, which belongs to the launcher).
- *Hide while typing*: hides while the keyboard is open, so Android's keyboard buttons (hide, switch keyboard) are usable. While the keyboard is open only this option counts: Chin shows over the keyboard even on the Home screen or in a hidden app unless it is on.
- *Hide in selected apps*: hides while any ticked app is in front.

The foreground app is the owner of the topmost application window in the window list (picture-in-picture aside), re-read whenever windows change; Chin reads only that window's package name.

## Behaviour (verified on the Pixel)

- Shown exactly when Android's bar is shown, hidden in immersive apps (portrait and landscape). Chin slides in from 65 % (80 ms) to stay ahead of Android's bar, which it notices 1–3 frames late, and slides out over 340 ms, no faster than Android's, so the bar stays covered; both follow the animator duration scale. Transient bars (swipe up to peek in a fullscreen app, and ~3 s after unlocking into one) are reported as hidden to every app; Chin sees them in the accessibility window list (Android's nav bar window stays listed) and covers them too, apart from a 2–3 px sliver for 2 frames.
- Portrait: bar covers the native 122 px bar exactly, button positions match the native ones within a few pixels; native buttons are hidden underneath (no duplicates).
- Landscape: follows the native bar to the right (rotation 90°, keys Recents/Home/Back top to bottom) or left edge (270°), including direct 90°↔270° flips.
- Keyboard: lays out above the bar; Chin's Back hides it. The native IME buttons (hide keyboard, switch keyboard) are covered; use the keyboard's own globe/space-bar switcher.
- Hidden while the screen is off and on the lock screen; returns after unlock, after app updates and after the service is re-enabled.

## Limits

- **No space of its own:** Chin is exactly as thick as Android's bar and relies on it for layout space. Reserving space in immersive apps would need root: overlays can't change other apps' layout, and `cmd overlay fabricate` (to fake a bottom display cutout) answers `must be root to fabricate overlays through the shell` on Android 17; Shizuku has the same shell UID.
- Visibility: Chin reads the service's own window metrics, which carry the nav bar's real visibility (its overlays sit above the bar and always see it hidden). Re-checked on: a push from an optional invisible 1 px *Display over other apps* window that sits below the bar (instant; "Smoother transitions" in the app), every frame for 1 s after any touch (ACTION_OUTSIDE on Chin's window, timing only), and window-state/content-change accessibility events (throttled to 100 ms; content is never read). Without the optional permission, an app showing the bar on its own (timer, no touch) is caught ~100 ms late.
- One full-screen window holds the bar, corners and touch areas; it takes touches only over the bar while shown (`setTouchableRegion`, Android 14+), and touches elsewhere arrive as ACTION_OUTSIDE (timing only) to start the per-frame checks; it is added once, never moves, and is kept through hides, pauses, screen-off, lock and rotation; only its content slides. Re-adding a window makes Android hold it until its current transition ends (Android's bar lingering after unlock), and moving a bar-sized window to the new edge on rotation made Android animate it across the screen. While rotating, Android briefly reports no bar; Chin then just hides. Cost: ~58 MB graphics memory; no measurable screen/GPU/CPU power difference in a 2-minute scrolling A/B.
- Android's bar window stays in the window list ~200 ms after an app hides the bar; Chin ignores that for up to 0.5 s, so it hides as fast as the insets report.
- `adb shell screencap` may miss Chin's overlays while they are on screen; `screenrecord` captures them.
- The corner masks reach above the bar and paint over the two bottom corners of the app (touches pass through).
- Chin's bar intercepts taps in its rectangle; the corner masks pass touches through. It can cover system surfaces that sit over the nav area (e.g. the native keyboard switcher).
- Corner radius: by default half the display's bottom-left corner radius; Match system uses all of it (32 dp fallback).

## Permissions

- *Chin* (accessibility, required): draws the bar, presses Android's Back/Home/Recents, and reads the window list (`canRetrieveWindowContent`, needed to see it) to find Android's bar and its buttons; it reads no window content. Android's enable dialog is the same generic one for every accessibility service ("View and control screen", "View and perform actions"), whatever the service actually requests.
- *Display over other apps* (optional): an invisible 1 px sensor below Android's bar that is told the instant it shows or hides.

## Build

`tools/build.sh` builds on the VM (`ssh compute`: JDK 25, Android SDK platform 36 in ~/android-sdk) and puts `chin-debug.apk` and `chin-probe-debug.apk` in `dist/`; `--clean` removes the VM build dir afterwards. Anywhere else with a JDK 17–25 and `ANDROID_HOME` set (platform 36): `./gradlew assembleDebug`. Gradle 9.9.4 (wrapper), AGP 9.5.3 with built-in Kotlin.

Debug builds are signed with `~/.android/debug.keystore` (persistent on this Mac); keep it to install updates over existing installs. Install with `adb install -r dist/chin-debug.apk`; adb installs passed with Play Protect left on (the Play Protect block applies to the browser/Files install path).

## Probe

`probe/` is a test app that shows and logs (`adb logcat -s ChinProbe`) the insets it receives and draws a red border at its bounds. `adb shell am start -n studio.facta.chin.probe/.Probe --ez immersive true --ez edge true --es cutout shortEdges`.
