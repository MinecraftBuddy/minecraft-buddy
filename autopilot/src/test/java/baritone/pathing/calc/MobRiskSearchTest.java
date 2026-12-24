package baritone.pathing.calc;

import adris.altoclef.util.helpers.ItemFixture;
import adris.altoclef.util.helpers.MobThreat;
import adris.altoclef.util.helpers.RiskField;
import adris.altoclef.util.helpers.Tuning;
import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.movement.RiskCost;
import baritone.utils.BlockStateInterface;
import baritone.utils.ToolSet;
import baritone.utils.pathing.BetterWorldBorder;
import baritone.utils.pathing.Favoring;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

// S137 step 2: a zombie that wants us beside the straight way. without risk_mobs the search walks past it; with it the path
// bends away, and the search line's hp from the mobs is lower on the bent path. the same fake world as CliffAvoidanceTest,
// and the same skip when there is no shadow BaritoneAPI around
public class MobRiskSearchTest {

    private static final class MapWorld extends BlockStateInterface {
        final Map<Long, BlockState> blocks = new HashMap<>();

        MapWorld() {
            super(new BetterWorldBorder(new WorldBorder()), -64, 384);
        }

        void set(int x, int y, int z, BlockState s) {
            blocks.put(BlockPos.asLong(x, y, z), s);
        }

        @Override
        protected BlockState getUncached(int x, int y, int z) {
            // y comes in shifted by -minY
            return blocks.getOrDefault(BlockPos.asLong(x, y - 64, z), Blocks.AIR.defaultBlockState());
        }

        @Override
        public boolean isLoaded(int x, int z) {
            return true;
        }

        @Override
        public boolean worldContainsLoadedChunk(int x, int z) {
            return true;
        }
    }

    private static final class Ctx extends CalculationContext {
        Ctx(BlockStateInterface bsi) {
            super(null, true, null, null, bsi, new ToolSet(null) {
                @Override
                public double getStrVsBlock(BlockState state) {
                    float hardness = state.getBlock().defaultDestroyTime();
                    return hardness < 0 ? -1 : hardness == 0 ? 1 : 8.0 / (hardness * 30);
                }
            }, false, false, true, 0, 1.0f, 20.0, false);
        }
    }

    private Settings settings;
    private boolean potions;
    private String tuningWas;
    private Path tuning;

    @Before
    public void setUp() throws Exception {
        ItemFixture.boot();
        try {
            settings = BaritoneAPI.getSettings();
        } catch (Throwable t) {
            Assume.assumeNoException("needs the shadow BaritoneAPI from the bench harness", t);
        }
        potions = settings.considerPotionEffects.value;
        settings.considerPotionEffects.value = false;
        tuningWas = System.getProperty("buddy.tuning");
        tuning = Files.createTempFile("tuning", ".properties");
        System.setProperty("buddy.tuning", tuning.toString());
    }

    @After
    public void tearDown() throws Exception {
        if (settings != null) {
            settings.considerPotionEffects.value = potions;
        }
        if (tuning != null) {
            Files.writeString(tuning, "");
            Tuning.now("risk_mobs", 0);
            Files.deleteIfExists(tuning);
        }
        if (tuningWas == null) {
            System.clearProperty("buddy.tuning");
        } else {
            System.setProperty("buddy.tuning", tuningWas);
        }
        RiskField.clear(0);
        RiskField.alert(false);
        RiskField.taskWalk(false);
    }

    // a floor of stone at y 63, x -2 to 14 and z -8 to 8
    private static MapWorld floor() {
        MapWorld w = new MapWorld();
        for (int x = -2; x <= 14; x++) {
            for (int z = -8; z <= 8; z++) {
                w.set(x, 63, z, Blocks.STONE.defaultBlockState());
            }
        }
        return w;
    }

    private record Found(List<BetterBlockPos> path, double mobHp, int[] shaped) {}

    private static Found search(boolean mobs) throws Exception {
        Files.writeString(Path.of(System.getProperty("buddy.tuning")), "risk_mobs=" + (mobs ? 1 : 0) + "\n");
        assertEquals(mobs ? 1 : 0, Tuning.now("risk_mobs", 0), 0);
        // a zombie a block to the side of the way from (0, 64, 0) to (12, 64, 0), halfway; the test's context has no world,
        // so neither has the field
        RiskField.clear(0);
        RiskField.offer(1, null, false, List.of(new RiskField.Source(7, MobThreat.of("zombie", 1), 6.5, 64, 1.5, 1, 1, true)));
        Ctx ctx = new Ctx(floor());
        BetterBlockPos start = new BetterBlockPos(0, 64, 0);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, new GoalBlock(12, 64, 0), new Favoring(null, ctx), ctx);
        Optional<IPath> p;
        try {
            ctx.claimSearchCaches();
            p = pf.calculate0(10000, 10000);
        } finally {
            ctx.releaseSearchCaches();
        }
        assertTrue(p.isPresent());
        IPath path = p.get().postProcess();
        RiskCost.Search risk = pf.risk();
        assertNotNull(risk.mobs);
        assertEquals(mobs, risk.mobsPriced);
        double hp = 0, arrival = 0;
        for (int i = 0; i < path.movements().size(); i++) {
            double cost = path.movements().get(i).getCost();
            arrival += cost;
            BetterBlockPos at = path.positions().get(i + 1);
            hp += RiskCost.mobHp(risk, at.x, at.y, at.z, cost, arrival);
        }
        return new Found(path.positions(), hp, RiskCost.shaped(risk, 1));
    }

    private static int mostNegativeZ(List<BetterBlockPos> path) {
        int most = 0;
        for (BetterBlockPos pos : path) {
            most = Math.min(most, pos.z);
        }
        return most;
    }

    @Test
    public void thePathBendsAwayFromAZombieOnlyUnderRiskMobs() throws Exception {
        Found off = search(false);
        Found on = search(true);
        assertEquals("walked straight without the key: " + off.path(), 0, mostNegativeZ(off.path()));
        assertTrue("did not bend away: " + on.path(), mostNegativeZ(on.path()) <= -2);
        assertTrue("bent but no safer: " + on.mobHp() + " against " + off.mobHp(), on.mobHp() < off.mobHp());
        // off, the field still prices the path for the search line, and steered nothing; on, the zombie steered it
        assertTrue(off.mobHp() > 0);
        assertEquals(0, off.shaped().length);
        assertEquals(1, on.shaped().length);
        assertEquals(7, on.shaped()[0]);
    }

    // the search as it stands: the keys and the field are the test's
    private static Found route(boolean priced) throws Exception {
        Ctx ctx = new Ctx(floor());
        BetterBlockPos start = new BetterBlockPos(0, 64, 0);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, new GoalBlock(12, 64, 0), new Favoring(null, ctx), ctx);
        Optional<IPath> p;
        try {
            ctx.claimSearchCaches();
            p = pf.calculate0(10000, 10000);
        } finally {
            ctx.releaseSearchCaches();
        }
        assertTrue(p.isPresent());
        RiskCost.Search risk = pf.risk();
        assertNotNull(risk.mobs);
        assertEquals(priced, risk.mobsPriced);
        return new Found(p.get().postProcess().positions(), risk.mobLambda, RiskCost.shaped(risk, 1));
    }

    // S137, a place goal by a safer route: under risk_flee, with risk_mobs off, the walk's search prices the mobs only while
    // the danger meter is over calm, with the flee search's lambda, or while the field remembers a mob a route was given
    // up for
    @Test
    public void underRiskFleeThePathBendsWhileTheMeterIsOverCalmOrTheFieldRemembers() throws Exception {
        Files.writeString(Path.of(System.getProperty("buddy.tuning")), "risk_flee=1\nrisk_mobs=0\n");
        assertEquals(1, Tuning.now("risk_flee", 0), 0);
        RiskField.clear(0);
        RiskField.alert(false);
        RiskField.taskWalk(true);
        RiskField.offer(1, null, false, List.of(new RiskField.Source(7, MobThreat.of("zombie", 1), 6.5, 64, 1.5, 1, 1, true)));
        Found calm = route(false);
        assertEquals("walked straight in calm: " + calm.path(), 0, mostNegativeZ(calm.path()));
        RiskField.alert(true);
        // (a fight's walk is as it was)
        RiskField.taskWalk(false);
        assertEquals(0, mostNegativeZ(route(false).path()));
        RiskField.taskWalk(true);
        Found danger = route(true);
        assertTrue("did not bend away: " + danger.path(), mostNegativeZ(danger.path()) <= -2);
        // (the test's context is at 20 hp: twice the travel search's 80 ticks an hp)
        assertEquals(2 * RiskCost.LAMBDA, danger.mobHp(), 1e-9);
        // calm again, the zombie remembered and out of the live field: still priced where it was
        assertEquals(1, RiskField.remember(2));
        RiskField.alert(false);
        RiskField.offer(3, null, false, List.of());
        Found kept = route(true);
        assertTrue("did not bend away from the remembered one: " + kept.path(), mostNegativeZ(kept.path()) <= -2);
        // the key off: step 3 as it stood
        Files.writeString(Path.of(System.getProperty("buddy.tuning")), "risk_flee=1\nrisk_flee_route=0\n");
        Tuning.now("risk_flee", 0);
        RiskField.alert(true);
        assertEquals(0, mostNegativeZ(route(false).path()));
    }

    // two corridors three wide from (0, 64, 0), west and south; a wither skeleton in a niche beside the west one, seven off
    private static MapWorld corridors() {
        MapWorld w = new MapWorld();
        for (int i = -1; i <= 34; i++) {
            for (int j = -1; j <= 1; j++) {
                w.set(-i, 63, j, Blocks.STONE.defaultBlockState());
                w.set(j, 63, i, Blocks.STONE.defaultBlockState());
            }
        }
        for (int x = -7; x <= -5; x++) {
            for (int z = -6; z <= -2; z++) {
                w.set(x, 63, z, Blocks.STONE.defaultBlockState());
            }
        }
        return w;
    }

    private static BetterBlockPos runEnd(double weight) throws Exception {
        Files.writeString(Path.of(System.getProperty("buddy.tuning")), "risk_mobs=0\nrun_melee_hp=" + weight + "\n");
        assertEquals(weight, Tuning.now("run_melee_hp", 0), 0);
        RiskField.clear(0);
        RiskField.offer(1, null, false, List.of(new RiskField.Source(7, MobThreat.of("wither_skeleton", 1), -5.5, 64, -4.5, 1, 1, true)));
        var chase = adris.altoclef.util.helpers.RunKeepAhead.chase(new double[]{-5.5}, new double[]{64}, new double[]{-4.5}, 7);
        // the run began six blocks east: the west end is five blocks nearer, the way it takes with nothing to choose by
        var goal = new adris.altoclef.util.baritone.GoalCommittedRun(6, 0, 24, 17, List::of, null, false, null, () -> chase);
        goal.refresh();
        Ctx ctx = new Ctx(corridors());
        BetterBlockPos start = new BetterBlockPos(0, 64, 0);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, goal, new Favoring(null, ctx), ctx);
        Optional<IPath> p;
        try {
            ctx.claimSearchCaches();
            p = pf.calculate0(10000, 10000);
        } finally {
            ctx.releaseSearchCaches();
        }
        assertTrue(p.isPresent());
        return p.get().getDest();
    }

    // (run_melee_hp) the run past a wither skeleton that can be on the way in time goes the other way once its blows are priced
    @Test
    public void aRunTakesTheWayTheWitherSkeletonCannotReachInTime() throws Exception {
        try {
            assertTrue("west by the shorter way: " + runEnd(0), runEnd(0).x < -10);
            assertTrue("south, off its reach: " + runEnd(1), runEnd(1).z > 10);
        } finally {
            Files.writeString(Path.of(System.getProperty("buddy.tuning")), "");
            Tuning.now("run_melee_hp", 0);
        }
    }
}
