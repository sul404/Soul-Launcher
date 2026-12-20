package soul.home;

import android.view.View;
import java.util.HashSet;
import java.util.Set;
import soul.home.GridPlacement.Cell;
import soul.home.Layout.Tile;
import static soul.home.Layout.DOCK;

/** Render offsets only. No reparenting, writes or hit-map changes during hover. */
final class DropPreview {
    private final Home home;
    private final Set<Tile> returning = new HashSet<>();
    private final Set<Tile> shifted = new HashSet<>();

    DropPreview(Home home) { this.home = home; }

    void show(DropPlan plan) {
        GridMetrics grid = home.grid;

        for (Tile t : plan.moves.keySet()) {
            if (t == plan.held || !home.here(t)) continue;
            Cell to = plan.moves.get(t);
            int x = grid.gridLeft + to.column * grid.cw;
            if (home.rtl()) x = home.board.getWidth() - x - grid.cw;
            int y = grid.startTop + (grid.rows - to.bottom - 1) * grid.ch;
            if (to.page != home.page || t.page == DOCK) shift(t, 0, 0, 0);
            else shift(t, x - grid.left(t), y - grid.top(t), 1);
        }
        for (int i = 0; i < plan.pins.size(); i++) {
            Tile t = plan.pins.get(i);
            if (t == plan.held || !home.here(t)) continue;
            int x = (home.board.getWidth() - grid.dockCell() * plan.pins.size()) / 2 + i * grid.dockCell();
            if (home.rtl()) x = home.board.getWidth() - x - grid.dockCell();
            if (t.page != DOCK) shift(t, 0, 0, 0);
            else if (x != grid.left(t)) shift(t, x - grid.left(t), 0, 1);
        }

    }

    private void shift(Tile tile, int dx, int dy, float alpha) {
        View view = home.views.get(tile);
        if (view == null) return;
        returning.remove(tile);
        shifted.add(tile);
        view.animate().cancel();
        if (home.grid.reduceMotion) {
            view.setTranslationX(dx);
            view.setTranslationY(dy);
            view.setAlpha(alpha);
        } else {
            view.animate().translationX(dx).translationY(dy).scaleX(1).scaleY(1).alpha(alpha)
                    .setDuration(home.motion.duration(165)).setInterpolator(Board.TILE_EASING).start();
        }
    }

    void withdraw() {
        if (shifted.isEmpty()) return;
        for (Tile t : shifted) {
            View v = home.views.get(t);
            if (v == null) continue;
            v.animate().cancel();
            if (home.grid.reduceMotion) home.board.resetTile(v);
            else {
                returning.add(t);
                v.animate().translationX(0).translationY(0).alpha(1).setDuration(home.motion.duration(125))
                        .setInterpolator(Board.TILE_EASING).start();
            }
        }
        shifted.clear();
    }

    void clear() {
        shifted.addAll(returning);
        returning.clear();
        for (Tile t : shifted) {
            View v = home.views.get(t);
            if (v != null) home.board.resetTile(v);
        }
        shifted.clear();
    }
}
