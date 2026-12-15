package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.CombatCommit.Foe;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// (Tuning pack_run_early, a fix of 3 Dec 2026, on) a pack of wither skeletons is run from before it is in reach. The run
// from two or more began at CombatCommit.WITHER_START_RANGE (4), about 0.6 s before their reach of 1.48: in the anchor deaths
// the pack closed from 7-13 blocks while the buddy stood, two or three blows and the Wither effect landed before the sprint,
// and the sprint (5.6 blocks a second against their 4.0) then opened 9-14 blocks. While the rule holds the run starts at RANGE:
//   - PACK or more wither skeletons on the buddy's floor within RANGE with a line to it
//   - the nearest of them came CLOSING blocks or more closer by its own feet over the last WINDOW ticks (measured from where
//     the buddy stands now, so a pack the buddy walks past across a fence or on a parallel bridge does not count)
// A lone wither skeleton keeps its fight at 4. Pure: the brain hands in the facts, the machine asks
public final class PackRunEarly {

    public static final String SWITCH = "pack_run_early";
    // the nearest of the pack this close starts the run
    public static final double RANGE = 8;
    public static final int PACK = 2;
    // on our floor: the pack rule's height (CombatCommit.witherNear)
    public static final double FLOOR = 4;
    // closing: this many blocks nearer over WINDOW ticks (a chasing wither skeleton covers about 4 in a second)
    public static final double CLOSING = 1.5;
    public static final int WINDOW = 20;
    // (lines only) the gap the run's line reports on
    public static final double GAP = 6;

    // what the brain saw this tick: how many count, the nearest of them, and how much it closed
    public record Pack(int withers, int nearestId, double nearest, double closing) {
    }

    private PackRunEarly() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // a wither skeleton that counts toward the pack: within RANGE, on our floor (dy: its height over us), with a line to us
    public static boolean counts(double distance, double dy, boolean sight) {
        return distance <= RANGE && Math.abs(dy) <= FLOOR && sight;
    }

    // how much closer it came by its own feet: its distance to where we stand now from where it stood then, less from where it
    // stands now. 0 for no earlier sighting
    public static double closing(double[] then, double x, double y, double z, double px, double py, double pz) {
        if (then == null) return 0;
        return dist(then[0], then[1], then[2], px, py, pz) - dist(x, y, z, px, py, pz);
    }

    // the run starts now
    public static boolean early(boolean on, int withers, double nearest, double closing) {
        return on && withers >= PACK && nearest <= RANGE && closing >= CLOSING;
    }

    private static double dist(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = ax - bx, dy = ay - by, dz = az - bz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // where each wither skeleton stood over the last WINDOW ticks
    public static final class Track {
        private final Map<Integer, ArrayDeque<double[]>> seen = new HashMap<>();

        public void note(int id, long now, double x, double y, double z) {
            ArrayDeque<double[]> q = seen.computeIfAbsent(id, k -> new ArrayDeque<>());
            // (the clock went back: a new world or lag, the old sightings mean nothing)
            if (!q.isEmpty() && q.peekLast()[0] > now) q.clear();
            q.addLast(new double[]{now, x, y, z});
            while (q.peekFirst()[0] < now - WINDOW) q.removeFirst();
        }

        // where it stood the earliest tick of the window, as {x, y, z}; null for never seen in it
        public double[] then(int id, long now) {
            ArrayDeque<double[]> q = seen.get(id);
            if (q == null) return null;
            for (double[] s : q) {
                if (s[0] >= now - WINDOW && s[0] <= now) return new double[]{s[1], s[2], s[3]};
            }
            return null;
        }

        // the ones not seen this window go
        public void prune(long now) {
            for (Iterator<ArrayDeque<double[]>> it = seen.values().iterator(); it.hasNext(); ) {
                ArrayDeque<double[]> q = it.next();
                if (q.isEmpty() || q.peekLast()[0] < now - WINDOW || q.peekLast()[0] > now) it.remove();
            }
        }

        public void clear() {
            seen.clear();
        }
    }

    // (lines only) one pack run, measured so a script can count: the nearest wither skeleton at the start, the closest it came,
    // its blows (each hit of a wither skeleton that landed after the start), and when the gap was GAP again after its last time
    // under it. one line when the run is over
    public static final class GapWatch {
        private long start = -1;
        private double from;
        private double closest;
        private int blows;
        // the last tick the gap was under GAP, -1 for never
        private long underAt = -1;
        private final Map<Integer, Long> counted = new HashMap<>();

        public boolean on() {
            return start >= 0;
        }

        public void start(long now, double nearest) {
            start = now;
            from = nearest;
            closest = nearest;
            blows = 0;
            underAt = nearest < GAP ? now : -1;
            counted.clear();
        }

        // a tick of the run: the wither skeletons among the foes
        public void tick(long now, List<Foe> foes) {
            if (start < 0) return;
            double nearest = Double.POSITIVE_INFINITY;
            for (Foe foe : foes) {
                if (!foe.wither()) continue;
                nearest = Math.min(nearest, foe.distance());
                if (!foe.hitUs()) continue;
                long at = now - foe.sinceHit();
                Long was = counted.get(foe.id());
                if (at < start || (was != null && at <= was)) continue;
                counted.put(foe.id(), at);
                blows++;
            }
            closest = Math.min(closest, nearest);
            if (nearest < GAP) underAt = now;
        }

        // the run is over: the line, and the watch off
        public String end(long now) {
            if (start < 0) return null;
            String how;
            if (underAt < 0) {
                how = String.format(Locale.ROOT, "never under %.0f", GAP);
            } else if (underAt >= now - 1) {
                how = "caught";
            } else {
                how = String.format(Locale.ROOT, "gap %.0f after %.1f s", GAP, (underAt + 1 - start) / 20.0);
            }
            String line = String.format(Locale.ROOT, "pack run gap: start %.1f, closest %.1f, blows %d, %s, run %.1f s", from,
                    closest, blows, how, (now - start) / 20.0);
            start = -1;
            counted.clear();
            return line;
        }
    }
}
