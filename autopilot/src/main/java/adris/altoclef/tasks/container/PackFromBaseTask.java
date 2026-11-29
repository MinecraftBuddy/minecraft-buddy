package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.BasePack;
import adris.altoclef.util.helpers.StorageHelper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;

/**
 * The stocking pass of an order from a stocked base (steering 212): before the order's own task plans anything, every
 * container of the base is opened once, so the container memory knows all of them (it learns a container only from a
 * look while the task runner is up), and then the loadout is taken one line at a time: the next line the bag does not
 * meet, the best tier the base holds of it (BasePack.next), from the nearest chest with enough, the bag counted again
 * after each take. A look that does not come off twice passes that container over; a take that brings nothing for
 * twenty seconds ends and the next line goes on. Once the loadout is through, the lines asked after it (the brew at home's
 * makings while the bag holds no fire resistance, HomeBrew.makings) are taken the same way. Done when no line is left to take
 * from.
 */
public class PackFromBaseTask extends Task {

    // twenty seconds of the game's clock with the chest open and the bag's count not rising end a take
    private static final long TAKE_STALL_TICKS = 20 * 20;
    // thirty seconds for a look with the chest open, twice, before the container is passed over
    private static final long LOOK_TICKS = 30 * 20;
    private static final int LOOK_TRIES = 2;
    // the walk to a chest (and any fight on it) runs off neither clock above; two game minutes in all end a look or a take,
    // so a chest that cannot be reached does not hold the pass up
    private static final long REACH_TICKS = 2 * 60 * 20;

    private final List<BlockPos> _containers;
    private final List<BasePack.Line> _lines;
    // what the buddy carries and wears now, by item id (asked again for each take)
    private final Supplier<ToIntFunction<String>> _bag;
    // the lines asked once the loadout is taken, from the bag as it is then; asked once, empty for none
    private final Supplier<List<BasePack.Line>> _more;
    private boolean _moreAsked;
    // the lines being taken: the loadout's, then the loadout's and the later ones
    private List<BasePack.Line> _active;

    private final Set<BlockPos> _looked = new HashSet<>();
    private final Map<BlockPos, Integer> _lookFails = new HashMap<>();
    private final Set<String> _tried = new HashSet<>();
    private final Map<String, Integer> _took = new TreeMap<>();
    private List<String> _missing;
    private int _skipped;

    private Look _look;
    private long _lookSince, _lookBegan;

    private PickupFromContainerTask _take;
    private Item _takeItem;
    private String _takeId, _takeKey;
    private int _takeBefore, _takeMax;
    private long _takeMovedAt, _takeBegan;

    private boolean _done;

    public PackFromBaseTask(List<BlockPos> containers, List<BasePack.Line> lines, Supplier<ToIntFunction<String>> bag) {
        this(containers, lines, bag, List::of);
    }

    public PackFromBaseTask(List<BlockPos> containers, List<BasePack.Line> lines, Supplier<ToIntFunction<String>> bag,
                            Supplier<List<BasePack.Line>> more) {
        _containers = List.copyOf(containers);
        _lines = List.copyOf(lines);
        _active = _lines;
        _bag = bag;
        _more = more;
    }

    @Override
    protected void onStart(AltoClef mod) {
        // the loadout is never thrown for room or built with while the pass runs
        mod.getBehaviour().push();
        protect(mod, _active);
    }

    private static void protect(AltoClef mod, List<BasePack.Line> lines) {
        for (BasePack.Line l : lines)
            for (String id : l.any()) {
                Item item = item(id);
                if (item != null && !mod.getBehaviour().isProtected(item)) mod.getBehaviour().addProtectedItems(item);
            }
    }

    @Override
    protected Task onTick(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        boolean open = Minecraft.getInstance().player != null && Minecraft.getInstance().player.containerMenu instanceof ChestMenu;
        // first the look: every container once
        if (_look != null) {
            if (!open) _lookSince = now;
            if (_look.isFinished(mod)) {
                _looked.add(_look.pos());
                _look = null;
            } else if (now - _lookSince > LOOK_TICKS || now - _lookBegan > REACH_TICKS) {
                int fails = _lookFails.merge(_look.pos(), 1, Integer::sum);
                if (fails >= LOOK_TRIES) {
                    _looked.add(_look.pos());
                    _skipped++;
                }
                _look = null;
                closeContainer();
            } else {
                setDebugState("Looking into the base's containers");
                return _look;
            }
        }
        BlockPos unlooked = nearest(mod, _containers.stream().filter(c -> !_looked.contains(c)).toList());
        if (unlooked != null) {
            _look = new Look(unlooked);
            _lookSince = _lookBegan = now;
            setDebugState("Looking into the base's containers");
            return _look;
        }
        // then the take, one line at a time
        if (_take != null) {
            int have = mod.getItemStorage().getItemCountInventoryOnly(_takeItem);
            if (have > _takeMax || !open) {
                _takeMax = Math.max(_takeMax, have);
                _takeMovedAt = now;
            }
            if (!_take.isFinished(mod) && now - _takeMovedAt <= TAKE_STALL_TICKS && now - _takeBegan <= REACH_TICKS) {
                setDebugState("Taking " + _takeId + " from the base");
                return _take;
            }
            if (have > _takeBefore) _took.merge(_takeId, have - _takeBefore, Integer::sum);
            // a take that brought nothing is not asked again; one that brought some is, while the chests hold more
            else _tried.add(_takeKey);
            _take = null;
            closeContainer();
        }
        ToIntFunction<String> bag = _bag.get();
        while (true) {
            BasePack.Take t = BasePack.next(_active, bag, id -> cached(mod, item(id)), _tried, freeSlots(mod));
            if (t == null) {
                // the loadout through: the later lines once, from the bag as it is now
                if (_moreAsked) break;
                _moreAsked = true;
                List<BasePack.Line> more = _more.get();
                if (more == null || more.isEmpty()) break;
                List<BasePack.Line> all = new ArrayList<>(_lines);
                all.addAll(more);
                _active = List.copyOf(all);
                protect(mod, more);
                continue;
            }
            Item item = item(t.id());
            BlockPos from = item == null ? null : source(mod, item, t.count());
            if (from == null) {
                _tried.add(BasePack.key(t.line(), t.id()));
                continue;
            }
            Optional<ContainerCache> c = mod.getItemStorage().getContainerAtPosition(from);
            int n = Math.min(t.count(), c.map(cc -> cc.getItemCount(item)).orElse(0));
            _takeItem = item;
            _takeId = t.id();
            _takeKey = BasePack.key(t.line(), t.id());
            _takeBefore = _takeMax = mod.getItemStorage().getItemCountInventoryOnly(item);
            _takeMovedAt = _takeBegan = now;
            _take = new PickupFromContainerTask(from, new ItemTarget(item, _takeBefore + n));
            _take.fromWhereAPlayerStands();
            setDebugState("Taking " + _takeId + " from the base");
            return _take;
        }
        _missing = BasePack.missing(_active, bag);
        _done = true;
        setDebugState("Packed");
        return null;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        closeContainer();
        mod.getBehaviour().pop();
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof PackFromBaseTask t && t._containers.equals(_containers) && t._lines.equals(_lines);
    }

    @Override
    protected String toDebugString() {
        return "Packing from the base: " + _containers.size() + " containers, " + _lines.size() + " lines";
    }

    @Override
    protected String toHudString() {
        return "Packing from the base";
    }

    /** Item id to how many the pass took of it. */
    public Map<String, Integer> took() {
        return _took;
    }

    /** The lines the bag did not meet at the end, null before the end. */
    public List<String> missing() {
        return _missing;
    }

    /** The lines of the loadout (and the later ones once asked), for a pass cut short. */
    public List<BasePack.Line> lines() {
        return _active;
    }

    /** The containers looked into, and those passed over after two failed looks. */
    public int looked() {
        return _looked.size() - _skipped;
    }

    public int skipped() {
        return _skipped;
    }

    // what the base's own containers hold of it, by the container memory's last look
    private int cached(AltoClef mod, Item item) {
        if (item == null) return 0;
        int n = 0;
        for (BlockPos c : _containers) n += mod.getItemStorage().getContainerAtPosition(c).map(cc -> cc.getItemCount(item)).orElse(0);
        return n;
    }

    // the nearest base container with enough of it; failing that, the one with the most
    private BlockPos source(AltoClef mod, Item item, int want) {
        List<BlockPos> enough = new ArrayList<>();
        BlockPos most = null;
        int mostN = 0;
        for (BlockPos c : _containers) {
            int n = mod.getItemStorage().getContainerAtPosition(c).map(cc -> cc.getItemCount(item)).orElse(0);
            if (n >= want) enough.add(c);
            if (n > mostN) {
                mostN = n;
                most = c;
            }
        }
        BlockPos near = nearest(mod, enough);
        return near != null ? near : most;
    }

    private static BlockPos nearest(AltoClef mod, List<BlockPos> of) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos c : of) {
            double d = c.distToCenterSqr(mod.getPlayer().position());
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }

    private static int freeSlots(AltoClef mod) {
        var inv = mod.getPlayer().getInventory();
        int n = 0;
        for (int i = 0; i < 36; i++) if (inv.getItem(i).isEmpty()) n++;
        return n;
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(BasePack.plain(id))).orElse(null);
    }

    // a chest screen left open would be read as the next container's by its take (AbstractDoToStorageContainerTask goes by the
    // open screen's kind, not its place)
    static void closeContainer() {
        var p = Minecraft.getInstance().player;
        if (p != null && p.containerMenu != p.inventoryMenu) StorageHelper.closeScreen();
    }

    // a chest menu with its own slots on top of the 36 player ones: the contents have somewhere to land
    static boolean menuHasContainerSlots() {
        var p = Minecraft.getInstance().player;
        AbstractContainerMenu menu = p == null ? null : p.containerMenu;
        return menu instanceof ChestMenu && menu.slots.size() > 36;
    }

    /**
     * One look into a container: opened, held open until the contents have come (a fresh screen is empty for a tick or more,
     * EmptyWatch), so the container memory has read them, and closed again.
     */
    private static final class Look extends AbstractDoToStorageContainerTask {
        private final BlockPos _pos;
        private final EmptyWatch _settle = new EmptyWatch();
        private boolean _seen;

        Look(BlockPos pos) {
            _pos = pos;
            // opened from where a player stands, never from on top of it (base_open_any_side)
            fromWhereAPlayerStands();
        }

        BlockPos pos() {
            return _pos;
        }

        @Override
        protected Optional<BlockPos> getContainerTarget() {
            return Optional.of(_pos);
        }

        @Override
        protected Task onContainerOpenSubtask(AltoClef mod, ContainerCache containerCache) {
            setDebugState("Reading the container");
            if (!_seen && _settle.tick(menuHasContainerSlots(), false)) {
                _seen = true;
                StorageHelper.closeScreen();
            }
            return null;
        }

        @Override
        public boolean isFinished(AltoClef mod) {
            return _seen;
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof Look l && l._pos.equals(_pos);
        }

        @Override
        protected String toDebugString() {
            return "Looking into the container at " + _pos.toShortString();
        }

        @Override
        protected String toHudString() {
            return "Looking into a chest";
        }
    }
}
