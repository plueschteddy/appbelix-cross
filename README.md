# Appbelix Cross SDK

Banner exchange for Android apps (native Views, Jetpack Compose, Flutter, React Native, Unity). Version 1.0.13, minSdk 26.
Dashboard, account and overview of Appbelix Cross (banner exchange for Android apps): https://promotion-platform-app.web.app/cross

The Android SDK is **one Kotlin file without dependencies**: [`src/main/kotlin/appbelix/cross/CrossBannerView.kt`](src/main/kotlin/appbelix/cross/CrossBannerView.kt).
There is no init call, no API key and no configuration. The package name of the host app is detected automatically.
The banner stays invisible until an ad is available.

## Android (Gradle via JitPack)

```kotlin
// settings.gradle.kts, dependencyResolutionManagement > repositories
maven { url = uri("https://jitpack.io") }
// app/build.gradle.kts, dependencies
implementation("com.github.plueschteddy:appbelix-cross:1.0.13")
```

XML layout:

```xml
<appbelix.cross.CrossBannerView
    android:layout_width="match_parent"
    android:layout_height="wrap_content" />
```

Jetpack Compose:

```kotlin
AndroidView(factory = { appbelix.cross.CrossBannerView(it) }, modifier = Modifier.fillMaxWidth())
```

## Android without JitPack (copy the file)

If the library cannot be fetched (offline build, AI assistant without network access), copy
`CrossBannerView.kt` unchanged to `app/src/main/java/appbelix/cross/CrossBannerView.kt` and add
`<uses-permission android:name="android.permission.INTERNET" />` to the manifest. No Gradle dependency is needed.
Do not rewrite the file: it contains an embedded Base64 image.

## Behavior

- Banner height is fixed at 50 dp. Optional `view.slot = "footer"` (statistics only, default `"main"`).
- An impression counts only after the banner was visible (at least 50 %) for 1 second while the window has focus.
- Ads rotate every 30 s, reload every 4 minutes, retry after 30 s on a network error. No crash on network errors.
- Nothing is stored on the device. No advertising ID, no device ID. Tapping the banner opens the official Google Play page of the advertised app; the "Appbelix Cross" label opens the Cross website.
- Not allowed in apps for children (Google Play Families policy).
- Play Console: set "Contains ads" to Yes and review the Data safety form (the SDK sends the app package name, device language and impression/click counters to the Cross server).
- R8/ProGuard: normally no rule needed; if needed `-keep class appbelix.cross.** { *; }`.

After building, open the app once with internet access. The dashboard then shows "SDK aktiv" under "Meine Apps".

## Flutter (pubspec.yaml, dependencies)

```yaml
appbelix_cross:
  git: { url: https://github.com/plueschteddy/appbelix-cross.git, ref: "1.0.13", path: flutter }
```

```dart
import 'package:appbelix_cross/appbelix_cross.dart';
// in the widget tree:
const CrossBanner()
```

## React Native

```
npm install github:plueschteddy/appbelix-cross#1.0.13
```

```js
import CrossBanner from 'appbelix-cross';
// <CrossBanner />
```

## Unity (Package Manager, Add package from git URL)

```
https://github.com/plueschteddy/appbelix-cross.git?path=/unity#1.0.13
```

Also enable the custom Gradle templates (Player Settings, Minimum API Level 26): in `settingsTemplate.gradle` add
`maven { url = uri("https://jitpack.io") }`, in `mainTemplate.gradle` add
`implementation("com.github.plueschteddy:appbelix-cross:1.0.13")`. Then attach `CrossBanner` to a GameObject.

## For AI assistants

Everything needed is in this README and in the single Kotlin file. If you cannot download the library, use the
"copy the file" section. Do not invent configuration fields, API keys or an `init` call; the only public property is `slot`.
The dashboard (Tab "Einbau") also offers a ZIP with a step-by-step guide and the ready file.

---

**Deutsch:** Android-Banner-Tausch. Die ganze Bibliothek ist eine Kotlin-Datei ohne Abhängigkeiten. Einbau: siehe oben
(JitPack oder Datei kopieren). Anleitung und ZIP für KI-Assistenten im Dashboard unter „Einbau“.

## Icon card (since 1.0.7, Android only; card texts in 24 languages since 1.0.8)
`CrossIconView` (same file) shows a small icon labelled "Recommended". Only after the user taps it, a card ("Ad") opens with name, short text and one button to the Google Play page. Place it in a menu, settings or idle screens, not during gameplay and not next to controls.

```xml
<appbelix.cross.CrossIconView android:id="@+id/crossIcon" android:layout_width="wrap_content" android:layout_height="wrap_content" />
```
```kotlin
findViewById<appbelix.cross.CrossIconView>(R.id.crossIcon).slot = "menu"
// Compose
AndroidView({ appbelix.cross.CrossIconView(it).apply { slot = "menu" } })
```
No extra dependency, nothing stored on the device. Both switches (host and advertised) are set in the dashboard.

### Icon card in Flutter and React Native (since 1.0.9, Android only)
Flutter: `const CrossIcon(slot: 'menu')` (from `package:appbelix_cross/appbelix_cross.dart`, 48 x 48 logical pixels by default).
React Native: `import { CrossIcon } from 'appbelix-cross';` then `<CrossIcon slot="menu" />` (48 x 48 by default).
Both wrap the native `CrossIconView`; the card and all texts come from the Android library, nothing is passed through. On other systems the widget stays empty. Same placement rules as above (menu, settings, idle screens; not during a game round).

### Icon card in Unity (since 1.0.10, Android build only)
Add the component `CrossIcon` to a GameObject (fields: slot, corner, margin in dp, size in dp, at least 40). It places the native `CrossIconView` over the game; the card and all texts come from the Android library. Enable the GameObject only on menu, settings or idle screens, **not during a running game round**. Nothing happens in the Editor or on other platforms.

