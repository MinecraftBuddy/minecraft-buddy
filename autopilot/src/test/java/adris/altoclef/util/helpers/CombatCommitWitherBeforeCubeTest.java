package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (wither_before_cube, cube_blow_run_hazard) a wither skeleton in reach goes before a small cube: in the no-room pick, the pick
// after a kill and the target in reach; and the cube blow pauses a run only with lava or a rim near
public class CombatCommitWitherBeforeCubeTest {

    private static final long NOW = 1000;
    private static final long NEVER = CombatCommit.NEVER;

    private static Foe cube(int id, double distance, double gap, double x, double z) {
        return cube(id, distance, gap, x, z, NEVER);
    }

    // a cube that hit us sinceHit ticks ago: the fight starts on it
    private static Foe cube(int id, double distance, double gap, double x, double z, long sinceHit) {
        return new Foe(id, distance, false, false, sinceHit, Kind.NORMAL, gap).withSplit("magma_cube", true, x, 0, z);
    }

    private static Foe wither(int id, double distance, double gap) {
        return new Foe(id, distance, false, false, NEVER, Kind.NORMAL, gap).withWither(true);
    }

    private static Tick tick(long now, Foe target, Foe... foes) {
        return new Tick(now, 20, 0, 0, List.of(foes), target, Way.NONE, true);
    }

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("wither_before_cube"), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get("cube_blow_run_hazard"), 0);
    }

    // ---- the cube blow's gate

    @Test
    public void aWitherSkeletonInReachTakesTheBlowAway() {
        assertFalse(CubeReach.blowAllowed(true, true, true, true, true));
        assertFalse(CubeReach.blowAllowed(false, true, true, true, true));
        // the key off: as before
        assertTrue(CubeReach.blowAllowed(true, false, true, true, false));
    }

    @Test
    public void aRunOnAPlainFloorTakesNoBlow() {
        assertFalse(CubeReach.blowAllowed(false, false, false, true, true));
        // lava or a rim near: the blow's reason, as before
        assertTrue(CubeReach.blowAllowed(false, true, false, true, true));
        // a fight: as before
        assertTrue(CubeReach.blowAllowed(true, false, false, true, true));
        // the key off: as before
        assertTrue(CubeReach.blowAllowed(false, false, false, false, true));
    }

    // ---- the target picks

    private static CombatCommit fighting(boolean on, Foe target, Foe... foes) {
        CombatCommit c = new CombatCommit();
        c.witherBeforeCube(on);
        c.step(tick(NOW, target, foes));
        assertEquals(Mode.FIGHT, c.mode());
        assertEquals(target.id(), c.targetId());
        return c;
    }

    @Test
    public void aCubeTargetInReachGivesWayToAWitherSkeletonInReach() {
        Foe onUs = cube(1, 1.2, 0.6, 1, 0, 3);
        CombatCommit c = fighting(true, onUs, onUs);
        Foe skel = wither(5, 1.8, 1.2);
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 1, onUs, onUs, skel)));
        assertEquals(5, c.targetId());
        // and stays there: the wither skeleton is no cube
        assertEquals(Event.NONE, c.step(tick(NOW + 2, skel, onUs, skel)));
        assertEquals(5, c.targetId());
    }

    @Test
    public void withTheKeyOffTheCubeInReachStays() {
        Foe onUs = cube(1, 1.2, 0.6, 1, 0, 3);
        CombatCommit c = fighting(false, onUs, onUs);
        Foe skel = wither(5, 1.8, 1.2);
        assertEquals(Event.NONE, c.step(tick(NOW + 1, onUs, onUs, skel)));
        assertEquals(1, c.targetId());
    }

    @Test
    public void aWitherSkeletonOutOfReachLeavesTheCube() {
        Foe onUs = cube(1, 1.2, 0.6, 1, 0, 3);
        CombatCommit c = fighting(true, onUs, onUs);
        Foe skel = wither(5, 6, 5.5);
        assertEquals(Event.NONE, c.step(tick(NOW + 1, onUs, onUs, skel)));
        assertEquals(1, c.targetId());
    }

    @Test
    public void afterACubeDiesAWitherSkeletonInReachGoesBeforeItsSplit() {
        Foe big = cube(1, 1.2, 0.6, 1, 0, 3);
        CombatCommit c = fighting(true, big, big);
        Foe split = cube(2, 1.0, 0.5, 1.2, 0.2);
        Foe skel = wither(5, 1.8, 1.2);
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 1, null, split, skel)));
        assertEquals(5, c.targetId());
    }

    @Test
    public void withTheKeyOffTheSplitIsNext() {
        Foe big = cube(1, 1.2, 0.6, 1, 0, 3);
        CombatCommit c = fighting(false, big, big);
        Foe split = cube(2, 1.0, 0.5, 1.2, 0.2);
        Foe skel = wither(5, 1.8, 1.2);
        assertEquals(Event.FIGHT_NEXT, c.step(tick(NOW + 1, null, split, skel)));
        assertEquals(2, c.targetId());
    }

    // the no-room fight: a run going nowhere with a cube nearest in reach and a wither skeleton in reach too
    private static CombatCommit runFrom(boolean on) {
        CombatCommit c = new CombatCommit();
        c.witherBeforeCube(on);
        Foe far = new Foe(900, 8, false, false, NEVER);
        assertEquals(Event.RUN_START, c.step(new Tick(NOW, 8, 0, 0, List.of(far), null)));
        return c;
    }

    private static int noRoomPick(boolean on) {
        CombatCommit c = runFrom(on);
        Foe cubeOnUs = cube(1, 1.0, 0.4, 1, 0);
        Foe skel = wither(5, 2.0, 1.4);
        for (long now = NOW + 1; now <= NOW + CombatCommit.NO_ROOM_TICKS + 2; now++) {
            Event e = c.step(new Tick(now, 8, 0, 0, List.of(cubeOnUs, skel), null, Way.NONE, true, true));
            if (e == Event.RUN_TO_FIGHT) return c.targetId();
        }
        return -1;
    }

    @Test
    public void theNoRoomFightTakesTheWitherSkeletonOverTheNearerCube() {
        assertEquals(5, noRoomPick(true));
        assertEquals(1, noRoomPick(false));
    }
}
