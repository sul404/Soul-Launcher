package soul.home;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
import static soul.home.Layout.*;

public class WorkspaceTest {
    private Tile app(int n) { return new Tile("0|test.app/.Activity" + n); }
    private Tile widget(int id, int width, int height) {
        Tile tile = new Tile();
        tile.widget = id;
        tile.w = width;
        tile.h = height;
        return tile;
    }

    @Test public void migratesPreFolderLabelsWithoutChangingIdentities() {
        String rows = "[[3,2,-1,[\"0|a/.A\",\"0|a/.B\"],true],[3,4,53,[]]]";
        List<Tile> restored = WorkspaceCodec.decode(rows);
        assertEquals(2, restored.size());
        assertEquals(1, restored.get(0).w);
        assertEquals(1, restored.get(0).h);
        assertTrue(restored.get(0).pinned);
        assertEquals("", restored.get(0).name);
        assertEquals(53, restored.get(1).widget);
        assertEquals(4, restored.get(1).h);
    }

    @Test public void restoresFullBackupInsteadOfMalformedPrefix() {
        List<Tile> originals = Arrays.asList(app(1), app(2), widget(44, 4, 2));
        String backup = WorkspaceCodec.encode(originals);
        for (String damaged : Arrays.asList(null, "[]", "x", "[[1,1,-1,[\"0|x/.A\"]],false]",
                "[[1,1,-1,[\"bad\"]]]", "[]junk", "[[1,1,0,[]]]", "[[1,1,2,[\"0|a/.B\"]]]")) {
            assertEquals(backup, WorkspaceCodec.encode(WorkspaceCodec.recover(damaged, backup)));
        }
        assertTrue(WorkspaceCodec.recover("abc", null).isEmpty());
    }

    @Test public void salvagesBothSidesOfBadLegacyRowWithoutBackup() {
        String broken = "[[1,1,-1,[\"0|a/.A\"]],null,[2,3,45,[]]]";
        List<Tile> restored = WorkspaceCodec.recover(broken, null);
        assertEquals(2,restored.size());
        assertEquals("0|a/.A",restored.get(0).apps.get(0));
        assertEquals(45,restored.get(1).widget);
    }

    @Test public void preventsDuplicateWidgetsAppsAndExtraPins() {
        List<Tile> source = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Tile t = app(i);
            t.pinned = true;
            source.add(t);
        }
        source.add(app(4));
        source.add(widget(7, 3, 2));
        source.add(widget(7, 2, 1));
        List<Tile> restored = WorkspaceCodec.decode(WorkspaceCodec.encode(source));
        assertEquals(8, restored.size());
        assertEquals(4, (int)restored.stream().filter(t -> t.pinned).count());
        assertEquals(3, restored.get(7).w);
    }

    @Test public void folderLabelAndMembershipRoundTrip() {
        List<Tile> items = new ArrayList<>(Arrays.asList(app(0), app(1), widget(8, 2, 1)));
        Set<String> inventory = WorkspaceCodec.inventory(items);
        Tile group = combine(items, Arrays.asList(items.get(0), items.get(1)));
        group.name = WorkspaceCodec.label("  تطبيقات\nالعمل  ");
        List<Tile> copy = WorkspaceCodec.decode(WorkspaceCodec.encode(items));
        assertEquals("تطبيقات العمل", copy.get(0).name);
        assertEquals(inventory, WorkspaceCodec.inventory(copy));
        split(copy, copy.get(0));
        assertEquals("", copy.get(0).name);
        assertEquals(inventory, WorkspaceCodec.inventory(copy));
        copy.get(2).widget = 99;
        assertFalse(inventory.equals(WorkspaceCodec.inventory(copy)));
    }

    @Test public void labelDoesNotSplitSurrogatePairs() {
        String base = "1234567890123456789012345678901";
        assertEquals(base + "📱", WorkspaceCodec.label(base + "📱📱"));
    }

    @Test public void uninstallationRequiresConsecutiveChecks() {
        RemovalGuard guard = new RemovalGuard();
        Set<String> first = new HashSet<>(Arrays.asList("x", "y"));
        assertTrue(guard.confirm(first).isEmpty());
        assertTrue(guard.needsRetry());
        assertEquals(Collections.singleton("y"), guard.confirm(Collections.singleton("y")));
        assertFalse(guard.needsRetry());
        assertTrue(guard.confirm(first).isEmpty());
        guard.reset();
        assertTrue(guard.confirm(first).isEmpty());
        assertTrue(guard.confirm(Collections.emptySet()).isEmpty());
        assertTrue(guard.confirm(first).isEmpty());
    }

    @Test public void searchRanksLabelsAheadOfPackages() {
        assertEquals("الاعدادات", normalize("ٱلإِعْـدَادَات"));
        assertEquals("كي بورد", normalize(" کی\t   بورد "));
        assertEquals(0, relevance("camera","app.cam","camera"));
        assertEquals(1, relevance("camera","app.cam","cam"));
        assertEquals(2, relevance("pro camera","app.cam","cam"));
        assertEquals(3, relevance("tools","app.cam","cam"));
        assertEquals(-1, relevance("tools","app.cam","maps"));
    }

    @Test public void disabledDownIgnoresSideAndMirroring() {
        for (boolean rtl : new boolean[]{false,true}) for (boolean right : new boolean[]{false,true}) {
            assertEquals(NONE, swipe(false, false, false, rtl, 0, 2, right, DOWN_NONE, false));
            assertEquals(UP, swipe(false, false, true, rtl, 0, 2, right, DOWN_NONE, false));
        }
    }

    @Test public void duplicateSelectionIsNotAGroup() {
        Tile single = app(1);
        List<Tile> items = new ArrayList<>(Collections.singletonList(single));
        assertNull(combine(items, Arrays.asList(single, single)));
        assertEquals(1, items.size());
    }
}
