package adris.altoclef.util.helpers;

import baritone.Baritone;
import baritone.api.utils.Dimension;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// the blocks a Paper server's anti-xray hides, and when the client's copy of one may be believed (Tuning
// exposed_targets_only, a fix of 29 Nov 2026, on). in engine mode 2 every block of the hidden and the replacement lists
// with no transparent neighbour is sent as a random one of the hidden list, and the real block only once something within
// the update radius changes: a hidden kind shut in by rock is a fake as often as not. an order for glowstone dust chased
// 975 "glowstone" inside the netherrack of one chunk in 39 minutes (each turning into netherrack as the dig reached it) and
// got no dust; one for nether bricks chased 36 fake bricks. the real glowstone hangs open from the ceiling.
// so a block of these kinds counts only with a face open to a cell such a server always sends as it is: the no x-ray rule
// ("an ore counts only where it touches air or a fluid"), for every hidden kind
public final class AntiXray {

    private AntiXray() {
    }

    // the hidden-blocks lists of the test server's anti-xray (paper-world.yml, engine-mode 2, update-radius 2,
    // lava-obscures false): the nether's own list, and Paper's world defaults, which the overworld and the end run. the
    // overworld's max-block-height of 64 is left out: above it nothing is hidden, and an exposed block is real there too
    static final Set<String> NETHER = Set.of(
            "ancient_debris", "bone_block", "glowstone", "magma_block", "nether_bricks", "nether_gold_ore",
            "nether_quartz_ore", "polished_blackstone_bricks");
    static final Set<String> OVERWORLD = Set.of(
            "copper_ore", "deepslate_copper_ore", "raw_copper_block", "diamond_ore", "deepslate_diamond_ore", "gold_ore",
            "deepslate_gold_ore", "iron_ore", "deepslate_iron_ore", "raw_iron_block", "lapis_ore", "deepslate_lapis_ore",
            "redstone_ore", "deepslate_redstone_ore");

    private static final Direction[] FACES = Direction.values();

    // the cells round a block, by world position. null for one that cannot be told (no world): it opens nothing
    public interface Cells {
        BlockState at(int x, int y, int z);
    }

    // on where the server hides what is buried (legitMine, as for ores) and the switch is on
    public static boolean on() {
        return Baritone.settings().legitMine.value && Tuning.get("exposed_targets_only", 0) > 0;
    }

    // a kind this world's anti-xray hides, so one that may be a fake
    public static boolean hidden(Dimension dim, Block block) {
        String id = BuiltInRegistries.BLOCK.getKey(block).getPath();
        return (dim == Dimension.NETHER ? NETHER : OVERWORLD).contains(id);
    }

    // a neighbour the server always sends as it is, and one that a block beside it is sent as it is for: air, a fluid
    // (lava does not obscure on these servers), or a block that lets the eye through (no redstone conductor: glass, a fence,
    // a bottom slab, fire; Paper's own test for transparent) that is no hidden kind itself, since a hidden kind may be a fake
    // beside a fake. void air is what the client reads in a chunk it has not loaded (or past the world's height): no open face
    public static boolean opens(Dimension dim, BlockState cell) {
        if (cell == null || cell.is(Blocks.VOID_AIR)) return false;
        if (cell.isAir() || !cell.getFluidState().isEmpty()) return true;
        return !cell.isRedstoneConductor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) && !hidden(dim, cell.getBlock());
    }

    // one of the six faces of the block at x y z opens on such a cell
    public static boolean exposed(Dimension dim, int x, int y, int z, Cells cells) {
        for (Direction d : FACES) {
            if (opens(dim, cells.at(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()))) return true;
        }
        return false;
    }

    // (no world: no open face)
    public static boolean exposed(Dimension dim, BlockPos pos, BlockGetter world) {
        if (world == null) return false;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return exposed(dim, pos.getX(), pos.getY(), pos.getZ(), (x, y, z) -> world.getBlockState(at.set(x, y, z)));
    }

    // whether the block at pos may be a target: any block but a hidden kind shut in on all six sides
    public static boolean counts(Dimension dim, BlockPos pos, BlockGetter world) {
        return !hidden(dim, world.getBlockState(pos).getBlock()) || exposed(dim, pos, world);
    }

    // counts, where the switch is on; with no world nothing is held back. the kind first: the block tracker asks this of every
    // block change the client sees
    public static boolean countsHere(BlockGetter world, BlockPos pos) {
        if (world == null) return true;
        Dimension dim = WorldHelper.getCurrentDimension();
        return !hidden(dim, world.getBlockState(pos).getBlock()) || !on() || exposed(dim, pos, world);
    }

    // a target of hidden kinds alone that is now another solid block, with no break between (a break leaves air or a fluid):
    // a fake the server put right once a dig came within its update radius
    public static boolean revealedFake(boolean hiddenKinds, BlockState now) {
        return hiddenKinds && now != null && !now.isAir() && now.getFluidState().isEmpty();
    }
}
