package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.BaseTaken;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * (Tuning base_give_back) The end of an order from a stocked base: what the stocking pass took and the order did not use goes
 * back, each stack into the container it came from (BaseTaken), and what no longer fits there into any container of the base with
 * room. Only the bag's 36 slots: what is worn or in the off hand was put to use. A stack goes back whole or not at all.
 * Done when nothing is left to give back, or no container takes it.
 */
public class GiveBackTask extends Task {

    /** A stack without its count: the same item with the same wear, potion, enchantments and name. */
    public static final class Kind {
        private final ItemStack _one;

        Kind(ItemStack st) {
            _one = st.copyWithCount(1);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Kind k && ItemStack.isSameItemSameComponents(_one, k._one);
        }

        @Override
        public int hashCode() {
            return ItemStack.hashItemAndComponents(_one);
        }
    }

    // what the order under way took (RunMemory: base_taken); a new order's pack clears it
    private static final BaseTaken<BlockPos, Kind> TAKEN = new BaseTaken<>();

    private final List<BlockPos> _containers;
    private final BlockPos _bed;
    // the order's goods, which the store at home has seen to
    private final Set<String> _goods;
    private final List<BlockPos> _origins;
    private StoreAtBaseTask _store;
    private Map<Kind, Integer> _before = Map.of();
    private int _next;
    private final Map<String, Integer> _back = new TreeMap<>();
    private boolean _done;

    public GiveBackTask(List<BlockPos> containers, BlockPos bed, Set<String> goods) {
        _containers = List.copyOf(containers);
        _bed = bed.immutable();
        _goods = Set.copyOf(goods);
        _origins = new ArrayList<>(TAKEN.containers());
        _origins.retainAll(_containers);
    }

    /** The bag's 36 slots by kind. */
    static Map<Kind, Integer> bag(LocalPlayer p) {
        Map<Kind, Integer> out = new HashMap<>();
        if (p == null) return out;
        for (int i = 0; i < 36; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.isEmpty()) out.merge(new Kind(st), st.getCount(), Integer::sum);
        }
        return out;
    }

    static void took(BlockPos from, Map<Kind, Integer> before, Map<Kind, Integer> after) {
        TAKEN.took(from.immutable(), before, after);
    }

    public static void forget() {
        TAKEN.clear();
    }

    public static int kept() {
        return TAKEN.size();
    }

    /** Something of what the pass took is still in the bag, the order's goods aside. */
    public static boolean any(LocalPlayer p, Set<String> goods) {
        for (int i = 0; p != null && i < 36; i++) if (goesBack(p, p.getInventory().getItem(i), goods, null, Map.of())) return true;
        return false;
    }

    // before: the bag as the store under way began. What it has put away since is off what goes back: it is taken off TAKEN only at
    // the store's end, and four stacks of cobblestone went in for the one that was taken
    private static boolean goesBack(LocalPlayer p, ItemStack st, Set<String> goods, BlockPos origin, Map<Kind, Integer> before) {
        if (p == null || st.isEmpty() || goods.contains(id(st))) return false;
        Kind k = new Kind(st);
        if (origin != null && !TAKEN.from(origin, k)) return false;
        int held = bag(p).getOrDefault(k, 0);
        return BaseTaken.fits(st.getCount(), TAKEN.back(k, held, before.getOrDefault(k, held) - held));
    }

    private static String id(ItemStack st) {
        return BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
    }

    @Override
    protected void onStart(AltoClef mod) {
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer p = mod.getPlayer();
        if (_store != null) {
            if (!_store.isFinished(mod)) {
                setDebugState("Giving back what was not used");
                return _store;
            }
            settle(p);
            _store = null;
        }
        // each container something came from, then any with room for what those did not take
        while (_next <= _origins.size()) {
            BlockPos origin = _next < _origins.size() ? _origins.get(_next) : null;
            _next++;
            if (!anyFor(p, origin)) continue;
            _before = bag(p);
            _store = StoreAtBaseTask.of(origin == null ? _containers : List.of(origin), _bed, st -> goesBack(mod.getPlayer(), st, _goods, origin, _before));
            setDebugState("Giving back what was not used");
            return _store;
        }
        _done = true;
        Debug.logInternal("give back: into the base's chests " + _back + " (base_give_back)");
        setDebugState("Gave back what was not used");
        return null;
    }

    private boolean anyFor(LocalPlayer p, BlockPos origin) {
        for (int i = 0; i < 36; i++) if (goesBack(p, p.getInventory().getItem(i), _goods, origin, Map.of())) return true;
        return false;
    }

    // what left the bag during the last store
    private void settle(LocalPlayer p) {
        Map<Kind, Integer> now = bag(p);
        for (Map.Entry<Kind, Integer> e : _before.entrySet()) {
            int n = e.getValue() - now.getOrDefault(e.getKey(), 0);
            if (n <= 0) continue;
            TAKEN.gave(e.getKey(), n);
            _back.merge(id(e.getKey()._one), n, Integer::sum);
        }
    }

    /** What went back so far, by item id. */
    public Map<String, Integer> back() {
        return _back;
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
        return other instanceof GiveBackTask t && t._containers.equals(_containers) && t._goods.equals(_goods);
    }

    @Override
    protected String toDebugString() {
        return "Giving back what was not used: " + _origins.size() + " containers";
    }

    @Override
    protected String toHudString() {
        return "Putting back what was not used";
    }
}
