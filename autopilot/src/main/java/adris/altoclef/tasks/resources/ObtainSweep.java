package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToXZTask;
import adris.altoclef.tasks.speedrun.gamer.RunState;
import adris.altoclef.tasks.speedrun.gamer.RunStateStore;
import adris.altoclef.tasks.speedrun.gamer.config.NetherConfig;
import adris.altoclef.tasks.speedrun.gamer.phases.NetherPhase;
import adris.altoclef.tasks.speedrun.gamer.tasks.FindNetherStructureTask;
import adris.altoclef.tasks.speedrun.gamer.tasks.NetherGround;
import adris.altoclef.tasks.speedrun.gamer.tasks.NetherSweepPlanner;
import adris.altoclef.tasks.speedrun.gamer.tasks.NetherSweepPlanner.Goal;
import adris.altoclef.tasks.speedrun.gamer.tasks.NetherSweepPlanner.Sight;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.Recent;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.world.NetherComplexGrid;
import baritone.api.utils.Dimension;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

// the buddy's fork, steering 68 (6 Nov 2026), Tuning fortress_sweep: #get's fortress search as #gamer's region sweep. a
// fortress or a bastion starts in each 27 chunk structure cell, so the sweep walks cell after cell (NetherSweepPlanner,
// FindNetherStructureTask) instead of exploring chunks and wandering for ever (attempts 190 and 212: 250 game minutes, no
// fortress). the memory (visited cells, fortress and bastion spots, fortresses given up) is kept per server address and
// dimension, across orders, deaths, relogs and restarts, in a file beside #gamer's. it is never keyed by or reset on the
// seed the server sends: that is a hash only, and an anti-seedcracker sends another one every hour. the world counts as
// changed only on proof: the game time going back, or a remembered fortress whose chunk is loaded and shows none of its
// blocks; then that world's memory is forgotten, and the log says which proof it was. (30 Nov 2026) the cells are walked
// nearest the portal the buddy came in by first, its own cell first, and only its 3x3 (anchor, RINGS): then the sweep gives
// up. a fortress the old search drops (camp_stall, sea_stuck_drop_chunk) or whose walk gains nothing is given up here too,
// and the sweep walks on to its next cell
//
// (Tuning forest_sweep, 18 Dec 2026, off) the same sweep looks for a crimson or a warped forest, for an order of a block that
// grows in one only (forestFor): its own memory and planner, keyed apart from the fortress sweep's (forest), leashed to the
// same portal, its scan reporting only that forest's nylium. the old wander was Baritone's explore round the start, rings of
// about 250 blocks, smaller than the nether's biomes, so a forest 460 blocks off was found by chance
public final class ObtainSweep {
    private static final Map<String, ObtainSweep> BY_WORLD = new HashMap<>();

    // the sweeps in RAM and their files on disk, for any server (RunMemory). a fresh run forgets both
    public static synchronized int remembered(AltoClef mod) {
        return BY_WORLD.size() + sweepFiles(mod).size();
    }

    public static synchronized void forgetRun(AltoClef mod) throws java.io.IOException {
        BY_WORLD.clear();
        for (Path f : sweepFiles(mod)) java.nio.file.Files.deleteIfExists(f);
    }

    private static java.util.List<Path> sweepFiles(AltoClef mod) {
        Path dir = RunStateStore.resolvePath(mod).getParent();
        if (dir == null || !java.nio.file.Files.isDirectory(dir)) return java.util.List.of();
        try (var s = java.nio.file.Files.newDirectoryStream(dir, "obtain-sweep-*.json")) {
            java.util.List<Path> out = new java.util.ArrayList<>();
            s.forEach(out::add);
            return out;
        } catch (java.io.IOException e) {
            return java.util.List.of();
        }
    }
    // a remembered fortress this far off is walked to before the old search takes over by it (blocks)
    static final int WALK_TO_REMEMBERED = 64;
    // the walk to a remembered fortress is given up once it gained no WALK_GAIN blocks on its best distance in WALK_STALL_TICKS
    // of its own ticks (60 s). it was uncapped: a fortress across a lava sea or behind a wall was walked at for ever
    static final int WALK_GAIN = 8;
    static final long WALK_STALL_TICKS = 1200;
    // (sweep_walk_detour) a window of 20 s in which the buddy got this many blocks from where it began is a detour, not a
    // stall; WALK_CAP_TICKS (4 min) of walking with no new best end the walk all the same
    static final long DETOUR_WINDOW = 400;
    static final double DETOUR_MOVE = 12;
    static final long WALK_CAP_TICKS = 4800;
    // a gap this long between two ticks of the walk (a fight, a meal, a spawner's camp on the way) is no walking time (ticks)
    static final long WALK_GAP_TICKS = 100;
    // (Tuning sweep_walk_gaps) the walk is given up at this many gaps in a row with no new closest distance between them
    static final int WALK_MAX_GAPS = 3;
    // (Tuning sweep_shelter_gaps, a fix of 1 Jan 2027, on) a gap the ghast shelter made is not one of those: a ghast over the lava sea
    // broke the walk three times in 80 s, twice, and the only fortress near was given up after 57 s of walking (realfort-t3k run
    // 91, a stall with no rod). it stops neither the stall clock nor the cap; this many of them in a row end the walk
    static final int WALK_MAX_SHELTERS = 8;
    // how many cells out from the portal's own cell the sweep walks (chebyshev): its 3x3. an offline check of 15 rig starts
    // found every fortress in the start's own cell or one ring out
    static final int RINGS = 1;
    // the sightings are scanned this often (ticks), one kind a time
    static final int SCAN_TICKS = 20;
    // the game time may go back this much (a lag, a rounding) before it is proof of another world (ticks)
    static final long TIME_SLACK = 1200;
    // (forest_sweep) a forest the sweep saw counts as reached this close (blocks, flat)
    static final int FOREST_ARRIVE = 8;

    private final String key;
    // what this sweep looks for: FORTRESS (with bastions to keep clear of), or a forest (forest_sweep)
    private final Goal goal;
    private final Path file;
    private RunState state;
    private NetherSweepPlanner planner;
    private FindNetherStructureTask find;
    private long startedAt = -1;
    private long lastScan = Long.MIN_VALUE;
    private int rotation;
    private long lastSave = Long.MIN_VALUE;
    // the walk to a remembered fortress and its clock (WALK_STALL_TICKS)
    private final WalkClock walk = new WalkClock(adris.altoclef.util.helpers.Tuning.get("sweep_walk_gaps", 0) > 0);
    // the remembered fortress the last step left to the old search (it was within WALK_TO_REMEMBERED), null while the sweep
    // walks itself or gave up: a drop of the old search's (oldSearchDropped) is about this one
    private RunState.Pos handed;
    // (Tuning sweep_hand_keep) when a remembered fortress goes to the old search and when it comes back
    private final HandOver hand = new HandOver();

    private ObtainSweep(String key, Path file, Goal goal) {
        this.key = key;
        this.file = file;
        this.goal = goal;
    }

    // the sweep of the world we are in, made or loaded once per server and dimension
    static ObtainSweep of(AltoClef mod) {
        return of(mod, Goal.FORTRESS);
    }

    // (forest_sweep) the forest sweep of the world we are in for a forest goal (WARPED or CRIMSON), made or loaded once per
    // server, dimension and goal. its key and file are its own, so its visited cells and the fortress sweep's never mix
    static ObtainSweep forest(AltoClef mod, Goal goal) {
        if (!NetherSweepPlanner.isForest(goal)) throw new IllegalArgumentException("not a forest: " + goal);
        return of(mod, goal);
    }

    private static ObtainSweep of(AltoClef mod, Goal goal) {
        // the fortress sweep's key is the one it always had, so its memory on disk is kept
        String key = RunStateStore.fingerprint() + "|" + WorldHelper.getCurrentDimension() + (goal == Goal.FORTRESS ? "" : "|" + goal);
        ObtainSweep s = BY_WORLD.get(key);
        if (s == null) {
            Path gamer = RunStateStore.resolvePath(mod);
            Path file = gamer.resolveSibling("obtain-sweep-" + Integer.toHexString(key.hashCode()) + ".json");
            s = new ObtainSweep(key, file, goal);
            s.load(mod);
            BY_WORLD.put(key, s);
        }
        s.checkWorld(mod);
        return s;
    }

    // the name the log lines go by
    private String tag() {
        return switch (goal) {
            case FORTRESS -> "fortress sweep";
            case WARPED -> "warped forest sweep";
            case CRIMSON -> "crimson forest sweep";
        };
    }

    // the bastion blocks the sweep remembers for the world we are in, without making or loading its memory (none when the sweep
    // never ran here)
    static java.util.List<RunState.Pos> knownBastions() {
        ObtainSweep s = BY_WORLD.get(RunStateStore.fingerprint() + "|" + WorldHelper.getCurrentDimension());
        return s == null || s.state == null ? java.util.List.of() : java.util.List.copyOf(s.state.bastion);
    }

    private void load(AltoClef mod) {
        RunStateStore.Loaded loaded = RunStateStore.load(file, key);
        build(mod, loaded.state());
        Debug.logInternal(tag() + ": " + (loaded.resumed() ? "the memory of " + key + " loaded, " + state.visitedCells.size()
                + " cells, " + (goal == Goal.FORTRESS ? state.fortress.size() + " fortresses"
                : (planner.forest(goal) != null ? "a forest known" : "no forest known")) : "a fresh memory for " + key));
    }

    private void build(AltoClef mod, RunState s) {
        state = s;
        NetherConfig n = new NetherConfig();
        planner = new NetherSweepPlanner(state, n);
        planner.setGround(new NetherGround(mod, () -> n.waypointShiftBlocks));
        planner.setLog(Debug::logInternal);
        // the cells nearest the portal the buddy came in by first (anchor), none past RINGS of its cell
        planner.leashToPortal(RINGS);
        walk.reset();
        handed = null;
        startedAt = mod.getWorld().getGameTime();
        find = new FindNetherStructureTask(planner, goal, () -> (mod.getWorld().getGameTime() - startedAt) / 20.0);
    }

    private void forget(AltoClef mod, String proof) {
        Debug.logInternal(tag() + ": the world of " + key + " changed (" + proof + "), its memory forgotten");
        RunState fresh = new RunState();
        fresh.fingerprint = key;
        build(mod, fresh);
        save(mod, true);
    }

    // the proofs that the world is another one; the seed is none of them
    private void checkWorld(AltoClef mod) {
        Level level = mod.getWorld();
        long now = level.getGameTime();
        if (state.phaseEnteredGameTime > 0 && now + TIME_SLACK < state.phaseEnteredGameTime) {
            forget(mod, "the game time went back from " + state.phaseEnteredGameTime + " to " + now);
            return;
        }
        state.phaseEnteredGameTime = Math.max(state.phaseEnteredGameTime, now);
        for (RunState.Pos f : state.fortress) {
            BlockPos at = new BlockPos(f.x, f.y, f.z);
            if (!level.hasChunk(at.getX() >> 4, at.getZ() >> 4) || !mod.getChunkTracker().isChunkLoaded(at)) continue;
            if (!bricksNear(level, at)) {
                forget(mod, "the fortress at " + f.x + " " + f.y + " " + f.z + " is loaded and has none of its blocks");
                return;
            }
        }
    }

    private static boolean bricksNear(Level level, BlockPos at) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 2, 2))) {
            var b = level.getBlockState(p);
            if (b.is(Blocks.NETHER_BRICKS) || b.is(Blocks.NETHER_BRICK_FENCE) || b.is(Blocks.NETHER_BRICK_STAIRS)) return true;
        }
        return false;
    }

    // what the tracker knows of fortresses and bastions, one kind a scan, into the planner (and the memory)
    void scan(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        // (a bug fix of 14 Nov 2026: lastScan starts at Long.MIN_VALUE, and now - Long.MIN_VALUE overflowed to "a moment
        // ago", so the scan never ran; Recent)
        if (!Recent.due(now, lastScan, SCAN_TICKS)) return;
        lastScan = now;
        if (goal != Goal.FORTRESS) {
            // (forest_sweep) a forest sweep reports its own forest only
            if (planner.scan(s -> NetherPhase.seen(mod, s, planner), NetherSweepPlanner.sightOf(goal))) {
                RunState.Pos f = planner.forest(goal);
                Debug.logInternal(String.format(java.util.Locale.ROOT, "%s: a forest seen at %d %d %d, %.0f blocks off", tag(),
                        f.x, f.y, f.z, Math.sqrt(mod.getPlayer().blockPosition().distSqr(new BlockPos(f.x, f.y, f.z)))));
                save(mod, true);
            } else {
                save(mod, false);
            }
            return;
        }
        Sight sight = rotation++ % 2 == 0 ? Sight.FORTRESS : Sight.BASTION;
        if (planner.scan(s -> NetherPhase.seen(mod, s, planner), sight)) save(mod, true);
        else {
            save(mod, false);
            if (sight == Sight.FORTRESS) floorUnseen(mod, now);
        }
    }

    // (a log line, 14 Dec 2026) a sweep walked 3.5 minutes on a fortress's floor and never reported it (realfort-bijt-proef
    // r1): when the feet stand on a fortress block and the scan found none, say what the tracker knows, once a minute
    private long lastFloorLog = Long.MIN_VALUE;

    // ---- (Tuning fortress_floor_sighting, a fault fix of 14 Dec 2026, on) the floor under the feet is a sighting of its
    // fortress when the scan has none: a sweep walked 3.5 minutes on a fortress floor (realfort-bijt-proef r1), and another
    // stood four times on bricks while the tracker's 75 fortress blocks lay 170 to 374 away (realfort-ghastvloer-proef r1).
    // a crowd of FLOOR_CROWD fortress blocks within 3 of the floor, each with an open face while the anti-xray runs (it sends
    // the hidden kinds truthfully only there), so the buddy's own bridges (7 in the box for one, 13 for two crossing, 14 for a
    // two-wide one) are none; reported as the scan reports one, and a fortress given up stays given up (reportFortress refuses
    // it within EXHAUSTED_BLOCKS)
    static final int FLOOR_CROWD = 16;
    static final int FLOOR_BOX = 3;

    static boolean floorSightingOn() {
        return adris.altoclef.util.helpers.Tuning.get("fortress_floor_sighting", 0) > 0;
    }

    // the fortress blocks shown within FLOOR_BOX of the floor (two up and down)
    static int floorCrowd(BlockPos floor, java.util.function.Predicate<BlockPos> shownFortress) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-FLOOR_BOX, -2, -FLOOR_BOX), floor.offset(FLOOR_BOX, 2, FLOOR_BOX))) {
            if (shownFortress.test(p)) n++;
        }
        return n;
    }

    private static boolean fortressBlock(net.minecraft.world.level.block.state.BlockState b) {
        return b.is(Blocks.NETHER_BRICKS) || b.is(Blocks.NETHER_BRICK_FENCE) || b.is(Blocks.NETHER_BRICK_STAIRS);
    }

    private void floorUnseen(AltoClef mod, long now) {
        boolean sighting = floorSightingOn();
        boolean logDue = Recent.due(now, lastFloorLog, 1200);
        if (!sighting && !logDue) return;
        BlockPos feet = mod.getPlayer().blockPosition();
        Level level = mod.getWorld();
        BlockPos floor = null;
        for (int dy = 1; dy <= 2 && floor == null; dy++) {
            if (fortressBlock(level.getBlockState(feet.below(dy)))) floor = feet.below(dy);
        }
        if (floor == null) return;
        RunState.Pos at = new RunState.Pos(floor.getX(), floor.getY(), floor.getZ());
        boolean ax = adris.altoclef.util.helpers.AntiXray.on();
        Dimension dim = WorldHelper.getCurrentDimension();
        int crowd = floorCrowd(floor, p -> fortressBlock(level.getBlockState(p)) && (!ax || adris.altoclef.util.helpers.AntiXray.exposed(dim, p, level)));
        if (sighting && crowd >= FLOOR_CROWD && planner.report(Sight.FORTRESS, at)) {
            Debug.logInternal(String.format(java.util.Locale.ROOT,
                    "fortress sweep: standing on a fortress floor at %d %d %d that no scan saw (%d of its blocks round it): reported",
                    floor.getX(), floor.getY(), floor.getZ(), crowd));
            save(mod, true);
            return;
        }
        if (!logDue) return;
        lastFloorLog = now;
        var known = mod.getBlockTracker().getKnownLocations(NetherPhase.FORTRESS);
        double nearest = known.stream().mapToDouble(p -> Math.sqrt(p.distSqr(feet))).min().orElse(-1);
        Debug.logInternal(String.format(java.util.Locale.ROOT,
                "fortress sweep: standing on %s at %d %d %d and no sighting: the tracker knows %d fortress blocks (nearest %.0f), given up near: %s, tracking: %s, unreachable: %s, crowd %d",
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(floor).getBlock()).getPath(),
                floor.getX(), floor.getY(), floor.getZ(), known.size(), nearest, planner.isGivenUp(at),
                mod.getBlockTracker().isTracking(Blocks.NETHER_BRICKS), mod.getBlockTracker().unreachable(floor), crowd));
    }

    private void save(AltoClef mod, boolean now) {
        long t = mod.getWorld().getGameTime();
        // (the same overflow as lastScan: a save that was not forced never ran)
        if (!now && !Recent.due(t, lastSave, 1200)) return;
        lastSave = t;
        RunStateStore.save(file, state);
    }

    // the blocks the sightings need tracked while the sweep runs
    static void track(AltoClef mod, boolean on) {
        if (on) {
            mod.getBlockTracker().trackBlock(NetherPhase.FORTRESS);
            mod.getBlockTracker().trackBlock(NetherPhase.BASTION);
        } else {
            mod.getBlockTracker().stopTracking(NetherPhase.FORTRESS);
            mod.getBlockTracker().stopTracking(NetherPhase.BASTION);
        }
    }

    // (forest_sweep) the blocks a forest sweep's sighting needs tracked while it runs
    static void trackForest(AltoClef mod, Goal goal, boolean on) {
        net.minecraft.world.level.block.Block[] floor = goal == Goal.CRIMSON ? NetherPhase.CRIMSON : NetherPhase.WARPED;
        if (on) {
            mod.getBlockTracker().trackBlock(floor);
        } else {
            mod.getBlockTracker().stopTracking(floor);
        }
    }

    // (forest_sweep) a forest sweep's step: the walk through the next cell while no forest is known, then the walk to the forest
    // it saw. null once the buddy stands within FOREST_ARRIVE of that forest (forestReached) or when the sweep gave up
    // (failed()). a walk to the forest that stalls (the fortress walk's clock) gives that forest up, and the sweep walks on
    Task forestStep(AltoClef mod) {
        anchor(mod);
        long now = mod.getWorld().getGameTime();
        // (each pass either returns or gives up the forest, so it ends)
        while (true) {
            RunState.Pos f = planner.forest(goal);
            if (f == null) break;
            double d = flatDistance(mod, f);
            if (d <= FOREST_ARRIVE) {
                walk.reset();
                return null;
            }
            walk.sheltered(shelterTicks(mod));
            boolean stalled = adris.altoclef.util.helpers.Tuning.get("sweep_walk_detour", 1) > 0
                    ? walk.stalled(f, d, mod.getPlayer().getX(), mod.getPlayer().getZ(), now) : walk.stalled(f, d, now);
            if (!stalled) return new GetToXZTask(f.x, f.z, FOREST_ARRIVE);
            Debug.logInternal(tag() + ": the forest at " + f.x + " " + f.y + " " + f.z + " given up, the walk to it came no closer than "
                    + Math.round(walk.best()) + " blocks, " + Math.round(d) + " blocks off");
            planner.giveUpForest(goal, f);
            walk.reset();
            save(mod, true);
        }
        walk.reset();
        if (find.failure() != null) return null;
        return find;
    }

    // (forest_sweep) the forest the sweep saw when the buddy stands within FOREST_ARRIVE of it, else null
    RunState.Pos forestReached(AltoClef mod) {
        RunState.Pos f = planner.forest(goal);
        return f != null && flatDistance(mod, f) <= FOREST_ARRIVE ? f : null;
    }

    private static double flatDistance(AltoClef mod, RunState.Pos f) {
        return Math.hypot(mod.getPlayer().getX() - (f.x + 0.5), mod.getPlayer().getZ() - (f.z + 0.5));
    }

    // the sweep's step: null when a fortress is known near (the old search takes it from there), else the walk to a
    // remembered one or through the next cell; failed() when the sweep gave up
    Task step(AltoClef mod) {
        anchor(mod);
        BlockPos me = mod.getPlayer().blockPosition();
        long now = mod.getWorld().getGameTime();
        // (each pass either returns or gives up one fortress, so it ends)
        while (true) {
            Optional<RunState.Pos> known = state.fortress.stream().filter(f -> !planner.isGivenUp(f))
                    .min(java.util.Comparator.comparingDouble(f -> me.distSqr(new BlockPos(f.x, f.y, f.z))));
            if (known.isEmpty()) break;
            RunState.Pos f = known.get();
            double d = Math.sqrt(me.distSqr(new BlockPos(f.x, me.getY(), f.z)));
            HandOver.Verdict v = hand.decide(f, d, HandOver.on());
            if (v == HandOver.Verdict.GIVE_UP) {
                giveUp(mod, f, "taken back from the old search " + HandOver.MAX_TAKE_BACKS + " times, its walk never got there ("
                        + Math.round(d) + " blocks off)");
                continue;
            }
            if (v == HandOver.Verdict.HAND) {
                if (!f.equals(handed)) walk.reset();
                handed = f;
                return null;
            }
            if (handed != null && v == HandOver.Verdict.TAKE_BACK) {
                Debug.logInternal("fortress sweep: the fortress at " + f.x + " " + f.y + " " + f.z + " taken back from the old search, "
                        + Math.round(d) + " blocks off (" + hand.takeBacks() + " of " + HandOver.MAX_TAKE_BACKS + ")");
            }
            handed = null;
            int before = walk.shelters();
            walk.sheltered(shelterTicks(mod));
            boolean stalled = adris.altoclef.util.helpers.Tuning.get("sweep_walk_detour", 1) > 0
                    ? walk.stalled(f, d, mod.getPlayer().getX(), mod.getPlayer().getZ(), now) : walk.stalled(f, d, now);
            if (walk.shelters() > before) {
                Debug.logInternal("fortress sweep: the walk to the fortress at " + f.x + " " + f.y + " " + f.z + " broken by the ghast shelter, "
                        + walk.shelters() + " of " + WALK_MAX_SHELTERS + " in a row, " + Math.round(d) + " blocks off (sweep_shelter_gaps)");
            }
            if (!stalled) return new GetToXZTask(f.x, f.z);
            String why = "the walk to it came no closer than " + Math.round(walk.best()) + " blocks "
                    + (walk.shelters() >= WALK_MAX_SHELTERS ? "between " + walk.shelters() + " ghast shelters in a row (sweep_shelter_gaps)"
                    : walk.gaps() >= WALK_MAX_GAPS ? "between " + walk.gaps() + " breaks in a row (sweep_walk_gaps)"
                    : walk.capped() ? "in " + WALK_CAP_TICKS / 20 / 60 + " minutes of walking (sweep_walk_detour)"
                    : "in " + WALK_STALL_TICKS / 20 + " s")
                    + ", " + Math.round(d) + " blocks off";
            // (Tuning sweep_walk_park, on) the first time: parked, offered again once a cell is swept with no other fortress
            // (NetherSweepPlanner.parkFortress)
            if (adris.altoclef.util.helpers.Tuning.get("sweep_walk_park", 1) > 0 && planner.canPark(f)) {
                Debug.logInternal("fortress sweep: the fortress at " + f.x + " " + f.y + " " + f.z + " parked, " + why
                        + "; offered again once a cell is swept with no other fortress (sweep_walk_park)");
                planner.parkFortress(f);
                walk.reset();
                if (f.equals(handed)) handed = null;
                save(mod, true);
            } else {
                giveUp(mod, f, why);
            }
        }
        walk.reset();
        handed = null;
        if (find.failure() != null) return null;
        return find;
    }

    // (sweep_shelter_gaps) the ticks the ghast shelter has held the wheel, for the walk's clock; 0 switched off
    private static long shelterTicks(AltoClef mod) {
        return adris.altoclef.util.helpers.Tuning.get("sweep_shelter_gaps", 0) <= 0 || mod.getGhastShelterChain() == null ? 0
                : mod.getGhastShelterChain().heldTicks();
    }

    // the portal the buddy came in by is the sweep's anchor (state.netherPortal, kept in the memory): its cells nearest it
    // first, none past RINGS. with no portal known (a drill's start is a teleport), where the sweep began. a portal used later
    // in another cell is another way in: the sweep starts again round it, its cells, fortresses and give-ups kept
    private void anchor(AltoClef mod) {
        BlockPos in = mod.getMiscBlockTracker().getLastUsedNetherPortal(Dimension.NETHER).orElse(null);
        RunState.Pos was = state.netherPortal;
        if (was != null && (in == null || NetherComplexGrid.cellOf(in.getX(), in.getZ()).equals(NetherComplexGrid.cellOf(was.x, was.z)))) {
            return;
        }
        BlockPos at = in != null ? in : mod.getPlayer().blockPosition();
        if (was != null) {
            // a fresh planner and search, so a give-up round the old portal does not hold round this one
            build(mod, state);
        }
        state.netherPortal = new RunState.Pos(at.getX(), at.getY(), at.getZ());
        Debug.logInternal(tag() + ": anchored at " + (in != null ? "the portal the buddy came in by" : "where the sweep began, no portal known")
                + " at " + at.toShortString() + ", cell " + NetherComplexGrid.cellOf(at.getX(), at.getZ()).key() + " and the cells round it"
                + (was != null ? " (was " + was.x + " " + was.z + ")" : ""));
        save(mod, true);
    }

    // a remembered fortress given up: the planner forgets it (and every sighting of the same fortress) and the sweep walks on
    // to its next cell
    private void giveUp(AltoClef mod, RunState.Pos f, String why) {
        Debug.logInternal("fortress sweep: the fortress at " + f.x + " " + f.y + " " + f.z + " given up, " + why);
        planner.giveUpFortress(f);
        walk.reset();
        if (f.equals(handed)) handed = null;
        save(mod, true);
    }

    // the remembered fortress the last step left to the old search, null with none
    RunState.Pos handedOver() {
        return handed;
    }

    // (Tuning sweep_hand_reseed, a fault fix of 13 Dec 2026, on) the old search keeps its searcher through an interruption
    // (chunk_search_keep), so a fortress handed to it after a camp_stall drop had it walk on toward the dropped fortress's
    // chunks: at b4 its kept searcher, born at spawner A, headed for chunks about 400 blocks north while the sweep had handed
    // it a sighting 64 blocks south; the sweep took the fortress back three times as the buddy followed the old search away,
    // and gave it up (cascade t2d r6, 0 rods). a handed fortress whose old search heads for a chunk past HandOver.KEEP from it
    // starts that search afresh round the buddy. pure, for the test
    static boolean reseedOldSearch(boolean on, int fortressX, int fortressZ, int chunkX, int chunkZ) {
        if (!on) return false;
        double dx = chunkX * 16 + 8 - fortressX, dz = chunkZ * 16 + 8 - fortressZ;
        return Math.hypot(dx, dz) > HandOver.KEEP;
    }

    static boolean reseedOn() {
        return adris.altoclef.util.helpers.Tuning.get("sweep_hand_reseed", 0) > 0;
    }

    // the old search lost the fortress the sweep handed it (its chunk search dropped, sea_stuck_drop_chunk): given up here too,
    // so the next step walks on to the sweep's next cell instead of handing the same fortress over again
    void oldSearchDropped(AltoClef mod, String why) {
        if (handed != null) giveUp(mod, handed, why);
    }

    // (camp_stall) the old search dropped a blaze spawner for the run: the fortress round it is given up to the sweep, so the
    // sweep does not walk back to it or hand it to the old search again; one the sweep never saw is kept as given up, so its
    // bricks seen later are not taken for a new fortress. only with the sweep on, in the nether
    static void fortressDropped(AltoClef mod, BlockPos spawner, String why) {
        if (adris.altoclef.util.helpers.Tuning.get("fortress_sweep", 0) <= 0 || WorldHelper.getCurrentDimension() != Dimension.NETHER) return;
        ObtainSweep s = of(mod);
        int before = s.state.fortress.size();
        RunState.Pos at = new RunState.Pos(spawner.getX(), spawner.getY(), spawner.getZ());
        s.planner.dropFortressNear(at, adris.altoclef.util.helpers.Tuning.get("sweep_drop_cell", 0) > 0);
        if (s.handed != null && s.planner.isGivenUp(s.handed)) s.handed = null;
        s.walk.reset();
        Debug.logInternal("fortress sweep: the spawner at " + spawner.toShortString() + " dropped by the old search (" + why + "), "
                + (before - s.state.fortress.size()) + " of " + before + " remembered fortress sightings given up with it");
        s.save(mod, true);
    }

    // (Tuning sweep_stuck_park, a fix of 26 Dec 2026, on) a second sea-stuck walk back from the same stand while the sweep walks to a
    // sighted fortress: the sighting is parked at once, or given up when it was parked before, as its clock did after a minute. at b6
    // the walk over the lava sea ended on the same stand 3 to 7 times, every 15 s (12 of 14 runs of realfort-zoekpunt-proef). what
    // was done with it, for the log, or null when no such walk is under way
    public static String stuckAgain(AltoClef mod) {
        if (adris.altoclef.util.helpers.Tuning.get("sweep_stuck_park", 0) <= 0
                || adris.altoclef.util.helpers.Tuning.get("fortress_sweep", 0) <= 0
                || WorldHelper.getCurrentDimension() != Dimension.NETHER) return null;
        ObtainSweep s = of(mod);
        if (!(s.walk.walkingTo(mod.getWorld().getGameTime()) instanceof RunState.Pos f)) return null;
        if (s.handed != null || s.planner.isGivenUp(f) || !s.state.fortress.contains(f)) return null;
        String at = f.x + " " + f.y + " " + f.z;
        if (adris.altoclef.util.helpers.Tuning.get("sweep_walk_park", 1) > 0 && s.planner.canPark(f)) {
            s.planner.parkFortress(f);
            s.walk.reset();
            s.save(mod, true);
            return "the fortress sighted at " + at + " parked";
        }
        s.giveUp(mod, f, "the walk to it went back from the same stand again (sweep_stuck_park)");
        return "the fortress sighted at " + at + " given up";
    }

    // (fortress_sweep) the walk to one remembered fortress: stalled once it gained no WALK_GAIN blocks on its best distance in
    // WALK_STALL_TICKS of its own ticks. a gap between two ticks longer than WALK_GAP_TICKS is no walking time, and whatever
    // took the wheel moved the buddy, so the best starts again from where the walk goes on. pure, for the test
    //
    // (Tuning sweep_walk_gaps, a fix of 2 Dec 2026, on) a gap keeps the best, the closest the walk ever came, and starts the
    // stall clock again; WALK_MAX_GAPS gaps in a row with no new best between them end the walk. with the best started again
    // at each gap, a walk that something took the wheel from over and over could never stall: at fortress 6 of set b the
    // walk to a remembered fortress 160 blocks across the lava sea ended on the buddy's own bridge tip, the sea-stuck retreat
    // took it 50 blocks back every 30 s, each walk out gained more than WALK_GAIN on the best begun at the retreat, and it
    // went on 20 minutes to the stall (cascade t1-bf4e-proef runs 25 and 40, 37 and 44 retreats)
    static final class WalkClock {
        private final boolean gapsKept;
        private Object target;
        private double best;
        private long stall;
        private long at;
        private int gaps;
        // (sweep_shelter_gaps) the shelter's ticks as of this tick and of the walk's last one, and the gaps it made in a row
        private long sheltered;
        private long shelteredAt;
        private int shelters;
        // (sweep_walk_detour) the window the detour is judged over: where and when it began, the stall ticks inside it, and the
        // walking ticks since the last new best (the cap)
        private double wx = Double.NaN;
        private double wz = Double.NaN;
        private long wAt;
        private long windowStall;
        private long sinceBest;
        private boolean capped;

        WalkClock() {
            this(false);
        }

        WalkClock(boolean gapsKept) {
            this.gapsKept = gapsKept;
        }

        // the ghast shelter's ticks so far, told before each tick of the walk
        void sheltered(long ticks) {
            sheltered = ticks;
        }

        int shelters() {
            return shelters;
        }

        // one tick of the walk to target, d blocks off at game tick now. true once it has stalled
        boolean stalled(Object target, double d, long now) {
            return stalled(target, d, Double.NaN, Double.NaN, now);
        }

        // (Tuning sweep_walk_detour, a fix of 12 Dec 2026, on) the same with the buddy's x and z: stall time counts only in a
        // window of DETOUR_WINDOW ticks in which the buddy got less than DETOUR_MOVE blocks from where the window began, so
        // pacing on a rim still counts and a detour round a sea does not; WALK_CAP_TICKS of walking with no new best end the
        // walk whatever it does. the 60 s clock alone gave up fortress a1, sighted 161 blocks off across the lava sea, while
        // the walk went round the sea, and the sweep never came back to the only fortress near (realfort-t2c r31). with no
        // position (NaN) the clock is as before
        boolean stalled(Object target, double d, double x, double z, long now) {
            boolean detour = !Double.isNaN(x) && !Double.isNaN(z);
            long inShelter = sheltered - shelteredAt;
            shelteredAt = sheltered;
            if (!target.equals(this.target)) {
                this.target = target;
                best = d;
                stall = 0;
                at = now;
                gaps = 0;
                shelters = 0;
                window(x, z, now);
                sinceBest = 0;
                capped = false;
                return false;
            }
            long step = now - at;
            at = now;
            if (step < 0 || step > WALK_GAP_TICKS) {
                window(x, z, now);
                if (!gapsKept) {
                    best = d;
                    return false;
                }
                // (sweep_shelter_gaps) most of the gap was the ghast shelter's: the stall clock goes on from where it was
                if (step > 0 && inShelter * 2 >= step) return ++shelters >= WALK_MAX_SHELTERS;
                stall = 0;
                return ++gaps >= WALK_MAX_GAPS;
            }
            if (d <= best - WALK_GAIN) {
                best = d;
                stall = 0;
                gaps = 0;
                shelters = 0;
                window(x, z, now);
                sinceBest = 0;
                return false;
            }
            if (!detour) {
                stall += step;
                return stall >= WALK_STALL_TICKS;
            }
            sinceBest += step;
            if (sinceBest >= WALK_CAP_TICKS) {
                capped = true;
                return true;
            }
            windowStall += step;
            boolean moved = Math.hypot(x - wx, z - wz) >= DETOUR_MOVE;
            if (now - wAt >= DETOUR_WINDOW) {
                if (!moved) stall += windowStall;
                window(x, z, now);
                return stall >= WALK_STALL_TICKS;
            }
            return stall + (moved ? 0 : windowStall) >= WALK_STALL_TICKS;
        }

        private void window(double x, double z, long now) {
            wx = x;
            wz = z;
            wAt = now;
            windowStall = 0;
        }

        // whether the last stall was the cap (WALK_CAP_TICKS with no new best), not the stall clock
        boolean capped() {
            return capped;
        }

        double best() {
            return best;
        }

        // what the walk goes to, while it is under way at tick now: null with none, or when it last ticked longer ago than a gap
        Object walkingTo(long now) {
            return target != null && now >= at && now - at <= WALK_GAP_TICKS ? target : null;
        }

        int gaps() {
            return gaps;
        }

        void reset() {
            target = null;
        }
    }

    // (Tuning sweep_hand_keep, a fix of 1 Dec 2026, on) the hand-over of a remembered fortress to the old search, with a margin.
    // at one line (WALK_TO_REMEMBERED) both ways, the old search's walk along a lava sea's shore crossed it at every step: at
    // 63.8 blocks the old search, at 64.7 the sweep's walk back to the rim, about once a second for 13 minutes, till the
    // stall (fortress a3, two of four runs of realfort-vuur2-proef-mc1, 1 Dec 2026); the walk's 60 s clock was reset at each
    // hand-over, so it never ran out. now a fortress handed over stays the old search's while it is within KEEP; past KEEP the
    // sweep takes it back, and the MAX_TAKE_BACKS-th take-back of the same fortress gives it up (the old search cannot get
    // there from here, nor the sweep's walk). switched off: the one line as before. pure, for the test
    static final class HandOver {
        // a fortress handed over stays the old search's within this many blocks (twice the hand-over line)
        static final int KEEP = 2 * WALK_TO_REMEMBERED;
        static final int MAX_TAKE_BACKS = 3;

        enum Verdict {
            // the old search's (the step returns null)
            HAND,
            // the sweep walks to it, never handed or not handed now
            WALK,
            // the sweep walks to it, taken back from the old search this step
            TAKE_BACK,
            // given up: taken back MAX_TAKE_BACKS times
            GIVE_UP
        }

        private Object handed;
        private Object counted;
        private int takeBacks;

        static boolean on() {
            return adris.altoclef.util.helpers.Tuning.get("sweep_hand_keep", 0) > 0;
        }

        // the nearest remembered fortress f, d blocks off this step
        Verdict decide(Object f, double d, boolean on) {
            if (!on) {
                handed = d <= WALK_TO_REMEMBERED ? f : null;
                return handed != null ? Verdict.HAND : Verdict.WALK;
            }
            if (f.equals(handed)) {
                if (d <= KEEP) return Verdict.HAND;
                handed = null;
                if (!f.equals(counted)) {
                    counted = f;
                    takeBacks = 0;
                }
                if (++takeBacks >= MAX_TAKE_BACKS) {
                    counted = null;
                    takeBacks = 0;
                    return Verdict.GIVE_UP;
                }
                return Verdict.TAKE_BACK;
            }
            if (d <= WALK_TO_REMEMBERED) {
                handed = f;
                return Verdict.HAND;
            }
            handed = null;
            return Verdict.WALK;
        }

        int takeBacks() {
            return takeBacks;
        }
    }

    // ---- (forest_sweep) which forest an order's blocks grow in (26.3 worldgen): a block of one forest only names that forest;
    // shroomlight alone (a huge fungus's, either forest's) the crimson one, the commoner; crimson roots also grow in the soul
    // sand valley, so they name none. null when the blocks name no forest or both. pure, for the test
    static final java.util.Set<String> CRIMSON_ONLY = java.util.Set.of("crimson_stem", "crimson_hyphae", "crimson_nylium",
            "crimson_fungus", "weeping_vines", "weeping_vines_plant", "nether_wart_block");
    static final java.util.Set<String> WARPED_ONLY = java.util.Set.of("warped_stem", "warped_hyphae", "warped_nylium",
            "warped_fungus", "warped_roots", "twisting_vines", "twisting_vines_plant", "warped_wart_block");

    static Goal forestFor(java.util.Collection<String> blockPaths) {
        boolean crimson = false, warped = false, shroomlight = false;
        for (String path : blockPaths) {
            String p = path.startsWith("minecraft:") ? path.substring("minecraft:".length()) : path;
            crimson |= CRIMSON_ONLY.contains(p);
            warped |= WARPED_ONLY.contains(p);
            shroomlight |= p.equals("shroomlight");
        }
        if (crimson && warped) return null;
        if (crimson) return Goal.CRIMSON;
        if (warped) return Goal.WARPED;
        return shroomlight ? Goal.CRIMSON : null;
    }

    boolean failed() {
        return find.failure() != null;
    }

    String failure() {
        return find.failure();
    }
}
