package soul.home;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import soul.home.Layout.Tile;

/** Launch components can change even when an installation remains in place.
 * The profile serial and package form a boundary, never a display label. */
final class LaunchIds {
    private LaunchIds() {}

    private static String owner(String id) {
        int bar = id.indexOf('|'), slash = id.indexOf('/');
        if (bar < 1 || slash <= bar + 1 || slash == id.length()-1) return null;
        return id.substring(0,slash);
    }

    private static Map<String,List<String>> grouped(Collection<String> ids) {
        Map<String,List<String>> groups = new HashMap<>();
        for (String id : ids) {
            String key = owner(id);
            if (key != null) groups.computeIfAbsent(key, unused -> new ArrayList<>()).add(id);
        }
        return groups;
    }

    static Map<String,String> replacements(Set<String> previous, Set<String> current,
                                           Set<String> absent, Map<String,String> targets) {
        Map<String,String> result = new HashMap<>();
        if (absent.isEmpty()) return result;
        Map<String,List<String>> before = grouped(previous), after = grouped(current);
        for (String old : absent) {
            if (current.contains(old) || !previous.contains(old)) continue;
            String key = owner(old);
            List<String> available = after.get(key);
            if (available == null) continue;
            List<String> known = before.get(key);
            // A single icon may also move to a renamed activity after an update.
            if (known.size() == 1 && available.size() == 1) {
                result.put(old, available.get(0));
                continue;
            }
            // Multi-entry packages can contain independent apps. Only pair
            // aliases pointing to the same underlying activity, one-to-one.
            String target = targets.get(old);
            if (target == null) continue;
            int missing = 0;
            for (String id : known) if (absent.contains(id) && target.equals(targets.get(id))) missing++;
            if (missing != 1) continue;
            String match = null;
            int hits = 0;
            for (String id : available) if (target.equals(targets.get(id))) {
                match = id;
                hits++;
            }
            if (hits == 1) result.put(old, match);
        }
        return result;
    }

    // Update existing tiles in place, including an old/new pair observed during
    // a two-step icon swap. Give the original folder or dock slot precedence.
    static boolean migrate(List<Tile> tiles, Map<String,String> moves) {
        if (moves.isEmpty()) return false;
        Set<String> shadowed = new HashSet<>();
        for (Tile t : tiles) for (String id : t.apps) {
            String target = moves.get(id);
            if (target != null) shadowed.add(target);
        }
        if (shadowed.isEmpty()) return false;
        java.util.Iterator<Tile> iterator = tiles.iterator();
        while (iterator.hasNext()) {
            Tile tile = iterator.next();
            if (tile.widget()) continue;
            tile.apps.removeIf(shadowed::contains);
            tile.apps.replaceAll(id -> moves.getOrDefault(id, id));
            if (!tile.group()) tile.name = "";
            if (tile.apps.isEmpty()) iterator.remove();
        }
        return true;
    }

    static String migrateSnapshot(String raw, Map<String,String> moves) {
        List<Tile> tiles = WorkspaceCodec.decode(raw);
        return tiles != null && migrate(tiles, moves) ? WorkspaceCodec.encode(tiles) : raw;
    }
}
