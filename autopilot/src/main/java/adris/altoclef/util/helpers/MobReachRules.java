package adris.altoclef.util.helpers;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

// the pure half of "can this mob actually get to us". no world, no entities, just numbers and a Terrain, so it can be
// tested without booting minecraft. MobReachability feeds it real data.
public final class MobReachRules {

    // a mob is 0.6 wide and walks up 0.6 high steps. anything lower than that is a speed bump, not a wall
    public static final double STEP_HEIGHT = 0.6;

    // "more than 3 blocks up or down while basically on top of us". past that a zombie is not getting there by walking
    public static final double VERTICAL_GAP = 3;
    public static final double VERTICAL_GAP_HORIZONTAL_RANGE = 4;
    // (Tuning cube_vertical_reach, a fix of 20 Nov 2026, on) a big magma cube jumps about 4.1 up (0.42 + 0.1 x size, MagmaCube):
    // "it can't reach us (vertical_gap)" at 3.5 below was wrong, and it bit a digging buddy from 20 hp to 4 in 9 s (heel-87-mc1 r3)
    public static final double CUBE_VERTICAL_GAP = 4.5;

    // no closer by a block over two seconds means it is stuck on something
    public static final double STALL_PROGRESS = 1;
    public static final long STALL_TICKS = 40;
    // a mob this close is arriving, not stuck. the tracker only watches the gap, and our own dodging and backing off keep
    // the gap from closing, so the zombie right behind us used to read as stalled and get dropped from the threat count
    public static final double STALL_EXEMPT_RANGE = CombatRules.CONTACT_RANGE;
    // and while we are running (the low hp latch, or a danger run installed) anything this close is the thing we are running
    // from: a mob that keeps pace with us never gets a block closer, which is all a stall is
    public static final double FLEEING_STALL_RANGE = CombatRules.LOW_HP_RANGE;

    private MobReachRules() {
    }

    public enum Verdict {
        REACHABLE, ENCLOSED, VERTICAL_GAP, STALLED;

        public boolean reachable() {
            return this == REACHABLE;
        }
    }

    public interface Terrain {
        // collision tall enough that a mob at this height has to go around (taller than a step). doors, trapdoors, fence
        // gates and fluids say false here, zombies break doors and swim
        boolean wall(int x, int y, int z);

        // any collision at all, same exclusions. what a mob's head and body bonk into
        boolean solid(int x, int y, int z);
    }

    // standing at feet block (x, y, z): ceiling over the head and all four sides closed. a mob needs 2 blocks of clearance
    // so a side counts as closed if either the feet cell or the head cell is blocked, a 1 high gap lets nobody through
    public static boolean isEnclosed(Terrain t, int x, int y, int z) {
        if (!t.solid(x, y + 2, z)) return false;
        return sideClosed(t, x + 1, y, z) && sideClosed(t, x - 1, y, z)
                && sideClosed(t, x, y, z + 1) && sideClosed(t, x, y, z - 1);
    }

    private static boolean sideClosed(Terrain t, int x, int y, int z) {
        return t.wall(x, y, z) || t.solid(x, y + 1, z);
    }

    /** (Tuning enclosed_small, on) The switch of the small mob's enclosure and the touch below. */
    public static boolean smallOn() {
        return Tuning.get("enclosed_small", 1) > 0;
    }

    // (enclosed_small) a mob under a block high and wide (a cave spider 0.5 by 0.7, a baby zombie, a small slime) walks
    // through a 1-high gap: for it a side is closed only with both the feet and the head cell blocked. a cave spider read
    // "it can't reach us (enclosed)" through a pillbox shut at head height and bit for 11 s unfought (realfort-mobs13 r11)
    public static boolean fitsLowGap(double height, double width) {
        return height < 1.0 && width < 1.0;
    }

    public static boolean isEnclosedSmall(Terrain t, int x, int y, int z) {
        if (!t.solid(x, y + 2, z)) return false;
        return smallSideClosed(t, x + 1, y, z) && smallSideClosed(t, x - 1, y, z)
                && smallSideClosed(t, x, y, z + 1) && smallSideClosed(t, x, y, z - 1);
    }

    private static boolean smallSideClosed(Terrain t, int x, int y, int z) {
        return t.wall(x, y, z) && t.solid(x, y + 1, z);
    }

    // (enclosed_small) a mob this near across and within 2 up or down stands in a cell beside the buddy's: no enclosure
    // keeps it out (a mob beyond a shut side stands 2 off at the least)
    public static final double TOUCH = 1.5;

    public static boolean touches(double dx, double dy, double dz) {
        return Math.hypot(dx, dz) < TOUCH && Math.abs(dy) < 2;
    }

    // a creeper inside the defuse step's trigger is never "stuck": it is the one mob that kills from standing still
    public static final double CREEPER_EXEMPT_RANGE = CreeperStep.TRIGGER;

    // how close a mob has to be to never count as stuck. running widens it, outside it the old forty ticks stand
    // (Tuning hit_keeps_reach) a melee mob that hit us within this many ticks reaches us: no stall verdict for it
    public static final long HIT_KEEPS_TICKS = 100;

    public static boolean hitKeeps(boolean ranged, long sinceHit) {
        return !ranged && sinceHit >= 0 && sinceHit <= HIT_KEEPS_TICKS;
    }

    // (Tuning lit_keeps_reach) a creeper whose fuse burned within this many ticks stood within three blocks of us with a clear
    // line (the game's SwellGoal): no stall verdict for it
    public static final long LIT_KEEPS_TICKS = 200;

    public static boolean litKeeps(long sinceLit) {
        return sinceLit >= 0 && sinceLit <= LIT_KEEPS_TICKS;
    }

    public static double stallExemptRange(boolean fleeing) {
        return stallExemptRange(fleeing, false);
    }

    public static double stallExemptRange(boolean fleeing, boolean creeper) {
        double range = fleeing ? Math.max(STALL_EXEMPT_RANGE, FLEEING_STALL_RANGE) : STALL_EXEMPT_RANGE;
        return creeper ? Math.max(range, CREEPER_EXEMPT_RANGE) : range;
    }

    // a verdict that was cached while the mob was further out stops holding once it is in the exempt range. only the
    // stalled one: a wall is still a wall at two blocks
    public static boolean verdictHolds(Verdict cached, double distance) {
        return verdictHolds(cached, distance, false);
    }

    public static boolean verdictHolds(Verdict cached, double distance, boolean fleeing) {
        return verdictHolds(cached, distance, fleeing, false);
    }

    public static boolean verdictHolds(Verdict cached, double distance, boolean fleeing, boolean creeper) {
        return cached != Verdict.STALLED || distance > stallExemptRange(fleeing, creeper);
    }

    // directly above or below us, further than a mob can climb or safely drop. spiders skip this one, they climb
    public static boolean isVerticallyOut(double dx, double dy, double dz) {
        return isVerticallyOut(dx, dy, dz, VERTICAL_GAP);
    }

    // the same with the gap the mob can climb or jump (CUBE_VERTICAL_GAP for a magma cube)
    public static boolean isVerticallyOut(double dx, double dy, double dz, double gap) {
        if (Math.abs(dy) <= gap) return false;
        return dx * dx + dz * dz <= VERTICAL_GAP_HORIZONTAL_RANGE * VERTICAL_GAP_HORIZONTAL_RANGE;
    }

    // the gap for this mob: a magma cube jumps higher than anything walks (cube_vertical_reach)
    public static double verticalGap(boolean magmaCube, boolean cubeReachOn) {
        return magmaCube && cubeReachOn ? CUBE_VERTICAL_GAP : VERTICAL_GAP;
    }

    // watches how close each mob gets over time. a mob that is trying to reach us and is still no closer two seconds later
    // is stuck on a fence or a moat or a bad idea, and we stop caring about it
    public static final class StallTracker {
        // gaps in watching this long mean the clock is meaningless (we were busy eating, the mob was out of range, ...)
        private static final long FORGET_AFTER = 20;

        private static final class Entry {
            double best;
            long since;
            long lastSeen;
        }

        private final Map<Integer, Entry> entries = new HashMap<>();

        // record a sample, returns true if this mob has been stuck for STALL_TICKS
        public boolean update(int id, double distance, long now) {
            return update(id, distance, now, false);
        }

        // fleeing: we are running from something, see FLEEING_STALL_RANGE
        public boolean update(int id, double distance, long now, boolean fleeing) {
            return update(id, distance, now, fleeing, false);
        }

        public boolean update(int id, double distance, long now, boolean fleeing, boolean creeper) {
            Entry e = entries.get(id);
            if (e == null || now - e.lastSeen > FORGET_AFTER) {
                e = new Entry();
                e.best = distance;
                e.since = now;
                entries.put(id, e);
            }
            e.lastSeen = now;
            if (distance <= stallExemptRange(fleeing, creeper)) {
                // on top of us (or on our heels while we run), so the clock starts over from here: backing off from a zombie
                // that follows is not it being stuck
                e.best = distance;
                e.since = now;
                return false;
            }
            if (distance <= e.best - STALL_PROGRESS) {
                // got closer by enough, restart the clock from here
                e.best = distance;
                e.since = now;
            } else if (distance >= e.best + STALL_PROGRESS) {
                // walking away is not stuck, it is just leaving. start over from where it is
                e.best = distance;
                e.since = now;
            }
            return now - e.since >= STALL_TICKS;
        }

        // drop entries nobody asked about lately, so ids of dead mobs do not pile up forever
        public void prune(long now) {
            Iterator<Entry> it = entries.values().iterator();
            while (it.hasNext()) {
                if (now - it.next().lastSeen > FORGET_AFTER * 5) it.remove();
            }
        }

        public void clear() {
            entries.clear();
        }

        public int size() {
            return entries.size();
        }
    }
}
