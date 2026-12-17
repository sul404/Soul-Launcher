# Soul Launcher

Android home screen rebuilt from the requested behavior. The project does not contain the original APK, a recovered signing key, or private usage data.

## Build on Windows

For a build using the package ID from your old APK, drag **Soul-Launcher-v0.1.0-debug.apk** onto **Build-on-Windows.cmd** after extracting the project. This path uses Python 3, Android Studio's bundled JDK or JAVA_HOME, and an installed Android SDK with platform 35 and build-tools 35 or newer. It checks for a HOME activity and reads the old package ID, version code and signing certificate using the SDK. It writes the result under **build/** and does not install it. Run it in a fresh directory.

For a standard Gradle build, open the extracted folder in Android Studio or run the following with JDK 17.

```
gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

On Linux or macOS, use `sh gradlew` in place of `gradlew.bat`. The Gradle output is **app/build/outputs/apk/debug/app-debug.apk**. The included GitHub Actions job runs on main or by manual dispatch and stores an APK and test reports as workflow artifacts.

## App identity

The default Gradle application ID **com.soul.launcher** and version code **2** are provisional. Pass `-PsoulAppId=YOUR_ID -PsoulVersionCode=YOUR_CODE` to Gradle if you know the original values. The local build helper reads them automatically when given an APK. It never reads a private key from the APK. Android updates require matching signing credentials and package ID, plus a suitable version code. Hosted test builds use the runner's temporary debug key. They may not update a previous build. Keep your original signing key private and retain your existing installation until compatibility is verified.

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

## Publish from a Windows computer

Extract the original archive, then run **Publish-Soul.cmd** in its top directory. It needs Git for Windows. It checks that the public destination sul404/Soul-Launcher has no existing branches or tags, asks before publishing and stages the 39 project files by name in an isolated Git directory under the system temp folder. It never force-pushes. A successful push opens GitHub Actions so you can inspect the build. The helper itself is excluded from the published commit.
