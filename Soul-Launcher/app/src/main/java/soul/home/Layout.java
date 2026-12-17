package soul.home;

import java.util.*;

final class Layout {
    static final int NONE=0, NEXT=1, BACK=2, LEFT=3, RIGHT=4, UP=5, SEARCH=6, QUICK=7, ALERTS=8;
    static int swipe(boolean left, boolean horizontal, boolean up, boolean rtl,
                     int page, int pages, boolean rightHalf, int down, boolean blocked) {
        if (blocked || page < 0 || page >= pages) return NONE;
        if (horizontal) {
            if (left != rtl && page + 1 < pages) return NEXT;
            if (left == rtl && page > 0) return BACK;
            return left ? LEFT : RIGHT;
        }
        if (up) return UP;
        if (down == 0) return SEARCH;
        return rightHalf == (down == 1) ? QUICK : ALERTS;
    }

    static final class Tile {
        final ArrayList<String> apps = new ArrayList<>();
        int widget=-1, w=1, h=1, x, y, page;
        Tile(){}
        Tile(String key){ apps.add(key); }
        boolean widget(){ return widget >= 0; }
        boolean group(){ return apps.size()>1; }
    }

    // Fills pages from the bottom. Keep the logical reading order when large tiles wrap.
    static int pack(List<Tile> tiles, int cols, int rows) {
        if(cols<1 || rows<1) throw new IllegalArgumentException();
        int page=0, start=0;
        boolean[] used=new boolean[cols*rows];
        for(Tile t:tiles) {
            int w=Math.min(cols,Math.max(1,t.w)), h=Math.min(rows,Math.max(1,t.h));
            int n=fit(used,cols,rows,start,w,h);
            if(n<0) {
                Arrays.fill(used,false);
                page++;
                n=0;
            }
            t.page=page;
            t.x=n%cols;
            t.y=rows-n/cols-h;
            for(int j=0;j<h;j++) for(int i=0;i<w;i++) used[n+j*cols+i]=true;
            start=n+1;
        }
        return page+1;
    }
    static int fit(boolean[] used, int cols, int rows, int start, int w, int h) {
        outer: for(int n=start;n<used.length;n++) {
            if(n%cols+w>cols || n/cols+h>rows) continue;
            for(int j=0;j<h;j++) for(int i=0;i<w;i++) if(used[n+j*cols+i]) continue outer;
            return n;
        }
        return -1;
    }
    static boolean move(List<Tile> items, Tile a, Tile b, boolean after, boolean merge) {
        if(a==b || !items.contains(a) || !items.contains(b)) return false;
        if(merge && !a.widget() && !b.widget() && !a.group()) {
            items.remove(a);
            b.apps.addAll(a.apps);
        } else {
            items.remove(a);
            items.add(items.indexOf(b)+(after?1:0),a);
        }
        return true;
    }
}
