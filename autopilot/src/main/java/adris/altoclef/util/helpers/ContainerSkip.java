package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.Map;

// (Tuning container_given_up_skip, a fix of 29 Nov 2026, on) a resource task takes from a known container only while the walk
// to it and its open can still come off: not one the block tracker bans as out of reach, nor one whose open was given up
// GIVE_UPS times (a stalled walk, no way from where the buddy stands, a click that opened nothing) within HOLD_TICKS of the
// last. the resource task's container pickup checked neither: a furnace in a chest out of reach from below was walked back to
// 21 times, during its ban too, and the furnace the bag's cobblestone makes was never crafted. a container skipped this way
// leaves the resource task its normal path: craft it, or mine it. the record is every resource task's, so a new task for the
// same item does not walk back to it at once. pure: game ticks and packed cells come in
public final class ContainerSkip {
    private ContainerSkip() {
    }

    public static boolean on() {
        return Tuning.get("container_given_up_skip", 0) > 0;
    }

    // (Tuning craft_held_over_chest, a fix of 12 Dec 2026, on) a known container farther than this is no source for an item the
    // bag can make on the spot: the craft takes seconds, the walk back minutes. Within it the chest is as quick as the craft
    public static final double CRAFT_NEAR = 24;

    public static boolean craftHeldOn() {
        return Tuning.get("craft_held_over_chest", 0) > 0;
    }

    // the container distSq (squared blocks) away is too far for an item the bag can make on the spot (craftableFromHeld). Two
    // wide-draw orders lost their hunt this way: a boat's 5 planks came from the base's chest 351 and 462 blocks back with 6
    // logs and a table in the bag (the container branch of ResourceTask runs before the craft and its range is 500), and the
    // order began again from home. pure
    public static boolean farForCraft(double distSq, boolean craftableFromHeld) {
        return craftableFromHeld && distSq > CRAFT_NEAR * CRAFT_NEAR;
    }

    // (Tuning pair_give_up_other, a fault fix of 16 Dec 2026, on) a double chest is left alone only when both halves are: a walk
    // to one half may find no way where the other half's has one. the pair rule picked the back half of a storage room's pair
    // by a stand in a sealed pocket outside the wall (mud, fences, guarded farmland on top), the walk had no way in, and the
    // gold and boat chests were given up after a minute with the room's half one step from the buddy (realfort-kist2-proef
    // r3 and r7). a give-up counts on the half given up; the click goes to the other half while it is not skipped
    // (ContainerStand.seenHalf)
    public static boolean pairOtherOn() {
        return on() && Tuning.get("pair_give_up_other", 0) > 0;
    }

    // a pair is skipped only when both halves are; a single container as it is. pure
    public static boolean skipsPair(boolean skipsOne, boolean hasOther, boolean skipsOther) {
        return skipsOne && (!hasOther || skipsOther);
    }

    // gives up on one container's open before it is skipped
    static final int GIVE_UPS = 2;
    // how long a skip holds from the last give-up: ten game minutes, longer than the tracker's ban of five
    static final long HOLD_TICKS = 12_000;

    private record Count(int n, long last) {
    }

    // game thread only, the resource tasks tick there
    private static final Map<Long, Count> COUNTS = new HashMap<>();

    // the open of the container at cell (BlockPos.asLong) was given up at game tick now
    public static void gaveUp(long cell, long now) {
        Count was = COUNTS.get(cell);
        int n = was == null || !holds(now - was.last()) ? 1 : was.n() + 1;
        COUNTS.put(cell, new Count(n, now));
    }

    // (pair_give_up_other) the open of the container at cell was given up at least once within HOLD_TICKS of now: for a pair's
    // half, one give-up is enough to try the other half
    public static boolean gaveUpLately(long cell, long now) {
        Count c = COUNTS.get(cell);
        return c != null && c.n() >= 1 && holds(now - c.last());
    }

    // the resource tasks leave this container alone at game tick now: banned as out of reach, or given up on too often lately
    public static boolean skips(long cell, long now, boolean unreachable) {
        if (unreachable) return true;
        Count c = COUNTS.get(cell);
        return c != null && c.n() >= GIVE_UPS && holds(now - c.last());
    }

    // a give-up this many ticks ago still counts (a clock that went back, another world's, does not)
    private static boolean holds(long age) {
        return age >= 0 && age < HOLD_TICKS;
    }

    // a new world or a new run: nothing given up yet (and for tests)
    public static void forget() {
        COUNTS.clear();
    }

    // (RunMemory container_skip) how many containers have give-ups kept
    public static int size() {
        return COUNTS.size();
    }
}
