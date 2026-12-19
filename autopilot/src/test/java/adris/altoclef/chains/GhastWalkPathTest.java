package adris.altoclef.chains;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// the ghast cover walk's progress (Tuning ghast_walk_path): a movement done on the same path counts as getting closer, so a
// path that first leads away from the cover is not given up after 5 s; no path, or a new one, earns nothing
public class GhastWalkPathTest {

    private final Object path = new Object();

    @Test
    public void aMovementDoneOnTheSamePathCounts() {
        assertTrue(GhastShelterChain.pathStep(true, path, path, 3, 2));
    }

    @Test
    public void noPathOrANewPathOrNoMovementEarnsNothing() {
        assertFalse("no path", GhastShelterChain.pathStep(true, null, null, -1, -1));
        assertFalse("planned anew", GhastShelterChain.pathStep(true, new Object(), path, 3, 2));
        assertFalse("standing on one movement", GhastShelterChain.pathStep(true, path, path, 2, 2));
        assertFalse("the key off", GhastShelterChain.pathStep(false, path, path, 3, 2));
    }

    // two cells of a netherrack rim were taken and given up in turn every tick: the rest refuses the ground round its cell too
    @Test
    public void aRestRefusesTheGroundRoundTheCellItGaveUp() {
        net.minecraft.core.BlockPos given = new net.minecraft.core.BlockPos(4665, 59, -931);
        org.junit.Assert.assertTrue(GhastShelterChain.restRefuses(given, given, false));
        org.junit.Assert.assertTrue(GhastShelterChain.restRefuses(given.east(), given, true));
        org.junit.Assert.assertFalse("ground further off", GhastShelterChain.restRefuses(given.east(4), given, true));
        org.junit.Assert.assertFalse("a cover out of its sight beside it", GhastShelterChain.restRefuses(given.east(), given, false));
        org.junit.Assert.assertFalse("no rest yet", GhastShelterChain.restRefuses(given, null, true));
    }
}
