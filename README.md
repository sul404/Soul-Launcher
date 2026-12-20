# Soul Launcher 0.5.1

Soul is an Android home screen with automatic app discovery, a bottom-up grid, optional dock and widgets. The application ID is `com.sul404.soul`, the Android namespace is `soul.home` and the version code is **15**. The minimum Android API is 24.

## Using Soul

- Choose Soul as your default home when prompted. You can skip usage access. The initial order prioritizes phone, camera, Telegram and WhatsApp, followed by foreground time over 28 days when allowed. Manual changes persist between launches.
- Tap the Soul Launcher app icon to open full-screen settings. Holding empty space also opens settings. The home activity requests portrait orientation. Pressing Home again on an already visible desktop keeps the current page without replaying its transition.
- Tap **Edit grid** on the live layout preview to open **Grid & icons**. There, choose 3–6 columns, 4–10 rows, icon scale, app labels, a four-place dock and drag lock. Scale only changes artwork. Every application and folder takes one cell, including those saved by earlier versions. Drag lock prevents moving tiles while leaving app information available. Explicit selection and organization in settings remain available.
- Hold an app until the haptic tick. The action menu appears while the finger is still down. Release to use it, or move the same finger to drag without another press. Long-press a search result for the same actions or to reveal its location. Drop it on an empty cell to keep it there. The outline marks the exact footprint, including for widgets. Drag near another icon's edge to insert, or pause at its center to group. Opening a folder expands a translucent card from its tile. The desktop dims, with blur on supported Android 12+ hardware. Reduced motion skips the transition and uses dimming alone. Press Back or tap outside to dismiss it. Hold a folder to rename or split it. Hold an app inside for its actions, including moving it out. Hold near a screen edge while dragging to turn pages. Multi-selection supports grouping, moving and alphabetical sorting.
- Widgets can span multiple cells. Hold a widget to show its controls. Drag the arc at the top end to resize it, or tap the circled × to remove it without leaving Home. The provider determines the allowed axes, minimum and maximum dimensions, and content. The launcher retains the same widget ID when moving or resizing it.
- Swipe horizontally to turn pages. The pages share a single scrolling container and keep their icon views when you move away. Direction can be reversed. At the boundary, a swipe only launches an assigned shortcut. Swipe up also requires an assignment. Choose **Gestures** to assign or clear an app. Down can do nothing, search, open notifications or quick settings, or split the two panels by starting side. A swipe never opens shortcut setup.
- On the main settings screen, undo the last compatible arrangement change. Undo expires if the set of apps or widget IDs changes. Removing a widget releases its ID and is not undoable.
- Wallpaper and six color themes are available. The palette and Lucide icons come from [Soul Keyboard](https://github.com/sul404/Soul-Keyboard/tree/soul-keyboard-0.39). The icon license is under `app/src/main/assets/licenses`.

## Component and Home recovery in 0.5.1

Soul keeps profile and package identity separate from the name users see. If a launcher component is replaced, the existing tile, folder membership, dock, gesture targets, search aliases, favorites and saved positions move to the new component. Multiple launcher activities in one package require an unambiguous match. A failed launch rechecks the current launcher activities for the same package and profile before retrying. The launcher never searches other profiles or opens an unrelated app by its label.

A returning desktop reconciles its selected page with the scroll offset and attached views before drawing, including returns without a resize. A live swipe keeps control of the viewport. The Android 15 workflow checks one HOME press per return, and uses an isolated test APK that changes both its launcher label and icon while Soul is running and after process death.

## Optional controls in 0.5.0

- **Motion & touch** sets the pace of page, folder, reorder and settings animations. Swipe velocity and distance determine the remaining glide. Short flicks can change pages, while opening a shortcut at an edge requires a longer stroke. Press feedback, faster or slower holds, haptics and reduced motion are independent. The high refresh option asks Android for the highest same-resolution rate during interaction, releases it at idle or stop, and skips the request in battery saver.
- **Home details** controls wallpaper dimming, grayscale icons, optional rounded or circular frames, transparent dock, dots or page numbers, folder columns, folder blur and widget corners. None of these changes the saved positions.
- **Gestures** can keep the last page when returning from another app. Double-tapping empty space can open search, settings or a system panel. It starts unassigned.
- **Search & shortcuts** controls keyboard focus, optional app-published shortcuts on Android 7.1+, local-only search and the external search provider. Hold a personal app and choose **Customize search** to pin it or add an alias. Pinned results break ties within a match level. A confirmed uninstall clears the corresponding pin and alias.
- **Save & restore layout** keeps a manual checkpoint in the app's private preferences. Restoring preserves the current inventory and grid dimensions. Widgets removed since saving stay removed. New apps remain available. Undo is available for a compatible restore. This checkpoint is local and disappears if app data is cleared.

On stop, Soul cancels package discovery, suspends unfinished icon requests and removes pending widget updates. Attached images stay in place. Returning resumes unfinished requests and pending package changes. Provider listings and app shortcuts are fetched off the UI thread and discarded when leaving their panel. No keep-alive service is required.

The interaction design draws on [Launcher3 paging](https://android.googlesource.com/platform/packages/apps/Launcher3/+/master/src/com/android/launcher3/PagedView.java), [Lawnchair layout backups](https://github.com/LawnchairLauncher/docs/blob/main/help/core-features/backup-restore-and-reset.md) and [Kvaesitso search](https://github.com/MM2-0/Kvaesitso). The implementation uses the Android SDK directly.

## Drag behavior

- An empty destination moves the held tile alone. Insertion at an edge waits 145 ms to preview the shortest shift along the logical row order. An early release still inserts. Only affected neighbors move and other widgets keep their anchors.
- On an icon center, releasing before 380 ms places the app there. Waiting for the folder highlight and releasing groups the icons. Cancel discards the preview. A full destination page uses the vacated source slot for one displaced app.
- Widget drops honor the cell grabbed inside their rectangle. They prefer free space and can move covered apps into available cells. Other widgets cannot be overwritten.
- Only Android can confirm uninstall. System apps, Soul itself, and restricted profiles do not receive a direct uninstall action. Work-profile details use the original user handle. The layout stays intact if you cancel.

## Storage and privacy

The launcher reads existing `soul.home.v2` preferences. Optional layout fields store the folder name and position (page, logical column, row from the bottom). Empty pages are removed from saved and displayed page numbers while gaps inside a page stay in place. The dock cannot hold an empty page open. Older rows are placed automatically, filling gaps around widgets. A second snapshot in the same preferences file helps recover malformed layout data. This does not protect against clearing application data or uninstalling. Widget IDs and personal app labels remain local. Android backup is disabled.

Personal icons are cached locally by component and user. A 16 MiB memory cache survives activity recreation. The private disk cache is pruned periodically against a 32 MiB budget. Work-profile icons stay out of both shared caches. After process death, the visible page and dock get priority. A restored window can defer its first draw for up to 400 ms if icons are still loading. The launcher checks package update times in the background and keeps existing pixels attached during refresh. Android can evict the disk cache. Clearing it does not affect the grid.

The application requests no INTERNET permission. Search ranks exact names, prefixes, substrings and package names. With web fallback enabled and no local match, submitting a query opens the selected search engine in an external browser. The optional accessibility service only opens system panels, with no window-content access or gesture injection.

## Project structure

| Area | Main classes |
| --- | --- |
| Activity lifecycle, HOME dispatch and recovery | Home |
| Profile-aware discovery, removal checks, cached icons and search | AppCatalog, AppEntry, LaunchIds, LaunchResolver, RemovalGuard, Artwork, IconStore, AppPicker, QuickActions |
| Packing, coordinates and pointer lookup | Layout, GridPlacement, GridMetrics, CellIndex |
| Page scrolling, gestures and reversible edits | Board, BoardInput, DragEdit, DropPlan, DropPreview |
| Icons, folders and multi-selection | TileRenderer, TileActions, AppActions, FolderDialog |
| Widget binding, size negotiation and provider views | WidgetController, WidgetHost |
| Layout validation, backup and undo | WorkspaceCodec, WorkspaceStore |
| Theme, settings navigation and system panels | HomeUi, SettingsUi, PreferencesUi, GridPreview, PanelTasks, Panels |
| Gesture thresholds, pacing and refresh preferences | MotionPolicy, Motion |

## Build and verify

Use JDK 17 and Android SDK platform 35 with Build Tools 35. The included Gradle 8.9 wrapper needs network access for the initial dependency download.

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

On Windows, run **Verify-on-Windows.cmd** for those Gradle tasks. The debug APK goes to `app/build/outputs/apk/debug/app-debug.apk`. For a local build with installed Android tools and Python 3, use **Build-on-Windows.cmd**. This path skips Gradle, lint and the tests. It writes to `build/` and does not install anything. Drag an earlier Soul APK onto the helper to compare the package, version and signing certificate.

Keep the same signing key to update an existing installation in place. Keep keys private. Hosted CI uses a temporary debug key. A certificate mismatch prevents an in-place update.

**Publish-Soul.cmd** is optional. It checks the original upstream revision, stages the project files in a temporary Git checkout and asks before pushing to the public main branch. It stops if main has changed. Use a fresh extraction and review the staged changes before confirming. Local builds do not require publishing.

The [Android workflow](https://github.com/sul404/Soul-Launcher/actions/workflows/android.yml) includes unit tests, lint, APK and certificate checks, and an Android 15 emulator job. Check the final job status even when an APK artifact exists. The instrumentation uses synthetic layout data, a test-only menu probe and a test widget host. A second instrumentation process checks the first drawn page, disk reads, memory eviction and repeated HOME delivery. The release test compares sampled screen pixels inside app tiles during system HOME presses. The UI test opens the system details and uninstall dialogs for that probe and cancels removal. Run it only on a disposable emulator. A real provider should also be checked for binding, resizing, pressing Done, locking and unlocking, and returning through Home.
#   S o u l - L a u n c h e r  
 