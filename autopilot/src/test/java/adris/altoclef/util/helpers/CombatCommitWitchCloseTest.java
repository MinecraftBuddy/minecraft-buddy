package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import java.util.List;
import java.util.Set;
import org.junit.Test;

// (witch_close_fight) a witch within 4 with a line is fought before any cover or run, and the fight is not left for low hp while
// it stays within 5 with a line: the draw run at 6.8 hp took the witch cover with the witch 1.2 to 1.9 off, its hands off while
// the pillbox went in, and the witch's harming potions killed it. never from a shut box, under weakness, with a creeper close or
// another shooter's line, and the witch is never walked after
public class CombatCommitWitchCloseTest {

    private static final long NEVER = CombatCommit.NEVER;
    private static final long NOW = 1000;
    private static final int WITCH = 9;
    private static final int SKELETON = 6;
    private static final int CREEPER = 7;

    // a witch that hit us sinceHit ago, with a line or not; reach: the gap to its box
    private static Foe witch(double distance, boolean line) {
        return new Foe(WITCH, distance, true, false, 20, Kind.LOBBER, distance - 0.5, line, NEVER);
    }

    private static Foe skeleton(double distance) {
        return new Foe(SKELETON, distance, true, false, NEVER, Kind.NORMAL, Double.POSITIVE_INFINITY, true, NEVER);
    }

    private static Foe creeper(double distance) {
        return new Foe(CREEPER, distance, false, true, NEVER, Kind.NORMAL, distance - 0.5);
    }

    private static Tick tick(long now, float hp, Foe target, Foe... foes) {
        return new Tick(now, hp, 0, 0, List.of(foes), target, Way.NONE, true, false);
    }

    // the cover takes the buddy and the ground digs (the witch cover is to be had), shut in it or not
    private static CombatCommit.Skel facts(boolean shut) {
        return new CombatCommit.Skel(Set.of(), Set.of(), true, false, 0, true, SkelCover.CLOSE_HP, SkelCover.RANGE, true, false, true,
                Set.of(WITCH), shut);
    }

    // witch_no_melee and witch_melee_reach on as the brain hands them in; witch_close_fight on or off, a blade, weakness
    private static CombatCommit machine(CombatCommit.Skel facts, boolean close, boolean blade, boolean weak) {
        CombatCommit c = new CombatCommit();
        c.witchNoMelee(true);
        c.witchMeleeFacts(true, false);
        c.witchCloseFacts(close, blade, weak);
        c.skelFacts(facts);
        return c;
    }

    @Test
    public void theRule() {
        // the draw run: 1.5 off with a line, a blade, nothing else
        assertTrue(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, false, true, false, false, false, false, false));
        assertTrue(WitchRules.closeFight(true, 4, WitchRules.CLOSE_RANGE, true, false, true, false, false, false, false, false));
        // the key off, past 4 (kept to 5 in the fight), no line, shut in, no blade, weak, a creeper close, lava
        assertFalse(WitchRules.closeFight(false, 1.5, WitchRules.CLOSE_RANGE, true, false, true, false, false, false, false, false));
        assertFalse(WitchRules.closeFight(true, 4.5, WitchRules.CLOSE_RANGE, true, false, true, false, false, false, false, false));
        assertTrue(WitchRules.closeFight(true, 4.5, WitchRules.CLOSE_KEEP, true, false, true, false, false, false, false, false));
        assertFalse(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, false, false, true, false, false, false, false, false));
        assertFalse(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, true, true, false, false, false, false, false));
        assertFalse(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, false, false, false, false, false, false, false));
        assertFalse(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, false, true, true, false, false, false, false));
        assertFalse(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, false, true, false, true, false, false, false));
        assertFalse(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, false, true, false, false, true, false, false));
        // another shooter's line: no, unless stuck
        assertFalse(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, false, true, false, false, false, true, false));
        assertTrue(WitchRules.closeFight(true, 1.5, WitchRules.CLOSE_RANGE, true, false, true, false, false, false, true, true));
    }

    @Test
    public void theDrawRunsWitchIsFoughtNotCoveredFrom() {
        CombatCommit c = machine(facts(false), true, true, false);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, 6.8f, null, witch(1.5, true))));
        assertEquals(WITCH, c.targetId());
        assertTrue(c.takeNote().startsWith("witch_close_fight: a witch 1.5 blocks off with a line"));
        // the switch off: the witch cover in place of the run, as before
        CombatCommit off = machine(facts(false), false, true, false);
        assertEquals(Event.NONE, off.step(tick(NOW, 6.8f, null, witch(1.5, true))));
        assertEquals(Mode.NONE, off.mode());
        assertEquals("witch cover instead of a run [LOW_HP]", off.takeNote());
    }

    @Test
    public void noFightWhereTheRuleDoesNotHold() {
        // shut in the cover: never out of a shut box
        assertNoCloseFight(machine(facts(true), true, true, false), witch(1.5, true));
        // weakness on the buddy, no blade, past 4, no line
        assertNoCloseFight(machine(facts(false), true, true, true), witch(1.5, true));
        assertNoCloseFight(machine(facts(false), true, false, false), witch(1.5, true));
        assertNoCloseFight(machine(facts(false), true, true, false), witch(4.5, true));
        assertNoCloseFight(machine(facts(false), true, true, false), witch(1.5, false));
        // a skeleton with a line, a creeper within 8
        assertNoCloseFight(machine(facts(false), true, true, false), witch(1.5, true), skeleton(12));
        assertNoCloseFight(machine(facts(false), true, true, false), witch(1.5, true), creeper(6));
    }

    private static void assertNoCloseFight(CombatCommit c, Foe... foes) {
        c.step(tick(NOW, 6.8f, null, foes));
        String note = c.takeNote();
        assertFalse(note, note != null && note.startsWith("witch_close_fight"));
        assertFalse(c.mode() == Mode.FIGHT && c.targetId() == WITCH);
    }

    // the fight goes on at low hp with the witch in reach, its throws landing; it is not left for the cover or a run
    @Test
    public void theFightIsNotLeftForLowHpWhileTheWitchIsClose() {
        CombatCommit c = machine(facts(false), true, true, false);
        Foe w = witch(1.5, true);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, 6.8f, null, w)));
        for (long now = NOW + 1; now <= NOW + 40; now++) {
            float hp = 6.8f - (now - NOW) * 0.1f;
            Event e = c.step(tick(now, hp, w, w));
            assertNotEquals(Event.FIGHT_TO_RUN, e);
            assertNotEquals(Event.FIGHT_TO_COVER, e);
            assertEquals(Mode.FIGHT, c.mode());
        }
        // a line lost for a moment is held
        assertEquals(Mode.FIGHT, step(c, NOW + 41, 2.6f, witch(1.5, false)));
    }

    @Test
    public void theWitchIsNeverWalkedAfter() {
        CombatCommit c = machine(facts(false), true, true, false);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, 15, null, witch(2, true))));
        assertEquals(Event.FIGHT_CLEARED, c.step(tick(NOW + 1, 15, witch(6, true), witch(6, true))));
        assertTrue(c.takeNote().startsWith("witch_close_fight: the witch 6.0 blocks off"));
        // out of its line for a second
        CombatCommit blind = machine(facts(false), true, true, false);
        assertEquals(Event.FIGHT_START, blind.step(tick(NOW, 15, null, witch(2, true))));
        Event last = Event.NONE;
        for (long now = NOW + 1; now <= NOW + 1 + CombatCommit.WITCH_CLOSE_LINE_TICKS && last != Event.FIGHT_CLEARED; now++) {
            last = blind.step(tick(now, 15, witch(2, false), witch(2, false)));
        }
        assertEquals(Event.FIGHT_CLEARED, last);
    }

    // weakness in the fight: out of the witch's line (the witch cover here, it holds), at low hp and at full
    @Test
    public void weaknessLeavesTheWitchsLine() {
        for (float hp : new float[]{6.8f, 18}) {
            CombatCommit c = machine(facts(false), true, true, false);
            assertEquals(Event.FIGHT_START, c.step(tick(NOW, hp, null, witch(1.5, true))));
            c.witchCloseFacts(true, true, true);
            Event e = c.step(tick(NOW + 1, hp, witch(1.5, true), witch(1.5, true)));
            assertTrue("hp " + hp + ": " + e, e == Event.FIGHT_TO_COVER || e == Event.FIGHT_TO_RUN);
        }
    }

    // a skeleton's line turning up in the fight ends the hold: the low hp bail goes on as before
    @Test
    public void anotherShootersLineEndsTheHold() {
        CombatCommit c = machine(facts(false), true, true, false);
        Foe w = witch(1.5, true);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, 6.8f, null, w)));
        Event e = c.step(tick(NOW + 1, 6.5f, w, w, skeleton(12)));
        assertTrue(String.valueOf(e), e == Event.FIGHT_TO_COVER || e == Event.FIGHT_TO_RUN);
    }

    private static Mode step(CombatCommit c, long now, float hp, Foe w) {
        c.step(tick(now, hp, w, w));
        return c.mode();
    }
}
