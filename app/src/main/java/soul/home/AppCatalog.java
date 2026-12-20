package soul.home;

import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.UserHandle;
import android.os.UserManager;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import soul.home.Layout.Tile;

import static soul.home.Layout.rank;
import static soul.home.Layout.reconcile;
import static soul.home.Layout.seedDock;

/** Serial package discovery and main-thread reconciliation with the live layout. */
final class AppCatalog {
    private final Home home;
    final LauncherApps launcher;
    final LaunchResolver resolver;
    private final Map<String,String> redirects = new java.util.HashMap<>();
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final Set<String> changedPackages = new HashSet<>();
    private java.util.concurrent.Future<?> scan;
    int epoch, failures;
    private final RemovalGuard removals = new RemovalGuard();
    private final Set<String> inFlight = new HashSet<>();
    private int revision, scanRevision;

    void suspend() {
        epoch++;
        resolver.cancel();
        if (scan != null) scan.cancel(true);
        scan = null;
        if (loading) {
            changedPackages.addAll(inFlight);
            inFlight.clear();
            dirty = true;
            loading = false;
        }
        if (removals.needsRetry()) dirty = true;
        removals.reset();
        home.handler.removeCallbacks(refresh);
    }

    boolean dirty = true, loading, sortRequested, listening, registered, refreshWaiting, loaded;

    AppCatalog(Home home) {
        this.home = home;
        launcher = home.getSystemService(LauncherApps.class);
        resolver = new LaunchResolver(home, launcher);
    }

    final LauncherApps.Callback changesCallback = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String pkg, UserHandle user) {
            changed(pkg);
        }
        @Override public void onPackageAdded(String pkg, UserHandle user) {
            changed(pkg);
        }
        @Override public void onPackageChanged(String pkg, UserHandle user) {
            changed(pkg);
        }
        @Override public void onPackagesAvailable(String[] names, UserHandle user, boolean replacing) {
            changed(names);
        }
        @Override public void onPackagesUnavailable(String[] names, UserHandle user, boolean replacing) {
            if (!replacing) changed(names);
        }
    };
    final Runnable refresh = this::refreshNow;

    private void refreshNow() {
        if (home.active && !home.isDestroyed()) reload(false);
    }

    void changed(String... names) {
        revision++;
        Collections.addAll(changedPackages, names);
        dirty = true;
        home.handler.removeCallbacks(refresh);
        if (home.active) home.handler.postDelayed(refresh, 280);
    }

    final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false) && Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction())) return;
            if (i.getData() != null) changed(i.getData().getSchemeSpecificPart());
        }
    };

    boolean access() {
        AppOpsManager ops = home.getSystemService(AppOpsManager.class);
        try {
            return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), home.getPackageName()) == AppOpsManager.MODE_ALLOWED;
        }
        catch (RuntimeException ex) {
            return false;
        }
    }

    Map<String, UsageStats> stats() {
        if (!access()) return Collections.emptyMap();
        try {
            long now = System.currentTimeMillis();
            Map<String, UsageStats> m = home.getSystemService(UsageStatsManager.class).queryAndAggregateUsageStats(now - 28L * 86400000L, now);
            if (m != null) return m;
        } catch (RuntimeException ignored) {}
        return Collections.emptyMap();
    }

    static final class Scan {
        final LinkedHashMap<String, AppEntry> found = new LinkedHashMap<>();
        final Set<String> removed = new HashSet<>();
        final Map<String,String> targets = new java.util.HashMap<>();
        final Set<Long> paused = new HashSet<>();
    }

    void reload(boolean reorder) {
        if (home.isDestroyed()) return;
        if (reorder) {
            sortRequested = true;
            home.prefs.edit().putBoolean("sortWhenReady", true).apply();
        }
        if (!home.active || home.actions.selecting || home.board.busy() || !home.personalUnlocked()) {
            refreshWaiting = true;
            dirty = true;
            return;
        }
        if (loading) {
            dirty = true;
            return;
        }
        home.handler.removeCallbacks(refresh);
        loading = true;
        dirty = false;
        refreshWaiting = false;
        final boolean sortNow = sortRequested;
        final boolean rankApps = sortNow || home.items.isEmpty();
        final int token = ++epoch;
        Set<String> known = new HashSet<>();
        for (Tile t : home.items) known.addAll(t.apps);
        Set<String> changed = new HashSet<>(changedPackages);
        changedPackages.clear();
        scanRevision = revision;
        inFlight.clear();
        inFlight.addAll(changed);
        scan = worker.submit(() -> {
            Scan result = null;
            try {
                result = discover(known, rankApps);
            }
            catch (RuntimeException failed) {
                android.util.Log.w("SoulHome", "App discovery failed", failed);
            }
            finally {
                Scan completed = result;
                home.handler.post(() -> finishScan(token, completed, changed, sortNow));
            }
        });
    }

    Scan discover(Set<String> known, boolean rankApps) {
        if (!home.personalUnlocked()) return null;
        Scan result = new Scan();
        UserManager users = home.getSystemService(UserManager.class);
        UserHandle me = android.os.Process.myUserHandle();
        List<UserHandle> profiles = users.getUserProfiles();
        if (!profiles.contains(me)) return null;
        // A locked or removed work profile cannot prevent the personal page from loading.
        for (UserHandle user : profiles) {
            if (Thread.currentThread().isInterrupted()) return null;
            long serial = -1;
            try {
                serial = users.getSerialNumberForUser(user);
                Scan profile = serial < 0 ? null : discoverProfile(user, me, users, serial, known);
                if (profile != null) {
                    result.found.putAll(profile.found);
                    result.removed.addAll(profile.removed);
                    result.targets.putAll(profile.targets);
                    continue;
                }
            } catch (RuntimeException inaccessible) {
                android.util.Log.w("SoulHome", "Profile unavailable", inaccessible);
            }
            if (user.equals(me)) return null;
            result.paused.add(serial);
        }
        if (!home.personalUnlocked()) return null;
        long personalSerial = users.getSerialNumberForUser(me);
        ComponentName settingsComponent = new ComponentName(home.getPackageName(), "soul.home.SettingsEntry");
        AppEntry settingsEntry = new AppEntry(null, personalSerial, settingsComponent, me, home.getString(R.string.settings_label));
        result.found.putIfAbsent(settingsEntry.id, settingsEntry);
        result.removed.remove(settingsEntry.id);
        if (rankApps) rankInitial(result, me);
        return result;
    }

    private Scan discoverProfile(UserHandle user, UserHandle me, UserManager users, long serial, Set<String> known) {
        Scan result = new Scan();

        if (!user.equals(me) && (!users.isUserUnlocked(user) || users.isQuietModeEnabled(user))) {
            return null;
        }
        List<LauncherActivityInfo> found = launcher.getActivityList(null, user);
        if (found == null || found.isEmpty()) {
            return null;
        }
        boolean hasExternalApp = false;
        for (LauncherActivityInfo activity : found) {
            if (Thread.currentThread().isInterrupted()) return null;
            if (!LaunchResolver.real(activity.getComponentName())) continue;
            AppEntry e = new AppEntry(activity, serial);
            if (e.pkg.equals(home.getPackageName()) && !user.equals(me)) continue;
            if (!e.pkg.equals(home.getPackageName())) hasExternalApp = true;
            result.found.put(e.id, e);
        }
        // Soul's own settings icon alone is not evidence of a complete scan.
        if (!hasExternalApp) {
            return null;
        }
        // Bulk results can be incomplete during updates, unlock or profile changes.
        // A second, package-specific lookup distinguishes those from removals.
        String prefix = serial + "|";
        Set<String> checked = new HashSet<>();
        for (String id : known) {
            if (Thread.currentThread().isInterrupted()) return null;
            if (!id.startsWith(prefix) || result.found.containsKey(id)) continue;
            ComponentName c = ComponentName.unflattenFromString(id.substring(prefix.length()));
            if (c == null) {
                result.removed.add(id);
                continue;
            }
            String pkg = c.getPackageName();
            if (checked.add(pkg)) {
                List<LauncherActivityInfo> individual = launcher.getActivityList(pkg, user);
                if (individual == null) return null;
                for (LauncherActivityInfo a : individual) {
                    if (!LaunchResolver.real(a.getComponentName()) || !user.equals(a.getUser())
                            || !pkg.equals(a.getComponentName().getPackageName())) continue;
                    AppEntry e = new AppEntry(a, serial);
                    if (user.equals(me)) LaunchResolver.target(home.pm, e.id, e.component, result.targets);
                    result.found.put(e.id, e);
                }
            }
            if (!result.found.containsKey(id)) {
                if (launcher.isActivityEnabled(c, user)) continue;
                if (user.equals(me)) LaunchResolver.target(home.pm, id, c, result.targets);
                result.removed.add(id);
            }
        }
        return result;
    }

    void rankInitial(Scan result, UserHandle me) {
        String dial = "", camera = "";
        try {
            dial = home.getSystemService(android.telecom.TelecomManager.class).getDefaultDialerPackage();
        } catch (RuntimeException ignored) {}
        try {
            ResolveInfo ri = home.pm.resolveActivity(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null) camera = ri.activityInfo.packageName;
        } catch (RuntimeException ignored) {}
        Map<String, UsageStats> recent = stats();
        ArrayList<AppEntry> all = new ArrayList<>(result.found.values());
        for (AppEntry e : all) {
            e.priority = rank(e.pkg, dial, camera);
            UsageStats u = recent.get(e.pkg);
            if (u != null && e.user.equals(me)) e.usage = u.getTotalTimeInForeground();
        }
        Collator sort = Collator.getInstance();
        all.sort((a, b) -> {
            int x = Integer.compare(a.priority, b.priority);
            if (x != 0) return x;
            x = Long.compare(b.usage, a.usage);
            return x != 0 ? x : sort.compare(a.name, b.name);
        });
        result.found.clear();
        for (int i = 0; i < 4; i++) for (AppEntry e : all) if (e.priority == i) {
            result.found.put(e.id, e);
            break;
        }
        for (AppEntry e : all) result.found.put(e.id, e);
    }

    void finishScan(int token, Scan result, Set<String> changed, boolean sortNow) {
        if (home.isDestroyed() || token != epoch) return;
        loading = false;
        scan = null;
        inFlight.clear();
        if (scanRevision != revision) {
            changedPackages.addAll(changed);
            dirty = true;
            home.handler.removeCallbacks(refresh);
            if (home.active) home.handler.postDelayed(refresh, 200);
            return;
        }
        if (!home.active || home.board.busy() || home.actions.selecting || !home.personalUnlocked()) {
            removals.reset();
            changedPackages.addAll(changed);
            refreshWaiting = true;
            dirty = true;
            return;
        }
        if (result == null || result.found.isEmpty()) {
            removals.reset();
            changedPackages.addAll(changed);
            dirty = true;
            if (home.startup != null) {
                home.startup.setText(home.tr("تعذّر تحميل التطبيقات. اضغط للمحاولة مجدداً", "Couldn’t load apps. Tap to retry."));
                home.startup.setOnClickListener(v -> {
                    failures = 0;
                    reload(false);
                });
            }
            home.handler.removeCallbacks(refresh);
            if (failures < 3) home.handler.postDelayed(refresh, 500L<<failures++);
            return;
        }
        failures = 0;
        if (home.startup != null) {
            home.root.removeView(home.startup);
            home.startup = null;
        }
        Set<String> previous = new HashSet<>();
        for (Tile tile : home.items) previous.addAll(tile.apps);
        Map<String,String> moves = LaunchIds.replacements(previous, result.found.keySet(), result.removed, result.targets);
        boolean migrated = home.store.migrate(moves);
        if (migrated) {
            // A switch is not an uninstall followed by an install. Update the
            // existing tile before reconcile sees the new launcher component.
            result.removed.removeAll(moves.keySet());
            redirects.replaceAll((id,current) -> moves.getOrDefault(current, current));
            for (String id : moves.keySet()) {
                redirects.put(id, moves.get(id));
                home.apps.remove(id);
                home.artwork.remove(id);
            }
        }
        redirects.keySet().removeAll(result.found.keySet());
        Set<String> confirmed = removals.confirm(result.removed);
        result.removed.retainAll(confirmed);
        Set<String> affected = new HashSet<>();
        for (AppEntry e : home.apps.values()) {
            if (result.found.containsKey(e.id) || result.removed.contains(e.id)) continue;
            boolean paused = false;
            for (long serial : result.paused) if (e.id.startsWith(serial + "|")) {
                paused = true;
                break;
            }
            if (!paused && e.user.equals(android.os.Process.myUserHandle())) result.found.put(e.id, e);
            else {
                affected.add(e.id);
                home.artwork.remove(e.id);
            }
        }
        for (AppEntry e : result.found.values()) {
            AppEntry old = home.apps.get(e.id);
            if (old == null || !old.name.equals(e.name) || (old.info == null && e.info != null)) affected.add(e.id);
            if (changed.contains(e.pkg) || (old != null && !old.name.equals(e.name))) {
                home.artwork.invalidate(e.id);
                affected.add(e.id);
            }
        }
        for (String id : result.removed) {
            home.artwork.remove(id);
            home.prefs.edit().remove("favorite:" + id).remove("alias:" + id).apply();
        }
        home.apps.clear();
        home.apps.putAll(result.found);
        boolean layoutChanged = reconcile(home.items, home.apps.keySet(), result.removed, sortNow);
        if (sortNow) {
            home.page = 0;
            sortRequested = false;
            home.prefs.edit().remove("sortWhenReady").apply();
        }
        if (home.prefs.getBoolean("dock", false) && !home.prefs.getBoolean("seeded", false) && !home.items.isEmpty()) {
            seedDock(home.items);
            layoutChanged = true;
            home.prefs.edit().putBoolean("seeded", true).apply();
        }
        loaded = true;
        if (layoutChanged) {
            if (sortNow) home.store.edited();
            else home.store.save();
            home.render(false);
        } else if (migrated) home.reflow(false, true);
        else if (!affected.isEmpty()) home.board.refreshApps(affected);
        if (migrated || !affected.isEmpty() || layoutChanged) home.store.saveLocalNames();
        if (removals.needsRetry()) {
            home.handler.removeCallbacks(refresh);
            home.handler.postDelayed(refresh, 1400);
        }
        if (home.ui.refreshResults != null) home.ui.refreshResults.run();
        if (dirty || sortRequested) {
            home.handler.removeCallbacks(refresh);
            home.handler.post(refresh);
        }
    }

    void launch(String id) {
        AppEntry e = home.apps.get(redirects.getOrDefault(id,id));
        if (e == null) {
            home.tell(home.tr("التطبيق غير متاح", "App unavailable"));
            changed();
        } else if (e.pkg.equals(home.getPackageName())) {
            home.settings.settings();
        } else {
            resolver.launch(e, changedPackages.contains(e.pkg) || inFlight.contains(e.pkg));
        }
    }
}
