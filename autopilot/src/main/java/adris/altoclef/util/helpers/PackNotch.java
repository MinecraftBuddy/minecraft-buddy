package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.WitherGapRules.Cell;
import adris.altoclef.util.helpers.WitherGapRules.Grid;
import adris.altoclef.util.helpers.WitherGapRules.Kind;
import adris.altoclef.util.helpers.WitherGapRules.Plan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// (Tuning zp_pack_notch, off, for a trial of 27 Dec 2026) an angry pack of zombified piglins with no way out is fought from a slot in the rock. 68% of the
// hp of eight heavy trial runs went in the standing fight in the open, 8 to 11 for each one killed, most of it from behind; in the one niche with one
// open side it was 0.4.
// the slot: one wide, two high, two deep, the mouth M and the back B, rock on every other side, and one block on the floor of M (the sill). an adult
// (0.6 by 1.95) does not fit through the one high gap that leaves, and pressed to the sill its box ends 1.0 from the buddy's; its blow is its box
// widened 0.828 sideways and not at all up or down (26.3 Mob.getAttackBoundingBox). the buddy's eye (1.62) looks through the gap, its sword
// reaches 3. a baby (0.98) can climb in, one at a time, from the front; a spear reaches in.
// pure: the caller has the world
public final class PackNotch {

    public static final String KEY = "zp_pack_notch";
    // (Tuning zp_pack_notch_first, off, for a trial of 27 Dec 2026) the slot before the way out: a run in the nether nobody knows met the next group (two of the
    // three deaths of realfort-groep28 had "a way out"). the early run waits while a slot fits (CombatCommit.notchHold)
    public static final String FIRST = "zp_pack_notch_first";

    // the walk to the stand and the look for one
    static final int RANGE = 3;
    // blocks a second: theirs, and the buddy's over three blocks
    static final double THEIRS = 3.45;
    static final double WALK = 4.3;
    static final double BABY = 5.2;
    // to spare in seconds: struck before the sill is in, the buddy stands in a dead end
    static final double SPARE_S = 0.7;
    // a ghast's fireball opens netherrack, and a small magma cube goes through the gap
    public static final double GHAST = 40;
    public static final double CUBE = 16;
    // a block of the nether's rock with a diamond pickaxe and the turn to the next one, in seconds, and the step in with the sill
    static final double DIG_S = 0.4;
    static final double IN_S = 1;
    // farther off than this they may not come at all
    static final double START_FAR = 14;
    static final double START_CLOSING = 1;
    // ticks: into the slot, the sill in once inside, the whole of it, none left near, none hit
    static final long BUILD = 120;
    public static final long SILL = 40;
    static final long CAP = 1200;
    static final long QUIET = 60;
    static final long NO_HIT = 200;
    static final double STAY = 16;
    // after one that did not work out, and after one that did
    static final long RETRY = 600;
    // the gap is shut to eat and heal under this, and opened again from that, or after so long
    static final double SHUT_HP = 10;
    static final double OPEN_HP = 16;
    static final long SHUT_MOST = 600;
    // a blaze or a wither skeleton this near: no slot (wither_gap's own trial lost to the blazes)
    public static final double OTHERS = 16;

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private PackNotch() {
    }

    public static boolean on() {
        return Tuning.get(KEY, 0) > 0;
    }

    public static boolean first() {
        return Tuning.get(FIRST, 0) > 0;
    }

    // how long till one this far off is here, with some to spare
    public static double time(double distance, boolean baby) {
        return distance / (baby ? BABY : THEIRS) - SPARE_S;
    }

    // null when one may begin, else why not. open: there is a way out from them; ranLately: the run from them has been tried; walking: led away
    // over its own trail; others: the nearest blaze or wither skeleton
    public static String startNo(int pack, double nearest, double closing, boolean open, boolean ranLately, boolean walking, boolean rim, double others) {
        if (pack < PiglinPack.PACK) return "no pack";
        if (walking) return "walking away";
        if (open && !ranLately) return "a way out";
        if (nearest > START_FAR || closing < START_CLOSING) return "not coming";
        if (rim) return "on a rim";
        if (others <= OTHERS) return "a blaze or a wither skeleton near";
        return null;
    }

    // seconds from now till the buddy stands behind the sill
    static double seconds(double walk, int dig) {
        return walk / WALK + dig * DIG_S + IN_S;
    }

    // the cheapest slot that is ready in time seconds, or why there is none. pack: x and z of each
    public static WitherGapRules.Search search(Grid g, double px, double py, double pz, List<double[]> pack, double time) {
        int fx = (int) Math.floor(px), fy = (int) Math.floor(py + 0.01), fz = (int) Math.floor(pz);
        Plan best = null;
        double least = Double.POSITIVE_INFINITY;
        Map<String, Integer> no = new HashMap<>();
        for (int dx = -RANGE; dx <= RANGE; dx++) {
            for (int dz = -RANGE; dz <= RANGE; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    int x = fx + dx, y = fy + dy, z = fz + dz;
                    double walk = Math.hypot(x + 0.5 - px, z + 0.5 - pz) + Math.abs(dy);
                    if (walk > RANGE + 0.5 || !WitherGapRules.standable(g, x, y, z)) continue;
                    if (!WitherGapRules.wayClear(px, pz, x + 0.5, z + 0.5, pack)) continue;
                    for (int[] d : SIDES) {
                        Object slot = slot(g, x, y, z, d[0], d[1], walk);
                        if (slot instanceof String why) {
                            no.merge(why, 1, Integer::sum);
                            continue;
                        }
                        Plan p = (Plan) slot;
                        double s = seconds(p.walk(), p.dig().size());
                        if (s > time) {
                            no.merge("no time", 1, Integer::sum);
                        } else if (s < least) {
                            least = s;
                            best = p;
                        }
                    }
                }
            }
        }
        if (best != null) return new WitherGapRules.Search(best, null);
        String why = no.containsKey("no time") ? "no time to dig one" : no.isEmpty() ? "no wall within " + RANGE
                : no.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).get().getKey();
        return new WitherGapRules.Search(null, why);
    }

    // the slot from the stand (ox, oy, oz) along (dx, dz), fill: its sill. a Plan, or why not
    static Object slot(Grid g, int ox, int oy, int oz, int dx, int dz, double walk) {
        int mx = ox + dx, mz = oz + dz, bx = ox + 2 * dx, bz = oz + 2 * dz;
        List<int[]> dig = new ArrayList<>();
        for (int[] c : new int[][]{{mx, oy + 1, mz}, {mx, oy, mz}, {bx, oy + 1, bz}, {bx, oy, bz}}) {
            Cell k = g.at(c[0], c[1], c[2]);
            if (k == Cell.OPEN) continue;
            if (k != Cell.DIG) return "not a quick dig";
            dig.add(c);
        }
        for (int[] c : new int[][]{{mx, mz}, {bx, bz}}) {
            Cell lid = g.at(c[0], oy + 2, c[1]);
            if (lid != Cell.DIG && lid != Cell.HARD && lid != Cell.HOT) return "no lid";
            if (!WitherGapRules.floor(g.at(c[0], oy - 1, c[1]))) return "no floor";
        }
        for (int y = oy; y <= oy + 1; y++) {
            for (int[] w : new int[][]{{mx + dz, mz + dx}, {mx - dz, mz - dx}, {bx + dz, bz + dx}, {bx - dz, bz - dx}, {bx + dx, bz + dz}}) {
                if (!WitherGapRules.full(g.at(w[0], y, w[1]))) return "the wall too thin";
            }
        }
        for (int[] c : dig) {
            for (int[] n : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                if (WitherGapRules.fluid(g.at(c[0] + n[0], c[1] + n[1], c[2] + n[2]))) return "a fluid behind the wall";
            }
        }
        if (WitherGapRules.lavaNear(g, bx, oy, bz)) return "lava by it";
        return new Plan(dig.isEmpty() ? Kind.FOUND : Kind.DUG, bx, oy, bz, dig, List.of(new int[]{mx, oy, mz}), ox, oy, oz, walk);
    }

    // what the brain reads each tick. failed: why the task gave it up; in: behind the sill now or before; shut: the gap closed to heal;
    // noHit: ticks since the last swing or since it was in or opened; near: how many are after the buddy within STAY
    public record Facts(String failed, boolean in, boolean shut, long noHit, int near) {
    }

    // why the buddy leaves it now, null to stay. quiet: ticks none has been near
    public static String leave(Facts f, long since, long quiet) {
        if (f == null) return "no facts";
        if (f.failed() != null) return f.failed();
        if (!f.in() && since >= BUILD) return "not in it in " + BUILD / 20 + " s";
        // (not while it is being made: they were still 14 off then and the slot was given up twice)
        if (f.in() && quiet >= QUIET) return "none after the buddy within " + (int) STAY;
        if (since >= CAP) return CAP / 20 + " s in it";
        if (f.in() && !f.shut() && f.noHit() >= NO_HIT) return "none of them hit for " + NO_HIT / 20 + " s";
        return null;
    }

    // whether the gap is to be shut now. was: it is, or is being, since shutFor ticks
    public static boolean shut(boolean was, double hp, long shutFor) {
        return was ? hp < OPEN_HP && shutFor < SHUT_MOST : hp < SHUT_HP;
    }

    public static String startLine(int pack, double nearest, double hp, Plan plan) {
        return String.format(Locale.ROOT, "%d angry zombified piglins, nearest %.1f, hp %.1f: a slot at %s (%s, %d to dig, %.1f s)", pack, nearest, hp, plan.at(),
                plan.kind().word(), plan.dig().size(), seconds(plan.walk(), plan.dig().size()));
    }
}
