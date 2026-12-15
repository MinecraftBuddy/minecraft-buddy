package adris.altoclef.util.helpers;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

// the way out of the nether as WayOut keeps it: a point every STEP, loops cut, the oldest dropped past MAX
public class WayOutTest {
    @Test
    public void aPointEveryStep() {
        List<int[]> pts = new ArrayList<>();
        for (int x = 0; x <= 30; x++) WayOut.note(pts, x, 64, 0);
        // 0, 6, 12, 18, 24, 30
        assertEquals(6, pts.size());
        assertArrayEquals(new int[]{30, 64, 0}, pts.get(5));
    }

    @Test
    public void aLoopIsCut() {
        List<int[]> pts = new ArrayList<>();
        // out east 36 blocks, then a round north and back to near the point at x 12
        for (int x = 0; x <= 36; x++) WayOut.note(pts, x, 64, 0);
        for (int z = 0; z <= 18; z++) WayOut.note(pts, 36, 64, z);
        for (int x = 36; x >= 12; x--) WayOut.note(pts, x, 64, 18);
        for (int z = 18; z >= 0; z--) WayOut.note(pts, 12, 64, z);
        // the round is gone: the way ends at the point of x 12 the walk came back to
        int[] last = pts.get(pts.size() - 1);
        assertArrayEquals(new int[]{12, 64, 0}, last);
        assertEquals(3, pts.size());
    }

    @Test
    public void theOldestGoPastMax() {
        List<int[]> pts = new ArrayList<>();
        for (int x = 0; x <= (WayOut.MAX + 10) * 6; x += 6) WayOut.note(pts, x, 64, 0);
        assertEquals(WayOut.MAX, pts.size());
        assertArrayEquals(new int[]{11 * 6, 64, 0}, pts.get(0));
    }
}
