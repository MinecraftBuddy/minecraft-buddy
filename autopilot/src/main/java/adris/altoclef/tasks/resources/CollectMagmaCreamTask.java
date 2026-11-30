package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.CraftInInventoryTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.container.BrewFireResistanceTask;
import adris.altoclef.tasks.container.PickupFromContainerTask;
import adris.altoclef.tasks.movement.DefaultGoToDimensionTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.trackers.storage.ContainerType;
import baritone.Baritone;
import baritone.api.utils.Dimension;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.helpers.ContainerSkip;
import adris.altoclef.util.helpers.CreamHome;
import adris.altoclef.util.helpers.StlHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public class CollectMagmaCreamTask extends ResourceTask {
    private final int _count;
    private final Task _deltas = new adris.altoclef.tasks.movement.SearchChunkForBlockTask(net.minecraft.world.level.block.Blocks.BASALT);
    // (Tuning cream_no_deltas_bare) the fortress's chunks, walked round as the rods task does: magma cubes spawn in a fortress too
    private final Task _fortress = adris.altoclef.tasks.movement.SearchChunkForBlockTask.exposed(net.minecraft.world.level.block.Blocks.NETHER_BRICKS);
    private boolean _fortressSaid;

    // (Tuning cream_no_deltas_bare, a fix of 29 Nov 2026, on) with no fire resistance on and none in the bag (a potion of it in
    // any form), the search for cubes walks the fortress's chunks, not the basalt deltas': the deltas are rims over the lava
    // sea, and two cream orders without the potion died there in a day, one knocked off an edge by a ghast's ball and one off
    // a rim by a cube jumping down at it, 42 blocks into the lava (realfort-drawa-mc2 run 57, realfort-drawa-mc1 run 27).
    // with fire resistance the deltas as before
    static boolean deltasBare(AltoClef mod) {
        if (adris.altoclef.util.helpers.Tuning.get("cream_no_deltas_bare", 0) <= 0) return false;
        var p = mod.getPlayer();
        if (p == null || adris.altoclef.util.helpers.FireRes.has(p)) return false;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (adris.altoclef.util.helpers.FireResTradeRules.form(inv.getItem(i)) != adris.altoclef.util.helpers.FireResTradeRules.Form.NONE) return false;
        }
        return true;
    }

    // the buddy's fork, Tuning brew_errand (CollectBlazeRodsTask.brewErrand): the brew errand's hunt, a cube at any height the
    // path reaches (the level rule off; the floor, lava, sea, drop and shore rules as they stand), and no walk to the basalt
    // deltas with none in reach (the errand gives up for no cube instead)
    private final boolean _errand;

    public CollectMagmaCreamTask(int count) {
        this(count, false);
    }

    public CollectMagmaCreamTask(int count, boolean errand) {
        super(Items.MAGMA_CREAM, count);
        _count = count;
        _errand = errand;
    }

    // a cube that drops cream (size 2 and up) in the hunt's range, passing the rods task's rules for the cream hunt; errand: at
    // any height, and not one the tracker gave up reaching nor one an errand hunt let go
    static java.util.function.Predicate<net.minecraft.world.entity.Entity> fit(AltoClef mod, boolean errand) {
        var us = mod.getPlayer();
        double range = adris.altoclef.util.helpers.Tuning.get("cream_range", CollectBlazeRodsTask.CREAM_RANGE);
        return e -> e instanceof MagmaCube c && c.isAlive() && c.getSize() > 1 && c.distanceTo(us) <= range
                && CollectBlazeRodsTask.creamCubeWhyNot(mod, c, errand) == null
                && (!errand || mod.getEntityTracker().isEntityReachable(c) && !LET_GO.contains(c.getId()) && wayTo(mod, c));
    }

    // (Tuning route_cube_way, route jar 8, the errand's hunt only: a hunt begins only with a walk from the buddy to a stand of the
    // cube, CubeWay; half of route jar 7's hunts were let go "out of reach (no way to it)". the verdict per cube is kept
    // WAY_TICKS, so the search runs at most once in that per cube)
    static final long WAY_TICKS = 40;
    private static final java.util.Map<Integer, long[]> WAY = new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<Integer, long[]> eldest) {
            return size() > 256;
        }
    };

    static boolean wayTo(AltoClef mod, MagmaCube cube) {
        if (!adris.altoclef.util.helpers.CubeWay.on() || mod.getClientBaritone().getPlayerContext() == null) return true;
        long now = mod.getWorld().getGameTime();
        long[] seen = WAY.get(cube.getId());
        if (seen != null && now >= seen[0] && now - seen[0] < WAY_TICKS) return seen[1] != 0;
        var us = mod.getPlayer();
        var cells = baritone.pathing.movement.CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        net.minecraft.core.BlockPos at = cube.blockPosition();
        boolean ok = adris.altoclef.util.helpers.CubeWay.way(cells, us.getBlockX(), net.minecraft.util.Mth.floor(us.getY() + 0.1251), us.getBlockZ(),
                at.getX(), at.getY(), at.getZ());
        WAY.put(cube.getId(), new long[]{now, ok ? 1 : 0});
        return ok;
    }

    // a cube to hunt in sight, or its cream on the ground within the hunt's range
    static boolean inSight(AltoClef mod, boolean errand) {
        var us = mod.getPlayer();
        double range = adris.altoclef.util.helpers.Tuning.get("cream_range", CollectBlazeRodsTask.CREAM_RANGE);
        return mod.getEntityTracker().getClosestEntity(us.position(), fit(mod, errand), MagmaCube.class).isPresent()
                || mod.getEntityTracker().getClosestItemDrop(us.position(), Items.MAGMA_CREAM).filter(d -> d.distanceTo(us) <= range).isPresent();
    }

    // ---- the held cube (Tuning route_errand, the errand's hunt only; route jar 2). the hunt asked the rules afresh every tick, and
    // a cube that jumps, or a line to it that a step changes, passed one tick and failed the next: the hunt and the fortress
    // search took the tick from each other about once a second for two minutes (34 times each way), the cube close and never
    // reached. a cube once picked is held till it is dead, out of reach (the tracker's ban, or HOLD_SLACK past the hunt's
    // range), by lava on the ground, or hunted RouteRules.CUBE_HOLD_S; then it is let go for good (LET_GO), never picked again
    static final double HOLD_SLACK = 16;
    // the cubes an errand hunt let go, by entity id (a new world's ids start over: bounded, the oldest dropped)
    static final java.util.Set<Integer> LET_GO = java.util.Collections.newSetFromMap(new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<Integer, Boolean> eldest) {
            return size() > 256;
        }
    });
    private MagmaCube _held;
    private long _heldAt;

    private static boolean holdOn() {
        return adris.altoclef.util.helpers.RouteRules.errandOn();
    }

    // the cube held, null with none (or with the hold off): one let go now says why, once
    MagmaCube held(AltoClef mod) {
        if (!_errand || !holdOn() || _held == null) return null;
        var us = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        if (now < _heldAt) _heldAt = now;
        String why = null;
        if (!_held.isAlive() || _held.isRemoved()) {
            // (Tuning route_cube_big: a big cube held that died begins its family's window, RouteRules.bigCubeDied)
            if (_held.getSize() > 2 && (_held.getHealth() <= 0 || _held.isDeadOrDying())
                    && adris.altoclef.util.helpers.RouteRules.cubeBigOn()) {
                adris.altoclef.util.helpers.RouteRules.bigCubeDied(_held.getX(), _held.getY(), _held.getZ(), now);
                adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT, "cream: the big cube at %s killed, its family hunted for %.0f s",
                        _held.blockPosition().toShortString(), adris.altoclef.util.helpers.RouteRules.FAMILY_S));
            }
            _held = null;
            return null;
        }
        double range = adris.altoclef.util.helpers.Tuning.get("cream_range", CollectBlazeRodsTask.CREAM_RANGE);
        double d = _held.distanceTo(us);
        if (!mod.getEntityTracker().isEntityReachable(_held)) why = "out of reach (no way to it)";
        else if (d > range + HOLD_SLACK) why = String.format(java.util.Locale.ROOT, "out of reach (%.0f blocks off)", d);
        else if (now - _heldAt > adris.altoclef.util.helpers.RouteRules.CUBE_HOLD_S * 20) why = "not killed in " + (int) adris.altoclef.util.helpers.RouteRules.CUBE_HOLD_S + " s";
        else if (_held.onGround()) {
            String no = CollectBlazeRodsTask.creamCubeWhyNot(mod, _held, true);
            if ("lava".equals(no) || "sea".equals(no)) why = "by " + no;
        }
        // (Tuning route_cube_alone, route jar 7: let go with the buddy's health down or a crowd by it, RouteRules.cubeLetGo)
        double alone = adris.altoclef.util.helpers.RouteRules.cubeAlone();
        if (why == null && alone > 0) {
            why = adris.altoclef.util.helpers.RouteRules.cubeLetGo(CollectBlazeRodsTask.cubesBy(mod, _held, alone), us.getHealth());
        }
        // (Tuning route_cube_foe: let go with a skeleton by the buddy or the cube, RouteRules.cubeFoeWhy)
        if (why == null) {
            why = CollectBlazeRodsTask.cubeFoeWhyNot(mod, _held);
        }
        if (why == null) return _held;
        LET_GO.add(_held.getId());
        adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT, "cream: the cube at %s let go, %s, after %.0f s",
                _held.blockPosition().toShortString(), why, (now - _heldAt) / 20.0));
        _held = null;
        return null;
    }

    // a cube held by this hunt, still to be killed
    boolean holding(AltoClef mod) {
        return held(mod) != null;
    }

    // ---- the cream at home (Tuning cream_order_home, a fix of 30 Nov 2026, on; the maintainer's rule: an order at a stocked
    // base takes what the base holds, or makes it there from its stock, before it goes out into the world). in the overworld,
    // before the walk to the nether: the slime balls and blaze powder the known containers hold (the base's chests the stocking
    // pass opened) are taken, as many as the creams still wanted that the bag and they make together (CreamHome.plan), by the
    // resource task's own container pickup, one item at a time from the nearest container that holds it; then the creams are
    // crafted in the bag's own grid by the craft that never collects. never a fetch of either (no slime hunt, no blaze rods):
    // what the bag and the containers lack leaves the nether's hunt as before. 13 of 27 cream orders died there, though a
    // player's base often holds the makings by the stack
    private Task _homeStep;
    private PickupFromContainerTask _homeTake;
    private CraftInInventoryTask _homeCraft;
    // the take under way: its item, its container, the bag's count of the item when it last rose, the step's ticks since
    private Item _homeItem;
    private BlockPos _homeFrom;
    private int _homeHad, _homeTakeTicks;
    // the step's ticks with a hostile near, and its ticks left before the containers are looked up again
    private int _homeDangerTicks, _homeCooldown;
    // a take stalled (CreamHome.TAKE_STALL_TICKS): the containers count for nothing for the rest of the order
    private boolean _homeTakesOver;

    // true: the step at home goes on, _homeStep its task (null: it waits this tick); false: nothing to do at home, the hunt as before
    private boolean atHome(AltoClef mod, int currentCream, int neededCream) {
        _homeStep = null;
        if (!CreamHome.on() || _errand || neededCream <= 0 || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return false;
        // a stack the take lifted onto the cursor goes into the bag by that take: a new take or the craft would find a stack not
        // its own there, and may throw it out for room
        Item cursor = StorageHelper.getItemStackInCursorSlot().getItem();
        if (_homeTake != null && (cursor == Items.SLIME_BALL || cursor == Items.BLAZE_POWDER)) {
            _homeStep = _homeTake;
            return true;
        }
        // (nothing to do is the common case, and the lookup walks every cached container: once a second then)
        if (_homeCooldown > 0) {
            _homeCooldown--;
            return false;
        }
        var bag = mod.getItemStorage();
        int ball = bag.getItemCount(Items.SLIME_BALL), powder = bag.getItemCount(Items.BLAZE_POWDER);
        List<ContainerCache> balls = homeContainers(mod, Items.SLIME_BALL), powders = homeContainers(mod, Items.BLAZE_POWDER);
        CreamHome.Plan plan = CreamHome.plan(neededCream, ball, powder, stored(balls, Items.SLIME_BALL), stored(powders, Items.BLAZE_POWDER));
        if (plan.none()) {
            _homeCooldown = 20;
            _homeDangerTicks = 0;
            _homeTake = null;
            _homeCraft = null;
            return false;
        }
        // (never with a hostile near, as the brew's craft: the defence chain fights meanwhile. at most CreamHome.DANGER_WAIT_TICKS)
        if (TradeGold.dangerNear(mod)) {
            if (CreamHome.dangerWaits(++_homeDangerTicks)) {
                setDebugState("The cream at home waits: danger near");
                return true;
            }
        } else {
            _homeDangerTicks = 0;
        }
        if (plan.takes()) {
            boolean isBall = plan.balls() > 0;
            Item item = isBall ? Items.SLIME_BALL : Items.BLAZE_POWDER;
            String what = isBall ? "slime balls" : "blaze powder";
            int have = isBall ? ball : powder, n = isBall ? plan.balls() : plan.powder();
            var me = mod.getPlayer().position();
            var nearest = (isBall ? balls : powders).stream().min(StlHelper.compareValues(c -> c.getBlockPos().distToCenterSqr(me)));
            if (nearest.isEmpty()) return false;
            BlockPos from = nearest.get().getBlockPos();
            if (item != _homeItem || !from.equals(_homeFrom)) {
                adris.altoclef.Debug.logInternal("cream: " + n + " " + what + " to take at home from the container at " + from.toShortString()
                        + " (cream_order_home)");
            }
            if (item != _homeItem || !from.equals(_homeFrom) || have != _homeHad) {
                _homeItem = item;
                _homeFrom = from;
                _homeHad = have;
                _homeTakeTicks = 0;
            } else if (CreamHome.takeStalled(++_homeTakeTicks)) {
                _homeTakesOver = true;
                _homeTake = null;
                adris.altoclef.Debug.logInternal("cream: the take of " + what + " from the container at " + from.toShortString()
                        + " brought nothing in two minutes, the cream crafted from the bag alone (cream_order_home)");
                return atHome(mod, currentCream, neededCream);
            }
            // (the pickup's click lifts a whole stack, so the bag may hold more than the creams take; the craft takes no more)
            PickupFromContainerTask take = new PickupFromContainerTask(from, new ItemTarget(item, have + n));
            if (_homeTake == null || !_homeTake.equals(take)) _homeTake = take;
            setDebugState("Taking " + what + " from the base for the cream");
            _homeStep = _homeTake;
            return true;
        }
        _homeTake = null;
        int target = currentCream + plan.craft();
        if (_homeCraft == null || _homeCraft.getRecipeTarget().getTargetCount() != target) {
            _homeCraft = creamCraft(target);
            adris.altoclef.Debug.logInternal("cream: " + plan.craft() + " to craft at home from the bag's slime balls and blaze powder (cream_order_home)");
        }
        setDebugState("Crafting magma cream at home");
        _homeStep = _homeCraft;
        return true;
    }

    // the craft that never collects (as the nether pick's): only what the bag holds goes in, and the inputs running out end it
    private static CraftInInventoryTask creamCraft(int target) {
        return new CraftInInventoryTask(new RecipeTarget(Items.MAGMA_CREAM, target, BrewFireResistanceTask.CREAM_FROM_BALL), false, true);
    }

    // the known containers of this dimension that hold the item, as the resource task's container step takes them: lootable,
    // within its reach of a chest, not one out of reach or given up on (container_given_up_skip); and never a brewing stand,
    // whose blaze powder is its fuel. none once the takes are over
    private List<ContainerCache> homeContainers(AltoClef mod, Item item) {
        if (_homeTakesOver || !mod.getItemStorage().hasAnyContainers()) return List.of();
        Dimension here = WorldHelper.getCurrentDimension();
        var me = mod.getPlayer().position();
        double range = Baritone.settings().altoResourceChestLocateRange.value;
        boolean skip = ContainerSkip.on();
        long now = mod.getWorld().getGameTime();
        return mod.getItemStorage().getContainersWithItem(item).stream()
                .filter(c -> c.getDimension() == here && c.getContainerType().lootable() && c.getContainerType() != ContainerType.BREWING)
                .filter(c -> c.getBlockPos().closerToCenterThan(me, range))
                .filter(c -> !skip || !ContainerSkip.skips(c.getBlockPos().asLong(), now, mod.getBlockTracker().unreachable(c.getBlockPos())))
                .toList();
    }

    private static int stored(List<ContainerCache> in, Item item) {
        int n = 0;
        for (ContainerCache c : in) n += c.getItemCount(item);
        return n;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        // (cream_order_home) back from an interruption: the containers looked up at once
        _homeCooldown = 0;
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        /*
         * If in nether:
         *      If magma cube located, hunt magma cube.
         *      If not enough potential blaze powder, hunt blazes.
         * If in overworld:
         *      If not enough potential slimes, hunt slimes
         *      Otherwise, go to nether.
         * If in end:
         *      Go to overworld lol
         */
        int currentCream = mod.getItemStorage().getItemCount(Items.MAGMA_CREAM);
        int neededCream = _count - currentCream;
        // (Tuning cream_order_home) in the overworld the cream is made at home first, from the bag and the base's chests
        if (atHome(mod, currentCream, neededCream)) return _homeStep;
        switch (WorldHelper.getCurrentDimension()) {
            case NETHER -> {
                // (the buddy's fork: a cube that drops cream (size 2 and up), in the hunt's range and passing the rods task's
                // rules for the cream hunt (level, floor, lava, the sea, a drop), never any cube anywhere: that chased cubes into
                // the lava. none about: the basalt deltas, where cubes live, rather than blaze powder, which went through the rods
                // task's brew back to the cream, round and round (steering 58, piece 1, 6 Nov 2026))
                var us = mod.getPlayer();
                double range = adris.altoclef.util.helpers.Tuning.get("cream_range", CollectBlazeRodsTask.CREAM_RANGE);
                java.util.function.Predicate<net.minecraft.world.entity.Entity> fit = fit(mod, _errand);
                // (Tuning route_errand: the cube held is the one hunted, picked once and kept, see held)
                if (_errand && holdOn()) {
                    MagmaCube held = held(mod);
                    if (held == null) {
                        held = (MagmaCube) mod.getEntityTracker().getClosestEntity(us.position(), fit, MagmaCube.class).orElse(null);
                        if (held != null) {
                            _held = held;
                            _heldAt = mod.getWorld().getGameTime();
                            adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT, "cream: hunting the cube at %s, %.0f blocks off, %+d in height",
                                    held.blockPosition().toShortString(), held.distanceTo(us), (int) Math.round(held.getY() - us.getY())));
                        }
                    }
                    if (held != null) {
                        MagmaCube target = held;
                        setDebugState("Killing the magma cube held");
                        // (Tuning route_cube_id: a kill task of the cube's own id, so the runner never keeps the last cube's
                        // task, whose rule matched only that cube, for the next one, RouteRules.cubeByIdOn)
                        if (adris.altoclef.util.helpers.RouteRules.cubeByIdOn()) {
                            return new KillAndLootTask(target, new ItemTarget(Items.MAGMA_CREAM, neededCream));
                        }
                        return new KillAndLootTask(MagmaCube.class, e -> e == target && e.isAlive(), new ItemTarget(Items.MAGMA_CREAM, neededCream));
                    }
                } else if (mod.getEntityTracker().getClosestEntity(us.position(), fit, MagmaCube.class).isPresent()) {
                    setDebugState("Killing Magma cube");
                    return new KillAndLootTask(MagmaCube.class, fit, new ItemTarget(Items.MAGMA_CREAM, neededCream));
                }
                if (mod.getEntityTracker().getClosestItemDrop(us.position(), Items.MAGMA_CREAM).filter(d -> d.distanceTo(us) <= range).isPresent()) {
                    setDebugState("Picking up the magma cream");
                    return new adris.altoclef.tasks.movement.PickupDroppedItemTask(new ItemTarget(Items.MAGMA_CREAM, neededCream), true);
                }
                if (_errand) {
                    setDebugState("No magma cube in reach");
                    return null;
                }
                if (deltasBare(mod)) {
                    if (!_fortressSaid) {
                        _fortressSaid = true;
                        adris.altoclef.Debug.logInternal("cream: no fire resistance on or in the bag, the cubes looked for in the fortress, not the basalt deltas (cream_no_deltas_bare)");
                    }
                    setDebugState("Looking for magma cubes: the fortress (no fire resistance)");
                    return _fortress;
                }
                setDebugState("Looking for magma cubes: the basalt deltas");
                return _deltas;
            }
            case OVERWORLD -> {
                // (the buddy's fork: straight to the nether, its cubes; no slime hunt first, which swam an ocean among drowned for
                // a quarter of an hour, m4cream-1 run 3. slime balls in the bag are no use without blaze powder anyway; with
                // both in the bag or the base's chests, cream_order_home crafted the cream above first)
                setDebugState("Going to the nether for magma cubes");
                return new DefaultGoToDimensionTask(Dimension.NETHER);
            }
            case END -> {
                setDebugState("Going to overworld, no magma cream materials exist here.");
                return new DefaultGoToDimensionTask(Dimension.OVERWORLD);
            }
        }

        setDebugState("INVALID DIMENSION??: " + WorldHelper.getCurrentDimension());
        return null;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectMagmaCreamTask t && t._errand == _errand;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + _count + " Magma cream.";
    }
}
