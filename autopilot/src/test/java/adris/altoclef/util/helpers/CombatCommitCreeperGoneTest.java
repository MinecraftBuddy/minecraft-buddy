package adris.altoclef.util.helpers;

import static adris.altoclef.util.helpers.CombatCommit.NEVER;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import adris.altoclef.util.helpers.CombatCommit.Why;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// Tuning creeper_gone_run_end (on by default): the run for a creeper that keeps coming back ends once that creeper is gone
// and a witch is still about, instead of running on in the witch's line (mobs18 r44, 20 Dec 2026)
public class CombatCommitCreeperGoneTest {

    private static final long NOW = 1000;
    private Path tuning;
    private String tuningWas;

    @Before
    public void on() throws Exception {
        tuningWas = System.getProperty("buddy.tuning");
        tuning = Files.createTempFile("tuning", ".properties");
        System.setProperty("buddy.tuning", tuning.toString());
        set(true);
    }

    @After
    public void off() throws Exception {
        Files.writeString(tuning, "");
        Tuning.now("creeper_gone_run_end", 0);
        Files.deleteIfExists(tuning);
        if (tuningWas == null) {
            System.clearProperty("buddy.tuning");
        } else {
            System.setProperty("buddy.tuning", tuningWas);
        }
        Tuning.now("creeper_gone_run_end", 0);
    }

    private void set(boolean on) throws Exception {
        Files.writeString(tuning, "creeper_gone_run_end=" + (on ? 1 : 0) + "\n");
        Tuning.now("creeper_gone_run_end", 0);
    }

    private static Foe creeper(double distance) {
        return new Foe(9, distance, false, true, NEVER);
    }

    private static Foe witch(double distance) {
        return new Foe(40, distance, true, false, 20, Kind.LOBBER, Double.POSITIVE_INFINITY, true, NEVER);
    }

    private static Tick tick(long now, boolean repeat, Foe... foes) {
        return new Tick(now, 14, 0, 0, List.of(foes), null, Way.NONE, true, false, repeat);
    }

    private static CombatCommit running() {
        CombatCommit c = new CombatCommit();
        c.fleeFacts(true, false, false, SkelCover.HP_LINE);
        assertEquals(Event.RUN_START, c.step(tick(NOW, true, creeper(2.5), witch(9))));
        assertEquals(Why.REPEAT_CREEPER, c.why());
        return c;
    }

    @Test
    public void theCreeperGoneWithTheWitchStillAboutEndsTheRun() {
        CombatCommit c = running();
        assertEquals(Event.NONE, c.step(tick(NOW + 1, false, creeper(4), witch(9))));
        assertEquals(Mode.RUN, c.mode());
        assertEquals(Event.RUN_CLEAR, c.step(tick(NOW + 2, false, witch(9))));
        assertEquals(Mode.NONE, c.mode());
    }

    @Test
    public void offTheRunGoesOnInTheWitchsLine() throws Exception {
        set(false);
        CombatCommit c = running();
        c.step(tick(NOW + 1, false, witch(9)));
        assertEquals(Mode.RUN, c.mode());
    }

    // (creeper_alive_run) the reach check ignores the creeper, the list has none, and it is 11 blocks back
    @Test
    public void aCreeperOnlyIgnoredIsNotGone() {
        CombatCommit c = running();
        c.creeperAlive(true);
        c.step(tick(NOW + 1, false, witch(9)));
        assertEquals(Mode.RUN, c.mode());
        c.creeperAlive(false);
        assertEquals(Event.RUN_CLEAR, c.step(tick(NOW + 2, false, witch(9))));
    }

    // ended in the water it would lead to a cover that cannot be dug there
    @Test
    public void afloatTheRunGoesOnUntilThereIsGround() {
        CombatCommit c = running();
        c.fleeFacts(false, false, false, SkelCover.HP_LINE);
        c.step(tick(NOW + 1, false, witch(9)));
        assertEquals(Mode.RUN, c.mode());
        c.fleeFacts(true, false, false, SkelCover.HP_LINE);
        assertEquals(Event.RUN_CLEAR, c.step(tick(NOW + 2, false, witch(9))));
    }

    @Test
    public void withNoWitchTheRunEndsAsBefore() {
        CombatCommit c = running();
        c.step(tick(NOW + 1, false));
        assertEquals(Mode.RUN, c.mode());
    }

    // the run got nowhere because its creeper blew at once: the next creeper that comes back is still a run, not a fight
    @Test
    public void aRunEndedSoDoesNotMakeTheNextRepeatAFight() {
        CombatCommit c = running();
        assertEquals(Event.RUN_CLEAR, c.step(tick(NOW + 1, false, witch(9))));
        long n = NOW + 2 + CombatCommit.COOLDOWN;
        assertEquals(Event.RUN_START, c.step(tick(n, true, creeper(2.5))));
        assertEquals(Why.REPEAT_CREEPER, c.why());
    }

    @Test
    public void theFoeListTest() {
        assertTrue(CombatCommit.creeperGoneWitchStays(List.of(witch(9))));
        assertFalse(CombatCommit.creeperGoneWitchStays(List.of(witch(9), creeper(12))));
        assertFalse(CombatCommit.creeperGoneWitchStays(List.of()));
    }
}
