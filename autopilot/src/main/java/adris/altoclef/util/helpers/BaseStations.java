package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

// (Tuning base_stations_known, a fix of 28 Dec 2026, on) the base's furnaces and tables are there to be used. the block tracker's
// scan asks baritone's miner, which drops every hit that may not be broken, and the base guard lets nothing of the base be broken:
// so no scan ever knew a furnace of the base, the buddy put one of its own beside two that stood there, and 128 netherrack went
// through one furnace in 22 minutes. so in the overworld the tracker also reads the loaded chunks for the stations it tracks, in
// the guard's box alone: outside it nothing changes. what may be broken is asked by whoever breaks (WorldHelper.canBreak)
public final class BaseStations {
    // rings of chunks round the feet the box has to be in for a look, as for the base's portal and bed
    public static final int SCAN_CHUNK_RADIUS = BasePortal.SCAN_CHUNK_RADIUS;

    private BaseStations() {
    }

    public static boolean on() {
        return Tuning.get("base_stations_known", 0) > 0;
    }

    // the kinds of kinds that are asked for now, in their order
    public static <K> List<K> wanted(Iterable<K> tracked, Set<K> kinds) {
        List<K> out = new ArrayList<>();
        for (K kind : tracked) {
            if (kinds.contains(kind)) out.add(kind);
        }
        return out;
    }

    // some of the box can be in the chunks read round the feet
    public static boolean inSight(BaseGuard.Box box, int feetX, int feetZ) {
        int reach = box.r() + SCAN_CHUNK_RADIUS * 16;
        return Math.abs(feetX - box.x()) <= reach && Math.abs(feetZ - box.z()) <= reach;
    }

    // the scan's list for one kind with the hits of that kind in the box added, nearest first, at most max
    public static <K> List<BlockPos> merge(K kind, BaseGuard.Box box, List<BlockPos> loaded, Function<BlockPos, K> kindAt,
                                           List<BlockPos> scanned, BlockPos feet, int max) {
        List<BlockPos> mine = new ArrayList<>();
        for (BlockPos pos : loaded) {
            if (box.contains(pos.getX(), pos.getY(), pos.getZ()) && kind.equals(kindAt.apply(pos))) mine.add(pos);
        }
        return mine.isEmpty() ? scanned : BasePortal.mergeNearest(mine, scanned, feet, max);
    }
}
