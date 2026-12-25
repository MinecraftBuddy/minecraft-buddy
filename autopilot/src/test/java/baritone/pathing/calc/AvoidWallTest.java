package baritone.pathing.calc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.Tuning;
import baritone.altoclef.AltoClefSettings;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.utils.BetterBlockPos;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// (Tuning avoid_wall) cells kept out of the paths: the search goes round them and does not dig at their air
public class AvoidWallTest {

    // as wide as the floor, no way round, and with no floor of its own: there a block is put down for the step, and that way the
    // search got in (a cell with a floor was shut already, canWalkOn asks the cell over it)
    private static final Predicate<BlockPos> ACROSS = p -> p.getX() >= 5 && p.getX() <= 10;

    private final VineLogPathTest base = new VineLogPathTest();

    @Before
    public void setUp() {
        base.setUp();
        AltoClefSettings.getInstance().getForceAvoidWalkThroughPredicates().clear();
    }

    @After
    public void tearDown() {
        AltoClefSettings.getInstance().getForceAvoidWalkThroughPredicates().clear();
        base.tearDown();
    }

    private static VineLogPathTest.Result over(Predicate<BlockPos> zone) {
        VineLogPathTest.MapWorld w = new VineLogPathTest.MapWorld();
        for (int x = -4; x <= 16; x++) for (int z = -12; z <= 12; z++) if (zone != ACROSS || x < 5 || x > 10) w.set(x, 63, z, Blocks.STONE.defaultBlockState());
        AltoClefSettings.getInstance().getForceAvoidWalkThroughPredicates().add(zone);
        return VineLogPathTest.path(w, new BetterBlockPos(0, 64, 0), new GoalBlock(12, 64, 0), zone == ACROSS);
    }

    @Test
    public void roundTheZone() {
        Predicate<BlockPos> zone = p -> p.getX() >= 5 && p.getX() <= 7 && Math.abs(p.getZ()) <= 6;
        VineLogPathTest.Result r = over(zone);
        assertTrue(r.inGoal);
        for (BetterBlockPos p : r.positions) assertFalse(p + " in the zone", zone.test(p));
    }

    @Test
    public void neverThroughAZoneAcrossTheWay() {
        assertFalse(over(ACROSS).positions.stream().anyMatch(ACROSS));
    }

    @Test
    public void withoutTheSwitchItLeadsThrough() throws Exception {
        String was = System.getProperty("buddy.tuning");
        Path tuning = Files.createTempFile("avoid", ".tuning");
        try {
            Files.writeString(tuning, "avoid_wall=0");
            System.setProperty("buddy.tuning", tuning.toString());
            assertEquals(0, Tuning.now("avoid_wall", 1), 0);
            assertTrue(over(ACROSS).positions.stream().anyMatch(ACROSS));
        } finally {
            Files.writeString(tuning, "");
            Tuning.now("avoid_wall", 1);
            Files.deleteIfExists(tuning);
            if (was == null) System.clearProperty("buddy.tuning");
            else System.setProperty("buddy.tuning", was);
        }
    }

    @Test
    public void outOfTheZoneItStandsIn() {
        // only the way out is asked of it: the zones of the hunt stay open while the player is inside
        VineLogPathTest.Result r = over(p -> p.getX() == 0 && p.getZ() == 0);
        assertTrue(r.inGoal);
    }
}
