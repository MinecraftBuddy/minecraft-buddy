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

    // a walk's look, with no block to click, is not capped: Baritone walks and brakes with W along the look, so over the ticks of a
    // capped turn W pushed the wrong way. Two falls in one evening at a fortress's one-wide bridge (17 Dec 2026): a step down
    // steered back in the air, and a turn round at the tip of an unfinished bridge, the body 0.01 past the edge. Scaffold I,
    // what the cap is for, is about the look before a place, which is still capped
    public static boolean free(boolean blockInteract) {
        return !blockInteract;
    }

    // (Tuning turn_cap_walk_hold, a fix of 19 Dec 2026, on) a movement that walks while it digs sets a look that clicks, which is capped,
    // and W with it: for the ticks of the turn W went along the old look. At a fortress on 19 Dec, the feet 0.08 past the edge of
    // their own bridge, W pushed the body out for two ticks before the look was round, a fall of 37 blocks. So on the ground the walk keys wait while the look is more than WALK_OFF degrees from where it goes, two
    // ticks at most for a turn right round. Not while sneaking (a sneak does not walk off) and not in the air
    public static final String WALK_HOLD = "turn_cap_walk_hold";
    public static final double WALK_OFF = 30;

    public static boolean holdsWalk(boolean on, boolean blockInteract, boolean ground, boolean sneak, float yawNow, float yawTo) {
        return on && !free(blockInteract) && ground && !sneak && Math.abs(wrap(yawTo - yawNow)) > WALK_OFF;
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

    // (Tuning turn_short_way, a fix of 30 Dec 2026, on) a look set as a compass yaw (0 to 360) on a head that had gone round twice turned it
    // back round in one tick: from 720 to 180, a turn and a half. No mouse does that, and Vulcan then went on with the old yaw:
    // the walk after it kept its look exactly, so no further turn was sent, and Sprint A flagged it 20 times as a sprint backwards
    // (half of that check's flags since November stand at such an exact half turn). So a yaw is set as the same heading nearest
    // the head's own yaw
    public static final String SHORT_WAY = "turn_short_way";

    public static float near(float from, float to) {
        return Tuning.get(SHORT_WAY, 0) > 0 ? shortWay(from, to) : to;
    }

    // the heading `to` as the yaw nearest `from`; `to` itself when it is within half a turn already
    static float shortWay(float from, float to) {
        float d = to - from;
        return d >= -180f && d <= 180f ? to : (float) (from + wrap(d));
    }

    // degrees into [-180, 180)
    static double wrap(double d) {
        double w = d % 360.0;
        if (w >= 180.0) w -= 360.0;
        if (w < -180.0) w += 360.0;
        return w;
    }
}
