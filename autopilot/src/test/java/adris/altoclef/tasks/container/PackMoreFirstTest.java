package adris.altoclef.tasks.container;

import adris.altoclef.util.helpers.BasePack;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

// (pack_more_first) the brew's makings before the cast's lava buckets: ten unstackable buckets filled the bag and the brew at
// home was skipped for want of a nether wart (the portal variant lava, box 2, 1 Dec 2026)
public class PackMoreFirstTest {
    private static final BasePack.Line KIT = new BasePack.Line("sword", List.of("diamond_sword"), 1);
    private static final BasePack.Line LAVA = new BasePack.Line("lava", List.of("lava_bucket"), 10);
    private static final BasePack.Line WART = new BasePack.Line("wart", List.of("nether_wart"), 1);

    @Test
    public void theMakingsComeBeforeTheLavaAndTheLavaWaitsForThem() {
        // the lava lines held back till the later lines are asked
        assertEquals(List.of(KIT), PackFromBaseTask.order(List.of(KIT), List.of(LAVA), List.of(), true, false));
        // asked: the makings first, then the lava
        assertEquals(List.of(KIT, WART, LAVA), PackFromBaseTask.order(List.of(KIT), List.of(LAVA), List.of(WART), true, true));
        // asked with no makings (a ready potion in the bag): the lava alone
        assertEquals(List.of(KIT, LAVA), PackFromBaseTask.order(List.of(KIT), List.of(LAVA), List.of(), true, true));
    }

    @Test
    public void switchedOffTheLavaComesFirstAsBefore() {
        assertEquals(List.of(KIT, LAVA, WART), PackFromBaseTask.order(List.of(KIT), List.of(LAVA), List.of(WART), false, true));
        assertEquals(List.of(KIT, LAVA), PackFromBaseTask.order(List.of(KIT), List.of(LAVA), List.of(), false, false));
    }
}
