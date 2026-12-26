package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// a totem in the main hand while a run goes wrong (totem_hand)
public class TotemRulesTest {

    @Test
    public void inARunAtTenAndForFireOrPoisonAtEight() {
        assertTrue(TotemRules.wants(true, false, 10, false));
        assertFalse(TotemRules.wants(true, false, 10.5f, true));
        assertTrue(TotemRules.wants(false, false, 8, true));
        assertFalse(TotemRules.wants(false, false, 8.5f, true));
        assertFalse(TotemRules.wants(false, false, 3, false));
    }

    // a fight keeps its sword, and the dead hold nothing
    @Test
    public void notInAFight() {
        assertFalse(TotemRules.wants(false, true, 2, true));
        assertFalse(TotemRules.wants(true, false, 0, true));
    }

    @Test
    public void theHandIsWhoeverUsesIt() {
        assertTrue(TotemRules.yields(true, false, false, -1));
        assertTrue(TotemRules.yields(false, true, false, -1));
        assertTrue(TotemRules.yields(false, false, true, -1));
        assertTrue(TotemRules.yields(false, false, false, TotemRules.YIELD_TICKS - 1));
        assertFalse(TotemRules.yields(false, false, false, TotemRules.YIELD_TICKS));
        assertFalse(TotemRules.yields(false, false, false, -1));
    }

    @Test
    public void oneFewerFromTheHandAtOneHpWentOff() {
        assertTrue(TotemRules.popped(1, 0, true, 1));
        assertFalse(TotemRules.popped(1, 0, false, 1));
        assertFalse(TotemRules.popped(1, 1, true, 1));
        // thrown away or put in a chest at full health
        assertFalse(TotemRules.popped(1, 0, true, 20));
        assertFalse(TotemRules.popped(1, 0, true, 0));
    }

    @Test
    public void beforeADigWhenTheNextBlowKills() {
        assertTrue(TotemRules.overDig(true, true, false, false, 1.1F, 4.4, false, 0));
        // in at 4.5, and held until 6
        assertFalse(TotemRules.overDig(true, true, false, false, 1.1F, 5.5, false, 0));
        assertTrue(TotemRules.overDig(true, true, false, false, 1.1F, 5.5, true, 5));
        assertFalse(TotemRules.overDig(true, true, false, false, 1.1F, 6.5, true, 5));
        // two blows away from death the dig goes on
        assertFalse(TotemRules.overDig(true, true, false, false, 9F, 2.0, false, 0));
        // a block put down or food, a dig out of lava or a wall, outside a run, no dig, past its time
        assertFalse(TotemRules.overDig(true, true, true, false, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(true, true, false, true, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(false, true, false, false, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(true, false, false, false, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(true, true, false, false, 1.1F, 2.0, true, TotemRules.OVER_DIG_TICKS));
    }

    // (the critic, 17 Dec 23:55) a tick that kills before a bite ends: wither I 1 in 36 ticks, wither II 2, fire 2, lava 16
    @Test
    public void whatTheNextTicksDo() {
        assertTrue(TotemRules.tickDamage(-1, false, false) == 0);
        assertTrue(TotemRules.tickDamage(0, false, false) == 1);
        assertTrue(TotemRules.tickDamage(1, false, false) == 2);
        assertTrue(TotemRules.tickDamage(-1, true, false) == 2);
        assertTrue(TotemRules.tickDamage(-1, true, true) == 16);
        assertTrue(TotemRules.tickDamage(0, true, false) == 3);
    }

    // totem5-proef run 2: withered at 1 hp the bite killed; at 2 hp one wither tick leaves 1 and the bite ends
    @Test
    public void lethalAtWhatTheTicksDo() {
        assertTrue(TotemRules.lethal(1, 0, false, false));
        assertTrue(TotemRules.lethal(0.5f, 0, false, false));
        assertFalse(TotemRules.lethal(1.5f, 0, false, false));
        assertTrue(TotemRules.lethal(2, -1, true, false));
        assertFalse(TotemRules.lethal(2.5f, -1, true, false));
        assertTrue(TotemRules.lethal(16, -1, true, true));
        assertFalse(TotemRules.lethal(17, -1, false, true));
        assertFalse(TotemRules.lethal(1, -1, false, false));
        assertFalse(TotemRules.lethal(0, 0, false, false));
    }

    // a sword stops no wither tick: lethal wants the totem in a fight too, and the hand comes back after a block's click at once
    @Test
    public void lethalInAFightAndAfterABlock() {
        assertTrue(TotemRules.wants(false, true, 1, true, true));
        assertFalse(TotemRules.wants(false, true, 1, true, false));
        assertFalse(TotemRules.wants(false, true, 0, true, true));
        assertTrue(TotemRules.yields(false, false, false, 1, true));
        assertFalse(TotemRules.yields(false, false, false, 2, true));
        assertTrue(TotemRules.yields(false, false, false, 2, false));
        assertTrue(TotemRules.yields(true, false, false, -1, true));
    }

    // a dig stands for the tick too, with no foe near and out of a run, but never in lava, a wall or the air
    @Test
    public void lethalBeforeADig() {
        assertTrue(TotemRules.overDig(false, true, false, false, 1, Double.POSITIVE_INFINITY, false, 0, true));
        assertFalse(TotemRules.overDig(false, true, false, true, 1, Double.POSITIVE_INFINITY, false, 0, true));
        assertFalse(TotemRules.overDig(false, true, false, false, 1, Double.POSITIVE_INFINITY, false, TotemRules.OVER_DIG_TICKS, true));
        assertFalse(TotemRules.overDig(false, true, false, false, 1, Double.POSITIVE_INFINITY, false, 0, false));
    }

    // (the critic, 18 Dec 00:50) a wither skeleton's blow: 8 raw, 4.48 through iron on Normal, 2.24 through diamond, 7.68 through iron on Hard
    @Test
    public void aBlowPerArmourAndDifficulty() {
        assertTrue(Math.abs(TotemRules.rawFromIron(4.48) - 8) < 0.01);
        assertTrue(Math.abs(TotemRules.blow(4.48, 2, 15, 0) - 4.48) < 0.01);
        assertTrue(Math.abs(TotemRules.blow(4.48, 2, 20, 8) - 2.24) < 0.01);
        assertTrue(Math.abs(TotemRules.blow(4.48, 3, 15, 0) - 7.68) < 0.01);
        assertTrue(TotemRules.blow(4.48, 0, 15, 0) == 0);
        assertTrue(Math.abs(TotemRules.onDifficulty(8, 1) - 5) < 1e-9);
        assertTrue(Math.abs(TotemRules.onDifficulty(1, 1) - 1) < 1e-9);
        assertTrue(Math.abs(TotemRules.hitOf("wither_skeleton", 1) - 4.48) < 1e-9);
        assertTrue(TotemRules.hitOf("no_such_mob", 1) > 0);
    }

    // totem7 run 1: cornered at 2 hp, a wither skeleton's blow through diamond is 2.24: it kills; at 3 it does not
    @Test
    public void aBlowThatKills() {
        assertTrue(TotemRules.meleeKills(2, 2.24));
        assertFalse(TotemRules.meleeKills(3, 2.24));
        assertFalse(TotemRules.meleeKills(2, 0));
        assertFalse(TotemRules.meleeKills(0, 2.24));
    }

    // realfort-t3f run 42: bites of 1.85 through armour 19 (three diamond, a gold helmet: toughness 6), 1.58 hp left, the blaze 0.8 off
    @Test
    public void aBlazesBiteThatKills() {
        double bite = TotemRules.bite(0.8, false, 2, 19, 6);
        assertTrue(Math.abs(bite - 1.85) < 0.05);
        assertTrue(TotemRules.meleeKills(1.58F, bite));
        assertFalse(TotemRules.meleeKills(2.1F, bite));
        assertTrue(TotemRules.bite(3, false, 2, 19, 6) == 0);
        assertTrue(TotemRules.bite(3, true, 2, 19, 6) > 0);
        assertTrue(TotemRules.bite(Double.POSITIVE_INFINITY, true, 2, 19, 6) == 0);
    }

    // totem8-proef run 2: the path's held left click kept the pickaxe in hand at 1.5 hp; when lethal only a block put down keeps it
    @Test
    public void aDigGivesWayWhenLethal() {
        assertTrue(TotemRules.working(true, false, false));
        assertFalse(TotemRules.working(true, false, true));
        assertTrue(TotemRules.working(false, true, true));
        assertFalse(TotemRules.working(false, false, false));
    }

    // totem9-proef run 5: a bite under way when the blow became lethal kept the hand; it ends now, but not mid fall with the bucket
    @Test
    public void aBiteEndsWhenLethal() {
        assertTrue(TotemRules.endsUse(true, true, false));
        assertFalse(TotemRules.endsUse(false, true, false));
        assertFalse(TotemRules.endsUse(true, false, false));
        assertFalse(TotemRules.endsUse(true, true, true));
    }

    // totem9-proef run 1, totem10-proef run 8: lethal dropped for a tick at 1 hp and the sword took the hand; it holds ten ticks now
    @Test
    public void lethalHoldsAMoment() {
        assertTrue(TotemRules.lethalHeld(true, 1000));
        assertTrue(TotemRules.lethalHeld(false, 1));
        assertTrue(TotemRules.lethalHeld(false, TotemRules.LETHAL_HOLD_TICKS - 1));
        assertFalse(TotemRules.lethalHeld(false, TotemRules.LETHAL_HOLD_TICKS));
        assertFalse(TotemRules.lethalHeld(false, Long.MAX_VALUE / 2));
    }

    // a fall whose landing kills is lethal: 28 hp of landing at 18.1 hp (totemkit-proef run 3); none over the void, into water or
    // when the fall leaves hp to spare
    @Test
    public void aFallWhoseLandingKills() {
        assertTrue(TotemRules.fallKills(true, true, 28, 18.1f));
        assertTrue(TotemRules.fallKills(true, true, 20, 20));
        assertFalse(TotemRules.fallKills(true, true, 19.5, 20));
        assertFalse(TotemRules.fallKills(true, false, 0, 20));
        assertFalse(TotemRules.fallKills(true, true, 0, 20));
        assertFalse(TotemRules.fallKills(false, true, 28, 20));
        assertFalse(TotemRules.fallKills(true, true, 28, 0));
    }

    // the bucket keeps a fall's hand only with something to clutch with
    @Test
    public void theBucketHasTheFallOnlyWithAClutchItem() {
        assertTrue(TotemRules.fallYields(true, true));
        assertFalse(TotemRules.fallYields(true, false));
        assertFalse(TotemRules.fallYields(false, true));
    }

    /** In lava at the last hp the totem keeps the hand; with fire resistance, out of the lava or with hp left the climb has it. */
    @Test
    public void inLavaAtTheLastHp() {
        assertTrue(TotemRules.lavaHold(true, false, 6));
        assertFalse(TotemRules.lavaHold(true, false, 6.1f));
        assertFalse(TotemRules.lavaHold(true, true, 2));
        assertFalse(TotemRules.lavaHold(false, false, 2));
        assertFalse(TotemRules.lavaHold(true, false, 0));
    }

    // (totem_jump_reach) on a pillar of three a zombified piglin (1.95) reaches the feet in a jump; on one of four it does not
    @Test
    public void aJumpReachesAPillarOfThree() {
        assertFalse(TotemRules.outOfLevel(-3, 1.95, true));
        assertFalse("mid jump", TotemRules.outOfLevel(-1.83, 1.95, true));
        assertTrue(TotemRules.outOfLevel(-4, 1.95, true));
        assertTrue("a small cube's jump does not", TotemRules.outOfLevel(-2.4, 0.52, true));
        assertTrue("over the head as before", TotemRules.outOfLevel(2.4, 1.95, true));
        assertTrue("off", TotemRules.outOfLevel(-3, 1.95, false));
        assertTrue("on by default", Tuning.get("totem_jump_reach", 0) > 0);
    }
}
