package soul.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.AtomicFile;
import android.util.LruCache;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Personal icons only. No activities, views, widgets or work-profile data survive here. */
final class IconStore {
    static final class Icon {
        final String id;
        final int configuration;
        final long updated;
        final Bitmap pixels;

        Icon(String id, int configuration, long updated, Bitmap pixels) {
            this.id = id;
            this.configuration = configuration;
            this.updated = updated;
            this.pixels = pixels;
        }
    }

    // Main thread only. An activity restart should not flush the whole process cache.
    static final LruCache<String, Icon> memory = new LruCache<String, Icon>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Icon icon) {
            return icon.pixels.getAllocationByteCount();
        }
    };

    // Reads, atomic commits, pruning and removals are ordered across activity lifetimes.
    static final ExecutorService io = Executors.newSingleThreadExecutor();
    private static final long BUDGET = 32L * 1024 * 1024;
    private static int writes;
    private final Context app;

    IconStore(Context context) {
        app = context.getApplicationContext();
    }

    private File file(String id) {
        File dir = new File(app.getCacheDir(), "personal-icons-v1");
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(68);
            for (byte b : hash) name.append(Integer.toHexString((b & 255) | 256), 1, 3);
            return new File(dir, name.append(".icon").toString());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    Icon read(String id, int configuration, int edge) {
        try {
            File f = file(id);
            AtomicFile entry = new AtomicFile(f);
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(entry.openRead()))) {
                if (in.readInt() != configuration) return null;
                long updated = in.readLong();
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                in.mark(64 * 1024);
                BitmapFactory.decodeStream(in, null, opts);
                if (opts.outWidth != edge || opts.outHeight != edge) return null;
                in.reset();
                Bitmap pixels = BitmapFactory.decodeStream(in);
                if (pixels == null || !Artwork.hasPixels(pixels)) return null;
                return new Icon(id, configuration, updated, pixels);
            }
        } catch (IOException | RuntimeException unavailable) {
            return null;
        }
    }

    void save(Icon icon) {
        io.execute(() -> {
            try {
                File f = file(icon.id);
                AtomicFile entry = new AtomicFile(f);
                FileOutputStream out = entry.startWrite();
                try {
                    DataOutputStream data = new DataOutputStream(out);
                    data.writeInt(icon.configuration);
                    data.writeLong(icon.updated);
                    if (!icon.pixels.compress(Bitmap.CompressFormat.PNG, 100, data))
                        throw new IOException("Cannot encode icon");
                    data.flush();
                    entry.finishWrite(out);
                } catch (IOException | RuntimeException failed) {
                    entry.failWrite(out);
                    return;
                }
                if ((writes++ & 15) == 0) prune(f.getParentFile());
            } catch (IOException | RuntimeException unavailable) {
                // A full or cleared cache does not prevent binding this app.
            }
        });
    }

    void remove(String id) {
        memory.remove(id);
        io.execute(() -> {
            try {
                new AtomicFile(file(id)).delete();
            } catch (RuntimeException ignored) {}
        });
    }

    private static void prune(File dir) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files == null) return;
        long bytes = 0;
        for (File f : files) bytes += f.length();
        if (bytes <= BUDGET) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (File f : files) {
            long size = f.length();
            if (f.delete()) bytes -= size;
            if (bytes <= BUDGET * 7 / 8) break;
        }
    }
}
