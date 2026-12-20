package soul.home;

import java.util.*;
import org.junit.Test;
import static soul.home.Layout.*;
import static org.junit.Assert.*;

public class CellIndexTest {
    private final CellIndex cells = new CellIndex();

    private Tile at(float x, float y, boolean rtl) {
        return cells.hit(x,y,rtl,401,10,5,95,90,400,70,80);
    }

    @Test public void exactEdgesRespectMirroringAndDockCenter() {
        Tile a = new Tile("a"), pin = new Tile("p");
        pin.pinned = true;
        List<Tile> items = Arrays.asList(a,pin);
        arrange(items,4,4,true);
        cells.rebuild(items,4,4);
        assertSame(a,at(10,275,false));
        assertSame(a,at(104.99f,364.9f,false));
        assertNull(at(105,276,false));
        assertNull(at(100,365,false));
        assertSame(a,at(390.99f,280,true));
        assertSame(a,at(296,280,true));
        assertNull(at(295.99f,280,true));
        assertNull(at(391,280,true));
        assertSame(pin,at(160,400,false));
        assertSame(pin,at(240,469,true));
        assertNull(at(160,400,true));
        assertNull(at(240,400,false));
        assertNull(at(161,470,true));
        cells.rebuild(Collections.emptyList(),4,4);
        assertNull(at(10,275,false));
        assertNull(at(240,469,true));
    }

    @Test public void randomizedLayoutHitTestingPreservesEveryTile() {
        Random random = new Random(404);
        ArrayList<Tile> items = new ArrayList<>();
        for(int i=0;i<80;i++){
            Tile t=new Tile("app"+i);
            if(i%9==0){ t.apps.clear(); t.widget=i+1; }
            items.add(t);
        }
        seedDock(items);
        Set<Tile> original = new HashSet<>(items);
        for(int step=0;step<2000;step++){
            int cols=3+random.nextInt(4),rows=4+random.nextInt(7);
            Tile a=items.get(random.nextInt(items.size())),b=items.get(random.nextInt(items.size()));
            move(items,a,b,random.nextBoolean(),false);
            if(a.widget()){ a.w=1+random.nextInt(6); a.h=1+random.nextInt(10); }
            int pages=arrange(items,cols,rows,random.nextBoolean());
            assertEquals(original,new HashSet<>(items));
            assertEquals(original.size(),items.size());
            for(int page=0;page<pages;page++){
                ArrayList<Tile> visible=new ArrayList<>();
                for(Tile tile:items)if(tile.page==page||tile.page==DOCK)visible.add(tile);
                cells.rebuild(visible,cols,rows);
                for(Tile t:visible){
                    if(t.page==DOCK){assertFalse(t.widget());continue;}
                    assertTrue(t.x>=0&&t.y>=0);
                    assertTrue(t.x+Math.min(cols,t.w)<=cols&&t.y+Math.min(rows,t.h)<=rows);
                    if(!t.widget()){assertEquals(1,t.w);assertEquals(1,t.h);}
                    for(int y=t.y;y<t.y+Math.min(t.h,rows);y++)
                        for(int x=t.x;x<t.x+Math.min(t.w,cols);x++){
                            int px=20+x*50,py=30+y*60;
                            assertSame(t,cells.hit(px,py,false,400,10,10,50,60,650,50,80));
                            assertSame(t,cells.hit(399-px,py,true,400,10,10,50,60,650,50,80));
                        }
                }
            }
        }
    }
}
