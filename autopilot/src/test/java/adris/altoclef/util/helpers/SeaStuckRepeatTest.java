package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// a sea-stuck walk back from about the same stand as an earlier one is a repeat, and drops the chunk the search heads for
// (sea_stuck_drop_chunk)
public class SeaStuckRepeatTest {

    @Test
    public void theSecondWalkBackFromTheSameTipIsARepeat() {
        SeaStuckRepeat r = new SeaStuckRepeat();
        assertFalse(r.start(0, 14179, 55, 898));
        // the loop of the read: the next walk back about 24 s later, a block off
        assertTrue(r.start(480, 14180, 55, 898));
        assertTrue(r.start(960, 14179, 55, 898));
    }

    @Test
    public void anotherStandIsNoRepeat() {
        SeaStuckRepeat r = new SeaStuckRepeat();
        assertFalse(r.start(0, 0, 64, 0));
        assertFalse(r.start(400, 2, 64, 0));
        assertFalse(r.start(800, 0, 66, 0));
    }

    @Test
    public void anOldWalkBackIsForgotten() {
        SeaStuckRepeat r = new SeaStuckRepeat();
        assertFalse(r.start(0, 0, 64, 0));
        assertFalse(r.start(SeaStuckRepeat.WINDOW_TICKS + 1, 0, 64, 0));
    }

    @Test
    public void aClockGoneBackForgetsAll() {
        SeaStuckRepeat r = new SeaStuckRepeat();
        assertFalse(r.start(5000, 0, 64, 0));
        assertFalse(r.start(100, 0, 64, 0));
    }

    @Test
    public void onlyTheLastFewAreKept() {
        SeaStuckRepeat r = new SeaStuckRepeat();
        assertFalse(r.start(0, 0, 64, 0));
        for (int i = 1; i <= SeaStuckRepeat.KEEP; i++) assertFalse(r.start(i, 10 * i, 64, 0));
        assertFalse(r.start(SeaStuckRepeat.KEEP + 1, 0, 64, 0));
    }

    @Test
    public void droppedChunksArePerDimensionAndForgotten() {
        ChunkUnreachable.forget();
        assertTrue(ChunkUnreachable.mark("NETHER", 879, 49));
        assertFalse(ChunkUnreachable.mark("NETHER", 879, 49));
        assertTrue(ChunkUnreachable.has("NETHER", 879, 49));
        assertFalse(ChunkUnreachable.has("OVERWORLD", 879, 49));
        assertEquals(1, ChunkUnreachable.size());
        ChunkUnreachable.forget();
        assertFalse(ChunkUnreachable.has("NETHER", 879, 49));
    }

    @Test
    public void theFixIsOnByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("sea_stuck_drop_chunk"), 0);
    }
}
