package soul.home;

import java.util.*;
import static org.junit.Assert.*;
import static soul.home.Layout.*;
import org.junit.Test;

public class HomeGridTest {
    private ArrayList<Tile> apps(int count){
        ArrayList<Tile> result=new ArrayList<>();
        for(int i=0;i<count;i++)result.add(new Tile("app"+i));
        return result;
    }
    @Test public void sizeBounds(){
        assertEquals(6,columns(7));assertEquals(10,rows(12));
        assertEquals(3,columns(-1));assertEquals(4,rows(-1));
        assertEquals(2,cells(180,90));assertEquals(3,cells(181,90));
    }
    @Test public void exactCapacityAndOverflow(){
        ArrayList<Tile> all=apps(122);
        assertEquals(3,arrange(all,6,10,false));
        assertEquals(9,all.get(0).y);assertEquals(0,all.get(59).y);
        assertEquals(2,all.get(120).page);
        assertEquals(4,seedDock(all));
        assertEquals(2,arrange(all,6,10,true));
        for(int i=0;i<all.size();i++){
            Tile t=all.get(i);assertEquals(i<4?DOCK:(i-4)/60,t.page);
            assertEquals("app"+i,t.apps.get(0));
        }
        assertEquals(3,arrange(all,6,10,false));
        assertEquals(4,seedDock(all));
    }
    @Test public void dockNeverConsumesWidgetsAndLegacyAppsBecomeSingleCell(){
        ArrayList<Tile> all=apps(8);all.get(0).w=2;
        Tile widget=new Tile();widget.widget=19;widget.w=3;widget.h=3;all.add(1,widget);
        assertEquals(4,seedDock(all));arrange(all,4,7,true);
        assertFalse(widget.pinned);assertTrue(all.get(0).pinned);
        assertEquals(1,all.get(0).w);assertEquals(3,widget.w);assertEquals(3,widget.h);
        assertEquals(0,widget.page);assertEquals(DOCK,all.get(2).page);
    }
    @Test public void selectionRetainsOrder(){
        ArrayList<Tile> all=apps(8);Tile first=all.get(0),b=all.get(1),d=all.get(3),h=all.get(7);
        assertTrue(place(all,Arrays.asList(d,b),h,false));
        assertEquals(Arrays.asList(b,d,h),all.subList(5,8));
        assertFalse(place(all,Arrays.asList(d,b),b,true));
        assertTrue(place(all,Arrays.asList(b,d),first,true));
        assertEquals(Arrays.asList(first,b,d),all.subList(0,3));
    }
    @Test public void folderRoundTripAndWidgetGuard(){
        ArrayList<Tile> all=apps(6);
        Tile a=all.get(0),b=all.get(1),c=all.get(2);
        Tile widget=new Tile();widget.widget=9;all.add(widget);
        assertNull(combine(all,Arrays.asList(a,widget)));
        assertEquals(7,all.size());
        assertSame(a,combine(all,Arrays.asList(b,a)));
        assertSame(a,combine(all,Arrays.asList(c,a)));
        assertEquals(Arrays.asList("app0","app1","app2"),a.apps);
        split(all,a);assertEquals(7,all.size());
        for(int i=0;i<6;i++)assertEquals("app"+i,all.get(i).apps.get(0));
    }
    @Test public void widgetGrowingAcrossPageBoundaryRemainsInLayout(){
        ArrayList<Tile> all=apps(12);
        Tile widget=new Tile();widget.widget=23;widget.w=1;widget.h=1;
        all.add(11,widget);arrange(all,4,4,false);
        widget.w=4;widget.h=3;
        assertEquals(2,arrange(all,4,4,false));
        assertEquals(1,widget.page);assertEquals(4,widget.w);assertEquals(3,widget.h);
        assertTrue(all.contains(widget));assertEquals(13,all.size());
    }
    @Test public void droppingIntoAnEmptyCellPreservesTheHiddenDockAndTheVacatedCell() {
        ArrayList<Tile> all = apps(6);
        Tile first = all.get(0);
        first.pinned = true;
        arrange(all, 4, 4, false);
        assertTrue(placeInGrid(all, first, 0, 4, 4, 11));
        assertSame(first, all.get(5));
        assertTrue(first.pinned); // The hidden dock settings survive.
        arrange(all, 4, 4, true);
        assertEquals(DOCK, first.page);
        assertTrue(placeInGrid(all, first, 0, 4, 4, 0));
        assertFalse(first.pinned);
        arrange(all, 4, 4, true);
        assertSame(first, all.get(0));
        assertEquals(0, first.x);
        assertEquals(3, first.y);
        assertEquals(1, all.get(1).x);
    }

    @Test public void widgetSpansAndDockDoNotOverlapAcrossSupportedGrids() {
        Random random = new Random(404);
        for (int cols = 3; cols <= 6; cols++) for (int rows = 4; rows <= 10; rows++) {
            for (boolean dock : new boolean[]{false, true}) {
                ArrayList<Tile> all = apps(84);
                for (int index = 0; index < 15; index++) {
                    Tile widget = new Tile();
                    widget.widget = 100 + index;
                    widget.w = 1 + random.nextInt(6);
                    widget.h = 1 + random.nextInt(10);
                    all.add(random.nextInt(all.size()), widget);
                }
                seedDock(all);
                int pages = arrange(all, cols, rows, dock);
                boolean[][][] used = new boolean[pages][rows][cols];
                Set<Integer> dockSlots = new HashSet<>();
                for (Tile t : all) {
                    if (t.page == DOCK) {
                        assertTrue(dock && t.pinned && !t.widget());
                        assertTrue(dockSlots.add(t.x));
                        continue;
                    }
                    for (int y = t.y; y < t.y + Math.min(t.h, rows); y++) {
                        for (int x = t.x; x < t.x + Math.min(t.w, cols); x++) {
                            assertFalse(used[t.page][y][x]);
                            used[t.page][y][x] = true;
                        }
                    }
                }
                assertEquals(dock ? MAX_PINS : 0, dockSlots.size());
            }
        }
    }

    @Test public void resizeClampsToProviderAndGrid(){
        assertEquals(2,widgetSpan(1,3,6,80,125,360,true));
        assertEquals(4,widgetSpan(5,3,6,80,125,360,true));
        assertEquals(6,widgetSpan(8,3,6,80,125,0,true));
        assertEquals(3,widgetSpan(5,3,6,80,125,0,false));
        assertEquals(3,widgetSpan(2,3,3,80,600,0,true));
    }
    @Test public void prioritiesAndArabicSearch(){
        assertEquals(0,rank("phone","phone","cam"));
        assertEquals(1,rank("cam","phone","cam"));
        assertEquals(2,rank("org.telegram.messenger","phone","cam"));
        assertEquals(3,rank("com.whatsapp","phone","cam"));
        assertEquals(4,rank("test","phone","cam"));
        assertEquals(normalize("الإعْـدَادات"),normalize("الاعدادات"));
        assertEquals("camera",normalize("  Camera "));
    }
    @Test public void downUsesWholeScreenExceptForExplicitSplit(){
        for(boolean right:new boolean[]{false,true})for(boolean mirror:new boolean[]{false,true}){
            assertEquals(ALERTS,swipe(false,false,false,mirror,0,3,right,DOWN_NOTIFICATIONS,false));
            assertEquals(QUICK,swipe(false,false,false,mirror,2,3,right,DOWN_TOOLS,false));
            assertEquals(SEARCH,swipe(false,false,false,mirror,1,3,right,DOWN_SEARCH,false));
            assertEquals(SEARCH,swipe(false,false,false,mirror,1,3,right,99,false));
            assertEquals(right?QUICK:ALERTS,swipe(false,false,false,mirror,1,3,right,SPLIT_QUICK_RIGHT,false));
            assertEquals(right?ALERTS:QUICK,swipe(false,false,false,mirror,1,3,right,SPLIT_QUICK_LEFT,false));
            assertEquals(NONE,swipe(false,false,false,mirror,1,3,right,DOWN_TOOLS,true));
        }
    }
    @Test public void emptyScanIsNeverDestructive(){
        ArrayList<Tile> tiles=apps(5);
        assertFalse(reconcile(tiles,Collections.emptyList(),new HashSet<>(Arrays.asList("app0","app1")),true));
        assertEquals(5,tiles.size());
    }
    @Test public void incompleteScanKeepsFoldersPinsAndWidgets(){
        ArrayList<Tile> tiles=apps(4);Tile pin=tiles.get(0);pin.pinned=true;
        Tile folder=combine(tiles,Arrays.asList(tiles.get(1),tiles.get(2)));
        Tile w=new Tile();w.widget=41;tiles.add(w);
        assertFalse(reconcile(tiles,Arrays.asList("app3"),Collections.emptySet(),false));
        assertEquals(Arrays.asList("app1","app2"),folder.apps);
        assertTrue(reconcile(tiles,Arrays.asList("app1","app3","new"),Collections.singleton("app2"),false));
        assertSame(pin,tiles.get(0));assertTrue(pin.pinned);
        assertSame(w,tiles.get(3));assertEquals(1,folder.apps.size());
        assertEquals("new",tiles.get(4).apps.get(0));
    }
    @Test public void sortingUsesSameSlotsForReadAndWrite(){
        ArrayList<Tile> tiles=apps(7);Tile pinned=tiles.get(1);pinned.pinned=true;
        Tile group=combine(tiles,Arrays.asList(tiles.get(3),tiles.get(4)));
        List<String> ids=Arrays.asList("app6","app5","app4","app3","app2","app1","app0");
        assertTrue(reconcile(tiles,ids,Collections.emptySet(),true));
        assertSame(pinned,tiles.get(1));assertSame(group,tiles.get(3));
        assertEquals("app6",tiles.get(0).apps.get(0));
        assertEquals("app0",tiles.get(5).apps.get(0));
    }
    @Test public void physicalEndOnlyOpensShortcutAtBoundary(){
        assertEquals(NEXT,swipe(true,true,false,false,0,2,false,0,false));
        assertEquals(LEFT,swipe(true,true,false,false,1,2,false,0,false));
        assertEquals(BACK,swipe(false,true,false,false,1,2,false,0,false));
        assertEquals(RIGHT,swipe(false,true,false,false,0,2,false,0,false));
    }
}
