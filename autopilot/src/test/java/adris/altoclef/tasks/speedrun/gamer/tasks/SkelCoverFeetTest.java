package adris.altoclef.tasks.speedrun.gamer.tasks;

import org.junit.Test;

import static org.junit.Assert.*;

// (pillbox_feet_too) what a side of a witch's pillbox gets first while it is open at the feet
public class SkelCoverFeetTest {
    @Test
    public void theFeetsOwnCellFirst() {
        assertEquals(1, SkelCoverTask.feetFirst(true, true));
        assertEquals(1, SkelCoverTask.feetFirst(true, false));
    }

    @Test
    public void overAStepDownTheCellUnderIt() {
        assertEquals(2, SkelCoverTask.feetFirst(false, true));
    }

    @Test
    public void withNeitherTheEyesCellGoesOn() {
        assertEquals(0, SkelCoverTask.feetFirst(false, false));
    }

    @Test
    public void onInTheCode() {
        assertTrue(SkelCoverTask.feetTooOn());
    }
}
