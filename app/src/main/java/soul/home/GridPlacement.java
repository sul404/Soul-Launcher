package soul.home;

import java.util.List;
import java.util.TreeMap;
import soul.home.Layout.Tile;

import static soul.home.Layout.DOCK;

/** Logical columns start at the reading edge. Row zero is the bottom row. */
final class GridPlacement {
    private GridPlacement() {}

    static final class Cell {
        final int page, column, bottom;

        Cell(int page, int column, int bottom) {
            this.page = page;
            this.column = column;
            this.bottom = bottom;
        }

        static Cell of(Tile tile, int rows) {
            return new Cell(tile.page, tile.x, rows - tile.y - Math.min(tile.h, rows));
        }
    }

    private static final class Page {
        final boolean[] used;
        int firstFree, number, occupants;

        Page(int size) {
            used = new boolean[size];
        }

        void occupy(Tile t, int page, int slot, int cols, int rows) {
            occupants++;
            t.page = page;
            t.x = slot % cols;
            int w = Math.min(cols, t.w), h = Math.min(rows, t.h);
            t.y = rows - slot / cols - h;
            for (int row = 0; row < h; row++)
                for (int col = 0; col < w; col++) used[slot + row * cols + col] = true;
            while (firstFree < used.length && used[firstFree]) firstFree++;
        }

        boolean fits(int slot, int cols, int rows, int w, int h) {
            if (slot < firstFree || slot % cols + w > cols || slot / cols + h > rows) return false;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                if (used[slot + y * cols + x]) return false;
            return true;
        }
    }

    // An empty physical page has no record of its own. Renumber saved anchors
    // before filling holes, otherwise the next install can recreate a deleted
    // page ahead of a sparsely occupied one. Dock anchors cannot keep a page alive.
    static boolean compactPages(List<Tile> items, boolean dockEnabled) {
        TreeMap<Integer, Integer> live = new TreeMap<>();
        for (Tile t : items) {
            if (t.cell == null || t.cell.page < 0 || (dockEnabled && t.pinned && !t.widget())) continue;
            live.put(t.cell.page, 0);
        }
        int next = 0;
        for (java.util.Map.Entry<Integer, Integer> e : live.entrySet()) e.setValue(next++);
        boolean changed = false;
        for (Tile t : items) {
            Cell c = t.cell;
            if (c == null || c.page < 0) continue;
            Integer destination = live.get(c.page);
            if (destination == null) {
                Integer adjacent = live.ceilingKey(c.page);
                destination = adjacent == null ? Math.max(0, next - 1) : live.get(adjacent);
            }
            if (c.page != destination) {
                t.cell = new Cell(destination, c.column, c.bottom);
                changed = true;
            }
        }
        return changed;
    }

    // Reserve saved rectangles first. A growing widget can displace an app, but
    // neither collisions nor a narrower grid may silently discard any item.
    static int pack(List<Tile> tiles, int cols, int rows) {
        if (cols < 1 || rows < 1) throw new IllegalArgumentException();
        Layout.normalizeAppFootprints(tiles);
        compactPages(tiles, false);
        TreeMap<Integer, Page> pages = new TreeMap<>();
        for (Tile t : tiles) {
            t.page = -1;
            t.w = Math.max(1, t.w);
            t.h = Math.max(1, t.h);
        }
        for (int pass = 0; pass < 2; pass++) for (Tile t : tiles) {
            Cell cell = t.cell;
            if (cell == null || t.widget() != (pass == 0) || cell.page < 0) continue;
            int w = Math.min(cols, t.w), h = Math.min(rows, t.h);
            if (cell.column < 0 || cell.column > cols - w || cell.bottom < 0 || cell.bottom > rows - h) continue;
            Page p = pages.computeIfAbsent(cell.page, key -> new Page(cols * rows));
            int slot = cell.bottom * cols + cell.column;
            if (p.fits(slot, cols, rows, w, h)) p.occupy(t, cell.page, slot, cols, rows);
        }

        // A wide widget can skip a cell or even a page. Only skip a page for
        // subsequent items once every cell is occupied.
        int firstPage = 0;
        for (Tile t : tiles) {
            if (t.page >= 0) continue;
            int w = Math.min(cols, t.w), h = Math.min(rows, t.h);
            search: for (int n = firstPage; ; n++) {
                Page p = pages.computeIfAbsent(n, key -> new Page(cols * rows));
                if (n == firstPage && p.firstFree == p.used.length) firstPage++;
                for (int slot = p.firstFree; slot < p.used.length; slot++) {
                    if (!p.fits(slot, cols, rows, w, h)) continue;
                    p.occupy(t, n, slot, cols, rows);
                    break search;
                }
            }
        }
        // Drop wholly empty pages after removals, never the gaps inside a page.
        int count = 0;
        for (Page p : pages.values()) if (p.occupants > 0) p.number = count++;
        for (Tile t : tiles) t.page = pages.get(t.page).number;
        return Math.max(1, count);
    }

    static void remember(List<Tile> items, int rows) {
        for (Tile t : items) if (t.page != DOCK) t.cell = Cell.of(t, rows);
    }

    static boolean free(List<Tile> items, Tile held, int page, int cols, int rows, int slot) {
        if (page < 0 || slot < 0 || slot >= cols * rows) return false;
        int left = slot % cols, right = left + Math.min(held.w, cols);
        int bottom = rows - slot / cols, top = bottom - Math.min(held.h, rows);
        if (right > cols || top < 0) return false;
        for (Tile t : items) {
            if (t == held || t.page != page) continue;
            if (t.x < right && t.x + Math.min(t.w, cols) > left
                    && t.y < bottom && t.y + Math.min(t.h, rows) > top) return false;
        }
        return true;
    }

    // Prefer the cell grabbed within a widget. At a boundary or obstacle try
    // every other legal footprint containing the finger, never a distant gap.
    static int dropSlot(List<Tile> items, Tile held, int page, int cols, int rows,
                        int pointer, int grabColumn, int grabBottom) {
        if (pointer < 0 || pointer >= cols * rows) return -1;
        int w = Math.min(held.w, cols), h = Math.min(held.h, rows);
        int x = pointer % cols, y = pointer / cols;
        int best = -1, distance = Integer.MAX_VALUE;
        for (int b = Math.max(0, y - h + 1); b <= Math.min(y, rows - h); b++) {
            for (int c = Math.max(0, x - w + 1); c <= Math.min(x, cols - w); c++) {
                int dx = x - grabColumn - c, dy = y - grabBottom - b;
                int d = dx * dx + dy * dy, slot = b * cols + c;
                if (d < distance && free(items, held, page, cols, rows, slot)) {
                    distance = d;
                    best = slot;
                }
            }
        }
        return best;
    }

    static int firstVacancy(List<Tile> items, Tile tile, int page, int cols, int rows) {
        for (int slot = 0; slot < cols * rows; slot++)
            if (free(items, tile, page, cols, rows, slot)) return slot;
        return -1;
    }

    static boolean place(List<Tile> items, Tile held, int page, int cols, int rows, int slot) {
        if (!items.contains(held) || !free(items, held, page, cols, rows, slot)) return false;
        if (held.page == page && held.x == slot % cols && held.y == rows - slot / cols - Math.min(held.h, rows))
            return false;
        remember(items, rows);
        if (held.page == DOCK) held.pinned = false;
        insert(items, held, page, cols, slot);
        return true;
    }

    static void insert(List<Tile> items, Tile held, int page, int cols, int slot) {
        held.cell = new Cell(page, slot % cols, slot / cols);
        // The list also drives alphabetical sorting, edge insertions and groups.
        items.remove(held);
        int index = 0;
        for (Tile other : items) {
            if (other.page != DOCK && (other.page > page || (other.page == page
                    && other.cell.bottom * cols + other.cell.column > slot))) break;
            index++;
        }
        items.add(index, held);
    }
}
