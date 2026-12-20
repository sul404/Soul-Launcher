package soul.home;

import java.util.ArrayList;
import java.util.List;
import soul.home.Layout.Tile;

/** Moving is preview-only. A live widget resize needs a reversible size and anchor. */
final class DragEdit {
    private final List<Tile> items;
    private final List<GridPlacement.Cell> cells = new ArrayList<>();
    private final Tile held;
    final int page, width, height;

    DragEdit(List<Tile> items, Tile held, int page) {
        this.items = items;
        this.held = held;
        this.page = page;
        width = held.w;
        height = held.h;
        if (held.widget()) for (Tile tile : items) cells.add(tile.cell);
    }

    void cancel() {
        if (!held.widget()) return;
        held.w = width;
        held.h = height;
        for (int i = 0; i < items.size(); i++) items.get(i).cell = cells.get(i);
    }
}
