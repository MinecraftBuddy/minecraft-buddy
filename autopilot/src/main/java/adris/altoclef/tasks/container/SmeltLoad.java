package adris.altoclef.tasks.container;

// (the buddy's fork) one load of a furnace: what its input slot is filled to at once. the slot takes one stack (64 netherrack),
// so a bigger job is smelted load by load: the load in the slot, its fuel from the bag first, the output taken out as it comes
// (the result slot holds one stack too) and the slot filled again. the whole job at once never started: 128 netherrack for 32
// nether bricks went to a slot that holds 64, the move to it never finished and the fuel step behind it never came, and the
// fuel check before the walk wanted all 128 smelts in the bag (14 coal make 112): 59 rounds of fetching more netherrack in 40
// minutes, no brick made. pure so the arithmetic is tested without a game
final class SmeltLoad {
    // a slot of a furnace, a smoker or a blast furnace holds at most a stack of 64
    static final int SLOT = 64;

    private SmeltLoad() {}

    // the most the input slot holds of an item with this stack size
    static int slotCap(int maxStackSize) {
        return Math.max(1, Math.min(SLOT, maxStackSize));
    }

    // what the input slot is filled to now: what the job still owes, at most a slot. a count in the slot, not a count to add:
    // MoveItemToSlotTask moves until the slot holds this many
    static int load(int owed, int slotCap) {
        return Math.max(0, Math.min(owed, slotCap));
    }
}
