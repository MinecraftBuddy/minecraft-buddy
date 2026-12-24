package adris.altoclef.util.helpers;

// (the buddy's fork, Tuning run_sprint_swim, 24 Dec 2026, on) a run afloat with a shore to go to sprint-swims there by hand, under
// the surface. Baritone's way swims 2 blocks a second: 14 blocks took seven seconds and four tridents in the back
// (realfort-drietand.B run 5). a dash is one straight lane of open water; near the shore it comes up and out with the jump held,
// for with the eyes under water no path of Baritone's starts. pure: ShoreSwim looks and holds the keys
public final class ShoreDash {
    public enum Do { NONE, SWIM, OUT }

    // nearer than this the walk's own way is as quick (the eyes have to go under first), farther the lane is not looked at
    public static final double NEAR = 6, FAR = 40;
    // up and out from here on, and for this long at most
    public static final double SHORE = 3;
    public static final int OUT_TICKS = 40;
    // no block nearer in this long: over, and no more in this run
    public static final int STUCK_TICKS = 40;
    // a sprint needs more than this much food; out for air below this
    public static final int FOOD = 6, AIR = 60;

    private final double reach;
    private Do doing = Do.NONE;
    private boolean spent;
    private long since, nearAt;
    private double best;

    public ShoreDash() {
        this(FAR);
    }

    // a dash of this many blocks at most
    public ShoreDash(double reach) {
        this.reach = reach;
    }

    public static boolean on() {
        return Tuning.get("run_sprint_swim", 0) > 0;
    }

    public Do doing() {
        return doing;
    }

    // once a tick of the run. toShore: it goes for a shore, off away over the level; lane: open water two deep all the way but the last
    // SHORE blocks, asked for a start and while it swims
    public Do tick(long now, boolean toShore, boolean inWater, boolean onGround, double off, int food, int air, java.util.function.BooleanSupplier lane) {
        if (!toShore || spent && doing == Do.NONE) return doing = Do.NONE;
        switch (doing) {
            case NONE -> {
                if (inWater && !onGround && off >= NEAR && off <= reach && food > FOOD && air > AIR && lane.getAsBoolean()) {
                    doing = Do.SWIM;
                    since = nearAt = now;
                    best = off;
                }
            }
            case SWIM -> {
                if (off < best - 1) {
                    best = off;
                    nearAt = now;
                }
                boolean stuck = now - nearAt > STUCK_TICKS;
                if (stuck) spent = true;
                if (!inWater && onGround) doing = Do.NONE;
                else if (off <= SHORE || stuck || food <= FOOD || air <= AIR || !lane.getAsBoolean()) {
                    doing = Do.OUT;
                    since = now;
                }
            }
            case OUT -> {
                if (onGround || now - since > OUT_TICKS) {
                    if (!onGround) spent = true;
                    doing = Do.NONE;
                }
            }
        }
        return doing;
    }

    public void stop() {
        doing = Do.NONE;
    }

    // another shore: one spent on the last may dash again
    public void fresh() {
        spent = false;
    }
}
