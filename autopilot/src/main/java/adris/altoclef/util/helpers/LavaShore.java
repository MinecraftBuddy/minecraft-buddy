package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// fighting next to lava, no world: cells come in through a lookup so the whole thing can be tested without minecraft.
//
// a hit throws us about two blocks when we stand still and next to nothing when we lean into it, and walking up to a foe
// on a shore puts us in the lava or leaves us on the rim for the next hit. so no approach walks near lava, and when the way
// behind us is a drop we press toward the foe instead of standing there to be thrown
public final class LavaShore {
    // (Tuning shore_walk_again, a fault fix of 30 Dec 2026, on) a walk off the shore ends where the lava is out of the way, the approach
    // begins again from there and is back on the shore two ticks later. the cap on the walk counts its ticks, so the two took turns once
    // a second for minutes (up to 66 times a minute, on every lane of the rig). so many walks off after a new approach to the same foe and
    // it is waited for where the buddy stands: the wait's own cap then takes the next foe, or leaves the spot. a foe close by
    // is another matter, off the shore is where to fight it
    // (Tuning lava_hold_range, a fault fix of 30 Dec 2026, on) the hold is there for a foe whose knock lands the buddy in the lava. a
    // spider 30 blocks down a cave does not come to be hit (a mob notices from 16), and every lava pool the long walk to it
    // passed stopped that walk and began it anew, 325 times in a quarter of an hour. so beyond this the walk goes on, the path
    // goes round the lava by itself. a calm enderman out there is still stared at first, that one does come. in the overworld
    // only: over the nether's lava sea the hold is also what keeps a walk to a far foe from becoming a bridge
    public static final String HOLD_RANGE_SWITCH = "lava_hold_range";
    public static final double HOLD_RANGE = 12;

    public static boolean holdFar(boolean on, boolean overworld, boolean passive, double foeDist) {
        return on && overworld && !passive && foeDist > HOLD_RANGE;
    }

    // the wait on one foe, {ticks held, last tick held, first tick held}: by the clock (with lava_hold_range) it is the time since
    // the first hold, holds of a tick with an approach between them are one wait. a longer gap than this is another wait
    public static final int WAIT_GAP = 100;

    public static int waited(int[] wait, int now, boolean clock) {
        if (now < wait[1] || now - wait[1] > WAIT_GAP) {
            wait[0] = 0;
            wait[2] = now;
        }
        wait[0]++;
        wait[1] = now;
        return clock ? now - wait[2] + 1 : wait[0];
    }

    public static final String WALK_AGAIN_SWITCH = "shore_walk_again";
    public static final int WALKS_AGAIN = 4;
    // a foe close by gets more of them, not all of them: with a blaze three below a ledge no swing ever came between a walk and the
    // next approach. walks of the usual length run into the tick cap well before this one
    public static final int WALKS_AGAIN_NEAR = 8;

    public static boolean walksSpent(int again, double foeDist, double foeRange) {
        return again > (foeDist > foeRange ? WALKS_AGAIN : WALKS_AGAIN_NEAR);
    }

    // how close lava has to be (horizontally) for a spot to count as a shore
    public static final int NEAR = 2;
    // a knock is about two blocks, three is the margin
    static final double BACK_LENGTH = 3.0;
    // half the player's width, the swept box
    static final double HALF_WIDTH = 0.3;
    static final double STEP = 0.5;
    // how close a drop has to be, in any direction, to count as an edge we are standing on
    static final double EDGE_RADIUS = 1.5;
    // finer than STEP: a drop a block away has to land in a sample, 0.5 jumps over the corner of a cell
    static final double EDGE_STEP = 0.25;
    // the lava check around the feet after a landing
    static final int LANDING_RADIUS = 3;

    private LavaShore() {
    }

    // who counts as a melee foe on a rim: anything that walks (or hovers) up and hits, in range. blazes are in on purpose
    public static boolean rimFoe(boolean ghast, boolean ranged, boolean animal, boolean alive, double distance, double range) {
        return !ghast && !ranged && !animal && alive && distance <= range;
    }

    // lava in the columns within r of (x, z), at the feet cell and the one under it
    public static boolean lavaNear(Cells cells, double x, double y, double z, int r) {
        int cx = (int) Math.floor(x);
        int cy = (int) Math.floor(y);
        int cz = (int) Math.floor(z);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (cells.at(cx + dx, cy, cz + dz) == Cell.LAVA || cells.at(cx + dx, cy - 1, cz + dz) == Cell.LAVA) {
                    return true;
                }
            }
        }
        return false;
    }

    // lava at the bottom of an open column: walks down from the feet cell through open air (and water) and says yes only when
    // the walk ends on lava inside CliffAvoidance.DEPTH. a one wide bridge has solid under our feet and lava two down beside it,
    // which lavaNear never sees
    static boolean lavaBelow(Cells cells, int x, int y, int z) {
        for (int d = 0; d <= CliffAvoidance.DEPTH; d++) {
            Cell c = cells.at(x, y - d, z);
            if (c == Cell.LAVA) {
                return true;
            }
            if (c != Cell.OPEN && c != Cell.WATER) {
                return false;
            }
        }
        return false;
    }

    // lavaBelow in any column within r of (x, z)
    public static boolean lavaDeepNear(Cells cells, double x, double y, double z, int r) {
        int cx = (int) Math.floor(x);
        int cy = (int) Math.floor(y);
        int cz = (int) Math.floor(z);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (lavaBelow(cells, cx + dx, cy, cz + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    // how far below the feet cell the highest lava lies that lavaDeepNear sees, -1 with none
    public static int lavaDepthNear(Cells cells, double x, double y, double z, int r) {
        int cx = (int) Math.floor(x);
        int cy = (int) Math.floor(y);
        int cz = (int) Math.floor(z);
        int least = -1;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int d = 0; d <= CliffAvoidance.DEPTH && (least < 0 || d < least); d++) {
                    Cell c = cells.at(cx + dx, cy - d, cz + dz);
                    if (c == Cell.LAVA) least = d;
                    if (c != Cell.OPEN && c != Cell.WATER) break;
                }
            }
        }
        return least;
    }

    // the straight walk from a to b crosses a lava cell (feet level or the one under it, the y slides from one end to the other)
    public static boolean lineHitsLava(Cells cells, double ax, double ay, double az, double bx, double by, double bz) {
        double dx = bx - ax;
        double dz = bz - az;
        double len = Math.hypot(dx, dz);
        int steps = Math.max(1, (int) Math.ceil(len / STEP));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            int cx = (int) Math.floor(ax + dx * t);
            int cz = (int) Math.floor(az + dz * t);
            int cy = (int) Math.floor(ay + (by - ay) * t);
            if (cells.at(cx, cy, cz) == Cell.LAVA || cells.at(cx, cy - 1, cz) == Cell.LAVA) {
                return true;
            }
        }
        return false;
    }

    // the approach guard: no walking at a foe that is by the lava, from a spot that is by the lava, or across it
    public static boolean approachBlocked(Cells cells, double ux, double uy, double uz, double tx, double ty, double tz) {
        return lavaNear(cells, tx, ty, tz, NEAR) || lavaNear(cells, ux, uy, uz, NEAR)
                || lavaDeepNear(cells, ux, uy, uz, NEAR) || lineHitsLava(cells, ux, uy, uz, tx, ty, tz);
    }

    // how long a foe by the lava gets to walk up to us before we stop waiting on it: 8 s. a wait with no end
    // is a bot standing still at a pool until something else gives
    // (was 240 once. CombatCommit.STALL_TICKS is 200 and ends the fight first, so the ban never landed and the same cube got
    // picked again with its count still running. it has to be under the stall to ever matter)
    public static final int WAIT_CAP_TICKS = 160;

    // approachBlocked with the kind of target in it. a cow does not knock us in and baritone paths around lava on its own,
    // so the only thing that matters for a passive one is the drop burning when it dies by the pool. a hostile still gets the
    // whole check (our spot, the line)
    public static boolean blockedFor(boolean passive, Cells cells, double ux, double uy, double uz, double tx, double ty, double tz) {
        return passive ? lavaNear(cells, tx, ty, tz, NEAR) : approachBlocked(cells, ux, uy, uz, tx, ty, tz);
    }

    // should this foe be let go of right now: passive ones by the pool never get a wait, hostiles get WAIT_CAP_TICKS of it
    public static boolean giveUp(boolean passive, int waitedTicks) {
        return passive || waitedTicks >= WAIT_CAP_TICKS;
    }

    // is a spot a bad place to land: lava in it, or open air over lava or over nothing for CliffAvoidance.DEPTH blocks.
    // the box is the player's width, so a knock that clips a corner counts
    public static boolean spotUnsafe(Cells cells, double x, double y, double z) {
        int cy = (int) Math.floor(y);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                int cx = (int) Math.floor(x + sx * HALF_WIDTH);
                int cz = (int) Math.floor(z + sz * HALF_WIDTH);
                if (cells.at(cx, cy, cz) == Cell.LAVA || cells.at(cx, cy - 1, cz) == Cell.LAVA
                        || CliffAvoidance.columnUnsafe(cells, cx, cy, cz)) {
                    return true;
                }
            }
        }
        return false;
    }

    // the line from the foe through us, BACK_LENGTH long, as a swept box at STEP spacing: does the knock land somewhere bad
    public static boolean backUnsafe(Cells cells, double ux, double uy, double uz, double fx, double fz) {
        double dx = ux - fx;
        double dz = uz - fz;
        double len = Math.hypot(dx, dz);
        // right on top of each other there is no "behind", the foe's own spot is the best guess for none
        if (len < 0.05) {
            return false;
        }
        dx /= len;
        dz /= len;
        for (double d = STEP; d <= BACK_LENGTH + 1e-9; d += STEP) {
            if (spotUnsafe(cells, ux + dx * d, uy, uz + dz * d)) {
                return true;
            }
        }
        return false;
    }

    // a lethal drop within EDGE_RADIUS of us in any direction, not only behind along the foe line: a split or a second foe hits from
    // wherever it likes, and the knock goes the other way. sampled on a quarter block grid (strictly inside the radius, so a drop exactly 1.5 away from a cell centre is the next cell's business), same unsafe test as the knock line. a
    // wall at the feet or head of a cell stops a knock (same rule as dropBeside), so that cell is no edge
    public static boolean edgeNear(Cells cells, double ux, double uy, double uz) {
        int cy = (int) Math.floor(uy);
        for (double dx = -EDGE_RADIUS; dx < EDGE_RADIUS; dx += EDGE_STEP) {
            for (double dz = -EDGE_RADIUS; dz < EDGE_RADIUS; dz += EDGE_STEP) {
                if (Math.hypot(dx, dz) >= EDGE_RADIUS) {
                    continue;
                }
                int cx = (int) Math.floor(ux + dx);
                int cz = (int) Math.floor(uz + dz);
                if (cells.at(cx, cy, cz) == Cell.SOLID || cells.at(cx, cy + 1, cz) == Cell.SOLID) {
                    continue;
                }
                if (cells.at(cx, cy, cz) == Cell.LAVA || cells.at(cx, cy - 1, cz) == Cell.LAVA || CliffAvoidance.columnUnsafe(cells, cx, cy, cz)) {
                    return true;
                }
            }
        }
        return false;
    }

    // the stepping check: the knock line behind us, or a drop anywhere close
    public static boolean rimUnsafe(Cells cells, double ux, double uy, double uz, double fx, double fz) {
        return backUnsafe(cells, ux, uy, uz, fx, fz) || edgeNear(cells, ux, uy, uz);
    }

    // a back-off walks away from the foe and only checks headroom, never edges, so on a rim it is not ours to start
    public static boolean backOffAllowed(boolean rim) {
        return !rim;
    }

    // on a rim a landed hit is worth more than a crit, and waiting for the ground after the first knock is how the second
    // one comes. the attack cooldown still applies downstream
    public static boolean swingReady(boolean gatesOpen, boolean onGround, boolean critInFlight, boolean backUnsafe) {
        return gatesOpen && (onGround || critInFlight || backUnsafe);
    }

    // the knock behind us, or any rim at all while the last bite is still fresh: a side-on bite throws us airborne with the
    // drop off to the side, and waiting for the ground then is how the second bite comes (hurtTime counts ten down from a hit)
    public static boolean rimSwing(boolean backUnsafe, boolean rimWide, int hurtTime) {
        return backUnsafe || (rimWide && hurtTime > 0);
    }

    // bitten lately with the foe in reach: a rim step never lands under that knockback (it gets re-picked every hit), so the
    // swing is the only way out. lately is a bit longer than hurtTime: an enderman bites every 20 ticks and hurtTime is only
    // 10 of them, so the rim step got every gap and flip-flopped between two cells while the bites kept landing
    public static final long UNDER_FIRE_TICKS = 30;

    public static boolean underFire(long ticksSinceHurt, boolean inReach) {
        return ticksSinceHurt <= UNDER_FIRE_TICKS && inReach;
    }

    // a rim step that has gone this many ticks without getting any closer to its cell is not going to land (a knock mid step, a
    // path that cannot be walked)
    static final int STEP_STALL_TICKS = 6;
    static final double STEP_STALL_PROGRESS = 0.2;

    // the closest we have been, moved only by a real step closer so a wobble does not count as progress
    public static double stepBest(double best, double now) {
        return now < best - STEP_STALL_PROGRESS ? now : best;
    }

    public static boolean stepStalled(int idleTicks) {
        return idleTicks >= STEP_STALL_TICKS;
    }

    // is a cell fit to stand on while a foe is on us: floor under it, room for the body, and no knock from any side that ends
    // in lava or in a fall that hurts (SafeStand's worst case: a split or a second foe hits from wherever it likes, so the
    // foe's own line is no narrower test, and the foe's place is left to stepFit). and no fall of three right beside it
    // (dropBeside), which SafeStand lets go. with SafeStand off (its switch) the old rule: no lava next to it, nothing bad
    // behind it relative to the foe, and no drop within EDGE_RADIUS
    static boolean standable(Cells cells, int x, int y, int z, double fx, double fz) {
        if (cells.at(x, y - 1, z) != Cell.SOLID || cells.at(x, y, z) != Cell.OPEN || cells.at(x, y + 1, z) != Cell.OPEN) {
            return false;
        }
        if (!SafeStand.on()) {
            double cx = x + 0.5;
            double cz = z + 0.5;
            return !lavaNear(cells, cx, y, cz, 1) && !spotUnsafe(cells, cx, y, cz) && !backUnsafe(cells, cx, y, cz, fx, fz)
                    && !edgeNear(cells, cx, y, cz) && !dropBeside(cells, x, y, z);
        }
        return !dropBeside(cells, x, y, z) && !SafeStand.unsafe(cells, x, y, z);
    }

    // a neighbour with no landing (solid or water) within 3 cells down, unless it is a wall (nothing gets thrown into one).
    // stricter than SafeStand right beside the cell: a fall of three counts here, as a hit on the ground also lifts the body
    // (0.4 up, about a block) and a knock off the very next edge comes down from that height. an unloaded cell reads solid,
    // same as everywhere else
    static boolean dropBeside(Cells cells, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                int nx = x + dx;
                int nz = z + dz;
                if (cells.at(nx, y, nz) == Cell.SOLID || cells.at(nx, y + 1, nz) == Cell.SOLID) {
                    continue;
                }
                boolean landing = false;
                for (int d = 1; d <= 3; d++) {
                    Cell c = cells.at(nx, y - d, nz);
                    if (c != Cell.OPEN) {
                        landing = c == Cell.SOLID || c == Cell.WATER;
                        break;
                    }
                }
                if (!landing) {
                    return true;
                }
            }
        }
        return false;
    }

    // standable, and not the foe's own cell
    public static boolean stepFit(Cells cells, int x, int y, int z, double fx, double fz) {
        return standable(cells, x, y, z, fx, fz) && Math.hypot(x + 0.5 - fx, z + 0.5 - fz) >= 1.0;
    }

    // the camp spot is this far out from the spawner (horizontal): blazes spawn within 4 of it, so six to eight out they have to
    // fly to us and come one or two at a time, standing in the spawn area meant four of them shooting at once
    public static final double CAMP_MIN = 6;
    public static final double CAMP_MAX = 8;
    // the second look, when the room has nothing six to eight out with a line: still out of the spawn area (4) by a block, and
    // as far as a fortress room's far wall. without it the camp fell back to beside the spawner, where four blazes spawned on
    // top of the buddy and hit it from behind, 20 to 5 hp in a second with six rods in the bag (attempt 177)
    public static final double WIDE_MIN = 5;
    public static final double WIDE_MAX = 10;

    // a standable cell CAMP_MIN..CAMP_MAX out from the spawner with a clear line to it (no solid block between, so the blazes
    // that spawn see us and come over), nearest to us. {x, y, z} or null when the room has no such cell
    public static int[] campSpot(Cells cells, int sx, int sy, int sz, double ux, double uz) {
        return campSpot(cells, sx, sy, sz, ux, uz, CAMP_MIN, CAMP_MAX);
    }

    // the same, min..max out
    // what the last look saw, for its log line: cells to stand on in the ring, and of those the ones with a line
    public static int lastStandable, lastWithLine;

    public static int[] campSpot(Cells cells, int sx, int sy, int sz, double ux, double uz, double min, double max) {
        return campSpot(cells, sx, sy, sz, ux, uz, min, max, null);
    }

    // the same, with the cells skip names passed over (Skip, below). (Tuning camp_ring_shut, a fix of 28 Nov 2026, on: a ring spot whose walk
    // the corner give-up shut out came straight back from this pick, which knew nothing of the shut-out cells, and every
    // give-up started the walk's clock over, so the stall give-up never fired: 20 minutes on a lava sea's rim 120 blocks from
    // the spawner, the brew begun again every minute, heel-258-mc1 run 15)
    public static int[] campSpot(Cells cells, int sx, int sy, int sz, double ux, double uz, double min, double max, Skip skip) {
        int[] best = null;
        lastStandable = 0;
        lastWithLine = 0;
        double bestGap = Double.MAX_VALUE;
        int r = (int) Math.ceil(max);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double out = Math.hypot(dx, dz);
                if (out < min || out > max) {
                    continue;
                }
                for (int dy = -2; dy <= 2; dy++) {
                    int x = sx + dx;
                    int y = sy + dy;
                    int z = sz + dz;
                    if (!standable(cells, x, y, z, sx + 0.5, sz + 0.5) || (skip != null && skip.skip(x, y, z))) {
                        continue;
                    }
                    lastStandable++;
                    if (!clearLine(cells, x, y, z, sx, sy, sz)) {
                        continue;
                    }
                    lastWithLine++;
                    double gap = Math.hypot(x + 0.5 - ux, z + 0.5 - uz);
                    if (gap < bestGap) {
                        bestGap = gap;
                        best = new int[]{x, y, z};
                    }
                }
            }
        }
        return best;
    }

    // eye height over the cell to the air over the spawner, where its blazes appear and hover, no solid cell in between.
    // (to the spawner's own middle the line went through the stairs and fences round its platform: a real fortress room
    // had no spot five to ten out, and the camp fell back to beside the spawner, attempts 177 and 186)
    static boolean clearLine(Cells cells, int x, int y, int z, int sx, int sy, int sz) {
        double ax = x + 0.5;
        double ay = y + 1.6;
        double az = z + 0.5;
        double bx = sx + 0.5;
        double by = sy + 1.5;
        double bz = sz + 0.5;
        int steps = (int) Math.ceil(Math.hypot(bx - ax, bz - az) / STEP);
        // the last stretch is the spawner's own cell and its frame, that is not in the way
        for (int i = 0; i < steps - 1; i++) {
            double t = (double) i / steps;
            if (cells.at((int) Math.floor(ax + (bx - ax) * t), (int) Math.floor(ay + (by - ay) * t), (int) Math.floor(az + (bz - az) * t)) == Cell.SOLID) {
                return false;
            }
        }
        return true;
    }

    // the one-block step off a rim: null when our spot is fine (or nothing around is better), else {dx, dz} to a neighbour
    // cell that is standable. no lava within 2 wins over a cell that is merely not-on-fire, then the one nearest the foe, so
    // the step also closes the gap instead of backing off. a cell the foe is standing in is no step. with SafeStand on (its
    // switch) the first step of the walk to the nearest standable cell instead, {dx, dz, dy} (walkOff)
    public static int[] safeStep(Cells cells, double ux, double uy, double uz, double fx, double fz) {
        if (SafeStand.on()) {
            return walkOff(cells, ux, uy, uz, fx, fz, true);
        }
        if (!rimUnsafe(cells, ux, uy, uz, fx, fz)) {
            return null;
        }
        int cx = (int) Math.floor(ux);
        int cy = (int) Math.floor(uy);
        int cz = (int) Math.floor(uz);
        int[] best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx == 0 && dz == 0) || !stepFit(cells, cx + dx, cy, cz + dz, fx, fz)) {
                    continue;
                }
                double foeGap = Math.hypot(cx + dx + 0.5 - fx, cz + dz + 0.5 - fz);
                // the deep one too: from a rim the lava is two down, and lavaNear stops looking after one
                boolean byLava = lavaNear(cells, cx + dx + 0.5, cy, cz + dz + 0.5, NEAR) || lavaDeepNear(cells, cx + dx + 0.5, cy, cz + dz + 0.5, NEAR);
                double score = foeGap + (byLava ? 100 : 0);
                if (score < bestScore) {
                    bestScore = score;
                    best = new int[]{dx, dz};
                }
            }
        }
        return best;
    }

    // a knock carries about two and a half blocks, plus half our width. closer to lava than this and one hit can put us in it.
    // same line for "leave here" and "this is ground", so a walk can't end somewhere that starts the next walk
    public static final int GROUND_CLEAR = 3;
    // how far we'll walk for it, past that the fight happens where it is
    static final int GROUND_SEARCH = 6;
    // nether floors are never flat, a cell one or two up or down still counts
    static final int GROUND_CLIMB = 2;
    // a one cell step gets STEP_STALL_TICKS, a walk gets longer: a path search can take 500 ms by itself (10 ticks) and the way
    // round a wall starts out sideways, which isn't closer and isn't stuck either. GROUND_WALK_TICKS still ends it
    static final int WALK_STALL_TICKS = 20;

    public static boolean walkStalled(int idleTicks) {
        return idleTicks >= WALK_STALL_TICKS;
    }

    // cells the walk has already given up on
    public interface Skip {
        boolean skip(int x, int y, int z);
    }

    // safeStep looks one cell away and one cell away from a channel is still in knock range. this is the walk: the nearest cell
    // with no lava within GROUND_CLEAR, {x, y, z}. null when there's no lava in range or nowhere to go (a basalt delta). doesn't
    // ask rimUnsafe first like safeStep does: that only sees the knock line and 1.5 blocks around us
    public static int[] groundCell(Cells cells, double ux, double uy, double uz, double fx, double fz) {
        return groundCell(cells, ux, uy, uz, fx, fz, (x, y, z) -> false);
    }

    public static int[] groundCell(Cells cells, double ux, double uy, double uz, double fx, double fz, Skip skip) {
        if (!lavaDeepNear(cells, ux, uy, uz, GROUND_CLEAR)) {
            return null;
        }
        int cx = (int) Math.floor(ux);
        int cy = (int) Math.floor(uy);
        int cz = (int) Math.floor(uz);
        int[] best = null;
        double bestGap = Double.MAX_VALUE;
        for (int dx = -GROUND_SEARCH; dx <= GROUND_SEARCH; dx++) {
            for (int dz = -GROUND_SEARCH; dz <= GROUND_SEARCH; dz++) {
                double flat = Math.hypot(dx, dz);
                if (flat > GROUND_SEARCH) {
                    continue;
                }
                for (int dy = -GROUND_CLIMB; dy <= GROUND_CLIMB; dy++) {
                    double gap = flat + Math.abs(dy);
                    int x = cx + dx;
                    int y = cy + dy;
                    int z = cz + dz;
                    if (gap < bestGap && !skip.skip(x, y, z) && groundFit(cells, x, y, z, fx, fz) && !wayCrossesLava(cells, ux, uy, uz, x, y, z)) {
                        bestGap = gap;
                        best = new int[]{x, y, z};
                    }
                }
            }
        }
        return best;
    }

    // the floor first: most of the search box is rock or air and never gets as far as the slow questions
    public static boolean groundFit(Cells cells, int x, int y, int z, double fx, double fz) {
        return cells.at(x, y - 1, z) == Cell.SOLID && !lavaDeepNear(cells, x + 0.5, y, z + 0.5, GROUND_CLEAR) && stepFit(cells, x, y, z, fx, fz);
    }

    // the far bank of a channel is close as the crow flies and a lake away on foot. lineHitsLava stops one under the feet, this
    // goes all the way down the open column like lavaBelow does
    static boolean wayCrossesLava(Cells cells, double ux, double uy, double uz, int x, int y, int z) {
        double dx = x + 0.5 - ux;
        double dz = z + 0.5 - uz;
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) / STEP));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            if (lavaBelow(cells, (int) Math.floor(ux + dx * t), (int) Math.floor(uy + (y - uy) * t), (int) Math.floor(uz + dz * t))) {
                return true;
            }
        }
        return false;
    }

    // safeStep with no foe: a standing-still spot that is on a rim by the same edge test. null when we are fine or nothing
    // next door is better. every neighbour is judged with itself as the "foe" (standable does not ask the foe's place). with
    // SafeStand on the first step of the walk to the nearest standable cell instead, {dx, dz, dy} (walkOff)
    public static int[] edgeStep(Cells cells, double ux, double uy, double uz) {
        if (SafeStand.on()) {
            return walkOff(cells, ux, uy, uz, Double.NaN, Double.NaN, false);
        }
        if (!edgeNear(cells, ux, uy, uz)) {
            return null;
        }
        int cx = (int) Math.floor(ux);
        int cy = (int) Math.floor(uy);
        int cz = (int) Math.floor(uz);
        int[] best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                if ((dx == 0 && dz == 0) || !standable(cells, x, cy, z, x + 0.5, z + 0.5)) {
                    continue;
                }
                double score = Math.hypot(x + 0.5 - ux, z + 0.5 - uz) + (lavaNear(cells, x + 0.5, cy, z + 0.5, NEAR) ? 100 : 0);
                if (score < bestScore) {
                    bestScore = score;
                    best = new int[]{dx, dz};
                }
            }
        }
        return best;
    }

    // ---- the walk off a rim, with SafeStand on: every neighbour of a rim cell is still within a knock (2.5) of the drop, so a
    // step of one cell is no way off it. the walk goes out up to WALK_STEPS steps (to a side, the same level or one up or
    // down) over cells with floor and room, never the foe's own, to the nearest standable cell

    static final int WALK_STEPS = 4;
    // how far round a goal the nearest drop is looked for, to choose between goals equally near
    static final int GAP_RADIUS = 3;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    // sin 22.5: of eight ways round, the one a direction is nearest
    private static final double OCTANT = 0.3827;

    // the first step of the walk from (ux, uy, uz) to the nearest standable cell, {dx, dz, dy}: null when our own cell is
    // standable, when there is none within WALK_STEPS, or when the feet are not in an open cell (a slab, soul sand: the cells
    // are a block off there). of goals equally near, one with a wall at its back away from the foe wins (foe: a knock into a
    // wall is no knock), then the one farthest from the nearest drop, then the first found
    static int[] walkOff(Cells cells, double ux, double uy, double uz, double fx, double fz, boolean foe) {
        int sx = (int) Math.floor(ux);
        int sy = (int) Math.floor(uy);
        int sz = (int) Math.floor(uz);
        if (cells.at(sx, sy, sz) != Cell.OPEN || standable(cells, sx, sy, sz, fx, fz)) {
            return null;
        }
        // {x, y, z, steps, and the first step's dx, dz, dy}
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        queue.add(new int[]{sx, sy, sz, 0, 0, 0, 0});
        seen.add(BlazeCover.key(sx, sy, sz));
        List<int[]> goals = new ArrayList<>();
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            if (!goals.isEmpty() && c[3] > goals.get(0)[3]) break;
            if (c[3] > 0 && standable(cells, c[0], c[1], c[2], fx, fz)) {
                goals.add(c);
                continue;
            }
            if (c[3] >= WALK_STEPS) continue;
            for (int[] side : SIDES) {
                int nx = c[0] + side[0];
                int nz = c[2] + side[1];
                if (foe && Math.hypot(nx + 0.5 - fx, nz + 0.5 - fz) < 1.0) continue;
                // (one height per side: the first that fits is the step)
                for (int dy = 1; dy >= -1; dy--) {
                    if (!stepOn(cells, c[0], c[1], c[2], nx, c[1] + dy, nz)) continue;
                    if (seen.add(BlazeCover.key(nx, c[1] + dy, nz))) {
                        boolean first = c[3] == 0;
                        queue.add(new int[]{nx, c[1] + dy, nz, c[3] + 1, first ? side[0] : c[4], first ? side[1] : c[5], first ? dy : c[6]});
                    }
                    break;
                }
            }
        }
        int[] best = null;
        boolean bestWall = false;
        double bestGap = -1;
        for (int[] g : goals) {
            boolean wall = foe && wallBehind(cells, g[0], g[1], g[2], fx, fz);
            double gap = SafeStand.dropGap(cells, g[0], g[1], g[2], GAP_RADIUS);
            if (best == null || (wall && !bestWall) || (wall == bestWall && gap > bestGap)) {
                best = g;
                bestWall = wall;
                bestGap = gap;
            }
        }
        return best == null ? null : new int[]{best[4], best[5], best[6]};
    }

    // a step from (x, y, z) to the cell beside it at ny (one up, level or one down) the body can take and stand in: floor
    // under it (never a cell the box would fall from), room for the body, and the room on the way (over us going up, over
    // it going down)
    public static boolean stepOn(Cells cells, int x, int y, int z, int nx, int ny, int nz) {
        if (cells.at(nx, ny - 1, nz) != Cell.SOLID || cells.at(nx, ny, nz) != Cell.OPEN || cells.at(nx, ny + 1, nz) != Cell.OPEN) {
            return false;
        }
        if (ny > y) return cells.at(x, y + 2, z) == Cell.OPEN;
        if (ny < y) return cells.at(nx, y + 1, nz) == Cell.OPEN;
        return true;
    }

    // a block at feet or head height on the cell's far side from the foe, of eight ways round
    static boolean wallBehind(Cells cells, int x, int y, int z, double fx, double fz) {
        double dx = x + 0.5 - fx;
        double dz = z + 0.5 - fz;
        double len = Math.hypot(dx, dz);
        if (len < 0.05) return false;
        int bx = x + (dx / len > OCTANT ? 1 : dx / len < -OCTANT ? -1 : 0);
        int bz = z + (dz / len > OCTANT ? 1 : dz / len < -OCTANT ? -1 : 0);
        return cells.at(bx, y, bz) == Cell.SOLID || cells.at(bx, y + 1, bz) == Cell.SOLID;
    }

    // the keys to press to lean toward the foe, from where the head points. no look added: whatever the yaw is, the keys
    // are picked to walk at the foe from there. yaw is minecraft's (0 = south, +z), dx/dz is us to the foe
    public record Keys(boolean forward, boolean back, boolean left, boolean right) {
        public static final Keys NONE = new Keys(false, false, false, false);

        public boolean any() {
            return forward || back || left || right;
        }
    }

    public static Keys keysToward(float yawDegrees, double dx, double dz) {
        double len = Math.hypot(dx, dz);
        if (len < 0.05) {
            return Keys.NONE;
        }
        double yaw = Math.toRadians(yawDegrees);
        double fwd = (dx * -Math.sin(yaw) + dz * Math.cos(yaw)) / len;
        double rgt = (dx * -Math.cos(yaw) + dz * -Math.sin(yaw)) / len;
        // sin(22.5): eight directions, a key is down when the foe is more than that far off the other axis
        double edge = 0.3827;
        return new Keys(fwd > edge, fwd < -edge, rgt < -edge, rgt > edge);
    }

    // the whole hold call. nether only, and only with no path: a running movement wipes the keys every tick, so a knock that
    // comes mid-path is the landing cancel's job. on the ground it is standing with an unsafe back, in the air a fresh mob hit
    // with an unsafe back. never when the cell ahead is itself bad
    public static boolean hold(boolean nether, boolean onGround, boolean freshHit, boolean pathLive, boolean backUnsafe, boolean aheadUnsafe) {
        if (!nether || aheadUnsafe || pathLive || !backUnsafe) {
            return false;
        }
        return onGround || freshHit;
    }

    // landed after a hit that came with a path: the executor would walk the old dest across whatever lava the knock put
    // between us, so throw the path away when we are off it and lava is close. the replan is next tick
    public static boolean cancelOnLanding(boolean nether, boolean armed, boolean onGround, boolean feetInValid, boolean lavaClose) {
        return nether && armed && onGround && !feetInValid && lavaClose;
    }

    public static boolean lavaClose(Cells cells, double x, double y, double z) {
        return lavaNear(cells, x, y, z, LANDING_RADIUS);
    }
}
