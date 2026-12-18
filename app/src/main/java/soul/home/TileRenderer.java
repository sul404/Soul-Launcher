package soul.home;

import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import soul.home.Layout.Tile;

import static soul.home.Home.alpha;
import static soul.home.Layout.DOCK;

/** Bind app and folder contents without detaching their views on catalog updates. */
final class TileRenderer {
    private static final android.graphics.ColorMatrixColorFilter GRAY;
    static {
        android.graphics.ColorMatrix gray = new android.graphics.ColorMatrix();
        gray.setSaturation(0);
        GRAY = new android.graphics.ColorMatrixColorFilter(gray);
    }
    private final Home home;

    TileRenderer(Home home) {
        this.home = home;
    }

    private void bindIcon(ImageView image, String id) {
        home.artwork.load(image, home.apps.get(id));
        if (home.grid.mono) image.setColorFilter(GRAY);
        else image.clearColorFilter();
    }

    View appView(Tile t, int w, int h) {
        LinearLayout content = home.ui.line(true);
        content.setGravity(Gravity.CENTER);
        content.setOnClickListener(v -> {
            if (home.actions.selecting) home.actions.select(t);
            else if (t.group()) home.actions.folder(t);
            else home.catalog.launch(t.apps.get(0));
        });
        content.setHapticFeedbackEnabled(home.prefs.getBoolean("haptics",true));
        content.setOnLongClickListener(v -> {
            if (home.actions.selecting || home.board.input.busy()) return false;
            home.actions.options(t);
            return true;
        });
        bind(content, t, w, h);
        return content;
    }

    private void size(View view, int edge) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params.width == edge && params.height == edge) return;
        params.width = params.height = edge;
        view.setLayoutParams(params);
    }

    private void folderPreview(LinearLayout content, Tile t, int size) {
        GridLayout preview = (GridLayout) content.getChildAt(0);
        if (preview == null) {
            preview = new GridLayout(home);
            preview.setColumnCount(2);
            content.addView(preview, size, size);
        }
        size(preview, size);
        int pad = Math.max(1, size / 12), edge = Math.max(1, (size - 2 * pad) / 2);
        preview.setPadding(pad, pad, pad, pad);
        preview.setBackground(home.ui.box(alpha(home.ui.key, 226), Math.max(10, (int)(size / home.density * .30f))));
        int count = Math.min(4, t.apps.size());
        while (preview.getChildCount() > count) preview.removeViewAt(count);
        for (int i = 0; i < count; i++) {
            ImageView image = (ImageView) preview.getChildAt(i);
            if (image == null) {
                image = new ImageView(home);
                image.setPadding(home.d(1), home.d(1), home.d(1), home.d(1));
                preview.addView(image, edge, edge);
            }
            size(image, edge);
            bindIcon(image, t.apps.get(i));
        }
    }

    void bind(LinearLayout content, Tile tile, int w, int h) {
        boolean dock = tile.page == DOCK;
        boolean named = home.grid.labels && !dock && h > home.d(54);
        int room = h - (named ? home.d(20) : 0);
        int size = Math.max(1, Math.min(w, room) * (dock ? 76 : home.grid.iconPercent) / 100);
        // Only a conversion between a single app and a folder changes the structure.
        if (tile.group() != (content.getChildAt(0) instanceof GridLayout)) content.removeAllViews();
        String title;
        if (tile.group()) {
            folderPreview(content, tile, size);
            title = home.actions.title(tile);
            content.setContentDescription(title + " · " + tile.apps.size());
        } else {
            String id = tile.apps.get(0);
            AppEntry entry = home.apps.get(id);
            ImageView image = (ImageView) content.getChildAt(0);
            if (image == null) {
                image = new ImageView(home);
                content.addView(image, size, size);
            }
            size(image, size);
            // Frames surround the complete icon, including badges. Never crop
            // a pre-masked bitmap or change the target's cell dimensions.
            int frame = home.grid.frame;
            int inset = frame == 0 ? 0 : Math.max(1,Math.round(size*.115f));
            image.setPadding(inset, inset, inset, inset);
            image.setBackground(frame == 0 ? null : home.ui.box(Home.alpha(home.ui.key, 220),
                    Math.round(size / home.density * (frame == 1 ? .29f : .5f))));
            bindIcon(image, id);
            title = entry == null ? home.tr("متوقف", "Paused") : entry.name;
            content.setContentDescription(title);
        }
        TextView label = (TextView) content.getChildAt(1);
        if (!named) {
            if (label != null) content.removeView(label);
            return;
        }
        if (label == null) {
            label = home.ui.label(title, 12, home.ui.ink);
            label.setSingleLine();
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setPadding(home.d(2), 0, home.d(2), 0);
            content.addView(label, -1, home.d(20));
        }
        boolean photo = home.prefs.getBoolean("wallpaper", true);
        label.setText(title);
        label.setTextColor(photo ? Color.WHITE : home.ui.ink);
        label.setShadowLayer(photo ? home.d(3) : 0, 0, home.d(1), 0xdf000000);
    }
}
