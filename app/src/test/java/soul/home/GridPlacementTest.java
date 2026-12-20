package soul.home;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static soul.home.Layout.*;

public class GridPlacementTest {
    private ArrayList<Tile> apps(int n) {
        ArrayList<Tile> tiles = new ArrayList<>();
        for (int i = 0; i < n; i++) tiles.add(new Tile("0|app/.Main" + i));
        return tiles;
    }

    private Tile widget(int id, int w, int h) {
        Tile t = new Tile();
        t.widget = id;
        t.w = w;
        t.h = h;
        return t;
    }

    private int slot(Tile t, int cols, int rows) {
        return (rows - t.y - Math.min(rows, t.h)) * cols + t.x;
    }

    private void verify(List<Tile> tiles, int cols, int rows, boolean dock) {
        int pages = arrange(tiles, cols, rows, dock);
        Set<Integer> populated = new HashSet<>(), occupied = new HashSet<>(), pins = new HashSet<>();
        for (Tile t : tiles) {
            if (t.page == DOCK) {
                assertTrue(dock && !t.widget() && t.pinned && pins.add(t.x) && t.x < MAX_PINS);
                continue;
            }
            assertTrue(t.page >= 0 && t.page < pages);
            populated.add(t.page);
            for (int y = t.y; y < t.y + Math.min(rows, t.h); y++)
                for (int x = t.x; x < t.x + Math.min(cols, t.w); x++) {
                    assertTrue(x >= 0 && y >= 0 && x < cols && y < rows);
                    assertTrue(occupied.add((t.page * rows + y) * cols + x));
                }
        }
        assertEquals(pages, Math.max(1, populated.size()));
    }

    @Test public void removingOnlyTileOnAPageCannotResurrectThatPageOnInstall() {
        List<Tile> items = apps(3);
        Tile first = items.get(0), middle = items.get(1), last = items.get(2);
        first.cell = new GridPlacement.Cell(0, 2, 3);
        middle.cell = new GridPlacement.Cell(1, 1, 2);
        last.cell = new GridPlacement.Cell(2, 2, 1);
        assertEquals(3, arrange(items, 4, 5, false));
        items.remove(middle);
        assertEquals(2, arrange(items, 4, 5, false));
        assertEquals(1, last.cell.page);
        items.remove(first);
        assertEquals(1, arrange(items, 4, 5, false));
        assertEquals(0, last.cell.page);
        List<Tile> restored = WorkspaceCodec.decode(WorkspaceCodec.encode(items));
        assertNotNull(restored);
        restored.add(new Tile("0|installed/.Main"));
        assertEquals(1, arrange(restored, 4, 5, false));
        assertEquals(6, slot(restored.get(0), 4, 5));
        assertEquals(0, slot(restored.get(1), 4, 5));
    }

    @Test public void dockDoesNotAnchorAnEmptyPageButWidgetsAndGroupsDo() {
        List<Tile> items = apps(3);
        Tile pin = items.get(0), folder = items.get(1), last = items.get(2);
        pin.pinned = true;
        pin.cell = new GridPlacement.Cell(0, 1, 0);
        folder.apps.add("0|tools/.Other");
        folder.cell = new GridPlacement.Cell(1, 3, 1);
        last.cell = new GridPlacement.Cell(4, 1, 0);
        Tile widget = widget(13, 2, 2);
        widget.cell = new GridPlacement.Cell(3, 1, 1);
        items.add(widget);
        assertTrue(GridPlacement.compactPages(items, true));
        assertFalse(GridPlacement.compactPages(items, true));
        assertEquals(3, arrange(items, 4, 5, true));
        assertEquals(DOCK, pin.page);
        assertEquals(0, folder.page);
        assertEquals(1, widget.page);
        assertEquals(2, last.page);
        items.remove(widget);
        assertEquals(2, arrange(items, 4, 5, true));
        assertEquals(1, last.cell.page);
        items.remove(last);
        items.remove(folder);
        assertEquals(1, arrange(items, 4, 5, true));
        assertEquals(DOCK, pin.page);
    }

    @Test public void emptyPageAfterDragAndMergeIsRemovedAtPersistenceBoundary() {
        List<Tile> items = apps(4);
        for (int i = 0; i < items.size(); i++) items.get(i).cell = new GridPlacement.Cell(i, i, 0);
        arrange(items, 4, 4, false);
        Tile first = items.get(0), second = items.get(1), third = items.get(2), fourth = items.get(3);
        assertTrue(DropPlan.grid(items, second, 0, 4, 4, false, 15, 0, 0, false, false).commit());
        assertTrue(GridPlacement.compactPages(items, false));
        assertEquals(3, arrange(items, 4, 4, false));
        assertEquals(15, slot(second, 4, 4));
        assertTrue(move(items, third, first, false, true));
        assertTrue(GridPlacement.compactPages(items, false));
        assertEquals(2, arrange(items, 4, 4, false));
        assertTrue(first.group());
        assertEquals(1, fourth.cell.page);
        assertEquals(3, slot(fourth, 4, 4));
    }

    @Test public void everyVacantCellSurvivesReloadAndKeepsNeighboursInPlace() {
        for (int cols = 3; cols <= 6; cols++) for (int rows = 4; rows <= 10; rows++) {
            int count = cols * rows;
            for (int destination = 0; destination < count; destination++) {
                List<Tile> all = apps(count + 1);
                Tile held = all.get(0);
                String key = held.apps.get(0);
                arrange(all, cols, rows, false);
                // First create an isolated gap in a full page, then fill it from page two.
                Tile moved = all.get(destination);
                assertTrue(placeInGrid(all, moved, 1, cols, rows, count - 1));
                verify(all, cols, rows, false);
                assertEquals(1, moved.page);
                assertEquals(count - 1, slot(moved, cols, rows));
                Tile last = all.stream().filter(t -> t != moved && t.page == 1).findFirst().get();
                assertTrue(placeInGrid(all, last, 0, cols, rows, destination));
                String data = WorkspaceCodec.encode(all);
                List<Tile> restored = WorkspaceCodec.decode(data);
                assertEquals(data, WorkspaceCodec.encode(restored));
                verify(restored, cols, rows, false);
                assertEquals(0, restored.get(destination).page);
                assertEquals(destination, slot(restored.get(destination), cols, rows));
                assertEquals(last.apps, restored.get(destination).apps);
                for (int i = 0; i < count; i++) if (i != destination) {
                    assertEquals(i, slot(restored.get(i), cols, rows));
                    assertEquals("0|app/.Main" + i, restored.get(i).apps.get(0));
                }
                assertEquals(destination == 0 ? 1 : 0, restored.stream()
                        .filter(t -> t.apps.contains(key)).findFirst().get().page);
            }
        }
    }

    @Test public void lastIconCanMoveWithoutChangingItsListIndex() {
        List<Tile> all = apps(6);
        arrange(all, 4, 4, false);
        Tile last = all.get(5);
        assertTrue(placeInGrid(all, last, 0, 4, 4, 11));
        arrange(all, 4, 4, false);
        assertEquals(11, slot(last, 4, 4));
        assertEquals(5, all.indexOf(last));
        assertTrue(GridPlacement.free(all, last, 0, 4, 4, 5));
        assertTrue(placeInGrid(all, last, 0, 4, 4, 5));
        arrange(all, 4, 4, false);
        assertEquals(5, slot(last, 4, 4));
    }

    @Test public void autoPlacementFillsSkippedCellsAndEarlierPages() {
        List<Tile> all = apps(12);
        all.add(3, widget(1, 2, 2));
        assertEquals(1, arrange(all, 4, 4, false));
        assertEquals(3, slot(all.get(4), 4, 4));
        all = apps(16);
        all.add(15, widget(2, 3, 3));
        assertEquals(2, arrange(all, 4, 4, false));
        assertEquals(1, all.get(15).page);
        assertEquals(0, all.get(16).page);
        assertEquals(15, slot(all.get(16), 4, 4));
    }

    @Test public void widgetCanOverlapItsOldFootprintButNotAnotherTile() {
        List<Tile> all = apps(1);
        Tile w = widget(42, 2, 2);
        all.add(w);
        arrange(all, 4, 4, false);
        assertEquals(1, slot(w, 4, 4));
        assertEquals(2, GridPlacement.dropSlot(all, w, 0, 4, 4, 7, 1, 1));
        assertTrue(placeInGrid(all, w, 0, 4, 4, 2));
        verify(all, 4, 4, false);
        assertEquals(2, slot(w, 4, 4));
        assertEquals(10, GridPlacement.dropSlot(all, w, 0, 4, 4, 15, 0, 0));
        String original = WorkspaceCodec.encode(all);
        for (int invalid : new int[]{-1, 0, 3, 12, 16}) assertFalse(placeInGrid(all, w, 0, 4, 4, invalid));
        assertEquals(original, WorkspaceCodec.encode(all));
        assertEquals(-1, GridPlacement.dropSlot(all, w, 0, 4, 4, 0, 0, 0));
        assertFalse(placeInGrid(all, all.get(0), 0, 4, 4, 7));
    }

    @Test public void cancelOrDroppingBeyondAFullDockRestoresItsOriginalPins() {
        List<Tile> all = apps(9);
        seedDock(all);
        arrange(all, 4, 4, true);
        Tile pin = all.get(0), held = all.get(7);
        assertTrue(placeInGrid(all, held, 0, 4, 4, 14));
        arrange(all, 4, 4, true);
        String original = WorkspaceCodec.encode(all);
        DragEdit edit = new DragEdit(all, held, 0);
        DropPlan candidate = DropPlan.dock(all,held,pin,4,4,false,false);
        assertTrue(candidate.pins.contains(held));
        assertEquals(original, WorkspaceCodec.encode(all));
        edit.cancel();
        assertEquals(original, WorkspaceCodec.encode(all));
        assertEquals(14, slot(held, 4, 4));
        DropPlan free = DropPlan.grid(all,held,0,4,4,true,11,0,0,false,false);
        assertTrue(free.commit());
        verify(all, 4, 4, true);
        assertEquals(11, slot(held, 4, 4));
        assertTrue(pin.pinned);
        assertFalse(held.pinned);
        assertEquals(DOCK, pin.page);
    }

    @Test public void sparseLayoutTracksInsertsFoldersSortingAndNewApps() {
        List<Tile> all = apps(4);
        Tile a = all.get(0), b = all.get(1), c = all.get(2), d = all.get(3);
        arrange(all, 4, 4, false);
        placeInGrid(all, d, 0, 4, 4, 15);
        arrange(all, 4, 4, false);
        assertTrue(move(all, a, d, true, false));
        arrange(all, 4, 4, false);
        assertEquals(15, slot(a, 4, 4));
        assertEquals(2, slot(d, 4, 4));
        List<String> order = Arrays.asList(a.apps.get(0), b.apps.get(0), c.apps.get(0), d.apps.get(0));
        assertTrue(reconcile(all, order, Collections.emptySet(), true));
        arrange(all, 4, 4, false);
        assertEquals(15, slot(d, 4, 4));
        assertTrue(move(all, a, d, false, true));
        d.name = "أدوات";
        List<Tile> copy = WorkspaceCodec.decode(WorkspaceCodec.encode(all));
        copy.add(new Tile("0|new/.App"));
        verify(copy, 4, 4, false);
        assertEquals("أدوات", copy.get(2).name);
        assertEquals(15, slot(copy.get(2), 4, 4));
        assertEquals(0, slot(copy.get(3), 4, 4));
    }

    @Test public void invalidSavedCellsReflowWithoutLosingIdentities() {
        String data = "[[1,1,-1,[\"0|a/.A\"],false,\"\",[0,2,3]],"
                + "[1,1,-1,[\"0|b/.B\"],false,\"\",[0,2,3]],"
                + "[1,1,-1,[\"0|c/.C\"],false,\"\",[2147483647,-1,9]],"
                + "[3,3,19,[],false,\"\",[0,1,1]]]";
        List<Tile> all = WorkspaceCodec.decode(data);
        assertEquals(4, all.size());
        assertNull(all.get(2).cell);
        verify(all, 4, 4, false);
        verify(all, 3, 2, true);
        verify(all, 4, 4, false);
        assertEquals(5, slot(all.get(3), 4, 4));
        assertEquals(4, WorkspaceCodec.inventory(all).size());
    }

    @Test public void hitAndDropShareEveryPixelBoundaryInBothDirections() {
        for (boolean rtl : new boolean[]{true, false}) {
            List<Tile> all = apps(15);
            arrange(all, 4, 4, false);
            CellIndex index = new CellIndex();
            index.rebuild(all, 4, 4);
            for (float x = -.25f; x < 77; x++) for (float y = -.25f; y < 96; y++) {
                int cell = CellIndex.slotAt(x, y, rtl, 76, 4, 3, 17, 22, 4, 4);
                Tile t = index.hit(x, y, rtl, 76, 4, 3, 17, 22, 110, 12, 17);
                if (cell < 0 || cell == 15) assertNull(t);
                else assertSame(all.get(cell), t);
            }
        }
    }

    @Test public void randomizedDropsRemainDisjointAfterGridChangesAndRestarts() {
        Random random = new Random(0x404);
        List<Tile> all = apps(55);
        for (int i = 1; i <= 8; i++) all.add(3 * i, widget(i, i % 4 + 1, i % 3 + 1));
        seedDock(all);
        Set<String> expected = WorkspaceCodec.inventory(all);
        for (int i = 0; i < 800; i++) {
            int cols = 3 + random.nextInt(4), rows = 2 + random.nextInt(9);
            boolean dock = random.nextBoolean();
            int pages = arrange(all, cols, rows, dock);
            Tile t = all.get(random.nextInt(all.size()));
            int page = random.nextInt(pages);
            int dest = GridPlacement.dropSlot(all, t, page, cols, rows, random.nextInt(cols * rows), 0, 0);
            if (dest >= 0 && placeInGrid(all, t, page, cols, rows, dest)) {
                verify(all, cols, rows, dock);
                assertEquals(dest, slot(t, cols, rows));
            }
            if (i % 7 == 0) all = WorkspaceCodec.decode(WorkspaceCodec.encode(all));
            verify(all, cols, rows, dock);
            assertEquals(expected, WorkspaceCodec.inventory(all));
        }
    }
}
