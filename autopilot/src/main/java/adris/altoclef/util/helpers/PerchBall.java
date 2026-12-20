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
// - perch_carry (a fault fix of 20 Dec 2026, on): the stand is the block that carries the body. a ball's push left the buddy with
//   0.21 of its body on the bridge's last block and its middle over air, the column under the middle has no floor, so the same
//   stand was none any more: the next ball went to the shield, and its push threw the buddy 33 blocks down (realfort-t2j r48, a2)
// - perch_zp_line (a fault fix of 20 Dec 2026, on; the critic's change of that night): on such a stand only a zombified piglin
//   close by and in the ball's way back keeps the punch from it. the rules for one anywhere along 48 blocks of that way
//   (ghast_punch_zp_guard) and for one within 6 (ghast_punch_zp_near) count on the shield, which does not go up here, so nothing
//   met the ball: 10 of the 16 left so on such a stand hit, against 9 of the 40 punched, and one let a ball take the bridge's
//   block and the buddy with it for a piglin 48 blocks off (realfort-doorren.A r3, a2). what angers a pack is the ball's blast,
//   2 blocks wide (ServerExplosion), not the piglin's distance from the buddy
// - perch_ball_no_bite (a fault fix of 20 Dec 2026, on): a meal or a drink lets go for a ball that comes at such a stand, and none
//   begins. elsewhere the shield's call ends the bite (BiteRules.shieldMayStart), here no shield goes up, so the bite kept the
//   hands and the ball met nothing: a drink begun on the buddy's own bridge with a ghast 44 off, thrown off it, 14 hp of fall
//   (realfort-brugbal-proef r5, a2). a drink for a burn or in lava goes on, the mob defense stands down for it (FireDrink)
// - perch_ball_turn (a fault fix of 20 Dec 2026, on): on such a stand the head starts for the ball as early as its turn needs. it
//   began at 12 blocks, about 6 ticks before the punch is due, and a turn of 100 degrees takes 8: the punch went out at 2.5 and
//   3.0, the server's ball already there, and the blast took the netherrack from under the feet (realfort-brugbal2-proef r3,
//   13 hp of fall; three more falls in five days began a turn of 100 degrees or more 6 to 10 ticks before the hit). of the
//   balls punched from 3.5 blocks on 3% still hurt, of those at 2.5 to 3.5 29%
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

    public static boolean carryOn() {
        return Tuning.get("perch_carry", 0) > 0;
    }

    public static boolean zpLineOn() {
        return punchOn() && Tuning.get("perch_zp_line", 0) > 0;
    }

    public static boolean noBiteOn() {
        return punchOn() && Tuning.get("perch_ball_no_bite", 0) > 0;
    }

    // whether the hands are kept free for the nearest ball coming at us, gap blocks off: from watch on, about 16 ticks out
    public static boolean keepsHandFree(boolean on, boolean perch, double gap, double watch) {
        return on && perch && gap <= watch;
    }

    public static boolean turnOn() {
        return punchOn() && Tuning.get("perch_ball_turn", 0) > 0;
    }

    // a ball's highest speed, blocks a tick: 0.1 added and 0.95 kept each tick (AbstractHurtingProjectile)
    static final double BALL_SPEED = 1.9;
    // where the head has to be on the ghast: the punch's first tick, a ball seen at about 4
    static final double TURNED_BY = 4;

    // the ticks a turn of so many degrees takes the combat aim, read from the falls' frames: 105 in 8, 171 in 8, 49 in 6
    static double turnTicks(double degrees) {
        return degrees <= 10 ? 1 : 4.5 + degrees / 30;
    }

    // how far out the head goes to the ball, or its ghast, `degrees` away from the look: base, on such a stand farther out when the
    // turn needs it, max at most. a ball the head went to already (begun) keeps it, or the path would take it back on the way
    public static double aimFrom(boolean on, boolean perch, boolean begun, double degrees, double base, double max) {
        if (!on || !perch) return base;
        if (begun) return max;
        return Math.max(base, Math.min(max, TURNED_BY + BALL_SPEED * (turnTicks(degrees) + 1)));
    }

    // the way back looked along for a piglin on such a stand: this far, and this wide to each side
    public static final double ZP_LENGTH = 8;
    public static final double ZP_RADIUS = 1.5;

    // half the body's width
    private static final double HALF = 0.3;
    private static final double EPS = 1.0E-7;

    // the column that carries a body with its middle at (px, pz) and its feet in row y: the one under its middle, else the nearest
    // the body is over that has a floor within two
    public static int[] column(Cells cells, double px, int y, double pz) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        int[] best = {bx, bz};
        if (standY(cells, bx, y, bz) != Integer.MIN_VALUE) return best;
        double bestD = Double.MAX_VALUE;
        for (int x = (int) Math.floor(px - HALF); x <= (int) Math.floor(px + HALF - EPS); x++) {
            for (int z = (int) Math.floor(pz - HALF); z <= (int) Math.floor(pz + HALF - EPS); z++) {
                double d = Math.hypot(x + 0.5 - px, z + 0.5 - pz);
                if (d < bestD && standY(cells, x, y, z) != Integer.MIN_VALUE) {
                    bestD = d;
                    best = new int[]{x, z};
                }
            }
        }
        return best;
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
