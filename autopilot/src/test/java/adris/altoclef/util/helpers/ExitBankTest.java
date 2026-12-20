package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import baritone.pathing.movement.CliffAvoidance.Cell;
import org.junit.Test;

// (Tuning exit_bank) when the way out of the nether digs for blocks before a lava sea
public class ExitBankTest {
    @Test
    public void aSeaAndAThinBagDig() {
        assertTrue(ExitBank.due(true, 70, 90));
        assertTrue(ExitBank.due(true, 0, ExitBank.SEA));
        assertFalse("a gap, no sea", ExitBank.due(true, 70, ExitBank.SEA - 1));
        assertFalse("full enough", ExitBank.due(true, ExitBank.LOW, 90));
        assertFalse("on the bridge already", ExitBank.due(false, 10, 90));
    }

    @Test
    public void aDryDigIsTriedAgainFurtherOn() {
        ExitBank bank = new ExitBank();
        assertTrue(bank.open(0, 70, 0));
        bank.ended(40, 0, 70, 0);
        assertFalse("the same ground", bank.open(8, 70, 8));
        assertTrue(bank.open(16, 70, 0));
        bank.ended(41, 16, 70, 0);
        assertTrue(bank.open(32, 70, 0));
        bank.ended(42, 32, 70, 0);
        assertFalse("three digs are enough", bank.open(64, 70, 0));
    }

    @Test
    public void aFullBagEndsIt() {
        ExitBank bank = new ExitBank();
        bank.ended(ExitBank.TO, 0, 70, 0);
        assertFalse(bank.open(64, 70, 0));
    }

    // a lava sea at y 31 from x 10 on, the shore at y 69 before it
    private static Cell sea(int x, int y, int z) {
        if (x < 10) return y <= 69 ? Cell.SOLID : Cell.OPEN;
        return y <= 31 ? Cell.LAVA : Cell.OPEN;
    }

    @Test
    public void theSeaIsCountedAndNoDeckOverIt() {
        assertEquals("from x 10 to 100", 91, ExitBank.sea(ExitBankTest::sea, 0, 70, 0, 100, 70, 0));
        assertEquals("a deck two under the line, x 10 to 59", 41,
                ExitBank.sea((x, y, z) -> x >= 10 && x < 60 && y == 67 ? Cell.SOLID : sea(x, y, z), 0, 70, 0, 100, 70, 0));
        assertEquals("the chunks past x 60 not loaded", 50,
                ExitBank.sea((x, y, z) -> x >= 60 ? Cell.SOLID : sea(x, y, z), 0, 70, 0, 100, 70, 0));
    }

    @Test
    public void notBesideTheSpawnerOrAWitherSkeleton() {
        assertTrue(ExitBank.quiet(40, Double.MAX_VALUE));
        assertFalse(ExitBank.quiet(10, Double.MAX_VALUE));
        assertFalse(ExitBank.quiet(40, 12));
        assertTrue(ExitBank.at(20));
        assertFalse("a run away ends it", ExitBank.at(30));
    }
}
