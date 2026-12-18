package soul.home;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import soul.home.GridPlacement.Cell;
import soul.home.Layout.Tile;
import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;

/**
 * A proposal, never an edit. Read only the measured cells from pointer-down.
 * The same final pointer and page always produce the same layout.
 */
final class DropPlan {
    final Tile held;
    final int page, cols, rows;
    int slot = -1;
    final LinkedHashMap<Tile, Cell> moves = new LinkedHashMap<>();
    final ArrayList<Tile> pins = new ArrayList<>();
    private final Tile[] cells;
    private final List<Tile> items;
    private final boolean dock;

    private DropPlan(List<Tile> items, Tile held, int page, int cols, int rows, boolean dock) {
        this.held = held;
        this.items = items;
        this.page = page;
        this.cols = cols;
        this.rows = rows;
        this.dock = dock;
        cells = new Tile[cols * rows];
        for (Tile t : items) {
            if (t.page == DOCK) pins.add(t);
            if (t == held || t.page != page || t.page == DOCK) continue;
            int start = index(t);
            for (int y = 0; y < Math.min(rows, t.h); y++)
                for (int x = 0; x < Math.min(cols, t.w); x++) cells[start + y * cols + x] = t;
        }
    }

    private int index(Tile t) {
        return (rows - t.y - Math.min(rows, t.h)) * cols + t.x;
    }

    private void put(Tile tile, int at) {
        moves.put(tile, new Cell(page, at % cols, at / cols));
        if (tile == held) slot = at;
    }

    static DropPlan grid(List<Tile> items, Tile held, int page, int cols, int rows,
                         boolean dock, int pointer, int grabX, int grabBottom,
                         boolean after, boolean exact) {
        if (pointer < 0 || pointer >= cols * rows || page < 0 || !items.contains(held)) return null;
        DropPlan p = new DropPlan(items, held, page, cols, rows, dock);
        if (held.page == DOCK) p.pins.remove(held);
        if (held.widget()) return p.widget(pointer, grabX, grabBottom) ? p : null;
        if (p.cells[pointer] == null) {
            p.put(held, pointer);
            return p;
        }
        if (p.cells[pointer].widget()) return null;
        return p.insert(pointer, after, exact) ? p : null;
    }

    // Count movable neighbours, not pixel distance across a multi-cell widget.
    // The nearest real gap terminates each run. No gap elsewhere is compacted.
    private boolean insert(int pointer, boolean after, boolean exact) {
        int[] slots = new int[cells.length];
        int n = 0, pos = -1;
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != null && cells[i].widget()) continue;
            if (i == pointer) pos = n;
            slots[n++] = i;
        }
        if (pos < 0) return false;
        int boundary = pos + (after ? 1 : 0);
        int left = (exact ? pos : boundary) - 1, right = exact ? pos + 1 : boundary;
        while (left >= 0 && cells[slots[left]] != null) left--;
        while (right < n && cells[slots[right]] != null) right++;
        int costLeft = left < 0 ? Integer.MAX_VALUE : (exact ? pos : boundary - 1) - left;
        int costRight = right == n ? Integer.MAX_VALUE : right - (exact ? pos : boundary);
        boolean fromLeft = costLeft < costRight || (costLeft == costRight && after);
        if (left < 0 && right == n) {
            // A full destination page borrows only the source vacancy. Never
            // renumber the pages in between, or make all their icons travel.
            if (held.page == DOCK) {
                pins.add(held.x, cells[pointer]);
                put(held, pointer);
                return true;
            }
            if (held.page == page) return false;
            fromLeft = held.page < page;
            left = 0;
            right = n - 1;
            moves.put(cells[slots[fromLeft ? left : right]], Cell.of(held, rows));
        }
        int at = exact ? pos : Math.max(0, Math.min(n - 1, fromLeft ? boundary - 1 : boundary));
        if (fromLeft) {
            for (int i = left; i < at; i++) put(cells[slots[i + 1]], slots[i]);
        } else {
            for (int i = right; i > at; i--) put(cells[slots[i - 1]], slots[i]);
        }
        put(held, slots[at]);
        return true;
    }

    // Prefer a vacant rectangle containing the grab point. If all such rectangles
    // intersect icons, reserve the best one and move just those icons to vacancies.
    private boolean widget(int pointer, int grabX, int grabBottom) {
        int free = GridPlacement.dropSlot(items, held, page, cols, rows, pointer, grabX, grabBottom);
        if (free >= 0) {
            put(held, free);
            return true;
        }
        int w = Math.min(cols, held.w), h = Math.min(rows, held.h);
        int x = pointer % cols, y = pointer / cols;
        int best = -1, score = Integer.MAX_VALUE;
        for (int b = Math.max(0, y - h + 1); b <= Math.min(y, rows - h); b++) {
            outer: for (int c = Math.max(0, x - w + 1); c <= Math.min(x, cols - w); c++) {
                int count = 0;
                for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
                    Tile t = cells[(b + j) * cols + c + i];
                    if (t == null) continue;
                    if (t.widget()) continue outer;
                    count++;
                }
                int dx = x - grabX - c, dy = y - grabBottom - b;
                int cost = count * (cols * cols + rows * rows + 1) + dx * dx + dy * dy;
                if (cost < score) {
                    best = b * cols + c;
                    score = cost;
                }
            }
        }
        if (best < 0) return false;
        List<Tile> displaced = new ArrayList<>();
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int address = best + j * cols + i;
            if (cells[address] != null) displaced.add(cells[address]);
            cells[address] = held;
        }
        int source = 0;
        for (Tile t : displaced) {
            int nearest = -1, distance = Integer.MAX_VALUE;
            for (int k = 0; k < cells.length; k++) if (cells[k] == null) {
                int dx = k % cols - t.x, dy = k / cols - index(t) / cols;
                int d = dx * dx + dy * dy;
                if (d < distance) { nearest = k; distance = d; }
            }
            if (nearest >= 0) {
                put(t, nearest);
                cells[nearest] = t;
            } else {
                if (page == held.page || source >= w * h) return false;
                int back = index(held) + source / w * cols + source % w;
                moves.put(t, new Cell(held.page, back % cols, back / cols));
                source++;
            }
        }
        put(held, best);
        return true;
    }

    static DropPlan dock(List<Tile> items, Tile held, Tile target, int cols, int rows,
                         boolean after, boolean exact) {
        if (held.widget() || !items.contains(held) || (target != null && target.page != DOCK)) return null;
        DropPlan p = new DropPlan(items, held, DOCK, cols, rows, true);
        int at = target == null ? (after ? p.pins.size() : 0) : p.pins.indexOf(target);
        if (at < 0 || target == held) return null;
        if (held.page != DOCK && p.pins.size() == MAX_PINS) {
            if (target == null) return null;
            p.pins.set(at, held);
            p.moves.put(target, Cell.of(held, rows));
        } else {
            if (target != null && after && !exact) at++;
            if (held.page == DOCK) {
                p.pins.remove(held);
                if (!exact && held.x < at) at--;
            }
            p.pins.add(Math.min(p.pins.size(), at), held);
        }
        return p;
    }

    boolean commit() {
        if (!items.contains(held) || !items.containsAll(moves.keySet()) || !items.containsAll(pins)) return false;
        if (page == DOCK && held.page == DOCK && pins.indexOf(held) == held.x) return false;
        if (page != DOCK && held.page == page && index(held) == slot) return false;
        GridPlacement.remember(items, rows);
        for (Tile t : items) {
            if (dock) t.pinned = pins.contains(t);
            if (moves.containsKey(t)) t.cell = moves.get(t);
        }
        // Preserve existing dock positions in the list for a grid-only edit.
        List<Tile> grid = new ArrayList<>(items);
        grid.removeAll(pins);
        grid.sort(Comparator.comparingInt((Tile t) -> t.cell.page)
                .thenComparingInt(t -> t.cell.bottom * cols + t.cell.column));
        int p = 0, g = 0;
        for (int i = 0; i < items.size(); i++) {
            boolean wasPin = items.get(i).page == DOCK;
            items.set(i, (wasPin && p < pins.size()) || g == grid.size() ? pins.get(p++) : grid.get(g++));
        }
        return true;
    }
}
