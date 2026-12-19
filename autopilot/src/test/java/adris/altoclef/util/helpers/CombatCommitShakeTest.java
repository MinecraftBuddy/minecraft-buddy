package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// (wither_run_shake) a run from wither skeletons that is clear at 12 goes on while one is still after the buddy, 6 s at most
public class CombatCommitShakeTest {

    private static final long NEVER = CombatCommit.NEVER;

    private Path tuning;
    private String was;

    @Before
    public void aTuningFileOfItsOwn() throws Exception {
        was = System.getProperty("buddy.tuning");
        tuning = Files.createTempFile("tuning", ".properties");
        System.setProperty("buddy.tuning", tuning.toString());
    }

    @After
    public void theOldOneBack() throws Exception {
        Files.writeString(tuning, "");
        Tuning.now("wither_run_shake", 0);
        Files.deleteIfExists(tuning);
        if (was == null) System.clearProperty("buddy.tuning");
        else System.setProperty("buddy.tuning", was);
    }

    private void on() throws Exception {
        Files.writeString(tuning, "wither_run_shake=1");
        assertEquals(1, Tuning.now("wither_run_shake", 0), 0);
    }

    private static Foe wither(int id, double distance) {
        return new Foe(id, distance, false, false, NEVER, Kind.NORMAL, Double.POSITIVE_INFINITY, true, NEVER).withWither(true);
    }

    private static Foe zombie(double distance) {
        return new Foe(9, distance, false, false, NEVER, Kind.NORMAL, Double.POSITIVE_INFINITY, true, NEVER);
    }

    private static Tick tick(long now, double x, Foe... foes) {
        return new Tick(now, 20, x, 0, List.of(foes), null, Way.NONE, true);
    }

    // a run begun on a pack at 3 and 3.5, then 25 blocks out with these about from tick 1: the tick it ended as clear
    private static long clearAt(CombatCommit c, long until, Foe... after) {
        assertEquals(Event.RUN_START, c.step(tick(0, 0, wither(1, 3), wither(2, 3.5))));
        for (long t = 1; t < 400; t++) {
            // (a block on every tick: a run that gains no ground is stuck, not this rule's business)
            Event e = c.step(t <= until ? tick(t, 25 + t, after) : tick(t, 25 + t));
            if (e == Event.RUN_CLEAR) return t;
            assertEquals("tick " + t, Event.NONE, e);
            assertEquals(Mode.RUN, c.mode());
        }
        throw new AssertionError("never clear");
    }

    @Test
    public void offTheRunIsOverWithThePackAtThirteen() {
        assertEquals(0.0, Tuning.DEFAULTS.get("wither_run_shake"), 0);
        CombatCommit c = new CombatCommit();
        assertEquals(1 + CombatCommit.RUN_CLEAR_TICKS, clearAt(c, 400, wither(1, 13)));
        assertFalse(c.shaking());
    }

    @Test
    public void onItGoesOnTillNoneIsAfterTheBuddy() throws Exception {
        on();
        CombatCommit c = new CombatCommit();
        // after the buddy up to tick 70: over two seconds later
        assertEquals(70 + CombatCommit.RUN_CLEAR_TICKS, clearAt(c, 70, wither(1, 13)));
        assertFalse("the leg is over with the run", c.shaking());
        assertTrue(c.takePackNote().contains("run shake over, none after the buddy"));
    }

    @Test
    public void stillFollowedItIsOverAtItsOwnCap() throws Exception {
        on();
        assertEquals(1 + CombatCommit.RUN_CLEAR_TICKS + CombatCommit.SHAKE_CAP, clearAt(new CombatCommit(), 400, wither(1, 13)));
    }

    @Test
    public void noneListedOrAnotherMobKeepsTheOldEnd() throws Exception {
        on();
        // (the pack was last listed at the start: two seconds later nothing is after the buddy)
        assertEquals(1 + CombatCommit.RUN_CLEAR_TICKS, clearAt(new CombatCommit(), 0));
        assertEquals(1 + CombatCommit.RUN_CLEAR_TICKS, clearAt(new CombatCommit(), 400, zombie(13)));
    }

    @Test
    public void closerThanTwelveItIsTheRunAsBefore() throws Exception {
        on();
        CombatCommit c = new CombatCommit();
        assertEquals(Event.RUN_START, c.step(tick(0, 0, wither(1, 3), wither(2, 3.5))));
        for (long t = 1; t < 100; t++) assertEquals(Event.NONE, c.step(tick(t, 25 + t, wither(1, 10))));
        assertFalse(c.shaking());
    }
}
