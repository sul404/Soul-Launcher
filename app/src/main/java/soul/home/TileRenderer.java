package soul.home;

import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import soul.home.Layout.Tile;

import static soul.home.Home.alpha;
import static soul.home.Layout.DOCK;

/** Constructs app and folder views. Resizing applies only to widgets. */
final class TileRenderer {
    private final Home home;

    TileRenderer(Home home) {
        this.home = home;
    }

    ImageView appIcon(String id, boolean large) {
        ImageView im = new ImageView(home);
        im.setScaleType(ImageView.ScaleType.FIT_CENTER);
        AppEntry e = home.apps.get(id);
        if (e != null && e.pkg.equals(home.getPackageName())) im.setImageResource(R.drawable.soul_mark);
        else home.artwork.load(im, e, large);
        return im;
    }

    View appView(Tile t, int w, int h) {
        boolean dock = t.page == DOCK;
        boolean named = home.grid.labels && !dock && h > home.d(54);
        int room = h - (named ? home.d(20) : 0);
        int size = Math.max(1, Math.min(w, room) * (dock ? 76 : home.grid.iconPercent) / 100);
        LinearLayout content = home.ui.line(true);
        content.setGravity(Gravity.CENTER);
        String title;
        if (t.group()) {
            GridLayout preview = new GridLayout(home);
            preview.setColumnCount(2);
            int pad = Math.max(1, size / 12), edge = Math.max(1, (size - 2 * pad) / 2);
            preview.setPadding(pad, pad, pad, pad);
            preview.setBackground(home.ui.box(alpha(home.ui.key, 226), Math.max(10, (int)(size / home.density*.30f))));
            for (int i = 0; i<Math.min(4, t.apps.size()); i++) {
                ImageView im = appIcon(t.apps.get(i), size > home.d(125));
                im.setPadding(home.d(1), home.d(1), home.d(1), home.d(1));
                preview.addView(im, edge, edge);
            }
            content.addView(preview, size, size);
            title = home.actions.title(t);
            content.setContentDescription(title + " · " + t.apps.size());
        } else {
            String id = t.apps.get(0);
            AppEntry e = home.apps.get(id);
            ImageView im = appIcon(id, size > home.d(52));
            content.addView(im, size, size);
            title = e == null ? home.tr("متوقف", "Paused") : e.name;
            content.setContentDescription(title);
        }
        if (named) {
            boolean photo = home.prefs.getBoolean("wallpaper", true);
            TextView name = home.ui.label(title, 12, photo ? Color.WHITE : home.ui.ink);
            if (photo) name.setShadowLayer(home.d(3), 0, home.d(1), 0xdf000000);
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            name.setPadding(home.d(2), 0, home.d(2), 0);
            content.addView(name, -1, home.d(20));
        }
        content.setOnClickListener(v -> {
            if (home.actions.selecting) home.actions.select(t);
            else if (t.group()) home.actions.folder(t);
            else home.catalog.launch(t.apps.get(0));
        });
        content.setOnLongClickListener(v -> {
            if (!home.actions.selecting) home.actions.options(t);
            return true;
        });
        return content;
    }
}
