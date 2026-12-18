package soul.home;

import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One rendered icon per component and user. Each ImageView owns its drawable. */
final class Artwork {
    private static final class Icon {
        final Bitmap pixels;
        boolean refresh;

        Icon(Bitmap pixels, boolean provisional) {
            this.pixels = pixels;
            refresh = provisional;
        }
    }

    private static final class Request {
        final ArrayList<WeakReference<ImageView>> targets = new ArrayList<>();
        final boolean provisional;
        volatile boolean cancelled;

        Request(boolean provisional) {
            this.provisional = provisional;
        }
    }

    private final Handler ui;
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final Map<String, Request> waiting = new HashMap<>();
    private final LruCache<String, Icon> cache = new LruCache<String, Icon>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Icon icon) {
            return icon.pixels.getAllocationByteCount();
        }
    };

    Artwork(Handler ui) {
        this.ui = ui;
    }

    void invalidate(String id) {
        Request request = waiting.remove(id);
        if (request != null) request.cancelled = true;
        Icon icon = cache.get(id);
        if (icon != null) icon.refresh = true;
    }

    void remove(String id) {
        invalidate(id);
        cache.remove(id);
    }

    void close() {
        for (Request request : waiting.values()) request.cancelled = true;
        waiting.clear();
        cache.evictAll();
        worker.shutdownNow();
    }

    void load(ImageView view, AppEntry entry) {
        PackageManager pm = view.getContext().getApplicationContext().getPackageManager();
        if (entry == null) {
            view.setTag(null);
            view.setImageDrawable(pm.getDefaultActivityIcon());
            return;
        }
        if (entry.pkg.equals(view.getContext().getPackageName())) {
            // In-app items have no platform icon mask or overscan crop.
            view.setTag(null);
            view.setImageResource(R.drawable.soul_mark);
            return;
        }
        String id = entry.id;
        boolean same = id.equals(view.getTag()) && view.getDrawable() != null;
        view.setTag(id);
        Icon known = cache.get(id);
        if (known != null) {
            if (!same || !(view.getDrawable() instanceof BitmapDrawable)
                    || ((BitmapDrawable) view.getDrawable()).getBitmap() != known.pixels)
                view.setImageBitmap(known.pixels);
            if (!known.refresh) return;
        } else if (!same) view.setImageDrawable(pm.getDefaultActivityIcon());

        Request pending = waiting.get(id);
        if (pending != null && (!pending.provisional || entry.info == null)) {
            pending.targets.add(new WeakReference<>(view));
            return;
        }
        Request request = new Request(entry.info == null);
        if (pending != null) {
            pending.cancelled = true;
            request.targets.addAll(pending.targets);
        }
        request.targets.add(new WeakReference<>(view));
        waiting.put(id, request);
        int size = Math.min(192, Math.round(64 * view.getResources().getDisplayMetrics().density));
        worker.execute(() -> {
            if (request.cancelled) return;
            Bitmap pixels = read(pm, entry, size);
            if (!request.cancelled) ui.post(() -> publish(id, request, pixels));
        });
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
        int[] row = new int[size];
        for (int y = 0; y < size; y++) {
            pixels.getPixels(row, 0, size, 0, (y + size / 2) % size, size, 1);
            for (int pixel : row) if ((pixel >>> 24) > 0) return pixels;
        }
        return null;
    }

    private void publish(String id, Request request, Bitmap pixels) {
        if (waiting.get(id) != request) return;
        waiting.remove(id);
        if (pixels == null) return;
        cache.put(id, new Icon(pixels, request.provisional));
        for (WeakReference<ImageView> ref : request.targets) {
            ImageView target = ref.get();
            if (target != null && id.equals(target.getTag())) target.setImageBitmap(pixels);
        }
    }
}
