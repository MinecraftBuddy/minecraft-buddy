package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.resources.CollectFuelTask;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.trackers.storage.ContainerType;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.SmeltTarget;
import adris.altoclef.util.helpers.BricksHome;
import adris.altoclef.util.helpers.StorageHelper;
import baritone.api.utils.Dimension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// (Tuning bricks_home, a rule of 1 Dec 2026, on) the smelt of an order from a base, at home: in the base's own furnaces within
// BricksHome.SMELT_NEAR of its bed, the batch spread over two of them when the base has two (SmeltSplit.homeLoads), each loaded
// with its share and its fuel and left to cook, and visited again once its material is through (SmeltSplit.homeNext): the
// output comes out, and more goes in while the batch owes more. the fuel for the whole batch comes into the bag before the first
// load, coal from the base's chests first (CollectFuelTask after that, which looks in the known chests too). what the furnaces
// hold is read off the container tracker's last look at each, so a smelt begun anew (the order cut off by the night or a meal)
// carries on where the last one stopped, and what is in a furnace never counts as still to fetch. with no furnace near the bed
// the stock smelt runs, here by the bed. the caller runs this only in the overworld near the bed (BricksHome.smeltHere): a smelt
// in the nether fetched its fuel and a furnace from the overworld
public class HomeSmeltTask extends Task {

    private final Item _output;
    private final Item[] _materials;
    private final int _count;
    private final BlockPos _bed;
    private final SmeltTarget _target;
    // the furnaces this smelt gave their first load, and when its last visit left each
    private final Set<BlockPos> _given = new HashSet<>();
    private final Map<BlockPos, Long> _leftAt = new HashMap<>();
    private SmeltInFurnaceTask _visit;
    private BlockPos _visitAt;
    private int _visits;
    // the whole batch's fuel is in the bag (or its fetch ran out of time: each visit then fetches its own)
    private boolean _fuelReady;
    private int _fuelTicks;
    private CollectFuelTask _fuelTask;
    private PickupFromContainerTask _coalTake;
    // no furnace near the bed: the stock smelt
    private SmeltInFurnaceTask _plain;
    private String _said = "";
    private String _plan = "";

    // `count` of `output` in the bag, smelted from any of `materials`, at the base whose bed is at `bed`
    public HomeSmeltTask(Item output, Item[] materials, int count, BlockPos bed) {
        _output = output;
        _materials = materials;
        _count = count;
        _bed = bed.immutable();
        _target = new SmeltTarget(new ItemTarget(output, count), new ItemTarget(materials, count));
    }

    @Override
    protected void onStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(Blocks.FURNACE);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (_visit != null && _visit.handedOff()) {
            _given.add(_visitAt);
            _leftAt.put(_visitAt, now);
            _visit = null;
            _visitAt = null;
        }
        int out = mod.getItemStorage().getItemCountInventoryOnly(_output);
        if (out >= _count) {
            setDebugState("Done");
            return null;
        }
        List<BlockPos> furnaces = furnaces(mod, _bed);
        if (furnaces.isEmpty()) {
            if (!mod.getBlockTracker().hasBeenScanned(Blocks.FURNACE)) {
                setDebugState("Looking for the base's furnaces");
                return null;
            }
            say("home smelt: no furnace within " + Math.round(BricksHome.SMELT_NEAR) + " blocks of the bed, the plain smelt by the bed (bricks_home)");
            if (_plain == null) {
                _plain = new SmeltInFurnaceTask(_target);
            }
            setDebugState("No furnace at the base, smelting by the bed");
            return _plain;
        }
        // a visit under way goes on until it is over, as long as its furnace stands
        if (_visit != null && furnaces.contains(_visitAt) && !_visit.isFinished(mod)) {
            return _visit;
        }
        _visit = null;
        int n = furnaces.size();
        int[] committed = new int[n];
        int[] material = new int[n];
        long[] leftAt = new long[n];
        boolean[] given = new boolean[n];
        int held = 0;
        for (int i = 0; i < n; i++) {
            BlockPos pos = furnaces.get(i);
            Optional<ContainerCache> look = mod.getItemStorage().getContainerAtPosition(pos);
            material[i] = look.map(c -> c.getItemCount(_materials)).orElse(0);
            committed[i] = material[i] + look.map(c -> c.getItemCount(_output)).orElse(0);
            held += committed[i];
            leftAt[i] = _leftAt.getOrDefault(pos, Long.MIN_VALUE);
            given[i] = _given.contains(pos);
        }
        int bagMaterial = mod.getItemStorage().getItemCountInventoryOnly(_materials);
        int uncommitted = _count - out - held;
        int loads = SmeltSplit.homeLoads(_count - out, n);
        // one line whenever the furnaces that take the batch change
        String plan = positions(furnaces.subList(0, loads));
        if (!plan.equals(_plan)) {
            _plan = plan;
            Debug.logInternal("home smelt: " + (_count - out) + " " + name(_output) + " to come, " + held + " in the base's furnaces, "
                    + bagMaterial + " " + name(_materials[0]) + " in the bag; " + loads + " of " + n + " furnaces near the bed take it ("
                    + plan + ") (bricks_home)");
        }
        // the fuel for the whole batch before its first load: a coal trip with one furnace already cooking is what this avoids
        if (!_fuelReady) {
            if (uncommitted <= 0 || bagMaterial <= 0) {
                _fuelReady = true;
            } else {
                Task fuel = fuelFirst(mod, SmeltSplit.sizes(Math.min(uncommitted, bagMaterial), loads));
                if (fuel != null) {
                    return fuel;
                }
            }
        }
        int next = SmeltSplit.homeNext(loads, given, committed, material, leftAt, now, uncommitted, bagMaterial);
        if (next < 0) {
            long due = Long.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                if (committed[i] > 0) {
                    due = Math.min(due, SmeltSplit.homeDue(leftAt[i], material[i]));
                }
            }
            setDebugState(due == Long.MAX_VALUE ? "Nothing to load or take out" : "Waiting for the furnaces, the next one in "
                    + Math.max(0, (due - now) / 20) + " s");
            return null;
        }
        BlockPos at = furnaces.get(next);
        // a furnace past the load furnaces only finishes what it holds; a load furnace's first load is its share; after that each
        // visit tops it up with whatever the batch still owes
        int cap;
        if (next >= loads) {
            cap = material[next];
        } else if (!given[next]) {
            int left = 0;
            for (int i = 0; i < loads; i++) {
                if (!given[i]) left++;
            }
            cap = material[next] + SmeltSplit.homeShare(uncommitted, left);
        } else {
            cap = Integer.MAX_VALUE;
        }
        _visit = SmeltInFurnaceTask.homeVisit(_target, at, cap, here -> elsewhere(mod, furnaces, here), ++_visits);
        _visitAt = at;
        Debug.logInternal("home smelt: to the furnace at " + at.toShortString() + ", " + Math.round(Math.sqrt(at.distSqr(_bed)))
                + " blocks from the bed, its last look " + committed[next] + " (" + material[next] + " still to cook), "
                + (cap == Integer.MAX_VALUE ? "topped up from the bag" : "up to " + cap) + "; " + uncommitted
                + " in no furnace yet (bricks_home)");
        return _visit;
    }

    // what the other furnaces of this smelt hold of the material and the output, by their last look
    private int elsewhere(AltoClef mod, List<BlockPos> furnaces, BlockPos here) {
        int sum = 0;
        for (BlockPos pos : furnaces) {
            if (pos.equals(here)) continue;
            sum += mod.getItemStorage().getContainerAtPosition(pos)
                    .map(c -> c.getItemCount(_materials) + c.getItemCount(_output)).orElse(0);
        }
        return sum;
    }

    // the batch's fuel into the bag: coal from the base's chests, then CollectFuelTask; null once the bag holds it, or once the
    // fetch has had its time (SmeltSplit.FUEL_FETCH_TICKS): each visit then fetches what its own load lacks
    private Task fuelFirst(AltoClef mod, int[] sizes) {
        double have = StorageHelper.calculateInventoryFuelCount(mod);
        int need = SmeltSplit.batchFuel(sizes, 0);
        SmeltSplit.FuelStep fuelStep = SmeltSplit.fuelStep(sizes, have, _fuelTicks);
        // (bricks_smelt_hold, 4 Dec 2026) the bag holds the first load's fuel and the base's chests near the bed no fuel: the
        // loads start now and each fetches its own. with 109 of 128 smelts in the bag CollectFuelTask went for coal ore 200
        // blocks out in its 90 s, and the order's task, restarted out there, walked back to the bed and began again (2 of the
        // steenlus proef's 20 runs stalled so)
        if (fuelStep == SmeltSplit.FuelStep.FETCH && BricksHome.hold() && sizes.length > 0
                && have >= need - SmeltSplit.batchFuel(sizes, 1)
                && chestNear(mod, _bed, Items.COAL, Items.CHARCOAL).isEmpty()
                && chestNear(mod, _bed, java.util.stream.Stream.concat(java.util.Arrays.stream(ItemHelper.LOG),
                        java.util.Arrays.stream(ItemHelper.PLANKS)).toArray(Item[]::new)).isEmpty()) {
            fuelStep = SmeltSplit.FuelStep.SHRINK;
        }
        switch (fuelStep) {
            case LOAD -> {
                _fuelReady = true;
                return null;
            }
            case FETCH -> {
                if (_fuelTicks == 0) {
                    Debug.logInternal("home smelt: the fuel for " + SmeltSplit.words(sizes) + " first, " + need + " smelts ("
                            + need / SmeltSplit.SMELTS_PER_COAL + " coal), " + Math.round(have * 10) / 10.0 + " in the bag (bricks_home)");
                }
                _fuelTicks++;
                Item[] kinds = {Items.COAL, Items.CHARCOAL};
                double perItem = SmeltSplit.SMELTS_PER_COAL;
                Optional<BlockPos> chest = chestNear(mod, _bed, kinds);
                // (1 Dec 2026) then the base's wood, a smelt and a half a log or a plank: the base held 8 coal (64 smelts) for a
                // batch of 128, and CollectFuelTask went mining coal 30 blocks from the bed, which took the smelt's step away
                // (the steen5 smoke, 6 to 16 minutes a run)
                if (chest.isEmpty()) {
                    kinds = java.util.stream.Stream.concat(java.util.Arrays.stream(ItemHelper.LOG), java.util.Arrays.stream(ItemHelper.PLANKS))
                            .toArray(Item[]::new);
                    perItem = 1.5;
                    chest = chestNear(mod, _bed, kinds);
                }
                if (chest.isPresent()) {
                    int want = mod.getItemStorage().getItemCountInventoryOnly(kinds) + (int) Math.ceil((need - have) / perItem);
                    if (_coalTake == null || !_coalTake.isActive() || _coalTake.isFinished(mod)) {
                        _coalTake = new PickupFromContainerTask(chest.get(), new ItemTarget(kinds, want));
                    }
                    setDebugState("Taking fuel from the base's chest");
                    return _coalTake;
                }
                if (_fuelTask == null) {
                    _fuelTask = new CollectFuelTask(need);
                }
                setDebugState("Getting the batch's fuel");
                return _fuelTask;
            }
            default -> {
                _fuelReady = true;
                Debug.logInternal("home smelt: no fuel for the whole batch after " + _fuelTicks / 20 + " s (" + Math.round(have * 10) / 10.0
                        + " of " + need + " smelts), each furnace's load fetches its own (bricks_home)");
                return null;
            }
        }
    }

    // the base's furnaces: the ones the tracker knows within SMELT_NEAR of the bed and the ones the container tracker has looked
    // into there, still standing, the nearest to the bed first
    public static List<BlockPos> furnaces(AltoClef mod, BlockPos bed) {
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos pos : mod.getBlockTracker().getKnownLocations(Blocks.FURNACE)) {
            if (near(pos, bed)) seen.add(pos.immutable());
        }
        for (ContainerCache c : mod.getItemStorage().getCachedContainers(c -> c.getDimension() == Dimension.OVERWORLD
                && c.getContainerType() == ContainerType.FURNACE && near(c.getBlockPos(), bed))) {
            seen.add(c.getBlockPos().immutable());
        }
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos pos : seen) {
            if (!mod.getBlockTracker().unreachable(pos) && mod.getBlockTracker().blockIsValid(pos, Blocks.FURNACE)) out.add(pos);
        }
        out.sort(Comparator.<BlockPos>comparingDouble(p -> p.distSqr(bed)).thenComparingLong(BlockPos::asLong));
        return out;
    }

    // of these items, what the base's furnaces held at the last look of each (overworld, within reach of the bed: SMELT_NEAR,
    // or BricksHome.furnaceReach), asked from any dimension: the netherrack and the bricks there are no netherrack to dig
    public static int heldNear(AltoClef mod, BlockPos bed, double reach, Item... items) {
        int sum = 0;
        for (ContainerCache c : mod.getItemStorage().getCachedContainers(c -> c.getDimension() == Dimension.OVERWORLD
                && c.getContainerType() == ContainerType.FURNACE && c.getBlockPos().distSqr(bed) <= reach * reach)) {
            sum += c.getItemCount(items);
        }
        return sum;
    }

    // a chest (or barrel, any container but a furnace) of the base within SMELT_NEAR of the bed that held one of these at the
    // last look, the nearest to the bed
    public static Optional<BlockPos> chestNear(AltoClef mod, BlockPos bed, Item... items) {
        return mod.getItemStorage().getCachedContainers(c -> c.getDimension() == Dimension.OVERWORLD && c.getContainerType().lootable()
                        && near(c.getBlockPos(), bed) && c.hasItem(items) && !mod.getBlockTracker().unreachable(c.getBlockPos()))
                .stream().map(ContainerCache::getBlockPos).min(Comparator.comparingDouble(p -> p.distSqr(bed)));
    }

    private static boolean near(BlockPos pos, BlockPos bed) {
        return pos.distSqr(bed) <= BricksHome.SMELT_NEAR * BricksHome.SMELT_NEAR;
    }

    private void say(String line) {
        if (!line.equals(_said)) {
            _said = line;
            Debug.logInternal(line);
        }
    }

    private static String name(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath();
    }

    private static String positions(List<BlockPos> list) {
        StringBuilder sb = new StringBuilder();
        for (BlockPos p : list) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(p.toShortString());
        }
        return sb.toString();
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(Blocks.FURNACE);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return mod.getItemStorage().getItemCountInventoryOnly(_output) >= _count;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof HomeSmeltTask h && h._output == _output && Arrays.equals(h._materials, _materials) && h._count == _count
                && h._bed.equals(_bed);
    }

    @Override
    protected String toDebugString() {
        return "Smelting " + _count + " " + name(_output) + " at home";
    }
}
