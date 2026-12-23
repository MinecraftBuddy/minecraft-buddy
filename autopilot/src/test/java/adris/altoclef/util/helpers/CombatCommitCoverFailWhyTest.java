package adris.altoclef.util.helpers;

import static adris.altoclef.util.helpers.CombatCommit.NEVER;
import static org.junit.Assert.assertEquals;

import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Skel;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import java.util.List;
import java.util.Set;
import org.junit.Test;

// The witch run's note names the first clause of the cover's hold that failed (E1220-2359.1): a count of these decides which
// rule could keep a run from a witch in the cover instead
public class CombatCommitCoverFailWhyTest {

    private static final long NOW = 1000;
    private static final int WITCH = 40;

    private static Foe witch() {
        return new Foe(WITCH, 9, true, false, 20, Kind.LOBBER, Double.POSITIVE_INFINITY, true, NEVER);
    }

    private static Foe creeper(double distance) {
        return new Foe(9, distance, false, true, NEVER);
    }

    private static Tick tick(Foe... foes) {
        return new Tick(NOW, 14, 0, 0, List.of(foes), null, Way.NONE, true, false, false);
    }

    private static CombatCommit with(boolean cover, boolean lava, Set<Integer> witches) {
        CombatCommit c = new CombatCommit();
        c.skelFacts(new Skel(Set.of(), Set.of(), false, false, 0, cover, 0, 16, true, lava, true, witches, false));
        return c;
    }

    @Test
    public void aCreeperCloseIsNamedWithItsDistance() {
        CombatCommit c = with(true, false, Set.of(WITCH));
        assertEquals("a creeper 4.0 blocks off", c.coverFailWhy(tick(witch(), creeper(4)), witch()));
    }

    @Test
    public void theBrainsReasonIsGivenWhenTheCoverDoesNotTake() {
        CombatCommit c = with(false, false, Set.of(WITCH));
        c.coverWhyNot("in water");
        assertEquals("the cover does not take the buddy: in water", c.coverFailWhy(tick(witch()), witch()));
    }

    @Test
    public void lavaComesBeforeTheFoes() {
        CombatCommit c = with(true, true, Set.of(WITCH));
        assertEquals("lava near", c.coverFailWhy(tick(witch(), creeper(4)), witch()));
    }

    @Test
    public void aWitchTheCoverDoesNotKnowIsSaid() {
        CombatCommit c = with(true, false, Set.of());
        assertEquals("a witch the cover does not know", c.coverFailWhy(tick(witch()), witch()));
    }

    // (cover_zombie_far) no ground to dig, the box not shut: a mob too far off to be here in time does not void the cover
    private static String why(double distance, boolean adult, boolean witchKnown) {
        CombatCommit c = new CombatCommit();
        c.skelFacts(new Skel(Set.of(), Set.of(), false, false, 0, true, 0, 16, false, false, true,
                witchKnown ? Set.of(WITCH) : Set.of(), false, false, 0, adult ? Set.of(5) : Set.of()));
        Foe mob = new Foe(5, distance, false, false, NEVER, Kind.NORMAL, distance - 0.5);
        return c.coverFailWhy(tick(witch(), mob), witch());
    }

    @Test
    public void aMeleeMobFarOffDoesNotVoidTheCover() {
        String near = "a melee mob where the ground will not dig";
        assertEquals("none (it holds)", why(16, true, true));
        assertEquals("none (it holds)", why(8.1, true, true));
        assertEquals(near, why(7.9, true, true));
        assertEquals("none (it holds)", why(12.1, false, true));
        assertEquals(near, why(11.9, false, true));
        assertEquals(near, why(10, false, true));
    }

    @Test
    public void theWitchAloneHolds() {
        CombatCommit c = with(true, false, Set.of(WITCH));
        assertEquals("none (it holds)", c.coverFailWhy(tick(witch(), creeper(8)), witch()));
    }
}
