package adris.altoclef.util.helpers;

import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

// (Tuning shear_in_hand, a fix of 8 Dec 2026, on) the shears in hand for the shear task's own blocks, before the swing. The
// shear task (ShearAndCollectBlockTask) forced its shears only through baritone's ToolSet, which picks a slot while pathing;
// the break itself (DestroyBlockTask) never read that rule, and it skips any tool swap for a block that breaks in one swing,
// which every grass, fern and dead bush does. So the shears got into the hand by chance, and glow lichen (missing from the
// shears' list) went 0 of 9 in a sweep of orders from a base: 141 lichens broken with a pickaxe or a sword, nothing dropped.
// Now the break puts a stack the forced rule wants into the hand first, a block that breaks at once included.
public final class ShearHand {
    public static final String SWITCH = "shear_in_hand";

    private ShearHand() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 1) > 0;
    }

    // the shear task's rule: shears on a block shears are good for, or (switch on) on one of the task's own blocks
    public static boolean shearsFor(BlockState state, ItemStack stack, Set<Block> own) {
        if (!stack.is(Items.SHEARS)) return false;
        Block block = state.getBlock();
        return ItemHelper.areShearsEffective(block) || on() && own.contains(block);
    }

    // the index in the bag of the first stack the forced rule wants in hand for this block, or -1: the hand holds one already,
    // or the bag none
    public static int pick(List<ItemStack> bag, ItemStack held, BlockState state, BiPredicate<BlockState, ItemStack> forced) {
        if (!held.isEmpty() && forced.test(state, held)) return -1;
        for (int i = 0; i < bag.size(); i++) {
            ItemStack stack = bag.get(i);
            if (!stack.isEmpty() && forced.test(state, stack)) return i;
        }
        return -1;
    }
}
