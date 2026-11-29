package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// (Tuning container_click_clear, a fix of 29 Nov 2026, on) the click that opens a container goes to a point of its outline that
// the game's own crosshair meets first, clear of every entity in front of it. the game's pick takes an entity before the block
// behind it (an item frame on a chest's face, a painting, an armour stand, a mob): within the reach for entities the click
// turns the frame's item, beyond it the click meets nothing. the stock aim went for the middle of the shape or of a face, and
// a frame covers the middle 12/16 of a chest's face: in a base that labels its chests with frames the stocking pass passed
// over 36 of 53 chests in one run. the points: the middle of each face that looks toward the eye, its quarters, then the
// strips along its edges (a frame leaves a sixteenth of a chest's face free on its sides and two at its foot). (a fix of 29
// Nov 2026) a point is taken steady first (STEADY): the bottom row's framed chests were aimed at a hair from an edge (0.92,
// 0.88 of the block), the crosshair came down beside the point, and each chest was given up after 7 to 12 s. pure: the game
// hands in the rays and the entities' boxes (ClearAim, ContainerStand)
public final class ClearClick {
    private ClearClick() {
    }

    public static boolean on() {
        return Tuning.get("container_click_clear", 0) > 0;
    }

    // each entity's box is grown by this for the test: the crosshair may land a hair off the point aimed at
    public static final double MARGIN = 0.02;
    // a point is never nearer a face's edge than this: the ray there may meet the block beside it
    static final double EDGE_MIN = 0.01;
    // a point is steady at d when the rays to the four points round it, d across the ray from the eye each way, meet the
    // container clear of every entity too: the eye ends a few hundredths off where the stand or the search put it, and a
    // point that is clear by a hair (beside a frame's edge, in the slit under the chest above) is then a miss. the widest
    // first; a point clear by a hair only when no point is steady
    public static final double[] STEADY = {0.06, 0.035};

    // the points on the faces of box that look toward the eye, each face's middle first
    public static List<Vec3> points(AABB box, Vec3 eye) {
        List<Vec3> out = new ArrayList<>();
        double[] xs = along(box.minX, box.maxX), ys = along(box.minY, box.maxY), zs = along(box.minZ, box.maxZ);
        if (eye.y > box.maxY) face(out, xs, zs, (a, b) -> new Vec3(a, box.maxY, b));
        if (eye.y < box.minY) face(out, xs, zs, (a, b) -> new Vec3(a, box.minY, b));
        if (eye.z < box.minZ) face(out, xs, ys, (a, b) -> new Vec3(a, b, box.minZ));
        if (eye.z > box.maxZ) face(out, xs, ys, (a, b) -> new Vec3(a, b, box.maxZ));
        if (eye.x < box.minX) face(out, zs, ys, (a, b) -> new Vec3(box.minX, b, a));
        if (eye.x > box.maxX) face(out, zs, ys, (a, b) -> new Vec3(box.maxX, b, a));
        return out;
    }

    private interface Corner {
        Vec3 at(double a, double b);
    }

    private static void face(List<Vec3> out, double[] as, double[] bs, Corner corner) {
        for (double a : as) {
            for (double b : bs) {
                out.add(corner.at(a, b));
            }
        }
    }

    // the spots along one side of a face, from lo to hi: the middle, the quarters, then the strips at each edge (the middle of
    // a two-sixteenths strip, of a sixteenth's, and either side of them)
    static double[] along(double lo, double hi) {
        double len = hi - lo, mid = (lo + hi) / 2;
        double[] want = {mid, lo + len / 4, hi - len / 4, lo + 0.0625, hi - 0.0625, lo + 0.03, hi - 0.03, lo + 0.045, hi - 0.045,
                lo + 0.09, hi - 0.09};
        double[] out = new double[want.length];
        int n = 0;
        for (double w : want) {
            if (w < lo + EDGE_MIN || w > hi - EDGE_MIN) continue;
            boolean seen = false;
            for (int i = 0; i < n; i++) {
                if (Math.abs(out[i] - w) < 0.005) {
                    seen = true;
                    break;
                }
            }
            if (!seen) out[n++] = w;
        }
        double[] cut = new double[n];
        System.arraycopy(out, 0, cut, 0, n);
        return cut;
    }

    // the segment from a to b goes through one of the boxes (each grown by margin), or starts inside one
    public static boolean blocked(Vec3 a, Vec3 b, List<AABB> boxes, double margin) {
        for (AABB box : boxes) {
            AABB grown = box.inflate(margin);
            if (grown.contains(a) || grown.clip(a, b).isPresent()) return true;
        }
        return false;
    }

    /**
     * The point of the candidates whose crosshair meets the container clear of every entity, within reach: the steadiest
     * (STEADY, the widest first), and of those the one with the lowest cost (the first in the list for a null cost); a point
     * clear by a hair only when none is steady; null for none. {@code hit}: where the crosshair aimed at a point meets the
     * container first, null when it meets another block first or nothing.
     */
    public static Vec3 best(Vec3 eye, List<Vec3> points, Function<Vec3, Vec3> hit, List<AABB> entities, double reach,
                            ToDoubleFunction<Vec3> cost) {
        List<Vec3> clear = clearOf(eye, points, hit, entities, reach);
        if (clear.isEmpty()) return null;
        // (a stable sort: points of the same cost keep the list's order)
        if (cost != null) clear.sort(java.util.Comparator.comparingDouble(cost));
        for (double d : STEADY) {
            for (Vec3 pt : clear) {
                if (steady(eye, pt, d, hit, entities, reach)) return pt;
            }
        }
        return clear.get(0);
    }

    /** How steady the steadiest clear point of the candidates is: a width of STEADY, 0 for clear by a hair, -1 for none. */
    public static double steadiness(Vec3 eye, List<Vec3> points, Function<Vec3, Vec3> hit, List<AABB> entities, double reach) {
        List<Vec3> clear = clearOf(eye, points, hit, entities, reach);
        if (clear.isEmpty()) return -1;
        for (double d : STEADY) {
            for (Vec3 pt : clear) {
                if (steady(eye, pt, d, hit, entities, reach)) return d;
            }
        }
        return 0;
    }

    private static List<Vec3> clearOf(Vec3 eye, List<Vec3> points, Function<Vec3, Vec3> hit, List<AABB> entities, double reach) {
        List<Vec3> out = new ArrayList<>();
        for (Vec3 pt : points) {
            if (clear(eye, pt, hit, entities, reach)) out.add(pt);
        }
        return out;
    }

    // the crosshair aimed at pt meets the container clear of every entity, within reach. the straight line to the point first:
    // a point behind an entity costs no ray through the world
    static boolean clear(Vec3 eye, Vec3 pt, Function<Vec3, Vec3> hit, List<AABB> entities, double reach) {
        if (blocked(eye, pt, entities, 0)) return false;
        Vec3 at = hit.apply(pt);
        return at != null && at.distanceTo(eye) <= reach && !blocked(eye, at, entities, MARGIN);
    }

    // pt is steady at d: the four points round it, d across the ray from the eye each way, are clear as well
    public static boolean steady(Vec3 eye, Vec3 pt, double d, Function<Vec3, Vec3> hit, List<AABB> entities, double reach) {
        for (Vec3 q : around(eye, pt, d)) {
            if (!clear(eye, q, hit, entities, reach)) return false;
        }
        return true;
    }

    // the four points d from pt across the ray from the eye: sideways (level) and up and down (square to the ray)
    static List<Vec3> around(Vec3 eye, Vec3 pt, double d) {
        Vec3 ray = pt.subtract(eye).normalize();
        Vec3 side = ray.cross(Math.abs(ray.y) < 0.99 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = side.cross(ray).normalize();
        return List.of(pt.add(side.scale(d)), pt.subtract(side.scale(d)), pt.add(up.scale(d)), pt.subtract(up.scale(d)));
    }
}
