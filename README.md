# Soul Launcher

Soul Launcher 0.3.1 is a lightweight Android home screen. Launchable activities appear automatically on the home pages, with no app drawer. The app has no INTERNET permission. App names, usage sorting, icons, folders and widget layout stay on the device. A web search only hands the query to an external browser when there is no local match and the user submits it.

## Using the home screen

- Choose Soul as your default home when Android asks. Usage access is optional. Initial favorites prioritize Phone, Camera, Telegram and WhatsApp, then foreground time over the past 28 days when allowed. The launcher preserves manual changes between launches.
- Hold empty space for settings or hold any tile and open Soul settings. Set 3–6 columns and 4–10 rows in portrait. In landscape the launcher limits visible rows to fit. Adjust icon scale and optionally display names. The four-place dock starts off and reuses existing tiles across pages.
- Hold a tile, then drag. Pause near an edge to insert between tiles or near the center to create an unnamed folder. Pause at a screen edge to change pages. Hold a member inside a folder to move it out. Select several tiles to move them together, group them or sort them.
- Hold the top end corner and drag to resize. The long-press menu also offers sizes such as 2 × 1, 1 × 2 and 2 × 2. Widgets receive the full rounded cell area. Providers control their internal design and allowed sizes.
- Horizontal swipes turn pages before triggering shortcuts. Swipe left from the right edge to go forward by default, or reverse page direction in Gestures. Assign shortcuts in Settings → Gestures. An unassigned horizontal direction does nothing at the edge. Swipe up also supports a shortcut. Android and the target app determine how an existing task resumes.
- Set swipe down to notifications, quick settings or universal search. Two optional split modes open different panels depending on which side the swipe starts on. Opening notifications and quick settings needs the optional Soul panels accessibility service, which requests no window content or accessibility events.
- Home restores saved positions before package discovery completes. A failed or partial scan cannot erase the layout. Only confirmed removals delete an app from its folder or the dock.
- Choose phone wallpaper or a solid theme background. The colors and Lucide icons come from [Soul Keyboard](https://github.com/sul404/Soul-Keyboard/tree/soul-keyboard-0.39). The icon license is in `app/src/main/assets/licenses`.

## Build and verify

Run with JDK 17, Android SDK 35 and the included Gradle 8.9 wrapper.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

On Windows use `gradlew.bat`. [Android APK runs](https://github.com/sul404/Soul-Launcher/actions/workflows/android.yml) include an emulator smoke test in a disposable Android 15 environment. Its test data is synthetic. The workflow checks the home intent, package, version and absence of INTERNET permission. The Soul-Launcher artifact contains the APK and checksum. Android-reports contains test and lint reports.

## Updating

Application ID `com.sul404.soul`, version code **4**, Java namespace `soul.home`. Reuse the same signing key to update in place. Each hosted runner uses a temporary debug key. The Windows build helper uses your local development key. To compare signatures, drag a previous Soul home APK onto **Build-on-Windows.cmd**. The helper requires Python 3, JDK 17 or Android Studio, and Android SDK platform and build tools 35 or newer. It writes to `build/` and does not install anything. Keep signing keys private.
