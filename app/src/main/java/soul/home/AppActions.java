package soul.home;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.Process;
import android.os.UserManager;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import soul.home.Layout.Tile;

/** Launch Android's actions for the exact package/profile. The catalog, never
 * a menu click, decides when an uninstalled activity disappears from Home. */
final class AppActions {
    private final Home home;

    AppActions(Home home) { this.home = home; }

    boolean removable(AppEntry app) {
        if (app == null || !Process.myUserHandle().equals(app.user) || home.getPackageName().equals(app.pkg))
            return false;
        try {
            UserManager users = home.getSystemService(UserManager.class);
            if (users.hasUserRestriction(UserManager.DISALLOW_UNINSTALL_APPS)
                    || users.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL)) return false;
            ApplicationInfo info = home.pm.getApplicationInfo(app.pkg, 0);
            return (info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0;
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException missing) {
            return false;
        }
    }

    private void details(AppEntry app) {
        home.ui.close();
        try {
            home.catalog.launcher.startAppDetailsActivity(app.component, app.user, null, null);
            return;
        } catch (RuntimeException unavailable) {
            // A personal-profile fallback must never act on a work-profile app.
            if (Process.myUserHandle().equals(app.user)) try {
                home.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", app.pkg, null)));
                return;
            } catch (RuntimeException ignored) {}
        }
        home.tell(home.tr("تعذّر فتح معلومات التطبيق", "App info is unavailable"));
    }

    static Intent uninstallPrompt(String pkg) {
        return new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null));
    }

    private void uninstall(AppEntry app) {
        if (removable(app) && home.apps.containsKey(app.id)) try {
            home.ui.close();
            home.startActivity(uninstallPrompt(app.pkg));
            return;
        } catch (RuntimeException unavailable) {
            // Some devices expose this action only on the app details screen.
        }
        details(app);
    }

    void rows(LinearLayout body, AppEntry app) {
        if (app == null) return;
        home.ui.row(body, R.drawable.ic_info, home.tr("معلومات التطبيق", "App info"), null, () -> details(app));
        if (removable(app)) {
            LinearLayout remove = home.ui.row(body, R.drawable.ic_trash,
                    home.tr("إلغاء التثبيت", "Uninstall"), null, () -> uninstall(app));
            ((android.widget.ImageView) remove.getChildAt(0)).setColorFilter(home.ui.light ? 0xffaf3435 : 0xffff9c94);
        }
        QuickActions.add(home, body, app);
        home.widgets.appWidgets(body, app);
        if (android.os.Process.myUserHandle().equals(app.user)) {
            home.ui.row(body,R.drawable.ic_search,home.tr("تخصيص البحث","Customize search"),
                    home.prefs.getBoolean("favorite:" + app.id,false) ? home.tr("مثبّت","Pinned") : null,
                    () -> customize(app));
        }
    }

    void customize(AppEntry app) {
        if (!home.apps.containsKey(app.id) || !Process.myUserHandle().equals(app.user)) return;
        String key = "alias:" + app.id;
        LinearLayout body = home.ui.sheet(app.name, .58f, null);
        home.ui.toggle(body,R.drawable.ic_search,home.tr("تثبيت بأعلى نتائج البحث","Pin in search"),
                "favorite:" + app.id, false, () -> {});
        home.ui.section(body,home.tr("اسم إضافي للبحث فقط، اتركه فارغ حتى تلغيه.",
                "Search alias. Leave it empty to remove the alias."));
        android.widget.EditText field = new android.widget.EditText(home);
        field.setSingleLine();
        field.setHint(home.tr("اسم البحث","Search alias"));
        field.setHintTextColor(home.ui.muted);
        field.setTextColor(home.ui.ink);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setText(home.prefs.getString(key, ""));
        field.selectAll();
        body.addView(field,-1,home.d(54));
        Runnable save = () -> {
            String value = WorkspaceCodec.label(field.getText().toString());
            if (value.isEmpty() || !home.apps.containsKey(app.id)) home.prefs.edit().remove(key).apply();
            else home.prefs.edit().putString(key,value).apply();
            home.ui.close();
        };
        field.setOnEditorActionListener((v,id,event) -> { save.run(); return true; });
        home.ui.space(body,12);
        body.addView(home.ui.button(home.tr("حفظ الاسم","Save alias"),save,true),-1,home.d(48));
    }

    void fromSearch(AppEntry app) {
        LinearLayout body = home.ui.sheet(app.name, .48f, null);
        rows(body, app);
        home.ui.row(body, R.drawable.ic_home_line, home.tr("إظهار على الشاشة الرئيسية", "Show on home screen"),
                null, () -> reveal(app.id));
    }

    void reveal(String id) {
        home.ui.close();
        for (Tile t : home.items) {
            if (!t.apps.contains(id)) continue;
            if (t.page != Layout.DOCK) home.board.jumpTo(t.page);
            if (t.group()) home.actions.folder(t);
            View view = home.views.get(t);
            if (view != null && !t.group()) {
                view.announceForAccessibility(view.getContentDescription());
                if (!home.grid.reduceMotion) {
                    view.animate().cancel();
                    view.setScaleX(.8f);
                    view.setScaleY(.8f);
                    view.animate().scaleX(1).scaleY(1).setDuration(home.motion.duration(285))
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
                }
            }
            return;
        }
        home.tell(home.tr("التطبيق غير متاح", "App unavailable"));
    }
}
