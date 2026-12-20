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
        DropPlan preview = DropPlan.dock(tiles,held,target,4,4,false,false);
        assertNotNull(preview);
        assertTrue(target.pinned);
        assertFalse(held.pinned);
        assertSame(held, preview.pins.get(0));
        assertSame(target, tiles.get(0));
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
        assertNull(DropPlan.dock(items,widget,app,5,6,false,false));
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
        assertNull(DropPlan.dock(tiles,a,b,4,4,true,false));
        assertFalse(a.pinned);
        assertTrue(b.pinned);
    }
}
