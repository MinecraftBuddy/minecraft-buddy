package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// water in a ceiling over dry room (Tuning drown_hanging_water): sink to the air under it
public class HangingWaterTest {

    // the column bottom up, feetAt the index of the feet's cell: # solid, . dry, ~ water, L lava; solid beyond it
    private static int stand(String column, int feetAt) {
        return HangingWater.standUnder(up -> {
            int i = feetAt + up;
            char c = i < 0 || i >= column.length() ? '#' : column.charAt(i);
            return switch (c) {
                case '.' -> HangingWater.Cell.DRY;
                case '~' -> HangingWater.Cell.WATER;
                case 'L' -> HangingWater.Cell.LAVA;
                default -> HangingWater.Cell.SOLID;
            };
        });
    }

    @Test
    public void theCeilingsWaterOverTheFeetsCell() {
        assertEquals(0, stand("#..~#", 1));
    }

    @Test
    public void floatedUpACellItSinksBack() {
        assertEquals(-1, stand("#..~~#", 2));
    }

    @Test
    public void aPoolIsSwumUpFrom() {
        assertEquals(HangingWater.NONE, stand("#~~~..", 1));
        assertEquals(HangingWater.NONE, stand("#~~..", 1));
        assertEquals(HangingWater.NONE, stand("#~..", 1));
    }

    @Test
    public void aDryCaveHasNothingToSinkFrom() {
        assertEquals(HangingWater.NONE, stand("#...#", 1));
    }

    @Test
    public void roomForTheHeadIsNeeded() {
        assertEquals(HangingWater.NONE, stand("#.~~#", 1));
    }

    @Test
    public void noLettingGoOverADropOrLava() {
        assertEquals(HangingWater.NONE, stand("#......~#", 5));
        assertEquals(HangingWater.NONE, stand("#L..~#", 2));
        assertEquals(0, stand("#~..~#", 2));
        assertEquals(0, stand("#....~#", 3));
    }

    @Test
    public void theClockBeginsAgainWithANewSpell() {
        assertTrue(HangingWater.newSpell(Long.MIN_VALUE, 5));
        assertFalse(HangingWater.newSpell(100, 101));
        assertFalse(HangingWater.newSpell(100, 100 + HangingWater.SPELL));
        assertTrue(HangingWater.newSpell(100, 101 + HangingWater.SPELL));
        assertTrue(HangingWater.newSpell(100, 5));
    }
}
