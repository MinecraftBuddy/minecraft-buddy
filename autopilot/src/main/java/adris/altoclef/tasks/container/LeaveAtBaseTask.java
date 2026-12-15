package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.Costly;
import adris.altoclef.util.slots.PlayerSlot;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/**
 * (the costly things, Costly) The pack leg's first step of an order from a stocked base with a costly thing switched off:
 * what the buddy wears of it comes off into the bag, a piece a second, and then all of it in the bag goes into the base's
 * chests, the nearest to the bed with room first (StoreAtBaseTask with the switches' predicate). A worn piece with no free
 * slot to come off into, or that does not come off in a few clicks, stays worn; a piece no chest has room for, or whose
 * chests will not open, stays in the bag: both come along, and what came along is said (along). Done when nothing of
 * those kinds is left on the buddy, or with why when the rest cannot go in.
 */
public class LeaveAtBaseTask extends Task {

    // one click a second for the pieces worn, and this many clicks at most before what is still worn comes along
    private static final long CLICK_TICKS = 20;
    private static final int CLICKS = 8;
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};

    private final List<BlockPos> _containers;
    private final BlockPos _bed;
    private StoreAtBaseTask _store;
    // the game tick of the last click, -1 before the first (Long.MIN_VALUE overflowed now - _clickAt, and no click ever came)
    private long _clickAt = -1;
    private int _clicks;
    private boolean _done;

    public LeaveAtBaseTask(List<BlockPos> containers, BlockPos bed) {
        _containers = List.copyOf(containers);
        _bed = bed.immutable();
    }

    @Override
    protected void onStart(AltoClef mod) {
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer p = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        if (_store == null) {
            PlayerSlot off = wornSlot(p);
            if (off != null && clicksLeft(_clicks) && freeSlots(p) > 0) {
                PackFromBaseTask.closeContainer();
                // each due click counts, also one the slot handler turned down (its pause between slot actions): CLICKS of them
                // end the take-off within CLICKS seconds, whatever happens to them
                if (clickDue(now, _clickAt)) {
                    _clickAt = now;
                    _clicks++;
                    mod.getSlotHandler().clickSlot(off, 0, ContainerInput.QUICK_MOVE);
                }
                setDebugState("Taking off what stays at the base");
                return null;
            }
            if (off != null) Debug.logInternal("leave at home: a piece stays worn (" + (freeSlots(p) == 0 ? "no free slot" : _clicks + " clicks") + ")");
            _store = StoreAtBaseTask.of(_containers, _bed, Costly::leaves);
        }
        if (_store.isFinished(mod)) {
            _done = true;
            setDebugState("Left at the base");
            return null;
        }
        setDebugState("Leaving things at the base");
        return _store;
    }

    // a click of the take-off is due at game tick now, the last at last (-1 for none yet): the first at once, then one each
    // CLICK_TICKS; a clock that ran back (another world's time) clicks at once
    static boolean clickDue(long now, long last) {
        return last < 0 || now < last || now - last >= CLICK_TICKS;
    }

    // the clicks the take-off may still make after this many
    static boolean clicksLeft(int clicks) {
        return clicks < CLICKS;
    }

    // the inventory menu's slot of a piece worn (armour or the off hand) that stays at the base, null for none
    private static PlayerSlot wornSlot(LocalPlayer p) {
        for (EquipmentSlot sl : WORN) {
            if (!Costly.leaves(p.getItemBySlot(sl))) continue;
            return switch (sl) {
                case HEAD -> PlayerSlot.ARMOR_HELMET_SLOT;
                case CHEST -> PlayerSlot.ARMOR_CHESTPLATE_SLOT;
                case LEGS -> PlayerSlot.ARMOR_LEGGINGS_SLOT;
                case FEET -> PlayerSlot.ARMOR_BOOTS_SLOT;
                default -> PlayerSlot.OFFHAND_SLOT;
            };
        }
        return null;
    }

    private static int freeSlots(LocalPlayer p) {
        int n = 0;
        for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) n++;
        return n;
    }

    /** What the buddy still wears or carries that the switches leave at the base, by item id: it comes along. */
    public static Map<String, Integer> along(LocalPlayer p) {
        Map<String, Integer> out = new TreeMap<>();
        if (p == null) return out;
        for (int i = 0; i < 36; i++) add(out, p.getInventory().getItem(i));
        for (EquipmentSlot sl : WORN) add(out, p.getItemBySlot(sl));
        return out;
    }

    private static void add(Map<String, Integer> out, ItemStack st) {
        if (Costly.leaves(st)) out.merge(BuiltInRegistries.ITEM.getKey(st.getItem()).getPath(), st.getCount(), Integer::sum);
    }

    /** What went into the base's chests, by item id. */
    public Map<String, Integer> left() {
        Map<String, Integer> out = new TreeMap<>();
        if (_store == null) return out;
        for (StoreAtBaseTask.Put put : _store.puts()) for (var e : put.kinds().entrySet()) out.merge(e.getKey(), e.getValue(), Integer::sum);
        return out;
    }

    /** Why the rest could not go in (no room, chests that would not open), null when it all went in or before the end. */
    public String why() {
        return _store == null ? null : _store.why();
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        PackFromBaseTask.closeContainer();
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof LeaveAtBaseTask t && t._containers.equals(_containers) && t._bed.equals(_bed);
    }

    @Override
    protected String toDebugString() {
        return "Leaving the costly things at the base: " + _containers.size() + " containers";
    }

    @Override
    protected String toHudString() {
        return "Leaving things at the base";
    }
}
