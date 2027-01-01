package adris.altoclef.util.helpers;

// (Tuning ghast_stay_bow, 1 Jan 2027, on) a stay in a ghast's sight, with no cell out of it, was spent behind the shield till the ghast
// drifted off: 202 minutes in five days with the ghast within 40 blocks. after SEEN ticks of it the ghast is shot from the cell stood in,
// with a lead for its drift (Lead): ARROWS or BOUT ticks, a rest, BOUTS at most, and no second one when the first did not hit. pure
public final class StayBow {

    static final long SEEN = 60;
    // the sight of it broken this long is a new stay
    static final long GAP = 5;
    // lost from sight for less than this with the bow drawn: the draw is held
    static final long HOLD_DRAW = 20;
    public static final double RANGE = 40;
    public static final float MIN_HP = 12;
    // more than this many in the bag: the blazes' share stays
    public static final int ARROWS_KEPT = 16;
    static final int ARROWS = 4;
    static final long BOUT = 200;
    static final long REST = 600;
    static final int BOUTS = 2;

    private int id = -1;
    private long from, seenAt;
    private int bouts;
    private boolean missed;
    private long begunAt = -1, endedAt = Long.MIN_VALUE;
    private float hpAtBegin;

    public static boolean on() {
        return Tuning.get("ghast_stay_bow", 0) > 0;
    }

    // this ghast sees the buddy in its stay, this tick: true when a bout may begin
    public boolean seen(int ghast, long now) {
        if (ghast != id) {
            id = ghast;
            from = now;
            bouts = 0;
            missed = false;
            endedAt = Long.MIN_VALUE;
        } else if (now < seenAt || now - seenAt > GAP) {
            from = now;
        }
        seenAt = now;
        return begunAt < 0 && !missed && bouts < BOUTS && now - from >= SEEN && (endedAt == Long.MIN_VALUE || now - endedAt >= REST);
    }

    public void begin(long now, float ghastHp) {
        begunAt = now;
        hpAtBegin = ghastHp;
        bouts++;
    }

    public boolean under() {
        return begunAt >= 0;
    }

    // why the bout is over, null while it goes on
    public String over(boolean dead, int shots, long now, float hp, double off, boolean floor) {
        if (dead) return "the ghast dead";
        if (!floor) return "the floor is going";
        if (hp < MIN_HP) return "hurt";
        if (off > RANGE + 4) return "too far off";
        if (now - seenAt > HOLD_DRAW) return "out of its sight";
        if (shots >= ARROWS) return ARROWS + " arrows shot";
        return now - begunAt > BOUT || now < begunAt ? "its time is up" : null;
    }

    public long lasted(long now) {
        return now - begunAt;
    }

    // the bout ends: with arrows shot and none that hit there is no second one. the hp it lost
    public float end(long now, int shots, float ghastHp) {
        float lost = hpAtBegin - ghastHp;
        if (shots > 0 && lost <= 0) missed = true;
        begunAt = -1;
        if (shots > 0) {
            endedAt = now;
        } else {
            // (broken off before an arrow, the ghast drifted behind something: no bout, its sight is counted anew)
            bouts--;
            from = now;
        }
        return lost;
    }

    // how a mob drifts, by where it was over the last ticks: the client's own motion for it is not to be relied on
    public static final class Lead {
        static final int OVER = 5;
        // the arrow leaves on the server's next tick, and what is seen here is behind by about as much
        static final double LATE = 2;
        private final double[][] at = new double[OVER + 1][];
        private final long[] when = new long[OVER + 1];
        private int n;

        public void note(long now, double x, double y, double z) {
            if (n > 0) {
                int last = (n - 1) % at.length;
                if (now == when[last]) return;
                if (now < when[last] || now - when[last] > 3) n = 0;
            }
            at[n % at.length] = new double[]{x, y, z};
            when[n % at.length] = now;
            n++;
        }

        // how far it will have gone when an arrow with this flight gets there; none before OVER ticks of it
        public double[] ahead(double flight) {
            if (n <= OVER) return new double[3];
            int last = (n - 1) % at.length, first = n % at.length;
            double t = when[last] - when[first], k = (flight + LATE) / t;
            return new double[]{(at[last][0] - at[first][0]) * k, (at[last][1] - at[first][1]) * k, (at[last][2] - at[first][2]) * k};
        }
    }
}
