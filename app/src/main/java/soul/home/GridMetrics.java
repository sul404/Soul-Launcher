package soul.home;

import android.widget.FrameLayout;
import soul.home.Layout.Tile;

import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;
import static soul.home.Layout.columns;

/** Calculates physical cell rectangles from the available window, dock, and reading direction. */
final class GridMetrics {
    private final Home home;
    int cols = 5, rows = 7, cw, ch, startTop, iconPercent, dockHeight, dockTop, side, gridLeft, bottomSpace;
    boolean dockEnabled, labels, locked, reduceMotion, mirror;

    GridMetrics(Home home) {
        this.home = home;
    }

    void dimensions() {
        int w = home.board.getWidth(), h = home.board.getHeight();
        if (w < 1 || h < 1) return;
        locked = home.prefs.getBoolean("lockDrag", false);
        reduceMotion = home.prefs.getBoolean("reduceMotion", false);
        mirror = home.prefs.getBoolean("mirror", false);
        labels = home.prefs.getBoolean("labels", false);
        iconPercent = home.prefs.getInt("icon", 84);
        dockEnabled = home.prefs.getBoolean("dock", false);
        cols = columns(home.prefs.getInt("cols", 5));
        rows = Layout.rows(home.prefs.getInt("rows", 7));
        side = Math.min(home.d(12), w / 25);
        startTop = Math.min(home.d(12), h / 40);
        bottomSpace = home.actions.selecting ? home.d(66) : home.d(6);
        dockHeight = dockEnabled ? Math.min(home.d(80), Math.min(w / 5, h / 6)) : 0;
        dockTop = h - bottomSpace - dockHeight;
        int available = Math.max(1, dockTop - startTop - home.d(24));
        if (w > h) rows = Math.min(rows, Math.max(2, available / home.d(50)));
        cw = Math.max(1, (w - 2 * side) / cols);
        ch = Math.max(1, available / rows);
        startTop += Math.max(0, available - rows * ch);
        gridLeft = (w - cw * cols) / 2;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) home.dots.getLayoutParams();
        int dotsMargin = bottomSpace + dockHeight;
        if (lp.bottomMargin != dotsMargin) {
            lp.bottomMargin = dotsMargin;
            home.dots.setLayoutParams(lp);
        }
    }

    int slotAt(float x, float y) {
        int w = home.board.getWidth();
        if (x < 0 || x >= w || y < startTop || cw <= 0 || ch <= 0) return -1;
        int localX = (home.rtl() ? w - 1 - (int) x : (int) x) - gridLeft;
        int localY = (int) y - startTop;
        if (localX < 0 || localX >= cols * cw || localY >= rows * ch) return -1;
        return (rows - 1 - localY / ch) * cols + localX / cw;
    }

    int dockCell() {
        return Math.min((home.board.getWidth() - 2 * side) / MAX_PINS, home.d(88));
    }

    int width(Tile t) {
        return t.page == DOCK ? dockCell() : Math.min(t.w, cols) * cw;
    }

    int height(Tile t) {
        return t.page == DOCK ? dockHeight : Math.min(t.h, rows) * ch;
    }

    int left(Tile t) {
        int pos = t.page == DOCK ? (home.board.getWidth() - dockCell() * home.dockItems.size()) / 2 + t.x * dockCell() : gridLeft + t.x * cw;
        return home.rtl() ? home.board.getWidth() - pos - width(t) : pos;
    }

    int top(Tile t) {
        return t.page == DOCK ? dockTop : startTop + t.y * ch;
    }
}
