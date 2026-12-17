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

// (witch_strike) out of a witch's cover with the hp back, the witch still about is walked up to and fought before its throw, once an
// exit: 21 of 44 such exits took the same witch's potions within a minute, in sight for about 5 s before the first with no rule at work
public class CombatCommitWitchStrikeTest {

    private static final long NEVER = CombatCommit.NEVER;
    private static final long OUT = 1000;
    private static final long NOW = OUT + 60;
    private static final int WITCH = 9;

    // a witch dy over the buddy's feet that has not hit it lately
    private static Foe witch(double distance, double dy, boolean line) {
        return new Foe(WITCH, distance, true, false, NEVER, Kind.LOBBER, distance - 0.5, line, NEVER, false, null, false, distance, dy, 0, false);
    }

    private static Foe witch(double distance) {
        return witch(distance, 0, true);
    }

    private static Tick tick(long now, float hp, Foe target, Foe... foes) {
        return new Tick(now, hp, 0, 0, List.of(foes), target, Way.NONE, true, false);
    }

    private static CombatCommit machine(boolean on, boolean shut) {
        CombatCommit c = new CombatCommit();
        c.witchNoMelee(true);
        c.witchMeleeFacts(true, false);
        c.skelFacts(new CombatCommit.Skel(Set.of(), Set.of(), true, false, 0, true, SkelCover.CLOSE_HP, SkelCover.RANGE, true, false, true,
                Set.of(WITCH), shut));
        c.witchStrikeFacts(on, OUT, true, false, false);
        return c;
    }

    private static boolean strikes(CombatCommit c, long now, float hp, Foe... foes) {
        c.step(tick(now, hp, null, foes));
        String note = c.takeNote();
        return note != null && note.startsWith("witch_strike:") && c.mode() == Mode.FIGHT && c.targetId() == WITCH;
    }

    @Test
    public void theWitchByTheCoverIsStruckDown() {
        assertTrue(strikes(machine(true, false), NOW, 18.3f, witch(8)));
        // the switch off, still shut in, or the exit longer ago than the strike counts
        assertFalse(strikes(machine(false, false), NOW, 18.3f, witch(8)));
        assertFalse(strikes(machine(true, true), NOW, 18.3f, witch(8)));
        assertTrue(strikes(machine(true, false), OUT + WitchRules.STRIKE_ARM_TICKS, 18.3f, witch(8)));
        assertFalse(strikes(machine(true, false), OUT + WitchRules.STRIKE_ARM_TICKS + 1, 18.3f, witch(8)));
    }

    @Test
    public void notWhereTheDashIsABadOne() {
        // past its range, a climb, no line, under 16 hp
        assertFalse(strikes(machine(true, false), NOW, 18.3f, witch(10.5)));
        assertFalse(strikes(machine(true, false), NOW, 18.3f, witch(8, 4, true)));
        assertFalse(strikes(machine(true, false), NOW, 18.3f, witch(8, -4, true)));
        assertFalse(strikes(machine(true, false), NOW, 18.3f, witch(8, 0, false)));
        assertFalse(strikes(machine(true, false), NOW, 15.9f, witch(8)));
        // a creeper within 8, a skeleton with a line
        assertFalse(strikes(machine(true, false), NOW, 18.3f, witch(8), new Foe(7, 6, false, true, NEVER, Kind.NORMAL, 5.5)));
        assertFalse(strikes(machine(true, false), NOW, 18.3f, witch(8),
                new Foe(6, 12, true, false, NEVER, Kind.NORMAL, Double.POSITIVE_INFINITY, true, NEVER)));
        // no blade, weakness, poison still running
        for (int i = 0; i < 3; i++) {
            CombatCommit c = machine(true, false);
            c.witchStrikeFacts(true, OUT, i != 0, i == 1, i == 2);
            assertFalse("case " + i, strikes(c, NOW, 18.3f, witch(8)));
        }
    }

    // walked up to and hit, its throw on the way in no reason to turn round
    @Test
    public void theDashIsNotLeftForTheWitchsThrow() {
        CombatCommit c = machine(true, false);
        assertTrue(strikes(c, NOW, 18.3f, witch(8)));
        for (int i = 1; i <= 60; i++) {
            double d = Math.max(2, 8 - i * 0.2);
            Foe w = new Foe(WITCH, d, true, false, i > 20 ? i - 20 : NEVER, Kind.LOBBER, d - 0.5, true, NEVER, false, null, false, d, 0, 0, false);
            c.step(tick(NOW + i, i > 20 ? 16.5f : 18.3f, w, w));
            assertEquals("tick " + i, Mode.FIGHT, c.mode());
        }
    }

    @Test
    public void lowHpStillEndsIt() {
        CombatCommit c = machine(true, false);
        assertTrue(strikes(c, NOW, 18.3f, witch(5)));
        Event e = c.step(tick(NOW + 1, 6, witch(5), witch(5)));
        assertTrue(String.valueOf(e), e == Event.FIGHT_TO_COVER || e == Event.FIGHT_TO_RUN);
    }

    // a witch that keeps its distance, backing off as fast as the buddy comes: let go in 4 s at most
    @Test
    public void aDashAndNoChase() {
        CombatCommit c = machine(true, false);
        assertTrue(strikes(c, NOW, 18.3f, witch(9.9)));
        long now = NOW;
        while (c.mode() == Mode.FIGHT && now < NOW + 200) {
            now++;
            // (closing in slowly and within LOST_RANGE soon, so neither the stall rule nor the lost one has a say)
            double d = Math.max(4.6, 9.9 - (now - NOW) * 0.1);
            c.step(tick(now, 18.3f, witch(d), witch(d)));
        }
        assertEquals(NOW + WitchRules.STRIKE_CLOSE_TICKS, now);
        assertTrue(c.takeNote().startsWith("witch_strike: let go, the witch not reached"));
        assertFalse(strikes(c, now + 1, 18.3f, witch(5)));
    }

    // standing off at one distance the stall rule ends it first: no second strike out of the same cover after that either
    @Test
    public void onceAnExitHoweverItEnds() {
        CombatCommit c = machine(true, false);
        assertTrue(strikes(c, NOW, 18.3f, witch(8)));
        long now = NOW;
        while (c.mode() == Mode.FIGHT && now < NOW + 200) {
            now++;
            c.step(tick(now, 18.3f, witch(7), witch(7)));
        }
        assertTrue("ended at " + (now - NOW), now <= NOW + WitchRules.STRIKE_CLOSE_TICKS);
        c.takeNote();
        for (int i = 1; i < 100; i++) assertFalse("again after " + i, strikes(c, now + i, 18.3f, witch(7)));
        // the next cover arms the next one
        c.witchStrikeFacts(true, now + 120, true, false, false);
        assertTrue(strikes(c, now + 130, 18.3f, witch(7)));
    }

    @Test
    public void outOfSightLetsGo() {
        CombatCommit c = machine(true, false);
        assertTrue(strikes(c, NOW, 18.3f, witch(4)));
        long now = NOW;
        Event e = Event.NONE;
        while (e != Event.FIGHT_CLEARED && now < NOW + 200) {
            now++;
            e = c.step(tick(now, 18.3f, witch(4, 0, false), witch(4, 0, false)));
        }
        assertEquals(NOW + WitchRules.STRIKE_LINE_TICKS, now);
        assertNotEquals(Mode.FIGHT, c.mode());
    }
}
