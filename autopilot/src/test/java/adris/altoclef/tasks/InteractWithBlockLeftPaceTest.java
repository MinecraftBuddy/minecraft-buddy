package adris.altoclef.tasks;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (left_click_pace) a left click on a block goes out a few times a second at most, never every tick
public class InteractWithBlockLeftPaceTest {

    @Test
    public void theFirstClickGoesAtOnce() {
        assertTrue(InteractWithBlockTask.leftClickDue(1000, Long.MIN_VALUE, InteractWithBlockTask.LEFT_GAP_MIN));
    }

    @Test
    public void theNextWaitsItsGap() {
        int gap = 5;
        assertFalse("the next tick", InteractWithBlockTask.leftClickDue(1001, 1000, gap));
        assertFalse("one short", InteractWithBlockTask.leftClickDue(1004, 1000, gap));
        assertTrue("the gap passed", InteractWithBlockTask.leftClickDue(1005, 1000, gap));
    }

    @Test
    public void aClockThatWentBackLetsItGo() {
        assertTrue(InteractWithBlockTask.leftClickDue(10, 1000, 5));
    }

    @Test
    public void atMostFiveASecond() {
        assertTrue("20 / LEFT_GAP_MIN is at most 5 a second", 20 / InteractWithBlockTask.LEFT_GAP_MIN <= 5);
        assertTrue(InteractWithBlockTask.LEFT_GAP_MAX >= InteractWithBlockTask.LEFT_GAP_MIN);
    }
}
