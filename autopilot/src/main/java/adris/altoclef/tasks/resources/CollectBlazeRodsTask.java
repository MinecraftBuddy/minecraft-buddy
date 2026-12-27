package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.speedrun.gamer.NetherPick;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.container.BrewFireResistanceTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.PutOutFireTask;
import adris.altoclef.tasks.movement.DefaultGoToDimensionTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.movement.SearchChunkForBlockTask;
import adris.altoclef.tasksystem.Task;
import baritone.api.utils.Dimension;
import adris.altoclef.ui.HudText;
import adris.altoclef.tasks.speedrun.gamer.DeathZones;
import adris.altoclef.util.helpers.BlazeCover;
import adris.altoclef.util.helpers.BlazeFightRules;
import adris.altoclef.util.helpers.FightOpenRules;
import adris.altoclef.util.helpers.LavaShore;
import adris.altoclef.util.helpers.SafeStand;
import adris.altoclef.util.helpers.PotionHelper;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.BrewRules;
import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.CliffAvoidance.Cells;
import adris.altoclef.util.helpers.RunZones;
import adris.altoclef.util.helpers.WorldHelper;
import java.util.List;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public class CollectBlazeRodsTask extends ResourceTask {

    // blazes spawn within 4 sideways of the spawner, standing this close keeps every new one in reach
    private static final double CAMP_RADIUS = 2;
    // close enough to the camp cell (it is a standable cell, not a spawner block)
    private static final double CAMP_SPOT_RADIUS = 1.5;
    // (Tuning camp_corner_giveup) how long a walk to a corner camp may come no closer before the corner is dropped, campWalk
    private static final double CAMP_CORNER_S = 30;
    private static final double PILLBOX_RADIUS = 2.5;
    // (at 12 the rods outside the box lay till they despawned, a blaze was always that near: 12 blazes killed for 1 rod and for
    // 0, realfort-a-bent-i runs 2 and 4. Tuning pillbox_quiet, the default the rod drills' yardstick plays)
    private static final double PILLBOX_QUIET = 3;
    private final int _count;
    // by bricks that show (an anti-xray fakes hidden ones in nearly every chunk: from 8 Nov 2026 on the rig, "New searcher"
    // at a median 16 blocks from the buddy against 161 before)
    private final Task _searcher = SearchChunkForBlockTask.exposed(Blocks.NETHER_BRICKS);
    // the fight logic lives in there. this task used to just camp, silently, while blazes it had decided not to see shot at it
    private final BlazeFight _fight = new BlazeFight();
    // fire resistance from the kit's water bottles: fire was over half the nether's damage, and the blazes' fireballs, lava and
    // the burning are all fire. the wart and the cream are taken as they come along, never a trip of their own
    private final BrewFireResistanceTask _brew = new BrewFireResistanceTask(BrewRules.BATCH);
    // (Tuning cream_range, here and in CollectMagmaCreamTask: one default, the one the brew drills played)
    static final double CREAM_RANGE = 48;
    // (Tuning cream_pickup_any) how far a cream drop is walked to while the trade is under way: no walk off a barter
    static final double CREAM_TRADE_RANGE = 8;
    // (a count of the cubes about while the cream is wanted, every 20 s: how many, how far, why each was left; game ticks)
    private static final int CREAM_LOG_TICKS = 400;
    private int _creamLogAt = -1;
    private static final double WART_RANGE = 48;
    // once begun the brew is seen through: the stand and its powder take the two rods, and a gate that counted them again let go
    // of it with the stand standing and the bottles still in the bag. a brew that takes this long (the fights in between
    // count) is given up, the rods matter more (game ticks)
    private static final int BREW_BUDGET_TICKS = 8 * 60 * 20;
    private int _brewSince = -1;
    private boolean _brewGaveUp;
    // since when the brew has had no cream nor ball in the bag (game ticks; -1 while it has one), and how long that must last
    private long _creamGoneSince = -1;
    private static final long CREAM_GONE_TICKS = 100;
    // the buddy's fork, Tuning brew_box: the brew walled in (BrewBoxTask), made when a brew begins; null with the tuning off
    private BrewBoxTask _brewBox;
    // a fight has the brew's ticks now (logged once per take over)
    private boolean _brewCutOff;
    // the buddy's fork, Tuning box_home (BoxHomeRules): the standing box holds the buddy this tick (it stands and the order's
    // rods are not all in), the sealed heal under way (a BrewBoxTask in heal mode: the look out walled, the wait in the back
    // cell, the wall broken), the tick a failed seal may be tried again, the errands said skipped for this box, the spawner
    // whose pack was said not waited for, and the rod trip (homeRodFetch)
    private boolean _homeHolds;
    private BrewBoxTask _healBox;
    private long _healRetryAt = Long.MIN_VALUE;
    private float _healBeganHp;
    private final java.util.Set<String> _homeSaid = new java.util.HashSet<>();
    private BlazePillboxTask _homeSaidFor;
    private BlockPos _homePackSaidFor;
    // the rod a trip out is for (null with none), the tick it began, the buddy's best health on it and the rods in the bag
    // then, whether the buddy was seen out of the box on it; a trip over whose way back is still to be said (the tick it
    // began, -1 for none); the tick the last trip ended by a hit; the rods let go for this box and the rods said left (id
    // and reason)
    private net.minecraft.world.entity.item.ItemEntity _trip;
    private long _tripAt = -1;
    private float _tripBestHp;
    private int _tripRods;
    private boolean _tripOut;
    private long _tripBackFrom = -1;
    private long _tripHitAt = Long.MIN_VALUE / 2;
    private final java.util.Set<Integer> _rodsLetGo = new java.util.HashSet<>();
    private final java.util.Set<String> _rodLeftSaid = new java.util.HashSet<>();
    // a seal that failed waits this long before the next (ticks)
    static final long HEAL_RETRY_TICKS = 600;
    // the buddy's fork, Tuning fr_trade: the barter for the first fire resistance, one per order (kept through interruptions);
    // null with the tuning off
    private FireResTrade _frTrade;
    // (Tuning route_trade_fire) the trade ended with the fire for every rod: kept for the order, said once
    private boolean _tradeFireDone;

    // (Tuning route_base_fire) the fire resistance in the bag at the order's first tick, as ticks of the effect; -1 not read yet
    private int _baseFire = -1;

    private boolean tradeFireDone(AltoClef mod) {
        // (Tuning route_base_fire, seconds, 900 by default; steering 212 of 28 Nov 2026: an order from a stocked base takes the
        // base's potions along) with that much fire resistance in the bag at the order's start: no trade, no wart, no cream, no
        // brew, every rod under the bag's potions, as route_trade_fire after a trade
        if (!_tradeFireDone && adris.altoclef.util.helpers.RouteRules.baseFireDone(_baseFire, adris.altoclef.util.helpers.RouteRules.baseFireTicks())) {
            _tradeFireDone = true;
            Debug.logInternal("route: fire resistance for " + adris.altoclef.util.helpers.RouteRules.clock(_baseFire)
                    + " in the bag at the order's start (at least " + adris.altoclef.util.helpers.RouteRules.clock(adris.altoclef.util.helpers.RouteRules.baseFireTicks())
                    + "): no trade, no wart, no cream, no brew");
        }
        if (!_tradeFireDone && _frTrade != null && _frTrade.fireEnough()) {
            _tradeFireDone = true;
            Debug.logInternal("route: the trade gave fire resistance for " + adris.altoclef.util.helpers.RouteRules.clock(_frTrade.fireAtEnd())
                    + " (the target " + adris.altoclef.util.helpers.RouteRules.clock(adris.altoclef.util.helpers.RouteRules.tradeFireTicks())
                    + "): no wart, no cream, no brew");
        }
        return _tradeFireDone;
    }
    // the buddy's fork, Tuning brew_errand (on by default since the route, steering 118): the cream and the wart fetched on an errand of their own before the
    // spawner fight, brewErrand. under way, ended (one per order, done or given up), the step it is on, when the errand began,
    // its last tick, the step's own ticks and its waiting ticks with nothing in sight (BrewErrandRules.own, noSight), its
    // tasks, the tick the trade was seen over (-1: not yet), and this tick's word to the rest of the tick: brewStep's chance
    // errands held off, the camp not taken (the buddy waits). all of it unused with the switch off
    private boolean _errandOn;
    private boolean _errandEnded;
    private adris.altoclef.util.helpers.BrewErrandRules.Step _errandStep;
    private long _errandAt;
    private long _errandLastTick;
    private long _errandStepTicks;
    private long _errandNoSight;
    private CollectMagmaCreamTask _errandCream;
    private Task _errandWart;
    private long _tradeOverAt = -1;
    private boolean _errandHolds;
    private boolean _errandWaits;
    // ---- the route's errand (Tuning route_errand, on by default, route jar 2; RouteRules): the cream and the wart counts last
    // seen, the errand's ticks since an item was last got (counted once the spawner is known), the ring point the walk is on,
    // its ticks, column and walk, the angle the rings start from, the wart block fetched and its ticks, the wart blocks given
    // up, the last thing the errand said it does, and the no-brew line said
    private int _errandCreamSeen;
    private int _errandWartSeen;
    private long _errandSinceGot;
    private int _errandPoint;
    private long _errandPointTicks;
    private int[] _errandPointAt;
    private adris.altoclef.tasks.movement.GetToXZTask _errandWalk;
    private double _errandFrom = Double.NaN;
    private BlockPos _wartAt;
    // (Tuning wart_hold_reach) the last wart held, kept when the hold drops it, so the same wart picked again keeps its clocks
    private BlockPos _wartLastHeld;
    private long _wartTicks;
    private final java.util.Set<BlockPos> _wartGaveUp = new java.util.HashSet<>();
    // (Tuning wart_room_seen, a fix of 20 Nov 2026, on) the warts whose give-up took their room with them: a wart seen in that room
    // later is out too. the room ban covered only the warts known at the give-up, and two seen after it in the same room were
    // walked at again, 60 s each, from a rim 40 above the fortress with no way down (cascade heel-99 r3, look 181)
    private final java.util.List<BlockPos> _wartRooms = new java.util.ArrayList<>();

    private boolean wartOut(BlockPos p) {
        if (_wartGaveUp.contains(p)) return true;
        if (adris.altoclef.util.helpers.Tuning.get("wart_room_seen", 0) <= 0) return false;
        double r = adris.altoclef.util.helpers.RouteRules.WART_ROOM;
        for (BlockPos g : _wartRooms) {
            if (g.distSqr(p) <= r * r) return true;
        }
        return false;
    }
    // (Tuning route_wart_far, RouteRules.wartFarBegins) the far pass: the game time it began (-1 none) and its brick search
    private long _wartFarAt = -1;
    // (Tuning route_wart_drink, RouteRules.wartDrinks) the fight's walk-aways when the wart held was picked, and the wart the
    // potion went down for (said once)
    private int _wartAwayBase;
    private BlockPos _wartDrankFor;
    private boolean _wartDrunk;
    private Task _wartFarSearch;
    private String _errandActSaid;
    private boolean _noBrewSaid;
    // (Tuning nobrew_cream_reopen) why the no-brew was said, and whether cream got after it brought the brew back once
    private String _noBrewWhy;
    private boolean _noBrewReopened;
    // ---- the wart walk (Tuning route_wart_walk, route jar 6; RouteRules.wartWalkOn): the walk to the wart held (_wartAt) and
    // its break, the nearest the buddy has been to it, the walk's own ticks since a step closer and within the break's range,
    // the tick it last ran (-1: not yet; a gap past BrewErrandRules.GAP_MAX means another task had the buddy, and the
    // nearest counts again from there), and when it last said how far it is. the dead end's clock first running near the
    // spawner, said once (route_errand_near)
    private adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask _wartWalk;
    // the last wart said to be passed over for a zone (Tuning route_away_wall), so the line comes once a wart
    private BlockPos _wartZonedSaid;
    private adris.altoclef.tasks.construction.DestroyBlockTask _wartBreak;
    private double _wartBest;
    private long _wartStall;
    private long _wartNear;
    private long _wartWalkTicks;
    // the distance the walk to the wart held began at (RouteRules.wartWalkCapS)
    private double _wartFrom;
    private long _wartLastTick = -1;
    private long _wartSaidAt;
    private boolean _errandNearSaid;
    // the game tick the route's errand's clock last ran (route_errand_clock, errandClockTick; -1: not yet)
    private long _errandClockAt = -1;
    // ---- the route through the nether (RouteRules, steering 118 to 120): the last phase said; whether this task is an order of
    // rods of its own (the catalogue's: the gamer's nether phase goes on to a plan of its own, with no exit here); the no-potion
    // line asked; the cream hunt on the trade's search and whether one is under way; the brew's pillbox not to be planned again
    // at this spawner, and whether its cornering is awaited; the portals seen in the nether (feet cells, oldest first) and the
    // next look for one; the exit's tasks, where its walk goes and when it began
    private int _routePhase;
    private final boolean _bareOrder;
    private boolean _noPotionSaid;
    private CollectMagmaCreamTask _tradeCream;
    private boolean _tradeCreamOn;
    private BlockPos _routeBoxFailedFor;
    private boolean _routeBoxWaits;
    private final java.util.List<BlockPos> _portalsSeen = new java.util.ArrayList<>();
    private long _portalNoteAt = Long.MIN_VALUE / 2;
    private Task _exitEnter;
    private BlockPos _exitWalkTo;
    private Task _exitWalk;
    // (Tuning portal_relight) the light of a kept portal whose blocks went out
    private final adris.altoclef.util.helpers.PortalRelight.Way _exitRelight = new adris.altoclef.util.helpers.PortalRelight.Way();
    private long _exitAt = -1;
    // (Tuning route_exit_first) the exit's own ticks and its last tick, the walk's best distance to its portal and its ticks
    // with no progress, the way to that portal (RouteRules.exitWay), the portals passed over, the potion's line said, and the
    // blaze in reach fought on the way
    private long _exitTicks;
    private long _exitTickAt = -1;
    private Double _exitBest;
    private long _exitStall;
    private int _exitWay;
    private final java.util.Set<BlockPos> _exitPassed = new java.util.HashSet<>();
    private boolean _exitDrinkSaid;
    // (Tuning exit_tracked_stall) the portal the tracked walk heads for, and its walk to within EXIT_NEAR; (Tuning
    // exit_cap_progress) the exit's own ticks when a walk last came closer
    private BlockPos _exitTrackedTo;
    private Task _exitTrackedNear;
    private long _exitProgressAt;
    private Task _exitDefend;
    private Blaze _exitDefendFor;
    // (Tuning exit_own_portal) the own portal and the frames passed over whose lines were said; (Tuning exit_free_stone) the
    // walk's stone freed this order
    private BlockPos _exitOwnSaid;
    private final java.util.Set<BlockPos> _exitRefusedSaid = new java.util.HashSet<>();
    private boolean _exitStoneFreed;
    // (Tuning exit_bank) the digs of this way out, and the one under way
    private final adris.altoclef.util.helpers.ExitBank _bank = new adris.altoclef.util.helpers.ExitBank();
    private adris.altoclef.tasks.speedrun.gamer.tasks.NetherBlockRestock _bankDig;
    private int _bankStop;
    private int _bankFrom;
    private long _bankTicks;
    private BlockPos _bankAt;
    private boolean _bankSaid;
    private boolean _bankDue;

    private BlockPos _foundBlazeSpawner = null;
    // where we camp: a cell out past the spawn area (LavaShore.campSpot), picked once per spawner. null = the room had none, so
    // the old stand-by-the-spawner camp is the fallback
    private BlockPos _campSpot;
    private BlockPos _campSpotFor;
    // whether the camp was picked fire-proof (BlazeFight.fireproofCamp): a potion drunk or run out picks it again
    private boolean _campFireproof;
    // the camp is the pillbox routeBrewBox planned for the route's brew (Tuning brew_camp_repick)
    private boolean _campBrewBox;
    // fire resistance on the buddy at the last tick, for the line said when it begins and ends (the rig's drink time: in phase
    // 4 the camp is fire-proof with the potion still in the bag, so no camp line marks the drink, 10 Nov 2026)
    private boolean _fireResWas;
    // the buddy's fork: the corner camp, when the room has one (BlazeCover.corner): the camp spot is its corner, and the lure
    // looks round it from the peek cell
    private BlazeLureTask _lure;
    // the buddy's fork: a pillbox where no corner is (BlazePillboxTask), and whether its cell was made the camp's corner
    private BlazePillboxTask _pillbox;
    // the last corner the pillbox gave the fight (a raised box moves it up once B's floor is in)
    private BlockPos _pillboxCornerSet;
    // when the standing box was last looked over for blocks gone (steering 36)
    private long _repairCheckedAt = Long.MIN_VALUE / 2;
    static final long REPAIR_CHECK = 40;
    private boolean _pillboxCornered;
    // the spawner whose pillbox was given up on, more than SHORT_OK of its blocks open: its camp is picked again without a box
    private BlockPos _pillboxGaveUpFor;

    // ---- the buddy's fork, Tuning far_box (off by default, steering 89): the far pillbox, planned outside the spawner's range
    // (BlazePillbox.planFar), and its spawn trips (FarTrip). _far is the plan of _farBox, the pillbox it gave; any other box,
    // or none, and the far plan is gone. all of it stays null and unused with the switch off
    private adris.altoclef.util.helpers.BlazePillbox.Far _far;
    private BlazePillboxTask _farBox;
    private BlockPos _farTripCell;
    private GetToBlockTask _farWalk;
    private final adris.altoclef.util.helpers.FarTrip _farTrip = new adris.altoclef.util.helpers.FarTrip();
    // the spawner the far box was given up at, the one the strategy's begun line was said for, and the clocks of its lines
    private BlockPos _farGaveUpFor;
    private BlockPos _farBegunFor;
    private long _netherSince = -1;
    private long _farBegunAt = -1;
    private long _farPlannedAt = -1;
    private long _farBackSince = -1;
    private boolean _farTwoRods;
    private boolean _farDone;
    private int _farTrips;
    private int _farKills;
    // the live blazes within FAR_KILL_NEAR of the box's cell, watched for their death: a kill at the box
    private final java.util.Map<Integer, Blaze> _farWatched = new java.util.HashMap<>();
    static final double FAR_KILL_NEAR = 8;
    // the fight's run is into the box from as far as the trip's walk and this many steps more (BlazeFight.farRun)
    static final int FAR_RUN_SLACK = 4;
    // the far plan places no more than the bag's blocks less this many (Tuning far_box_slack): the walk to it may tower or bridge
    static final double FAR_BAG_SLACK = 2;
    // the blocks a far box's floor may be: the fortress's own, never netherrack or a block the buddy placed
    private static final java.util.Set<Block> FORTRESS_FLOOR = java.util.Set.of(Blocks.NETHER_BRICKS, Blocks.CRACKED_NETHER_BRICKS,
            Blocks.CHISELED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.NETHER_BRICK_SLAB, Blocks.NETHER_BRICK_STAIRS);

    // true on ticks where we stand by the spawner waiting for blazes, so the gamer can give up on a dud spawner
    private boolean _camping;
    // the cell we step to when the camp spot is a rim, and how many ticks that walk has had
    private BlockPos _campStep;
    private int _campStepTicks;
    // true on ticks where the walk to the spawner is what we are doing (not the fight, not the camp, not the fire)
    private boolean _toSpawner;

    // nether death spots, asked on the main thread (the gamer hands in its death book, a bare task has none)
    private final Supplier<List<double[]>> _deathSpots;
    // the ender pearls the goal still asks for (the gamer's EyeMath.pearlsNeeded; a bare order of rods asks none): the
    // fire resistance trade picks up a piglin's pearls while the bag holds fewer (FireResTradeRules.takesPearls)
    private final IntSupplier _pearlsNeeded;
    private final RunZones _deathZones = new RunZones();
    // what the path predicate sees, from baritone's thread: where we stand, the game clock and the spawner we walk to
    // (NaN = none). written every tick, same idea as FindNetherStructureTask
    private volatile int _zoneX;
    private volatile int _zoneZ;
    private volatile long _zoneNow;
    private volatile double _goalX = Double.NaN;
    private volatile double _goalZ = Double.NaN;
    // the zones are nether coordinates, the overworld walk to the portal must not see them as walls
    private volatile boolean _zoneNether;

    // an order of rods of its own (the catalogue's): the route's exit plays after the rods
    public CollectBlazeRodsTask(int count) {
        this(count, List::of, () -> 0, true);
    }

    public CollectBlazeRodsTask(int count, Supplier<List<double[]>> deathSpots) {
        this(count, deathSpots, () -> 0, false);
    }

    public CollectBlazeRodsTask(int count, Supplier<List<double[]>> deathSpots, IntSupplier pearlsNeeded) {
        this(count, deathSpots, pearlsNeeded, false);
    }

    private CollectBlazeRodsTask(int count, Supplier<List<double[]>> deathSpots, IntSupplier pearlsNeeded, boolean bareOrder) {
        super(Items.BLAZE_ROD, count);
        _count = count;
        _deathSpots = deathSpots;
        _pearlsNeeded = pearlsNeeded;
        _bareOrder = bareOrder;
        // (route_nobrew_keep) the run's no-brew line said under an earlier order holds for this one too
        _noBrewSaid = adris.altoclef.util.helpers.RouteRules.noBrewKept();
    }

    // (Tuning route_hold_exit_free) the route's potion hold ends at the exit phase: the rods are in
    private boolean exitFree() {
        return _routePhase >= adris.altoclef.util.helpers.RouteRules.EXIT && adris.altoclef.util.helpers.Tuning.get("route_hold_exit_free", 1) > 0;
    }

    // the route's phase line, once, when the route first reaches it (RouteRules)
    private void routePhase(int phase) {
        if (!adris.altoclef.util.helpers.RouteRules.says(_routePhase, phase)) return;
        _routePhase = phase;
        Debug.logInternal(adris.altoclef.util.helpers.RouteRules.line(phase));
    }

    // (the route's exit, Tuning route_exit: an order of rods of its own is done only once out of the nether, or with the exit
    // given up; the arrival is said here, where it is first seen)
    @Override
    public boolean isFinished(AltoClef mod) {
        if (!super.isFinished(mod)) return false;
        if (!_bareOrder) return true;
        boolean nether = WorldHelper.getCurrentDimension() == Dimension.NETHER;
        if (!nether) adris.altoclef.util.helpers.RouteRules.out();
        return !adris.altoclef.util.helpers.RouteRules.exitHolds(adris.altoclef.util.helpers.RouteRules.exitOn(), nether,
                _orderBegun && adris.altoclef.util.helpers.RouteRules.exitGaveUp());
    }

    // the middle of the wither pack around a spot, null when there is no pack there
    public static double[] witherPackCenter(AltoClef mod, Vec3 at, double radius) {
        return BlazeFightRules.packCenter(BlazeFight.witherSkeletonSpots(mod, at, radius), BlazeFightRules.ZONE_PACK_SIZE);
    }

    private void noteZoneInputs(AltoClef mod) {
        _zoneX = mod.getPlayer().blockPosition().getX();
        _zoneZ = mod.getPlayer().blockPosition().getZ();
        _zoneNow = mod.getWorld().getGameTime();
        _zoneNether = WorldHelper.getCurrentDimension() == Dimension.NETHER;
        _goalX = _foundBlazeSpawner == null ? Double.NaN : _foundBlazeSpawner.getX();
        _goalZ = _foundBlazeSpawner == null ? Double.NaN : _foundBlazeSpawner.getZ();
        _deathZones.replaceAll(_deathSpots.get(), _zoneNow, DeathZones.RADIUS);
    }

    public boolean isCampingSpawner() {
        return _camping;
    }

    // read once per phase tick and cleared, so a tick this task did not get to run (a rod pickup took the wheel) is not a walk
    public boolean takeWalkingToSpawner() {
        boolean was = _toSpawner;
        _toSpawner = false;
        return was;
    }

    // every live blaze within range, in reach or not. only for saying "they are here, just not in reach" on the hud
    public int blazesAround() {
        return _fight.around();
    }

    // hitting or running: not waiting on the spawner
    public boolean isBusyWithBlazes() {
        return _fight.mode() != BlazeFightRules.Mode.CAMP;
    }

    // the spawner this task is working on right now, null while it is still looking. the gamer blacklists this one when
    // it gives up, not whatever the tracker would call nearest
    public BlockPos currentSpawner() {
        return _foundBlazeSpawner;
    }

    // the walk to this spawner goes nowhere. only this one block is banned (the ban book honours it, so the pick below
    // skips it), true when another spawner took its place. none = the caller decides what a fortress with no way in is worth
    public boolean dropSpawner(AltoClef mod) {
        if (_foundBlazeSpawner == null) {
            return false;
        }
        mod.getBlockTracker().requestBlockUnreachable(_foundBlazeSpawner, 0, "no way to the blaze spawner");
        _foundBlazeSpawner = null;
        pickSpawner(mod);
        return _foundBlazeSpawner != null;
    }

    // (a fix of 27 Dec 2026) the route's marks and the zones walked away from start over with the order's own first start, not with
    // the making of a task: an order for a thing made of rods makes a new one every tick only to compare it with the one that runs,
    // and each wiped the ground of the blazes just walked off from, so the walk went straight back past them, 63 times in nine
    // minutes (realfort-basisgoud-proef run 4)
    private boolean _orderBegun;

    private void beginOrder() {
        if (!_bareOrder || _orderBegun) return;
        _orderBegun = true;
        adris.altoclef.util.helpers.RouteRules.reset();
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        beginOrder();
        // (the hiding numbers start over for a new order only, which starts away from the corner: the task starts again after
        // every interruption too, and a reset each time left a run's numbers with its last stretch alone)
        BlockPos was = adris.altoclef.util.helpers.BlazeShelter.fresh(mod.getWorld().getGameTime());
        if (was == null || mod.getPlayer().position().distanceTo(Vec3.atBottomCenterOf(was)) > adris.altoclef.util.helpers.BlazeShelter.RANGE) {
            adris.altoclef.util.helpers.BlazeShelter.resetHide();
        }
        mod.getBlockTracker().trackBlock(Blocks.SPAWNER);
        mod.getBlockTracker().trackBlock(Blocks.NETHER_WART);
        // (the route's exit: the portals met, the one the buddy came through first, kept in mind for the way out)
        mod.getBlockTracker().trackBlock(Blocks.NETHER_PORTAL);
        // the fight is ours: mob defense chasing a hovering blaze with a sword is how this used to go wrong. its projectile
        // shield and dodge do not look at this list, and the combat stance (no eating mid volley) still counts them
        mod.getBehaviour().addMobDefenseExclusion(entity -> entity instanceof Blaze);
        // the aura swinging and shielding at a blaze 6 blocks off pauses the path we need to get out of its sight, only
        // the ones next to us are for it
        mod.getBehaviour().addForceFieldExclusion(entity -> entity instanceof Blaze && mod.getPlayer().distanceTo(entity) > 3.5);
        // (Tuning fireproof_bow: the kit's bow and arrows are the fight's, never thrown out to make room; four lanes did on 10 Nov 2026)
        if (adris.altoclef.util.helpers.BlazeFightRules.fireproofBowOn()) mod.getBehaviour().addProtectedItems(Items.BOW, Items.ARROW);
        // (Tuning brew_keep, on by default; 11 Nov 2026, a fix: the brew's things are never thrown out to make room. potion_room
        // lets a potion push the stack worth least out of a full bag, and after the trade's barter that was the slime ball, the
        // wart or the redstone: "Throwing out slime_ball to make room", and the brew gave up "no magma cream for the stand" in
        // 16 of 31 runs of the whole route, against 1 in 43 before potion_room)
        if (adris.altoclef.util.helpers.Tuning.get("brew_keep", 0) > 0)
            mod.getBehaviour().addProtectedItems(Items.NETHER_WART, Items.MAGMA_CREAM, Items.SLIME_BALL, Items.REDSTONE);
        // no bridging or pillaring while fighting or running, see BlazeFight.noPlacing
        mod.getBehaviour().avoidBlockPlacing(_fight::noPlacing);
        // (the buddy's fork: the pocket's walls stay: the walk at a blaze behind one broke it, and the hole let the room see in,
        // 4 Nov 2026)
        mod.getBehaviour().avoidBlockBreaking(_fight::pocketWall);
        // the base class pushed our behaviour level and pops it on stop. the pack closets and where we died lately are walls for
        // the walk in (the player and the spawner being inside one still keeps it open, see RunZones)
        noteZoneInputs(mod);
        mod.getBehaviour().avoidWalkingThrough(p -> _zoneNether
                && (RunZones.INSTANCE.blocks(p.getX(), p.getZ(), _zoneNow, _zoneX, _zoneZ, _goalX, _goalZ)
                || _deathZones.blocks(p.getX(), p.getZ(), _zoneNow, _zoneX, _zoneZ, _goalX, _goalZ)
                // (Tuning trade_blaze_off: the ground of the blazes the trade walked off from with no fire resistance, a while)
                || adris.altoclef.util.helpers.TradeBlazeZones.INSTANCE.wall(p.getX() + 0.5, p.getZ() + 0.5, _zoneNow, _zoneX + 0.5, _zoneZ + 0.5)
                // (Tuning route_away_wall: the zones walked away from, while the errand runs; the buddy's own zone stays open)
                || adris.altoclef.util.helpers.RouteRules.awayWallLive()
                && adris.altoclef.util.helpers.RouteRules.awayWall(p.getX() + 0.5, p.getZ() + 0.5, _zoneNow, _zoneX + 0.5, _zoneZ + 0.5)));
    }

    // the buddy's fork: the rods lost on the ground, counted every tick (a pickup's ticks skip onResourceTick)
    private final RodWatch _rodWatch = new RodWatch();
    // the buddy's fork, Tuning rod_snowball, off by default: the snowball strategy's state, one per rods task, so each rods order
    // begins it anew (not in onResourceStart: the task starts again after every interruption, a meal or a mob defense's run)
    private final RodSnowball _snow = new RodSnowball();

    @Override
    protected Task onTick(AltoClef mod) {
        // (route_base_fire: the bag's fire resistance read once, at the order's first tick, before any drink)
        if (_baseFire < 0 && mod.getPlayer() != null) _baseFire = FireResTrade.fireTicks(mod);
        _rodWatch.tick(mod);
        if (adris.altoclef.util.helpers.CampStallRules.rodsOn()) noteBlazeKills(mod);
        campTakeBackWatch(mod);
        rushTick(mod);
        reserveStandStone(mod);
        if (_brewBox != null) _brewBox.noteHits(mod);
        if (_healBox != null) _healBox.noteHits(mod);
        // (the buddy's fork, Tuning rod_snowball: the blazes' points for the lead, the kills and the strategy's two ends, on a
        // pickup's ticks too)
        if (RodSnowball.on()) _snow.watch(mod);
        return super.onTick(mod);
    }

    // (the buddy's fork, Tuning brew_keep_stone: the stand's stone kept from Baritone's walks too. the pillbox builder kept the
    // last three, but the bridges and pillars on the way to the spawner and in the fight took cobblestone first, 32 to 62 of it
    // a run, so the stand's craft went mining for stone out of a built brew box, and the fight and the mining took turns till
    // the buddy burned or stalled (realfort-p4-cream2-mc2, 4 of the 10 runs that reached the brew, 9 Nov 2026). reserved while
    // no stand is in the bag and a brew is still to come, in this task's own level; a reserved item comes after the others in a
    // walk's block order, so the walks bridge with netherrack first. 0 lifts the count, the stone then free to build with)
    // (Tuning stand_stone_keep, a fix of 27 Nov 2026, on) all three of the stand's stones: the gate and the boxes count
    // cobblestone, blackstone and cobbled deepslate (BlazePillboxTask.standStoneInBag), the reserve held cobblestone alone, and
    // the walks to the spawner placed the bag's cobbled deepslate down to none (2 of 14 brews lost to the stand's stone, 24-27 Nov)
    private void reserveStandStone(AltoClef mod) {
        if (behaviourLevel() == null) return;
        int keep = standStoneKeep(mod);
        mod.getBehaviour().reserveProtectedItems(behaviourLevel(), adris.altoclef.util.helpers.GarbageRules.standStoneKeepOn()
                ? java.util.Map.of(Items.COBBLESTONE, keep, Items.BLACKSTONE, keep, Items.COBBLED_DEEPSLATE, keep)
                : java.util.Map.of(Items.COBBLESTONE, keep));
    }

    // (Tuning nether_pick_make, a fix of 20 Nov 2026, on) in the nether with no usable pickaxe left, a stone one from the bag's
    // cobblestone past the stand's, with no danger near (TradeGold's test), up to NETHER_PICK_TRIES failed crafts. the errand's
    // ring walks dug through netherrack and wore out the kit's last 290 uses, the stone and the wooden one in 3.5 minutes,
    // then every path was priced by hand and the buddy went to and fro at a tunnel's tip for 32 minutes with 18 cobblestone,
    // sticks, planks and a table in the bag (cascade heel-86 run 1, look 170)
    static final int NETHER_PICK_TRIES = 3;
    private adris.altoclef.tasks.speedrun.gamer.tasks.NetherPickTask _netherPick;
    private int _netherPickFails;
    // (nether_pick_wood) the tier of the craft under way, and whether "none to make" was said since the last craft
    private NetherPick.Tier _netherPickTier = NetherPick.Tier.STONE;
    private boolean _netherPickNoneSaid;

    private Task netherPick(AltoClef mod) {
        if (adris.altoclef.util.helpers.Tuning.get("nether_pick_make", 0) <= 0 || usablePick(mod)) {
            _netherPick = null;
            return null;
        }
        if (_netherPick != null && _netherPick.failed()) {
            _netherPickFails++;
            _netherPick = null;
            Debug.logInternal("nether pick: the pickaxe's craft failed (" + _netherPickFails + " of " + NETHER_PICK_TRIES + ")");
        }
        if (_netherPickFails >= NETHER_PICK_TRIES) return null;
        var p = mod.getPlayer();
        if (TradeGold.dangerNear(mod) || p.isOnFire() || p.isInLava()) return null;
        // (Tuning nether_pick_making, a fix of 21 Nov 2026, on) not asked while the craft is under way: its own table, set down,
        // is out of the bag and the bag read "no table", the craft was cut the same tick, the errand's walk took over and the
        // table was left; the buddy went on with no pickaxe, every path priced by hand (look 203, heel-157-mc2 r4). the craft's
        // own check, with its table grace, ends a real shortage (as gold_stone_making in TradeGold)
        boolean making = _netherPick != null && !_netherPick.failed() && adris.altoclef.util.helpers.Tuning.get("nether_pick_making", 0) > 0;
        NetherPick.Bag bag = pickBag(mod);
        // (Tuning nether_pick_wood, a fix of 22 Nov 2026, on) with too little cobblestone past the stand's, a wooden pickaxe from
        // the bag's planks and sticks: it digs netherrack and stone, and the stand keeps its stone. the stone one alone was asked,
        // the stand's 3 of the bag's 4 cobblestone left 1, the step gave up without a word, and every path was priced by hand
        // for 40 minutes with 5 planks, 7 sticks and a table in the bag (look 230, heel-214-mc2 r2)
        NetherPick.Tier tier = making ? _netherPickTier
                : NetherPick.covered(bag, NetherPick.Tier.STONE) ? NetherPick.Tier.STONE
                : adris.altoclef.util.helpers.Tuning.get("nether_pick_wood", 0) > 0 && NetherPick.covered(bag, NetherPick.Tier.WOODEN) ? NetherPick.Tier.WOODEN
                : null;
        if (tier == null) {
            if (!_netherPickNoneSaid) {
                _netherPickNoneSaid = true;
                Debug.logInternal("nether pick: no usable pickaxe left and none to make: " + bag.cobble() + " cobblestone past the stand's, "
                        + bag.planks() + " planks, " + bag.sticks() + " sticks");
            }
            return null;
        }
        _netherPickNoneSaid = false;
        if (_netherPick == null) {
            _netherPickTier = tier;
            _netherPick = new adris.altoclef.tasks.speedrun.gamer.tasks.NetherPickTask(tier, () -> pickBag(mod), () -> usablePick(mod));
            Debug.logInternal("nether pick: no usable pickaxe left, a " + (tier == NetherPick.Tier.WOODEN ? "wooden" : "stone") + " one from the bag's "
                    + mod.getItemStorage().getItemCount(Items.COBBLESTONE) + " cobblestone (" + standStoneKeep(mod) + " kept for the stand), "
                    + bag.planks() + " planks, " + bag.sticks() + " sticks");
        }
        setDebugState("No pickaxe left: making a " + (_netherPickTier == NetherPick.Tier.WOODEN ? "wooden" : "stone") + " one");
        return _netherPick;
    }

    // (nether_pick_make) the bag for the pickaxe, the stand's cobblestone left out
    private NetherPick.Bag pickBag(AltoClef mod) {
        NetherPick.Bag b = TradeGold.bagOf(mod);
        return new NetherPick.Bag(b.ingots(), Math.max(0, b.cobble() - standStoneKeep(mod)), b.planks(), b.sticks(), b.logs(), b.table());
    }

    // (nether_pick_make) a pickaxe of any kind in the bag that is not worn out
    private static boolean usablePick(AltoClef mod) {
        var inv = mod.getPlayer().getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            net.minecraft.world.item.ItemStack st = inv.getItem(i);
            if (st.is(net.minecraft.tags.ItemTags.PICKAXES) && !adris.altoclef.util.helpers.ToolWear.wornOut(st.getDamageValue(), st.getMaxDamage())) {
                return true;
            }
        }
        return false;
    }

    // the cobblestone the brewing stand still needs: brew_keep_stone's count while no stand is in the bag and a brew is to come
    private int standStoneKeep(AltoClef mod) {
        int keep = adris.altoclef.util.helpers.RouteRules.keepStone();
        boolean brewToCome = !_brewGaveUp && !mod.getItemStorage().hasItem(Items.BREWING_STAND)
                && PotionHelper.count(mod, Potions.WATER) + PotionHelper.count(mod, Potions.AWKWARD) > 0;
        return keep > 0 && brewToCome ? keep : 0;
    }

    // the camp's point the snowballs are thrown from (RodSnowball): the crowd's hiding place, a standing pillbox's cell, the camp
    // spot (a corner's cell among them), else the spawner's top
    private BlockPos snowStand() {
        if (_fight.hidePlace() != null) return _fight.hidePlace();
        if (_pillbox != null && _pillboxCornered) return _pillbox.cell();
        if (_campSpot != null) return _campSpot;
        return _foundBlazeSpawner == null ? null : _foundBlazeSpawner.above();
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        _camping = false;
        _toSpawner = false;
        noteZoneInputs(mod);
        // the fight only sets this on ticks it runs, the walk to the nether or a rod pickup should not inherit it
        _fight.idle();
        routePhase(adris.altoclef.util.helpers.RouteRules.NETHER);
        // We must go to the nether.
        if (WorldHelper.getCurrentDimension() != Dimension.NETHER) {
            setDebugState("Going to nether");
            return new DefaultGoToDimensionTask(Dimension.NETHER);
        }
        notePortals(mod);
        Task pick = netherPick(mod);
        if (pick != null) return pick;
        // (the buddy's fork, Tuning far_box: the clock of the strategy's lines starts with the first tick in the nether)
        if (_netherSince < 0 && farOn()) _netherSince = mod.getWorld().getGameTime();
        // the spawner is what starts the dry timer, finding one only between fights meant a long fight never found it
        pickSpawner(mod);
        noteRodSpawner(mod);
        // (Tuning fr_hold: by this spawner the held potion goes down at the first fire; the open attack counts at it)
        if (_foundBlazeSpawner != null) adris.altoclef.util.helpers.FireRes.spawnerSeen(mod.getWorld().getGameTime(), _foundBlazeSpawner);
        _fight.spawner(_foundBlazeSpawner);
        // (Tuning route_hold_fight, on by default, route jar 2: the potion kept through phases 3 and 4, said before the fight's
        // tick so a fight on the way does not end the wait; at the spawner a blaze lets it go, RouteRules.holdPotion)
        // (Tuning route_trade_fire: the potions the trade goes on past, and the way to the fortress after it with no errand, phase 2)
        // (Tuning route_hold_exit_free, a fix of 28 Nov 2026, on) from the exit phase on there is no spawner fight left to keep a potion
        // for: an errand reopened on the way out kept it "for the blazes" with 9 rods in the bag, and the buddy burned in lava from
        // 17 hp down to the 10-hp let-go, too late for the 1.6 s drink (heel-259 r32, cascade, 28 Nov)
        if (adris.altoclef.util.helpers.RouteRules.holdFightOn() && !exitFree()
                && (_errandOn || _routePhase == adris.altoclef.util.helpers.RouteRules.RODS2
                || (adris.altoclef.util.helpers.RouteRules.tradeFireTicks() > 0 || adris.altoclef.util.helpers.RouteRules.tradePotions() > 1)
                && _routePhase == adris.altoclef.util.helpers.RouteRules.TRADE)) {
            double toSpawner = _foundBlazeSpawner == null ? Double.POSITIVE_INFINITY : mod.getPlayer().position().distanceTo(Vec3.atCenterOf(_foundBlazeSpawner));
            boolean begun = adris.altoclef.util.helpers.RouteRules.fightBegun(_routePhase, toSpawner);
            adris.altoclef.util.helpers.FireRes.routeSpawnerAt(toSpawner);
            // (Tuning route_drink_ready, off by default: at the spawner fight the potion waits for a blaze that can be fought)
            boolean ready = true;
            if (begun && adris.altoclef.util.helpers.RouteRules.drinkReadyOn()) {
                var me = mod.getPlayer();
                boolean atCamp = _foundBlazeSpawner.above().closerToCenterThan(me.position(), CAMP_RADIUS)
                        || (_campSpot != null && _campSpot.closerToCenterThan(me.position(), CAMP_RADIUS));
                ready = adris.altoclef.util.helpers.RouteRules.fightReady(atCamp, atCamp ? 0 : nearestSeenBlaze(mod, me));
            }
            adris.altoclef.util.helpers.FireRes.routeHolds(mod.getWorld().getGameTime(), begun, ready,
                    _routePhase >= adris.altoclef.util.helpers.RouteRules.RODS2);
        }
        noteRods(mod);
        // (the buddy's fork, Tuning potion_step_in, off by default: the potion's full length and the buddy's last hit on a blaze,
        // each tick, potionWatch)
        if (adris.altoclef.util.helpers.CampStepIn.potionOn()) potionWatch(mod);
        campDry(mod);
        // (the buddy's fork, Tuning far_box: the far box's kills and the two rods, watched every tick, the fight's too)
        if (_farBegunFor != null) farWatch(mod);
        // (again: the goal the walk is judged against is the spawner we just picked, not last tick's)
        noteZoneInputs(mod);
        fireproofFallback(mod);
        // (the buddy's fork, Tuning fr_trade, on by default since the route (steering 118; steering 89): the first fire resistance bartered from piglins before
        // the fortress, FireResTrade. a splash potion of it is thrown at the feet when the drink would go down, a drinkable one
        // the food chain drinks as it does the brewed one)
        if (adris.altoclef.util.helpers.Tuning.get("fr_trade", 0) > 0) {
            if (_frTrade == null) _frTrade = new FireResTrade(_pearlsNeeded, _count);
            Task splash = _frTrade.throwStep(mod);
            if (splash != null) {
                setDebugState("Throwing fire resistance at the feet");
                return splash;
            }
            // (Tuning cream_pickup_any) a cream drop before the gold dig and the trade take the tick
            Task creamDrop = creamDropEarly(mod);
            if (creamDrop != null) return creamDrop;
            Task trade = _frTrade.tick(mod, _foundBlazeSpawner, within -> _fight.takesWithin(mod, within));
            if (_frTrade.begun()) routePhase(adris.altoclef.util.helpers.RouteRules.TRADE);
            if (!_frTrade.live()) noteNoPotion(mod);
            if (trade != null) {
                // (Tuning route_cream_trade: a magma cube in sight on the search's walk is taken along for its cream)
                Task cream = tradeCream(mod);
                if (cream != null) return cream;
                setDebugState(_frTrade.hud());
                return trade;
            }
            _tradeCreamOn = false;
        }
        // (the buddy's fork, Tuning box_home, off by default: whether the standing box holds the buddy this tick, BoxHomeRules)
        homeTick(mod);
        fireResSays(mod);
        // (the buddy's fork: the camp was picked with or without fire resistance; a potion brewed and drunk here, or one run
        // out, is a camp of the other kind, so the pick goes again and a box under way is dropped)
        // (box_home: not while the box holds; the camp of the potion is the box's open side, a step out of it)
        if (_campSpotFor != null && campFireproof(mod) != _campFireproof && homeHolds()) {
            homeSkip("the fire-proof camp at the box's open side");
        } else if (_campSpotFor != null && campFireproof(mod) != _campFireproof) {
            Debug.logInternal("blaze camp: fire resistance " + (_campFireproof ? "gone" : "on") + ", the camp picked again");
            notePillboxSpot();
            _campSpotFor = null;
            _campSpot = null;
            _pillbox = null;
            _pillboxCornered = false;
            _lure = null;
            _fight.corner(null);
            _fight.pillboxPlanned(false);
            _fight.pillboxLookout(null);
            // (the buddy's fork, Tuning fireproof_repick, off by default, steering 84: the camp picked again at once. it was
            // picked only while camping, and under the potion the fight always had a blaze to chase, so the camp of the potion
            // (the pillbox's open side) was never taken and the rods lay out of reach, Kai in piece2side-2 run 1)
            if (adris.altoclef.util.helpers.Tuning.get("fireproof_repick", 0) > 0 && _foundBlazeSpawner != null) {
                pickCampSpot(mod);
                Debug.logInternal("blaze camp: picked again at once (fireproof_repick), " + (_campSpot != null ? "at " + _campSpot.toShortString() : "by the spawner"));
            }
        }
        // (Tuning brew_camp_repick, a fix, on by default: routeBrewBox planned the brew's pillbox as the camp with the traded
        // potion on, and the brewed potion, drunk with no gap, left campFireproof as it was, so the pick above never ran: the
        // box's cell stayed the fight's corner all through phase 6, the camp the fire-proof fight is meant not to have.
        // blazes were let go past its leash, or the buddy stood shut in its cell chasing blazes behind its walls with no
        // path: 0.13 rods a game minute under the brewed potions in 12 runs that died in phase 6 on 11 Nov, about 0.8 in the
        // runs that passed it. once the brew is through, its box done, and the potion on, the camp is picked again as the
        // fire-proof one: the box's open side, pickCampSpot)
        if (_campBrewBox && _campSpotFor != null && adris.altoclef.util.helpers.Tuning.get("brew_camp_repick", 1) > 0
                && _brewSince < 0 && (_brew.isFinished(mod) || _brewGaveUp) && (_brewBox == null || !_brewBox.active())
                && campFireproof(mod)) {
            Debug.logInternal("blaze camp: the brew's box done under fire resistance, the camp picked again");
            _campBrewBox = false;
            notePillboxSpot();
            _campSpotFor = null;
            _campSpot = null;
            _pillbox = null;
            _pillboxCornered = false;
            _lure = null;
            _fight.corner(null);
            _fight.pillboxPlanned(false);
            _fight.pillboxLookout(null);
        }
        // (the buddy's fork: a pillbox given up on with more than SHORT_OK of its blocks open is no cover. kept, its bare cell
        // stayed the fight's corner and the camp, runs into it burned there, and nothing picked the camp again (the dry watch
        // passes over a camp with a box): the camp is picked again with no box at this spawner, the open camp as before the box)
        if (_pillbox != null && _pillbox.isFinished(mod) && !_pillbox.nearlyBuilt(mod)) {
            // (the far box given up leaves the near pillbox its turn, the camp as without the switch: with _pillboxGaveUpFor set
            // too, a far box whose walk never arrived left the open camp by the spawner, strat3 t1)
            boolean farBox = _far != null && _pillbox == _farBox;
            if (farBox) {
                Debug.logInternal("strategy far: given up, the box at " + _pillbox.cell().toShortString() + " was not built"
                        + (_pillbox.walkStuck() ? " (the walk to it came no closer)" : "") + ", the camp as without it");
                _farGaveUpFor = _foundBlazeSpawner;
            }
            Debug.logInternal("blaze camp: the pillbox at " + _pillbox.cell().toShortString() + " given up, the camp picked again without " + (farBox ? "the far box" : "one"));
            if (!farBox) _pillboxGaveUpFor = _foundBlazeSpawner;
            // (the buddy's fork, Tuning box_home: a box given up is not the end of boxes at this spawner, the next goes up where
            // the buddy stands, at most BoxHomeRules.RETRIES more here, homeRetry; the bar above keeps the same pick off)
            if (adris.altoclef.util.helpers.BoxHomeRules.on() && !farBox && _foundBlazeSpawner != null) {
                int k = adris.altoclef.util.helpers.BoxHomeRules.retry(false, _homeTries.getOrDefault(_foundBlazeSpawner, 0));
                _homeRetryFor = k > 0 ? _foundBlazeSpawner : null;
                _homeRetryWaitSaid = false;
                Debug.logInternal("box home: the box at " + _pillbox.cell().toShortString() + " given up, "
                        + (k > 0 ? "a new box where the buddy stands next, try " + k + " of " + adris.altoclef.util.helpers.BoxHomeRules.RETRIES
                        : "no tries left at the spawner " + _foundBlazeSpawner.toShortString() + " (" + adris.altoclef.util.helpers.BoxHomeRules.RETRIES
                        + " made), the camp as without one"));
            }
            _campSpotFor = null;
            _campSpot = null;
            _pillbox = null;
            _pillboxCornered = false;
            _pillboxCornerSet = null;
            _lure = null;
            _fight.corner(null);
            _fight.pillboxPlanned(false);
            _fight.pillboxLookout(null);
        }
        // (the buddy's fork, Tuning brew_box: shut in the brew box with nothing hostile inside, no fire and the health at
        // BrewBox.LOW_HP or more, the fight sits out and the brew goes on (BrewBoxTask.holds); the stamp stands the mob defense
        // down too. the open brew was cut off by a fight five times in ten runs and never finished)
        if (_brewBox != null && _brewBox.holds(mod)) {
            adris.altoclef.util.helpers.BlazeShelter.brewBox(mod.getWorld().getGameTime());
            Task boxed = brewStep(mod);
            if (boxed != null) return boxed;
        }
        // (the buddy's fork: a shut brew box being opened, with the buddy inside, before the fight. the fight cut the door's break
        // off, the box was done with its door standing, and the buddy stayed shut in its own box, the fight's corner, whose
        // blocks no walk may break: twelve game minutes to the stall, piece2in-1 run 8)
        if (_brewBox != null && _brewBox.breakingOut(mod)) {
            Task out = brewStep(mod);
            if (out != null) return out;
        }
        // (Tuning route_exit_first, a fix, on by default: with the order's rods in the bag the exit comes before a new brew, the
        // camp, the pillbox and the fight; only a blaze in a blow's reach is fought on the way, exitFirst. a brew box the buddy
        // is shut in, or breaking out of, goes first: above)
        if (exitFirstDue(mod)) {
            Task out = exitFirst(mod);
            if (out != null) return out;
            // (given up this tick: nothing more, the order ends in the nether (isFinished); the camp's walk below took the buddy
            // back to the spawner in the give-up's own tick)
            if (adris.altoclef.util.helpers.RouteRules.exitGaveUp()) {
                setDebugState("Out of the nether: given up");
                return null;
            }
        }
        // (the buddy's fork: the brew begun outside its pillbox: in first, before the fight, BrewBoxTask.goingIn)
        if (_brewBox != null && _brewBox.goingIn(mod)) {
            Task in = brewStep(mod);
            if (in != null) {
                setDebugState("Into the pillbox for the brew");
                return in;
            }
        }
        // (the buddy's fork, Tuning box_home: a heal sealed in the box, before the fight while the wall holds)
        if (_healBox != null) {
            Task heal = healStep(mod);
            if (heal != null) return heal;
        }
        // (the buddy's fork, Tuning camp_reentry, off by default: shut out of the camp, a pillbox where the buddy stands, another
        // corner or none, campReentry. box_home turns it on: a box not got back into is replaced where the buddy stands)
        if (adris.altoclef.util.helpers.CampReentry.on()) campReentry(mod);
        // (the buddy's fork, Tuning box_home: a try owed after a box given up, a box where the buddy stands, homeRetry)
        if (_homeRetryFor != null) homeRetry(mod);
        // (the buddy's fork, Tuning box_home: at a known spawner the camp, so the box, is picked before anything else, the cream
        // hunt and the hiding place among them; the build below then comes first. a pack at the spawner is no reason to wait:
        // a wither skeleton does not fit the box)
        if (adris.altoclef.util.helpers.BoxHomeRules.on() && _foundBlazeSpawner != null && !_foundBlazeSpawner.equals(_campSpotFor)
                && mod.getClientBaritone().bsi != null) {
            pickCampSpot(mod);
            if (_foundBlazeSpawner.equals(_campSpotFor)) {
                Debug.logInternal("box home: the camp first at the spawner " + _foundBlazeSpawner.toShortString() + ", "
                        + (_pillbox != null ? "a pillbox at " + _pillbox.cell().toShortString() + ", its clock from the cell"
                        : _campSpot != null ? "no box fits, the camp at " + _campSpot.toShortString() : "no box fits, by the spawner"));
            }
        }
        // (Tuning route_errand_clock, route jar 8: the errand's clock and dead end each tick, whoever has it next)
        errandClockTick(mod);
        // (Tuning route_errand_away, route jar 8: in phase 3 no camp at the spawner and no chase, a blaze on the buddy walked
        // away from, one in a blow's reach hit, BlazeFight.errand)
        boolean errandAway = _errandOn && adris.altoclef.util.helpers.RouteRules.errandOn() && adris.altoclef.util.helpers.RouteRules.errandAwayOn();
        _fight.errand(errandAway);
        // (Tuning route_away_wall, route jar 16's B arm: while the errand runs, the zones walked away from are walls for every
        // walk but the one the buddy stands in, and a wart or a cube in one is passed over, RouteRules.awayWall)
        boolean wall = errandAway && adris.altoclef.util.helpers.RouteRules.awayZoneOn() && adris.altoclef.util.helpers.RouteRules.awayWallOn();
        if (wall != adris.altoclef.util.helpers.RouteRules.awayWallLive()) {
            adris.altoclef.util.helpers.RouteRules.awayWallLive(wall);
            Debug.logInternal(wall ? "route: phase 3, the zones walked away from are walls for the walks, a wart or a cube in one passed over"
                    : "route: the zones walked away from no walls now");
        }
        // (the buddy's fork, Tuning potion_step_in, off by default: at a step-in stand with a short potion's last seconds left and
        // none in the bag, back to the open side before the effect ends, potionOut)
        potionOut(mod);
        // blazes first: kill the one we picked, run when it goes badly. null is "nobody to fight"
        boolean building = _pillbox != null && !_pillbox.isFinished(mod);
        // (the cell is the fight's corner from its first block on, the wall nearest the spawner: a run then goes into it, not out
        // over the open bridge where the run of every block died; bare, it was no cover and runs stood in the fire there.
        // with nowhere to stand out of the blazes' fire there was nowhere to go, 4 Nov 2026)
        // (a raised box's corner is the cell on the ground under it till B's floor is in, then the cell up there)
        if (building && (_fight.corner() == null || _fight.corner().equals(_pillboxCornerSet)) && _pillbox.begun(mod)
                && !_pillbox.corner(mod).equals(_fight.corner())) {
            _pillboxCornerSet = _pillbox.corner(mod);
            _fight.corner(_pillboxCornerSet);
            Debug.logInternal("blaze camp: the pillbox's first wall stands, its cell the corner at " + _pillboxCornerSet.toShortString());
        }
        if (building) adris.altoclef.util.helpers.BlazeShelter.building(mod.getWorld().getGameTime());
        if (_pillbox != null && _pillboxCornered) adris.altoclef.util.helpers.BlazeShelter.boxStands(mod.getWorld().getGameTime());
        // (the standing box's way in, for every walk into the corner: round by its door, BoxWay)
        BlazePillboxTask standing = _pillbox != null && _pillboxCornered ? _pillbox : null;
        adris.altoclef.util.helpers.BlazeShelter.box(standing == null ? null : standing.cell(), standing == null ? null : standing.door(),
                standing == null ? null : standing::holds);
        // (a brew box going up is built as a pillbox is: only a blaze that bites is fought meanwhile, its blocks may be placed)
        // (box_home's sealed heal walls the look out as the brew box does: the same)
        boolean healBuilding = _healBox != null && _healBox.building();
        boolean brewBuilding = (_brewBox != null && _brewBox.building()) || healBuilding;
        // (Tuning route_brew_first, a fix, on by default: two rods under the potion with the brew's kit, the brew next, the fight
        // as while a box goes up, and no hiding place below, brewFirstDue)
        boolean brewFirst = brewFirstDue(mod);
        // (Tuning potion_step_in: on the way out of the stand only a biting blaze too, as while a box goes up: no chase toward a
        // blaze over an edge by the spawner, potionLeaving)
        _fight.building(building || brewBuilding || brewFirst || potionLeaving(mod));
        java.util.Set<BlockPos> exempt = building ? _pillbox.blocks() : java.util.Set.of();
        if (brewBuilding) {
            exempt = new java.util.HashSet<>(exempt);
            if (_brewBox != null) exempt.addAll(_brewBox.blocks());
            if (healBuilding) exempt.addAll(_healBox.blocks());
        }
        _fight.pillboxBlocks(exempt);
        // (Tuning pillbox_open_cells, a fix of 17 Dec 2026, on: a rod on the box's roof drew a path up through the look out that put a
        // nether brick in it, and the buddy never got back into its own box: burned beside it, realfort-terug-proef run 2)
        _fight.keptOpen(standing != null && adris.altoclef.util.helpers.Tuning.get("pillbox_open_cells", 0) > 0 ? standing.openCells() : java.util.Set.of());
        // (Tuning blaze_above_hold, a fault fix of 13 Dec 2026: the hand-back to the sweep from blazes above with no path; its
        // inputs here, the rods in the bag, a spawner held, a blaze in a bite, BlazeAboveHold)
        if (adris.altoclef.util.helpers.BlazeAboveHold.on()) {
            adris.altoclef.util.helpers.BlazeAboveHold.tick(mod.getWorld().getGameTime(), mod.getItemStorage().getItemCount(Items.BLAZE_ROD),
                    _foundBlazeSpawner != null, blazeInBite(mod));
        }
        // (Tuning camp_walk_hold) blaze after blaze with no path while the spawner's camp is not reached: let go till the camp, CampWalkHold
        if (adris.altoclef.util.helpers.CampWalkHold.on() && campWalkHold(mod, building || brewBuilding)) return null;
        Task fight = _fight.tick(mod);
        if (_fight.mode() != BlazeFightRules.Mode.CAMP) {
            // the fight moves us, the next camp spot is a new question
            _campStep = null;
            _campStepTicks = 0;
        }
        // (the buddy's fork, Tuning rod_snowball, off by default: the first two rods by snowballs thrown from the camp, RodSnowball.
        // at the camp with a blaze to throw at, the throws; in KILL mode with nothing to throw at and the sword's blaze out past
        // the melee's reach, no chase: the camp goes on and its looks bring the blaze into a line)
        if (RodSnowball.on() && _foundBlazeSpawner != null) {
            Task thrown = _snow.step(mod, _fight, fight, snowStand(), building || brewBuilding);
            if (thrown != null) {
                setDebugState("Blaze fight: snowballs");
                return thrown;
            }
            if (_snow.holdsMelee()) fight = null;
        }
        if (fight != null && campChaseStall(mod)) return null;
        if (fight != null) {
            // (a brew under way that a fight takes over, counted for steering 49: how often the open brew is cut off)
            if (_brewSince >= 0 && !_brewCutOff) {
                _brewCutOff = true;
                Debug.logInternal("brew: cut off by the fight (" + _fight.mode().name().toLowerCase() + ")");
            }
            setDebugState("Blaze fight: " + _fight.mode().name().toLowerCase());
            return fight;
        }
        _brewCutOff = false;
        // (the buddy's fork: with a pillbox going up, the heal wait in its cell may go on building, Tuning pillbox_heal_build: in
        // the drill room the wait stood in the bare cell under fire and the box was never finished, bent-f; in real fortresses
        // realfort-a-bent-h without it got 10 rods against bent-g's 22, so on by default)
        // (Tuning heal_build_near, on by default since route jar 2, which saw the same loop for 3.7 minutes: that only within the
        // leash of the box's cell. in a cover elsewhere the build's
        // walk left it and the run's walked back, every half second, on fire, realfort-ab-leash-3 run 4)
        boolean healBuild = building && adris.altoclef.util.helpers.Tuning.get("pillbox_heal_build", 1) > 0
                && (adris.altoclef.util.helpers.Tuning.get("heal_build_near", 0) <= 0 || (_pillbox != null
                && mod.getPlayer().position().distanceTo(Vec3.atBottomCenterOf(_pillbox.cell())) <= BlazeFight.PILLBOX_LEASH));
        if (_fight.mode() == BlazeFightRules.Mode.RUN && !healBuild) {
            // out of their sight and healing, the spawner can wait. standing here is the plan so it counts as camping, unless
            // there are blazes we could go get, then it is just a breather and not a dud spawner
            setDebugState("Recovering away from the blazes");
            // a run that stopped healing is dead time just like a dud spawner, the rods watch clocks have to see it
            _camping = _fight.reachable() == 0 || _fight.runGaveUp();
            // (the buddy's fork, Tuning box_home: the heal wait in the box is sealed, BoxHomeRules.sealHeal)
            Task seal = sealHealStart(mod);
            if (seal != null) return seal;
            return null;
        }

        // (the route's exit, Tuning route_exit: an order of rods of its own with its count in the bag goes back through a portal;
        // the fight and the heal above come first)
        if (_bareOrder && adris.altoclef.util.helpers.RouteRules.exitOn() && !adris.altoclef.util.helpers.RouteRules.exitGaveUp()
                && super.isFinished(mod)) {
            Task out = exitStep(mod);
            if (out != null) return out;
        }

        // (the buddy's fork: a pillbox under way goes up before the hiding and the looks; the fight above comes first)
        adoptPillbox();
        if (_pillbox != null && !_pillbox.isFinished(mod)) {
            setDebugState("Building a pillbox by the spawner");
            return _pillbox;
        }
        if (_pillbox != null && _pillbox.nearlyBuilt(mod) && !_pillboxCornered && mod.getClientBaritone().getPlayerContext() != null) {
            _pillboxCornered = true;
            // (the cell is the fight's corner only now it stands: as the corner while bare, every run went into it and stood
            // there in the fire, corner23's first check, both runs dead at the cell)
            _fight.corner(_pillbox.cell());
            // (the looks from the planned look out alone: the cells read here still had the room without the box's blocks, and the
            // looks went to cells through its walls, behind the back wall 108 times and never to the look out, roof-a run 4)
            _lure = new BlazeLureTask(_pillbox.cell(), _pillbox.lookout(), java.util.List.of(_pillbox.lookout()), java.util.List.of()).centred();
            Debug.logInternal("blaze camp: the pillbox stands, its cell the corner at " + _pillbox.cell().toShortString());
            if (_far != null && _pillbox == _farBox) {
                _farTrip.reset();
                Debug.logInternal("strategy far: the box stands at " + _pillbox.cell().toShortString() + ", " + secs(mod.getWorld().getGameTime() - _farPlannedAt)
                        + " s after it was planned");
            }
        }
        // (the box kept closed, steering 36: a block of it gone is put back in the next lull, from inside: every REPAIR_CHECK
        // ticks, camping, with no blaze within pillbox_quiet. off unless pillbox_repair)
        if (_pillbox != null && _pillboxCornered && adris.altoclef.util.helpers.Tuning.get("pillbox_repair", 0) > 0) {
            long now = mod.getWorld().getGameTime();
            if (now - _repairCheckedAt >= REPAIR_CHECK || now < _repairCheckedAt) {
                _repairCheckedAt = now;
                java.util.List<BlockPos> holes = _pillbox.holes(mod);
                if (!holes.isEmpty() && _fight.mode() == BlazeFightRules.Mode.CAMP
                        && _fight.nearestBlaze() > adris.altoclef.util.helpers.Tuning.get("pillbox_quiet", PILLBOX_QUIET)) {
                    _pillbox.repair(mod, holes);
                    setDebugState("Putting the pillbox's blocks back");
                    return _pillbox;
                }
            }
        }

        // (the buddy's fork: a crowd about, so into a hiding place of the fight's and the looks from it, see BlazeFight.noteCrowd)
        Task hide = brewFirst ? null : _fight.hideTask(mod);
        // (the buddy's fork, Tuning lure_cap, off by default: a hide that drew no blaze into reach for the cap is over, its
        // pocket barred, BlazeFight.hideCapped; the camp's own corner as the hiding place is dropped too, and the tick goes on
        // as with no hide)
        // (the buddy's fork, Tuning box_home: no hiding place elsewhere while the box holds; one in the box is the box)
        if (hide != null && homeHolds() && _fight.hidePlace() != null && !_pillbox.holds(_fight.hidePlace())) {
            homeSkip("the hiding place at " + _fight.hidePlace().toShortString());
            hide = null;
        }
        if (hide != null) {
            BlockPos hidAt = _fight.hidePlace();
            if (_fight.hideCapped(mod)) {
                if (hidAt != null && hidAt.equals(_fight.corner())) dropEmptyCamp(mod, hidAt, -1, "hiding there");
                hide = null;
            }
        }
        if (hide != null) {
            setDebugState("Hiding from the blazes");
            _camping = true;
            return hide;
        }

        // (the buddy's fork, Tuning brew_errand, on by default since the route (steering 118): the cream and the wart on an errand of their own before the
        // spawner fight, after the fight's own tick, the boxes and the hiding place; while it is under way brewStep's chance
        // errands are held off, and by the spawner with nothing in sight the buddy waits rather than taking the camp)
        Task errand = brewErrand(mod);
        // (Tuning route_hold: the route's phase 3 under way, any fire resistance potion waits for the blazes, FireRes.holdsRoute)
        if (_errandOn && !exitFree() && !adris.altoclef.util.helpers.RouteRules.holdFightOn()) adris.altoclef.util.helpers.FireRes.routeHolds(mod.getWorld().getGameTime());
        if (errand != null) {
            return errand;
        }
        if (_errandWaits) {
            setDebugState(_errandStep == adris.altoclef.util.helpers.BrewErrandRules.Step.CREAM ? "Brew errand: waiting for a magma cube"
                    : "Brew errand: looking for a nether wart");
            return null;
        }
        Task brew = _errandHolds ? null : brewStep(mod);
        if (brew != null) {
            return brew;
        }
        // If we have a blaze spawner, stand next to it in the open and let them come.
        if (_foundBlazeSpawner != null) {
            // (the route: the trade and the errand over, the blazes now)
            // (not while the errand still runs: its walk round the spawner may hand a tick on, route jar 2)
            if ((_frTrade == null || !_frTrade.live()) && !_errandOn) routePhase(adris.altoclef.util.helpers.RouteRules.RODS2);
            // (route jar 2: the first two rods in and no brew to come, the cream or the wart missing or the brew given up: the
            // rest of the rods are phase 6, with the fallback's line; route jar 1 counted them all under phase 4)
            if (_routePhase == adris.altoclef.util.helpers.RouteRules.RODS2 && _brewSince < 0 && !BrewFireResistanceTask.pending()
                    && mod.getItemStorage().getItemCount(Items.BLAZE_ROD) >= 2) {
                // (route_slime_cream: a slime ball stands for the cream, SlimeCream)
                boolean creamIn = adris.altoclef.util.helpers.SlimeCream.have(mod);
                boolean wartIn = mod.getItemStorage().hasItem(Items.NETHER_WART) || PotionHelper.count(mod, Potions.WATER) == 0;
                boolean bottles = PotionHelper.count(mod, Potions.WATER) + PotionHelper.count(mod, Potions.AWKWARD) > 0;
                if (tradeFireDone(mod)) {
                    // (Tuning route_trade_fire: the trade gave the fire for every rod, no brew to come)
                    routePhase(adris.altoclef.util.helpers.RouteRules.RODS);
                } else if (_brewGaveUp || !bottles || !creamIn || !wartIn) {
                    noteNoBrew(mod, _brewGaveUp ? "the brew given up" : !bottles ? "no bottles" : !creamIn && !wartIn ? "no cream, no wart" : !creamIn ? "no cream" : "no wart");
                    routePhase(adris.altoclef.util.helpers.RouteRules.RODS);
                }
            }
            // a wither skeleton pack at the spawner: hold where we are, the rods watch counts it as dud time and moves us on
            // if they never leave. walking in is how the last two runs ended
            // (the buddy's fork, Tuning far_box: not with a far box standing, out of the pack's way: the hold would keep the buddy
            // wherever it stood, out on a spawn trip too. the trips stay home while the pack is there, farTripStep)
            boolean farStands = _far != null && _pillbox == _farBox && _pillboxCornered;
            int pack = farStands ? 0 : BlazeFight.witherSkeletonsNear(mod, Vec3.atCenterOf(_foundBlazeSpawner), BlazeFightRules.PACK_SPAWNER_RADIUS);
            // (the buddy's fork, Tuning box_home: no wait for the pack; a wither skeleton is 2.4 high and does not fit the box, it is
            // fought one at a time at the opening)
            if (!farStands && BlazeFightRules.packNear(pack) && adris.altoclef.util.helpers.BoxHomeRules.on()) {
                if (!_foundBlazeSpawner.equals(_homePackSaidFor)) {
                    _homePackSaidFor = _foundBlazeSpawner;
                    Debug.logInternal("box home: " + pack + " wither skeletons within " + (int) BlazeFightRules.PACK_SPAWNER_RADIUS + " of the spawner "
                            + _foundBlazeSpawner.toShortString() + ", no wait, the box is home");
                }
            } else if (!farStands && BlazeFightRules.packNear(pack) && packWaits(mod, pack)) {
                setDebugState("wither skeletons at the spawner, waiting");
                _camping = true;
                return null;
            }
            // (the inland step may end past the camp radius, walking back to the spawner would undo it)
            pickCampSpot(mod);
            BlockPos camp = _campSpot != null ? _campSpot : _foundBlazeSpawner.above();
            // (a standing pillbox's look out is two steps from its cell, 1.5 from the cell's middle: at CAMP_SPOT_RADIUS every
            // look out to it was cut short by the walk back, "Going to blaze spawner" 23 times and 3 looks in six game minutes,
            // a stall with the box built whole, bent-d run 1)
            double campRadius = _campSpot != null ? (_pillbox != null && _pillboxCornered ? PILLBOX_RADIUS : CAMP_SPOT_RADIUS) : CAMP_RADIUS;
            // (S137, the repair after smoke8, Tuning risk_camp_back: the way back to the camp's place after a run for the danger
            // meter waits on the group it fled from, BlazeFightRules.campBackHold)
            Task backHeld = campBackHeld(mod, _fight.corner() != null ? _fight.corner() : camp);
            if (backHeld != null) return backHeld;
            // (the buddy's fork, Tuning far_box, off by default, steering 89: the far box's spawn trips, before the walk back into
            // it. out of the box into the spawner's range till a blaze has spawned and seen the buddy, then the walk below and the
            // lure take over)
            // (again after the pick: a new spawner's camp is a new box, or none)
            if (_far != null && _pillbox == _farBox && _pillboxCornered) {
                int trip = farTripStep(mod);
                if (trip == 1) {
                    setDebugState("Spawn trip: into the spawner's range");
                    _camping = true;
                    return _farWalk;
                }
                if (trip == 2) {
                    setDebugState("Spawn trip: waiting for a blaze to spawn and see the buddy");
                    _camping = true;
                    return null;
                }
            }
            // (the buddy's fork: outside a standing pillbox, round to its open side first. aimed at the cell itself, the walk from
            // a walled side drew the buddy to the wall nearest the cell, every block of the box protected, and the walk and the
            // lure took turns there till the stall: twelve game minutes, about eight stalls in the blocks of 6 Nov 2026 morning,
            // the yardstick's bent-n-ap-3 on 8 rods among them. from the door the way in through the look out works)
            BlockPos door = _campStep == null && _pillbox != null && _pillboxCornered && camp.equals(_pillbox.cell()) && _doorGaveUp != _pillbox ? _pillbox.door() : null;
            if (door != null && !_pillbox.holds(mod.getPlayer().blockPosition()) && !door.equals(mod.getPlayer().blockPosition())) {
                // (the door itself out of reach: "No path found" 49 times in three minutes on the way to it, rod-1 run 5. after
                // DOOR_WALK_TICKS this box gets the walk at its cell again)
                long now = mod.getWorld().getGameTime();
                if (_doorWalkSince < 0 || now < _doorWalkSince) _doorWalkSince = now;
                if (now - _doorWalkSince > DOOR_WALK_TICKS) {
                    _doorGaveUp = _pillbox;
                    Debug.logInternal("blaze camp: the pillbox's open side " + door.toShortString() + " not reached in " + DOOR_WALK_TICKS / 20 + " s, the walk at its cell");
                } else {
                    setDebugState("Round to the pillbox's open side");
                    _toSpawner = true;
                    return new GetToBlockTask(door, false);
                }
            } else {
                _doorWalkSince = -1;
            }
            if (_campStep == null && !campHere(mod, camp, campRadius) && rushWalk()) {
                camp = _campSpot != null ? _campSpot : _foundBlazeSpawner.above();
                campRadius = _campSpot != null ? CAMP_SPOT_RADIUS : CAMP_RADIUS;
            }
            if (_campStep == null && campHere(mod, camp, campRadius)) _rushWalkTicks = 0;
            if (_campStep == null && !campHere(mod, camp, campRadius)) {
                if (_fireWalk.outOfCamp(mod.getWorld().getGameTime())) Debug.logInternal("blaze camp: the walk to a fire led out of the camp, that fire left for " + FireWalk.LEFT_TICKS / 20 + " s");
                setDebugState("Going to blaze spawner (" + (RunZones.INSTANCE.active(_zoneNow) + _deathZones.active(_zoneNow)) + " zones)");
                _toSpawner = true;
                return campWalk(mod, camp);
            }
            // Put out fire that might mess with us.
            Optional<BlockPos> nearestFire = mod.getBlockTracker().getNearestWithinRange(_foundBlazeSpawner, 5, Blocks.FIRE);
            // (not out of a standing pillbox for a fire by the spawner: the walk to it was out in every blaze's sight, bent-e
            // run 1; one in the box is still put out)
            // (Tuning fire_in_box, off by default: in the box means on its own cells. a fire outside the wall, 2.45 from the
            // cell's middle, was "in the box", its walk found no path, the wander put the buddy on the wall and out, and the box
            // was never got back into: dead outside it, realfort-ab-leash-3 run 1)
            boolean fireInBox = adris.altoclef.util.helpers.Tuning.get("fire_in_box", 0) > 0;
            // (the buddy's fork, Tuning box_home: while the box holds only a fire in its cells or its door is put out, from
            // inside; any other is left)
            if (homeHolds()) {
                BlockPos boxDoor = _pillbox.door();
                Optional<BlockPos> inBox = mod.getBlockTracker().getNearestWithinRange(_pillbox.cell(), 3, Blocks.FIRE)
                        .filter(f -> adris.altoclef.util.helpers.BoxHomeRules.fireOut(_pillbox.holds(f), f.equals(boxDoor)));
                if (inBox.isEmpty() && nearestFire.isPresent()) homeSkip("the fire walk");
                nearestFire = inBox;
            } else if (nearestFire.isPresent() && _pillbox != null && _pillboxCornered
                    && (fireInBox ? !_pillbox.holds(nearestFire.get())
                    : !nearestFire.get().closerToCenterThan(Vec3.atCenterOf(_pillbox.cell()), PILLBOX_RADIUS))) nearestFire = Optional.empty();
            // (the buddy's fork: a fire not put out after FIRE_TICKS spent on it is left for good. one out of reach was picked
            // again every tick, "No path found" over and over, and the camp's wait never came: three minutes at the spawner with
            // no rod, piece2side-2 run 2. ticks spent on it, not since it was first picked: a fight in between does not count)
            // (behind Tuning fire_limit, off by default, steering 78, with roof_centre under the same suspicion)
            // (Tuning fire_at_spot, a fix, on by default: at a camp spot (the box's open side, eight off the spawner) a fire is
            // put out only within a block of the spot's radius. one by the spawner took the buddy out of the spot's radius, the
            // walk back to the spot came first, then the fire again: "Going to blaze spawner" and "Clearing fire" by turns, 9%
            // of the brewed potions' minutes in the runs that died in phase 6, 12 Nov 2026)
            if (nearestFire.isPresent() && _campSpot != null && adris.altoclef.util.helpers.Tuning.get("fire_at_spot", 1) > 0
                    && !nearestFire.get().closerToCenterThan(Vec3.atCenterOf(camp), campRadius + 1)) nearestFire = Optional.empty();
            // (Tuning fire_walk_once, a fix, on by default: with no camp spot the same turns, FireWalk)
            if (nearestFire.isPresent() && adris.altoclef.util.helpers.Tuning.get("fire_walk_once", 1) > 0
                    && _fireWalk.left(nearestFire.get(), mod.getWorld().getGameTime())) nearestFire = Optional.empty();
            boolean fireLimit = adris.altoclef.util.helpers.Tuning.get("fire_limit", 0) > 0;
            if (fireLimit && nearestFire.isPresent() && _fireLeft.contains(nearestFire.get())) nearestFire = Optional.empty();
            // (Tuning fireproof_rush: no fire put out while the effect has more than ten seconds left; the rods are picked up
            // at once, and the blazes light fires faster than they go out)
            if (nearestFire.isPresent() && FightOpenRules.fireWalkable(_rush)) nearestFire = Optional.empty();
            if (fireLimit && nearestFire.isPresent()) {
                if (!nearestFire.get().equals(_fireAt)) {
                    _fireAt = nearestFire.get();
                    _fireTicks = 0;
                }
                if (++_fireTicks > FIRE_TICKS) {
                    _fireLeft.add(_fireAt);
                    Debug.logInternal("blaze camp: the fire at " + _fireAt.toShortString() + " not put out in " + FIRE_TICKS / 20 + " s, left");
                    _fireAt = null;
                    nearestFire = Optional.empty();
                }
            }
            _fireWalk.to(nearestFire.orElse(null));
            if (nearestFire.isPresent()) {
                setDebugState("Clearing fire around spawner to prevent loss of blaze rods.");
                return new PutOutFireTask(nearestFire.get());
            }
            // the camp spot may be a rim, one step inland first. no new mode, it is the same wait with a short walk in front
            Task inland = stepInland(mod);
            if (inland != null) {
                setDebugState("Stepping off the edge before camping");
                return inland;
            }
            // nothing is in reach or we would be fighting it, so this is a dud spawner as far as the relocate timer goes
            _camping = true;
            // (Tuning open_attack: no lure with fewer than three blazes about, the wait as without one)
            if (_lure != null && _fight.corner() != null && !_fight.open()) {
                // (the buddy's fork, Tuning lure_cap, off by default: looks that drew no blaze into reach for the cap drop this
                // corner (or standing pillbox), the camp picked again without it on the next tick: another corner, else as
                // with none)
                long cap = adris.altoclef.util.helpers.BlazeCapRules.lureCapTicks();
                BlockPos at = _fight.corner();
                // (box_home: the box is home while it holds, no lure cap drops it)
                if (cap > 0 && homeHolds() && _fight.corner().equals(_pillbox.cell())) cap = 0;
                // (Tuning lure_blind, route jar 2: looks no blaze saw end the lure as the cap does, BlazeLureTask.blindLooks)
                int blindLimit = BlazeLureTask.blindLimit();
                if (blindLimit > 0 && !(homeHolds() && at.equals(_pillbox.cell())) && _lure.blindLooks() >= blindLimit) {
                    Debug.logInternal("lure blind: " + _lure.blindLooks() + " looks in a row no blaze saw from the corner at " + at.toShortString());
                    dropEmptyCamp(mod, at, _lure.looks(), "looking out from it, no blaze saw a look");
                    setDebugState("Waiting near blaze spawner for blazes to spawn");
                    return null;
                }
                if (cap > 0 && _campLureWatch.tick(BlazeCover.key(at.getX(), at.getY(), at.getZ()), mod.getWorld().getGameTime(), _fight.killAt(), cap)) {
                    dropEmptyCamp(mod, at, _lure.looks(), "looking out from it");
                    setDebugState("Waiting near blaze spawner for blazes to spawn");
                    return null;
                }
                setDebugState("Luring the blazes round the corner");
                return _lure;
            }
            // (the buddy's fork, Tuning camp_step_in, off by default: minutes at the fire-proof camp of the open side with no
            // blaze in reach, a stand by the spawner, campStepIn; the walk to it from the next tick)
            campStepIn(mod);
            setDebugState(_fight.around() > 0 ? "Waiting for the blazes to come in reach" : "Waiting near blaze spawner for blazes to spawn");
            return null;
        }
        // (the buddy's fork, Tuning nether_restock, steering 70 point 2: the throwaways topped up with netherrack on the way, as
        // #gamer's NetherPhase does, so a lava bridge or a pillbox never stops for blocks; never by the spawner: no spawner is
        // known here)
        if (adris.altoclef.util.helpers.Tuning.get("nether_restock", 0) > 0) {
            Task dig = _restock.tickPhase(mod, WorldHelper.getTicks() / 20.0);
            if (dig != null) {
                setDebugState("Restocking building blocks");
                return dig;
            }
        }
        // (Tuning spawner_keep) back to the spawner the rods came from before any search: once loaded, the pick takes it
        Task back = backToRodSpawner(mod);
        if (back != null) {
            setDebugState("Back to the blaze spawner the rods came from");
            return back;
        }
        // We need to find our fortress.
        // (the buddy's fork, Tuning fortress_sweep, steering 68: the region sweep with a memory per server and dimension, a
        // fortress a structure cell; the old search takes over once one is known near, or when the sweep gave up)
        if (adris.altoclef.util.helpers.Tuning.get("fortress_sweep", 0) > 0 && WorldHelper.getCurrentDimension() == Dimension.NETHER) {
            if (!_sweepTracking) {
                ObtainSweep.track(mod, true);
                _sweepTracking = true;
            }
            ObtainSweep sweep = ObtainSweep.of(mod);
            sweep.scan(mod);
            sweepHearsChunkDrop(mod, sweep);
            Task walk = sweep.step(mod);
            if (walk != null) {
                _sweepOldChunk = null;
                setDebugState("Sweeping the nether's structure cells for a fortress");
                return walk;
            }
            if (sweep.handedOver() != null) {
                noteSweepOldChunk();
                reseedOldSearch(mod, sweep.handedOver());
            } else {
                _sweepOldChunk = null;
            }
            // (the sweep's 3x3 round the portal swept with no fortress: the old search as before. nothing the buddy's order reads
            // gives the order of rods up from here, only the creeper hunt's tally does that)
            if (sweep.failed() && !_sweepFailLogged) {
                _sweepFailLogged = true;
                Debug.logInternal("fortress sweep: gave up (" + sweep.failure() + "), the old search");
            }
        }
        setDebugState("Searching for fortress/Traveling around fortress");
        return _searcher;
    }

    // brew_box 2: a failed box waits this long before the next (ticks), and the open brew's line once a brew
    static final int BREW_WAIT_TICKS = 1200;
    private int _brewWaitUntil = Integer.MIN_VALUE;
    // a brew of this order finished, its box through (route_brew_one: no second batch)
    private boolean _brewDone;
    private boolean _openLogged;

    private final adris.altoclef.tasks.speedrun.gamer.tasks.NetherBlockRestock _restock = new adris.altoclef.tasks.speedrun.gamer.tasks.NetherBlockRestock();

    private boolean _sweepTracking;
    private boolean _sweepFailLogged;
    // (fortress_sweep) the chunk the old search heads for while the sweep has handed it a fortress, noted only while it is not
    // dropped (a search kept from before may still head for a chunk dropped long ago)
    private net.minecraft.world.level.ChunkPos _sweepOldChunk;

    private void noteSweepOldChunk() {
        net.minecraft.world.level.ChunkPos[] to = new net.minecraft.world.level.ChunkPos[1];
        _searcher.thisOrChildSatisfies(task -> {
            if (task instanceof adris.altoclef.tasks.movement.GetToChunkTask g) {
                to[0] = g.chunk();
                return true;
            }
            return false;
        });
        if (to[0] != null && !adris.altoclef.util.helpers.ChunkUnreachable.has(WorldHelper.getCurrentDimension().name(), to[0].x(), to[0].z())) {
            _sweepOldChunk = to[0];
        }
    }

    // (sweep_hand_reseed, ObtainSweep.reseedOldSearch) the fortress the old search was started afresh for, once a fortress
    private adris.altoclef.tasks.speedrun.gamer.RunState.Pos _sweepReseededFor;

    private void reseedOldSearch(AltoClef mod, adris.altoclef.tasks.speedrun.gamer.RunState.Pos handed) {
        if (handed.equals(_sweepReseededFor) || !(_searcher instanceof adris.altoclef.tasks.movement.SearchChunksExploreTask search)) return;
        net.minecraft.world.level.ChunkPos[] to = new net.minecraft.world.level.ChunkPos[1];
        _searcher.thisOrChildSatisfies(task -> {
            if (task instanceof adris.altoclef.tasks.movement.GetToChunkTask g) {
                to[0] = g.chunk();
                return true;
            }
            return false;
        });
        if (to[0] == null || !ObtainSweep.reseedOldSearch(ObtainSweep.reseedOn(), handed.x, handed.z, to[0].x(), to[0].z())) return;
        _sweepReseededFor = handed;
        Debug.logInternal("fortress sweep: the old search headed for chunk [" + to[0].x() + ", " + to[0].z() + "], past "
                + ObtainSweep.HandOver.KEEP + " blocks from the fortress handed to it at " + handed.x + " " + handed.y + " " + handed.z
                + ": started afresh round the buddy (sweep_hand_reseed)");
        _sweepOldChunk = null;
        search.resetSearch(mod);
    }

    // (fortress_sweep) the chunk the old search headed for was dropped (sea_stuck_drop_chunk, and the whole chunk search with
    // it): the sweep gives up the fortress it handed over and walks on to its next cell. without it the sweep handed the same
    // fortress over again, and the old search, its chunks gone, wandered for ever
    private void sweepHearsChunkDrop(AltoClef mod, ObtainSweep sweep) {
        net.minecraft.world.level.ChunkPos c = _sweepOldChunk;
        if (c == null || !adris.altoclef.util.helpers.ChunkUnreachable.has(WorldHelper.getCurrentDimension().name(), c.x(), c.z())) return;
        _sweepOldChunk = null;
        sweep.oldSearchDropped(mod, "the old search's chunk search dropped at chunk [" + c.x() + ", " + c.z() + "] (sea_stuck_drop_chunk)");
    }

    // (the buddy's fork: a cube for the cream only in the fortress, on our own level, clear of lava and of any drop. one eleven
    // blocks down by a lava sea drew the hunt off a ledge into it, 24 seconds into the nether (attempt 223); with lava only
    // looked for round the cube, the next hunt went along a ledge over the sea, a skeleton's hit knocked the buddy off and it
    // fell eighteen blocks into it (227), 4 Nov 2026. a cube on the fortress's bricks is on its floor)
    private static boolean creamCube(AltoClef mod, MagmaCube cube) {
        return creamCubeWhyNot(mod, cube) == null;
    }

    // null when the cube may be hunted for its cream, else the first rule it fails (the count line's words)
    // (package-wide: CollectMagmaCreamTask hunts by the same rules)
    static String creamCubeWhyNot(AltoClef mod, MagmaCube cube) {
        return creamCubeWhyNot(mod, cube, false);
    }

    // anyLevel: the brew errand's hunt (Tuning brew_errand), a cube on any level of the fortress, the path finds the way
    static String creamCubeWhyNot(AltoClef mod, MagmaCube cube, boolean anyLevel) {
        var us = mod.getPlayer();
        if (us == null) return "level";
        // (Tuning route_away_wall: in phase 3 a cube in a zone walked away from is passed over while the zone lives)
        if (anyLevel && adris.altoclef.util.helpers.RouteRules.awayPassOver(cube.getX(), cube.getZ(), mod.getWorld().getGameTime())) return "zone";
        // (Tunings cream_down and cream_up: how far below and above our feet a cube may be, 2 and 3 by default. in the fortress the
        // cubes in reach were nearly all on another level, brew2-s8-1, 5 Nov 2026)
        if (!anyLevel && (cube.getY() < us.getY() - adris.altoclef.util.helpers.Tuning.get("cream_down", 2)
                || cube.getY() > us.getY() + adris.altoclef.util.helpers.Tuning.get("cream_up", 3))) return "level";
        BlockPos at = creamCubeAt(mod, cube, anyLevel);
        Block floor = mod.getWorld().getBlockState(at.below()).getBlock();
        // (Tuning cream_wild: also a cube met on the way to the fortress, on any sturdy ground but magma; the rules for lava, the
        // sea and drops below still hold. Off by default: in the fortress the floor is its bricks)
        boolean bricks = floor == Blocks.NETHER_BRICKS || floor == Blocks.NETHER_BRICK_SLAB || floor == Blocks.NETHER_BRICK_STAIRS;
        boolean wild = adris.altoclef.util.helpers.Tuning.get("cream_wild", 0) > 0 && floor != Blocks.MAGMA_BLOCK
                && mod.getWorld().getBlockState(at.below()).isFaceSturdy(mod.getWorld(), at.below(), net.minecraft.core.Direction.UP);
        // (Tuning route_cream_ground, off by default, route jar 8's B arm: the errand's hunt takes a cube on any ground with a
        // solid top but magma, a slab, a stair, a fence or soul sand among them, not only a sturdy face; the rules below hold)
        boolean ground = anyLevel && creamGroundOn() && floor != Blocks.MAGMA_BLOCK
                && !mod.getWorld().getBlockState(at.below()).getCollisionShape(mod.getWorld(), at.below()).isEmpty();
        if (!bricks && !wild && !ground) return "floor";
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -3, -3), at.offset(3, 1, 3))) {
            if (mod.getWorld().getBlockState(p).getBlock() == Blocks.LAVA) return "lava";
        }
        var cells = baritone.pathing.movement.CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        if (baritone.pathing.movement.CliffAvoidance.overSea(cells, at.getX(), at.getY(), at.getZ())) return "sea";
        if (baritone.pathing.movement.CliffAvoidance.dropNear(cells, at.getX(), at.getY(), at.getZ())) return "drop";
        // the kill task's own lava check (lava by us, by the cube, or on the line between): without it a cube passed here, the
        // kill held 8 s and banned it, and the ban's end picked it again, eleven times in three minutes (live watch, 7 Nov 2026)
        if (adris.altoclef.util.helpers.LavaShore.approachBlocked(cells, us.getX(), us.getY(), us.getZ(), cube.getX(), cube.getY(), cube.getZ())) return "shore";
        // (Tuning route_cube_alone, route jar 7: the errand's hunt takes a cube of size 2 alone, with the buddy's health up,
        // RouteRules.cubeWhyNot; asked last, so the held cube's lava and sea let-go still sees those first)
        if (anyLevel) {
            // (Tuning route_cube_foe: no hunt with a skeleton by the buddy or the cube, RouteRules.cubeFoeWhy)
            if (cubeFoeWhyNot(mod, cube) != null) return "foe";
            return cubeAloneWhyNot(mod, cube);
        }
        return null;
    }

    // the foe rule's verdict on a cube (Tuning route_cube_foe), null with the rule off or no skeleton within its radius of the
    // buddy or of the cube. the tracker files an entity under its own class, so each kind is asked apart
    static String cubeFoeWhyNot(AltoClef mod, MagmaCube cube) {
        double radius = adris.altoclef.util.helpers.RouteRules.cubeFoe();
        if (radius <= 0) return null;
        var us = mod.getPlayer();
        double toUs = Double.MAX_VALUE;
        double toCube = Double.MAX_VALUE;
        java.util.List<net.minecraft.world.entity.monster.skeleton.AbstractSkeleton> foes = new java.util.ArrayList<>();
        foes.addAll(mod.getEntityTracker().getTrackedEntities(net.minecraft.world.entity.monster.skeleton.WitherSkeleton.class));
        foes.addAll(mod.getEntityTracker().getTrackedEntities(net.minecraft.world.entity.monster.skeleton.Skeleton.class));
        for (var s : foes) {
            if (!s.isAlive()) continue;
            toUs = Math.min(toUs, s.distanceTo(us));
            toCube = Math.min(toCube, s.distanceTo(cube));
        }
        return adris.altoclef.util.helpers.RouteRules.cubeFoeWhy(toUs, toCube, radius);
    }

    // Tuning route_cream_ground (off by default; route jar 8, 9 Nov 2026): the B arm of the cream's A/B block. realfort-route-5's
    // count lines left cubes in range for "floor" 1023 times. cream_wild already takes any sturdy ground but magma, so a
    // "floor" is a cube over lava or air, on magma, or on ground with no sturdy top (a slab, a stair, a fence, soul sand):
    // with the switch the errand's hunt takes the last kind too, and a jumping cube is judged by the ground up to
    // CubeWay.GROUND_DOWN under it (4 without); the lava, sea, drop, shore, crowd and alone checks and the 14 hp rule hold
    static boolean creamGroundOn() {
        return adris.altoclef.util.helpers.Tuning.get("route_cream_ground", 0) > 0;
    }

    // the cell a cube is judged at: its own, a jumping one's (any level, the route's errand) the air cell over the ground it
    // jumped from. with the air under it as its floor, a jumping cube failed "floor" every other tick and the hunt let go and
    // took it again, route jar 1's ping-pong; Tuning route_errand
    static BlockPos creamCubeAt(AltoClef mod, MagmaCube cube, boolean anyLevel) {
        BlockPos at = cube.blockPosition();
        // (Tuning route_cream_foot, off by default, route jar 10's B arm: a cube standing on a block's rim with its middle over
        // air is judged at the block it stands on; the lava, sea, drop and shore rules then look round that cell)
        if (anyLevel && creamFootOn()) {
            BlockPos foot = creamFooting(mod, cube);
            if (foot != null) return foot.above();
        }
        if (anyLevel && !cube.onGround() && adris.altoclef.util.helpers.RouteRules.errandOn()) {
            int down = creamGroundOn() ? adris.altoclef.util.helpers.CubeWay.GROUND_DOWN : 4;
            for (int i = 0; i < down && mod.getWorld().getBlockState(at.below()).isAir(); i++) at = at.below();
        }
        return at;
    }

    // what a cube left for "floor" stands over, for the count line: lava, air, magma, or the block's id
    static String creamFloorKind(AltoClef mod, MagmaCube cube, boolean anyLevel) {
        BlockPos at = creamCubeAt(mod, cube, anyLevel).below();
        var state = mod.getWorld().getBlockState(at);
        if (state.getBlock() == Blocks.LAVA) return "lava";
        if (state.isAir()) return "air";
        if (state.getBlock() == Blocks.MAGMA_BLOCK) return "magma";
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
    }

    // Tuning route_cream_foot (off by default; route jar 10, 9 Nov 2026): the B arm of the route's phase 3 block on the
    // cream. route jar 9's count lines (realfort-p3-smoke) told the cubes left for "floor" over air apart: 126 of 139 stood
    // on the ground with their middle over a rim (87 big ones, 39 of size 2), 6 jumped high, 7 hung over a depth. a cube
    // judged at its middle's cell failed the floor rule on solid ground; with the switch it is judged at its footing
    static boolean creamFootOn() {
        return adris.altoclef.util.helpers.Tuning.get("route_cream_foot", 0) > 0;
    }

    // the block a cube stands on when its middle is over air: of the blocks with a collision shape in the row under its box,
    // the one nearest its middle; null when its middle has a block under it, or nothing under its box touches it
    static BlockPos creamFooting(AltoClef mod, MagmaCube cube) {
        var world = mod.getWorld();
        if (!world.getBlockState(cube.blockPosition().below()).isAir()) return null;
        var box = cube.getBoundingBox();
        int y = net.minecraft.util.Mth.floor(box.minY - 0.01);
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (int x = net.minecraft.util.Mth.floor(box.minX); x <= net.minecraft.util.Mth.floor(box.maxX - 1e-6); x++) {
            for (int z = net.minecraft.util.Mth.floor(box.minZ); z <= net.minecraft.util.Mth.floor(box.maxZ - 1e-6); z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (world.getBlockState(p).getCollisionShape(world, p).isEmpty()) continue;
                double dx = x + 0.5 - cube.getX(), dz = z + 0.5 - cube.getZ();
                if (dx * dx + dz * dz < bestD) {
                    bestD = dx * dx + dz * dz;
                    best = p;
                }
            }
        }
        return best;
    }

    // what a cube left for "floor" over air is, for the count line (route jar 9, 9 Nov 2026: realfort-route-6's errand
    // count lines left cubes for "floor" 648 times, 450 of them over air, and the cream came in 5 of 16 runs at phase 4):
    // "edge" a block under the cube's box with its middle over air (a wide cube on a bridge's rim), "high" ground within 12
    // under its middle but further than the walk-down looked (a cube jumping high), "deep" none within 12 (falling, or over
    // the open nether)
    static String creamAirKind(AltoClef mod, MagmaCube cube, boolean anyLevel) {
        var world = mod.getWorld();
        var box = cube.getBoundingBox();
        int y = net.minecraft.util.Mth.floor(box.minY - 0.01);
        for (int x = net.minecraft.util.Mth.floor(box.minX); x <= net.minecraft.util.Mth.floor(box.maxX - 1e-6); x++) {
            for (int z = net.minecraft.util.Mth.floor(box.minZ); z <= net.minecraft.util.Mth.floor(box.maxZ - 1e-6); z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (!world.getBlockState(p).getCollisionShape(world, p).isEmpty()) return "edge";
            }
        }
        BlockPos at = creamCubeAt(mod, cube, anyLevel);
        for (int i = 2; i <= 12; i++) {
            if (!world.getBlockState(at.below(i)).isAir()) return "high";
        }
        return "deep";
    }

    // the alone rule's verdict on a cube (Tuning route_cube_alone), null with the rule off or the cube fit by it
    static String cubeAloneWhyNot(AltoClef mod, MagmaCube cube) {
        double radius = adris.altoclef.util.helpers.RouteRules.cubeAlone();
        if (radius <= 0) return null;
        return adris.altoclef.util.helpers.RouteRules.cubeWhyNot(cube.getSize(), cubesBy(mod, cube, radius), mod.getPlayer().getHealth(),
                adris.altoclef.util.helpers.RouteRules.cubeBigOn());
    }

    // the other live magma cubes of any size within radius of a cube; with Tuning route_cube_big, a cube of the last big cube's
    // family does not count the rest of that family (RouteRules.inFamily)
    static int cubesBy(AltoClef mod, MagmaCube cube, double radius) {
        long now = mod.getWorld().getGameTime();
        boolean family = adris.altoclef.util.helpers.RouteRules.cubeBigOn()
                && adris.altoclef.util.helpers.RouteRules.inFamily(cube.getX(), cube.getY(), cube.getZ(), now);
        int n = 0;
        for (MagmaCube other : mod.getEntityTracker().getTrackedEntities(MagmaCube.class)) {
            if (other == cube || !other.isAlive() || other.distanceTo(cube) > radius) continue;
            if (family && adris.altoclef.util.helpers.RouteRules.inFamily(other.getX(), other.getY(), other.getZ(), now)) continue;
            n++;
        }
        return n;
    }

    private static double creamRange() {
        return adris.altoclef.util.helpers.Tuning.get("cream_range", CREAM_RANGE);
    }

    // the count line: cubes that drop cream (size 2 and up) within the hunt's range and within 64, and per rule how many were left
    private void logCreamCubes(AltoClef mod) {
        logCreamCubes(mod, false);
    }

    // errand: by the errand hunt's rules (any level, the tracker's ban, the cubes let go), what it actually hunts by (Tuning
    // route_errand; route jar 1's count said "level" for cubes the errand would have taken at any height)
    private void logCreamCubes(AltoClef mod, boolean errand) {
        int now = WorldHelper.getTicks();
        if (_creamLogAt >= 0 && now - _creamLogAt < CREAM_LOG_TICKS) return;
        _creamLogAt = now;
        var us = mod.getPlayer();
        double range = creamRange();
        int near = 0, fit = 0, far = 0, small = 0;
        java.util.Map<String, Integer> why = new java.util.TreeMap<>();
        java.util.List<Integer> dys = new java.util.ArrayList<>();
        // (route jar 8: what the cubes left for "floor" stand over, so the floor rule's refusals can be told apart)
        java.util.Map<String, Integer> under = new java.util.TreeMap<>();
        java.util.Map<String, Integer> air = new java.util.TreeMap<>();
        for (MagmaCube c : mod.getEntityTracker().getTrackedEntities(MagmaCube.class)) {
            if (!c.isAlive()) continue;
            double d = c.distanceTo(us);
            if (d > 64) continue;
            if (c.getSize() <= 1) {
                small++;
                continue;
            }
            if (d > range) {
                far++;
                continue;
            }
            near++;
            String no = creamCubeWhyNot(mod, c, errand);
            if (no == null && errand && !mod.getEntityTracker().isEntityReachable(c)) no = "no way";
            if (no == null && errand && CollectMagmaCreamTask.LET_GO.contains(c.getId())) no = "let go";
            // (Tuning route_cube_way, route jar 8: no walk to its stand, CubeWay)
            if (no == null && errand && !CollectMagmaCreamTask.wayTo(mod, c)) no = "no walk";
            if (no == null) fit++;
            else why.merge(no, 1, Integer::sum);
            if ("floor".equals(no)) {
                String kind = creamFloorKind(mod, c, errand);
                under.merge(kind, 1, Integer::sum);
                // (route jar 9: an air floor told apart, its size and whether the server says it is on the ground)
                if ("air".equals(kind)) air.merge(creamAirKind(mod, c, errand) + (c.onGround() ? "-ground" : "") + "-s" + c.getSize(), 1, Integer::sum);
            }
            if ((errand || "level".equals(no)) && dys.size() < 8) dys.add((int) Math.round(c.getY() - us.getY()));
        }
        Debug.logInternal("cream: " + near + " cubes within " + (int) range + " (" + fit + " fit" + (why.isEmpty() ? "" : ", left " + why)
                + (under.isEmpty() ? "" : ", the floor's " + under) + (air.isEmpty() ? "" : ", air " + air) + (dys.isEmpty() ? "" : ", dy " + dys) + "), " + far + " more within 64, " + small + " tiny; rods " + mod.getItemStorage().getItemCount(Items.BLAZE_ROD));
    }

    // the buddy's fork, Tuning brew_errand, on by default since the route (steering 118): the cream and the wart before the spawner fight, so the first two
    // rods make the stand and its powder, brewStep brews at once beside the spawner (the bag then holds what the fortress
    // start's cream kit gives) and the rest of the rods follow without leaving again. it begins once the fire resistance trade
    // is over (or at once with no trade) with bottles in the bag and the cream or the wart missing, a traded potion or none
    // (BrewErrandRules). the cream first, by CollectMagmaCreamTask's errand hunt (a cube at any height the path reaches, no
    // walk to the basalt deltas) within Tuning brew_errand_cream_s; then the wart the block tracker knows, at any distance,
    // within brew_errand_wart_s. on the way to the fortress what comes in sight is taken and no clock runs; once the spawner is
    // known the buddy goes to within BrewErrandRules.HOLD_NEAR of it and waits there, the camp not taken, for at most
    // brew_errand_seek_s with no cube in sight (WART_LOOK_S with no wart known). the fight's own tick comes first throughout.
    // given up, the chance errands of brewStep come back. null is no task of the errand's this tick; _errandHolds and
    // _errandWaits say what the rest of the tick does
    private Task brewErrand(AltoClef mod) {
        _errandHolds = false;
        _errandWaits = false;
        if (_errandEnded || adris.altoclef.util.helpers.Tuning.get("brew_errand", 0) <= 0) return null;
        // (Tuning route_trade_fire: the trade gave the fire for every rod: no wart, no cream, no brew)
        if (!_errandOn && tradeFireDone(mod)) {
            _errandEnded = true;
            return null;
        }
        var player = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        boolean trade = adris.altoclef.util.helpers.Tuning.get("fr_trade", 0) > 0 && _frTrade != null;
        boolean tradeLive = trade && _frTrade.live();
        if (trade && !tradeLive && _tradeOverAt < 0) _tradeOverAt = now;
        int water = PotionHelper.count(mod, Potions.WATER);
        boolean kit = adris.altoclef.util.helpers.BrewErrandRules.kit(water + PotionHelper.count(mod, Potions.AWKWARD));
        int cream = mod.getItemStorage().getItemCount(Items.MAGMA_CREAM);
        int wart = mod.getItemStorage().getItemCount(Items.NETHER_WART);
        // (route_slime_cream: with a slime ball the errand fetches the wart alone, SlimeCream)
        adris.altoclef.util.helpers.BrewErrandRules.Step step = adris.altoclef.util.helpers.BrewErrandRules.step(
                cream > 0 || adris.altoclef.util.helpers.SlimeCream.have(mod), wart > 0, water);
        if (!_errandOn) {
            boolean brewing = _brewSince >= 0 || _brewGaveUp || BrewFireResistanceTask.pending();
            if (adris.altoclef.util.helpers.BrewErrandRules.whyNot(tradeLive, kit, brewing, step) != null) return null;
            if (adris.altoclef.util.helpers.BrewErrandRules.creamNotWorth(adris.altoclef.util.helpers.Tuning.get("errand_potion_skip", 0) > 0,
                    cream > 0 || adris.altoclef.util.helpers.SlimeCream.have(mod), wart > 0, water,
                    FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.DRINK)
                            + FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.THROW))) {
                _errandEnded = true;
                Debug.logInternal("brew errand: not begun, a fire resistance potion in the bag and only the cream missing (errand_potion_skip)");
                noteNoBrew(mod, "no cream");
                return null;
            }
            _errandOn = true;
            _errandAt = now;
            routePhase(adris.altoclef.util.helpers.RouteRules.WART);
            _errandStep = step;
            _errandLastTick = now;
            _errandStepTicks = 0;
            _errandNoSight = 0;
            _errandCreamSeen = cream;
            _errandWartSeen = wart;
            _errandSinceGot = 0;
            _errandNearSaid = false;
            _errandPoint = 0;
            _errandPointAt = null;
            _errandDeadEnds.clear();
            _errandActSaid = null;
            Debug.logInternal("brew errand: begun (rods " + mod.getItemStorage().getItemCount(Items.BLAZE_ROD) + ", cream " + cream + ", wart " + wart
                    + "), " + (!trade ? "no trade" : secs(Math.max(0, now - _tradeOverAt)) + " s after the trade's end")
                    + (_foundBlazeSpawner == null ? ", no spawner yet" : ", the spawner " + (int) Math.round(player.position().distanceTo(Vec3.atCenterOf(_foundBlazeSpawner))) + " blocks off"));
        }
        // (a clock that went back, a new world: the errand's seconds from now on)
        if (now < _errandAt) _errandAt = now;
        if (now < _errandLastTick) _errandLastTick = now;
        if (step != _errandStep) {
            if (adris.altoclef.util.helpers.RouteRules.errandOn()) {
                // (the route's errand says what it got itself, routeErrand)
            } else if (_errandStep == adris.altoclef.util.helpers.BrewErrandRules.Step.CREAM && cream > 0) {
                Debug.logInternal("brew errand: cream got after " + secs(now - _errandAt) + " s");
            } else if (_errandStep == adris.altoclef.util.helpers.BrewErrandRules.Step.WART && wart > 0) {
                Debug.logInternal("brew errand: wart got after " + secs(now - _errandAt) + " s");
            }
            _errandStep = step;
            _errandStepTicks = 0;
            _errandNoSight = 0;
        }
        long gap = now - _errandLastTick;
        _errandLastTick = now;
        if (step == adris.altoclef.util.helpers.BrewErrandRules.Step.DONE) {
            // the cream and the wart in the bag: brewStep brews once the first two rods are in
            _errandOn = false;
            _errandEnded = true;
            if (adris.altoclef.util.helpers.RouteRules.errandOn()) {
                Debug.logInternal("brew errand: done after " + secs(now - _errandAt) + " s, cream " + cream + ", wart " + wart);
            }
            return null;
        }
        // (Tuning route_errand, on by default: the route's errand, both at once and looked for actively, routeErrand)
        if (adris.altoclef.util.helpers.RouteRules.errandOn()) return routeErrand(mod, now, gap, cream, wart, water, kit);
        boolean creamStep = step == adris.altoclef.util.helpers.BrewErrandRules.Step.CREAM;
        // (the cream step: a cube to hunt or its cream on the ground; the wart step: the fortress's own wart as the tracker
        // knows it, or a wart lying on the ground, at any distance)
        boolean inSight = creamStep ? CollectMagmaCreamTask.inSight(mod, true)
                : mod.getBlockTracker().anyFound(Blocks.NETHER_WART) || mod.getEntityTracker().getClosestItemDrop(player.position(), Items.NETHER_WART).isPresent();
        boolean near = _foundBlazeSpawner != null
                && player.position().distanceTo(Vec3.atCenterOf(_foundBlazeSpawner)) <= adris.altoclef.util.helpers.BrewErrandRules.HOLD_NEAR;
        adris.altoclef.util.helpers.BrewErrandRules.Act act = adris.altoclef.util.helpers.BrewErrandRules.act(step, inSight, _foundBlazeSpawner != null, near);
        if (act != adris.altoclef.util.helpers.BrewErrandRules.Act.SEARCH) _errandStepTicks = adris.altoclef.util.helpers.BrewErrandRules.own(_errandStepTicks, gap);
        _errandNoSight = adris.altoclef.util.helpers.BrewErrandRules.noSight(_errandNoSight, act, gap);
        if (creamStep) logCreamCubes(mod);
        String why = adris.altoclef.util.helpers.BrewErrandRules.giveUp(step, kit, _errandStepTicks, _errandNoSight,
                adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.Tuning.get("brew_errand_cream_s", adris.altoclef.util.helpers.BrewErrandRules.CREAM_S)),
                adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.Tuning.get("brew_errand_seek_s", adris.altoclef.util.helpers.BrewErrandRules.SEEK_S)),
                adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.Tuning.get("brew_errand_wart_s", adris.altoclef.util.helpers.BrewErrandRules.WART_S)));
        if (why != null) {
            Debug.logInternal("brew errand: given up (" + why + ") after " + secs(now - _errandAt) + " s");
            _errandOn = false;
            _errandEnded = true;
            return null;
        }
        _errandHolds = true;
        // (box_home: no errand while the box holds the buddy; the box is the camp, picked only once the errand is over unless
        // box_home picked it at the spawner first)
        if (homeHolds()) {
            homeSkip("the brew errand");
            return null;
        }
        switch (act) {
            case HUNT -> {
                if (_errandCream == null) _errandCream = new CollectMagmaCreamTask(1, true);
                setDebugState("Brew errand: a magma cube for its cream");
                return _errandCream;
            }
            case FETCH -> {
                if (_errandWart == null) _errandWart = TaskCatalogue.getItemTask("nether_wart", 1);
                setDebugState("Brew errand: a nether wart");
                return _errandWart;
            }
            case APPROACH -> {
                // (two blocks inside the line: the walk's goal counts by blocks, the line from the buddy's middle)
                setDebugState("Brew errand: towards the spawner, not into the fight");
                return new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(_foundBlazeSpawner, (int) adris.altoclef.util.helpers.BrewErrandRules.HOLD_NEAR - 2);
            }
            case WAIT -> {
                _errandWaits = true;
                return null;
            }
            default -> {
                // (no spawner yet and nothing in sight: the fortress search goes on)
                return null;
            }
        }
    }

    // the route's errand's dead end clock: an item got starts it again, step (game ticks) is added while the buddy is within
    // route_errand_near of the spawner, and a dead end ends the errand (the no-brew line). true when it ended now. where:
    // words for the line, what had the tick (empty: the errand itself)
    private boolean errandClock(AltoClef mod, long now, long step, int cream, int wart, int water, boolean kit, String where) {
        // (route_slime_cream: a slime ball in the bag is the cream, so no cube is hunted for it, SlimeCream)
        boolean wantCream = cream == 0 && !adris.altoclef.util.helpers.SlimeCream.have(mod);
        boolean wantWart = water > 0 && wart == 0;
        if (cream > _errandCreamSeen || wart > _errandWartSeen) {
            Debug.logInternal("brew errand: " + (cream > _errandCreamSeen ? "cream" : "wart") + " got after " + secs(now - _errandAt) + " s (cream "
                    + cream + ", wart " + wart + ")");
            _errandSinceGot = 0;
            _errandActSaid = null;
        }
        _errandCreamSeen = cream;
        _errandWartSeen = wart;
        boolean spawner = _foundBlazeSpawner != null;
        // (Tuning route_errand_near, on by default: the dead end's clock runs only within that many blocks of the spawner, so
        // the walk to the fortress is not its time; 0 is route jar 5's clock, anywhere once the spawner is known)
        double near = adris.altoclef.util.helpers.Tuning.get("route_errand_near", adris.altoclef.util.helpers.RouteRules.ERRAND_NEAR);
        double toSpawner = spawner ? mod.getPlayer().position().distanceTo(Vec3.atCenterOf(_foundBlazeSpawner)) : Double.POSITIVE_INFINITY;
        if (adris.altoclef.util.helpers.RouteRules.errandClockRuns(spawner, toSpawner, near)) {
            if (near > 0 && !_errandNearSaid) {
                _errandNearSaid = true;
                Debug.logInternal("brew errand: within " + (int) near + " of the spawner after " + secs(now - _errandAt) + " s, the dead end's clock runs ("
                        + (int) Math.round(toSpawner) + " blocks off)");
            }
            _errandSinceGot += step;
        }
        // (Tuning route_wart_far: once the far pass runs, its own clock is the dead end, RouteRules.wartFarDeadEnd)
        String why = !kit ? "the kit missing" : _wartFarAt >= 0
                ? adris.altoclef.util.helpers.RouteRules.wartFarDeadEnd(now - _wartFarAt, adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.RouteRules.WART_FAR_S),
                _wartAt != null && _wartStall <= adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.RouteRules.WART_FAR_CLOSING_S))
                : adris.altoclef.util.helpers.RouteRules.errandDeadEnd(_errandPoint, _errandSinceGot,
                adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.Tuning.get("route_errand_dead_s", adris.altoclef.util.helpers.RouteRules.ERRAND_DEAD_S)),
                adris.altoclef.util.helpers.RouteRules.errandRounds());
        // (Tuning route_errand_cap_s, 900 by default: a ceiling from phase 3's start, the far pass included, RouteRules.errandCapped)
        String capped = adris.altoclef.util.helpers.RouteRules.errandCapped(adris.altoclef.util.helpers.Tuning.get("route_errand_cap_s", 0),
                spawner, now - _errandAt,
                _wartAt != null && _wartStall <= adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.RouteRules.WART_FAR_CLOSING_S));
        if (capped != null) why = capped;
        if (why == null) return false;
        // (Tuning route_wart_far: a dead end with the wart still wanted begins the far pass along the fortress first)
        if (capped == null && adris.altoclef.util.helpers.RouteRules.wartFarBegins(adris.altoclef.util.helpers.RouteRules.wartFarOn(), wantWart, kit, _wartFarAt >= 0)) {
            _wartFarAt = now;
            _wartFarSearch = SearchChunkForBlockTask.exposed(Blocks.NETHER_BRICKS);
            _wartAt = null;
            Debug.logInternal("brew errand: the far pass after " + secs(now - _errandAt) + " s (" + why + "): the fortress explored for a wart within "
                    + (int) adris.altoclef.util.helpers.RouteRules.WART_FAR + " of the spawner, at most " + (int) adris.altoclef.util.helpers.RouteRules.WART_FAR_S + " s, cream " + cream + ", wart " + wart);
            return false;
        }
        Debug.logInternal("brew errand: a dead end (" + why + ") after " + secs(now - _errandAt) + " s" + where + ", cream " + cream + ", wart " + wart);
        _errandOn = false;
        _errandEnded = true;
        noteNoBrew(mod, wantCream && wantWart ? "no cream, no wart" : wantCream ? "no cream" : "no wart");
        return true;
    }

    // Tuning route_errand_clock, on by default (route jar 8, RouteRules.errandClockOn): while the route's errand is the order its
    // clock counts game time and its dead end is asked every tick, before the fight's, so a fight or a hiding place that takes
    // the tick (route jar 7's t8 run 27: 16.7 minutes of fighting after the last ring point, the dead end said after the death)
    // no longer holds the route in phase 3. a dead end met here goes on to phase 4 at once (the trade over)
    private void errandClockTick(AltoClef mod) {
        if (!_errandOn || _errandEnded || !adris.altoclef.util.helpers.RouteRules.errandOn() || !adris.altoclef.util.helpers.RouteRules.errandClockOn()) {
            _errandClockAt = -1;
            return;
        }
        long now = mod.getWorld().getGameTime();
        long gap = _errandClockAt < 0 || now < _errandClockAt ? 0 : now - _errandClockAt;
        _errandClockAt = now;
        // (Tuning route_wart_drink: the potion asked for a guarded wart is asked for every tick till it is down, a walk-away
        // in between or not; the wart walk itself runs only between them)
        if (_wartDrankFor != null && !_wartDrunk && !adris.altoclef.util.helpers.FireRes.has(mod.getPlayer())
                && FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.DRINK) > 0) {
            adris.altoclef.util.helpers.FireRes.ask(now);
        }
        int water = PotionHelper.count(mod, Potions.WATER);
        boolean kit = adris.altoclef.util.helpers.BrewErrandRules.kit(water + PotionHelper.count(mod, Potions.AWKWARD));
        String where = _fight.mode() != BlazeFightRules.Mode.CAMP || _fight.hidePlace() != null ? " (the blaze fight had the tick)" : "";
        if (errandClock(mod, now, adris.altoclef.util.helpers.RouteRules.errandClockStep(gap, true), mod.getItemStorage().getItemCount(Items.MAGMA_CREAM),
                mod.getItemStorage().getItemCount(Items.NETHER_WART), water, kit, where)
                && (_frTrade == null || !_frTrade.live())) {
            routePhase(adris.altoclef.util.helpers.RouteRules.RODS2);
        }
    }

    // Tuning route_errand, on by default (route jar 2, RouteRules): the route's phase 3. the cream and the wart are wanted at once
    // (the wart only while water bottles want one); what is in sight is taken: a magma cube first (it moves, the wart stays;
    // CollectMagmaCreamTask holds the cube it picks), then the wart the tracker knows (a block not reached in
    // RouteRules.WART_HOLD_S is given up for the next). before the spawner is known nothing else: the fortress search goes on,
    // and finds the cubes and the wart rooms on its way. once it is known, with nothing in sight, the buddy walks round it in
    // rings (RouteRules.errandPoint) so more of the fortress comes into view, its cubes at other heights among it. the errand
    // ends with both in the bag, or at a dead end (RouteRules.errandDeadEnd: the rings walked with nothing left, or
    // route_errand_dead_s with neither got at the fortress); then the route goes on to the first two rods, under the potion
    // while one is kept, and without the brew if the cream or the wart is missing (RouteRules.NO_BREW)
    private Task routeErrand(AltoClef mod, long now, long gap, int cream, int wart, int water, boolean kit) {
        // (route_slime_cream: a slime ball in the bag is the cream, so no cube is hunted for it, SlimeCream)
        boolean wantCream = cream == 0 && !adris.altoclef.util.helpers.SlimeCream.have(mod);
        boolean wantWart = water > 0 && wart == 0;
        // (Tuning route_errand_clock, route jar 8: the clock and the dead end asked each tick before the fight's, errandClockTick)
        boolean early = adris.altoclef.util.helpers.RouteRules.errandClockOn();
        if (!early && errandClock(mod, now, adris.altoclef.util.helpers.RouteRules.errandClockStep(gap, false), cream, wart, water, kit, "")) return null;
        if (early && errandClock(mod, now, 0, cream, wart, water, kit, "")) return null;
        if (wantCream) logCreamCubes(mod, true);
        boolean spawner = _foundBlazeSpawner != null;
        _errandHolds = true;
        if (homeHolds()) {
            homeSkip("the brew errand");
            return null;
        }
        if (wantCream) {
            if (_errandCream == null) _errandCream = new CollectMagmaCreamTask(1, true);
            if (_errandCream.holding(mod) || CollectMagmaCreamTask.inSight(mod, true)) {
                errandSays("a magma cube for its cream");
                setDebugState("Brew errand: a magma cube for its cream");
                return _errandCream;
            }
        }
        if (wantWart) {
            Task fetch = wartFetch(mod, now, gap);
            if (fetch != null) return fetch;
        }
        if (!spawner) {
            errandSays("nothing in sight, the fortress search");
            return null;
        }
        // (Tuning route_wart_far: the far pass explores the fortress's brick chunks instead of the rings)
        if (_wartFarAt >= 0 && wantWart && _wartFarSearch != null) {
            errandSays("the far pass: the fortress explored for a wart");
            setDebugState("Brew errand: the far pass along the fortress for a wart");
            return _wartFarSearch;
        }
        return errandWalk(mod, gap);
    }

    // the wart the tracker knows (within route_wart_near of the spawner), or a wart lying within WART_RANGE: fetched, a block not reached in WART_HOLD_S
    // of the fetch's own ticks given up (the tracker told, so the mining passes it over too). null with none to fetch.
    // (Tuning route_wart_walk, on by default: a drop counts only one the buddy can get to; the block picked is held till it is
    // got or given up, walked to and broken by the errand itself, wartWalk; the mining task only for a drop)
    private Task wartFetch(AltoClef mod, long now, long gap) {
        var me = mod.getPlayer();
        boolean walk = adris.altoclef.util.helpers.RouteRules.wartWalkOn();
        boolean drop = walk ? mod.getEntityTracker().getClosestItemDrop(me.position(), Items.NETHER_WART)
                .filter(d -> d.distanceTo(me) <= WART_RANGE && mod.getEntityTracker().isEntityReachable(d)).isPresent()
                : dropNear(mod, Items.NETHER_WART, WART_RANGE);
        // (the wart held stays the goal while it stands, as far as the tracker and a loaded chunk can tell: the nearest changed
        // block by block in the room as the buddy moved)
        // (Tuning route_wart_near, route jar 8: only a wart within that many blocks of the spawner the errand works from, of the
        // buddy while none is known; the tracker keeps the wart of earlier runs, 10132 blocks off in t4's run 38,
        // RouteRules.wartInReach)
        // (Tuning route_wart_far: in the far pass a wart within WART_FAR of the spawner)
        double wartNear = _wartFarAt >= 0 ? adris.altoclef.util.helpers.RouteRules.WART_FAR : adris.altoclef.util.helpers.RouteRules.wartNear();
        Vec3 anchor = _foundBlazeSpawner != null ? Vec3.atCenterOf(_foundBlazeSpawner) : me.position();
        java.util.function.Predicate<BlockPos> inReach = p -> adris.altoclef.util.helpers.RouteRules.wartInReach(anchor.distanceTo(Vec3.atCenterOf(p)), wartNear);
        // (Tuning route_away_wall: a wart in a zone walked away from is passed over while the zone lives, RouteRules.awayPassOver)
        long wartNow = mod.getWorld().getGameTime();
        java.util.function.Predicate<BlockPos> unzoned = p -> !adris.altoclef.util.helpers.RouteRules.awayPassOver(p.getX() + 0.5, p.getZ() + 0.5, wartNow);
        if (walk && _wartAt != null && !unzoned.test(_wartAt) && !_wartAt.equals(_wartZonedSaid)) {
            _wartZonedSaid = _wartAt;
            Debug.logInternal("route: the wart at " + _wartAt.toShortString() + " is in a zone walked away from, passed over for now");
        }
        boolean holdOn = adris.altoclef.util.helpers.RouteRules.wartHoldOn();
        java.util.function.Predicate<BlockPos> heldReach = p -> adris.altoclef.util.helpers.RouteRules.wartHeldInReach(anchor.distanceTo(Vec3.atCenterOf(p)), wartNear, holdOn);
        boolean keep = walk && _wartAt != null && !wartOut(_wartAt) && heldReach.test(_wartAt) && unzoned.test(_wartAt)
                && mod.getBlockTracker().blockIsValid(_wartAt, Blocks.NETHER_WART);
        Optional<BlockPos> block = keep ? Optional.of(_wartAt)
                : mod.getBlockTracker().getNearestTracking(me.position(), p -> !wartOut(p) && inReach.test(p) && unzoned.test(p), Blocks.NETHER_WART);
        if (!drop && block.isEmpty()) {
            _wartAt = null;
            return null;
        }
        BlockPos at = block.orElse(null);
        if (at != null && !at.equals(_wartAt) && holdOn && at.equals(_wartLastHeld) && !wartOut(at)) {
            // (wart_hold_reach: the same wart again, dropped a moment ago: its clocks go on)
            _wartAt = at;
            _wartWalk = null;
            _wartBreak = null;
        } else if (at != null && !at.equals(_wartAt)) {
            _wartAt = at;
            _wartLastHeld = at;
            _wartTicks = 0;
            double d = me.position().distanceTo(Vec3.atCenterOf(at));
            _wartBest = d;
            _wartFrom = d;
            _wartStall = 0;
            _wartNear = 0;
            _wartWalkTicks = 0;
            _wartAwayBase = _fight.awayStarts();
            _wartWalk = null;
            _wartBreak = null;
            _wartSaidAt = now;
            Debug.logInternal("brew errand: the nether wart at " + at.toShortString() + ", " + (int) Math.round(d)
                    + " blocks off" + (drop ? ", a wart lying near too" : walk ? ", walking to it" : ""));
        }
        if (!drop && _wartAt != null && walk) {
            Task step = wartWalk(mod, now, gap);
            // (given up: the next wart at once, or none)
            return step != null ? step : wartFetch(mod, now, 0);
        }
        if (!drop && _wartAt != null) {
            _wartTicks = adris.altoclef.util.helpers.BrewErrandRules.own(_wartTicks, gap);
            if (_wartTicks > adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.RouteRules.WART_HOLD_S)) {
                _wartGaveUp.add(_wartAt);
                mod.getBlockTracker().requestBlockUnreachable(_wartAt, 0, "the brew errand's wart not reached in " + (int) adris.altoclef.util.helpers.RouteRules.WART_HOLD_S + " s");
                Debug.logInternal("brew errand: the wart at " + _wartAt.toShortString() + " given up, not got in " + (int) adris.altoclef.util.helpers.RouteRules.WART_HOLD_S + " s");
                _wartAt = null;
                _errandWart = null;
                return null;
            }
        }
        if (_errandWart == null) _errandWart = TaskCatalogue.getItemTask("nether_wart", 1);
        errandSays("a nether wart");
        setDebugState("Brew errand: a nether wart");
        return _errandWart;
    }

    // Tuning route_wart_walk (RouteRules.wartWalkOn): the walk to the wart held, straight to within WART_STAND of it wherever it
    // is (the mining task takes only a block in a loaded chunk, and wandered for one it knew 174 blocks off), then its break
    // once within WART_BREAK_NEAR with its chunk loaded. given up only when its stand is not reached (RouteRules.wartGiveUp);
    // one not reached takes the others of its room with it. null when given up
    private Task wartWalk(AltoClef mod, long now, long gap) {
        var me = mod.getPlayer();
        BlockPos at = _wartAt;
        double d = me.position().distanceTo(Vec3.atCenterOf(at));
        // (another task had the buddy in between, a fight or a cube: the nearest counts again from where the walk goes on)
        if (_wartLastTick < 0 || now < _wartLastTick || now - _wartLastTick > adris.altoclef.util.helpers.BrewErrandRules.GAP_MAX) _wartBest = d;
        _wartLastTick = now;
        boolean near = mod.getChunkTracker().isChunkLoaded(at) && d <= adris.altoclef.util.helpers.RouteRules.WART_BREAK_NEAR;
        // (Tuning route_wart_drink, his yes of steering 157: a wart the blazes guard gets the kept potion, once; the food chain
        // drinks it as asked, FireRes.ask, and under it the walk's clocks start again from where the buddy stands)
        boolean underIt = adris.altoclef.util.helpers.FireRes.has(me);
        boolean potion = FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.DRINK) > 0;
        if (!at.equals(_wartDrankFor)) {
            int aways = _fight.awayStarts() - _wartAwayBase;
            if (adris.altoclef.util.helpers.RouteRules.wartDrinks(adris.altoclef.util.helpers.RouteRules.wartDrinkOn(), aways, d, potion, underIt)) {
                _wartDrankFor = at;
                _wartDrunk = false;
                Debug.logInternal("brew errand: the wart at " + at.toShortString() + " is guarded (" + aways + " walk-aways), the kept potion goes down for it ("
                        + (int) Math.round(d) + " blocks off)");
            }
        }
        if (at.equals(_wartDrankFor) && !_wartDrunk) {
            if (underIt) {
                _wartDrunk = true;
                _wartStall = 0;
                _wartWalkTicks = 0;
                _wartBest = d;
                Debug.logInternal("brew errand: under the potion, the walk to the wart at " + at.toShortString() + " goes on (" + (int) Math.round(d) + " blocks off)");
            } else if (potion) {
                adris.altoclef.util.helpers.FireRes.ask(mod.getWorld().getGameTime());
            }
        }
        if (adris.altoclef.util.helpers.RouteRules.wartCloser(_wartBest, d)) {
            _wartBest = d;
            _wartStall = 0;
        } else if (!near) {
            _wartStall = adris.altoclef.util.helpers.BrewErrandRules.own(_wartStall, gap);
        }
        if (near) _wartNear = adris.altoclef.util.helpers.BrewErrandRules.own(_wartNear, gap);
        else _wartWalkTicks = adris.altoclef.util.helpers.BrewErrandRules.own(_wartWalkTicks, gap);
        long stallCap = adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.RouteRules.WART_STALL_S);
        long walkCap = adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.RouteRules.wartWalkCapS(
                adris.altoclef.util.helpers.RouteRules.wartWalkScaleOn(), _wartFrom));
        String why = adris.altoclef.util.helpers.RouteRules.wartGiveUp(_wartStall, _wartNear, _wartWalkTicks, stallCap,
                adris.altoclef.util.helpers.BrewErrandRules.ticks(adris.altoclef.util.helpers.RouteRules.WART_BREAK_S), walkCap);
        if (why != null) {
            _wartGaveUp.add(at);
            mod.getBlockTracker().requestBlockUnreachable(at, 0, "the brew errand's wart: " + why);
            int room = 0;
            if (_wartStall >= stallCap || _wartWalkTicks >= walkCap) {
                _wartRooms.add(at);
                for (BlockPos p : mod.getBlockTracker().getKnownLocations(Blocks.NETHER_WART)) {
                    if (Math.sqrt(p.distSqr(at)) <= adris.altoclef.util.helpers.RouteRules.WART_ROOM && _wartGaveUp.add(p)) room++;
                }
            }
            Debug.logInternal("brew errand: the wart at " + at.toShortString() + " given up, " + why + " (" + (int) Math.round(d) + " blocks off, nearest "
                    + (int) Math.round(_wartBest) + ")" + (room > 0 ? ", and " + room + " more in its room" : ""));
            _wartAt = null;
            _errandWart = null;
            _wartWalk = null;
            _wartBreak = null;
            return null;
        }
        if (near) {
            if (_wartBreak == null) {
                _wartBreak = new adris.altoclef.tasks.construction.DestroyBlockTask(at);
                Debug.logInternal("brew errand: at the nether wart at " + at.toShortString() + ", breaking it (" + (int) Math.round(d) + " blocks off)");
            }
            errandSays("a nether wart: the break");
            setDebugState("Brew errand: breaking the nether wart");
            return _wartBreak;
        }
        if (_wartWalk == null) _wartWalk = new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(at, adris.altoclef.util.helpers.RouteRules.WART_STAND);
        if (now - _wartSaidAt >= 600 || now < _wartSaidAt) {
            _wartSaidAt = now;
            Debug.logInternal("brew errand: walking to the wart at " + at.toShortString() + ", " + (int) Math.round(d) + " blocks off (nearest " + (int) Math.round(_wartBest)
                    + ", " + secs(_wartStall) + " s without a step closer)");
        }
        errandSays("a nether wart: the walk");
        setDebugState("Brew errand: walking to the nether wart");
        return _wartWalk;
    }

    // the walk round the spawner in rings while nothing is in sight: a point reached (ERRAND_POINT_NEAR of its column) or given
    // ERRAND_POINT_TICKS of the walk's own ticks makes way for the next; past the last one null (the dead end next tick)
    // (errand_rim_retreat) the walk back to firm ground from a rim with no way on, and the last walk back the point was given up for
    private final adris.altoclef.util.helpers.RimRetreat _errandOffRim = new adris.altoclef.util.helpers.RimRetreat();
    private Task _errandRimBack;
    // (Tuning errand_dead_end) where the errand's rim retreats began, x and z: ring points beyond one are passed over
    private final java.util.ArrayList<double[]> _errandDeadEnds = new java.util.ArrayList<>();
    // (Tuning errand_nopath_skip, a fix of 21 Nov 2026, on) a ring point Baritone found no path to ERRAND_NOPATH_MAX times, with no
    // path walked in between, is given up at once rather than after the point's ERRAND_POINT_TICKS: in the basalt deltas every
    // point of the rings lay across open air, the buddy stood 20 s at each, eight minutes for 24 points (box 3 heel-160-mc3
    // r3; look 204's fortress the same)
    static final int ERRAND_NOPATH_MAX = 3;
    private final adris.altoclef.util.helpers.NoPathScope.Watch _errandNoPath = new adris.altoclef.util.helpers.NoPathScope.Watch();
    private int _errandNoPaths;

    // (Tuning errand_dead_end) whether a ring point lies beyond a rim this errand walked to its dead end, RouteRules.beyondDeadEnd
    private boolean beyondDeadEnd(BlockPos sp, int[] point) {
        for (double[] end : _errandDeadEnds) {
            if (adris.altoclef.util.helpers.RouteRules.beyondDeadEnd(sp.getX(), sp.getZ(), end[0], end[1], point[0], point[1])) return true;
        }
        return false;
    }

    private Task errandWalk(AltoClef mod, long gap) {
        var me = mod.getPlayer();
        BlockPos sp = _foundBlazeSpawner;
        if (Double.isNaN(_errandFrom)) _errandFrom = Math.atan2(me.getZ() - sp.getZ(), me.getX() - sp.getX());
        boolean next = _errandPointAt == null;
        if (!next) {
            _errandPointTicks = adris.altoclef.util.helpers.BrewErrandRules.own(_errandPointTicks, gap);
            boolean reached = Math.hypot(me.getX() - _errandPointAt[0], me.getZ() - _errandPointAt[1]) <= adris.altoclef.util.helpers.RouteRules.ERRAND_POINT_NEAR;
            if (reached || _errandPointTicks > adris.altoclef.util.helpers.RouteRules.ERRAND_POINT_TICKS) {
                _errandPoint++;
                next = true;
            }
        }
        // (errand_nopath_skip) the point under way given up after ERRAND_NOPATH_MAX empty searches
        if (!next && adris.altoclef.util.helpers.Tuning.get("errand_nopath_skip", 0) > 0) {
            var pathing = mod.getClientBaritone().getPathingBehavior();
            int failures = pathing.calcFailures();
            int exhausted = pathing.calcExhausted();
            if (gap > 2 || !_errandNoPath.armed()) {
                _errandNoPath.arm(failures, exhausted);
            } else if (_errandNoPath.poll(failures, exhausted, pathing.isPathing()) != adris.altoclef.util.helpers.NoPathScope.Verdict.NONE
                    && ++_errandNoPaths >= ERRAND_NOPATH_MAX) {
                Debug.logInternal("brew errand: no path to point " + (_errandPoint + 1) + " at " + _errandPointAt[0] + " " + _errandPointAt[1]
                        + " in " + _errandNoPaths + " searches, given up after " + secs(_errandPointTicks) + " s (errand_nopath_skip)");
                _errandPoint++;
                next = true;
                // (rim_trail_back) given up from a rim: off it now, not after a quiet second that the next point's searches never
                // leave (RimRetreat.urge)
                _errandOffRim.urge();
            }
        }
        long tick = mod.getWorld().getGameTime();
        boolean zones = adris.altoclef.util.helpers.RouteRules.awayZoneOn();
        // (Tuning route_away_zone, route jar 12: the point walked to now inside a zone walked away from is passed over too)
        if (!next && zones && adris.altoclef.util.helpers.RouteRules.inAwayZone(_errandPointAt[0], _errandPointAt[1], tick)) {
            Debug.logInternal("brew errand: point " + (_errandPoint + 1) + " at " + _errandPointAt[0] + " " + _errandPointAt[1] + " lies where the buddy walked away from blazes, passed over");
            _errandPoint++;
            next = true;
        }
        // (Tuning route_errand_rounds: the rings walked that many times, RouteRules.errandRounds)
        int points = adris.altoclef.util.helpers.RouteRules.ERRAND_POINTS * adris.altoclef.util.helpers.RouteRules.errandRounds();
        if (_errandPoint >= points) return null;
        if (next) {
            // (Tuning route_ring_out, route jar 8: the rings from 32 out, out of the spawner's blazes' reach, RouteRules.ringRadius)
            double first = adris.altoclef.util.helpers.RouteRules.ringOut();
            _errandPointAt = adris.altoclef.util.helpers.RouteRules.errandPoint(_errandPoint, sp.getX(), sp.getZ(), _errandFrom, first);
            // (Tuning route_away_zone: points in a zone walked away from are passed over, at most one round of them)
            int passed = 0;
            int beyond = 0;
            while (passed + beyond < adris.altoclef.util.helpers.RouteRules.ERRAND_POINTS && _errandPoint + 1 < points) {
                if (zones && adris.altoclef.util.helpers.RouteRules.inAwayZone(_errandPointAt[0], _errandPointAt[1], tick)) {
                    passed++;
                } else if (beyondDeadEnd(sp, _errandPointAt)) {
                    beyond++;
                } else {
                    break;
                }
                _errandPoint++;
                _errandPointAt = adris.altoclef.util.helpers.RouteRules.errandPoint(_errandPoint, sp.getX(), sp.getZ(), _errandFrom, first);
            }
            if (passed > 0) Debug.logInternal("brew errand: " + passed + " point(s) passed over where the buddy walked away from blazes");
            if (beyond > 0) Debug.logInternal("brew errand: " + beyond + " point(s) passed over beyond a rim walked to its dead end (errand_dead_end)");
            _errandPointTicks = 0;
            _errandNoPaths = 0;
            _errandNoPath.disarm();
            _errandWalk = new adris.altoclef.tasks.movement.GetToXZTask(_errandPointAt[0], _errandPointAt[1], adris.altoclef.util.helpers.RouteRules.ERRAND_POINT_NEAR);
            int ring = 1 + Math.floorMod(_errandPoint, adris.altoclef.util.helpers.RouteRules.ERRAND_POINTS) / adris.altoclef.util.helpers.RouteRules.ERRAND_RING_POINTS;
            Debug.logInternal("brew errand: nothing in sight, looking round the fortress: point " + (_errandPoint + 1) + " of " + points
                    + " at " + _errandPointAt[0] + " " + _errandPointAt[1] + " (ring " + ring + ", " + (int) adris.altoclef.util.helpers.RouteRules.ringRadius(ring, first)
                    + " blocks round the spawner), " + secs(_errandSinceGot) + " s at the fortress with nothing got");
        }
        // (Tuning errand_rim_retreat, a fix of 21 Nov 2026, on) on a rim with no way on for a second: back to firm ground first and
        // the point given up, as the wander does (RimRetreat; his 55: never stand where a hit can throw the buddy off). look 204
        // (heel-160 r3): ring point 4 had no path from a one-wide bridge in the deltas, the walk stood at its bend through 14 s
        // of failed searches, a blaze's fireball from 34 blocks knocked the buddy off, 32 blocks down to the lava floor
        if (adris.altoclef.util.helpers.Tuning.get("errand_rim_retreat", 0) > 0) {
            Task off = _errandOffRim.next(mod);
            if (off != null) {
                if (off != _errandRimBack) {
                    _errandRimBack = off;
                    Debug.logInternal("brew errand: on a rim with no way on to point " + (_errandPoint + 1) + " at " + _errandPointAt[0] + " "
                            + _errandPointAt[1] + ": " + _errandOffRim.what() + ", the point given up (errand_rim_retreat)");
                    _errandPoint++;
                    _errandPointAt = null;
                    if (adris.altoclef.util.helpers.RouteRules.deadEndOn()) {
                        _errandDeadEnds.add(new double[]{mod.getPlayer().getX(), mod.getPlayer().getZ()});
                    }
                }
                errandSays("looking round the fortress: off a rim first");
                setDebugState("Brew errand: " + _errandOffRim.what());
                return off;
            }
        }
        // (Tuning route_ring_level, off, 12 Nov 2026: the a2 read. a ring's point is an x and z with no height, so its walk went
        // at whatever height it began (the trade at y 98 to 114, a ghast shelter at 89) and bridged out over the lava sea till
        // the wart came into sight from the bridge's tip, where no path down to it was found: 4 of 5 wart walks given up at a2.
        // with it on, a point's walk that finds the buddy more than RING_LEVEL_GAP above the spawner first gets down to the
        // spawner's height, once a point)
        if (adris.altoclef.util.helpers.RouteRules.ringLevelOn()) {
            Task down = ringLevel(mod, sp);
            if (down != null) {
                errandSays("looking round the fortress: down to the spawner's height first");
                setDebugState("Brew errand: down to the spawner's height, point " + (_errandPoint + 1) + " of " + points);
                return down;
            }
        }
        errandSays("looking round the fortress");
        setDebugState("Brew errand: looking round the fortress, point " + (_errandPoint + 1) + " of " + points);
        return _errandWalk;
    }

    // (Tuning route_ring_level) the walk down to the spawner's height of the ring point under way, once a point; null when
    // the buddy is within RING_LEVEL_GAP of it, or got down, or this point had its walk down already
    private int _ringLevelPoint = -1;
    private adris.altoclef.tasks.movement.GetToYTask _ringLevel;

    private Task ringLevel(AltoClef mod, BlockPos sp) {
        double above = mod.getPlayer().getY() - sp.getY();
        if (_ringLevel != null && _ringLevelPoint == _errandPoint) {
            if (above > 1 && !_ringLevel.isFinished(mod)) return _ringLevel;
            Debug.logInternal("brew errand: at the spawner's height (y " + (int) Math.floor(mod.getPlayer().getY()) + "), point " + (_errandPoint + 1) + "'s walk goes on");
            _ringLevel = null;
            return null;
        }
        double across = Math.hypot(mod.getPlayer().getX() - sp.getX() - 0.5, mod.getPlayer().getZ() - sp.getZ() - 0.5);
        if (_ringLevelPoint == _errandPoint || !adris.altoclef.util.helpers.RouteRules.ringLevelDown(above, across)) return null;
        _ringLevelPoint = _errandPoint;
        _ringLevel = new adris.altoclef.tasks.movement.GetToYTask(sp.getY());
        Debug.logInternal("brew errand: " + (int) Math.round(above) + " blocks above the spawner " + sp.toShortString() + ", down to its height (y "
                + sp.getY() + ") before point " + (_errandPoint + 1));
        return _ringLevel;
    }

    // what the errand does, said when it changes
    private void errandSays(String what) {
        if (what.equals(_errandActSaid)) return;
        _errandActSaid = what;
        Debug.logInternal("brew errand: " + what);
    }

    // the route's no-brew line, once: the errand over without the cream or the wart (why), the rods past the first two come
    // without the brew; the first two under the potion while one is kept
    private void noteNoBrew(AltoClef mod, String why) {
        if (_noBrewSaid) return;
        _noBrewSaid = true;
        _noBrewWhy = why;
        adris.altoclef.util.helpers.RouteRules.noBrewSaid();
        boolean potion = FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.DRINK)
                + FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.THROW) > 0
                || mod.getPlayer().hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE);
        Debug.logInternal(adris.altoclef.util.helpers.RouteRules.NO_BREW + " (" + why + "), the first two rods " + (potion ? "under the potion kept" : "without a potion (none left)"));
    }

    // (nobrew_cream_reopen) the step's marker: the no-brew is over and the brew step goes on below
    private static final Task BREW_ON = new adris.altoclef.tasks.movement.IdleTask();

    // (nobrew_cream_reopen) after a no-brew for want of cream: the brew back once cream and wart are in the bag (BREW_ON), the
    // pickup of a cream drop close by, or null (nothing of the brew's)
    private Task noBrewCream(AltoClef mod, int water) {
        if (adris.altoclef.util.helpers.Tuning.get("nobrew_cream_reopen", 0) <= 0 || _noBrewReopened
                || _noBrewWhy == null || !_noBrewWhy.contains("cream")) return null;
        boolean cream = adris.altoclef.util.helpers.SlimeCream.have(mod);
        boolean wart = water == 0 || mod.getItemStorage().hasItem(Items.NETHER_WART);
        if (cream && wart) {
            _noBrewSaid = false;
            _noBrewReopened = true;
            adris.altoclef.util.helpers.RouteRules.forgetNoBrew();
            Debug.logInternal("route: the brew again, cream in the bag after the no-brew (" + _noBrewWhy + ") (nobrew_cream_reopen)");
            return BREW_ON;
        }
        if (!cream && dropNear(mod, Items.MAGMA_CREAM, creamRange())) {
            if (homeHolds()) {
                homeSkip("the cream pickup");
                return null;
            }
            setDebugState("Picking up the magma cream after the no-brew");
            return new PickupDroppedItemTask(new ItemTarget(Items.MAGMA_CREAM, 1), true);
        }
        return null;
    }

    // between fights: the brew that is under way, a magma cube or a nether wart close by while the bottles want them, and the
    // brew itself once the bag holds both and two rods (the stand and its powder). null is nothing of the brew's to do now
    private Task brewStep(AltoClef mod) {
        // (the buddy's fork: a brew box being opened, after its brew or with the brew given up inside it, is seen through first)
        if (_brewBox != null && _brewBox.opening()) {
            setDebugState("Opening the brew box");
            return _brewBox;
        }
        if (_brewGaveUp) {
            return null;
        }
        // (box_home: no brew while a heal is sealed in the box; the two wall the same look out)
        if (_healBox != null) {
            return null;
        }
        // (a stand with our bottles in it from an earlier order is the same brew, on its own clock from now)
        if (BrewFireResistanceTask.pending() && _brewSince < 0) {
            _brewSince = WorldHelper.getTicks();
        }
        if (_brewSince >= 0) {
            // (a brew box still to do keeps the brew's turn after the potions are in: the drink and the door. one that failed
            // leaves the open brew below, as before)
            boolean boxed = _brewBox != null && _brewBox.active();
            if (!boxed && _brewBox != null && _brewBox.waitOnFail && _brewBox.failed() && !BrewFireResistanceTask.pending()) {
                Debug.logInternal("brew: the box failed, the brew waits a minute in cover (no station outside a shut box at a fortress)");
                _brewSince = -1;
                _brewBox = null;
                _brewWaitUntil = WorldHelper.getTicks() + BREW_WAIT_TICKS;
                return null;
            }
            // (a brew begun in the nether that has lost its cream: no far search for one, back to the blazes)
            // (Tuning brew_cream_grace, a fix of 12 Nov 2026, on: only once it has stayed lost CREAM_GONE_TICKS. while the
            // cream is crafted from the ball the bag holds neither for a moment, and a walk to the stand that cut the craft's
            // "Receiving output" short read as no cream: the brew given up within a second of the craft, and all 8 runs of an
            // evening that gave it up so died in phase 6 with no potion)
            boolean creamGoneNow = !_brew.isFinished(mod) && WorldHelper.getCurrentDimension() == Dimension.NETHER
                    && BrewFireResistanceTask.wantsCream(mod);
            if (!creamGoneNow) _creamGoneSince = -1;
            else if (_creamGoneSince < 0) _creamGoneSince = WorldHelper.getTicks();
            boolean creamGone = creamGoneNow && (adris.altoclef.util.helpers.Tuning.get("brew_cream_grace", 1) <= 0
                    || WorldHelper.getTicks() - _creamGoneSince >= CREAM_GONE_TICKS);
            // (the route's phase 6 as soon as the brew is done, its box's drink and door or not: with the line said only once the
            // box was through, phase 6 began up to six minutes late and its deaths were counted as the brew's, brewfirst smoke
            // runs 1 and 5. the phase steers nothing past RODS2, so this is the count alone)
            if (_brew.isFinished(mod) && boxed) routePhase(adris.altoclef.util.helpers.RouteRules.RODS);
            if (_brew.isFinished(mod) && !boxed) {
                _brewSince = -1;
                _brewDone = true;
                routePhase(adris.altoclef.util.helpers.RouteRules.RODS);
            } else if (WorldHelper.getTicks() - _brewSince > BREW_BUDGET_TICKS || creamGone) {
                Debug.logMessage(creamGone ? "No magma cream left for the brew, back to the blazes" : "Brewing fire resistance took too long, back to the blazes");
                Debug.logInternal(creamGone ? "brew: given up, no magma cream for the stand" : "brew: given up, too long");
                _brewSince = -1;
                _brewGaveUp = true;
                routePhase(adris.altoclef.util.helpers.RouteRules.RODS);
                if (boxed) {
                    _brewBox.giveUp("the brew given up inside");
                    if (_brewBox.opening()) return _brewBox;
                }
                return null;
            } else if (boxed) {
                setDebugState("Brewing fire resistance walled in");
                return _brewBox;
            } else {
                // (said once a brew: a station used outside a shut box, steering 69's kind for bin/odd.py)
                if (!_openLogged) {
                    _openLogged = true;
                    Debug.logInternal("brew: in the open at " + mod.getPlayer().blockPosition().toShortString());
                }
                setDebugState(BrewFireResistanceTask.pending() ? "Back to the brewing stand" : "Brewing fire resistance");
                return _brew;
            }
        }
        // (Tuning route_trade_fire: the trade gave the fire for every rod, no brew and none of its chance trips)
        if (tradeFireDone(mod)) return null;
        int water = PotionHelper.count(mod, Potions.WATER);
        int bases = water + PotionHelper.count(mod, Potions.AWKWARD);
        // (nothing to brew, or a batch's worth already in the bag)
        if (bases == 0 || BrewFireResistanceTask.fireRes(mod) >= BrewRules.BATCH) {
            return null;
        }
        // (Tuning route_brew_one, a fix, on by default: the route brews one batch, its step 5. with that batch done, the
        // bag's spare water bottle made a second batch look wanted: the cream and wart errands below
        // ran for it, and with both in the bag the brew's box was planned as the camp again and brew_camp_repick dropped it
        // the next tick, over and over: about 13,000 lines and all 20 potion-minutes for no rod in one run, 2 minutes in
        // another (box 3, 11-12 Nov 2026). a second brew is not part of the route)
        if (_brewDone && adris.altoclef.util.helpers.Tuning.get("route_brew_one", 1) > 0) {
            return null;
        }
        // (Tuning route_nobrew_stop, a fix of 12 Nov 2026, on by default: the route said its no-brew fallback, so the rods past the
        // first two come without the brew; the wart errand below still ran for a wart the tracker knew 48 blocks off and out of
        // reach, and took turns with the walk to the spawner every second: 16 minutes standing still, 177 of the potion's 180 s,
        // standban2 8.B, look 71)
        if (_noBrewSaid && adris.altoclef.util.helpers.Tuning.get("route_nobrew_stop", 1) > 0) {
            // (Tuning nobrew_cream_reopen, a fix of 25 Nov 2026, on) a no-brew for want of cream ends when cream comes after all:
            // a cream drop close by is picked up, and cream in the bag with the wart brings the brew back, once a run. cream from
            // a fight's cube lay unpicked or came after the no-brew in 2 of 23 no-cream runs of heel-252/253, and the other rods
            // were fought without a potion (phase 6 passed 13 of 24 so, 10 of 13 with the brew)
            Task back = noBrewCream(mod, water);
            if (back != BREW_ON) return back;
        }
        boolean wart = water == 0 || mod.getItemStorage().hasItem(Items.NETHER_WART);
        boolean cream = adris.altoclef.util.helpers.SlimeCream.have(mod);
        // (the buddy's fork, Tuning box_home: no cream hunt and no wart errand while the box holds: each is a walk out of it,
        // and the cream hunt was the leave never undone in 18 of 43 boxes left before the end since 6 Nov 2026)
        if (!cream) {
            logCreamCubes(mod);
            // a tiny one drops nothing
            var us = mod.getPlayer();
            double range = creamRange();
            if (mod.getEntityTracker().getClosestEntity(us.position(), e -> e instanceof MagmaCube c && c.isAlive() && c.getSize() > 1
                    && c.distanceTo(us) <= range && creamCube(mod, c), MagmaCube.class).isPresent()) {
                if (homeHolds()) {
                    homeSkip("the cream hunt");
                    return null;
                }
                setDebugState("A magma cube for its cream");
                return new KillAndLootTask(MagmaCube.class, e -> e instanceof MagmaCube c && c.getSize() > 1 && c.distanceTo(us) <= range
                        && creamCube(mod, c), new ItemTarget(Items.MAGMA_CREAM, 1));
            }
            // the last cube dead and its cream on the floor: the gate above no longer holds, the drop is picked up all the same
            if (dropNear(mod, Items.MAGMA_CREAM, range)) {
                if (homeHolds()) {
                    homeSkip("the cream pickup");
                    return null;
                }
                setDebugState("Picking up the magma cream");
                return new PickupDroppedItemTask(new ItemTarget(Items.MAGMA_CREAM, 1), true);
            }
        }
        // (the wart lying where its block was is the same errand: with only the block asked about, the dig broke it and the walk to
        // the spawner left the drop behind)
        // (the buddy's fork: and only with the cream in the bag. the cream is the rare half, a cube on the fortress's floor; the
        // wart was looked for 7 to 60 times an order while no cream ever came, attempts 224 to 229, 4 Nov 2026)
        if (!wart && cream && (dropNear(mod, Items.NETHER_WART, WART_RANGE)
                || mod.getBlockTracker().getNearestWithinRange(mod.getPlayer().position(), WART_RANGE, Blocks.NETHER_WART).isPresent())) {
            if (homeHolds()) {
                homeSkip("the wart errand");
                return null;
            }
            setDebugState("A nether wart for the brew");
            return TaskCatalogue.getItemTask("nether_wart", 1);
        }
        if (!wart || !cream) {
            return null;
        }
        int rodsWanted = (mod.getItemStorage().hasItem(Items.BREWING_STAND) ? 0 : 1) + (mod.getItemStorage().hasItem(Items.BLAZE_POWDER) ? 0 : 1);
        if (mod.getItemStorage().getItemCount(Items.BLAZE_ROD) < rodsWanted) {
            return null;
        }
        // (Tuning brew_stand_stone_gate, a fix of 20 Nov 2026, on) no stand in the bag and too little of its stone: no brew, the
        // route's fallback, as without the cream. the box was shut with 0 cobblestone (the gold step's stone pickaxes took it),
        // the stand's craft went out of the shut box for stone, a pickaxe and logs, broke its wall or opened it, and the buddy
        // died in the open in 3 of 3 such brews (heel-108 r3, heel-108-mc1 r4, heel-107-mc3 r2)
        if (adris.altoclef.util.helpers.Tuning.get("brew_stand_stone_gate", 0) > 0 && !mod.getItemStorage().hasItem(Items.BREWING_STAND)
                && BlazePillboxTask.standStoneInBag(mod) < adris.altoclef.util.helpers.RouteRules.STAND_STONE) {
            noteNoBrew(mod, "no stone for the brewing stand: " + BlazePillboxTask.standStoneInBag(mod) + " of "
                    + adris.altoclef.util.helpers.RouteRules.STAND_STONE);
            return null;
        }
        if (WorldHelper.getTicks() < _brewWaitUntil) return null;
        routePhase(adris.altoclef.util.helpers.RouteRules.BREW);
        // (Tuning route_brew_pillbox: the brew shut in the fight's pillbox by the spawner, built first when none stands)
        Task routeBox = routeBrewBox(mod);
        if (routeBox != null) return routeBox;
        if (_routeBoxWaits) return null;
        setDebugState("Brewing fire resistance");
        _brewSince = WorldHelper.getTicks();
        _openLogged = false;
        Debug.logInternal("brew: begun, rods " + mod.getItemStorage().getItemCount(Items.BLAZE_ROD));
        // (the buddy's fork, Tuning brew_box: the brew walled in, BrewBoxTask; off, the open brew as before)
        double boxTuning = adris.altoclef.util.helpers.Tuning.get("brew_box", 0);
        // (brew_box 2: in the fight's standing pillbox, its look out walled: the box of its own went up in 2 runs of 30, and the
        // open brew by the spawner died during the brew in half the brews begun. no standing bent box: the open brew)
        if (adris.altoclef.util.helpers.BrewBox.inPillbox(boxTuning)) {
            int[][] cells = _pillbox != null && _pillboxCornered ? _pillbox.brewCells() : null;
            if (cells != null) {
                _brewBox = new BrewBoxTask(_brew, _foundBlazeSpawner, () -> java.util.Set.of(), cells);
                Debug.logInternal("brew: in the pillbox at " + _pillbox.cell().toShortString());
            } else {
                // (steering 69: never the open brew at a fortress. with no standing pillbox (a corner camp) a box of its own
                // near the buddy, the stand made inside it; the open brew at a one-cell box's camp killed Zuri)
                _brewBox = new BrewBoxTask(_brew, _foundBlazeSpawner, this::brewBoxKeepClear);
                Debug.logInternal("brew: no standing pillbox, a box of its own");
            }
            _brewBox.waitOnFail = true;
            return _brewBox;
        } else if (adris.altoclef.util.helpers.BrewBox.on(boxTuning)) {
            _brewBox = new BrewBoxTask(_brew, _foundBlazeSpawner, this::brewBoxKeepClear);
            return _brewBox;
        }
        return _brew;
    }

    // Tuning route_brew_pillbox, on by default (the route's phase 5, steering 118): the brew shut in the fight's pillbox by the
    // spawner, never in a box of its own beside it. under the traded potion the camp is the fire-proof one and no pillbox
    // stands when the first two rods are in, so the pillbox is planned here as pickCampSpot plans one (the camp is its cell),
    // and built; once it stands brewStep brews in it with its look out walled (brew_box 2). a pillbox that does not fit, or
    // was given up at this spawner, leaves the box of its own as before. null is no task of the box's this tick;
    // _routeBoxWaits says the box is built and its cornering (the next tick's) is awaited
    private Task routeBrewBox(AltoClef mod) {
        _routeBoxWaits = false;
        if (adris.altoclef.util.helpers.Tuning.get("route_brew_pillbox", 0) <= 0 || _foundBlazeSpawner == null
                || !adris.altoclef.util.helpers.BrewBox.inPillbox(adris.altoclef.util.helpers.Tuning.get("brew_box", 0))) return null;
        if (_pillbox != null && _pillboxCornered) return null;
        adoptPillbox();
        if (_pillbox != null && !_pillbox.isFinished(mod)) {
            setDebugState("Building the pillbox for the brew");
            return _pillbox;
        }
        if (_pillbox != null && _pillbox.nearlyBuilt(mod)) {
            _routeBoxWaits = true;
            return null;
        }
        if (_foundBlazeSpawner.equals(_pillboxGaveUpFor) || _foundBlazeSpawner.equals(_routeBoxFailedFor)
                || mod.getClientBaritone().bsi == null || mod.getClientBaritone().getPlayerContext() == null) return null;
        Cells cells = CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        int sx = _foundBlazeSpawner.getX(), sy = _foundBlazeSpawner.getY(), sz = _foundBlazeSpawner.getZ();
        adris.altoclef.util.helpers.BlazePillbox.Plan plan = pillboxPlan(mod, cells, sx, sy, sz);
        if (plan == null) {
            _routeBoxFailedFor = _foundBlazeSpawner;
            Debug.logInternal("brew: no pillbox fits by the spawner " + _foundBlazeSpawner.toShortString() + ", the brew in a box of its own");
            return null;
        }
        // (Tuning brew_box_bag_check, a fix of 16 Nov 2026, on: pickCampSpot's pillbox_bag_check for the brew's box. a box of 15
        // blocks was planned with 9 in the bag (brew_keep_stone kept 3 of 12 cobblestone, the netherrack thrown away), and walls
        // 10 to 15 and the roof took 15 s each of "Nothing to place" until the potion ran out and the blazes killed the buddy,
        // box 1 lane t1, 16 Nov 2026. a box bigger than the bag is no box: the "no pillbox fits" way, the box of its own, which
        // asks the bag itself, BrewBoxTask's "no blocks")
        int bag = BlazePillboxTask.blocksInBag(mod);
        if (adris.altoclef.util.helpers.Tuning.get("brew_box_bag_check", 0) > 0 && plan.blocks().size() > bag) {
            _routeBoxFailedFor = _foundBlazeSpawner;
            Debug.logInternal("brew: the pillbox by the spawner " + _foundBlazeSpawner.toShortString() + " needs " + plan.blocks().size()
                    + " blocks and the bag holds " + bag + ", the brew in a box of its own (brew_box_bag_check)");
            return null;
        }
        // (as pickCampSpot's pillbox: the camp is the box's cell, picked for this spawner now, so the pick does not drop it)
        _campSpotFor = _foundBlazeSpawner;
        _campBrewBox = true;
        _campFireproof = BlazeFight.fireproofCamp(mod.getPlayer());
        _campPickedAt = mod.getWorld().getGameTime();
        _fight.corner(null);
        _lure = null;
        notePillboxSpot();
        _rushStands = null;
        _rushStand = 0;
        _rushWalkTicks = 0;
        _pillbox = new BlazePillboxTask(plan);
        // (Tuning pillbox_at_cell: its clock starts at the cell, as the camp's box)
        if (adris.altoclef.util.helpers.Tuning.get("pillbox_at_cell", 0) > 0) _pillbox.clockAtCell();
        _pillboxCornered = false;
        _pillboxCornerSet = null;
        _fight.pillboxPlanned(true);
        _fight.pillboxLookout(_pillbox.lookout());
        _campSpot = _pillbox.cell();
        Debug.logInternal("brew: the pillbox for the brew at " + _campSpot.toShortString() + " (" + plan.blocks().size() + " blocks), looking out from "
                + _pillbox.lookout().toShortString() + " (spawner " + _foundBlazeSpawner.toShortString() + ")");
        setDebugState("Building the pillbox for the brew");
        return _pillbox;
    }

    // Tuning route_cream_trade, on by default (the route's phase 2): with no cream in the bag and bottles to brew, a magma cube
    // in sight while the trade searches for a piglin (a walk, no ingot being admired) is hunted for its cream, by the brew
    // errand's rules (CollectMagmaCreamTask's errand hunt: any level the path reaches, never by lava, a drop or the sea). a
    // piglin in sight takes the tick back at once: the trade's verdict is asked first every tick. null is no hunt now
    private Task tradeCream(AltoClef mod) {
        boolean on = adris.altoclef.util.helpers.Tuning.get("route_cream_trade", 0) > 0 && _frTrade.searching()
                && !adris.altoclef.util.helpers.SlimeCream.have(mod)
                && PotionHelper.count(mod, Potions.WATER) + PotionHelper.count(mod, Potions.AWKWARD) > 0
                // (route_errand: a cube held is hunted on till it is dead or let go, CollectMagmaCreamTask.held)
                && (_tradeCream != null && _tradeCream.holding(mod) || CollectMagmaCreamTask.inSight(mod, true));
        if (!on) {
            _tradeCreamOn = false;
            return null;
        }
        if (!_tradeCreamOn) {
            _tradeCreamOn = true;
            Debug.logInternal("cream: a magma cube on the trade's search, its cream taken along");
        }
        if (_tradeCream == null) _tradeCream = new CollectMagmaCreamTask(1, true);
        setDebugState("A magma cube on the way, for its cream");
        return _tradeCream;
    }

    // the route's no-potion line, once: on the first tick the trade is seen over, without a potion from it, in the bag or on
    // the buddy (all the gold handed, a dead end, or no trade begun): the cream and the wart, the first two rods without the
    // potion, then the brew. asked once, so a potion drunk later is not taken for none
    private void noteNoPotion(AltoClef mod) {
        if (_noPotionSaid) return;
        _noPotionSaid = true;
        if (_frTrade.succeeded()) return;
        if (FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.DRINK)
                + FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.THROW) > 0
                || mod.getPlayer().hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE)) return;
        // (route jar 4: the line says why, all the gold handed or the trade's bound, FireResTrade.endWhy)
        Debug.logInternal(adris.altoclef.util.helpers.RouteRules.NO_POTION + " (" + _frTrade.endWhy() + ")");
    }

    // the portals met in the nether, kept for the route's exit: every PORTAL_NOTE_TICKS the nearest one the tracker knows a
    // way into (its bottom cell), and the one the buddy came through (MiscBlockTracker), at most PORTALS_KEPT
    private void notePortals(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (now - _portalNoteAt < adris.altoclef.util.helpers.RouteRules.PORTAL_NOTE_TICKS && now >= _portalNoteAt) return;
        _portalNoteAt = now;
        notePortal(mod.getMiscBlockTracker().getLastUsedNetherPortal(Dimension.NETHER).orElse(null));
        notePortal(adris.altoclef.tasks.movement.EnterNetherPortalTask.usablePortal(mod, adris.altoclef.tasks.movement.EnterNetherPortalTask.ANY_PORTAL,
                mod.getPlayer().position()).orElse(null));
        // (Tuning route_exit_first: with none kept, a portal within PORTAL_LOOK of the buddy is read from the world itself. the
        // block tracker's scan of the start had run before the portal stood there (a drill's start is a teleport, the portal
        // set beside it a second later), so the portal two blocks off was never kept and the exit gave up at once with "no
        // portal known", the buddy idle by the spawner till dead, exitfirst smoke run 4 and route-25 run 19)
        if (_portalsSeen.isEmpty() && adris.altoclef.util.helpers.RouteRules.exitFirstOn()) notePortal(portalNear(mod));
    }

    // the bottom cell of the nearest nether portal within RouteRules.PORTAL_LOOK of the buddy in loaded chunks, null with none
    private static BlockPos portalNear(AltoClef mod) {
        BlockPos me = mod.getPlayer().blockPosition();
        int r = adris.altoclef.util.helpers.RouteRules.PORTAL_LOOK;
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-r, -r / 2, -r), me.offset(r, r / 2, r))) {
            if (!mod.getChunkTracker().isChunkLoaded(p) || mod.getWorld().getBlockState(p).getBlock() != Blocks.NETHER_PORTAL) continue;
            if (mod.getWorld().getBlockState(p.below()).getBlock() == Blocks.NETHER_PORTAL) continue;
            double d = p.distSqr(me);
            if (d < bestD) {
                bestD = d;
                best = p.immutable();
            }
        }
        return best;
    }

    private void notePortal(BlockPos feet) {
        if (feet == null || _portalsSeen.contains(feet)) return;
        // (route jar 2: the cells of one frame are one portal; route jar 1 kept them as several, blocks 1 apart)
        for (BlockPos p : _portalsSeen) {
            if (adris.altoclef.util.helpers.RouteRules.samePortal(p.getX(), p.getY(), p.getZ(), feet.getX(), feet.getY(), feet.getZ())) return;
        }
        if (_portalsSeen.size() >= adris.altoclef.util.helpers.RouteRules.PORTALS_KEPT) _portalsSeen.remove(0);
        _portalsSeen.add(feet);
        Debug.logInternal("exit: a portal kept for the way out at " + feet.toShortString() + " (" + _portalsSeen.size() + " known)");
    }

    // the nearest portal kept that is still one as far as the loaded world shows (one in an unloaded chunk is trusted); with
    // none, the nearest kept whose portal went out while its frame stands (Tuning portal_relight), lit again once reached
    private BlockPos nearestPortalSeen(AltoClef mod) {
        Vec3 me = mod.getPlayer().position();
        BlockPos best = null;
        BlockPos dark = null;
        for (java.util.Iterator<BlockPos> it = _portalsSeen.iterator(); it.hasNext(); ) {
            BlockPos p = it.next();
            // (Tuning route_exit_first: a portal no way led to is passed over, exitStep; exit_tracked_stall: any cell of its frame)
            if (exitPassedFrame(p)) continue;
            if (mod.getChunkTracker().isChunkLoaded(p) && mod.getWorld().getBlockState(p).getBlock() != Blocks.NETHER_PORTAL) {
                // (Tuning portal_relight, a fix of 9 Dec 2026, on) a ghast's ball put the base's portal out with its frame
                // standing; dropped as gone, the exit gave up with "no portal known" and the way home built a new frame that came
                // out 1170 blocks from the base
                if (adris.altoclef.util.helpers.PortalRelight.relightable(mod, p)) {
                    if (dark == null || p.distToCenterSqr(me) < dark.distToCenterSqr(me)) dark = p;
                    continue;
                }
                Debug.logInternal("exit: the portal kept at " + p.toShortString() + " is gone");
                it.remove();
                continue;
            }
            if (best == null || p.distToCenterSqr(me) < best.distToCenterSqr(me)) best = p;
        }
        return best != null ? best : dark;
    }

    // Tuning route_exit, on by default (the route's phase 7): the rods in the bag, back to the overworld. a portal the tracker
    // knows a way into is entered (EnterNetherPortalTask, which would build one when it knows none: here it idles instead,
    // and the next tick decides again); else the walk to the nearest portal kept (notePortals), where the tracker sees it
    // again. no portal known at all, or still in the nether Tuning route_exit_s after the exit began: given up with a line,
    // the order then ends in the nether (isFinished). null is nothing of the exit's this tick
    // the walk out of the nether has begun (exitStep ran once); it stays begun until the task ends
    public boolean exitUnderWay() {
        return _exitAt >= 0;
    }

    private Task exitStep(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        var me = mod.getPlayer();
        if (_exitAt < 0 || now < _exitAt) {
            _exitAt = now;
            routePhase(adris.altoclef.util.helpers.RouteRules.EXIT);
            adris.altoclef.util.helpers.RouteRules.exitBegins();
            notePortals(mod);
        }
        // (Tuning portal_relight) a light under way that made the portal is said once
        adris.altoclef.util.helpers.PortalRelight.watch(mod);
        // (Tuning route_exit_first: the cap and the walk's stall count the exit's own ticks; a fight or a shelter in between is
        // not the exit's time)
        boolean first = adris.altoclef.util.helpers.RouteRules.exitFirstOn();
        long step = first ? adris.altoclef.util.helpers.RouteRules.exitTicks(_exitTickAt, now) : 0;
        _exitTickAt = now;
        _exitTicks += step;
        exitFreeStone(mod);
        // (Tuning exit_tracked_stall, a fix of 13 Nov 2026, on: a frame passed over is no portal for the tracker's pick either)
        boolean trackedStall = first && adris.altoclef.util.helpers.Tuning.get("exit_tracked_stall", 0) > 0;
        java.util.function.Predicate<BlockPos> good = trackedStall ? p -> !exitPassedFrame(p)
                : adris.altoclef.tasks.movement.EnterNetherPortalTask.ANY_PORTAL;
        // (Tuning exit_own_portal, a fix of 14 Nov 2026, on) the portal the buddy came in by first, while its frame was not passed
        // over: the tracker's pick and the enter task see that frame alone, and with the tracker knowing none of its cells the walk
        // goes to it as to a portal kept. passed over, the nearest as before
        BlockPos own = trackedStall ? exitOwn(mod) : null;
        if (own != null) {
            good = p -> !exitPassedFrame(p) && adris.altoclef.util.helpers.RouteRules.samePortal(p.getX(), p.getY(), p.getZ(),
                    own.getX(), own.getY(), own.getZ());
        } else if (trackedStall) {
            exitNoteRefused(mod);
        }
        Optional<BlockPos> tracked = adris.altoclef.tasks.movement.EnterNetherPortalTask.usablePortal(mod, good, me.position());
        BlockPos kept = tracked.isPresent() ? null : own != null ? own : nearestPortalSeen(mod);
        long capTicks = Math.round(adris.altoclef.util.helpers.Tuning.get("route_exit_s", adris.altoclef.util.helpers.RouteRules.EXIT_S) * 20);
        // (Tuning exit_cap_progress, a fix of 13 Nov 2026, on: past the cap the exit goes on while a walk came closer lately)
        String why = first && adris.altoclef.util.helpers.Tuning.get("exit_cap_progress", 0) > 0
                ? adris.altoclef.util.helpers.RouteRules.exitGiveUp(tracked.isPresent() || kept != null, _exitTicks, capTicks,
                _exitTicks - _exitProgressAt)
                : adris.altoclef.util.helpers.RouteRules.exitGiveUp(tracked.isPresent() || kept != null, first ? _exitTicks : now - _exitAt, capTicks);
        if (why != null) {
            if (first && kept == null && !tracked.isPresent() && !_exitPassed.isEmpty()) {
                why = "no way to the " + _exitPassed.size() + " portal" + (_exitPassed.size() == 1 ? "" : "s") + " kept";
            }
            Debug.logInternal("exit: given up (" + why + "), the order ends in the nether at " + me.blockPosition().toShortString()
                    + " with " + mod.getItemStorage().getItemCount(Items.BLAZE_ROD) + " rods");
            adris.altoclef.util.helpers.RouteRules.exitGivesUp();
            // (Tuning route_exit_first: the walk under way stops with the exit. the walk the task last gave Baritone went on after
            // the give-up, back to the spawner, and the buddy stood there till a blaze killed it, route-25 runs 4 and 27)
            if (first) mod.getClientBaritone().getPathingBehavior().cancelEverything();
            return null;
        }
        // (Tuning exit_restock, a fix of 23 Nov 2026, on) too few blocks for the way to a portal beyond EXIT_RESTOCK_FAR: netherrack
        // first. the dig is not the exit's time, its ticks go back off the cap and the walk's stall clock never sees them
        BlockPos target = tracked.orElse(kept);
        if (first && target != null && me.position().distanceTo(Vec3.atBottomCenterOf(target)) > EXIT_RESTOCK_FAR) {
            Task bank = exitBank(mod, target, step);
            if (bank != null) {
                _exitTicks -= step;
                setDebugState("Out of the nether: blocks first, for the sea on the way");
                return bank;
            }
            Task dig = exitRestock(mod);
            if (dig != null) {
                _exitTicks -= step;
                setDebugState("Out of the nether: netherrack first, for the way");
                return dig;
            }
        }
        if (tracked.isPresent() && trackedStall) {
            Task t = exitTracked(mod, tracked.get(), step, good);
            if (t != null) return t;
            return exitStep(mod);
        }
        if (tracked.isPresent()) {
            if (_exitEnter == null) {
                _exitEnter = new adris.altoclef.tasks.movement.EnterNetherPortalTask(new adris.altoclef.tasks.movement.IdleTask(), Dimension.OVERWORLD);
                Debug.logInternal("exit: through the portal at " + tracked.get().toShortString() + ", "
                        + (int) Math.round(me.position().distanceTo(Vec3.atBottomCenterOf(tracked.get()))) + " blocks off, "
                        + mod.getItemStorage().getItemCount(Items.BLAZE_ROD) + " rods");
            }
            setDebugState("Out of the nether through the portal");
            return _exitEnter;
        }
        // (Tuning portal_relight) the portal kept is out with its frame standing: lit again once within reach, walked to till then
        Task light = _exitRelight.light(mod, kept);
        if (light != null) {
            setDebugState("Lighting the portal kept again");
            return light;
        }
        if (!kept.equals(_exitWalkTo)) {
            _exitWalkTo = kept;
            exitRestockFresh();
            _exitWalk = new GetToBlockTask(kept, false);
            _exitWay = 0;
            _exitBest = null;
            _exitStall = 0;
            Debug.logInternal("exit: the walk to the portal kept at " + kept.toShortString() + ", "
                    + (int) Math.round(me.position().distanceTo(Vec3.atBottomCenterOf(kept))) + " blocks off");
        }
        // (Tuning route_exit_first: a walk that comes no closer in RouteRules.EXIT_STALL_S of its own time tries the portal's
        // surroundings, then passes the portal over for the next kept. the walk to the cell stood 63 blocks off with 157 "no
        // path" lines till the cap, route-25 run 4)
        if (first) {
            double d = me.position().distanceTo(Vec3.atBottomCenterOf(kept));
            if (adris.altoclef.util.helpers.RouteRules.exitCloser(_exitBest, d)) {
                _exitBest = d;
                _exitStall = 0;
                _exitProgressAt = _exitTicks;
            } else {
                _exitStall += step;
            }
            int way = adris.altoclef.util.helpers.RouteRules.exitWay(_exitWay, _exitStall);
            if (way != _exitWay) {
                long best = Math.round(_exitBest != null ? _exitBest : d);
                _exitWay = way;
                _exitStall = 0;
                _exitBest = null;
                if (way == 1) {
                    _exitWalk = new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(kept, adris.altoclef.util.helpers.RouteRules.EXIT_NEAR);
                    Debug.logInternal("exit: the walk to the portal at " + kept.toShortString() + " came no closer than " + best
                            + " blocks in " + Math.round(adris.altoclef.util.helpers.RouteRules.EXIT_STALL_S) + " s, a walk to within "
                            + adris.altoclef.util.helpers.RouteRules.EXIT_NEAR + " of it");
                } else {
                    _exitPassed.add(kept);
                    adris.altoclef.tasks.movement.EnterNetherPortalTask.passOver(kept);
                    _exitWalkTo = null;
                    mod.getClientBaritone().getPathingBehavior().cancelEverything();
                    Debug.logInternal("exit: no way to the portal at " + kept.toShortString() + " (" + best + " blocks off at best), passed over");
                    return exitStep(mod);
                }
            }
        }
        setDebugState("Back to the portal");
        return _exitWalk;
    }

    // (Tuning exit_tracked_stall) whether p is a cell of a frame the exit passed over
    private boolean exitPassedFrame(BlockPos p) {
        for (BlockPos q : _exitPassed) {
            if (adris.altoclef.util.helpers.RouteRules.samePortal(p.getX(), p.getY(), p.getZ(), q.getX(), q.getY(), q.getZ())) return true;
        }
        return false;
    }

    // (Tuning exit_own_portal) the bottom cell of the portal the buddy came into the nether by (MiscBlockTracker), null with the key
    // off, none known or its frame passed over; a line when it becomes the choice
    private BlockPos exitOwn(AltoClef mod) {
        Optional<BlockPos> used = mod.getMiscBlockTracker().getLastUsedNetherPortal(Dimension.NETHER);
        if (!adris.altoclef.util.helpers.RouteRules.exitOwnFirst(adris.altoclef.util.helpers.RouteRules.exitOwnOn(), used.isPresent(),
                used.isPresent() && exitPassedFrame(used.get()))) {
            return null;
        }
        BlockPos own = used.get().immutable();
        if (!own.equals(_exitOwnSaid)) {
            _exitOwnSaid = own;
            Debug.logInternal("exit: the way out is the portal the buddy came in by at " + own.toShortString() + ", "
                    + (int) Math.round(mod.getPlayer().position().distanceTo(Vec3.atBottomCenterOf(own))) + " blocks off (exit_own_portal)");
        }
        return own;
    }

    // (Tuning exit_own_portal) a frame passed over that the old pick would have taken again: a line once a frame
    private void exitNoteRefused(AltoClef mod) {
        if (!adris.altoclef.tasks.movement.EnterNetherPortalTask.goodEveryCell() || _exitPassed.isEmpty()) return;
        Optional<BlockPos> any = adris.altoclef.tasks.movement.EnterNetherPortalTask.usablePortal(mod,
                adris.altoclef.tasks.movement.EnterNetherPortalTask.ANY_PORTAL, mod.getPlayer().position());
        if (any.isEmpty() || !exitPassedFrame(any.get())) return;
        for (BlockPos q : _exitRefusedSaid) {
            if (adris.altoclef.util.helpers.RouteRules.samePortal(q.getX(), q.getY(), q.getZ(), any.get().getX(), any.get().getY(), any.get().getZ())) return;
        }
        _exitRefusedSaid.add(any.get().immutable());
        Debug.logInternal("exit: the portal at " + any.get().toShortString() + " was passed over, not picked again (exit_own_portal)");
    }

    // (Tuning exit_free_stone, a fix of 14 Nov 2026, on) the walk out with no block it may place: the cobblestone (and cobbled
    // deepslate) above the stand's keep is the walk's from then on, the reserve on it capped for as long as the exit runs (renewed
    // every tick of it, lapsing FREE_HOLD_MS after the last). the reserve the walker reads is the sum over the behaviour stack, and
    // the stack still holds the levels of user tasks that finished long before: the runner stays up between them (altoRunsWhenIdle)
    // and a finished root is dropped without a stop, so none of its levels is popped. 37 cobblestone counted as all spoken for
    private static final long FREE_HOLD_MS = 5000;

    // (Tuning exit_restock) the restock's dig while the bag holds fewer than EXIT_RESTOCK_LOW blocks the walk may place, to
    // EXIT_RESTOCK_TO; null when off, full enough, cooling down after a dig, with no pickaxe, or after EXIT_RESTOCK_DRY digs in
    // a row came up dry (an empty bag digs again at once, so a band with no netherrack would swap the dig and the walk every few
    // seconds); a new walk to a portal gets its own tries (exitRestockFresh)
    private static final double EXIT_RESTOCK_FAR = 16;
    private static final int EXIT_RESTOCK_DRY = 2;

    private Task exitRestock(AltoClef mod) {
        if (!adris.altoclef.util.helpers.RouteRules.exitRestockOn()) return null;
        if (!_restock.isActive() && _restock.exhaustedEnds() >= EXIT_RESTOCK_DRY) return null;
        return _restock.tick(mod, adris.altoclef.util.helpers.RouteRules.EXIT_RESTOCK_LOW,
                adris.altoclef.util.helpers.RouteRules.EXIT_RESTOCK_TO, WorldHelper.getTicks() / 20.0);
    }

    // (Tuning exit_bank, off; ExitBank has the numbers and why) the bag filled on firm ground before the way out crosses a lava sea.
    // step: the exit's own ticks since the last one, so a fight in between is not the dig's time. with the switch off the looks go on
    // to the first one that would have dug, so both arms of a block say which ways out it is about
    private Task exitBank(AltoClef mod, BlockPos portal, long step) {
        boolean on = adris.altoclef.util.helpers.ExitBank.on();
        BlockPos feet = mod.getPlayer().blockPosition();
        int bag = mod.getClientBaritone().getInventoryBehavior().spareThrowawayCount();
        if (_bankDig == null) {
            if (_bankDue && !on) return null;
            if (_restock.isActive() || mod.getWorld().getGameTime() % 10 != 0 || !_bank.open(feet.getX(), feet.getY(), feet.getZ())
                    || !CampRefillStep.firm(mod, feet)) return null;
            double spawner = _foundBlazeSpawner == null ? Double.MAX_VALUE : Math.sqrt(_foundBlazeSpawner.distSqr(feet));
            if (!adris.altoclef.util.helpers.ExitBank.quiet(spawner, nearestWither(mod))) return null;
            int sea = adris.altoclef.util.helpers.ExitBank.sea(baritone.pathing.movement.CliffAvoidance.of(
                    new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true)),
                    feet.getX(), feet.getY(), feet.getZ(), portal.getX(), portal.getY(), portal.getZ());
            boolean due = adris.altoclef.util.helpers.ExitBank.due(true, bag, sea);
            if (!_bankSaid || due) {
                Debug.logInternal("exit: " + bag + " blocks in the bag at " + feet.toShortString() + ", " + sea
                        + " columns over the sea seen on the way to the portal" + (due ? ": dig to " + adris.altoclef.util.helpers.ExitBank.TO
                        + (on ? " first" : " wanted, not done") : "") + " (exit_bank)");
                _bankSaid = true;
            }
            if (!due) return null;
            _bankDue = true;
            if (!on) return null;
            _bankDig = new adris.altoclef.tasks.speedrun.gamer.tasks.NetherBlockRestock(adris.altoclef.util.helpers.ExitBank.BAND, true, true);
            // (the dig counts every placeable block in the bag, the walk only those no recipe keeps)
            _bankStop = adris.altoclef.util.helpers.ExitBank.TO + Math.max(0,
                    adris.altoclef.tasks.speedrun.gamer.tasks.NetherBlockRestock.heldThrowaways(mod) - bag);
            _bankFrom = bag;
            _bankAt = feet.immutable();
            _bankTicks = 0;
        } else {
            _bankTicks += step;
        }
        boolean there = adris.altoclef.util.helpers.ExitBank.at(Math.sqrt(_bankAt.distSqr(feet)));
        if (there) {
            Task dig = _bankDig.tick(mod, _bankStop, _bankStop, _bankTicks / 20.0);
            if (dig != null) return dig;
            // (nothing to dig in view for a moment: the wait for more, not a step onto the bridge)
            if (_bankDig.isActive()) return new adris.altoclef.tasks.movement.IdleTask();
        }
        _bankDig = null;
        _bank.ended(bag, feet.getX(), feet.getY(), feet.getZ());
        Debug.logInternal("exit: " + _bankFrom + " to " + bag + " blocks in " + _bankTicks / 20 + " s at " + feet.toShortString() + ", dig "
                + _bank.tries() + " of " + adris.altoclef.util.helpers.ExitBank.TRIES + (there ? "" : ", left behind by a run") + " (exit_bank)");
        return null;
    }

    private static double nearestWither(AltoClef mod) {
        double near = Double.MAX_VALUE;
        for (var s : mod.getEntityTracker().getTrackedEntities(net.minecraft.world.entity.monster.skeleton.WitherSkeleton.class)) {
            if (s.isAlive()) near = Math.min(near, s.distanceTo(mod.getPlayer()));
        }
        return near;
    }

    private void exitRestockFresh() {
        if (adris.altoclef.util.helpers.RouteRules.exitRestockOn() && !_restock.isActive()) _restock.clearExhaustedEnds();
    }

    private void exitFreeStone(AltoClef mod) {
        if (!adris.altoclef.util.helpers.RouteRules.exitFreeStoneOn()) return;
        int keep = standStoneKeep(mod);
        if (!_exitStoneFreed) {
            int stone = mod.getItemStorage().getItemCount(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE);
            int free = adris.altoclef.util.helpers.RouteRules.exitStoneFree(true,
                    mod.getClientBaritone().getInventoryBehavior().hasGenericThrowaway(), stone, keep);
            if (free <= 0) return;
            _exitStoneFreed = true;
            Debug.logInternal("exit: no block the walk may place, " + free + " of the bag's " + stone + " cobblestone freed for it, "
                    + keep + " kept for the stand (exit_free_stone)");
        }
        baritone.altoclef.AltoClefSettings.getInstance().capReserve(java.util.Map.of(Items.COBBLESTONE, keep, Items.COBBLED_DEEPSLATE, 0),
                System.currentTimeMillis() + FREE_HOLD_MS);
    }

    // (Tuning exit_tracked_stall, a fix of 13 Nov 2026, on) the way into a portal the tracker knows, with the kept walk's stall
    // rule: no EXIT_PROGRESS closer in EXIT_STALL_S of the exit's own time, a walk to within EXIT_NEAR of it; again none, its
    // frame passed over (null: the caller picks again). the tracked branch had no such rule: phase 7's six stalls of 13 Nov
    // (route-58 to route-61, all with 9 rods) went to the exit's cap on a portal it could not reach, 4 of them another start's
    // portal by a pit or over the lava sea, Baritone's cell bans taking its cells one by one and coming back after 5 min
    private Task exitTracked(AltoClef mod, BlockPos portal, long step, java.util.function.Predicate<BlockPos> good) {
        var me = mod.getPlayer();
        if (_exitTrackedTo == null || !adris.altoclef.util.helpers.RouteRules.samePortal(portal.getX(), portal.getY(), portal.getZ(),
                _exitTrackedTo.getX(), _exitTrackedTo.getY(), _exitTrackedTo.getZ())) {
            _exitTrackedTo = portal;
            _exitTrackedNear = null;
            exitRestockFresh();
            // (the kept walk's counts are its own: it begins anew when it takes over again)
            _exitWalkTo = null;
            _exitEnter = new adris.altoclef.tasks.movement.EnterNetherPortalTask(new adris.altoclef.tasks.movement.IdleTask(), Dimension.OVERWORLD, good);
            _exitWay = 0;
            _exitBest = null;
            _exitStall = 0;
            Debug.logInternal("exit: through the portal at " + portal.toShortString() + ", "
                    + (int) Math.round(me.position().distanceTo(Vec3.atBottomCenterOf(portal))) + " blocks off, "
                    + mod.getItemStorage().getItemCount(Items.BLAZE_ROD) + " rods");
        }
        double d = me.position().distanceTo(Vec3.atBottomCenterOf(portal));
        if (adris.altoclef.util.helpers.RouteRules.exitCloser(_exitBest, d)) {
            _exitBest = d;
            _exitStall = 0;
            _exitProgressAt = _exitTicks;
        } else {
            _exitStall += step;
        }
        int way = adris.altoclef.util.helpers.RouteRules.exitWay(_exitWay, _exitStall);
        if (way != _exitWay) {
            long best = Math.round(_exitBest != null ? _exitBest : d);
            _exitWay = way;
            _exitStall = 0;
            _exitBest = null;
            if (way == 1) {
                _exitTrackedNear = new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(portal, adris.altoclef.util.helpers.RouteRules.EXIT_NEAR);
                Debug.logInternal("exit: the way into the portal at " + portal.toShortString() + " came no closer than " + best
                        + " blocks in " + Math.round(adris.altoclef.util.helpers.RouteRules.EXIT_STALL_S) + " s, a walk to within "
                        + adris.altoclef.util.helpers.RouteRules.EXIT_NEAR + " of it");
            } else {
                _exitPassed.add(portal);
                // (portal_passed_skip) the way home's pick skips it too, as for the kept portal above: without it the order's
                // way home after the exit's give-up took the same portal again and went round under it for 20 min (b6's way
                // back, three stalls on 1-2 Dec), the bag's obsidian unused
                adris.altoclef.tasks.movement.EnterNetherPortalTask.passOver(portal);
                _exitTrackedTo = null;
                _exitWalkTo = null;
                _exitTrackedNear = null;
                _exitEnter = null;
                mod.getClientBaritone().getPathingBehavior().cancelEverything();
                Debug.logInternal("exit: no way into the portal at " + portal.toShortString() + " (" + best + " blocks off at best), passed over");
                return null;
            }
        }
        if (_exitTrackedNear != null && !_exitTrackedNear.isFinished(mod)) {
            setDebugState("Out of the nether: to the portal's surroundings");
            return _exitTrackedNear;
        }
        setDebugState("Out of the nether through the portal");
        return _exitEnter;
    }

    // (Tuning camp_near) the camp walk's target, its best distance, its ticks with no progress, its last tick, and whether it
    // walks to within CAMP_RADIUS of the target instead of onto it
    private BlockPos _campWalkFor;
    private Double _campWalkBest;
    private long _campWalkStall;
    // (camp_stall_gaps) the give-up's own clock, with the chases between the walk's ticks, and the rods at the walk's last tick
    private long _campWalkStallAll;
    // (camp_stall_shelter) the shelter's count at the last look, and the ticks left out since the walk last came nearer
    private long _campShelterSeen, _campShelterUsed;
    // (camp_stall_rods) the give-up's clock held at nought for STALL_S after a rod or a kill near the spawner, and whether the
    // line for a spawner it kept that the plain clock would have dropped is said (once until the plain clock starts again)
    private long _campWalkStallRods;
    private boolean _campRodsKeptSaid;
    private int _campWalkRods = -1;
    // (Tuning camp_refill) the walk's way back for blocks
    private final CampRefillStep _campRefill = new CampRefillStep();
    private long _campWalkAt = -1;
    private boolean _campWalkNear;
    // (Tuning camp_level_first, CampLevelFirst) the camp walk's last tick (whether it is under way when the survival chain
    // asks); the spawner whose camp walk goes down to its level first, the sub-goal once picked (null till the walk's next
    // tick), its cap's clock and its start; the spawners that had theirs
    private long _campWalkTick = -1;
    private BlockPos _levelFor;
    private adris.altoclef.util.helpers.CampLevelFirst.Goal _levelGoal;
    private final adris.altoclef.util.helpers.CampLevelFirst.Clock _levelClock = new adris.altoclef.util.helpers.CampLevelFirst.Clock();
    private long _levelSince;
    private final java.util.Set<BlockPos> _levelHad = new java.util.HashSet<>();
    // (Tuning camp_route_level, CampRouteLevel) whether this camp walk's feet stood CampRouteLevel.DROP or more above its
    // spawner: from then on its searches price the sea high above the spawner dear, and a sea-stuck repeat drops the spawner
    private boolean _campHigh;
    // (camp_ceiling) the feet's y where the walk to this camp began, and whether its ceiling holds
    private int _campStartY;
    private boolean _campCeiling;

    // (a fix of 11 Nov 2026) a pillbox made anew at the cell of the one still running as this task's child is the same box to the
    // task runner, which keeps the old child (BlazePillboxTask.isEqual compares the cell): the old one, built, said so 20
    // times a second, the new one never ran, so the box never counted as standing and the brew waited 108 s (look 54,
    // route-27-mc2 run 9; route-12-mc3 run 53 and p3-slime-c 30.B the same). the running child is taken as the box
    private void adoptPillbox() {
        if (_pillbox != null && subTask() instanceof BlazePillboxTask old && old != _pillbox && old.isActive() && old.isEqual(_pillbox)) {
            Debug.logInternal("pillbox: the box at " + _pillbox.cell().toShortString() + " is the one already under way, taken over");
            _pillbox = old;
        }
    }

    // whether the buddy is at the camp: within campRadius of its centre, or (Tuning camp_near) at the near walk's own end, the
    // feet block within CAMP_RADIUS of the camp's block as GetWithinRangeOfBlockTask counts it. the two differ on the floor
    // diagonal beside the spawner (2.06 from the top's centre): the near walk was done there and the camp was not, so the walk
    // would stand finished with nothing moving the buddy (the campnear smoke's read)
    private boolean campHere(AltoClef mod, BlockPos camp, double campRadius) {
        if (camp.closerToCenterThan(mod.getPlayer().position(), campRadius)) return true;
        BlockPos feet = mod.getPlayer().blockPosition();
        return _campWalkNear && camp.equals(_campWalkFor) && adris.altoclef.util.helpers.RouteRules.nearArrived(
                feet.getX() - camp.getX(), feet.getY() - camp.getY(), feet.getZ() - camp.getZ(), (int) CAMP_RADIUS);
    }

    // the walk to the camp. (Tuning camp_near, a fix of 11 Nov 2026, on by default: the camp by the spawner with no spot of its
    // own is its top block, and a walk onto it that comes no closer in RouteRules.CAMP_NEAR_S of its own ticks walks to within
    // CAMP_RADIUS of it instead, what the camp's own check asks: the top was out of reach from a perch over open air, 45 failed
    // searches in six minutes and the potion spent with no rod, look 51; 203 "No path found" to the top in tsearch B:19)
    // (camp_stall) the spawners a far walk to their camp was dropped from once, this run (RunMemory camp_far_dropped)
    private static final java.util.Set<BlockPos> _campFarDropped = new java.util.HashSet<>();

    public static int campFarDropped() {
        return _campFarDropped.size();
    }

    public static void forgetCampFarDropped() {
        _campFarDropped.clear();
    }

    // (Tuning camp_takeback) the spawners a camp give-up dropped for the run, and how often each was taken back, this run
    // (RunMemory camp_run_dropped)
    private static final java.util.Set<BlockPos> _campRunDropped = new java.util.HashSet<>();
    private static final java.util.Map<BlockPos, Integer> _campTakenBack = new java.util.HashMap<>();
    // (camp_takeback_bag) those of them dropped with too few blocks in the bag
    private static final java.util.Set<BlockPos> _campShortDropped = new java.util.HashSet<>();
    // (camp_takeback_side, CampSide) the places the dropped walks stood, where each came nearest, and the spawners taken back by it
    private static final List<adris.altoclef.util.helpers.CampSide.Spot> _campDroppedWalked = new java.util.ArrayList<>();
    private static final java.util.Map<BlockPos, BlockPos> _campOldTip = new java.util.HashMap<>();
    private static final java.util.Set<BlockPos> _campSideTaken = new java.util.HashSet<>();
    // (last_camp_back) the spawners whose camp the run reached, the rods that came in by each, those the rule took back, and those
    // dropped by a rule that judged the way itself
    private static final java.util.Set<BlockPos> _campReached = new java.util.HashSet<>();
    private static final java.util.Map<BlockPos, Integer> _campRodsAt = new java.util.HashMap<>();
    private static final java.util.Set<BlockPos> _campLastTaken = new java.util.HashSet<>();
    private static final java.util.Set<BlockPos> _campWayJudged = new java.util.HashSet<>();

    public static int campRunDropped() {
        return _campRunDropped.size() + _campTakenBack.size() + _campReached.size() + _campRodsAt.size();
    }

    public static void forgetCampRunDropped() {
        _campRunDropped.clear();
        _campTakenBack.clear();
        _campShortDropped.clear();
        _campDroppedWalked.clear();
        _campOldTip.clear();
        _campSideTaken.clear();
        _campReached.clear();
        _campRodsAt.clear();
        _campLastTaken.clear();
        _campWayJudged.clear();
    }

    // (camp_takeback) the blazes within CampStallRules.PROGRESS_REACH of a spawner dropped for the run, watched by reference as
    // noteBlazeKills watches the camp's, and the rod count: a rod picked up or a blaze seen dying within that reach of one takes
    // it back (CampStallRules.takeBack). every tick of the task, in the nether
    private final java.util.Map<Integer, Blaze> _droppedWatched = new java.util.HashMap<>();
    private int _droppedRods = -1;
    // (camp_takeback_side) the places the walk to this spawner's camp stood so far, and where it came nearest
    private BlockPos _campWalkedFor;
    private final List<adris.altoclef.util.helpers.CampSide.Spot> _campWalked = new java.util.ArrayList<>();
    private BlockPos _campNearestAt;

    // (last_camp_back) the task's ticks in a row since the last drop for the run, its last tick, the rule's last use, and the
    // spawner it took back whose walk has not begun, with the rods then
    private long _lastQuiet, _lastTick = -1, _lastBackAt = -1;
    private BlockPos _lastBackFor;
    private int _lastBackRods;

    private void campLastBackTick(AltoClef mod) {
        if (mod.getWorld() == null || mod.getPlayer() == null) return;
        long now = mod.getWorld().getGameTime();
        long gap = _lastTick < 0 ? 0 : now - _lastTick;
        _lastTick = now;
        _lastQuiet = gap < 0 || gap > adris.altoclef.util.helpers.CampStallRules.LAST_GAP ? 0 : _lastQuiet + gap;
        if (_lastBackFor == null) return;
        BlockPos s = _lastBackFor;
        boolean walked = _campWalkTick > _lastBackAt || mod.getItemStorage().getItemCount(Items.BLAZE_ROD) > _lastBackRods;
        if (walked || now < _lastBackAt || _campRunDropped.contains(s) || !s.equals(_foundBlazeSpawner) && !s.equals(_rodSpawner)) {
            _lastBackFor = null;
        } else if (adris.altoclef.util.helpers.CampStallRules.lastBackOver(now - _lastBackAt, false)) {
            _lastBackFor = null;
            Debug.logInternal("blaze camp: no walk to the camp of the spawner at " + s.toShortString() + " in "
                    + adris.altoclef.util.helpers.CampStallRules.LAST_WALK / 20 + " s since it was taken back, dropped for the run again (last_camp_back)");
            campDrop(mod, s, true, "last_camp_back");
        }
    }

    // (last_camp_back) nothing left to go to: the best spawner whose camp was reached is taken back. true when one was
    private boolean campTakeBackLast(AltoClef mod) {
        if (!adris.altoclef.util.helpers.CampStallRules.lastBackOn() || _foundBlazeSpawner != null || _rodSpawner != null) return false;
        long now = mod.getWorld().getGameTime();
        int rods = mod.getItemStorage().getItemCount(Items.BLAZE_ROD), bag = BlazePillboxTask.blocksInBag(mod);
        boolean on = adris.altoclef.util.helpers.FireRes.has(mod.getPlayer());
        boolean shield = mod.getItemStorage().hasItem(Items.SHIELD) || mod.getItemStorage().hasItemInOffhand(Items.SHIELD);
        if (!adris.altoclef.util.helpers.CampStallRules.lastBackNow(true, rods, _count, _lastQuiet, _lastBackAt < 0 ? -1 : now - _lastBackAt, bag,
                on || FireResTrade.fireTicks(mod) > 0, mod.getPlayer().getHealth(), shield)) return false;
        BlockPos best = null;
        double bestD = 0;
        for (BlockPos s : _campRunDropped) {
            double d = mod.getPlayer().position().distanceTo(Vec3.atCenterOf(s));
            if (!adris.altoclef.util.helpers.CampStallRules.lastBackOf(d, _campTakenBack.getOrDefault(s, 0), _campReached.contains(s),
                    _campLastTaken.contains(s), _campWayJudged.contains(s))) continue;
            if (best == null || adris.altoclef.util.helpers.CampStallRules.lastBackBetter(_campRodsAt.getOrDefault(s, 0), d,
                    _campRodsAt.getOrDefault(best, 0), bestD)) {
                best = s;
                bestD = d;
            }
        }
        if (best == null) return false;
        _campLastTaken.add(best);
        _lastBackAt = now;
        _lastBackFor = best;
        _lastBackRods = rods;
        campTakeBack(mod, best, "last_camp_back: no spawner left, " + rods + " rods, its camp reached before, " + bag + " blocks, fire resistance "
                + (on ? mod.getPlayer().getEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE).getDuration() / 20 : 0) + " s,", bestD);
        return true;
    }

    private void campTakeBackWatch(AltoClef mod) {
        campLastBackTick(mod);
        if (!adris.altoclef.util.helpers.CampStallRules.takeBackOn() || _campRunDropped.isEmpty() || mod.getWorld() == null
                || mod.getPlayer() == null || WorldHelper.getCurrentDimension() != Dimension.NETHER) {
            _droppedWatched.clear();
            _droppedRods = -1;
            return;
        }
        if (campTakeBackBag(mod) || campTakeBackSide(mod) || campTakeBackLast(mod)) return;
        double reach = adris.altoclef.util.helpers.CampStallRules.PROGRESS_REACH;
        int rods = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);
        boolean rodIn = _droppedRods >= 0 && rods > _droppedRods;
        _droppedRods = rods;
        if (rodIn && campTakeBackNear(mod, mod.getPlayer().position(), "a rod picked up")) return;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (!b.isAlive() || _droppedWatched.containsKey(b.getId())) continue;
                for (BlockPos s : _campRunDropped) {
                    if (b.position().distanceTo(Vec3.atCenterOf(s)) <= reach) {
                        _droppedWatched.put(b.getId(), b);
                        break;
                    }
                }
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // the tracker rebuilds on another thread sometimes, the next tick sees them
        }
        for (java.util.Iterator<Blaze> it = _droppedWatched.values().iterator(); it.hasNext(); ) {
            Blaze b = it.next();
            if (b.isDeadOrDying()) {
                it.remove();
                if (campTakeBackNear(mod, b.position(), "a blaze killed")) return;
            } else if (b.isRemoved()) {
                it.remove();
            }
        }
    }

    // (camp_takeback_bag) the nearest spawner dropped with too few blocks in the bag, once it is filled again. true when one was taken back
    private boolean campTakeBackBag(AltoClef mod) {
        if (_campShortDropped.isEmpty() || !adris.altoclef.util.helpers.CampStallRules.takeBackBagOn()) return false;
        int bag = BlazePillboxTask.blocksInBag(mod);
        BlockPos best = null;
        for (BlockPos s : _campShortDropped) {
            double d = mod.getPlayer().position().distanceTo(Vec3.atCenterOf(s));
            if (_campRunDropped.contains(s) && adris.altoclef.util.helpers.CampStallRules.takeBackBag(bag, d, _campTakenBack.getOrDefault(s, 0))
                    && (best == null || d < mod.getPlayer().position().distanceTo(Vec3.atCenterOf(best)))) best = s;
        }
        if (best == null) return false;
        _campShortDropped.remove(best);
        campTakeBack(mod, best, "camp_takeback_bag: the bag was short then and holds " + bag + " blocks now,",
                mod.getPlayer().position().distanceTo(Vec3.atCenterOf(best)));
        return true;
    }

    // (camp_takeback_side, CampSide) the nearest spawner dropped for the run, the buddy near it now from a side the dropped walks
    // never stood on. twice a second. true when one was taken back
    private boolean campTakeBackSide(AltoClef mod) {
        if (!adris.altoclef.util.helpers.CampSide.on() || mod.getWorld().getGameTime() % 10 != 0) return false;
        BlockPos feet = mod.getPlayer().blockPosition();
        double away = adris.altoclef.util.helpers.CampSide.away(_campDroppedWalked, feet.getX(), feet.getZ());
        BlockPos best = null;
        double bestD = adris.altoclef.util.helpers.CampSide.REACH;
        for (BlockPos s : _campRunDropped) {
            double d = mod.getPlayer().position().distanceTo(Vec3.atCenterOf(s));
            if (d <= bestD && away >= adris.altoclef.util.helpers.CampSide.AWAY && !_campSideTaken.contains(s)) {
                best = s;
                bestD = d;
            }
        }
        if (best == null) return false;
        int bag = BlazePillboxTask.blocksInBag(mod);
        boolean inHand = _foundBlazeSpawner != null || _rodSpawner != null;
        if (!adris.altoclef.util.helpers.CampSide.takeBack(CampRefillStep.firm(mod, feet), inHand, bag, bestD, away,
                _campTakenBack.getOrDefault(best, 0), false)) return false;
        _campSideTaken.add(best);
        campTakeBack(mod, best, "camp_takeback_side: at " + feet.toShortString() + ", " + Math.round(away)
                + " from every place the dropped walks stood, with " + bag + " blocks,", bestD);
        return true;
    }

    // (camp_takeback_side) the walk to a spawner taken back so ended on the old tip again: dropped there, for good
    private boolean campOldTipDrop(AltoClef mod, BlockPos camp) {
        BlockPos spawner = _foundBlazeSpawner;
        BlockPos tip = spawner == null ? null : _campOldTip.get(spawner);
        if (tip == null || !adris.altoclef.util.helpers.CampSide.oldTip(_campSideTaken.contains(spawner),
                Math.sqrt(mod.getPlayer().blockPosition().distSqr(tip)), _campWalkStall, _campWalkBest)) return false;
        Debug.logInternal("blaze camp: the walk to the camp at " + camp.toShortString() + " ended at " + mod.getPlayer().blockPosition().toShortString()
                + ", the old end at " + tip.toShortString() + " again, the spawner at " + spawner.toShortString() + " dropped for the run (camp_takeback_side)");
        campDrop(mod, spawner.immutable(), true, "camp_takeback_side");
        return true;
    }

    // the first spawner dropped for the run that the rule takes back for progress at `at`: its bans lifted (the run's and the
    // drop's block strike), the camp walk to start again, the spawner kept as the one the rods come from. true when one was
    private boolean campTakeBackNear(AltoClef mod, Vec3 at, String what) {
        for (BlockPos s : List.copyOf(_campRunDropped)) {
            double d = at.distanceTo(Vec3.atCenterOf(s));
            int before = _campTakenBack.getOrDefault(s, 0);
            if (!adris.altoclef.util.helpers.CampStallRules.takeBack(true, d, before)) continue;
            campTakeBack(mod, s, what, d);
            return true;
        }
        return false;
    }

    private void campTakeBack(AltoClef mod, BlockPos s, String what, double d) {
        int before = _campTakenBack.getOrDefault(s, 0);
        _campRunDropped.remove(s);
        _campTakenBack.put(s, before + 1);
        adris.altoclef.trackers.Bans.Key key = adris.altoclef.trackers.Bans.Key.block(WorldHelper.getCurrentDimension(), s.getX(), s.getY(), s.getZ());
        int lifted = mod.getBans().lift("no way to its blaze camp", key::equals) + mod.getBans().lift("no way to the blaze spawner", key::equals);
        Debug.logInternal("blaze camp: the spawner at " + s.toShortString() + " dropped for the run taken back: " + what + " "
                + Math.round(d) + " blocks from it (" + (before + 1) + " of " + adris.altoclef.util.helpers.CampStallRules.TAKEBACK_MAX
                + ", " + lifted + " bans lifted; camp_takeback)");
        if (adris.altoclef.util.helpers.SpawnerKeepRules.on()) _rodSpawner = s.immutable();
        // another spawner picked since the drop gives way: the pick takes the one the rods come from first
        if (_foundBlazeSpawner != null && !_foundBlazeSpawner.equals(s)) {
            _foundBlazeSpawner = null;
            _campWalkFor = null;
            _campSpotFor = null;
            _campSpot = null;
        }
    }

    private static boolean fireproofDoorGiveUpOn() {
        return adris.altoclef.util.helpers.Tuning.get("fireproof_door_giveup", 0) > 0;
    }

    private final adris.altoclef.util.helpers.CampWholeWay _campWholeWay = new adris.altoclef.util.helpers.CampWholeWay();

    // (camp_whole_way) the walk gets on along a path that ends at the camp: a way round, whose clocks stand still a while
    private boolean campWholeWay(AltoClef mod, BlockPos camp, long now, long gap) {
        if (!adris.altoclef.util.helpers.CampWholeWay.on()) return false;
        var current = mod.getClientBaritone().getPathingBehavior().getCurrent();
        if (current == null) return _campWholeWay.hold(camp, null, false, 0, now, gap);
        var dest = current.getPath().getDest();
        var goal = current.getPath().getGoal();
        boolean whole = goal != null && goal.isInGoal(dest.x, dest.y, dest.z) && goal.isInGoal(camp.getX(), camp.getY(), camp.getZ());
        boolean held = _campWholeWay.hold(camp, current.getPath(), whole, current.getPosition(), now, gap);
        if (held && _campWholeWay.say()) {
            Debug.logInternal("blaze camp: a whole way round to the camp at " + camp.toShortString() + ", cell " + current.getPosition() + " of "
                    + current.getPath().length() + ": the walk's give-ups wait (camp_whole_way)");
        }
        return held;
    }

    // the walk's clocks and best distance at this tick. walk: a tick of the walk itself, whose own clock (the corner give-up,
    // the near walk) moves too; else a chase's tick (camp_left), which moves only the give-up's clock. a camp reached and LEFT
    // behind starts its best again from here (CampStallRules.leftAgain)
    private void campClock(AltoClef mod, BlockPos camp, boolean walk) {
        long now = mod.getWorld().getGameTime();
        long step = walk ? adris.altoclef.util.helpers.RouteRules.exitTicks(_campWalkAt, now) : 0;
        long stepAll = adris.altoclef.util.helpers.CampStallRules.clockTicks(adris.altoclef.util.helpers.CampStallRules.gapsOn(), _campWalkAt, now);
        if (walk && campWholeWay(mod, camp, now, _campWalkAt < 0 ? 0 : now - _campWalkAt)) {
            step = 0;
            stepAll = 0;
        }
        // (camp_stall_shelter) the ghast shelter's ticks since the last look come off
        long sheltered = mod.getGhastShelterChain() == null ? 0 : mod.getGhastShelterChain().heldTicks();
        long off = adris.altoclef.util.helpers.CampStallRules.shelterOff(adris.altoclef.util.helpers.CampStallRules.shelterOn(), stepAll,
                sheltered - _campShelterSeen, _campShelterUsed);
        _campShelterSeen = sheltered;
        _campShelterUsed += off;
        stepAll -= off;
        _campWalkAt = now;
        int rods = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);
        boolean rodGained = _campWalkRods >= 0 && rods > _campWalkRods;
        _campWalkRods = rods;
        double d = mod.getPlayer().position().distanceTo(Vec3.atCenterOf(camp));
        if (_foundBlazeSpawner != null) {
            BlockPos feet = mod.getPlayer().blockPosition();
            if (!_foundBlazeSpawner.equals(_campWalkedFor)) {
                _campWalkedFor = _foundBlazeSpawner.immutable();
                _campWalked.clear();
                _campNearestAt = null;
            }
            if (adris.altoclef.util.helpers.CampSide.keep(_campWalked, feet.getX(), feet.getZ())) {
                _campWalked.add(new adris.altoclef.util.helpers.CampSide.Spot(feet.getX(), feet.getZ()));
            }
            if (_campNearestAt == null || feet.distSqr(camp) < _campNearestAt.distSqr(camp)) _campNearestAt = feet.immutable();
        }
        if (adris.altoclef.util.helpers.CampStallRules.leftAgain(adris.altoclef.util.helpers.CampStallRules.leftOn(), _campWalkBest, d)) {
            Debug.logInternal("blaze camp: the camp at " + camp.toShortString() + " was reached, now " + Math.round(d)
                    + " blocks off: its walk's best starts again from here (camp_left, " + (walk ? "walk" : "chase") + ")");
            _campWalkBest = d;
            _campWalkStall = 0;
            _campWalkStallAll = 0;
            _campWalkStallRods = 0;
        } else if (adris.altoclef.util.helpers.RouteRules.campCloser(_campWalkBest, d)) {
            _campWalkBest = d;
            _campWholeWay.closer();
            _campShelterUsed = 0;
            _campWalkStall = 0;
            _campWalkStallAll = 0;
            _campWalkStallRods = 0;
        } else {
            _campWalkStall += step;
            _campWalkStallAll = rodGained ? 0 : _campWalkStallAll + stepAll;
            _campWalkStallRods = rodGained ? 0 : adris.altoclef.util.helpers.CampStallRules.rodsClock(_campWalkStallRods, stepAll, campProgressAt(), now);
        }
        if (_foundBlazeSpawner != null && _campWalkBest != null && _campWalkBest <= adris.altoclef.util.helpers.CampStallRules.NEAR) {
            _campReached.add(_foundBlazeSpawner.immutable());
        }
    }

    // (camp_stall) the give-up: no closer for STALL_S while beyond NEAR, the spawner dropped (for the run when near enough or
    // dropped so before) and the search for another. by: the walk or a chase (camp_left), for the log
    private boolean campStallDrop(AltoClef mod, BlockPos camp, String by) {
        if (_foundBlazeSpawner == null) return false;
        boolean on = adris.altoclef.util.helpers.CampStallRules.on();
        boolean plain = adris.altoclef.util.helpers.CampStallRules.giveUp(on, _campWalkStallAll, _campWalkBest);
        // (camp_stall_rods) the clock held after a rod or a kill near the spawner, never ahead of the plain one
        boolean gives = adris.altoclef.util.helpers.CampStallRules.rodsOn() ? adris.altoclef.util.helpers.CampStallRules.giveUp(on, _campWalkStallRods, _campWalkBest) : plain;
        if (!plain) _campRodsKeptSaid = false;
        if (plain && !gives && !_campRodsKeptSaid) {
            _campRodsKeptSaid = true;
            long ago = Math.max(0, mod.getWorld().getGameTime() - campProgressAt()) / 20;
            Debug.logInternal("blaze camp: the walk to the camp at " + camp.toShortString() + " came no closer than " + Math.round(_campWalkBest)
                    + " blocks in " + Math.round(adris.altoclef.util.helpers.CampStallRules.STALL_S) + " s (" + by + "), the spawner at "
                    + _foundBlazeSpawner.toShortString() + " kept: the last rod, or a blaze killed within "
                    + Math.round(adris.altoclef.util.helpers.CampStallRules.PROGRESS_REACH) + " of it, " + ago + " s ago; the give-up waits for "
                    + Math.round(adris.altoclef.util.helpers.CampStallRules.STALL_S) + " s with neither (camp_stall_rods)");
        }
        if (!gives) return false;
        BlockPos spawner = _foundBlazeSpawner.immutable();
        boolean forRun = adris.altoclef.util.helpers.CampStallRules.forRun(_campWalkBest, _campFarDropped.contains(spawner));
        Debug.logInternal("blaze camp: the walk to the camp at " + camp.toShortString() + (_campFireproof ? " (fire-proof)" : "") + " came no closer than "
                + Math.round(_campWalkBest) + " blocks in " + Math.round(adris.altoclef.util.helpers.CampStallRules.STALL_S)
                + " s, the spawner at " + spawner.toShortString() + (forRun ? " dropped for the run" : " dropped for a while, kept for later")
                + " (camp_stall, " + by + ")");
        campDrop(mod, spawner, forRun, "camp_stall");
        return true;
    }

    // a camp's spawner given up (camp_stall, camp_route_level): the walk and the camp forgotten, the spawner banned for the run
    // (forRun) or kept for later, and the search for another. why: the rule's name, for the sweep's log
    private void campDrop(AltoClef mod, BlockPos spawner, boolean forRun, String why) {
        _campWalkFor = null;
        _campHigh = false;
        _campCeiling = false;
        adris.altoclef.util.helpers.CampRouteLevel.clear();
        adris.altoclef.util.helpers.CampCeiling.clear();
        _campLureWatch.reset();
        _lure = null;
        _fight.corner(null);
        _campSpotFor = null;
        _campSpot = null;
        if (forRun) {
            mod.getBans().ban(adris.altoclef.trackers.Bans.Key.block(WorldHelper.getCurrentDimension(), spawner.getX(), spawner.getY(), spawner.getZ()),
                    "no way to its blaze camp", adris.altoclef.trackers.Bans.RUN);
            // (camp_takeback) watched from here: a rod or a blaze kill near it takes it back
            _campRunDropped.add(spawner);
            _lastQuiet = 0;
            if (why.equals("camp_walk_hold") || why.equals("camp_takeback_side")) _campWayJudged.add(spawner.immutable());
            int bag = BlazePillboxTask.blocksInBag(mod);
            if (adris.altoclef.util.helpers.CampStallRules.shortDrop(bag)) {
                _campShortDropped.add(spawner.immutable());
            } else {
                _campShortDropped.remove(spawner);
            }
            // (camp_takeback_side) where the dropped walk stood, and where it came nearest
            BlockPos at = mod.getPlayer().blockPosition();
            if (spawner.equals(_campWalkedFor)) _campDroppedWalked.addAll(_campWalked);
            if (adris.altoclef.util.helpers.CampSide.keep(_campDroppedWalked, at.getX(), at.getZ())) {
                _campDroppedWalked.add(new adris.altoclef.util.helpers.CampSide.Spot(at.getX(), at.getZ()));
            }
            _campOldTip.put(spawner.immutable(), spawner.equals(_campWalkedFor) && _campNearestAt != null ? _campNearestAt : at.immutable());
            _campWalkedFor = null;
            if (spawner.equals(_rodSpawner)) _rodSpawner = null;
            // (fortress_sweep) the sweep hears it: the fortress round this spawner is given up there too, so the sweep walks on to
            // its next cell rather than handing the same fortress back to the old search, which walked back to it
            ObtainSweep.fortressDropped(mod, spawner, why);
        } else {
            _campFarDropped.add(spawner);
        }
        dropSpawner(mod);
    }

    // (Tuning camp_walk_hold) the spawner the hold's clocks run for, and since when it is held
    private BlockPos _holdFor;
    private long _holdForAt;

    // (Tuning camp_walk_hold) the hold's tick: a spawner held and its camp not reached yet, the potion's ticks left, a blaze in a
    // bite. as it begins the walk's clocks start again, so the minutes of the chase are not booked on the walk (camp_stall_gaps).
    // the walk need not have begun: a spawner taken back in a chase had none, and no clock ran (23 Dec 2026). busy: a box or a brew
    // is going up. true: the spawner dropped
    private boolean campWalkHold(AltoClef mod, boolean busy) {
        long now = mod.getWorld().getGameTime();
        if (_foundBlazeSpawner == null) {
            _holdFor = null;
        } else if (!_foundBlazeSpawner.equals(_holdFor)) {
            _holdFor = _foundBlazeSpawner.immutable();
            _holdForAt = now;
            adris.altoclef.util.helpers.CampWalkHold.restart(now);
        }
        BlockPos camp = _foundBlazeSpawner == null ? null : _campSpot != null ? _campSpot : _foundBlazeSpawner.above();
        boolean walks = camp != null
                && !campHere(mod, camp, _campSpot != null ? (_pillbox != null && _pillboxCornered ? PILLBOX_RADIUS : CAMP_SPOT_RADIUS) : CAMP_RADIUS);
        boolean begun = _campWalkTick >= _holdForAt;
        net.minecraft.world.effect.MobEffectInstance potion = adris.altoclef.util.helpers.FireRes.has(mod.getPlayer())
                ? mod.getPlayer().getEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE) : null;
        int left = potion == null ? 0 : potion.isInfiniteDuration() ? Integer.MAX_VALUE : potion.getDuration();
        boolean held = adris.altoclef.util.helpers.CampWalkHold.holds(), bite = blazeInBite(mod);
        if (!held && _blazeKillNearAt >= 0 && now - _blazeKillNearAt <= 1) adris.altoclef.util.helpers.CampWalkHold.restart(now);
        if (adris.altoclef.util.helpers.CampWalkHold.tick(now, mod.getItemStorage().getItemCount(Items.BLAZE_ROD), walks, left, bite)) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "rods: hold starts: no path to blaze after blaze and no rod for 60 s, the camp at %s"
                    + " %.1f off, %s: the blazes past a bite are let go, the walk goes on (camp_walk_hold)", camp.toShortString(),
                    mod.getPlayer().position().distanceTo(Vec3.atCenterOf(camp)), begun ? "its walk under way" : "its walk not begun"));
            _campWalkBest = null;
            _campWalkStall = 0;
            _campWalkStallAll = 0;
            _campWalkStallRods = 0;
            _campWalkAt = -1;
        } else if (held && !adris.altoclef.util.helpers.CampWalkHold.holds()) {
            Debug.logInternal("rods: hold over: " + (!walks ? "at the camp, or no spawner held any more" : bite ? "a blaze in a bite"
                    : left < 200 ? "the potion runs out" : "a rod") + " (camp_walk_hold)");
        }
        if (!walks) return false;
        boolean inHold = adris.altoclef.util.helpers.CampWalkHold.holds();
        if (adris.altoclef.util.helpers.CampWalkHold.noWalk(now, begun, _campWalkTick >= 0 && now - _campWalkTick <= 20, busy)) {
            BlockPos spawner = _foundBlazeSpawner.immutable();
            Debug.logInternal(String.format(java.util.Locale.ROOT, "rods: %s: no walk to the camp at %s in 120 s, %.1f off: the spawner at %s"
                    + " dropped for the run (camp_walk_hold)", inHold ? "hold over" : "a chase in vain with no hold", camp.toShortString(),
                    mod.getPlayer().position().distanceTo(Vec3.atCenterOf(camp)), spawner.toShortString()));
            campDrop(mod, spawner, true, "camp_walk_hold");
            return true;
        }
        return false;
    }

    // (blaze_above_hold) a live blaze within a bite of the buddy: the fight is reaching blazes, no hand-back
    private static boolean blazeInBite(AltoClef mod) {
        try {
            for (Blaze blaze : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (blaze.isAlive() && mod.getPlayer().distanceTo(blaze) <= BlazeFight.BITE_RANGE) return true;
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // the tracker rebuilds on another thread sometimes, asked again next tick
        }
        return false;
    }

    // (Tuning camp_left) a chase's tick far from the camp: the walk's give-up clock and check run, so a camp left behind for
    // chases with no way is given up too (look 244: the walk ticked three times in four minutes). true: the spawner dropped
    private boolean campChaseStall(AltoClef mod) {
        if (_campWalkFor == null || _foundBlazeSpawner == null || _fight.mode() != BlazeFightRules.Mode.KILL) return false;
        // (camp_level_first: the walk down to the spawner's level, asked or under way, has a cap of its own; the camp's clock
        // waits for its end)
        if (_levelFor != null) return false;
        // (only the walk to this spawner's camp as it stands: a walk left from an earlier spawner or camp would give the new one up)
        BlockPos camp = _campSpot != null ? _campSpot : _foundBlazeSpawner.above();
        if (!camp.equals(_campWalkFor)) return false;
        double d = mod.getPlayer().position().distanceTo(Vec3.atCenterOf(_campWalkFor));
        if (!adris.altoclef.util.helpers.CampStallRules.chaseCounts(adris.altoclef.util.helpers.CampStallRules.leftOn(), _campWalkBest != null, d)) return false;
        campClock(mod, _campWalkFor, false);
        return campStallDrop(mod, _campWalkFor, "chase");
    }

    // (Tuning camp_route_level, CampRouteLevel) the survival chain's sea-stuck walk back started again from about the same
    // stand (SeaStuckRepeat): when the camp walk is under way and far above its camp (_campHigh), the searches found no level
    // route even with the high sea dear, so the spawner is dropped as camp_stall drops one, at once rather than after two
    // loops of CampStallRules.STALL_S. true when it was
    public boolean routeLevelDrop(AltoClef mod, BlockPos feet) {
        BlockPos spawner = _foundBlazeSpawner;
        BlockPos camp = _campWalkFor;
        if (spawner == null || camp == null) return false;
        long now = mod.getWorld().getGameTime();
        boolean walking = _campWalkTick >= 0 && now >= _campWalkTick && now - _campWalkTick <= adris.altoclef.util.helpers.CampLevelFirst.WALK_RECENT;
        if (!adris.altoclef.util.helpers.CampRouteLevel.dropOnRepeat(adris.altoclef.util.helpers.CampRouteLevel.on(), walking, _campHigh)) {
            return false;
        }
        spawner = spawner.immutable();
        double best = _campWalkBest != null ? _campWalkBest : mod.getPlayer().position().distanceTo(Vec3.atCenterOf(camp));
        boolean forRun = adris.altoclef.util.helpers.CampStallRules.forRun(best, _campFarDropped.contains(spawner));
        Debug.logInternal("camp walk: no level route to the spawner at " + spawner.getX() + " " + spawner.getY() + " " + spawner.getZ()
                + ", dropped at the first sea_stuck repeat at " + feet.toShortString() + " (" + (feet.getY() - spawner.getY()) + " above it), "
                + (forRun ? "for the run" : "for a while, kept for later") + " (camp_route_level)");
        campDrop(mod, spawner, forRun, "camp_route_level");
        return true;
    }

    // (Tuning camp_sea_drop, CampSeaDrop) the survival chain's sea stuck, the first one: when the camp walk is under way its
    // spawner is dropped as camp_stall drops one, at once rather than after a second try and CampStallRules.STALL_S; the walk
    // back to firm ground goes on. true when it was
    public boolean seaStuckDrop(AltoClef mod, BlockPos feet) {
        BlockPos spawner = _foundBlazeSpawner;
        BlockPos camp = _campWalkFor;
        if (spawner == null || camp == null) return false;
        long now = mod.getWorld().getGameTime();
        boolean walking = _campWalkTick >= 0 && now >= _campWalkTick && now - _campWalkTick <= adris.altoclef.util.helpers.CampLevelFirst.WALK_RECENT;
        if (!adris.altoclef.util.helpers.CampSeaDrop.drop(adris.altoclef.util.helpers.CampSeaDrop.on(), walking)) {
            return false;
        }
        spawner = spawner.immutable();
        double best = _campWalkBest != null ? _campWalkBest : mod.getPlayer().position().distanceTo(Vec3.atCenterOf(camp));
        boolean forRun = adris.altoclef.util.helpers.CampStallRules.forRun(best, _campFarDropped.contains(spawner));
        Debug.logInternal("camp walk: sea stuck at " + feet.toShortString() + " on the walk to the spawner at " + spawner.getX() + " "
                + spawner.getY() + " " + spawner.getZ() + " (" + Math.round(best) + " blocks at the closest), dropped "
                + (forRun ? "for the run" : "for a while, kept for later") + " (camp_sea_drop)");
        campDrop(mod, spawner, forRun, "camp_sea_drop");
        return true;
    }

    // (Tuning camp_refill) the survival chain's sea stuck on the walk to a camp: blocks for the bridge may be what it is short of
    public void campRefillAsk(AltoClef mod, BlockPos feet) {
        long now = mod.getWorld().getGameTime();
        if (_campWalkFor != null && _campWalkTick >= 0 && now - _campWalkTick <= adris.altoclef.util.helpers.CampLevelFirst.WALK_RECENT) _campRefill.stuck(feet);
    }

    // (Tuning camp_level_first, CampLevelFirst) the survival chain's sea-stuck walk back started again from about the same
    // stand (SeaStuckRepeat): when the camp walk is under way and its camp lies CampLevelFirst.DROP or more below the feet,
    // the walk goes down to the spawner's level first, its sub-goal picked at the walk's next tick, from the firm ground the
    // walk back took the buddy to. once a spawner. true when it will
    public boolean levelFirstAsk(AltoClef mod, BlockPos feet) {
        BlockPos spawner = _foundBlazeSpawner;
        BlockPos camp = _campWalkFor;
        if (spawner == null || camp == null) return false;
        long now = mod.getWorld().getGameTime();
        boolean walking = _campWalkTick >= 0 && now >= _campWalkTick && now - _campWalkTick <= adris.altoclef.util.helpers.CampLevelFirst.WALK_RECENT;
        boolean had = _levelFor != null || _levelHad.contains(spawner);
        if (!adris.altoclef.util.helpers.CampLevelFirst.trigger(adris.altoclef.util.helpers.CampLevelFirst.on(), walking, had, feet.getY(), camp.getY())) {
            return false;
        }
        _levelFor = spawner.immutable();
        _levelGoal = null;
        return true;
    }

    // (camp_level_first) the walk to the sub-goal at the spawner's level, null when there is none (none asked, none found,
    // reached or given up: the camp walk goes on). reached, the camp walk starts its best and clocks again from there; given up
    // after CampStallRules.STALL_S with no step nearer, the camp walk's clocks go on where they stood and camp_stall acts
    private Task levelFirstWalk(AltoClef mod) {
        if (_levelFor == null) return null;
        BlockPos feet = mod.getPlayer().blockPosition();
        long now = mod.getWorld().getGameTime();
        if (!adris.altoclef.util.helpers.CampLevelFirst.on() || !_levelFor.equals(_foundBlazeSpawner)) {
            if (_levelGoal != null) {
                Debug.logInternal("camp: level first: ended at " + feet.toShortString() + ", the spawner at " + _levelFor.toShortString()
                        + " no longer the one walked to (camp_level_first)");
            }
            levelFirstEnd();
            return null;
        }
        BlockPos spawner = _levelFor;
        if (_levelGoal == null) {
            baritone.utils.BlockStateInterface bsi = new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true);
            Cells cells = CliffAvoidance.of(bsi);
            _levelGoal = adris.altoclef.util.helpers.CampLevelFirst.pick(cells,
                    (x, y, z) -> bsi.isLoaded(x, z) && CliffAvoidance.onFortressBricks(bsi.get0(x, y, z)),
                    spawner.getX(), spawner.getY(), spawner.getZ(), feet.getX(), feet.getY(), feet.getZ());
            if (_levelGoal == null) {
                Debug.logInternal("camp: level first: none, no fortress floor and no firm ground known at the level of the spawner at "
                        + spawner.toShortString() + " (" + (feet.getY() - spawner.getY()) + " below) near " + feet.toShortString()
                        + ", the camp walk goes on (camp_level_first)");
                levelFirstEnd();
                return null;
            }
            _levelClock.start();
            _levelSince = now;
            BlockPos goal = new BlockPos(_levelGoal.x(), _levelGoal.y(), _levelGoal.z());
            Debug.logInternal("camp: level first: from " + feet.toShortString() + " down to " + (_levelGoal.deck() ? "the fortress floor" : "firm ground")
                    + " at " + goal.toShortString() + " (" + Math.round(Math.sqrt(feet.distSqr(goal))) + " blocks), the spawner at "
                    + spawner.toShortString() + " " + (feet.getY() - spawner.getY()) + " below (camp_level_first)");
        }
        BlockPos goal = new BlockPos(_levelGoal.x(), _levelGoal.y(), _levelGoal.z());
        long took = Math.max(0, now - _levelSince) / 20;
        if (adris.altoclef.util.helpers.CampLevelFirst.reached(feet.getX(), feet.getY(), feet.getZ(), _levelGoal)) {
            Debug.logInternal("camp: level first: reached " + (_levelGoal.deck() ? "the fortress floor" : "firm ground") + " at "
                    + feet.toShortString() + " after " + took + " s, the camp walk goes on from here (camp_level_first)");
            levelFirstEnd();
            // (the camp walk's best was the tip above: it starts again from the spawner's level)
            _campWalkBest = null;
            _campWalkStall = 0;
            _campWalkStallAll = 0;
            _campWalkStallRods = 0;
            _campWalkAt = -1;
            _campWalkNear = false;
            return null;
        }
        double d = mod.getPlayer().position().distanceTo(Vec3.atBottomCenterOf(goal));
        if (_levelClock.tick(adris.altoclef.util.helpers.CampStallRules.gapsOn(), now, d)) {
            Debug.logInternal("camp: level first: given up at " + feet.toShortString() + " after " + took + " s, no step nearer "
                    + (_levelGoal.deck() ? "the fortress floor" : "firm ground") + " at " + goal.toShortString() + " than "
                    + Math.round(_levelClock.best()) + " blocks in " + Math.round(adris.altoclef.util.helpers.CampStallRules.STALL_S)
                    + " s; the camp walk to the spawner at " + spawner.toShortString() + " as before (camp_level_first)");
            levelFirstEnd();
            return null;
        }
        setDebugState("Going to blaze spawner: down to its level first");
        return new GetToBlockTask(goal, false);
    }

    // (camp_level_first) the sub-goal over: its spawner had its turn
    private void levelFirstEnd() {
        if (_levelFor != null) _levelHad.add(_levelFor);
        _levelFor = null;
        _levelGoal = null;
    }

    // (Tuning camp_route_level, CampRouteLevel) a tick of the camp walk: once the feet stand CampRouteLevel.DROP or more
    // above the spawner, sea nodes more than CampRouteLevel.ABOVE above it are dear for this walk's searches, said once a
    // walk. the holder is set again at each tick and lapses by itself when the walk stops ticking (another chain, another
    // branch of this task); a drop and the task's stop clear it
    private void campRouteLevel(AltoClef mod) {
        if (_foundBlazeSpawner == null || !adris.altoclef.util.helpers.CampRouteLevel.on()) return;
        int campY = _foundBlazeSpawner.getY();
        int dearAbove = adris.altoclef.util.helpers.CampRouteLevel.dearAbove(campY);
        if (!_campHigh) {
            BlockPos feet = mod.getPlayer().blockPosition();
            if (!adris.altoclef.util.helpers.CampRouteLevel.high(true, feet.getY(), campY)) return;
            _campHigh = true;
            Debug.logInternal("camp walk: sea nodes above y " + dearAbove + " dear, the feet at " + feet.toShortString() + " "
                    + (feet.getY() - campY) + " above the spawner at " + _foundBlazeSpawner.toShortString() + " (camp_route_level)");
        }
        adris.altoclef.util.helpers.CampRouteLevel.walking(dearAbove, mod.getWorld().getGameTime());
    }

    // (Tuning camp_ceiling, CampCeiling) a walk to a new camp begins: where the feet stand against the spawner's level, logged
    // with the switch off too, and whether the ceiling holds for this walk
    private void campCeilingBegin(AltoClef mod) {
        _campCeiling = false;
        adris.altoclef.util.helpers.CampCeiling.clear();
        if (_foundBlazeSpawner == null) return;
        BlockPos feet = mod.getPlayer().blockPosition();
        int campY = _foundBlazeSpawner.getY();
        _campStartY = feet.getY();
        boolean on = adris.altoclef.util.helpers.CampCeiling.on();
        _campCeiling = adris.altoclef.util.helpers.CampCeiling.applies(on, _campStartY, campY);
        Debug.logInternal("camp walk begins at " + feet.toShortString() + ", " + (_campStartY - campY) + " from the spawner's level at "
                + _foundBlazeSpawner.toShortString() + (_campCeiling ? ", nodes above y " + adris.altoclef.util.helpers.CampCeiling.ceiling(campY)
                + " dear" : on ? ", no ceiling (begun more than " + adris.altoclef.util.helpers.CampCeiling.START_NEAR + " above its level)" : "")
                + " (camp_ceiling" + (on ? "" : " off") + ")");
    }

    private Task campWalk(AltoClef mod, BlockPos camp) {
        if (!camp.equals(_campWalkFor)) {
            _campWalkFor = camp;
            _campWalkBest = null;
            _campWalkStall = 0;
            _campWalkStallAll = 0;
            _campWalkStallRods = 0;
            _campWalkRods = -1;
            _campWalkAt = -1;
            _campWalkNear = false;
            _campHigh = false;
            campCeilingBegin(mod);
        }
        _campWalkTick = mod.getWorld().getGameTime();
        // (Tuning camp_refill) back for blocks before the bridge ends in the air; the walk's clocks wait meanwhile
        if (adris.altoclef.util.helpers.CampRefill.on() && _foundBlazeSpawner != null) {
            boolean was = _campRefill.busy();
            Task refill = _campRefill.step(mod, _foundBlazeSpawner, camp);
            if (_campRefill.takeDry()) {
                BlockPos spawner = _foundBlazeSpawner.immutable();
                double best = _campWalkBest != null ? _campWalkBest : mod.getPlayer().position().distanceTo(Vec3.atCenterOf(camp));
                campDrop(mod, spawner, adris.altoclef.util.helpers.CampStallRules.forRun(best, _campFarDropped.contains(spawner)), "camp_refill");
                return null;
            }
            if (refill != null) {
                _campWalkAt = -1;
                setDebugState("Back for blocks before the bridge goes on");
                return refill;
            }
            if (was) {
                _campWalkBest = null;
                _campWalkStall = 0;
                _campWalkStallAll = 0;
                _campWalkStallRods = 0;
            }
        }
        campRouteLevel(mod);
        if (_campCeiling && _foundBlazeSpawner != null) {
            adris.altoclef.util.helpers.CampCeiling.walking(adris.altoclef.util.helpers.CampCeiling.ceiling(_foundBlazeSpawner.getY()),
                    mod.getWorld().getGameTime());
        }
        // (Tuning camp_level_first) down to the spawner's level first; the camp walk's clocks and give-ups wait meanwhile
        Task level = levelFirstWalk(mod);
        if (level != null) return level;
        campClock(mod, camp, true);
        // (Tuning camp_corner_giveup, a fix of 12 Nov 2026, on by default: a corner picked as the camp, with no potion on, that the
        // walk comes no closer to in CAMP_CORNER_S is dropped and shut out, and the camp picked again without it (another
        // corner, else by the spawner). the walk had no end of its own there: 209 searches in 14 minutes to a corner 3 off the
        // spawner behind a wall, the partial path ending at the same block each time, until the stall ended the run, look 65)
        if (camp.equals(_campSpot) && !_campFireproof && _rushStands == null && !(_pillbox != null && _pillboxCornered && camp.equals(_pillbox.cell()))
                && adris.altoclef.util.helpers.Tuning.get("camp_corner_giveup", 0) > 0 && _campWalkStall >= Math.round(CAMP_CORNER_S * 20)) {
            Debug.logInternal("blaze camp: the walk to the corner at " + camp.toShortString() + " came no closer than " + Math.round(_campWalkBest)
                    + " blocks in " + Math.round(CAMP_CORNER_S) + " s, the corner shut out and the camp picked again without it");
            _campWalkFor = null;
            _campLureWatch.reset();
            _shutOut.add(camp);
            _fight.campShutOut(camp);
            notePillboxSpot();
            _lure = null;
            _fight.corner(null);
            _campSpotFor = null;
            _campSpot = null;
            return null;
        }
        // (Tuning fireproof_door_giveup, a fix of 25 Nov 2026, on) the fire-proof camp at the pillbox's open side, a walk that
        // comes no closer in CAMP_CORNER_S: the side is shut out and the camp picked again, by the spawner. camp_stall below
        // waits for a best beyond 8 blocks, and campNear only walks to the spawner's top: a door 4 blocks off with no floor
        // took 171 searches in 18 minutes and the three brewed potions for no blaze (heel-252-mc1 run 11)
        if (camp.equals(_campSpot) && _campFireproof && fireproofDoorGiveUpOn() && _campWalkStall >= Math.round(CAMP_CORNER_S * 20)) {
            Debug.logInternal("blaze camp: the walk to the fire-proof camp at " + camp.toShortString() + " came no closer than "
                    + Math.round(_campWalkBest) + " blocks in " + Math.round(CAMP_CORNER_S) + " s, that side shut out and the camp picked again (fireproof_door_giveup)");
            _campWalkFor = null;
            _campLureWatch.reset();
            _shutOut.add(camp);
            _lure = null;
            _fight.corner(null);
            _campSpotFor = null;
            _campSpot = null;
            return null;
        }
        // (Tuning camp_stall, a fix of 23 Nov 2026, on; CampStallRules) every camp's walk, the fire-proof one too: no closer for
        // STALL_S while still beyond NEAR, the spawner dropped for the run and the search for another (look 235: 20 minutes on a
        // ridge's tip across a lava-sea gap from the fire-proof camp, which neither give-up here covered)
        if (campOldTipDrop(mod, camp) || campStallDrop(mod, camp, "walk")) return null;
        // (Tuning camp_walk_hold) and with the blazes let go no closer either: dropped within NEAR too, which camp_stall leaves
        double toCamp = mod.getPlayer().position().distanceTo(Vec3.atCenterOf(camp));
        if (_foundBlazeSpawner != null && adris.altoclef.util.helpers.CampWalkHold.walked(mod.getWorld().getGameTime(), toCamp)) {
            BlockPos spawner = _foundBlazeSpawner.immutable();
            Debug.logInternal(String.format(java.util.Locale.ROOT, "rods: hold over: the walk no step closer to the camp at %s in 90 s, %.1f off:"
                    + " the spawner at %s dropped for the run (camp_walk_hold)", camp.toShortString(), toCamp, spawner.toShortString()));
            campDrop(mod, spawner, true, "camp_walk_hold");
            return null;
        }
        if (!_campWalkNear && _campSpot == null && adris.altoclef.util.helpers.RouteRules.campNear(adris.altoclef.util.helpers.RouteRules.campNearOn(), _campWalkStall)) {
            _campWalkNear = true;
            Debug.logInternal("blaze camp: the walk onto the spawner's top at " + camp.toShortString() + " came no closer than "
                    + Math.round(_campWalkBest) + " blocks in " + Math.round(adris.altoclef.util.helpers.RouteRules.CAMP_NEAR_S) + " s, a walk to within "
                    + (int) CAMP_RADIUS + " of it");
        }
        return _campWalkNear ? new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(camp, (int) CAMP_RADIUS) : new GetToBlockTask(camp, false);
    }

    // (Tuning route_brew_first) whether the brew comes before the hiding place and the chase this tick: the route's brew not
    // begun nor given up, the trade not the fire for every rod, fire resistance on, two rods and the brew's kit in the bag
    // (RouteRules.brewFirst), a spawner known and the errand over. said once a run
    private boolean _brewFirstSaid;

    private boolean brewFirstDue(AltoClef mod) {
        if (!adris.altoclef.util.helpers.RouteRules.brewFirstOn() || _brewSince >= 0 || _brewGaveUp || _healBox != null
                || _foundBlazeSpawner == null || _errandOn || WorldHelper.getTicks() < _brewWaitUntil || tradeFireDone(mod)) return false;
        int water = PotionHelper.count(mod, Potions.WATER);
        boolean bases = water + PotionHelper.count(mod, Potions.AWKWARD) > 0 && BrewFireResistanceTask.fireRes(mod) < BrewRules.BATCH;
        boolean wart = water == 0 || mod.getItemStorage().hasItem(Items.NETHER_WART);
        boolean cream = adris.altoclef.util.helpers.SlimeCream.have(mod);
        int rodsWanted = (mod.getItemStorage().hasItem(Items.BREWING_STAND) ? 0 : 1) + (mod.getItemStorage().hasItem(Items.BLAZE_POWDER) ? 0 : 1);
        int rods = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);
        boolean due = adris.altoclef.util.helpers.RouteRules.brewFirst(adris.altoclef.util.helpers.FireRes.has(mod.getPlayer()), wart, cream,
                rods, rodsWanted, bases);
        if (due && !_brewFirstSaid) {
            _brewFirstSaid = true;
            Debug.logInternal("brew: first, " + rods + " rods under the potion: only a blaze that bites is fought and no hiding place taken till the brew begins");
        }
        return due;
    }

    // (Tuning route_exit_first) whether the exit comes first this tick: an order of rods of its own with its count in the bag,
    // in the nether, the exit not given up
    private boolean exitFirstDue(AltoClef mod) {
        return _bareOrder && adris.altoclef.util.helpers.RouteRules.exitOn() && adris.altoclef.util.helpers.RouteRules.exitFirstOn()
                && !adris.altoclef.util.helpers.RouteRules.exitGaveUp() && WorldHelper.getCurrentDimension() == Dimension.NETHER
                && super.isFinished(mod);
    }

    // (Tuning route_exit_first) the exit before the camp and the fight: a kept fire resistance goes down for the walk with a
    // blaze near (RouteRules.exitDrinks), a blaze in a blow's reach is fought (exitDefends), else the exit's step. null when
    // the exit gave up this tick
    private Task exitFirst(AltoClef mod) {
        var me = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        Blaze near = null;
        double nd = Double.POSITIVE_INFINITY;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (!b.isAlive()) continue;
                double d = b.distanceTo(me);
                if (d < nd) {
                    nd = d;
                    near = b;
                }
            }
        } catch (java.util.ConcurrentModificationException e) {
            near = null;
            nd = _fight.nearestBlaze();
        }
        boolean underIt = adris.altoclef.util.helpers.FireRes.has(me);
        boolean potion = FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.DRINK) > 0;
        if (adris.altoclef.util.helpers.RouteRules.exitDrinks(nd, potion, underIt)) {
            if (!_exitDrinkSaid) {
                _exitDrinkSaid = true;
                Debug.logInternal("exit: a kept potion goes down for the walk out, a blaze " + Math.round(nd) + " blocks off");
            }
            adris.altoclef.util.helpers.FireRes.ask(now);
        }
        if (near != null && adris.altoclef.util.helpers.RouteRules.exitDefends(nd) && mod.getEntityTracker().isEntityReachable(near)) {
            if (_exitDefend == null || _exitDefendFor != near) {
                _exitDefendFor = near;
                _exitDefend = new adris.altoclef.tasks.entity.KillEntityTask(near);
            }
            setDebugState("Out of the nether: the blaze in reach first");
            return _exitDefend;
        }
        _exitDefend = null;
        _exitDefendFor = null;
        return exitStep(mod);
    }

    // the cells a brew box may not take: the fight's pillbox, its blocks and its cells
    private java.util.Set<BlockPos> brewBoxKeepClear() {
        java.util.Set<BlockPos> out = new java.util.HashSet<>();
        if (_pillbox == null) return out;
        out.addAll(_pillbox.blocks());
        for (BlockPos c : new BlockPos[]{_pillbox.cell(), _pillbox.front(), _pillbox.lookout()}) {
            if (c == null) continue;
            out.add(c);
            out.add(c.above());
        }
        return out;
    }

    // (Tuning cream_pickup_any, a fix of 25 Nov 2026, on) a cream drop is picked up in the gold dig and the trade (phases 1-2), while the
    // bag holds no cream nor a slime ball for one and the brew is still to come; within CREAM_TRADE_RANGE while the trade is
    // under way, else creamRange(). the cube a fight killed dropped its cream and the gold dig took the tick within 2 s, twice,
    // and the cream was left (heel-253-mc3 r14); fights killed about 61 cubes in 23 no-cream runs, their cream mostly left
    private boolean _creamDropOn;

    private Task creamDropEarly(AltoClef mod) {
        boolean trading = _frTrade != null && _frTrade.begun() && _frTrade.live();
        double range = trading ? CREAM_TRADE_RANGE : creamRange();
        // (phases 1 and 2 only: from the wart on the brew step picks a cream drop up between fights)
        if (adris.altoclef.util.helpers.Tuning.get("cream_pickup_any", 0) <= 0 || _routePhase >= adris.altoclef.util.helpers.RouteRules.WART
                || _brewDone || tradeFireDone(mod)
                || adris.altoclef.util.helpers.SlimeCream.have(mod) || !dropNear(mod, Items.MAGMA_CREAM, range) || homeHolds()) {
            _creamDropOn = false;
            return null;
        }
        if (!_creamDropOn) {
            _creamDropOn = true;
            Debug.logInternal("route: a magma cream drop within " + Math.round(range) + ", picked up first (cream_pickup_any)");
        }
        setDebugState("Picking up the magma cream on the way");
        return new PickupDroppedItemTask(new ItemTarget(Items.MAGMA_CREAM, 1), true);
    }

    private static boolean dropNear(AltoClef mod, net.minecraft.world.item.Item item, double range) {
        return mod.getEntityTracker().getClosestItemDrop(mod.getPlayer().position(), item)
                .filter(drop -> drop.distanceTo(mod.getPlayer()) <= range).isPresent();
    }

    // one bounded step off a lava rim or ledge to the best neighbour cell, null when we are fine, there or out of budget
    private Task stepInland(AltoClef mod) {
        if (_campStepTicks >= BlazeFightRules.CAMP_STEP_TICKS || mod.getClientBaritone().bsi == null) return null;
        var us = mod.getPlayer();
        BlockPos here = us.blockPosition();
        // (a fresh look at the world: Baritone's bsi is the last path search's copy, and read the room as all solid, so the
        // camp ring had "0 cells to stand on" in a real fortress and the camp stood beside the spawner, 4 Nov 2026)
        Cells cells = CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        if (_campStep == null) {
            int[] s = LavaShore.edgeStep(cells, us.getX(), us.getY(), us.getZ());
            if (s == null) {
                // fine where we are, or nowhere better
                _campStepTicks = BlazeFightRules.CAMP_STEP_TICKS;
                return null;
            }
            _campStep = here.offset(s[0], s.length > 2 ? s[2] : 0, s[1]);
        }
        boolean arrived;
        if (SafeStand.on()) {
            // the step is the first of a walk to a safe cell: in it, the next one, until there is none (there, or nowhere better)
            arrived = false;
            if (here.equals(_campStep)) {
                int[] s = LavaShore.edgeStep(cells, us.getX(), us.getY(), us.getZ());
                if (s == null) arrived = true;
                else _campStep = here.offset(s[0], s[2], s[1]);
            }
        } else {
            // in the block is not off the rim yet, the cell's near half can still be inside the edge radius
            arrived = here.equals(_campStep) && !LavaShore.edgeNear(cells, us.getX(), us.getY(), us.getZ());
        }
        if (!BlazeFightRules.wantsCampStep(true, arrived, _campStepTicks)) {
            _campStepTicks = BlazeFightRules.CAMP_STEP_TICKS;
            return null;
        }
        _campStepTicks++;
        return new GetToBlockTask(_campStep);
    }

    // once per spawner: a cell six to eight out with a line to it, so the blazes come to us in ones and twos
    private void pickCampSpot(AltoClef mod) {
        if (_foundBlazeSpawner.equals(_campSpotFor) || mod.getClientBaritone().bsi == null) return;
        _campSpotFor = _foundBlazeSpawner;
        _campBrewBox = false;
        _campFireproof = campFireproof(mod);
        _campPickedAt = mod.getWorld().getGameTime();
        // (a fresh look at the world: Baritone's bsi is the last path search's copy, and read the room as all solid, so the
        // camp ring had "0 cells to stand on" in a real fortress and the camp stood beside the spawner, 4 Nov 2026)
        Cells cells = CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        var us = mod.getPlayer();
        int sx = _foundBlazeSpawner.getX(), sy = _foundBlazeSpawner.getY(), sz = _foundBlazeSpawner.getZ();
        // (the buddy's fork: a corner first. a camp with a line to the spawner has every blaze of it shooting from where it
        // hovers, and they never come: a blaze that sees us stays put, 4 Nov 2026)
        _fight.corner(null);
        _lure = null;
        notePillboxSpot();
        _pillbox = null;
        _pillboxCornered = false;
        _fight.pillboxPlanned(false);
        _fight.pillboxLookout(null);
        _rushStands = null;
        _rushStand = 0;
        _rushWalkTicks = 0;
        if (BlazeFight.fireproofCamp(us) && FightOpenRules.rushOn()) {
            // (Tuning fireproof_rush: by the spawner, its top first, then beside it, FightOpenRules.stands; a stand not reached in
            // RUSH_WALK_TICKS gives way to the next, rushWalk)
            _rushStands = FightOpenRules.stands(cells, sx, sy, sz);
            _campSpot = rushStandSpot();
            Debug.logInternal("rush: the camp by the spawner " + _foundBlazeSpawner.toShortString() + ", at " + rushStandPos().toShortString()
                    + " (stand 1 of " + _rushStands.size() + ")");
            return;
        }
        if (campFireproof(mod)) {
            // (the buddy's fork: with the potion drunk by the pillbox the brew stood in, the camp is that box's open side,
            // where the blazes flew in and every kill under the potion came. by the spawner the walk aimed at the block on top
            // of it, behind the buddy's own tunnels, and the walk and the chase took turns for eleven minutes, piece2fix-4 run
            // 2. no box before (the rig's potion): by the spawner as before, fpcamp2's camp)
            // (steering 71: the spawner's top first, where they spawn within reach, as fpcamp2's camp; the box's open side, eight
            // off and three down, gave no blaze in reach for minutes, Makena. only a top not reached in FIREPROOF_WALK_TICKS
            // falls back to that side, campStepFireproof. Tuning fireproof_side 1: the open side at once, dbec29a's camp: the
            // two measured as many rods a minute under the potion, each better at other fortresses, 6 Nov 2026 afternoon)
            // (steering 78: the spawner's top first only with Tuning fireproof_top, piece2top-2 rejected it; off, the open side
            // is the camp again, as fireproof_side asks)
            BlockPos side = _fireproofSpot;
            boolean top = adris.altoclef.util.helpers.Tuning.get("fireproof_top", 0) > 0;
            // (Tuning fireproof_door_giveup: an open side the walk gave up on is shut out, campWalk)
            if ((!top || adris.altoclef.util.helpers.Tuning.get("fireproof_side", 0) > 0) && side != null
                    && Math.hypot(side.getX() - sx, side.getZ() - sz) <= FIREPROOF_SPOT_RANGE
                    && !(fireproofDoorGiveUpOn() && _shutOut.contains(side))) {
                _campSpot = side;
                Debug.logInternal("blaze camp: fire-proof, at the pillbox's open side " + side.toShortString() + " (spawner " + _foundBlazeSpawner.toShortString() + ")");
                return;
            }
            _campSpot = null;
            Debug.logInternal("blaze camp: fire-proof, by the spawner (" + _foundBlazeSpawner.toShortString() + ")");
            return;
        }
        // (the buddy's fork, Tuning far_box, off by default, steering 89: the far box first, outside the spawner's range and no
        // corner, the blazes drawn to it by spawn trips. none fits, or given up here: the camp as without the switch)
        // (Tuning camp_reentry: no corner and no box at a spawner whose camp was left with none to take its place, and never a
        // corner shut out of; both empty with the switch off)
        boolean campsOff = _foundBlazeSpawner.equals(_campsOffFor);
        if (farOn() && !_foundBlazeSpawner.equals(_farGaveUpFor) && !_foundBlazeSpawner.equals(_pillboxGaveUpFor) && !campsOff
                && farPick(mod, cells, sx, sy, sz)) return;
        // (Tuning box_home: the box before a corner, the corner only when no box fits, below)
        boolean homeFirst = adris.altoclef.util.helpers.BoxHomeRules.on();
        int[][] corner = _noCorner || campsOff || homeFirst ? null : cornerSpot(mod, cells, sx, sy, sz, _shutOut.isEmpty() && !_fight.nooksBarred() ? null : notShut(), true);
        if (corner != null) {
            _campSpot = new BlockPos(corner[0][0], corner[0][1], corner[0][2]);
            BlockPos peek = new BlockPos(corner[1][0], corner[1][1], corner[1][2]);
            adris.altoclef.util.snapshot.Snapshots.chose("blaze.corner", corner[0]).with("peek", corner[1]).spawner(sx, sy, sz);
            _fight.corner(_campSpot);
            _lure = BlazeLureTask.of(cells, _campSpot, peek);
            Debug.logInternal("blaze camp: a corner at " + _campSpot.toShortString() + " (closed in "
                    + BlazeCover.enclosure(mod.getWorld(), corner[0][0], corner[0][1], corner[0][2], mod.getPlayer()) + " of 24), looking out from " + peek.toShortString()
                    + " (spawner " + _foundBlazeSpawner.toShortString() + ")");
            return;
        }
        // (the buddy's fork: no corner, a pillbox built by the spawner, steering 21; its cell is the fight's corner once it
        // stands, and the looks start from it)
        if (adris.altoclef.util.helpers.Tuning.get("pillbox", 1) > 0 && !_foundBlazeSpawner.equals(_pillboxGaveUpFor) && !campsOff) {
            adris.altoclef.util.helpers.BlazePillbox.Plan plan = pillboxPlan(mod, cells, sx, sy, sz);
            // (Tuning pillbox_open_skip, on by default, route jar 3: no box whose build nearly every spawn eye sees,
            // BlazePillbox.tooOpen. the far box instead, out of the spawner's range, where one fits; else the camp as with no box)
            if (plan != null && adris.altoclef.util.helpers.Tuning.get("pillbox_open_skip", 0) > 0) {
                java.util.List<Vec3> eyes = new java.util.ArrayList<>();
                for (Vec3 eye : BlazeCover.spawnEyes(sx, sy, sz)) {
                    if (mod.getWorld().getBlockState(BlockPos.containing(eye)).getCollisionShape(mod.getWorld(), BlockPos.containing(eye)).isEmpty()) eyes.add(eye);
                }
                double seen = adris.altoclef.util.helpers.BlazePillbox.buildSeen(cells, plan, eyes);
                if (adris.altoclef.util.helpers.BlazePillbox.tooOpen(seen)) {
                    Debug.logInternal("blaze camp: the pillbox's build seen by " + Math.round(seen * 100) + "% of the spawn eyes, none by the spawner");
                    if (!_foundBlazeSpawner.equals(_farGaveUpFor) && farPick(mod, cells, sx, sy, sz)) return;
                    plan = null;
                }
            }
            // (Tuning pillbox_bag_check, on by default, 12 Nov 2026, look 62: a box by the spawner that needs more blocks than the
            // bag holds is no box. one of 12 blocks with 2 in the bag went up to 2, then "Nothing to place" each second, the
            // buddy at its cell in three blazes' fire for 72 s, dead; L47 and L59 the same. the far box's check, planFar's bag:
            // the far box if one fits, else the camp as with no box)
            if (plan != null && adris.altoclef.util.helpers.Tuning.get("pillbox_bag_check", 0) > 0) {
                int bag = BlazePillboxTask.blocksInBag(mod);
                if (plan.blocks().size() > bag) {
                    Debug.logInternal("blaze camp: the pillbox needs " + plan.blocks().size() + " blocks and the bag holds " + bag + ", no box by the spawner");
                    if (!_foundBlazeSpawner.equals(_farGaveUpFor) && farPick(mod, cells, sx, sy, sz)) return;
                    plan = null;
                }
            }
            if (plan != null) {
                _pillbox = new BlazePillboxTask(plan);
                // (Tuning box_home: the box is picked on arrival at the spawner, maybe 120 blocks off; its clock starts at
                // the cell, as the far box's, or the walk ate it, realfort-pair-home2 B:1)
                // (Tuning pillbox_at_cell, on by default, route jar 5: every box's clock starts at its cell. the route picks the camp
                // when phase 4 begins, wherever the errand left the buddy: 620 blocks off in realfort-route-1 run 1, a walk of
                // minutes against the 2 minute clock)
                if (homeFirst || adris.altoclef.util.helpers.Tuning.get("pillbox_at_cell", 0) > 0) _pillbox.clockAtCell();
                _fight.pillboxPlanned(true);
                _fight.pillboxLookout(_pillbox.lookout());
                _campSpot = _pillbox.cell();
                adris.altoclef.util.snapshot.Snapshots.chose("pillbox", plan.cell()).with("lookout", plan.lookout()).with("front", plan.front()).blocks(plan.blocks())
                        .spawner(sx, sy, sz);
                Debug.logInternal("blaze camp: no corner, a " + (plan.front() != null ? "bent " : "") + "pillbox at " + _campSpot.toShortString() + " (" + plan.blocks().size()
                        + " blocks), looking out from " + _pillbox.lookout().toShortString() + " (spawner " + _foundBlazeSpawner.toShortString() + ")");
                return;
            }
            Debug.logInternal("blaze camp: no corner and no pillbox (spawner " + _foundBlazeSpawner.toShortString() + ")");
        }
        // (Tuning box_home: no box fits, so a corner after all)
        corner = homeFirst && !_noCorner && !campsOff ? cornerSpot(mod, cells, sx, sy, sz, _shutOut.isEmpty() && !_fight.nooksBarred() ? null : notShut(), true) : null;
        if (corner != null) {
            _campSpot = new BlockPos(corner[0][0], corner[0][1], corner[0][2]);
            BlockPos peek = new BlockPos(corner[1][0], corner[1][1], corner[1][2]);
            adris.altoclef.util.snapshot.Snapshots.chose("blaze.corner", corner[0]).with("peek", corner[1]).spawner(sx, sy, sz);
            _fight.corner(_campSpot);
            _lure = BlazeLureTask.of(cells, _campSpot, peek);
            Debug.logInternal("blaze camp: no pillbox fits, a corner at " + _campSpot.toShortString() + " (closed in "
                    + BlazeCover.enclosure(mod.getWorld(), corner[0][0], corner[0][1], corner[0][2], mod.getPlayer()) + " of 24), looking out from " + peek.toShortString()
                    + " (spawner " + _foundBlazeSpawner.toShortString() + ")");
            return;
        }
        // (Tuning camp_ring_shut, a fix of 28 Nov 2026, on: LavaShore.Skip) the ring's spots the walk gave up are passed over
        LavaShore.Skip skip = adris.altoclef.util.helpers.Tuning.get("camp_ring_shut", 0) > 0 && !_shutOut.isEmpty()
                ? (x, y, z) -> _shutOut.contains(new BlockPos(x, y, z)) : null;
        int[] spot = LavaShore.campSpot(cells, sx, sy, sz, us.getX(), us.getZ(), LavaShore.CAMP_MIN, LavaShore.CAMP_MAX, skip);
        String how = "six to eight out";
        if (spot == null) {
            spot = LavaShore.campSpot(cells, sx, sy, sz, us.getX(), us.getZ(), LavaShore.WIDE_MIN, LavaShore.WIDE_MAX, skip);
            how = "five to ten out";
        }
        _campSpot = spot == null ? null : new BlockPos(spot[0], spot[1], spot[2]);
        adris.altoclef.util.snapshot.Snapshots.chose("blaze.camp", spot).spawner(sx, sy, sz);
        // which it was: the room's shape decides it and nothing said so (attempt 177 stood beside the spawner)
        Debug.logInternal("blaze camp: " + (_campSpot == null ? "no spot with a line, standing by the spawner"
                : _campSpot.toShortString() + ", " + how) + " (spawner " + _foundBlazeSpawner.toShortString() + "; the last ring had "
                + LavaShore.lastStandable + " cells to stand on, " + LavaShore.lastWithLine + " with a line)");
    }

    // Tuning route_rods2_camp, on by default (route jar 2): in the route's phase 4 a fire resistance potion kept in the bag for the
    // spawner fight makes the camp the fire-proof one from the start: no pillbox, the spawner's side, where the potion goes
    // down as the blazes come (under the potion a blaze is its bite alone, so the fight is at the spawner). route jar
    // 1 planned the pillbox before the drink and, the potion out after one rod, went back to building it 30 blocks off under
    // eleven blazes. the camp of the potion as BlazeFight.fireproofCamp says, else this
    private boolean campFireproof(AltoClef mod) {
        if (BlazeFight.fireproofCamp(mod.getPlayer())) return true;
        return adris.altoclef.util.helpers.Tuning.get("route_rods2_camp", 0) > 0 && _routePhase == adris.altoclef.util.helpers.RouteRules.RODS2
                && adris.altoclef.util.helpers.Tuning.get("fireproof_camp", 0) > 0 && !FightOpenRules.rushOn()
                && FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.DRINK)
                + FireResTrade.count(mod, adris.altoclef.util.helpers.FireResTradeRules.Form.THROW) > 0;
    }

    // the pillbox's plan (BlazePillbox) from the cell by the spawner that cornerSpot walks out from, the spawn eyes the same
    private static adris.altoclef.util.helpers.BlazePillbox.Plan pillboxPlan(AltoClef mod, Cells cells, int sx, int sy, int sz) {
        int[] start = null;
        double best = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (!BlazeCover.walkable(cells, sx + dx, sy + dy, sz + dz)) continue;
                    double d = dx * dx + dz * dz + dy * dy;
                    if (d < best) {
                        best = d;
                        start = new int[]{sx + dx, sy + dy, sz + dz};
                    }
                }
            }
        }
        if (start == null) return null;
        var level = mod.getWorld();
        java.util.List<Vec3> eyes = new java.util.ArrayList<>();
        for (Vec3 eye : BlazeCover.spawnEyes(sx, sy, sz)) {
            if (level.getBlockState(BlockPos.containing(eye)).getCollisionShape(level, BlockPos.containing(eye)).isEmpty()) eyes.add(eye);
        }
        // (the bent box first, its back cell round a corner from the opening: the one-cell box was no cover on an open platform,
        // merged-e. the one-cell box where no bent one fits)
        if (adris.altoclef.util.helpers.Tuning.get("pillbox_bent", 1) > 0) {
            // (the raised box first where pillbox_raise asks for one, the bent box on the ground where none fits)
            int raise = (int) Math.round(adris.altoclef.util.helpers.Tuning.get("pillbox_raise", 0));
            if (raise > 0) {
                // (its look out judged on the finer grid of spawn eyes, BlazePillbox.RAISED_SEEN_MIN)
                java.util.List<Vec3> fineUp = new java.util.ArrayList<>();
                for (Vec3 eye : adris.altoclef.util.helpers.BlazePillbox.fineEyes(sx, sy, sz)) {
                    if (level.getBlockState(BlockPos.containing(eye)).getCollisionShape(level, BlockPos.containing(eye)).isEmpty()) fineUp.add(eye);
                }
                adris.altoclef.util.helpers.BlazePillbox.Plan up = adris.altoclef.util.helpers.BlazePillbox.planBent(cells, start, sx, sy, sz, eyes, raise, fineUp);
                if (up != null) {
                    Debug.logInternal("blaze camp: the bent pillbox's " + adris.altoclef.util.helpers.BlazePillbox.describe(cells, up, fineUp, sx, sy, sz));
                    return up;
                }
                Debug.logInternal("blaze camp: no raised pillbox fits, the bent one on the ground (turned down: " + adris.altoclef.util.helpers.BlazePillbox.whyNotRaised() + ")");
            }
            adris.altoclef.util.helpers.BlazePillbox.Plan bent = adris.altoclef.util.helpers.BlazePillbox.planBent(cells, start, sx, sy, sz, eyes);
            if (bent != null) {
                Debug.logInternal("blaze camp: the bent pillbox's " + adris.altoclef.util.helpers.BlazePillbox.describe(cells, bent, eyes, sx, sy, sz));
                // (the raised box's measure on the finer grid, the log only: the plan is bent-n's)
                java.util.List<Vec3> fine = new java.util.ArrayList<>();
                for (Vec3 eye : adris.altoclef.util.helpers.BlazePillbox.fineEyes(sx, sy, sz)) {
                    if (level.getBlockState(BlockPos.containing(eye)).getCollisionShape(level, BlockPos.containing(eye)).isEmpty()) fine.add(eye);
                }
                Debug.logInternal("blaze camp: " + adris.altoclef.util.helpers.BlazePillbox.raisedSight(cells, bent, start, fine, sx, sy, sz));
                return bent;
            }
            Debug.logInternal("blaze camp: no bent pillbox fits, the one-cell one");
        }
        return adris.altoclef.util.helpers.BlazePillbox.plan(cells, start, sx, sy, sz, eyes);
    }

    // ---- the far box (the buddy's fork, Tuning far_box, off by default, steering 89)

    static boolean farOn() {
        return adris.altoclef.util.helpers.Tuning.get("far_box", 0) > 0;
    }

    // the far plan's numbers: Tuning far_box_min, far_box_max (blocks from the spawner's middle), far_box_seen (the share of the
    // spawn eyes that see the look out), far_trip_depth (the trip's cell this near the spawner), far_trip_walk (steps)
    static adris.altoclef.util.helpers.BlazePillbox.FarRule farRule() {
        adris.altoclef.util.helpers.BlazePillbox.FarRule d = adris.altoclef.util.helpers.BlazePillbox.FarRule.DEFAULT;
        return new adris.altoclef.util.helpers.BlazePillbox.FarRule(adris.altoclef.util.helpers.Tuning.get("far_box_min", d.min()),
                adris.altoclef.util.helpers.Tuning.get("far_box_max", d.max()), adris.altoclef.util.helpers.Tuning.get("far_box_seen", d.seenMin()),
                adris.altoclef.util.helpers.Tuning.get("far_trip_depth", d.depth()), (int) Math.round(adris.altoclef.util.helpers.Tuning.get("far_trip_walk", d.tripWalk())));
    }

    private static String secs(long ticks) {
        return Long.toString(Math.round(ticks / 20.0));
    }

    // the far box's plan, made the camp: true with one, false with none (the camp is then picked as without the switch, and
    // this spawner gets no far box again)
    private boolean farPick(AltoClef mod, Cells cells, int sx, int sy, int sz) {
        long now = mod.getWorld().getGameTime();
        if (!_foundBlazeSpawner.equals(_farBegunFor)) {
            _farBegunFor = _foundBlazeSpawner;
            if (_farBegunAt < 0) _farBegunAt = now;
            Debug.logInternal("strategy far: begun at the spawner " + _foundBlazeSpawner.toShortString()
                    + (_netherSince >= 0 ? ", " + secs(now - _netherSince) + " s into the nether" : ""));
        }
        int[] start = null;
        double best = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (!BlazeCover.walkable(cells, sx + dx, sy + dy, sz + dz)) continue;
                    double d = dx * dx + dz * dz + dy * dy;
                    if (d < best) {
                        best = d;
                        start = new int[]{sx + dx, sy + dy, sz + dz};
                    }
                }
            }
        }
        adris.altoclef.util.helpers.BlazePillbox.FarRule rule = farRule();
        var level = mod.getWorld();
        adris.altoclef.util.helpers.BlazePillbox.Far far = null;
        if (start != null) {
            java.util.List<Vec3> eyes = new java.util.ArrayList<>();
            for (Vec3 eye : BlazeCover.spawnEyes(sx, sy, sz)) {
                if (level.getBlockState(BlockPos.containing(eye)).getCollisionShape(level, BlockPos.containing(eye)).isEmpty()) eyes.add(eye);
            }
            // (Tuning far_box_floor, on by default: only on the fortress's own floor)
            adris.altoclef.util.helpers.BlazePillbox.Floor floor = adris.altoclef.util.helpers.Tuning.get("far_box_floor", 1) > 0
                    ? (x, y, z) -> FORTRESS_FLOOR.contains(level.getBlockState(new BlockPos(x, y - 1, z)).getBlock()) : null;
            // (the plan checked against the blocks themselves, BlazePillbox.Sound: the first live far box stood on a wall cell that
            // was no block, two of its blocks found nothing to go against, and it was given up two short)
            adris.altoclef.util.helpers.BlazePillbox.Sound sound = new adris.altoclef.util.helpers.BlazePillbox.Sound() {
                @Override
                public boolean wall(int x, int y, int z) {
                    BlockPos p = new BlockPos(x, y, z);
                    return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
                }

                @Override
                public boolean face(int x, int y, int z) {
                    BlockPos p = new BlockPos(x, y, z);
                    return level.getBlockState(p).isCollisionShapeFullBlock(level, p);
                }
            };
            // (no more blocks than the bag holds, less far_box_slack for the walk's own: a far box of 15 was built to 13 and given
            // up, "Nothing to place with", strat4 t8)
            int bag = BlazePillboxTask.blocksInBag(mod) - (int) Math.round(adris.altoclef.util.helpers.Tuning.get("far_box_slack", FAR_BAG_SLACK));
            far = adris.altoclef.util.helpers.BlazePillbox.planFar(cells, start, sx, sy, sz, eyes, rule, floor, sound, bag);
            if (far != null) {
                adris.altoclef.util.helpers.BlazePillbox.Plan plan = far.plan();
                _far = far;
                _pillbox = new BlazePillboxTask(plan);
                _pillbox.clockAtCell();
                _farBox = _pillbox;
                _fight.pillboxPlanned(true);
                _fight.pillboxLookout(_pillbox.lookout());
                _fight.farRun(far.tripSteps() + FAR_RUN_SLACK);
                _campSpot = _pillbox.cell();
                _farTripCell = new BlockPos(far.trip()[0], far.trip()[1], far.trip()[2]);
                _farWalk = null;
                _farTrip.reset();
                _farTrips = 0;
                _farKills = 0;
                _farWatched.clear();
                _farBackSince = -1;
                _farPlannedAt = now;
                adris.altoclef.util.snapshot.Snapshots.chose("pillbox.far", plan.cell()).with("lookout", plan.lookout()).with("front", plan.front())
                        .with("trip", far.trip()).blocks(plan.blocks()).spawner(sx, sy, sz);
                Debug.logInternal(String.format(java.util.Locale.ROOT, "strategy far: box planned at %s, %.1f from the spawner (%d blocks, looking out from %s; %s; spawn trips to %s, %d steps, %.1f from the spawner)",
                        _campSpot.toShortString(), far.distance(), plan.blocks().size(), _pillbox.lookout().toShortString(),
                        adris.altoclef.util.helpers.BlazePillbox.describe(cells, plan, eyes, sx, sy, sz), _farTripCell.toShortString(), far.tripSteps(),
                        adris.altoclef.util.helpers.BlazePillbox.spawnerDistance(far.trip()[0], far.trip()[1], far.trip()[2], sx, sy, sz)));
                return true;
            }
        }
        _farGaveUpFor = _foundBlazeSpawner;
        Debug.logInternal(String.format(java.util.Locale.ROOT, "strategy far: given up, no box fits %.0f to %.0f from the spawner %s (%s), the camp as without it",
                rule.min(), rule.max(), _foundBlazeSpawner.toShortString(),
                start == null ? "no cell to stand on by the spawner" : adris.altoclef.util.helpers.BlazePillbox.whyNotFar()));
        return false;
    }

    // the far box's spawn trip this tick (FarTrip): 0 not on one (the camp as with any standing box: the walk in, the lure),
    // 1 walking out (_farWalk), 2 waiting at the trip's cell
    private int farTripStep(AltoClef mod) {
        var me = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        adris.altoclef.util.helpers.FarTrip.Numbers n = adris.altoclef.util.helpers.FarTrip.Numbers.tuned();
        float hp = me.getHealth();
        boolean burning = me.isOnFire() && !adris.altoclef.util.helpers.FireRes.has(me);
        boolean inBox = _pillbox.holds(me.blockPosition());
        Vec3 box = Vec3.atBottomCenterOf(_pillbox.cell());
        int near = 0, drawn = 0;
        boolean seen = false;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (!b.isAlive()) continue;
                if (b.position().distanceTo(box) <= adris.altoclef.util.helpers.FarTrip.NEAR_BOX) near++;
                double d = b.distanceTo(me);
                boolean line = d <= BlazeCover.SIGHT && adris.altoclef.util.helpers.GhastCover.clear(mod.getWorld(), b.getEyePosition(), me.getEyePosition(), me);
                seen |= line;
                // (drawn: charged with a line on the buddy, so it has the buddy for its target; or close, line or not)
                if ((line && b.isOnFire()) || d <= adris.altoclef.util.helpers.FarTrip.CLOSE) drawn++;
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // the tracker rebuilds on another thread sometimes: this tick as the last
            return switch (_farTrip.stage()) {
                case HOME -> 0;
                case OUT -> 1;
                case WAIT -> 2;
            };
        }
        if (_farTrip.stage() == adris.altoclef.util.helpers.FarTrip.Stage.HOME) {
            if (_farBackSince >= 0 && inBox) {
                Debug.logInternal("strategy far: back in the box after spawn trip " + _farTrips + ", " + secs(now - _farBackSince) + " s from its end");
                _farBackSince = -1;
            }
            // (a wither skeleton pack at the spawner counts as a blaze about: no trip into it)
            boolean about = near > 0 || seen || witherPackAtSpawner(mod);
            if (!_farTrip.wantsTrip(now, about, hp, burning, inBox, n)) return 0;
            _farTrip.begin(now);
            _farTrips++;
            _farWalk = new GetToBlockTask(_farTripCell, false);
            Debug.logInternal(String.format(java.util.Locale.ROOT, "strategy far: spawn trip %d begun, to %s (%d steps, %.1f from the spawner) at %.0f hp",
                    _farTrips, _farTripCell.toShortString(), _far.tripSteps(), adris.altoclef.util.helpers.BlazePillbox.spawnerDistance(_farTripCell.getX(),
                    _farTripCell.getY(), _farTripCell.getZ(), _foundBlazeSpawner.getX(), _foundBlazeSpawner.getY(), _foundBlazeSpawner.getZ()), hp));
        }
        String back = _farTrip.turnBack(now, drawn, hp, burning, n);
        if (back == null && witherPackAtSpawner(mod)) back = "wither skeletons at the spawner";
        if (back != null) {
            long out = _farTrip.out(now);
            _farTrip.end(now);
            _farBackSince = now;
            _farWalk = null;
            Debug.logInternal("strategy far: spawn trip " + _farTrips + " over after " + secs(out) + " s, " + _farTrip.drawnMost() + " drawn, back to the box (" + back + ")");
            if (_farTrip.dried(n)) farGiveUp(_farTrip.dryRun() + " spawn trips in a row drew no blaze");
            return 0;
        }
        // (there: in the cell, or the walk done; a walk that never gets there is the trip's cap)
        if (_farTrip.stage() == adris.altoclef.util.helpers.FarTrip.Stage.OUT
                && (BlazeLureTask.in(me.position(), _farTripCell) || (_farWalk != null && _farWalk.isFinished(mod)))) {
            _farTrip.arrived(now);
            Debug.logInternal("strategy far: spawn trip " + _farTrips + " at " + _farTripCell.toShortString() + " after " + secs(_farTrip.out(now)) + " s, waiting");
        }
        return _farTrip.stage() == adris.altoclef.util.helpers.FarTrip.Stage.OUT ? 1 : 2;
    }

    private boolean witherPackAtSpawner(AltoClef mod) {
        return BlazeFightRules.packNear(BlazeFight.witherSkeletonsNear(mod, Vec3.atCenterOf(_foundBlazeSpawner), BlazeFightRules.PACK_SPAWNER_RADIUS));
    }

    // the far box given up at this spawner: the camp picked again as without the switch (a corner, the near pillbox, the open camp)
    private void farGiveUp(String why) {
        Debug.logInternal("strategy far: given up, " + why + ", the camp as without it");
        _farGaveUpFor = _foundBlazeSpawner;
        notePillboxSpot();
        _campSpotFor = null;
        _campSpot = null;
        _pillbox = null;
        _pillboxCornered = false;
        _pillboxCornerSet = null;
        _lure = null;
        _fight.corner(null);
        _fight.pillboxPlanned(false);
        _fight.pillboxLookout(null);
        farDrop();
    }

    private void farDrop() {
        _far = null;
        _farBox = null;
        _farWalk = null;
        _farTrip.reset();
        _farWatched.clear();
        _fight.farRun(0);
    }

    // every tick once the strategy began: the far plan dropped when its box is no longer the camp's, the two rods, the kills
    // at the box (a blaze within FAR_KILL_NEAR of its cell that dies)
    private void farWatch(AltoClef mod) {
        if (_far != null && _pillbox != _farBox) farDrop();
        long now = mod.getWorld().getGameTime();
        var me = mod.getPlayer();
        if (!_farTwoRods && mod.getItemStorage().getItemCount(Items.BLAZE_ROD) >= 2) {
            _farTwoRods = true;
            boolean inBox = _far != null && me != null && _pillbox.holds(me.blockPosition());
            Debug.logInternal("strategy far: two rods after " + secs(now - (_netherSince >= 0 ? _netherSince : _farBegunAt)) + " seconds in the nether ("
                    + secs(now - _farBegunAt) + " since the strategy began, " + _farKills + " kills at the box, " + _farTrips + " spawn trips"
                    + (_far == null ? ", the far box given up" : inBox ? ", in the box" : ", out of the box") + ")");
        }
        // (done: the two rods in the bag and the buddy safe in the box, or with no far box left at once)
        if (_farTwoRods && !_farDone && (_far == null || (me != null && _pillbox.holds(me.blockPosition())))) {
            _farDone = true;
            Debug.logInternal("strategy far: done after " + secs(now - (_netherSince >= 0 ? _netherSince : _farBegunAt)) + " seconds in the nether, "
                    + mod.getItemStorage().getItemCount(Items.BLAZE_ROD) + " rods" + (_far == null ? ", no far box" : ", in the box"));
        }
        if (_far == null || me == null) return;
        Vec3 c = Vec3.atBottomCenterOf(_pillbox.cell());
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (b.isAlive() && b.position().distanceTo(c) <= FAR_KILL_NEAR) _farWatched.putIfAbsent(b.getId(), b);
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // the tracker rebuilds on another thread sometimes, the next tick sees them
        }
        for (java.util.Iterator<Blaze> it = _farWatched.values().iterator(); it.hasNext(); ) {
            Blaze b = it.next();
            if (b.isDeadOrDying()) {
                _farKills++;
                it.remove();
                Debug.logInternal(String.format(java.util.Locale.ROOT, "strategy far: a kill at the box, %d so far, %.1f from its cell (%d spawn trips, %s s since the box was planned)",
                        _farKills, b.position().distanceTo(c), _farTrips, secs(now - _farPlannedAt)));
            } else if (b.isRemoved() || b.position().distanceTo(c) > FAR_KILL_NEAR + 4) {
                it.remove();
            }
        }
    }

    // a cell by the spawner to walk out from, then BlazeCover.corner with the spawn area's eyes (the ones inside a block left out).
    // allow (Tuning camp_reentry): the corner cells that may be taken, null for all; say: the lines when there is none
    private static int[][] cornerSpot(AltoClef mod, Cells cells, int sx, int sy, int sz, java.util.function.Predicate<BlockPos> allow, boolean say) {
        int[] start = null;
        double best = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (!BlazeCover.walkable(cells, sx + dx, sy + dy, sz + dz)) continue;
                    double d = dx * dx + dz * dz + dy * dy;
                    if (d < best) {
                        best = d;
                        start = new int[]{sx + dx, sy + dy, sz + dz};
                    }
                }
            }
        }
        if (start == null) {
            if (say) Debug.logInternal("blaze camp: no corner, no cell to stand on by the spawner");
            return null;
        }
        var level = mod.getWorld();
        java.util.List<Vec3> eyes = new java.util.ArrayList<>();
        for (Vec3 eye : BlazeCover.spawnEyes(sx, sy, sz)) {
            if (level.getBlockState(BlockPos.containing(eye)).getCollisionShape(level, BlockPos.containing(eye)).isEmpty()) eyes.add(eye);
        }
        var us = mod.getPlayer();
        // (a corner allow says no to is no pocket: BlazeCover.best passes over one below 0)
        BlazeCover.Enclosure pocket = (x, y, z) -> BlazeCover.pocket(level, x, y, z, us);
        BlazeCover.Enclosure enclosure = allow == null ? pocket : (x, y, z) -> allow.test(new BlockPos(x, y, z)) ? pocket.at(x, y, z) : -1;
        int[][] c = BlazeCover.corner(cells, start, sx, sz, BlazeFight.witherSkeletonSpots(mod, Vec3.atCenterOf(new BlockPos(sx, sy, sz)), BlazeCover.CORNER_MAX + BlazeCover.WITHER_CLEAR),
                (x, y, z) -> BlazeCover.hidden(level, eyes, x, y, z, us), enclosure);
        if (c == null && say) Debug.logInternal("blaze camp: no corner within " + (int) BlazeCover.CORNER_MAX + " of the spawner (" + eyes.size() + " spawn eyes)");
        return c;
    }

    // ---- the buddy's fork, Tuning camp_reentry (off by default): shut out of the camp (CampReentry). most nether-start runs
    // that died before the first rod stood for minutes a few blocks off their own camp in the blazes' fire: the walk back into
    // the corner or to the standing pillbox's open side found no path again and again (the corner's protected walls, the
    // corner a block lower, fire in the door), the goal task wandered off, and the fight still held to the camp. once the
    // watch says shut out, the camp is replaced: a pillbox round the cell the buddy stands on, else another corner a walk
    // from there reaches, else none at this spawner (the camp as without one). one line per decision, "camp: shut out of"

    // the camps the buddy was shut out of (camp_reentry), or whose looks drew nothing for lure_cap: never a corner again.
    // empty with both switches off
    private final java.util.Set<BlockPos> _shutOut = new java.util.HashSet<>();

    // (the buddy's fork, Tuning spawner_wait_cap, off by default, row L12: the hold for a wither skeleton pack at the spawner
    // had no end, and in a fortress they keep spawning: twelve game minutes below the spawner at 20 hp, 11 blazes within 16,
    // realfort-pair-trade A:7. the ticks waited at one spawner are capped, in all; after that the camp goes on there as with
    // no pack, the fight's own back off from a pack within eight still on. true: wait this tick)
    private final adris.altoclef.util.helpers.BlazeCapRules.SpawnerWait _packWait = new adris.altoclef.util.helpers.BlazeCapRules.SpawnerWait();

    // (S137, the repair after smoke8; Tuning risk_camp_back, on under the one system) the way back to the camp's place (the
    // fight's corner, else the camp spot) after a run for the danger meter: held while BlazeFightRules.campBackHold says so.
    // meanwhile the buddy stands where it is if that is calm ground (the flee goal's own test), else takes the flee search to
    // some; the fight goes first all the same, so a blaze that comes out to the buddy is fought where it stands. null: go on.
    // already at the place (within 2 blocks): nothing held, the meter decides there
    private final Task _campStand = new adris.altoclef.tasks.movement.IdleTask();
    private adris.altoclef.tasks.movement.FleeTask _campFlee;
    private adris.altoclef.util.baritone.GoalFlee _campProbe;
    private long _campProbeAt = Long.MIN_VALUE / 2;
    private long _campHeldFor = Long.MIN_VALUE / 2;

    private Task campBackHeld(AltoClef mod, BlockPos place) {
        if (!BlazeFightRules.campBackOn() || place == null || adris.altoclef.util.helpers.DangerShadow.steering() == null
                || mod.getPlayer().position().distanceTo(Vec3.atBottomCenterOf(place)) <= 2) {
            _campFlee = null;
            return null;
        }
        long now = mod.getWorld().getGameTime();
        long runEnd = mod.getMobDefenseChain().lastCombatRunEnd();
        float runHp = mod.getMobDefenseChain().lastCombatRunHp();
        // (the probe only within the window: outside it nothing is held)
        if (runHp < 0 || now < runEnd || now - runEnd > BlazeFightRules.CAMP_BACK_TICKS) {
            _campFlee = null;
            return null;
        }
        if (_campProbe == null || now < _campProbeAt || now - _campProbeAt >= 20) {
            _campProbe = adris.altoclef.tasks.movement.FleeTask.goal(mod);
            _campProbeAt = now;
        }
        _campProbe.refresh();
        double rate = _campProbe.rate(place.getX(), place.getY(), place.getZ());
        double health = mod.getPlayer().getHealth();
        double burn = adris.altoclef.util.helpers.DangerShadow.burnHp();
        if (!BlazeFightRules.campBackHold(rate >= adris.altoclef.util.baritone.GoalFlee.calm(), now, runEnd, health, burn, runHp)) {
            _campFlee = null;
            return null;
        }
        BlockPos feet = mod.getPlayer().blockPosition();
        boolean calmHere = _campProbe.isInGoal(feet.getX(), feet.getY(), feet.getZ());
        if (_campHeldFor != runEnd) {
            _campHeldFor = runEnd;
            Debug.logInternal(String.format(java.util.Locale.ROOT, "rods: not back to the camp at %s yet: the mob field prices it %.2f hp/s, over calm,"
                            + " the meter's run from it began at %.1f hp, hp %.1f, burn %.0f, for up to %d s after that run, %s",
                    place.toShortString(), rate, runHp, health, burn, (BlazeFightRules.CAMP_BACK_TICKS - (now - runEnd)) / 20,
                    calmHere ? "standing on calm ground" : "the flee search to calm ground"));
        }
        // (dead time like any wait at the spawner: the rods watch clocks see it)
        _camping = true;
        if (calmHere) {
            _campFlee = null;
            setDebugState("Not back to the camp yet, on calm ground");
            return _campStand;
        }
        if (_campFlee == null || _campFlee.stopped()) _campFlee = new adris.altoclef.tasks.movement.FleeTask();
        setDebugState("Not back to the camp yet, fleeing to calm ground");
        return _campFlee;
    }

    private boolean packWaits(AltoClef mod, int pack) {
        long cap = adris.altoclef.util.helpers.BlazeCapRules.spawnerWaitCapTicks();
        if (cap <= 0) return true;
        long key = BlazeCover.key(_foundBlazeSpawner.getX(), _foundBlazeSpawner.getY(), _foundBlazeSpawner.getZ());
        adris.altoclef.util.helpers.BlazeCapRules.Wait wait = _packWait.tick(key, mod.getWorld().getGameTime(), cap);
        if (_packWait.firstLine(key)) {
            Debug.logInternal("spawner wait: " + pack + " wither skeletons within " + (int) BlazeFightRules.PACK_SPAWNER_RADIUS + " of the spawner "
                    + _foundBlazeSpawner.toShortString() + ", waiting (at most " + cap / 20 + " s here)");
        }
        if (wait == adris.altoclef.util.helpers.BlazeCapRules.Wait.CAP) {
            Debug.logInternal("spawner wait: " + _packWait.ticks(key) / 20 + " s waited at the spawner " + _foundBlazeSpawner.toShortString() + ", "
                    + pack + " wither skeletons still within " + (int) BlazeFightRules.PACK_SPAWNER_RADIUS + ", the camp goes on without waiting");
        }
        return wait == adris.altoclef.util.helpers.BlazeCapRules.Wait.HOLD;
    }

    // (Tuning lure_cap) the camp lure's clock: the ticks its looks had the wheel at the camp's corner since a blaze last came
    // within reach (BlazeCapRules.LureWatch)
    private final adris.altoclef.util.helpers.BlazeCapRules.LureWatch _campLureWatch = new adris.altoclef.util.helpers.BlazeCapRules.LureWatch();

    // (Tuning lure_cap) the camp's corner, or a standing pillbox's cell, that drew no blaze into reach: never a corner or a
    // hiding place again (_shutOut, campShutOut), a box given up at this spawner, and the camp picked again without it on the
    // next tick (pickCampSpot: another corner, else as with none). looks below 0: the hide's cap, which said its own line
    private void dropEmptyCamp(AltoClef mod, BlockPos camp, int looks, String how) {
        boolean box = _pillbox != null && _pillboxCornered && camp.equals(_pillbox.cell());
        if (looks >= 0) {
            Debug.logInternal("lure cap: " + _campLureWatch.ticks() / 20 + " s with no blaze in reach, " + how + " (" + looks + " looks), the "
                    + (box ? "pillbox at " : "camp's corner at ") + camp.toShortString() + " dropped, the camp picked again without it, the nook barred, no new hide for "
                    + adris.altoclef.util.helpers.BlazeCapRules.HOLD_OFF_TICKS / 20 + " s");
            // (the hide's cap barred its nook and started the hold-off itself)
            _fight.capNook(mod.getPlayer(), camp, mod.getWorld().getGameTime());
        } else {
            Debug.logInternal("lure cap: the " + (box ? "pillbox at " : "camp's corner at ") + camp.toShortString() + " dropped (" + how
                    + "), the camp picked again without it");
        }
        _campLureWatch.reset();
        _shutOut.add(camp);
        _fight.campShutOut(camp);
        notePillboxSpot();
        // (a far box (far_box) given up leaves the near pillbox its turn, as when it is not built)
        if (box && _far != null && _pillbox == _farBox) _farGaveUpFor = _foundBlazeSpawner;
        else if (box) _pillboxGaveUpFor = _foundBlazeSpawner;
        _doorWalkSince = -1;
        _pillbox = null;
        _pillboxCornered = false;
        _pillboxCornerSet = null;
        _lure = null;
        _fight.corner(null);
        _fight.pillboxPlanned(false);
        _fight.pillboxLookout(null);
        _campSpotFor = null;
        _campSpot = null;
    }

    // the spawner whose camp was left with nothing to take its place: no corner and no box there any more
    private BlockPos _campsOffFor;

    // (and Tuning lure_cap: never in a nook a cap barred, BlazeFight.nookBarred)
    private java.util.function.Predicate<BlockPos> notShut() {
        return p -> !_shutOut.contains(p) && !_fight.nookBarred(p);
    }

    // the spawn eyes in an open cell, as the camp's pick reads them
    private static java.util.List<Vec3> freeSpawnEyes(AltoClef mod, int sx, int sy, int sz) {
        var level = mod.getWorld();
        java.util.List<Vec3> eyes = new java.util.ArrayList<>();
        for (Vec3 eye : BlazeCover.spawnEyes(sx, sy, sz)) {
            if (level.getBlockState(BlockPos.containing(eye)).getCollisionShape(level, BlockPos.containing(eye)).isEmpty()) eyes.add(eye);
        }
        return eyes;
    }

    // ---- the buddy's fork, Tuning box_home: a box given up at a spawner leaves a try (BoxHomeRules.retry): the next box
    // goes up where the buddy stands (camp_reentry's pillboxHere), looked for once a second till one fits, with its clock
    // from the cell. it replaces the camp picked meanwhile (a corner, the open camp); neither the give-up's bar
    // (_pillboxGaveUpFor) nor camp_reentry's "none" (_campsOffFor) stops it. realfort-pair-home2 B:1: the box given up on
    // the walk barred every box at the spawner, and the buddy fought in the open and died

    // the boxes tried again per spawner, and the spawner a try is owed at (null: none)
    private final java.util.Map<BlockPos, Integer> _homeTries = new java.util.HashMap<>();
    private BlockPos _homeRetryFor;
    private long _homeRetryLookAt = Long.MIN_VALUE / 2;
    private boolean _homeRetryWaitSaid;

    private void homeRetry(AltoClef mod) {
        var me = mod.getPlayer();
        if (!adris.altoclef.util.helpers.BoxHomeRules.on()) {
            _homeRetryFor = null;
            return;
        }
        // (a box up or going up, a heal or brew box, the potion's camp, another spawner, in the air: not now)
        if (me == null || !_homeRetryFor.equals(_foundBlazeSpawner) || _pillbox != null || _healBox != null
                || (_brewBox != null && !_brewBox.isFinished(mod)) || _campFireproof || BlazeFight.fireproofCamp(me) || !me.onGround()
                || mod.getClientBaritone().getPlayerContext() == null) return;
        long now = mod.getWorld().getGameTime();
        if (now - _homeRetryLookAt < adris.altoclef.util.helpers.BoxHomeRules.RETRY_LOOK_TICKS) return;
        _homeRetryLookAt = now;
        int k = _homeTries.getOrDefault(_foundBlazeSpawner, 0) + 1;
        int sx = _foundBlazeSpawner.getX(), sy = _foundBlazeSpawner.getY(), sz = _foundBlazeSpawner.getZ();
        BlockPos feet = me.blockPosition();
        Cells cells = CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        adris.altoclef.util.helpers.BlazePillbox.Plan here = adris.altoclef.util.helpers.Tuning.get("pillbox", 1) <= 0 ? null
                : adris.altoclef.util.helpers.CampReentryRules.pillboxHere(cells, feet.getX(), feet.getY(), feet.getZ(), sx, sy, sz,
                freeSpawnEyes(mod, sx, sy, sz), adris.altoclef.util.helpers.Tuning.get("pillbox_bent", 1) > 0, BlazePillboxTask.blocksInBag(mod));
        if (here == null) {
            if (!_homeRetryWaitSaid) {
                _homeRetryWaitSaid = true;
                Debug.logInternal(String.format(java.util.Locale.ROOT, "box home: no box fits where the buddy stands at %s (%.0f from the spawner, %d blocks in the bag), try %d of %d waits for a cell that takes one",
                        feet.toShortString(), Math.sqrt(feet.distSqr(_foundBlazeSpawner)), BlazePillboxTask.blocksInBag(mod), k,
                        adris.altoclef.util.helpers.BoxHomeRules.RETRIES));
            }
            return;
        }
        _homeTries.put(_foundBlazeSpawner, k);
        _homeRetryFor = null;
        _campPickedAt = now;
        _doorWalkSince = -1;
        _lure = null;
        _pillbox = new BlazePillboxTask(here);
        _pillbox.clockAtCell();
        _pillboxCornered = false;
        _fight.pillboxPlanned(true);
        _fight.pillboxLookout(_pillbox.lookout());
        _campSpot = _pillbox.cell();
        _campSpotFor = _foundBlazeSpawner;
        // (its cell the fight's corner at once, as camp_reentry's box)
        _pillboxCornerSet = _pillbox.corner(mod);
        _fight.corner(_pillboxCornerSet);
        adris.altoclef.util.snapshot.Snapshots.chose("pillbox", here.cell()).with("lookout", here.lookout()).blocks(here.blocks()).spawner(sx, sy, sz);
        Debug.logInternal("box home: a new box where the buddy stands at " + _campSpot.toShortString() + " (" + here.blocks().size() + " blocks"
                + (here.front() != null ? ", bent" : "") + "), looking out from " + _pillbox.lookout().toShortString() + ", try " + k + " of "
                + adris.altoclef.util.helpers.BoxHomeRules.RETRIES + " after a give-up, its clock from the cell (spawner " + _foundBlazeSpawner.toShortString() + ")");
    }

    private void campReentry(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        var me = mod.getPlayer();
        // (the camp to get back into: the fight's corner, a corner or a standing box's cell; not while a box goes up, whose own
        // walk and clock decide, nor under the potion, whose camp has no corner)
        boolean building = _pillbox != null && !_pillbox.isFinished(mod);
        BlockPos camp = building || _campFireproof || _foundBlazeSpawner == null || me == null ? null : _fight.corner();
        boolean standing = camp != null && _pillbox != null && _pillboxCornered && camp.equals(_pillbox.cell());
        boolean in = camp != null && (BlazeLureTask.in(me.position(), camp) || (standing && _pillbox.holds(me.blockPosition())));
        adris.altoclef.util.helpers.CampReentry.mark(camp, standing ? _pillbox.door() : null, in, now);
        if (camp == null || mod.getClientBaritone().getPlayerContext() == null) return;
        String why = adris.altoclef.util.helpers.CampReentry.shutOut(now);
        if (why == null) return;
        _shutOut.add(camp);
        Cells cells = CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        int sx = _foundBlazeSpawner.getX(), sy = _foundBlazeSpawner.getY(), sz = _foundBlazeSpawner.getZ();
        BlockPos feet = me.blockPosition();
        String head = "camp: shut out of " + camp.toShortString() + " (" + why + "), ";
        // 1. a pillbox round the cell it stands on, with the blocks in the bag
        adris.altoclef.util.helpers.BlazePillbox.Plan here = adris.altoclef.util.helpers.Tuning.get("pillbox", 1) <= 0 ? null
                : adris.altoclef.util.helpers.CampReentryRules.pillboxHere(cells, feet.getX(), feet.getY(), feet.getZ(), sx, sy, sz,
                freeSpawnEyes(mod, sx, sy, sz), adris.altoclef.util.helpers.Tuning.get("pillbox_bent", 1) > 0, BlazePillboxTask.blocksInBag(mod));
        // 2. else another corner, not one shut out of, that a walk from here reaches
        int[][] other = null;
        BlazeLureTask otherLure = null;
        if (here == null) {
            java.util.Set<Long> reach = adris.altoclef.util.helpers.CampReentryRules.reachable(cells, feet.getX(), feet.getY(), feet.getZ(),
                    adris.altoclef.util.helpers.CampReentryRules.REACH_STEPS);
            java.util.Set<Long> shut = new java.util.HashSet<>();
            for (BlockPos p : _shutOut) shut.add(BlazeCover.key(p.getX(), p.getY(), p.getZ()));
            // (Tuning box_home: a box where the buddy stands or none, never a walk round to another corner)
            other = _noCorner || adris.altoclef.util.helpers.BoxHomeRules.on() ? null : cornerSpot(mod, cells, sx, sy, sz,
                    p -> adris.altoclef.util.helpers.CampReentryRules.cornerAllowed(p.getX(), p.getY(), p.getZ(), shut, reach) && !_fight.nookBarred(p), false);
            if (other != null) {
                otherLure = BlazeLureTask.of(cells, new BlockPos(other[0][0], other[0][1], other[0][2]), new BlockPos(other[1][0], other[1][1], other[1][2]));
                if (otherLure == null) other = null;
            }
        }
        notePillboxSpot();
        _fight.campShutOut(camp);
        _doorWalkSince = -1;
        _pillbox = null;
        _pillboxCornered = false;
        _pillboxCornerSet = null;
        _lure = null;
        _fight.pillboxPlanned(false);
        _fight.pillboxLookout(null);
        switch (adris.altoclef.util.helpers.CampReentryRules.choose(here != null, other != null)) {
            case PILLBOX -> {
                _campPickedAt = now;
                _pillbox = new BlazePillboxTask(here);
                _fight.pillboxPlanned(true);
                _fight.pillboxLookout(_pillbox.lookout());
                _campSpot = _pillbox.cell();
                // (its cell the fight's corner at once, not from the first wall: a heal run then stays at it and builds, as
                // pillbox_heal_build does, instead of a run off into the blazes' fire again)
                _pillboxCornerSet = _pillbox.corner(mod);
                _fight.corner(_pillboxCornerSet);
                adris.altoclef.util.snapshot.Snapshots.chose("pillbox", here.cell()).with("lookout", here.lookout()).blocks(here.blocks()).spawner(sx, sy, sz);
                Debug.logInternal(head + "a pillbox where it stands at " + _campSpot.toShortString() + " (" + here.blocks().size() + " blocks"
                        + (here.front() != null ? ", bent" : "") + "), looking out from " + _pillbox.lookout().toShortString());
            }
            case CORNER -> {
                _campPickedAt = now;
                _campSpot = new BlockPos(other[0][0], other[0][1], other[0][2]);
                _fight.corner(_campSpot);
                _lure = otherLure;
                adris.altoclef.util.snapshot.Snapshots.chose("blaze.corner", other[0]).with("peek", other[1]).spawner(sx, sy, sz);
                Debug.logInternal(head + "another corner at " + _campSpot.toShortString() + " (closed in "
                        + BlazeCover.enclosure(mod.getWorld(), other[0][0], other[0][1], other[0][2], me) + " of 24), looking out from "
                        + new BlockPos(other[1][0], other[1][1], other[1][2]).toShortString());
            }
            case NONE -> {
                _campsOffFor = _foundBlazeSpawner;
                _campSpotFor = null;
                _campSpot = null;
                _fight.corner(null);
                Debug.logInternal(head + "none, the run without one");
            }
        }
        adris.altoclef.util.helpers.CampReentry.left(camp, now);
    }

    private void pickSpawner(AltoClef mod) {
        // If the blaze spawner somehow isn't valid
        if (_foundBlazeSpawner != null && mod.getChunkTracker().isChunkLoaded(_foundBlazeSpawner) && !isValidBlazeSpawner(mod, _foundBlazeSpawner)) {
            Debug.logMessage("Blaze spawner at " + _foundBlazeSpawner + " too far away or invalid. Re-searching.");
            _foundBlazeSpawner = null;
        }
        if (_foundBlazeSpawner != null || !mod.getBlockTracker().isTracking(Blocks.SPAWNER)) return;
        // (Tuning spawner_keep) the one the rods came from first, once it is loaded, before a nearer one
        if (adris.altoclef.util.helpers.SpawnerKeepRules.on() && _rodSpawner != null && !mod.getBlockTracker().unreachable(_rodSpawner)
                && isValidBlazeSpawner(mod, _rodSpawner)) {
            _foundBlazeSpawner = _rodSpawner;
            _rodWalk = null;
            Debug.logInternal("blaze spawner found at " + _rodSpawner.toShortString() + " (the one the rods came from, spawner_keep)");
            return;
        }
        // nearest one we can actually look at: asking for the single nearest and then throwing it out for being in an
        // unloaded chunk meant a perfectly good loaded spawner one tile further never got a look
        Optional<BlockPos> spawner = mod.getBlockTracker().getNearestTracking(p -> isValidBlazeSpawner(mod, p), Blocks.SPAWNER);
        spawner.ifPresent(found -> {
            _foundBlazeSpawner = found;
            // (the drills time the way to the fortress by this line)
            Debug.logInternal("blaze spawner found at " + found.toShortString());
            // (Tuning spawner_keep_found) the first one found kept for the run too, so a rods task made after a trip home walks back
            // to it before any search
            if (adris.altoclef.util.helpers.SpawnerKeepRules.keepFound(adris.altoclef.util.helpers.SpawnerKeepRules.foundOn(), _rodSpawner != null)) {
                _rodSpawner = found.immutable();
                Debug.logInternal("blaze spawner: the one found at " + found.toShortString() + " kept for the run (spawner_keep_found)");
            }
        });
    }

    // (Tuning spawner_keep, a fix of 22 Nov 2026, on; SpawnerKeepRules) the spawner the rods came from, kept for the run (a fresh
    // run forgets it, RunMemory): a trip home makes a new rods task that knew no spawner
    private static BlockPos _rodSpawner;
    private int _rodsSeen = -1;
    private Task _rodWalk;
    private double _rodWalkBest;
    private long _rodWalkBestAt;

    public static int rodSpawnerKept() {
        return _rodSpawner != null ? 1 : 0;
    }

    public static void forgetRodSpawner() {
        _rodSpawner = null;
    }

    // a rod came in by the spawner: that spawner is the one the rods come from
    private void noteRodSpawner(AltoClef mod) {
        int rods = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);
        BlockPos s = _foundBlazeSpawner;
        double from = s == null ? Double.MAX_VALUE : Math.sqrt(s.distSqr(mod.getPlayer().blockPosition()));
        if (s != null && _rodsSeen >= 0 && rods > _rodsSeen) _campRodsAt.merge(s.immutable(), rods - _rodsSeen, Integer::sum);
        if (adris.altoclef.util.helpers.SpawnerKeepRules.rodFrom(adris.altoclef.util.helpers.SpawnerKeepRules.on(), _rodsSeen, rods, s != null, from)
                && !s.equals(_rodSpawner)) {
            _rodSpawner = s.immutable();
            Debug.logInternal("blaze spawner: the rods come from the one at " + s.toShortString() + ", kept for the run (spawner_keep)");
        }
        _rodsSeen = rods;
    }

    // with no spawner known: the walk back to the kept one, given up for the run when it comes no nearer
    private Task backToRodSpawner(AltoClef mod) {
        BlockPos at = _rodSpawner;
        if (at == null || _foundBlazeSpawner != null) {
            _rodWalk = null;
            return null;
        }
        double away = Math.sqrt(at.distSqr(mod.getPlayer().blockPosition()));
        if (!adris.altoclef.util.helpers.SpawnerKeepRules.walkBack(adris.altoclef.util.helpers.SpawnerKeepRules.on(), true,
                mod.getBlockTracker().unreachable(at), WorldHelper.getCurrentDimension() == Dimension.NETHER, away)) {
            _rodWalk = null;
            return null;
        }
        long now = mod.getWorld().getGameTime();
        if (_rodWalk == null) {
            _rodWalk = new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(at, 8);
            _rodWalkBest = away;
            _rodWalkBestAt = now;
            Debug.logInternal(String.format(java.util.Locale.ROOT, "blaze spawner: no spawner known, back to the one the rods came from at %s, %.0f blocks off (spawner_keep)",
                    at.toShortString(), away));
        }
        if (away <= _rodWalkBest - adris.altoclef.util.helpers.SpawnerKeepRules.GAIN) {
            _rodWalkBest = away;
            _rodWalkBestAt = now;
        }
        if (adris.altoclef.util.helpers.SpawnerKeepRules.stuck(_rodWalkBestAt, now) || _rodWalk.isFinished(mod)) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "blaze spawner: the walk back to %s came no nearer than %.0f blocks%s: forgotten for the run, the search (spawner_keep)",
                    at.toShortString(), _rodWalkBest, _rodWalk.isFinished(mod) ? " and ended with no spawner in sight" : ""));
            _rodSpawner = null;
            _rodWalk = null;
            return null;
        }
        return _rodWalk;
    }

    private boolean isValidBlazeSpawner(AltoClef mod, BlockPos pos) {
        if (!mod.getChunkTracker().isChunkLoaded(pos)) {
            // If unloaded, go to it. Unless it's super far away.
            return false;
            //return pos.isWithinDistance(mod.getPlayer().getPos(),3000);
        }
        return WorldHelper.getSpawnerEntity(mod, pos) instanceof Blaze;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        // (Tuning camp_route_level) the dear high sea is the camp walk's alone; (camp_ceiling) so is the ceiling
        adris.altoclef.util.helpers.CampRouteLevel.clear();
        adris.altoclef.util.helpers.CampCeiling.clear();
        // (Tuning fireproof_rush: no fire walk outside the rods task; it runs out by itself in a second and a half anyway)
        baritone.altoclef.AltoClefSettings.getInstance().walkThroughFire(false);
        mod.getBlockTracker().stopTracking(Blocks.SPAWNER);
        mod.getBlockTracker().stopTracking(Blocks.NETHER_WART);
        mod.getBlockTracker().stopTracking(Blocks.NETHER_PORTAL);
        if (_sweepTracking) {
            ObtainSweep.track(mod, false);
            _sweepTracking = false;
        }
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectBlazeRodsTask;
    }

    @Override
    protected String toHudString() {
        return "Hunting Blazes for " + HudText.count(_count, "Blaze Rod");
    }

    @Override
    protected String toDebugStringName() {
        return "Collect " + _count + " blaze rods";
    }

    // the buddy's fork: not while running or with a blaze close by, see BlazeFightRules.holdPickup
    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        // (a rod a step or two off is taken whatever is about: two lay 2.4 off in the door for six game minutes, the corner holding
        // the pickup back and the fight never giving the lure its turn, corner19 run 6)
        var me = mod.getPlayer();
        // (Tuning route_exit_first: the order's rods in the bag, no more walks to rods: the pickups held the buddy at the spawner
        // to 17 rods, route-25 run 4)
        if (exitFirstDue(mod)) return true;
        // (the buddy's fork: none while shut in the brew box, a walk to a rod is a way out through its wall)
        if (_brewBox != null && _brewBox.holds(mod)) return true;
        if (_healBox != null && _healBox.holds(mod)) return true;
        // (the buddy's fork, Tuning box_home: while the box holds, a rod in it always, one outside by a trip out of it,
        // BoxHomeRules.rodLeft and tripEnd; the camp's walk takes the buddy straight back)
        if (me != null && homeHolds()) return !homeRodFetch(mod, me);
        // (Tuning fireproof_rush: each rod at once under the rush, only a blaze in bite's reach or a run holds it. the nearest
        // blaze read now: the fight does not scan while the pickup walks)
        if (me != null && BlazeFight.rush(me) != FightOpenRules.Rush.OFF) {
            return FightOpenRules.holdsPickup(_fight.mode() == BlazeFightRules.Mode.RUN, nearestBlazeNow(mod, me));
        }
        // (from a standing pillbox: a rod in the box always, one outside it only with no blaze within PILLBOX_QUIET. six walks out
        // for rods in one run, the last two 25 hp, straight-bent-g run 4)
        if (me != null && _pillbox != null && _pillboxCornered) {
            Vec3 c = Vec3.atBottomCenterOf(_pillbox.cell());
            boolean inBox = mod.getEntityTracker().getClosestItemDrop(me.position(), Items.BLAZE_ROD)
                    .filter(d -> d.position().distanceTo(c) <= PILLBOX_RADIUS).isPresent();
            if (inBox) return false;
            if (_fight.nearestBlaze() <= adris.altoclef.util.helpers.Tuning.get("pillbox_quiet", PILLBOX_QUIET)) return true;
            // (and none out there once a trip out has run its time, steering 35: the pickup carried two of those trips on)
            if (_fight.tripOver()) return true;
        }
        // (Tuning rod_fetch: only with no climb to it. the near rods lay on a ledge two up where the blazes die, and the one trip
        // up there that went through this rule died at the rod's own spot, piece2fix-4 run 4; the lure's fetch has the tests)
        boolean noClimb = adris.altoclef.util.helpers.Tuning.get("rod_fetch", 0) <= 0;
        if (me != null && mod.getEntityTracker().getClosestItemDrop(me.position(), Items.BLAZE_ROD)
                .filter(d -> d.distanceTo(me) <= ROD_STEP && (noClimb || d.getY() <= me.getY() + ROD_CLIMB)).isPresent()) return false;
        // (the buddy's fork, Tuning fireproof_reach: under its own potion the pickup waits only for a blaze within bite's reach. the
        // balls do nothing then, and rods lay out while a blaze hovered within five, piece2side-2 run 1)
        if (me != null && BlazeFight.fireproofReach(me) > 0 && _fight.mode() != BlazeFightRules.Mode.RUN) {
            return _fight.nearestBlaze() <= BlazeFight.BITE_RANGE;
        }
        // (the buddy's fork, Tuning rod_fetch_fireproof, off by default; steering 146.2b and his remark M-16085c61: under fire
        // resistance a rod that has lain ROD_OLD_TICKS or more is fetched though the corner holds, with no blaze within the
        // pickup's clear range and none of a climb. the fireballs do nothing then, and by a corner camp the rods lay till they
        // despawned: 87 of the 533 rods lost on 10 Nov, all at five minutes, "rods fetched 0". rod_fetch, the lure's own fetch
        // without the potion, was rejected on 6 Nov)
        if (me != null && rodFetchFireproofOn() && _fight.mode() != BlazeFightRules.Mode.RUN
                && BlazeFight.fireResTicks(me) >= ROD_OLD_FR_TICKS && _fight.nearestBlaze() > BlazeFightRules.PICKUP_CLEAR_RANGE) {
            java.util.Optional<net.minecraft.world.entity.item.ItemEntity> old = mod.getEntityTracker().getClosestItemDrop(me.position(), Items.BLAZE_ROD)
                    .filter(d -> d.getAge() >= ROD_OLD_TICKS && d.distanceTo(me) <= ROD_OLD_RANGE && d.getY() <= me.getY() + ROD_CLIMB);
            if (old.isPresent()) {
                // (one line a rod, for the readers: the rule's own count)
                if (old.get().getId() != _oldRodLogged) {
                    _oldRodLogged = old.get().getId();
                    Debug.logInternal(String.format(java.util.Locale.ROOT, "rods: fetching a rod lying %d s, %.1f off, under the potion%s",
                            old.get().getAge() / 20, old.get().distanceTo(me), _fight.cornerHold() ? ", the corner held" : ""));
                }
                return false;
            }
        }
        // (and while the corner holds: the lure fetches the rods near it on a leash; the pickup's walk has none)
        // (Tuning open_attack: not while it holds, there is no lure to fetch them)
        return BlazeFightRules.holdPickup(_fight.mode() == BlazeFightRules.Mode.RUN, _fight.nearestBlaze()) || (_fight.cornerHold() && !_fight.open());
    }

    // (Tuning rod_fetch_fireproof) a rod that old, within this far, with this much of the effect left
    static final int ROD_OLD_TICKS = 1200;
    static final double ROD_OLD_RANGE = 16;
    static final int ROD_OLD_FR_TICKS = 400;

    private int _oldRodLogged = -1;

    static boolean rodFetchFireproofOn() {
        return adris.altoclef.util.helpers.Tuning.get("rod_fetch_fireproof", 0) > 0;
    }

    // the buddy's fork, Tuning camp_dry (game minutes, 0 off): a corner camp with no rod in that long while a blaze is within
    // CAMP_DRY_NEAR is picked again without a corner, so a pillbox. the corners at two fortresses of set a gave no rod in
    // twelve minutes with five blazes within 8, run after run and block after block (6 Nov 2026: bent-n-ap-1, door-2,
    // piece2ap-1, piece2pill-1 at 3553 67 1211; bent-n-rm-1, door-1 at 4482 64 -1198)
    static final double CAMP_DRY_NEAR = 16;
    private long _campPickedAt = -1;
    private long _lastRodAt = -1;
    private int _lastRodCount;
    private boolean _noCorner;

    private void noteRods(AltoClef mod) {
        int n = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);
        if (n > _lastRodCount) _lastRodAt = mod.getWorld().getGameTime();
        _lastRodCount = n;
    }

    // (Tuning camp_stall_rods) the blazes within CampStallRules.PROGRESS_REACH of the spawner, watched by reference (the entity
    // tracker lists the living only), and the last tick one of them was seen dying within that reach. every tick of the task,
    // a pickup's too
    private final java.util.Map<Integer, Blaze> _nearWatched = new java.util.HashMap<>();
    private BlockPos _nearWatchedFor;
    private long _blazeKillNearAt = -1;

    private void noteBlazeKills(AltoClef mod) {
        if (_foundBlazeSpawner == null || mod.getWorld() == null) {
            _nearWatched.clear();
            _nearWatchedFor = null;
            return;
        }
        if (!_foundBlazeSpawner.equals(_nearWatchedFor)) {
            _nearWatched.clear();
            _nearWatchedFor = _foundBlazeSpawner.immutable();
            _blazeKillNearAt = -1;
        }
        Vec3 c = Vec3.atCenterOf(_nearWatchedFor);
        double reach = adris.altoclef.util.helpers.CampStallRules.PROGRESS_REACH;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (b.isAlive() && b.position().distanceTo(c) <= reach) _nearWatched.putIfAbsent(b.getId(), b);
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // the tracker rebuilds on another thread sometimes, the next tick sees them
        }
        for (java.util.Iterator<Blaze> it = _nearWatched.values().iterator(); it.hasNext(); ) {
            Blaze b = it.next();
            if (b.isDeadOrDying()) {
                if (b.position().distanceTo(c) <= reach) _blazeKillNearAt = mod.getWorld().getGameTime();
                it.remove();
            } else if (b.isRemoved() || b.position().distanceTo(c) > reach + 4) {
                it.remove();
            }
        }
    }

    // (camp_stall_rods) the last rod picked up or blaze killed near the spawner, game ticks (below 0: none yet)
    private long campProgressAt() {
        return Math.max(_lastRodAt, _blazeKillNearAt);
    }

    private void campDry(AltoClef mod) {
        double dry = adris.altoclef.util.helpers.Tuning.get("camp_dry", 0);
        if (dry <= 0 || _noCorner || _campSpotFor == null || _pillbox != null || _fight.corner() == null || _campFireproof) return;
        long now = mod.getWorld().getGameTime();
        long since = Math.max(_lastRodAt, _campPickedAt);
        if (since < 0 || now - since < dry * 1200 || now < since) return;
        if (_fight.nearestBlaze() > CAMP_DRY_NEAR) return;
        Debug.logInternal("blaze camp: no rod at the corner " + (_campSpot == null ? "" : _campSpot.toShortString() + " ") + "in " + dry
                + " game min with a blaze within " + String.format(java.util.Locale.ROOT, "%.0f", _fight.nearestBlaze()) + ", the camp picked again without a corner");
        _noCorner = true;
        _campSpotFor = null;
        _campSpot = null;
        _lure = null;
        _fight.corner(null);
    }

    // the walk round to a standing pillbox's open side, at most this long in one go (ticks), and the box it gave up on
    static final long DOOR_WALK_TICKS = 400;
    private long _doorWalkSince = -1;

    // the fire by the spawner that is being put out, the ticks spent on it, and the fires left as out of reach
    static final int FIRE_TICKS = 200;
    private BlockPos _fireAt;
    private int _fireTicks;
    private final java.util.Set<BlockPos> _fireLeft = new java.util.HashSet<>();
    private final FireWalk _fireWalk = new FireWalk();

    /**
     * A fire whose walk leads out of the camp is left for a while. Out of the camp's radius the walk back to it comes first, inside it
     * the fire again: "Going to blaze spawner" and "Clearing fire" by turns, a fire four below the camp, three to six minutes of the
     * potion in three of twelve anchor runs (25 Dec 2026). A fire in reach from the camp is put out as before.
     */
    static final class FireWalk {
        static final int LEFT_TICKS = 60 * 20;
        private final java.util.Map<BlockPos, Long> left = new java.util.HashMap<>();
        private BlockPos at;

        /** The fire put out this tick at the camp, null with none. */
        void to(BlockPos fire) {
            at = fire;
        }

        /** This tick the buddy is out of the camp: true when a fire was being put out until now, which is left from here. */
        boolean outOfCamp(long now) {
            if (at == null) return false;
            left.put(at, now);
            at = null;
            return true;
        }

        boolean left(BlockPos fire, long now) {
            Long since = left.get(fire);
            if (since == null) return false;
            if (now >= since && now - since < LEFT_TICKS) return true;
            left.remove(fire);
            return false;
        }
    }

    private BlazePillboxTask _doorGaveUp;

    // the last standing pillbox's open side (its door, else its look out), the fire-proof camp once its potion is drunk
    private BlockPos _fireproofSpot;
    // a box's open side farther than this from the spawner (flat) is no camp of that spawner
    static final double FIREPROOF_SPOT_RANGE = 12;

    // the fire-proof camp's walk to the spawner's top at most this long before the box's open side (ticks): the top behind the
    // buddy's own tunnels kept the walk and the chase in turns for eleven minutes, Ari
    static final long FIREPROOF_WALK_TICKS = 600;

    private void fireproofFallback(AltoClef mod) {
        if (adris.altoclef.util.helpers.Tuning.get("fireproof_top", 0) <= 0) return;
        if (!_campFireproof || _campSpot != null || _fireproofSpot == null || _foundBlazeSpawner == null || _campPickedAt < 0) return;
        if (_foundBlazeSpawner.above().closerToCenterThan(mod.getPlayer().position(), CAMP_RADIUS)) return;
        long now = mod.getWorld().getGameTime();
        if (now - _campPickedAt < FIREPROOF_WALK_TICKS || now < _campPickedAt) return;
        if (Math.hypot(_fireproofSpot.getX() - _foundBlazeSpawner.getX(), _fireproofSpot.getZ() - _foundBlazeSpawner.getZ()) > FIREPROOF_SPOT_RANGE) return;
        _campSpot = _fireproofSpot;
        Debug.logInternal("blaze camp: fire-proof, the spawner's top not reached in " + FIREPROOF_WALK_TICKS / 20 + " s, at the pillbox's open side " + _campSpot.toShortString());
    }

    // ---- the buddy's fork, Tuning fireproof_rush (FightOpenRules, off by default, steering 94): the rush under fire resistance

    // the rush as of the last tick, the rods in the bag then, and the stands by the spawner (null when the camp is not the
    // rush's), the one taken and the ticks spent walking to it (a fight or a pickup in between does not count)
    private FightOpenRules.Rush _rush = FightOpenRules.Rush.OFF;
    private int _rushRods = -1;
    private List<int[]> _rushStands;
    private int _rushStand;
    private long _rushWalkTicks;

    // every tick of the task, a pickup's too: the rush's state and its lines, and fire walkable for the pathfinder while it is on
    private void rushTick(AltoClef mod) {
        var me = mod.getPlayer();
        if (me == null || mod.getWorld() == null) return;
        boolean on = FightOpenRules.rushOn();
        FightOpenRules.Rush r = BlazeFight.rush(me);
        baritone.altoclef.AltoClefSettings.getInstance().walkThroughFire(FightOpenRules.fireWalkable(r));
        int rods = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);
        if (r != _rush) {
            int left = BlazeFight.fireResTicks(me);
            int potions = BlazeFight.fireResPotions(me);
            if (r == FightOpenRules.Rush.OFF) {
                Debug.logInternal("rush: off (" + FightOpenRules.offWhy(on, left, potions) + "), " + rods + " rods");
            } else if (r == FightOpenRules.Rush.REDRINK) {
                Debug.logInternal("rush: " + BlazeFight.effectLeft(me) + " of the effect left, the potion goes down again as before ("
                        + potions + " left), fire not walked through meanwhile");
            } else if (_rush == FightOpenRules.Rush.OFF) {
                Debug.logInternal("rush: on, " + BlazeFight.effectLeft(me) + " of fire resistance, " + potions + " potions left, " + rods + " rods"
                        + (_foundBlazeSpawner != null ? ", the spawner at " + _foundBlazeSpawner.toShortString() : ", no spawner known yet"));
            } else {
                Debug.logInternal("rush: on again, " + BlazeFight.effectLeft(me) + " of fire resistance, " + potions + " potions left");
            }
            _rush = r;
        }
        if (r != FightOpenRules.Rush.OFF && _rushRods >= 0 && rods > _rushRods) {
            Debug.logInternal("rush: a rod, " + rods + " in the bag, " + BlazeFight.effectLeft(me) + " of the effect left");
        }
        _rushRods = rods;
    }

    // the nearest live blaze to the buddy as the tracker has it now (the fight's last scan when the tracker is being rebuilt)
    private double nearestBlazeNow(AltoClef mod, net.minecraft.world.entity.player.Player me) {
        double best = Double.POSITIVE_INFINITY;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (b.isAlive()) best = Math.min(best, b.distanceTo(me));
            }
        } catch (java.util.ConcurrentModificationException e) {
            return _fight.nearestBlaze();
        }
        return best;
    }

    // "fire resistance: on, N s" when the effect begins (its duration then), "fire resistance: off" when it ends
    private void fireResSays(AltoClef mod) {
        var me = mod.getPlayer();
        if (me == null) return;
        var fr = me.getEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE);
        boolean on = fr != null;
        if (on == _fireResWas) return;
        _fireResWas = on;
        if (on) Debug.logInternal("fire resistance: on, " + fr.getDuration() / 20 + " s");
        else Debug.logInternal("fire resistance: off");
    }

    // the nearest live blaze in the buddy's line of sight within RouteRules.DRINK_SIGHT (infinite with none): Tuning
    // route_drink_ready's blaze that can be fought
    private double nearestSeenBlaze(AltoClef mod, net.minecraft.world.entity.player.Player me) {
        double best = Double.POSITIVE_INFINITY;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (!b.isAlive()) continue;
                double d = b.distanceTo(me);
                if (d <= adris.altoclef.util.helpers.RouteRules.DRINK_SIGHT && d < best && me.hasLineOfSight(b)) best = d;
            }
        } catch (java.util.ConcurrentModificationException e) {
            return Double.POSITIVE_INFINITY;
        }
        return best;
    }

    private int[] rushStandCell() {
        return _rushStands.get(Math.min(_rushStand, _rushStands.size() - 1));
    }

    private BlockPos rushStandPos() {
        int[] c = rushStandCell();
        return new BlockPos(c[0], c[1], c[2]);
    }

    // the camp spot of the stand taken: null for the spawner's top (the camp by the spawner as fpcamp's), else the cell
    private BlockPos rushStandSpot() {
        BlockPos p = rushStandPos();
        return p.equals(_foundBlazeSpawner.above()) ? null : p;
    }

    // the walk to the rush's stand, each tick it runs: true when it was given up this tick and the next stand taken
    private boolean rushWalk() {
        if (_rushStands == null || !_campFireproof || _foundBlazeSpawner == null || !_foundBlazeSpawner.equals(_campSpotFor)) return false;
        if (++_rushWalkTicks < FightOpenRules.RUSH_WALK_TICKS) return false;
        _rushWalkTicks = 0;
        // (Tuning camp_step_in: its stands walked as the rush's; the last one not reached either, back to the open side)
        if (stepInCamp()) {
            BlockPos was = rushStandPos();
            if (_rushStand + 1 >= _rushStands.size() || _fireproofSpot == null) {
                _rushStands = null;
                _campSpot = _fireproofSpot;
                Debug.logInternal("camp step in: the stand at " + was.toShortString() + " not reached in " + FightOpenRules.RUSH_WALK_TICKS / 20
                        + " s, no other stand by the spawner, back to the open side" + (_campSpot != null ? " " + _campSpot.toShortString() : ""));
                return true;
            }
            _rushStand++;
            _campSpot = rushStandPos();
            Debug.logInternal("camp step in: the stand at " + was.toShortString() + " not reached in " + FightOpenRules.RUSH_WALK_TICKS / 20 + " s, at "
                    + rushStandPos().toShortString() + " next (stand " + (_rushStand + 1) + " of " + _rushStands.size() + ")");
            return true;
        }
        if (_rushStand + 1 >= _rushStands.size()) {
            Debug.logInternal("rush: the stand at " + rushStandPos().toShortString() + " not reached in " + FightOpenRules.RUSH_WALK_TICKS / 20
                    + " s, no other stand by the spawner, the walk goes on");
            return false;
        }
        BlockPos was = rushStandPos();
        _rushStand++;
        _campSpot = rushStandSpot();
        Debug.logInternal("rush: the stand at " + was.toShortString() + " not reached in " + FightOpenRules.RUSH_WALK_TICKS / 20 + " s, at "
                + rushStandPos().toShortString() + " next (stand " + (_rushStand + 1) + " of " + _rushStands.size() + ")");
        return true;
    }

    // ---- the buddy's fork, Tuning camp_step_in (CampStepIn, off by default, 17 Nov 2026): the fire-proof camp steps in

    // the camp pick (its _campPickedAt) whose camp stepped in, once a camp, and the stands it took (the rush's fields hold them)
    private long _stepInPick = Long.MIN_VALUE;
    private List<int[]> _stepInStands;

    // the stands taken are camp_step_in's, not the rush's
    private boolean stepInCamp() {
        return _rushStands != null && _rushStands == _stepInStands;
    }

    // at the camp with no blaze in reach this tick (the wait): after CampStepIn.DRY_TICKS at the fire-proof camp of the open side
    // with no rod, no blaze gone after and no new camp, the camp is a stand by the spawner (CampStepIn.stands), walked to and
    // given up for the next as the rush's stands are (rushWalk)
    private void campStepIn(AltoClef mod) {
        if (!adris.altoclef.util.helpers.CampStepIn.on() || _foundBlazeSpawner == null || !_foundBlazeSpawner.equals(_campSpotFor)
                || _rushStands != null || _campPickedAt < 0) return;
        var me = mod.getPlayer();
        if (me == null || mod.getWorld() == null || mod.getClientBaritone().getPlayerContext() == null) return;
        long now = mod.getWorld().getGameTime();
        long since = Math.max(Math.max(_lastRodAt, _campPickedAt), _fight.killAt());
        long dry = now < since ? 0 : now - since;
        boolean openSide = _campFireproof && _campSpot != null && _campSpot.equals(_fireproofSpot);
        int effect = BlazeFight.fireResTicks(me);
        // (Tuning potion_step_in, off by default: under a short potion a clock of its own, from the last rod, the last hit on a
        // blaze, the camp's pick or the potion's start; not from the fight's last KILL tick, as 85 s of KILL standing still with
        // no path to a hovering blaze counted as not dry. CampStepIn.due)
        boolean potion = adris.altoclef.util.helpers.CampStepIn.potionOn();
        boolean shortPotion = potion && adris.altoclef.util.helpers.CampStepIn.shortPotion(effect, _potionFull);
        long potionSince = Math.max(Math.max(_lastRodAt, _campPickedAt), Math.max(_blazeHitAt, _potionAt));
        long potionDry = now < potionSince ? 0 : now - potionSince;
        if (!adris.altoclef.util.helpers.CampStepIn.due(true, potion, shortPotion, openSide, true, _stepInPick == _campPickedAt, _potionOut,
                effect, dry, potionDry)) return;
        _stepInPick = _campPickedAt;
        Cells cells = CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        List<int[]> stands = adris.altoclef.util.helpers.CampStepIn.stands(cells, _foundBlazeSpawner.getX(), _foundBlazeSpawner.getY(),
                _foundBlazeSpawner.getZ(), _campSpot.getX(), _campSpot.getY(), _campSpot.getZ());
        String why = "no blaze in reach at the open side " + _campSpot.toShortString() + " for " + (shortPotion ? potionDry : dry) / 20 + " s with " + _fight.around()
                + " about, " + BlazeFight.effectLeft(me) + " of fire resistance";
        if (stands.isEmpty()) {
            Debug.logInternal("camp step in: " + why + "; no stand by the spawner " + _foundBlazeSpawner.toShortString() + " fits, the camp stays");
            return;
        }
        BlockPos open = _campSpot;
        _rushStands = stands;
        _stepInStands = stands;
        _rushStand = 0;
        _rushWalkTicks = 0;
        _campSpot = rushStandPos();
        if (shortPotion) {
            Debug.logInternal("blaze camp: potion step in, " + BlazeFight.effectLeft(me) + " of fire resistance left, no rod and no hit on a blaze for "
                    + potionDry / 20 + " s at the open side " + open.toShortString() + " with " + _fight.around() + " about; the stand at "
                    + _campSpot.toShortString() + " by the spawner " + _foundBlazeSpawner.toShortString() + " (stand 1 of " + stands.size() + ")");
            return;
        }
        Debug.logInternal("camp step in: " + why + "; the stand at " + _campSpot.toShortString() + " by the spawner "
                + _foundBlazeSpawner.toShortString() + " (stand 1 of " + stands.size() + ")");
    }

    // ---- the buddy's fork, Tuning potion_step_in (CampStepIn, off by default, 25 Nov 2026): the step-in under a short potion

    // the fire resistance ticks at the last look (-1: no look yet), the full length of the potion on (CampStepIn.fullTicks) and
    // the game tick it began, the buddy's last hit on a blaze, and whether the buddy left a stand under this potion: no step-in
    // again till a new potion is on, and only a biting blaze fought while the effect lasts
    private int _potionWas = -1;
    private int _potionFull;
    private long _potionAt = -1;
    private long _blazeHitAt = -1;
    private boolean _potionOut;

    // each tick with the switch on: a new potion (CampStepIn.newPotion) starts its clock and lifts the bar of a stand left; a
    // blaze hurt with the buddy as its damage's source (the damage event the client gets, as the hurt watch of
    // PlayerExtraController reads it) is a hit now, by sword or bow
    private void potionWatch(AltoClef mod) {
        var me = mod.getPlayer();
        if (me == null || mod.getWorld() == null) return;
        long now = mod.getWorld().getGameTime();
        int ticks = BlazeFight.fireResTicks(me);
        if (adris.altoclef.util.helpers.CampStepIn.newPotion(_potionWas, ticks)) {
            _potionAt = now;
            _potionOut = false;
        }
        _potionFull = adris.altoclef.util.helpers.CampStepIn.fullTicks(_potionWas, ticks, _potionFull);
        _potionWas = ticks;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (b.hurtTime <= 0) continue;
                var source = b.getLastDamageSource();
                if (source != null && source.getEntity() == me) {
                    _blazeHitAt = now;
                    break;
                }
            }
        } catch (java.util.ConcurrentModificationException e) {
            // the tracker being rebuilt: the next tick looks again
        }
    }

    // at a step-in stand (or on the walk to one) under a short potion with CampStepIn.POTION_OUT_TICKS or less left and no fire
    // resistance potion in the bag to go down next: the camp is the open side again, as when no stand is reached (rushWalk), so
    // the camp's own walk takes the buddy there, out of the spawner's spawn area before the crowd by it is no longer harmless.
    // at the effect's end the camp is picked again as without the switch
    private void potionOut(AltoClef mod) {
        if (!adris.altoclef.util.helpers.CampStepIn.potionOn()) return;
        var me = mod.getPlayer();
        if (me == null) return;
        boolean steppedIn = stepInCamp() && _fireproofSpot != null && _foundBlazeSpawner != null && _foundBlazeSpawner.equals(_campSpotFor);
        if (!steppedIn) return;
        int effect = BlazeFight.fireResTicks(me);
        if (!adris.altoclef.util.helpers.CampStepIn.leaves(true, true, adris.altoclef.util.helpers.CampStepIn.shortPotion(effect, _potionFull),
                effect, BlazeFight.fireResPotions(me))) return;
        BlockPos stand = _campSpot;
        _rushStands = null;
        _campSpot = _fireproofSpot;
        _potionOut = true;
        Debug.logInternal("blaze camp: potion out, " + BlazeFight.effectLeft(me) + " of fire resistance left and none in the bag, "
                + blazesWithin(mod, me, 8) + " blazes within 8; from the stand at " + (stand == null ? "the spawner" : stand.toShortString())
                + " back to the open side " + _campSpot.toShortString());
    }

    // the stand left under the potion and its effect still on: the fight takes only a biting blaze (BlazeFight.building)
    private boolean potionLeaving(AltoClef mod) {
        return _potionOut && BlazeFight.fireResTicks(mod.getPlayer()) > 0;
    }

    // the live blazes the tracker has within r of the buddy (those counted so far while the tracker is being rebuilt)
    private int blazesWithin(AltoClef mod, net.minecraft.world.entity.player.Player me, double r) {
        int n = 0;
        try {
            for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (b.isAlive() && b.distanceTo(me) <= r) n++;
            }
        } catch (java.util.ConcurrentModificationException e) {
            return n;
        }
        return n;
    }

    // ---- the buddy's fork, Tuning box_home (BoxHomeRules): the box as home

    // each tick: whether the standing box holds the buddy; while it does its cell is marked for the wander guard (BoxGuard, on
    // with box_home) and a rod trip that is back in the box is said
    private void homeTick(AltoClef mod) {
        boolean stands = _pillbox != null && _pillboxCornered;
        _homeHolds = adris.altoclef.util.helpers.BoxHomeRules.on()
                && adris.altoclef.util.helpers.BoxHomeRules.holds(stands, mod.getItemStorage().getItemCount(Items.BLAZE_ROD), _count);
        BlazePillboxTask box = stands ? _pillbox : null;
        if (_homeSaidFor != box) {
            _homeSaidFor = box;
            _homeSaid.clear();
            _rodsLetGo.clear();
            _rodLeftSaid.clear();
        }
        if (!homeHolds() || mod.getPlayer() == null) {
            _trip = null;
            _tripAt = -1;
            _tripBackFrom = -1;
            return;
        }
        long now = mod.getWorld().getGameTime();
        adris.altoclef.util.helpers.BoxGuard.mark(_pillbox.cell(), now);
        homeBack(mod, now);
    }

    // a trip over and the buddy in the box again: said once, when it was seen out of it
    private void homeBack(AltoClef mod, long now) {
        if (_tripBackFrom < 0 || _trip != null || mod.getPlayer() == null || !_pillbox.holds(mod.getPlayer().blockPosition())) return;
        if (_tripOut) Debug.logInternal("box home: back in the box after the rod, " + Math.max(0, now - _tripBackFrom) / 20 + " s out");
        _tripBackFrom = -1;
        _tripOut = false;
    }

    // the box holds the buddy: as of this tick's homeTick, and the box still standing (a box given up or replaced later in the
    // tick, or since the last one, holds nothing)
    private boolean homeHolds() {
        return _homeHolds && _pillbox != null && _pillboxCornered;
    }

    // an errand of the camp skipped while the box holds, said once per box and errand (the words before " at ")
    private void homeSkip(String what) {
        if (_pillbox == null) return;
        int at = what.indexOf(" at ");
        if (_homeSaid.add(at < 0 ? what : what.substring(0, at))) {
            Debug.logInternal("box home: " + what + " skipped, the box at " + _pillbox.cell().toShortString() + " holds");
        }
    }

    // the pickup's rods while the box holds (asked once a tick by shouldAvoidPickingUp, the pickup's ticks too): the pickup walks
    // to the closest rod, so that one is judged. one in the box's cells is always taken; one outside by a trip out of the box
    // (BoxHomeRules.rodLeft), which goes on till BoxHomeRules.tripEnd says over, whatever the next tick's gate says (B:2's
    // pickup and lure took turns every tick). one rod per trip; a trip over leaves the camp's walk to take the buddy home
    private boolean homeRodFetch(AltoClef mod, net.minecraft.world.entity.LivingEntity me) {
        long now = mod.getWorld().getGameTime();
        int rods = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);
        boolean in = _pillbox.holds(me.blockPosition());
        Optional<net.minecraft.world.entity.item.ItemEntity> closest = mod.getEntityTracker().getClosestItemDrop(me.position(), Items.BLAZE_ROD);
        if (_trip != null) {
            if (!in) _tripOut = true;
            _tripBestHp = Math.max(_tripBestHp, me.getHealth());
            boolean gone = !_trip.isAlive() || _trip.getItem().isEmpty();
            String end = adris.altoclef.util.helpers.BoxHomeRules.tripEnd(gone, rods > _tripRods, !gone && rodBurning(mod, _trip),
                    gone || mod.getEntityTracker().isEntityReachable(_trip),
                    me.getHealth() < _tripBestHp - adris.altoclef.util.helpers.BoxHomeRules.HIT, now - _tripAt);
            if (end == null) {
                // (on to this rod, or to one in the box on the way; another closer rod outside waits this tick)
                return closest.isEmpty() || closest.get().getId() == _trip.getId() || _pillbox.holds(BlockPos.containing(closest.get().position()));
            }
            Debug.logInternal(String.format(java.util.Locale.ROOT, "box home: the rod trip over (%s) after %.1f s at %.1f hp, %s",
                    end, Math.max(0, now - _tripAt) / 20.0, me.getHealth(), in ? "in the box" : "back to the box"));
            if (adris.altoclef.util.helpers.BoxHomeRules.letGoAfter(end)) _rodsLetGo.add(_trip.getId());
            if (end.equals("hit")) _tripHitAt = now;
            _tripBackFrom = _tripAt;
            _trip = null;
            _tripAt = -1;
            homeBack(mod, now);
        }
        if (closest.isEmpty()) return true;
        net.minecraft.world.entity.item.ItemEntity rod = closest.get();
        Vec3 at = rod.position();
        if (_pillbox.holds(BlockPos.containing(at))) return true;
        BlockPos cell = _pillbox.cell();
        double flat = Math.hypot(at.x - (cell.getX() + 0.5), at.z - (cell.getZ() + 0.5));
        double up = at.y - cell.getY();
        double blaze = Double.POSITIVE_INFINITY;
        for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
            if (b.isAlive()) blaze = Math.min(blaze, Math.min(b.distanceTo(me), b.distanceTo(rod)));
        }
        String why = adris.altoclef.util.helpers.BoxHomeRules.rodLeft(flat, up, rodBurning(mod, rod), _rodsLetGo.contains(rod.getId()), in,
                me.getHealth(), blaze, adris.altoclef.util.helpers.FireRes.has(me), now - _tripHitAt);
        if (why != null) {
            homeRodLeft(rod, why, flat, up, me.getHealth(), blaze, now);
            return false;
        }
        _trip = rod;
        _tripAt = now;
        // (the fight's ban on placing at the feet and up is its own: a rod two up is a pillar step, and the fight's last tick
        // may have been a KILL)
        _fight.idle();
        _tripBestHp = me.getHealth();
        _tripRods = rods;
        _tripOut = false;
        _tripBackFrom = -1;
        Debug.logInternal(String.format(java.util.Locale.ROOT, "box home: out for a rod at %s, %.1f from the box, %.1f up, %.1f hp, the nearest blaze %s",
                BlockPos.containing(at).toShortString(), flat, up, me.getHealth(), blaze == Double.POSITIVE_INFINITY ? "none" : String.format(java.util.Locale.ROOT, "%.1f off", blaze)));
        return true;
    }

    // why a rod outside the box is left, said once per rod and reason (the box's own state, out of it, is not said)
    private void homeRodLeft(net.minecraft.world.entity.item.ItemEntity rod, String why, double flat, double up, float hp, double blaze, long now) {
        if (why.equals("out of the box") || !_rodLeftSaid.add(rod.getId() + " " + why)) return;
        String detail = switch (why) {
            case "on fire" -> "on fire, it burns";
            case "let go" -> "let go after its trip";
            case "far" -> String.format(java.util.Locale.ROOT, "%.1f from the box", flat);
            case "high" -> String.format(java.util.Locale.ROOT, "%.1f up", up);
            case "low" -> String.format(java.util.Locale.ROOT, "%.1f down", -up);
            case "hp" -> String.format(java.util.Locale.ROOT, "%.1f hp", hp);
            case "blaze" -> String.format(java.util.Locale.ROOT, "a blaze %.1f off", blaze);
            case "hit" -> "a hit " + Math.max(0, now - _tripHitAt) / 20 + " s ago";
            default -> why;
        };
        Debug.logInternal("box home: a rod at " + BlockPos.containing(rod.position()).toShortString() + " left (" + detail + ")");
    }

    // a rod burning, or in fire or lava: it is gone within ticks
    private static boolean rodBurning(AltoClef mod, net.minecraft.world.entity.item.ItemEntity rod) {
        if (rod.isOnFire() || rod.isInLava()) return true;
        BlockPos p = BlockPos.containing(rod.position());
        var state = mod.getWorld().getBlockState(p);
        return state.is(net.minecraft.tags.BlockTags.FIRE) || state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
    }

    // the heal wait in the box sealed (BoxHomeRules.sealHeal): a BrewBoxTask in heal mode walls the look out from inside, the
    // buddy waits in the back cell while the food chain eats, and the wall is broken again (BrewBoxTask.Stage.HEAL)
    private Task sealHealStart(AltoClef mod) {
        if (_healBox != null || !homeHolds()) return null;
        var me = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        if (me == null || (now < _healRetryAt && _healRetryAt - now <= HEAL_RETRY_TICKS)) return null;
        boolean brewBusy = _brewBox != null && _brewBox.active();
        int[][] cells = _pillbox.brewCells();
        if (cells == null) return null;
        // (the look out's column, two blocks at least; the plan's own count is checked as it is made)
        if (!adris.altoclef.util.helpers.BoxHomeRules.sealHeal(true, true, _pillbox.holds(me.blockPosition()), brewBusy,
                BlazePillboxTask.blocksInBag(mod), 2)) return null;
        _healBox = BrewBoxTask.heal(_foundBlazeSpawner, cells);
        _healBeganHp = me.getHealth();
        Debug.logInternal(String.format(java.util.Locale.ROOT, "box home: sealed heal begun at %s, %.1f hp", _pillbox.cell().toShortString(), me.getHealth()));
        setDebugState("Sealing the box to heal");
        return _healBox;
    }

    // the sealed heal's turn, before the fight: its plan, its wall and its wait while the box holds, its wall broken while
    // the buddy is still inside; null gives the tick to the fight (a mob inside, the box broken, low health)
    private Task healStep(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        var me = mod.getPlayer();
        if (_healBox.isFinished(mod)) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "box home: sealed heal done (%s), %.1f hp from %.1f",
                    _healBox.failed() ? "no seal" : _healBox.healWhy(), me == null ? 0 : me.getHealth(), _healBeganHp));
            if (_healBox.failed()) _healRetryAt = now + HEAL_RETRY_TICKS;
            _healBox = null;
            return null;
        }
        // (the box given up or replaced meanwhile: the seal was its look out's)
        if (!(_pillbox != null && _pillboxCornered) && !_healBox.opening()) {
            _healBox.giveUp("the box gone");
            if (!_healBox.opening()) {
                _healBox = null;
                return null;
            }
        }
        if (_healBox.preparing()) {
            setDebugState("Sealing the box to heal");
            return _healBox;
        }
        if (_healBox.holds(mod)) {
            adris.altoclef.util.helpers.BlazeShelter.brewBox(now);
            setDebugState("Healing sealed in the box");
            return _healBox;
        }
        if (_healBox.breakingOut(mod)) {
            setDebugState("Opening the box after the heal");
            return _healBox;
        }
        // (a failed seal breaks what it placed wherever the buddy is: its blocks left standing shut the look out, B:2)
        if (_healBox.unsealing()) {
            setDebugState("Opening the box after a failed seal");
            return _healBox;
        }
        return null;
    }

    private void notePillboxSpot() {
        if (_pillbox == null) return;
        BlockPos door = _pillbox.door();
        _fireproofSpot = door != null ? door : _pillbox.lookout();
    }

    // a rod this close is picked up at any time, see shouldAvoidPickingUp; with rod_fetch on, only one at most this far above
    // the feet (a slab, a step), not on a ledge
    static final double ROD_STEP = 3;
    static final double ROD_CLIMB = 0.6;
}
