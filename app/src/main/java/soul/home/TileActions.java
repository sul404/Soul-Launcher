package soul.home;

import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import soul.home.Layout.Tile;

import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;
import static soul.home.Layout.combine;
import static soul.home.Layout.place;
import static soul.home.Layout.split;

/** Folders, multi-selection and contextual actions. Selection is transient. */
final class TileActions {
    private final Home home;
    final AppActions apps;
    final LinkedHashSet<Tile> chosen = new LinkedHashSet<>();
    boolean selecting;
    int placing;

    TileActions(Home home) {
        this.home = home;
        apps = new AppActions(home);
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
        int columns = Math.min(2 + home.prefs.getInt("folderColumns", 1), group.apps.size());
        if (columns < 2) return;
        GridLayout grid = new GridLayout(home);
        grid.setColumnCount(columns);
        int w = Math.max(1, Math.min(home.d(100), (home.desk.getWidth() - home.d(64)) / columns));
        int h = Math.min(home.d(98), w);
        for (String id : new ArrayList<>(group.apps)) {
            View v = home.tiles.appView(new Tile(id), w, h);
            v.setOnLongClickListener(view -> {
                memberOptions(group, id);
                return true;
            });
            grid.addView(v, w, h);
        }
        int rows = (group.apps.size() + columns - 1) / columns;
        home.ui.folder(home.views.get(group), title(group), grid, w * columns, h * rows);
    }

    private void memberOptions(Tile group, String id) {
        AppEntry entry = home.apps.get(id);
        if (entry == null || !group.apps.contains(id)) return;
        LinearLayout body = home.ui.sheet(entry.name, .48f, () -> folder(group));
        apps.rows(body, entry);
        if (!home.grid.locked) home.ui.row(body, R.drawable.ic_home_line,
                home.tr("إخراج من المجلد", "Move out of folder"), null, () -> {
            if (!home.items.contains(group) || !group.apps.remove(id)) return;
            if (!group.group()) group.name = "";
            Tile extracted = new Tile(id);
            int slot = GridPlacement.firstVacancy(home.items, extracted, home.page, home.grid.cols, home.grid.rows);
            if (slot >= 0) {
                GridPlacement.remember(home.items, home.grid.rows);
                GridPlacement.insert(home.items, extracted, home.page, home.grid.cols, slot);
            } else home.items.add(home.items.indexOf(group) + 1, extracted);
            home.ui.close();
            home.store.edited();
            home.reflow(true, true, extracted);
        });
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
        Layout.reorder(home.items, () -> {
            for (int i = 0; i < positions.size(); i++) home.items.set(positions.get(i), sorted.get(i));
        });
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
            Layout.reorder(home.items, group, () -> {
                home.items.removeAll(group);
                home.items.addAll(i == 0 ? 0 : home.items.size(), group);
            });
            completeAction(group.get(0));
        });
    }

    void options(Tile a) {
        if (!home.items.contains(a)) return;
        if (a.widget()) {
            home.board.widgetEditor.show(a);
            return;
        }
        AppEntry e = home.apps.get(a.apps.get(0));
        LinearLayout l = home.ui.sheet(a.group() ? home.tr("تعديل المجموعة", "Edit folder")
                : e == null ? home.tr("تعديل", "Edit") : e.name, a.group() ? .54f : .63f, null);
        if (!a.group()) apps.rows(l, e);
        if (home.grid.locked) {
            home.ui.section(l, home.tr("ترتيب الشاشة مقفول", "Home layout locked"));
            home.ui.row(l, R.drawable.ic_settings, home.tr("إعدادات سول", "Soul settings"), null, home.settings::settings);
            return;
        }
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
        home.ui.section(l, home.tr("اسحب إلى فراغ للنقل، أو إلى طرف أيقونة للإدراج. توقّف في وسطها للتجميع.",
                "Drop in a gap to move, at an edge to insert, or pause in the center to group."));
    }
}
