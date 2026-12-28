package adris.altoclef.util.helpers;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class PackAwayTest {

    private static final double[] FEET = {0.5, 61, 0.5};

    // the walkway at y 61, three of them on the floor at 46, ten blocks on
    private static final List<double[]> PACK = List.of(new double[]{8, 46, 0}, new double[]{10, 46, 2}, new double[]{12, 46, 0});

    // the same three on the buddy's own floor
    private static final List<double[]> LEVEL = List.of(new double[]{8, 61, 0}, new double[]{10, 61, 2}, new double[]{12, 61, 0});

    private static List<int[]> line(int dx, int dy, int n) {
        List<int[]> way = new ArrayList<>();
        for (int i = 1; i <= n; i++) way.add(new int[]{i * dx, 61 + i * dy, 0});
        return way;
    }

    @Test
    public void theClimbDownAfterTheRodIsTowardThem() {
        assertTrue(PackAway.toward(line(0, -1, 10), FEET, PACK));
        assertTrue(PackAway.toward(line(1, 0, 10), FEET, LEVEL));
        // over their heads on the walkway is no way to them
        assertFalse(PackAway.toward(line(1, 0, 10), FEET, PACK));
    }

    @Test
    public void aWayOffFromThemGoesOn() {
        assertFalse(PackAway.toward(line(-1, 0, 30), FEET, PACK));
        assertFalse(PackAway.toward(line(0, 1, 5), FEET, PACK));
        assertFalse(PackAway.toward(List.of(), FEET, PACK));
    }

    @Test
    public void onlyTheNextCellsCount() {
        List<int[]> way = new ArrayList<>(line(-1, 0, PackAway.AHEAD));
        way.add(new int[]{8, 46, 0});
        assertFalse(PackAway.toward(way, FEET, PACK));
    }

    @Test
    public void theWayBackMayNotLeadPastThem() {
        assertTrue(PackAway.wayFits(line(-1, 0, 30), FEET, PACK));
        assertTrue(PackAway.wayFits(line(-1, 0, 30), FEET, LEVEL));
        assertFalse(PackAway.wayFits(line(1, 0, 30), FEET, LEVEL));
        assertFalse(PackAway.wayFits(null, FEET, PACK));
        assertFalse(PackAway.wayFits(List.of(), FEET, PACK));
    }

    @Test
    public void aLedgeIsAboveThemAll() {
        assertTrue(PackAway.above(49, PACK));
        assertFalse(PackAway.above(47, PACK));
        assertFalse(PackAway.above(61, List.of()));
    }

    @Test
    public void neverBegunInContactOrWithNoPack() {
        PackAway away = new PackAway();
        assertTrue(away.asks(100, PACK, 12));
        assertFalse(away.asks(100, PACK, 3.9));
        assertFalse(away.asks(100, List.of(), Double.POSITIVE_INFINITY));
    }

    @Test
    public void theWalkEndsOnceNoneCameForAWhile() {
        PackAway away = new PackAway();
        away.begin(PackAway.Mode.WALK, 100);
        assertFalse(away.asks(101, PACK, 12));
        assertNull(away.over(300, true, false));
        assertNull(away.over(300 + PackAway.CALM - 1, false, false));
        assertNotNull(away.over(300 + PackAway.CALM, false, false));
        assertEquals(PackAway.Mode.NONE, away.mode());
        // shaken off: a second pack is walked away from at once
        assertTrue(away.asks(301 + PackAway.CALM, PACK, 12));
    }

    @Test
    public void itsCapHoldsWithThePackStillThereAndTheTaskHasItsTurn() {
        PackAway away = new PackAway();
        away.begin(PackAway.Mode.WALK, 100);
        assertNull(away.over(100 + PackAway.CAP - 1, true, true));
        long end = 100 + PackAway.CAP;
        assertNotNull(away.over(end, true, true));
        // the pack still angry: soon the next walk, and only after WALKS of them the full rest
        for (int walk = 2; walk <= PackAway.WALKS; walk++) {
            assertTrue(away.asks(end + PackAway.REST_SHORT, PACK, 12));
            away.begin(PackAway.Mode.WALK, end + PackAway.REST_SHORT);
            end += PackAway.REST_SHORT + PackAway.CAP;
            assertNotNull(away.over(end, true, true));
        }
        assertFalse(away.asks(end + PackAway.REST - 1, PACK, 12));
        assertTrue(away.asks(end + PackAway.REST, PACK, 12));
        // a new world with an older clock
        assertTrue(away.asks(10, PACK, 12));
    }

    @Test
    public void theLedgeEndsWhenOneComesUpOrNoneIsLeftOrAtItsCap() {
        PackAway away = new PackAway();
        away.begin(PackAway.Mode.LEDGE, 0);
        assertNull(away.over(10, true, true));
        assertNotNull(away.over(11, true, false));
        // cut short: soon again, not a minute on
        assertFalse(away.asks(11 + PackAway.REST_SHORT - 1, PACK, 12));
        assertTrue(away.asks(11 + PackAway.REST_SHORT, PACK, 12));
        away.begin(PackAway.Mode.LEDGE, 0);
        assertNotNull(away.over(10, false, false));
        away.begin(PackAway.Mode.LEDGE, 0);
        assertNull(away.over(PackAway.LEDGE_CAP - 1, true, true));
        assertNotNull(away.over(PackAway.LEDGE_CAP, true, true));
        assertFalse(away.asks(PackAway.LEDGE_CAP + PackAway.REST - 1, PACK, 12));
    }

    // realfort-onthouden-proef r19: a walk capped on one visit made the first walk of the next visit the second
    @Test
    public void leavingTheNetherForgetsTheCappedWalks() {
        PackAway a = new PackAway();
        a.begin(PackAway.Mode.WALK, 0);
        assertTrue(a.over(PackAway.CAP, true, false).contains("still angry"));
        a.clear();
        a.begin(PackAway.Mode.WALK, 10000);
        assertTrue(a.over(10000 + PackAway.CAP, true, false).contains("still angry"));
        a.clear();
        assertEquals(PackAway.Mode.NONE, a.mode());
        assertTrue(a.asks(10000 + PackAway.CAP + 1, List.of(new double[]{8, 64, 0}), 8));
    }

    // the five stood under rock 7.9 off for 85 s and the wait went on to its cap
    @Test
    public void aWaitInVainEnds() {
        PackAway a = new PackAway();
        a.begin(PackAway.Mode.WALK, 0);
        // the walk itself is no wait
        assertNull(a.still(500, false, 9));
        assertNull(a.still(501, true, 9));
        // one comes nearer: the wait counts anew
        assertNull(a.still(900, true, 7.9));
        assertNull(a.still(900 + PackAway.STILL - 1, true, 7.9));
        assertNotNull(a.still(900 + PackAway.STILL, true, 7.9));
        assertEquals(PackAway.Mode.NONE, a.mode());
        // still angry: soon again (staan.B r27 was struck ten seconds into a rest of sixty), and after WALKS of them the full rest
        long t = 900 + PackAway.STILL;
        assertFalse(a.asks(t + PackAway.REST_SHORT - 1, PACK, 12));
        assertTrue(a.asks(t + PackAway.REST_SHORT, PACK, 12));
        for (int walk = 2; walk <= PackAway.WALKS; walk++) {
            t += PackAway.REST_SHORT;
            a.begin(PackAway.Mode.WALK, t);
            assertNull(a.still(t, true, 7.9));
            t += PackAway.STILL;
            assertNotNull(a.still(t, true, 7.9));
        }
        assertFalse(a.asks(t + PackAway.REST - 1, PACK, 12));
        assertTrue(a.asks(t + PackAway.REST, PACK, 12));
        // another pack minutes later has all its walks
        t += PackAway.REST + PackAway.FORGET + 1;
        a.begin(PackAway.Mode.WALK, t);
        assertTrue(a.over(t + PackAway.CAP, true, false).contains("still angry"));
    }

    // (zp_pack_trail_clear) realfort-opnieuw-proef r8: the pack to the east, the way back west along one that was not counted
    @Test
    public void aWayBackPastAnotherOneIsNone() {
        double[] feet = {28, 42, 0.5};
        List<int[]> way = new ArrayList<>();
        for (int x = 27; x >= 0; x--) way.add(new int[]{x, 42, 0});
        assertTrue(PackAway.passes(way, way.size(), feet, List.of(new double[]{17, 42, 2.5})));
        // well to the side, or behind with the way leading off from it
        assertFalse(PackAway.passes(way, way.size(), feet, List.of(new double[]{17, 42, 12})));
        assertFalse(PackAway.passes(way, way.size(), feet, List.of(new double[]{31, 42, 0.5})));
        // only the cells coming up count while the walk is under way
        assertFalse(PackAway.passes(way, PackAway.COMING, feet, List.of(new double[]{5, 42, 0.5})));
        assertFalse(PackAway.passes(way, way.size(), feet, List.of()));
    }

    // realfort-omheen-proef r3: a shaft from y 92 to 83, the five at 78 to 80
    @Test
    public void aShaftOntoThePackIsSeen() {
        List<double[]> pack = List.of(new double[]{0.5, 79, 0.5}, new double[]{4, 78, 0.5});
        List<int[]> shaft = new ArrayList<>();
        for (int y = 91; y >= 83; y--) shaft.add(new int[]{0, y, 0});
        assertTrue(PackAway.into(shaft, 92, pack));
        // level past them, or down well beside them
        assertFalse(PackAway.into(List.of(new int[]{0, 92, 0}, new int[]{0, 91, 1}), 92, pack));
        List<int[]> beside = new ArrayList<>();
        for (int y = 91; y >= 80; y--) beside.add(new int[]{12, y, 0});
        assertFalse(PackAway.into(beside, 92, pack));
    }

    @Test
    public void theWayDownIsRefusedAgainAndAgainAndThenLetThrough() {
        PackAway a = new PackAway();
        assertEquals(PackAway.Refusal.NONE, a.refuse(0, true, false));
        assertEquals(PackAway.Refusal.BEGUN, a.refuse(1, true, true));
        assertEquals(PackAway.Refusal.ON, a.refuse(2, true, false));
        // another way: on with it
        assertEquals(PackAway.Refusal.NONE, a.refuse(1 + PackAway.REFUSE, true, false));
        long t = 1000;
        PackAway.Refusal last = PackAway.Refusal.NONE;
        while (t < 1000 + PackAway.REFUSE_CAP + 50 && last != PackAway.Refusal.LET_THROUGH) last = a.refuse(t++, true, true);
        assertEquals(PackAway.Refusal.LET_THROUGH, last);
        assertTrue(t >= 1000 + PackAway.REFUSE_CAP);
        assertEquals(PackAway.Refusal.NONE, a.refuse(t + 1, true, true));
        // that pack gone, the next one
        assertEquals(PackAway.Refusal.NONE, a.refuse(t + 2, false, false));
        assertEquals(PackAway.Refusal.BEGUN, a.refuse(t + 3, true, true));
    }
}
