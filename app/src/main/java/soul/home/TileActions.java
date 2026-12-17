package soul.home;

import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import soul.home.Layout.Tile;

import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;
import static soul.home.Layout.combine;
import static soul.home.Layout.place;
import static soul.home.Layout.split;

/** Folders, multi-selection and contextual actions. Selection is transient. */
final class TileActions {
    private final Home home;
    final LinkedHashSet<Tile> chosen = new LinkedHashSet<>();
    boolean selecting;
    int placing;

    TileActions(Home home) {
        this.home = home;
    }

    void lockNotice() {
        home.tell(home.tr("السحب مقفول. تقدر تفتحه من إعدادات الشبكة", "Drag locked. Unlock in Grid & icons."));
    }

    String title(Tile folder) {
        return folder.name.isEmpty() ? home.tr("مجلد", "Folder") : folder.name;
    }

    void rename(Tile group) {
        LinearLayout body = home.ui.sheet(home.tr("اسم المجلد", "Folder name"), .46f, () -> options(group));
        EditText field = new EditText(home);
        field.setTextColor(home.ui.ink);
        field.setHintTextColor(home.ui.muted);
        field.setHint(home.tr("مجلد", "Folder"));
        field.setSingleLine();
        field.setText(group.name);
        field.selectAll();
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        body.addView(field, -1, home.d(56));
        Runnable save = () -> {
            if (home.items.contains(group) && group.group()) {
                group.name = WorkspaceCodec.label(field.getText().toString());
                home.store.edited();
                home.render(false);
            }
            home.ui.close();
        };
        field.setOnEditorActionListener((v, id, event) -> {
            save.run();
            return true;
        });
        home.ui.space(body, 12);
        body.addView(home.ui.button(home.tr("حفظ الاسم", "Save name"), save, true), -1, home.d(48));
        field.requestFocus();
    }

    void folder(Tile group) {
        LinearLayout l = home.ui.sheet(title(group), Math.min(.78f, .21f+.145f * ((group.apps.size() + 2) / 3)), null);
        GridLayout grid = new GridLayout(home);
        grid.setColumnCount(3);
        l.addView(grid, -1, -2);
        int w = (Math.min(home.d(520), home.root.getWidth()) - home.d(36)) / 3;
        for (String id : new ArrayList<>(group.apps)) {
            View v = home.tiles.appView(new Tile(id), w, home.d(98));
            v.setOnLongClickListener(a -> {
                if (home.grid.locked) {
                    lockNotice();
                    return true;
                }
                if (!home.items.contains(group) || !group.apps.remove(id)) return true;
                if (!group.group()) group.name = "";
                home.items.add(home.items.indexOf(group) + 1, new Tile(id));
                home.ui.close();
                home.store.edited();
                home.render(true);
                return true;
            });
            grid.addView(v, w, home.d(98));
        }
    }

    void startSelection(Tile t) {
        home.ui.close();
        selecting = true;
        chosen.clear();
        placing = 0;
        if (t != null) chosen.add(t);
        selectionBar();
        home.refreshGrid();
    }

    void selectionBar() {
        home.commands.removeAllViews();
        home.commands.setBackground(home.ui.box(home.ui.bg, 20));
        home.commands.setPadding(home.d(6), 0, home.d(6), 0);
        home.commands.setVisibility(View.VISIBLE);
        home.ui.equal(home.commands, home.ui.button(home.tr("إلغاء", "Cancel"), this::endSelection, false), 46);
        String count = placing == 0 ? home.tr("المحدد ", "Selected ") + chosen.size() :
        (placing < 0 ? home.tr("اضغط قبل", "Before…") : home.tr("اضغط بعد", "After…"));
        TextView info = home.ui.label(count, 14, home.ui.ink);
        info.setGravity(Gravity.CENTER);
        home.ui.equal(home.commands, info, 46);
        home.ui.equal(home.commands, home.ui.button(home.tr("خيارات", "Options"), this::selectionMenu, true), 46);
    }

    void endSelection() {
        home.ui.close();
        selecting = false;
        placing = 0;
        chosen.clear();
        home.commands.setVisibility(View.GONE);
        home.refreshGrid();
        home.board.flush();
    }

    void select(Tile t) {
        if (placing != 0) {
            if (chosen.contains(t) || t.page == DOCK) {
                home.tell(home.tr("اختر مكاناً آخر في الشبكة", "Choose another grid tile"));
                return;
            }
            for (Tile a : chosen) a.pinned = false;
            place(home.items, chosen, t, placing > 0);
            completeAction(chosen.iterator().next());
            return;
        }
        if (!chosen.add(t)) chosen.remove(t);
        selectionBar();
        home.board.refreshTile(t);
    }

    void completeAction(Tile target) {
        home.store.edited();
        endSelection();
        if (target != null && target.page != DOCK && target.page != home.page) {
            home.page = target.page;
            home.render(false);
        }
    }

    void alphabetize(Collection<Tile> selectedTiles) {
        Collator collator = Collator.getInstance();
        List<Tile> sorted = new ArrayList<>(selectedTiles);
        sorted.sort((a, b) -> {
            AppEntry x = home.apps.get(a.apps.get(0)), y = home.apps.get(b.apps.get(0));
            return collator.compare(x == null ? "" : x.name, y == null ? "" : y.name);
        });
        ArrayList<Integer> positions = new ArrayList<>();
        for (int i = 0; i < home.items.size(); i++) if (selectedTiles.contains(home.items.get(i))) positions.add(i);
        for (int i = 0; i < positions.size(); i++) home.items.set(positions.get(i), sorted.get(i));
    }

    void selectionMenu() {
        LinearLayout l = home.ui.sheet(home.tr("ترتيب المحدد", "Arrange selection"), .59f, null);
        home.ui.row(l, R.drawable.ic_check, home.tr("تحديد تطبيقات الصفحة", "Select apps on page"), null, () -> {
            for (Tile t : home.items) if (t.page == home.page && !t.widget()) chosen.add(t);
            placing = 0;
            home.ui.close();
            selectionBar();
            home.render(false);
        });
        if (chosen.isEmpty()) return;
        boolean canGroup = chosen.size() >= 2;
        for (Tile t : chosen) if (t.widget()) canGroup = false;
        if (canGroup) {
            home.ui.row(l, R.drawable.ic_shapes, home.tr("جمع بمجلد", "Group into folder"), null, () -> completeAction(combine(home.items, chosen)));
            home.ui.row(l, R.drawable.ic_menu, home.tr("ترتيب المحدد أبجدياً", "Sort selected by name"), null, () -> {
                alphabetize(chosen);
                completeAction(null);
            });
        }
        home.ui.row(l, R.drawable.ic_swap, home.tr("نقل بجانب تطبيق", "Move next to an app"), home.tr("اختر الجهة، ثم اضغط على موقع بالشبكة", "Choose a side, then tap a grid tile"), null);
        home.ui.buttonRow(l, new String[]{home.tr("قبله", "Before"), home.tr("بعده", "After")}, -1, i -> {
            placing = i == 0 ? -1 : 1;
            home.ui.close();
            selectionBar();
        });
        home.ui.buttonRow(l, new String[]{home.tr("إلى البداية", "To start"), home.tr("إلى النهاية", "To end")}, -1, i -> {
            List<Tile> group = new ArrayList<>();
            for (Tile t : home.items) if (chosen.contains(t)) {
                t.pinned = false;
                group.add(t);
            }
            home.items.removeAll(group);
            home.items.addAll(i == 0 ? 0 : home.items.size(), group);
            completeAction(group.get(0));
        });
    }

    void options(Tile a) {
        if (!home.items.contains(a)) return;
        AppEntry e = a.apps.isEmpty() ? null : home.apps.get(a.apps.get(0));
        LinearLayout l = home.ui.sheet(a.widget() ? home.tr("حجم الودجت", "Widget size") : a.group() ? home.tr("تعديل المجموعة", "Edit folder") : e == null ? home.tr("تعديل", "Edit") : e.name, .56f, null);
        if (a.widget() && a.page != DOCK) {
            TextView count = home.ui.label(a.w + " × " + a.h, 20, home.ui.ink);
            count.setGravity(Gravity.CENTER);
            l.addView(count, -1, home.d(38));
            home.widgets.finishResize();
            ArrayList<Runnable> states = new ArrayList<>();
            Runnable update = () -> {
                home.store.edited();
                for (Runnable state : states) state.run();
                count.setText(String.format(Locale.ROOT, "%d × %d", a.w, a.h));
            };
            for (boolean horizontal : new boolean[]{true, false}) {
                LinearLayout r = home.ui.line(false);
                String axis = horizontal ? home.tr("العرض", "Width") : home.tr("الارتفاع", "Height");
                r.addView(home.ui.label(axis, 16, home.ui.ink), new LinearLayout.LayoutParams(0, -2, 1));
                for (int sign : new int[]{-1, 1}) {
                    TextView b = home.ui.button(sign < 0 ? "−" : "+", () -> {
                        home.widgets.resize(a, a.w + (horizontal ? sign : 0), a.h + (horizontal ? 0 : sign));
                        update.run();
                    }, false);
                    b.setTextSize(21);
                    b.setContentDescription(axis + (sign < 0 ? " −" : " +"));
                    Runnable state = () -> {
                        boolean enabled = home.widgets.canResize(a, horizontal, sign);
                        b.setEnabled(enabled);
                        b.setAlpha(enabled ? 1f : .38f);
                    };
                    states.add(state);
                    state.run();
                    r.addView(b, home.d(62), home.d(48));
                    r.addView(new Space(home), home.d(6), 1);
                }
                l.addView(r, -1, home.d(50));
            }
            home.ui.space(l, 6);
        }
        if (a.widget()) home.ui.row(l, R.drawable.ic_undo_2, home.tr("إزالة الودجت", "Remove widget"), null, () -> {
            if (!home.items.remove(a)) return;
            home.widgets.hosts.remove(a.widget);
            home.store.edited();
            home.ui.close();
            home.render(true);
            home.widgets.release(a.widget);
        });
        if (a.group()) home.ui.row(l, R.drawable.ic_menu, home.tr("تسمية المجلد", "Rename folder"), title(a), () -> rename(a));
        if (a.group()) home.ui.row(l, R.drawable.ic_shapes, home.tr("فك المجموعة", "Ungroup"), null, () -> {
            split(home.items, a);
            home.store.edited();
            home.ui.close();
            home.render(true);
        });
        if (home.grid.dockEnabled && !a.widget()) home.ui.row(l, R.drawable.ic_home_line, a.pinned ? home.tr("إرجاع للشبكة", "Move to grid") : home.tr("تثبيت بالدوك", "Pin to dock"), null, () -> {
            if (!a.pinned && home.dockItems.size() >= MAX_PINS) {
                home.tell(home.tr("الدوك ممتلئ. اسحب الأيقونة لطرف أيقونة مثبتة لتبديلها.", "Dock full. Drag to the edge of a pinned icon to replace it."));
                return;
            }
            a.pinned = !a.pinned;
            home.ui.close();
            home.store.edited();
            home.render(false);
            if (!a.pinned && home.page != a.page) {
                home.page = a.page;
                home.render(false);
            }
        });
        home.ui.row(l, R.drawable.ic_check, home.tr("تحديد عدة عناصر", "Select multiple"), null, () -> startSelection(a));
        home.ui.row(l, R.drawable.ic_settings, home.tr("إعدادات سول", "Soul settings"), null, home.settings::settings);
        if (a.widget()) home.ui.section(l, home.tr("اضغط مطوّلاً واسحب الزاوية العلوية لتغيير حجم الودجت.", "Hold and drag the upper end corner to resize the widget."));
        else home.ui.section(l, home.tr("اضغط مطوّلاً للنقل. توقّف في الوسط للتجميع أو عند الطرف لإفساح مكان.", "Hold to move. Hover at the center to group or the edge to insert."));
    }
}
