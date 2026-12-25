package adris.altoclef.util.helpers;

import java.util.Collection;

/**
 * (Tuning chunk_flip_hold, on, a fix of 25 Dec 2026) The chunk search scores its chunks anew every tick from where the buddy stands. Two
 * that tie halfway between them took turns: the way to one led down a slope past the line where the other won, so the route was
 * thrown away and begun again, every six seconds for ten minutes, 34 blocks from a fortress (twice at the same one). When the pick
 * goes back and forth between the same two it is held on one of them for a while; the next time that happens, on the other.
 * Any other change of target is left as it was. Pure, by game ticks.
 */
public final class ChunkFlip<C> {

    public static final String SWITCH = "chunk_flip_hold";
    /** This many times back to the chunk before within WINDOW_TICKS is a flip. */
    static final int RETURNS = 4;
    static final long WINDOW_TICKS = 2 * 1200;
    /** How long the pick is held. */
    static final long HOLD_TICKS = 1200;

    private C current;
    private C before;
    private int returns;
    private long since;
    private C held;
    private C heldLast;
    private long heldAt;
    private boolean began;

    /** The chunk to go to: best, or the one held while it is still open. */
    public C pick(C best, Collection<C> open, long now) {
        began = false;
        if (held != null) {
            if (now >= heldAt && now - heldAt < HOLD_TICKS && open.contains(held)) return held;
            held = null;
            current = before = null;
            returns = 0;
        }
        if (best == null || best.equals(current)) return best;
        if (best.equals(before)) {
            if (returns == 0 || now < since || now - since > WINDOW_TICKS) {
                returns = 0;
                since = now;
            }
            returns++;
        } else {
            returns = 0;
        }
        before = current;
        current = best;
        if (returns < RETURNS) return best;
        C other = before;
        held = best.equals(heldLast) && open.contains(other) ? other : best;
        heldLast = held;
        heldAt = now;
        began = true;
        return held;
    }

    /** Whether the last pick began a hold, for the log. */
    public boolean began() {
        return began;
    }
}
