package adris.altoclef.tasks.container;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (pair_open_seen) which half of a double chest the open clicks: the other only when its nearest stand is nearer by SWAP_GAIN
public class PairHalfTest {

    @Test
    public void theHalfBehindTheWallGivesWayToTheOneInTheRoom() {
        // the back half's stands behind the wall, six away; the front half's in the room, one away
        assertTrue(ContainerStand.swap(6.0, 1.0));
        // no stand for the back half at all
        assertTrue(ContainerStand.swap(Double.POSITIVE_INFINITY, 1.0));
    }

    @Test
    public void theTargetStaysWhenTheOtherIsNoNearerOrHasNone() {
        assertFalse(ContainerStand.swap(2.0, 1.0));
        assertFalse(ContainerStand.swap(1.0, 6.0));
        assertFalse(ContainerStand.swap(3.0, Double.POSITIVE_INFINITY));
        assertFalse(ContainerStand.swap(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
    }
}
