package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (turn_cap) a turn at a hand's pace: at most max degrees a tick from what the server last heard, along the straight line
public class TurnCapTest {

    private static final float E = 1e-4f;

    @Test
    public void aTurnWithinTheCapIsTheTargetItself() {
        assertArrayEquals(new float[]{40f, 10f}, TurnCap.step(0f, 0f, 40f, 10f, 60), E);
    }

    @Test
    public void noCapWithZero() {
        assertArrayEquals(new float[]{180f, 80f}, TurnCap.step(0f, 0f, 180f, 80f, 0), E);
    }

    @Test
    public void turningRoundTakesThreeTicksOfSixty() {
        float[] a = TurnCap.step(0f, 30f, 179f, 30f, 60);
        assertArrayEquals(new float[]{60f, 30f}, a, E);
        float[] b = TurnCap.step(a[0], a[1], 179f, 30f, 60);
        assertArrayEquals(new float[]{120f, 30f}, b, E);
        float[] c = TurnCap.step(b[0], b[1], 179f, 30f, 60);
        assertArrayEquals(new float[]{179f, 30f}, c, E);
    }

    @Test
    public void theYawGoesTheShortWayRound() {
        // from 170 to -170 is 20 degrees, not 340
        assertArrayEquals(new float[]{-170f, 0f}, TurnCap.step(170f, 0f, -170f, 0f, 60), E);
        // from 0 to 270 is -90: a step of -60
        assertArrayEquals(new float[]{-60f, 0f}, TurnCap.step(0f, 0f, 270f, 0f, 60), E);
    }

    @Test
    public void bothPartsAlongTheStraightLine() {
        // 120 in yaw and 60 in pitch: half of each in the first tick
        assertArrayEquals(new float[]{60f, 40f}, TurnCap.step(0f, 10f, 120f, 70f, 60), E);
        // a pitch turn alone is capped too
        assertArrayEquals(new float[]{5f, 30f}, TurnCap.step(5f, -30f, 5f, 90f, 60), E);
    }

    @Test
    public void wrapsIntoAHalfTurnEachWay() {
        assertEquals(-90.0, TurnCap.wrap(270), 1e-9);
        assertEquals(-180.0, TurnCap.wrap(180), 1e-9);
        assertEquals(10.0, TurnCap.wrap(-350), 1e-9);
        assertEquals(0.0, TurnCap.wrap(720), 1e-9);
    }

    @Test
    public void aWalksLookInTheAirIsFree() {
        assertTrue(TurnCap.free(false, false));
        // a click's look in the air (a pillar's block) and everything on the ground stay capped
        assertFalse(TurnCap.free(false, true));
        assertFalse(TurnCap.free(true, false));
        assertFalse(TurnCap.free(true, true));
    }
}
