package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// the click that opens a container goes where the game's crosshair meets the container clear of an item frame in front of it
// (container_click_clear)
public class ClearClickTest {
    private static final double S = 1.0 / 16;
    // a chest's shape in the cell at the origin: a sixteenth in from each side, 14/16 high
    private static final AABB CHEST = new AABB(S, 0, S, 15 * S, 14 * S, 15 * S);
    // an item frame on the chest's north face: 12/16 of the face, one sixteenth deep, in the cell in front
    private static final AABB FRAME = new AABB(2 * S, 2 * S, -S, 14 * S, 14 * S, 0);
    // a frame with a map in it: the whole face
    private static final AABB MAP_FRAME = new AABB(0, 0, -S, 1, 1, 0);
    private static final double REACH = 4.5;

    @Test
    public void onByDefault() {
        assertTrue(ClearClick.on());
    }

    // the world of the test: a ray from the eye toward the point meets the nearest of the blocks; the chest's hit, or null
    private static Function<Vec3, Vec3> rays(Vec3 eye, List<AABB> others) {
        return pt -> {
            Vec3 end = eye.add(pt.subtract(eye).normalize().scale(REACH));
            Optional<Vec3> chest = CHEST.clip(eye, end);
            if (chest.isEmpty()) return null;
            double d = chest.get().distanceToSqr(eye);
            for (AABB other : others) {
                Optional<Vec3> o = other.clip(eye, end);
                if (o.isPresent() && o.get().distanceToSqr(eye) < d) return null;
            }
            return chest.get();
        };
    }

    @Test
    public void onlyTheFacesTowardTheEye() {
        // north of the chest, west of it and above it: the top, the north face and the west face
        Vec3 eye = new Vec3(-1.5, 1.62, -2.0);
        List<Vec3> points = ClearClick.points(CHEST, eye);
        assertFalse(points.isEmpty());
        int perFace = ClearClick.along(CHEST.minX, CHEST.maxX).length * ClearClick.along(CHEST.minZ, CHEST.maxZ).length;
        assertEquals(3 * perFace, points.size());
        for (Vec3 pt : points) {
            boolean top = Math.abs(pt.y - CHEST.maxY) < 1e-9, north = Math.abs(pt.z - CHEST.minZ) < 1e-9, west = Math.abs(pt.x - CHEST.minX) < 1e-9;
            assertTrue(top || north || west);
        }
        // the first point of a face is its middle
        Vec3 first = points.get(0);
        assertEquals(0.5, first.x, 1e-9);
        assertEquals(0.5, first.z, 1e-9);
        assertEquals(CHEST.maxY, first.y, 1e-9);
    }

    @Test
    public void alongHasTheMiddleThenTheStrips() {
        double[] a = ClearClick.along(S, 15 * S);
        assertEquals(0.5, a[0], 1e-9);
        boolean strip = false;
        for (double v : a) {
            assertTrue(v >= S + ClearClick.EDGE_MIN - 1e-9 && v <= 15 * S - ClearClick.EDGE_MIN + 1e-9);
            if (Math.abs(v - (S + 0.03)) < 1e-9) strip = true;
        }
        assertTrue(strip);
        // a face too thin for strips keeps its middle once
        double[] thin = ClearClick.along(0, 0.03);
        assertEquals(1, thin.length);
    }

    @Test
    public void aSegmentThroughABoxIsBlocked() {
        List<AABB> boxes = List.of(FRAME);
        Vec3 eye = new Vec3(0.5, 1.62, -2.0);
        assertTrue(ClearClick.blocked(eye, new Vec3(0.5, 0.4375, S), boxes, 0));
        // beside the frame, well clear
        assertFalse(ClearClick.blocked(eye, new Vec3(-0.5, 0.4375, S), boxes, 0));
        // just past the frame's edge: clear by itself, blocked once the box grows by the margin
        double x = 14 * S + 0.01;
        Vec3 from = new Vec3(x, 1.0, -3.0);
        assertFalse(ClearClick.blocked(from, new Vec3(x, 0.5, 0.5), boxes, 0));
        assertTrue(ClearClick.blocked(from, new Vec3(x, 0.5, 0.5), boxes, ClearClick.MARGIN));
    }

    @Test
    public void theStockMiddleIsBehindTheFrameAnotherPointIsNot() {
        // standing two blocks north of the chest, the eye at a player's height
        Vec3 eye = new Vec3(0.5, 1.62, -2.0);
        List<AABB> frames = List.of(FRAME);
        Function<Vec3, Vec3> rays = rays(eye, List.of());
        Vec3 middle = CHEST.getCenter();
        Vec3 at = rays.apply(middle);
        assertNotNull(at);
        assertTrue(ClearClick.blocked(eye, at, frames, ClearClick.MARGIN));
        Vec3 best = ClearClick.best(eye, ClearClick.points(CHEST, eye), rays, frames, REACH, null);
        assertNotNull(best);
        Vec3 hit = rays.apply(best);
        assertNotNull(hit);
        assertFalse(ClearClick.blocked(eye, hit, frames, ClearClick.MARGIN));
        assertTrue(CHEST.inflate(1e-6).contains(hit));
    }

    @Test
    public void inAStackTheFrontStripsStillOpen() {
        // the chest in a wall of chests: one over it, one on each side, frames on all of their fronts
        AABB above = CHEST.move(0, 1, 0), east = CHEST.move(1, 0, 0), west = CHEST.move(-1, 0, 0);
        List<AABB> blocks = List.of(above, east, west);
        List<AABB> frames = List.of(FRAME, FRAME.move(0, 1, 0), FRAME.move(1, 0, 0), FRAME.move(-1, 0, 0));
        Vec3 eye = new Vec3(0.3, 1.62, -1.6);
        Function<Vec3, Vec3> rays = rays(eye, blocks);
        Vec3 best = ClearClick.best(eye, ClearClick.points(CHEST, eye), rays, frames, REACH, null);
        assertNotNull(best);
        assertFalse(ClearClick.blocked(eye, rays.apply(best), frames, ClearClick.MARGIN));
    }

    @Test
    public void aMapFrameLeavesTheTop() {
        // a map fills the whole front; from a block higher the top is in view
        Vec3 eye = new Vec3(0.5, 2.62, -1.5);
        List<AABB> frames = List.of(MAP_FRAME);
        Function<Vec3, Vec3> rays = rays(eye, List.of());
        Vec3 best = ClearClick.best(eye, ClearClick.points(CHEST, eye), rays, frames, REACH, null);
        assertNotNull(best);
        assertEquals(CHEST.maxY, best.y, 1e-9);
    }

    @Test
    public void noClearPointNoClick() {
        // the eye level with the chest: only its north face is in view, and the map covers it all
        Vec3 eye = new Vec3(0.5, 0.4, -1.5);
        List<AABB> frames = List.of(MAP_FRAME);
        assertNull(ClearClick.best(eye, ClearClick.points(CHEST, eye), rays(eye, List.of()), frames, REACH, null));
    }

    @Test
    public void outOfReachIsNoPoint() {
        Vec3 eye = new Vec3(0.5, 1.62, -6.0);
        assertNull(ClearClick.best(eye, ClearClick.points(CHEST, eye), rays(eye, List.of()), new ArrayList<>(), REACH, null));
    }

    @Test
    public void theLeastCostWins() {
        Vec3 eye = new Vec3(0.5, 1.62, -2.0);
        List<AABB> frames = List.of(FRAME);
        Function<Vec3, Vec3> rays = rays(eye, List.of());
        // a cost that prefers the west edge of the face: the pick is on that strip
        Vec3 best = ClearClick.best(eye, ClearClick.points(CHEST, eye), rays, frames, REACH, pt -> pt.x);
        assertNotNull(best);
        assertTrue(best.x < 2 * S);
    }
}
