package soul.home;

import android.content.ComponentName;
import android.content.pm.LauncherActivityInfo;
import android.os.UserHandle;
import java.util.Locale;

import static soul.home.Layout.normalize;

final class AppEntry {
    final String id, name, pkg;
    final LauncherActivityInfo info;
    final ComponentName component;
    final UserHandle user;
    final String search, packageSearch;
    long usage;
    int priority;
    AppEntry(LauncherActivityInfo a, long serial) {
        this(a, serial, a.getComponentName(), a.getUser(), labelOf(a));
    }

    static String labelOf(LauncherActivityInfo a) {
        try {
            CharSequence label = a.getLabel();
            if (label != null && label.length() > 0) return label.toString();
        } catch (RuntimeException unavailable) {
            /* A broken label must not drop the activity. */
        }
        return a.getComponentName().getPackageName();
    }

    AppEntry(LauncherActivityInfo info, long serial, ComponentName component, UserHandle user, String label) {
        this.info = info;
        this.component = component;
        this.user = user;
        pkg = component.getPackageName();
        name = label;
        search = normalize(name);
        packageSearch = pkg.toLowerCase(Locale.ROOT);
        id = serial + "|" + component.flattenToString();
    }
}
