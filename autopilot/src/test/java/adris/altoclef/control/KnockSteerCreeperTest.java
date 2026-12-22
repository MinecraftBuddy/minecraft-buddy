package adris.altoclef.control;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (knock_creeper_shield) which falls are short enough to keep the shield up for
public class KnockSteerCreeperTest {
    // a stand at y 63 (feet 64) and ground whose top block is at floor elsewhere
    private static KnockSteer.Cells ground(int floor, boolean lavaOnIt) {
        return new KnockSteer.Cells() {
            public boolean solid(int x, int y, int z) {
                return y <= floor || (x == 0 && z == 0 && y <= 63);
            }

            public boolean lava(int x, int y, int z) {
                return lavaOnIt && x == 2 && z == 2 && y == floor + 1;
            }
        };
    }

    @Test
    public void aShortFallKeepsTheShield() {
        assertTrue(KnockSteer.shortFall(0.5, 64, 0.5, 18, ground(58, false)));
        assertTrue(KnockSteer.shortFall(0.5, 64, 0.5, 18, ground(55, false)));
    }

    @Test
    public void aDeepOneLavaOrLowHealthDoesNot() {
        assertFalse(KnockSteer.shortFall(0.5, 64, 0.5, 18, ground(54, false)));
        assertFalse(KnockSteer.shortFall(0.5, 64, 0.5, 18, ground(58, true)));
        // a drop of 8 costs 5
        assertFalse(KnockSteer.shortFall(0.5, 64, 0.5, 9, ground(55, false)));
        assertTrue(KnockSteer.shortFall(0.5, 64, 0.5, 9.5f, ground(55, false)));
    }
}
