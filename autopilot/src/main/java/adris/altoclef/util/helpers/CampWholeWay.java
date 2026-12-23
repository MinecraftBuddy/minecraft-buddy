package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;

/**
 * (Tuning camp_whole_way, a fault fix of 23 Dec 2026, on) The way round to the camp. The camp walk's clocks count time with no
 * step closer in a straight line, but a whole path there can lead away first: 374 cells round a fortress, walked at a good pace,
 * was thrown away after 20 s for a walk that found no path at all. While the buddy gets on along a path that ends at the camp the
 * clocks stand still, for at most HELD_MAX per camp and best distance. Time in which something else holds the buddy counts on.
 */
public final class CampWholeWay {
    /** The most the clocks stand still, in ticks, until the walk has come closer. */
    static final long HELD_MAX = 120 * 20;
    /** A path's next cell within this many ticks counts as getting on. */
    static final long PACE = 60;

    private BlockPos camp;
    private Object path;
    private int position;
    private long onAt = Long.MIN_VALUE, held;
    private boolean said;

    public static boolean on() {
        return Tuning.get("camp_whole_way", 0) > 0;
    }

    /** The walk came closer: the allowance starts again. */
    public void closer() {
        held = 0;
        said = false;
    }

    /** Once per allowance, when it has held for 10 s: worth a line in the log. */
    public boolean say() {
        if (said || held < 200) return false;
        said = true;
        return true;
    }

    /**
     * One tick of the walk: whether its clocks stand still. path: the path walked, null for none; whole: it ends in the walk's
     * goal; position: the cell it is at; step: the ticks since the walk's last tick, a gap (over 20) is never held.
     */
    public boolean hold(BlockPos camp, Object path, boolean whole, int position, long now, long step) {
        if (!camp.equals(this.camp)) {
            this.camp = camp.immutable();
            closer();
            this.path = null;
        }
        if (path == null || !whole) {
            this.path = null;
            return false;
        }
        if (path != this.path) {
            // a new path alone is no headway: a search that flips would hold the clocks
            this.path = path;
            this.position = position;
            onAt = Long.MIN_VALUE;
        } else if (position > this.position) {
            this.position = position;
            onAt = now;
        }
        if (onAt == Long.MIN_VALUE || now - onAt > PACE || step > 20 || held + step > HELD_MAX) return false;
        held += step;
        return true;
    }
}
