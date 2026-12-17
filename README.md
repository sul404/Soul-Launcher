# Soul Launcher 0.4.0

Soul is an Android home screen with automatic app discovery, a bottom-up grid, optional dock and widgets. The application ID is `com.sul404.soul`, the Android namespace is `soul.home` and the version code is **10**. The minimum Android API is 24.

## Using Soul

- Choose Soul as your default home when prompted. You can skip usage access. The initial order prioritizes phone, camera, Telegram and WhatsApp, followed by foreground time over 28 days when allowed. Manual changes persist between launches.
- Tap the Soul Launcher app icon to open full-screen settings. Holding empty space also opens settings. The home activity requests portrait orientation. Pressing Home again on an already visible desktop keeps the current page without replaying its transition.
- In **Grid & icons**, choose 3–6 columns, 4–10 rows, icon scale, app labels, a four-place dock, drag lock and reduced motion. Scale only changes artwork. Every application and folder takes one cell, including those saved by earlier versions. Drag lock prevents long-press editing on the desktop. Explicit selection and organization in settings remain available.
- Hold an icon and release for options. Drop it on an empty cell to keep it there. The outline marks the exact footprint, including for widgets. Drag near another icon's edge to insert, or pause at its center to group. Open a folder to see just its apps. Press Back or tap outside to dismiss it. Hold a folder to rename or split it. Hold an app inside to move it out. Hold near a screen edge while dragging to turn pages. Multi-selection supports grouping, moving and alphabetical sorting.
- Widgets can span multiple cells. Hold a widget to show its controls. Drag the arc at the top end to resize it, or tap the circled × to remove it without leaving Home. The provider determines the allowed axes, minimum and maximum dimensions, and content. The launcher retains the same widget ID when moving or resizing it.
- Swipe horizontally to turn pages. The pages share a single scrolling container and keep their icon views when you move away. Direction can be reversed. At the boundary, a swipe only launches an assigned shortcut. Swipe up also requires an assignment. Choose **Gestures** to assign or clear an app. Down can do nothing, search, open notifications or quick settings, or split the two panels by starting side. A swipe never opens shortcut setup.
- On the main settings screen, undo the last compatible arrangement change. Undo expires if the set of apps or widget IDs changes. Removing a widget releases its ID and is not undoable.
- Wallpaper and six color themes are available. The palette and Lucide icons come from [Soul Keyboard](https://github.com/sul404/Soul-Keyboard/tree/soul-keyboard-0.39). The icon license is under `app/src/main/assets/licenses`.

## Storage and privacy

The launcher reads existing `soul.home.v2` preferences. Optional layout fields store the folder name and position (page, logical column, row from the bottom). Older rows are placed automatically, filling gaps around widgets. A second snapshot in the same preferences file helps recover malformed layout data. This does not protect against clearing application data or uninstalling. Widget IDs and personal app labels remain local. Android backup is disabled.

The application requests no INTERNET permission. Search ranks exact names, prefixes, substrings and package names. With no local match, submitting a query opens an external browser. The optional accessibility service only opens system panels, with no window-content access or gesture injection.

## Project structure

| Area | Main classes |
| --- | --- |
| Activity lifecycle, HOME dispatch and recovery | Home |
| Profile-aware discovery, removal checks, cached icons and search | AppCatalog, AppEntry, RemovalGuard, Artwork, AppPicker |
| Packing, coordinates and pointer lookup | Layout, GridPlacement, GridMetrics, CellIndex |
| Page scrolling, gestures and reversible edits | Board, BoardInput, DragEdit |
| Icons, folders and multi-selection | TileRenderer, TileActions |
| Widget binding, size negotiation and provider views | WidgetController, WidgetHost |
| Layout validation, backup and undo | WorkspaceCodec, WorkspaceStore |
| Theme, settings navigation and system panels | HomeUi, SettingsUi, Panels |

## Build and verify

Use JDK 17 and Android SDK platform 35 with Build Tools 35. The included Gradle 8.9 wrapper needs network access for the initial dependency download.

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

On Windows, run **Verify-on-Windows.cmd** for those Gradle tasks. The debug APK goes to `app/build/outputs/apk/debug/app-debug.apk`. For a local build with installed Android tools and Python 3, use **Build-on-Windows.cmd**. This path skips Gradle, lint and the tests. It writes to `build/` and does not install anything. Drag an earlier Soul APK onto the helper to compare the package, version and signing certificate.

Keep the same signing key to update an existing installation in place. Keep keys private. Hosted CI uses a temporary debug key. A certificate mismatch prevents an in-place update.

**Publish-Soul.cmd** is optional. It checks the original upstream revision, stages the project files in a temporary Git checkout and asks before pushing to the public main branch. It stops if main has changed. Use a fresh extraction and review the staged changes before confirming. Local builds do not require publishing.

The [Android workflow](https://github.com/sul404/Soul-Launcher/actions/workflows/android.yml) includes unit tests, lint, APK and certificate checks, and an Android 15 emulator job. Check the final job status even when an APK artifact exists. The instrumentation uses synthetic layout data and a test widget host. Run it only on a disposable emulator. A real provider should also be checked for binding, resizing, pressing Done, locking and unlocking, and returning through Home.
