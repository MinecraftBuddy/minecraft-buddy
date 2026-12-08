package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.BeforeClass;
import org.junit.Test;

// (shear_in_hand) the shear task's rule and the stack the break puts into the hand before the swing. A block off the shears'
// list reaches the wool tag, which a unit test has no data for: the blocks here are on the list, or turned down by the stack
public class ShearHandTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    // per test, after the boot (an item stack needs the bound components)
    private final ItemStack shears = new ItemStack(Items.SHEARS);
    private final ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
    private final ItemStack sword = new ItemStack(Items.IRON_SWORD);
    private final ItemStack dirt = new ItemStack(Items.DIRT, 12);

    // the shear task's forced rule for a task shearing these blocks
    private static BiPredicate<BlockState, ItemStack> task(Block... own) {
        Set<Block> set = Set.of(own);
        return (state, stack) -> ShearHand.shearsFor(state, stack, set);
    }

    @Test
    public void glowLichenAndLargeFernAreOnTheShearsList() {
        assertTrue(ItemHelper.areShearsEffective(Blocks.GLOW_LICHEN));
        assertTrue(ItemHelper.areShearsEffective(Blocks.LARGE_FERN));
        assertTrue(ItemHelper.areShearsEffective(Blocks.SHORT_GRASS));
        assertTrue(ItemHelper.areShearsEffective(Blocks.DEAD_BUSH));
    }

    @Test
    public void theRuleWantsShearsOnly() {
        BlockState lichen = Blocks.GLOW_LICHEN.defaultBlockState();
        assertTrue(ShearHand.shearsFor(lichen, shears, Set.of(Blocks.GLOW_LICHEN)));
        assertFalse(ShearHand.shearsFor(lichen, pick, Set.of(Blocks.GLOW_LICHEN)));
        assertFalse(ShearHand.shearsFor(Blocks.STONE.defaultBlockState(), pick, Set.of(Blocks.GLOW_LICHEN)));
    }

    @Test
    public void shearsGoIntoTheHandForAnInstantBlock() {
        // short grass and dead bush break in one swing: the plain tool swap skips them
        List<ItemStack> bag = List.of(pick, dirt, sword, shears);
        assertEquals(3, ShearHand.pick(bag, pick, Blocks.SHORT_GRASS.defaultBlockState(), task(Blocks.SHORT_GRASS)));
        assertEquals(3, ShearHand.pick(bag, sword, Blocks.DEAD_BUSH.defaultBlockState(), task(Blocks.DEAD_BUSH)));
        assertEquals(3, ShearHand.pick(bag, ItemStack.EMPTY, Blocks.GLOW_LICHEN.defaultBlockState(), task(Blocks.GLOW_LICHEN)));
    }

    @Test
    public void noSwapWithShearsInHandOrNoShearsInTheBag() {
        BlockState fern = Blocks.FERN.defaultBlockState();
        assertEquals(-1, ShearHand.pick(List.of(pick, dirt, shears), shears, fern, task(Blocks.FERN)));
        assertEquals(-1, ShearHand.pick(List.of(pick, dirt), pick, fern, task(Blocks.FERN)));
        // no task forcing anything: nothing to do
        assertEquals(-1, ShearHand.pick(List.of(pick, dirt, shears), pick, fern, (s, st) -> false));
    }
}
