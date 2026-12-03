package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import adris.altoclef.util.helpers.RecoverHold.Body;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (shield_takeover) a blow the shield took counts as a hit for the takeover: a fight on a target it cannot reach turns on the
// melee foe in reach whose blows land on the shield, as it does on one whose blows hurt
public class CombatCommitShieldTakeoverTest {

    private static final long NOW = 1000;
    private static final long NEVER = CombatCommit.NEVER;
    private static final Body CAN_HEAL = new Body(20, true, false, false);

    private static Foe melee(int id, double distance, long sinceHit, double gap) {
        return new Foe(id, distance, false, false, sinceHit, Kind.NORMAL, gap);
    }

    private static Foe skeleton(int id, double distance, double gap) {
        return new Foe(id, distance, true, false, NEVER, Kind.NORMAL, gap);
    }

    private static Tick tick(long now, Foe target, Foe... foes) {
        return new Tick(now, 20, 0, 0, List.of(foes), target, Way.NONE, true, false, false, CAN_HEAL, false);
    }

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("shield_takeover"), 0);
    }

    @Test
    public void aBlockedBlowCountsWithTheKeyOn() {
        assertTrue(CombatCommit.hitOrBlocked(false, 5, NEVER));
        assertTrue(CombatCommit.hitOrBlocked(true, NEVER, 5));
        assertTrue(CombatCommit.hitOrBlocked(true, NEVER, CombatCommit.HIT_MEMORY));
        assertFalse(CombatCommit.hitOrBlocked(false, NEVER, 5));
        assertFalse(CombatCommit.hitOrBlocked(true, NEVER, CombatCommit.HIT_MEMORY + 1));
        assertFalse(CombatCommit.hitOrBlocked(true, NEVER, NEVER));
    }

    @Test
    public void theBlowGoesOnTheNearestMeleeFoeInReach() {
        Foe far = melee(1, 2.6, NEVER, 2.4);
        Foe close = melee(2, 1.0, NEVER, 0.8);
        Foe shooter = skeleton(3, 0.8, 0.5);
        Foe outOfReach = melee(4, 4, NEVER, 3.6);
        assertEquals(2, CombatCommit.blockedBy(List.of(far, close, shooter, outOfReach)).id());
        assertEquals(1, CombatCommit.blockedBy(List.of(far, shooter)).id());
        assertNull(CombatCommit.blockedBy(List.of(shooter, outOfReach)));
    }

    // the anchor: a fight on a cube it cannot reach, a wither skeleton at 0.8 whose blows land on the shield
    private static CombatCommit fightingAwayCube(boolean on) {
        CombatCommit c = new CombatCommit();
        c.shieldTakeover(on);
        assertEquals(Event.FIGHT_START, c.step(tick(NOW, null, melee(1, 1.5, 1, 1.4))));
        return c;
    }

    @Test
    public void theFightTurnsOnTheFoeWhoseBlowsTheShieldTook() {
        CombatCommit c = fightingAwayCube(true);
        Foe away = melee(1, 4, 40, 3.8);
        Foe onShield = melee(2, 0.8, NEVER, 0.6);
        c.shieldBlocked(2, NOW + 1);
        for (long now = NOW + 1; now < NOW + 1 + CombatCommit.TAKEOVER_TICKS; now++) {
            assertEquals("tick " + now, Event.NONE, c.step(tick(now, away, away, onShield)));
        }
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 1 + CombatCommit.TAKEOVER_TICKS, away, away, onShield)));
        assertEquals(2, c.targetId());
        assertEquals(2, c.takeShieldTurned());
        assertEquals(-1, c.takeShieldTurned());
    }

    @Test
    public void withTheKeyOffABlockedBlowIsNoHit() {
        CombatCommit c = fightingAwayCube(false);
        Foe away = melee(1, 4, 40, 3.8);
        Foe onShield = melee(2, 0.8, NEVER, 0.6);
        c.shieldBlocked(2, NOW + 1);
        for (long now = NOW + 1; now < NOW + 60; now++) {
            assertEquals("tick " + now, Event.NONE, c.step(tick(now, away, away, onShield)));
        }
        assertEquals(1, c.targetId());
    }

    @Test
    public void anOldBlockIsForgotten() {
        CombatCommit c = fightingAwayCube(true);
        Foe away = melee(1, 4, 40, 3.8);
        Foe onShield = melee(2, 0.8, NEVER, 0.6);
        c.shieldBlocked(2, NOW - CombatCommit.HIT_MEMORY - 30);
        for (long now = NOW + 1; now < NOW + 60; now++) {
            assertEquals("tick " + now, Event.NONE, c.step(tick(now, away, away, onShield)));
        }
        assertEquals(1, c.targetId());
    }

    @Test
    public void aHitThatHurtNeedsNoLine() {
        CombatCommit c = fightingAwayCube(true);
        Foe away = melee(1, 4, 40, 3.8);
        Foe biter = melee(2, 1.5, 3, 1.4);
        for (long now = NOW + 1; now < NOW + 1 + CombatCommit.TAKEOVER_TICKS; now++) c.step(tick(now, away, away, biter));
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 1 + CombatCommit.TAKEOVER_TICKS, away, away, biter)));
        assertEquals(-1, c.takeShieldTurned());
    }
}
