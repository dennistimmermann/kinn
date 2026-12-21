# Kinn 0.1.0-alpha

**Kinn** (codename Chin). Brand: logo mark `res/drawable/mark.xml` (coral #FF6B57 on black), wordmark in Unbounded Bold (`res/font`, OFL 1.1). Texts are in `res/values*/strings.xml`: British English, German, Italian, Spanish, Dutch, French, Japanese, Swedish, Danish, Norwegian, Finnish, Polish and Portuguese (Portugal); every text gets the name from `app_name` as `%1$s`, except the accessibility description `explain`, which Android shows without arguments.

A standalone navigation overlay for Android 14 and later (compileSdk 37.2, targetSdk 36, tested on a Pixel 11 Pro running Android 17). An AccessibilityService draws a pure-black bar with white Back, Home and Recents keys **exactly over Android's own three-button navigation bar**, plus touch-through rounded corners at the inner edge of the bar. Whenever Android hides its bar (immersive fullscreen), Kinn hides too, so it never covers app content. No network permission, no screen reading, no gesture injection.

## Use

1. Keep Android's three-button navigation on. Install the APK and open Kinn: onboarding walks through 3-button navigation, Kinn's accessibility service (with a disclosure to agree to) and the optional *Smoother transitions* (Display over other apps). Steps already done show ticked; "Kinn is ready" shows a preview, lists what's on and offers to add the Quick Settings tile. *Done* celebrates: Kinn slides in slowly (1.25 s) and two party poppers fire from the bar's corners (bottom bar only; skipped when Android's animations are off). Five taps on Version in About repeat it.
2. Tap the triangle, circle and square for Back, Home and Recents. The *Kinn* Quick Settings tile turns Kinn on and off, like *Use Kinn* in the app; switching off slides Kinn out, then removes its window.
3. Settings: Use Kinn; Visibility (Hide on the Home screen, Hide while typing, Hide in selected apps, *Hide by theme*: never / in dark theme / in light theme); Behaviour (*Button taps*, *Burn-in protection*); Appearance (corner radius: Match system / Half (default) / Custom / Square; icon brightness: Follow screen brightness or Custom 20–100 %); Permissions (one page each, with what Kinn uses it for and never does); About (version, credits, MIT licence, acknowledgements); a tip row (Play build: one optional tip through Google Play, once per account, after which the row says thank you for good; GitHub build: a Ko-fi link). Corner radius, icon brightness, Hide by theme, Button taps and Burn-in protection pages show a Canvas-drawn preview in theme colours. Disabling Kinn in Accessibility stops the service; Android's navigation is never changed.

## Navigation mode

Kinn needs 3-button navigation. With gesture navigation Android still reports a navigation inset (the handle) but no tappable element in it; Kinn then draws nothing, and the app says so and offers *Switch to 3-button navigation* (Pixel: Settings' Navigation mode page, otherwise main Settings). Switching back restores Kinn without restarting.

Force-stopping Kinn (Settings › Apps › Force stop, or `adb shell am start -S`) makes Android disable its accessibility service; it must be re-enabled.

## Buttons

Kinn copies Android's navigation bar: every button Android's bar reports in the window list (Back, Home, Recents, and when Android shows them the keyboard switcher, accessibility and rotate buttons), at Android's position, identified by its view id, with taps forwarded to that button. So swapped Back and Recents, the keyboard switcher and the hide-keyboard Back (Back pointing down while the keyboard is open) follow Android. Icons are Android's own: the launcher's `ic_sysbar_*` and Android's `ic_ime_switcher`, loaded at runtime; Back/Home/Recents fall back to copies bundled from a Pixel 11 Pro (`res/drawable/nav_*.xml`), buttons Kinn doesn't know get a touch area but no icon. The last layout per edge is saved for the next start; before the first reading Kinn uses Back/Home/Recents at 11 % margins.

Presses: Kinn's bar takes touches only while shown; touch areas over its keys span the margins too, so a tap never reaches whatever is underneath, even while Kinn shows on a guess (hint, hide grace). Presses show Android's own press pill (SystemUI's KeyButtonRipple) and are forwarded to Android's own buttons (an accessibility click or long click), so holding Home starts Circle to Search or Assistant with Android's own vibrations. If Android's button isn't found, Back/Home/Recents use Android's global actions (a failure does nothing) and holding Home opens the default assistant (no app can start Circle to Search). Haptics: Kinn ticks on touch-down like Android's buttons (a forwarded click doesn't vibrate them); long presses only vibrate from whoever handles them.

Setting *Button taps*: *Forwards taps* (default, as above) or *Pass through taps*: the bar is untouchable, so every press lands on Android's real buttons and everything they do works, but Kinn shows no press, and a press in the brief moments Kinn shows before Android's bar can reach the app.

## Visibility

- *Hide on the Home screen* (on by default): hides while the default launcher is in front (this includes the recent apps view, which belongs to the launcher).
- *Hide while typing* (off by default): hides while the keyboard is open. While the keyboard is open only this option counts: Kinn shows over the keyboard even on the Home screen, in a hidden app or in the theme it hides in, unless it is on.
- *Hide in selected apps*: hides while any ticked app is in front.
- *Hide by theme*: never (default), in dark theme or in light theme.

The foreground app is the owner of the topmost application window in the window list (picture-in-picture aside), re-read whenever windows change; Kinn reads only that window's package name.

## Behaviour (verified on the Pixel)

- Shown exactly when Android's bar is shown, hidden in immersive apps (portrait and landscape). Kinn catches up from 35 % shown in 80 ms to stay ahead of Android's bar, which it notices 1–3 frames late; when Android's bar has been shown for 250 ms already (leaving the Home screen or a hidden app, the keyboard closing) it slides in calmly over 250 ms from fully hidden, and it slides out over 250 ms after Android's bar is gone; all follow the animator duration scale. Hides wait 120 ms in case Android swaps in a transient bar. Transient bars (swipe up to peek in a fullscreen app, and ~3 s after unlocking into one) are reported as hidden to every app; Kinn sees them in the accessibility window list (Android's nav bar window stays listed) and covers them too, apart from a 2–3 px sliver for 2 frames.
- Portrait: bar covers the native 122 px bar exactly, button positions match the native ones within a few pixels; native buttons are hidden underneath (no duplicates).
- Landscape: follows the native bar to the right (rotation 90°, keys Recents/Home/Back top to bottom) or left edge (270°), including direct 90°↔270° flips.
- Keyboard: lays out above the bar; Kinn's Back turns down like Android's and hides it, and Android's keyboard switcher is copied as a key that forwards to it.
- Hidden while the screen is off and on the lock screen; returns after unlock, after app updates and after the service is re-enabled.

## Limits

- **No space of its own:** Kinn is exactly as thick as Android's bar and relies on it for layout space. Reserving space in immersive apps would need root: overlays can't change other apps' layout, and `cmd overlay fabricate` (to fake a bottom display cutout) answers `must be root to fabricate overlays through the shell` on Android 17; Shizuku has the same shell UID.
- Visibility: Kinn reads the service's own window metrics, which carry the nav bar's real visibility (its overlays sit above the bar and always see it hidden). Re-checked on: a push from an optional invisible 1 px *Display over other apps* window that sits below the bar (instant; "Smoother transitions" in the app), every frame for 1 s after any touch (ACTION_OUTSIDE on Kinn's window, timing only), and window-state/content-change accessibility events (throttled to 50 ms; content is never read). Without the optional permission, an app showing the bar on its own (timer, no touch) is caught ~100 ms late.
- One full-screen window holds the bar, corners and touch areas; it takes touches only over the bar while shown (`setTouchableRegion`, Android 14+), and touches elsewhere arrive as ACTION_OUTSIDE (timing only) to start the per-frame checks; it is added once, never moves, and is kept through hides, screen-off, lock and rotation (removed only when switched off); only its content slides. Re-adding a window makes Android hold it until its current transition ends (Android's bar lingering after unlock), and moving a bar-sized window to the new edge on rotation made Android animate it across the screen. While rotating, Android briefly reports no bar; Kinn then just hides. Cost: ~58 MB graphics memory; no measurable screen/GPU/CPU power difference in a 2-minute scrolling A/B.
- Android's bar window stays in the window list ~200 ms after an app hides the bar; Kinn ignores that for up to 0.5 s, so it hides as fast as the insets report.
- `adb shell screencap` may miss Kinn's overlays while they are on screen; `screenrecord` captures them.
- The corner masks reach above the bar and paint over the two bottom corners of the app (touches pass through).
- Kinn's bar intercepts taps in its rectangle; the corner masks pass touches through. It can cover system surfaces that sit over the nav area.
- Corner radius: by default half the display's bottom-left corner radius; Match system uses all of it (32 dp fallback). While sliding, the radius blends from the screen's own radius to the chosen one.
- Icon brightness *Follow screen brightness*: 20 % + 80 % × √(brightness setting / 255), updated when the setting changes.

## Permissions

- *Kinn* (accessibility, required): draws the bar, presses Android's Back/Home/Recents, and reads the window list (`canRetrieveWindowContent`, needed to see it) to find Android's bar and its buttons, and the package name of the app in front (for Hide in selected apps); it reads no app content or typing. The in-app disclosure lists both. Android's enable dialog is the same generic one for every accessibility service ("View and control screen", "View and perform actions"), whatever the service actually requests.
- *Display over other apps* (optional): an invisible 1 px sensor below Android's bar that is told the instant it shows or hides.

## Build

`tools/build.sh` builds on the VM (`ssh compute`: JDK 25, Android SDK platform 37.2 in ~/android-sdk), puts both flavors' APKs (`kinn-play-debug.apk`: Google Play build with the tip through Google Play Billing; `kinn-github-debug.apk`: GitHub build with the Ko-fi link, no INTERNET permission), `chin-probe-debug.apk` and the instrumentation test `chin-test-debug.apk` (against the github flavor) in `dist/` and always removes its VM folder. Anywhere else with a JDK 17–25 and `ANDROID_HOME` set (platform 37.2): `./gradlew assembleDebug` (or `assemblePlayDebug` / `assembleGithubDebug`). Gradle 9.9.4 (wrapper), AGP 9.5.3 with built-in Kotlin.

Debug builds are signed with `~/.android/debug.keystore` (persistent on this Mac); keep it to install updates over existing installs. Install with `adb install -r dist/kinn-github-debug.apk`; adb installs passed with Play Protect left on (the Play Protect block applies to the browser/Files install path).

## Release signing

Release builds are signed with an upload key that lives only on this Mac, never in the repo. Google Play holds the real app signing key (Play App Signing) and re-signs what you upload; the upload key only proves an upload came from you, and Play support can replace it if it is lost.

1. Create the upload key (asks for a password, then your name and organisation; Enter skips a field, `yes` confirms):

   ```sh
   keytool -genkeypair -v -keystore ~/.android/kinn-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
   ```

   The keystore is PKCS12, so the key has the same password as the keystore.
2. Create `~/.android/kinn-upload.properties` with your password in both password lines, then `chmod 600 ~/.android/kinn-upload.properties ~/.android/kinn-upload.jks`:

   ```properties
   storeFile=kinn-upload.jks
   storePassword=YOUR_PASSWORD
   keyAlias=upload
   keyPassword=YOUR_PASSWORD
   ```

   `storeFile` is relative to the properties file (an absolute path works too).
3. Back up `kinn-upload.jks` and its password together somewhere safe off this Mac, e.g. as a secure note with the file attached in your password manager.
4. `tools/release.sh` builds on the VM and writes `dist/kinn-play-release.aab` (upload this to Play) and `dist/kinn-github-release.apk` (for GitHub releases). It copies the key to the VM only for the build and deletes it afterwards, refuses to run without the key, checks both signatures and prints the upload certificate's SHA-256, which Play Console shows under Test and release, App integrity, once the first bundle is uploaded. `KINN_UPLOAD_PROPERTIES=/path/to/file.properties tools/release.sh` uses another properties file.

The GitHub APK is signed with the upload key, Play's installs with Play's app signing key, so an install from one source can't be updated from the other.

## Probe

`probe/` is a test app that shows and logs (`adb logcat -s KinnProbe`) the insets it receives and draws a red border at its bounds. `adb shell am start -n com.tmrmn.kinn.probe/.Probe --ez immersive true --ez edge true --es cutout shortEdges`.
