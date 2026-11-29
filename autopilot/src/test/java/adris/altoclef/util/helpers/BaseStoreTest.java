package adris.altoclef.util.helpers;

import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// the store at home of an order from a stocked base (base_store_home): which container the goods go into, how the count goes
// over the containers with room, which bag stack is shift-clicked next, and when the store waits
public class BaseStoreTest {

    private static BaseStore.Box known(int i, double toBed, int room) {
        return new BaseStore.Box(i, toBed, true, room, false);
    }

    private static BaseStore.Box unknown(int i, double toBed) {
        return new BaseStore.Box(i, toBed, false, 0, false);
    }

    @Test
    public void onByDefault() {
        assertTrue(BaseStore.on());
    }

    // ---- the room in a container

    @Test
    public void roomOfEmptySlotsAndPartStacks() {
        // three empty slots and two stacks of the goods, 60 and 10: three stacks and the rest of the two
        assertEquals(3 * 64 + 4 + 54, BaseStore.room(3, 64, List.of(60, 10)));
        assertEquals(0, BaseStore.room(0, 64, List.of(64, 64)));
        // a kind that does not stack: one per empty slot
        assertEquals(2, BaseStore.room(2, 1, List.of(1)));
    }

    @Test
    public void roomFromTheLastLookTopsUpThePartStack() {
        // 100 of the goods held: a full stack and one of 36, 28 more fit on top of the empty slots
        assertEquals(2 * 64 + 28, BaseStore.roomFromLook(2, 64, List.of(100)));
        // a whole number of stacks leaves no top-up
        assertEquals(0, BaseStore.roomFromLook(0, 64, List.of(128)));
        // none held: the empty slots alone
        assertEquals(64, BaseStore.roomFromLook(1, 64, List.of(0)));
    }

    // ---- which container

    @Test
    public void nearestToTheBedFirst() {
        List<BaseStore.Box> boxes = List.of(known(0, 9, 500), known(1, 2.5, 500), known(2, 4, 500));
        assertEquals(1, BaseStore.next(boxes, 10, 64));
    }

    @Test
    public void aFullChestIsPassedBy() {
        List<BaseStore.Box> boxes = List.of(known(0, 2, 0), known(1, 5, 64));
        assertEquals(1, BaseStore.next(boxes, 10, 64));
    }

    @Test
    public void aChestOfUnknownContentsIsOpened() {
        // nearer than the known one with room: opened and filled in the same visit
        List<BaseStore.Box> boxes = List.of(known(0, 6, 64), unknown(1, 3));
        assertEquals(1, BaseStore.next(boxes, 10, 64));
    }

    @Test
    public void aChestPassedOverIsNotTriedAgain() {
        List<BaseStore.Box> boxes = List.of(new BaseStore.Box(0, 1, false, 0, true), known(1, 8, 64));
        assertEquals(1, BaseStore.next(boxes, 10, 64));
    }

    @Test
    public void noneWithRoom() {
        List<BaseStore.Box> boxes = List.of(known(0, 2, 0), new BaseStore.Box(1, 3, true, 64, true));
        assertEquals(-1, BaseStore.next(boxes, 10, 64));
        assertTrue(BaseStore.split(boxes, 10, 64).into().isEmpty());
        assertEquals(10, BaseStore.split(boxes, 10, 64).left());
    }

    @Test
    public void nothingLeftToStore() {
        assertEquals(-1, BaseStore.next(List.of(known(0, 2, 64)), 0, 64));
    }

    // ---- the count over the containers

    @Test
    public void oneChestTakesAll() {
        BaseStore.Split s = BaseStore.split(List.of(known(0, 2, 640), known(1, 3, 640)), 20, 64);
        assertEquals(Map.of(0, 20), s.into());
        assertEquals(0, s.left());
    }

    @Test
    public void theCountOverSeveralChests() {
        // 150 of the goods: 40 fit in the nearest, 64 in the next, the rest in the third; the full one is passed by
        List<BaseStore.Box> boxes = List.of(known(0, 7, 640), known(1, 2, 40), known(2, 1, 0), known(3, 4, 64));
        BaseStore.Split s = BaseStore.split(boxes, 150, 64);
        assertEquals(List.of(1, 3, 0), List.copyOf(s.into().keySet()));
        assertEquals(40, (int) s.into().get(1));
        assertEquals(64, (int) s.into().get(3));
        assertEquals(46, (int) s.into().get(0));
        assertEquals(0, s.left());
    }

    @Test
    public void shortOfRoom() {
        BaseStore.Split s = BaseStore.split(List.of(known(0, 2, 30), known(1, 3, 20)), 64, 64);
        assertEquals(Map.of(0, 30, 1, 20), s.into());
        assertEquals(14, s.left());
    }

    @Test
    public void anUnknownChestIsPlannedAsAnEmptySingleChest() {
        BaseStore.Split s = BaseStore.split(List.of(unknown(0, 2), known(1, 3, 64)), 27 * 64 + 10, 64);
        assertEquals(27 * 64, (int) s.into().get(0));
        assertEquals(10, (int) s.into().get(1));
    }

    @Test
    public void anUnknownDoubleChestIsPlannedWithItsFiftyFourSlots() {
        // the double chest takes 54 stacks before the single chest behind it gets the rest
        List<BaseStore.Box> boxes = List.of(new BaseStore.Box(0, 2, false, 0, false, BaseStore.DOUBLE_CHEST_SLOTS), unknown(1, 3));
        BaseStore.Split s = BaseStore.split(boxes, 54 * 64 + 10, 64);
        assertEquals(54 * 64, (int) s.into().get(0));
        assertEquals(10, (int) s.into().get(1));
        assertEquals(0, s.left());
        // a kind that does not stack: one per slot
        assertEquals(54, (int) BaseStore.split(boxes, 60, 1).into().get(0));
    }

    @Test
    public void aDoubleChestsRoomFromItsLastLook() {
        // 40 of its 54 slots empty and 100 of the goods held (a stack and one of 36): 40 stacks and 28 on top
        assertEquals(40 * 64 + 28, BaseStore.roomFromLook(40, 64, List.of(100)));
        // all 54 empty, known: the whole double chest's room goes into the split
        List<BaseStore.Box> boxes = List.of(new BaseStore.Box(0, 2, true, BaseStore.roomFromLook(54, 64, List.of(0)), false, BaseStore.DOUBLE_CHEST_SLOTS));
        assertEquals(54 * 64, (int) BaseStore.split(boxes, 54 * 64 + 1, 64).into().get(0));
        assertEquals(1, BaseStore.split(boxes, 54 * 64 + 1, 64).left());
    }

    // ---- the stack shift-clicked next

    @Test
    public void theLargestStackThatGoesInWhole() {
        // 74 to store: the 64 first, then the 10 makes it exact
        assertEquals(0, BaseStore.pick(List.of(64, 10, 64), 74));
        assertEquals(1, BaseStore.pick(List.of(64, 10), 10));
    }

    @Test
    public void theSmallestWhenEachOvershoots() {
        assertEquals(1, BaseStore.pick(List.of(64, 12, 30), 5));
    }

    @Test
    public void noStack() {
        assertEquals(-1, BaseStore.pick(List.of(), 5));
    }

    // ---- the wait for danger

    @Test
    public void aHostileMobCloseByWaits() {
        assertEquals("a hostile mob within 8 blocks", BaseStore.waits(20, 7.5));
        assertEquals("a hostile mob within 8 blocks", BaseStore.waits(20, 8));
        assertNull(BaseStore.waits(20, 8.5));
    }

    @Test
    public void lowHealthWaits() {
        assertEquals("under 10 health", BaseStore.waits(9.5f, Double.MAX_VALUE));
        assertNull(BaseStore.waits(10, Double.MAX_VALUE));
    }
}
