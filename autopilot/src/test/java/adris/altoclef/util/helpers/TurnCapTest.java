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

    // realfort-brug.A run 6: from 56 degrees east of south toward 112, the bridge's block behind the feet; two ticks of W went south
    @Test
    public void theWalkKeysWaitForACappedTurn() {
        float to = 112.4f;
        float[] now = {-56.4f, 30f};
        int held = 0;
        for (int tick = 0; tick < 5; tick++) {
            now = TurnCap.step(now[0], now[1], to, 26f, 60);
            if (TurnCap.holdsWalk(true, true, true, false, now[0], to)) held++;
        }
        assertEquals(2, held);
        assertFalse("there", TurnCap.holdsWalk(true, true, true, false, now[0], to));
    }

    @Test
    public void theWalkKeysStayForAWalksLookASneakAndInTheAir() {
        assertTrue(TurnCap.holdsWalk(true, true, true, false, 0f, 120f));
        assertFalse("a walk's look is not capped", TurnCap.holdsWalk(true, false, true, false, 0f, 120f));
        assertFalse("sneaking", TurnCap.holdsWalk(true, true, true, true, 0f, 120f));
        assertFalse("in the air", TurnCap.holdsWalk(true, true, false, false, 0f, 120f));
        assertFalse("off", TurnCap.holdsWalk(false, true, true, false, 0f, 120f));
        assertFalse("near enough", TurnCap.holdsWalk(true, true, true, false, 0f, 30f));
        assertFalse("the short way round", TurnCap.holdsWalk(true, true, true, false, 170f, -170f));
    }

    @Test
    public void aYawIsSetTheShortWayRound() {
        float a = TurnCap.shortWay(720.007f, 180f);
        assertTrue("a half turn at most, not a turn and a half: " + a, Math.abs(a - 720.007f) <= 180f);
        assertEquals("the same heading", 180.0, ((a % 360) + 360) % 360, 0.001);
        assertEquals("no turn when the head is there already", 720f, TurnCap.shortWay(720f, 0f), 0.001f);
        assertEquals("over the north", 190f, TurnCap.shortWay(170f, -170f), 0.001f);
        assertEquals("far round the other way", -6200f + 10f, TurnCap.shortWay(-6200f, -6200f % 360f + 10f), 0.01f);
        assertEquals("within half a turn it stays itself", 90.3f, TurnCap.shortWay(-20f, 90.3f), 0f);
        assertEquals(180f, TurnCap.shortWay(0f, 180f), 0f);
    }

    @Test
    public void onlyALookThatClicksIsCapped() {
        assertTrue(TurnCap.free(false));
        assertFalse(TurnCap.free(true));
    }
}
