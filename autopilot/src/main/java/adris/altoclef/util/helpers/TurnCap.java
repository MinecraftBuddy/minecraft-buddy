package adris.altoclef.util.helpers;

// (Tuning turn_cap, degrees a tick, 0 off, 60 by default; a fix of 16 Dec 2026, steering 243) a turn of the head at a hand's pace. Baritone's
// look put the whole turn into one tick: a bridge's place on the face behind the feet came the tick after a turn of 156-180
// degrees, and Vulcan's Scaffold I flagged it 210 times since 24 Nov (98 of them at 29 spots where Baritone's path repeats,
// across lanes and both servers). A player turns round over a few ticks. So a turn of Baritone's own look (LookBehavior's
// updateTarget, its movements and processes) from what the server last heard goes at most `max` degrees a tick, along the
// straight line in yaw and pitch; a turn within it is unchanged. Those callers ask again each tick and click only once the
// crosshair is there. AltoClef's LookHelper keeps the whole turn (its callers act on the look in the same tick: the bucket
// clutch clicks right after its look), and so do flight, a fall and the fighters' aim.
public final class TurnCap {
    public static final String SWITCH = "turn_cap";

    private TurnCap() {
    }

    // degrees a tick, 0 for no cap
    public static double max() {
        return Tuning.get(SWITCH, 0);
    }

    // a walk's look (no block to click) with the feet off the ground is not capped: MovementDescend brakes past the middle by
    // turning round with W held, and over three ticks of 60 degrees W pushed sideways instead, so a step down on the buddy's
    // own one-wide stair ended past its edge, 50 blocks over the ground (zat-proef run 6, 17 Dec 2026)
    public static boolean free(boolean onGround, boolean blockInteract) {
        return !onGround && !blockInteract;
    }

    // the step toward (toYaw, toPitch) from (fromYaw, fromPitch): the target itself when both parts are within max (or max is 0),
    // else along the straight line with the larger part at max. The yaw goes the short way round
    public static float[] step(float fromYaw, float fromPitch, float toYaw, float toPitch, double max) {
        if (max <= 0) {
            return new float[]{toYaw, toPitch};
        }
        double dy = wrap(toYaw - fromYaw);
        double dp = toPitch - fromPitch;
        double big = Math.max(Math.abs(dy), Math.abs(dp));
        if (big <= max) {
            return new float[]{toYaw, toPitch};
        }
        double k = max / big;
        return new float[]{(float) (fromYaw + dy * k), (float) (fromPitch + dp * k)};
    }

    // degrees into [-180, 180)
    static double wrap(double d) {
        double w = d % 360.0;
        if (w >= 180.0) w -= 360.0;
        if (w < -180.0) w += 360.0;
        return w;
    }
}
