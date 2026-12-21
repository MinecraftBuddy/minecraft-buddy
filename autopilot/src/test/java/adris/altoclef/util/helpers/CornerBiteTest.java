package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// a creeper held with the shield up while a zombie bites from the side (corner_bite; realfort-mobs19 run 17)
public class CornerBiteTest {

    // the run: cornered, the creeper unlit with no charge, the zombie at 1 block, its bite a second ago
    @Test
    public void anUnlitHoldHitsTheBiter() {
        assertTrue(CornerBite.handsOn(true, false, 0f, true, 20));
        assertTrue(CornerBite.handsOn(true, false, CornerBite.MAX_SWELL, true, 0));
    }

    // a lit creeper keeps the shield on it, and so does one with too much of its fuse used
    @Test
    public void aLitOrChargedCreeperKeepsTheShield() {
        assertFalse(CornerBite.handsOn(true, true, 0f, true, 5));
        assertFalse(CornerBite.handsOn(true, false, 0.5f, true, 5));
    }

    // only in the hold, only a biter in reach, only a recent bite
    @Test
    public void onlyARecentBiterInReachInTheHold() {
        assertFalse(CornerBite.handsOn(false, false, 0f, true, 5));
        assertFalse(CornerBite.handsOn(true, false, 0f, false, 5));
        assertFalse(CornerBite.handsOn(true, false, 0f, true, CornerBite.BITE_TICKS + 1));
        assertFalse(CornerBite.handsOn(true, false, 0f, true, -1));
    }
}
