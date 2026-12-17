package soul.home;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import soul.home.Layout.Tile;
import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;

/** The reversible portion of a drag. Folder merges happen only at release. */
final class DragEdit {
    private final List<Tile> items;
    private final List<Tile> original;
    private final Set<Tile> pinned = new HashSet<>();
    private final Tile held;
    final int page, width, height;

    DragEdit(List<Tile> items, Tile held, int page) {
        this.items = items;
        this.original = new ArrayList<>(items);
        this.held = held;
        this.page = page;
        width = held.w;
        height = held.h;
        for (Tile tile : items) if (tile.pinned) pinned.add(tile);
    }

    boolean place(Tile target, boolean after, boolean dockEnabled, int dockCount) {
        if (target == held || !items.contains(target) || !items.contains(held)) return false;
        if (target.page == DOCK && held.widget()) return false;
        boolean pinChanged = dockEnabled && held.pinned != target.pinned;
        if (pinChanged) {
            if (target.pinned && dockCount >= MAX_PINS) target.pinned = false;
            held.pinned = !held.pinned;
        }
        return Layout.move(items, held, target, after, false) || pinChanged;
    }

    void cancel() {
        items.clear();
        items.addAll(original);
        for (Tile tile : original) tile.pinned = pinned.contains(tile);
        held.w = width;
        held.h = height;
    }
}
