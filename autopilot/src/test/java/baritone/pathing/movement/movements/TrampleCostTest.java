/*
 * This file is part of Soprano.
 *
 * Soprano is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Soprano is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Soprano.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.pathing.movement.movements;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.pathing.movement.CalculationContext;
import baritone.utils.BlockStateInterface;
import baritone.utils.ToolSet;
import baritone.utils.pathing.BetterWorldBorder;
import baritone.utils.pathing.MutableMoveResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static baritone.api.pathing.movement.ActionCosts.COST_INF;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

// a step or a drop down onto farmland tramples the crop (Tuning trample_cost): it costs extra, a walk over it does not. skips
// itself without the bench harness's shadow BaritoneAPI, as DiagonalAscendTest does
public class TrampleCostTest {

    private static BlockState stone() {
        return Blocks.STONE.defaultBlockState();
    }

    private static final int FLOOR = 63;
    private static final int FEET = FLOOR + 1;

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
        Ctx(BlockStateInterface bsi, double trample) {
            // a tool that can't mine anything quickly enough to matter: the blocked corner stays blocked
            super(null, true, null, null, bsi, new ToolSet(null) {
                @Override
                public double getStrVsBlock(BlockState state) {
                    float hardness = state.getBlock().defaultDestroyTime();
                    return hardness < 0 ? -1 : hardness == 0 ? 1 : 8.0 / (hardness * 30);
                }
            }, false, false, true, 0, 1.0f, 20.0, false);
            this.trampleCost = trample;
        }
    }


    private Settings settings;
    private boolean potions;
    private boolean diagonalDescend;

    @Before
    public void setUp() {
        ItemFixture.boot();
        try {
            settings = BaritoneAPI.getSettings();
        } catch (Throwable t) {
            Assume.assumeNoException("needs the shadow BaritoneAPI from the bench harness", t);
        }
        potions = settings.considerPotionEffects.value;
        diagonalDescend = settings.allowDiagonalDescend.value;
        settings.allowDiagonalDescend.value = true;
        settings.considerPotionEffects.value = false;
    }

    @After
    public void tearDown() {
        if (settings != null) {
            settings.considerPotionEffects.value = potions;
            settings.allowDiagonalDescend.value = diagonalDescend;
        }
    }

    private static final double EXTRA = 60;

    // stone at the origin's floor, and round it a field this many blocks lower
    private static MapWorld field(int lower, BlockState ground) {
        MapWorld w = new MapWorld();
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                w.set(x, FLOOR - lower, z, ground);
                w.set(x, FLOOR - lower - 1, z, stone());
            }
        }
        w.set(0, FLOOR, 0, stone());
        return w;
    }

    private static double straight(int lower, BlockState ground, double trample) {
        MutableMoveResult res = new MutableMoveResult();
        MovementDescend.cost(new Ctx(field(lower, ground), trample), 0, FEET, 0, 1, 0, res);
        assertTrue("a way down " + lower, res.cost < COST_INF);
        assertEquals(FEET - lower, res.y);
        return res.cost;
    }

    private static double diagonal(BlockState ground, double trample) {
        Ctx ctx = new Ctx(field(1, ground), trample);
        MutableMoveResult res = new MutableMoveResult();
        MovementDiagonal.cost(ctx, 0, FEET, 0, 1, 1, res);
        assertTrue("a diagonal down", res.cost < COST_INF);
        assertEquals(FEET - 1, res.y);
        return res.cost;
    }

    @Test
    public void aStepOrADropDownOntoFarmlandCostsMore() {
        BlockState farm = Blocks.FARMLAND.defaultBlockState();
        for (int lower = 1; lower <= 3; lower++) {
            assertEquals("down " + lower, straight(lower, farm, 0) + EXTRA, straight(lower, farm, EXTRA), 1e-6);
            assertEquals("stone, down " + lower, straight(lower, stone(), 0), straight(lower, stone(), EXTRA), 1e-6);
        }
        assertEquals(diagonal(farm, 0) + EXTRA, diagonal(farm, EXTRA), 1e-6);
        assertEquals(diagonal(stone(), 0), diagonal(stone(), EXTRA), 1e-6);
    }

    @Test
    public void aWalkOverTheFieldCostsNothingExtra() {
        MapWorld w = field(0, Blocks.FARMLAND.defaultBlockState());
        MutableMoveResult a = new MutableMoveResult();
        MovementDiagonal.cost(new Ctx(w, 0), 0, FEET, 0, 1, 1, a);
        MutableMoveResult b = new MutableMoveResult();
        MovementDiagonal.cost(new Ctx(w, EXTRA), 0, FEET, 0, 1, 1, b);
        assertTrue(a.cost < COST_INF);
        assertEquals(a.cost, b.cost, 1e-6);
    }
}
