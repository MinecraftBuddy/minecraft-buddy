package adris.altoclef.control;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

// (16 Dec 2026) the knock steer and the edge brake's idle keys only on an order: what the gate answers
public class OrderGateTest {
    @After
    public void none() {
        OrderGate.set(null);
    }

    @Test
    public void nothingHandedOverIsUnderWayAsBefore() {
        OrderGate.set(null);
        assertTrue(OrderGate.underWay());
    }

    @Test
    public void theBuddysAnswerCounts() {
        OrderGate.set(() -> false);
        assertFalse(OrderGate.underWay());
        OrderGate.set(() -> true);
        assertTrue(OrderGate.underWay());
    }

    @Test
    public void aFailingAnswerIsUnderWayAsBefore() {
        OrderGate.set(() -> {
            throw new IllegalStateException("not up yet");
        });
        assertTrue(OrderGate.underWay());
    }
}
