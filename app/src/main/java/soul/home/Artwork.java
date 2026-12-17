package soul.home;

import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Main-thread cache with independent requests per component, profile and resolution. */
final class Artwork {
    private final Handler ui;
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final LruCache<String, Drawable.ConstantState> cache = new LruCache<>(144);
    private final Set<String> stale = new HashSet<>();
    private final Map<String, Request> waiting = new HashMap<>();
    private static final class Request {
        final List<WeakReference<ImageView>> targets = new ArrayList<>();
        final boolean provisional;
        volatile boolean cancelled;
        Request(boolean provisional) {
            this.provisional = provisional;
        }
    }

    Artwork(Handler ui) {
        this.ui = ui;
    }

    private void cancel(String key) {
        Request old = waiting.remove(key);
        if (old != null) old.cancelled = true;
    }

    void invalidate(String id) {
        for (String key : new String[]{id + "#normal", id + "#large"}) {
            cancel(key);
            if (cache.get(key) != null) stale.add(key);
        }
    }

    void remove(String id) {
        for (String key : new String[]{id + "#normal", id + "#large"}) {
            cancel(key);
            cache.remove(key);
            stale.remove(key);
        }
    }

    void close() {
        for (Request r : waiting.values()) r.cancelled = true;
        waiting.clear();
        stale.clear();
        cache.evictAll();
        worker.shutdownNow();
    }

    void load(ImageView into, AppEntry entry, boolean high) {
        PackageManager pm = into.getContext().getApplicationContext().getPackageManager();
        if (entry == null) {
            into.setTag(null);
            into.setImageDrawable(pm.getDefaultActivityIcon());
            return;
        }
        String key = entry.id + (high ? "#large" : "#normal");
        boolean same = key.equals(into.getTag()) && into.getDrawable() != null;
        into.setTag(key);
        Drawable.ConstantState known = cache.get(key);
        if (known != null) {
            into.setImageDrawable(known.newDrawable(into.getResources()));
            if (!stale.contains(key)) return;
        } else if (!same) {
            Drawable.ConstantState other = cache.get(entry.id + (high ? "#normal" : "#large"));
            into.setImageDrawable(other == null ? pm.getDefaultActivityIcon() : other.newDrawable(into.getResources()));
        }
        Request pending = waiting.get(key);
        if (pending != null && pending.provisional && entry.info != null) {
            cancel(key);
            pending = null;
        }
        if (pending != null) {
            pending.targets.add(new WeakReference<>(into));
            return;
        }
        Request request = new Request(entry.info == null);
        request.targets.add(new WeakReference<>(into));
        waiting.put(key, request);
        worker.execute(() -> {
            if (request.cancelled) return;
            Drawable image = null;
            try {
                image = entry.info == null ? pm.getActivityIcon(entry.component) : entry.info.getBadgedIcon(high ? 640 : 0);
            } catch (PackageManager.NameNotFoundException|RuntimeException ignored) {}
            if (image == null && entry.info != null) try {
                image = entry.info.getBadgedIcon(0);
            } catch (RuntimeException ignored) {}
            Drawable result = image;
            if (!request.cancelled) ui.post(() -> publish(key, request, result));
        });
    }

    private void publish(String key, Request request, Drawable result) {
        if (waiting.get(key) != request) return;
        waiting.remove(key);
        if (result == null) return;
        // Keep the last rendered icon across transient package failures.
        Drawable.ConstantState state = result.getConstantState();
        if (state != null) {
            cache.put(key, state);
            if (request.provisional) stale.add(key);
            else stale.remove(key);
        }
        for (WeakReference<ImageView> ref : request.targets) {
            ImageView view = ref.get();
            if (view == null || !key.equals(view.getTag())) continue;
            view.setImageDrawable(state == null ? result : state.newDrawable(view.getResources()));
        }
    }
}
