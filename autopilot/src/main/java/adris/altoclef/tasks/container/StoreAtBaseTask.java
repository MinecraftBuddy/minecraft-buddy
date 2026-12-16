package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.util.helpers.BaseStore;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.slots.Slot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The store at home of an order from a stocked base (Tuning base_store_home, BaseStore): back by the base's bed with the
 * order's count and nobody to hand it to, the goods go into the base's containers (chests, double chests and barrels), the
 * nearest to the bed with room first (BaseStore.split). A container whose contents the container memory does not know is
 * opened and looked into, and the same visit puts the goods in. With the chest open the bag's stacks of the goods go in by shift-click, one stack per slot action,
 * until the bag is down to what it held besides the order's count or the chest has no room left for them; then the chest is
 * shut and the next one taken. A visit that does not come off twice (the chest will not open, or cannot be reached) passes
 * that container over. No store while a hostile mob is within 8 blocks or the buddy is under 10 health: the chest is shut and
 * the task stands, while the autopilot's own defence fights. Done when the goods are in, or with why when no container with
 * room is left.
 */
public class StoreAtBaseTask extends Task {

    // thirty seconds of the game's clock with the chest open and the visit not through, twice, pass the container over
    private static final long OPEN_TICKS = 30 * 20;
    private static final int VISIT_TRIES = 2;
    // the walk to a chest (and any fight on it): two game minutes in all end a visit
    private static final long REACH_TICKS = 2 * 60 * 20;
    // a shift-click that moved nothing for five seconds: the chest takes no more of the goods (the server said no)
    private static final long STALL_TICKS = 5 * 20;

    private final List<BlockPos> _containers;
    private final BlockPos _bed;
    private final Set<String> _kinds;
    // (the costly things, LeaveAtBaseTask) the stacks to put in, when not the goods by item id: null for the goods
    private final java.util.function.Predicate<ItemStack> _which;
    private final List<Item> _items = new ArrayList<>();
    // the bag's count of the goods (its 36 slots) at which the store is through: what it held besides the order's count
    private final int _keep;

    // the room for the goods each visited container has left, known exactly from its open menu
    private final Map<BlockPos, Integer> _room = new HashMap<>();
    private final Map<BlockPos, Integer> _fails = new HashMap<>();
    private final Set<BlockPos> _passed = new HashSet<>();
    private final List<Put> _puts = new ArrayList<>();

    private Visit _visit;
    private long _visitBegan, _openSince;
    // why the store waits now, null while it does not; how many waits began
    private String _wait;
    private int _waits;

    private String _why;
    private boolean _done;

    /** What one visit put into one container: by item id, and in all. */
    public record Put(BlockPos pos, Map<String, Integer> kinds, int count) {}

    public StoreAtBaseTask(List<BlockPos> containers, BlockPos bed, Set<String> kinds, int keep) {
        this(containers, bed, kinds, keep, null);
    }

    // (the costly things) every stack of the bag that this says yes to goes in, to the last one; one slot each is planned for
    public static StoreAtBaseTask of(List<BlockPos> containers, BlockPos bed, java.util.function.Predicate<ItemStack> which) {
        return new StoreAtBaseTask(containers, bed, Set.of(), 0, which);
    }

    private StoreAtBaseTask(List<BlockPos> containers, BlockPos bed, Set<String> kinds, int keep, java.util.function.Predicate<ItemStack> which) {
        _containers = List.copyOf(containers);
        _bed = bed.immutable();
        _kinds = Set.copyOf(kinds);
        _which = which;
        _keep = Math.max(0, keep);
        for (String id : _kinds) {
            Item it = PackFromBaseTask.item(id);
            if (it != null) _items.add(it);
        }
    }

    @Override
    protected void onStart(AltoClef mod) {
        // the goods are neither thrown for room nor built or bridged with while the store runs
        mod.getBehaviour().push();
        for (Item it : _items) if (!mod.getBehaviour().isProtected(it)) mod.getBehaviour().addProtectedItems(it);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        // danger first: the chest shut, the visit begun afresh once it is over (not counted as one that failed)
        String wait = BaseStore.waits(mod.getPlayer().getHealth(), nearestFoe(mod));
        if (wait != null) {
            if (_wait == null) {
                _waits++;
                Debug.logInternal("store at home: waits, " + wait);
            }
            _wait = wait;
            if (_visit != null) {
                // what went in before the wait still counts
                if (_visit.began()) endVisit(mod);
                else _visit = null;
                PackFromBaseTask.closeContainer();
            }
            setDebugState("Waiting to store: " + wait);
            return null;
        }
        _wait = null;
        if (_visit != null) {
            boolean open = Minecraft.getInstance().player != null && Minecraft.getInstance().player.containerMenu instanceof ChestMenu;
            if (!open) _openSince = now;
            if (_visit.isFinished(mod)) {
                endVisit(mod);
            } else if (now - _openSince > OPEN_TICKS || now - _visitBegan > REACH_TICKS) {
                BlockPos at = _visit.pos();
                // what went in before it stalled still counts
                if (_visit.began()) endVisit(mod);
                else _visit = null;
                PackFromBaseTask.closeContainer();
                int fails = _fails.merge(at, 1, Integer::sum);
                if (fails >= VISIT_TRIES) _passed.add(at);
            } else {
                setDebugState("Storing the goods in the base");
                return _visit;
            }
        }
        int left = bag(mod.getPlayer()) - _keep;
        if (left <= 0) {
            _done = true;
            setDebugState("Stored");
            return null;
        }
        List<BaseStore.Box> boxes = boxes(mod);
        int next = BaseStore.next(boxes, left, maxStack());
        if (next < 0) {
            _why = noRoomWhy(boxes, left);
            _done = true;
            setDebugState("No room in the base");
            return null;
        }
        _visit = new Visit(_containers.get(next));
        _visitBegan = _openSince = now;
        setDebugState("Storing the goods in the base");
        return _visit;
    }

    // the visit's moves as a put, the container's room as the open menu left it
    private void endVisit(AltoClef mod) {
        Visit v = _visit;
        _visit = null;
        PackFromBaseTask.closeContainer();
        if (v.roomLeft() >= 0) _room.put(v.pos(), v.roomLeft());
        Map<String, Integer> after = bagByKind(mod.getPlayer());
        Map<String, Integer> moved = new TreeMap<>();
        int total = 0;
        for (Map.Entry<String, Integer> e : v.before().entrySet()) {
            int n = e.getValue() - after.getOrDefault(e.getKey(), 0);
            if (n > 0) {
                moved.put(e.getKey(), n);
                total += n;
            }
        }
        if (total > 0) _puts.add(new Put(v.pos(), moved, total));
    }

    private List<BaseStore.Box> boxes(AltoClef mod) {
        List<BaseStore.Box> out = new ArrayList<>();
        int max = maxStack();
        for (int i = 0; i < _containers.size(); i++) {
            BlockPos c = _containers.get(i);
            double toBed = Math.sqrt(c.distSqr(_bed));
            Integer exact = _room.get(c);
            Optional<ContainerCache> cache = mod.getItemStorage().getContainerAtPosition(c);
            boolean known = exact != null || cache.isPresent();
            int room = 0;
            if (exact != null) room = exact;
            else if (cache.isPresent()) {
                List<Integer> held = new ArrayList<>();
                for (Item it : _items) held.add(cache.get().getItemCount(it));
                room = BaseStore.roomFromLook(cache.get().getEmptySlotCount(), max, held);
            }
            // a double chest's 54 slots for one not looked into yet (either half opens them; Base.containers lists one)
            int slots = WorldHelper.doubleChestPartner(mod.getWorld(), c) != null ? BaseStore.DOUBLE_CHEST_SLOTS : BaseStore.CHEST_SLOTS;
            out.add(new BaseStore.Box(i, toBed, known, room, _passed.contains(c), slots));
        }
        return out;
    }

    private String noRoomWhy(List<BaseStore.Box> boxes, int left) {
        int passed = 0;
        for (BaseStore.Box b : boxes) if (b.passed()) passed++;
        String why = "no room for " + left + " more in the base's " + _containers.size() + " chests";
        if (passed > 0) why += ", " + passed + " would not open or could not be reached";
        return why;
    }

    // a hostile mob's distance, the nearest: one the autopilot counts as after the buddy, or a creeper whatever its flag this tick
    private static double nearestFoe(AltoClef mod) {
        LocalPlayer p = mod.getPlayer();
        double best = Double.MAX_VALUE;
        for (Entity e : mod.getEntityTracker().getHostiles()) if (e.isAlive()) best = Math.min(best, e.distanceTo(p));
        for (Creeper c : mod.getWorld().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(BaseStore.FOE_NEAR)))
            if (c.isAlive()) best = Math.min(best, c.distanceTo(p));
        return best;
    }

    // the goods' smallest stack size (a general name's kinds stack alike as a rule); by a predicate, a slot each
    private int maxStack() {
        if (_which != null) return 1;
        int max = 64;
        for (Item it : _items) max = Math.min(max, Math.max(1, it.getDefaultMaxStackSize()));
        return max;
    }

    private boolean goods(ItemStack st) {
        if (_which != null) return !st.isEmpty() && _which.test(st);
        return !st.isEmpty() && _kinds.contains(BuiltInRegistries.ITEM.getKey(st.getItem()).getPath());
    }

    // the goods in the bag's 36 slots (the offhand is no slot of a chest's screen)
    private int bag(LocalPlayer p) {
        int n = 0;
        var inv = p.getInventory();
        for (int i = 0; i < 36; i++) if (goods(inv.getItem(i))) n += inv.getItem(i).getCount();
        return n;
    }

    private Map<String, Integer> bagByKind(LocalPlayer p) {
        Map<String, Integer> out = new HashMap<>();
        var inv = p.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (goods(st)) out.merge(BuiltInRegistries.ITEM.getKey(st.getItem()).getPath(), st.getCount(), Integer::sum);
        }
        return out;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        // a visit cut short (a fight, the order's night): what went in still counts, and the chest is chosen afresh after it
        if (_visit != null && _visit.began()) endVisit(mod);
        _visit = null;
        PackFromBaseTask.closeContainer();
        mod.getBehaviour().pop();
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof StoreAtBaseTask t && t._containers.equals(_containers) && t._kinds.equals(_kinds) && t._keep == _keep
                && t._which == _which;
    }

    @Override
    protected String toDebugString() {
        return "Storing the goods in the base: " + _containers.size() + " containers, " + _kinds;
    }

    @Override
    protected String toHudString() {
        return "Storing the goods in a chest";
    }

    /** The puts so far, one per container the goods went into, in order. */
    public List<Put> puts() {
        return _puts;
    }

    /** Why the store ended short, null while it runs or when the goods are in. */
    public String why() {
        return _why;
    }

    /** Why the store waits now, null when it does not; how many waits began. */
    public String waiting() {
        return _wait;
    }

    public int waits() {
        return _waits;
    }

    /** The containers passed over after two visits that did not come off. */
    public int passed() {
        return _passed.size();
    }

    /**
     * One visit: the chest opened, held open until its contents have come (EmptyWatch), then the goods shift-clicked in one
     * stack per slot action while the chest has room for them and the bag holds more than it keeps; then shut.
     */
    private final class Visit extends AbstractDoToStorageContainerTask {
        private final BlockPos _pos;
        private final EmptyWatch _settle = new EmptyWatch();
        private boolean _began, _settled, _through;
        private int _menuId = -1;
        private Map<String, Integer> _before = Map.of();
        private int _roomLeft = -1;
        private int _lastBag = -1;
        private long _clickedAt = -1;

        Visit(BlockPos pos) {
            _pos = pos;
            // opened from where a player stands, never from on top of it (base_open_any_side)
            fromWhereAPlayerStands();
        }

        BlockPos pos() {
            return _pos;
        }

        boolean began() {
            return _began;
        }

        Map<String, Integer> before() {
            return _before;
        }

        int roomLeft() {
            return _roomLeft;
        }

        @Override
        protected Optional<BlockPos> getContainerTarget() {
            return Optional.of(_pos);
        }

        @Override
        protected Task onContainerOpenSubtask(AltoClef mod, ContainerCache containerCache) {
            LocalPlayer p = mod.getPlayer();
            AbstractContainerMenu menu = p.containerMenu;
            // a fresh screen (the first, or the chest opened again) is empty until its contents have come
            if (menu.containerId != _menuId) {
                _menuId = menu.containerId;
                _settled = false;
                _settle.reset();
            }
            if (!_settled) {
                setDebugState("Reading the container");
                if (!_settle.tick(PackFromBaseTask.menuHasContainerSlots(), false)) return null;
                _settled = true;
                if (!_began) {
                    _began = true;
                    _before = bagByKind(p);
                }
            }
            if (!(menu instanceof ChestMenu) || menu.slots.size() <= 36) return null;
            long now = mod.getWorld().getGameTime();
            int n = menu.slots.size() - 36;
            int bagNow = bag(p);
            if (bagNow != _lastBag) {
                _lastBag = bagNow;
                _clickedAt = -1;
            }
            int left = bagNow - _keep;
            // the bag's stacks of the goods the chest has room for: their window slots and counts
            List<Integer> slots = new ArrayList<>(), counts = new ArrayList<>();
            for (int s = n; s < menu.slots.size(); s++) {
                var sl = menu.slots.get(s);
                if (sl.container != p.getInventory() || sl.getContainerSlot() >= 36) continue;
                ItemStack st = sl.getItem();
                if (!goods(st)) continue;
                if (roomFor(menu, n, st) <= 0) continue;
                slots.add(s);
                counts.add(st.getCount());
            }
            _roomLeft = roomOfGoods(menu, n);
            if (left <= 0) {
                _through = true;
                setDebugState("Stored");
                return null;
            }
            // no room for any stack of the goods left (a stack of other components merges with none of the chest's), or a
            // click that moved nothing: this chest is through, and counts as full for them
            if (slots.isEmpty() || _clickedAt >= 0 && now - _clickedAt > STALL_TICKS) {
                _roomLeft = 0;
                _through = true;
                setDebugState("Container full");
                return null;
            }
            int pick = BaseStore.pick(counts, left);
            if (pick < 0) {
                _through = true;
                return null;
            }
            setDebugState("Putting the goods in");
            if (mod.getSlotHandler().clickSlot(Slot.getFromCurrentScreen(slots.get(pick)), 0, ContainerInput.QUICK_MOVE) && _clickedAt < 0)
                _clickedAt = now;
            return null;
        }

        // how many of this stack the open chest's own slots take: empty slots, and stacks of the same item and components
        private int roomFor(AbstractContainerMenu menu, int n, ItemStack st) {
            int empty = 0;
            List<Integer> same = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                ItemStack there = menu.slots.get(i).getItem();
                if (there.isEmpty()) empty++;
                else if (ItemStack.isSameItemSameComponents(there, st)) same.add(there.getCount());
            }
            return BaseStore.room(empty, st.getMaxStackSize(), same);
        }

        // the chest's room for the goods as plain items (for the next choice of container)
        private int roomOfGoods(AbstractContainerMenu menu, int n) {
            int empty = 0;
            Map<Item, Integer> held = new HashMap<>();
            for (int i = 0; i < n; i++) {
                ItemStack there = menu.slots.get(i).getItem();
                if (there.isEmpty()) empty++;
                else if (goods(there)) held.merge(there.getItem(), there.getCount(), Integer::sum);
            }
            return BaseStore.roomFromLook(empty, maxStack(), new ArrayList<>(held.values()));
        }

        @Override
        public boolean isFinished(AltoClef mod) {
            return _through;
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof Visit v && v._pos.equals(_pos);
        }

        @Override
        protected String toDebugString() {
            return "Storing the goods in the container at " + _pos.toShortString();
        }

        @Override
        protected String toHudString() {
            return "Putting the goods in a chest";
        }
    }
}
