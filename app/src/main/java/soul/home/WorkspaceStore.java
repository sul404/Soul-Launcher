package soul.home;

import android.content.ComponentName;
import android.content.SharedPreferences;
import android.os.UserHandle;
import android.os.UserManager;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import soul.home.Layout.Tile;

/** Persistence boundary for application labels, ordering, pins, folders and widget IDs. */
final class WorkspaceStore {
    private final Home home;

    WorkspaceStore(Home home) {
        this.home = home;
    }

    private static final String CURRENT = "tiles", BACKUP = "tilesPrevious", UNDO = "tilesUndo";
    private Set<String> lastInventory = Collections.emptySet();
    private String lastSnapshot;

    void save() {
        persist(false);
    }

    void edited() {
        persist(true);
    }

    private void persist(boolean userEdit) {
        if (home.items.isEmpty() && !userEdit) return;
        GridPlacement.compactPages(home.items, home.prefs.getBoolean("dock", false));
        String next = WorkspaceCodec.encode(home.items);
        if (next.equals(lastSnapshot)) return;
        Set<String> inventory = WorkspaceCodec.inventory(home.items);
        boolean compatible = lastSnapshot != null && inventory.equals(lastInventory);
        SharedPreferences.Editor change = home.prefs.edit().putString(CURRENT, next)
                .putString(BACKUP, compatible ? lastSnapshot : next);
        if (userEdit) change.putBoolean("tilesEdited", true);
        if (userEdit && compatible) change.putString(UNDO, lastSnapshot);
        else change.remove(UNDO);
        change.apply();
        lastInventory = inventory;
        lastSnapshot = next;
    }

    void restore() {
        String primary = home.prefs.getString(CURRENT, null);
        String backup = home.prefs.getString(BACKUP, null);
        List<Tile> restored = WorkspaceCodec.recover(primary, backup);
        if (restored.isEmpty()) return;
        home.items.clear();
        home.items.addAll(restored);
        GridPlacement.compactPages(restored, home.prefs.getBoolean("dock", false));
        lastInventory = WorkspaceCodec.inventory(restored);
        lastSnapshot = WorkspaceCodec.encode(restored);
        if (!lastSnapshot.equals(primary) || backup == null) {
            home.prefs.edit().putString(CURRENT, lastSnapshot).putString(BACKUP, lastSnapshot).remove(UNDO).apply();
        }
    }

    // Catalog identity changes are not user edits. Rewrite all references in
    // one preferences transaction without expiring a compatible Undo.
    boolean migrate(java.util.Map<String,String> moves) {
        if (!LaunchIds.migrate(home.items, moves)) return false;
        SharedPreferences.Editor change = home.prefs.edit();
        for (String key : new String[]{BACKUP, UNDO, "savedLayout"}) {
            String raw = home.prefs.getString(key, null);
            if (raw != null) change.putString(key, LaunchIds.migrateSnapshot(raw, moves));
        }
        for (int action : new int[]{Layout.LEFT, Layout.RIGHT, Layout.UP}) {
            String key = "direction" + action;
            String next = moves.get(home.prefs.getString(key, ""));
            if (next != null) change.putString(key, next);
        }
        for (java.util.Map.Entry<String,String> replacement : moves.entrySet()) {
            String old = replacement.getKey(), next = replacement.getValue();
            if (home.prefs.contains("favorite:" + old))
                change.putBoolean("favorite:" + next, home.prefs.getBoolean("favorite:" + old, false));
            if (home.prefs.contains("alias:" + old))
                change.putString("alias:" + next, home.prefs.getString("alias:" + old, ""));
            change.remove("favorite:" + old).remove("alias:" + old);
        }
        lastSnapshot = WorkspaceCodec.encode(home.items);
        lastInventory = WorkspaceCodec.inventory(home.items);
        change.putString(CURRENT, lastSnapshot).apply();
        return true;
    }

    void checkpoint() {
        String saved = WorkspaceCodec.capture(home.items, home.grid.rows);
        if (saved == null || home.items.isEmpty()) {
            home.tell(home.tr("انتظر تحميل الشاشة", "Wait for Home to load"));
            return;
        }
        home.prefs.edit().putString("savedLayout", saved).putLong("savedAt", System.currentTimeMillis()).apply();
        home.settings.saved();
        home.tell(home.tr("انحفظ الترتيب", "Layout saved"));
    }

    void restoreCheckpoint() {
        String previous = WorkspaceCodec.capture(home.items, home.grid.rows);
        List<Tile> restored = WorkspaceCodec.mergeSaved(home.prefs.getString("savedLayout", null), home.items);
        if (previous == null || restored == null) {
            home.tell(home.tr("تعذّر استرجاع الترتيب", "Could not restore layout"));
            return;
        }
        home.ui.close();
        home.board.cancelDrag();
        home.board.widgetEditor.dismiss();
        home.items.clear();
        home.items.addAll(restored);
        home.page = 0;
        edited();
        home.prefs.edit().putString(UNDO, previous).apply();
        home.render(false);
        home.tell(home.tr("رجع الترتيب المحفوظ", "Layout restored"));
    }

    boolean canUndo() {
        return home.prefs.contains(UNDO);
    }

    void undo() {
        List<Tile> previous = WorkspaceCodec.decode(home.prefs.getString(UNDO, null));
        if (previous == null || !WorkspaceCodec.inventory(previous).equals(WorkspaceCodec.inventory(home.items))) {
            home.prefs.edit().remove(UNDO).apply();
            home.tell(home.tr("تغيّرت التطبيقات أو الودجات", "Apps or widgets changed"));
            home.settings.settings();
            return;
        }
        home.ui.close();
        home.board.cancelDrag();
        home.items.clear();
        home.items.addAll(previous);
        save();
        home.prefs.edit().remove(UNDO).apply();
        home.render(false);
        home.tell(home.tr("رجعنا الترتيب السابق", "Previous layout restored"));
    }

    // Reconstruct launchable personal tiles directly from the saved layout.
    // Other profiles stay paused until Android confirms they are accessible.
    void restoreLocalApps() {
        if (home.items.isEmpty()) return;
        UserHandle me = android.os.Process.myUserHandle();
        try {
            long serial = home.getSystemService(UserManager.class).getSerialNumberForUser(me);
            String prefix = serial + "|";
            org.json.JSONObject names = new org.json.JSONObject(home.prefs.getString("localNames", "{}"));
            for (Tile tile : home.items) for (String id : tile.apps) {
                if (!id.startsWith(prefix)) continue;
                ComponentName component = ComponentName.unflattenFromString(id.substring(prefix.length()));
                if (component != null) home.apps.put(id, new AppEntry(null, serial, component, me,
                        names.optString(id, component.getPackageName())));
            }
        } catch (org.json.JSONException|RuntimeException unavailable) {
            android.util.Log.w("SoulHome", "Cannot restore saved app labels", unavailable);
        }
    }

    void saveLocalNames() {
        org.json.JSONObject names = new org.json.JSONObject();
        try {
            for (AppEntry e : home.apps.values()) if (e.user.equals(android.os.Process.myUserHandle())) names.put(e.id, e.name);
            home.prefs.edit().putString("localNames", names.toString()).apply();
        } catch (org.json.JSONException ignored) {}
    }
}
