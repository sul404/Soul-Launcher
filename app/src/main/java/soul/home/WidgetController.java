package soul.home;

import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import soul.home.Layout.Tile;

import static soul.home.Home.BIND;
import static soul.home.Home.CONFIG;
import static soul.home.Layout.cells;
import static soul.home.Layout.widgetSpan;

/** Owns binding, configuration, sizes, previews and the cached host for every widget ID. */
final class WidgetController {
    private final Home home;
    final AppWidgetManager wm;
    final WidgetHost host;
    final HashMap<Integer, AppWidgetHostView> hosts = new HashMap<>();
    int pending = -1;
    boolean ready;
    private int attempts;
    private final Runnable retry = this::putWidget;
    private AppWidgetProviderInfo resizeProvider;
    private int resizingId = -1;

    void suspend() {
        home.handler.removeCallbacks(retry);
        for (AppWidgetHostView hostView : hosts.values())
            if (hostView instanceof WidgetHost.FullView) ((WidgetHost.FullView) hostView).pause();
    }

    void finishResize() {
        resizingId = -1;
        resizeProvider = null;
    }

    private AppWidgetProviderInfo resizeInfo(int id) {
        if (resizingId != id || resizeProvider == null) {
            resizeProvider = widgetInfo(id);
            AppWidgetHostView view = hosts.get(id);
            if (resizeProvider == null && view != null) resizeProvider = view.getAppWidgetInfo();
            resizingId = id;
        }
        return resizeProvider;
    }

    boolean canResize(Tile t, boolean x, int delta) {
        AppWidgetProviderInfo provider = resizeInfo(t.widget);
        int current = x ? Math.min(t.w, home.grid.cols) : Math.min(t.h, home.grid.rows);
        return provider != null && limit(provider, x, current + delta, current) != current;
    }

    WidgetController(Home home) {
        this.home = home;
        wm = AppWidgetManager.getInstance(home);
        host = new WidgetHost(home);
    }

    int span(AppWidgetProviderInfo info, boolean x) {
        int target = 0;
        if (Build.VERSION.SDK_INT >= 31) target = x ? info.targetCellWidth : info.targetCellHeight;
        if (target <= 0) target = cells(x ? info.minWidth : info.minHeight, x ? home.grid.cw : home.grid.ch);
        return home.clamp(target, x ? home.grid.cols : home.grid.rows);
    }

    int limit(AppWidgetProviderInfo p, boolean x, int proposed, int original) {
        int minPx = x ? p.minResizeWidth : p.minResizeHeight;
        if (minPx <= 0) minPx = x ? p.minWidth : p.minHeight;
        int maxPx = Build.VERSION.SDK_INT >= 31 ? (x ? p.maxResizeWidth : p.maxResizeHeight) : 0;
        boolean resizable = (p.resizeMode&(x ? AppWidgetProviderInfo.RESIZE_HORIZONTAL : AppWidgetProviderInfo.RESIZE_VERTICAL)) != 0;
        return widgetSpan(proposed, original, x ? home.grid.cols : home.grid.rows, x ? home.grid.cw : home.grid.ch, minPx, maxPx, resizable);
    }

    AppWidgetProviderInfo widgetInfo(int id) {
        try {
            return wm.getAppWidgetInfo(id);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    boolean resize(Tile t, int w, int h) {
        if (!t.widget() || !home.items.contains(t)) return false;
        AppWidgetProviderInfo p = resizeInfo(t.widget);
        if (p == null) return false;
        int currentWidth = Math.min(t.w, home.grid.cols);
        int currentHeight = Math.min(t.h, home.grid.rows);
        if (w != currentWidth) w = limit(p, true, w, currentWidth);
        if (h != currentHeight) h = limit(p, false, h, currentHeight);
        if (w == currentWidth) w = t.w;
        if (h == currentHeight) h = t.h;
        if (w == t.w && h == t.h) return false;
        // Keep the bottom/start corner fixed as the opposite handle moves.
        GridMetrics g = home.grid;
        if (t.cell == null) GridPlacement.remember(home.items, g.rows);
        GridPlacement.Cell origin = GridPlacement.Cell.of(t, g.rows);
        t.cell = new GridPlacement.Cell(t.page, Math.min(origin.column, g.cols - Math.min(w, g.cols)),
                Math.min(origin.bottom, g.rows - Math.min(h, g.rows)));
        t.w = w;
        t.h = h;
        home.reflow(true, false, t);
        if (home.board.input.sizing) home.motion.tick(HapticFeedbackConstants.CLOCK_TICK);
        return true;
    }

    void remove(Tile tile) {
        if (!tile.widget() || !home.items.remove(tile)) return;
        hosts.remove(tile.widget);
        finishResize();
        home.store.edited();
        home.reflow(true, false);
        release(tile.widget);
    }

    View widgetView(Tile t, int w, int h) {
        // Metadata or size-option IPC can fail during unlock or a resize. Keep
        // the existing host and its RemoteViews even if the provider is temporarily unavailable.
        AppWidgetHostView cached = hosts.get(t.widget);
        if (cached != null) return cached;
        AppWidgetProviderInfo p = widgetInfo(t.widget);
        if (p != null) try {
            WidgetHost.FullView v = (WidgetHost.FullView) host.createView(home, t.widget, p);
            hosts.put(t.widget, v);
            try {
                v.setContentDescription(p.loadLabel(home.pm));
            } catch (RuntimeException ignored) {}
            return v;
        } catch (RuntimeException ignored) {}
        TextView fallback = home.ui.label(home.tr("الودجت غير متاح", "Widget unavailable"), 14, home.ui.ink);
        fallback.setBackground(home.ui.box(home.ui.key, 23));
        fallback.setGravity(Gravity.CENTER);
        fallback.setOnClickListener(v -> home.board.widgetEditor.show(t));
        return fallback;
    }

    void appWidgets(LinearLayout body, AppEntry entry) {
        if (home.grid.locked) return;
        home.panels.load(body, () -> forApp(entry), matches -> {
            if (matches != null && !matches.isEmpty()) home.ui.row(body, R.drawable.ic_shapes,
                    home.tr("ودجات التطبيق", "App widgets"), Integer.toString(matches.size()),
                    () -> widgetGroup(entry.name, matches));
        });
    }

    private ArrayList<AppWidgetProviderInfo> forApp(AppEntry entry) {
        ArrayList<AppWidgetProviderInfo> matches = new ArrayList<>();
        List<AppWidgetProviderInfo> all = Build.VERSION.SDK_INT >= 26
                ? wm.getInstalledProvidersForPackage(entry.pkg, entry.user) : wm.getInstalledProviders();
        for (AppWidgetProviderInfo p : all)
            if ((p.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0
                    && entry.pkg.equals(p.provider.getPackageName()) && entry.user.equals(p.getProfile()))
                matches.add(p);
        return matches;
    }

    private static final class ProviderGroup {
        final String name;
        final ArrayList<AppWidgetProviderInfo> entries = new ArrayList<>();
        Drawable icon;
        ProviderGroup(String name) { this.name = name; }
    }

    private ArrayList<ProviderGroup> providers() {
        TreeMap<String, ProviderGroup> groups = new TreeMap<>(Collator.getInstance());
        for (AppWidgetProviderInfo p : wm.getInstalledProviders()) {
            if (Thread.currentThread().isInterrupted()) break;
            if ((p.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0) continue;
            String pkg = p.provider.getPackageName(), name = pkg;
            try {
                name = home.pm.getApplicationLabel(home.pm.getApplicationInfo(pkg, 0)).toString();
            } catch (Exception ignored) {}
            String key = name + "\n" + pkg + "\n" + p.getProfile();
            ProviderGroup group = groups.get(key);
            if (group == null) {
                group = new ProviderGroup(name);
                groups.put(key, group);
                try { group.icon = p.loadIcon(home, 0); } catch (RuntimeException ignored) {}
            }
            group.entries.add(p);
        }
        return new ArrayList<>(groups.values());
    }

    void widgets() {
        LinearLayout body = home.ui.settingsPage(SettingsUi.Page.WIDGETS, home.tr("الودجات", "Widgets"), home.settings::settings);
        home.ui.section(body, home.tr("جارٍ تحميل الودجات…", "Loading widgets…"));
        home.panels.load(body, this::providers, groups -> {
            body.removeAllViews();
            if (groups == null || groups.isEmpty()) {
                home.ui.section(body, home.tr("ماكو ودجات متاحة", "No widgets available"));
                return;
            }
            for (ProviderGroup group : groups) {
                LinearLayout line = home.ui.row(body, 0, group.name, String.valueOf(group.entries.size()),
                        () -> widgetGroup(group.name, group.entries));
                ImageView mark = new ImageView(home);
                mark.setImageDrawable(group.icon);
                line.addView(mark, 0, new LinearLayout.LayoutParams(home.d(38), home.d(38)));
            }
        });
    }

    private static final class PreviewData {
        String title;
        RemoteViews generated;
        Drawable image;
        boolean fallback;
    }

    private PreviewData previewData(AppWidgetProviderInfo p) {
        PreviewData data = new PreviewData();
        data.title = p.provider.getShortClassName();
        try { data.title = p.loadLabel(home.pm); } catch (RuntimeException ignored) {}
        if (Build.VERSION.SDK_INT >= 35) try {
            data.generated = wm.getWidgetPreview(p.provider, p.getProfile(), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        } catch (RuntimeException ignored) {}
        if (!Thread.currentThread().isInterrupted()) {
            try { data.image = p.loadPreviewImage(home, 0); } catch (RuntimeException ignored) {}
            if (data.image == null) {
                data.fallback = true;
                try { data.image = p.loadIcon(home, 0); } catch (RuntimeException ignored) {}
            }
        }
        return data;
    }

    private View previewView(AppWidgetProviderInfo p, PreviewData data, FrameLayout preview, int height) {
        if (data.generated != null) try {
            return data.generated.apply(home, preview);
        } catch (RuntimeException ignored) {}
        if (Build.VERSION.SDK_INT >= 31 && p.previewLayout != 0) try {
            return new RemoteViews(p.provider.getPackageName(), p.previewLayout).apply(home, preview);
        } catch (RuntimeException ignored) {}
        ImageView image = new ImageView(home);
        image.setScaleType(data.fallback ? ImageView.ScaleType.CENTER_INSIDE : ImageView.ScaleType.FIT_CENTER);
        if (data.fallback) image.setPadding(0, height / 5, 0, height / 5);
        image.setImageDrawable(data.image);
        return image;
    }

    void widgetGroup(String name, ArrayList<AppWidgetProviderInfo> examples) {
        LinearLayout list = home.ui.settingsPage(SettingsUi.Page.WIDGETS, name, this::widgets);
        for (AppWidgetProviderInfo p : examples) {
            int a = span(p, true), b = span(p, false);
            String dimensions = a + " × " + b;
            LinearLayout card = home.ui.line(true);
            card.setPadding(home.d(12), home.d(12), home.d(12), home.d(12));
            card.setBackground(home.ui.box(home.ui.key, 22));
            TextView label = home.ui.label(name + "  ·  " + dimensions, 16, home.ui.ink);
            card.addView(label, -1, -2);
            home.ui.space(card, 10);
            float ratio = Math.min(1f, Math.min((Math.min(home.d(520), home.root.getWidth()) - home.d(60)) / (float)(a * home.grid.cw), home.d(260) / (float)(b * home.grid.ch)));
            int width = Math.max(1, Math.round(a * home.grid.cw * ratio));
            int height = Math.max(1, Math.round(b * home.grid.ch * ratio));
            FrameLayout preview = new FrameLayout(home);
            preview.setBackground(home.ui.box(home.ui.bg, 18));
            preview.setClipToOutline(true);
            View touch = new View(home);
            touch.setContentDescription(home.tr("إضافة ", "Add ") + name + " " + dimensions);
            touch.setOnClickListener(v -> beginWidget(p));
            preview.addView(touch, -1, -1);
            card.addView(preview, width, height);
            card.setOnClickListener(v -> beginWidget(p));
            list.addView(card, -1, -2);
            home.ui.space(list, 12);
            home.panels.load(preview, () -> previewData(p), data -> {
                if (data == null) return;
                String title = data.title + "  ·  " + dimensions;
                label.setText(title);
                touch.setContentDescription(home.tr("إضافة ", "Add ") + title);
                View example = previewView(p, data, preview, height);
                example.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                preview.addView(example, 0, new FrameLayout.LayoutParams(-1, -1));
                if (data.fallback && example instanceof ImageView && ((ImageView)example).getDrawable() == data.image)
                    card.addView(home.ui.label(home.tr("لم يوفّر التطبيق معاينة", "No provider preview"), 12, home.ui.muted), -1, -2);
            });
        }
    }

    void release(int id) {
        if (id >= 0) try {
            host.deleteAppWidgetId(id);
        } catch (RuntimeException ignored) {}
    }

    void abandon() {
        int id = pending;
        clearPending();
        if (!containsWidget(id)) release(id);
    }

    void beginWidget(AppWidgetProviderInfo provider) {
        if (pending >= 0) return;
        home.ui.close();
        try {
            pending = host.allocateAppWidgetId();
            if (wm.bindAppWidgetIdIfAllowed(pending, provider.getProfile(), provider.provider, null)) configureWidget();
            else home.startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.getProfile()), BIND);
        } catch (RuntimeException e) {
            abandon();
            home.tell(home.tr("تعذّر ربط الودجت", "Widget binding failed"));
        }
    }

    void configureWidget() {
        AppWidgetProviderInfo p = widgetInfo(pending);
        if (p == null) {
            abandon();
            home.tell(home.tr("تعذّر ربط الودجت", "Widget binding failed"));
            return;
        }
        if (p.configure == null) putWidget();
        else try {
            host.startAppWidgetConfigureActivityForResult(home, pending, 0, CONFIG, null);
        }
        catch (RuntimeException e) {
            abandon();
            home.tell(home.tr("تعذّر فتح إعدادات الودجت", "Widget setup unavailable"));
        }
    }

    private boolean containsWidget(int id) {
        if (id <= 0) return false;
        for (Tile t : home.items) if (t.widget == id) return true;
        return false;
    }

    private void clearPending() {
        home.handler.removeCallbacks(retry);
        pending = -1;
        attempts = 0;
        ready = false;
    }

    // Completed configuration may arrive before the board has a measured size.
    // Continue from onStart or onLayout instead of polling a zero-width window.
    void resumePending() {
        if (ready && pending > 0 && home.active && home.grid.cw > 0 && home.grid.ch > 0) putWidget();
    }

    void putWidget() {
        if (pending <= 0 || home.isDestroyed() || home.isFinishing()) return;
        if (containsWidget(pending)) {
            clearPending();
            return;
        }
        ready = true;
        home.handler.removeCallbacks(retry);
        if (!home.active || home.grid.cw <= 0 || home.grid.ch <= 0 || !home.personalUnlocked()) return;
        if (home.board.busy() || home.actions.selecting) return;
        AppWidgetProviderInfo p = widgetInfo(pending);
        if (p == null) {
            if (attempts < 4) {
                home.handler.postDelayed(retry, 200L<<attempts++);
                return;
            }
            abandon();
            home.tell(home.tr("تعذر تحميل الودجت", "Widget provider unavailable"));
            return;
        }
        Tile t = new Tile();
        t.widget = pending;
        t.w = span(p, true);
        t.h = span(p, false);
        clearPending();
        int slot = GridPlacement.firstVacancy(home.items, t, home.page, home.grid.cols, home.grid.rows);
        if (slot >= 0) {
            GridPlacement.remember(home.items, home.grid.rows);
            GridPlacement.insert(home.items, t, home.page, home.grid.cols, slot);
        } else {
            int index = 0;
            while (index < home.items.size() && home.items.get(index).page < home.page) index++;
            if (home.page == 0) index = Math.min(home.items.size(), home.grid.cols);
            home.items.add(index, t);
        }
        home.store.edited();
        home.reflow(false, false, t);
    }
}
