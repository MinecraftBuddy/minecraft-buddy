package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

// (Tuning base_bed_known, a fix of 29 Nov 2026, on) the base's bed is a bed for the night. the block tracker learned of beds only
// from baritone's chunk cache, as it did of portals (BasePortal): every kind the night's code tracks is one that cache keeps, so
// the scan read the cache and no chunk, and the cache lacked what was placed after its chunk had loaded, as the rig places the
// base. at dusk the night's build said "NO_BED, no bed known" with the base's bed 15 blocks off, and later "nearest known bed 90
// blocks". so the tracker also reads the loaded chunks round the feet for the beds it tracks (all sixteen colours in one look,
// BasePortal.SCAN_CHUNK_RADIUS rings, capped at the tracker's count a kind), each hit going to its own colour's list
public final class BaseBed {
    private BaseBed() {
    }

    public static boolean on() {
        return Tuning.get("base_bed_known", 0) > 0;
    }

    // each colour's list: the cells the loaded chunks show of it merged with the ones the cache gave, nearest first, at most max
    // (BasePortal.mergeNearest). kindAt says which kind a hit is (null for a cell changed since); a hit of a kind not in cached
    // is no kind asked for and is dropped. a kind with no hit in the loaded chunks keeps the cache's list as it was
    public static <K> Map<K, List<BlockPos>> mergeByKind(List<BlockPos> loaded, Function<BlockPos, K> kindAt,
                                                         Map<K, List<BlockPos>> cached, BlockPos feet, int max) {
        Map<K, List<BlockPos>> loadedByKind = new HashMap<>();
        for (BlockPos pos : loaded) {
            K kind = kindAt.apply(pos);
            if (kind == null || !cached.containsKey(kind)) continue;
            loadedByKind.computeIfAbsent(kind, k -> new ArrayList<>()).add(pos);
        }
        Map<K, List<BlockPos>> out = new HashMap<>();
        for (Map.Entry<K, List<BlockPos>> entry : cached.entrySet()) {
            List<BlockPos> seen = loadedByKind.get(entry.getKey());
            out.put(entry.getKey(), seen == null ? entry.getValue() : BasePortal.mergeNearest(seen, entry.getValue(), feet, max));
        }
        return out;
    }
}
