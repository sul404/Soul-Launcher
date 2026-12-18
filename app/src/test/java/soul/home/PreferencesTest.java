package soul.home;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import soul.home.Layout.Tile;

public class PreferencesTest {
    private static String id(String name) { return "0|sample.app/." + name; }
    private static Tile app(String name) { return new Tile(id(name)); }
    private static Tile widget(int id) {
        Tile t = new Tile();
        t.widget = id;
        t.w = 2;
        t.h = 3;
        return t;
    }

    @Test public void velocityOnlyShortensTheRemainingGlide() {
        int slow = MotionPolicy.travel(750,1080,0,false);
        assertTrue(MotionPolicy.travel(750,1080,2000,false) < slow);
        assertTrue(MotionPolicy.travel(200,1080,0,false) < slow);
        assertTrue(MotionPolicy.travel(750,1080,0,true) < slow);
        assertEquals(0,MotionPolicy.travel(0,1080,1000,true));
        assertEquals(0,MotionPolicy.travel(400,0,0,true));
        assertTrue(MotionPolicy.travel(3,1080,50000,true) >= 85);
        assertTrue(MotionPolicy.scale(slow,0)<slow && MotionPolicy.scale(slow,2)>slow);
    }

    @Test public void quickFlicksNeverTriggerShortBoundaryShortcuts() {
        for(int sign : new int[]{-1,1}) {
            assertTrue(MotionPolicy.commit(48*sign,2000*sign,14,2,1080,true));
            assertFalse(MotionPolicy.commit(48*sign,2000*sign,14,2,1080,false));
            assertFalse(MotionPolicy.commit(48*sign,300*sign,14,2,1080,true));
            assertFalse(MotionPolicy.commit(320*sign,-2100*sign,14,2,1080,true));
            assertTrue(MotionPolicy.commit(220*sign,0,14,2,1080,true));
            assertFalse(MotionPolicy.commit(10*sign,9000*sign,14,2,1080,true));
        }
    }

    @Test public void respectAccessibilityAndBoundOverscroll() {
        assertEquals(1000,MotionPolicy.hold(1000,0));
        assertEquals(450,MotionPolicy.hold(450,1));
        assertTrue(MotionPolicy.hold(450,2)>450);
        assertTrue(MotionPolicy.hold(450,0)<450);
        float old=0;
        for (int dx=1;dx<5000;dx++) {
            float x=MotionPolicy.edge(dx,1000);
            assertTrue(x>old && x<105);
            assertEquals(-x,MotionPolicy.edge(-dx,1000),.01f);
            old=x;
        }
    }

    @Test public void favoritesBreakTiesAndAliasesDoNotObscureExactMatches() {
        assertEquals(0,Layout.searchBucket("test","id",null,"",true));
        assertEquals(1,Layout.searchBucket("test","id",null,"",false));
        assertEquals(1,Layout.searchBucket("telegram","app",Layout.normalize("أَخبـارِي"),"اخباري",false));
        assertTrue(Layout.searchBucket("news","app",null,"news",false)
                < Layout.searchBucket("daily news","org",null,"news",true));
        assertEquals(-1,Layout.searchBucket("news","id","extra","other",true));
    }

    @Test public void snapshotMergesInventoryWithoutResurrectingWidgetIds() {
        Tile folder = app("One");
        folder.apps.add(id("Removed"));
        folder.name = "Folder";
        List<Tile> old = Arrays.asList(folder,widget(17),app("Two"));
        Layout.arrange(old,5,7,false);
        String saved = WorkspaceCodec.capture(old,7);
        List<Tile> current = Arrays.asList(app("Two"),widget(21),app("One"),app("Added"));
        String before = WorkspaceCodec.encode(current);
        List<Tile> merged = WorkspaceCodec.mergeSaved(saved,current);
        assertNotNull(merged);
        assertEquals(WorkspaceCodec.inventory(current),WorkspaceCodec.inventory(merged));
        assertEquals(4,merged.size());
        assertEquals(id("One"),merged.get(0).apps.get(0));
        assertEquals("",merged.get(0).name);
        assertEquals(21,merged.get(2).widget);
        assertEquals(3,merged.get(2).h);
        assertEquals(before,WorkspaceCodec.encode(current));
        assertEquals(id("Added"),merged.get(3).apps.get(0));
    }

    @Test public void snapshotKeepsFoldersAndDockWithoutChangingLivePositions() {
        Tile folder=app("A");
        folder.apps.add(id("B"));
        folder.name="خاص";
        Tile pin=app("Pin");
        pin.pinned=true;
        Tile other=app("C");
        other.cell=new GridPlacement.Cell(0,3,4);
        List<Tile> layout=Arrays.asList(pin,folder,other,widget(1));
        Layout.arrange(layout,5,7,true);
        String raw=WorkspaceCodec.capture(layout,7);
        List<Tile> live=Arrays.asList(app("C"),app("B"),app("Pin"),app("A"),widget(1));
        List<Tile> restored=WorkspaceCodec.mergeSaved(raw,live);
        assertTrue(restored.get(0).pinned);
        assertEquals("خاص",restored.get(1).name);
        assertEquals(3,restored.get(2).cell.column);
        assertEquals(4,restored.get(2).cell.bottom);
        assertNull(live.get(0).cell);
        assertNull(WorkspaceCodec.mergeSaved("[broken",live));
        assertNull(WorkspaceCodec.mergeSaved("[]",live));
    }
}
