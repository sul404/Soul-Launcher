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
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import soul.home.Layout.Tile;

import static soul.home.Home.alpha;
import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;

/** Pages are laid out once side by side. A swipe scrolls their common parent.
 * The dock, edit controls and drag preview stay in screen coordinates. */
final class Board extends FrameLayout {
    private static final PathInterpolator PAGE_EASING = new PathInterpolator(.22f, .64f, .32f, 1f);
    static final PathInterpolator TILE_EASING = new PathInterpolator(.2f, .55f, .35f, 1f);
    static final int TILE_DURATION = 215;

    private final Paint dropHint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Home home;
    final BoardInput input;
    final WidgetEditor widgetEditor;
    final FrameLayout strip;
    final ArrayList<FrameLayout> layers = new ArrayList<>();
    final HashMap<Tile, Boolean> tileSelection = new HashMap<>();
    View rail;
    int railColor;
    ValueAnimator pageAnimator;

    Board(Home owner) {
        super(owner);
        home = owner;
        strip = new FrameLayout(home);
        addView(strip, new LayoutParams(-1, -1));
        input = new BoardInput(this, owner);
        widgetEditor = new WidgetEditor(this, owner);
        setClickable(true);
        setWillNotDraw(false);
        setMotionEventSplittingEnabled(false);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        Tile held = input.held;
        if (held == null || settling()) return;
        GridMetrics g = home.grid;
        Tile folder = input.combine;
        int w, h, left, top;
        if (folder != null) {
            w = g.width(folder); h = g.height(folder);
            left = g.left(folder); top = g.top(folder);
        } else if (input.dockSlot >= 0) {
            w = g.dockCell(); h = g.dockHeight;
            left = (getWidth() - input.dockSize * w) / 2 + input.dockSlot * w;
            if (home.rtl()) left = getWidth() - left - w;
            top = g.dockTop;
        } else {
            int slot = input.vacant;
            if (slot < 0) return;
            w = Math.min(g.cols, held.w) * g.cw;
            h = Math.min(g.rows, held.h) * g.ch;
            left = g.gridLeft + slot % g.cols * g.cw;
            if (home.rtl()) left = getWidth() - left - w;
            top = g.startTop + (g.rows - slot / g.cols) * g.ch - h;
        }
        float pad = home.d(3), radius = folder == null ? home.d(16) : Math.min(w, h) * .38f;
        dropHint.setStyle(Paint.Style.FILL);
        dropHint.setColor(alpha(home.ui.selected, folder == null ? 65 : 105));
        canvas.drawRoundRect(left + pad, top + pad, left + w - pad, top + h - pad, radius, radius, dropHint);
        dropHint.setStyle(Paint.Style.STROKE);
        dropHint.setStrokeWidth(home.d(2));
        dropHint.setColor(alpha(home.ui.light && !home.prefs.getBoolean("wallpaper", true) ? Color.BLACK : Color.WHITE, 215));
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
        return input.busy() || settling();
    }

    int direction() {
        return home.grid.mirror ? -1 : 1;
    }

    boolean settling() {
        return pageAnimator != null;
    }

    private int origin(int page) {
        return page * direction() * getWidth();
    }

    int offset() {
        return origin(home.page) - strip.getScrollX();
    }

    void cancelPageAnimation() {
        ValueAnimator old = pageAnimator;
        pageAnimator = null;
        if (old != null) old.cancel();
    }

    int pausePageAnimation() {
        cancelPageAnimation();
        return offset();
    }

    void dropTile(Tile t) {
        View v = home.views.remove(t);
        tileSelection.remove(t);
        if (v == null) return;
        v.animate().setListener(null).withEndAction(null).cancel();
        if (v.getParent() instanceof ViewGroup)((ViewGroup) v.getParent()).removeView(v);
    }

    // Only a layout edit or catalog change may remove an app or page.
    private void syncPages() {
        Set<Tile> live = new HashSet<>(home.items);
        for (Tile t : new ArrayList<>(home.views.keySet())) if (!live.contains(t)) dropTile(t);
        while (layers.size() > home.pages) strip.removeView(layers.remove(layers.size() - 1));
        while (layers.size() < home.pages) layers.add(new FrameLayout(home));
        for (int i = 0; i < layers.size(); i++) {
            FrameLayout page = layers.get(i);
            int x = origin(i);
            LayoutParams lp = (LayoutParams) page.getLayoutParams();
            if (page.getParent() != strip) strip.addView(page, home.at(getWidth(), -1, x, 0));
            else if (lp.leftMargin != x || lp.width != getWidth())
                page.setLayoutParams(home.at(getWidth(), -1, x, 0));
        }
    }

    void layoutRail() {
        if (!home.grid.dockEnabled) {
            if (rail != null) removeView(rail);
            rail = null;
            return;
        }
        int rw = Math.min(getWidth() - 2 * home.grid.side, home.grid.dockCell() * MAX_PINS + home.d(8));
        int rx = (getWidth() - rw) / 2, color = alpha(home.ui.key, home.prefs.getBoolean("clearDock", false) ? 0 : 202);
        if (rail == null) {
            rail = new View(home);
            railColor = color;
            rail.setBackground(home.ui.box(color, 26));
            addView(rail, 1, home.at(rw, home.grid.dockHeight, rx, home.grid.dockTop));
        } else {
            LayoutParams p = (LayoutParams) rail.getLayoutParams();
            if (p.width != rw || p.height != home.grid.dockHeight || p.leftMargin != rx || p.topMargin != home.grid.dockTop)
                rail.setLayoutParams(home.at(rw, home.grid.dockHeight, rx, home.grid.dockTop));
            if (railColor != color) {
                railColor = color;
                rail.setBackground(home.ui.box(color, 26));
            }
        }
    }

    void populate(boolean animate, boolean refreshContent) {
        cancelPageAnimation();
        syncPages();
        layoutRail();
        // Queue the current page and dock before loading any off-screen icons.
        boolean first = home.views.isEmpty();
        if (first) for (Tile t : home.items) if (home.here(t))
            placeTile(t.page == DOCK ? this : layers.get(t.page), t, animate, refreshContent);
        for (Tile t : home.items) if (!first || !home.here(t))
            placeTile(t.page == DOCK ? this : layers.get(t.page), t, animate, refreshContent);
        selectPage(home.page);
        alignPage();
    }

    // Page number is the source of truth. A stopped window may be reattached
    // without a size change, so a layout-change listener alone is insufficient.
    // Return true only if a new layout pass is needed before publishing a frame.
    boolean restoreViewport() {
        if (busy() || home.actions.selecting || getWidth() <= 0 || getHeight() <= 0
                || home.items.isEmpty()) return false;
        boolean rebuild = home.grid.cw <= 0 || home.grid.ch <= 0
                || home.page < 0 || home.page >= home.pages || layers.size() != home.pages;
        if (strip.getParent() == null) {
            addView(strip, 0, new LayoutParams(-1,-1));
            rebuild = true;
        }
        FrameLayout page = rebuild ? null : layers.get(home.page);
        if (page == null || page.getParent() != strip) rebuild = true;
        if (!rebuild) {
            boolean occupied = false;
            for (Tile tile : home.items) {
                if (!home.here(tile)) continue;
                occupied = true;
                View view = home.views.get(tile);
                if (view == null || view.getParent() != (tile.page == DOCK ? this : page)) {
                    rebuild = true;
                    break;
                }
                // A layout pass while another window is covering Home can
                // leave a tile at the old margins even with the right parent.
                int x = home.grid.left(tile), y = home.grid.top(tile);
                LayoutParams lp = (LayoutParams) view.getLayoutParams();
                if (lp.leftMargin != x || lp.topMargin != y || lp.width != home.grid.width(tile)
                        || lp.height != home.grid.height(tile)) {
                    rebuild = true;
                    break;
                }
                if (!view.isLayoutRequested()) {
                    if (view.getLeft() != x) view.offsetLeftAndRight(x - view.getLeft());
                    if (view.getTop() != y) view.offsetTopAndBottom(y - view.getTop());
                }
                if (view.getVisibility() != VISIBLE || view.getAlpha() == 0f
                        || view.getScaleX() == 0f || view.getScaleY() == 0f) resetTile(view);
                if (!tile.widget() && missingImage(view)) refreshTile(tile);
            }
            if (!occupied) rebuild = true;
        }
        if (rebuild) {
            home.grid.dimensions();
            home.reflow(false, false);
            page = layers.get(home.page);
        }
        restoreLayer(strip);
        restoreLayer(page);
        if (page.getScrollX() != 0 || page.getScrollY() != 0) page.scrollTo(0, 0);
        int expected = origin(home.page);
        if (strip.getScrollX() != expected || strip.getScrollY() != 0) strip.scrollTo(expected, 0);
        if (!page.isLayoutRequested() && (page.getLeft() != expected || page.getWidth() != getWidth()
                || page.getHeight() != getHeight())) {
            page.setLayoutParams(home.at(getWidth(), -1, expected, 0));
        }
        return rebuild || page.isLayoutRequested();
    }

    private void restoreLayer(View v) {
        if (v.getVisibility() != VISIBLE || v.getAlpha() != 1f
                || v.getTranslationX() != 0 || v.getTranslationY() != 0
                || v.getScaleX() != 1f || v.getScaleY() != 1f) resetTile(v);
    }

    private boolean missingImage(View view) {
        if (view instanceof ImageView) return ((ImageView)view).getDrawable() == null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            if (group.getChildCount() == 0) return true;
            for (int i=0;i<group.getChildCount();i++) if (missingImage(group.getChildAt(i))) return true;
        }
        return false;
    }

    boolean visiblePageReady() {
        if (getWidth() < 1 || getHeight() < 1 || layers.size() <= home.page) return false;
        FrameLayout page = layers.get(home.page);
        if (page.getParent() != strip || strip.getParent() != this || page.getWidth() != getWidth()
                || page.getLeft() != strip.getScrollX() || offset() != 0 || strip.getScrollY() != 0) return false;
        for (Tile tile : home.items) {
            if (!home.here(tile) || tile.widget()) continue;
            View view = home.views.get(tile);
            if (view == null || view.getParent() != (tile.page == DOCK ? this : page)
                    || !view.isLaidOut() || view.getWidth() < 1 || view.getHeight() < 1
                    || !view.isShown() || view.getAlpha() <= 0 || waitingForImage(view)) return false;
        }
        return true;
    }

    private boolean waitingForImage(View view) {
        if (view instanceof ImageView) return home.artwork.awaitingFirstImage((ImageView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                if (waitingForImage(group.getChildAt(i))) return true;
        }
        return false;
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
        for (Tile t : new ArrayList<>(home.views.keySet())) {
            if (t.widget() || Collections.disjoint(t.apps, changed)) continue;
            refreshTile(t);
        }
        refreshWidgets();
    }

    void refreshTile(Tile t) {
        FrameLayout parent = t.page == DOCK ? this : layers.get(t.page);
        placeTile(parent, t, false, true);
    }

    void placeTile(FrameLayout parent, Tile t, boolean animate, boolean refreshContent) {
        int w = Math.max(1, home.grid.width(t)), h = Math.max(1, home.grid.height(t)), x = home.grid.left(t), y = home.grid.top(t);
        View v = home.views.get(t);
        boolean dock = t.page == DOCK;
        boolean sameParent = v != null && v.getParent() == parent;
        boolean previouslyVisible = sameParent && v.getWidth() > 0 && v.getHeight() > 0;
        float oldX = previouslyVisible ? v.getX() : x, oldY = previouslyVisible ? v.getY() : y;
        LayoutParams old = v != null && v.getLayoutParams() instanceof LayoutParams ? (LayoutParams) v.getLayoutParams() : null;
        boolean selectionChanged = !Objects.equals(tileSelection.get(t), home.actions.selecting);
        AppWidgetHostView cachedWidget = t.widget() ? home.widgets.hosts.get(t.widget) : null;
        boolean detachedWidget = cachedWidget != null && cachedWidget != v && cachedWidget.getParent() != v;
        boolean resized = old == null || old.width != w || old.height != h;
        boolean recreate = v == null || selectionChanged || detachedWidget
                || (home.actions.selecting && (refreshContent || resized))
                || (t.widget() && refreshContent && !home.widgets.hosts.containsKey(t.widget));
        if (!recreate && !t.widget() && !home.actions.selecting && (refreshContent || resized || !sameParent))
            home.tiles.bind((LinearLayout) v, t, w, h);
        if (recreate) {
            dropTile(t);
            v = makeTile(t, w, h);
            home.views.put(t, v);
            tileSelection.put(t, home.actions.selecting);
            if (v.getParent() instanceof ViewGroup)((ViewGroup) v.getParent()).removeView(v);
            parent.addView(v, home.at(w, h, x, y));
            resetTile(v);
            // Cross-page/new content is installed in its final position.
        } else if (!sameParent) {
            if (v.getParent() instanceof ViewGroup)((ViewGroup) v.getParent()).removeView(v);
            parent.addView(v, home.at(w, h, x, y));
            resetTile(v);
        } else if (resized || old.leftMargin != x || old.topMargin != y) {
            boolean slide = animate && !home.grid.reduceMotion && previouslyVisible && !t.widget() && !resized
                    && (parent == layers.get(home.page) || dock);
            v.animate().setListener(null).withEndAction(null).cancel();
            // For a same-size move, update margins in place and offset the
            // already measured view. No page-wide measure/layout per hover.
            if (!resized && v.isLaidOut()) {
                old.leftMargin = x;
                old.topMargin = y;
                v.offsetLeftAndRight(x - v.getLeft());
                v.offsetTopAndBottom(y - v.getTop());
            } else v.setLayoutParams(home.at(w, h, x, y));
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationX(slide ? oldX - x : 0);
            v.setTranslationY(slide ? oldY - y : 0);
            if (slide) v.animate().translationX(0).translationY(0).setDuration(home.motion.duration(TILE_DURATION))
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
            restoreWidgetSurface(cachedWidget);
        }
    }

    private void restoreWidgetSurface(AppWidgetHostView hostView) {
        if (hostView == null) return;
        // Host views are never scaled/translated by reorder animations.
        hostView.setAlpha(1f);
        hostView.setVisibility(VISIBLE);
        hostView.setTranslationX(0);
        hostView.setTranslationY(0);
        hostView.setScaleX(1f);
        hostView.setScaleY(1f);
    }

    void refreshWidgets() {
        if (input.dragging || !home.active) return;
        for (Tile t : new ArrayList<>(home.views.keySet())) {
            if (!t.widget() || !home.here(t)) continue;
            View tile = home.views.get(t);
            // An unavailable provider can recover after unlock without deleting
            // the saved placement or allocating a different widget ID.
            if (!home.widgets.hosts.containsKey(t.widget) && home.widgets.widgetInfo(t.widget) != null) {
                if (tile != null && tile.getParent() instanceof FrameLayout)
                    placeTile((FrameLayout) tile.getParent(), t, false, true);
            }
            AppWidgetHostView v = home.widgets.hosts.get(t.widget);
            if (v instanceof WidgetHost.FullView) {
                restoreWidgetSurface(v);
                WidgetHost.FullView surface = (WidgetHost.FullView) v;
                surface.sendSize(home.grid.width(t), home.grid.height(t));
                surface.recoverContent();
            }
        }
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

    void snapCurrentTiles() {
        for (Tile t : home.items) if (home.here(t)) resetTile(home.views.get(t));
    }

    private void selectPage(int page) {
        if (home.page != page) widgetEditor.dismiss();
        home.page = page;
        for (int i = 0; i < layers.size(); i++) {
            layers.get(i).setImportantForAccessibility(i == page ? IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        input.cells.rebuild(home.items, home.grid.cols, home.grid.rows, page);
        home.updateDots();
    }

    private void alignPage() {
        strip.scrollTo(origin(home.page), 0);
        widgetEditor.sync();
        if (!input.dragging) refreshWidgets();
    }

    void jumpTo(int page) {
        cancelPageAnimation();
        selectPage(page);
        alignPage();
    }

    void follow(float dx) {
        int next = home.page + (dx < 0 ? direction() : -direction());
        float travel = Math.max(-getWidth(), Math.min(getWidth(), dx));
        if (next < 0 || next >= home.pages) travel = MotionPolicy.edge(travel, getWidth());
        strip.scrollTo(origin(home.page) - Math.round(travel), 0);
    }

    void settled() {
        cancelPageAnimation();
        alignPage();
        flush();
    }

    void settle(int change) { settle(change, 0); }

    void settle(int change, float velocity) {
        if (layers.isEmpty()) return;
        cancelPageAnimation();
        int previous = home.page;
        int destination = Math.max(0, Math.min(previous + change, home.pages - 1));
        if (destination != previous) selectPage(destination);
        int start = strip.getScrollX(), end = origin(destination);
        if (start == end || home.grid.reduceMotion || getWidth() < 1) {
            alignPage();
            flush();
            return;
        }
        ValueAnimator motion = ValueAnimator.ofInt(start, end);
        pageAnimator = motion;
        home.motion.interact();
        float towards = (start - end) * velocity > 0 ? Math.abs(velocity) : 0;
        motion.setDuration(home.motion.duration(MotionPolicy.travel(Math.abs(start - end),
                getWidth(), towards, destination == previous)));
        motion.setInterpolator(PAGE_EASING);
        motion.addUpdateListener(a -> {
            if (pageAnimator == a) strip.scrollTo((int) a.getAnimatedValue(), 0);
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (pageAnimator != a) return;
                pageAnimator = null;
                alignPage();
                flush();
            }
        });
        motion.start();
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
