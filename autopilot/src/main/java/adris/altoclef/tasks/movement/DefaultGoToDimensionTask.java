package adris.altoclef.tasks.movement;

import baritone.Baritone;
import adris.altoclef.AltoClef;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalBucketTask;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask;
import adris.altoclef.tasksystem.Task;
import baritone.api.utils.Dimension;
import adris.altoclef.util.helpers.BaseGuard;
import adris.altoclef.util.helpers.BasePortal;
import adris.altoclef.util.helpers.HomePortal;
import adris.altoclef.util.helpers.PortalRelight;
import adris.altoclef.util.helpers.ScanWait;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.ui.HudText;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;

/**
 * Some generic tasks require us to go to the nether/overworld/end.
 * <p>
 * The user should be able to specify how this should be done in settings
 * (ex, craft a new portal from scratch or check particular portal areas first or highway or whatever)
 */
public class DefaultGoToDimensionTask extends Task {

    private final Dimension _target;
    // Cached to keep build properties alive if this task pauses/resumes.
    private final ConstructNetherPortalBucketTask _cachedNetherBucketConstructionTask = new ConstructNetherPortalBucketTask();
    private final ConstructNetherPortalObsidianTask _cachedNetherObsidianConstructionTask = new ConstructNetherPortalObsidianTask();
    // the frame from the bag's obsidian, once chosen, is built to the end: its blocks leave the bag as they go in, and
    // counting them again would hand the half built frame over to the bucket cast
    private boolean _obsidianFrame;
    private GetToYTask _upForFrame;
    private int _upForFrameY;
    // (portal_sea_hold) where and when the sea over us was last seen
    private BlockPos _seaAt;
    private long _seaSeen = Long.MIN_VALUE;
    // (base_portal_known) the hold on a build until the tracker's first look for portals has landed
    private final ScanWait _portalLook = new ScanWait(BasePortal.FIRST_LOOK_TICKS);
    // (portal_relight) the walk to a frame whose portal went out, and its light
    private final PortalRelight.Way _relight = new PortalRelight.Way();
    // the passed-over last used portal said once (portal_passed_skip)
    private BlockPos _passedSaid;

    public DefaultGoToDimensionTask(Dimension target) {
        _target = target;
    }

    // the dimension this task goes to
    public Dimension target() {
        return _target;
    }

    // the cast we hand out, so a caller can see how far its frame got
    public ConstructNetherPortalBucketTask bucketPortalTask() {
        return _cachedNetherBucketConstructionTask;
    }

    @Override
    protected void onStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(Blocks.NETHER_PORTAL);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (WorldHelper.getCurrentDimension() == _target) return null;

        switch (_target) {
            case OVERWORLD:
                switch (WorldHelper.getCurrentDimension()) {
                    case NETHER:
                        return goToOverworldFromNetherTask(mod);
                    case END:
                        return goToOverworldFromEndTask(mod);
                }
                break;
            case NETHER:
                switch (WorldHelper.getCurrentDimension()) {
                    case OVERWORLD:
                        return goToNetherFromOverworldTask(mod);
                    case END:
                        // First go to the overworld
                        return goToOverworldFromEndTask(mod);
                }
                break;
            case END:
                switch (WorldHelper.getCurrentDimension()) {
                    case NETHER:
                        // First go to the overworld
                        return goToOverworldFromNetherTask(mod);
                    case OVERWORLD:
                        return goToEndTask(mod);
                }
                break;
        }

        setDebugState(WorldHelper.getCurrentDimension() + " -> " + _target + " is NOT IMPLEMENTED YET!");
        return null;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(Blocks.NETHER_PORTAL);
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof DefaultGoToDimensionTask task) {
            return task._target == _target;
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Going to dimension: " + _target + " (default version)";
    }

    @Override
    protected String toHudString() {
        return "Heading to " + HudText.dimension(_target);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return WorldHelper.getCurrentDimension() == _target;
    }

    private Task goToOverworldFromNetherTask(AltoClef mod) {
        // (portal_relight) a light under way that made the portal is said once, before the portal is taken as a standing one
        PortalRelight.watch(mod);
        Optional<BlockPos> standing = closePortal(mod);
        if (standing.isPresent()) {
            noteStanding(mod, standing.get());
            setDebugState("Going to nether portal");
            return new EnterNetherPortalTask(Dimension.NETHER);
        }

        Optional<BlockPos> closest = mod.getMiscBlockTracker().getLastUsedNetherPortal(Dimension.NETHER);
        // (Tuning portal_passed_skip) a last used portal the exit passed over (no way to it) is no way home: on to the build
        // (Tuning portal_passed_try, a fix of 11 Dec 2026, on) a bounded walk at it first, the frame only when that walk stalls
        if (closest.isPresent() && !EnterNetherPortalTask.lastUsedTaken(closest.get()) && adris.altoclef.util.helpers.PassedPortalTry.on()
                && adris.altoclef.util.helpers.PassedPortalTry.walk(closest.get(), mod.getPlayer().position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(closest.get())),
                mod.getWorld().getGameTime(), adris.altoclef.Debug::logInternal)) {
            if (lastStandOn() && inPortal(mod)) {
                setDebugState("Standing in the last nether portal");
                return null;
            }
            setDebugState("Going to the last nether portal, passed over by the exit");
            return new GetToBlockTask(closest.get());
        }
        if (closest.isPresent() && !EnterNetherPortalTask.lastUsedTaken(closest.get())) {
            if (!closest.get().equals(_passedSaid)) {
                _passedSaid = closest.get();
                adris.altoclef.Debug.logInternal("portal: the last used portal at " + closest.get().toShortString() + " was passed over (no way to it): not the way home");
            }
            closest = Optional.empty();
        }
        if (closest.isPresent()) {
            // (Tuning portal_last_stand, a fix of 8 Dec 2026, on) in the portal's own blocks the walk stops and the buddy stands
            // until the crossing: the walk to the cell ends inside the portal, where the goal task's step out of a portal fires,
            // and the buddy bobbed in and out and never stayed the 4 s a crossing needs (a portal the exit had passed over:
            // cascade, realfort-t1w run 14, 20 game minutes lost with 9 rods; the same three lines in vooruit r23, row E1202-1505.3)
            if (lastStandOn() && inPortal(mod)) {
                setDebugState("Standing in the last nether portal");
                return null;
            }
            setDebugState("Going to last nether portal pos");
            return new GetToBlockTask(closest.get());
        }

        if (portalLookPending(mod)) {
            setDebugState("Looking for a standing portal before building one");
            return null;
        }
        // (Tuning portal_relight, a fix of 9 Dec 2026, on) a portal of this run whose blocks went out with its frame standing (the
        // portal the buddy came in by, or one the rods' way out kept) is walked back to and lit again before a frame is built:
        // the frame built instead at another spot came out 1170 blocks from the base, over a river
        Task relight = _relight.step(mod);
        if (relight != null) {
            setDebugState("Lighting a nether portal again");
            return relight;
        }
        noteBuild(mod, "a frame of obsidian");
        setDebugState("Constructing nether portal with obsidian");
        return new ConstructNetherPortalObsidianTask();
    }

    private Task goToOverworldFromEndTask(AltoClef mod) {
        setDebugState("TODO: Go to center portal (at 0,0). If it doesn't exist, kill ender dragon lol");
        return null;
    }

    private Task goToNetherFromOverworldTask(AltoClef mod) {
        Optional<BlockPos> standing = closePortal(mod);
        if (standing.isPresent()) {
            noteStanding(mod, standing.get());
            setDebugState("Going to nether portal");
            return new EnterNetherPortalTask(Dimension.NETHER);
        }
        if (portalLookPending(mod)) {
            setDebugState("Looking for a standing portal before building one");
            return null;
        }
        // (Tuning base_portal_cast, on) the portal made or found at the base before the order set out is the way in while it
        // stands, walked back to when the tracker knows no portal nearer: out of its sight the tracker forgets it, and a frame
        // begun here wants obsidian the bag no longer holds (HomePortal)
        Optional<BlockPos> home = HomePortal.wayIn(mod);
        if (home.isPresent()) {
            noteChoice("home " + home.get().toShortString(), () -> String.format(Locale.ROOT,
                    "portal: back to the base's portal at %s, %.0f blocks off, none built (base_portal_cast)",
                    home.get().toShortString(), Math.sqrt(home.get().distToCenterSqr(mod.getPlayer().position()))));
            setDebugState("Going back to the base's portal");
            return new GetToBlockTask(home.get());
        }
        return switch (Baritone.settings().altoOverworldToNetherBehaviour.value) {
            case BUILD_PORTAL_VANILLA -> {
                boolean frame = obsidianFrame(mod);
                noteBuild(mod, frame ? "a frame of the bag's obsidian" : "a cast with a bucket");
                yield frame ? upForTheFrame(mod) : _cachedNetherBucketConstructionTask;
            }
            case GO_TO_HOME_BASE -> new GetToBlockTask(Baritone.settings().altoHomeBasePosition.value);
        };
    }

    // (Tuning base_portal_known, a fix of 29 Nov 2026, on) no build is begun before the tracker's first look for portals has
    // landed: the choice was made on this task's first tick, before any scan had looked, and a frame was begun beside the base's
    // lit portal, dropped a second later when the scan found it (BasePortal)
    private boolean portalLookPending(AltoClef mod) {
        return BasePortal.on() && _portalLook.waiting(WorldHelper.getTicks(), mod.getBlockTracker().scanPending(Blocks.NETHER_PORTAL));
    }

    // one line when the way through changes between a standing portal and a build: which portal is used, or why none counted
    // when one is built. kept across instances, as the parent makes this task anew every few seconds; the same choice is said
    // again after 30 s without it
    private static String _choiceKey;
    private static long _choiceSeen;

    private static void noteChoice(String key, java.util.function.Supplier<String> line) {
        long now = System.currentTimeMillis();
        boolean fresh = !key.equals(_choiceKey) || now - _choiceSeen > 30_000;
        _choiceKey = key;
        _choiceSeen = now;
        if (fresh) adris.altoclef.Debug.logInternal(line.get());
    }

    private static void noteStanding(AltoClef mod, BlockPos portal) {
        noteChoice("enter " + WorldHelper.getCurrentDimension(), () -> {
            Vec3 at = mod.getPlayer().position();
            String line = String.format(Locale.ROOT, "portal: the standing portal at %s, %.0f blocks off, is used, none built",
                    portal.toShortString(), Math.sqrt(portal.distToCenterSqr(at)));
            BaseGuard.Box base = BaseGuard.box();
            if (base != null && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
                line += String.format(Locale.ROOT, " (%.0f blocks from the base's bed)",
                        Math.sqrt(portal.distSqr(new BlockPos(base.x(), base.y(), base.z()))));
            }
            return line;
        });
    }

    private static void noteBuild(AltoClef mod, String how) {
        noteChoice("build " + WorldHelper.getCurrentDimension() + " " + how, () -> {
            List<BlockPos> known = mod.getBlockTracker().getKnownLocations(Blocks.NETHER_PORTAL);
            Vec3 at = mod.getPlayer().position();
            BlockPos nearest = null;
            for (BlockPos p : known) {
                if (nearest == null || p.distToCenterSqr(at) < nearest.distToCenterSqr(at)) nearest = p;
            }
            String why = BasePortal.whyNone(BasePortal.on(), mod.getBlockTracker().hasBeenScanned(Blocks.NETHER_PORTAL), known.size(),
                    nearest, nearest == null ? 0 : Math.sqrt(nearest.distToCenterSqr(at)));
            return "portal: " + how + " is built, as no standing portal counted: " + why;
        });
    }

    // the frame from the bag is built on the ground, not in the rock: one dug in at y -3 let water in from a pocket the
    // digging opened, the portal would not stay lit, and the buddy stood in the water inside its own frame with no path
    // out (attempt 170). up on top the buddy's own food rule, which asks under the open sky, also sees it once more before
    // the nether. a frame already begun is finished where it stands
    // under the sea there is no ground up there to build on: the frame goes in the rock where we are. the climb dug up to the
    // sea floor at y 10 and found no path through the water over it (attempt 178)
    private Task upForTheFrame(AltoClef mod) {
        BlockPos at = mod.getPlayer().blockPosition();
        boolean begun = _cachedNetherObsidianConstructionTask.begun(mod);
        int water = begun ? 0 : waterAbove(mod, at);
        // (Tuning portal_sea_hold, a fix of 19 Nov 2026, on) the sea once seen holds within SEA_HOLD_RANGE for SEA_HOLD_TICKS: the
        // water was counted over the feet's column alone, one cell of a cave counted 14 deep and the next under 6, and the choice
        // flipped once a second between a climb to the surface and the frame in the rock, about 130 times in 5 minutes (look 136)
        if (!begun && adris.altoclef.util.helpers.Tuning.get("portal_sea_hold", 0) > 0) {
            long now = mod.getWorld().getGameTime();
            if (water >= SEA_DEPTH) {
                if (_seaAt == null || now < _seaSeen || now - _seaSeen > SEA_HOLD_TICKS) {
                    adris.altoclef.Debug.logInternal("portal: the sea over " + at.toShortString() + " (" + water + " deep): the frame goes in the rock within "
                            + SEA_HOLD_RANGE + " blocks for " + SEA_HOLD_TICKS / 1200 + " game minutes (portal_sea_hold)");
                }
                _seaAt = at;
                _seaSeen = now;
            } else if (_seaAt != null && now >= _seaSeen && now - _seaSeen <= SEA_HOLD_TICKS
                    && Math.abs(at.getX() - _seaAt.getX()) <= SEA_HOLD_RANGE && Math.abs(at.getZ() - _seaAt.getZ()) <= SEA_HOLD_RANGE) {
                water = SEA_DEPTH;
            }
        }
        if (!begun && water >= SEA_DEPTH) {
            setDebugState("The sea over us (" + water + " deep): the frame goes in the rock here");
        }
        if (!begun && water < SEA_DEPTH) {
            // the climb picked is seen through; on top, the ground there decides whether there is more to climb
            long now = mod.getWorld().getGameTime();
            if (_upForFrame != null && !_upForFrame.isFinished(mod)) {
                if (at.getY() > _climbBestY) {
                    _climbBestY = at.getY();
                    _climbRoseTick = now;
                }
                if (climbStuck(adris.altoclef.util.helpers.Tuning.get("portal_climb_stuck", 0) > 0, now - _climbRoseTick)) {
                    adris.altoclef.Debug.logInternal("portal: the climb to y " + _upForFrameY + " got no higher than y " + _climbBestY + " in "
                            + CLIMB_STUCK_TICKS / 1200 + " game minutes: the frame goes in the rock here, no climb within " + CLIMB_HOLD_RANGE
                            + " blocks for " + CLIMB_HOLD_TICKS / 1200 + " game minutes (portal_climb_stuck)");
                    _climbStuckAt = at;
                    _climbStuckTick = now;
                    _upForFrame = null;
                } else {
                    setDebugState("Up to the surface at y " + _upForFrameY + " for the portal");
                    return _upForFrame;
                }
            }
            boolean holdOn = adris.altoclef.util.helpers.Tuning.get("portal_climb_hold", 0) > 0;
            if (holdOn && _upForFrame != null) {
                _climbDoneAt = at;
                _climbDoneTick = now;
            }
            int top = mod.getWorld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
            // (Tuning portal_climb_hold, a fix of 20 Nov 2026, on) a climb done holds off the next within CLIMB_HOLD_RANGE for
            // CLIMB_HOLD_TICKS, unless the feet are more than CLIMB_HOLD_DEPTH under the ground's top: the frame's search for a
            // site wandered three blocks down under an overhang, the climb took the buddy back up, the search went down again,
            // every 4 s for 43 minutes (look 154)
            boolean held = holdOn && _climbDoneAt != null && now >= _climbDoneTick && now - _climbDoneTick <= CLIMB_HOLD_TICKS
                    && Math.abs(at.getX() - _climbDoneAt.getX()) <= CLIMB_HOLD_RANGE && Math.abs(at.getZ() - _climbDoneAt.getZ()) <= CLIMB_HOLD_RANGE
                    && (at.getY() >= top - CLIMB_HOLD_DEPTH || climbLoop(now));
            // (Tuning portal_fetch_no_climb, a fix of 20 Nov 2026, on) no climb while the portal task fetches obsidian: the climb is
            // for the frame's site, and the fetch goes down for real; with the feet 7 under the ground's top portal_climb_hold let every
            // climb through, the fetch went down to the obsidian at y -55 and the climb took the buddy back up every 4 s, 306 times
            // in 46 minutes (heel-74-mc3, look 162)
            boolean fetching = adris.altoclef.util.helpers.Tuning.get("portal_fetch_no_climb", 0) > 0
                    && _cachedNetherObsidianConstructionTask.fetchingObsidian(mod);
            boolean stuckHeld = _climbStuckAt != null && now >= _climbStuckTick && now - _climbStuckTick <= CLIMB_HOLD_TICKS
                    && Math.abs(at.getX() - _climbStuckAt.getX()) <= CLIMB_HOLD_RANGE && Math.abs(at.getZ() - _climbStuckAt.getZ()) <= CLIMB_HOLD_RANGE;
            if (at.getY() < top - 1 && !held && !fetching && !stuckHeld) {
                _climbs.addLast(now);
                _upForFrame = new GetToYTask(top);
                _upForFrameY = top;
                _climbBestY = at.getY();
                _climbRoseTick = now;
                setDebugState("Up to the surface at y " + top + " for the portal");
                return _upForFrame;
            }
        }
        _upForFrame = null;
        return _cachedNetherObsidianConstructionTask;
    }

    // (portal_climb_hold) where and when the last climb for the frame ended, and how far, how long and how shallow it holds
    private BlockPos _climbDoneAt;
    private long _climbDoneTick;
    static final int CLIMB_HOLD_RANGE = 16;
    static final long CLIMB_HOLD_TICKS = 6000;
    static final int CLIMB_HOLD_DEPTH = 6;

    // (Tuning portal_climb_loop, a fix of 21 Nov 2026, on) CLIMB_LOOP climbs within CLIMB_HOLD_TICKS hold the next one whatever
    // the depth: under an overhang the column's top is the overhang, the site search wandered 7 to 9 under it, more than
    // CLIMB_HOLD_DEPTH, and the climb took the buddy back up about 45 times in 7.5 minutes till a creeper's run pushed it out
    // (heel-130 r2, look 191)
    static final int CLIMB_LOOP = 3;

    // (Tuning portal_climb_stuck, a fix of 22 Nov 2026, on) a climb for the frame that gets no higher in CLIMB_STUCK_TICKS is
    // given up: the frame goes in the rock where the buddy is, and no climb starts within CLIMB_HOLD_RANGE for CLIMB_HOLD_TICKS.
    // the climb had no end of its own: in a flooded pocket every way up was cancelled at one stone and the one climb was seen
    // through for 45 minutes till the run stalled (look 225, heel-199-mc1 r3)
    static final long CLIMB_STUCK_TICKS = 2400;
    private int _climbBestY;
    private long _climbRoseTick;
    private BlockPos _climbStuckAt;
    private long _climbStuckTick;

    static boolean climbStuck(boolean on, long sinceRose) {
        return on && sinceRose > CLIMB_STUCK_TICKS;
    }
    private final java.util.ArrayDeque<Long> _climbs = new java.util.ArrayDeque<>();

    private boolean climbLoop(long now) {
        if (adris.altoclef.util.helpers.Tuning.get("portal_climb_loop", 0) <= 0) return false;
        while (!_climbs.isEmpty() && (now < _climbs.peekFirst() || now - _climbs.peekFirst() > CLIMB_HOLD_TICKS)) _climbs.removeFirst();
        return _climbs.size() >= CLIMB_LOOP;
    }

    // this much water over our head is a sea: a pond, a river or a pool in a mineshaft is climbed past. any water at all sent a
    // climb from a mineshaft back to y 7, the frame went in the rock, the food rule never saw the sky, and the buddy went into
    // the nether with 19 points (attempt 180)
    static final int SEA_DEPTH = 6;
    // (portal_sea_hold) how far and how long the sea seen holds: the frame's search for a place wanders, and a few blocks on the
    // column over the feet changes
    static final int SEA_HOLD_RANGE = 16;
    static final long SEA_HOLD_TICKS = 6000;

    // the water in our column from over our head up to the surface, in blocks
    private static int waterAbove(AltoClef mod, BlockPos at) {
        int top = mod.getWorld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        int n = 0;
        for (int y = at.getY() + 2; y <= top; y++) {
            if (mod.getWorld().getFluidState(cell.set(at.getX(), y, at.getZ())).is(FluidTags.WATER)) n++;
        }
        return n;
    }

    // a frame's worth of obsidian in the bag (or standing in the frame we left nearby) and flint and steel: a frame of it
    // where we stand, no lava to find. the cast alone sent the buddy down a cave for lava six times in one order, each
    // time a new frame at a new spot, with ten obsidian in the bag all the while (attempt 167)
    // (frame_new_site: the obsidian standing in a site the frame dropped counts too, as it is fetched back for the new one; an
    // order made anew after a food run otherwise saw five in the bag and five in the old frame and went for the bucket cast)
    private boolean obsidianFrame(AltoClef mod) {
        if (!_obsidianFrame && mod.getItemStorage().hasItem(Items.FLINT_AND_STEEL)
                && mod.getItemStorage().getItemCount(Items.OBSIDIAN) + ConstructNetherPortalObsidianTask.obsidianOfOurFrames(mod) >= 10) {
            _obsidianFrame = true;
            setDebugState("Constructing nether portal with the obsidian in the bag");
        }
        return _obsidianFrame;
    }

    private Task goToEndTask(AltoClef mod) {
        // Keep in mind that getting to the end requires going to the nether first.
        setDebugState("TODO: Get to End, Same as BeatMinecraft");
        return null;
    }

    static boolean lastStandOn() {
        return adris.altoclef.util.helpers.Tuning.get("portal_last_stand", 0) > 0;
    }

    // the feet or the head in a portal block
    private static boolean inPortal(AltoClef mod) {
        BlockPos feet = mod.getPlayer().blockPosition();
        return mod.getWorld().getBlockState(feet).is(Blocks.NETHER_PORTAL) || mod.getWorld().getBlockState(feet.above()).is(Blocks.NETHER_PORTAL);
    }

    // the portal to walk into, within 2000 blocks; empty means build one
    private Optional<BlockPos> closePortal(AltoClef mod) {
        // the same pick the EnterNetherPortalTask we hand out makes, or a portal it can't get into keeps handing it out
        // when the build below is what would help
        Optional<BlockPos> closest = EnterNetherPortalTask.usablePortal(mod, EnterNetherPortalTask.ANY_PORTAL, mod.getPlayer().position());
        return closest.filter(p -> p.closerToCenterThan(mod.getPlayer().position(), 2000));
    }
}
