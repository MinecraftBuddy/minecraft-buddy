package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.RunShore.Foe;
import adris.altoclef.util.helpers.RunShore.Kind;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

// (run_shore_clear) the shore a run afloat picks; the buddy at 0, 0
public class RunShoreTest {

    private static boolean fresh(double x, double z, Foe... foes) {
        return RunShore.landOk(x, z, 0, 0, List.of(foes), false);
    }

    @Test
    public void notAshoreBesideTheWitch() {
        // hekseten2 run 14: she 7 off, the nearest shore 2 from her
        Foe witch = new Foe(Kind.WITCH, 7, 65, 0);
        assertFalse(fresh(6, 2, witch));
        assertFalse(fresh(-4, 0, witch));
        assertTrue(fresh(-10, 0, witch));
        // past her: far enough from her, but the swim goes by her
        assertFalse(fresh(24, 0, witch));
    }

    @Test
    public void noNearerToAWitchThanNow() {
        Foe witch = new Foe(Kind.WITCH, 22, 65, 0);
        assertFalse(fresh(4, 0, witch));
        assertTrue(fresh(-2, 0, witch));
    }

    @Test
    public void aCreeperAndATridentAskLess() {
        assertTrue(fresh(-3, 0, new Foe(Kind.CREEPER, 6, 65, 0)));
        assertFalse(fresh(3, 0, new Foe(Kind.CREEPER, 6, 65, 0)));
        // toward a trident drowned but still 7 off it: land soon
        assertTrue(fresh(8, 0, new Foe(Kind.TRIDENT, 15, 62, 0)));
        assertFalse(fresh(11, 0, new Foe(Kind.TRIDENT, 15, 62, 0)));
    }

    @Test
    public void eachFoeByItsOwnDistance() {
        Foe witch = new Foe(Kind.WITCH, 10, 65, 0), creeper = new Foe(Kind.CREEPER, -11, 65, 0);
        assertFalse(fresh(-9, 0, witch, creeper));
        assertTrue(fresh(-3, 13, witch, creeper));
    }

    @Test
    public void aFoeInContactDoesNotShutEveryWay() {
        assertTrue(fresh(-10, 0, new Foe(Kind.CREEPER, 0.4, 63, 0)));
    }

    @Test
    public void aPickStaysUntilTheFoeIsNear() {
        assertTrue(RunShore.landOk(0, 0, 5, 5, List.of(new Foe(Kind.WITCH, 13, 65, 0)), true));
        assertFalse(RunShore.landOk(0, 0, 5, 5, List.of(new Foe(Kind.WITCH, 11, 65, 0)), true));
    }

    @Test
    public void awayOnlyFromAWitchAndNotUnderATrident() {
        Foe witch = new Foe(Kind.WITCH, 7, 65, 0), trident = new Foe(Kind.TRIDENT, 9, 62, 0), creeper = new Foe(Kind.CREEPER, 5, 63, 0);
        assertTrue(RunShore.swimsAway(List.of(witch, creeper), 0));
        assertFalse(RunShore.swimsAway(List.of(witch), RunShore.AWAY_TICKS));
        assertFalse(RunShore.swimsAway(List.of(witch, trident), 0));
        assertFalse(RunShore.swimsAway(List.of(creeper), 0));
    }

    @Test
    public void aPickIsForgotten() {
        RunShore.picked(new RunShore.Pick(1, 64, 2), 1000);
        assertEquals(new RunShore.Pick(1, 64, 2), RunShore.last(1050));
        assertNull(RunShore.last(1000 + RunShore.AGAIN + 1));
        assertNull(RunShore.last(900));
        RunShore.picked(null, 0);
    }

    // (shore_low) hekseten7 run 16: the cliff top at y 94 over the river at y 61
    @Test
    public void aCliffTopIsNoShore() {
        assertFalse(RunShore.low(true, 94, 61));
        assertTrue(RunShore.low(true, 67, 61));
        assertFalse(RunShore.low(true, 68, 61));
        assertTrue(RunShore.low(true, 55, 61));
        assertTrue(RunShore.low(false, 94, 61));
    }

    // (run_turn_ashore) a turn back is not to the bank the crowd stands on, nor into an archer's line
    @Test
    public void aTurnBackKeepsOffTheCrowd() {
        assertFalse(RunShore.crowdOk(7.9, false, () -> false));
        assertTrue(RunShore.crowdOk(8, false, () -> true));
        assertFalse(RunShore.crowdOk(12, true, () -> true));
        assertTrue(RunShore.crowdOk(12, true, () -> false));
        assertTrue(RunShore.crowdOk(16, true, () -> true));
    }

    // nooitthuis run 6: ashore beside a zombie with other land about
    @Test
    public void aShoreClearOfTheCrowdGoesFirst() {
        java.util.List<Integer> near = java.util.List.of(1, 2, 3, 4);
        java.util.function.Function<java.util.function.Predicate<Integer>, java.util.Optional<Integer>> look = t -> near.stream().filter(t).findFirst();
        java.util.function.Predicate<Integer> any = c -> true, unseen = c -> c == 2 || c == 4, clear = c -> c >= 3;
        org.junit.Assert.assertEquals(4, (int) RunShore.first(look, any, unseen, clear).get());
        // out of the line comes before clear of the crowd, as it did
        org.junit.Assert.assertEquals(2, (int) RunShore.first(look, any, c -> c == 2, clear).get());
        org.junit.Assert.assertEquals(3, (int) RunShore.first(look, any, null, clear).get());
        // none clear of it, or the switch off: the pick as it was
        org.junit.Assert.assertEquals(2, (int) RunShore.first(look, any, unseen, c -> false).get());
        org.junit.Assert.assertEquals(1, (int) RunShore.first(look, any, null, null).get());
        org.junit.Assert.assertTrue(RunShore.first(look, c -> false, unseen, clear).isEmpty());
    }
}
