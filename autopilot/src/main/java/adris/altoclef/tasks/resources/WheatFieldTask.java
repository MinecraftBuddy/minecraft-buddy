package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.BotBehaviour;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.movement.DefaultGoToDimensionTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.BaseGuard;
import adris.altoclef.util.helpers.CropRules;
import adris.altoclef.util.helpers.WheatField;
import adris.altoclef.util.helpers.WheatField.Act;
import adris.altoclef.util.helpers.WheatField.Cell;
import adris.altoclef.util.helpers.WheatField.Site;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.utils.Dimension;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

// (Tuning wheat_field, off: test akker) the wheat field of an order with no ripe wheat and no hay about (WheatField has the
// rules and the order's state): seeds from grass, a hoe, the water, a site, the water in its middle, the rows tilled and
// sown, then the ripe wheat harvested and its cell sown again. CollectWheatTask runs it under its own level, which keeps the
// walk off the rows and the soil from breaks (WheatField.Order.keepsOff, noBreak); its count in the bag ends both
public class WheatFieldTask extends Task {

    private static final Item[] HOES = {Items.WOODEN_HOE, Items.STONE_HOE, Items.COPPER_HOE, Items.IRON_HOE, Items.GOLDEN_HOE,
            Items.DIAMOND_HOE, Items.NETHERITE_HOE};
    private static final Block[] GRASS = {Blocks.SHORT_GRASS, Blocks.TALL_GRASS};
    private static final List<int[]> LAYOUT = WheatField.layout();
    // a new look for a site this often while none is found (10 s)
    private static final long SEARCH_EVERY = 200;

    private final int _count;
    private BotBehaviour.State _level;
    private Task _hoeTask;
    private Task _waterTask;
    private TimeoutWanderTask _wander;
    private long _nextSearch = Long.MIN_VALUE;
    // the click under way and what it is, kept so the same click runs on (a new one each tick never gets its look in)
    private InteractWithBlockTask _click;
    private String _clickKey;
    // the work under way and for how many of this task's ticks; cells set aside until a game tick
    private String _workKey;
    private long _workTicks;
    private final long[] _skipUntil = new long[LAYOUT.size()];

    public WheatFieldTask(int count) {
        _count = count;
    }

    @Override
    protected void onStart(AltoClef mod) {
        _level = mod.getBehaviour().push();
        mod.getBehaviour().addProtectedItems(Items.WHEAT_SEEDS, Items.WATER_BUCKET, Items.BUCKET);
        mod.getBehaviour().addProtectedItems(HOES);
        _click = null;
        _clickKey = null;
        _workKey = null;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        WheatField.Order o = WheatField.ORDER;
        if (o.gaveUp() || mod.getWorld() == null || mod.getPlayer() == null) {
            setDebugState("Given up: the order ends");
            return null;
        }
        if (WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
            setDebugState("Back to the overworld for the field");
            return new DefaultGoToDimensionTask(Dimension.OVERWORLD);
        }
        long now = mod.getWorld().getGameTime();
        int seeds = mod.getItemStorage().getItemCount(Items.WHEAT_SEEDS);

        // 1: the seeds, from grass
        if (!o.seedsDone()) {
            WheatField.Seeds step = o.seeds(seeds, now);
            if (step == WheatField.Seeds.GIVE_UP) {
                return giveUp("no grass found: " + seeds + " seeds after " + o.since(now) / 1200 + " game minutes", now);
            }
            if (step == WheatField.Seeds.MORE) {
                setDebugState("Seeds from grass: " + seeds + " of " + o.seedTarget());
                return new MineAndCollectTask(new ItemTarget(Items.WHEAT_SEEDS, o.seedTarget()), GRASS, MiningRequirement.HAND);
            }
            o.seedsDone(true);
            Debug.logInternal("wheat field: seeds " + seeds);
        }

        // 2: a hoe, until the field is planted (after that only a trampled cell wants one, and it waits for none)
        boolean hoe = mod.getItemStorage().hasItem(HOES);
        if (!o.planted() && !hoe) {
            if (o.hoeOut(now)) return giveUp("no hoe in " + WheatField.HOE_TICKS / 1200 + " game minutes", now);
            if (_hoeTask == null) {
                String make = WheatField.hoeToMake(mod.getItemStorage().getItemCount(Items.IRON_INGOT));
                Debug.logInternal("wheat field: a hoe, " + make);
                _hoeTask = TaskCatalogue.getItemTask(make, 1);
            }
            setDebugState("A hoe for the field");
            return _hoeTask;
        }

        // 3 and 4: the water and the site
        boolean waterBucket = mod.getItemStorage().hasItem(Items.WATER_BUCKET);
        if (o.site() == null) {
            WheatField.Water water = WheatField.water(waterBucket, mod.getItemStorage().hasItem(Items.BUCKET),
                    mod.getItemStorage().getItemCount(Items.IRON_INGOT), stored(mod), o.fetchFailed());
            if (water == WheatField.Water.FETCH) {
                if (!o.waterOut(now)) {
                    setDebugState("A water bucket for the field");
                    return waterTask();
                }
                o.fetchFailed(true);
                Debug.logInternal("wheat field: no water bucket in " + WheatField.WATER_TICKS / 1200
                        + " game minutes, a water source at the site instead");
            }
            boolean dig = water == WheatField.Water.BUCKET;
            if (o.siteOut(now)) {
                return giveUp("no site: no flat, open 9x9 of dirt or grass under the sky " + (dig ? "" : "round a water source ")
                        + "within " + WheatField.SITE_WIDE + " blocks", now);
            }
            if (_nextSearch == Long.MIN_VALUE || now >= _nextSearch) {
                _nextSearch = now + SEARCH_EVERY;
                Site s = findSite(mod, o, dig, WheatField.need(seeds, dig));
                if (s != null) {
                    o.site(s, now);
                    Debug.logInternal("wheat field: site at " + s.x() + " " + s.y() + " " + s.z() + ", " + s.cells()
                            + " row cells of dirt or grass, " + (dig ? "water from the bag's bucket" : "a water source there"));
                }
            }
            if (o.site() == null) {
                setDebugState("Looking for a site for the field");
                if (_wander == null) _wander = new TimeoutWanderTask(32);
                return _wander;
            }
        }
        Site site = o.site();
        ClientLevel level = mod.getWorld();
        BlockPos water = new BlockPos(site.x(), site.y(), site.z());
        BlockPos stand = water.offset(-1, 1, 0);
        Vec3 feet = mod.getPlayer().position();
        // a site not reached or not watered in time: another one, or the field is given up
        if (o.buildOut(now)) {
            String line = "the site at " + water.toShortString() + " not watered in " + WheatField.BUILD_TICKS / 1200 + " game minutes";
            if (o.dropped() >= WheatField.SITE_DROPS) return giveUp(line, now);
            o.dropSite();
            Debug.logInternal("wheat field: " + line + ", another site");
            _nextSearch = Long.MIN_VALUE;
            return null;
        }

        if (!level.isLoaded(water) || feet.distanceTo(Vec3.atBottomCenterOf(stand)) > 16) {
            setDebugState("To the field");
            return new GetToBlockTask(stand);
        }

        // 5: the water in the middle
        if (!o.watered()) {
            BlockState mid = level.getBlockState(water);
            if (waterSource(mid)) {
                o.watered(now);
                Debug.logInternal("wheat field: water in at " + water.toShortString());
            } else if (!site.dig()) {
                return giveUp("the water source at the site is gone", now);
            } else {
                // from the way beside the water's cell, never from on top of it (it is kept off): the dig and the pour
                if (!mod.getPlayer().blockPosition().equals(stand)) {
                    setDebugState("To the field's water");
                    return new GetToBlockTask(stand);
                }
                BlockState over = level.getBlockState(water.above());
                if (!over.isAir()) {
                    setDebugState("Clearing over the field's water");
                    return new DestroyBlockTask(water.above());
                }
                if (!mid.isAir() && mid.getFluidState().isEmpty()) {
                    setDebugState("Digging the field's water hole");
                    return new DestroyBlockTask(water);
                }
                if (!waterBucket) {
                    if (o.waterOut(now)) return giveUp("no water bucket for the field's water", now);
                    setDebugState("A water bucket for the field");
                    return waterTask();
                }
                setDebugState("Pouring the field's water");
                return click("pour", new ItemTarget(Items.WATER_BUCKET, 1), water.below(), p -> new GoalBlock(stand));
            }
        }

        // 6 and 7: the rows tilled and sown, then the ripe wheat harvested and sown again
        Cell[] cells = new Cell[LAYOUT.size()];
        double[] dist = new double[LAYOUT.size()];
        for (int i = 0; i < cells.length; i++) {
            BlockPos soil = water.offset(LAYOUT.get(i)[0], 0, LAYOUT.get(i)[1]);
            cells[i] = now < _skipUntil[i] ? Cell.LOST : cell(level, soil);
            dist[i] = Vec3.atCenterOf(soil.above()).distanceToSqr(feet);
        }
        int wheat = mod.getItemStorage().getItemCount(Items.WHEAT);
        if (o.planted()) {
            if (o.wheat(wheat, now)) Debug.logInternal("wheat field: harvest " + wheat + " of " + _count);
            String why = o.noRise(now, wheat, _count);
            if (why != null) return giveUp(why, now);
        }
        int pick = WheatField.pick(cells, dist, seeds, hoe);
        if (!o.planted() && (pick < 0 || o.plantOut(now))) {
            int sown = 0;
            for (Cell c : cells) {
                if (c == Cell.GROWING || c == Cell.RIPE) sown++;
            }
            if (sown == 0) return giveUp("nothing planted: " + seeds + " seeds in the bag", now);
            o.planted(wheat, now);
            Debug.logInternal("wheat field: planted " + sown);
        }
        if (pick < 0) {
            _workKey = null;
            if (mod.getPlayer().blockPosition().distManhattan(stand) > 2) {
                setDebugState("To the field's side");
                return new GetToBlockTask(stand);
            }
            setDebugState("Waiting for the wheat to grow");
            return null;
        }
        Act act = WheatField.actAt(cells, pick, seeds, hoe);
        BlockPos soil = water.offset(LAYOUT.get(pick)[0], 0, LAYOUT.get(pick)[1]);
        String key = act + " " + soil.toShortString();
        if (key.equals(_workKey)) {
            if (++_workTicks >= WheatField.STUCK_TICKS) {
                _skipUntil[pick] = now + WheatField.SKIP_TICKS;
                Debug.logInternal("wheat field: " + key + " did not land in " + WheatField.STUCK_TICKS / 20 + " s, the cell set aside for "
                        + WheatField.SKIP_TICKS / 1200 + " game minutes");
                _workKey = null;
                return null;
            }
        } else {
            _workKey = key;
            _workTicks = 0;
        }
        return switch (act) {
            case HARVEST -> {
                setDebugState("Harvesting the field");
                yield new DestroyBlockTask(soil.above());
            }
            case CLEAR -> {
                setDebugState("Clearing a row cell");
                yield new DestroyBlockTask(soil.above());
            }
            case TILL -> {
                setDebugState("Tilling the field");
                yield click("till", new ItemTarget(HOES, 1), soil, p -> new GoalNear(p.above(), 2));
            }
            case PLANT -> {
                setDebugState("Sowing the field");
                yield click("plant", new ItemTarget(Items.WHEAT_SEEDS, 1), soil, p -> new GoalNear(p.above(), 2));
            }
            case NONE -> null;
        };
    }

    private Task giveUp(String why, long now) {
        if (WheatField.ORDER.giveUp(why, now)) Debug.logInternal("wheat field: given up: " + why);
        setDebugState("Given up: " + why);
        return null;
    }

    private Task waterTask() {
        if (_waterTask == null) _waterTask = TaskCatalogue.getItemTask("water_bucket", 1);
        return _waterTask;
    }

    // a known container (the base's chests the stocking pass opened) holds a water bucket or a bucket
    private static boolean stored(AltoClef mod) {
        return mod.getItemStorage().hasAnyContainers() && !mod.getItemStorage().getContainersWithItem(Items.WATER_BUCKET, Items.BUCKET).isEmpty();
    }

    // the same click on the same cell runs on: a click task made anew each tick starts its look over and never clicks
    private Task click(String what, ItemTarget use, BlockPos target, java.util.function.Function<BlockPos, baritone.api.pathing.goals.Goal> goal) {
        String key = what + " " + target.toShortString();
        if (_click == null || !key.equals(_clickKey)) {
            _clickKey = key;
            _click = new InteractWithBlockTask(use, Direction.UP, target, false).walkTo(goal);
        }
        return _click;
    }

    private static boolean waterSource(BlockState state) {
        return state.is(Blocks.WATER) && state.getFluidState().isSource();
    }

    private static boolean soil(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT);
    }

    // a plant over a soil cell that comes off by hand and lets the hoe at it: short grass, a flower, a snow layer
    private static boolean plant(BlockState state) {
        return state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    // one row cell as the world has it now (soil: the cell's soil block; the crop stands over it)
    private static Cell cell(ClientLevel level, BlockPos soil) {
        BlockState under = level.getBlockState(soil);
        BlockState over = level.getBlockState(soil.above());
        if (over.is(Blocks.WHEAT)) return CropRules.ripe(over) ? Cell.RIPE : Cell.GROWING;
        if (under.is(Blocks.FARMLAND)) return over.isAir() ? Cell.FARMLAND : Cell.LOST;
        if (soil(under)) {
            if (over.isAir()) return Cell.SOIL;
            return plant(over) ? Cell.COVERED : Cell.LOST;
        }
        return Cell.LOST;
    }

    // the nearest site round the buddy: within SITE_NEAR first, then within SITE_WIDE; each looked at once more in the world
    // (the floor under a dug water, the sky over the water), and none by a site dropped before
    private WheatField.Site findSite(AltoClef mod, WheatField.Order o, boolean dig, int need) {
        ClientLevel level = mod.getWorld();
        BlockPos at = mod.getPlayer().blockPosition();
        BaseGuard.Box keep = BaseGuard.box();
        Columns cols = new Columns(level, at.getX(), at.getZ(), WheatField.SITE_WIDE + WheatField.HALF + 1);
        for (int radius : new int[]{WheatField.SITE_NEAR, WheatField.SITE_WIDE}) {
            for (Site s : WheatField.sites(cols, at.getX(), at.getZ(), radius, keep, dig, need, 512)) {
                BlockPos w = new BlockPos(s.x(), s.y(), s.z());
                if (o.refused(s.x(), s.z()) || !level.canSeeSky(w.above())) continue;
                if (dig) {
                    BlockState floor = level.getBlockState(w.below());
                    if (!floor.isFaceSturdy(level, w.below(), Direction.UP) || !floor.getFluidState().isEmpty()) continue;
                }
                return s;
            }
        }
        return null;
    }

    // the columns round a spot, read once: the top block that blocks motion (a fluid included) and what it is to the field
    private static final class Columns implements WheatField.Columns {
        private final int _x0, _z0, _size;
        private final byte[] _kind;
        private final int[] _top;

        Columns(ClientLevel level, int cx, int cz, int span) {
            _x0 = cx - span;
            _z0 = cz - span;
            _size = 2 * span + 1;
            _kind = new byte[_size * _size];
            _top = new int[_size * _size];
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int i = 0; i < _size; i++) {
                for (int j = 0; j < _size; j++) {
                    int x = _x0 + i, z = _z0 + j;
                    p.set(x, level.getMinY(), z);
                    if (!level.isLoaded(p)) continue;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                    _top[i * _size + j] = y;
                    _kind[i * _size + j] = kind(level, p, x, y, z);
                }
            }
        }

        private static byte kind(ClientLevel level, BlockPos.MutableBlockPos p, int x, int y, int z) {
            p.set(x, y + 1, z);
            if (!open(level.getBlockState(p))) return WheatField.NONE;
            p.set(x, y + 2, z);
            if (!open(level.getBlockState(p))) return WheatField.NONE;
            p.set(x, y, z);
            BlockState top = level.getBlockState(p);
            if (waterSource(top)) return WheatField.WATER;
            if (soil(top)) return WheatField.SOIL;
            if (top.getFluidState().isEmpty() && top.isFaceSturdy(level, p, Direction.UP)) return WheatField.FIRM;
            return WheatField.NONE;
        }

        private static boolean open(BlockState state) {
            return state.isAir() || plant(state);
        }

        private int index(int x, int z) {
            int i = x - _x0, j = z - _z0;
            if (i < 0 || j < 0 || i >= _size || j >= _size) return -1;
            return i * _size + j;
        }

        @Override
        public byte kind(int x, int z) {
            int k = index(x, z);
            return k < 0 ? WheatField.NONE : _kind[k];
        }

        @Override
        public int top(int x, int z) {
            int k = index(x, z);
            return k < 0 ? Integer.MIN_VALUE : _top[k];
        }
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        // only its own level, never one somebody pushed above it
        if (_level != null && mod.getBehaviour().contains(_level)) {
            if (mod.getBehaviour().isTop(_level)) {
                mod.getBehaviour().pop();
            } else {
                mod.getBehaviour().remove(_level);
            }
        }
        _level = null;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof WheatFieldTask w && w._count == _count;
    }

    @Override
    protected String toDebugString() {
        return "Wheat field for " + _count + " wheat";
    }
}
