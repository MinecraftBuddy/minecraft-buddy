package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// (Tuning cube_land_guard, off: built 20 Dec 2026) a magma cube coming down on a buddy at an edge gets the raised shield before it
// lands: stand, sneak, face it, no swing, for HOLD ticks at most, then the normal rules. every range of the fight's own (the rim
// scan, the engage, the shield) is three-dimensional, so a size 4 cube jumping off a ledge 8 up stayed out of all of them until
// its blow: 22 ticks of fall seen, the first hit with the shield down, the second with it 1 tick up, off a one-wide bridge and 48
// blocks down (realfort-brug2.A r4). at an edge a cube from above hit 53 times in 333 game logs, the shield down in 92%, a fall in
// 19% (level cubes 8%)
//
// the game's code (26.3): a fully blocked blow gives no knock (LivingEntity.hurtServer), a shield blocks 5 ticks after the use
// begins (its block_delay_seconds 0.25) and by the yaw alone, so one steeply above is blocked. a cube keeps after a target it has
// at any height (TargetGoal.canContinueToUse), so it does jump down from 8 up. the client draws a mob some ticks behind: what
// counts here is where the server last sent it (InterpolationHandler.target)
public final class CubeLanding {
    // feet this much over ours: less is a hop the fight's own rules see, more lands after the hold
    public static final double UP_MIN = 2;
    public static final double UP_MAX = 14;
    public static final int HOLD = 30;
    // this many guards on one cube without a blow, and it is let be for REST ticks: one that hops beside a bridge never pins us
    public static final int TRIES = 2;
    public static final int REST = 400;

    public enum End { NONE, GONE, LANDED, PAST, TIME, CLOSED }

    // up and flat from our feet to where the server last sent it
    public record Cube(int id, int size, double up, double flat, double sentY, boolean onGround, long sinceHit) {
    }

    // the last height sent and whether the last change was down. the server sends one every few ticks, so the same height twice
    // says nothing
    private record Way(double y, boolean falling) {
    }

    private final Map<Integer, Way> ways = new HashMap<>();
    private int holding = -1;
    private long since;
    private End end = End.NONE;
    private int triedId = -1;
    private int tries;
    private long restUntil = Long.MIN_VALUE;

    // the tick the shield last held for one (the player's tickCount). a bridge mid step is never safe to cancel, so the path's pause
    // does not land there and the step kept the head on the block it was placing: the shield stood up 11 ticks, the blow came from 87
    // and 89 degrees off the look, past what a shield covers, and both went off the bridge (cubedrop, 2 of 10 drops). so the step
    // asks here and stands still with the head let go. a stamp and not a flag: nobody has to clear it
    private static int bracedAt = Integer.MIN_VALUE / 2;

    public static void brace(int tick) {
        bracedAt = tick;
    }

    // whether the bridge stands still this tick for the shield
    public static boolean braced(int tick, boolean onGround) {
        return onGround && tick >= bracedAt && tick - bracedAt <= 1;
    }

    public static boolean on() {
        return Tuning.get("cube_land_guard", 0) > 0;
    }

    // how far over the flat a cube of this size lands on us from: its hop and its body's reach
    public static double reach(int size) {
        return size >= 4 ? 5 : size >= 2 ? 3 : 2;
    }

    public static boolean comes(Cube cube, boolean falling) {
        return falling && !cube.onGround() && cube.up() >= UP_MIN && cube.up() <= UP_MAX && cube.flat() <= reach(cube.size());
    }

    // the cubes about this tick; open: the buddy may stand here for one (nothing committed, not in lava). the id the shield is
    // for, -1 for none. a guard that ended says so once in ended()
    public int step(long now, List<Cube> cubes, boolean open) {
        end = End.NONE;
        Set<Integer> seen = new HashSet<>();
        for (Cube cube : cubes) {
            seen.add(cube.id());
            Way was = ways.get(cube.id());
            if (was == null) ways.put(cube.id(), new Way(cube.sentY(), false));
            else if (cube.sentY() != was.y()) ways.put(cube.id(), new Way(cube.sentY(), cube.sentY() < was.y()));
        }
        ways.keySet().retainAll(seen);
        if (holding >= 0) {
            Cube held = null;
            for (Cube cube : cubes) if (cube.id() == holding) held = cube;
            end = over(now, held, open);
            if (end == End.NONE) return holding;
            boolean hit = held != null && held.sinceHit() <= now - since;
            tries = hit ? 0 : triedId == holding ? tries + 1 : 1;
            triedId = holding;
            if (tries >= TRIES) {
                restUntil = now + REST;
                tries = 0;
            }
            holding = -1;
            return -1;
        }
        if (!open) return -1;
        Cube best = null;
        for (Cube cube : cubes) {
            if (!comes(cube, ways.get(cube.id()).falling())) continue;
            if (cube.id() == triedId && now < restUntil) continue;
            if (best == null || cube.flat() < best.flat()) best = cube;
        }
        if (best == null) return -1;
        holding = best.id();
        since = now;
        return holding;
    }

    private End over(long now, Cube held, boolean open) {
        if (held == null) return End.GONE;
        if (!open) return End.CLOSED;
        if (held.onGround()) return End.LANDED;
        // its top under our feet: it fell past
        if (held.up() < -CubeReach.BOX * held.size()) return End.PAST;
        return now - since >= HOLD ? End.TIME : End.NONE;
    }

    public int holding() {
        return holding;
    }

    public End ended() {
        return end;
    }

    public long held(long now) {
        return now - since;
    }

    public void reset() {
        ways.clear();
        holding = -1;
        end = End.NONE;
    }
}
