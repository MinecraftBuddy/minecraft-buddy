package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;

// (the buddy's fork, 13 Dec 2026, the critic's change of that evening) a ghast's ball on a narrow stand over the sea. the ball's
// blast pushes every body within its reach whatever the shield did (ServerExplosion: the push has no shield check), and a
// ghast aims where the target is when it shoots, with no lead (Ghast's shoot goal). so on a one-wide pillar or bridge over a
// deep drop a body that stands still for the ball is the one the blast reaches: realfort-t2d r44 stood still on its own pillar
// top with the shield up (the ball paused the path) and the blocked ball's push threw it 44 blocks down into lava.
// - perch_ball_no_stand (on): on such a stand a ghast's ball neither pauses the path nor raises the shield; the punch stays
// - perch_ball_punch (on): on such a stand a ball is punched at any distance it can be. GhastBallPlan gave a ball with no tick
//   between the punch's minimum and the arm's reach to the shield, which does not go up here, so nothing met it: over 60 hours
//   279 balls went that way and 48 burst on the buddy, against 3 of the 34 punched (17 Dec 2026). punched late a ball bursts at
//   worst where it would have
// - perch_climb_on (on): on such a stand with the path's goal close above (within CLIMB_SIDE sideways, CLIMB_CAP up) and the
//   climb left shorter than the way down to the shelter's ground, the ghast shelter lets the climb go on: r44 dug its own
//   pillar down 21 blocks in the ghast's sight, 16 under the portal, to go back to ground 55 below
public final class PerchBall {
    private PerchBall() {
    }

    // at most this many solid floor cells beside the stand's floor (of four) is a narrow stand: a pillar has none, a one-wide
    // bridge two, a corner-to-corner bridge none or one; a fortress bridge three or four
    static final int NARROW_SIDES = 2;
    // the goal close above: this far sideways at most (a pillar goes up beside the portal's frame)
    public static final int CLIMB_SIDE = 3;
    // and this far up at most: a longer climb in the ghast's sight is no shorter exposure than the shelter's way
    public static final int CLIMB_CAP = 24;

    public static boolean noStandOn() {
        return Tuning.get("perch_ball_no_stand", 0) > 0;
    }

    public static boolean punchOn() {
        return noStandOn() && Tuning.get("perch_ball_punch", 0) > 0;
    }

    // the nearest a ball is still punched: none on such a stand
    public static double punchMin(boolean perch, double min) {
        return perch ? 0 : min;
    }

    public static boolean climbOn() {
        return Tuning.get("perch_climb_on", 0) > 0;
    }

    // the stand's feet height for a body at block height y: on the ground y itself; mid-jump on a pillar the floor is one or
    // two under. Integer.MIN_VALUE: no floor within two
    public static int standY(Cells cells, int x, int y, int z) {
        for (int up = 0; up <= 2; up++) {
            if (cells.at(x, y - 1 - up, z) == Cell.SOLID) return y - up;
        }
        return Integer.MIN_VALUE;
    }

    // the floor of feet (x, y, z) has at most NARROW_SIDES solid cells beside it
    public static boolean narrow(Cells cells, int x, int y, int z) {
        int solid = 0;
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] s : sides) {
            if (cells.at(x + s[0], y - 1, z + s[1]) == Cell.SOLID) solid++;
        }
        return solid <= NARROW_SIDES;
    }

    // a narrow stand with lava under it or a drop within a knock: what the ghast shelter calls exposed, on a one-wide floor
    public static boolean perch(Cells cells, int x, int y, int z) {
        int feet = standY(cells, x, y, z);
        if (feet == Integer.MIN_VALUE) return false;
        return narrow(cells, x, feet, z) && (CliffAvoidance.overSea(cells, x, feet, z) || CliffAvoidance.dropNear(cells, x, feet, z));
    }

    // the climb goes on: the goal up (1..CLIMB_CAP) and shorter than the way down to the ground the shelter would take
    public static boolean climbShorter(int up, int feetY, int groundY) {
        return up >= 1 && up <= CLIMB_CAP && up < feetY - groundY;
    }

    // the goal's height above the feet: the lowest dy in 1..CLIMB_CAP where some cell within CLIMB_SIDE sideways is in the
    // goal; 0 for none
    public static int goalUp(java.util.function.IntPredicate inGoalAtUp) {
        for (int dy = 1; dy <= CLIMB_CAP; dy++) {
            if (inGoalAtUp.test(dy)) return dy;
        }
        return 0;
    }
}
