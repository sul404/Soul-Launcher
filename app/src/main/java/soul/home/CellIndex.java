package soul.home;

import java.util.Arrays;
import soul.home.Layout.Tile;

import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;

/** Physical pointer to logical cell lookup. Mirroring also flips the open right edge. */
final class CellIndex {
    private Tile[] grid = new Tile[0];
    private final Tile[] dock = new Tile[MAX_PINS];
    private int cols, rows, pins;

    void rebuild(Iterable<Tile> visible, int columns, int rowCount) {
        rebuild(visible, columns, rowCount, -1);
    }

    void rebuild(Iterable<Tile> visible, int columns, int rowCount, int page) {
        cols = columns;
        rows = rowCount;
        if (grid.length != cols * rows) grid = new Tile[cols * rows];
        else Arrays.fill(grid, null);
        Arrays.fill(dock, null);
        pins = 0;
        for (Tile tile : visible) {
            if (tile.page == DOCK) {
                dock[tile.x] = tile;
                pins = Math.max(pins, tile.x + 1);
                continue;
            }
            if (page >= 0 && tile.page != page) continue;
            for (int y = tile.y; y < Math.min(rows, tile.y + tile.h); y++)
                Arrays.fill(grid, (rows - 1 - y) * cols + tile.x,
                        (rows - 1 - y) * cols + Math.min(cols, tile.x + tile.w), tile);
        }
    }

    static int slotAt(float x, float y, boolean rtl, int width, int left, int top,
                      int cw, int ch, int cols, int rows) {
        if (x < 0 || x >= width || y < top || cw <= 0 || ch <= 0) return -1;
        int gx = (rtl ? width - 1 - (int)x : (int)x) - left;
        int gy = (int)y - top;
        if (gx < 0 || gx >= cols * cw || gy >= rows * ch) return -1;
        return (rows - 1 - gy / ch) * cols + gx / cw;
    }

    Tile hit(float x, float y, boolean rtl, int width, int left, int top, int cw, int ch,
             int dockTop, int dockHeight, int dockCell) {
        if (x < 0 || x >= width || y < 0 || cw <= 0 || ch <= 0) return null;
        int px = rtl ? width - 1 - (int)x : (int)x;
        if (pins > 0 && y >= dockTop && y < dockTop + dockHeight && dockCell > 0) {
            int position = px - (width - pins * dockCell) / 2;
            return position < 0 || position >= pins * dockCell ? null : dock[position / dockCell];
        }
        int slot = slotAt(x, y, rtl, width, left, top, cw, ch, cols, rows);
        return slot < 0 ? null : grid[slot];
    }
}
