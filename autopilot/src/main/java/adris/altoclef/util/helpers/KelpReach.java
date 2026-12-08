package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// (Tuning kelp_surface, a fix of 8 Dec 2026, on) kelp from the surface, with no dive. The ocean rule (WorldHelper.canReach,
// altoAvoidOceanBlocks) turns down every block in an ocean below the water's top while the feet are up at the surface, so a
// kelp order had no kelp it could use in a loaded chunk, and kelp in chunks out of view flipped in and out; the drops float,
// and the pickup skips a drop in water (altoPickupItemsInWater off). Kelp now has a way of its own: only a kelp block within
// DEPTH below the water's top, with open air over that top, is the order's (broken from the surface: a kelp plant broken drops
// the whole column above it), the ocean rule lets that one through, and kelp floating at the water's top is picked up there.
// Every other block keeps the ocean rule.
public final class KelpReach {
    public static final String SWITCH = "kelp_surface";
    // the deepest kelp below the water's top the buddy breaks from the surface, in blocks: two is in arm's reach from a swim
    public static final int DEPTH = 2;
    // how far round the feet the kelp order looks at the world itself when the tracker's few known kelp blocks are all deeper
    public static final int LOCAL_SEARCH = 12;

    private KelpReach() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 1) > 0;
    }

    // one column of the world by y: water in the cell (kelp and seagrass hold water too), and open air (no block, no fluid)
    public interface Column {
        boolean water(int y);

        boolean open(int y);
    }

    // kelp at y with water above it up to a top at most DEPTH higher, and open air over that top (not ice, not a roof)
    public static boolean nearTop(Column c, int y) {
        for (int top = y; top <= y + DEPTH; top++) {
            if (!c.water(top)) return false;
            if (c.open(top + 1)) return true;
        }
        return false;
    }

    // a drop at the water's top: in the top cell or the one under it, or bobbing just over the water
    public static boolean atTop(Column c, int y) {
        if (!c.water(y)) return c.water(y - 1);
        return c.open(y + 1) || c.water(y + 1) && c.open(y + 2);
    }

    static Column column(Level level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return new Column() {
            @Override
            public boolean water(int y) {
                return level.getFluidState(at.set(x, y, z)).is(FluidTags.WATER);
            }

            @Override
            public boolean open(int y) {
                BlockState state = level.getBlockState(at.set(x, y, z));
                return state.isAir() && state.getFluidState().isEmpty();
            }
        };
    }

    // the same column read through Baritone's block cache, which the pather's own thread may ask (MineProcess.plausibleToBreak)
    public static Column column(baritone.utils.BlockStateInterface bsi, int x, int z) {
        return new Column() {
            @Override
            public boolean water(int y) {
                return bsi.get0(x, y, z).getFluidState().is(FluidTags.WATER);
            }

            @Override
            public boolean open(int y) {
                BlockState state = bsi.get0(x, y, z);
                return state.isAir() && state.getFluidState().isEmpty();
            }
        };
    }

    public static boolean isKelp(BlockState state) {
        return state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT);
    }

    // the block at pos is kelp broken from the surface (a chunk out of view holds no kelp here)
    public static boolean surface(Level level, BlockPos pos) {
        return level != null && isKelp(level.getBlockState(pos)) && nearTop(column(level, pos.getX(), pos.getZ()), pos.getY());
    }

    // surface in the autopilot's world: the kelp order's filter (TaskCatalogue, onlyWhere)
    public static boolean surfaceHere(BlockPos pos) {
        AltoClef mod = AltoClef.getInstance();
        return mod != null && surface(mod.getWorld(), pos);
    }

    // a kelp drop at the water's top, picked up there (switch on)
    public static boolean pickup(ItemEntity drop) {
        if (!on() || !drop.getItem().is(Items.KELP)) return false;
        BlockPos at = drop.blockPosition();
        return atTop(column(drop.level(), at.getX(), at.getZ()), at.getY());
    }
}
