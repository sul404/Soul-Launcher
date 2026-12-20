package soul.home;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/** The backdrop, card, and icon grid are one surface. Only the desktop below it is blurred. */
final class FolderDialog extends Dialog {
    private final Home home;
    private final View source;
    final ScrollView card;
    final ColorDrawable shade = new ColorDrawable(Color.BLACK);
    private ValueAnimator animation;
    private float progress, dx, dy, originScale;
    private boolean measured, closing, blurred;

    FolderDialog(Home home, View source, String name, View grid, int width, int height) {
        super(home, android.R.style.Theme_Material_NoActionBar);
        this.home = home;
        this.source = source;
        FrameLayout outside = new FrameLayout(home);
        shade.setAlpha(0);
        outside.setBackground(shade);
        outside.setOnClickListener(v -> cancel());
        outside.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card = new ScrollView(home);
        int pad = home.d(12);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable glass = home.ui.box(home.ui.light ? 0x24ffffff : 0x1bdae6ff, 30);
        glass.setStroke(Math.max(1, home.d(.8f)), 0x43ffffff);
        card.setBackground(glass);
        card.setClipToOutline(true);
        card.setVerticalScrollBarEnabled(false);
        card.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        card.addView(grid, new ScrollView.LayoutParams(-1, -2));
        card.setClickable(true);
        int cardHeight = Math.min(height + 2 * pad, home.desk.getHeight() * 4 / 5);
        outside.addView(card, new FrameLayout.LayoutParams(width + 2 * pad, cardHeight, Gravity.CENTER));
        setContentView(outside);
        setTitle(name);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(0f);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setWindowAnimations(0);
        card.setAlpha(0);
        card.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (measured || closing || r <= l || b <= t) return;
            measured = true;
            int[] location = new int[2];
            card.getLocationOnScreen(location);
            float centerX = location[0] + card.getWidth() / 2f;
            float centerY = location[1] + card.getHeight() / 2f;
            originScale = .82f;
            if (source != null && source.isShown() && source.getWidth() > 0) {
                source.getLocationOnScreen(location);
                dx = location[0] + source.getWidth() / 2f - centerX;
                dy = location[1] + source.getHeight() / 2f - centerY;
                originScale = Math.max(.15f, Math.min(.58f,
                        Math.min(source.getWidth() / (float) card.getWidth(), source.getHeight() / (float) card.getHeight())));
            }
            apply(0);
            transition(true);
        });
        setOnDismissListener(ignored -> {
            if (home.ui.sheet == this) home.ui.sheet = null;
        });
    }

    @Override protected void onStart() {
        super.onStart();
        home.motion.interact();
        if (Build.VERSION.SDK_INT >= 31 && !home.grid.reduceMotion && home.desk.isHardwareAccelerated()
                && home.prefs.getBoolean("folderBlur", true)) {
            float radius = home.d(8);
            home.desk.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
            blurred = true;
        }
    }

    private void apply(float value) {
        progress = value;
        float scale = originScale + (1f - originScale) * value;
        card.setScaleX(scale);
        card.setScaleY(scale);
        card.setTranslationX(dx * (1f - value));
        card.setTranslationY(dy * (1f - value));
        card.setAlpha(Math.min(1f, value * 1.6f));
        shade.setAlpha(Math.round((blurred ? 138 : 175) * value));
    }

    private void stopAnimation() {
        ValueAnimator previous = animation;
        animation = null;
        if (previous != null) previous.cancel();
    }

    private void transition(boolean open) {
        stopAnimation();
        float target = open ? 1 : 0;
        if (home.grid.reduceMotion || !measured || progress == target) {
            apply(target);
            if (!open) dismiss();
            return;
        }
        ValueAnimator motion = ValueAnimator.ofFloat(progress, target);
        animation = motion;
        motion.setDuration(home.motion.duration(Math.max(65, Math.round((open ? 235 : 175) * Math.abs(target - progress)))));
        motion.setInterpolator(open ? new PathInterpolator(.17f, .75f, .22f, 1f)
                : new PathInterpolator(.37f, 0, .48f, 1f));
        motion.addUpdateListener(a -> apply((float) a.getAnimatedValue()));
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (animation != a) return;
                animation = null;
                if (!open) dismiss();
            }
        });
        motion.start();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        return closing || super.dispatchTouchEvent(event);
    }

    @Override public void onBackPressed() { cancel(); }

    @Override public void cancel() {
        if (closing || !isShowing()) return;
        closing = true;
        transition(false);
    }

    // Lifecycle changes and opening a different sheet bypass exit animation.
    @Override public void dismiss() {
        stopAnimation();
        if (Build.VERSION.SDK_INT >= 31 && blurred) {
            home.desk.setRenderEffect(null);
            blurred = false;
        }
        if (home.ui.sheet == this) home.ui.sheet = null;
        super.dismiss();
    }
}
