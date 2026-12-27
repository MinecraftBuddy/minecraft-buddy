package adris.altoclef.util.helpers;

import baritone.api.pathing.movement.ActionCosts;
import java.util.Locale;

// (Tuning run_keep_ahead, a fix of 2 Dec 2026, on) a committed run in the nether with a melee chaser close keeps the ground
// it won. Four deaths to wither skeletons: a straight sprint opened the gap from about 3.5 to 8-11 blocks, then at the run's
// 24 blocks the path stopped being a run with the pack still on it: it dug down 3 in place, pillared 3 up, planned a drop of
// 18 or 20, or doubled back past the pack, and the gap was 2 again within 2.5 s. The goal (GoalCommittedRun) measured the
// crowd's distance in three dimensions, so a pit, a pillar or a drop counted as getting away once the 24 were done. While
// the rule holds:
//   - the goal measures the crowd's distance flat: only ground along the floor counts as away, so the goal stays ahead of
//     the chasers for as long as one is within the crowd's line (the run never ends with a chaser within 12, CombatCommit)
//   - the goal's search prices a move that breaks a block or pillars, a fall of more than DROP, and a cell within NEAR of a
//     chaser at COST each: not a ban, so a dead end still has a way out
// The rule holds with a melee foe within CHASE_RANGE that is closer than SIGHT_GAP or has a line to the buddy: a gap of 8 or
// more with the chasers out of sight is left as it was. Pure but for on(): the numbers come in, the goal and the search
// (AStarPathFinder) ask
public final class RunKeepAhead {

    // a melee foe this close holds the rule (the run's own clear line, CombatCommit.RUN_CLEAR)
    public static final double CHASE_RANGE = CombatCommit.RUN_CLEAR;
    // from this gap on, a chaser without a line to the buddy does not hold the rule
    public static final double SIGHT_GAP = 8;
    // a cell this close to a chaser (feet to feet) is priced: a wither skeleton's reach and a step
    public static final double NEAR = 3;
    // a fall of more than this many blocks is priced
    public static final int DROP = 2;
    // the price of one dig, pillar, drop or near cell: twenty blocks of walking, about five seconds, more than a chaser at 4
    // blocks a second needs to close a gap of 8
    public static final double COST = ActionCosts.WALK_ONE_BLOCK_COST * 20;

    // the chasers' feet as the main thread saw them (the search thread never touches an entity), and the nearest's distance
    // pack: an angry pack of zombified piglins is among them (run_pack_no_back)
    public record Chase(double[] x, double[] y, double[] z, double nearest, boolean pack) {
        public Chase(double[] x, double[] y, double[] z, double nearest) {
            this(x, y, z, nearest, false);
        }

        public int size() {
            return x.length;
        }
    }

    private RunKeepAhead() {
    }

    public static boolean on() {
        return Tuning.get("run_keep_ahead", 0) > 0;
    }

    // a melee foe at this distance, with or without a line to the buddy, holds the rule
    public static boolean chaser(boolean melee, double distance, boolean sight) {
        return chaser(melee, distance, sight, false);
    }

    // shaking: the run's extra leg (wither_run_shake), where the chasers count as far as the foe list goes
    public static boolean chaser(boolean melee, double distance, boolean sight, boolean shaking) {
        return melee && distance <= range(shaking) && (distance < SIGHT_GAP || sight);
    }

    public static double range(boolean shaking) {
        return shaking ? CombatCommit.FOE_RANGE : CHASE_RANGE;
    }

    // the chasers' feet as one snapshot, null for none
    public static Chase chase(double[] x, double[] y, double[] z, double nearest) {
        return x == null || x.length == 0 ? null : new Chase(x, y, z, nearest);
    }

    // (Tuning run_pack_no_back, a fix of 27 Dec 2026, on) a run from an angry pack of zombified piglins does not lead back past it. three things
    // let it: those that had not struck yet were no chasers, the search forecast the blows of its way (113 hp for one that went
    // through nine of them) and did not charge them, and any cell 17 from the pack ended a search, so it felt its way into a pocket
    // two to four cells at a time, the way out of which led through them. so with three or more after the buddy they are all chasers
    // (PiglinPackWatch), the forecast is charged (PACK_HP a hp, as run_melee_hp) and the goal looks PACK_CLEAR past them,
    // as far as they are watched
    public static final String PACK_KEY = "run_pack_no_back";
    public static final double PACK_CLEAR = 24;
    public static final double PACK_HP = 1;

    public static boolean packOn() {
        return Tuning.get(PACK_KEY, 0) > 0;
    }

    // the same chasers with the pack's feet {x, y, z} added, those already in it (the same feet) once; no pack: as they were
    public static Chase withPack(Chase chase, java.util.List<double[]> pack, double px, double py, double pz) {
        if (pack.isEmpty()) return chase;
        java.util.List<double[]> all = new java.util.ArrayList<>(pack);
        double nearest = chase == null ? Double.POSITIVE_INFINITY : chase.nearest();
        for (double[] p : pack) nearest = Math.min(nearest, Math.sqrt((p[0] - px) * (p[0] - px) + (p[1] - py) * (p[1] - py) + (p[2] - pz) * (p[2] - pz)));
        for (int i = 0; chase != null && i < chase.size(); i++) {
            double[] c = {chase.x()[i], chase.y()[i], chase.z()[i]};
            if (pack.stream().noneMatch(p -> java.util.Arrays.equals(p, c))) all.add(c);
        }
        return new Chase(all.stream().mapToDouble(p -> p[0]).toArray(), all.stream().mapToDouble(p -> p[1]).toArray(),
                all.stream().mapToDouble(p -> p[2]).toArray(), nearest, true);
    }

    // how far off the crowd a cell has to be to end the run's search
    public static double clear(Chase chase, double usual) {
        return chase != null && chase.pack() ? Math.max(usual, PACK_CLEAR) : usual;
    }

    // the weight of the blows the search forecasts
    public static double meleeHp(Chase chase, double weight) {
        return chase == null ? 0 : chase.pack() ? Math.max(weight, PACK_HP) : weight;
    }

    // what the search adds to a move from (fx, fy, fz) to (tx, ty, tz) under the rule: COST for a pillar or a move that breaks
    // a block (breaks: the search read the blocks), COST for a fall of more than DROP, COST for a cell within NEAR of a chaser
    public static double price(Chase chase, int fx, int fy, int fz, int tx, int ty, int tz, boolean breaks) {
        if (chase == null) return 0;
        double cost = 0;
        if (breaks || pillar(fx, fy, fz, tx, ty, tz)) cost += COST;
        if (drop(fy, ty)) cost += COST;
        if (near(chase, tx, ty, tz)) cost += COST;
        return cost;
    }

    // whether the body passes through a cell (MovementHelper.canWalkThrough on the search's context)
    @FunctionalInterface
    public interface Open {
        boolean at(int x, int y, int z);
    }

    // a move from (fx, fy, fz) to (tx, ty, tz) breaks a block on the way: the feet's or the head's cell where it ends is not
    // open (a dig down's floor included); going up, the cell over the head it starts from; going down, the end's column up
    // to the head's height it starts from (a descend's or a fall's way in)
    public static boolean breaks(Open open, int fx, int fy, int fz, int tx, int ty, int tz) {
        if (!open.at(tx, ty, tz) || !open.at(tx, ty + 1, tz)) return true;
        if (ty > fy) return !open.at(fx, fy + 2, fz);
        for (int y = ty + 2; y <= fy + 1; y++) {
            if (!open.at(tx, y, tz)) return true;
        }
        return false;
    }

    // straight up in place: a pillar (a block placed under the feet), or a climb that stands as still
    public static boolean pillar(int fx, int fy, int fz, int tx, int ty, int tz) {
        return fx == tx && fz == tz && ty > fy;
    }

    public static boolean drop(int fy, int ty) {
        return fy - ty > DROP;
    }

    // (Tuning run_next_fresh, 13 Dec 2026, on) a run's planned-ahead path is searched up to 7.5 s before the buddy splices onto
    // it, with the chasers' feet as they stood when that search began: t2c r130 spliced onto one that turned back through
    // its two wither skeletons (three blows with the shield down, 20 to 12 hp). its first NEXT_CELLS cells are checked against
    // the chasers now every NEXT_EVERY ticks, and one within NEAR discards it, so the plan ahead runs again (the critic: no
    // refusal of the leg, a stub in a fortress corridor would corner the buddy; the price stays the search's)
    public static final int NEXT_CELLS = 12;
    public static final int NEXT_EVERY = 10;
    public static final int NEXT_QUIET = 40;

    public static boolean nextFreshOn() {
        return Tuning.get("run_next_fresh", 1) > 0;
    }

    // the first NEXT_CELLS of these cells, the path's order, any within NEAR of a chaser's feet now; -1 for none, else its index
    public static int stale(Chase chase, int[] xs, int[] ys, int[] zs) {
        return stale(chase, xs, ys, zs, 0);
    }

    // (Tuning run_next_splice, a fault fix of 16 Dec 2026, on) the NEXT_CELLS checked begin where the buddy joins the planned
    // path: the feet's cell on it when the path passes them, for the early splice jumps there (PathExecutor.snipsnapifpossible),
    // and the check runs once more right before that splice. t2f r116's next path ran from 8234 back east to 8283 through its
    // three wither skeletons at about 8250; its first twelve cells (8234 to 8245) were clear, the splice took it at 8244 the
    // same second, the gap of 8.6 closed to nothing and the run ended in a fall off the fortress (16 Dec 2026, look 273)
    public static boolean spliceOn() {
        return nextFreshOn() && Tuning.get("run_next_splice", 0) > 0;
    }

    // the cells from..from+NEXT_CELLS of the path, any within NEAR of a chaser's feet now; -1 for none, else its index
    public static int stale(Chase chase, int[] xs, int[] ys, int[] zs, int from) {
        // (a chaser on the buddy's heels is near any next path's first cells: no check then, the search's price has it)
        if (chase == null || chase.nearest() <= NEAR + 1) return -1;
        int start = Math.max(0, Math.min(from, xs.length));
        int n = Math.min(start + NEXT_CELLS, xs.length);
        for (int i = start; i < n; i++) {
            if (near(chase, xs[i], ys[i], zs[i])) return i;
        }
        return -1;
    }

    // the feet in this cell within NEAR of a chaser's feet
    public static boolean near(Chase chase, int x, int y, int z) {
        double cx = x + 0.5, cz = z + 0.5;
        for (int i = 0; i < chase.size(); i++) {
            double dx = chase.x()[i] - cx, dy = chase.y()[i] - y, dz = chase.z()[i] - cz;
            if (dx * dx + dy * dy + dz * dz < NEAR * NEAR) return true;
        }
        return false;
    }

    // "combat: run keep ahead: 3 chasers, nearest 7.4; the goal stays ahead of them on the ground, digs, pillars, drops of 3 or
    // more and cells within 3 of a chaser cost twenty blocks of walking": the rule taking hold of a run's goal
    public static String line(Chase chase) {
        return String.format(Locale.ROOT, "combat: run keep ahead: %d %s, nearest %.1f; the goal stays ahead of them on the ground,"
                        + " digs, pillars, drops of %d or more and cells within %.0f of a chaser cost twenty blocks of walking",
                chase.size(), chase.size() == 1 ? "chaser" : "chasers", chase.nearest(), DROP + 1, NEAR);
    }
}
