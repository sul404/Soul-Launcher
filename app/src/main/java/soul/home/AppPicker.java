package soul.home;

import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static soul.home.Layout.SEARCH;
import static soul.home.Layout.normalize;
import static soul.home.Layout.relevance;

/** Search and assignment share an adapter, but only explicit search can open a browser. */
final class AppPicker {
    private final Home home;

    AppPicker(Home home) {
        this.home = home;
    }

    void pick(int action) {
        appList(action);
    }

    void search() {
        appList(SEARCH);
    }

    void appList(int action) {
        boolean search = action == SEARCH;
        LinearLayout body = search ? home.ui.sheet(home.tr("بحث", "Search"), .76f, null) : home.ui.settingsPage(SettingsUi.Page.GESTURES, home.settings.direction(action), home.settings::gestures);
        ScrollView scroll = (ScrollView) body.getParent();
        LinearLayout pane = (LinearLayout) scroll.getParent();
        pane.removeView(scroll);
        EditText field = new EditText(home);
        field.setSingleLine();
        field.setTextColor(home.ui.ink);
        field.setHintTextColor(home.ui.muted);
        field.setHint(search ? home.tr("ابحث عن تطبيق أو في الويب", "App or web search") : home.tr("اسم التطبيق", "App name"));
        field.setBackground(home.ui.box(home.ui.key, 18));
        field.setPadding(home.d(16), 0, home.d(16), 0);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        pane.addView(field, -1, home.d(54));
        home.ui.space(pane, 8);
        if (!search) home.ui.row(pane, R.drawable.ic_undo_2, home.tr("إلغاء الاختصار", "Unassign"), null, () -> {
            home.prefs.edit().remove("direction" + action).apply();
            home.settings.gestures();
        });
        ListView list = new ListView(home);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        pane.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        ArrayList<AppEntry> matches = new ArrayList<>();
        BaseAdapter adapter = new BaseAdapter() {
            public int getCount() {
                return matches.size();
            }
            public AppEntry getItem(int n) {
                return matches.get(n);
            }
            public long getItemId(int n) {
                return n;
            }
            public View getView(int n, View convert, ViewGroup parent) {
                LinearLayout r = (LinearLayout) convert;
                if (r == null) {
                    r = home.ui.line(false);
                    r.setPadding(home.d(10), home.d(10), home.d(10), home.d(10));
                    r.addView(new ImageView(home), home.d(38), home.d(38));
                    TextView name = home.ui.label("", 16, home.ui.ink);
                    name.setPadding(home.d(14), 0, home.d(14), 0);
                    r.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
                }
                AppEntry e = getItem(n);
                ImageView im = (ImageView) r.getChildAt(0);
                TextView name = (TextView) r.getChildAt(1);
                im.clearColorFilter();
                if (e != null) {
                    home.artwork.load(im, e);
                    name.setText(e.name);
                }
                else {
                    im.setTag(null);
                    im.setImageResource(R.drawable.ic_search);
                    im.setColorFilter(home.ui.ink);
                    name.setText(home.tr("البحث في الويب", "Search the web"));
                }
                return r;
            }
        };
        list.setAdapter(adapter);
        List<ArrayList<AppEntry>> groups = Arrays.asList(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        Runnable update = () -> {
            String q = normalize(field.getText().toString());
            matches.clear();
            for (ArrayList<AppEntry> bucket : groups) bucket.clear();
            for (AppEntry e : home.apps.values()) {
                if (!search && e.pkg.equals(home.getPackageName())) continue;
                int score = relevance(e.search, e.packageSearch, q);
                if (score >= 0) groups.get(score).add(e);
            }
            for (ArrayList<AppEntry> bucket : groups) matches.addAll(bucket);
            if (search && matches.isEmpty() && !q.isEmpty()) matches.add(null);
            adapter.notifyDataSetChanged();
            list.setSelection(0);
        };
        java.util.function.IntConsumer choose = n -> {
            if (n < 0 || n >= matches.size()) return;
            AppEntry e = matches.get(n);
            if (e == null) web(field.getText().toString());
            else if (search) home.catalog.launch(e.id);
            else {
                home.prefs.edit().putString("direction" + action, e.id).apply();
                home.settings.gestures();
            }
        };
        list.setOnItemClickListener((p, v, i, id) -> choose.accept(i));
        if (search) list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= matches.size()) return false;
            AppEntry entry = matches.get(position);
            if (entry == null) return false;
            home.actions.apps.fromSearch(entry);
            return true;
        });
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                update.run();
            }
        });
        field.setOnEditorActionListener((v, id, ev) -> {
            if ((ev == null || ev.getAction() == KeyEvent.ACTION_DOWN) && !field.getText().toString().trim().isEmpty()) choose.accept(0);
            return true;
        });
        home.ui.refreshResults = update;
        update.run();
        field.requestFocus();
        home.ui.sheet.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        field.post(() -> {
            InputMethodManager ime = home.getSystemService(InputMethodManager.class);
            if (ime != null && field.isAttachedToWindow() && field.hasFocus()) ime.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    void web(String text) {
        if (text.trim().isEmpty()) return;
        Uri url = new Uri.Builder().scheme("https").authority("www.google.com").path("/search").appendQueryParameter("q", text.trim()).build();
        try {
            home.startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE));
            home.ui.close();
        }
        catch (RuntimeException e) {
            home.tell(home.tr("لم يتم العثور على متصفح", "No browser available"));
        }
    }
}
