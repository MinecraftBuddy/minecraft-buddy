package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CreeperTurn.Keys;
import baritone.behavior.look.CombatAimMath;
import org.junit.Test;

// the creeper step's turn: never a flick, slow right after a swing, and the feet going the heading's way from the first tick
public class CreeperTurnTest {

    // the default sensitivity's pixel, about 0.15 degrees
    private static final float PX = CombatAimMath.mouseQuantum(0.5);

    @Test
    public void capIsSmallRightAfterASwing() {
        assertEquals(CreeperTurn.AFTER_SWING_TURN, CreeperTurn.cap(0), 0);
        assertEquals(CreeperTurn.AFTER_SWING_TURN, CreeperTurn.cap(CreeperTurn.AFTER_SWING_TICKS - 1), 0);
        assertEquals(CreeperTurn.MAX_TURN, CreeperTurn.cap(CreeperTurn.AFTER_SWING_TICKS), 0);
        assertEquals(CreeperTurn.MAX_TURN, CreeperTurn.cap(Long.MAX_VALUE / 2), 0);
    }

    @Test
    public void aHalfTurnTakesSeveralTicksNeverAFlick() {
        float yaw = 0;
        int ticks = 0;
        while (Math.abs(CombatAimMath.wrap(180 - yaw)) > PX && ticks < 20) {
            float next = CreeperTurn.step(yaw, 180, CreeperTurn.MAX_TURN, PX);
            assertTrue("turned " + (next - yaw), Math.abs(next - yaw) <= CreeperTurn.MAX_TURN + 1e-3);
            yaw = next;
            ticks++;
        }
        assertTrue("took " + ticks, ticks >= 4 && ticks <= 6);
    }

    @Test
    public void afterASwingTheTurnIsSmall() {
        float next = CreeperTurn.step(10, 150, CreeperTurn.cap(1), PX);
        assertTrue(next - 10 <= CreeperTurn.AFTER_SWING_TURN + 1e-3);
        assertTrue(next - 10 > CreeperTurn.AFTER_SWING_TURN - 2 * PX);
    }

    @Test
    public void turnsTheShortWayRoundAndStaysContinuous() {
        // from 350 to a heading of 10 is 20 to the right, not 340 to the left
        float next = CreeperTurn.step(350, 10, CreeperTurn.MAX_TURN, PX);
        assertEquals(370, next, PX);
        // and from -170 to 170 is 20 to the left
        assertEquals(-190, CreeperTurn.step(-170, 170, CreeperTurn.MAX_TURN, PX), PX);
    }

    @Test
    public void turnsAreWholeMousePixels() {
        float next = CreeperTurn.step(3.3f, 40.7f, CreeperTurn.MAX_TURN, PX);
        double pixels = (next - 3.3f) / PX;
        assertEquals(Math.round(pixels), pixels, 1e-3);
    }

    @Test
    public void theFeetGoTheHeadingsWay() {
        // head on the heading: forward and the sprint
        Keys on = CreeperTurn.keys(90, 95);
        assertTrue(on.forward() && on.sprint());
        assertFalse(on.back() || on.left() || on.right());
        // the heading straight behind (the creeper in front, where the buddy just hit): back, no sprint
        Keys behind = CreeperTurn.keys(0, 180);
        assertTrue(behind.back());
        assertFalse(behind.forward() || behind.sprint() || behind.left() || behind.right());
        // minecraft's yaw grows turning right: a heading 90 more is the right key's
        Keys right = CreeperTurn.keys(0, 90);
        assertTrue(right.right());
        assertFalse(right.left() || right.forward() || right.back());
        Keys left = CreeperTurn.keys(0, -90);
        assertTrue(left.left());
        assertFalse(left.right());
        // half way round: back and a side
        Keys backRight = CreeperTurn.keys(0, 135);
        assertTrue(backRight.back() && backRight.right());
        // nearly round: forward and a side, sprinting
        Keys frontLeft = CreeperTurn.keys(0, -45);
        assertTrue(frontLeft.forward() && frontLeft.left() && frontLeft.sprint());
    }

    @Test
    public void theKeysPointWithin23DegreesOfTheHeading() {
        // the keys' own direction, from the head's yaw, is never more than a sector off the heading
        for (int yaw = -180; yaw < 180; yaw += 7) {
            for (int heading = -180; heading < 180; heading += 5) {
                Keys k = CreeperTurn.keys(yaw, heading);
                double fwd = (k.forward() ? 1 : 0) - (k.back() ? 1 : 0);
                double side = (k.right() ? 1 : 0) - (k.left() ? 1 : 0);
                assertTrue(fwd != 0 || side != 0);
                double keyAngle = Math.toDegrees(Math.atan2(side, fwd));
                double off = Math.abs(CombatAimMath.wrap((float) (heading - yaw - keyAngle)));
                assertTrue("yaw " + yaw + " heading " + heading + " off " + off, off <= 22.5 + 1e-3);
            }
        }
    }
}
