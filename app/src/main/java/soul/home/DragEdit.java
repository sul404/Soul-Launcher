package soul.home;

import java.util.ArrayList;
import java.util.List;
import soul.home.Layout.Tile;
import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;

/** The reversible portion of a drag. Folder merges happen only at release. */
final class DragEdit {
    private static final class Start {
        final Tile tile;
        final GridPlacement.Cell cell;
        final int page, x, y;
        final boolean pinned;

        Start(Tile tile) {
            this.tile = tile;
            cell = tile.cell;
            page = tile.page;
            x = tile.x;
            y = tile.y;
            pinned = tile.pinned;
        }

        void restore() {
            tile.cell = cell;
            tile.page = page;
            tile.x = x;
            tile.y = y;
            tile.pinned = pinned;
        }
    }

    private final List<Tile> items;
    private final List<Start> original = new ArrayList<>();
    private final Tile held;
    final int page, width, height;
    private boolean preview;

    DragEdit(List<Tile> items, Tile held, int page) {
        this.items = items;
        this.held = held;
        this.page = page;
        width = held.w;
        height = held.h;
        for (Tile tile : items) original.add(new Start(tile));
    }

    boolean place(Tile target, boolean after, boolean dockEnabled, int dockCount) {
        if (target == held || !items.contains(target) || !items.contains(held)) return false;
        if (target.page == DOCK && held.widget()) return false;
        boolean pinChanged = dockEnabled && held.pinned != target.pinned;
        if (pinChanged) {
            if (target.pinned && dockCount >= MAX_PINS) {
                target.pinned = false;
                target.cell = held.cell;
            }
            held.pinned = !held.pinned;
            held.cell = null;
        }
        boolean changed = Layout.move(items, held, target, after, false) || pinChanged;
        preview |= changed;
        return changed;
    }

    // Drifting past a neighbour (even a full dock) must not commit its preview
    // when the final destination was already free at the beginning of the drag.
    boolean drop(int destination, int cols, int rows, int slot) {
        if (!GridPlacement.free(items, held, destination, cols, rows, slot)) return false;
        if (preview) {
            List<Start> visible = new ArrayList<>();
            for (Tile tile : items) visible.add(new Start(tile));
            cancel();
            if (!GridPlacement.free(items, held, destination, cols, rows, slot)) restore(visible);
        }
        return Layout.placeInGrid(items, held, destination, cols, rows, slot);
    }

    private void restore(List<Start> saved) {
        items.clear();
        for (Start state : saved) {
            state.restore();
            items.add(state.tile);
        }
    }

    void cancel() {
        restore(original);
        held.w = width;
        held.h = height;
        preview = false;
    }
}
