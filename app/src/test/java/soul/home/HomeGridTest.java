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
    @Test public void dockNeverConsumesWidgetsOrLargeTiles(){
        ArrayList<Tile> all=apps(8);all.get(0).w=2;
        Tile widget=new Tile();widget.widget=19;widget.w=3;widget.h=3;all.add(1,widget);
        assertEquals(4,seedDock(all));arrange(all,4,7,true);
        assertFalse(widget.pinned);assertFalse(all.get(0).pinned);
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
    @Test public void physicalEndOnlyOpensShortcutAtBoundary(){
        assertEquals(NEXT,swipe(true,true,false,false,0,2,false,0,false));
        assertEquals(LEFT,swipe(true,true,false,false,1,2,false,0,false));
        assertEquals(BACK,swipe(false,true,false,false,1,2,false,0,false));
        assertEquals(RIGHT,swipe(false,true,false,false,0,2,false,0,false));
    }
}
