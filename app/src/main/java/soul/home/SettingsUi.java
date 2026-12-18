package soul.home;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import soul.home.Layout.Tile;

import static soul.home.Home.USAGE;
import static soul.home.Home.alpha;
import static soul.home.Layout.DOWN_NONE;
import static soul.home.Layout.DOWN_NOTIFICATIONS;
import static soul.home.Layout.DOWN_SEARCH;
import static soul.home.Layout.DOWN_TOOLS;
import static soul.home.Layout.LEFT;
import static soul.home.Layout.RIGHT;
import static soul.home.Layout.SPLIT_QUICK_LEFT;
import static soul.home.Layout.SPLIT_QUICK_RIGHT;
import static soul.home.Layout.UP;
import static soul.home.Layout.seedDock;

/** Launcher preferences and explicit gesture assignment screens. */
final class SettingsUi {
    private final Home home;

    final PreferencesUi options;
    Runnable updateSample;

    SettingsUi(Home home) {
        options = new PreferencesUi(home);
        this.home = home;
    }

    enum Page { MAIN, GRID, APPEARANCE, USAGE, SORT, GESTURES, DOWN, PANELS, WIDGETS, MOTION, SURFACES, SEARCH, TAPS, SAVED }
    Page current = Page.MAIN;

    void restore(String name) {
        Page page;
        try {
            page = Page.valueOf(name);
        } catch (IllegalArgumentException invalid) {
            page = Page.MAIN;
        }
        switch (page) {
            case GRID: gridMenu(); break;
            case APPEARANCE: appearance(); break;
            case USAGE: usageSheet(); break;
            case SORT: sorting(); break;
            case GESTURES: gestures(); break;
            case DOWN: downMenu(); break;
            case PANELS: panelSettings(); break;
            case WIDGETS: home.widgets.widgets(); break;
            case MOTION: options.motion(); break;
            case SURFACES: options.surfaces(); break;
            case SEARCH: options.search(); break;
            case TAPS: options.taps(); break;
            case SAVED: saved(); break;
            default: settings();
        }
    }

    String direction(int code) {
        return code == UP ? home.tr("سحب للأعلى", "Swipe up") : code == LEFT ? home.tr("سحب لليسار", "Swipe left") : home.tr("سحب لليمين", "Swipe right");
    }

    String downLabel(int mode) {
        switch (mode) {
            case DOWN_NONE: return home.tr("بدون إجراء", "No action");
            case DOWN_NOTIFICATIONS: return home.tr("الإشعارات", "Notifications");
            case DOWN_TOOLS: return home.tr("الأدوات السريعة", "Quick settings");
            case SPLIT_QUICK_RIGHT: return home.tr("يمين للأدوات، يسار للإشعارات", "Right for quick settings, left for notifications");
            case SPLIT_QUICK_LEFT: return home.tr("يمين للإشعارات، يسار للأدوات", "Right for notifications, left for quick settings");
            default: return home.tr("بحث عام", "Universal search");
        }
    }

    void settings() {
        if (home.actions.selecting) {
            home.actions.selectionMenu();
            return;
        }
        LinearLayout l = home.ui.settingsPage(Page.MAIN, home.tr("إعدادات سول", "Soul settings"), null);
        options.preview(l, true);
        LinearLayout quick = home.ui.line(false);
        quickAction(quick, R.drawable.ic_shapes, home.tr("ودجات", "Widgets"), home.widgets::widgets);
        quickAction(quick, R.drawable.ic_check, home.tr("تحديد", "Select"), () -> home.actions.startSelection(null));
        quickAction(quick, R.drawable.ic_palette, home.tr("المظهر", "Appearance"), this::appearance);
        l.addView(quick, -1, -2);
        home.ui.section(l, home.tr("التخصيص", "Personalization"));
        home.ui.row(l, R.drawable.ic_shapes, home.tr("تفاصيل الشاشة", "Home details"),
                home.tr("الأيقونات، الدوك، المجلدات والودجات", "Icons, dock, folders and widgets"), options::surfaces);
        home.ui.row(l, R.drawable.ic_hand, home.tr("إيماءات السحب", "Gestures"),
                home.tr("السحب والنقر المزدوج", "Swipes and double-tap"), this::gestures);
        home.ui.row(l, R.drawable.ic_swap, home.tr("الحركة واللمس", "Motion & touch"), options.speed(), options::motion);
        home.ui.row(l, R.drawable.ic_search, home.tr("البحث والاختصارات", "Search & shortcuts"), null, options::search);
        home.ui.section(l, home.tr("إدارة الشاشة", "Manage Home"));
        home.ui.row(l, R.drawable.ic_clock, home.tr("ترتيب التطبيقات", "Arrange apps"), null, this::sorting);
        home.ui.row(l, R.drawable.ic_menu, home.tr("حفظ واسترجاع الترتيب", "Save & restore layout"), null, this::saved);
        if (home.store.canUndo()) home.ui.row(l, R.drawable.ic_undo_2, home.tr("تراجع عن آخر تعديل", "Undo last layout change"), null, home.store::undo);
        home.ui.row(l, R.drawable.ic_home_line, home.tr("المشغّل الافتراضي", "Default home"), null, () -> {
            home.ui.close();
            home.defaultHome(true);
        });
    }

    void quickAction(LinearLayout l, int res, String text, Runnable action) {
        LinearLayout v = home.ui.line(true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(home.ui.box(home.ui.key, 20));
        v.addView(home.ui.icon(res, home.ui.ink), home.d(24), home.d(24));
        home.ui.space(v, 6);
        TextView label = home.ui.label(text, 13, home.ui.ink);
        label.setGravity(Gravity.CENTER);
        v.addView(label, -1, -2);
        home.ui.feedback(v, 20, home.ui.selected);
        v.setOnClickListener(x -> action.run());
        home.ui.equal(l, v, 78);
    }

    String dimensionsText() {
        return home.prefs.getInt("cols", 5) + " × " + home.prefs.getInt("rows", 7) + "    ·    " + home.prefs.getInt("icon", 84) + "%";
    }

    void gridMenu() {
        LinearLayout l = home.ui.settingsPage(Page.GRID, home.tr("الشبكة والأيقونات", "Grid & icons"), this::settings);
        options.preview(l, false);
        stepper(l, home.tr("الأعمدة", "Columns"), "cols", 5, 3, 6, 1);
        stepper(l, home.tr("الصفوف", "Rows"), "rows", 7, 4, 10, 1);
        stepper(l, home.tr("حجم الأيقونات", "Icon size"), "icon", 84, 60, 100, 4);
        home.ui.space(l, 6);
        home.ui.toggle(l, R.drawable.ic_menu, home.tr("أسماء التطبيقات", "App labels"), "labels", false, home::refreshGrid);
        home.ui.toggle(l, R.drawable.ic_home_line, home.tr("الدوك السفلي", "Bottom dock"), "dock", false, () -> {
            if (home.prefs.getBoolean("dock", false) && !home.prefs.getBoolean("seeded", false) && !home.items.isEmpty()) {
                seedDock(home.items);
                home.prefs.edit().putBoolean("seeded", true).apply();
            }
            home.refreshGrid();
            home.store.save();
        });
        home.ui.toggle(l, R.drawable.ic_hand, home.tr("قفل السحب على الشاشة", "Lock dragging on Home"), "lockDrag", false, home.grid::dimensions);
        home.ui.section(l, home.tr("كل تطبيق ومجلد يشغل خانة واحدة. تقدر تغيّر مساحة الودجات فقط.", "Apps and folders occupy one cell. Only widgets can span multiple cells."));
    }

    void stepper(LinearLayout body, String name, String id, int initial, int min, int max, int step) {
        LinearLayout r = home.ui.line(false);
        r.setBackground(home.ui.box(home.ui.key, 18));
        r.setPadding(home.d(15), home.d(5), home.d(8), home.d(5));
        r.addView(home.ui.label(name, 15, home.ui.ink), new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = home.ui.label("", 16, home.ui.ink);
        value.setGravity(Gravity.CENTER);
        Map<TextView, Integer> controls = new HashMap<>();
        Runnable update = () -> {
            int current = home.prefs.getInt(id, initial);
            value.setText(String.valueOf(current) + (id.equals("icon") ? "%" : ""));
            for (Map.Entry<TextView, Integer> item : controls.entrySet()) {
                boolean enabled = item.getValue() < 0 ? current > min : current < max;
                item.getKey().setEnabled(enabled);
                item.getKey().setAlpha(enabled ? 1f : .38f);
            }
        };
        for (int delta : new int[]{-step, step}) {
            TextView b = home.ui.button(delta < 0 ? "−" : "+", () -> {
                int n = Math.max(min, Math.min(max, home.prefs.getInt(id, initial) + delta));
                home.prefs.edit().putInt(id, n).apply();
                update.run();
                home.refreshGrid();
            }, false);
            b.setTextSize(22);
            b.setBackground(home.ui.box(alpha(home.ui.ink, 20), 14));
            b.setContentDescription(name + (delta < 0 ? " −" : " +"));
            controls.put(b, delta);
            r.addView(b, home.d(48), home.d(48));
            if (delta < 0) r.addView(value, home.d(58), home.d(44));
        }
        update.run();
        body.addView(r, -1, -2);
        home.ui.space(body, 6);
    }

    void appearance() {
        LinearLayout l = home.ui.settingsPage(Page.APPEARANCE, home.tr("المظهر", "Appearance"), this::settings);
        home.ui.toggle(l, R.drawable.ic_home_line, home.tr("خلفية الهاتف", "Phone wallpaper"), "wallpaper", true, () -> {
            home.ui.palette();
            home.render(false);
        });
        home.ui.row(l, R.drawable.ic_palette, home.tr("تغيير الخلفية", "Change wallpaper"), null, () -> {
            home.prefs.edit().putBoolean("wallpaper", true).apply();
            home.ui.palette();
            home.ui.close();
            home.render(false);
            try {
                home.startActivity(new Intent(Intent.ACTION_SET_WALLPAPER));
            }
            catch (RuntimeException ex) {
                home.tell(home.tr("غيّر الخلفية من إعدادات الهاتف", "Change the wallpaper in phone settings"));
            }
        });
        home.ui.section(l, home.tr("ألوان سول كيبورد", "Soul Keyboard colors"));
        String[] names = home.ar ? new String[]{"أسود", "فضّي", "حبر", "فيروزي", "أسود وذهبي", "عنّابي"}
                : new String[]{"Pure Black", "Silver", "Inkwell", "Turquoise", "Black & Gold", "Burgundy"};
        int available = Math.min(home.d(520), home.root.getWidth()) - home.d(32);
        float font = home.getResources().getConfiguration().fontScale;
        int columns = available >= 3 * home.d(Math.max(106, 90 * font)) ? 3 : available >= 2 * home.d(Math.max(90, 78 * font)) ? 2 : 1;
        for (int i = 0; i < home.ui.colors.length; i += columns) {
            LinearLayout group = home.ui.line(false);
            group.setBaselineAligned(false);
            for (int j = i; j<Math.min(i + columns, home.ui.colors.length); j++) {
                LinearLayout sample = themeTile(j, names[j]);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
                lp.setMargins(home.d(3), 0, home.d(3), 0);
                group.addView(sample, lp);
            }
            l.addView(group, -1, -2);
            home.ui.space(l, 7);
        }
        home.ui.row(l, R.drawable.ic_undo_2, home.tr("اتباع مظهر النظام", "Follow system theme"), null, () -> {
            home.prefs.edit().putString("theme", "auto").apply();
            home.ui.palette();
            home.render(false);
            appearance();
        });
    }

    LinearLayout themeTile(int index, String name) {
        int[] scheme = home.ui.colors[index];
        LinearLayout sample = home.ui.line(true);
        sample.setGravity(Gravity.CENTER);
        sample.setMinimumHeight(home.d(88));
        sample.setPadding(home.d(8), home.d(12), home.d(8), home.d(12));
        sample.setSelected(index == home.ui.tone);
        sample.setContentDescription(name);
        GradientDrawable border = home.ui.box(scheme[0], 19);
        border.setStroke(home.d(index == home.ui.tone ? 2 : 1), index == home.ui.tone ? home.ui.ink : alpha(home.ui.muted, 100));
        sample.setBackground(border);
        // A bounded strip leaves equal space on both sides, including in RTL.
        LinearLayout strip = home.ui.line(false);
        strip.setGravity(Gravity.CENTER);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        strip.setBaselineAligned(false);
        for (int k : new int[]{1, 3, 4}) {
            View swatch = new View(home);
            swatch.setBackground(home.ui.box(scheme[k], 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.setMargins(home.d(1), 0, home.d(1), 0);
            strip.addView(swatch, lp);
        }
        sample.addView(strip, home.d(63), home.d(23));
        home.ui.space(sample, 6);
        TextView caption = home.ui.label(name, 12, scheme[2]);
        caption.setGravity(Gravity.CENTER);
        caption.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        caption.setMaxLines(2);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        sample.addView(caption, -1, -2);
        sample.setOnClickListener(v -> {
            home.prefs.edit().putString("theme", home.ui.tones[index]).apply();
            home.ui.palette();
            home.render(false);
            appearance();
        });
        return sample;
    }

    void usageSheet() {
        LinearLayout help = home.ui.settingsPage(Page.USAGE, home.tr("الترتيب حسب الاستخدام", "Sort by usage"), this::settings);
        home.ui.section(help, home.tr("يساعد إذن الاستخدام على ترتيب التطبيقات الأكثر استخداماً في الأسفل. تبقى بيانات آخر ٢٨ يوماً على هاتفك. تقدر تتخطى الإذن وتغيّر الترتيب بأي وقت.",
                "Usage access puts your most-used apps near the bottom. The last 28 days of activity stay on this device. You can skip this step."));
        home.ui.row(help, R.drawable.ic_clock, home.tr("فتح صلاحية الاستخدام", "Open usage access"), null, () -> {
            home.ui.close();
            try {
                home.startActivityForResult(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), USAGE);
            }
            catch (RuntimeException e) {
                home.tell(home.tr("الخيار غير متاح", "Usage settings unavailable"));
            }
        });
        home.ui.row(help, R.drawable.ic_check, home.tr("الاحتفاظ بالترتيب الحالي", "Keep current order"), null, home.ui::close);
    }

    void saved() {
        LinearLayout l = home.ui.settingsPage(Page.SAVED, home.tr("الترتيب المحفوظ", "Saved layout"), this::settings);
        home.ui.section(l, home.tr("نسخة محلية لمواقع التطبيقات والمجلدات والودجات. تبقى قياسات الشبكة الحالية. التطبيقات الجديدة تبقى موجودة.",
                "Save positions, folders and widgets on this device. Restoring uses your current grid and keeps new apps."));
        long time = home.prefs.getLong("savedAt", 0);
        if (time > 0) {
            String date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
                    java.text.DateFormat.SHORT).format(new java.util.Date(time));
            home.ui.row(l, R.drawable.ic_undo_2, home.tr("استرجاع الترتيب","Restore layout"), date,
                    () -> confirmLayout(true));
        }
        home.ui.row(l, R.drawable.ic_check, time == 0 ? home.tr("حفظ الترتيب الحالي","Save current layout")
                : home.tr("استبدال النسخة المحفوظة","Replace saved layout"), null, () -> {
            if (time > 0) confirmLayout(false);
            else home.store.checkpoint();
        });
        if (home.store.canUndo()) home.ui.row(l, R.drawable.ic_undo_2,
                home.tr("تراجع عن آخر تعديل","Undo last layout change"), null, home.store::undo);
    }

    private void confirmLayout(boolean restore) {
        LinearLayout l = home.ui.sheet(home.tr("الترتيب المحفوظ","Saved layout"), .4f, this::saved);
        home.ui.section(l, restore ? home.tr("تسترجع الترتيب المحفوظ؟ تقدر تتراجع عن التغيير.", "Restore your saved positions? You can undo this change.")
                : home.tr("تستبدل النسخة السابقة بترتيبك الحالي؟", "Replace the saved layout with the current one?"));
        l.addView(home.ui.button(restore ? home.tr("استرجاع","Restore") : home.tr("استبدال","Replace"),
                restore ? home.store::restoreCheckpoint : home.store::checkpoint, true), -1,home.d(50));
        home.ui.space(l,8);
        l.addView(home.ui.button(home.tr("إلغاء","Cancel"),this::saved,false), -1,home.d(50));
    }

    void sorting() {
        LinearLayout l = home.ui.settingsPage(Page.SORT, home.tr("ترتيب التطبيقات", "Arrange apps"), this::settings);
        home.ui.row(l, R.drawable.ic_clock, home.tr("حسب الاستخدام", "By usage"), null, () -> {
            if (home.catalog.access()) {
                home.ui.close();
                home.catalog.reload(true);
            } else usageSheet();
        });
        home.ui.row(l, R.drawable.ic_menu, home.tr("حسب الاسم", "Alphabetical"), null, () -> {
            List<Tile> order = new ArrayList<>();
            for (Tile t : home.items) if (!t.widget() && !t.group() && !t.pinned) order.add(t);
            home.actions.alphabetize(order);
            home.ui.close();
            home.page = 0;
            home.store.edited();
            home.render(true);
        });
        home.ui.row(l, R.drawable.ic_check, home.tr("تحديد عدة تطبيقات", "Select multiple apps"), null, () -> home.actions.startSelection(null));
        home.ui.section(l, home.tr("تبقى المجموعات والودجات والدوك بمكانها.", "Folders, widgets and pinned apps keep their places in the order."));
    }

    void gestures() {
        LinearLayout l = home.ui.settingsPage(Page.GESTURES, home.tr("إيماءات السحب", "Gestures"), this::settings);
        for (int action : new int[]{RIGHT, LEFT, UP}) {
            AppEntry e = home.apps.get(home.prefs.getString("direction" + action, ""));
            home.ui.row(l, action == RIGHT ? R.drawable.ic_arrow_right : action == LEFT ? R.drawable.ic_arrow_left : R.drawable.ic_arrow_up,
                    direction(action), e == null ? home.tr("اختيار تطبيق", "Choose app") : e.name, () -> home.picker.pick(action));
        }
        home.ui.row(l, R.drawable.ic_arrow_down, home.tr("سحب للأسفل", "Swipe down"), downLabel(home.prefs.getInt("down", DOWN_SEARCH)), this::downMenu);
        if (!Panels.connected() && needsPanel(home.prefs.getInt("down", DOWN_SEARCH)))
            home.ui.row(l, R.drawable.ic_hand, home.tr("تفعيل لوحات النظام", "Enable system panels"), null, this::panelSettings);
        home.ui.row(l, R.drawable.ic_hand, home.tr("نقرتان على فراغ","Double-tap empty space"), null, options::taps);
        home.ui.toggle(l, R.drawable.ic_home_line, home.tr("العودة لآخر صفحة", "Keep last page on return"), "rememberPage", false, () -> {});
        home.ui.toggle(l, R.drawable.ic_swap, home.tr("عكس اتجاه الصفحات", "Reverse page direction"), "mirror", false, home::refreshGrid);
        home.ui.section(l, home.tr("السحبة الأفقية تنقلك للصفحة المجاورة أولاً. السحب غير المعيّن لا يفتح شيئاً.", "Horizontal swipes turn pages first. Unassigned swipes do nothing."));
    }

    private boolean needsPanel(int mode) {
        return mode != DOWN_SEARCH && mode != DOWN_NONE;
    }

    void downMenu() {
        LinearLayout l = home.ui.settingsPage(Page.DOWN, home.tr("سحب للأسفل", "Swipe down"), this::gestures);
        int selectedMode = home.prefs.getInt("down", DOWN_SEARCH);
        for (int mode : new int[]{DOWN_NONE, DOWN_SEARCH, DOWN_NOTIFICATIONS, DOWN_TOOLS, SPLIT_QUICK_RIGHT, SPLIT_QUICK_LEFT}) {
            if (mode == SPLIT_QUICK_RIGHT) home.ui.section(l, home.tr("تقسيم حسب جهة السحب", "Split by starting side"));
            String detail = mode == DOWN_TOOLS ? home.tr("الواي فاي والبلوتوث وبقية المفاتيح", "Wi-Fi, Bluetooth and other controls")
                    : mode == DOWN_SEARCH ? home.tr("التطبيقات أولاً، ثم الويب عند طلب البحث", "Search apps first, then submit to search the web") : null;
            LinearLayout choice = home.ui.row(l, mode == selectedMode ? R.drawable.ic_check : mode == DOWN_SEARCH ? R.drawable.ic_search :
            mode == DOWN_TOOLS ? R.drawable.ic_settings : mode == DOWN_NOTIFICATIONS ? R.drawable.ic_menu : R.drawable.ic_swap,
                    downLabel(mode), detail, () -> {
                home.prefs.edit().putInt("down", mode).apply();
                if (!needsPanel(mode) || Panels.connected()) gestures();
                else panelSettings();
            });
            choice.setSelected(mode == selectedMode);
        }
    }

    void panelSettings() {
        LinearLayout l = home.ui.settingsPage(Page.PANELS, home.tr("فتح لوحات النظام", "System panels"), this::gestures);
        home.ui.section(l, home.getString(R.string.panel));
        home.ui.row(l, R.drawable.ic_hand, home.tr("إعدادات تسهيل الاستخدام", "Accessibility settings"), null, () -> {
            home.ui.close();
            home.openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        });
        home.ui.row(l, R.drawable.ic_search, home.tr("استخدام البحث بدلاً منها", "Use search instead"), null, () -> {
            home.prefs.edit().putInt("down", 0).apply();
            home.ui.close();
        });
    }
}
