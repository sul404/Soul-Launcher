package soul.home;

import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.Build;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Android owns shortcut access. Do not store shortcut labels, payloads or targets. */
final class QuickActions {
    private QuickActions() {}

    static void add(Home home, LinearLayout body, AppEntry app) {
        if (Build.VERSION.SDK_INT < 25 || !home.prefs.getBoolean("shortcuts",false)) return;
        Api25.attach(home, body, app);
    }

    @android.annotation.TargetApi(25)
    private static final class Api25 {
        static void attach(Home home, LinearLayout body, AppEntry app) {
            LauncherApps launcher = home.catalog.launcher;
            home.panels.load(body, () -> read(launcher, app), entries -> {
                if (entries == null || entries.isEmpty()) return;
                LinearLayout group = home.ui.line(true);
                for (ShortcutInfo sc : entries) {
                    home.ui.row(group, R.drawable.ic_arrow_up, sc.getShortLabel().toString(), null, () -> {
                        try {
                            if (!home.apps.containsKey(app.id) || !launcher.hasShortcutHostPermission())
                                throw new IllegalStateException();
                            launcher.startShortcut(sc, null, null);
                            home.ui.close();
                        } catch (RuntimeException unavailable) {
                            home.tell(home.tr("الاختصار غير متاح", "Shortcut unavailable"));
                        }
                    });
                }
                // Leave the info and uninstall touch targets in their original locations.
                body.addView(group, -1, -2);
            });
        }

        static List<ShortcutInfo> read(LauncherApps launcher, AppEntry app) {
            if (launcher == null || !launcher.hasShortcutHostPermission()) return null;
            LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery()
                    .setPackage(app.pkg).setActivity(app.component)
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                            | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST);
            List<ShortcutInfo> entries = launcher.getShortcuts(query, app.user);
            if (entries == null) return null;
            ArrayList<ShortcutInfo> usable = new ArrayList<>();
            for (ShortcutInfo item : entries)
                if (item.isEnabled() && item.getShortLabel() != null && item.getShortLabel().length() > 0
                        && app.user.equals(item.getUserHandle()) && app.pkg.equals(item.getPackage())) usable.add(item);
            usable.sort(Comparator.comparingInt(ShortcutInfo::getRank));
            return usable.subList(0, Math.min(4, usable.size()));
        }
    }
}
