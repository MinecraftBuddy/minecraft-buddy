package adris.altoclef.util.helpers;

import static adris.altoclef.util.helpers.CombatCommit.NEVER;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Skel;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import adris.altoclef.util.helpers.CombatCommit.Why;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// Tuning witch_run_cover (off by default): a run from a witch turns into the strike, else the dug-in cover, once what refused
// them at its start is gone (two deaths of 21 and 22 Dec 2026, 19 and 25 s run in the witch's line)
public class CombatCommitWitchRunTurnsTest {

    private static final long NOW = 1000;
    private static final int WITCH = 40;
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
        Tuning.now("witch_run_cover", 0);
        Files.deleteIfExists(tuning);
        if (tuningWas == null) {
            System.clearProperty("buddy.tuning");
        } else {
            System.setProperty("buddy.tuning", tuningWas);
        }
        Tuning.now("witch_run_cover", 0);
    }

    private void set(boolean on) throws Exception {
        Files.writeString(tuning, "witch_run_cover=" + (on ? 1 : 0) + "\n");
        Tuning.now("witch_run_cover", 0);
    }

    private static Foe witch(double distance, long sinceHit) {
        return new Foe(WITCH, distance, true, false, sinceHit, Kind.LOBBER, distance - 0.5, true, NEVER);
    }

    private static Foe creeper(double distance) {
        return new Foe(9, distance, false, true, NEVER);
    }

    private static Foe zombie(double distance) {
        return new Foe(4, distance, false, false, NEVER, Kind.NORMAL, distance - 0.5);
    }

    private static Tick tick(long now, float hp, Foe... foes) {
        return new Tick(now, hp, 0, 0, List.of(foes), null, Way.NONE, true, false);
    }

    private static CombatCommit machine(boolean blade, boolean dig) {
        CombatCommit c = new CombatCommit();
        c.witchNoMelee(true);
        c.witchMeleeFacts(true, false);
        c.skelFacts(new Skel(Set.of(), Set.of(), false, false, 0, true, SkelCover.CLOSE_HP, SkelCover.RANGE, dig, false, true,
                Set.of(WITCH), false));
        c.fleeFacts(true, blade, false, SkelCover.HP_LINE);
        c.witchStrikeFacts(true, true, Long.MIN_VALUE / 2, blade, false, false, false);
        return c;
    }

    // a witch's hit with a creeper close: neither the strike nor the cover, the run
    private static CombatCommit running(boolean blade) {
        CombatCommit c = machine(blade, true);
        assertEquals(Event.RUN_START, c.step(tick(NOW, 19, witch(9, 1), creeper(4))));
        assertEquals(Why.LOBBER, c.why());
        c.takeNote();
        return c;
    }

    @Test
    public void theCreeperGoneIsTheStrike() {
        CombatCommit c = running(true);
        for (int i = 1; i < CombatCommit.TURN_STRIKE_TICKS; i++) {
            c.step(tick(NOW + i, 19, witch(9, i)));
            assertEquals("tick " + i, Mode.RUN, c.mode());
        }
        assertEquals(Event.FIGHT_START, c.step(tick(NOW + 5, 19, witch(9, 6))));
        assertEquals(Mode.FIGHT, c.mode());
        assertEquals(WITCH, c.targetId());
        assertTrue(c.strikeFromRun());
        String note = c.takeNote();
        assertTrue(note, note.startsWith("witch_run_cover: the strike") && note.contains("a creeper 4.0 blocks off"));
    }

    @Test
    public void withNoBladeItIsTheCoverOnceTheRunIsOldEnough() {
        CombatCommit c = running(false);
        for (int i = 1; i < CombatCommit.TURN_RUN_TICKS; i++) {
            c.step(tick(NOW + i, 14, witch(9, i)));
            assertEquals("tick " + i, Mode.RUN, c.mode());
        }
        assertEquals(Event.RUN_TO_COVER, c.step(tick(NOW + CombatCommit.TURN_RUN_TICKS, 14, witch(9, 40))));
        assertEquals(Mode.NONE, c.mode());
        assertFalse(c.strikeFromRun());
        // the next run from it keeps running: one hand-over in TURN_AGAIN_TICKS
        long n = NOW + CombatCommit.TURN_RUN_TICKS + CombatCommit.COOLDOWN + 1;
        assertEquals(Event.RUN_START, c.step(tick(n, 14, witch(9, 1), creeper(4))));
        for (int i = 1; i <= 80; i++) assertNotEquals("tick " + i, Event.RUN_TO_COVER, c.step(tick(n + i, 14, witch(9, i))));
    }

    @Test
    public void offTheGroundTheCoverWaits() {
        CombatCommit c = running(false);
        c.fleeFacts(false, false, false, SkelCover.HP_LINE);
        for (int i = 1; i <= 60; i++) c.step(tick(NOW + i, 14, witch(9, i)));
        assertEquals(Mode.RUN, c.mode());
        c.fleeFacts(true, false, false, SkelCover.HP_LINE);
        assertEquals(Event.RUN_TO_COVER, c.step(tick(NOW + 61, 14, witch(9, 61))));
    }

    @Test
    public void aFlickerOfThreeTicksTurnsNothing() {
        CombatCommit c = running(true);
        for (int i = 1; i <= 80; i++) {
            if (i % 4 == 0) c.step(tick(NOW + i, 19, witch(9, i), creeper(4)));
            else c.step(tick(NOW + i, 19, witch(9, i)));
            assertEquals("tick " + i, Mode.RUN, c.mode());
        }
    }

    @Test
    public void aZombieNearTheOpenHoleOrLowHpKeepsTheRun() {
        CombatCommit c = running(false);
        for (int i = 1; i <= 80; i++) c.step(tick(NOW + i, 14, witch(9, i), zombie(5)));
        assertEquals(Mode.RUN, c.mode());
        CombatCommit low = running(false);
        String said = null;
        for (int i = 1; i <= 80; i++) {
            low.step(tick(NOW + i, 7, witch(9, i)));
            String note = low.takeNote();
            if (note != null && note.startsWith("witch_run_cover")) {
                assertEquals(null, said);
                said = note;
            }
        }
        assertEquals(Mode.RUN, low.mode());
        assertTrue(said, said != null && said.contains("no cover under 8 hp"));
    }

    @Test
    public void offTheRunGoesOn() throws Exception {
        set(false);
        CombatCommit c = running(true);
        for (int i = 1; i <= 80; i++) c.step(tick(NOW + i, 19, witch(9, i)));
        assertEquals(Mode.RUN, c.mode());
    }
}
