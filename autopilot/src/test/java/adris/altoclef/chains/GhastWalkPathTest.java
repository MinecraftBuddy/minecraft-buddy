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
}
