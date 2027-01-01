package adris.altoclef.tasks.speedrun.gamer.tasks;

import org.junit.Test;

import static org.junit.Assert.*;

// (box_strike_cell) how the mob in a pillbox's side is struck, and which ones are left
public class SkelCoverStrikeTest {

    @Test
    public void aPunchFirstThenTheSword() {
        assertFalse(SkelCoverTask.wantsSword(1, false));
        assertFalse(SkelCoverTask.wantsSword(SkelCoverTask.PUNCH_TICKS, false));
        assertTrue(SkelCoverTask.wantsSword(SkelCoverTask.PUNCH_TICKS + 1, false));
        // a punch under Weakness does nothing
        assertTrue(SkelCoverTask.wantsSword(1, true));
    }

    @Test
    public void aCreeperAnEndermanAndAWardenAreLeft() {
        assertTrue(SkelCoverTask.leave("creeper"));
        assertTrue(SkelCoverTask.leave("enderman"));
        assertTrue(SkelCoverTask.leave("warden"));
        assertFalse(SkelCoverTask.leave("skeleton"));
        assertFalse(SkelCoverTask.leave("zombie_horse"));
        assertFalse(SkelCoverTask.leave("witch"));
    }
}
