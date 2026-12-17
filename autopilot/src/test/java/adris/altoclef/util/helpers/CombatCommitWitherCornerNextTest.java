package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import java.util.List;
import org.junit.Test;

// (wither_corner_next) a corner fight goes on to the next wither skeleton in reach after a kill, also when the shield took all its
// blows: no run through the pack with the shield down
public class CombatCommitWitherCornerNextTest {

    private static final long NOW = 1000;
    private static final long NEVER = CombatCommit.NEVER;

    private static Foe wither(int id, double distance, double gap, long sinceHit) {
        return new Foe(id, distance, false, false, sinceHit, Kind.NORMAL, gap).withWither(true);
    }

    // with a line to it: one alone is fought for being in the way, two or more are run from
    private static Foe seen(int id, double distance, double gap) {
        return new Foe(id, distance, false, false, NEVER, Kind.NORMAL, gap, true, NEVER).withWither(true);
    }

    private static Tick tick(long now, Way way, Foe... foes) {
        return new Tick(now, 18, 0, 0, List.of(foes), null, way, true);
    }

    // three wither skeletons on us and a run that goes nowhere: the corner fight on one of them
    private static CombatCommit cornered(boolean on) {
        CombatCommit c = new CombatCommit();
        c.witherCornerNext(on);
        Foe[] pack = {wither(1, 2, 1.6, NEVER), wither(2, 2.5, 2.1, NEVER), wither(3, 2.8, 2.4, NEVER)};
        for (long now = NOW; now < NOW + 200 && c.mode() != Mode.FIGHT; now++) c.step(tick(now, Way.NONE, pack));
        assertEquals(Mode.FIGHT, c.mode());
        return c;
    }

    private static int other(CombatCommit c) {
        return c.targetId() == 2 ? 3 : 2;
    }

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("wither_corner_next"), 0);
    }

    @Test
    public void theNextInReachIsTheSameFightUnhurt() {
        CombatCommit c = cornered(true);
        int next = other(c);
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 300, Way.NONE, wither(next, 0.9, 0.5, NEVER), wither(7, 1.8, 1.4, NEVER))));
        assertEquals(next, c.targetId());
        // and the one after it too: the corner is kept
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 340, Way.NONE, wither(7, 1.2, 0.8, NEVER))));
        assertEquals(7, c.targetId());
    }

    @Test
    public void offTheFightEnds() {
        CombatCommit c = cornered(false);
        assertEquals(Event.FIGHT_DEAD, c.step(tick(NOW + 300, Way.NONE, wither(other(c), 0.9, 0.5, NEVER))));
    }

    @Test
    public void twoLeftInSightAreFoughtOn() {
        for (boolean on : new boolean[] {true, false}) {
            CombatCommit c = cornered(on);
            int next = other(c);
            Event event = c.step(tick(NOW + 300, Way.NONE, seen(next, 0.9, 0.5), seen(7, 1.8, 1.4)));
            assertEquals(on, event == Event.FIGHT_NEXT);
        }
    }

    @Test
    public void notOutOfReachNotOnARimNotUnderFire() {
        CombatCommit c = cornered(true);
        assertEquals(Event.FIGHT_DEAD, c.step(tick(NOW + 300, Way.NONE, wither(other(c), 6, 5.6, NEVER))));
        c = cornered(true);
        assertEquals(Event.FIGHT_DEAD, c.step(tick(NOW + 300, Way.NONE.withRim(true), wither(other(c), 0.9, 0.5, NEVER))));
        c = cornered(true);
        Foe blaze = new Foe(9, 12, true, false, 5, Kind.NORMAL, 12);
        assertEquals(Event.FIGHT_DEAD, c.step(tick(NOW + 300, Way.NONE, wither(other(c), 0.9, 0.5, NEVER), blaze)));
    }

    // ---- wither_run_turn

    private static Event runThen(int rule, double ahead, Way way, Foe... pack) {
        CombatCommit c = new CombatCommit();
        c.step(tick(NOW, way, pack));
        assertEquals(Mode.RUN, c.mode());
        c.packWay(rule, ahead, 18);
        return c.step(tick(NOW + 5, way, pack));
    }

    @Test
    public void aRunThatCostsTheHpLeftIsTheCornerFight() {
        Foe[] near = {seen(1, 1.4, 1), seen(2, 3.5, 3.1)};
        assertEquals(Event.RUN_TO_FIGHT, runThen(1, 28, Way.NONE, near));
        // off, a free path, no word of it, a rim
        assertEquals(Event.NONE, runThen(0, 28, Way.NONE, near));
        assertEquals(Event.NONE, runThen(1, 3, Way.NONE, near));
        assertEquals(Event.NONE, runThen(1, Double.NaN, Way.NONE, near));
        assertEquals(Event.NONE, runThen(1, 28, Way.NONE.withRim(true), near));
        // none in contact
        assertEquals(Event.NONE, runThen(1, 28, Way.NONE, seen(1, 3.6, 3.2), seen(2, 3.8, 3.4)));
    }

    // ---- wither_run_turn 2

    private static CombatCommit first(int rule, float health, Way way, Foe... pack) {
        CombatCommit c = new CombatCommit();
        c.packWay(rule, Double.NaN, health);
        c.step(new Tick(NOW, health, 0, 0, List.of(pack), null, way, true));
        return c;
    }

    @Test
    public void threeInContactAreNotRunFrom() {
        Foe[] three = {seen(1, 2.4, 2), seen(2, 3.5, 3.1), seen(3, 5.5, 5.1)};
        CombatCommit c = first(2, 16, Way.NONE, three);
        assertEquals(Mode.FIGHT, c.mode());
        assertEquals(CombatCommit.Why.CORNERED, c.why());
        assertEquals(1, c.targetId());
        // off, value 1 without a price, too few hp, a rim
        assertEquals(Mode.RUN, first(0, 20, Way.NONE, three).mode());
        assertEquals(Mode.RUN, first(1, 20, Way.NONE, three).mode());
        assertEquals(Mode.RUN, first(2, 15.5f, Way.NONE, three).mode());
        assertEquals(Mode.RUN, first(2, 20, Way.NONE.withRim(true), three).mode());
        // two, four, none in contact: the run
        assertEquals(Mode.RUN, first(2, 20, Way.NONE, three[0], three[1]).mode());
        assertEquals(Mode.RUN, first(2, 20, Way.NONE, three[0], three[1], three[2], seen(4, 5, 4.6)).mode());
        assertEquals(Mode.RUN, first(2, 20, Way.NONE, seen(1, 3.4, 3), three[1], three[2]).mode());
    }

    @Test
    public void theNextOfTheCornerWithinThreeBlocks() {
        CombatCommit c = cornered(true);
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 300, Way.NONE, seen(7, 2.6, 2.2), seen(8, 4, 3.6))));
        assertEquals(7, c.targetId());
    }
}
