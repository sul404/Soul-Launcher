package soul.home;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONTokener;
import soul.home.Layout.Tile;

import static soul.home.Layout.MAX_PINS;

/** Reads the existing v2 rows. Optional fields add a folder label and a logical grid location. */
final class WorkspaceCodec {
    private WorkspaceCodec() {}

    static String encode(List<Tile> items) {
        JSONArray data = new JSONArray();
        for (Tile t : items) {
            JSONArray row = new JSONArray().put(t.widget() ? t.w : 1).put(t.widget() ? t.h : 1)
                    .put(t.widget).put(new JSONArray(t.apps)).put(!t.widget() && t.pinned);
            if (t.cell != null || (t.group() && !t.name.isEmpty())) row.put(t.group() ? t.name : "");
            if (t.cell != null) row.put(new JSONArray().put(t.cell.page).put(t.cell.column).put(t.cell.bottom));
            data.put(row);
        }
        return data.toString();
    }

    static String label(String value) {
        String text = value.replace('\n', ' ').replace('\r', ' ').trim();
        int length = Math.min(32, text.codePointCount(0, text.length()));
        return text.substring(0, text.offsetByCodePoints(0, length));
    }

    private static boolean validId(String id) {
        int divider = id.indexOf('|'), slash = id.indexOf('/', divider + 1);
        if (divider <= 0 || slash <= divider + 1 || slash >= id.length() - 1) return false;
        try {
            Long.parseLong(id.substring(0, divider));
            return true;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    // A single invalid row must not replace the live workspace with a partial prefix.
    static List<Tile> decode(String saved) {
        if (saved == null) return null;
        try {
            JSONTokener input = new JSONTokener(saved);
            Object value = input.nextValue();
            if (!(value instanceof JSONArray) || input.nextClean() != 0) return null;
            JSONArray data = (JSONArray)value;
            ArrayList<Tile> result = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            Set<Integer> widgets = new HashSet<>();
            int pins = 0;
            for (int i = 0; i < data.length(); i++) {
                JSONArray row = data.getJSONArray(i);
                JSONArray apps = row.getJSONArray(3);
                Tile t = new Tile();
                t.widget = row.getInt(2);
                if (t.widget()) {
                    if (t.widget == 0 || apps.length() != 0) return null;
                    if (!widgets.add(t.widget)) continue;
                    t.w = Math.max(1, Math.min(6, row.getInt(0)));
                    t.h = Math.max(1, Math.min(10, row.getInt(1)));
                } else {
                    if (apps.length() == 0 || t.widget != -1) return null;
                    for (int k = 0; k < apps.length(); k++) {
                        String id = apps.getString(k);
                        if (!validId(id)) return null;
                        if (ids.add(id)) t.apps.add(id);
                    }
                    if (t.apps.isEmpty()) continue;
                    if (t.group()) t.name = label(row.optString(5, ""));
                    if (row.optBoolean(4, false) && pins < MAX_PINS) {
                        t.pinned = true;
                        pins++;
                    }
                }
                // Corrupt coordinates should only trigger automatic placement of
                // this tile. Earlier versions have no position field.
                JSONArray location = row.optJSONArray(6);
                if (location != null && location.length() == 3) {
                    int page = location.optInt(0, -1), x = location.optInt(1, -1), bottom = location.optInt(2, -1);
                    if (page >= 0 && page < data.length() && x >= 0 && x < 6 && bottom >= 0 && bottom < 10)
                        t.cell = new GridPlacement.Cell(page, x, bottom);
                }
                result.add(t);
            }
            return result;
        } catch (JSONException | NumberFormatException invalid) {
            return null;
        }
    }

    static List<Tile> recover(String primary, String backup) {
        List<Tile> result = decode(primary);
        if (result != null && !result.isEmpty()) return result;
        List<Tile> previous = decode(backup);
        if (previous != null && !previous.isEmpty()) return previous;
        // Older installations have no backup. Salvage complete rows only if the
        // outer array is readable, then revalidate identities and the dock limit.
        if (primary != null) try {
            JSONArray rows = new JSONArray(primary);
            JSONArray intact = new JSONArray();
            for (int i = 0; i < rows.length(); i++) {
                JSONArray row = rows.optJSONArray(i);
                if (row != null && decode(new JSONArray().put(row).toString()) != null) intact.put(row);
            }
            List<Tile> partial = decode(intact.toString());
            if (partial != null) return partial;
        } catch (JSONException invalid) {
            // No complete snapshot. Discovery will rebuild the application tiles.
        }
        return new ArrayList<>();
    }

    // Store the positions on screen even if the item had never been dragged.
    static String capture(List<Tile> live, int rows) {
        List<Tile> copy = decode(encode(live));
        if (copy == null || copy.size() != live.size()) return null;
        for (int i = 0; i < copy.size(); i++) {
            Tile t = live.get(i);
            if (t.page != Layout.DOCK) copy.get(i).cell = GridPlacement.Cell.of(t, rows);
        }
        return encode(copy);
    }

    // Only the current inventory is authoritative. Deleted widget IDs cannot
    // be rebound. Additions retain their own grouping and widget sizes.
    static List<Tile> mergeSaved(String raw, List<Tile> live) {
        List<Tile> snapshot = decode(raw);
        List<Tile> additions = decode(encode(live));
        if (snapshot == null || snapshot.isEmpty() || additions == null || live.isEmpty()) return null;
        Set<String> current = inventory(live);
        Set<String> remaining = new HashSet<>(current);
        ArrayList<Tile> result = new ArrayList<>();
        int pins = 0;
        for (List<Tile> source : java.util.Arrays.asList(snapshot, additions)) {
            for (Tile tile : source) {
                if (tile.widget()) {
                    if (!remaining.remove("widget:" + tile.widget)) continue;
                } else {
                    tile.apps.removeIf(id -> !remaining.remove(id));
                    if (tile.apps.isEmpty()) continue;
                    if (!tile.group()) tile.name = "";
                    if (tile.pinned && ++pins > MAX_PINS) tile.pinned = false;
                }
                result.add(tile);
            }
        }
        return remaining.isEmpty() && current.equals(inventory(result)) ? result : null;
    }

    static Set<String> inventory(List<Tile> tiles) {
        Set<String> ids = new HashSet<>();
        for (Tile t : tiles) {
            if (t.widget()) ids.add("widget:" + t.widget);
            else ids.addAll(t.apps);
        }
        return ids;
    }
}
