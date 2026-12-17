package soul.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ImageView;
import soul.home.Layout.Tile;

import static soul.home.Layout.DOCK;
import static soul.home.Layout.MAX_PINS;
import static soul.home.Layout.move;

/** Owns one pointer sequence at a time. A cancelled edit never changes the stored order. */
final class BoardInput {
    private final Board board;
    private final Home home;
    private DragEdit edit;
    float x0, y0, grabX, grabY, pageStart, lastX, lastY;
    boolean stopped = true, dragging, sizing, swiping, moved, longHeld, scrollWidget, horizontal;
    boolean continuingPage, removing, removeArmed;
    Tile held, hover, combine;
    int edge, vacant = -1;
    private int grabColumn, grabBottom;
    boolean after, center, previewed;
    final int slop;
    BoardInput(Board board, Home home) {
        this.board = board;
        this.home = home;
        slop = ViewConfiguration.get(home).getScaledTouchSlop();
    }

    boolean busy() {
        return dragging || swiping || !stopped;
    }

    final CellIndex cells = new CellIndex();
    Tile hit(float x, float y) {
        GridMetrics g = home.grid;
        return cells.hit(x, y, home.rtl(), board.getWidth(), g.gridLeft, g.startTop, g.cw, g.ch,
                g.dockTop, g.dockHeight, g.dockCell());
    }

    void stopChildren(MotionEvent ev) {
        MotionEvent stop = MotionEvent.obtain(ev);
        stop.setAction(MotionEvent.ACTION_CANCEL);
        board.dispatchChildren(stop);
        stop.recycle();
    }

    final Runnable hold = this::beginHold;

    private void beginHold() {
        if (longHeld || stopped || swiping || home.ui.sheet != null || !home.active || scrollWidget) return;
        longHeld = true;
        MotionEvent cancel = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x0, y0, 0);
        board.dispatchChildren(cancel);
        cancel.recycle();
        home.board.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (home.actions.selecting) {
            if (held != null) home.actions.select(held);
            return;
        }
        if (held == null) {
            home.settings.settings();
            return;
        }
        if (home.grid.locked) {
            home.actions.lockNotice();
            return;
        }
        View child = home.views.get(held);
        if (child == null || child.getWidth() < 1 || child.getHeight() < 1) return;
        dragging = true;
        if (held.widget()) board.widgetEditor.show(held);
    }

    // Capture a bounded ghost only after a move has crossed the touch slop.
    private void startMove() {
        edit = new DragEdit(home.items, held, home.page);
        if (!sizing) {
            board.widgetEditor.dismiss();
            View child = home.views.get(held);
            if (child == null || child.getWidth() == 0 || child.getHeight() == 0) return;
            int w = child.getWidth(), h = child.getHeight();
            // A drag snapshot has a bounded pixel count even for full-screen widgets.
            float scale = Math.min(1f, 900f / Math.max(w, h));
            Bitmap snapshot = Bitmap.createBitmap(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(snapshot);
            canvas.scale(scale, scale);
            try {
                child.draw(canvas);
            } catch (RuntimeException ex) {
                canvas.drawColor(home.ui.key);
            }
            home.ghost.setImageBitmap(snapshot);
            home.ghost.setScaleType(ImageView.ScaleType.FIT_XY);
            grabX = Math.max(0, Math.min(w, x0 - child.getX()));
            grabY = Math.max(0, Math.min(h, y0 - child.getY()));
            GridMetrics grid = home.grid;
            int localX = Math.min(w - 1, (int) grabX);
            grabColumn = held.widget() ? (home.rtl() ? w - 1 - localX : localX) / grid.cw : 0;
            grabBottom = held.widget() ? Math.max(0, h - 1 - (int) grabY) / grid.ch : 0;
            home.ghost.setLayoutParams(home.at(w, h, 0, 0));
            home.ghost.setVisibility(View.VISIBLE);
            position(x0, y0);
            child.setVisibility(View.INVISIBLE);
        }
    }

    void position(float x, float y) {
        home.ghost.setTranslationX(x - grabX);
        home.ghost.setTranslationY(y - grabY);
    }

    final Runnable over = this::preview;

    private void preview() {
        if (edit == null || !dragging || sizing || hover == null || hover == held) return;
        if (previewed) return;
        previewed = true;
        if (center && !held.widget() && !held.group() && !hover.widget()) {
            combine = hover;
            View v = home.views.get(hover);
            if (v != null) {
                if (!home.grid.reduceMotion) v.animate().scaleX(.88f).scaleY(.88f)
                        .setDuration(Board.TILE_DURATION).setInterpolator(Board.TILE_EASING).start();
                home.board.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            return;
        }
        if (edit.place(hover, after, home.grid.dockEnabled, home.dockItems.size())) home.reflow(true, false);
    }

    final Runnable flip = new Runnable() {
        @Override public void run() {
            if (!dragging || sizing || edge == 0) return;
            int next = home.page + edge;
            if (next < 0 || next >= home.pages) return;
            clearHover();
            showVacancy(-1);
            // Slide the prepared pages; keep the ghost tracking the finger.
            home.board.settle(edge);
            home.handler.postDelayed(this, 750);
        }
    };

    void clearHover() {
        home.handler.removeCallbacks(over);
        View v = home.views.get(combine);
        if (v != null && !home.grid.reduceMotion) v.animate().scaleX(1).scaleY(1)
                .setDuration(Board.TILE_DURATION).setInterpolator(Board.TILE_EASING).start();
        hover = combine = null;
        previewed = false;
    }

    private void showVacancy(int slot) {
        if (slot == vacant) return;
        vacant = slot;
        board.invalidate();
    }

    void drag(float x, float y) {
        if (!moved && Math.hypot(x - x0, y - y0) < (sizing ? Math.max(1, slop / 2) : slop)) return;
        if (!moved) startMove();
        moved = true;
        if (sizing) {
            int w = Math.min(edit.width, home.grid.cols)
                    + Math.round((home.rtl() ? -1 : 1) * (x - x0) / home.grid.cw);
            int h = Math.min(edit.height, home.grid.rows) + Math.round((y0 - y) / home.grid.ch);
            home.widgets.resize(held, w, h);
            return;
        }
        position(x, y);
        int dir = (x < home.d(16) ? -1 : x > home.board.getWidth() - home.d(16) ? 1 : 0) * home.board.direction();
        if (edge != dir) {
            edge = dir;
            home.handler.removeCallbacks(flip);
            if (edge != 0) home.handler.postDelayed(flip, 540);
        }
        if (board.settling()) {
            clearHover();
            showVacancy(-1);
            return;
        }
        Tile t = hit(x, y);
        if (t == null || t == held) {
            clearHover();
            GridMetrics g = home.grid;
            showVacancy(GridPlacement.dropSlot(home.items, held, home.page, g.cols, g.rows,
                    g.slotAt(x, y), grabColumn, grabBottom));
            return;
        }
        showVacancy(-1);
        if (edge != 0) {
            clearHover();
            return;
        }
        float rx = (x - home.grid.left(t)) / home.grid.width(t), ry = (y - home.grid.top(t)) / home.grid.height(t);
        boolean merge = rx>.24f && rx<.76f && ry>.2f && ry<.8f && !held.widget() && !held.group() && !t.widget();
        boolean end = home.rtl() ? rx<.5f : rx>.5f;
        if (hover != t || center != merge || (!merge && end != after)) {
            clearHover();
            hover = t;
            after = end;
            center = merge;
            home.handler.postDelayed(over, merge ? 360 : 70);
        }
    }

    void cancelDrag() {
        if (!stopped) {
            if (!dragging && !swiping && !continuingPage && !removing) {
                long now = SystemClock.uptimeMillis();
                MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, lastX, lastY, 0);
                board.dispatchChildren(cancel);
                cancel.recycle();
            }
            finish(false);
        }
        if (board.settling() || board.offset() != 0) board.settled();
    }

    void finish(boolean commit) {
        home.handler.removeCallbacks(hold);
        home.handler.removeCallbacks(flip);
        edge = 0;
        Tile menu = commit && dragging && !moved && !sizing ? held : null;
        if (dragging && moved) {
            Tile focus = held;
            boolean merged = false;
            if (commit) {
                // A fast drop can beat the hover timer. Only merging needs a dwell.
                if (!center && hover != null && !previewed) preview();
                if (!sizing && vacant >= 0) {
                    edit.drop(home.page, home.grid.cols, home.grid.rows, vacant);
                } else if (combine != null) {
                    merged = move(home.items, held, combine, false, true);
                    focus = combine;
                }
                else if (!sizing && home.grid.dockEnabled && !held.widget()
                        && lastY >= home.grid.dockTop && lastY < home.grid.dockTop + home.grid.dockHeight
                        && home.dockItems.size() < MAX_PINS) {
                    held.pinned = true;
                } else if (!sizing && hover == null && hit(lastX, lastY) == null) {
                    if (held.widget() && home.grid.slotAt(lastX, lastY) >= 0)
                        home.tell(home.tr("المساحة ما تكفي لحجم الودجت", "The widget needs more space"));
                    commit = false;
                }
            }
            if (!commit) {
                edit.cancel();
                home.page = edit.page;
            }
            showVacancy(-1);
            clearHover();
            dragging = false;
            home.ghost.setVisibility(View.GONE);
            home.ghost.setImageDrawable(null);
            if (commit) {
                home.store.edited();
            }
            home.reflow(false, merged, commit ? focus : null);
            if (!commit) home.board.snapCurrentTiles();
            else if (home.views.get(focus) != null) home.board.resetTile(home.views.get(focus));

            edit = null;
        }
        if (sizing) home.widgets.finishResize();
        dragging = false;
        stopped = true;
        swiping = false;
        held = null;
        longHeld = false;
        sizing = false;
        scrollWidget = false;
        continuingPage = false;
        removing = removeArmed = false;
        board.widgetEditor.pressRemove(false);
        home.board.flush();
        if (menu != null) home.actions.options(menu);
    }

    private boolean down(MotionEvent event, float x, float y) {
        if (!stopped) cancelDrag();
        x0 = x;
        y0 = y;
        moved = stopped = swiping = longHeld = scrollWidget = false;
        continuingPage = board.settling();
        pageStart = continuingPage ? board.pausePageAnimation() : 0;
        if (continuingPage) return true;

        Tile resize = board.widgetEditor.resizeTarget(x, y);
        if (resize != null) {
            held = resize;
            dragging = sizing = longHeld = true;
            return true;
        }
        if (board.widgetEditor.hitRemove(x, y)) {
            removing = removeArmed = true;
            board.widgetEditor.pressRemove(true);
            return true;
        }
        board.widgetEditor.dismiss();
        held = hit(x, y);
        home.handler.postDelayed(hold, Math.max(340, ViewConfiguration.getLongPressTimeout() - 65));
        return board.dispatchChildren(event);
    }

    boolean dispatch(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        lastX = x;
        lastY = y;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) return down(ev, x, y);
        if (stopped) return true;
        if (act == MotionEvent.ACTION_CANCEL || act == MotionEvent.ACTION_POINTER_DOWN) {
            if (!removing) stopChildren(ev);
            if (!dragging && board.offset() != 0) board.settle(0);
            finish(false);
            return true;
        }
        if (removing) {
            if (!board.widgetEditor.hitRemove(x, y)) removeArmed = false;
            board.widgetEditor.pressRemove(removeArmed);
            if (act == MotionEvent.ACTION_UP) {
                if (removeArmed) board.widgetEditor.clickRemove();
                finish(true);
            }
            return true;
        }
        float dx = x - x0, dy = y - y0;
        if (act == MotionEvent.ACTION_MOVE) {
            if (dragging) {
                drag(x, y);
                return true;
            }
            if (longHeld) return true;
            if (!swiping && !scrollWidget && Math.hypot(dx, dy) > slop) {
                home.handler.removeCallbacks(hold);
                horizontal = Math.abs(dx) > Math.abs(dy);
                if (continuingPage && !horizontal) return true;
                if (!home.actions.selecting && held != null && held.widget() && !horizontal) scrollWidget = true;
                else {
                    if (!continuingPage) stopChildren(ev);
                    swiping = true;
                }
            }
            if (swiping) {
                if (horizontal) board.follow(pageStart + dx);
                return true;
            }
            if (continuingPage) return true;
        }
        if (act == MotionEvent.ACTION_UP) {
            home.handler.removeCallbacks(hold);
            if (dragging || longHeld) {
                // The destination layer can still be sliding in on a fast cross-page drop.
                if (dragging && board.settling()) board.settled();
                if (dragging) drag(x, y);
                finish(true);
                return true;
            }
            if (swiping || continuingPage) {
                if (swiping && Math.abs(horizontal ? dx : dy) > Math.max(slop * 2, home.d(42))) {
                    float end = pageStart + dx;
                    boolean stayedOnDestination = continuingPage
                            && (Math.abs(end) < home.d(42) || Math.signum(end) != Math.signum(dx));
                    if (horizontal && stayedOnDestination) board.settle(0);
                    else home.performSwipe(horizontal ? dx : 0, horizontal ? 0 : dy, x0);
                } else board.settle(0);
                finish(true);
                return true;
            }
            boolean result = board.dispatchChildren(ev);
            finish(true);
            return result;
        }
        return board.dispatchChildren(ev);
    }
}
