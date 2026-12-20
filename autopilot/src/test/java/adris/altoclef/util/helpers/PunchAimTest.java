package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (Tuning ghast_punch_aim) the look that sends a ghast's ball back into its ghast
public class PunchAimTest {
    private static double off(double[] eye, double[] ball, double[] ghast) {
        double[] p = PunchAim.point(eye[0], eye[1], eye[2], ball[0], ball[1], ball[2], ghast[0], ghast[1], ghast[2]);
        return PunchAim.degrees(p[0] - eye[0], p[1] - eye[1], p[2] - eye[2], ghast[0] - ball[0], ghast[1] - ball[1], ghast[2] - ball[2]);
    }

    // the punch that brought the pack (realfort-t2k run 31): the look at the ball's feet was 3.9 degrees wide of the ghast
    private static final double[] EYE = {3663.78, 80.62, 1049.50}, BALL = {3661.12, 82.02, 1052.87}, GHAST = {3630.3, 99.9, 1095.3};

    @Test
    public void theRecordedPunchGoesIntoTheGhast() {
        assertTrue("" + off(EYE, BALL, GHAST), off(EYE, BALL, GHAST) < 0.1);
        double feet = PunchAim.degrees(BALL[0] - EYE[0], BALL[1] - 0.5 - EYE[1], BALL[2] - EYE[2],
                GHAST[0] - BALL[0], GHAST[1] - BALL[1], GHAST[2] - BALL[2]);
        assertTrue("the look at its feet, " + feet, feet > 3);
    }

    @Test
    public void theLookNeverLeavesTheBall() {
        // the ghast far to the side: the look stays within KEEP of the ball's centre
        double[] p = PunchAim.point(0, 1.6, 0, 0, 1.6, 4, 30, 1.6, 10);
        assertEquals(PunchAim.KEEP, Math.sqrt(p[0] * p[0] + (p[1] - 1.6) * (p[1] - 1.6) + (p[2] - 4) * (p[2] - 4)), 1e-9);
        assertTrue("on the ghast's side of the ball's middle: the ball goes as far that way as a touch allows", p[0] > 0);
    }

    @Test
    public void aBallUnderTheEyeStillGoesStraightAtItsGhast() {
        // a ball 4 off whose middle is 0.7 under the eye's line to the ghast: inside the crosshair's 1.5, so the look runs its way
        assertTrue("" + off(new double[]{0, 1.62, 0}, new double[]{0, 0.9, 4}, new double[]{0, 2, 30}),
                off(new double[]{0, 1.62, 0}, new double[]{0, 0.9, 4}, new double[]{0, 2, 30}) < 0.1);
        assertTrue("within the box the game's crosshair takes", PunchAim.KEEP < 1.5);
    }

    @Test
    public void theBallIsFoundWhereItStoodATickAgo() {
        double[][] balls = {{20, 60, 0}, {5.0, 60, 0}};
        assertEquals("1.4 blocks on since the tracker looked", 1, PunchAim.ballAt(balls, 6.42, 60, 0));
        assertEquals("the nearer of two", 0, PunchAim.ballAt(balls, 18, 60, 0));
        assertEquals("none near", -1, PunchAim.ballAt(balls, 12, 60, 0));
        assertEquals(-1, PunchAim.ballAt(new double[0][], 0, 0, 0));
    }

    @Test
    public void aGhastBehindTheBuddyGetsThePlainBall() {
        double[] p = PunchAim.point(0, 1.6, 0, 0, 1.6, 4, 0, 1.6, -20);
        assertEquals(4, p[2], 1e-9);
        assertEquals(0, p[0], 1e-9);
    }

    @Test
    public void thePiglinStoodByTheLookAndNotByTheGhastsLine() {
        // the ball's real flight, yaw 38.29 pitch -15.58, and a point 1.8 from it 34 blocks on
        double yaw = Math.toRadians(38.29), pitch = Math.toRadians(-15.58);
        double lx = -Math.sin(yaw) * Math.cos(pitch), ly = -Math.sin(pitch), lz = Math.cos(yaw) * Math.cos(pitch);
        double px = BALL[0] + 34 * lx, py = BALL[1] + 34 * ly - 1.83, pz = BALL[2] + 34 * lz;
        assertTrue(PunchLine.near(BALL[0], BALL[1], BALL[2], lx, ly, lz, PunchLine.LENGTH, PunchLine.RADIUS, px, py, pz));
        assertFalse(PunchLine.near(BALL[0], BALL[1], BALL[2], GHAST[0] - BALL[0], GHAST[1] - BALL[1], GHAST[2] - BALL[2],
                PunchLine.LENGTH, PunchLine.RADIUS, px, py, pz));
    }
}
