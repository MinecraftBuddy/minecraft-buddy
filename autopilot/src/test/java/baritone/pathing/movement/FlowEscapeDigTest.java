/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.pathing.movement;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.api.pathing.movement.ActionCosts;
import baritone.pathing.movement.movements.MovementTraverse;
import baritone.utils.BlockStateInterface;
import baritone.utils.ToolSet;
import baritone.utils.pathing.BetterWorldBorder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// realfort-mobs12 r47 (14 Dec 2026): a one-cell cave pocket after a creeper's run, a current at the feet on a stone floor,
// stone round the feet, the way north one block of stone away. the water at the feet sat beside every wall and on the floor,
// so no block could be dug and the search had no first move for 35 game minutes. with the spot noted (flow_escape) the water
// at the feet's and the head's height lets a dig beside it go (flow_escape_dig); water higher up and lava still stop it
public class FlowEscapeDigTest {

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
            }, true, false, true, 0, 1.0f, 20.0, false);
        }
    }

    private Settings settings;
    private boolean potions;

    @Before
    public void setUp() {
        ItemFixture.boot();
        try {
            settings = BaritoneAPI.getSettings();
        } catch (Throwable t) {
            Assume.assumeNoException("needs the shadow BaritoneAPI from the bench harness", t);
        }
        potions = settings.considerPotionEffects.value;
        settings.considerPotionEffects.value = false;
        FlowEscape.reset();
    }

    @After
    public void tearDown() {
        if (settings != null) {
            settings.considerPotionEffects.value = potions;
        }
        FlowEscape.reset();
    }

    private static BlockState flowing(int level) {
        return Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, level);
    }

    // stone from y 8 to 13 round (0, 0); the feet at 0 10 0 in a current, the head cell open; north: stone at the feet,
    // air at the head; west: air at the feet, diorite at the head with water over it; magma over the head
    private static MapWorld pocket() {
        MapWorld w = new MapWorld();
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                for (int y = 8; y <= 13; y++) {
                    w.set(x, y, z, Blocks.STONE.defaultBlockState());
                }
            }
        }
        w.set(0, 10, 0, flowing(3));
        w.set(0, 11, 0, Blocks.AIR.defaultBlockState());
        w.set(0, 12, 0, Blocks.MAGMA_BLOCK.defaultBlockState());
        w.set(0, 11, -1, Blocks.AIR.defaultBlockState());
        w.set(-1, 10, 0, Blocks.AIR.defaultBlockState());
        w.set(-1, 11, 0, Blocks.DIORITE.defaultBlockState());
        w.set(-1, 12, 0, flowing(1));
        return w;
    }

    @Test
    public void withoutTheNoteThePocketHasNoStep() {
        Ctx c = new Ctx(pocket());
        assertEquals(ActionCosts.COST_INF, MovementTraverse.cost(c, 0, 10, 0, 0, -1), 0);
        assertEquals(ActionCosts.COST_INF, MovementTraverse.cost(c, 0, 10, 0, 1, 0), 0);
        assertEquals(ActionCosts.COST_INF, MovementTraverse.cost(c, 0, 10, 0, 0, 1), 0);
        assertEquals(ActionCosts.COST_INF, MovementTraverse.cost(c, 0, 10, 0, -1, 0), 0);
    }

    @Test
    public void withTheNoteTheStoneBesideTheFeetIsDug() {
        Ctx c = new Ctx(pocket());
        c.flowEscape = new FlowEscape.Box(0, 10, 0);
        double north = MovementTraverse.cost(c, 0, 10, 0, 0, -1);
        assertTrue("got " + north, north < ActionCosts.COST_INF);
        double east = MovementTraverse.cost(c, 0, 10, 0, 1, 0);
        assertTrue("got " + east, east < ActionCosts.COST_INF);
    }

    @Test
    public void waterOverTheBlockStillStopsTheDig() {
        Ctx c = new Ctx(pocket());
        c.flowEscape = new FlowEscape.Box(0, 10, 0);
        // west: the diorite at the head has water two over the feet on it, which would pour onto the head
        assertEquals(ActionCosts.COST_INF, MovementTraverse.cost(c, 0, 10, 0, -1, 0), 0);
    }

    @Test
    public void lavaBesideStillStopsTheDig() {
        MapWorld w = pocket();
        w.set(0, 10, -2, Blocks.LAVA.defaultBlockState());
        Ctx c = new Ctx(w);
        c.flowEscape = new FlowEscape.Box(0, 10, 0);
        assertEquals(ActionCosts.COST_INF, MovementTraverse.cost(c, 0, 10, 0, 0, -1), 0);
    }

    @Test
    public void theBoxReachesTheFeetAndTheHeadAndBelow() {
        FlowEscape.Box b = new FlowEscape.Box(0, 10, 0);
        assertTrue(FlowEscape.digPasses(b, 1, 10, 0));
        assertTrue(FlowEscape.digPasses(b, 0, 11, 0));
        assertTrue(FlowEscape.digPasses(b, 5, 8, -5));
        assertFalse("over the head", FlowEscape.digPasses(b, 0, 12, 0));
        assertFalse("too far down", FlowEscape.digPasses(b, 0, 7, 0));
        assertFalse("beyond the range", FlowEscape.digPasses(b, 6, 10, 0));
        assertFalse("no box", FlowEscape.digPasses(null, 0, 10, 0));
    }

    @Test
    public void theSwitchIsOnByDefault() {
        assertTrue(FlowEscape.digOn());
    }
}
