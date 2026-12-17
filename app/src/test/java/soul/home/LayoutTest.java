package soul.home;

import java.util.*;
import static org.junit.Assert.*;
import static soul.home.Layout.*;
import org.junit.Test;

public class LayoutTest {
    @Test public void pageBeforeApplicationAcrossLocales(){
        for(boolean rtl:new boolean[]{true,false}) for(boolean left:new boolean[]{true,false}){
            for(int pages=1; pages<=20; pages++) for(int n=0;n<pages;n++){
                int physical=left?n:pages-n-1;
                int page=rtl?pages-1-physical:physical;
                int next=physical+(left?1:-1);
                int dest=rtl?pages-1-next:next;
                int expected=n==pages-1?(left?LEFT:RIGHT):(dest>page?NEXT:BACK);
                assertEquals(expected,swipe(left,true,false,rtl,page,pages,false,0,false));
                assertEquals(NONE,swipe(left,true,false,rtl,page,pages,false,0,true));
            }
        }
    }
    @Test public void panelsUsePhysicalSide(){
        assertEquals(SEARCH,swipe(false,false,false,false,0,1,true,0,false));
        assertEquals(QUICK,swipe(false,false,false,true,2,3,true,1,false));
        assertEquals(ALERTS,swipe(false,false,false,true,2,3,true,2,false));
        assertEquals(UP,swipe(false,false,true,true,0,1,false,1,false));
    }
    @Test public void handSizedTilesNeverOverlap(){
        Random rng=new Random(77);
        for(int pass=0;pass<500;pass++){
            int columns=4+rng.nextInt(5), rows=2+rng.nextInt(8);
            List<Tile> list=new ArrayList<>();
            for(int j=0;j<70;j++){
                Tile t=new Tile(""+j);
                if(j%4==0){t=new Tile();t.widget=j;t.w=1+rng.nextInt(8);t.h=1+rng.nextInt(5);}
                list.add(t);
            }
            int pages=pack(list,columns,rows);
            boolean[][][] occupied=new boolean[pages][columns][rows];
            for(Tile t:list)for(int dx=0;dx<Math.min(columns,t.w);dx++)for(int dy=0;dy<Math.min(rows,t.h);dy++){
                assertFalse(occupied[t.page][t.x+dx][t.y+dy]);
                occupied[t.page][t.x+dx][t.y+dy]=true;
            }
        }
    }
    @Test public void savedLargeAppsMigrateButWidgetsKeepTheirSpans(){
        Tile a=new Tile("app"),folder=new Tile("one"),widget=new Tile();
        folder.apps.add("two");widget.widget=42;
        a.w=3;a.h=2;a.pinned=true;folder.w=2;folder.h=4;widget.w=4;widget.h=3;
        List<Tile> items=new ArrayList<>(Arrays.asList(a,folder,widget));
        assertTrue(normalizeAppFootprints(items));
        assertFalse(normalizeAppFootprints(items));
        assertEquals(1,a.w);assertEquals(1,a.h);assertTrue(a.pinned);
        assertEquals(1,folder.w);assertEquals(1,folder.h);assertTrue(folder.group());
        assertEquals(4,widget.w);assertEquals(3,widget.h);
        arrange(items,4,6,true);
        assertEquals(DOCK,a.page);assertEquals(Arrays.asList(a,folder,widget),items);
    }
    @Test public void repeatedDragTargetDoesNotReorderAgain(){
        Tile a=new Tile("a"),b=new Tile("b"),c=new Tile("c");
        List<Tile> items=new ArrayList<>(Arrays.asList(a,b,c));
        assertFalse(move(items,a,b,false,false));
        assertTrue(move(items,a,b,true,false));assertEquals(Arrays.asList(b,a,c),items);
        assertFalse(move(items,a,b,true,false));assertEquals(Arrays.asList(b,a,c),items);
        assertTrue(move(items,a,c,true,false));
        assertFalse(move(items,a,c,true,false));
    }
    @Test public void bottomRowAndFolder(){
        Tile a=new Tile("one"),b=new Tile("two"),c=new Tile("three"),widget=new Tile();
        widget.widget=7;
        List<Tile> l=new ArrayList<>(Arrays.asList(a,b,c,widget));
        assertEquals(1,pack(l,4,6));
        assertEquals(5,a.y);
        assertTrue(move(l,a,b,true,false));assertSame(a,l.get(1));
        assertTrue(move(l,a,b,false,true));assertEquals(Arrays.asList("two","one"),b.apps);
        assertTrue(move(l,c,b,false,true));assertEquals(3,b.apps.size());
        assertTrue(move(l,b,widget,true,true));assertEquals(2,l.size());assertTrue(widget.apps.isEmpty());
        assertFalse(move(l,b,b,true,true));
    }
}
