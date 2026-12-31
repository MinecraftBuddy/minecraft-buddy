package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.CraftInInventoryTask;
import adris.altoclef.tasks.resources.GetBuildingMaterialsTask;
import adris.altoclef.tasks.speedrun.gamer.tasks.NetherRestock;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.CraftingRecipe;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.helpers.BaseGuard;
import adris.altoclef.util.helpers.HomeShore;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.PlacedByUs;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.SurfaceWant;
import adris.altoclef.util.helpers.Tuning;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.altoclef.AltoClefSettings;
import baritone.api.pathing.goals.Goal;
import baritone.api.utils.Dimension;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.Locale;
import java.util.function.BooleanSupplier;

// (Tuning home_climb_blocks, a fix of 17 Dec 2026, on) the walk home to the base's bed (Alto.baseHome), with the blocks for a
// climb fetched when it stalls for want of them. a base on a height, 50 to 65 blocks above the ground round it, or an order's own
// shaft under it, is climbed by a pillar, a block a step. the kit holds 16, nothing on the way home counted them, and the
// pillar ended in the air with an empty bag: "couldn't get more than 0.0 blocks", the wander, which dug the pillar down again
// and climbed the same height on the same blocks, ten times in thirteen minutes. so a walk that gets nowhere below the bed, or
// that ran out of blocks there and comes no nearer, with fewer to spare than the climb left may take (HomeClimb) gets those
// first, then walks on. a way that can be walked never asks
public class HomeWalkTask extends Task {
    private final BlockPos _bed;
    private GetWithinRangeOfBlockTask _walk;
    private boolean _stalled;
    private Task _gather;
    private int _gathers;
    // the gathers the count of the one under way allows for (HomeClimb.MORE), and whether the walk goes up beside the base
    private int _more;
    private boolean _beside;
    private int _ticks;
    // the most blocks the gather under way had to spare, and the ticks since it got more
    private int _most;
    private int _noMore;
    // the walk's last block was placed: when, and how far from the bed. MIN_VALUE while it has some, or got nearer since
    private long _emptyAt = Long.MIN_VALUE;
    private double _emptyDist;
    private int _lastSpare;
    // (Tuning home_under_base) the time under the base that brought the walk no nearer
    private final HomeClimb.Under _under = new HomeClimb.Under();
    // the last game tick a walk home gathered in: the order's clock of a way that gets no nearer waits for it (gathering)
    private static volatile long gatheredAt = Long.MIN_VALUE;
    // the last game tick a walk home went up beside the base in (beside)
    private static volatile long besideAt = Long.MIN_VALUE;
    // the last game tick a walk home climbed to the open sky in (climbing)
    private static volatile long climbedAt = Long.MIN_VALUE;
    // the last game tick a walk home ran in (woodClimbs)
    private static volatile long walkedAt = Long.MIN_VALUE;
    // (home_climb_wood) the ticks this walk spent cutting logs, and whether it gave cutting up
    private int _cutTicks;
    // (home_surface_first) the climb to the open sky under way before the walk, and whether the surface would hold the buddy
    // now (a night it digs in for, up there but not in the deep)
    private SurfaceClimbTask _up;
    private final BooleanSupplier _surfaceHolds;
    private boolean _upNoSaid;
    private boolean _noCut;
    private Task _cut;
    // (home_climb_shore) the leg to land under way when the sea is over the cave, its ticks, and the places gone to
    private Task _shore;
    private int _shoreTicks;
    // (home_trail_back) the walk back up the way the buddy came down, before any such leg; once a walk home
    private TrailBackTask _trail;
    private long _trailSince;
    private boolean _trailTried;
    // (home_trail_again) how often that way was given up on the walk for a warden ahead
    private int _trailWardens;
    // (home_trail_dry) where the walk beside the base last stalled with no water over it, null before the first
    private int[] _dryStall;
    // the stalls in that place so far
    private int _dryTimes;
    private boolean _trailDry;
    // (home_trail_first) asked at the walk's first tick in the overworld; whether the way back up under way is that one
    private boolean _firstAsked;
    private boolean _trailFirst;
    private final java.util.List<int[]> _shores = new java.util.ArrayList<>();

    public HomeWalkTask(BlockPos bed) {
        this(bed, () -> false);
    }

    public HomeWalkTask(BlockPos bed, BooleanSupplier surfaceHolds) {
        _bed = bed;
        _surfaceHolds = surfaceHolds;
        _walk = walk(null);
    }

    // the walk to the bed, with the guard's box of the base up beside it (HomeClimbGoal), without one as any walk
    private GetWithinRangeOfBlockTask walk(BaseGuard.Box box) {
        return new GetWithinRangeOfBlockTask(_bed, HomeClimb.NEAR) {
            @Override
            protected Goal newGoal(AltoClef mod) {
                return box == null ? super.newGoal(mod) : new HomeClimbGoal(_bed, HomeClimb.NEAR, box.r());
            }

            @Override
            protected void onNoProgress(AltoClef mod) {
                _stalled = true;
            }

            @Override
            protected boolean isEqual(Task other) {
                return other == this;
            }
        };
    }

    // a block or a chest the gather under way leaves alone: too high over the feet (its own old pillar, the base over it)
    public static boolean refusesTarget(int feetY, int y, long now) {
        return y > feetY + HomeClimb.TOO_HIGH && gathering(now);
    }

    // (a fault fix of 18 Dec 2026) a block the gather under way leaves alone: too high over the feet, in the column under the
    // body, or one the buddy placed itself in the last five minutes (its pillar and scaffold: HomeClimb.refusesBlock)
    public static boolean refusesBlock(AltoClef mod, BlockPos pos) {
        long now = mod.getWorld().getGameTime();
        if (!gathering(now)) return false;
        AABB body = mod.getPlayer().getBoundingBox();
        // the row the feet are in, not the one the y rounds down to (on soul sand or a slab the block below is the floor)
        int feetRow = (int) Math.ceil(mod.getPlayer().getY() - 0.01);
        return HomeClimb.refusesBlock(mod.getPlayer().getBlockY(), pos.getY(),
                NetherRestock.underBody(body.minX, body.maxX, body.minZ, body.maxZ, feetRow, pos),
                PlacedByUs.GLOBAL.recentWithin(pos.getX(), pos.getY(), pos.getZ(), now, PlacedByUs.KEEP_TICKS));
    }

    // (Tuning home_climb_wood, a fault fix of 18 Dec 2026, on) whether the planks and logs in the bag are blocks to place now: a
    // walk home runs (a fight or a meal between counts with it). a buddy with 14 logs in the bag went looking for stone, dug
    // its own pillar for it and was stranded on a 1x1 perch with no block to place
    public static boolean woodClimbs(long now) {
        long at = walkedAt;
        return at != Long.MIN_VALUE && now >= at && now - at <= 100 && woodOn();
    }

    public static boolean woodOn() {
        return Tuning.get("home_climb_wood", 0) > 0;
    }

    // whether a walk home is getting blocks for its climb now
    public static boolean gathering(long now) {
        long at = gatheredAt;
        return at != Long.MIN_VALUE && now >= at && now - at <= 5;
    }

    // whether a walk home climbs to the open sky first now (home_surface_first): no nearer to the bed on the way up
    public static boolean climbing(long now) {
        long at = climbedAt;
        return at != Long.MIN_VALUE && now >= at && now - at <= 5;
    }

    // whether a walk home goes up beside the base now (a fight or a meal between counts with it): its end is on the bed's level,
    // not three blocks under it. on top of its pillar under the base's floor the buddy was that near, and the pack found no way
    // to any chest from there
    public static boolean beside(long now) {
        long at = besideAt;
        return at != Long.MIN_VALUE && now >= at && now - at <= 100;
    }

    @Override
    protected void onStart(AltoClef mod) {
        // (a fight or a meal between stops and starts it again: the gather under way and its count stay)
        _stalled = false;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        // (before the count: the planks and logs count in spare from the walk's first tick)
        walkedAt = now;
        int feet = mod.getPlayer().blockPosition().getY();
        int spare = mod.getClientBaritone().getInventoryBehavior().spareThrowawayCount();
        if (_beside) besideAt = now;
        // (home_climb_wood) short of blocks for the climb left, the logs in the bag are cut into planks first, four for each
        // (begun on the ground: a craft opens the inventory, and that is never done in a jump). the planks then count in spare
        if (_cut != null || mod.getPlayer().onGround()) {
            Task cut = cut(mod, feet, spare, now);
            if (cut != null) return cut;
        }
        if (_gather != null) {
            boolean enough = spare >= need(mod, feet, _more);
            if (spare > _most) {
                _most = spare;
                _noMore = 0;
            }
            if (!enough && ++_ticks < HomeClimb.MAX_TICKS && ++_noMore < HomeClimb.NO_MORE_TICKS) {
                gatheredAt = now;
                // (dug down its own pillar the feet sink with each block, so the count asked grows until the ground)
                if (_gather.isFinished(mod)) _gather = gather(mod, feet, spare);
                setDebugState("Blocks for the climb home");
                return _gather;
            }
            Debug.logInternal(String.format(Locale.ROOT, "home climb: %s, %d blocks to place at y %d, the bed at y %d, walking on (home_climb_blocks)",
                    enough ? "blocks enough" : _noMore >= HomeClimb.NO_MORE_TICKS ? "no more blocks in a minute" : "the gather took too long", spare, feet, _bed.getY()));
            _gather = null;
            _stalled = false;
            _emptyAt = Long.MIN_VALUE;
            _lastSpare = spare;
        }
        if (!_firstAsked && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            _firstAsked = true;
            trailFirst(mod, BaseGuard.box(), now);
        }
        Task shore = shore(mod, feet, BaseGuard.box());
        if (shore != null) return shore;
        Task up = surfaceFirst(mod, feet, now);
        if (up != null) return up;
        double dist = Math.sqrt(_bed.distToCenterSqr(mod.getPlayer().position()));
        if (spare <= 0 && _lastSpare > 0) {
            _emptyAt = now;
            _emptyDist = dist;
        }
        _lastSpare = spare;
        boolean ranOut = _emptyAt != Long.MIN_VALUE && HomeClimb.ranOut(now - _emptyAt, _emptyDist, dist);
        if (_emptyAt != Long.MIN_VALUE && now - _emptyAt >= HomeClimb.EMPTY_TICKS) _emptyAt = Long.MIN_VALUE;
        BaseGuard.Box box = BaseGuard.box();
        if (!_stalled && !_beside && box != null && Tuning.get(HomeClimb.UNDER_SWITCH, 0) > 0
                && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            BlockPos at = mod.getPlayer().blockPosition();
            if (_under.tick(at.getX() - _bed.getX(), feet - _bed.getY(), at.getZ() - _bed.getZ(), box.r(), dist)) {
                _stalled = true;
                Debug.logInternal(String.format(Locale.ROOT, "home climb: %d s under the base and no nearer to the bed at %s than %.0f, from %s (home_under_base)",
                        HomeClimb.UNDER_TICKS / 20, _bed.toShortString(), dist, at.toShortString()));
            }
        }
        if (_stalled || ranOut) {
            boolean stalled = _stalled;
            _stalled = false;
            // the plain walk got nowhere: from here up beside the base, with the blocks in the bag where those may do
            boolean aside = !_beside && box != null && HomeClimb.need(feet, _bed.getY(), 0) > 0;
            if (aside) {
                _beside = true;
                _walk = walk(box);
            }
            int more = aside ? 0 : _gathers;
            if (_gathers < HomeClimb.MAX_GATHERS && spare < need(mod, feet, more)) {
                int need = need(mod, feet, more);
                _more = more;
                _gathers++;
                _ticks = 0;
                _most = spare;
                _noMore = 0;
                // (from its first tick: the gather looked up the base's own chest over its head, and climbed there for the blocks)
                gatheredAt = now;
                _gather = gather(mod, feet, spare);
                Debug.logInternal(String.format(Locale.ROOT, "home climb: %s %s to the bed at %s with %d blocks to place, %d needed: getting them first (gather %d, home_climb_blocks)",
                        stalled ? "no way on from" : "out of blocks and no nearer from", mod.getPlayer().blockPosition().toShortString(),
                        _bed.toShortString(), spare, need, _gathers));
                return _gather;
            }
            if (aside) {
                Debug.logInternal(String.format(Locale.ROOT, "home climb: no way on from %s to the bed at %s, %d blocks to place: up beside the base now (home_climb_blocks)",
                        mod.getPlayer().blockPosition().toShortString(), _bed.toShortString(), spare));
            }
        }
        return _walk;
    }

    // (Tuning home_trail_first, 27 Dec 2026, on) a base in the sea: the shortest way home out of a mine ends under the water beside it,
    // where no way goes up, and the way back up the buddy's own shaft came only after that (3 of 8 walks, 4 to 18 minutes). so that
    // way first, then over the water
    private void trailFirst(AltoClef mod, BaseGuard.Box box, long now) {
        if (box == null || Tuning.get("home_trail_first", 0) <= 0 || !HomeShore.seaBase(_bed)) return;
        java.util.List<int[]> way = adris.altoclef.util.helpers.DownTrail.wayHome();
        BlockPos at = mod.getPlayer().blockPosition();
        int surface = mod.getWorld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        // (at the foot of the own shaft the column is the shaft: the sea's level is the ground's then)
        surface = Math.max(surface, mod.getWorld().getSeaLevel());
        String refused = HomeShore.firstRefused(new int[]{at.getX(), at.getY(), at.getZ()}, new int[]{_bed.getX(), _bed.getY(), _bed.getZ()},
                surface, mod.getWorld().getSeaLevel(), way);
        if (refused != null) {
            Debug.logInternal(String.format(Locale.ROOT, "home climb: the base stands in the sea, no way back up first from %s: %s (home_trail_first)",
                    at.toShortString(), refused));
            return;
        }
        if (_surfaceHolds.getAsBoolean()) {
            Debug.logInternal("home climb: the base stands in the sea, but the night up there holds the buddy: no way back up first (home_trail_first)");
            return;
        }
        if (wardenOn(mod, way, "home_trail_first")) return;
        int[] open = way.get(way.size() - 1);
        Debug.logInternal(String.format(Locale.ROOT, "home climb: the base stands in the sea: from %s back up the way down first, %d cells to the open at %d, %d, %d (home_trail_first)",
                at.toShortString(), way.size(), open[0], open[1], open[2]));
        _trailFirst = true;
        _trailSince = now;
        _trail = new TrailBackTask(way, "home_trail_first");
    }

    // (warden_trail) whether the way back up leads to a warden seen of late, anywhere along it: not begun then
    private static boolean wardenOn(AltoClef mod, java.util.List<int[]> way, String tag) {
        int[] there = adris.altoclef.util.helpers.WardenSpot.closes(way, 0, way.size(), mod.getPlayer());
        if (there == null) return false;
        Debug.logInternal(String.format(Locale.ROOT, "home climb: no way back up the way down from %s, a warden was seen by it at %d, %d, %d (%s, warden_trail)",
                mod.getPlayer().blockPosition().toShortString(), there[0], there[1], there[2], tag));
        return true;
    }

    // (home_climb_shore) the walk beside the base stalled again with the sea over the column: the leg to the nearest land, null
    // when none is due. the walk home is made anew after it
    private Task shore(AltoClef mod, int feet, BaseGuard.Box box) {
        if (_trail != null) {
            long now = mod.getWorld().getGameTime();
            if (!TrailBackTask.over(_trail.isFinished(mod), _trailSince, now) && !(_trailFirst && now - _trailSince > HomeShore.FIRST_TICKS)) {
                climbedAt = now;
                setDebugState(_trailDry ? "Back up the way down first, no way up beside the base" : "Back up the way down first, the sea is over the way home");
                return _trail;
            }
            Debug.logInternal(String.format(Locale.ROOT, "home climb: the way back up %s after %d s, %d cells left, at %s, walking on (home_trail_back)",
                    _trail.failed() ? "was given up" : _trail.isFinished(mod) ? "is done" : "took too long", Math.max(0, now - _trailSince) / 20,
                    _trail.left(), mod.getPlayer().blockPosition().toShortString()));
            // (warden_trail) given up for a warden: straight on with what comes after a stall, not the plain way again
            _stalled = _trail.wardenAhead() && !_trailFirst;
            if (_trail.wardenAhead() && HomeShore.askAgain(++_trailWardens)) _trailTried = false;
            _trail = null;
            // (from up there the plain walk's nearest way may go down the shaft again)
            if (_trailFirst && box != null) _beside = true;
            _trailFirst = false;
            if (box != null) _walk = walk(box);
            return null;
        }
        if (_shore != null) {
            if (!_shore.isFinished(mod) && ++_shoreTicks < HomeShore.LEG_TICKS) {
                setDebugState("To land first, the sea is over the way home");
                return _shore;
            }
            Debug.logInternal(String.format(Locale.ROOT, "home climb: the leg to land %s after %d s, at %s, walking on (home_climb_shore)",
                    _shore.isFinished(mod) ? "is done" : "took too long", _shoreTicks / 20, mod.getPlayer().blockPosition().toShortString()));
            _shore = null;
            _stalled = false;
            if (box != null) _walk = walk(box);
            return null;
        }
        if (!_stalled || !_beside || box == null || _trailTried && _shores.size() >= HomeShore.MAX_LEGS || Tuning.get(HomeShore.SWITCH, 0) <= 0
                || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return null;
        net.minecraft.world.level.Level world = mod.getWorld();
        HomeShore.Columns columns = HomeShore.columns(world, box);
        BlockPos at = mod.getPlayer().blockPosition();
        // (rowed there: sitting in its boat the buddy is not in the water itself, and each later stall went off on a wander)
        boolean rowing = mod.getPlayer().getVehicle() instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat;
        boolean afloat = HomeShore.afloat(mod.getPlayer().isInWater() || rowing, feet, _bed.getY(), world.getSeaLevel());
        boolean dry = !afloat && !HomeShore.waterOver(at.getX(), feet, at.getZ(), world.getSeaLevel(), columns);
        if (dry) {
            int[] here = {at.getX(), at.getY(), at.getZ()};
            _dryTimes = HomeShore.dryTimes(_dryStall, here, _dryTimes);
            _dryStall = here;
            int surface = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
            if (_trailTried || Tuning.get(HomeShore.DRY_SWITCH, 0) <= 0 || !HomeShore.dryAgain(_dryTimes, at.getY(), surface)) return null;
        }
        // (afloat on the open sea the way down begins on a shore far off: the trail goes nowhere better)
        if (!_trailTried && !afloat) {
            _trailTried = true;
            java.util.List<int[]> way = adris.altoclef.util.helpers.DownTrail.wayHome();
            boolean warden = way != null && wardenOn(mod, way, "home_trail_back");
            // (home_trail_again) not walked, so not tried: asked again at the next stall, the warden may have dug itself away
            if (warden && HomeShore.askAgain(_trailWardens)) _trailTried = false;
            if (way != null && !warden) return trailBack(mod, way, dry, dry ? _dryTimes + " times (home_trail_dry)" : "with the sea over it");
        }
        // (the legs to land are for the sea alone)
        if (dry) return null;
        if (_shores.size() >= HomeShore.MAX_LEGS) return null;
        int[] shoal = afloat ? HomeShore.shoal(_bed.getX(), _bed.getZ(), world.getSeaLevel(), _shores, columns) : null;
        int[] land = shoal != null ? shoal : HomeShore.nearest(afloat ? _bed.getX() : at.getX(), afloat ? _bed.getZ() : at.getZ(), _bed.getX(), _bed.getZ(), box.r(), world.getSeaLevel(), _shores, columns);
        if (land == null) return null;
        _shores.add(land);
        _stalled = false;
        _shoreTicks = 0;
        BlockPos to = new BlockPos(land[0], land[1], land[2]);
        Debug.logInternal(String.format(Locale.ROOT, "home climb: no way up from %s %s: to %s at %s first, %.0f across (leg %d, home_climb_shore)",
                at.toShortString(), afloat ? "afloat beside the base (home_shore_afloat)" : "with the sea over it", shoal != null ? "the shoal" : "land", to.toShortString(), Math.hypot(land[0] - at.getX(), land[2] - at.getZ()), _shores.size()));
        _shore = new GetWithinRangeOfBlockTask(to, 2);
        return _shore;
    }

    private Task trailBack(AltoClef mod, java.util.List<int[]> way, boolean dry, String why) {
        int[] open = way.get(way.size() - 1);
        Debug.logInternal(String.format(Locale.ROOT, "home climb: no way up from %s %s: back up the way down first, %d cells to the open at %d, %d, %d (home_trail_back)",
                mod.getPlayer().blockPosition().toShortString(), why, way.size(), open[0], open[1], open[2]));
        _trailTried = true;
        _stalled = false;
        _trailSince = mod.getWorld().getGameTime();
        _trailDry = dry;
        _trail = new TrailBackTask(way, "home_trail_back");
        return _trail;
    }

    // (Tuning home_surface_first) the climb to the open sky before a long walk home out of the deep, null when there is none to
    // make or it is over. a climb that ended or was given up holds the next one back (SurfaceWant.climbHeld), so a walk that
    // comes down into a cave again climbs out of it, and a place with no way up is walked from as before
    private Task surfaceFirst(AltoClef mod, int feet, long now) {
        if (_up != null && _up.isFinished(mod)) {
            SurfaceWant.ended(now);
            if (_up.end() == SurfaceClimbTask.End.GIVEN_UP) SurfaceWant.givenUp(now);
            _up = null;
        }
        if (_up == null) {
            if (_beside || Tuning.get(HomeClimb.FIRST_SWITCH, 0) <= 0 || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD
                    || SurfaceWant.climbHeld(now) || mod.getPlayer().isInWater()) return null;
            BlockPos at = mod.getPlayer().blockPosition();
            double across = Math.hypot(at.getX() - _bed.getX(), at.getZ() - _bed.getZ());
            int surface = mod.getWorld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
            if (!HomeClimb.surfaceFirst(across, feet, surface, _bed.getY())) return null;
            // (the height counts water: under a sea or a lake the climb would aim over it and never get there)
            boolean wet = !mod.getWorld().getFluidState(new BlockPos(at.getX(), surface - 1, at.getZ())).isEmpty();
            boolean held = !wet && _surfaceHolds.getAsBoolean();
            if (wet || held) {
                if (!_upNoSaid) {
                    Debug.logInternal(String.format(Locale.ROOT, "home climb: feet y %d, the bed %.0f across: no climb first, %s (home_surface_first)",
                            feet, across, wet ? "water over the column" : "the night up there holds the buddy"));
                }
                _upNoSaid = true;
                return null;
            }
            _upNoSaid = false;
            Debug.logInternal(String.format(Locale.ROOT, "home climb: feet y %d, surface y %d, the bed %.0f across at y %d: up to the surface first (home_surface_first)",
                    feet, surface, across, _bed.getY()));
            _up = new SurfaceClimbTask(HomeClimb.FIRST_SWITCH, now, feet, HomeClimb.skyFrom(
                    adris.altoclef.tasks.resources.SurfaceFoodTask.climbTo(surface, mod.getWorld().getSeaLevel()), _bed.getY()));
        }
        climbedAt = now;
        return _up;
    }

    // (home_climb_wood) the cut of the logs, while the climb is short of blocks and the bag holds logs above what is kept. one
    // kind at a time, its craft kept to its end: its count asked is fixed when it starts
    private Task cut(AltoClef mod, int feet, int spare, long now) {
        if (_cut != null && !_cut.isFinished(mod) && !_noCut) return cutting(now);
        _cut = null;
        int need = need(mod, feet, 0);
        // (the cheap half first: most ticks of a walk home have blocks enough)
        if (!HomeClimb.cutsLogs(woodOn(), _noCut, spare, need, 1)) return null;
        AltoClefSettings alto = AltoClefSettings.getInstance();
        for (Item log : ItemHelper.LOG) {
            Item plank = ItemHelper.logToPlanks(log);
            if (plank == null || mod.getItemStorage().getItemCount(log) <= 0) continue;
            // counted the way the craft counts, the grid's logs too
            int logs = HomeClimb.cuttable(StorageHelper.craftUsableCount(mod, log), alto.reservedCount(log));
            if (!HomeClimb.cutsLogs(woodOn(), _noCut, spare, need, logs)) continue;
            Debug.logInternal(String.format(Locale.ROOT, "home climb: %d blocks to place, %d needed: cutting %d %s into planks (home_climb_wood)",
                    spare, need, logs, ItemHelper.stripItemName(log)));
            int target = StorageHelper.craftUsableCount(mod, plank) + HomeClimb.PLANKS_PER_LOG * logs;
            CraftingRecipe recipe = CraftingRecipe.newShapedRecipe("planks", new Item[][]{{log}, null, null, null}, HomeClimb.PLANKS_PER_LOG);
            // the no-collect craft: out of logs is the end, the catalogue's planks task would go and chop a tree
            _cut = new CraftInInventoryTask(new RecipeTarget(plank, target, recipe), false, true);
            return cutting(now);
        }
        return null;
    }

    // a tick of the cut under way, or the end of cutting for this walk once it took too long
    private Task cutting(long now) {
        if (++_cutTicks > HomeClimb.CUT_TICKS) {
            _noCut = true;
            _cut = null;
            Debug.logInternal(String.format(Locale.ROOT, "home climb: cutting logs took over %d s, given up for this walk (home_climb_wood)",
                    HomeClimb.CUT_TICKS / 20));
            return null;
        }
        // the cut is part of getting the climb's blocks: the base's chest up there is not where they come from either
        gatheredAt = now;
        setDebugState("Logs into planks for the climb home");
        return _cut;
    }

    // the blocks the way left may take, after this many gathers
    private int need(AltoClef mod, int feet, int gathers) {
        BaseGuard.Box box = BaseGuard.box();
        if (!_beside || box == null) return HomeClimb.need(feet, _bed.getY(), gathers);
        BlockPos at = mod.getPlayer().blockPosition();
        return HomeClimb.needBeside(feet, _bed.getY(), gathers, Math.max(Math.abs(at.getX() - _bed.getX()), Math.abs(at.getZ() - _bed.getZ())) - box.r());
    }

    // what the bag holds of building blocks (an order's goods and what is kept for a recipe among them) and what is short on top
    private Task gather(AltoClef mod, int feet, int spare) {
        return new GetBuildingMaterialsTask(StorageHelper.getBuildingMaterialCount(mod)
                + Math.max(1, need(mod, feet, _more) - spare));
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _walk.isFinished(mod);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof HomeWalkTask h && h._bed.equals(_bed);
    }

    @Override
    protected String toDebugString() {
        return _walk.toString();
    }
}
