package adris.altoclef.tasks.resources;

import adris.altoclef.trackers.BanPolicy;
import adris.altoclef.trackers.Bans;
import baritone.api.utils.Dimension;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

// wool in the deep dark is an ancient city's carpet. one swing there wakes a sensor, a few more and the shrieker brings the
// warden, and the warden does not care about our iron armour. so it goes in the ban book for the run (same idea as
// DangerFilter's outpost wool) and the tracker stops offering it. pure past the predicates, the wool task hands in the world
public final class DeepDarkRules {
    // wool has no honest source down here whatever the biome says. sheep don't spawn this low and nobody carpets a cave for fun
    private static final int LOWEST_WOOL_Y = 30;

    private DeepDarkRules() {
    }

    public static boolean bansWool(boolean deepDark, boolean wool) {
        return deepDark && wool;
    }

    // (the buddy's fork, Tuning city_wool_hard, a fix of 12 Dec 2026, on) the ban book alone did not keep the mine task off a
    // city's wool: a light blue wool order had 36 city cells banned at y -48 and still mined 15 of them, woke the shriekers
    // and met the warden (realfort-wide-dag1218-proef r2). so the rule is asked where every pick and every held pursuit is
    // checked too, from the world as it stands, whatever the ban book or the scan's timing says. pure
    public static boolean cityWool(boolean wool, int y, boolean deepDark) {
        return wool && (y < LOWEST_WOOL_Y || deepDark);
    }

    // (city_wool_hard) a wool target's cell, read or not: below LOWEST_WOOL_Y a city's whatever the world shows, and in the
    // deep dark once its chunk is loaded. the tracker keeps a cell from when it was seen and an unloaded chunk reads as air,
    // so the block check of cityWool(level, pos) let a city cell 150 blocks off at y -50 through: realfort-wol-proef r2
    // walked at it, the run after it stood 20 blocks above the city. pure
    public static boolean cityWoolCell(int y, boolean loaded, boolean deepDark) {
        return y < LOWEST_WOOL_Y || (loaded && deepDark);
    }

    public static boolean cityWoolCell(net.minecraft.world.level.Level level, BlockPos pos) {
        if (level == null || adris.altoclef.util.helpers.Tuning.get("city_wool_hard", 1) <= 0) {
            return false;
        }
        if (pos.getY() < LOWEST_WOOL_Y) {
            return true;
        }
        boolean loaded = level.hasChunkAt(pos);
        return cityWoolCell(pos.getY(), loaded, loaded && level.getBiome(pos).is(net.minecraft.world.level.biome.Biomes.DEEP_DARK));
    }

    // whether every one of these blocks is wool: a mine task of wool asks cityWoolCell of its cells, read or not
    public static boolean woolOnly(net.minecraft.world.level.block.Block[] blocks) {
        if (blocks == null || blocks.length == 0) {
            return false;
        }
        for (net.minecraft.world.level.block.Block b : blocks) {
            if (!b.defaultBlockState().is(net.minecraft.tags.BlockTags.WOOL)) {
                return false;
            }
        }
        return true;
    }

    // the same, read from the world. the biome is asked only for wool above LOWEST_WOOL_Y
    public static boolean cityWool(net.minecraft.world.level.Level level, BlockPos pos) {
        if (level == null || adris.altoclef.util.helpers.Tuning.get("city_wool_hard", 1) <= 0) {
            return false;
        }
        if (!level.getBlockState(pos).is(net.minecraft.tags.BlockTags.WOOL)) {
            return false;
        }
        return cityWool(true, pos.getY(), pos.getY() >= LOWEST_WOOL_Y
                && level.getBiome(pos).is(net.minecraft.world.level.biome.Biomes.DEEP_DARK));
    }

    // low down an unloaded chunk counts as wool too, that's the one that gets walked at from far away. higher up it has no biome
    // worth asking about (and no block either), so the next pass gets it once it loads
    static boolean bans(BlockPos pos, Predicate<BlockPos> loaded, Predicate<BlockPos> wool, Predicate<BlockPos> deepDark) {
        if (pos.getY() < LOWEST_WOOL_Y) {
            return !loaded.test(pos) || wool.test(pos);
        }
        return loaded.test(pos) && bansWool(deepDark.test(pos), wool.test(pos));
    }

    // one pass over the tracked wool. one line for the lot, the already banned ones are quiet (Bans.banAll)
    public static int banPass(Bans bans, Dimension dim, List<BlockPos> tracked, Predicate<BlockPos> loaded,
                              Predicate<BlockPos> wool, Predicate<BlockPos> deepDark) {
        List<Bans.Key> keys = new ArrayList<>();
        long sumX = 0;
        long sumZ = 0;
        for (BlockPos pos : tracked) {
            if (!bans(pos, loaded, wool, deepDark)) {
                continue;
            }
            keys.add(Bans.Key.block(dim, pos.getX(), pos.getY(), pos.getZ()));
            sumX += pos.getX();
            sumZ += pos.getZ();
        }
        if (keys.isEmpty()) {
            return 0;
        }
        // "near" the middle of the lot, an ancient city is one blob anyway
        return BanPolicy.deepDarkWool(bans, keys, Math.floorDiv(sumX, keys.size()), Math.floorDiv(sumZ, keys.size()));
    }
}
