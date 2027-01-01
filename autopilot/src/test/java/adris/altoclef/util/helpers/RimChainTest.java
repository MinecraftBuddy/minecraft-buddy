package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// (rim_chain_let_go) a row of rim fights with magma cubes out of reach below the edge ends as a whole
public class RimChainTest {

    // (off by default: on for these, by a settings file of their own)
    private String was;
    private Path file;

    @Before
    public void on() throws Exception {
        was = System.getProperty("buddy.tuning");
        file = Files.createTempFile("tuning", ".properties");
        Files.writeString(file, "rim_chain_let_go=1\n");
        System.setProperty("buddy.tuning", file.toString());
        assertEquals(1, Tuning.now("rim_chain_let_go", 0), 0);
    }

    @After
    public void off() throws Exception {
        Files.deleteIfExists(file);
        if (was == null) System.clearProperty("buddy.tuning");
        else System.setProperty("buddy.tuning", was);
        Tuning.now("rim_chain_let_go", 0);
    }

    private static final long NEVER = CombatCommit.NEVER;
    private static final Way RIM = new Way(Set.of(), true, 64).withRim(true);

    private static Foe cube(int id, double lower, long sinceHit) {
        // (the third one further off: three in contact are a crowd, and that is a run)
        return new Foe(id, id == 3 ? 4.5 : 2.9, false, false, sinceHit).withKnocker(true).withSplit("magma_cube", true, 1.5, 64 - lower, 0);
    }

    private static Tick tick(long now, List<Foe> foes, Foe target) {
        return new Tick(now, 20, 0, 0, foes, target, RIM);
    }

    // one tick with these cubes, the target looked up among them
    private static Event step(CombatCommit c, long now, List<Foe> foes) {
        Foe target = foes.stream().filter(f -> f.id() == c.targetId()).findFirst().orElse(null);
        return c.step(tick(now, foes, c.mode() == Mode.FIGHT ? target : null));
    }

    // the fight under way stalls at now: the kill task lets its cube go
    private static void stall(CombatCommit c, long now, List<Foe> foes) {
        c.letGo(c.targetId());
        step(c, now, foes);
    }

    private static final List<Foe> THREE = List.of(cube(1, 2.5, NEVER), cube(2, 2.5, NEVER), cube(3, 3, NEVER));

    @Test
    public void theSecondStallInARowLetsAllOfThemGo() {
        CombatCommit c = new CombatCommit();
        step(c, 0, THREE);
        assertEquals(Mode.FIGHT, c.mode());
        stall(c, 400, THREE);
        assertEquals("the next cube is taken at once", Mode.FIGHT, c.mode());
        stall(c, 800, THREE);
        assertEquals(Mode.NONE, c.mode());
        assertEquals(Event.NONE, step(c, 801, THREE));
        for (int id = 1; id <= 3; id++) assertTrue(c.isIgnored(id));
    }

    @Test
    public void aBlowGivenBetweenThemKeepsTheFight() {
        CombatCommit c = new CombatCommit();
        step(c, 0, THREE);
        assertEquals(Mode.FIGHT, c.mode());
        stall(c, 400, THREE);
        c.struck();
        stall(c, 800, THREE);
        assertEquals(Mode.FIGHT, c.mode());
    }

    @Test
    public void aBlockedBlowBetweenThemKeepsTheFight() {
        CombatCommit c = new CombatCommit();
        step(c, 0, THREE);
        stall(c, 400, THREE);
        c.shieldBlocked(3, 500);
        step(c, 500, THREE);
        stall(c, 800, THREE);
        assertNotEquals(Mode.NONE, c.mode());
    }

    @Test
    public void aCubeThatHasClimbedUpIsFoughtAgain() {
        CombatCommit c = new CombatCommit();
        step(c, 0, THREE);
        stall(c, 400, THREE);
        stall(c, 800, THREE);
        List<Foe> up = List.of(cube(1, 2.5, NEVER), cube(2, 2.5, NEVER), cube(3, 0, NEVER));
        for (long t = 801; t < 801 + RimChain.UP_TICKS; t++) assertEquals(Mode.NONE, mode(c, t, up));
        assertEquals(Mode.FIGHT, mode(c, 801 + RimChain.UP_TICKS, up));
        assertEquals(3, c.targetId());
    }

    @Test
    public void aHopFromBelowDoesNotTakeThemUpAgain() {
        CombatCommit c = new CombatCommit();
        step(c, 0, THREE);
        stall(c, 400, THREE);
        stall(c, 800, THREE);
        for (long t = 801; t < 810; t++) assertEquals(Mode.NONE, mode(c, t, List.of(cube(3, 0.5, NEVER))));
        for (long t = 810; t < 830; t++) assertEquals(Mode.NONE, mode(c, t, List.of(cube(3, 3, NEVER))));
    }

    private static Mode mode(CombatCommit c, long now, List<Foe> foes) {
        step(c, now, foes);
        return c.mode();
    }

    @Test
    public void aRowNeedsTheSameSpotAndNoPause() {
        RimChain r = new RimChain();
        assertFalse(r.stalled(0, 400, 0, 64, 0));
        assertFalse("four blocks on", r.stalled(401, 800, 4, 64, 0));
        assertFalse("six seconds later", r.stalled(920, 1300, 4, 64, 0));
        assertTrue(r.stalled(1301, 1700, 4, 64, 0));
        assertTrue("the count stays for a newcomer", r.stalled(1750, 2100, 4, 64, 0));
        assertTrue(r.goes(2, 2, NEVER, 2100));
        assertFalse("on our level", r.goes(2, 1, NEVER, 2100));
        assertFalse("it hit in this row", r.goes(2, 2, 300, 2100));
    }
}
