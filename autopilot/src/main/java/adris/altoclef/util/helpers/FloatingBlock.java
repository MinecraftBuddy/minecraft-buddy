package adris.altoclef.util.helpers;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntPredicate;

// a block with nothing under it for a few blocks is a bridge or a ledge. in the nether nothing that hangs there is worth
// breaking: the only ones that float are ours, and we are probably standing on them
public final class FloatingBlock {
    // how many empty blocks straight down make it a bridge and not a lip
    public static final int DROP = 3;

    private FloatingBlock() {
    }

    // emptyBelow.test(k) = is the cell k blocks under the block air (or lava)
    public static boolean floating(IntPredicate emptyBelow) {
        for (int k = 1; k <= DROP; k++) {
            if (!emptyBelow.test(k)) {
                return false;
            }
        }
        return true;
    }

    // (Tuning hang_in_view, a fix of 1 Jan 2027, on) what was seen of a cell while its chunk was in view. out of view every
    // cell reads as air, so each block there "hung": a warped stem eight chunks off was let go one step back and picked again
    // one step on, 44 times in four and a half minutes. out of view the last look counts, and a cell never looked at is taken
    // for ground. one per mining task
    public static final class Seen<K> {
        private final Set<K> hanging = new HashSet<>();

        public boolean hangs(K cell, boolean inView, IntPredicate emptyBelow) {
            if (!inView) {
                return hanging.contains(cell);
            }
            boolean now = floating(emptyBelow);
            if (now) {
                hanging.add(cell);
            } else {
                hanging.remove(cell);
            }
            return now;
        }
    }
}
