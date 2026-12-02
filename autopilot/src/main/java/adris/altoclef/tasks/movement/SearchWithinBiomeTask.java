package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;

/**
 * Explores/Loads all chunks of a biome.
 */
public class SearchWithinBiomeTask extends SearchChunksExploreTask {

    private final ResourceKey<Biome> _toSearch;

    public SearchWithinBiomeTask(ResourceKey<Biome> toSearch) {
        _toSearch = toSearch;
    }

    @Override
    protected boolean isChunkWithinSearchSpace(AltoClef mod, ChunkPos pos) {
        Holder<Biome> b = mod.getWorld().getBiome(biomeAt(mod, pos));
        return b.is(_toSearch);
    }

    // where a chunk's biome is read: (Tuning biome_surface, a fix of 2 Dec 2026, on) at the top of its corner column, the
    // biome a player sees there; it was read at y 1, under the ground in 26.3, where the biome is a cave's (lush caves,
    // dripstone caves, the deep dark), so a jungle above a lush cave was no jungle to the cocoa search, and a cave biome
    // found there was one the player cannot see
    static net.minecraft.core.BlockPos biomeAt(AltoClef mod, ChunkPos pos) {
        net.minecraft.core.BlockPos corner = pos.getWorldPosition().offset(1, 1, 1);
        if (adris.altoclef.util.helpers.Tuning.get("biome_surface", 0) <= 0) return corner;
        int top = mod.getWorld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, corner.getX(), corner.getZ());
        return new net.minecraft.core.BlockPos(corner.getX(), Math.max(top, mod.getWorld().getMinY()), corner.getZ());
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof SearchWithinBiomeTask task) {
            return task._toSearch == _toSearch;
        }
        return false;
    }

    @Override
    protected String toHudString() {
        return "Searching for a " + _toSearch.identifier().getPath().replace('_', ' ');
    }

    @Override
    protected boolean isHudPlumbing() {
        // the explore base is plumbing, this one is the actual search
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Searching for+within biome: " + _toSearch;
    }
}
