package adris.altoclef.util.helpers;

// (Tuning debris_lava_hold, a fix of 2 Jan 2027, on) ancient debris mined beside lava: the drop is no target for the pickup
// (ItemPickupRules.lavaBlocksPickup, every spot to grab it from has lava beside it), so the tunnel's next leg took the tick
// and the buddy walked off from a drop a block away, in 3 of 12 runs (up to 5.5 minutes for the next one). now it stands still
// where it mined for a second at most, and the drop comes to it: no step toward the lava, no new place to stand. a drop can be
// picked up after 10 ticks; the nether's lava runs a block on per 10 ticks, so once it has run into the emptied cell the wait
// is shorter, or it would be at our feet. pure, the caller says what tick it is and what it sees
public final class DebrisHold {
    public static final int TICKS = 20;
    public static final int TICKS_LAVA_IN = 15;
    // the pickup delay: from here on a drop out of reach is not waited for
    public static final int DELAY = 10;
    // the entity's packet is a tick or two behind the break, a few more with lag
    public static final int SHOW = 6;

    // what the caller sees: drop = it lies there, blocked = the pickup leaves it for the lava, reach = it is in pickup range,
    // lavaIn = lava in the emptied cell, lavaAtUs = lava at our feet, head or right above, danger = hit, or a foe near,
    // had = debris in the bag
    public record View(boolean drop, boolean blocked, boolean reach, double dropY, boolean lavaIn, boolean lavaAtUs,
                       boolean danger, int had) {
    }

    private boolean live;
    private boolean told;
    private long since;
    private int had;
    private String where = "";
    private String log;

    public static boolean on() {
        return Tuning.get("debris_lava_hold", 0) > 0;
    }

    public void begin(long now, int had, String where) {
        live = true;
        told = false;
        since = now;
        this.had = had;
        this.where = where;
        log = null;
    }

    public void clear() {
        live = false;
    }

    public boolean isLive() {
        return live;
    }

    // the line to log, once
    public String log() {
        String said = log;
        log = null;
        return said;
    }

    // true: stand still this tick
    public boolean hold(long now, View v) {
        if (!live) return false;
        long t = now - since;
        if (v.had() > had) return end(t, v, "picked up");
        if (v.lavaAtUs()) return end(t, v, "let go, lava at the feet");
        if (v.danger()) return end(t, v, "let go, danger");
        if (!v.drop()) {
            // not there yet, or gone: sunk, or in the bag with the count a tick behind
            return told ? t < TICKS_LAVA_IN || end(t, v, "gone") : t < SHOW || end(t, v, "no drop seen");
        }
        // one the pickup takes by itself; lava that runs in within the second still makes it ours
        if (!v.blocked()) {
            if (t >= TICKS) live = false;
            return false;
        }
        told = true;
        if (t >= DELAY && !v.reach()) return end(t, v, "out of reach");
        if (t >= (v.lavaIn() ? TICKS_LAVA_IN : TICKS)) return end(t, v, "not picked up");
        return true;
    }

    private boolean end(long t, View v, String how) {
        live = false;
        // a drop never seen beside lava is no case of this
        if (told) {
            log = "debris by lava at " + where + ": " + how + " after " + t + " ticks" + (v.drop() ? String.format(java.util.Locale.ROOT,
                    ", the drop at y %.2f%s", v.dropY(), v.reach() ? "" : ", out of reach") : "")
                    + (v.lavaIn() ? ", lava in the emptied cell" : "") + " (debris_lava_hold)";
        }
        return false;
    }
}
