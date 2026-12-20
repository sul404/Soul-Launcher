package soul.home;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import soul.home.IconStore.Icon;

/** Keep the last good bitmap attached until a replacement is ready. */
final class Artwork {
    private static final class Request {
        final ArrayList<WeakReference<ImageView>> targets = new ArrayList<>();
        final boolean personal;
        AppEntry entry;
        volatile boolean cancelled;

        Request(AppEntry entry, boolean personal) {
            this.entry = entry;
            this.personal = personal;
        }
    }

    private final Handler ui;
    private final PackageManager pm;
    private final IconStore store;
    private final int edge, configuration;
    int restoredImages;
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final Map<String, Request> waiting = new HashMap<>();
    private final Set<String> verified = new HashSet<>(), changed = new HashSet<>();

    Artwork(Context context, Handler ui) {
        this.ui = ui;
        pm = context.getApplicationContext().getPackageManager();
        store = new IconStore(context);
        Configuration c = context.getResources().getConfiguration();
        edge = Math.min(192, Math.round(64 * context.getResources().getDisplayMetrics().density));
        configuration = Objects.hash(edge, c.densityDpi, c.uiMode & Configuration.UI_MODE_NIGHT_MASK,
                c.getLocales().toLanguageTags(), android.os.Build.FINGERPRINT);
    }

    void invalidate(String id) {
        Request request = waiting.remove(id);
        if (request != null) request.cancelled = true;
        deferred.remove(id);
        verified.remove(id);
        changed.add(id);
    }

    void remove(String id) {
        invalidate(id);
        store.remove(id);
    }

    // Stop pending decodes without dropping the images already in use. Rebind
    // only attached, unfinished targets when the host becomes visible again.
    private final Map<String, Request> deferred = new HashMap<>();
    private boolean paused;

    void suspend() {
        paused = true;
        for (Request r : waiting.values()) r.cancelled = true;
        deferred.putAll(waiting);
        waiting.clear();
    }

    void resume() {
        if (!paused) return;
        paused = false;
        for (Request request : deferred.values()) {
            for (WeakReference<ImageView> ref : request.targets) {
                ImageView view = ref.get();
                if (view != null && view.isAttachedToWindow() && targets(view, request.entry.id))
                    load(view, request.entry);
            }
        }
        deferred.clear();
    }

    void close() {
        deferred.clear();
        for (Request request : waiting.values()) request.cancelled = true;
        waiting.clear();
        worker.shutdownNow();
    }

    // A String tag identifies a pending image. An Icon tag owns the exact pixels
    // displayed by this view even after eviction from the shared LRU.
    boolean awaitingFirstImage(ImageView view) {
        Object tag = view.getTag();
        return tag instanceof String && waiting.containsKey(tag);
    }

    void load(ImageView view, AppEntry entry) {
        if (entry == null) {
            view.setTag(null);
            view.setImageDrawable(pm.getDefaultActivityIcon());
            return;
        }
        if (entry.pkg.equals(view.getContext().getPackageName())) {
            if (view.getTag() != this || view.getDrawable() == null)
                view.setImageResource(R.drawable.soul_mark);
            view.setTag(this);
            return;
        }
        String id = entry.id;
        boolean personal = entry.user.equals(android.os.Process.myUserHandle());
        Icon known = personal ? IconStore.memory.get(id) : null;
        if (known != null && known.configuration != configuration) known = null;
        if (known == null && view.getTag() instanceof Icon) {
            Icon attached = (Icon) view.getTag();
            if (attached.id.equals(id) && attached.configuration == configuration) known = attached;
        }
        if (known != null) {
            bind(view, known);
            if (!changed.contains(id) && (verified.contains(id) || entry.info == null)) return;
        } else if (!id.equals(view.getTag()) || view.getDrawable() == null) {
            view.setTag(id);
            view.setImageDrawable(pm.getDefaultActivityIcon());
        }

        Request request = paused ? deferred.get(id) : waiting.get(id);
        if (request != null) {
            // The package scan can finish while the first disk read is still running.
            // Upgrade that request in place instead of cancelling the visible page.
            if (entry.info != null) request.entry = entry;
            request.targets.add(new WeakReference<>(view));
            return;
        }
        Request next = new Request(entry, personal);
        next.targets.add(new WeakReference<>(view));
        if (paused) {
            deferred.put(id, next);
            return;
        }
        waiting.put(id, next);
        if (personal && known == null && !changed.contains(id)) {
            IconStore.io.execute(() -> {
                if (next.cancelled) return;
                Icon saved = store.read(id, configuration, edge);
                if (!next.cancelled) ui.post(() -> restored(id, next, saved));
            });
        } else resolve(next, known);
    }

    private void restored(String id, Request request, Icon saved) {
        if (waiting.get(id) != request) return;
        if (saved != null) {
            restoredImages++;
            show(request, saved);
            // AppCatalog will rebind when the user's launcher activity is confirmed.
            if (request.entry.info == null) {
                waiting.remove(id);
                return;
            }
        }
        resolve(request, saved);
    }

    private void resolve(Request request, Icon prior) {
        AppEntry entry = request.entry;
        boolean force = changed.contains(entry.id);
        worker.execute(() -> {
            if (request.cancelled) return;
            long updated = 0;
            if (request.personal) try {
                updated = pm.getPackageInfo(entry.pkg, 0).lastUpdateTime;
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {}
            boolean current = !force && prior != null && updated > 0 && updated == prior.updated;
            Bitmap pixels = current ? prior.pixels : read(pm, entry, edge);
            // A package-change broadcast can describe a component toggle or
            // metadata change. Compare on the worker, before touching any view.
            boolean same = current || (prior != null && pixels != null && prior.pixels.sameAs(pixels));
            Icon icon = same ? prior : pixels == null ? null : new Icon(entry.id, configuration, updated, pixels);
            Icon record = same && updated > 0 && prior.updated != updated
                    ? new Icon(entry.id, configuration, updated, prior.pixels) : icon;
            if (!request.cancelled) ui.post(() -> {
                if (waiting.get(entry.id) != request) return;
                if (icon == null && entry.info == null && request.entry.info != null) {
                    resolve(request, prior);
                    return;
                }
                waiting.remove(entry.id);
                if (icon == null) return;
                verified.add(entry.id);
                changed.remove(entry.id);
                show(request, icon);
                if (request.personal && record != prior) store.save(record);
            });
        });
    }

    private static void bind(ImageView view, Icon icon) {
        if (view.getTag() == icon && view.getDrawable() != null) return;
        view.setImageBitmap(icon.pixels);
        view.setTag(icon);
    }

    private static boolean targets(ImageView view, String id) {
        Object tag = view.getTag();
        return id.equals(tag) || (tag instanceof Icon && id.equals(((Icon) tag).id));
    }

    private void show(Request request, Icon icon) {
        if (request.personal) IconStore.memory.put(icon.id, icon);
        for (WeakReference<ImageView> ref : request.targets) {
            ImageView view = ref.get();
            if (view != null && targets(view, icon.id)) bind(view, icon);
        }
    }

    private static Bitmap read(PackageManager pm, AppEntry entry, int size) {
        if (entry.info != null) {
            try {
                Bitmap image = render(entry.info.getBadgedIcon(0), size);
                if (image != null) return image;
            } catch (RuntimeException ignored) {}
            try {
                Bitmap image = render(entry.info.getBadgedIcon(640), size);
                if (image != null) return image;
            } catch (RuntimeException ignored) {}
        }
        // Never substitute an unbadged personal icon for a work profile.
        if (!entry.user.equals(android.os.Process.myUserHandle())) return null;
        try {
            Bitmap image = render(pm.getActivityIcon(entry.component), size);
            if (image != null) return image;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {}
        try {
            return render(pm.getApplicationIcon(entry.pkg), size);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return null;
        }
    }

    // Some providers return a non-null drawable which paints no pixels. Reject
    // that result before it can replace a visible icon or enter the cache.
    static Bitmap render(Drawable drawable, int size) {
        if (drawable == null || size <= 0) return null;
        Drawable image = drawable.mutate();
        int w = Math.max(1, image.getIntrinsicWidth()), h = Math.max(1, image.getIntrinsicHeight());
        float scale = size / (float)Math.max(w, h);
        int dx = (size - Math.round(w * scale)) / 2, dy = (size - Math.round(h * scale)) / 2;
        Bitmap pixels = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        image.setBounds(dx, dy, size - dx, size - dy);
        image.draw(new Canvas(pixels));
        return hasPixels(pixels) ? pixels : null;
    }

    static boolean hasPixels(Bitmap pixels) {
        int size = pixels.getWidth();
        int[] row = new int[size];
        for (int y = 0; y < size; y++) {
            pixels.getPixels(row, 0, size, 0, (y + size / 2) % size, size, 1);
            for (int pixel : row) if ((pixel >>> 24) > 0) return true;
        }
        return false;
    }
}
