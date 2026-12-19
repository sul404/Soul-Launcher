package soul.home;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;
import soul.home.Layout.Tile;

public class LaunchIdsTest {
    private static final String A="0|chat/.Light", B="0|chat/.Blue", C="0|chat/.Shop", D="0|chat/.Store";
    private Set<String> ids(String... entries) { return new HashSet<>(Arrays.asList(entries)); }

    @Test public void nameDoesNotParticipateInIdentity() {
        assertTrue(LaunchIds.replacements(ids(A),ids(A),ids(A),Collections.emptyMap()).isEmpty());
        assertEquals(B, LaunchIds.replacements(ids(A),ids(B),ids(A),Collections.emptyMap()).get(A));
        assertTrue(LaunchIds.replacements(ids(A),ids(B),ids(),Collections.emptyMap()).isEmpty());
    }

    @Test public void neverFollowANameAcrossProfilesOrPackages() {
        assertTrue(LaunchIds.replacements(ids(A),ids("1|chat/.Light","0|other/.Light"),ids(A),Collections.emptyMap()).isEmpty());
        assertTrue(LaunchIds.replacements(ids(A),ids(B,C),ids(A),Collections.emptyMap()).isEmpty());
        assertTrue(LaunchIds.replacements(ids(A,C),ids(C),ids(A),Collections.emptyMap()).isEmpty());
    }

    @Test public void matchOnlyTheRightEntryIfAliasesShareAPackage() {
        Map<String,String> targets=new HashMap<>();
        targets.put(A,"Chat");targets.put(B,"Chat");targets.put(C,"Store");targets.put(D,"Store");
        Map<String,String> matches=LaunchIds.replacements(ids(A,C),ids(B,D),ids(A,C),targets);
        assertEquals(B,matches.get(A));
        assertEquals(D,matches.get(C));
        targets.put(D,"Chat");
        assertTrue(LaunchIds.replacements(ids(A,C),ids(B,D),ids(A,C),targets).isEmpty());
    }

    @Test public void overlapNeverDuplicatesAnAppOrLosesAPinnedFolder() {
        Tile folder=new Tile(A);
        folder.apps.add("0|phone/.Calls");
        folder.name="الاتصال";
        folder.pinned=true;
        folder.cell=new GridPlacement.Cell(0,2,1);
        List<Tile> tiles=new ArrayList<>(Arrays.asList(folder,new Tile(B),new Tile(C)));
        Map<String,String> moves=Collections.singletonMap(A,B);
        String before=WorkspaceCodec.encode(tiles);
        assertTrue(LaunchIds.migrate(tiles,moves));
        assertSame(folder,tiles.get(0));
        assertEquals(2,tiles.size());
        assertEquals(Arrays.asList(B,"0|phone/.Calls"),folder.apps);
        assertEquals("الاتصال",folder.name);
        assertTrue(folder.pinned);
        assertEquals(2,folder.cell.column);
        assertEquals(WorkspaceCodec.encode(tiles),LaunchIds.migrateSnapshot(before,moves));
        assertFalse(LaunchIds.migrate(tiles,moves));
        assertTrue(LaunchIds.migrate(tiles,Collections.singletonMap(B,A)));
        assertEquals(A,folder.apps.get(0));
    }

    @Test public void noAccidentalTextOrWidgetReplacements() {
        Tile widget=new Tile();
        widget.widget=97;widget.w=4;widget.h=2;
        Tile f=new Tile(C);
        f.apps.add(A);f.name=A;
        List<Tile> all=Arrays.asList(f,widget);
        String remapped=LaunchIds.migrateSnapshot(WorkspaceCodec.encode(all),Collections.singletonMap(A,B));
        List<Tile> restored=WorkspaceCodec.decode(remapped);
        assertEquals(A,restored.get(0).name);
        assertEquals(B,restored.get(0).apps.get(1));
        assertEquals(97,restored.get(1).widget);
        assertEquals(4,restored.get(1).w);
    }
}
