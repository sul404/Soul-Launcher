package soul.home;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Process;
import android.os.UserManager;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Package-scoped launch lookup for a failed tap or a saved entry that has
 * not yet been checked. Only exported launcher activities can be replacements. */
final class LaunchResolver {
    private final Home home;
    private final LauncherApps launcher;
    private int generation;

    LaunchResolver(Home home, LauncherApps launcher) {
        this.home = home;
        this.launcher = launcher;
    }

    static boolean real(ComponentName name) {
        return name != null && !"android.app.AppDetailsActivity".equals(name.getClassName());
    }

    // Called only on the discovery worker for packages with missing components.
    static void target(PackageManager pm, String id, ComponentName component, Map<String,String> targets) {
        try {
            ActivityInfo info = pm.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS);
            targets.put(id, info.targetActivity != null ? info.targetActivity : info.name);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // An update may have completely removed the old class.
        }
    }

    void cancel() { generation++; }

    private boolean open(AppEntry e, boolean verified) {
        if (e.user.equals(Process.myUserHandle())) {
            try {
                home.startActivity(Intent.makeMainActivity(e.component).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (RuntimeException ignored) {
                if (!verified) return false;
            }
        }
        try {
            launcher.startMainActivity(e.component, e.user, null, null);
            return true;
        } catch (RuntimeException missing) {
            return false;
        }
    }

    void launch(AppEntry entry, boolean changing) {
        int token = ++generation;
        if (!changing && entry.info != null && open(entry,false)) {
            home.ui.close();
            return;
        }
        Set<String> known = new java.util.HashSet<>();
        for (Layout.Tile tile : home.items) for (String id : tile.apps) known.add(id);
        android.app.Dialog source = home.ui.sheet;
        home.catalog.worker.submit(() -> {
            AppEntry found = resolve(entry, known);
            home.handler.post(() -> {
                if (token != generation || !home.active || home.isFinishing() || home.isDestroyed()
                        || home.ui.sheet != source) return;
                // A launch failure is itself evidence of a stale catalog, even
                // when the package callback was lost during process death.
                if (found == null || !found.id.equals(entry.id) || !entry.name.equals(found.name))
                    home.catalog.changed(entry.pkg);
                if (found != null && open(found,true)) home.ui.close();
                else {
                    home.catalog.changed(entry.pkg);
                    home.tell(home.tr("التطبيق غير متاح حالياً. تأكد من تفعيله.", "App unavailable. Check that it is enabled."));
                }
            });
        });
    }

    AppEntry resolve(AppEntry previous, Set<String> known) {
        try {
            UserManager users = home.getSystemService(UserManager.class);
            long serial = users.getSerialNumberForUser(previous.user);
            if (serial < 0 || !previous.id.startsWith(serial + "|") || !users.isUserUnlocked(previous.user)) return null;
            boolean personal = previous.user.equals(Process.myUserHandle());
            if (!personal && users.isQuietModeEnabled(previous.user)) return null;
            Map<String,AppEntry> choices = new LinkedHashMap<>();
            try {
                List<LauncherActivityInfo> entries = launcher.getActivityList(previous.pkg,previous.user);
                if (entries != null) for (LauncherActivityInfo info : entries) {
                    ComponentName name = info.getComponentName();
                    if (!real(name) || !previous.pkg.equals(name.getPackageName()) || !previous.user.equals(info.getUser())) continue;
                    AppEntry e = new AppEntry(info, serial);
                    choices.put(e.id,e);
                }
            } catch (RuntimeException unavailable) {
                if (!personal) return null;
            }
            Map<String,String> targets = new HashMap<>();
            if (personal) {
                Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(previous.pkg);
                Map<String,AppEntry> enabled = new LinkedHashMap<>();
                for (ResolveInfo r : home.pm.queryIntentActivities(query,0)) {
                    ActivityInfo a = r.activityInfo;
                    if (a == null || !a.exported || !a.enabled || !previous.pkg.equals(a.packageName)) continue;
                    ComponentName component = new ComponentName(a.packageName,a.name);
                    if (!real(component)) continue;
                    String id = serial + "|" + component.flattenToString();
                    AppEntry candidate = choices.get(id);
                    if (candidate == null) candidate = new AppEntry(null,serial,component,previous.user,previous.name);
                    enabled.put(id,candidate);
                    targets.put(id,a.targetActivity != null ? a.targetActivity : a.name);
                }
                if (!enabled.isEmpty()) choices = enabled;
                target(home.pm, previous.id, previous.component, targets);
            }
            if (choices.containsKey(previous.id)) return choices.get(previous.id);
            String id = LaunchIds.replacements(known,choices.keySet(), Collections.singleton(previous.id),targets).get(previous.id);
            return id == null ? null : choices.get(id);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }
}
