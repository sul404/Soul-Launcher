package soul.home;

import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.Switch;
import android.widget.TextView;
import java.util.Arrays;

import static soul.home.Home.alpha;

/** Shared theme, controls and navigation surface for launcher panels. */
final class HomeUi {
    private final Home home;
    final int[][] colors = {
        {0xff000000, 0xff17191c, 0xfff4f5f7, 0xffb1b5bb, 0xffdce1e7, 0xff17191c},
        {0xffbfc4cb, 0xffe2e5e9, 0xff24282d, 0xff565d65, 0xff24282d, 0xfff4f5f7},
        {0xff040711, 0xff182338, 0xffedf3ff, 0xffaabad9, 0xff6688bc, 0xff071125},
        {0xff062c2d, 0xff154343, 0xffecfaf8, 0xffa4d8d0, 0xff79cbbb, 0xff092a2a},
        {0xff030303, 0xff252525, 0xffdfb867, 0xffc7a25e, 0xffdfb867, 0xff101010},
        {0xff13182f, 0xff3f2c41, 0xfffff2f1, 0xffe3bcc9, 0xffd4aab7, 0xff281c32}
    };
    final String[] tones = {"black", "silver", "ink", "aqua", "gold", "berry"};
    int tone;
    Dialog sheet;
    boolean settingsScreen, light;
    int bg, key, ink, muted, selected, onSelected;
    Runnable refreshResults;

    HomeUi(Home home) {
        this.home = home;
    }

    void palette() {
        String mode = home.prefs.getString("theme", "black");
        tone = Arrays.asList(tones).indexOf(mode);
        if (tone < 0) tone = (home.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES ? 0 : 1;
        int[] c = colors[tone];
        bg = c[0];
        key = c[1];
        ink = c[2];
        muted = c[3];
        selected = c[4];
        onSelected = c[5];
        light = tone == 1;
        boolean wallpaper = home.prefs.getBoolean("wallpaper", true);
        Window window = home.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if (wallpaper) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        window.setNavigationBarColor(wallpaper ? Color.TRANSPARENT : bg);
        window.setStatusBarColor(wallpaper ? Color.TRANSPARENT : bg);
        int flags = 0;
        if (!wallpaper && light) {
            flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) flags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(flags);
        if (home.root != null) home.root.setBackgroundColor(wallpaper ? 0x29000000 : bg);
    }

    GradientDrawable box(int color, int radius) {
        GradientDrawable b = new GradientDrawable();
        b.setColor(color);
        b.setCornerRadius(home.d(radius));
        return b;
    }

    LinearLayout line(boolean vertical) {
        LinearLayout l = new LinearLayout(home);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.setGravity(vertical ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER_VERTICAL);
        return l;
    }

    TextView label(String s, int size, int color) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        t.setIncludeFontPadding(true);
        return t;
    }

    ImageView icon(int res, int color) {
        ImageView i = new ImageView(home);
        i.setImageResource(res);
        i.setColorFilter(color);
        return i;
    }

    void space(LinearLayout col, int size) {
        col.addView(new Space(home), 1, home.d(size));
    }

    void close() {
        if (sheet != null) {
            Dialog old = sheet;
            sheet = null;
            settingsScreen = false;
            refreshResults = null;
            old.dismiss();
        }
    }

    // The surrounding area owns dismissal. The card consumes touches between
    // icons, so tapping a gap cannot close it or launch an app underneath.
    void folder(String name, View grid, int width, int height) {
        close();
        Dialog dialog = new Dialog(home, android.R.style.Theme_Material_NoActionBar);
        sheet = dialog;
        FrameLayout outside = new FrameLayout(home);
        outside.setOnClickListener(v -> {
            if (sheet == dialog) close();
        });
        outside.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ScrollView body = new ScrollView(home);
        int pad = home.d(12);
        body.setPadding(pad, pad, pad, pad);
        body.setBackground(box(bg, 28));
        body.setClipToOutline(true);
        body.setVerticalScrollBarEnabled(false);
        body.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        body.addView(grid, new ScrollView.LayoutParams(-1, -2));
        body.setClickable(true);
        int cardHeight = Math.min(height + 2 * pad, home.desk.getHeight() * 4 / 5);
        outside.addView(body, new FrameLayout.LayoutParams(width + 2 * pad, cardHeight, Gravity.CENTER));
        dialog.setContentView(outside);
        dialog.setTitle(name);
        dialog.setOnDismissListener(d -> {
            if (sheet == dialog) sheet = null;
        });
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        outside.setBackgroundColor(0x4d000000);
        window.setDimAmount(0f);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setWindowAnimations(0);
        window.setLayout(-1, -1);
        dialog.show();
    }

    LinearLayout settingsPage(SettingsUi.Page page, String title, Runnable back) {
        home.settings.current = page;
        return openPanel(title, 1f, back, true);
    }

    LinearLayout sheet(String title, float fraction, Runnable back) {
        return openPanel(title, fraction, back, false);
    }

    LinearLayout openPanel(String title, float fraction, Runnable back, boolean fullScreen) {
        boolean reuse = fullScreen && settingsScreen && sheet != null && sheet.isShowing();
        if (!reuse) close();
        else if (sheet.getCurrentFocus() instanceof EditText) {
            InputMethodManager ime = home.getSystemService(InputMethodManager.class);
            if (ime != null) ime.hideSoftInputFromWindow(sheet.getCurrentFocus().getWindowToken(), 0);
        }
        Dialog dlg = reuse ? sheet : new Dialog(home, android.R.style.Theme_Material_NoActionBar);
        sheet = dlg;
        settingsScreen = fullScreen;
        refreshResults = null;
        LinearLayout pane = line(true);
        pane.setBackground(box(bg, fullScreen ? 0 : 30));
        int nav = !fullScreen && Build.VERSION.SDK_INT >= 35 ? home.root.getPaddingBottom() : 0;
        pane.setPadding(home.d(16), home.d(fullScreen ? 16 : 10), home.d(16), home.d(12) + nav);
        if (!fullScreen) {
            View grip = new View(home);
            grip.setBackground(box(alpha(muted, 126), 3));
            pane.addView(grip, home.d(34), home.d(4));
            space(pane, 7);
        }
        if (!title.isEmpty()) {
            LinearLayout header = line(false);
            if (back != null) {
                ImageView prev = icon(home.rtl() ? R.drawable.ic_arrow_right : R.drawable.ic_arrow_left, ink);
                prev.setPadding(home.d(11), home.d(11), home.d(11), home.d(11));
                prev.setContentDescription(home.tr("رجوع", "Back"));
                prev.setOnClickListener(v -> back.run());
                header.addView(prev, home.d(48), home.d(48));
            }
            TextView heading = label(title, fullScreen ? 24 : 20, ink);
            heading.setTypeface(Typeface.DEFAULT_BOLD);
            heading.setSingleLine();
            heading.setEllipsize(TextUtils.TruncateAt.END);
            heading.setPadding(home.d(5), 0, home.d(4), 0);
            header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
            TextView done = button(home.tr("تم", "Done"), this::close, true);
            header.addView(done, home.d(68), home.d(48));
            pane.addView(header, -1, home.d(52));
            space(pane, 12);
        }
        ScrollView scroll = new ScrollView(home);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout body = line(true);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        pane.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        dlg.setContentView(pane);
        Window win = dlg.getWindow();
        win.setGravity(fullScreen ? Gravity.CENTER : Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        win.setBackgroundDrawable(new ColorDrawable(fullScreen ? bg : Color.TRANSPARENT));
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        win.setDimAmount(fullScreen ? 0f : .28f);
        if (home.grid.reduceMotion) win.setWindowAnimations(0);
        if (fullScreen) {
            win.setWindowAnimations(0);
            win.setStatusBarColor(bg);
            win.setNavigationBarColor(bg);
            win.getDecorView().setSystemUiVisibility(light ?
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0) : 0);
            if (Build.VERSION.SDK_INT >= 30) {
                win.setDecorFitsSystemWindows(false);
                pane.setOnApplyWindowInsetsListener((v, in) -> {
                    android.graphics.Insets m = in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                    v.setPadding(home.d(16) + m.left, home.d(16) + m.top, home.d(16) + m.right, home.d(12) + m.bottom);
                    return in;
                });
            }
        }
        dlg.setCanceledOnTouchOutside(!fullScreen);
        dlg.setOnCancelListener(null);
        dlg.setOnKeyListener((dialog, key, event) -> {
            if (key != KeyEvent.KEYCODE_BACK || back == null) return false;
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && home.active) back.run();
            return true;
        });
        // Also handle system back gestures that bypass key dispatch.
        if (back != null) dlg.setOnCancelListener(d -> {
            if (sheet == dlg && home.active && !home.isFinishing()) back.run();
        });
        dlg.setOnDismissListener(d -> {
            if (sheet == dlg) {
                sheet = null;
                settingsScreen = false;
                refreshResults = null;
            }
        });
        if (!reuse) dlg.show();
        if (fullScreen) win.setLayout(-1, -1);
        else {
            int height = home.desk.getHeight() > 0 ? home.desk.getHeight() : home.getResources().getDisplayMetrics().heightPixels;
            int width = home.root.getWidth() > 0 ? home.root.getWidth() : home.getResources().getDisplayMetrics().widthPixels;
            float used = Math.min(.88f, Math.max(fraction, Math.min(1f, (float) home.d(300) / height)));
            win.setLayout(Math.min(home.d(520), width), Math.round(height * used) + nav);
        }
        pane.requestApplyInsets();
        return body;
    }

    TextView button(String title, Runnable action, boolean primary) {
        TextView t = label(title, 14, primary ? onSelected : ink);
        t.setBackground(box(primary ? selected : key, 16));
        t.setGravity(Gravity.CENTER);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    void equal(LinearLayout line, View v, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, home.d(h), 1);
        lp.setMargins(home.d(3), 0, home.d(3), 0);
        line.addView(v, lp);
    }

    void buttonRow(LinearLayout body, String[] titles, int chosenIndex, java.util.function.IntConsumer select) {
        LinearLayout choices = line(false);
        for (int i = 0; i < titles.length; i++) {
            int index = i;
            TextView b = button(titles[i], () -> select.accept(index), i == chosenIndex);
            b.setSelected(i == chosenIndex);
            equal(choices, b, 46);
        }
        body.addView(choices, -1, -2);
        space(body, 9);
    }

    LinearLayout row(LinearLayout l, int res, String title, String sub, Runnable onClick) {
        LinearLayout r = line(false);
        r.setPadding(home.d(14), home.d(10), home.d(14), home.d(10));
        r.setMinimumHeight(home.d(58));
        r.setBackground(box(key, 18));
        if (res != 0) r.addView(icon(res, ink), home.d(22), home.d(22));
        LinearLayout texts = line(true);
        texts.setPadding(home.d(12), 0, home.d(10), 0);
        texts.addView(label(title, 16, ink), -1, -2);
        if (sub != null) {
            space(texts, 1);
            texts.addView(label(sub, 13, muted), -1, -2);
        }
        r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        if (onClick != null) {
            r.addView(icon(home.rtl() ? R.drawable.ic_arrow_left : R.drawable.ic_arrow_right, muted), home.d(16), home.d(16));
            r.setOnClickListener(v -> onClick.run());
            r.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(alpha(selected, 54)), null, box(Color.WHITE, 18)));
        }
        l.addView(r, -1, -2);
        space(l, 6);
        return r;
    }

    void section(LinearLayout l, String title) {
        space(l, 9);
        TextView t = label(title, 14, muted);
        t.setPadding(home.d(5), 0, home.d(5), home.d(9));
        l.addView(t, -1, -2);
    }

    void toggle(LinearLayout l, int res, String title, String id, boolean fallback, Runnable onChange) {
        LinearLayout r = row(l, res, title, null, null);
        Switch tick = new Switch(home);
        tick.setChecked(home.prefs.getBoolean(id, fallback));
        tick.setContentDescription(title);
        tick.setThumbTintList(android.content.res.ColorStateList.valueOf(ink));
        tick.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{alpha(selected, 190), alpha(muted, 60)}));
        tick.setOnCheckedChangeListener((v, value) -> {
            home.prefs.edit().putBoolean(id, value).apply();
            onChange.run();
        });
        r.setOnClickListener(v -> tick.toggle());
        r.addView(tick, -2, home.d(40));
    }
}
