package soul.home;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import soul.home.Layout.Tile;

/** A scaled view of the actual arrangement. Never opens packages or reads app icons. */
final class GridPreview extends View {
    private final Home home;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    GridPreview(Home home) {
        super(home);
        this.home = home;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setBackground(home.ui.box(home.ui.bg, 16));
    }

    @Override protected void onDraw(Canvas c) {
        GridMetrics grid = home.grid;
        float pad = home.d(6);
        float bottom = getHeight() - pad;
        if (grid.dockEnabled) {
            float y = bottom - home.d(12);
            paint.setColor(home.ui.key);
            c.drawRoundRect(pad,y,getWidth()-pad,bottom,home.d(5),home.d(5),paint);
            paint.setColor(home.ui.selected);
            float gap = (getWidth()-2*pad)/4;
            for (int i=0; i<home.dockItems.size(); i++) {
                float x = getWidth()/2f + (i - (home.dockItems.size()-1)*.5f) * gap;
                c.drawCircle(x, (y+bottom)/2, home.d(3), paint);
            }
            bottom = y - home.d(3);
        }
        float cw = (getWidth()-2*pad)/grid.cols, ch = (bottom-pad)/grid.rows;
        float side = Math.min(cw,ch) * grid.iconPercent / 100f;
        for (Tile tile : home.items) {
            if (tile.page != home.page) continue;
            int w = Math.min(grid.cols, tile.w), h = Math.min(grid.rows,tile.h);
            float x = pad + (home.rtl() ? grid.cols - tile.x - w : tile.x) * cw;
            float y = pad + tile.y * ch;
            if (tile.widget()) {
                paint.setColor(Home.alpha(home.ui.selected, 100));
                c.drawRoundRect(x+1,y+1,x+cw*w-1,y+ch*h-1,side*.45f,side*.45f,paint);
            } else {
                x += (cw-side)/2f;
                y += (ch-side)/2f;
                paint.setColor(tile.group() ? home.ui.ink : Home.alpha(home.ui.selected, 195));
                c.drawRoundRect(x,y,x+side,y+side,side*.32f,side*.32f,paint);
            }
        }
    }
}
