package adris.altoclef.util.slots;

public class StonecutterSlot extends Slot {
    public static final StonecutterSlot INPUT_SLOT = new StonecutterSlot(0);
    public static final StonecutterSlot OUTPUT_SLOT = new StonecutterSlot(1);

    public StonecutterSlot(int slot) {
        this(slot, false);
    }

    StonecutterSlot(int slot, boolean inventory) {
        super(slot, inventory);
    }

    // two slots (input, result) before the player inventory
    @Override
    public int inventorySlotToWindowSlot(int inventorySlot) {
        if (inventorySlot < 9) {
            return inventorySlot + 29;
        }
        return inventorySlot - 7;
    }

    @Override
    protected int windowSlotToInventorySlot(int windowSlot) {
        if (windowSlot >= 29) {
            return windowSlot - 29;
        }
        return windowSlot + 7;
    }

    @Override
    protected String getName() {
        return "Stonecutter";
    }
}
