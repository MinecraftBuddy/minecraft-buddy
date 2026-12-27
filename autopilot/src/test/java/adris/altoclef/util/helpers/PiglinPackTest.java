package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import adris.altoclef.util.helpers.CombatCommit.Why;
import adris.altoclef.util.helpers.PiglinPack.Seen;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static adris.altoclef.util.helpers.PackWayOut.Answer.OPEN;
import static adris.altoclef.util.helpers.PackWayOut.Answer.SHUT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (zp_pack_seen, zp_pack_run) angry zombified piglins closing in are after the buddy before the first blow; from a pack of adults
// the buddy runs at any hp where there is open ground, a single one or a baby stays the corner fight
public class PiglinPackTest {

    private static final double NONE = Double.POSITIVE_INFINITY;

    private static Seen at(int id, double x, boolean angry) {
        return new Seen(id, x, 64, 0, Math.abs(x), angry);
    }

    // n of them walking in from x at blocks a tick, for ticks
    private static PiglinPack walk(int n, double x, double step, int ticks, boolean angry) {
        PiglinPack p = new PiglinPack();
        for (int t = 0; t <= ticks; t++) {
            List<Seen> seen = new ArrayList<>();
            for (int i = 0; i < n; i++) seen.add(at(i + 1, x + i - t * step, angry));
            p.tick(t, seen, 0, 64, 0);
        }
        return p;
    }

    @Test
    public void bothOnByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.SEEN), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.RUN), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.GUARD), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.BLADE), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.STAND), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.EARLY), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.NO_PERCH), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.PRICE), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get(PiglinPack.NEXT), 0);
    }

    @Test
    public void anAngryPackClosingIsAfterTheBuddy() {
        PiglinPack p = walk(5, 14, 0.17, 20, true);
        assertEquals(5, p.after().size());
        assertTrue(p.isPack());
        assertEquals(14 - 20 * 0.17, p.nearest(), 1e-9);
    }

    @Test
    public void calmOnesStandingOnesAndFarOnesAreNot() {
        assertTrue(walk(5, 14, 0.17, 20, false).after().isEmpty());
        assertTrue(walk(5, 10, 0, 40, true).after().isEmpty());
        assertTrue(walk(5, 23, 0.17, 20, true).after().isEmpty());
        // after something else: they walk off
        assertTrue(walk(5, 8, -0.17, 20, true).after().isEmpty());
        assertFalse(walk(2, 14, 0.17, 20, true).isPack());
    }

    // realfort-wegrennen-proef r9: known out of reach while angry, a pack again the moment it is near, forgotten when calm or gone
    @Test
    public void aFarOneIsKnownWhileAngry() {
        PiglinPack p = walk(3, 14, 0.17, 20, true);
        p.tick(21, List.of(at(1, 30, true), at(2, 31, true), at(3, 32, true)), 0, 64, 0);
        assertFalse(p.isPack());
        assertEquals(3, p.known());
        p.tick(22, List.of(at(1, 22, true), at(2, 22, true), at(3, 23, true)), 0, 64, 0);
        assertTrue(p.isPack());
        p.tick(23, List.of(at(1, 30, false), at(2, 31, true)), 0, 64, 0);
        assertEquals(1, p.known());
        p.tick(24, List.of(), 0, 64, 0);
        assertEquals(0, p.known());
        // never after the buddy: not known either
        assertEquals(0, walk(5, 40, 0.17, 20, true).known());
    }

    @Test
    public void itHoldsWhileAngryAndEndsWithIt() {
        PiglinPack p = walk(3, 14, 0.17, 20, true);
        // standing still beside us it is still after us
        for (int t = 21; t < 60; t++) p.tick(t, List.of(at(1, 3, true), at(2, 4, true), at(3, 5, true)), 0, 64, 0);
        assertEquals(Set.of(1, 2, 3), p.after());
        p.tick(60, List.of(at(1, 3, false), at(2, 4, true)), 0, 64, 0);
        assertEquals(Set.of(2), p.after());
        assertEquals(4, p.nearest(), 0);
    }

    // ---- the machine

    // an adult that hit us, as fast as FAST_MOB_SPEED
    private static Foe adult(int id, double distance) {
        return new Foe(id, distance, false, false, 3).withFast(true);
    }

    private static Tick tick(long now, float hp, Foe target, Foe... foes) {
        return new Tick(now, hp, 0, 0, List.of(foes), target, Way.NONE, true);
    }

    private static CombatCommit told(double nearest, Integer... run) {
        CombatCommit c = new CombatCommit();
        c.piglinFacts(nearest, Set.of(run));
        return c;
    }

    @Test
    public void fromAPackWithAWayOutItIsTheRunAtAnyHp() {
        CombatCommit c = told(2, 1, 2, 3);
        assertEquals(Event.RUN_START, c.step(tick(0, 18, null, adult(1, 2), adult(2, 2.5), adult(3, 3))));
        assertEquals(Why.CROWD, c.why());
    }

    @Test
    public void withNoWayOutItIsTheCornerFightAsBefore() {
        CombatCommit c = told(2);
        assertEquals(Event.RUN_TO_FIGHT, c.step(tick(0, 18, null, adult(1, 2), adult(2, 2.5), adult(3, 3))));
        assertTrue(c.cornered());
    }

    @Test
    public void aBabyAmongThemStaysTheCornerFight() {
        CombatCommit c = told(2, 1, 2, 3);
        assertEquals(Event.RUN_TO_FIGHT, c.step(tick(0, 18, null, adult(1, 2), adult(2, 2.5), adult(3, 3), adult(4, 2))));
        assertEquals(4, c.targetId());
    }

    // the run from the pack, 30 blocks out, nothing in the foe list any more
    private static Event runOut(CombatCommit c, long from, long to, double nearest) {
        Event last = Event.NONE;
        for (long t = from; t <= to && c.mode() == Mode.RUN; t++) {
            c.piglinFacts(nearest, Set.of(1, 2, 3));
            last = c.step(new Tick(t, 18, 30, 0, List.of(), null, Way.NONE, true));
        }
        return last;
    }

    @Test
    public void theRunIsNotClearWhileThePackComesOn() {
        CombatCommit c = told(2, 1, 2, 3);
        c.step(tick(0, 18, null, adult(1, 2), adult(2, 2.5), adult(3, 3)));
        assertEquals(Mode.RUN, c.mode());
        runOut(c, 1, 60, 9);
        assertEquals(Mode.RUN, c.mode());
        assertEquals(Event.RUN_CLEAR, runOut(c, 61, 120, NONE));
    }

    @Test
    public void theRunKeepsTheWheelOverAFire() {
        assertTrue(PiglinPack.runKeepsWheel(true, true, 3, false, 20));
        assertFalse(PiglinPack.runKeepsWheel(true, true, 3, true, 20));
        assertFalse(PiglinPack.runKeepsWheel(true, true, 3, false, 8));
        assertFalse(PiglinPack.runKeepsWheel(true, true, 2, false, 20));
        assertFalse(PiglinPack.runKeepsWheel(true, false, 5, false, 20));
        assertFalse(PiglinPack.runKeepsWheel(false, true, 5, false, 20));
    }

    @Test
    public void aCalmPiglinKeepsTheSwordDownOnlyWithNoPackNear() {
        assertTrue(PiglinPack.bladeAmong(true, 4));
        assertFalse(PiglinPack.bladeAmong(true, 4.1));
        assertFalse(PiglinPack.bladeAmong(false, 2));
    }

    // ---- the next one

    @Test
    public void theNextOneIsTheNearestAfterTheBuddyInReachWithALine() {
        PiglinPack p = walk(3, 14, 0.17, 20, true);
        List<Seen> seen = List.of(at(1, 2.5, true), at(2, 1.5, true), at(3, 2, true), at(9, 1, true), at(10, 1, false));
        p.tick(21, seen, 0, 64, 0);
        assertEquals(2, p.next(seen, id -> true));
        assertEquals(3, p.next(seen, id -> id != 2));
        assertEquals(-1, p.next(List.of(at(1, 3.5, true)), id -> true));
    }

    @Test
    public void theLastTwoOfAPackKeepTheGuard() {
        PiglinPack p = walk(3, 14, 0.17, 20, true);
        assertTrue(p.guarded(false));
        p.tick(21, List.of(at(1, 3, true)), 0, 64, 0);
        assertTrue(p.guarded(true));
        assertFalse(p.guarded(false));
        p.tick(22, List.of(at(1, 3, false)), 0, 64, 0);
        assertFalse(p.guarded(true));
        // two that never were three
        assertFalse(walk(2, 14, 0.17, 20, true).guarded(true));
    }

    // ---- the run before the first blow

    // nothing in the foe list, the pack coming on from far
    private static Event early(CombatCommit c, int size, double nearest, double closing, boolean walking, boolean open, long from, long to) {
        Event last = Event.NONE;
        for (long t = from; t <= to && c.mode() == Mode.NONE; t++) {
            c.piglinFacts(nearest, open ? Set.of(1, 2, 3) : Set.of());
            c.piglinPack(size, closing, walking);
            last = c.step(new Tick(t, 20, 0, 0, List.of(), null, Way.NONE, true));
        }
        return last;
    }

    @Test
    public void theRunBeginsBeforeTheFirstBlow() {
        CombatCommit c = new CombatCommit();
        assertEquals(Event.RUN_START, early(c, 3, 8, 2, false, true, 0, 20));
        assertEquals(Why.CROWD, c.why());
        assertNotNull(c.takePackNote());
        // no foe of its own: it goes on while they come, and is clear once they are gone
        runOut(c, 21, 80, 9);
        assertEquals(Mode.RUN, c.mode());
        assertEquals(Event.RUN_CLEAR, runOut(c, 81, 140, NONE));
        // not again at once
        assertEquals(Event.NONE, early(c, 3, 8, 2, false, true, 141, 400));
        assertEquals(Event.RUN_START, early(c, 3, 8, 2, false, true, 401, 700));
    }

    @Test
    public void noEarlyRunWithoutAWayAPackOrAReason() {
        assertEquals(Event.NONE, early(new CombatCommit(), 3, 8, 2, false, false, 0, 40));
        assertEquals(Event.NONE, early(new CombatCommit(), 3, 3.5, 2, false, true, 0, 40));
        assertEquals(Event.NONE, early(new CombatCommit(), 3, 12.5, 2, false, true, 0, 40));
        assertEquals(Event.NONE, early(new CombatCommit(), 3, 8, 0.5, false, true, 0, 40));
        // led away over the trail already
        assertEquals(Event.NONE, early(new CombatCommit(), 3, 8, 2, true, true, 0, 40));
        // the way open for one look only
        assertEquals(Event.NONE, early(new CombatCommit(), 3, 8, 2, false, true, 0, 4));
    }

    @Test
    public void theNearestOnesClosingIsTold() {
        assertEquals(3.4, walk(5, 14, 0.17, 20, true).nearestClosing(), 0.2);
        assertEquals(0, new PiglinPack().nearestClosing(), 0);
    }

    // ---- the guard

    @Test
    public void theShieldGoesUpForTheNearestAtFourAndTurnsWithThem() {
        PiglinPack.Guard g = new PiglinPack.Guard();
        assertEquals(-1, g.step(0, 1, 4.5, true));
        assertEquals(1, g.step(1, 1, 3.9, true));
        // another one is nearer now
        assertEquals(2, g.step(10, 2, 2, true));
        assertEquals(9, g.held(10));
        // the fight takes over
        assertEquals(-1, g.step(11, 2, 1.5, false));
        assertEquals(2, g.step(30, 2, 1.5, true));
    }

    @Test
    public void heldInVainItRests() {
        PiglinPack.Guard g = new PiglinPack.Guard();
        assertEquals(1, g.step(0, 1, 3, true));
        assertEquals(1, g.step(PiglinPack.Guard.HOLD - 1, 1, 3, true));
        assertEquals(-1, g.step(PiglinPack.Guard.HOLD, 1, 3, true));
        assertEquals(-1, g.step(PiglinPack.Guard.HOLD + PiglinPack.Guard.REST - 1, 1, 3, true));
        assertEquals(1, g.step(PiglinPack.Guard.HOLD + PiglinPack.Guard.REST, 1, 3, true));
        // it walked off
        assertEquals(-1, g.step(PiglinPack.Guard.HOLD + PiglinPack.Guard.REST + 1, 1, 6.1, true));
    }

    @Test
    public void withOneInTouchTheShieldStaysLonger() {
        PiglinPack.Guard g = new PiglinPack.Guard();
        assertEquals(1, g.step(0, 1, 3, true));
        assertEquals(1, g.step(PiglinPack.Guard.HOLD, 1, 0.9, true));
        assertEquals(1, g.step(PiglinPack.Guard.HOLD_TOUCH - 1, 1, 0.9, true));
        assertEquals(-1, g.step(PiglinPack.Guard.HOLD_TOUCH, 1, 0.9, true));
    }

    @Test
    public void theNearestIsNamed() {
        PiglinPack p = walk(3, 14, 0.17, 20, true);
        assertEquals(1, p.nearestId());
        assertEquals(-1, new PiglinPack().nearestId());
    }

    // ---- the stand

    @Test
    public void theCornerIsHeldWhileTheyAreAtIt() {
        PiglinPack.Stand s = new PiglinPack.Stand();
        // none has been in contact yet
        assertEquals(false, s.hold(0, true, 3.5, 4));
        assertEquals(true, s.hold(1, true, 1.2, 4));
        // the target stands off, others are near
        assertEquals(true, s.hold(20, true, 3.5, 4));
        // on open ground there is no corner to keep, and with two of them no pack
        assertEquals(false, s.hold(21, true, 1.2, 2));
        assertEquals(false, s.hold(22, false, 1.2, 4));
        // none gets here any more
        assertEquals(false, s.hold(21 + PiglinPack.Stand.ALONE + 1, true, 3.5, 4));
        assertEquals(false, s.hold(90, true, 6, 4));
    }

    // ---- the lines

    @Test
    public void anEpisodeSaysWhatItCostAndWhenTheRunCame() {
        PiglinPack.Episode e = new PiglinPack.Episode();
        assertNull(e.tick(0, false, 0, NONE, SHUT, 20, false));
        assertEquals("piglin pack: 5 angry zombified piglins after the buddy, nearest 14.0, way out open, hp 20.0",
                e.tick(1, true, 5, 14, OPEN, 20, false));
        assertNull(e.tick(41, true, 5, 2, OPEN, 17, false));
        assertNull(e.tick(61, true, 5, 2, OPEN, 17, true));
        assertNull(e.tick(81, true, 5, 4, OPEN, 14, true));
        String line = e.tick(1 + PiglinPack.EPISODE, true, 4, 20, OPEN, 15, false);
        assertNotNull(line);
        assertEquals("piglin pack over: alive after 40.0 s, 5 at most from 14.0, way open, hp 20.0 to 15.0, lost 6.0 in 2, "
                + "first after 2.0 s, run after 3.0 s at 17.0 hp, 1 before it, way open", line);
        // the same pack is not told again until it is gone
        assertNull(e.tick(900, true, 4, 9, OPEN, 15, false));
        assertNull(e.tick(901, false, 0, NONE, SHUT, 15, false));
        assertNotNull(e.tick(902, true, 3, 12, SHUT, 15, false));
    }
}
