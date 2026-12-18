package soul.home;

import android.view.View;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Metadata belongs to a particular panel, even when the same Dialog is reused. */
final class PanelTasks {
    private final Home home;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayList<Future<?>> running = new ArrayList<>();
    private int generation;

    PanelTasks(Home home) { this.home = home; }

    <T> void load(View owner, Supplier<T> read, Consumer<T> apply) {
        int request = generation;
        running.add(worker.submit(() -> {
            if (Thread.currentThread().isInterrupted()) return;
            T data;
            try {
                data = read.get();
            } catch (RuntimeException badProvider) {
                android.util.Log.w("SoulHome", "Panel provider unavailable", badProvider);
                data = null;
            }
            T result = data;
            if (!Thread.currentThread().isInterrupted()) home.handler.post(() -> {
                if (request == generation && !home.isDestroyed() && !home.isFinishing()
                        && owner.isAttachedToWindow()) apply.accept(result);
            });
        }));
    }

    void cancel() {
        generation++;
        for (Future<?> work : running) work.cancel(true);
        running.clear();
    }

    void close() {
        cancel();
        worker.shutdownNow();
    }
}
