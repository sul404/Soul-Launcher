# Soul Launcher

Android home screen rebuilt from the requested behavior. The project does not contain the original APK, a recovered signing key, or private usage data.

## Build on Windows

To compare signing certificates, drag **Soul-Launcher-v0.1.0-debug.apk** onto **Build-on-Windows.cmd** after extracting the project. You can also run the script without an APK. This path uses Python 3, Android Studio's bundled JDK or JAVA_HOME, and an installed Android SDK with platform 35 and build-tools 35 or newer. When given a previous build, it checks for a HOME activity and reads the package ID, version code and signing certificate using the SDK. It writes the result under **build/** and does not install it. Run it in a fresh directory.

For a standard Gradle build, open the extracted folder in Android Studio or run the following with JDK 17.

```
gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

On Linux or macOS, use `sh gradlew` in place of `gradlew.bat`. The Gradle output is **app/build/outputs/apk/debug/app-debug.apk**. The included GitHub Actions job runs on main or by manual dispatch and stores an APK and test reports as workflow artifacts.

## App identity

Version **0.2.0** uses application ID **com.sul404.soul** from the original 0.1.0 APK and raises the version code from **1** to **2**. Both Gradle and the Windows build helper use this ID. The Java namespace is `soul.home`.

Android requires matching signing credentials for an in-place update. Compare the certificate with the installed version before updating. A different certificate prevents the update even when the package ID matches. Keep the current installation and its data intact until you verify compatibility. GitHub Actions uses a temporary debug certificate for each runner. For repeatable local test updates, keep using the same local keystore and keep it private.

## Home

- Choose Soul as your default home on first open. Long press empty space to open settings, or hold a tile and select Soul settings.
- The bottom row prioritizes Phone, Camera, Telegram and WhatsApp when present. Grant usage access in Settings to re-sort individual apps by the last 28 days. No automatic reordering after customization.
- Swipe horizontally through adjacent pages. An additional swipe at the boundary uses the app assigned to that physical direction. Swipe up for a third shortcut. App restoration follows the target app and Android's task behavior.
- Swipe down for local app search. Submit a query with no matches to send it to the web browser. The alternative opens Quick Settings or notifications depending on the starting side. It requires enabling the optional Soul panels accessibility service. The service does not request window content or process accessibility events.
- Hold a tile, then move it. Hold near a tile edge for insertion, over its center for a folder, or at the screen edge to change pages. Long press an app inside a folder to move it out. A one-app folder collapses.
- Hold the upper end corner and drag to resize, or use the width and height controls after a long press. Third-party widget resize limits are respected. Widgets can be added through the settings list grouped by provider app.
- The settings palette and Lucide vectors are from [Soul Keyboard](https://github.com/sul404/Soul-Keyboard/tree/soul-keyboard-0.39). The Lucide notice is in app/src/main/assets/licenses. Gradle wrapper version 8.9 is included under its own license.

## Before installing as default

Run the unit tests and verify app launching, widget binding/configuration, resizing, drag cancellation, screen rotation, both languages, package changes, and system-panel behavior on a test device. This is development source, not a verified production release.

## Build reports

Open [Android APK runs](https://github.com/sul404/Soul-Launcher/actions/workflows/android.yml) and select a run. The Soul-Launcher artifact contains the APK and checksum. Android-reports contains the available test and lint reports.
