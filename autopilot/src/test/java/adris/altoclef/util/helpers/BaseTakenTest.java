package adris.altoclef.util.helpers;

import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (base_give_back) what goes back into the base's chests at an order's end: what was taken and is still there, never the buddy's own
public class BaseTakenTest {

    @Test
    public void onByDefault() {
        assertTrue(BaseTaken.on());
    }

    @Test
    public void whatIsLeftOfATakeGoesBack() {
        BaseTaken<String, String> t = new BaseTaken<>();
        t.took("a", Map.of(), Map.of("steak", 32));
        assertEquals(20, t.back("steak", 20));
        // gathered beyond the take: only the take
        assertEquals(32, t.back("steak", 50));
        assertEquals(0, t.back("bread", 9));
        assertTrue(t.from("a", "steak"));
        assertFalse(t.from("b", "steak"));
    }

    @Test
    public void theBuddysOwnStays() {
        BaseTaken<String, String> t = new BaseTaken<>();
        t.took("a", Map.of("steak", 10), Map.of("steak", 42));
        assertEquals(0, t.back("steak", 10));
        assertEquals(5, t.back("steak", 15));
        // a second take of it does not make the first the buddy's own
        t.took("b", Map.of("steak", 42), Map.of("steak", 50));
        assertEquals(40, t.back("steak", 50));
        assertEquals(List.of("a", "b"), t.containers());
    }

    @Test
    public void whatWentBackIsNotGivenTwice() {
        BaseTaken<String, String> t = new BaseTaken<>();
        t.took("a", Map.of(), Map.of("arrow", 64));
        t.took("b", Map.of("arrow", 64), Map.of("arrow", 96));
        t.gave("arrow", 64);
        assertEquals(32, t.back("arrow", 40));
        t.gave("arrow", 32);
        assertEquals(0, t.back("arrow", 40));
    }

    // one stack of cobblestone taken, 217 in the bag at the end: all four stacks went into the chest, each of them fitting by itself
    @Test
    public void aStoreUnderWayCountsWhatItPutAway() {
        BaseTaken<String, String> t = new BaseTaken<>();
        t.took("a", Map.of(), Map.of("cobblestone", 64));
        assertEquals(64, t.back("cobblestone", 217, 0));
        assertEquals(0, t.back("cobblestone", 153, 64));
        // two stacks taken, the first one in: the second still goes
        t.took("b", Map.of("cobblestone", 64), Map.of("cobblestone", 128));
        assertEquals(64, t.back("cobblestone", 66, 64));
        // picked up more since the store began
        assertEquals(128, t.back("cobblestone", 230, -13));
    }

    @Test
    public void aStackGoesWholeOrNotAtAll() {
        assertTrue(BaseTaken.fits(32, 32));
        assertFalse(BaseTaken.fits(33, 32));
        assertFalse(BaseTaken.fits(0, 32));
    }

    @Test
    public void aKindThatShrankWasNotTaken() {
        BaseTaken<String, String> t = new BaseTaken<>();
        t.took("a", Map.of("bread", 5), Map.of("bread", 4, "torch", 16));
        assertEquals(0, t.back("bread", 5));
        assertEquals(16, t.back("torch", 16));
    }
}
