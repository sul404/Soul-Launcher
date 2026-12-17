package soul.home;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import soul.home.Layout.Tile;

/** Non-modal controls drawn over the selected widget without wrapping its host. */
final class WidgetEditor {
    private final Board board;
    private final Home home;
    private final FrameLayout controls;
    private final View outline;
    private final ImageView resize, remove;
    private final Rect resizeBounds = new Rect(), removeBounds = new Rect();
    private Tile tile;

    WidgetEditor(Board board, Home home) {
        this.board = board;
        this.home = home;
        controls = new FrameLayout(home);
        controls.setVisibility(View.GONE);
        controls.setElevation(home.d(6));
        outline = new View(home);
        outline.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        controls.addView(outline);

        resize = new ImageView(home) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                addResizeAction(info, R.id.widget_wider, true, 1, home.tr("زيادة العرض", "Increase width"));
                addResizeAction(info, R.id.widget_narrower, true, -1, home.tr("تقليل العرض", "Decrease width"));
                addResizeAction(info, R.id.widget_taller, false, 1, home.tr("زيادة الارتفاع", "Increase height"));
                addResizeAction(info, R.id.widget_shorter, false, -1, home.tr("تقليل الارتفاع", "Decrease height"));
            }

            @Override public boolean performAccessibilityAction(int action, android.os.Bundle args) {
                if (tile == null) return super.performAccessibilityAction(action, args);
                if (action == R.id.widget_wider || action == R.id.widget_narrower || action == R.id.widget_taller || action == R.id.widget_shorter) {
                    int w = Math.min(tile.w, home.grid.cols);
                    int h = Math.min(tile.h, home.grid.rows);
                    if (action == R.id.widget_wider) w++;
                    else if (action == R.id.widget_narrower) w--;
                    else if (action == R.id.widget_taller) h++;
                    else h--;
                    boolean changed = home.widgets.resize(tile, w, h);
                    if (changed) home.store.edited();
                    return changed;
                }
                return super.performAccessibilityAction(action, args);
            }
        };
        resize.setImageResource(R.drawable.ic_widget_arc);
        resize.setScaleType(ImageView.ScaleType.CENTER);
        resize.setFocusable(true);
        resize.setContentDescription(home.tr("اسحب لتغيير حجم الودجت", "Drag to resize widget"));
        controls.addView(resize);

        remove = new ImageView(home);
        remove.setImageResource(R.drawable.ic_widget_remove);
        remove.setScaleType(ImageView.ScaleType.CENTER);
        remove.setContentDescription(home.tr("حذف الودجت", "Remove widget"));
        remove.setOnClickListener(v -> {
            Tile selected = tile;
            dismiss();
            if (selected != null) home.widgets.remove(selected);
        });
        controls.addView(remove);
        board.addView(controls, new FrameLayout.LayoutParams(-1, -1));
    }

    private void addResizeAction(AccessibilityNodeInfo info, int id, boolean horizontal, int delta, String title) {
        if (tile != null && home.widgets.canResize(tile, horizontal, delta)) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(id, title));
        }
    }

    boolean isShowing() {
        return tile != null;
    }

    void show(Tile target) {
        if (!target.widget() || home.grid.locked || home.actions.selecting || !home.items.contains(target)) return;
        if (tile != target) {
            home.widgets.finishResize();
            tile = target;
            GradientDrawable border = home.ui.box(Color.TRANSPARENT, 14);
            border.setStroke(home.d(2), home.ui.selected);
            outline.setBackground(border);
        }
        sync();
    }

    void dismiss() {
        if (tile == null) return;
        tile = null;
        home.widgets.finishResize();
        controls.setVisibility(View.GONE);
    }

    void sync() {
        if (tile == null) return;
        if (!home.items.contains(tile) || tile.page != home.page || home.grid.locked || home.actions.selecting) {
            dismiss();
            return;
        }

        GridMetrics grid = home.grid;
        int width = grid.width(tile), height = grid.height(tile);
        int x = grid.left(tile), y = grid.top(tile);
        int half = home.d(23);
        int split = x + width / 2;
        int edgeLeft = Math.max(0, x - half);
        int edgeRight = Math.min(board.getWidth(), x + width + half);
        int top = Math.max(0, y - half);
        int bottom = Math.min(board.getHeight(), y + half);
        Rect left = home.rtl() ? resizeBounds : removeBounds;
        Rect right = home.rtl() ? removeBounds : resizeBounds;
        left.set(edgeLeft, top, Math.min(split, x + half), bottom);
        right.set(Math.max(split, x + width - half), top, edgeRight, bottom);
        position(outline, x, y, width, height);
        position(resize, resizeBounds.left, top, resizeBounds.width(), resizeBounds.height());
        position(remove, removeBounds.left, top, removeBounds.width(), removeBounds.height());
        resize.setScaleX(home.rtl() ? -1f : 1f);
        controls.setVisibility(View.VISIBLE);
    }

    private void position(View view, int x, int y, int width, int height) {
        FrameLayout.LayoutParams old = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (old.leftMargin == x && old.topMargin == y && old.width == width && old.height == height) return;
        view.setLayoutParams(home.at(width, height, x, y));
    }

    Tile resizeTarget(float x, float y) {
        return tile != null && resizeBounds.contains((int) x, (int) y) ? tile : null;
    }

    void pressRemove(boolean pressed) {
        remove.setPressed(pressed);
    }

    void clickRemove() {
        remove.performClick();
    }

    boolean hitRemove(float x, float y) {
        return tile != null && removeBounds.contains((int) x, (int) y);
    }
}
