# Appbelix Cross SDK
Banner-Tausch für Android-Apps. Alle Varianten brauchen minSdk 26.

## Android
    // settings.gradle.kts, repositories
    maven { url = uri("https://jitpack.io") }
    // app/build.gradle.kts
    implementation("com.github.plueschteddy:appbelix-cross:1.0.3")
    // Layout: <appbelix.cross.CrossBannerView android:layout_width="match_parent" android:layout_height="wrap_content" />

## Flutter (pubspec.yaml, dependencies)
    appbelix_cross:
      git: { url: https://github.com/plueschteddy/appbelix-cross.git, ref: "1.0.3", path: flutter }
Dann `CrossBanner()` verwenden (import 'package:appbelix_cross/appbelix_cross.dart').

## React Native
    npm install github:plueschteddy/appbelix-cross#1.0.3
Dann `import CrossBanner from 'appbelix-cross';` und `<CrossBanner />`.

## Unity (Package Manager, Add package from git URL)
    https://github.com/plueschteddy/appbelix-cross.git?path=/unity#1.0.3
Zusätzlich die Custom Gradle Templates aktivieren: in settingsTemplate.gradle `maven { url = uri("https://jitpack.io") }`, in mainTemplate.gradle `implementation("com.github.plueschteddy:appbelix-cross:1.0.3")`. Danach CrossBanner an ein GameObject hängen.
