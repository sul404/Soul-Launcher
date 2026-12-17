package soul.home;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static soul.home.Layout.*;

public class DragEditTest {
    @Test public void cancelRestoresDockReplacementAndOrder() {
        List<Tile> tiles = new ArrayList<>();
        for (int i=0;i<12;i++) tiles.add(new Tile("app" + i));
        seedDock(tiles);
        arrange(tiles,4,4,true);
        Tile target = tiles.get(0), held = tiles.get(9);
        List<Tile> original = new ArrayList<>(tiles);
        DragEdit edit = new DragEdit(tiles, held, 0);
        assertTrue(edit.place(target,false,true,4));
        assertFalse(target.pinned);
        assertTrue(held.pinned);
        assertSame(held, tiles.get(0));
        edit.cancel();
        assertFalse(held.pinned);
        assertTrue(target.pinned);
        assertEquals(original, tiles);
    }

    @Test public void resizeRollbackKeepsHostIdAndOriginalPage() {
        Tile widget = new Tile(), app = new Tile("app");
        widget.widget = 8;
        widget.w = 2;
        widget.h = 1;
        app.pinned = true;
        List<Tile> items = new ArrayList<>(Arrays.asList(app, widget));
        arrange(items, 5, 6, true);
        DragEdit edit = new DragEdit(items,widget,2);
        assertFalse(edit.place(app,false,true,1));
        widget.w = 5;
        widget.h = 6;
        edit.cancel();
        assertEquals(2, edit.page);
        assertEquals(8, widget.widget);
        assertEquals(2, widget.w);
        assertEquals(1, widget.h);
        assertFalse(widget.pinned);
    }

    @Test public void placingAtStaleTargetCannotChangePins() {
        Tile a = new Tile("a"), b = new Tile("b");
        b.pinned = true;
        List<Tile> tiles = new ArrayList<>(Arrays.asList(a));
        DragEdit edit = new DragEdit(tiles, a, 0);
        assertFalse(edit.place(b,true,true,4));
        assertFalse(a.pinned);
        assertTrue(b.pinned);
    }
}
