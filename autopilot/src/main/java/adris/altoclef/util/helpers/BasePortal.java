package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;

// (Tuning base_portal_known, a fix of 29 Nov 2026, on) a portal that stands is used; one is built only when there is none
// (steering 212). the block tracker found nether portals only in baritone's chunk cache whenever every kind it tracked was
// one that cache keeps: MineProcess.searchWorld reads the loaded chunks only for a kind the cache does not keep, and on the way
// to the nether of a blaze rod order the tracker held the night's 16 beds, spawners, nether wart and portals, all cached
// kinds. the cache did not always hold the base's lit portal: scans every 7 s missed one 19 blocks off for 87 s while a frame
// went up beside it, and the first scan with obsidian tracked as well (no cached kind, so the loaded chunks were read) found it
// at once; a lit base portal in about half the anchor runs went unseen and the buddy built and lit its own. so the tracker
// also looks for portals in the loaded chunks round the feet at every scan (a lit portal is in plain sight, not hidden), and
// the way to the nether starts no frame before the tracker's first look for portals has landed
public final class BasePortal {
    // rings of chunks round the feet the tracker reads for portals: 8 is 112 to 128 blocks, the tracker's own cut-off
    public static final int SCAN_CHUNK_RADIUS = 8;
    // the most the way to the nether holds off a build for the tracker's first look (3 s; a scan lands well under one)
    public static final int FIRST_LOOK_TICKS = 60;

    private BasePortal() {
    }

    public static boolean on() {
        return Tuning.get("base_portal_known", 0) > 0;
    }

    // the portal cells the loaded chunks show and the ones the cache gave, each once, the nearest to feet first, at most max.
    // by position, as BetterBlockPos and BlockPos do not agree on hashCode
    public static List<BlockPos> mergeNearest(List<BlockPos> loaded, List<BlockPos> cached, BlockPos feet, int max) {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        List<BlockPos> all = new ArrayList<>();
        for (List<BlockPos> list : List.of(loaded, cached)) {
            for (BlockPos pos : list) {
                if (seen.add(pos.asLong())) all.add(new BlockPos(pos.getX(), pos.getY(), pos.getZ()));
            }
        }
        all.sort(Comparator.comparingDouble(p -> p.distSqr(feet)));
        return all.size() > max ? new ArrayList<>(all.subList(0, max)) : all;
    }

    // why no portal counted, for the line a build logs: no look yet, none seen, or cells known with none to walk into
    public static String whyNone(boolean loadedLooked, boolean scanned, int known, BlockPos nearest, double distance) {
        if (!scanned) return "no scan had looked for one yet";
        if (known == 0) {
            return loadedLooked ? "none in the loaded chunks within " + SCAN_CHUNK_RADIUS * 16 + " blocks nor in the pather's cache"
                    : "none in the pather's cache";
        }
        String line = known + " portal cells known, none to walk into (gone, no cell to stand in, or past 2000 blocks)";
        if (nearest != null) {
            line += String.format(Locale.ROOT, ", the nearest at %d, %d, %d, %.0f blocks off", nearest.getX(), nearest.getY(), nearest.getZ(), distance);
        }
        return line;
    }
}
