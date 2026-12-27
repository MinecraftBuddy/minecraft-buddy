package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// (Tuning trail_hop, 27 Dec 2026, on) the walk back over the way in (way_out_trail) cut short where the way came near itself: WayOut
// cuts loops within 6 blocks only, so the walk went round by the fortress, 899 blocks and 236 s in the median. A later point of the
// way is walked to at once when a walk over ground that is there leads to it: nothing placed or dug, no lava beside, no sea or
// deep drop under it, at most FAR off and STEPS long, and SAVES blocks shorter than the way itself
public final class TrailHop {
    static final int FAR = 24;
    static final int STEPS = 32;
    static final int SAVES = 12;
    static final int DOWN = 3;
    static final int NO_STEP = Integer.MIN_VALUE;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    // the point of the way to go to, and how many blocks shorter that is
    public record Hop(int to, int saves) {
    }

    // the block a foot would stand on: fortress brick carries over the sea; a fire or a magma block is none to walk on
    public enum Floor { NONE, FIRM, BRICK }

    public interface Floors {
        Floor at(int x, int y, int z);
    }

    // a later point near enough, and the blocks of the way up to it
    private record Point(int i, int x, int y, int z, double along) {
    }

    private record At(int x, int y, int z, int steps) {
    }

    private TrailHop() {
    }

    public static boolean on() {
        return Tuning.get("trail_hop", 0) > 0;
    }

    // from the feet (fx, fy, fz) with next the point due: the later point that saves most, null for none. not: points a hop failed to
    public static Hop find(Cells cells, Floors floors, List<int[]> way, int next, Set<Integer> not, int fx, int fy, int fz) {
        List<Point> points = near(way, next, not, fx, fy, fz);
        if (points.isEmpty()) return null;
        ArrayDeque<At> open = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        open.add(new At(fx, fy, fz, 0));
        seen.add(BlazeCover.key(fx, fy, fz));
        Hop best = null;
        while (!open.isEmpty()) {
            At at = open.poll();
            for (Point p : points) {
                int saves = (int) p.along() - at.steps();
                if (saves < SAVES || best != null && saves <= best.saves()) continue;
                if (dist(p.x(), p.y(), p.z(), at.x(), at.y(), at.z()) <= 1) best = new Hop(p.i(), saves);
            }
            if (at.steps() >= STEPS) continue;
            for (int[] side : SIDES) {
                int x = at.x() + side[0], z = at.z() + side[1];
                if (Math.hypot(x - fx, z - fz) > FAR) continue;
                int y = step(cells, x, at.y(), z);
                if (y == NO_STEP || y > at.y() && cells.at(at.x(), at.y() + 2, at.z()) != Cell.OPEN) continue;
                Floor floor = floors.at(x, y - 1, z);
                if (floor == Floor.NONE || lavaBeside(cells, x, y, z)
                        || !CliffAvoidance.firmStand(cells, floor == Floor.BRICK, x, y, z, SeaStuck.DEEP)) continue;
                if (seen.add(BlazeCover.key(x, y, z))) open.add(new At(x, y, z, at.steps() + 1));
            }
        }
        return best;
    }

    // the later points near enough and far enough along to be worth the search
    private static List<Point> near(List<int[]> way, int next, Set<Integer> not, int fx, int fy, int fz) {
        List<Point> out = new ArrayList<>();
        if (next >= way.size()) return out;
        int[] before = way.get(next);
        double along = dist(before[0], before[1], before[2], fx, fy, fz);
        for (int i = next + 1; i < way.size(); i++) {
            int[] p = way.get(i);
            along += dist(p[0], p[1], p[2], before[0], before[1], before[2]);
            before = p;
            if (not.contains(i) || Math.hypot(p[0] - fx, p[2] - fz) > FAR + 1) continue;
            if (along - dist(p[0], p[1], p[2], fx, fy, fz) >= SAVES) out.add(new Point(i, p[0], p[1], p[2], along));
        }
        return out;
    }

    // the feet's height in the column beside, coming from y: a step up of one, level, or down at most DOWN; NO_STEP for none. a chunk
    // not loaded is solid all the way up, so it is a wall
    static int step(Cells cells, int x, int y, int z) {
        for (int to = y + 1; to >= y - DOWN; to--) {
            if (cells.at(x, to, z) != Cell.OPEN || cells.at(x, to + 1, z) != Cell.OPEN) {
                if (to <= y) return NO_STEP;
                continue;
            }
            Cell floor = cells.at(x, to - 1, z);
            if (floor == Cell.SOLID) return to;
            if (floor != Cell.OPEN) return NO_STEP;
        }
        return NO_STEP;
    }

    private static boolean lavaBeside(Cells cells, int x, int y, int z) {
        for (int[] side : SIDES) {
            if (cells.at(x + side[0], y, z + side[1]) == Cell.LAVA || cells.at(x + side[0], y - 1, z + side[1]) == Cell.LAVA) return true;
        }
        return false;
    }

    private static double dist(int px, int py, int pz, int x, int y, int z) {
        double dx = px - x, dy = py - y, dz = pz - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
