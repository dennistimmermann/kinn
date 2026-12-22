<p align="center">
  <img src="docs/favicon.svg" width="128" alt="Kinn icon">
</p>

<h1 align="center">Kinn</h1>

<p align="center">
  <b>Give your Pixel a chin.</b><br>
  An Android app that blends the navigation bar into your bezel, so it looks like part of the phone.
</p>

<p align="center">
  <a href="https://dennistimmermann.github.io/kinn/">Website</a> ·
  <a href="https://github.com/dennistimmermann/kinn/releases/latest">Download</a> ·
  <a href="https://github.com/dennistimmermann/kinn/releases">Changelog</a> ·
  <a href="https://github.com/dennistimmermann/kinn/issues">Issues</a>
</p>

<p align="center">
  <img src="docs/share/og.jpg" width="620"
       alt="A drawing of a phone lying flat with Kinn on: a black bar with white Back, Home and Recents keys below the screen, beside the words Kinn allows your Android navigation bar to blend into your bezel, so it looks like part of the phone.">
</p>

Phones used to have a chin below the screen, with the buttons on it. Kinn brings that look back: it
draws a black bar with white Back, Home and Recents buttons exactly over Android's own navigation
bar, with rounded corners above it. Apps keep their space, and when an app goes fullscreen and
Android hides its bar, Kinn hides too.

## Features

- **Exactly over Android's bar**: same size, with Android's own buttons and icons where Android has them, the keyboard switcher included
- **Moves with Android's bar**: slides in and out with it, in portrait and landscape, and Back turns down while the keyboard is open, like Android's
- **Hide it when you like**: on the Home screen, while the keyboard is open, in landscape, in apps you select, or in dark or light theme; or turn it off while Battery Saver is on
- **Your look**: corners at your screen's own radius, half of it, your own or square; white on black, your wallpaper's colours or your own; icon brightness fixed or following the screen
- **Taps work like Android's**: handled by Kinn and passed to Android's own buttons, so holding Home still starts Circle to Search; or handled by Android directly
- **Long press and swipe actions**: lock the screen, take a screenshot, open notifications or Quick Settings, and more, from a long press on Back, Home or Recents or a swipe on the bar
- **Dock**: a row of your pinned or recent apps that slides out of the bar
- **Burn-in protection**: moves the buttons by a few pixels each time the screen turns off, as Samsung does for its own
- **Quick Settings tile, app shortcuts and automation**: turn Kinn on and off without opening it
- **No internet permission**: Kinn can't send anything anywhere; your settings stay on your phone and in Android's own backup

## Install

Download the APK from the [latest release](https://github.com/dennistimmermann/kinn/releases/latest)
and open it on your phone. Android asks you to allow installs from your browser or Files app first.

Kinn needs **Android 14 or later** and works with **3-button** and **gesture navigation**. With gesture
navigation it draws its chin with its own handle and Android's gestures work as usual; Tap handling, Long press, Swipe
and the Dock need 3-button navigation. It is made on a Pixel 11 Pro with Android 17,
and was checked on a Samsung Galaxy S26, a Galaxy A16 and a Nothing Phone (4a) in Firebase Test Lab.

Kinn asks to turn on its **accessibility service**. That is the only way an app can draw over the
navigation bar; Kinn uses the accessibility API for how the bar looks, not to help people with
disabilities. Android then says Kinn can view and control the screen, as it does for every
accessibility service. Kinn uses it to draw its bar, to go Back, Home or to recent apps when you tap, to run the long press
and swipe actions you pick, to open the apps in its Dock, and to read the list of windows on screen:
where Android's bar and its buttons are, and the name of the app in front, for *Hide in selected apps* and *Previous app*.
While the Dock shows your recent apps, it also reads the app names on the cards in Android's Recents,
to notice which apps you close there. Apart from those names, it never reads what apps show or what you type.

That is a property of the code, not something Android enforces: the permission would allow more, and
nothing holds Kinn to it. Read [the code](app/src/main/java/com/tmrmn/kinn/), or don't grant it.

Optional: **Display over other apps** (*Smoother transitions* in Kinn). It places an invisible window
under Android's navigation bar, so Android tells Kinn as soon as an app shows or hides the bar.
Without it, Kinn can be up to 0.2 seconds behind.

Optional: **Usage access** (*Recent apps* in Kinn). With it, the Dock can show the apps you used
last, newest last as in Recents, from Android's usage stats; Kinn reads them on the phone only and keeps nothing.

## Using it

Open Kinn and it walks you through the two navigation modes, its accessibility service and the optional
*Smoother transitions* and *Recent apps* (only with 3-button navigation). Tap *Done*, and Kinn slides in. After that, opening Kinn shows its settings.

| Setting | What it does |
|---|---|
| **Use Kinn** | Turns Kinn on and off, like the Quick Settings tile. Off, Kinn slides away and Android's bar is back as it was. |
| **Appearance › Corner radius** | **Match system**, **Half** (default), **Custom** or **Square**. |
| **Appearance › Colours** | **Default** (white on black), **Wallpaper colours** (in light, dark or the system's mode; they follow your wallpaper) or **Custom** bar and button colours. |
| **Appearance › Icon brightness** | **Follow screen brightness** within a range you set (20 to 80 % by default), or **Fixed** (80 % by default). |
| **Behaviour › Hide Kinn** | **Hide on the Home screen** (on by default, includes recent apps), **Hide while the keyboard is open**, **Hide in landscape**, **Hide in selected apps** and **Hide by theme** (never, in dark theme or in light theme). While the keyboard is open only its own option counts, so Kinn shows above the keyboard even where it would hide otherwise. |
| **Behaviour › Turn off while Battery Saver is on** | Kinn steps aside while Battery Saver is on and comes back when it ends. |
| **Behaviour › Tap handling** | 3-button navigation only. **Handled by Android** (default): taps go straight to Android's own buttons; a tap may hit the wrong target when Android's bar hides before Kinn does. **Handled by Kinn**: Kinn shows the press and passes it to Android's own button, so long presses work as usual, and Long press, Swipe and the Dock work. |
| **Behaviour › Burn-in protection** | Moves Kinn's buttons by a few pixels each time the screen turns off, by an offset you set, up to Samsung's own. On by default on Samsung phones, off on others. |
| **Gestures › Long press** | Off by default. Pick an action for a long press on Back, Home and Recents: Android's own (System action), Lock screen, Screenshot, Notifications, Quick Settings, Power menu, Split screen, Play / pause, Assistant, Previous app or Dock. |
| **Gestures › Swipe** | Off by default. The same actions for a swipe up, left or right on Kinn's bar (Nothing by default; up is set to Dock, which does nothing until the Dock is on). |
| **Extras › Dock** | Off by default. A row of apps that slides out of the bar with the swipe or long press you set to Dock: **Pinned apps** (up to 6; drag to reorder, drop on Remove, tap a free spot to add one) or **Recent apps** (needs Usage access), **above** or **below the buttons**. |
| **Permissions** | Each permission, what Kinn uses it for, and a way to Android's settings. |

Tap the version in *About Kinn* five times to see the welcome animation again.

### What it can't do

- **No space of its own.** Kinn is exactly as tall as Android's bar and uses the space Android keeps
  for it. In a fullscreen app there is none, so Kinn hides. Keeping space there would need root.
- **Sometimes a moment late.** Kinn sees Android's bar change a frame or two after it happens, so a
  sliver of Android's bar can flash, for example when you swipe up to peek in a fullscreen game.
- **The corners sit on the app.** They paint over the app's two bottom corners; taps pass through
  them.
- **Force-stopping Kinn** makes Android turn off its accessibility service; turn it on again in Kinn.

### Automation

Kinn can be switched on and off from automation apps, the same way as *Use Kinn* and the Quick Settings tile:

- **App shortcuts**: hold Kinn's icon for *Turn on* and *Turn off*; launchers and assistants that open app shortcuts can use them too.
- **Broadcasts**: actions `com.tmrmn.kinn.action.ON`, `com.tmrmn.kinn.action.OFF` and `com.tmrmn.kinn.action.TOGGLE`, sent to package `com.tmrmn.kinn` (Android delivers them to apps only with the package set). In Tasker: *System › Send Intent*, Action `com.tmrmn.kinn.action.TOGGLE`, Package `com.tmrmn.kinn`, Target *Broadcast Receiver*. From a computer: `adb shell am broadcast -a com.tmrmn.kinn.action.TOGGLE -p com.tmrmn.kinn`.

## Building

Requires JDK 17–25 and the Android SDK with platform 37.2.

```sh
git clone https://github.com/dennistimmermann/kinn.git
cd kinn
./gradlew assembleGithubDebug
```

An `AccessibilityService` adds one full-screen accessibility overlay window, touchable only over the
bar, and slides the bar and corners within it. Whether Android's bar is shown comes from the
service's own window metrics, re-read on accessibility events, for a second after every touch, and
on a push from the optional overlay window; the window list adds the moments Android's bar shows
without telling apps. Kinn's buttons are copied from Android's navigation bar window: its clickable
children, by view id and position, with Android's own icons, and a tap is an accessibility click on
Android's button. The details are in [ARCHITECTURE.md](ARCHITECTURE.md).

There are two flavors, the same app apart from the tip row: `play` with a tip through Google Play
Billing, `github` with a link to Ko-fi. `tools/release.sh` builds the signed Google Play bundle and
GitHub APK; `tools/build.sh` builds both flavors' debug APKs. Both scripts build on a remote machine over ssh (details in
[ARCHITECTURE.md](ARCHITECTURE.md), Build).

## Support

Bugs and requests go to [Issues](https://github.com/dennistimmermann/kinn/issues).

Kinn is free and stays free. If it stays on your phone, you can leave a tip on
[Ko-fi](https://ko-fi.com/tmrmn) or sponsor me on
[GitHub](https://github.com/sponsors/dennistimmermann).

## Credits

Icons are [Material Symbols](https://fonts.google.com/icons) by Google (Apache 2.0), the fallback
navigation icons come from the Android Open Source Project (Apache 2.0), and the wordmark is set in
[Unbounded](https://github.com/googlefonts/unbounded) (SIL Open Font License 1.1). Details in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

[MIT](LICENSE) © 2026 Dennis Timmermann
