package soul.home;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static soul.home.Layout.*;

public class DropPlanTest {
    private List<Tile> apps(int count) {
        List<Tile> items = new ArrayList<>();
        for (int n=0; n<count; n++) items.add(new Tile("0|test.pkg/.App"+n));
        return items;
    }

    private static int slot(Tile t, int cols, int rows) {
        return (rows - t.y - Math.min(t.h, rows)) * cols + t.x;
    }

    private static Tile widget(int id, int w, int h) {
        Tile v=new Tile(); v.widget=id; v.w=w; v.h=h; return v;
    }

    @Test public void edgeInsertionSkipsOccupiedWidgetCells() {
        List<Tile> items=apps(3);
        Tile a=items.get(0), b=items.get(1), w=widget(17,2,1);
        items.add(1,w);
        arrange(items,5,4,false);
        GridPlacement.remember(items,4);
        String snapshot=WorkspaceCodec.encode(items);
        DropPlan preview=DropPlan.grid(items,a,0,5,4,false,3,0,0,true,false);
        assertEquals(snapshot,WorkspaceCodec.encode(items));
        assertEquals(3,preview.slot);
        assertTrue(preview.commit());
        arrange(items,5,4,false);
        assertEquals(3,a.x);
        assertEquals(1,w.x);
        assertEquals(0,b.x);
        assertEquals(17,w.widget);
    }

    @Test public void gapStopsPropagationAndDirectDropIsIndependentOfHoverPath() {
        List<Tile> items=apps(9);
        Tile held=items.get(0), other=items.get(7);
        arrange(items,5,4,false);
        assertTrue(placeInGrid(items,items.get(4),0,5,4,16));
        arrange(items,5,4,false);
        String snapshot=WorkspaceCodec.encode(items);
        for(int k=1;k<20;k++)DropPlan.grid(items,held,0,5,4,false,k,0,0,true,false);
        assertEquals(snapshot,WorkspaceCodec.encode(items));
        DropPlan edge=DropPlan.grid(items,held,0,5,4,false,6,0,0,false,false);
        assertEquals(5,edge.slot);
        assertEquals(2,edge.moves.size());
        assertFalse(edge.moves.containsKey(other));
        DropPlan end=DropPlan.grid(items,held,0,5,4,false,19,0,0,false,false);
        assertEquals(1,end.moves.size());
        assertTrue(end.commit());
        arrange(items,5,4,false);
        assertEquals(19,slot(held,5,4));assertEquals(7,slot(other,5,4));
    }

    @Test public void quickCenterDropUsesExactCellNotAFolder() {
        List<Tile> items=apps(10);
        Tile held=items.get(0), target=items.get(1);
        arrange(items,4,4,false);
        DropPlan p=DropPlan.grid(items,held,0,4,4,false,1,0,0,false,true);
        assertTrue(p.commit());arrange(items,4,4,false);
        assertEquals(1,held.x);assertEquals(0,target.x);
        assertFalse(held.group());assertFalse(target.group());
    }

    @Test public void crossPageFullDestinationBorrowsOnlyTheOrigin() {
        List<Tile> items=apps(36);
        Tile held=items.get(5), first=items.get(24), middle=items.get(15);
        arrange(items,3,4,false);
        DropPlan plan=DropPlan.grid(items,held,2,3,4,false,4,0,0,true,true);
        assertTrue(plan.commit());
        assertEquals(3,arrange(items,3,4,false));
        assertEquals(0,first.page);assertEquals(5,slot(first,3,4));
        assertEquals(1,middle.page);assertEquals(3,slot(middle,3,4));
        assertEquals(2,held.page);assertEquals(4,slot(held,3,4));
    }

    @Test public void fullDockSwapBothWaysAndHiddenDockPreservesPins() {
        List<Tile> items=apps(16);
        seedDock(items);
        Tile held=items.get(10), pin=items.get(2);
        arrange(items,3,4,true);
        DropPlan proposal=DropPlan.dock(items,held,pin,3,4,true,false);
        assertTrue(proposal.commit());arrange(items,3,4,true);
        assertEquals(DOCK,held.page);assertEquals(2,held.x);assertEquals(6,slot(pin,3,4));
        assertTrue(DropPlan.grid(items,held,0,3,4,true,6,0,0,false,true).commit());
        arrange(items,3,4,true);
        assertEquals(DOCK,pin.page);assertEquals(2,pin.x);assertEquals(6,slot(held,3,4));
        arrange(items,3,4,false);
        assertTrue(DropPlan.grid(items,pin,1,3,4,false,10,0,0,false,true).commit());
        assertTrue(pin.pinned);
    }

    @Test public void widgetMovesAppsButNeverOverwritesAnotherWidget() {
        List<Tile> items=apps(8);
        Tile w=widget(1,2,2), fixed=widget(2,2,2);
        items.add(0,w);items.add(1,fixed);
        arrange(items,4,4,false);
        assertNull(DropPlan.grid(items,w,0,4,4,false,3,0,0,false,false));
        DropPlan p=DropPlan.grid(items,w,0,4,4,false,12,0,1,false,false);
        assertEquals(8,p.slot);
        assertEquals(5,p.moves.size());
        assertTrue(p.commit());
        arrange(items,4,4,false);
        assertEquals(8,slot(w,4,4));assertEquals(2,slot(fixed,4,4));
    }

    @Test public void multiSelectDoesNotShiftUnselectedWidgetAnchor() {
        List<Tile> items=apps(6);
        Tile w=widget(27,2,1), target=items.get(4);
        items.add(1,w);
        arrange(items,5,4,false);
        GridPlacement.remember(items,4);
        int original=slot(w,5,4);
        assertTrue(place(items,Arrays.asList(items.get(0),items.get(2)),target,true));
        arrange(items,5,4,false);
        assertEquals(original,slot(w,5,4));
    }

    @Test public void randomizedPreviewCommitAndReloadNeverLoseOrOverlapItems() {
        Random r=new Random(401);
        int commits=0;
        for (int cols=3;cols<=6;cols++) for (int rows=4;rows<=10;rows++) {
            List<Tile> items=apps(cols*rows*2+2);
            seedDock(items);
            items.add(5,widget(1,2,2));items.add(11,widget(2,3,1));
            int pages=arrange(items,cols,rows,true);
            Set<String> ids=WorkspaceCodec.inventory(items);
            for (int k=0;k<100;k++) {
                Tile held=items.get(r.nextInt(items.size()));
                String before=WorkspaceCodec.encode(items);
                DropPlan p;
                if(k%5==0) {
                    Tile pin=null;
                    for(Tile t:items)if(t.page==DOCK){pin=t;break;}
                    p=DropPlan.dock(items,held,pin,cols,rows,r.nextBoolean(),false);
                }else p=DropPlan.grid(items,held,r.nextInt(pages),cols,rows,true,r.nextInt(cols*rows),
                            0,0,r.nextBoolean(),r.nextBoolean());
                assertEquals(before,WorkspaceCodec.encode(items));
                if(p==null||!p.commit())continue;
                commits++;
                pages=arrange(items,cols,rows,true);
                if(p.page!=DOCK)assertEquals(p.slot,slot(held,cols,rows));
                else assertEquals(DOCK,held.page);
                Set<String> used=new HashSet<>();
                for(Tile t:items) {
                    if(t.page==DOCK) {assertTrue(t.pinned);assertTrue(used.add("pin"+t.x));continue;}
                    assertEquals(t.cell.column,t.x);
                    assertEquals(t.cell.bottom,rows-t.y-t.h);
                    for(int x=0;x<t.w;x++)for(int y=0;y<t.h;y++)
                        assertTrue(used.add(t.page+":"+(x+t.x)+":"+(y+t.y)));
                }
                List<Tile> reloaded=WorkspaceCodec.decode(WorkspaceCodec.encode(items));
                assertNotNull(reloaded);
                assertEquals(ids,WorkspaceCodec.inventory(reloaded));
                assertEquals(pages,arrange(reloaded,cols,rows,true));
                for(int n=0;n<items.size();n++){
                    Tile a=items.get(n),b=reloaded.get(n);
                    assertEquals(a.page,b.page);assertEquals(a.x,b.x);assertEquals(a.y,b.y);
                }
            }
        }
        assertTrue(commits>1900);
    }
}
