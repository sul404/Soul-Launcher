package soul.home;

import android.animation.ValueAnimator;
import android.os.Build;
import android.os.PowerManager;
import android.view.Display;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowManager;

/** Animation policy shared by the workspace, folders, panels and drag feedback. */
final class Motion {
    private final Home home;
    private final Runnable idle = new Runnable() {
        @Override public void run() {
            if (home.active && home.board.busy()) home.handler.postDelayed(this, 500);
            else rate(false);
        }
    };
    private int speed = 1;
    private boolean boost, haptics, elevated;
    int holdTime;

    Motion(Home home) { this.home = home; }

    void read() {
        speed = home.prefs.getInt("motionSpeed", 1);
        boost = home.prefs.getBoolean("boost", false);
        haptics = home.prefs.getBoolean("haptics", true);
        holdTime = MotionPolicy.hold(ViewConfiguration.getLongPressTimeout(), home.prefs.getInt("holdTime", 1));
        home.grid.reduceMotion = home.prefs.getBoolean("reduceMotion", false)
                || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled());
        if (!boost && elevated) stop();
    }

    int duration(int ms) {
        return home.grid.reduceMotion ? 0 : MotionPolicy.scale(ms, speed);
    }

    void tick(int kind) {
        if (haptics && home.active) home.board.performHapticFeedback(kind);
    }

    // Only vote while interacting. Never request a different display resolution.
    void interact() {
        if (!home.active || !boost) return;
        if (!elevated) rate(true);
        if (elevated) {
            home.handler.removeCallbacks(idle);
            home.handler.postDelayed(idle, 1100);
        }
    }

    void stop() {
        home.handler.removeCallbacks(idle);
        rate(false);
    }

    private void rate(boolean fast) {
        if (elevated == fast) return;
        float hz = 0;
        if (fast) {
            PowerManager power = home.getSystemService(PowerManager.class);
            if (power != null && power.isPowerSaveMode()) return;
            Display display = home.root.getDisplay();
            if (display == null) return;
            Display.Mode active = display.getMode();
            for (Display.Mode mode : display.getSupportedModes())
                if (mode.getPhysicalWidth() == active.getPhysicalWidth()
                        && mode.getPhysicalHeight() == active.getPhysicalHeight())
                    hz = Math.max(hz, mode.getRefreshRate());
            if (hz < 65f) return;
        }
        Window window = home.getWindow();
        WindowManager.LayoutParams attrs = window.getAttributes();
        attrs.preferredRefreshRate = hz;
        window.setAttributes(attrs);
        elevated = fast;
    }

    void enter(View surface, boolean fromBottom, boolean backwards) {
        if (home.grid.reduceMotion) return;
        if (fromBottom) surface.setTranslationY(home.d(22));
        else surface.setTranslationX(home.d(14) * (home.rtl() == backwards ? 1 : -1));
        surface.setAlpha(.85f);
        surface.animate().translationX(0).translationY(0).alpha(1)
                .setInterpolator(Board.TILE_EASING).setDuration(duration(fromBottom ? 195 : 160)).start();
    }
}
