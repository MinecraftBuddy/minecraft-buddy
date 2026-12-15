package adris.altoclef.util.helpers;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// where to stand to open a container of a player's base (base_open_any_side): a cell a player stands in, within reach, with a
// clear ray to the container; the nearest to the buddy first; the cell on top only when there is no other
public class BaseStandTest {

    private static final double REACH = 4.5 - 0.6;

    // a small world of full blocks: the cells in it are solid, the rest is air
    private static final class Grid implements BaseStand.Cells {
        final Set<String> solid = new HashSet<>();
        final int tx, ty, tz;

        Grid(int tx, int ty, int tz) {
            this.tx = tx;
            this.ty = ty;
            this.tz = tz;
            set(tx, ty, tz);
        }

        void set(int x, int y, int z) {
            solid.add(x + "," + y + "," + z);
        }

        boolean solid(int x, int y, int z) {
            return solid.contains(x + "," + y + "," + z);
        }

        @Override
        public boolean standable(int x, int y, int z) {
            return solid(x, y - 1, z) && !solid(x, y, z) && !solid(x, y + 1, z);
        }

        // the ray from the eye to the middle of a face of the container, in small steps: no other solid cell on the way
        @Override
        public boolean sees(int x, int y, int z) {
            double ex = x + 0.5, ey = y + BaseStand.EYE, ez = z + 0.5;
            double[][] aims = {{0.5, 0.5, 0.5}, {0.5, 0, 0.5}, {0.5, 1, 0.5}, {0.5, 0.5, 0}, {0.5, 0.5, 1}, {0, 0.5, 0.5}, {1, 0.5, 0.5}};
            for (double[] a : aims) {
                double ax = tx + a[0], ay = ty + a[1], az = tz + a[2];
                if (clear(ex, ey, ez, ax, ay, az)) return true;
            }
            return false;
        }

        private boolean clear(double ex, double ey, double ez, double ax, double ay, double az) {
            int steps = 400;
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps;
                int cx = (int) Math.floor(ex + (ax - ex) * t), cy = (int) Math.floor(ey + (ay - ey) * t), cz = (int) Math.floor(ez + (az - ez) * t);
                if (cx == tx && cy == ty && cz == tz) return true;
                if (solid(cx, cy, cz)) return false;
            }
            return true;
        }
    }

    // a room with a stone floor at y 0 from x -1 to 8 and z -4 to 4, a wall at x -1, a ceiling at y 5
    private static Grid room(int tx, int ty, int tz) {
        Grid g = new Grid(tx, ty, tz);
        for (int x = -3; x <= 8; x++)
            for (int z = -4; z <= 4; z++) {
                g.set(x, 0, z);
                g.set(x, 5, z);
            }
        for (int y = 1; y <= 4; y++)
            for (int z = -4; z <= 4; z++) g.set(-1, y, z);
        return g;
    }

    @Test
    public void onByDefault() {
        assertTrue(BaseStand.on());
    }

    // the middle chest of a stack of three along a wall: a stand in front of it, none on top (another chest is there) and none
    // behind the wall; the buddy's own cell first when it is one
    @Test
    public void middleChestOfAStackOpensFromTheFloor() {
        Grid g = room(0, 2, 0);
        g.set(0, 1, 0);
        g.set(0, 3, 0);
        List<BaseStand.Stand> s = BaseStand.stands(0, 2, 0, REACH, g, 3.5, 1, 0.5, 24);
        assertFalse(s.isEmpty());
        assertEquals(new BaseStand.Stand(3, 1, 0, 0), s.get(0));
        for (BaseStand.Stand st : s) {
            assertTrue(st.x() >= 0);
            assertEquals(1, st.y());
            assertTrue(BaseStand.withinReach(st.x(), st.y(), st.z(), 0, 2, 0, REACH));
        }
    }

    // a chest on the floor in the open: many stands, the cell on top never one of them
    @Test
    public void neverOnTopWhenAnotherCellWillDo() {
        Grid g = room(3, 1, 0);
        List<BaseStand.Stand> s = BaseStand.stands(3, 1, 0, REACH, g, 6.5, 1, 0.5, 100);
        assertTrue(s.size() > 10);
        for (BaseStand.Stand st : s) assertFalse(st.x() == 3 && st.y() == 2 && st.z() == 0);
        // nearest to the buddy first
        for (int i = 1; i < s.size(); i++) assertTrue(s.get(i - 1).away() <= s.get(i).away());
    }

    // a chest at the bottom of a shaft one block wide: the cell on top is the only stand
    @Test
    public void onTopWhenItIsTheOnlyCell() {
        Grid g = new Grid(0, 0, 0);
        for (int x = -6; x <= 6; x++)
            for (int z = -6; z <= 6; z++)
                for (int y = -3; y <= 0; y++) g.set(x, y, z);
        for (int y = 1; y <= 3; y++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) g.set(dx, y, dz);
        List<BaseStand.Stand> s = BaseStand.stands(0, 0, 0, REACH, g, 3.5, 1, 0.5, 24);
        assertEquals(List.of(new BaseStand.Stand(0, 1, 0, Math.sqrt(9))), s);
    }

    // walled in on every side with no cell on top either: no stand at all
    @Test
    public void noStandWhenWalledIn() {
        Grid g = room(3, 1, 0);
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = 0; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dy != 0 || dz != 0) g.set(3 + dx, 1 + dy, dz);
        assertTrue(BaseStand.stands(3, 1, 0, REACH, g, 6.5, 1, 0.5, 24).isEmpty());
    }

    @Test
    public void atMostMax() {
        Grid g = room(3, 1, 0);
        assertEquals(3, BaseStand.stands(3, 1, 0, REACH, g, 6.5, 1, 0.5, 3).size());
    }

    // the eye against the nearest point of the container's cell, as the server measures it
    @Test
    public void reachFromTheEye() {
        // feet three cells off at the container's level: the eye 2.5 across and 0.62 over its top
        assertTrue(BaseStand.withinReach(3, 0, 0, 0, 0, 0, REACH));
        assertTrue(BaseStand.withinReach(4, 0, 0, 0, 0, 0, REACH));
        assertFalse(BaseStand.withinReach(5, 0, 0, 0, 0, 0, REACH));
        // the feet far below: the eye 1.62 over them
        assertTrue(BaseStand.withinReach(0, -5, 0, 0, 0, 0, REACH));
        assertFalse(BaseStand.withinReach(0, -6, 0, 0, 0, 0, REACH));
    }
}
