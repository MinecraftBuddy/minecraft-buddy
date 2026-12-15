package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// the store at home of an order from a stocked base (Tuning base_store_home, StoreAtBaseTask): back by the base's bed with the
// order's count and nobody to hand it to, the goods go into the base's containers. pure, so the container chosen, the split of
// the count over the containers with room, the stack shift-clicked next and the wait for danger are tested without a game
public final class BaseStore {
    private BaseStore() {}

    // no store while a hostile mob is this close (blocks) or the buddy's health is under LOW_HP: the store waits
    public static final double FOE_NEAR = 8;
    public static final float LOW_HP = 10;
    // the slots of a single chest or a barrel, and of a double chest (either half opens its 54), for a container whose
    // contents are not known yet
    public static final int CHEST_SLOTS = 27, DOUBLE_CHEST_SLOTS = 54;

    // (base_store_home, on by default) off: an order from a base ends by the bed with the goods in the bag, as before
    public static boolean on() {
        return Tuning.get("base_store_home", 0) > 0;
    }

    // a container of the base as the store sees it: its index in the base's list, how far it stands from the bed, whether its
    // contents are known (the container memory's last look, or the store's own visit), how many more of the goods fit in it
    // (for a known one), whether it was passed over (it would not open, or could not be reached, twice), and its slots (27,
    // or 54 for a double chest)
    public record Box(int index, double toBed, boolean known, int room, boolean passed, int slots) {
        // a single chest or a barrel
        public Box(int index, double toBed, boolean known, int room, boolean passed) {
            this(index, toBed, known, room, passed, CHEST_SLOTS);
        }
    }

    // how the count goes over the containers: container index to how many of the goods go in, in the order they are filled,
    // and what is left over for want of room
    public record Split(Map<Integer, Integer> into, int left) {}

    // how many more of the goods fit in a container: each empty slot a whole stack, each stack of the same goods the rest of
    // its stack
    public static int room(int emptySlots, int maxStack, List<Integer> sameStacks) {
        int max = Math.max(1, maxStack);
        int n = Math.max(0, emptySlots) * max;
        for (int c : sameStacks) n += Math.max(0, max - c);
        return n;
    }

    // the same from the container memory's last look, which keeps the counts by item and the empty slots, not the stacks: of
    // each kind held, its last part stack topped up
    public static int roomFromLook(int emptySlots, int maxStack, List<Integer> heldByKind) {
        int max = Math.max(1, maxStack);
        int n = Math.max(0, emptySlots) * max;
        for (int held : heldByKind) if (held > 0) n += (max - held % max) % max;
        return n;
    }

    // the containers in the order they are filled: the nearest to the bed first, those passed over and the known full left
    // out. a container of unknown contents counts as one with room: it is opened, looked into and filled in one visit
    public static List<Box> order(List<Box> boxes) {
        List<Box> out = new ArrayList<>();
        for (Box b : boxes) if (!b.passed() && (!b.known() || b.room() > 0)) out.add(b);
        out.sort(Comparator.comparingDouble(Box::toBed).thenComparingInt(Box::index));
        return out;
    }

    // the count over the containers in their order, each as much as it has room for; one of unknown contents is planned as
    // empty, its slots each a whole stack (a double chest's 54). an empty map: no container with room is left
    public static Split split(List<Box> boxes, int count, int maxStack) {
        Map<Integer, Integer> into = new LinkedHashMap<>();
        int left = Math.max(0, count);
        for (Box b : order(boxes)) {
            if (left <= 0) break;
            int room = b.known() ? b.room() : Math.max(1, b.slots()) * Math.max(1, maxStack);
            int n = Math.min(left, room);
            if (n <= 0) continue;
            into.put(b.index(), n);
            left -= n;
        }
        return new Split(into, left);
    }

    // the container the goods go into next, the first of the split; -1 for none with room
    public static int next(List<Box> boxes, int count, int maxStack) {
        if (count <= 0) return -1;
        Split s = split(boxes, count, maxStack);
        return s.into().isEmpty() ? -1 : s.into().keySet().iterator().next();
    }

    // the bag stack shift-clicked next, its position in the list of the goods' stacks by count: of those that go in whole
    // without passing what is left to store, the largest; with none such the smallest (a shift-click moves a whole stack,
    // so the stack that overshoots goes last and overshoots least). -1 for no stack
    public static int pick(List<Integer> stacks, int left) {
        int best = -1, smallest = -1;
        for (int i = 0; i < stacks.size(); i++) {
            int c = stacks.get(i);
            if (c <= 0) continue;
            if (c <= left && (best < 0 || c > stacks.get(best))) best = i;
            if (smallest < 0 || c < stacks.get(smallest)) smallest = i;
        }
        return best >= 0 ? best : smallest;
    }

    // why the store waits now, null when it may go on: a hostile mob within FOE_NEAR (nearestFoe in blocks, a large number
    // for none), or the buddy's health under LOW_HP. the wait shuts the chest and stands; the autopilot's defence fights
    public static String waits(float hp, double nearestFoe) {
        if (nearestFoe <= FOE_NEAR) return "a hostile mob within " + (int) FOE_NEAR + " blocks";
        if (hp < LOW_HP) return "under " + (int) LOW_HP + " health";
        return null;
    }
}
