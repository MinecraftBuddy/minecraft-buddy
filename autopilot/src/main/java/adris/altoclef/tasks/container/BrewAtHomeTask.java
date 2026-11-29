package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.resources.CollectBucketLiquidTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.HomeBrew;
import adris.altoclef.util.helpers.PotionHelper;
import adris.altoclef.util.helpers.StorageHelper;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

/**
 * The brew at home of an order from a stocked base (Tuning base_brew_home, HomeBrew): fire resistance brewed at the base's
 * own stand before the order sets out, from the makings the stocking pass took. First the bottles: the bag's water bottles,
 * else its glass bottles filled at a water source near the bed, else at the bag's bucket of water poured where its flow
 * washes nothing away (HomeBrew.flow) and scooped back into the bucket once the bottles are full. Then one round of the stand
 * (BrewFireResistanceTask held to that stand, from the bag alone), long with a redstone; with no magma cream in the bag
 * but a slime ball (base_cream_home), the cream crafted from it when the stand asks for it. Ends brewed, or given up with why:
 * the stand gone or in use, the makings short, no water, two minutes with nothing changed. The order then goes on as without
 * it: the route trades or brews on the way.
 */
public class BrewAtHomeTask extends Task {

    // the fill of the glass bottles goes no farther from the bed than this (a fill that finds no source near walks off to look)
    private static final double WATER_WALK = 24;
    // the scoop of the bucket's water gets this long (game ticks) before the water is left where it was poured
    private static final long SCOOP_TICKS = 60 * 20;
    // the cells around the buddy looked at for the pour, sideways
    private static final int POUR_REACH = 3;

    private final BlockPos _bed, _stand;
    private int _count;

    private long _progressAt;
    private String _progressKey = "";
    private int _fireAtStart = -1;

    // how the bottles came: "bag" (water bottles packed), "source" (filled at water near the bed), "bucket" (filled at the
    // bucket's water); why the water step ended short, null when it did not
    private String _water = "bag";
    private String _waterWhy;
    private boolean _waterDone;
    private boolean _sourceLooked;
    private BlockPos _source;
    private BlockPos _pourAt, _poured;
    private boolean _waterLeft, _scoopDone;
    private long _scoopFrom = -1;

    private Task _fill, _pour, _scoop;
    private int _fillTarget;
    private BrewFireResistanceTask _brew;

    private String _why;
    private boolean _done;
    private int _brewed;

    public BrewAtHomeTask(BlockPos bed, BlockPos stand, int count) {
        _bed = bed.immutable();
        _stand = stand.immutable();
        _count = count;
    }

    @Override
    protected void onStart(AltoClef mod) {
        // the makings are never thrown for room or built with meanwhile
        mod.getBehaviour().push();
        // (and the slime ball a cream is crafted from at home, base_cream_home)
        mod.getBehaviour().addProtectedItems(Items.GLASS_BOTTLE, Items.POTION, Items.NETHER_WART, Items.MAGMA_CREAM, Items.BLAZE_POWDER,
                Items.REDSTONE, Items.WATER_BUCKET, Items.BUCKET, Items.SLIME_BALL);
        if (_fireAtStart < 0) _fireAtStart = BrewFireResistanceTask.fireRes(mod);
        // (back from a fight or a meal: the time away is no stall)
        _progressAt = mod.getWorld().getGameTime();
    }

    @Override
    protected Task onTick(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        String key = progressKey(mod);
        if (!key.equals(_progressKey)) {
            _progressKey = key;
            _progressAt = now;
        }
        if (_why == null && !_done) {
            if (mod.getChunkTracker().isChunkLoaded(_stand) && !mod.getWorld().getBlockState(_stand).is(Blocks.BREWING_STAND)) {
                giveUp("the stand is gone");
            } else if (now - _progressAt > HomeBrew.STALL_TICKS) {
                giveUp("no progress in two minutes");
            }
        }
        // the bottles: water bottles for the round, from the glass ones where there is water
        if (_why == null && !_waterDone) {
            Task w = water(mod);
            if (w != null) return w;
        }
        // the bucket's water back into the bucket before anything else, a given up brew too: it would stay a source in the base
        if (_poured != null && !_scoopDone) {
            Task s = scoop(mod, now);
            if (s != null) return s;
        }
        if (_why != null || _done) return null;
        // one round of the stand
        if (_brew == null) {
            int bases = bases(mod);
            if (bases <= 0) {
                giveUp(_waterWhy != null ? _waterWhy : "no water bottles");
                return null;
            }
            _count = Math.min(_count, bases);
            _brew = new BrewFireResistanceTask(_count, _stand);
            Debug.logInternal("brew at home: " + _count + " bottles (" + _water + ") at the stand at " + _stand.toShortString());
        }
        if (_brew.isFinished(mod)) {
            _brewed = Math.max(0, BrewFireResistanceTask.fireRes(mod) - _fireAtStart);
            if (_brewed == 0) {
                giveUp(_brew.shortOf() != null ? _brew.shortOf() : "nothing brewed");
            } else {
                _done = true;
                Debug.logInternal("brew at home: done, " + _brewed + " fire resistance brewed");
            }
            return null;
        }
        setDebugState("Brewing fire resistance at home");
        return _brew;
    }

    // the water step: as many water (or awkward) bottles as the round brews, the glass ones filled where water is to be had;
    // null once it is over
    private Task water(AltoClef mod) {
        int bases = bases(mod);
        int glass = mod.getItemStorage().getItemCount(Items.GLASS_BOTTLE);
        if (bases >= _count || glass <= 0) {
            _waterDone = true;
            return null;
        }
        if (_fill != null && mod.getPlayer().position().distanceTo(Vec3.atCenterOf(_bed)) > WATER_WALK) {
            waterShort("the fill went more than " + (int) WATER_WALK + " blocks from the bed");
            return null;
        }
        if (!_sourceLooked) {
            _sourceLooked = true;
            _source = waterNear(mod.getWorld(), _bed, HomeBrew.STAND_NEAR);
            if (_source != null) _water = "source";
        }
        if (_source == null && _poured == null) {
            Task pour = pour(mod);
            if (pour != null || _waterDone) return pour;
        }
        int target = PotionHelper.count(mod, Potions.WATER) + Math.min(_count - bases, glass);
        if (_fill == null || _fillTarget != target) {
            _fillTarget = target;
            _fill = new CollectBucketLiquidTask.CollectWaterBottleTask(target);
        }
        setDebugState("Filling the glass bottles");
        return _fill;
    }

    // the bag's bucket of water poured for the bottles; null once it stands there (_poured) or there is no pour (_waterDone)
    private Task pour(AltoClef mod) {
        boolean full = mod.getItemStorage().hasItem(Items.WATER_BUCKET);
        if (_pourAt == null) {
            if (!full) {
                waterShort("no water near");
                return null;
            }
            _pourAt = pourSpot(mod);
            if (_pourAt == null) {
                waterShort("no place for the bucket's water");
                return null;
            }
            Debug.logInternal("brew at home: the bucket's water goes at " + _pourAt.toShortString());
        }
        if (isWater(mod, _pourAt)) {
            _poured = _pourAt;
            _water = "bucket";
            return null;
        }
        if (!full) {
            // poured, but not where it was aimed: the source beside it, if any, is the one to fill at and scoop back
            for (BlockPos c : BlockPos.betweenClosed(_pourAt.offset(-1, -1, -1), _pourAt.offset(1, 1, 1))) {
                if (isWater(mod, c)) {
                    _poured = c.immutable();
                    _water = "bucket";
                    return null;
                }
            }
            waterShort("the bucket's water did not land");
            return null;
        }
        // (the click is aimed at the floor's top, not at a fluid in between)
        mod.getBehaviour().setRayTracingFluidHandling(ClipContext.Fluid.NONE);
        if (_pour == null) _pour = new InteractWithBlockTask(new ItemTarget(Items.WATER_BUCKET, 1), Direction.UP, _pourAt.below(), false);
        setDebugState("Pouring the bucket's water for the bottles");
        return _pour;
    }

    // the poured water back into the bucket, for SCOOP_TICKS at most; null once it is back or left
    private Task scoop(AltoClef mod, long now) {
        if (!isWater(mod, _poured)) {
            _scoopDone = true;
            Debug.logInternal("brew at home: the bucket's water is back in the bucket");
            return null;
        }
        // (a scoop whose count was met with the water still there got its bucket elsewhere, a chest of the base: not asked again)
        if (!mod.getItemStorage().hasItem(Items.BUCKET) || (_scoopFrom >= 0 && now - _scoopFrom > SCOOP_TICKS)
                || _scoop != null && _scoop.isFinished(mod)) {
            _scoopDone = true;
            _waterLeft = true;
            Debug.logInternal("brew at home: the bucket's water left at " + _poured.toShortString());
            return null;
        }
        if (_scoopFrom < 0) _scoopFrom = now;
        if (_scoop == null) _scoop = TaskCatalogue.getItemTask("water_bucket", mod.getItemStorage().getItemCount(Items.WATER_BUCKET) + 1);
        setDebugState("Scooping the bucket's water back");
        return _scoop;
    }

    private void waterShort(String why) {
        _waterWhy = why;
        _waterDone = true;
        Debug.logInternal("brew at home: the bottles stay short, " + why);
    }

    private void giveUp(String why) {
        _why = why;
        Debug.logInternal("brew at home: given up, " + why);
        // bottles left in its stand are not walked back for later in the order
        BrewFireResistanceTask.forgetAt(_stand);
    }

    // the cell for the bucket's water: within POUR_REACH of the buddy sideways and a step up or down, within STAND_NEAR of the
    // bed, not the buddy's own cells, and of those the one whose flow reaches the fewest cells and washes nothing away
    private BlockPos pourSpot(AltoClef mod) {
        Map<Long, HomeBrew.Cell> seen = new HashMap<>();
        HomeBrew.Cells cells = (x, y, z) -> seen.computeIfAbsent(BlockPos.asLong(x, y, z), k -> cell(mod, BlockPos.of(k)));
        BlockPos me = mod.getPlayer().blockPosition();
        BlockPos best = null;
        int bestN = Integer.MAX_VALUE;
        double bestD = Double.MAX_VALUE;
        for (int dx = -POUR_REACH; dx <= POUR_REACH; dx++) {
            for (int dz = -POUR_REACH; dz <= POUR_REACH; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx == 0 && dz == 0 && dy >= 0) continue;
                    BlockPos c = me.offset(dx, dy, dz);
                    if (c.distSqr(_bed) > (double) HomeBrew.STAND_NEAR * HomeBrew.STAND_NEAR) continue;
                    int n = HomeBrew.flow(cells, c.getX(), c.getY(), c.getZ());
                    if (n <= 0) continue;
                    double d = c.distSqr(me);
                    if (n < bestN || n == bestN && d < bestD) {
                        best = c;
                        bestN = n;
                        bestD = d;
                    }
                }
            }
        }
        if (best != null) Debug.logInternal("brew at home: the bucket's water may reach " + bestN + " cells from " + best.toShortString());
        return best;
    }

    // what a cell is to water flowing into it (HomeBrew.Cell): the game lets water into air and into what it washes away (the
    // block tag), and nowhere else that is not water already
    private static HomeBrew.Cell cell(AltoClef mod, BlockPos p) {
        if (!mod.getChunkTracker().isChunkLoaded(p)) return HomeBrew.Cell.UNKNOWN;
        BlockState s = mod.getWorld().getBlockState(p);
        if (s.getFluidState().is(FluidTags.LAVA)) return HomeBrew.Cell.HARM;
        if (s.is(Blocks.WATER)) return HomeBrew.Cell.WATER;
        if (s.isAir()) return HomeBrew.Cell.OPEN;
        if (s.is(BlockTags.WASHED_AWAY_BY_FLUIDS)) return s.canBeReplaced() ? HomeBrew.Cell.OPEN : HomeBrew.Cell.HARM;
        return HomeBrew.Cell.STOP;
    }

    private static boolean isWater(AltoClef mod, BlockPos p) {
        BlockState s = mod.getWorld().getBlockState(p);
        return s.is(Blocks.WATER) && s.getFluidState().isSourceOfType(Fluids.WATER);
    }

    // water and awkward bottles in the bag: what a round brews fire resistance of
    private static int bases(AltoClef mod) {
        return BrewFireResistanceTask.bases(mod);
    }

    private String progressKey(AltoClef mod) {
        var bag = mod.getItemStorage();
        return PotionHelper.count(mod, Potions.WATER) + "," + PotionHelper.count(mod, Potions.AWKWARD) + "," + BrewFireResistanceTask.fireRes(mod)
                + "," + bag.getItemCount(Items.GLASS_BOTTLE) + "," + bag.getItemCount(Items.NETHER_WART) + "," + bag.getItemCount(Items.MAGMA_CREAM)
                + "," + bag.getItemCount(Items.BLAZE_POWDER) + "," + bag.getItemCount(Items.REDSTONE) + "," + bag.getItemCount(Items.WATER_BUCKET)
                + "," + bag.getItemCount(Items.SLIME_BALL)
                + "," + (_poured != null) + "," + _scoopDone + "," + _waterDone + "," + BrewFireResistanceTask.standStage();
    }

    /** A water source within radius of the bed, the nearest to it; null for none. */
    public static BlockPos waterNear(Level level, BlockPos bed, int radius) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    double d = dx * dx + dy * dy + dz * dz;
                    if (d > radius * radius || d >= bestD) continue;
                    m.set(bed.getX() + dx, bed.getY() + dy, bed.getZ() + dz);
                    if (!level.isLoaded(m)) continue;
                    BlockState s = level.getBlockState(m);
                    if (!s.is(Blocks.WATER) || !s.getFluidState().isSourceOfType(Fluids.WATER)) continue;
                    best = m.immutable();
                    bestD = d;
                }
            }
        }
        return best;
    }

    /** The brewing stand within radius of the bed, the nearest to it; null for none. */
    public static BlockPos standNear(Level level, BlockPos bed, int radius) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int cx = (bed.getX() - radius) >> 4; cx <= (bed.getX() + radius) >> 4; cx++) {
            for (int cz = (bed.getZ() - radius) >> 4; cz <= (bed.getZ() + radius) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (!(be instanceof BrewingStandBlockEntity)) continue;
                    BlockPos q = be.getBlockPos();
                    double d = Vec3.atCenterOf(q).distanceTo(Vec3.atCenterOf(bed));
                    if (d <= radius && d < bestD) {
                        best = q.immutable();
                        bestD = d;
                    }
                }
            }
        }
        return best;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        var p = mod.getPlayer();
        if (p != null && p.containerMenu instanceof BrewingStandMenu) StorageHelper.closeScreen();
        mod.getBehaviour().pop();
        // stopped for good short of the end (the order's time for it ran out): bottles left in the stand are not walked back for.
        // a pause for a fight or a meal keeps them
        if (!isInterrupting() && !_done) BrewFireResistanceTask.forgetAt(_stand);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _done || _why != null && (_poured == null || _scoopDone);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof BrewAtHomeTask t && t._bed.equals(_bed) && t._stand.equals(_stand);
    }

    @Override
    protected String toDebugString() {
        return "Brewing fire resistance at the base's stand at " + _stand.toShortString();
    }

    @Override
    protected String toHudString() {
        return "Brewing at home";
    }

    /** The fire resistance potions brewed (0 before the end and for a brew given up). */
    public int brewed() {
        return _brewed;
    }

    /** Why the brew was given up, null for none (yet). */
    public String why() {
        return _why;
    }

    /** How the round's bottles came: "bag", "source" or "bucket". */
    public String water() {
        return _water;
    }

    /** The bucket's water was not scooped back and stands where it was poured. */
    public boolean waterLeft() {
        return _waterLeft;
    }

    /** The bottles the round was for. */
    public int count() {
        return _count;
    }
}
