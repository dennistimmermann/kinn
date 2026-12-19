# Chin 0.1.0

A standalone navigation overlay for Android 12 and later. Built against Android 16 (API 36). Intended for a Pixel using three-button navigation. The included project has no network permission, analytics, screen-reading capability or gesture injection. Only enable Accessibility if you trust the installed build.

## Try it

1. Keep Android's native three-button navigation on. Install the APK and open Chin.
2. Check the preview. Use Open Accessibility settings and enable Chin. Return to the app to adjust the appearance.
3. Tap the triangle, circle and square for Back, Home and Recents. Hold the square to remove both layers for 15 seconds. If an action fails, the same pause is requested.
4. Switch off Show navigation bar to remove the overlay. Disable Chin in Accessibility to stop the service completely. Android navigation has not been disabled or changed.

## What to check on a Pixel

- Compare the preview against the bar on the home screen and in a white app. Check for duplicate buttons. If needed, turn off automatic height and adjust manually.
- Check keyboard dismissal and the app drawer. The native keyboard picker and long-press Home shortcuts can be covered.
- Rotate during fullscreen video. The overlay follows the native bar when Android moves it to a side edge, stacking the buttons in the same order. Check that long-pressing Recents reveals the player controls.
- Lock, unlock and reboot. Confirm the overlay is hidden when locked and can reconnect after unlock.

## Constraints

The black bar is opaque and intercepts taps in its rectangle. Corner masks pass touches through. Android still determines app layout, window stacking and where system buttons appear. Chin cannot reserve additional space, stop edge-to-edge content or guarantee visibility on every system surface. It tries to match a bottom navigation inset of 36–80 dp and otherwise uses the manual height. Radius uses the bottom-left display corner for both sides, falling back to 32 dp. The connected indicator reports service state, not pixel visibility.

## Build from source

Use JDK 17, Android SDK 36 and Gradle 8.11.1. From this directory run `gradle :app:assembleDebug`. No Gradle wrapper or signing keys are bundled. The resulting app is in app/build/outputs/apk/debug. Uninstall the prototype before installing a differently signed build. Use your own persistent signing key for future updates.

The prototype APK was assembled with Kotlin 2.1.20 and Android Build Tools 36.0.0 directly (AAPT2, D8, zipalign and apksigner). The Gradle configuration is supplied for development and was not run here. Signature, alignment and package contents were checked. No physical device or emulator test was performed.
