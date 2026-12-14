package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// lava_dig_keep_tool: the mob defense's hands stay off while the lava escape's path mines a block in its way
public class LavaDigTest {

    @Test
    public void onByDefault() {
        assertTrue(LavaDig.on());
    }

    @Test
    public void handsOffOnlyWhileTheEscapeMines() {
        // ghastvloer-proef r4: the escape's traverse stood PREPPING on one nether brick with a cube hitting
        String brick = "break 12694,33,-1062 Block{minecraft:nether_bricks} avoid=false reach=true look=true";
        assertTrue(LavaDig.handsOff(true, true, brick));
        // the switch off, or another chain at the wheel: hands as before
        assertFalse(LavaDig.handsOff(false, true, brick));
        assertFalse(LavaDig.handsOff(true, false, brick));
        // the escape walking, waiting on a fall or a column: nothing being mined, the defense has its hands
        assertFalse(LavaDig.handsOff(true, true, null));
        assertFalse(LavaDig.handsOff(true, true, "falling"));
        assertFalse(LavaDig.handsOff(true, true, "column 1,2,3"));
        assertFalse(LavaDig.handsOff(true, true, "own"));
    }
}
