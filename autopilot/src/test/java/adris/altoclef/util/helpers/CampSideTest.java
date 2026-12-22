package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CampSide.Spot;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

// (camp_takeback_side) a spawner dropped with a full bag, taken back from a side the dropped walk never stood on
public class CampSideTest {

    private static boolean takeBack(int bag, double d, double away) {
        return CampSide.takeBack(true, false, bag, d, away, 0, false);
    }

    @Test
    public void onByDefault() {
        assertTrue(CampSide.on());
    }

    // realfort-brug.B run 2: from the portal at 12675 -1219 to the tip at 12670 -1127, later at 12723 -1039 on the fortress side
    @Test
    public void theFortressSideIsAnotherSide() {
        List<Spot> walked = List.of(new Spot(12675, -1219), new Spot(12672, -1170), new Spot(12670, -1127));
        double away = CampSide.away(walked, 12723, -1039);
        assertTrue(away >= CampSide.AWAY);
        assertTrue(takeBack(400, 72, away));
    }

    // a tip straight over the spawner: the bank 60 behind it is the side the walk came from
    @Test
    public void theBankTheWalkCameOverIsNot() {
        List<Spot> walked = new ArrayList<>();
        for (int z = -1219; z <= -1093; z += 8) walked.add(new Spot(12700, z));
        double away = CampSide.away(walked, 12710, -1153);
        assertTrue(away < CampSide.AWAY);
        assertFalse(takeBack(400, 60, away));
    }

    @Test
    public void aPlaceIsKeptEveryEightBlocks() {
        List<Spot> walked = new ArrayList<>();
        assertEquals(Double.POSITIVE_INFINITY, CampSide.away(walked, 0, 0), 0);
        assertTrue(CampSide.keep(walked, 0, 0));
        walked.add(new Spot(0, 0));
        assertFalse(CampSide.keep(walked, 7, 0));
        assertTrue(CampSide.keep(walked, 8, 0));
    }

    @Test
    public void notFarOffShortOfBlocksOverTheSeaOrWithAnotherInHand() {
        assertTrue(takeBack(96, 80, 48));
        assertFalse(takeBack(95, 80, 48));
        assertFalse(takeBack(96, 81, 48));
        assertFalse(takeBack(96, 80, 47));
        assertFalse(CampSide.takeBack(false, false, 96, 80, 48, 0, false));
        assertFalse(CampSide.takeBack(true, true, 96, 80, 48, 0, false));
    }

    @Test
    public void onceASpawnerAndWithinTheSharedCap() {
        assertFalse(CampSide.takeBack(true, false, 96, 80, 48, 1, true));
        assertTrue(CampSide.takeBack(true, false, 96, 80, 48, 1, false));
        assertFalse(CampSide.takeBack(true, false, 96, 80, 48, CampStallRules.TAKEBACK_MAX, false));
    }

    @Test
    public void theOldTipEndsTheSecondWalkButNotOnTheWayPast() {
        assertTrue(CampSide.oldTip(true, 8, 200, 19.0));
        assertFalse("passing it", CampSide.oldTip(true, 2, 60, 19.0));
        assertFalse("elsewhere", CampSide.oldTip(true, 9, 400, 19.0));
        assertFalse("a first walk", CampSide.oldTip(false, 2, 400, 19.0));
        assertFalse("the camp was reached: the old end is the camp itself", CampSide.oldTip(true, 2, 400, 1.7));
        assertFalse("no walk yet", CampSide.oldTip(true, 2, 400, null));
    }
}
