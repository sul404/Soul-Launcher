package soul.home;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Outline;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import java.util.ArrayList;

/** Give providers the actual allocated area, with no additional launcher inset. */
final class WidgetHost extends AppWidgetHost {
    WidgetHost(Context context) {
        super(context, 1510);
    }

    @Override protected AppWidgetHostView onCreateView(Context context, int id, AppWidgetProviderInfo info) {
        return new FullView(context);
    }

    static final class FullView extends AppWidgetHostView {
        int sentWidth = -1, sentHeight = -1;
        int requestedWidth = -1, requestedHeight = -1;
        boolean sizeQueued;
        final Runnable publishSize = () -> {
            sizeQueued = false;
            publishSizeNow();
        };
        final Runnable restoreContent = () -> {
            // A delayed provider update may be in flight. Only install the Android
            // default/initial RemoteViews if there is still genuinely no content.
            if (isAttachedToWindow() && getAppWidgetId() > 0 && getChildCount() == 0) {
                try {
                    updateAppWidget(null);
                } catch (RuntimeException ignored) {}
            }
        };
        private float radius;

        void corners(int option) {
            radius = (option == 0 ? 10 : option == 2 ? 34 : 23) * getResources().getDisplayMetrics().density;
            invalidateOutline();
        }
        FullView(Context context) {
            super(context);
            corners(context.getSharedPreferences("soul.home.v2", Context.MODE_PRIVATE).getInt("radius", 1));
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    float r = Math.min(radius,
                            Math.min(view.getWidth(), view.getHeight())*.25f);
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    outline.setAlpha(1);
                }
            });
            setClipToOutline(true);
        }
        @Override public void setAppWidget(int id, AppWidgetProviderInfo info) {
            super.setAppWidget(id, info);
            setPadding(0, 0, 0, 0);
        }
        @Override protected void onMeasure(int w, int h) {
            // Only expand the provider root. Never alter controls or text inside it.
            if (getChildCount() == 1) {
                ViewGroup.LayoutParams p = getChildAt(0).getLayoutParams();
                if (p != null) {
                    p.width = LayoutParams.MATCH_PARENT;
                    p.height = LayoutParams.MATCH_PARENT;
                }
            }
            super.onMeasure(w, h);
        }
        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            invalidateOutline();
            scheduleSize();
        }
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            scheduleSize();
            recoverContent();
        }
        void pause() {
            removeCallbacks(publishSize);
            sizeQueued = false;
            removeCallbacks(restoreContent);
        }
        @Override protected void onDetachedFromWindow() {
            pause();
            super.onDetachedFromWindow();
        }
        void recoverContent() {
            if (!isAttachedToWindow()) return;
            if (getChildCount() == 0) {
                removeCallbacks(restoreContent);
                postDelayed(restoreContent, 300);
            } else if (getWidth() > 0 && getHeight() > 0 &&
                    (getChildAt(0).getWidth() == 0 || getChildAt(0).getHeight() == 0)) {
                requestLayout();
                invalidate();
            }
        }
        void sendSize(int w, int h) {
            if (w <= 0 || h <= 0) return;
            if (w != requestedWidth || h != requestedHeight) {
                requestedWidth = w;
                requestedHeight = h;
                removeCallbacks(publishSize);
                sizeQueued = false;
            }
            scheduleSize();
        }
        void scheduleSize() {
            if (!isAttachedToWindow() || requestedWidth <= 0 || requestedHeight <= 0) return;
            if (!sizeQueued && (requestedWidth != sentWidth || requestedHeight != sentHeight))
                sizeQueued = postDelayed(publishSize, 120);
        }
        void publishSizeNow() {
            if (!isAttachedToWindow() || requestedWidth <= 0 || requestedHeight <= 0) return;
            if (!isShown() || getWidth() != requestedWidth || getHeight() != requestedHeight) return;
            int w = getWidth(), h = getHeight();
            if (w == sentWidth && h == sentHeight) return;
            float scale = getResources().getDisplayMetrics().density;
            int x = Math.max(1, Math.round(w / scale)), y = Math.max(1, Math.round(h / scale));
            Bundle b = new Bundle();
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, x);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, x);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, y);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, y);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
            if (Build.VERSION.SDK_INT >= 31) {
                ArrayList<SizeF> sizes = new ArrayList<>();
                sizes.add(new SizeF(x, y));
                b.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes);
            }
            try {
                updateAppWidgetOptions(b);
                sentWidth = w;
                sentHeight = h;
                // A resize can switch responsive RemoteViews. Keep the same host
                // and let Android update its content asynchronously.
                requestLayout();
                invalidate();
                recoverContent();
            } catch (RuntimeException unavailable) {
                // Never replace or detach a visible widget because options IPC
                // temporarily failed. A later resume/reattach retries the size.
                android.util.Log.w("SoulWidget", "Could not publish widget size", unavailable);
            }
        }
    }
}
