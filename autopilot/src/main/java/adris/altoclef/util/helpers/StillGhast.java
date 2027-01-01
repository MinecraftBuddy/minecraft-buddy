package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;

// (Tuning ghast_still_bow, 1 Jan 2027, on) a ghast that never moves (wedged in a fortress, hemmed in by netherrack) is never out of the
// way: the shelter waits for it to drift off, lets go, and takes the same cover from the same ghast again, 13 and 16 minutes of two runs.
// the third take from a ghast that has stayed put is answered with the bow, from ground with no drop by it: ARROWS arrows or BOUT_TICKS,
// once per ghast, then the shelter as before. by where it is and not by its id: out of view and back it is another entity. pure
public final class StillGhast {

    static final int TAKES = 3;
    // it stayed put: never this far from where the row's first take saw it
    static final double MOVED = 2;
    // the next take of a row comes within this
    static final long ROW = 6000;
    public static final double RANGE = 40;
    public static final int ARROWS = 4;
    public static final int BOUT_TICKS = 200;
    public static final int WALK_TICKS = 200;
    // how far round the cover the stand for the bow is looked for
    public static final int STAND_RADIUS = 6;
    public static final int STAND_UP = 2;
    // no bow under this health
    public static final float MIN_HP = 12;

    private double x, y, z;
    private int takes;
    private long last;
    private final List<double[]> tried = new ArrayList<>();

    public static boolean on() {
        return Tuning.get("ghast_still_bow", 0) > 0;
    }

    // a shelter taken from the ghast at this spot: true when it is the bow's turn
    public boolean take(double gx, double gy, double gz, long now) {
        if (takes > 0 && now >= last && now - last <= ROW && near(new double[]{x, y, z}, gx, gy, gz)) {
            takes++;
        } else {
            takes = 1;
            x = gx;
            y = gy;
            z = gz;
        }
        last = now;
        if (takes < TAKES) return false;
        for (double[] t : tried) if (near(t, gx, gy, gz)) return false;
        return true;
    }

    public int takes() {
        return takes;
    }

    // it had its bout (or no stand was found for one)
    public void tried(double gx, double gy, double gz) {
        if (tried.size() >= 16) tried.remove(0);
        tried.add(new double[]{gx, gy, gz});
    }

    private static boolean near(double[] a, double gx, double gy, double gz) {
        double dx = a[0] - gx, dy = a[1] - gy, dz = a[2] - gz;
        return dx * dx + dy * dy + dz * dz <= MOVED * MOVED;
    }

    // why the bout is over, null while it goes on. since: when it began to walk, at: when it stood there (negative for not yet)
    public static String over(boolean dead, int shots, long since, long at, long now, float hp) {
        if (dead) return "the ghast dead";
        if (hp < MIN_HP) return "hurt";
        if (at < 0) return now - since > WALK_TICKS || now < since ? "the stand not reached" : null;
        if (shots >= ARROWS) return ARROWS + " arrows shot";
        return now - at > BOUT_TICKS || now < at ? "its time is up" : null;
    }
}
