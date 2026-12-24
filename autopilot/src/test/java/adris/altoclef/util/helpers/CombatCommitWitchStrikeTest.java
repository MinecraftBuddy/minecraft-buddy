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
        facts(c, on, false, OUT, false);
        return c;
    }

    private static void facts(CombatCommit c, boolean on, boolean onSight, long outAt, boolean poisoned) {
        c.witchStrikeFacts(on, onSight, outAt, true, false, poisoned, false);
    }

    // (witch_strike at 2) no cover left yet
    private static CombatCommit onSight(boolean poisoned) {
        CombatCommit c = machine(true, false);
        facts(c, true, true, Long.MIN_VALUE / 2, poisoned);
        return c;
    }

    private static Foe zombie(int id, double distance) {
        return new Foe(id, distance, false, false, NEVER, Kind.NORMAL, distance - 0.5);
    }

    private static Foe skeleton(double distance) {
        return new Foe(6, distance, true, false, NEVER, Kind.NORMAL, Double.POSITIVE_INFINITY, true, NEVER);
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
                skeleton(12)));
        // two melee mobs within 8; one, or the second further off, is no crowd
        assertFalse(strikes(machine(true, false), NOW, 18.3f, witch(8), zombie(4, 7), zombie(5, 7.5)));
        assertTrue(strikes(machine(true, false), NOW, 18.3f, witch(8), zombie(4, 7), zombie(5, 9)));
        // no blade, weakness, a raid; poisoned under 18 hp
        for (int i = 0; i < 4; i++) {
            CombatCommit c = machine(true, false);
            c.witchStrikeFacts(true, false, OUT, i != 0, i == 1, i == 3, i == 2);
            assertFalse("case " + i, strikes(c, NOW, 17.9f, witch(8)));
        }
        CombatCommit poisoned = machine(true, false);
        facts(poisoned, true, false, OUT, true);
        assertTrue(strikes(poisoned, NOW, 18, witch(8)));
    }

    // at 2 the first sight is enough, the poison of its first throw too with 18 hp; at 1 only a cover's exit
    @Test
    public void onSight() {
        assertTrue(strikes(onSight(false), NOW, 16, witch(8)));
        assertTrue(strikes(onSight(true), NOW, 18, witch(8)));
        assertFalse(strikes(onSight(true), NOW, 17.9f, witch(8)));
        CombatCommit one = machine(true, false);
        facts(one, true, false, Long.MIN_VALUE / 2, false);
        assertFalse(strikes(one, NOW, 20, witch(8)));
    }

    // (strike_rearm_bite) a spider's bite takes the fight over; with the spider dead the strike starts again, once a minute
    private static Foe biter(int id, Kind kind) {
        return new Foe(id, 1.5, false, false, 0, kind, 1.0);
    }

    @Test
    public void aBiteThatEndsTheStrikeDoesNotSpendIt() {
        CombatCommit c = onSight(false);
        assertTrue(strikes(c, NOW, 20, witch(3)));
        c.step(tick(NOW + 5, 19.6f, witch(3), witch(3), biter(4, Kind.NORMAL)));
        assertEquals(4, c.targetId());
        assertTrue(c.takeNote().startsWith("strike_rearm_bite:"));
        long now = NOW + 40;
        boolean again = false;
        for (int i = 0; i < 10 && !again; i++) again = strikes(c, now + i, 19.6f, witch(3));
        assertTrue(again);
        // the second bite leaves it spent
        c.step(tick(now + 20, 19.2f, witch(3), witch(3), biter(6, Kind.NORMAL)));
        assertEquals(6, c.targetId());
        String note = c.takeNote();
        assertFalse(note != null && note.startsWith("strike_rearm_bite:"));
        for (int i = 0; i < 10; i++) assertFalse(strikes(c, now + 60 + i, 19.2f, witch(3)));
    }

    // (strike_rearm_creeper) the run from a creeper two seconds into the strike does not spend it
    @Test
    public void aCreeperThatEndsTheStrikeDoesNotSpendIt() {
        CombatCommit c = onSight(false);
        assertTrue(strikes(c, NOW, 20, witch(8)));
        Foe creeper = new Foe(9, 4, false, true, NEVER);
        assertEquals(Event.FIGHT_TO_RUN, c.step(new Tick(NOW + 5, 20, 0, 0, List.of(witch(8), creeper), witch(8), Way.NONE, true, false, true)));
        assertTrue(c.takeNote().startsWith("strike_rearm_creeper:"));
    }

    // (strike_rearm_blind) two seconds without a line on a witch within reach do not spend the strike, once a minute; further off they do
    @Test
    public void aWitchOutOfSightWithinReachMayBeStruckAgain() {
        for (double off : new double[]{3, 7}) {
            CombatCommit c = onSight(false);
            assertTrue(strikes(c, NOW, 20, witch(3)));
            long now = blind(c, NOW, off);
            assertEquals("off " + off, off < WitchRules.STRIKE_REACH, c.takeNote().contains("strike_rearm_blind:"));
            assertEquals("off " + off, off < WitchRules.STRIKE_REACH, strikes(c, now + 20, 20, witch(3)));
            if (off > WitchRules.STRIKE_REACH) continue;
            now = blind(c, now + 20, off);
            assertFalse(c.takeNote().contains("strike_rearm_blind:"));
            assertFalse(strikes(c, now + 20, 20, witch(3)));
        }
    }

    // the witch stays off blocks away without a line till the strike lets go; the tick that was
    private static long blind(CombatCommit c, long now, double off) {
        long end = now + 400;
        while (c.mode() == Mode.FIGHT && now < end) {
            now++;
            c.step(tick(now, 20, witch(off, 0, false), witch(off, 0, false)));
        }
        assertNotEquals(Mode.FIGHT, c.mode());
        return now;
    }

    // one a minute a witch, another witch at once; after a cover again sooner, unless the last one never got within reach
    @Test
    public void onceAMinuteAWitch() {
        for (boolean reached : new boolean[]{true, false}) {
            CombatCommit c = onSight(false);
            assertTrue(strikes(c, NOW, 20, witch(8)));
            long now = NOW;
            if (reached) c.step(tick(++now, 20, witch(4), witch(4)));
            while (c.mode() == Mode.FIGHT && now < NOW + 400) {
                now++;
                c.step(tick(now, 20, witch(7, 0, false), witch(7, 0, false)));
            }
            assertNotEquals(Mode.FIGHT, c.mode());
            assertFalse(strikes(c, now + 20, 20, witch(8)));
            facts(c, true, true, now + 30, false);
            assertEquals("reached " + reached, reached, strikes(c, now + 40, 20, witch(8)));
            if (!reached) assertTrue(strikes(c, NOW + WitchRules.STRIKE_AGAIN_TICKS + 1, 20, witch(8)));
        }
    }

    // its throw, the poison and the hp under the start's line do not turn the buddy round 7 blocks off; a skeleton's line does
    // while out of reach, and no more once there
    @Test
    public void keptThroughTheThrowNotThroughAnotherShooter() {
        CombatCommit c = onSight(false);
        assertTrue(strikes(c, NOW, 17, witch(9)));
        facts(c, true, true, Long.MIN_VALUE / 2, true);
        for (int i = 1; i <= 10; i++) {
            Foe w = new Foe(WITCH, 7, true, false, i, Kind.LOBBER, 6.5, true, NEVER, false, null, false, 7, 0, 0, false);
            c.step(tick(NOW + i, 11, w, w));
            assertEquals("tick " + i, Mode.FIGHT, c.mode());
        }
        c.takeNote();
        c.step(tick(NOW + 11, 11, witch(7), witch(7), skeleton(12)));
        assertNotEquals(Mode.FIGHT, c.mode());

        CombatCommit near = onSight(false);
        assertTrue(strikes(near, NOW, 17, witch(5)));
        near.step(tick(NOW + 1, 17, witch(3), witch(3), skeleton(12)));
        assertEquals(Mode.FIGHT, near.mode());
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

    // a witch that keeps its distance, backing off as the buddy comes: let go in 6 s, and the lost rule (past 6 for 3 s) has no say
    @Test
    public void aDashAndNoChase() {
        CombatCommit c = machine(true, false);
        assertTrue(strikes(c, NOW, 18.3f, witch(9.9)));
        long now = NOW;
        while (c.mode() == Mode.FIGHT && now < NOW + 200) {
            now++;
            double d = Math.max(6.5, 9.9 - (now - NOW) * 0.1);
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
        // the next cover arms the next one, a minute after one that never got within reach
        facts(c, true, false, NOW + WitchRules.STRIKE_AGAIN_TICKS - 100, false);
        assertFalse(strikes(c, NOW + WitchRules.STRIKE_AGAIN_TICKS, 18.3f, witch(7)));
        assertTrue(strikes(c, NOW + WitchRules.STRIKE_AGAIN_TICKS + 1, 18.3f, witch(7)));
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

    private static Foe shooter(int id, double distance) {
        return new Foe(id, distance, true, false, NEVER, Kind.NORMAL, Double.POSITIVE_INFINITY, true, NEVER);
    }

    // at 3 past the line of one plain skeleton, not past one of another kind (not among the plain ones), nor past two
    @Test
    public void pastOneSkeleton() {
        CombatCommit c = onSight(false);
        c.witchStrikePast(Set.of(6, 8));
        assertTrue(strikes(c, NOW, 20, witch(8), shooter(6, 12)));
        // the dash goes on under its line, with the shield down
        c.step(tick(NOW + 1, 20, witch(7), witch(7), shooter(6, 12)));
        assertTrue(c.strikeDash());
        CombatCommit other = onSight(false);
        other.witchStrikePast(Set.of(6, 8));
        assertFalse(strikes(other, NOW, 20, witch(8), shooter(7, 12)));
        CombatCommit two = onSight(false);
        two.witchStrikePast(Set.of(6, 8));
        assertFalse(strikes(two, NOW, 20, witch(8), shooter(6, 12), shooter(8, 12)));
        // below 3 one is too many
        assertFalse(strikes(onSight(false), NOW, 20, witch(8), shooter(6, 12)));
    }

    // at 3 a second shooter's line lets go only once it has stood half a second, and the next strike waits ten seconds, not sixty
    @Test
    public void aSecondLineMustStand() {
        CombatCommit c = onSight(false);
        c.witchStrikePast(Set.of(6));
        assertTrue(strikes(c, NOW, 20, witch(9)));
        long now = NOW;
        while (c.mode() == Mode.FIGHT && now < NOW + 100) {
            now++;
            c.step(tick(now, 20, witch(9), witch(9), shooter(7, 12)));
        }
        assertEquals(WitchRules.STRIKE_SHOT_TICKS + 1, now - NOW);
        assertFalse(strikes(c, now + WitchRules.STRIKE_SHOT_REST - 1, 20, witch(9)));
        assertTrue(strikes(c, now + WitchRules.STRIKE_SHOT_REST + 2, 20, witch(9)));
    }

    @Test
    public void notAtAWitchWithNoWayToIt() {
        CombatCommit c = onSight(false);
        c.witchStrikeNoWay(Set.of(WITCH));
        assertFalse(strikes(c, NOW, 20, witch(9)));
        // within reach no walk is needed; another mob's refusal is none of its own; a way again and it is struck at
        assertTrue(strikes(c, NOW + 1, 20, witch(WitchRules.STRIKE_REACH)));
        CombatCommit other = onSight(false);
        other.witchStrikeNoWay(Set.of(WITCH + 1));
        assertTrue(strikes(other, NOW, 20, witch(9)));
        CombatCommit again = onSight(false);
        again.witchStrikeNoWay(Set.of(WITCH));
        assertFalse(strikes(again, NOW, 20, witch(9)));
        again.witchStrikeNoWay(Set.of());
        assertTrue(strikes(again, NOW + 1, 20, witch(9)));
    }

    @Test
    public void aWitchCarriesItsHeightForTheStrike() {
        assertTrue(CombatCommit.carriesHeight(witch(8)));
        assertFalse(CombatCommit.carriesHeight(new Foe(1, 3, false, false, NEVER, Kind.NORMAL)));
    }

    // (witch_strike_poison) on sight, poisoned at 18.1 hp, the poison left handed in; cover: the dug-in cover knows this witch
    private static CombatCommit poisoned(double left, boolean cover) {
        CombatCommit c = onSight(true);
        if (!cover) {
            c.skelFacts(new CombatCommit.Skel(Set.of(), Set.of(), true, false, 0, true, SkelCover.CLOSE_HP, SkelCover.RANGE, true, false, true,
                    Set.of(), false));
        }
        c.witchStrikePoison(left);
        return c;
    }

    @Test
    public void poisonToComeAndACoverHoldTheFarStrike() {
        CombatCommit c = poisoned(16, true);
        assertFalse(strikes(c, NOW, 18.1f, witch(10)));
        assertTrue(c.takeStrikeHeld().startsWith("witch_strike_poison:"));
        // not marked as struck: with the poison gone the same witch is
        facts(c, true, true, Long.MIN_VALUE / 2, false);
        c.witchStrikePoison(0);
        assertTrue(strikes(c, NOW + 200, 19, witch(10)));
    }

    @Test
    public void theHeldStrikeIsSaidOnceInFiveSeconds() {
        CombatCommit c = poisoned(16, true);
        strikes(c, NOW, 18.1f, witch(10));
        c.takeStrikeHeld();
        strikes(c, NOW + 20, 18.1f, witch(10));
        assertEquals(null, c.takeStrikeHeld());
    }

    // (cover_ground_retry) the cover only waits half a second for the ground: the strike waits with it
    @Test
    public void aCoverAskedAgainSoonHoldsTheFarStrike() {
        CombatCommit c = poisoned(16, false);
        c.witchCoverSoon(true);
        assertFalse(strikes(c, NOW, 18.1f, witch(10)));
        assertFalse(strikes(c, NOW + 5, 18.1f, witch(10)));
        c.witchCoverSoon(false);
        assertTrue(strikes(c, NOW + 10, 18.1f, witch(10)));
    }

    @Test
    public void nearlyOverPoisonWithinReachOrNoCoverStrikesAsBefore() {
        assertTrue(strikes(poisoned(2, true), NOW, 18.1f, witch(10)));
        assertTrue(strikes(poisoned(16, true), NOW, 18.1f, witch(4)));
        assertTrue(strikes(poisoned(16, false), NOW, 18.1f, witch(10)));
    }
}
