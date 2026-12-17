package soul.home;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.role.RoleManager;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import soul.home.Layout.Tile;

import static soul.home.Layout.ALERTS;
import static soul.home.Layout.BACK;
import static soul.home.Layout.DOCK;
import static soul.home.Layout.LEFT;
import static soul.home.Layout.NEXT;
import static soul.home.Layout.QUICK;
import static soul.home.Layout.RIGHT;
import static soul.home.Layout.SEARCH;
import static soul.home.Layout.UP;
import static soul.home.Layout.arrange;
import static soul.home.Layout.swipe;

/** Android entry point. Coordinates lifecycle and the currently visible workspace. */
public final class Home extends Activity {
    static final int BIND = 51, CONFIG = 52, USAGE = 53, DEFAULT = 54;
    final Handler handler = new Handler(Looper.getMainLooper());
    final Artwork artwork = new Artwork(handler);
    final ArrayList<Tile> items = new ArrayList<>();
    final ArrayList<Tile> dockItems = new ArrayList<>();
    final LinkedHashMap<String, AppEntry> apps = new LinkedHashMap<>();
    final HashMap<Tile, View> views = new HashMap<>();

    final HomeUi ui = new HomeUi(this);
    final SettingsUi settings = new SettingsUi(this);
    final AppPicker picker = new AppPicker(this);
    final TileActions actions = new TileActions(this);
    final GridMetrics grid = new GridMetrics(this);
    final TileRenderer tiles = new TileRenderer(this);
    final WorkspaceStore store = new WorkspaceStore(this);
    AppCatalog catalog;
    WidgetController widgets;
    SharedPreferences prefs;
    PackageManager pm;
    FrameLayout root, desk;
    Board board;
    LinearLayout dots, commands;
    TextView startup;
    ImageView ghost;
    boolean ar, active, firstSetup, unlockRegistered, returningFromBackground;
    int page, pages = 1;
    float density;

    int d(float v) {
        return Math.round(v * density);
    }

    String tr(String a, String b) {
        return ar ? a : b;
    }

    int clamp(int n, int max) {
        return Math.min(max, Math.max(1, n));
    }

    void tell(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    boolean rtl() {
        return getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    void refreshRate() {
        Display screen = getWindowManager().getDefaultDisplay();
        Display.Mode nativeMode = screen.getMode();
        float best = nativeMode.getRefreshRate();
        for (Display.Mode m : screen.getSupportedModes()) {
            if (m.getPhysicalWidth() == nativeMode.getPhysicalWidth() && m.getPhysicalHeight() == nativeMode.getPhysicalHeight())
                best = Math.max(best, m.getRefreshRate());
        }
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.preferredRefreshRate = best;
        getWindow().setAttributes(params);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        density = getResources().getDisplayMetrics().density;
        ar = Locale.getDefault().getLanguage().equals("ar");
        prefs = getSharedPreferences("soul.home.v2", MODE_PRIVATE);
        pm = getPackageManager();
        catalog = new AppCatalog(this);
        widgets = new WidgetController(this);
        widgets.pending = state == null ? -1 : state.getInt("pending", -1);
        widgets.ready = state != null && state.getBoolean("pendingReady", false);
        page = state == null ? 0 : state.getInt("page", 0);
        firstSetup = state == null ? !prefs.getBoolean("homePrompt", false) : state.getBoolean("firstSetup");
        root = new FrameLayout(this);
        ui.palette();
        refreshRate();
        desk = new FrameLayout(this);
        root.addView(desk, -1, -1);
        board = new Board(this);
        desk.addView(board, -1, -1);
        dots = ui.line(false);
        dots.setGravity(Gravity.CENTER);
        desk.addView(dots, new FrameLayout.LayoutParams(-1, d(22), Gravity.BOTTOM));
        ghost = new ImageView(this);
        ghost.setVisibility(View.GONE);
        ghost.setAlpha(.93f);
        desk.addView(ghost);
        commands = ui.line(false);
        commands.setGravity(Gravity.CENTER);
        commands.setVisibility(View.GONE);
        root.addView(commands, new FrameLayout.LayoutParams(-1, d(62), Gravity.BOTTOM));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets m = in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(m.left, m.top, m.right, m.bottom);
            }
            return in;
        });
        board.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r <= l || b <= t || ((r - l) == or - ol && (b - t) == ob - ot && grid.cw > 0)) return;
            board.cancelDrag();
            grid.dimensions();
            render(false);
            widgets.resumePending();
        });
        store.restore();
        store.restoreLocalApps();
        setContentView(root);
        catalog.sortRequested = prefs.getBoolean("sortWhenReady", false);
        if (items.isEmpty()) {
            startup = ui.label(tr("جارٍ تحميل التطبيقات…", "Loading apps…"), 16, Color.WHITE);
            startup.setGravity(Gravity.CENTER);
            startup.setPadding(d(20), d(12), d(20), d(12));
            startup.setBackground(ui.box(0xc0212225, 20));
            root.addView(startup, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }
        IntentFilter changes = new IntentFilter();
        changes.addAction(Intent.ACTION_PACKAGE_ADDED);
        changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
        changes.addAction(Intent.ACTION_PACKAGE_CHANGED);
        changes.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(catalog.packages, changes, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(catalog.packages, changes);
        catalog.registered = true;
        IntentFilter unlocked = new IntentFilter(Intent.ACTION_USER_PRESENT);
        unlocked.addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE);
        unlocked.addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE);
        unlocked.addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unlockReceiver, unlocked, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unlockReceiver, unlocked);
        unlockRegistered = true;
        board.setOnLongClickListener(v -> {
            settings.settings();
            return true;
        });
        board.setContentDescription(tr("الشاشة الرئيسية، ضغط مطول للإعدادات", "Home, hold for settings"));
        boolean openSettings = state == null ? wantsSettings(getIntent()) : state.getBoolean("settingsOpen", false);
        if (openSettings) {
            Intent launchIntent = getIntent();
            String route = state == null ? "MAIN" : state.getString("settingsRoute", "MAIN");
            root.post(() -> {
                if (!isFinishing() && !isDestroyed() && getIntent() == launchIntent) settings.restore(route);
            });
        } else if (firstSetup && state == null) {
            prefs.edit().putBoolean("homePrompt", true).apply();
            root.post(() -> {
                if (!isFinishing() && widgets.pending < 0 && !wantsSettings(getIntent())) defaultHome(false);
            });
        }
    }

    void offerUsage() {
        firstSetup = false;
        if (!catalog.access() && !prefs.contains("tilesEdited") && !isFinishing() && ui.sheet == null && widgets.pending < 0)
            settings.usageSheet();
    }

    void defaultHome(boolean manual) {
        if (manual) prefs.edit().putBoolean("homePrompt", true).apply();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager m = getSystemService(RoleManager.class);
                if (m != null && m.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    if (m.isRoleHeld(RoleManager.ROLE_HOME)) {
                        if (!manual) offerUsage();
                        else tell(tr("سول هو المشغّل الافتراضي", "Soul is your default home"));
                        return;
                    }
                    startActivityForResult(m.createRequestRoleIntent(RoleManager.ROLE_HOME), DEFAULT);
                    return;
                }
            }
            startActivityForResult(new Intent(Settings.ACTION_HOME_SETTINGS), DEFAULT);
        } catch (RuntimeException e) {
            firstSetup = false;
            openSettings(Settings.ACTION_HOME_SETTINGS);
        }
    }

    void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (RuntimeException e) {
            tell(tr("الخيار غير متاح", "Unavailable on this device"));
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("pendingReady", widgets.ready);
        out.putInt("pending", widgets.pending);
        out.putInt("page", page);
        out.putBoolean("firstSetup", firstSetup);
        out.putBoolean("settingsOpen", ui.settingsScreen);
        out.putString("settingsRoute", settings.current.name());
        super.onSaveInstanceState(out);
    }

    @Override protected void onStart() {
        super.onStart();
        active = true;
        try {
            widgets.host.startListening();
        } catch (RuntimeException ignored) {}
        if (!catalog.listening) try {
            catalog.launcher.registerCallback(catalog.changesCallback, handler);
            catalog.listening = true;
        } catch (RuntimeException ignored) {}
        if (!catalog.loaded || catalog.dirty || !catalog.listening || catalog.sortRequested) catalog.reload(false);
    }

    @Override protected void onResume() {
        super.onResume();
        returningFromBackground = false;
        // A HOME intent can briefly pause/resume this same Activity. Keep the live
        // board and RemoteViews attached; repair only if something is missing.
        repairHome(false);
        widgets.resumePending();
        if (active && !catalog.loading && (catalog.dirty || !catalog.loaded)) catalog.reload(false);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (board == null || isDestroyed()) return;
        if (!focused) {
            board.cancelDrag();
            return;
        }
        if (active && ui.sheet == null) {
            repairHome(false);
            if (!catalog.loading && (catalog.dirty || !catalog.loaded) && personalUnlocked()) catalog.reload(false);
        }
    }

    @Override protected void onStop() {
        active = false;
        returningFromBackground = true;
        board.cancelDrag();
        catalog.suspend();
        // Transient panels must not leave the desktop obscured after returning.
        if (!ui.settingsScreen) ui.close();
        try {
            widgets.host.stopListening();
        } catch (RuntimeException ignored) {}
        super.onStop();
    }

    @Override protected void onDestroy() {
        catalog.epoch++;
        ui.close();
        board.cancelPageAnimation();
        board.removeCallbacks(board.warm);
        artwork.close();
        catalog.worker.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        if (catalog.registered) unregisterReceiver(catalog.packages);
        if (unlockRegistered) unregisterReceiver(unlockReceiver);
        if (catalog.listening) catalog.launcher.unregisterCallback(catalog.changesCallback);
        super.onDestroy();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (wantsSettings(i)) {
            board.cancelDrag();
            ui.close();
            if (actions.selecting) actions.endSelection();
            repairHome(false);
            settings.settings();
        } else {
            // The Android framework may deliver an intent and a resume even though
            // we were already the focused home. Do not move, animate, or rebuild it.
            returnToHome(active && !returningFromBackground && ui.sheet == null && !actions.selecting);
        }
        if (catalog.dirty && !catalog.loading && active) catalog.reload(false);
    }

    void returnToHome(boolean alreadyVisible) {
        if (alreadyVisible) {
            repairHome(false);
            return;
        }
        ui.close();
        board.cancelDrag();
        if (actions.selecting) actions.endSelection();
        page = 0;
        repairHome(false);
    }

    static boolean wantsSettings(Intent intent) {
        if (intent == null || intent.hasCategory(Intent.CATEGORY_HOME)) return false;
        ComponentName component = intent.getComponent();
        return intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                || (component != null && "soul.home.SettingsEntry".equals(component.getClassName()));
    }

    void repairHome(boolean rebuild) {
        if (board == null || isDestroyed()) return;
        if (board.busy() || board.offset != 0) board.cancelDrag();
        if (desk.getScaleX() != 1f || desk.getScaleY() != 1f || desk.getAlpha() != 1f || desk.getVisibility() != View.VISIBLE) {
            desk.animate().setListener(null).withEndAction(null).cancel();
            desk.setScaleX(1f);
            desk.setScaleY(1f);
            desk.setAlpha(1f);
            desk.setVisibility(View.VISIBLE);
        }
        if (board.getVisibility() != View.VISIBLE || board.getAlpha() != 1f) {
            board.setVisibility(View.VISIBLE);
            board.setAlpha(1f);
        }
        // The layout listener renders after the window receives its bounds.
        if (board.getWidth() < 1 || board.getHeight() < 1) return;
        if (grid.cw <= 0) grid.dimensions();
        if (rebuild || !board.hasCurrentPage()) {
            reflow(false, rebuild);
            return;
        }
        if (!board.isResting()) {
            board.settled();
            board.snapCurrentTiles();
            updateDots();
            board.invalidate();
        } else board.refreshWidgets();
    }

    boolean personalUnlocked() {
        try {
            UserManager users = getSystemService(UserManager.class);
            KeyguardManager lock = getSystemService(KeyguardManager.class);
            return users != null && users.isUserUnlocked() && (lock == null || !lock.isDeviceLocked());
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    final BroadcastReceiver unlockReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            catalog.suspend();
            catalog.dirty = true;
            catalog.failures = 0;
            if (active && !isDestroyed()) {
                repairHome(false);
                widgets.resumePending();
                catalog.reload(false);
            }
        }
    };

    @Override public void onBackPressed() {
        if (board.input.dragging) board.cancelDrag();
        else if (actions.selecting) actions.endSelection();
        else if (page != 0) {
            board.cancelDrag();
            page = 0;
            repairHome(false);
        }
    }

    boolean here(Tile t) {
        return t.page == page || t.page == DOCK;
    }

    static int alpha(int c, int a) {
        return (c&0xffffff)|(a<<24);
    }

    FrameLayout.LayoutParams at(int width, int height, int x, int y) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, height, Gravity.TOP|Gravity.LEFT);
        p.leftMargin = x;
        p.topMargin = y;
        return p;
    }

    void render(boolean animate) {
        reflow(animate, true);
    }

    // Fast path for drag/resize: keep existing icon and widget views and change
    // only their layout positions. Full renders still refresh artwork/selection.
    void reflow(boolean animate, boolean refreshContent) {
        reflow(animate, refreshContent, null);
    }

    void reflow(boolean animate, boolean refreshContent, Tile focus) {
        if (grid.cw <= 0 || grid.ch <= 0 || board.getWidth() <= 0 || board.getHeight() <= 0) return;
        pages = arrange(items, grid.cols, grid.rows, grid.dockEnabled);
        if (focus != null && focus.page != DOCK) page = focus.page;
        page = Math.max(0, Math.min(page, pages - 1));
        dockItems.clear();
        for (Tile t : items) if (t.page == DOCK) dockItems.add(t);
        board.populate(animate, refreshContent);
        updateDots();
    }

    int lastDotMark = -1, lastDotPages = -1, lastDotColor;
    boolean lastDotPhoto;

    void updateDots() {
        int mark = prefs.getBoolean("mirror", false) ? pages - 1 - page : page;
        boolean photo = prefs.getBoolean("wallpaper", true);
        int color = photo ? Color.WHITE : ui.ink;
        if (lastDotMark == mark && lastDotPages == pages && lastDotColor == color && lastDotPhoto == photo) return;
        lastDotMark = mark;
        lastDotPages = pages;
        lastDotColor = color;
        lastDotPhoto = photo;
        dots.removeAllViews();
        dots.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        if (pages > 1) {
            LinearLayout pill = ui.line(false);
            pill.setPadding(d(6), 0, d(6), 0);
            if (photo) pill.setBackground(ui.box(0x55000000, 10));
            for (int n = 0; n < pages; n++) {
                if (pages > 11 && Math.abs(n - mark) > 3 && n != 0 && n != pages - 1) continue;
                View dot = new View(this);
                dot.setBackground(ui.box(photo ? Color.WHITE : ui.ink, 4));
                dot.setAlpha(n == mark ? 1f : .48f);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(d(n == mark ? 15 : 5), d(5));
                p.setMargins(d(3), 0, d(3), 0);
                pill.addView(dot, p);
            }
            dots.addView(pill, -2, d(17));
        }
        dots.setContentDescription((page + 1) + " / " + pages);
    }

    void performSwipe(float dx, float dy, float x) {
        int action = swipe(dx < 0, Math.abs(dx)>Math.abs(dy), dy < 0, prefs.getBoolean("mirror", false),
                page, pages, x > board.getWidth() / 2f, prefs.getInt("down", 0), ui.sheet != null);
        if (action == NEXT || action == BACK) {
            board.settle(action == NEXT ? 1 : -1);
            return;
        }
        board.settle(0);
        if (actions.selecting) return;
        switch (action) {
            case UP: case LEFT: case RIGHT:
            String target = prefs.getString("direction" + action, "");
            AppEntry assigned = apps.get(target);
            if (assigned != null && !assigned.pkg.equals(getPackageName())) catalog.launch(target);
            break;
            case SEARCH: picker.search(); break;
            case QUICK: case ALERTS:
            if (!Panels.show(action == QUICK)) {
                tell(!Panels.connected()
                        ? tr("فعّل لوحات النظام من تطبيق سول لانشر", "Enable system panels in Soul Launcher settings")
                        : tr("تعذّر فتح لوحة النظام", "System panel unavailable"));
            }
            break;
        }
    }

    void refreshGrid() {
        grid.dimensions();
        render(false);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == DEFAULT) {
            if (firstSetup) root.post(() -> {
                if (!isDestroyed()) offerUsage();
            });
            return;
        }
        if (request == USAGE) {
            if (catalog.access()) {
                prefs.edit().putBoolean("sortWhenReady", true).apply();
                catalog.reload(true);
            }
            return;
        }
        if ((request != BIND && request != CONFIG) || widgets.pending < 0) return;
        if (result != RESULT_OK) {
            widgets.abandon();
            return;
        }
        if (data != null && data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgets.pending) != widgets.pending) {
            widgets.abandon();
            tell(tr("معرّف الودجت غير مطابق", "Unexpected widget ID"));
            return;
        }
        if (request == BIND) widgets.configureWidget();
        else widgets.putWidget();
    }
}
