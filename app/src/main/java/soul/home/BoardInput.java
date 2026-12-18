package soul.home;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.VelocityTracker;
import android.widget.ImageView;
import soul.home.Layout.Tile;

import static soul.home.Layout.DOCK;
import static soul.home.Layout.move;

/** Owns one pointer sequence at a time. A cancelled edit never changes the stored order. */
final class BoardInput {
    private final Board board;
    private final Home home;
    private DragEdit edit;
    private final DropPreview preview;
    private DropPlan proposal;
    private int pendingSlot = -2, pendingPage = -2;
    private Dialog holdMenu;
    private static final int INSERT_DELAY = 145, FOLDER_DELAY = 380;
    float x0, y0, grabX, grabY, pageStart, lastX, lastY;
    boolean stopped = true, dragging, sizing, swiping, moved, longHeld, scrollWidget, horizontal;
    boolean continuingPage, removing, removeArmed;
    Tile held, hover, combine;
    int edge, vacant = -1, dockSlot = -1, dockSize;
    private int grabColumn, grabBottom;
    boolean after, center, previewed;
    private VelocityTracker velocity;
    private long tapTime;
    private float tapX, tapY;
    private View pressedIcon;

    private void press(Tile tile) {
        if (tile == null || tile.widget() || home.grid.reduceMotion || home.actions.selecting
                || !home.prefs.getBoolean("pressFeedback", false)) return;
        View container = home.views.get(tile);
        if (!(container instanceof android.view.ViewGroup)) return;
        pressedIcon = ((android.view.ViewGroup) container).getChildAt(0);
        if (pressedIcon != null) pressedIcon.animate().scaleX(.92f).scaleY(.92f)
                .setDuration(home.motion.duration(85)).setInterpolator(Board.TILE_EASING).start();
    }

    private void releasePress() {
        if (pressedIcon == null) return;
        pressedIcon.animate().scaleX(1f).scaleY(1f).setDuration(home.motion.duration(120))
                .setInterpolator(Board.TILE_EASING).start();
        pressedIcon = null;
    }

    private void blankTap(MotionEvent event) {
        int action = home.prefs.getInt("doubleTap", Layout.NONE);
        if (action == Layout.NONE || home.actions.selecting || home.ui.sheet != null) return;
        long now = event.getEventTime();
        long gap = now - tapTime;
        int radius = ViewConfiguration.get(home).getScaledDoubleTapSlop();
        if (tapTime != 0 && gap > 0 && gap <= ViewConfiguration.getDoubleTapTimeout()
                && Math.hypot(tapX - x0, tapY - y0) <= radius) {
            tapTime = 0;
            home.performAction(action);
        } else {
            tapTime = now;
            tapX = x0;
            tapY = y0;
        }
    }
    final int slop;
    BoardInput(Board board, Home home) {
        this.board = board;
        this.home = home;
        preview = new DropPreview(home);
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
        releasePress();
        tapTime = 0;
        MotionEvent cancel = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x0, y0, 0);
        board.dispatchChildren(cancel);
        cancel.recycle();
        home.motion.tick(HapticFeedbackConstants.LONG_PRESS);
        if (home.actions.selecting) {
            if (held != null) home.actions.select(held);
            return;
        }
        if (held == null) {
            home.settings.settings();
            return;
        }
        if (home.grid.locked) {
            if (!held.group() && !held.widget()) showHoldMenu();
            else home.actions.lockNotice();
            return;
        }
        View child = home.views.get(held);
        if (child == null || child.getWidth() < 1 || child.getHeight() < 1) return;
        dragging = true;
        if (held.widget()) board.widgetEditor.show(held);
        else showHoldMenu();
    }

    private void showHoldMenu() {
        if (!home.items.contains(held)) return;
        // The original window must keep this pointer until UP or CANCEL.
        home.ui.holding = true;
        try {
            home.actions.options(held);
            holdMenu = home.ui.sheet;
        } finally {
            home.ui.holding = false;
        }
    }

    private void releaseMenu(boolean keep) {
        Dialog menu = holdMenu;
        holdMenu = null;
        if (menu == null || home.ui.sheet != menu) return;
        if (keep) menu.getWindow().clearFlags(HomeUi.HOLD_FLAGS);
        else home.ui.close();
    }

    // Capture a bounded ghost only after a move has crossed the touch slop.
    private boolean startMove() {
        edit = new DragEdit(home.items, held, home.page);
        if (!sizing) {
            board.widgetEditor.dismiss();
            View child = home.views.get(held);
            if (child == null || child.getWidth() == 0 || child.getHeight() == 0) return false;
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
        return true;
    }

    void position(float x, float y) {
        home.ghost.setTranslationX(x - grabX);
        home.ghost.setTranslationY(y - grabY);
    }

    final Runnable over = this::preview;

    private void preview() {
        if (edit == null || !dragging || sizing || previewed || home.page != pendingPage) return;
        previewed = true;
        if (center && hover != null) {
            combine = hover;
            View v = home.views.get(hover);
            if (v != null && !home.grid.reduceMotion) v.animate().scaleX(.86f).scaleY(.86f)
                    .setDuration(home.motion.duration(140)).setInterpolator(Board.TILE_EASING).start();
            home.motion.tick(HapticFeedbackConstants.CLOCK_TICK);
            board.invalidate();
        } else if (proposal != null) {
            preview.show(proposal);
            showVacancy(proposal.slot);
            if (proposal.page == DOCK) {
                dockSlot = proposal.pins.indexOf(held);
                dockSize = proposal.pins.size();
                board.invalidate();
            }
        }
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
        resetHover(false);
    }

    private void resetHover(boolean moving) {
        home.handler.removeCallbacks(over);
        View v = home.views.get(combine);
        if (v != null && !home.grid.reduceMotion) v.animate().scaleX(1).scaleY(1)
                .setDuration(home.motion.duration(Board.TILE_DURATION)).setInterpolator(Board.TILE_EASING).start();
        hover = combine = null;
        proposal = null;
        pendingSlot = pendingPage = -2;
        center = previewed = false;
        dockSlot = -1;
        if (moving) preview.withdraw();
        else preview.clear();
        showVacancy(-1);
        board.invalidate();
    }

    private void showVacancy(int slot) {
        if (slot == vacant) return;
        vacant = slot;
        board.invalidate();
    }

    void drag(float x, float y) {
        if (!moved && Math.hypot(x - x0, y - y0) < (sizing ? Math.max(1, slop / 2) : slop)) return;
        if (!moved) {
            releaseMenu(false);
            if (!startMove()) return;
        }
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
        GridMetrics g = home.grid;
        boolean onDock = g.dockEnabled && y >= g.dockTop && y < g.dockTop + g.dockHeight;
        int slot = onDock ? DOCK : g.slotAt(x, y);
        Tile t = hit(x, y);
        if (!onDock && slot < 0) {
            clearHover();
            return;
        }
        // Hit testing stays on the original lattice. Do not turn the newly
        // opened space back into a folder if the finger slides inside it.
        if (previewed && proposal != null && !center && !held.widget()
                && slot >= 0 && slot == proposal.slot && pendingPage == home.page) return;
        float rx = t == null ? x / board.getWidth() : (x - g.left(t)) / g.width(t);
        float ry = t == null ? 0 : (y - g.top(t)) / g.height(t);
        boolean merge = t != null && t != held && !t.widget() && !held.widget() && !held.group()
                && rx > .24f && rx < .76f && ry > .20f && ry < .80f;
        boolean end = home.rtl() ? rx < .5f : rx > .5f;
        if (held.widget() || (!onDock && (t == null || t == held))) end = false;
        if (pendingPage == home.page && slot == pendingSlot && hover == t
                && center == merge && (merge || after == end)) return;
        resetHover(true);
        pendingPage = home.page;
        pendingSlot = slot;
        hover = t;
        after = end;
        center = merge;
        if (onDock) {
            proposal = DropPlan.dock(home.items, held, t, g.cols, g.rows, end, merge);
        } else {
            proposal = DropPlan.grid(home.items, held, home.page, g.cols, g.rows,
                    g.dockEnabled, slot, grabColumn, grabBottom, end, merge);
        }
        if (merge) home.handler.postDelayed(over, FOLDER_DELAY);
        else if (proposal != null) {
            if (proposal.moves.size() == 1 && proposal.slot >= 0 && held.page != DOCK) preview();
            else home.handler.postDelayed(over, INSERT_DELAY);
        }
    }

    void cancelDrag() {
        tapTime = 0;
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
        releasePress();
        if (!commit || swiping || continuingPage || dragging || removing) tapTime = 0;
        home.handler.removeCallbacks(hold);
        home.handler.removeCallbacks(flip);
        edge = 0;
        releaseMenu(commit && !moved && !sizing);
        if (dragging && moved) {
            Tile focus = held;
            boolean merged = false;
            boolean animate = !previewed;
            if (commit && !sizing) {
                if (combine != null) {
                    // Preserve the destination and every unrelated manual gap.
                    GridPlacement.remember(home.items, home.grid.rows);
                    merged = move(home.items, held, combine, false, true);
                    focus = combine;
                    commit = merged;
                } else {
                    if (proposal == null && held.widget() && home.grid.slotAt(lastX, lastY) >= 0)
                        home.tell(home.tr("المساحة ما تكفي لحجم الودجت", "The widget needs more space"));
                    commit = proposal != null && proposal.commit();
                }
            }
            if (!commit) {
                edit.cancel();
                home.page = edit.page;
            }
            clearHover();
            dragging = false;
            home.ghost.setVisibility(View.GONE);
            home.ghost.setImageDrawable(null);
            if (commit) home.store.edited();
            home.reflow(commit && animate && !sizing && !merged, merged, commit ? focus : null);
            if (!commit) home.board.snapCurrentTiles();
            else if (home.views.get(focus) != null) home.board.resetTile(home.views.get(focus));
            edit = null;
        }
        if (sizing) home.widgets.finishResize();
        dragging = false;
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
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
    }

    private boolean down(MotionEvent event, float x, float y) {
        if (!stopped) cancelDrag();
        home.motion.interact();
        velocity = VelocityTracker.obtain();
        velocity.addMovement(event);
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
        if (held != null) tapTime = 0;
        press(held);
        home.handler.postDelayed(hold, home.motion.holdTime);
        return board.dispatchChildren(event);
    }

    boolean dispatch(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        lastX = x;
        lastY = y;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) return down(ev, x, y);
        if (stopped) return true;
        if (velocity != null) velocity.addMovement(ev);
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
            if (longHeld) {
                if (!dragging && Math.hypot(dx, dy) > slop) releaseMenu(false);
                return true;
            }
            if (!swiping && !scrollWidget && Math.hypot(dx, dy) > slop) {
                home.handler.removeCallbacks(hold);
                releasePress();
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
                if (!dragging && Math.hypot(dx, dy) > slop) releaseMenu(false);
                // The destination layer can still be sliding in on a fast cross-page drop.
                if (dragging && board.settling()) board.settled();
                if (dragging) drag(x, y);
                finish(true);
                return true;
            }
            if (swiping || continuingPage) {
                float speed = 0;
                if (velocity != null) {
                    velocity.computeCurrentVelocity(1000, ViewConfiguration.get(home).getScaledMaximumFlingVelocity());
                    speed = horizontal ? velocity.getXVelocity() : velocity.getYVelocity();
                }
                int neighbor = home.page + (dx < 0 ? board.direction() : -board.direction());
                boolean hasPage = horizontal && neighbor >= 0 && neighbor < home.pages;
                if (swiping && MotionPolicy.commit(horizontal ? dx : dy, speed, slop, home.density,
                        board.getWidth(), hasPage)) {
                    float end = pageStart + dx;
                    boolean stayedOnDestination = continuingPage
                            && (Math.abs(end) < home.d(42) || Math.signum(end) != Math.signum(dx));
                    if (horizontal && stayedOnDestination) board.settle(0);
                    else home.performSwipe(horizontal ? dx : 0, horizontal ? 0 : dy, x0, speed);
                } else board.settle(0);
                finish(true);
                return true;
            }
            boolean blank = held == null && Math.hypot(dx, dy) <= slop;
            boolean result = board.dispatchChildren(ev);
            if (blank) blankTap(ev);
            finish(true);
            return result;
        }
        return board.dispatchChildren(ev);
    }
}
