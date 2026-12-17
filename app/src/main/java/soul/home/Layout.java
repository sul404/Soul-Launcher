package soul.home;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Layout {
    static final int NONE = 0, NEXT = 1, BACK = 2, LEFT = 3, RIGHT = 4, UP = 5, SEARCH = 6, QUICK = 7, ALERTS = 8;
    // Values 1 and 2 are persisted by earlier releases.
    static final int DOWN_SEARCH = 0, SPLIT_QUICK_RIGHT = 1, SPLIT_QUICK_LEFT = 2,
            DOWN_NOTIFICATIONS = 3, DOWN_TOOLS = 4, DOWN_NONE = 5;
    static int swipe(boolean left, boolean horizontal, boolean up, boolean rtl,
            int page, int pages, boolean rightHalf, int down, boolean blocked) {
        if (blocked || page < 0 || page >= pages) return NONE;
        if (horizontal) {
            if (left != rtl && page + 1 < pages) return NEXT;
            if (left == rtl && page > 0) return BACK;
            return left ? LEFT : RIGHT;
        }
        if (up) return UP;
        switch (down) {
            case DOWN_NONE: return NONE;
            case DOWN_NOTIFICATIONS: return ALERTS;
            case DOWN_TOOLS: return QUICK;
            case SPLIT_QUICK_RIGHT: return rightHalf ? QUICK : ALERTS;
            case SPLIT_QUICK_LEFT: return rightHalf ? ALERTS : QUICK;
            default: return SEARCH;
        }
    }

    static final class Tile {
        final ArrayList<String> apps = new ArrayList<>();
        boolean pinned;
        String name = "";
        int widget = -1, w = 1, h = 1, x, y, page;
        Tile() {}
        Tile(String key) {
            apps.add(key);
        }
        boolean widget() {
            return widget >= 0;
        }
        boolean group() {
            return apps.size() > 1;
        }
    }

    // Omission from a bulk scan is not proof of uninstallation. Only remove IDs
    // confirmed absent by an independent package lookup for the same profile.
    static boolean reconcile(List<Tile> items, Collection<String> available,
            Set<String> removed, boolean reorder) {
        if (available.isEmpty()) return false;
        LinkedHashSet<String> additions = new LinkedHashSet<>(available);
        Set<String> seen = new HashSet<>();
        boolean changed = false;
        for (Iterator<Tile> it = items.iterator(); it.hasNext();) {
            Tile t = it.next();
            if (t.widget()) continue;
            for (Iterator<String> ids = t.apps.iterator(); ids.hasNext();) {
                String id = ids.next();
                if (!seen.add(id) || (!additions.remove(id) && removed.contains(id))) {
                    ids.remove();
                    changed = true;
                }
            }
            if (!t.group()) t.name = "";
            if (t.apps.isEmpty()) {
                it.remove();
                changed = true;
            }
        }
        for (String id : additions) items.add(new Tile(id));
        if (reorder) {
            Map<String, Integer> order = new HashMap<>();
            for (String id : available) order.put(id, order.size());
            List<Integer> positions = new ArrayList<>();
            List<Tile> single = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                Tile t = items.get(i);
                if (!t.widget() && !t.group() && !t.pinned) {
                    positions.add(i);
                    single.add(t);
                }
            }
            single.sort(Comparator.comparingInt(t -> order.getOrDefault(t.apps.get(0), Integer.MAX_VALUE)));
            for (int n = 0; n < positions.size(); n++) items.set(positions.get(n), single.get(n));
        }
        return changed || !additions.isEmpty() || reorder;
    }

    // Old layouts may contain enlarged icons. Keep the saved order/folders and
    // widget spans, but migrate every application/folder to one grid cell.
    static boolean normalizeAppFootprints(Collection<Tile> tiles) {
        boolean changed = false;
        for (Tile t : tiles) if (!t.widget() && (t.w != 1 || t.h != 1)) {
            t.w = t.h = 1;
            changed = true;
        }
        return changed;
    }

    // Fills pages from the bottom. Keep the logical reading order when large tiles wrap.
    static int pack(List<Tile> tiles, int cols, int rows) {
        if (cols < 1 || rows < 1) throw new IllegalArgumentException();
        normalizeAppFootprints(tiles);
        int page = 0, start = 0;
        boolean[] used = new boolean[cols * rows];
        for (Tile t : tiles) {
            int w = Math.min(cols, Math.max(1, t.w)), h = Math.min(rows, Math.max(1, t.h));
            int n = fit(used, cols, rows, start, w, h);
            if (n < 0) {
                Arrays.fill(used, false);
                page++;
                n = 0;
            }
            t.page = page;
            t.x = n % cols;
            t.y = rows - n / cols - h;
            for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) used[n + j * cols + i] = true;
            start = n + 1;
        }
        return page + 1;
    }

    static int fit(boolean[] used, int cols, int rows, int start, int w, int h) {
        outer: for (int n = start; n < used.length; n++) {
            if (n % cols + w > cols || n / cols + h > rows) continue;
            for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) if (used[n + j * cols + i]) continue outer;
            return n;
        }
        return -1;
    }

    // The workspace is packed, so an empty cell means insert at that point
    // in bottom-up reading order. Saved layouts do not need explicit gaps.
    static boolean placeInGrid(List<Tile> items, Tile held, int page, int cols, int rows, int slot) {
        Tile previous = null;
        boolean unpinned = held.page == DOCK && held.pinned;
        if (unpinned) held.pinned = false;
        for (Tile target : items) {
            if (target == held || target.page != page) continue;
            int start = (rows - target.y - Math.min(rows, target.h)) * cols + target.x;
            if (slot < start) return move(items, held, target, false, false) || unpinned;
            previous = target;
        }
        return (previous != null && move(items, held, previous, true, false)) || unpinned;
    }

    static boolean move(List<Tile> items, Tile a, Tile b, boolean after, boolean merge) {
        if (a == b || !items.contains(a) || !items.contains(b)) return false;
        if (merge && !a.widget() && !b.widget() && !a.group()) {
            items.remove(a);
            b.apps.addAll(a.apps);
        } else {
            int ai = items.indexOf(a), bi = items.indexOf(b);
            if ((after && ai == bi + 1) || (!after && ai == bi - 1)) return false;
            items.remove(a);
            items.add(items.indexOf(b) + (after ? 1 : 0), a);
        }
        return true;
    }

    static final int DOCK = -1, MAX_PINS = 4;
    static int arrange(List<Tile> tiles, int cols, int rows, boolean dock) {
        if (!dock) return pack(tiles, cols, rows);
        ArrayList<Tile> main = new ArrayList<>();
        int n = 0;
        for (Tile t : tiles) {
            if (t.pinned && !t.widget() && n<MAX_PINS) {
                t.w = t.h = 1;
                t.page = DOCK;
                t.x = n++;
                t.y = 0;
            } else main.add(t);
        }
        return pack(main, cols, rows);
    }

    static int seedDock(List<Tile> tiles) {
        int n = 0;
        for (Tile t : tiles) if (t.pinned && !t.widget()) n++;
        for (Tile t : tiles) {
            if (n >= MAX_PINS) break;
            if (t.widget() || t.group() || t.pinned) continue;
            t.pinned = true;
            n++;
        }
        return n;
    }

    static boolean place(List<Tile> all, Collection<Tile> chosen, Tile target, boolean after) {
        if (chosen.isEmpty() || chosen.contains(target) || !all.contains(target) || !all.containsAll(chosen)) return false;
        List<Tile> block = new ArrayList<>();
        for (Tile t : all) if (chosen.contains(t)) block.add(t);
        all.removeAll(block);
        all.addAll(all.indexOf(target) + (after ? 1 : 0), block);
        return true;
    }

    static Tile combine(List<Tile> all, Collection<Tile> chosen) {
        if (new HashSet<>(chosen).size() < 2 || !all.containsAll(chosen)) return null;
        for (Tile t : chosen) if (t.widget()) return null;
        Tile group = null;
        Iterator<Tile> i = all.iterator();
        while (i.hasNext()) {
            Tile t = i.next();
            if (!chosen.contains(t)) continue;
            if (group == null) group = t;
            else {
                group.apps.addAll(t.apps);
                i.remove();
            }
        }
        return group;
    }

    static void split(List<Tile> all, Tile folder) {
        if (!folder.group() || !all.contains(folder)) return;
        int idx = all.indexOf(folder);
        for (int n = 1; n < folder.apps.size(); n++) all.add(idx + n, new Tile(folder.apps.get(n)));
        folder.name = "";
        folder.apps.subList(1, folder.apps.size()).clear();
    }

    static int columns(int n) {
        return Math.max(3, Math.min(n, 6));
    }

    static int rows(int n) {
        return Math.max(4, Math.min(n, 10));
    }

    static int cells(int px, int step) {
        return 1 + Math.max(0, px - 1) / Math.max(1, step);
    }

    static int widgetSpan(int desired, int current, int grid, int cell, int minPx, int maxPx, boolean allowed) {
        if (!allowed) return current;
        int min = Math.min(grid, cells(minPx, cell));
        int max = maxPx <= 0 ? grid : Math.max(min, Math.min(grid, maxPx / Math.max(1, cell)));
        return Math.max(min, Math.min(max, desired));
    }

    private static final java.util.regex.Pattern MARKS =
            java.util.regex.Pattern.compile("[\u064B-\u065F\u0640\u0670]");
    private static final java.util.regex.Pattern SPACES = java.util.regex.Pattern.compile("\\s+");
    static String normalize(String s) {
        String text = s.trim().toLowerCase(Locale.ROOT).replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
                .replace('ٱ', 'ا').replace('ى', 'ي').replace('ة', 'ه').replace('ی', 'ي').replace('ک', 'ك');
        return SPACES.matcher(MARKS.matcher(text).replaceAll("")).replaceAll(" ").trim();
    }

    static int relevance(String name, String pkg, String query) {
        if (query.isEmpty() || name.equals(query)) return 0;
        if (name.startsWith(query)) return 1;
        if (name.contains(query)) return 2;
        return pkg.contains(query) ? 3 : -1;
    }

    static int rank(String p, String dial, String camera) {
        if (p.equals(dial) || p.endsWith(".dialer") || p.endsWith(".contacts.dialer")) return 0;
        if (p.equals(camera) || p.endsWith(".camera") || p.endsWith(".camera2") || p.equalsIgnoreCase("com.google.android.GoogleCamera")) return 1;
        if (p.equals("org.telegram.messenger") || p.equals("org.telegram.messenger.web")) return 2;
        if (p.equals("com.whatsapp") || p.equals("com.whatsapp.w4b")) return 3;
        return 4;
    }
}
