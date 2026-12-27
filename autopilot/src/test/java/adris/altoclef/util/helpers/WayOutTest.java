package adris.altoclef.util.helpers;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// the way out of the nether as WayOut keeps it: a point every STEP, loops cut, the oldest but the first dropped past MAX
public class WayOutTest {
    @Test
    public void aPointEveryStep() {
        List<int[]> pts = new ArrayList<>();
        for (int x = 0; x <= 30; x++) WayOut.note(pts, x, 64, 0, false);
        // 0, 6, 12, 18, 24, 30
        assertEquals(6, pts.size());
        assertArrayEquals(new int[]{30, 64, 0, 0}, pts.get(5));
    }

    @Test
    public void aLoopIsCut() {
        List<int[]> pts = new ArrayList<>();
        // out east 36 blocks, then a round north and back to near the point at x 12
        for (int x = 0; x <= 36; x++) WayOut.note(pts, x, 64, 0, false);
        for (int z = 0; z <= 18; z++) WayOut.note(pts, 36, 64, z, false);
        for (int x = 36; x >= 12; x--) WayOut.note(pts, x, 64, 18, false);
        for (int z = 18; z >= 0; z--) WayOut.note(pts, 12, 64, z, false);
        // the round is gone: the way ends at the point of x 12 the walk came back to
        int[] last = pts.get(pts.size() - 1);
        assertArrayEquals(new int[]{12, 64, 0, 0}, last);
        assertEquals(3, pts.size());
    }

    @Test
    public void theOldestGoPastMax() {
        List<int[]> pts = new ArrayList<>();
        for (int x = 0; x <= (WayOut.MAX + 10) * 6; x += 6) WayOut.note(pts, x, 64, 0, false);
        assertEquals(WayOut.MAX, pts.size());
        // the portal's end stays, the oldest after it go
        assertArrayEquals(new int[]{0, 64, 0, 0}, pts.get(0));
        assertArrayEquals(new int[]{12 * 6, 64, 0, 0}, pts.get(1));
    }

    // (way_out_bridge) in over a bridge along x 0, out beside it 18 aside and 4 below up to a tip: the way back leads off the tip to
    // the bridge's end and over it
    @Test
    public void theWayBackLeadsOverTheOwnBridge() {
        List<int[]> pts = new ArrayList<>();
        for (int z = 0; z <= 12; z++) WayOut.note(pts, 0, 68, z, false);
        for (int z = 13; z <= 90; z++) WayOut.note(pts, 0, 68, z, true);
        for (int z = 91; z <= 100; z++) WayOut.note(pts, 0, 68, z, false);
        for (int x = 1; x <= 18; x++) WayOut.note(pts, x, 64, 100, false);
        for (int z = 99; z >= 70; z--) WayOut.note(pts, 18, 64, z, z < 90);
        long bridge = pts.stream().filter(p -> p[0] == 0 && WayOut.sea(p)).count();
        assertEquals(13, bridge);
        // walked back off the tip nothing of it is left
        for (int z = 70; z <= 100; z++) WayOut.note(pts, 18, 64, z, z < 90);
        assertEquals(0, pts.stream().filter(p -> p[0] == 18 && WayOut.sea(p)).count());
    }

    // (last_bridge_plain) the blocks in the bag cover the last way to the portal
    @Test
    public void theLastBridgeToThePortal() {
        int[] portal = {5169, 72, 291};
        assertTrue(WayOut.coversLast(portal, 38, 5160, 72, 282));
        assertTrue(WayOut.coversLast(portal, 24, 5160, 72, 282));
        assertFalse(WayOut.coversLast(portal, 23, 5160, 72, 282));
        assertFalse(WayOut.coversLast(portal, 63, 5140, 72, 282));
        assertFalse(WayOut.coversLast(null, 63, 5160, 72, 282));
    }
}
