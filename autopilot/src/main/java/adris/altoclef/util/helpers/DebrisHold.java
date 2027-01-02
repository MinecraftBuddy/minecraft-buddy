package adris.altoclef.util.helpers;

// (Tuning debris_lava_hold, a fix of 2 Jan 2027, on) ancient debris mined beside lava: the drop is no target for the pickup
// (ItemPickupRules.lavaBlocksPickup, every spot to grab it from has lava beside it), so the tunnel's next leg took the tick
// and the buddy walked off from a drop a block away, in 3 of 12 runs (up to 5.5 minutes for the next one). now it stands still
// where it mined for a second at most, and the drop comes to it: no step toward the lava, no new place to stand. a drop can be
// picked up after 10 ticks; the nether's lava runs a block on per 10 ticks, so once it has run into the emptied cell the wait
// is shorter, or it would be at our feet. pure, the caller says what tick it is and what it sees.
// (Tuning debris_lava_plug, 2 Jan 2027, on) over lava the drop sinks: a block down after ten ticks, under the pickup's box, and
// left for good (realfort-lava22-puin-proef r1 and r5, both of its losses). so a block goes into the lava under the emptied cell
// from the same stand, at once: the drop lies on it, or is pushed up out of it, and comes to us or is an ordinary pickup
// (Tuning debris_lava_step, 2 Jan 2027, on) the drop lies on the block and lava under the next cells still keeps the pickup off it, and
// mined from a diagonal it can be a hair out of reach: left for good (realfort-lava22c-puin-proef r2). so past the pickup delay a
// sneaking step to the cell square to it (ItemPickupRules.squareStand, no lava in, under or beside it), its middle, two seconds at most
public final class DebrisHold {
    // the pickup delay and the way of the packets: the drop had its time to come by itself
    public static final int STEP_FROM = 14;
    public static final int STEP_TICKS = 40;
    public static final int TICKS = 20;
    public static final int TICKS_LAVA_IN = 15;
    // the pickup delay: from here on a drop out of reach is not waited for
    public static final int DELAY = 10;
    // the entity's packet is a tick or two behind the break, a few more with lag: as long as the task's own wait for a drop
    // (DropExpect.BREAK_TICKS), so this one never ends before it
    public static final int SHOW = DropExpect.BREAK_TICKS;

    // over lava with a block to put into it: this long for the click, and for the drop to come up after it
    public static final int PLUG_TICKS = 30;
    public static final int PLUGGED_TICKS = 20;

    // what the caller sees: drop = it lies there, blocked = the pickup leaves it for the lava, reach = it is in pickup range,
    // lavaIn = lava in the emptied cell, lavaAtUs = lava at our feet, head or right above, danger = what it is (hit, or a
    // foe in sight or close), null for none, had = debris in the bag, under = lava in the cell under the emptied one and a block
    // that can go into it from here, near = lava in the emptied cell, under it or beside it (for the log alone),
    // step = a safe cell square to the drop's is ours or one step off, full = no room in the bag for it and a stack that may go
    public record View(boolean drop, boolean blocked, boolean reach, double dropY, boolean lavaIn, boolean lavaAtUs,
                       String danger, int had, boolean under, boolean near,
                       boolean step, boolean full) {
    }

    private boolean live;
    private boolean told;
    private boolean nearLava;
    private boolean plugging;
    private boolean stepping;
    private long stepped;
    // (2 Jan 2027) a tunnel fills the bag with netherrack, and with no room a drop at our feet stays lying: a stack goes out first, and
    // the drop's clock starts again
    private boolean making;
    private long freed;
    private long plugged;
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
        nearLava = false;
        plugging = false;
        stepping = false;
        stepped = -1;
        making = false;
        freed = -1;
        plugged = -1;
        since = now;
        this.had = had;
        this.where = where;
        log = null;
    }

    public static boolean plugOn() {
        return Tuning.get("debris_lava_plug", 0) > 0;
    }

    // true: this tick's click puts the block into the lava under the emptied cell. asked after hold() said to stand still
    public boolean plug() {
        return live && plugging;
    }

    // true: this tick throws a stack out for the drop. asked after hold() said to stay
    public boolean makeRoom() {
        return live && making;
    }

    public static boolean stepOn() {
        return Tuning.get("debris_lava_step", 0) > 0;
    }

    // true: this tick goes into the step to the square cell. asked after hold() said to stay
    public boolean step() {
        return live && stepping;
    }

    public void clear() {
        // cut off by the task above: said too, a debris by lava lost with no line is not to be explained afterwards
        if (live && (told || nearLava)) log = "debris by lava at " + where + ": cut off, the task stopped (debris_lava_hold)";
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
        nearLava |= v.near();
        stepping = false;
        if (v.had() > had) return end(t, v, "picked up");
        if (v.lavaAtUs()) return end(t, v, "let go, lava at the feet");
        if (v.danger() != null) return end(t, v, "let go, danger: " + v.danger());
        boolean was = plugging;
        plugging = v.under() && t < (v.lavaIn() ? TICKS_LAVA_IN : PLUG_TICKS);
        if (plugging) {
            told = true;
            return true;
        }
        // the block is in (or the way to it is gone): the clock for the drop starts again
        if (was && plugged < 0) plugged = now;
        if (!v.drop()) {
            // not there yet, or gone: sunk, or in the bag with the count a tick behind
            return told ? t < TICKS_LAVA_IN || end(t, v, "gone") : t < SHOW || end(t, v, "no drop seen");
        }
        // one the pickup takes by itself; lava that runs in within the second still makes it ours
        if (!v.blocked()) {
            if (plugged >= 0) end(t, v, "an ordinary pickup now");
            if (t >= TICKS) live = false;
            return false;
        }
        told = true;
        long p = plugged < 0 ? -1 : now - plugged;
        boolean wasMaking = making;
        making = v.full() && !v.lavaIn() && (p < 0 ? t : p) < STEP_TICKS;
        if (making) return true;
        if (wasMaking) freed = now;
        if (freed >= 0) p = now - freed;
        if (v.step() && !v.lavaIn() && t >= STEP_FROM && (p < 0 ? t : p) < STEP_TICKS) {
            stepping = true;
            if (stepped < 0) stepped = now;
            return true;
        }
        // on the way there the drop waits for its clock: out of reach now is what the step is for
        if (v.step() && !v.lavaIn() && t < STEP_FROM) return true;
        if (p < 0 ? t >= DELAY && !v.reach() : p >= PLUGGED_TICKS && !v.reach()) return end(t, v, "out of reach");
        if (v.lavaIn() ? t >= TICKS_LAVA_IN : p < 0 ? t >= TICKS : p >= PLUGGED_TICKS) return end(t, v, "not picked up");
        return true;
    }

    private boolean end(long t, View v, String how) {
        live = false;
        // a drop with no lava by it is no case of this
        if (told || nearLava) {
            log = "debris by lava at " + where + ": " + how + " after " + t + " ticks" + (v.drop() ? String.format(java.util.Locale.ROOT,
                    ", the drop at y %.2f%s", v.dropY(), v.reach() ? "" : ", out of reach") : "")
                    + (v.lavaIn() ? ", lava in the emptied cell" : "")
                    + (freed >= 0 ? ", room made by tick " + (freed - since) : "")
                    + (stepped >= 0 ? ", a step to it from tick " + (stepped - since) : "")
                    + (plugged >= 0 ? ", a block under it after " + (plugged - since) + " ticks" : "") + " (debris_lava_hold)";
        }
        return false;
    }
}
