package soul.home;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.appwidget.AppWidgetHostView;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import soul.home.Layout.Tile;

import static soul.home.Home.alpha;
import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;

/** The resident page layers, tile placement and settling animation. */
final class Board extends FrameLayout {
    private static final PathInterpolator PAGE_EASING = new PathInterpolator(.22f, .64f, .32f, 1f);
    static final PathInterpolator TILE_EASING = new PathInterpolator(.2f, .55f, .35f, 1f);
    static final int TILE_DURATION = 215;

    private final Paint dropHint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Home home;
    final BoardInput input;
    final WidgetEditor widgetEditor;
    final HashMap<Integer, FrameLayout> layers = new HashMap<>();
    final HashMap<Tile, View> tiles = new HashMap<>();
    final HashMap<Tile, Boolean> tileDock = new HashMap<>();
    final HashMap<Tile, Boolean> tileSelection = new HashMap<>();
    View rail;
    int railColor;
    ValueAnimator pageAnimator;
    final Runnable warm = this::warmNeighbours;

    private void warmNeighbours() {
        if (busy() || !home.active || home.items.isEmpty()) return;
        prepare(home.page + 1);
        prepare(home.page - 1);
    }

    float offset;
    int transition;
    boolean settling;

    Board(Home owner) {
        super(owner);
        home = owner;
        input = new BoardInput(this, owner);
        widgetEditor = new WidgetEditor(this, owner);
        setClickable(true);
        setWillNotDraw(false);
        setMotionEventSplittingEnabled(false);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int slot = input.vacant;
        Tile held = input.held;
        if (slot < 0 || held == null || settling) return;
        GridMetrics g = home.grid;
        int w = Math.min(g.cols, held.w) * g.cw, h = Math.min(g.rows, held.h) * g.ch;
        int left = g.gridLeft + slot % g.cols * g.cw;
        if (home.rtl()) left = getWidth() - left - w;
        int top = g.startTop + (g.rows - slot / g.cols) * g.ch - h;
        float pad = home.d(3), radius = home.d(16);
        dropHint.setStyle(Paint.Style.FILL);
        dropHint.setColor(alpha(home.ui.selected, 70));
        canvas.drawRoundRect(left + pad, top + pad, left + w - pad, top + h - pad, radius, radius, dropHint);
        dropHint.setStyle(Paint.Style.STROKE);
        dropHint.setStrokeWidth(home.d(2));
        dropHint.setColor(alpha(Color.WHITE, 205));
        canvas.drawRoundRect(left + pad, top + pad, left + w - pad, top + h - pad, radius, radius, dropHint);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        return input.dispatch(event);
    }

    boolean dispatchChildren(MotionEvent event) {
        return super.dispatchTouchEvent(event);
    }

    void cancelDrag() {
        input.cancelDrag();
    }

    boolean busy() {
        return input.busy() || settling;
    }

    int direction() {
        return home.grid.mirror ? -1 : 1;
    }

    void scheduleWarm() {
        removeCallbacks(warm);
        postOnAnimation(warm);
    }

    void cancelPageAnimation() {
        transition++;
        ValueAnimator old = pageAnimator;
        pageAnimator = null;
        if (old != null) {
            old.removeAllListeners();
            old.removeAllUpdateListeners();
            old.cancel();
        }
        settling = false;
        offset = 0;
    }

    float pausePageAnimation() {
        float position = offset;
        cancelPageAnimation();
        offset = position;
        return position;
    }

    void dropTile(Tile t) {
        View v = tiles.remove(t);
        tileDock.remove(t);
        tileSelection.remove(t);
        if (v == null) return;
        v.animate().setListener(null).withEndAction(null).cancel();
        if (v.getParent() instanceof ViewGroup)((ViewGroup) v.getParent()).removeView(v);
    }

    void prune() {
        // Remove only off-window layers/tiles; widget host instances remain
        // cached and are reattached when their page becomes visible again.
        Set<Tile> live = new HashSet<>(home.items);
        for (Tile t : new ArrayList<>(tiles.keySet()))
            if (!live.contains(t) || (t.page == DOCK ? !home.grid.dockEnabled : !layers.containsKey(t.page))) dropTile(t);
        for (int n : new ArrayList<>(layers.keySet())) {
            if (n >= 0 && n < home.pages && Math.abs(n - home.page) <= 1) continue;
            FrameLayout old = layers.remove(n);
            for (Tile t : new ArrayList<>(tiles.keySet())) if (tiles.get(t).getParent() == old) dropTile(t);
            if (old.getParent() == this) removeView(old);
        }
    }

    FrameLayout ensureLayer(int index) {
        FrameLayout layer = layers.get(index);
        if (layer != null && layer.getParent() == this) return layer;
        if (layer != null) {
            for (Tile t : new ArrayList<>(tiles.keySet())) if (tiles.get(t).getParent() == layer) dropTile(t);
        }
        layer = new FrameLayout(home);
        layers.put(index, layer);
        addView(layer, 0, new LayoutParams(-1, -1));
        layer.setTranslationX((index - home.page) * direction() * getWidth() + offset);
        layer.setImportantForAccessibility(index == home.page ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return layer;
    }

    void layoutRail() {
        if (!home.grid.dockEnabled) {
            if (rail != null) removeView(rail);
            rail = null;
            return;
        }
        int rw = Math.min(getWidth() - 2 * home.grid.side, home.grid.dockCell() * MAX_PINS + home.d(8));
        int rx = (getWidth() - rw) / 2, color = alpha(home.ui.key, 202);
        if (rail == null) {
            rail = new View(home);
            railColor = color;
            rail.setBackground(home.ui.box(color, 26));
            addView(rail, home.at(rw, home.grid.dockHeight, rx, home.grid.dockTop));
        } else {
            LayoutParams p = (LayoutParams) rail.getLayoutParams();
            if (p.width != rw || p.height != home.grid.dockHeight || p.leftMargin != rx || p.topMargin != home.grid.dockTop)
                rail.setLayoutParams(home.at(rw, home.grid.dockHeight, rx, home.grid.dockTop));
            if (railColor != color) {
                railColor = color;
                rail.setBackground(home.ui.box(color, 26));
            }
        }
        // Always behind pinned icons, above the translating page layers.
        int count = 0;
        for (int i = 0; i < getChildCount(); i++) if (layers.containsValue(getChildAt(i))) count++;
        if (indexOfChild(rail) != count) {
            removeView(rail);
            addView(rail, count, home.at(rw, home.grid.dockHeight, (getWidth() - rw) / 2, home.grid.dockTop));
        }
    }

    void populate(boolean animate, boolean refreshContent) {
        removeCallbacks(warm);
        cancelPageAnimation();
        ensureLayer(home.page);
        // Keep a warmed neighbour if present, without recreating all the
        // icons on each slot change or forcing a provider to rebind.
        prune();
        layoutRail();
        for (Tile t : home.items) {
            FrameLayout parent = t.page == DOCK ? (home.grid.dockEnabled ? this : null) : layers.get(t.page);
            if (parent != null) placeTile(parent, t, animate, refreshContent);
        }
        resetLayers();
        refreshCurrent();
        widgetEditor.sync();
        if (!input.dragging) {
            refreshWidgets();
            scheduleWarm();
        }
    }

    View makeTile(Tile t, int w, int h) {
        View v = t.widget() ? home.widgets.widgetView(t, w, h) : home.tiles.appView(t, w, h);
        if (home.actions.selecting) {
            // A widget may already be attached to its previous page/selection
            // wrapper. Never recreate its AppWidgetHostView to wrap it.
            if (v.getParent() instanceof ViewGroup)((ViewGroup) v.getParent()).removeView(v);
            FrameLayout wrap = new FrameLayout(home);
            wrap.addView(v, -1, -1);
            View cover = new View(home);
            cover.setOnClickListener(x -> home.actions.select(t));
            cover.setContentDescription(v.getContentDescription());
            wrap.addView(cover, -1, -1);
            if (home.actions.chosen.contains(t)) {
                GradientDrawable border = home.ui.box(alpha(home.ui.selected, 65), 18);
                border.setStroke(home.d(2), home.ui.selected);
                cover.setBackground(border);
                ImageView check = home.ui.icon(R.drawable.ic_check, home.ui.onSelected);
                check.setBackground(home.ui.box(home.ui.selected, 13));
                check.setPadding(home.d(3), home.d(3), home.d(3), home.d(3));
                wrap.addView(check, new LayoutParams(home.d(23), home.d(23), Gravity.TOP|Gravity.END));
            }
            v = wrap;
        }
        return v;
    }

    void refreshApps(Set<String> changed) {
        for (Tile t : new ArrayList<>(tiles.keySet())) {
            if (t.widget() || Collections.disjoint(t.apps, changed)) continue;
            refreshTile(t);
        }
        refreshWidgets();
    }

    void refreshTile(Tile t) {
        FrameLayout parent = t.page == DOCK ? this : layers.get(t.page);
        if (parent == null) return;
        placeTile(parent, t, false, true);
        if (home.here(t)) home.views.put(t, tiles.get(t));
    }

    void placeTile(FrameLayout parent, Tile t, boolean animate, boolean refreshContent) {
        int w = Math.max(1, home.grid.width(t)), h = Math.max(1, home.grid.height(t)), x = home.grid.left(t), y = home.grid.top(t);
        View v = tiles.get(t);
        boolean dock = t.page == DOCK;
        boolean sameParent = v != null && v.getParent() == parent;
        boolean previouslyVisible = sameParent && v.getWidth() > 0 && v.getHeight() > 0;
        float oldX = previouslyVisible ? v.getX() : x, oldY = previouslyVisible ? v.getY() : y;
        LayoutParams old = v != null && v.getLayoutParams() instanceof LayoutParams ? (LayoutParams) v.getLayoutParams() : null;
        boolean selectionChanged = !Objects.equals(tileSelection.get(t), home.actions.selecting);
        AppWidgetHostView cachedWidget = t.widget() ? home.widgets.hosts.get(t.widget) : null;
        boolean detachedWidget = cachedWidget != null && cachedWidget != v && cachedWidget.getParent() != v;
        boolean recreate = v == null || selectionChanged || detachedWidget
                || (!t.widget() && (refreshContent || !Objects.equals(tileDock.get(t), dock)
                || old == null || old.width != w || old.height != h))
                || (t.widget() && refreshContent && (home.actions.selecting || !home.widgets.hosts.containsKey(t.widget)));
        if (recreate) {
            dropTile(t);
            v = makeTile(t, w, h);
            tiles.put(t, v);
            tileDock.put(t, dock);
            tileSelection.put(t, home.actions.selecting);
            if (v.getParent() instanceof ViewGroup)((ViewGroup) v.getParent()).removeView(v);
            parent.addView(v, home.at(w, h, x, y));
            resetTile(v);
            // Cross-page/new content is installed in its final position.
        } else if (!sameParent) {
            if (v.getParent() instanceof ViewGroup)((ViewGroup) v.getParent()).removeView(v);
            parent.addView(v, home.at(w, h, x, y));
            resetTile(v);
        } else if (old == null || old.width != w || old.height != h || old.leftMargin != x || old.topMargin != y) {
            boolean slide = animate && !home.grid.reduceMotion && previouslyVisible && !t.widget() && old != null && old.width == w && old.height == h
                    && (parent == layers.get(home.page) || dock);
            v.animate().setListener(null).withEndAction(null).cancel();
            // For a same-size move, update margins in place and offset the
            // already measured view. No page-wide measure/layout per hover.
            if (old != null && old.width == w && old.height == h && v.isLaidOut()) {
                old.leftMargin = x;
                old.topMargin = y;
                v.offsetLeftAndRight(x - v.getLeft());
                v.offsetTopAndBottom(y - v.getTop());
            } else v.setLayoutParams(home.at(w, h, x, y));
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationX(slide ? oldX - x : 0);
            v.setTranslationY(slide ? oldY - y : 0);
            if (slide) v.animate().translationX(0).translationY(0).setDuration(TILE_DURATION)
                    .setInterpolator(TILE_EASING).start();
            if (t.widget()) {
                v.requestLayout();
                v.invalidate();
            }
        }
        // A ghost hides exactly the actively dragged tile. Completing/cancelling
        // a move must always restore it, even with no change in its slot.
        v.setVisibility(input.dragging && input.moved && input.held == t && !input.sizing ? INVISIBLE : VISIBLE);
        v.setAlpha(1f);
        if (t.widget() && (!input.dragging || input.sizing)) {
            restoreWidgetSurface(t, v);
        }
    }

    void restoreWidgetSurface(Tile t, View tile) {
        AppWidgetHostView hostView = home.widgets.hosts.get(t.widget);
        if (hostView == null) return;
        // Host views are never scaled/translated by reorder animations.
        hostView.setAlpha(1f);
        if (tile != hostView || tile.getVisibility() == VISIBLE) hostView.setVisibility(VISIBLE);
        hostView.setTranslationX(0);
        hostView.setTranslationY(0);
        hostView.setScaleX(1f);
        hostView.setScaleY(1f);
    }

    void refreshWidgets() {
        if (input.dragging || !home.active) return;
        for (Tile t : new ArrayList<>(tiles.keySet())) {
            if (!t.widget() || !home.here(t)) continue;
            View tile = tiles.get(t);
            // An unavailable provider can recover after unlock without deleting
            // the saved placement or allocating a different widget ID.
            if (!home.widgets.hosts.containsKey(t.widget) && home.widgets.widgetInfo(t.widget) != null) {
                if (tile != null && tile.getParent() instanceof FrameLayout)
                    placeTile((FrameLayout) tile.getParent(), t, false, true);
            }
            home.views.put(t, tiles.get(t));
            AppWidgetHostView v = home.widgets.hosts.get(t.widget);
            if (v instanceof WidgetHost.FullView) {
                restoreWidgetSurface(t, tiles.get(t));
                WidgetHost.FullView surface = (WidgetHost.FullView) v;
                surface.sendSize(home.grid.width(t), home.grid.height(t));
                surface.recoverContent();
            }
        }
    }

    void prepare(int index) {
        if (index < 0 || index >= home.pages) return;
        FrameLayout present = layers.get(index);
        if (present != null && present.getParent() == this) return;
        FrameLayout layer = ensureLayer(index);
        for (Tile t : home.items) if (t.page == index) placeTile(layer, t, false, false);
    }

    void resetTile(View v) {
        v.animate().setListener(null).withEndAction(null).cancel();
        v.setTranslationX(0);
        v.setTranslationY(0);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setAlpha(1f);
        v.setVisibility(VISIBLE);
    }

    boolean hasCurrentPage() {
        FrameLayout current = layers.get(home.page);
        if (current == null || current.getParent() != this) return false;
        int expected = 0;
        for (Tile t : home.items) if (home.here(t)) {
            View v = tiles.get(t);
            if (v == null || v.getParent() != (t.page == DOCK ? this : current)) return false;
            if (t.widget()) {
                AppWidgetHostView widget = home.widgets.hosts.get(t.widget);
                if (widget != null && widget != v && widget.getParent() != v) return false;
            }
            if (t.page != DOCK) expected++;
        }
        return current.getChildCount() == expected;
    }

    boolean isResting() {
        if (!hasCurrentPage()) return false;
        FrameLayout current = layers.get(home.page);
        if (current.getTranslationX() != 0 || current.getTranslationY() != 0 || current.getAlpha() != 1f
                || current.getVisibility() != VISIBLE || current.getScaleX() != 1f || current.getScaleY() != 1f) return false;
        for (Map.Entry<Tile, View> entry : tiles.entrySet()) if (home.here(entry.getKey())) {
            View v = entry.getValue();
            if (home.views.get(entry.getKey()) != v || v.getVisibility() != VISIBLE || v.getAlpha() != 1f) return false;
            if (v.getScaleX() == 0 || v.getScaleY() == 0) return false;
            if (entry.getKey().widget() && (v.getTranslationX() != 0 || v.getTranslationY() != 0)) return false;
        }
        return true;
    }

    void snapCurrentTiles() {
        for (Map.Entry<Tile, View> e : tiles.entrySet()) if (home.here(e.getKey())) resetTile(e.getValue());
    }

    void refreshCurrent() {
        home.views.clear();
        for (Map.Entry<Tile, View> e : tiles.entrySet()) if (home.here(e.getKey())) home.views.put(e.getKey(), e.getValue());
        input.cells.rebuild(home.views.keySet(), home.grid.cols, home.grid.rows);
    }

    void positionLayers(float shift) {
        int w = getWidth(), dir = direction();
        for (Map.Entry<Integer, FrameLayout> e : layers.entrySet()) {
            FrameLayout f = e.getValue();
            int n = e.getKey();
            f.setTranslationX((n - home.page) * dir * w + shift);
        }
    }

    private void resetLayers() {
        positionLayers(0);
        for (Map.Entry<Integer, FrameLayout> entry : layers.entrySet()) {
            FrameLayout f = entry.getValue();
            int n = entry.getKey();
            f.setTranslationY(0);
            f.setScaleX(1f);
            f.setScaleY(1f);
            f.setAlpha(1f);
            f.setVisibility(VISIBLE);
            f.setImportantForAccessibility(n == home.page ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    void follow(float dx) {
        int dir = direction();
        int next = home.page + (dx < 0 ? dir : -dir);
        prepare(next);
        float bounded = Math.max(-getWidth(), Math.min(getWidth(), dx));
        offset = (next < 0 || next >= home.pages) ? bounded * .16f : bounded;
        positionLayers(offset);
    }

    void settled() {
        cancelPageAnimation();
        prepare(home.page);
        prune();
        resetLayers();
        refreshCurrent();
        widgetEditor.sync();
        refreshWidgets();
        scheduleWarm();
        flush();
    }

    void settle(int change) {
        if (layers.isEmpty() || (change == 0 && offset == 0)) return;
        int destination = Math.max(0, Math.min(home.page + change, home.pages - 1));
        int previous = home.page;
        if (destination != previous) widgetEditor.dismiss();
        prepare(destination);
        // Convert the current physical offset to the destination's coordinate
        // space. One animator keeps both page layers on the same frame.
        float initial = offset + (destination - previous) * direction() * getWidth();
        cancelPageAnimation();
        home.page = destination;
        offset = initial;
        if (previous != home.page) home.updateDots();
        if (home.grid.reduceMotion || Math.abs(initial) < 1 || getWidth() < 1) {
            settled();
            return;
        }
        settling = true;
        int token = ++transition;
        pageAnimator = ValueAnimator.ofFloat(initial, 0f);
        float distance = Math.min(1f, Math.abs(initial) / getWidth());
        int base = destination == previous ? 190 : 255;
        pageAnimator.setDuration(base + Math.round(distance * 145));
        pageAnimator.setInterpolator(PAGE_EASING);
        pageAnimator.addUpdateListener(a -> {
            if (token == transition) {
                offset = (float) a.getAnimatedValue();
                positionLayers(offset);
            }
        });
        pageAnimator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (token == transition) settled();
            }
        });
        positionLayers(initial);
        pageAnimator.start();
    }

    void flush() {
        if (!busy() && !home.actions.selecting && home.widgets.ready) home.widgets.resumePending();
        if (home.catalog.refreshWaiting && !busy() && !home.actions.selecting && home.active) {
            home.catalog.refreshWaiting = false;
            home.handler.removeCallbacks(home.catalog.refresh);
            home.handler.post(home.catalog.refresh);
        }
    }
}
