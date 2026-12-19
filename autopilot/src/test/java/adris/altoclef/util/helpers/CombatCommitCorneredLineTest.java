package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import adris.altoclef.util.helpers.RecoverHold.Body;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

// (cornered_line) a foe in reach counts as one only with a line to us, and a skeleton in reach with a line that hit us may be
// the cornered pick: a no-room run fought a silverfish behind a copper block while a skeleton at 1.1 shot for 55 s (mobs12 r45)
public class CombatCommitCorneredLineTest {

    private static final long NOW = 1000;
    private static final long FIRES = NOW + CombatCommit.NO_ROOM_TICKS;
    private static final Body CAN_HEAL = new Body(20, true, false, false);

    // the silverfish behind the block, 1.5 off, its box within reach
    private static final Foe SILVERFISH = new Foe(7, 1.5, false, false, CombatCommit.NEVER, Kind.NORMAL, 0.6);

    // the skeleton 1.1 off that hit us 5 ticks ago
    private static Foe skeleton(long sinceHit) {
        return new Foe(8, 1.1, true, false, sinceHit, Kind.NORMAL, 0.4);
    }

    private static Tick runTick(long now, Foe... foes) {
        return new Tick(now, 20, 0, 0, List.of(foes), null, Way.NONE, true, true);
    }

    private static Tick fightTick(long now, Foe target, Foe... foes) {
        return new Tick(now, 20, 0, 0, List.of(foes), target, Way.NONE, true, false, false, CAN_HEAL, false);
    }

    // hurt with a zombie at eight is the cheapest way into a run
    private static CombatCommit runFrom(long now, boolean on, Set<Integer> noLine) {
        CombatCommit c = new CombatCommit();
        c.lineFacts(on, noLine);
        assertEquals(Event.RUN_START, c.step(new Tick(now, 8, 0, 0, List.of(new Foe(900, 8, false, false, CombatCommit.NEVER)), null)));
        return c;
    }

    private static int corneredPick(boolean on, Set<Integer> noLine) {
        CombatCommit c = runFrom(NOW, on, noLine);
        for (long now = NOW + 1; now < FIRES; now++) c.step(runTick(now, SILVERFISH, skeleton(5)));
        assertEquals(Event.RUN_TO_FIGHT, c.step(runTick(FIRES, SILVERFISH, skeleton(5))));
        return c.targetId();
    }

    @Test
    public void offTheSilverfishBehindTheBlockIsThePickAsBefore() {
        assertEquals(7, corneredPick(false, Set.of(7)));
    }

    @Test
    public void onTheSkeletonWithALineIsThePick() {
        assertEquals(8, corneredPick(true, Set.of(7)));
    }

    @Test
    public void onASilverfishWithALineStaysThePick() {
        assertEquals(7, corneredPick(true, Set.of()));
    }

    @Test
    public void onAMeleeTargetThatLostItsLineHandsOverToTheSkeletonAfterTheTakeoverWait() {
        CombatCommit c = new CombatCommit();
        c.lineFacts(true, Set.of());
        assertEquals(Event.FIGHT_START, c.step(fightTick(NOW, null, new Foe(7, 1.5, false, false, 1, Kind.NORMAL, 0.6))));
        assertEquals(7, c.targetId());
        // the block goes up between: still 1.5 off, no line
        c.lineFacts(true, Set.of(7));
        for (long now = NOW + 1; now < NOW + 1 + CombatCommit.TAKEOVER_TICKS; now++) {
            assertEquals("tick " + now, Event.NONE, c.step(fightTick(now, SILVERFISH, SILVERFISH, skeleton(5))));
        }
        assertEquals(Event.FIGHT_NEXT, c.step(fightTick(NOW + 1 + CombatCommit.TAKEOVER_TICKS, SILVERFISH, SILVERFISH, skeleton(5))));
        assertEquals(8, c.targetId());
    }

    @Test
    public void offTheSameFightStaysOnTheSilverfish() {
        CombatCommit c = new CombatCommit();
        c.lineFacts(false, Set.of(7));
        assertEquals(Event.FIGHT_START, c.step(fightTick(NOW, null, new Foe(7, 1.5, false, false, 1, Kind.NORMAL, 0.6))));
        for (long now = NOW + 1; now < NOW + 60; now++) c.step(fightTick(now, SILVERFISH, SILVERFISH, skeleton(5)));
        assertEquals(7, c.targetId());
    }

    @Test
    public void aTargetThatCalmedDownBehindTheBlockHandsOverToo() {
        // the target is no foe any more: only the biter is on the list
        Set<Integer> noLine = CombatCommit.noLineInReach(List.of(skeleton(5)), SILVERFISH, id -> id != 7);
        assertEquals(Set.of(7), noLine);
        CombatCommit c = new CombatCommit();
        c.lineFacts(true, Set.of());
        assertEquals(Event.FIGHT_START, c.step(fightTick(NOW, null, new Foe(7, 1.5, false, false, 1, Kind.NORMAL, 0.6))));
        c.lineFacts(true, noLine);
        for (long now = NOW + 1; now < NOW + 1 + CombatCommit.TAKEOVER_TICKS; now++) {
            assertEquals("tick " + now, Event.NONE, c.step(fightTick(now, SILVERFISH, skeleton(5))));
        }
        assertEquals(Event.FIGHT_NEXT, c.step(fightTick(NOW + 1 + CombatCommit.TAKEOVER_TICKS, SILVERFISH, skeleton(5))));
        assertEquals(8, c.targetId());
    }

    @Test
    public void onlyWhatIsInReachWithNoLineIsOnTheList() {
        Foe far = new Foe(9, 8, false, false, CombatCommit.NEVER, Kind.NORMAL, 7);
        Foe creeper = new Foe(10, 1.5, false, true, CombatCommit.NEVER, Kind.NORMAL, 0.6);
        assertEquals(Set.of(7), CombatCommit.noLineInReach(List.of(SILVERFISH, far, creeper), null, id -> false));
        assertEquals(Set.of(), CombatCommit.noLineInReach(List.of(SILVERFISH), SILVERFISH, id -> true));
        assertEquals(Set.of(), CombatCommit.noLineInReach(List.of(), far, id -> false));
    }
}
