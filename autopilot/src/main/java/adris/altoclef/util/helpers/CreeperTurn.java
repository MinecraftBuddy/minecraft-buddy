package adris.altoclef.util.helpers;

import baritone.behavior.look.CombatAimMath;

// the creeper step's hand sprint, the head and the keys (a fix of 8 Dec 2026). the sprint used to set the look to the heading
// in one tick, often half a turn or more, right after a swing at the mob beside us: the anti-cheat reads a big turn in the
// ticks after a hit as an aim snap (Vulcan's Aim Y, every one of 17 flags in a day's gunpowder block came that way). now the
// head turns like a hand on a mouse, at most MAX_TURN a tick and only AFTER_SWING_TURN in the ticks right after a swing, and
// the feet go the heading's way from the first tick by whichever key points there from where the head is now: back while
// the head is still turning round, a side key half way, forward with the sprint once the head is about on the heading.
// no minecraft here, CreeperStepTask feeds it angles
public final class CreeperTurn {

    // the most a tick turns, the same cap as the combat aim's (AimSmoother.MAX_YAW_STEP): a half turn in about five ticks
    public static final float MAX_TURN = 40;
    // and the most it turns in the ticks right after a swing: a hand that just clicked does not flick away
    public static final float AFTER_SWING_TURN = 8;
    public static final long AFTER_SWING_TICKS = 4;
    // a key points within this of the heading. eight keys (and pairs of them) cover the circle in steps of 45
    private static final float SECTOR = 22.5f;

    private CreeperTurn() {
    }

    // the cap for this tick, from how long ago the last swing went out (a large number when there was none)
    public static float cap(long ticksSinceSwing) {
        return ticksSinceSwing >= 0 && ticksSinceSwing < AFTER_SWING_TICKS ? AFTER_SWING_TURN : MAX_TURN;
    }

    // this tick's yaw: from yaw toward the heading's by the shorter way round, at most cap, in whole mouse pixels (quantum,
    // degrees a pixel, CombatAimMath.mouseQuantum). the result stays continuous with yaw (no wrap), as the player's own does
    public static float step(float yaw, float headingYaw, float cap, float quantum) {
        float error = CombatAimMath.wrap(headingYaw - yaw);
        float turn = Math.max(-cap, Math.min(cap, error));
        if (quantum <= 0) {
            return yaw + turn;
        }
        // whole pixels, never past the cap by the rounding
        long pixels = Math.round(turn / quantum);
        long most = (long) Math.floor(cap / quantum);
        pixels = Math.max(-most, Math.min(most, pixels));
        return yaw + (float) (pixels * (double) quantum);
    }

    // the movement keys that carry the buddy toward the heading with the head at yaw. minecraft's yaw grows turning right, so
    // a heading 90 more than the yaw is the right key's way. sprint only with forward held (vanilla sprints with forward, a
    // diagonal included)
    public record Keys(boolean forward, boolean back, boolean left, boolean right, boolean sprint) {
    }

    public static Keys keys(float yaw, float headingYaw) {
        float error = CombatAimMath.wrap(headingYaw - yaw);
        float off = Math.abs(error);
        boolean forward = off < 90 - SECTOR;
        boolean back = off > 90 + SECTOR;
        boolean side = off > SECTOR && off < 180 - SECTOR;
        boolean right = side && error > 0;
        boolean left = side && error < 0;
        return new Keys(forward, back, left, right, forward);
    }
}
