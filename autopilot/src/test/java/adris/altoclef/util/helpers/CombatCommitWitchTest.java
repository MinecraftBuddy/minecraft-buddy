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
import adris.altoclef.util.helpers.CombatCommit.Why;
import java.util.List;
import java.util.Set;
import org.junit.Test;

// (witch_cover, witch_melee_reach) test heel's witches: a witch's hit where the dug-in cover holds is the cover, not the run out of
// its range (Why.LOBBER) that ended clear at 12 with the witch following; a witch in reach with a sword or an axe at hand and no
// other shooter's line is a fight, and in any hand once the run is cornered there (a climb out of a hole with the witch at 0 to
// 1 m for 24 s, no swing)
public class CombatCommitWitchTest {

    private static final long NEVER = CombatCommit.NEVER;
    private static final long NOW = 1000;
    private static final int WITCH = 9;
    private static final int SKELETON = 6;
    private static final int ZOMBIE = 10;

    // a witch that hit us sinceHit ago with a line; reach: the gap to its box (within reach at 3 or less)
    private static Foe witch(double distance, double reach, long sinceHit) {
        return new Foe(WITCH, distance, true, false, sinceHit, Kind.LOBBER, reach, true, NEVER);
    }

    private static Foe skeleton(double distance) {
        return new Foe(SKELETON, distance, true, false, NEVER, Kind.NORMAL, Double.POSITIVE_INFINITY, true, NEVER);
    }

    private static Foe zombie(double distance) {
        return new Foe(ZOMBIE, distance, false, false, NEVER, Kind.NORMAL, distance - 0.6);
    }

    private static Tick tick(long now, float hp, boolean armed, Foe... foes) {
        return new Tick(now, hp, 0, 0, List.of(foes), null, Way.NONE, armed, false);
    }

    // the brain's facts: the cover takes the buddy or not, the ground digs or not, lava near or not; witches: the witch's id with
    // witch_cover on, none with it off
    private static CombatCommit.Skel facts(boolean cover, boolean dig, boolean lava, Set<Integer> witches) {
        return new CombatCommit.Skel(Set.of(), Set.of(), true, false, 0, cover, SkelCover.CLOSE_HP, SkelCover.RANGE, dig, lava, true,
                witches);
    }

    // witch_no_melee on as the brain hands it in; witch_melee_reach with a blade or not
    private static CombatCommit machine(CombatCommit.Skel facts, boolean reach, boolean blade) {
        CombatCommit c = new CombatCommit();
        c.witchNoMelee(true);
        c.witchMeleeFacts(reach, blade);
        c.skelFacts(facts);
        return c;
    }

    @Test
    public void aWitchsHitWhereTheCoverHoldsIsTheCoverNotTheRun() {
        CombatCommit c = machine(facts(true, true, false, Set.of(WITCH)), true, false);
        assertEquals(Event.NONE, c.step(tick(NOW, 20, true, witch(8, 7.5, 20))));
        assertEquals(Mode.NONE, c.mode());
        assertEquals("witch cover instead of a run [LOBBER]", c.takeNote());

        // witch_cover off (no witches handed in): the run out of its range, as before
        CombatCommit off = machine(facts(true, true, false, Set.of()), true, false);
        assertEquals(Event.RUN_START, off.step(tick(NOW, 20, true, witch(8, 7.5, 20))));
        assertEquals(Why.LOBBER, off.why());
    }

    @Test
    public void noCoverToBeHadKeepsTheRun() {
        // the cover does not take the buddy (in water, nothing to dig or place)
        CombatCommit noCover = machine(facts(false, true, false, Set.of(WITCH)), true, false);
        assertEquals(Event.RUN_START, noCover.step(tick(NOW, 20, true, witch(8, 7.5, 20))));
        assertEquals(Why.LOBBER, noCover.why());
        // lava within a knock
        CombatCommit lava = machine(facts(true, true, true, Set.of(WITCH)), true, false);
        assertEquals(Event.RUN_START, lava.step(tick(NOW, 20, true, witch(8, 7.5, 20))));
        // a zombie about where the ground will not dig
        CombatCommit hard = machine(facts(true, false, false, Set.of(WITCH)), true, false);
        assertEquals(Event.RUN_START, hard.step(tick(NOW, 20, true, witch(8, 7.5, 20), zombie(6))));
        // where it digs, the zombie is kept off by the shut top too
        CombatCommit digs = machine(facts(true, true, false, Set.of(WITCH)), true, false);
        assertEquals(Event.NONE, digs.step(tick(NOW, 20, true, witch(8, 7.5, 20), zombie(6))));
    }

    // hurt with the witch close: the low hp run is the cover too, and says it is the witch's
    @Test
    public void aLowHpRunFromAWitchIsTheCover() {
        CombatCommit c = machine(facts(true, true, false, Set.of(WITCH)), true, false);
        assertEquals(Event.NONE, c.step(tick(NOW, 6, true, witch(6, 5.5, 20))));
        assertEquals(Mode.NONE, c.mode());
        assertEquals("witch cover instead of a run [LOW_HP]", c.takeNote());
    }

    @Test
    public void aWitchInReachWithABladeAndNoOtherLineIsAFight() {
        CombatCommit c = machine(facts(true, true, false, Set.of(WITCH)), true, true);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, 20, true, witch(1.5, 1.0, 20))));
        assertEquals(WITCH, c.targetId());
        assertTrue(c.takeNote().startsWith("witch_melee_reach: a witch in reach 1.5 blocks off"));
    }

    // (witch_reach_shut) realfort-trekzo3 r17: shut in at 15.8 hp, the reach rule's fight for a witch 4.5 off broke out into the
    // open and its harming killed the buddy. shut in, the cover holds: no fight; not shut in, the fight as before
    @Test
    public void shutInTheReachRuleStartsNoFight() {
        CombatCommit shut = machine(facts(true, true, false, Set.of(WITCH)), true, true);
        shut.witchMeleeFacts(true, true, true);
        assertEquals(Event.NONE, shut.step(tick(NOW, 15.8f, true, witch(1.5, 1.0, 20))));
        assertEquals(Mode.NONE, shut.mode());
        assertTrue(shut.takeNote().startsWith("witch_reach_shut: shut in, the witch #9 1.5 blocks off outside: no fight"));

        CombatCommit open = machine(facts(true, true, false, Set.of(WITCH)), true, true);
        open.witchMeleeFacts(true, true, false);
        assertEquals(Event.FIGHT_START, open.step(tick(NOW, 15.8f, true, witch(1.5, 1.0, 20))));
        assertEquals(WITCH, open.targetId());
    }

    @Test
    public void theShutRuleWaitsOnlyWithItsKeyAndShutIn() {
        assertTrue(WitchRules.reachWaits(true, true));
        assertFalse(WitchRules.reachWaits(true, false));
        assertFalse(WitchRules.reachWaits(false, true));
    }

    @Test
    public void aSkeletonsLineOrNoBladeKeepsTheWitchOutOfMelee() {
        // a skeleton with a line 12 off: the 13 Nov fight, no melee; the cover (both kinds the cover's) or the run
        CombatCommit shot = machine(facts(true, true, false, Set.of(WITCH)), true, true);
        assertNotEquals(Event.FIGHT_START, shot.step(tick(NOW, 20, true, witch(1.5, 1.0, 20), skeleton(12))));
        assertFalse(shot.mode() == Mode.FIGHT);
        // no sword or axe
        CombatCommit bare = machine(null, true, false);
        assertEquals(Event.RUN_START, bare.step(tick(NOW, 20, true, witch(1.5, 1.0, 20))));
        assertEquals(Why.LOBBER, bare.why());
        // out of reach
        CombatCommit far = machine(null, true, true);
        assertEquals(Event.RUN_START, far.step(tick(NOW, 20, true, witch(5, 4.5, 20))));
        // the key off
        CombatCommit off = machine(null, false, true);
        assertEquals(Event.RUN_START, off.step(tick(NOW, 20, true, witch(1.5, 1.0, 20))));
        assertEquals(Why.LOBBER, off.why());
    }

    // a run from the witch that goes nowhere with it on top of the buddy: the corner's fight on it, bare-handed too
    private static boolean cornerFightsTheWitch(boolean reach) {
        CombatCommit c = machine(null, reach, false);
        boolean fought = false;
        for (long now = NOW; now < NOW + 300 && !fought; now++) {
            Event e = c.step(tick(now, 20, false, witch(1.0, 0.5, 3)));
            if (e == Event.RUN_TO_FIGHT && c.targetId() == WITCH) fought = true;
        }
        return fought;
    }

    @Test
    public void aStuckRunFightsAWitchInReachInAnyHand() {
        assertTrue(cornerFightsTheWitch(true));
        assertFalse(cornerFightsTheWitch(false));
    }

    // the brain's aura asks the same rule: a blade and no other line, or stuck
    @Test
    public void theAuraMaySwingAtAWitchInReachByTheSameRule() {
        CombatCommit c = machine(null, true, true);
        Foe w = witch(1.5, 1.0, 20);
        assertTrue(c.witchMelee(w, List.of(w), false));
        assertFalse(c.witchMelee(w, List.of(w, skeleton(10)), false));
        assertTrue(c.witchMelee(w, List.of(w, skeleton(10)), true));
        assertFalse(c.witchMelee(witch(5, 4.5, 20), List.of(w), true));
        CombatCommit unarmed = machine(null, true, false);
        assertFalse(unarmed.witchMelee(w, List.of(w), false));
        assertTrue(unarmed.witchMelee(w, List.of(w), true));
        assertFalse(machine(null, false, true).witchMelee(w, List.of(w), true));
    }

    // a fight on a zombie left at low hp with a witch's hit just taken, the buddy off the ground: a run, as no cover can be dug there
    private static CombatCommit bailedOffTheGround() {
        CombatCommit c = machine(facts(false, true, false, Set.of(WITCH)), true, true);
        c.fleeFacts(true, true, false, SkelCover.HP_LINE);
        Foe biter = new Foe(ZOMBIE, 2, false, false, 1, Kind.NORMAL, 1.4);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, 18, true, biter)));
        c.fleeFacts(false, true, false, SkelCover.HP_LINE);
        c.step(tick(NOW + 1, 6, true, witch(9, 8.5, 1), zombie(4), new Foe(11, 5, false, false, NEVER, Kind.NORMAL, 4.4)));
        assertEquals(Mode.RUN, c.mode());
        c.takeNote();
        return c;
    }

    private static Event landed(CombatCommit c, int after, Foe... foes) {
        c.skelFacts(facts(true, true, false, Set.of(WITCH)));
        c.fleeFacts(true, true, false, SkelCover.HP_LINE);
        return c.step(tick(NOW + 1 + after, 6, true, foes));
    }

    // (cover_owed) hekseten9b r2: an arrow's knock had the buddy off the ground at the bail and the run went on in the witch's line
    @Test
    public void theCoverRefusedOffTheGroundIsTakenOnLanding() {
        CombatCommit c = bailedOffTheGround();
        assertEquals(Event.RUN_TO_COVER, landed(c, 8, witch(9, 8.5, 9), zombie(4)));
        String note = c.takeNote();
        assertTrue(note, note.contains("cover_owed"));
    }

    @Test
    public void noOwedCoverLateOrWithAMobAtTheOpenHole() {
        assertNotEquals(Event.RUN_TO_COVER, landed(bailedOffTheGround(), (int) CombatCommit.COVER_OWED_TICKS + 1, witch(9, 8.5, 22), zombie(4)));
        assertNotEquals(Event.RUN_TO_COVER, landed(bailedOffTheGround(), 8, witch(9, 8.5, 9), zombie(1.5)));
    }

    // a fight on the witch left at low hp, its last splash 8 s old, the poison still on (mobs38 r39)
    private static CombatCommit poisonedBail(boolean poisoned, boolean cover, boolean ground, Foe... more) {
        CombatCommit c = machine(facts(cover, true, false, Set.of(WITCH)), true, true);
        c.fleeFacts(true, true, false, SkelCover.HP_LINE);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, 20, true, witch(1.5, 1.0, 20))));
        c.takeNote();
        c.witchBailPoison(poisoned);
        c.fleeFacts(ground, true, false, SkelCover.HP_LINE);
        java.util.List<Foe> foes = new java.util.ArrayList<>(List.of(more));
        foes.add(witch(5, 4.5, 170));
        c.step(tick(NOW + 150, 6, true, foes.toArray(new Foe[0])));
        return c;
    }

    @Test
    public void thePoisonOnTheBuddyCountsAsTheWitchsHitAtTheBail() {
        CombatCommit c = poisonedBail(true, true, true);
        String note = c.takeNote();
        assertNotEquals(note, Mode.RUN, c.mode());
        assertTrue(note, note.contains("witch_bail_poison"));
        assertEquals("no poison: the run as before", Mode.RUN, poisonedBail(false, true, true).mode());
    }

    @Test
    public void noCoverAtTheBailIsARunThatSaysWhy() {
        CombatCommit c = poisonedBail(true, false, true);
        assertEquals(Mode.RUN, c.mode());
        String note = c.takeNote();
        assertTrue(note, note.contains("no cover"));
        assertEquals("a zombie at the open hole", Mode.RUN, poisonedBail(true, true, true, zombie(1.5)).mode());
    }

    // the splash that lands in the run lifts the buddy: the cover on landing
    @Test
    public void aSplashInTheRunOwesTheCoverOnLanding() {
        CombatCommit c = poisonedBail(false, true, true);
        assertEquals(Mode.RUN, c.mode());
        c.skelFacts(facts(false, true, false, Set.of(WITCH)));
        c.fleeFacts(false, true, false, SkelCover.HP_LINE);
        assertNotEquals(Event.RUN_TO_COVER, c.step(tick(NOW + 230, 6, true, witch(7, 6.5, 1))));
        c.skelFacts(facts(true, true, false, Set.of(WITCH)));
        c.fleeFacts(true, true, false, SkelCover.HP_LINE);
        assertEquals(Event.RUN_TO_COVER, c.step(tick(NOW + 240, 6, true, witch(7, 6.5, 11))));
    }
}
