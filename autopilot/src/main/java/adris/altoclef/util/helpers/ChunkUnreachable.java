package adris.altoclef.util.helpers;

import java.util.HashSet;
import java.util.Set;

// (Tuning sea_stuck_drop_chunk, SeaStuckRepeat) the chunks a repeated sea-stuck walk back dropped, per dimension name
// ("nether", "overworld"), for the rest of the run (RunMemory chunk_unreachable): a chunk search leaves them out of its picks
// (ChunkSearchTask)
public final class ChunkUnreachable {
    private static final Set<String> _chunks = new HashSet<>();

    private ChunkUnreachable() {
    }

    private static String key(String dimension, int cx, int cz) {
        return dimension + ":" + cx + "," + cz;
    }

    // true when the chunk was not dropped before
    public static synchronized boolean mark(String dimension, int cx, int cz) {
        return _chunks.add(key(dimension, cx, cz));
    }

    public static synchronized boolean has(String dimension, int cx, int cz) {
        return !_chunks.isEmpty() && _chunks.contains(key(dimension, cx, cz));
    }

    public static synchronized int size() {
        return _chunks.size();
    }

    public static synchronized void forget() {
        _chunks.clear();
    }
}
