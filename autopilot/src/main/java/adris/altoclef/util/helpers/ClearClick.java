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
// strips along its edges (a frame leaves a sixteenth of a chest's face free on three sides). pure: the game hands in the
// rays and the entities' boxes (ClearAim, ContainerStand)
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

    // the spots along one side of a face, from lo to hi: the middle, the quarters, then a sixteenth's strip at each edge
    static double[] along(double lo, double hi) {
        double len = hi - lo, mid = (lo + hi) / 2;
        double[] want = {mid, lo + len / 4, hi - len / 4, lo + 0.03, hi - 0.03, lo + 0.015, hi - 0.015, lo + 0.045, hi - 0.045};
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
     * The point of the candidates whose crosshair meets the container clear of every entity, within reach, with the lowest
     * cost (the first such point for a null cost); null for none. {@code hit}: where the crosshair aimed at a point meets the
     * container first, null when it meets another block first or nothing.
     */
    public static Vec3 best(Vec3 eye, List<Vec3> points, Function<Vec3, Vec3> hit, List<AABB> entities, double reach,
                            ToDoubleFunction<Vec3> cost) {
        Vec3 best = null;
        double bestCost = Double.MAX_VALUE;
        for (Vec3 pt : points) {
            // the straight line to the point first: a point behind an entity costs no ray through the world
            if (blocked(eye, pt, entities, 0)) continue;
            Vec3 at = hit.apply(pt);
            if (at == null || at.distanceTo(eye) > reach || blocked(eye, at, entities, MARGIN)) continue;
            if (cost == null) return pt;
            double c = cost.applyAsDouble(pt);
            if (c < bestCost) {
                bestCost = c;
                best = pt;
            }
        }
        return best;
    }
}
