package adris.altoclef.chains;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.entity.KillEntityTask;
import adris.altoclef.tasks.movement.CommittedRunTask;
import adris.altoclef.tasks.movement.FleeTask;
import adris.altoclef.util.baritone.GoalFlee;
import adris.altoclef.tasks.movement.HealUpTask;
import adris.altoclef.tasks.movement.IdleTask;
import adris.altoclef.tasks.speedrun.gamer.EndermanNook;
import adris.altoclef.tasks.speedrun.gamer.tasks.CornerWallTask;
import adris.altoclef.tasks.speedrun.gamer.tasks.PerchTask;
import adris.altoclef.tasks.speedrun.gamer.tasks.SkelCoverTask;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.MountRules;
import adris.altoclef.util.helpers.SkelCover;
import adris.altoclef.util.helpers.WitchRules;
import adris.altoclef.util.helpers.WitchShore;
import adris.altoclef.tasks.speedrun.gamer.tasks.WitherGapTask;
import adris.altoclef.util.helpers.WitherGapRules;
import net.minecraft.world.entity.EquipmentSlot;
import adris.altoclef.util.helpers.PearlHuntHook;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Enderman;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.EntityTracker;
import adris.altoclef.tasks.resources.CollectBlazeRodsTask;
import adris.altoclef.util.helpers.BlazeFightRules;
import adris.altoclef.util.helpers.FireRes;
import adris.altoclef.util.helpers.BoxRules;
import adris.altoclef.util.helpers.CombatCommit;
import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatLog;
import adris.altoclef.util.helpers.CombatRules;
import adris.altoclef.util.helpers.RimHold;
import adris.altoclef.util.helpers.EntityHelper;
import adris.altoclef.util.helpers.FightNames;
import adris.altoclef.util.helpers.FoeRules;
import adris.altoclef.util.helpers.LavaShore;
import adris.altoclef.util.helpers.MobFooting;
import adris.altoclef.util.helpers.PerchRules;
import baritone.pathing.movement.CliffAvoidance;
import adris.altoclef.util.helpers.MobReachability;
import adris.altoclef.util.helpers.Provocations;
import adris.altoclef.util.helpers.ReachRules;
import adris.altoclef.util.helpers.RecoverHold;
import adris.altoclef.util.helpers.RunZones;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WeaponPick;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.behavior.IPathingBehavior;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.movement.IMovement;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.utils.BetterBlockPos;
import baritone.api.utils.Dimension;
import baritone.pathing.movement.MovementHelper;
import baritone.utils.BlockStateInterface;
import net.minecraft.core.BlockPos;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// the world half of CombatCommit, for every dimension. MobDefenseChain calls tick() once per game tick (that is the only
// place the machine moves) and then asks what to hold the wheel with. nothing in here hands the wheel back: that is the
// chain's call, and it only does it when the machine says NONE. who counts as a foe in which dimension is FoeRules
final class CombatBrain {

    // the steady priorities of a commitment. above the user task (50) and the food chain (55), same numbers the old
    // kill (65) and flee (80) branches used, so nothing that was ordered against them moved
    static final float FIGHT_PRIORITY = 65;
    static final float RUN_PRIORITY = 80;
    // the heal-up hold: over the user task (50) so it cannot walk us back in, under food collect (55) so a bot with no food
    // can still go and get some
    static final float RECOVER_PRIORITY = 53;
    // the tracker's hostile list does not reach past 16 anyway (it keeps mobs closer than 16), and the warden's boom
    // counts out to 15 (CombatCommit.BOOM_RANGE), so this stays 16 even though a run now calls 12 clear
    private static final double FOE_RANGE = CombatCommit.FOE_RANGE;

    private final CombatCommit _commit = new CombatCommit();
    // this tick's angry hostiles as entities, nearest first (the run goal steers around them)
    private List<Mob> _foeMobs = List.of();
    // (Tuning run_break_line, off) the skeleton kinds of them the buddy is under fire from, nearest first (underFire); the
    // committed run's search prices their lines. empty with the key off
    private List<Mob> _underFire = List.of();
    // (Tuning run_keep_ahead, on) the melee foes close enough to hold the rule, as numbers for the committed run's goal and its
    // search (RunKeepAhead); null with the key off, outside the nether or with none close
    private adris.altoclef.util.helpers.RunKeepAhead.Chase _chase;
    // (Tuning pack_run_early) where each wither skeleton foe stood over the last second, for how fast the pack closes
    private final adris.altoclef.util.helpers.PackRunEarly.Track _packTrack = new adris.altoclef.util.helpers.PackRunEarly.Track();
    // (lines only) what an angry pack of zombified piglins cost and when the run from it came
    // (Tuning zp_pack_guard) the shield for the nearest of the pack before its first blow, and what the last look at the pack said
    private final adris.altoclef.util.helpers.PiglinPack.Guard _piglinGuard = new adris.altoclef.util.helpers.PiglinPack.Guard();
    private adris.altoclef.util.helpers.PiglinPack.Facts _piglins = adris.altoclef.util.helpers.PiglinPack.Facts.NONE;
    private final adris.altoclef.util.helpers.PiglinPack.Episode _piglinEpisode = new adris.altoclef.util.helpers.PiglinPack.Episode();
    // (Tuning drink_hold_contact) this tick's nearest melee foe, null for none (FoodChain's fire resistance hold)
    private Mob _nearestMelee;
    // every blaze the tracker has, calm or not (crowd() keeps the live ones in range). the hostile list only lists the charged ones, so a run steered back into the ones
    // that were just waiting for it to turn around
    private List<Mob> _crowdBlazes = List.of();
    // who the aura may swing at: the fight target and anything in contact that has hit us
    private final Set<Integer> _swingAt = new HashSet<>();
    // (cell_mob_swing) the foes in the buddy's own cell with walls on all four sides: shut in with it, not kept out
    private final Set<Integer> _cellMobs = new HashSet<>();
    private CombatRules.Stance _stance = CombatRules.Stance.CALM;
    private int _meleeNear;
    private int _meleeAround;
    private boolean _shotAt;
    private long _shotUntil = Long.MIN_VALUE / 2;
    // (poison_after_bite) when and in which world the poison was last on, -1 for not since the last reset
    private long _poisonedAt = -1;
    private net.minecraft.world.level.Level _poisonedIn;
    // (bite_finish) the bite under way, and whether it was kept last tick, for the log line
    private final adris.altoclef.util.helpers.BiteFinish.Watch _biteWatch = new adris.altoclef.util.helpers.BiteFinish.Watch();
    private boolean _biteKept;
    // (risk_calm_bite) when the line that the meter's calm opened a meal last went out
    private long _calmMealSaidAt = Long.MIN_VALUE / 2;
    // a melee fight with the target close, the shield is up for its swing (CombatRules.fightShield)
    private boolean _fightShield;
    // a ledge over a lethal drop with a melee foe close: the shield stops the knock that would send us over
    private boolean _rim;
    // (cube_blow_run_hazard) a rim or deep lava near this tick, the two places a cube's knock kills (onRim, lavaClose)
    private boolean _cubeHazard;
    // a run on a rim with a knocker on us: the shield goes up and nothing swings (KillAura.rimGuard), capped by _rimHold
    private int _rimGuardId = -1;
    private final RimHold _rimHold = new RimHold();
    // (rim_wither_run) the stand for one blow of a wither skeleton on a rim, when the last one ended, and the lines' clocks
    private final adris.altoclef.util.helpers.WitherTurnHold _rimTurn = new adris.altoclef.util.helpers.WitherTurnHold();
    private long _rimStoodAt = -1000;
    // (cube_land_guard) the shield for a magma cube coming down on us at an edge, with nothing committed
    private final adris.altoclef.util.helpers.CubeLanding _cubeLanding = new adris.altoclef.util.helpers.CubeLanding();
    private long _rimGoesSaidAt = -1000;
    private long _rimStandSince = -1;
    // (Tuning wither_turn_swing, off) a run that begins with a wither skeleton in reach: the rim's shield guard on it until its
    // swing lands on the shield or the cap, then the run (WitherTurnHold)
    private final adris.altoclef.util.helpers.WitherTurnHold _turnHold = new adris.altoclef.util.helpers.WitherTurnHold();
    private Mode _turnPrevMode = Mode.NONE;
    private static final long STANCE_LOG_GAP = 20;
    private CombatRules.Stance _loggedStance = CombatRules.Stance.CALM;
    private long _stanceLogAt = Long.MIN_VALUE / 2;
    private float _lastHealth = -1;
    private DamageSource _lastSource;
    private long _lastHurtAt = Long.MIN_VALUE / 2;
    // the blaze or skeleton whose projectile last hit us, and when: the hold runs from it (RecoverHold.rerunSource)
    private DamageSource _shotSeen;
    private Mob _shooter;
    private long _shooterAt = Long.MIN_VALUE / 2;
    // projectile hits taken, counted every tick (rangedSource only runs in the hold) for the perch's "a shooter found us up here"
    private DamageSource _shotCounted;
    private int _shots;
    private long _shotTick = PerchRules.Facts.NEVER;
    // the perch task is the same object for the whole perch, a new one each tick would pillar from scratch every time
    private PerchTask _perch;
    private long _perchStart = Long.MIN_VALUE;
    // (Tuning unarmed_no_corner_fight) the wall the run holds behind, one task for each round the machine asks for
    private CornerWallTask _wall;
    private int _wallRound = -1;
    // (Tuning skel_cover) the overworld's cover from skeletons: the hold that says when it is on, its task (one for each stretch
    // in cover), and this tick's look at the skeletons about
    private final SkelCover.Hold _cover = new SkelCover.Hold();
    private SkelCoverTask _coverTask;
    private long _swingsSeen;
    // (pillbox_hold_melee) the buddy stands shut in the cover (asked once a tick with the key on, false otherwise)
    private boolean _shutIn;
    private SkelCoverTask.Seen _seen = SkelCoverTask.Seen.NONE;
    // (skel_cover_dig_first, skel_cover_over_runs) the cover task digs first: its key, or the over-runs cover with a melee mob near
    private boolean _coverDig;
    // (Tuning wither_gap) the gap's task, made with its plan when the gap starts; the wither skeletons it is about (the ones
    // counted at the start and any on us since), the next tick a cell may be looked for, and the run whose "no safe cell" was said
    private WitherGapTask _gapTask;
    // (zp_pack_notch) the slot's task, the next look for one, and the last reason there was none
    private adris.altoclef.tasks.speedrun.gamer.tasks.PackNotchTask _notchTask;
    private long _slotAt = Long.MIN_VALUE / 2;
    private String _slotNo;
    private final Set<Integer> _gapIds = new HashSet<>();
    private long _gapSearchAt = Long.MIN_VALUE / 2;
    private long _gapNoSaid = Long.MIN_VALUE;
    // a cell is looked for at most this often while a run goes on
    private static final long GAP_SEARCH_TICKS = 10;
    private CommittedRunTask _run;
    // (risk_flee) the run as the flee search, one for each run
    private FleeTask _flee;
    // (the repair after smoke7, Tuning risk_flee_keep) the run, by its start tick, whose flee search found its path: it walks that
    // path to its end, and the run said so
    private long _keptRun = Long.MIN_VALUE;
    private long _keptSaid = Long.MIN_VALUE;
    // (risk_flee) the flee goal asked about the buddy's own cell, and the tick it was made: a new one every PROBE_TICKS, for
    // the judge behind it remembers its cells as long as the field's version stands, and blocks change under a long one
    private GoalFlee _fleeProbe;
    private long _fleeProbeAt;
    private static final long PROBE_TICKS = 20;

    // the mob field prices the cell the buddy is in as calm ground, no rim and safe from a knock: where a flee search would
    // end. asked only while the meter is at flee or a run is on (the commitment reads it nowhere else)
    private boolean calmHere(AltoClef mod, LocalPlayer player, long now, adris.altoclef.util.helpers.DangerMeter.Level level) {
        if (level != adris.altoclef.util.helpers.DangerMeter.Level.FLEE && _commit.mode() != Mode.RUN) return false;
        return probe(mod, now).isInGoal(player.blockPosition());
    }

    // the flee goal as the game thread's look at the newest field
    private GoalFlee probe(AltoClef mod, long now) {
        if (_fleeProbe == null || now < _fleeProbeAt || now - _fleeProbeAt >= PROBE_TICKS) {
            _fleeProbe = FleeTask.goal(mod);
            _fleeProbeAt = now;
        }
        _fleeProbe.refresh();
        return _fleeProbe;
    }

    // (S137, a place goal by a safer route; Tuning risk_flee_route) the answer before, and when; when the wait for the
    // walk's search began; and the answer last logged
    private boolean _going;
    private long _goingAt = Long.MIN_VALUE / 2;
    private long _routeWait = -1;
    private Boolean _routeSaid;
    private long _routeSaidAt = Long.MIN_VALUE / 2;
    private static final long ROUTE_SAY_TICKS = 200;
    // why routeGo gave no verdict this tick (null: it gave one, or waits for the walk's search), for the line after a go
    private String _routeWhy;
    // (decision 10, a fight on the way is the piece in hand) the fight on now began on the task's way to its place: the task
    // had the wheel, walking there or at work there, when the commit started it. kept through a chain to the next target,
    // gone with the fight. and the route as the walk left it: the hp expected on the rest of the way and at the goal, whether
    // the goal lies in the danger, and when that was noted
    private boolean _onWay;
    private double _wayRest;
    private double _wayStay;
    private boolean _wayInDanger;
    private long _wayAt = Long.MIN_VALUE / 2;
    // (decision 12) the hp on that way up to the first place a meal fits in calm, and the moves to it; null: no such place
    private double[] _wayToMeal;

    // the meter says flee, and the task is on its way to a place or at work there: whether the buddy goes (RouteRisk). asked
    // only at flee, with no run on, and never at the last ditch (hp less the loss within the meter's horizon at the margin
    // is a run whatever the goal)
    private boolean goalWay(AltoClef mod, LocalPlayer player, long now, adris.altoclef.util.helpers.DangerMeter.Level level) {
        if (level != adris.altoclef.util.helpers.DangerMeter.Level.FLEE || _commit.mode() == Mode.RUN
                || !adris.altoclef.util.helpers.RouteRisk.on()) {
            _routeWait = -1;
            return false;
        }
        boolean going = _going && now >= _goingAt && now - _goingAt <= adris.altoclef.util.helpers.RouteRisk.GOING_TICKS;
        _routeWhy = null;
        // (the repair after smoke6: in a fight, its target's share of the loss only up to its time to kill)
        boolean lastDitch = adris.altoclef.util.helpers.DangerShadow.lastDitch(_commit.mode() == Mode.FIGHT ? _commit.targetId() : -1);
        // (a fight on: whether it is the task's piece in hand, decision 10; a walk: the route)
        boolean go = !lastDitch && (_commit.mode() == Mode.FIGHT ? pieceGo(mod, player, now, going) : routeGo(mod, player, now, going));
        if (lastDitch) _routeWhy = "the last ditch";
        // a go a moment ago and no verdict now, with no fight on: a blink of the walk (a new segment, a replan's search, a
        // tick of another chain) keeps the go till GOING_TICKS after the last real one. smoke5 of S137 step 3: each of its 4
        // goes was a run in the same second, with no line to say why
        boolean kept = !go && !lastDitch && going && _routeWhy != null && _commit.mode() == Mode.NONE;
        if (go) {
            _going = true;
            _goingAt = now;
        } else if (!kept) {
            _going = false;
        }
        if (!go && !kept && _routeWhy != null && Boolean.TRUE.equals(_routeSaid)) {
            // (the go said last is over without a flee: the line says why, and the next verdict gets its line)
            _routeSaid = null;
            Debug.logInternal("route: no verdict after a go, " + _routeWhy + ", hp " + Math.round((player.getHealth() + player.getAbsorptionAmount()) * 10) / 10.0
                    + ", at " + player.getBlockX() + "," + player.getBlockY() + "," + player.getBlockZ());
        }
        return go || kept;
    }

    // (the repair after smoke8, Tuning risk_calm_bite, on under risk_flee) the meter steers and reads calm this tick
    static boolean calmBite() {
        return GoalFlee.on() && adris.altoclef.util.helpers.Tuning.get("risk_calm_bite", 1) > 0
                && adris.altoclef.util.helpers.DangerShadow.steering() == adris.altoclef.util.helpers.DangerMeter.Level.CALM;
    }

    // (wither_run_turn) when the run under way began, epoch millis (the searches' clock); -1 for no run
    private long _runBeganAt = -1;

    // (the repair after smoke6, Tuning risk_flee_burn) the hp a verdict counts: the buddy's less the burn still to come
    private static double verdictHp(LocalPlayer player) {
        return Math.max(0, player.getHealth() + player.getAbsorptionAmount() - adris.altoclef.util.helpers.DangerShadow.burnHp());
    }

    // (wither_run_turn) the hp the wither on us still takes: one every 40 ticks at its first level, twice as fast with each level.
    // a run began at 16.3 hp with a path of 16.1 and nine seconds of wither to come: no way out, and dead 18 seconds later
    // (realfort-bijvul2 r1, 17 Dec 2026)
    private static double witherToCome(LocalPlayer player) {
        var wither = player.getEffect(MobEffects.WITHER);
        return wither == null ? 0 : wither.getDuration() / (double) Math.max(1, 40 >> wither.getAmplifier());
    }

    private boolean routeGo(AltoClef mod, LocalPlayer player, long now, boolean going) {
        Object world = mod.getWorld();
        double hp = verdictHp(player);
        if (!adris.altoclef.util.helpers.TaskGoal.hasWheel(now, world)) {
            _routeWait = -1;
            _routeWhy = _commit.mode() == Mode.FIGHT ? "a fight has the wheel" : "the task does not have the wheel";
            // (the repair after smoke6: another chain has the wheel for a moment, the shield up for a volley, a meal. the route
            // as the walk last left it, at the hp now, while that is fresh and the task's place still stands. smoke6: two goes
            // were lost so within the second, the shield up for one fireball after another)
            long work = Math.round(adris.altoclef.util.helpers.RouteRisk.work() * 20);
            if (_commit.mode() == Mode.NONE && now >= _wayAt && now - _wayAt <= Math.max(work, adris.altoclef.util.helpers.RouteRisk.GOING_TICKS)
                    && adris.altoclef.util.helpers.TaskGoal.within(now, world, Math.max(work, adris.altoclef.util.helpers.RouteRisk.GOING_TICKS)) != null) {
                _routeWhy = null;
                return routeKept(hp, going, now, player);
            }
            return false;
        }
        var pathing = mod.getClientBaritone().getPathingBehavior();
        baritone.pathing.path.PathExecutor current = pathing.getCurrent();
        baritone.api.pathing.goals.Goal walking = adris.altoclef.util.helpers.TaskGoal.walking(now, world);
        if (walking != null && current != null && adris.altoclef.util.helpers.TaskGoal.place(current.getPath().getGoal())) {
            double way = current.riskAhead();
            // (not checked against the field yet: the wait below)
            if (!Double.isNaN(way)) {
                _routeWait = -1;
                var dest = current.getPath().getDest();
                boolean ends = current.getPath().getGoal().isInGoal(dest.x, dest.y, dest.z);
                return routeSay(hp, way, ends ? probe(mod, now).rate(dest.x, dest.y, dest.z) : 0, going, now, player, toMeal(current));
            }
        } else {
            // at the place: the buddy stands in the goal the task's walk had, the work there
            long work = Math.round(adris.altoclef.util.helpers.RouteRisk.work() * 20);
            baritone.api.pathing.goals.Goal place = adris.altoclef.util.helpers.TaskGoal.within(now, world, work);
            BlockPos feet = player.blockPosition();
            if (place != null && place.isInGoal(feet.getX(), feet.getY(), feet.getZ())) {
                _routeWait = -1;
                return routeSay(hp, 0, probe(mod, now).rate(feet.getX(), feet.getY(), feet.getZ()), going, now, player, null);
            }
            if (walking == null || (current != null && pathing.getInProgress().isEmpty())) {
                _routeWait = -1;
                _routeWhy = walking == null ? "the task walks to no place" : "the path is not the task's";
                return false;
            }
        }
        // the walk's search is under way, or its path is not checked yet: a second for it
        if (_routeWait < 0 || now < _routeWait) _routeWait = now;
        boolean waits = now - _routeWait <= adris.altoclef.util.helpers.RouteRisk.WAIT_TICKS;
        if (!waits) _routeWhy = "no priced path within " + adris.altoclef.util.helpers.RouteRisk.WAIT_TICKS / 20 + " s";
        return waits;
    }

    // (decision 10) a fight begun on the task's way is fought while the buddy outlives it and the rest of the route: its
    // target's time to kill at the reading's loss (more mobs come: more loss), and the route as the walk left it. not
    // outlived: the meter's flee, as before. smoke5 of S137 step 3: 13 of its 23 runs came out of such fights, 9 begun on a
    // mob in the way or one that hit, every one asked nothing.
    // (decision 12) the route counts only up to the first place on it a meal fits in calm, with food in the bag: the buddy
    // eats there before the next fight, so it has to outlive this one and the way to there, not the whole route. no such
    // place, or no food: the whole rest and the work at the goal, as before
    // (the repair after smoke6, Tuning risk_piece_any, on under risk_flee) a fight not begun on the task's way, one a mob that
    // hit or stood in the way started below flee, gets the piece's verdict too: its target outlived, with no route on top.
    // smoke6: such fights turned to a run on one hit with no verdict at all
    private boolean pieceGo(AltoClef mod, LocalPlayer player, long now, boolean going) {
        boolean any = adris.altoclef.util.helpers.Tuning.get("risk_piece_any", 1) > 0;
        if (!_onWay && !any) {
            _routeWhy = "a fight not begun on the task's way";
            return false;
        }
        double k = adris.altoclef.util.helpers.DangerShadow.killSeconds(_commit.targetId());
        double piece = adris.altoclef.util.helpers.RouteRisk.piece(k, adris.altoclef.util.helpers.DangerShadow.last().loss());
        if (!Double.isFinite(piece)) {
            _routeWhy = "the fight's target not in the meter's reading";
            return false;
        }
        double hp = verdictHp(player);
        boolean mealOn = _onWay && adris.altoclef.util.helpers.RouteRisk.mealTicks() > 0;
        // (food that heals without harm: the heal meal's own filter, no rotten flesh)
        boolean food = mod.getFoodChain().hasHealFood();
        boolean meal = mealOn && _wayToMeal != null && food;
        double way = !_onWay ? 0 : meal ? _wayToMeal[0] : _wayRest;
        double stay = !_onWay || meal ? 0 : _wayStay;
        boolean inDanger = _onWay && _wayInDanger;
        boolean go = adris.altoclef.util.helpers.RouteRisk.go(hp, piece + way, stay, inDanger, going);
        if (_routeSaid == null || _routeSaid != go || now < _routeSaidAt || now - _routeSaidAt >= ROUTE_SAY_TICKS) {
            _routeSaid = go;
            _routeSaidAt = now;
            Debug.logInternal(adris.altoclef.util.helpers.RouteRisk.pieceLine(go, hp, piece, k, way, stay, inDanger)
                    + adris.altoclef.util.helpers.RouteRisk.mealPart(mealOn, _wayToMeal, food, _wayRest)
                    + (_onWay ? "" : ", not on the task's way") + burnPart() + ", "
                    + _names.of(_commit.targetId()) + ", at " + player.getBlockX() + "," + player.getBlockY() + "," + player.getBlockZ());
        }
        return go;
    }

    // (decision 12) the walk's way up to the first place a meal fits in calm; null with the key at 0
    private static double[] toMeal(baritone.pathing.path.PathExecutor current) {
        double ticks = adris.altoclef.util.helpers.RouteRisk.mealTicks();
        return ticks > 0 && current != null ? current.riskToMeal(ticks, GoalFlee.calm()) : null;
    }

    // a fight just began: whether on the task's way to its place, and the route's numbers as the walk left them (its last
    // verdict within RouteRisk.GOING_TICKS, else the task's path's rest now, else nothing on the way)
    private void noteOnWay(AltoClef mod, long now) {
        Object world = mod.getWorld();
        long work = Math.round(adris.altoclef.util.helpers.RouteRisk.work() * 20);
        _onWay = adris.altoclef.util.helpers.RouteRisk.on() && adris.altoclef.util.helpers.TaskGoal.hasWheel(now, world)
                && adris.altoclef.util.helpers.TaskGoal.within(now, world, work) != null;
        if (!_onWay) return;
        // (the fight's own first verdict gets its line)
        _routeSaid = null;
        if (now >= _wayAt && now - _wayAt <= adris.altoclef.util.helpers.RouteRisk.GOING_TICKS) return;
        baritone.pathing.path.PathExecutor current = mod.getClientBaritone().getPathingBehavior().getCurrent();
        boolean place = current != null && adris.altoclef.util.helpers.TaskGoal.place(current.getPath().getGoal());
        double way = place ? current.riskAhead() : Double.NaN;
        _wayRest = Double.isNaN(way) ? 0 : way;
        _wayStay = 0;
        _wayInDanger = false;
        _wayToMeal = place ? toMeal(current) : null;
        _wayAt = now;
    }

    // the answer for a way and the goal's rate (hp a second at the goal's cell, 0 where the way does not end at the goal),
    // with its line when the answer changed, and every ten seconds while it stands
    private boolean routeSay(double hp, double way, double rate, boolean going, long now, LocalPlayer player, double[] toMeal) {
        boolean inDanger = rate >= GoalFlee.calm();
        double stay = inDanger ? rate * adris.altoclef.util.helpers.RouteRisk.work() : 0;
        boolean go = adris.altoclef.util.helpers.RouteRisk.go(hp, way, stay, inDanger, going);
        // (kept for a fight that begins on this way, decisions 10 and 12)
        _wayRest = way;
        _wayStay = stay;
        _wayInDanger = inDanger;
        _wayToMeal = toMeal;
        _wayAt = now;
        if (_routeSaid == null || _routeSaid != go || now < _routeSaidAt || now - _routeSaidAt >= ROUTE_SAY_TICKS) {
            _routeSaid = go;
            _routeSaidAt = now;
            Debug.logInternal(adris.altoclef.util.helpers.RouteRisk.line(go, hp, way, stay, inDanger) + burnPart() + ", at " + player.getBlockX() + ","
                    + player.getBlockY() + "," + player.getBlockZ());
        }
        return go;
    }

    // (the repair after smoke6) the route as the walk last left it, judged again at the hp now while another chain has the
    // wheel: its line says so
    private boolean routeKept(double hp, boolean going, long now, LocalPlayer player) {
        boolean go = adris.altoclef.util.helpers.RouteRisk.go(hp, _wayRest, _wayStay, _wayInDanger, going);
        if (_routeSaid == null || _routeSaid != go || now < _routeSaidAt || now - _routeSaidAt >= ROUTE_SAY_TICKS) {
            _routeSaid = go;
            _routeSaidAt = now;
            Debug.logInternal(adris.altoclef.util.helpers.RouteRisk.line(go, hp, _wayRest, _wayStay, _wayInDanger)
                    + ", the walk's last numbers while another chain has the wheel" + burnPart() + ", at " + player.getBlockX() + ","
                    + player.getBlockY() + "," + player.getBlockZ());
        }
        return go;
    }

    // ", after a burn of <hp>" while one is counted: the line's hp is the buddy's less the burn still to come
    private static String burnPart() {
        double burn = adris.altoclef.util.helpers.DangerShadow.burnHp();
        return burn > 0 ? String.format(java.util.Locale.ROOT, ", after a burn of %.0f", burn) : "";
    }
    private KillEntityTask _fight;
    private final HealUpTask _healUp = new HealUpTask();
    // (heal_ashore) the dry land the heal stand goes to first while afloat, and when it was looked for (game ticks)
    private BlockPos _healLand;
    private long _healLandAt = Long.MIN_VALUE;
    static final int HEAL_LAND_REACH = 64;
    static final long HEAL_LAND_LOOK = 20;

    // (Tuning heal_ashore, a fix of 1 Dec 2026, on) the heal stand (HealUpTask stands still) never begins afloat: in the water
    // with no floor under the feet it holds nothing, and drowned go on hitting. first to the nearest dry land (LandFinder),
    // then the stand there. a heal began afloat among four drowned and the buddy was impaled where it floated
    // (realfort-akker2-mc2 A run 5, 1 Dec 2026). with no land within HEAL_LAND_REACH, the stand as before
    private adris.altoclef.tasksystem.Task healStand(AltoClef mod) {
        LocalPlayer p = mod.getPlayer();
        if (!healAshore(adris.altoclef.util.helpers.Tuning.get("heal_ashore", 0) > 0, p.isInWater(), p.onGround())) {
            _healLand = null;
            return _healUp;
        }
        long now = mod.getWorld().getGameTime();
        // (heal_ashore_witch) with a witch about: not to land beside it
        List<double[]> witches = WitchShore.on() ? witchesAbout(p) : List.of();
        if (!witches.isEmpty()) {
            adris.altoclef.tasksystem.Task swim = witchShore(mod, p, witches, now);
            if (swim != null) return swim;
        }
        if (_healLand == null || now < _healLandAt || now - _healLandAt >= HEAL_LAND_LOOK) {
            _healLandAt = now;
            _healLand = adris.altoclef.util.helpers.LandFinder.nearestLand(mod, p.blockPosition(), HEAL_LAND_REACH, false);
        }
        return _healLand == null ? _healUp : new adris.altoclef.tasks.movement.GetToBlockTask(_healLand);
    }

    // (heal_ashore_witch) the shore picked away from the witches, or the point swum to with no such shore; when the swim away
    // began, when it was last asked and when the shore was last looked for (game ticks)
    private BlockPos _witchShore, _witchAway;
    private long _witchSwimFrom, _witchSwimAt = Long.MIN_VALUE / 2, _witchLookAt;

    // the living witches within WitchShore.ABOUT, from the world and not from the foe list: a run that ends clear has just
    // dropped them there. {x, y of the eye, z}
    private static List<double[]> witchesAbout(LocalPlayer p) {
        List<double[]> witches = new ArrayList<>();
        for (Entity e : ((net.minecraft.client.multiplayer.ClientLevel) p.level()).entitiesForRendering()) {
            if (e instanceof net.minecraft.world.entity.monster.Witch w && w.isAlive() && w.distanceTo(p) <= WitchShore.ABOUT)
                witches.add(new double[] {w.getX(), w.getEyeY(), w.getZ()});
        }
        return witches;
    }

    // the swim ashore with a witch about, or null: none left to make (no such shore, and the swim away had its time)
    private adris.altoclef.tasksystem.Task witchShore(AltoClef mod, LocalPlayer p, List<double[]> witches, long now) {
        if (now < _witchSwimAt || now - _witchSwimAt > WitchShore.AGAIN) {
            // (run_shore_clear) the run before it had a shore already: the same one, while it is still clear
            adris.altoclef.util.helpers.RunShore.Pick run = adris.altoclef.util.helpers.RunShore.on() ? adris.altoclef.util.helpers.RunShore.last(now) : null;
            _witchShore = run == null ? null : new BlockPos(run.x(), run.y(), run.z());
            _witchAway = null;
            _witchSwimFrom = now;
            _witchLookAt = Long.MIN_VALUE / 2;
        }
        _witchSwimAt = now;
        double px = p.getX(), pz = p.getZ();
        // the pick stays while it holds: a new look a second turned the swim round four times in 4 s
        if (_witchShore != null && !WitchShore.landOk(_witchShore.getX() + 0.5, _witchShore.getZ() + 0.5, px, pz, witches, true)) _witchShore = null;
        if (_witchShore == null && now - _witchLookAt >= HEAL_LAND_LOOK) {
            _witchLookAt = now;
            _witchShore = adris.altoclef.util.helpers.LandFinder.nearestLand(mod, p.blockPosition(), HEAL_LAND_REACH, false,
                    land -> adris.altoclef.util.helpers.RunShore.low(land.getY(), p.getBlockY()) && WitchShore.landOk(land.getX() + 0.5, land.getZ() + 0.5, px, pz, witches, false),
                    land -> !witchSees(p, witches, land));
            if (_witchShore != null) Debug.logInternal("combat: heal_ashore_witch: ashore at " + _witchShore.toShortString() + ", "
                    + witches.size() + " witch(es) about");
        }
        if (_witchShore != null) {
            adris.altoclef.util.helpers.RunShore.picked(new adris.altoclef.util.helpers.RunShore.Pick(_witchShore.getX(), _witchShore.getY(),
                    _witchShore.getZ()), now);
            return new adris.altoclef.tasks.movement.GetToBlockTask(_witchShore);
        }
        if (now - _witchSwimFrom >= WitchShore.AWAY_TICKS) return null;
        if (_witchAway == null || Math.hypot(_witchAway.getX() + 0.5 - px, _witchAway.getZ() + 0.5 - pz) < WitchShore.AWAY_NEAR) {
            double[] to = WitchShore.away(px, pz, witches);
            _witchAway = BlockPos.containing(to[0], p.getY(), to[1]);
            Debug.logInternal("combat: heal_ashore_witch: no shore clear of the witch, swimming away to " + _witchAway.toShortString());
        }
        return new adris.altoclef.tasks.movement.GetToXZTask(_witchAway.getX(), _witchAway.getZ());
    }

    // the swim is under way: the cover waits for the ground, the head out of the water between two strokes is no ground
    private boolean witchSwim(long now) {
        return now >= _witchSwimAt && now - _witchSwimAt <= HEAL_LAND_LOOK;
    }

    private static boolean witchSees(LocalPlayer p, List<double[]> witches, BlockPos land) {
        Vec3 head = new Vec3(land.getX() + 0.5, land.getY() + 1.5, land.getZ() + 0.5);
        for (double[] w : witches) {
            if (p.level().clip(new net.minecraft.world.level.ClipContext(new Vec3(w[0], w[1], w[2]), head,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType()
                    == net.minecraft.world.phys.HitResult.Type.MISS) return true;
        }
        return false;
    }

    // afloat (in the water, no floor under the feet) with the switch on: to land before the heal stand. pure
    static boolean healAshore(boolean on, boolean inWater, boolean onGround) {
        return on && inWater && !onGround;
    }
    // the run into a blaze fight's corner (BlazeShelter): round by a standing pillbox's door, and the committed run once it
    // had BoxWay.RUN_TICKS
    private final adris.altoclef.util.helpers.BoxWay _shelterWay = new adris.altoclef.util.helpers.BoxWay();
    private net.minecraft.core.BlockPos _shelterRunTo;
    private final adris.altoclef.util.helpers.FireOnTheWay _shelterFire = new adris.altoclef.util.helpers.FireOnTheWay();
    // the run's cell from the model of where to stand (tuning stand_model), the nether only
    private final adris.altoclef.util.helpers.StandPick _stand = new adris.altoclef.util.helpers.StandPick("combat run");
    private final IdleTask _splitHold = new IdleTask();
    private int _fightId = -1;
    private String _fightName = FightNames.UNKNOWN;
    private final FightNames _names = new FightNames();
    // the enderman fight target and where it last stood alive, for the one "gone" line: a kill and a blink out of the client
    // world both end the fight as FIGHT_DEAD, and only one of them drops a pearl
    private int _enderId = -1;
    private Vec3 _enderLastPos;
    private boolean _enderGoneSaid;
    private LocalPlayer _player;
    private Dimension _dimension;
    // when the last run ended, for the rods task: it waits to heal before it walks back to whatever we ran from
    private long _lastRunEnd = Long.MIN_VALUE / 2;
    // (the repair after smoke8, risk_camp_back) the hp the meter's runs since the last settle began at, the most of them;
    // for the last run: -1 when none of its runs was the meter's
    private float _runHp;
    private boolean _runDanger;
    private float _lastRunHp = -1;
    // a run happened and nothing has settled since: the end is stamped when the machine is back to nothing, so a run that
    // turned into a fight counts from when the fight is over
    private boolean _ranSince;

    // one line on the first tick an enderman target stops being a target. the client keeps a dead one around through its
    // death animation with hp 0, one that teleported out of tracking range is just not there anymore
    private void noteEnderGone(Dimension dimension, Entity entity, boolean alive, LocalPlayer player) {
        int id = _commit.targetId();
        if (alive) {
            // (anything else as the target forgets the old enderman, its id could come back as somebody else)
            _enderId = entity instanceof Enderman ? id : -1;
            _enderLastPos = entity.position();
            _enderGoneSaid = false;
            return;
        }
        if (id != _enderId || _enderGoneSaid || _enderLastPos == null) return;
        _enderGoneSaid = true;
        Vec3 at = entity != null ? entity.position() : _enderLastPos;
        String why = entity == null ? "left the client world"
                : entity instanceof Enderman man && man.getHealth() <= 0 ? "died" : "removed with hp left";
        Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] enderman #" + id + " gone: " + why
                + ", last at " + Math.round(at.x) + " " + Math.round(at.y) + " " + Math.round(at.z) + ", " + Math.round(at.distanceTo(player.position()))
                + " blocks off, dy " + Math.round(at.y - player.getY()));
    }

    long lastRunEnd() {
        return _lastRunEnd;
    }

    // the most hp (less the burn) a run for the danger meter began at in the last run, -1 when it was none of the meter's
    float lastRunHp() {
        return _lastRunHp;
    }

    Mode mode() {
        return _commit.mode();
    }

    CombatCommit commit() {
        return _commit;
    }

    // "zombie", for the card's red strip. "it" until a fight has named its target
    String fightName() {
        return _fightName;
    }

    CombatRules.Stance stance() {
        return _stance;
    }

    boolean shotAt() {
        return _shotAt;
    }

    int meleeNear() {
        return _meleeNear;
    }

    // (Tuning drink_hold_contact) this tick's nearest melee foe, null for none
    Mob nearestMelee() {
        return _nearestMelee;
    }

    static boolean shieldTakeoverOn() {
        return adris.altoclef.util.helpers.Tuning.get("shield_takeover", 0) > 0;
    }

    // (Tuning pack_run_early) the wither skeleton foes on our floor within PackRunEarly.RANGE with a line to us, the nearest of
    // them and how much it closed by its own feet over the last second. every wither skeleton foe's feet are noted, so one that
    // walks in from 16 has its second behind it at 8; the line is cast only for the ones within range on our floor
    private adris.altoclef.util.helpers.PackRunEarly.Pack packFacts(LocalPlayer player, List<Mob> mobs, List<Foe> foes, long now) {
        int count = 0;
        Mob nearestMob = null;
        Foe nearest = null;
        for (int i = 0; i < Math.min(mobs.size(), foes.size()); i++) {
            Foe foe = foes.get(i);
            Mob mob = mobs.get(i);
            if (!foe.wither() || !mob.isAlive()) continue;
            _packTrack.note(mob.getId(), now, mob.getX(), mob.getY(), mob.getZ());
            if (foe.distance() > adris.altoclef.util.helpers.PackRunEarly.RANGE
                    || Math.abs(foe.y()) > adris.altoclef.util.helpers.PackRunEarly.FLOOR) continue;
            if (!adris.altoclef.util.helpers.PackRunEarly.counts(foe.distance(), foe.y(), mob.hasLineOfSight(player))) continue;
            count++;
            if (nearest == null || foe.distance() < nearest.distance()) {
                nearest = foe;
                nearestMob = mob;
            }
        }
        _packTrack.prune(now);
        if (nearest == null) return new adris.altoclef.util.helpers.PackRunEarly.Pack(0, -1, Double.POSITIVE_INFINITY, 0);
        double closing = adris.altoclef.util.helpers.PackRunEarly.closing(_packTrack.then(nearestMob.getId(), now), nearestMob.getX(),
                nearestMob.getY(), nearestMob.getZ(), player.getX(), player.getY(), player.getZ());
        return new adris.altoclef.util.helpers.PackRunEarly.Pack(count, nearest.id(), nearest.distance(), closing);
    }

    int meleeAround() {
        return _meleeAround;
    }

    boolean swingsAt(int id) {
        return _swingAt.contains(id);
    }

    // the aura is all feet and no hands while running. the shield is for a committed melee fight (fightShield) or a
    // boxed in one
    boolean auraKiting() {
        return _commit.mode() == Mode.RUN;
    }

    // in a committed fight the flee line was already the machine's call (a cornered one never bails), so the aura keeps its
    // hands and its shield under it
    boolean auraFighting() {
        return _commit.mode() == Mode.FIGHT && !_commit.perching() && !_commit.gapping();
    }

    // the id the aura should swing at while it is in reach, -1 when nothing is committed
    int fightTarget() {
        return _commit.mode() == Mode.FIGHT && !_commit.perching() && !_commit.gapping() ? _commit.targetId() : -1;
    }

    // (Tuning wither_gap) the fight from a cell wither skeletons cannot enter: its task swings for itself, as the perch's does
    boolean gapping() {
        return _commit.gapping();
    }

    // the perch task swings for itself and nothing shields: the top of the pillar reads as a ledge but nothing can knock us off it
    boolean perching() {
        return _commit.perching();
    }

    // the fight has a path going and the target is not in contact yet, see CombatRules.fightShieldDown
    private boolean _fightWalking;
    private boolean _walkNoArrowShield;

    // same reason, for the chain's arrow shield: a volley is three shots, and raising it for each one is the walk gone. a skeleton
    // keeps it, the walk up to one under arrows is the point of that shield. a patrol does not: a raise is 5 ticks, a bolt from
    // this close lands in 2 to 4, and with five of them shooting the shield would just slow the walk and block nothing
    boolean walkNoArrowShield() {
        return _walkNoArrowShield;
    }

    boolean auraShield() {
        if (_commit.perching() || _commit.gapping() || _fightWalking) return false;
        return _commit.mode() == Mode.FIGHT && (_commit.cornered() || _fightShield) || _rim || blazePocket();
    }

    // the buddy's fork: the rods task fights blazes come round into a pocket, and wants the shield up between swings
    private static boolean blazePocket() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level != null && level.getGameTime() <= adris.altoclef.util.helpers.BlazeFightRules.pocketShieldUntil;
    }

    int auraRimGuard() {
        return _rimGuardId;
    }

    // the rim guard is up for a cube still in the air and nothing is committed (cube_land_guard), -1 for none
    // (zp_pack_guard) or for an angry zombified piglin about to strike
    int landGuard() {
        return _cubeLanding.holding() >= 0 ? _cubeLanding.holding() : _piglinGuard.holding();
    }

    // (cube_blow_run_hazard) a rim or deep lava near, as this tick's scan saw it
    boolean cubeHazard() {
        return _cubeHazard;
    }

    float holdPriority() {
        return switch (_commit.mode()) {
            case FIGHT -> FIGHT_PRIORITY;
            case RUN -> RUN_PRIORITY;
            default -> _commit.recovering() || covering() ? RECOVER_PRIORITY : 0;
        };
    }

    // (Tuning boat_shared_leave, a fault fix of 22 Dec 2026, on) a monster in the other seat of the buddy's boat: out at once, at sea
    // too. the game leaves whoever shares the vehicle out of the crosshair (ProjectileUtil.getEntityHitResult, getRootVehicle), so no
    // swing at it ever lands, while it hits each second and rides along on every run: a drowned took a buddy in full diamond from
    // 19 hp to dead in 135 s, sword in hand (realfort-oever-proef r3). a boat takes any mob that touches it while nobody drives it.
    // left behind, the monster sits in the boat and does not follow
    private Entity _sharedBoat;

    private void leaveSharedBoat(AltoClef mod, LocalPlayer player) {
        Entity boat = player.getVehicle();
        if (!(boat instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat)
                || adris.altoclef.util.helpers.Tuning.get("boat_shared_leave", 0) <= 0) {
            _sharedBoat = null;
            return;
        }
        for (Entity e : boat.getPassengers()) {
            if (e == player || !e.isAlive() || !(e instanceof net.minecraft.world.entity.monster.Enemy)) continue;
            if (_sharedBoat != boat) {
                _sharedBoat = boat;
                Debug.logInternal("combat: " + e.getType().getDescriptionId() + " sits in the buddy's boat: out of it (boat_shared_leave)");
                mod.getClientBaritone().getPathingBehavior().cancelEverything();
            }
            mod.getInputControls().tryPress(baritone.api.utils.input.Input.SNEAK);
            return;
        }
    }

    private final adris.altoclef.util.helpers.TridentAshore _tridentAshore = new adris.altoclef.util.helpers.TridentAshore();

    // (trident_ashore) afloat with a drowned's trident just in us: that drowned is one to run from, at any armour (TridentAshore)
    private void noteTridentAshore(AltoClef mod, LocalPlayer player, List<Mob> mobs, List<Foe> foes, long now) {
        if (!adris.altoclef.util.helpers.TridentAshore.on()) return;
        boolean afloat = player.isInWater() && !player.onGround() && !player.isPassenger();
        int at = -1;
        if (afloat) {
            double melee = Double.POSITIVE_INFINITY;
            for (Foe foe : foes) if (foe.melee()) melee = Math.min(melee, foe.distance());
            for (int i = 0; i < foes.size(); i++) {
                Foe foe = foes.get(i);
                if (foe.kind() != Kind.NORMAL || !(mobs.get(i) instanceof net.minecraft.world.entity.monster.zombie.Drowned d) || !d.isHolding(Items.TRIDENT)) continue;
                // the one run from already goes on without the line: a wave's edge between two throws ends nothing
                boolean running = _tridentAshore.from() == foe.id();
                if (!adris.altoclef.util.helpers.TridentAshore.asks(true, foe.sinceHit(), foe.distance(), running || player.hasLineOfSight(d), melee)) continue;
                if (at < 0 || running) at = i;
            }
        }
        boolean run = _tridentAshore.tick(now, afloat, at < 0 ? null : (Integer) foes.get(at).id(),
                () -> adris.altoclef.tasks.movement.CommittedRunTask.clearShoreOff(mod, player));
        if (_tridentAshore.said() != null) Debug.logInternal("combat: trident_ashore: " + _tridentAshore.said());
        if (run) foes.set(at, runFrom(foes.get(at)));
        // (run_turn_ashore) a run already under way keeps its own goal, whoever joins the crowd: tell it
        if (run && _run != null && !_run.stopped() && _commit.mode() == Mode.RUN) _run.turnAshore(mod);
    }

    // (Tuning cell_mob_swing, a fault fix of 19 Dec 2026, on) the foes standing in the buddy's own cell, walls at the eye's height on
    // all four sides: the pillbox went up with a witch, a zombie and a skeleton in the hole, the witch counted as outside its walls,
    // and the buddy stood 14 s beside it without a swing (realfort-mobs17 r20). not a creeper: its own step answers it.
    // it goes into the book as one that has hit us, or no fight begins before it does: the hands may swing at it, but the order
    // kept the wheel and dug on for 12 s with a witch in the hole (realfort-heksgat3-proef r2). and the mark is made fresh while it stays
    // in there: a zombie shut in with the buddy fell off the foe list two seconds after its bite (its flag down), so nothing hit it
    // and no meal began for 16 s under a witch's poison, 16.6 to 2.1 hp (realfort-herkans2 r22, 23 Dec 2026)
    private void noteCellMobs(AltoClef mod, LocalPlayer player, List<Mob> mobs, List<Foe> foes, Provocations book, long now) {
        Set<Integer> before = Set.copyOf(_cellMobs);
        _cellMobs.clear();
        if (adris.altoclef.util.helpers.Tuning.get("cell_mob_swing", 0) <= 0) return;
        BlockPos feet = null;
        for (int i = 0; i < foes.size(); i++) {
            Foe foe = foes.get(i);
            if (foe.creeper() || foe.kind() == Kind.UNTOUCHABLE || foe.distance() > CombatCommit.CONTACT) continue;
            if (feet == null) {
                feet = SkelCoverTask.wallFeet(mod.getWorld(), player);
                if (SkelCoverTask.wallsUp(mod.getWorld(), feet) != 4) return;
            }
            var box = mobs.get(i).getBoundingBox();
            if (!FoeRules.inCell(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, feet.getX(), feet.getY(), feet.getZ())) continue;
            _cellMobs.add(foe.id());
            if (!foe.hitUs() || adris.altoclef.util.helpers.NeutralMobs.angerLapses(foe.sinceHit())) book.markHit(foe.id(), now);
            if (!before.contains(foe.id())) {
                Debug.logInternal("combat: " + mobs.get(i).getType().toShortString() + " #" + foe.id() + " in the hole with the buddy at "
                        + feet.toShortString() + ": hit (cell_mob_swing)");
            }
        }
    }

    // (skel_cover) in cover from skeletons, with nothing committed: the wheel is the cover's, at the heal hold's priority
    boolean covering() {
        return _commit.mode() == Mode.NONE && _cover.on() && _coverTask != null;
    }

    // (pillbox_hold_melee) shut in the cover: the aura keeps its hands under the flee line too, on what hits in reach with a line
    // (the swing list's own rule: a foe that hit us within contact, seen by the aura's line check)
    boolean coverHands() {
        // (cell_mob_swing) whatever the cover says: a foe in the buddy's own hole is one to hit, under the flee line too
        if (!_cellMobs.isEmpty() && !coverPlacing()) return true;
        if (!covering()) return false;
        if (_shutIn) return true;
        // (Tuning cover_contact_hands, a fix of 20 Nov 2026, on) not shut in, a melee mob in contact that hit us is answered too (the
        // swing list holds only those): in a hole with no top, or still digging it, a zombie bit the buddy 5 to 8 s with no swing
        // back, 2.0 to 3.0 a second, in 3 of 16 deaths in the first 25 game minutes of test heel. not while a block goes in
        return adris.altoclef.util.helpers.Tuning.get("cover_contact_hands", 0) > 0 && !coverPlacing() && !_swingAt.isEmpty();
    }

    // (cover_dig_keep_tool) in the cover, not shut in yet, its dig under way (MobDefenseChain asks the path too: a hole with
    // no top whose dig has stopped keeps the hands)
    boolean coverDigging() {
        return covering() && !_shutIn && _coverTask.digging();
    }

    // (skel_cover) a block of the cover is on its way in: the arrow shield keeps its hands off the click
    boolean coverPlacing() {
        return covering() && _coverTask.placing();
    }

    private SkelCoverTask.Seen seen() {
        return _seen;
    }

    // the heal-up hold is on (a re-run from it counts too, it comes back to the hold)
    boolean recovering() {
        return _commit.recovering();
    }

    void dropHold() {
        _commit.recoverHold().reset();
    }

    void reset() {
        _commit.reset();
        _packTrack.clear();
        _nearestMelee = null;
        _lastRunEnd = Long.MIN_VALUE / 2;
        _lastRunHp = -1;
        _ranSince = false;
        _foeMobs = List.of();
        _underFire = List.of();
        _chase = null;
        _crowdBlazes = List.of();
        _swingAt.clear();
        _cellMobs.clear();
        _tridentAshore.reset();
        _stance = CombatRules.Stance.CALM;
        _meleeNear = 0;
        _meleeAround = 0;
        _shotAt = false;
        _shotUntil = Long.MIN_VALUE / 2;
        _poisonedAt = -1;
        _poisonedIn = null;
        _biteWatch.reset();
        _biteKept = false;
        _commit.biteLeft(-1);
        _fightShield = false;
        _rim = false;
        _cubeHazard = false;
        _rimGuardId = -1;
        _rimHold.reset();
        _cubeLanding.reset();
        _piglinGuard.reset();
        _piglins = adris.altoclef.util.helpers.PiglinPack.Facts.NONE;
        _piglinPack = List.of();
        _rimTurn.reset();
        _rimStandSince = -1;
        _turnHold.reset();
        _turnPrevMode = Mode.NONE;
        _loggedStance = CombatRules.Stance.CALM;
        _stanceLogAt = Long.MIN_VALUE / 2;
        _lastHealth = -1;
        _lastSource = null;
        _lastHurtAt = Long.MIN_VALUE / 2;
        _shotSeen = null;
        _shooter = null;
        _shooterAt = Long.MIN_VALUE / 2;
        _shotCounted = null;
        _shots = 0;
        _shotTick = PerchRules.Facts.NEVER;
        _perch = null;
        _perchStart = Long.MIN_VALUE;
        _wall = null;
        _wallRound = -1;
        _cover.reset();
        _coverTask = null;
        _seen = SkelCoverTask.Seen.NONE;
        _notchTask = null;
        _gapTask = null;
        _gapIds.clear();
        _gapSearchAt = Long.MIN_VALUE / 2;
        _gapNoSaid = Long.MIN_VALUE;
        _run = null;
        _flee = null;
        _fight = null;
        _fightId = -1;
        _fightName = FightNames.UNKNOWN;
        _names.clear();
        _enderId = -1;
        _enderLastPos = null;
        _enderGoneSaid = false;
    }

    // what to hold the wheel with right now, null for nothing (the chain lets go of whatever it has)
    Task wheelTask(AltoClef mod) {
        switch (_commit.mode()) {
            case FIGHT: {
                // a perch has no target, its task stands where we are and swings at whatever is in reach. KillEntityTask would
                // path to a target and walk us off the pillar
                if (_commit.perching()) {
                    if (_perch == null || _perchStart != _commit.startTick()) {
                        _perch = new PerchTask(_commit.perchHeight());
                        _perchStart = _commit.startTick();
                    } else if (_perch.stopped()) {
                        // a chain cut in and gave the wheel back: same column, it only starts over. a new one would stack h more from here
                        _perch.reset();
                    }
                    return _perch;
                }
                // (Tuning wither_gap) the gap's task walks into the cell, digs or roofs it, and swings from it; the commitment
                // ends it. a chain that cut in and gave the wheel back gets the same task again, the cell is the same
                if (_commit.notching()) {
                    if (_notchTask == null) return _splitHold;
                    if (_notchTask.stopped()) _notchTask.reset();
                    return _notchTask;
                }
                if (_commit.gapping()) {
                    if (_gapTask == null) return _splitHold;
                    if (_gapTask.stopped()) _gapTask.reset();
                    return _gapTask;
                }
                Entity target = mod.getWorld().getEntity(_commit.targetId());
                // the fight outlives a dead splitter for a moment (CombatCommit.SPLIT_WAIT_TICKS): stand, the children are coming
                if (target == null || !target.isAlive()) return _splitHold;
                // the same task object for the whole fight, a new one each tick would restart its stuck checks
                if (_fight == null || _fightId != target.getId() || _fight.stopped()) {
                    _fight = new KillEntityTask(target);
                    // no sword or axe is still a fight, and a pickaxe beats a fist
                    _fight.useToolsWhenUnarmed();
                    _fightId = target.getId();
                }
                if (adris.altoclef.util.helpers.Tuning.get("creeper_way_fight", 0) > 0 && mod.getBans().entityBanned(target.getId()))
                    adris.altoclef.trackers.BanPolicy.creeperWayFight(mod.getBans(), target.getId(), adris.altoclef.trackers.EntityTracker.describe(target));
                return _fight;
            }
            case RUN: {
                // (unarmed_no_corner_fight) a run held behind its wall: the build, then standing still behind it
                if (_commit.walling() && _wall != null) return _wall;
                // (the buddy's fork, S137 step 3, Tuning risk_flee: the run is the flee search, to the nearest calm cell by the
                // mob field; it stands there till the meter says the run is over. the corner and the stand model are cells the
                // search finds or passes by their price)
                // (S137, one system; Tuning risk_flee_blaze, on under risk_flee: the blaze fight's corner stays what the buddy
                // does with the meter's flee. with that corner near, and the mob field pricing it calm, the run is into it
                // as below; anywhere else, and with the key off, the flee search)
                boolean fleeSearch = GoalFlee.on();
                if (fleeSearch && !BlazeFightRules.oneSystem()) return flee();
                // (S137, the repair after smoke7, Tuning risk_flee_keep, on under risk_flee: once the flee search found its
                // path, this run walks it; the corner below is not taken back. smoke7 r1: a path of 61 blocks found twice, each
                // time taken back within the second by the walk to the pillbox's door, 2 blocks off and no way to it)
                if (fleeSearch && FleeTask.keepOn()) {
                    long run = _commit.startTick();
                    if (_flee != null && !_flee.stopped() && _flee.found()) _keptRun = run;
                    if (_keptRun == run) {
                        if (_keptSaid != run) {
                            _keptSaid = run;
                            adris.altoclef.Debug.logInternal("combat: the flee walks the path it found, no way back to the blaze fight's corner in this run");
                        }
                        return flee();
                    }
                }
                // (the buddy's fork: in a blaze fight with a corner near, the run is into the corner and a stand there, see
                // BlazeShelter)
                net.minecraft.core.BlockPos shelter = adris.altoclef.util.helpers.BlazeShelter.fresh(mod.getWorld().getGameTime());
                boolean nearShelter = shelter != null && mod.getPlayer().position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(shelter))
                        <= adris.altoclef.util.helpers.BlazeShelter.RANGE;
                if (fleeSearch && nearShelter && probe(mod, mod.getWorld().getGameTime()).rate(shelter.getX(), shelter.getY(), shelter.getZ()) >= GoalFlee.calm()) {
                    nearShelter = false;
                }
                // (Tuning run_shelter_wither, on by default, route jar 3: not a corner with a wither skeleton within
                // SHELTER_WITHER of it. route jar 2 run 2 ran "into" the corner it already stood in, a half built box in the
                // open with the skeleton at its side, and ate there under fireballs till it died)
                if (nearShelter && adris.altoclef.util.helpers.Tuning.get("run_shelter_wither", 0) > 0 && witherNear(shelter, SHELTER_WITHER)) {
                    if (!shelter.equals(_shelterSkipped)) {
                        _shelterSkipped = shelter;
                        adris.altoclef.Debug.logInternal("combat: the run passes the blaze fight's corner at " + shelter.toShortString()
                                + ", a wither skeleton within " + (int) SHELTER_WITHER + " of it");
                    }
                    nearShelter = false;
                    shelter = null;
                }
                // (Tuning run_no_douse, on: a fire before the corner is not put out with a wither skeleton within DOUSE_WITHER of
                // us, and the corner is off for the whole run. the way to the fire led in between the two skeletons it ran from:
                // three blows with the shield down, cascade, realfort-t2l run 62)
                if (nearShelter && adris.altoclef.util.helpers.Tuning.get("run_no_douse", 0) > 0) {
                    long run = _commit.startTick();
                    if (_cornerOff != run && witherNear(mod.getPlayer().blockPosition(), DOUSE_WITHER)
                            && adris.altoclef.util.helpers.BlazeShelter.fireAhead(mod.getWorld(), mod.getPlayer().position(), shelter, java.util.Set.of()) != null) {
                        _cornerOff = run;
                        adris.altoclef.Debug.logInternal("combat: the run passes the blaze fight's corner at " + shelter.toShortString()
                                + ", a fire before it and a wither skeleton within " + (int) DOUSE_WITHER + " of us");
                    }
                    if (_cornerOff == run) {
                        nearShelter = false;
                        shelter = null;
                    }
                }
                if (fleeSearch && !nearShelter) return flee();
                // (the buddy's fork, stand_model on, in the nether: the run's goal is the model's cell, the corner one cell among
                // the rest; with no cell from it the corner and the committed run as before. not for the meter's run: the
                // flee search scores the cells there)
                boolean model = !fleeSearch && adris.altoclef.util.helpers.StandPick.on() && WorldHelper.getCurrentDimension() == Dimension.NETHER;
                net.minecraft.core.BlockPos stand = model ? _stand.cell(mod, adris.altoclef.util.helpers.StandModel.Query.of().hitBack(0)
                        .maxRate(adris.altoclef.util.helpers.StandModel.RUN_RATE), nearShelter ? List.of(shelter) : List.of(), null) : null;
                if (stand != null ? stand.equals(shelter) : nearShelter) {
                    if (adris.altoclef.util.helpers.BlazeShelter.in(mod.getPlayer().position(), shelter)) {
                        _shelterWay.reset();
                        return _healUp;
                    }
                    // (null: the corner not reached in BoxWay.RUN_TICKS, the committed run below)
                    adris.altoclef.tasksystem.Task way = _shelterWay.step(mod, shelter);
                    if (way != null) {
                        adris.altoclef.tasksystem.Task fire = _shelterFire.step(mod, shelter);
                        if (fire != null) return fire;
                        if (!shelter.equals(_shelterRunTo)) {
                            _shelterRunTo = shelter;
                            adris.altoclef.Debug.logInternal("combat: the run is into the blaze fight's corner at " + shelter.toShortString());
                        }
                        return way;
                    }
                    stand = null;
                }
                _shelterRunTo = null;
                if (stand != null) {
                    // (the model's cell: the walk there, standing in it the heal wait)
                    adris.altoclef.tasksystem.Task walk = _stand.walk(mod);
                    return walk != null ? walk : healStand(mod);
                }
                // (the meter's run with the corner not reached in time: the flee search)
                if (fleeSearch) return flee();
                // (a run that goes on from the last one has the old origin and a longer way: the old task's goal is met already)
                if (_run == null || _run.stopped() || !_run.sameRun(_commit.originX(), _commit.originZ(), _commit.runDistance())) {
                    _run = new CommittedRunTask(_commit.originX(), _commit.originZ(), _commit.runDistance(), this::crowd, () -> _underFire,
                            () -> _chase);
                }
                return _run;
            }
            default:
                // (skel_cover) a skeleton with a line on the buddy under the hp line: the cover first, the heal stand included
                if (covering()) return _coverTask;
                // nothing committed, but hurt from the last one: stand here and heal instead of walking back in
                return _commit.recovering() ? healStand(mod) : null;
        }
    }

    // (Tuning wither_gap) the start of a gap, asked after a step that left a run on: the start rule (WitherGapRules.startNo)
    // on the wither skeletons on us within the start range, then a cell found or made near (WitherGapRules.search), at most
    // every GAP_SEARCH_TICKS. no cell: one line a run, and the run goes on
    private Event gapTry(AltoClef mod, LocalPlayer player, long now, CombatCommit.Tick tick, List<Foe> foes, Event run) {
        if (!_commit.gapMay(now)) return Event.NONE;
        double range = WitherGapRules.startRange();
        int withers = 0;
        int others = 0;
        double far = 0;
        for (Foe foe : foes) {
            if (foe.distance() > range) continue;
            if (foe.wither()) {
                if (Math.abs(foe.y()) > WitherGapRules.FLOOR_BAND) continue;
                withers++;
                far = Math.max(far, foe.distance());
            } else if (foe.melee()) {
                others++;
            }
        }
        // (every one tracked counts toward the most, foe or not: a fourth that has not seen us yet comes all the same)
        int all = 0;
        List<double[]> at = new ArrayList<>();
        for (Mob mob : _crowdBlazes) {
            if (mob instanceof WitherSkeleton && mob.isAlive() && mob.distanceTo(player) <= range) {
                all++;
                at.add(new double[]{mob.getX(), mob.getZ()});
            }
        }
        if (WitherGapRules.startNo(withers, all, others, player.getHealth(), hasSword(mod)) != null) return Event.NONE;
        if (now < _gapSearchAt && now >= _gapSearchAt - GAP_SEARCH_TICKS) return Event.NONE;
        _gapSearchAt = now + GAP_SEARCH_TICKS;
        WitherGapRules.Search search = WitherGapRules.search(WitherGapTask.grid(mod.getWorld()), player.getX(), player.getY(), player.getZ(), at,
                WitherGapRules.searchRadius(), WitherGapRules.digRange(), WitherGapRules.roofMax(), hasPickaxe(mod),
                adris.altoclef.tasks.resources.BlazePillboxTask.buildingBlocks(mod));
        if (search.plan() == null) {
            if (_gapNoSaid != _commit.startTick()) {
                _gapNoSaid = _commit.startTick();
                Debug.logInternal("combat: wither gap: no safe cell within " + WitherGapRules.searchRadius() + " (" + search.no() + "), the old way");
            }
            return Event.NONE;
        }
        Event event = _commit.startGap(tick, withers, far, search.plan(), run);
        if (event == Event.GAP_START) {
            _gapTask = new WitherGapTask(search.plan());
            _gapIds.clear();
            for (Foe foe : foes) {
                if (foe.wither() && foe.distance() <= range) _gapIds.add(foe.id());
            }
        }
        return event;
    }

    // (Tuning zp_pack_notch) the slot: may one begin, and is there rock for it that is ready before they are here (PackNotch). looked for every fifth
    // tick; each new reason that there is none has one line
    private WitherGapRules.Plan notchPlan(AltoClef mod, LocalPlayer player, long now, boolean rim) {
        if (!_commit.notchMay(now) || !player.onGround() || player.isInLava() || now >= _slotAt && now - _slotAt < 5) return null;
        double others = Double.POSITIVE_INFINITY;
        for (Mob mob : _crowdBlazes) if (mob.isAlive()) others = Math.min(others, mob.distanceTo(player));
        double nearest = _piglins.nearest();
        int count = adris.altoclef.util.helpers.PiglinPackWatch.packCount();
        boolean open = _piglins.way() == adris.altoclef.util.helpers.PackWayOut.Answer.OPEN && !adris.altoclef.util.helpers.PackNotch.first();
        String no = adris.altoclef.util.helpers.PackNotch.startNo(count, nearest, adris.altoclef.util.helpers.PiglinPackWatch.closing(),
                open, _commit.piglinsRan(now), adris.altoclef.util.helpers.PiglinPackWatch.walking(mod.getWorld()), rim, others);
        if (no == null && (!hasSword(mod) || !hasPickaxe(mod) || adris.altoclef.tasks.resources.BlazePillboxTask.buildingBlocks(mod) < 2)) no = "no sword, pickaxe or blocks";
        WitherGapRules.Plan plan = null;
        if (no == null) {
            _slotAt = now;
            List<double[]> at = new ArrayList<>();
            double time = Double.POSITIVE_INFINITY;
            for (Mob mob : _piglinPack) {
                at.add(new double[]{mob.getX(), mob.getZ()});
                time = Math.min(time, adris.altoclef.util.helpers.PackNotch.time(mob.distanceTo(player), mob.isBaby()));
            }
            WitherGapRules.Search search = adris.altoclef.util.helpers.PackNotch.search(WitherGapTask.grid(mod.getWorld()), player.getX(), player.getY(), player.getZ(), at, time);
            plan = search.plan();
            no = search.no();
            if (plan != null && !mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.monster.cubemob.MagmaCube.class,
                    player.getBoundingBox().inflate(adris.altoclef.util.helpers.PackNotch.CUBE), Entity::isAlive).isEmpty()) {
                plan = null;
                no = "a magma cube near";
            } else if (plan != null && mod.getWorld().getBlockState(new BlockPos(plan.x(), plan.y() + 2, plan.z())).is(net.minecraft.world.level.block.Blocks.NETHERRACK)
                    && !mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.monster.Ghast.class,
                    player.getBoundingBox().inflate(adris.altoclef.util.helpers.PackNotch.GHAST), Entity::isAlive).isEmpty()) {
                plan = null;
                no = "a ghast near and netherrack over it";
            }
        }
        if (plan == null) {
            if (!no.equals(_slotNo) && count > 0) {
                Debug.logInternal(String.format(java.util.Locale.ROOT, "combat: notch: none, %s (nearest %.1f, hp %.1f)", no, nearest, player.getHealth()));
            }
            _slotNo = count > 0 ? no : null;
        }
        return plan;
    }

    private Event notchStart(CombatCommit.Tick tick, WitherGapRules.Plan plan) {
        Event event = _commit.startNotch(tick, adris.altoclef.util.helpers.PiglinPackWatch.packCount(), _piglins.nearest(), plan);
        if (event == Event.GAP_START) {
            _notchTask = new adris.altoclef.tasks.speedrun.gamer.tasks.PackNotchTask(plan);
            _slotNo = null;
        }
        return event;
    }

    // (Tuning zp_pack_pillar) the pillar: the pack as for the slot, then the spot (PackPillar). each new reason has one line
    private String _pillarNo;

    private Event pillarTry(AltoClef mod, LocalPlayer player, long now, CombatCommit.Tick tick, boolean rim) {
        int count = adris.altoclef.util.helpers.PiglinPackWatch.packCount();
        if (count == 0 || !player.onGround() || player.isInLava() || !_commit.pillarMay(now)) return Event.NONE;
        double others = Double.POSITIVE_INFINITY;
        for (Mob mob : _crowdBlazes) if (mob.isAlive()) others = Math.min(others, mob.distanceTo(player));
        double nearest = _piglins.nearest();
        String no = adris.altoclef.util.helpers.PackNotch.startNo(count, nearest, adris.altoclef.util.helpers.PiglinPackWatch.closing(),
                _piglins.way() == adris.altoclef.util.helpers.PackWayOut.Answer.OPEN, _commit.piglinsRan(now),
                adris.altoclef.util.helpers.PiglinPackWatch.walking(mod.getWorld()), rim, others);
        int h = 0;
        if (no == null) {
            PerchRules.Facts f = perchFacts(mod, player, List.of(), List.of(), now);
            BlockPos at = player.blockPosition();
            List<int[]> stand = new ArrayList<>();
            for (Mob mob : _piglinPack) stand.add(new int[]{mob.getBlockX(), mob.getBlockY(), mob.getBlockZ()});
            double rise = f == null ? 0 : adris.altoclef.util.helpers.PackPillar.rise(WitherGapTask.grid(mod.getWorld()), at.getX(), at.getY(), at.getZ(), stand);
            h = f == null ? 0 : adris.altoclef.util.helpers.PackPillar.height(rise, f.air(), f.blocks());
            boolean spear = false;
            for (Mob mob : _piglinPack) spear |= typeOf(mob.getMainHandItem()).endsWith("_spear");
            boolean ghast = !mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.monster.Ghast.class,
                    player.getBoundingBox().inflate(adris.altoclef.util.helpers.PackPillar.GHAST), Entity::isAlive).isEmpty();
            no = adris.altoclef.util.helpers.PackPillar.startNo(h, nearest, adris.altoclef.util.helpers.PackPillar.lavaBy(WitherGapTask.grid(mod.getWorld()), player.blockPosition().getX(),
                            player.blockPosition().getY(), player.blockPosition().getZ()), ghast, spear);
            if (h == 0 && f != null) no += String.format(java.util.Locale.ROOT, ", ground %.1f higher beside, %d free over the feet, %d blocks", rise, f.air(), f.blocks());
        }
        if (no != null) {
            if (!no.equals(_pillarNo)) Debug.logInternal(String.format(java.util.Locale.ROOT, "combat: pack pillar: none, %s (nearest %.1f, hp %.1f)", no, nearest, player.getHealth()));
            _pillarNo = no;
            return Event.NONE;
        }
        _pillarNo = null;
        return _commit.startPiglinPillar(tick, h, count, nearest);
    }

    private static String typeOf(ItemStack stack) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    // what the commitment needs of a gap each tick: the task's word on the cell, and how many of the gap's wither skeletons
    // (the ones it began with and any on us since) are alive within the stay range
    private WitherGapRules.Facts gapFacts(LocalPlayer player, List<Foe> foes) {
        double stay = WitherGapRules.stayRange();
        for (Foe foe : foes) {
            if (foe.wither() && foe.distance() <= stay) _gapIds.add(foe.id());
        }
        int near = 0;
        for (Mob mob : _crowdBlazes) {
            if (mob instanceof WitherSkeleton && mob.isAlive() && _gapIds.contains(mob.getId()) && mob.distanceTo(player) <= stay) near++;
        }
        WitherGapTask task = _gapTask;
        return new WitherGapRules.Facts(task != null && task.inCell(), task != null && task.everIn(),
                task == null ? "no task" : task.failed(), near);
    }

    // (Tuning wither_gap) a pickaxe in the hand or the bag: without one the gap's search only finds or roofs a cell
    private static boolean hasPickaxe(AltoClef mod) {
        if (mod.getPlayer().getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) return true;
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (stack.is(net.minecraft.tags.ItemTags.PICKAXES)) return true;
        }
        return false;
    }

    // the meter's run as the flee search, one task for each run
    private adris.altoclef.tasksystem.Task flee() {
        if (_flee == null || _flee.stopped()) _flee = new FleeTask();
        return _flee;
    }

    // a wither skeleton this close to the blaze fight's corner makes it no place to run to: its reach of about 2 and the
    // second (3.3 blocks) it takes to close on a buddy who stopped in the corner
    static final double SHELTER_WITHER = 6;
    private net.minecraft.core.BlockPos _shelterSkipped;
    // run_no_douse: no fire is put out on a run with a wither skeleton this near; the start tick of the run whose corner is off
    static final double DOUSE_WITHER = 8;
    private long _cornerOff = Long.MIN_VALUE;

    private boolean witherNear(net.minecraft.core.BlockPos at, double range) {
        net.minecraft.world.phys.Vec3 c = net.minecraft.world.phys.Vec3.atBottomCenterOf(at);
        for (Mob mob : _crowdBlazes) {
            if (mob instanceof WitherSkeleton && mob.isAlive() && mob.position().distanceTo(c) <= range) return true;
        }
        return false;
    }

    // in contact: a bit past arm's reach, a cube's middle is further off than its edge
    private static final double LAVA_FOE_RANGE = 3.5;
    // blazes this close stay in a run's crowd (see _crowdBlazes)
    static final double BLAZE_CROWD_RANGE = 20;

    // the mob the lava guard leans toward: the fight's own target, else whatever hostile is in contact
    Entity lavaFoe(AltoClef mod) {
        // (the top of a perch is an edge, but nothing is going to knock us off it)
        if (_commit.perching()) return null;
        if (_commit.mode() == Mode.FIGHT) {
            Entity target = mod.getWorld().getEntity(_commit.targetId());
            if (target instanceof Mob mob && mob.isAlive() && mob.distanceTo(mod.getPlayer()) <= LAVA_FOE_RANGE) return mob;
        }
        LocalPlayer player = mod.getPlayer();
        for (Mob mob : _foeMobs) {
            if (mob.isAlive() && mob.distanceTo(player) <= LAVA_FOE_RANGE) return mob;
        }
        return null;
    }

    // (run_break_line) under skeleton fire: a skeleton kind (SkelCover.kind) the skeleton cover's bail counts as shooting
    // (Foe.shooting: a line now, within FOE_RANGE, hit us within SHOT_MEMORY) or one with its bow drawn (MobDefenseChain.drawsBow).
    // every foe is within FOE_RANGE. mobs and foes in step, nearest first
    static List<Mob> underFire(List<Mob> mobs, List<Foe> foes) {
        List<Mob> out = new ArrayList<>();
        for (int i = 0; i < mobs.size() && i < foes.size(); i++) {
            Mob mob = mobs.get(i);
            if (!SkelCover.kind(typeOf(mob))) continue;
            if (foes.get(i).shooting() || MobDefenseChain.drawsBow(mob)) out.add(mob);
        }
        return out;
    }

    // (run_keep_ahead) the melee foes that hold the rule (RunKeepAhead.chaser), their feet as one snapshot; null for none. the
    // line to the buddy is cast only for one between SIGHT_GAP and CHASE_RANGE, where it decides
    private static adris.altoclef.util.helpers.RunKeepAhead.Chase chase(LocalPlayer player, List<Mob> mobs, List<Foe> foes, boolean shaking) {
        int n = Math.min(mobs.size(), foes.size());
        double[] x = new double[n], y = new double[n], z = new double[n];
        int k = 0;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            Mob mob = mobs.get(i);
            Foe foe = foes.get(i);
            if (!mob.isAlive() || !foe.melee() || foe.distance() > adris.altoclef.util.helpers.RunKeepAhead.range(shaking)) continue;
            boolean sight = foe.distance() < adris.altoclef.util.helpers.RunKeepAhead.SIGHT_GAP || player.hasLineOfSight(mob);
            if (!adris.altoclef.util.helpers.RunKeepAhead.chaser(true, foe.distance(), sight, shaking)) continue;
            x[k] = mob.getX();
            y[k] = mob.getY();
            z[k] = mob.getZ();
            nearest = Math.min(nearest, foe.distance());
            k++;
        }
        return adris.altoclef.util.helpers.RunKeepAhead.chase(java.util.Arrays.copyOf(x, k), java.util.Arrays.copyOf(y, k),
                java.util.Arrays.copyOf(z, k), nearest);
    }

    // (run_pack_no_back) an angry pack after the buddy, struck or not, among the chasers
    private static adris.altoclef.util.helpers.RunKeepAhead.Chase withPack(LocalPlayer player, adris.altoclef.util.helpers.RunKeepAhead.Chase chase) {
        if (!adris.altoclef.util.helpers.RunKeepAhead.packOn() || !(player.level() instanceof net.minecraft.client.multiplayer.ClientLevel world)) return chase;
        List<double[]> feet = new ArrayList<>();
        for (Mob m : adris.altoclef.util.helpers.PiglinPackWatch.pack(world, player)) feet.add(new double[]{m.getX(), m.getY(), m.getZ()});
        return adris.altoclef.util.helpers.RunKeepAhead.withPack(chase, feet, player.getX(), player.getY(), player.getZ());
    }

    private List<? extends Mob> _crowdWardens = List.of();
    private List<Mob> _piglinPack = List.of();

    // the goal asks this from the main thread once a tick
    private List<Entity> crowd() {
        LocalPlayer player = _player;
        if (player == null) return new ArrayList<>(_foeMobs);
        List<Entity> crowd = new ArrayList<>(FoeRules.<Mob>crowdWithBlazes(_foeMobs, _crowdBlazes, m -> m.distanceTo(player), Mob::isAlive, BLAZE_CROWD_RANGE));
        // (warden_spot) a run from other mobs steers clear of a warden past the foe list's 16 too
        for (Mob warden : _crowdWardens) {
            if (warden.isAlive() && !crowd.contains(warden)) crowd.add(warden);
        }
        // (zp_pack_seen) nor through an angry pack that has not struck yet
        for (Mob piglin : _piglinPack) {
            if (piglin.isAlive() && !crowd.contains(piglin)) crowd.add(piglin);
        }
        return crowd;
    }

    private static List<Mob> trackedBlazes(AltoClef mod) {
        List<Mob> out = new ArrayList<>();
        try {
            out.addAll(mod.getEntityTracker().getTrackedEntities(Blaze.class));
            // wither skeletons that have not noticed us are not foes, but a run must not steer into them either
            for (WitherSkeleton skeleton : mod.getEntityTracker().getTrackedEntities(WitherSkeleton.class)) {
                if (!out.contains(skeleton)) out.add(skeleton);
            }
        } catch (ConcurrentModificationException ignored) {
            // one tick of stale blazes is fine
        }
        return out;
    }

    // (wither_run_shake) on the run's extra leg one still after the buddy counts as at the clear line: no bite begins there
    private double biteWither(LocalPlayer player) {
        double nearest = nearestWither(player);
        return _commit.shaking() && nearest <= CombatCommit.FOE_RANGE ? Math.min(nearest, CombatCommit.RUN_CLEAR) : nearest;
    }

    // the closest tracked wither skeleton, out of sight or not (trackedBlazes already has every one of them, fresh this tick)
    private double nearestWither(LocalPlayer player) {
        double best = Double.POSITIVE_INFINITY;
        for (Mob mob : _crowdBlazes) {
            if (mob instanceof WitherSkeleton && mob.isAlive()) best = Math.min(best, mob.distanceTo(player));
        }
        return best;
    }

    // one game tick. creeperClose: a lit creeper close enough that we do not sit down to a meal next to it (we do not
    // run from it either, the task walks on). enabled: false is the off switch (altoCommitCombat), the foes are still
    // worked out for the stance and the crit counts but nothing is ever committed to. creeperRepeat: the creeper step just
    // started on one that came back (CreeperStep.escalate), which idle turns into a run
    void tick(AltoClef mod, long now, boolean creeperClose, boolean enabled, boolean creeperRepeat) {
        LocalPlayer player = mod.getPlayer();
        Dimension dimension = WorldHelper.getCurrentDimension();
        // a new player is a respawn or a new world, and a new dimension is a new world too: whatever we were committed to
        // (a run's origin, a target id) died with the old one
        if (player != _player || dimension != _dimension) {
            reset();
            _player = player;
            _dimension = dimension;
        }
        // dead is not a fight or a run or a hold: the entities go away around a corpse and that is not a "fight over"
        if (player.isDeadOrDying() || player.getHealth() <= 0) {
            _commit.reset();
            // (lines only) a pack run that ended in the death
            String packNote = _commit.takePackNote();
            if (packNote != null) Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] " + packNote);
            _nearestMelee = null;
            _swingAt.clear();
            _cellMobs.clear();
            _run = null;
            _flee = null;
            _fight = null;
            _perch = null;
            _wall = null;
            _cover.reset();
            _coverTask = null;
            _notchTask = null;
            _gapTask = null;
            _gapIds.clear();
            _stance = CombatRules.Stance.CALM;
            return;
        }
        _crowdWardens = adris.altoclef.util.helpers.WardenSpot.tick(player);
        countShots(player, now);
        EntityTracker tracker = mod.getEntityTracker();
        Provocations book = tracker.getProvocations();
        MobReachability reach = tracker.getMobReachability();

        List<Mob> mobs = new ArrayList<>();
        List<Foe> foes = new ArrayList<>();
        boolean inFight = _commit.mode() == Mode.FIGHT && !_commit.perching() && !_commit.gapping();
        boolean shotByExcluded = gatherFoes(mod, dimension, book, now, player, mobs, foes, inFight);
        noteCellMobs(mod, player, mobs, foes, book, now);
        noteTridentAshore(mod, player, mobs, foes, now);
        leaveSharedBoat(mod, player);
        if (inFight) addBlazesThatHitUs(mod, dimension, book, now, player, mobs, foes);
        // a swelling creeper stops being angry at us (the fuse goal pushes the chase aside), so the hostile list drops it right when
        // the run away from it needs to see it
        // (Tuning creeper_fight_sees, a fix of 18 Nov 2026, on) and when the next repeat is decided after a run from it that got
        // nowhere: the fight it is due then needs the creeper in the list, and without it the same run began again "from
        // nothing in sight", 18 times in 7 minutes beside one creeper held at 2.8 in a pit (look 129, S171.10)
        boolean creeperRun = _commit.mode() == Mode.RUN && _commit.why() == CombatCommit.Why.REPEAT_CREEPER;
        boolean creeperFight = creeperRepeat && _commit.creeperFightDue(now)
                && adris.altoclef.util.helpers.Tuning.get("creeper_fight_sees", 0) > 0;
        if (creeperRun || creeperFight) addNearCreepers(mod, player, mobs, foes);
        // (S137, the repair after smoke9, Tuning risk_blaze_bite, on under risk_flee) during a run a blaze in its bite is a melee
        // chaser, the rods task's own included: the hits it lands turn the run on it, and so does a flee whose own path costs
        // the hp left. smoke9 r4: two blazes bit 3.1 a second through a run that fled 1 to 2 blocks, 13.9 hp to 0 in 4 s, no foe
        if (_commit.mode() == Mode.RUN && GoalFlee.on()) addBlazesInBite(mod, dimension, book, now, player, mobs, foes);
        sortNearestFirst(mobs, foes);
        _foeMobs = mobs;
        // (Tuning drink_hold_contact) the nearest melee foe, for the food chain's fire resistance hold
        _nearestMelee = null;
        for (int i = 0; i < Math.min(mobs.size(), foes.size()); i++) {
            if (foes.get(i).melee() && mobs.get(i).isAlive()) {
                _nearestMelee = mobs.get(i);
                break;
            }
        }
        _underFire = adris.altoclef.util.baritone.GoalCommittedRun.lineOn() ? underFire(mobs, foes) : List.of();
        _chase = dimension == Dimension.NETHER && adris.altoclef.util.helpers.RunKeepAhead.on() ? withPack(player, chase(player, mobs, foes, _commit.shaking())) : null;
        // the hold's re-run source: who threw the last projectile at us, when it is a blaze or a skeleton. the run steers around it
        // like around any foe, the hostile list alone would leave it blind to a thrower it never carried
        Mob shooter = rangedSource(player, now);
        if (!recovering()) shooter = null;
        boolean freshShot = shooter != null && now - _shooterAt <= RecoverHold.SHOT_SOURCE_TICKS;
        if (shooter != null && !mobs.contains(shooter)) {
            List<Mob> withShooter = new ArrayList<>(mobs);
            withShooter.add(shooter);
            _foeMobs = withShooter;
        }
        _crowdBlazes = trackedBlazes(mod);
        // the pearl hunt owns the feet while endermen are the only thing around: a run from a teleporter goes nowhere and a
        // heal hold would sit in the open. the nook it is in (or digging) is the whole answer, so nothing is committed to.
        // the foes stay, the stance (the gapple at 8 hp) and the aura's contact swings still hear about them
        boolean standDown = EndermanNook.brainStandsDown(PearlHuntHook.running(now), mobs.size(),
                (int) mobs.stream().filter(m -> m instanceof Enderman).count());
        enabled &= !standDown;

        // the edge scan once a tick for everybody: the way fight's engage, the fight's shield and the run's shield
        boolean blazeContact = blazeInContact(mod, player);
        boolean rim = onRim(mod, player, foes, blazeContact);
        Foe target = null;
        if (_commit.mode() == Mode.FIGHT) {
            Entity entity = mod.getWorld().getEntity(_commit.targetId());
            if (entity instanceof Mob mob && mob.isAlive()) {
                target = tridentRun(foe(dimension, mob, mob.distanceTo(player), book, now, player).withPatrol(patrol(mod, mob, player)), mob, player);
                if (_tridentAshore.from() == mob.getId()) target = runFrom(target);
            }
            noteEnderGone(dimension, entity, entity instanceof Mob m && m.isAlive(), player);
        }
        boolean lavaClose = lavaClose(mod, player, foes, target);
        _cubeHazard = rim || lavaClose;
        int lavaDepth = lavaClose ? LavaShore.lavaDepthNear(CliffAvoidance.of(mod.getClientBaritone().bsi), player.getX(), player.getY(), player.getZ(),
                LavaShore.GROUND_CLEAR) : -1;

        // the name is written down while the target is alive, a dead mob is already gone from the world by the time we say so.
        // by id: "the last name we saw" said zombie for a skeleton whose fight ended before anyone looked at it
        if (target != null && _commit.mode() == Mode.FIGHT) _names.note(_commit.targetId(), nameOf(mod, _commit.targetId()));
        String fighting = _names.of(_commit.targetId());
        if (enabled) {
            // how far the run got, asked before the step: an end chained into a new run has moved the origin by the time we say so
            int blocks = (int) Math.round(Math.hypot(player.getX() - _commit.originX(), player.getZ() - _commit.originZ()));
            _commit.perchFacts(perchFacts(mod, player, mobs, foes, now));
            // (Tuning box_stamp_fight, on: a fix, 10 Nov 2026. the standing pillbox's stamp, by which a walker by its wall that never
            // hits is no progress, came from the rods task's tick alone, which a fight takes: 40 ticks into every fight from the box
            // the rule was off, and a wither skeleton outside the wall held the buddy 18 game minutes in its cell, unhurt, the
            // order stalled (realfort-route-17 run 19). the buddy's feet in the standing box keep the stamp fresh)
            if (adris.altoclef.util.helpers.Tuning.get("box_stamp_fight", 0) > 0
                    && adris.altoclef.util.helpers.BlazeShelter.inStandingBox(player.blockPosition())) {
                adris.altoclef.util.helpers.BlazeShelter.boxStands(now);
            }
            // (S137 step 3, Tuning risk_flee: the danger meter decides the runs, where it reads, and the mob field says whether
            // the flee search has anywhere calmer to go than the cell the buddy is in)
            adris.altoclef.util.helpers.DangerMeter.Level steering = GoalFlee.on() ? adris.altoclef.util.helpers.DangerShadow.steering() : null;
            // (the repair after smoke8, Tuning risk_flee_lost) the walked flee path's rest as the walk's last check priced it
            double fleeAhead = Double.NaN;
            if (steering != null && _commit.mode() == Mode.RUN) {
                baritone.pathing.path.PathExecutor fleeing = mod.getClientBaritone().getPathingBehavior().getCurrent();
                if (fleeing != null && fleeing.getPath().getGoal() instanceof GoalFlee) fleeAhead = fleeing.riskAhead();
            }
            _commit.meter(steering, steering != null && calmHere(mod, player, now, steering),
                    steering != null && goalWay(mod, player, now, steering), fleeAhead, verdictHp(player));
            // (Tuning wither_run_turn, off) what the run's own search expects it to cost, the searches since it began only
            if (_commit.mode() != Mode.RUN) _runBeganAt = -1;
            else if (_runBeganAt < 0) _runBeganAt = System.currentTimeMillis();
            var packWay = _runBeganAt < 0 ? null : baritone.behavior.PathingBehavior.mobCostSince(_runBeganAt);
            boolean shielded = player.getOffhandItem().is(Items.SHIELD) || mod.getItemStorage().hasItem(Items.SHIELD);
            _commit.packWay(shielded ? (int) adris.altoclef.util.helpers.Tuning.get("wither_run_turn", 0) : 0, packWay == null ? Double.NaN : packWay.hp(), verdictHp(player) - witherToCome(player));
            // (Tuning witch_no_melee, a fix of 13 Nov 2026, on: a witch is a run out of its range, never a melee fight)
            _commit.witchNoMelee(adris.altoclef.util.helpers.Tuning.get("witch_no_melee", 0) > 0);
            // (Tuning unarmed_no_corner_fight, a fix of 13 Nov 2026, on: unarmed, a run with no room puts up a wall, CornerWallTask;
            // the world is asked only during a run, the only time the machine wants the answer)
            boolean wallOn = adris.altoclef.util.helpers.Tuning.get("unarmed_no_corner_fight", 0) > 0;
            _commit.unarmedNoCornerFight(wallOn);
            // (Tuning unarmed_no_chase_fight, a fix of 13 Nov 2026, on: unarmed, the chased-too-long turn is the same wall)
            boolean chaseWallOn = adris.altoclef.util.helpers.Tuning.get("unarmed_no_chase_fight", 0) > 0;
            _commit.unarmedNoChaseFight(chaseWallOn);
            _commit.wallFacts((wallOn || chaseWallOn) && _commit.mode() == Mode.RUN && CornerWallTask.offered(mod),
                    _wall == null ? CombatCommit.WallState.NONE : _wall.state());
            // (Tuning skel_cover and skel_close_rule, fixes of 13 Nov 2026, on: the overworld's skeletons. the cover is wanted under
            // its hp line with one in sight within range, and on offer with a full block in the bag or ground to dig; the machine
            // hears whether it takes the buddy and what the close rule needs. the nether and the end hand in nothing)
            boolean overworld = dimension == Dimension.OVERWORLD;
            boolean coverOn = overworld && SkelCover.coverOn();
            boolean closeOn = overworld && SkelCover.closeOn();
            // (Tuning witch_cover, a fix of 14 Nov 2026, on: a witch is a kind the cover acts on, WitchRules. its hit, or a poison
            // tick with a witch within 16, wants the cover; the witches are looked at with the skeletons)
            boolean witchCover = coverOn && WitchRules.coverOn();
            _seen = coverOn || closeOn ? SkelCoverTask.scan(mod, player, SkelCover.range(), witchCover) : SkelCoverTask.Seen.NONE;
            int lines = _seen.lines().size();
            boolean poisoned = player.hasEffect(MobEffects.POISON);
            boolean witchWanted = witchCover && WitchRules.coverWanted(true, player.getHealth(), witchHitLately(foes), poisoned, _seen.witchNearest());
            // (Tuning mounted_no_run, a fix of 14 Nov 2026, on: MountRules. a melee mob on a mount is never run from on foot: with no
            // sword or axe, or under its fight line, one about wants the cover; the machine hears which foes ride one and whether
            // a blade is at hand, the bag asked only with one about)
            boolean mountOn = overworld && MountRules.on();
            Set<Integer> mountedIds = mountOn ? mountedIds(mobs, foes) : Set.of();
            Foe mount = nearestMounted(foes, mountedIds);
            boolean mountBlade = mount != null && hasBlade(mod);
            _commit.mountFacts(mountOn, mountedIds, mountBlade);
            // (Tuning mount_hole, a fault fix of 24 Dec 2026, on: MountRules.holeOn) with one about the machine may ask for the cover in
            // place of a run at any hp, and it digs in sand
            _mountHole = coverOn && mount != null && MountRules.holeOn();
            boolean mountWanted = coverOn && mount != null && !MountRules.fight(mountBlade, player.getHealth());
            boolean coverWanted = (coverOn && SkelCover.wanted(true, player.getHealth(), lines, SkelCover.hpLine())) || witchWanted || mountWanted;
            // (Tuning skel_cover_wet_fail, a fix of 14 Nov 2026, on: no cover is offered in water, the run's rules have it)
            boolean wetFail = coverOn && SkelCover.wetFailOn();
            // (Tuning cave_notch_cover, off: a notch in a cave wall within reach is a cover on offer too, the dug blocks shut it)
            boolean coverAtHand = (coverWanted || _cover.on()) && (CornerWallTask.offered(mod) || notchHere(mod, player, now));
            boolean coverWet = wetFail && (player.isInWater() || witchSwim(now) && !player.onGround());
            boolean coverOffered = coverAtHand && !coverWet;
            boolean coverTakes = coverOn && _cover.takes(now, coverWanted, coverOffered);
            boolean mountReady = _mountHole && !(wetFail && player.isInWater()) && _cover.takes(now, true, CornerWallTask.offered(mod));
            // (E1220-2359.1) why the cover does not take the buddy, for the witch run's note: nothing hangs on it
            _commit.coverWhyNot(coverTakes || !coverOn ? null : !coverWanted && !_cover.on() ? "not wanted" : coverWet ? "in water"
                    : !coverAtHand ? "nothing to build or dig with" : "waiting to retry");
            // (Tuning skel_cover_over_runs and skel_cover_dig_first, fixes of 14 Nov 2026, on: the machine hears whether the
            // ground digs here and whether lava is near, asked only while the cover is in play; the cover digs first with its
            // key, or with a melee mob about)
            boolean overRuns = coverOn && SkelCover.overRunsOn();
            // (witch_cover: asked for the witch's cover too, the run stays where lava is near or the ground will not dig)
            // (flee_arrow_dig) and in a run that took an arrow lately: the dig-in it may end in asks the ground, the skeleton in
            // sight this tick or not
            boolean arrowAsk = overRuns && CombatCommit.fleeArrowDigOn() && _commit.mode() == Mode.RUN
                    && now - _shotTick <= CombatCommit.ARROW_DIG_TICKS;
            boolean asked = ((overRuns || witchCover) && (coverWanted || _cover.on())) || arrowAsk || _mountHole;
            // (cave_notch_cover: or a notch in a cave wall within reach, where the floor will not dig: the cover then holds against
            // melee mobs as the dug-in hole does, in place of the run that ended cornered in 8 of 11 underground deaths read)
            boolean digHere = asked && ((_coverTask != null && _coverTask.digging())
                    || (player.onGround() && CornerWallTask.diggable(mod, mod.getWorld(), player.blockPosition()))
                    || (_mountHole && player.onGround() && CornerWallTask.diggable(mod, mod.getWorld(), player.blockPosition(),
                            adris.altoclef.util.helpers.CornerWall.DEPTH, true))
                    || notchHere(mod, player, now));
            boolean lavaNear = asked && lavaAbout(mod, player);
            // (witch_cover: the witch's cover digs first whatever dig_first says: its line is no line a block on it would keep)
            _coverDig = (coverOn && SkelCover.digFirstOn()) || (overRuns && meleeWithin(foes, _seen, CombatCommit.FOE_RANGE))
                    || witchWanted || _cover.witch() || mountWanted || _cover.mount();
            // (Tuning pillbox_hold_melee, a fix of 14 Nov 2026, on: standing shut in, the four cells at the eye's height and the one
            // over the head solid, a melee mob at the walls cannot reach in: the cover holds against it, and the aura's hands stay
            // on what hits in reach with a line)
            _shutIn = coverOn && SkelCover.holdMeleeOn() && _cover.on() && _coverTask != null && player.onGround()
                    && SkelCoverTask.shutIn(mod.getWorld(), player.blockPosition());
            // (Tuning cover_melee_hold, 24 Nov 2026, off) while the cover is in play, key on or off (off: the machine's note only):
            // the cells at the eye's height around the feet, walled with all four up, counted for a pillbox under way while the
            // cover's task runs, and the adult zombie kinds among the melee foes
            boolean holdAsk = coverOn && (coverTakes || _cover.on());
            int wallsUp = holdAsk ? SkelCoverTask.wallsUp(mod.getWorld(), SkelCoverTask.wallFeet(mod.getWorld(), player)) : 0;
            boolean building = _cover.on() && _coverTask != null;
            _commit.skelFacts(coverOn || closeOn ? new CombatCommit.Skel(_seen.kinds(), _seen.lineIds(), closeOn,
                    closeOn && lines > 0 && hasSword(mod), closeOn && lines > 0 ? armourPieces(player) : 0, coverTakes,
                    SkelCover.closeHp(), SkelCover.range(), digHere, lavaNear, overRuns, witchCover ? _seen.witchIds() : Set.of(), _shutIn,
                    wallsUp == 4, building ? wallsUp : 0, holdAsk ? adultZombieIds(mobs, foes) : Set.of()) : null);
            _commit.witchBoxTop(adris.altoclef.util.helpers.Tuning.get("witch_box_zombie", 0) > 0 && building
                    && foes.stream().anyMatch(f -> f.kind() == Kind.LOBBER && _seen.witchIds().contains(f.id()))
                    && _coverTask.wallsUpTopToCome(mod.getWorld()));
            _commit.mountCover(mountReady, _mountHole && (building ? _coverTask.boxUnderWay()
                            : player.onGround() && SkelCoverTask.blocksForBox(mod)),
                    mountOn && MountRules.noPerchOn() ? tallMounts(player, mobs, mountedIds) : Set.of());
            // (the flee fixes of 17 Nov 2026, test vlucht: one_melee_fight, cover_keep, flee_arrow_dig, all off) on the ground (the
            // overworld only: the other dimensions keep their own fights), a sword or an axe in the bag (asked only with
            // one_melee_fight on and a melee mob within the low hp range), the cover under way on the last step, its hp line
            _commit.fleeFacts(overworld && player.onGround(),
                    overworld && CombatCommit.oneMeleeFightOn() && meleeWithinRange(foes, CombatCommit.LOW_HP_RANGE) && hasBlade(mod),
                    _cover.on(), SkelCover.hpLine());
            _commit.creeperAlive(_commit.why() == CombatCommit.Why.REPEAT_CREEPER
                    && adris.altoclef.util.helpers.Tuning.get("creeper_alive_run", 0) > 0 && creeperAliveNear(mod, player));
            // (Tuning witch_melee_reach, a fix of 14 Nov 2026, on: a witch within reach is a melee foe with a sword or an axe at hand
            // and no other shooter's line; the bag is asked only with a witch in reach)
            boolean witchReach = WitchRules.meleeReachOn();
            // (witch_reach_shut, on) and whether the buddy stands shut in: the reach rule's fight never starts out of a shut cover
            // (cell_mob_swing) a witch in the hole with the buddy is not outside its walls
            _commit.witchMeleeFacts(witchReach, witchReach && witchInReach(foes) && hasBlade(mod),
                    witchReach && WitchRules.reachWaits(WitchRules.reachShutOn(), player.onGround()
                            && SkelCoverTask.shutIn(mod.getWorld(), player.blockPosition()),
                            // (witch_reach_building) nor out of a pillbox with its walls up and the top on its way
                            adris.altoclef.util.helpers.Tuning.get(WitchRules.REACH_BUILDING, 0) > 0,
                            _cover.on() && _coverTask != null && _coverTask.wallsUpTopToCome(mod.getWorld()))
                            && foes.stream().noneMatch(f -> f.kind() == Kind.LOBBER && _cellMobs.contains(f.id())));
            // (Tuning witch_close_fight, off: a witch within 4 with a line is fought before any cover or run) the bag and the
            // weakness are asked only with a witch within the fight's keep range
            boolean witchClose = WitchRules.closeFightOn();
            boolean witchNear = witchClose && witchWithin(foes, WitchRules.CLOSE_KEEP);
            _commit.witchCloseFacts(witchClose, witchNear && hasBlade(mod), witchNear && player.hasEffect(MobEffects.WEAKNESS));
            // (Tuning witch_strike, at 3 by default: out of a witch's cover with the hp back, at 2 on sight too, the witch near by is struck down)
            // asked only with a witch in range while it may start: not in water, not seated, not on the wing
            boolean strikeSight = WitchRules.strikeOnSight();
            boolean strike = WitchRules.strikeOn() && (strikeSight || now - _cover.witchOutAt() <= WitchRules.STRIKE_ARM_TICKS)
                    && witchWithin(foes, WitchRules.STRIKE_RANGE) && !player.isInWater() && !player.isPassenger() && !player.isFallFlying();
            _commit.witchStrikeFacts(strike, strikeSight, _cover.witchOutAt(), strike && hasBlade(mod),
                    strike && player.hasEffect(MobEffects.WEAKNESS), strike && player.hasEffect(MobEffects.POISON),
                    strike && raiderAbout(mod));
            // (Tuning witch_strike_poison, a fault fix of 22 Dec 2026, on) the poison still to come, for the strike that waits for the cover
            net.minecraft.world.effect.MobEffectInstance strikePoison = strike && adris.altoclef.util.helpers.Tuning.get("witch_strike_poison", 0) > 0
                    ? player.getEffect(MobEffects.POISON) : null;
            _commit.witchStrikePoison(strikePoison == null ? 0
                    : adris.altoclef.util.helpers.BurnClock.poisonHp(strikePoison.getDuration(), strikePoison.getAmplifier(), player.getHealth()));
            _commit.witchCoverSoon(_cover.soon(now));
            _commit.witchBailPoison(player.hasEffect(MobEffects.POISON) && adris.altoclef.util.helpers.Tuning.get("witch_bail_poison", 1) > 0);
            _commit.witchStrikePast(WitchRules.strikePastOn() && player.getArmorValue() >= WitchRules.STRIKE_PAST_ARMOUR
                    && witchWithin(foes, WitchRules.STRIKE_KEEP) ? plainSkeletons(mod) : null);
            // (Tuning strike_no_way, a fault fix of 22 Dec 2026, on) no strike at a witch the approach would refuse to walk to
            _commit.witchStrikeNoWay(strike && adris.altoclef.util.helpers.Tuning.get("strike_no_way", 0) > 0 ? refusedWitches(mod, foes) : java.util.Set.of());
            // (Tuning wither_gap) the world's side of a gap that holds, handed over before the step as the perch's is
            if (_commit.gapping()) _commit.gapFacts(gapFacts(player, foes));
            if (_commit.notching() && _notchTask != null) {
                _commit.notchFacts(_notchTask.facts(now, adris.altoclef.util.helpers.PiglinPackWatch.within(mod.getWorld(), player)));
            }
            // (Tuning pack_run_early, a fix of 3 Dec 2026, on: the pack of wither skeletons on our floor, PackRunEarly) the nether only
            _commit.packFacts(dimension == Dimension.NETHER && adris.altoclef.util.helpers.PackRunEarly.on()
                    ? packFacts(player, mobs, foes, now) : null);
            // (Tuning warden_anger, a fix of 28 Dec 2026, on) the wardens about by their anger
            double[] wardens = adris.altoclef.util.helpers.WardenSpot.byAnger(player, _crowdWardens);
            _commit.wardenFacts(wardens[2], wardens[1], wardens[0]);
            // (Tuning zp_pack_seen, zp_pack_run, fixes of 26 Dec 2026, on: the angry zombified piglins on their way, PiglinPack; its lines always)
            adris.altoclef.util.helpers.PiglinPack.Facts piglins = dimension == Dimension.NETHER
                    ? adris.altoclef.util.helpers.PiglinPackWatch.facts(mod.getWorld(), player) : adris.altoclef.util.helpers.PiglinPack.Facts.NONE;
            _piglins = piglins;
            _piglinPack = dimension == Dimension.NETHER ? adris.altoclef.util.helpers.PiglinPackWatch.pack(mod.getWorld(), player) : List.of();
            _commit.piglinFacts(adris.altoclef.util.helpers.Tuning.get(adris.altoclef.util.helpers.PiglinPack.SEEN, 0) > 0 ? piglins.nearest() : Double.POSITIVE_INFINITY,
                    piglins.way() == adris.altoclef.util.helpers.PackWayOut.Answer.OPEN && !rim && adris.altoclef.util.helpers.Tuning.get(adris.altoclef.util.helpers.PiglinPack.RUN, 0) > 0 ? piglins.pack() : Set.of());
            _commit.piglinPack(dimension == Dimension.NETHER ? adris.altoclef.util.helpers.PiglinPackWatch.packCount() : 0, adris.altoclef.util.helpers.PiglinPackWatch.closing(),
                    adris.altoclef.util.helpers.PiglinPackWatch.walking(mod.getWorld()));
            String piglinLine = _piglinEpisode.tick(now, !piglins.pack().isEmpty(), dimension == Dimension.NETHER ? adris.altoclef.util.helpers.PiglinPackWatch.count() : 0,
                    piglins.nearest(), piglins.way(), player.getHealth(), _commit.mode() == Mode.RUN);
            if (piglinLine != null) {
                Debug.logInternal("combat: [nether] " + piglinLine + (piglinLine.startsWith("piglin pack:")
                        ? ", " + adris.altoclef.util.helpers.PiglinPackWatch.calmLine() : ""));
            }
            // (Tuning shield_takeover, a fix of 3 Dec 2026, on: a blow the shield took counts as a hit for the takeover)
            _commit.shieldTakeover(shieldTakeoverOn());
            _commit.witherCornerNext(adris.altoclef.util.helpers.Tuning.get("wither_corner_next", 0) > 0);
            _commit.witherBeforeCube(adris.altoclef.util.helpers.CubeReach.witherFirstOn());
            // (Tuning hit_pick_cube_hitter, a fault fix of 16 Dec 2026, on) a cube in contact turns a run only when it hit the run
            _commit.hitPickCubeHitter(adris.altoclef.util.helpers.Tuning.get("hit_pick_cube_hitter", 0) > 0);
            // (Tuning cornered_line) the foes in reach with no line to us, the ray only for those in reach
            boolean cornerLine = adris.altoclef.util.helpers.Tuning.get("cornered_line", 0) > 0;
            _commit.lineFacts(cornerLine, cornerLine ? CombatCommit.noLineInReach(foes, target,
                    id -> !(mod.getWorld().getEntity(id) instanceof Mob m) || m.hasLineOfSight(player)) : Set.of());
            CombatCommit.Tick tick = new CombatCommit.Tick(now, player.getHealth(), player.getX(), player.getZ(), foes, target,
                    way(mod, mobs, foes).withRim(rim).withLavaClose(lavaClose).withLavaDepth(lavaDepth), armed(mod, foes), tryingToMove(mod, player), creeperRepeat, body(mod, dimension),
                    boxedIn(mod, player, mobs, foes), 0, _commit.recovering() && (freshShot || blazeWatching(mod, player)), lingering(player));
            // (Tuning zp_pack_notch_first, off) the slot is looked for before the step, so the early run does not begin first
            WitherGapRules.Plan slot = _commit.mode() == Mode.NONE && dimension == Dimension.NETHER && adris.altoclef.util.helpers.PackNotch.on()
                    && adris.altoclef.util.helpers.PackNotch.first() ? notchPlan(mod, player, now, rim) : null;
            _commit.notchHold(slot != null);
            // (rim_chain_let_go) a swing that went out is a blow given
            long swings = mod.getControllerExtras().swings();
            if (swings != _swingsSeen) _commit.struck();
            _swingsSeen = swings;
            Event event = _commit.step(tick);
            boolean mountTook = _commit.takeMountTook();
            String note = _commit.takeNote();
            if (note != null) Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] " + note);
            String heldNote = _commit.takeStrikeHeld();
            if (heldNote != null) Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] " + heldNote);
            String perchNote = _commit.takePerchNote();
            if (perchNote != null) Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] " + perchNote);
            String holdNote = _commit.takeHoldNote();
            if (holdNote != null) Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] " + holdNote);
            String packNote = _commit.takePackNote();
            if (packNote != null) Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] " + packNote);
            // (shield_takeover) the fight turned on a foe whose blows only the shield took
            int turned = _commit.takeShieldTurned();
            if (turned >= 0 && mod.getWorld().getEntity(turned) instanceof Mob turnedMob) {
                Debug.logInternal(String.format(java.util.Locale.ROOT, "combat: [%s] shield block counts as a hit: %s at %.1f",
                        dimension.name().toLowerCase(java.util.Locale.ROOT), MobReachability.shortName(turnedMob), turnedMob.distanceTo(player)));
            }
            // (Tuning wither_gap, off: a run from two or three wither skeletons at good health, begun this step or going on, is
            // the fight from a cell they cannot enter, found or made, where there is one)
            if (_commit.mode() == Mode.RUN && dimension == Dimension.NETHER && WitherGapRules.on()) {
                Event gap = gapTry(mod, player, now, tick, foes, event);
                if (gap != Event.NONE) event = gap;
            }
            // (Tuning zp_pack_notch, off) an angry pack on its way with no way out from it: into a slot in the rock
            if (event == Event.NONE && _commit.mode() == Mode.NONE && dimension == Dimension.NETHER && adris.altoclef.util.helpers.PackNotch.on()) {
                if (slot == null) slot = notchPlan(mod, player, now, rim);
                if (slot != null) event = notchStart(tick, slot);
            }
            // (Tuning zp_pack_pillar, off) or up on a pillar
            if (event == Event.NONE && _commit.mode() == Mode.NONE && dimension == Dimension.NETHER && adris.altoclef.util.helpers.PackPillar.on()) {
                event = pillarTry(mod, player, now, tick, rim);
            }
            // (skel_cover) the cover holds only with nothing committed; a run or a fight that takes over ends it, and the next
            // stretch with nothing committed asks again
            if (!coverOn) {
                _cover.interrupt(now, overworld ? "skel_cover off" : "left the overworld");
            } else if (_commit.mode() == Mode.NONE) {
                // (Tuning skel_cover_hold, a fix of 14 Nov 2026, on: out at full hp, or at the line with no line for 5 s; the stall
                // out only into no line) (skel_cover_over_runs: a melee mob close to the cover keeps it as a skeleton does)
                _cover.holdRules(SkelCover.holdOn());
                // (witch_cover: the poison and the witches' lines keep the cover, WitchRules)
                _cover.witchFacts(witchCover, witchWanted, poisoned, _seen.witchLines().size(), _seen.witchLineDist(), _seen.witchNearest());
                // (mounted_no_run: a mounted mob within 16 keeps the cover, and 5 s after)
                _cover.mountFacts(coverOn && mountOn, mountWanted || mountTook, nearestMountedDistance(foes, mountedIds));
                // (cover_night_hold: at night the far exit waits for full hp)
                _cover.nightFacts(SkelCover.nightHoldOn(), !mod.getWorld().isBrightOutside());
                // (night_hole_bedless, off: a cover taken on the surface at night is held until dawn; the night by the clock, the
                // surface as the night hole has it)
                boolean dawnKey = SkelCover.nightHoleOn();
                _cover.nightHoleFacts(dawnKey, dawnKey && adris.altoclef.tasks.speedrun.gamer.NightShelter.dark(!mod.getWorld().isBrightOutside(),
                        mod.getWorld().getOverworldClockTime(), 0), dawnKey && adris.altoclef.tasks.speedrun.gamer.SmeltSurface.depthBelowSky(mod)
                        <= adris.altoclef.tasks.speedrun.gamer.NightShelter.SURFACE_DEPTH);
                // (flee_arrow_dig) the run just ended for an arrow in a dig-in the cover had not taken the buddy for: taken now
                if (_commit.arrowDug()) _cover.force(now, player.getHealth());
                _cover.step(now, coverWanted || mountTook, coverOffered || mountTook, player.getHealth(), SkelCover.hpLine(), lines, _seen.lineDist(), _seen.nearest(),
                        mod.getFoodChain().isTryingToEat(), _coverTask == null ? null : _coverTask.failed(), mod.getFoodChain().hasFood(),
                        overRuns && meleeWithin(foes, _seen, CombatCommit.LOW_HP_RANGE));
            } else {
                // (E1220-2359.1) with the clause that let go of it: a witch cover at 9 hp was dropped a second into its dig and
                // nothing said why
                if (_cover.on()) {
                    _cover.interrupt(now, (_commit.mode() == Mode.RUN ? "a run took over" : "a fight took over")
                            + " (the cover now: " + _commit.coverLost(tick) + ")");
                }
            }
            String coverNote = _cover.takeNote();
            if (coverNote != null) Debug.logInternal("combat: " + coverNote);
            if (!_cover.on()) {
                _coverTask = null;
            } else if (_coverTask == null) {
                _coverTask = new SkelCoverTask(this::seen, () -> _coverDig, () -> _shotTick, _cover.witch(), _cover.mount())
                        .inSand(() -> _mountHole);
                mod.getClientBaritone().getPathingBehavior().cancelEverything();
            }
            // (unarmed_no_corner_fight) the wall the machine asked for: a new build for each round, the run's path let go of so it
            // does not walk the buddy off the spot
            if (_commit.walling()) {
                if (_wall == null || _wallRound != _commit.wallRound()) {
                    _wall = new CornerWallTask(_commit.wallFoeId());
                    _wallRound = _commit.wallRound();
                    mod.getClientBaritone().getPathingBehavior().cancelEverything();
                }
            } else {
                _wall = null;
            }
            if (event == Event.FIGHT_DEAD) piglinNext(mod, player, dimension, now, rim);
            // the heal wait starts when the run (and the fight it may have turned into) is all over
            if (_commit.mode() == Mode.RUN) {
                // (the repair after smoke8, risk_camp_back) the most hp a run for the danger meter began at since the last
                // settle: the camp's way back waits while the hp is no more than that and the group is still there
                if (!_ranSince) {
                    _runHp = 0;
                    _runDanger = false;
                }
                if (_commit.why() == CombatCommit.Why.DANGER) {
                    _runDanger = true;
                    _runHp = Math.max(_runHp, (float) verdictHp(player));
                }
                _ranSince = true;
            } else if (_commit.mode() == Mode.NONE && _ranSince) {
                _ranSince = false;
                _lastRunEnd = now;
                _lastRunHp = _runDanger ? _runHp : -1;
            }
            // a fight that just started has its target in the world right now, which is the only chance to learn its name
            if (_commit.mode() == Mode.FIGHT && !_commit.perching() && !_commit.gapping()) {
                _names.note(_commit.targetId(), nameOf(mod, _commit.targetId()));
                _fightName = _names.of(_commit.targetId());
            }
            // same chance for the enderman gone line: one that the step just picked and that blinks off before the next tick
            // would never have been written down
            if (_commit.mode() == Mode.FIGHT && mod.getWorld().getEntity(_commit.targetId()) instanceof Enderman man && man.isAlive()) {
                noteEnderGone(dimension, man, true, player);
            }
            // (decision 10: a fight from no fight, begun while the task walked to its place or worked there, is its piece in hand)
            if (event == Event.FIGHT_START) noteOnWay(mod, now);
            if (_commit.mode() != Mode.FIGHT) _onWay = false;
            if (event != Event.NONE) {
                // the old one ended and the next one started on the same step, both get their line, in that order
                if (_commit.endedFirst() != Event.NONE) log(mod, dimension, _commit.endedFirst(), fighting, mobs, blocks);
                log(mod, dimension, event, fighting, mobs, blocks);
                if (event == Event.RUN_CLEAR || _commit.endedFirst() == Event.RUN_CLEAR) creeperWayBan(mod, dimension, player);
                // a new run is a new origin, a new fight is a new target, whatever the old ones were
                _run = null;
                _flee = null;
                // (the memory, Tuning risk_memory_s: a run for the danger meter gives the task's way up for what is in the
                // mob field now. those mobs stay in the field after they lose interest, so the next search still pays for
                // them and the walk does not go to and fro between two groups)
                if (_commit.mode() == Mode.RUN && _commit.why() == CombatCommit.Why.DANGER
                        && (event == Event.RUN_START || event == Event.FIGHT_TO_RUN)) {
                    int kept = adris.altoclef.util.helpers.RiskField.remember(now, adris.altoclef.util.helpers.DangerShadow.counted());
                    if (kept > 0) Debug.logInternal("risk memory: " + kept + " more kept (a run for the danger meter began)");
                }
                // the nether sweep keeps off the spot we were chased out of by a heavy hitter (nether coordinates only, the
                // zones mean nothing in another dimension)
                if (dimension == Dimension.NETHER && _commit.mode() == Mode.RUN && _commit.why() == CombatCommit.Why.HEAVY
                        && (event == Event.RUN_START || event == Event.FIGHT_TO_RUN)) {
                    RunZones.INSTANCE.add(_commit.originX(), _commit.originZ(), now, RunZones.RADIUS);
                }
                // a run from a crowd or low hp next to a wither pack: the spawner walk keeps off the pack's closet too
                if (dimension == Dimension.NETHER && _commit.mode() == Mode.RUN
                        && (_commit.why() == CombatCommit.Why.CROWD || _commit.why() == CombatCommit.Why.LOW_HP
                        || _commit.why() == CombatCommit.Why.DANGER)
                        && (event == Event.RUN_START || event == Event.FIGHT_TO_RUN)) {
                    double[] pack = CollectBlazeRodsTask.witherPackCenter(mod, new Vec3(_commit.originX(), player.getY(), _commit.originZ()), BlazeFightRules.PACK_SPAWNER_RADIUS);
                    if (pack != null) {
                        RunZones.INSTANCE.add(pack[0], pack[1], now, RunZones.PACK_RADIUS);
                        Debug.logInternal("zone: wither pack at " + Math.round(pack[0]) + "," + Math.round(pack[1]) + " r" + (int) RunZones.PACK_RADIUS);
                    }
                }
                // a fight that took over from a run: the run's path is still alive, and CritTiming holds the opener while one is
                // (the perch stands where we are, the run's path would walk us off before the pillar is up)
                if (event == Event.RUN_TO_FIGHT || event == Event.RUN_CHASED_FIGHT || event == Event.PERCH_START || event == Event.GAP_START
                        || event == Event.FIGHT_START && _commit.strikeFromRun()) {
                    mod.getClientBaritone().getPathingBehavior().cancelEverything();
                }
            }
            String gapNote = _commit.takeGapNote();
            if (gapNote != null) Debug.logInternal((_notchTask != null ? "combat: notch: " : "combat: wither gap: ") + gapNote
                    + (_notchTask != null && event == Event.GAP_END ? ", " + _notchTask.tally() : ""));
            String pairNote = _commit.takePairNote();
            if (pairNote != null) Debug.logInternal("combat: wither pair fight: " + pairNote);
        } else if (_commit.mode() != Mode.NONE) {
            // switched off in the middle of one: let go of it, no line (it is not a transition the machine made)
            _commit.reset();
            _ranSince = false;
            _cover.reset();
            _coverTask = null;
        } else {
            // (skel_cover: nothing is committed to while switched off, the cover included)
            _cover.reset();
            _coverTask = null;
            // only the heal-up hold: the grudges and the cooldown of an idle machine stay where they were (the night pillar
            // switches us off every tick it stands down)
            dropHold();
        }
        if (_commit.mode() != Mode.RUN) {
            _run = null;
            _flee = null;
            _stand.reset();
        }
        if (_commit.mode() != Mode.FIGHT) _fight = null;
        if (!_commit.perching()) _perch = null;
        if (!_commit.walling()) _wall = null;
        if (!_commit.gapping()) {
            _gapTask = null;
            _notchTask = null;
            _gapIds.clear();
        }

        // running: a zombie that keeps pace with us is the one we are running from, not one that is stuck
        reach.setFleeing(_commit.mode() == Mode.RUN);

        _swingAt.clear();
        int meleeNear = 0;
        int meleeAround = 0;
        double nearest = Double.POSITIVE_INFINITY;
        boolean shotAt = shotByExcluded;
        double nearestFast = Double.POSITIVE_INFINITY;
        double nearestMelee = Double.POSITIVE_INFINITY;
        boolean covered = covering();
        // (Tuning poison_eat, a fix of 14 Nov 2026, on: WitchRules) poisoned, a witch 5 or more off or with no line is no reason to
        // put off a bite: test heel's buddy ate nothing through 10 to 17 hp of poison, "too close to eat" at 12 m and "a shooter has
        // a line on us", with no saturation for the regen. the skeletons keep their rule
        boolean poisonEat = WitchRules.poisonEatOn();
        boolean poisonedNow = player.hasEffect(MobEffects.POISON);
        // (poison_after_bite) the poison ran out moments ago at low hp: the witch goes on as she does for a poisoned buddy
        if (player.isDeadOrDying() || _poisonedIn != player.level()) {
            _poisonedAt = -1;
            _biteWatch.reset();
        }
        _poisonedIn = player.level();
        if (poisonedNow) _poisonedAt = now;
        boolean biteFinish = adris.altoclef.util.helpers.BiteFinish.on();
        boolean chewing = chewingFood(mod, player);
        if (_biteWatch.before(biteFinish && chewing, player.getFoodData().getFoodLevel(), poisonedNow, now) && _poisonedAt >= 0) {
            Debug.logInternal("food: a bite cut short after the poison, its " + CombatCommit.POISON_AFTER_TICKS / 20 + " s start again (bite_finish)");
        }
        long poisonSince = _biteWatch.since(_poisonedAt);
        boolean poisonOver = CombatCommit.poisonJustOver(poisonedNow, _poisonedAt < 0 ? -1 : now - poisonSince,
                player.getFoodData().getFoodLevel(), player.getHealth());
        boolean witchNoMelee = adris.altoclef.util.helpers.Tuning.get("witch_no_melee", 0) > 0;
        // (witch_melee_reach: the run cornered, or the cover hit through by a witch in reach, is any hand's swing)
        boolean witchStuck = _commit.cornered() || covered;
        boolean witchShut = false;
        for (int i = 0; i < foes.size(); i++) {
            Foe foe = foes.get(i);
            boolean witch = foe.kind() == Kind.LOBBER;
            // (poison_eat) this witch keeps no meal shut
            boolean witchFree = witch && !WitchRules.keepsMealShut(poisonEat, poisonedNow || poisonOver || _biteWatch.latched(), foe.distance(), foe.sight());
            // (skel_cover) in cover a skeleton with no line is no reason to put off a meal: it cannot shoot and does not walk up
            // (witch_cover: nor a witch with none)
            boolean lineless = covered && ((_seen.kinds().contains(foe.id()) && !_seen.lineIds().contains(foe.id()))
                    || (_seen.witchIds().contains(foe.id()) && !_seen.witchLineIds().contains(foe.id())));
            // (shut_in_meal: nor a melee mob outside the shut walls; the ray is cast only there)
            if (SkelCover.mealWalled(_shutIn, foe.melee(), foe.creeper()) && !mobs.get(i).hasLineOfSight(player)) lineless = true;
            if (!lineless && !witchFree) nearest = Math.min(nearest, foe.distance());
            // (poison_run_bite: a witch that keeps the meal shut keeps the poison's bite shut too)
            if (witch && !lineless && !witchFree) witchShut = true;
            // (the nearest fast one gets to say when a bite may start, see CombatRules.RUN_BITE_START_FAST. shooters keep
            // their distance, so they are not chasers)
            if (foe.melee() && foe.distance() < nearestFast && foe.fast() && !lineless) {
                nearestFast = foe.distance();
            }
            // a shooter close enough to hit us with a line to us. the los ray is only cast for the ones that are in range
            // (the ray is only cast when the cheap answers did not already say yes)
            if (!shotAt && !witchFree && foe.ranged() && !foe.creeper()
                    && CombatCommit.shotAt(foe, foe.distance() <= CombatRules.SHOOTER_RANGE && !foe.sight() && mobs.get(i).hasLineOfSight(player))) {
                shotAt = true;
            }
            // (witch_no_melee: not a witch either, the machine runs from it and the aura keeps its hands off it)
            // (witch_melee_reach: but one within reach that the rule makes a melee foe: a blade and no other shooter's line, or stuck)
            if (foe.hitUs() && foe.distance() <= CombatCommit.CONTACT
                    && !(witch && witchNoMelee && !_commit.witchMelee(foe, foes, witchStuck))) _swingAt.add(foe.id());
            // (cell_mob_swing) in the buddy's own hole: hit, whether it has hit us or not, a witch too
            if (_cellMobs.contains(foe.id())) _swingAt.add(foe.id());
            // (a creeper is not a melee foe to the rules but it is one to a bite, it walks up and goes off)
            // (the fight target counts whatever it is: a skeleton at point blank is no time to chew, and a melee target knocked back to
            // five blocks is not a walk-up, the swap to food would eat its swing cooldown. only a shooter we are closing on is)
            if (foe.id() == _commit.targetId() && _commit.mode() == Mode.FIGHT && foe.melee()) nearestMelee = 0;
            if (!foe.ranged() || (foe.id() == _commit.targetId() && _commit.mode() == Mode.FIGHT)) nearestMelee = Math.min(nearestMelee, foe.distance());
            if (!foe.melee()) continue;
            if (foe.distance() <= CombatCommit.CONTACT) meleeNear++;
            if (foe.distance() <= CombatRules.SWARM_RANGE) meleeAround++;
        }
        // (warden_boom_goal) nor is a bite begun where a warden's boom reaches: 2.8 s of beef cost the last cells of the way out
        if (!shotAt && adris.altoclef.util.helpers.WardenSpot.inBoom(player, _crowdWardens)) shotAt = true;
        if (_commit.mode() == Mode.FIGHT && !_commit.perching() && !_commit.gapping()) _swingAt.add(_commit.targetId());
        // (box_strike_cell) the mob that keeps the pillbox's side open and did not go for a punch
        if (covering() && _coverTask.strikeId() >= 0) _swingAt.add(_coverTask.strikeId());
        // (the target can be missing from a hostile pass, and losing the shield for that restarts its 5 ticks)
        Foe fightFoe = target;
        List<Foe> shieldFoes = fightFoe != null && foes.stream().noneMatch(f -> f.id() == fightFoe.id()) ? List.of(fightFoe) : foes;
        _fightShield = _commit.mode() == Mode.FIGHT && !_commit.perching() && !_commit.gapping() && CombatRules.fightShield(_fightShield, _commit.targetId(), shieldFoes);
        // (fight_shield_melee_walk) the target as the shield's rule saw it: on the commit tick it is not looked up yet (above), and
        // an unknown distance held the shield down for that tick
        Foe walkFoe = target;
        if (walkFoe == null && _commit.mode() == Mode.FIGHT) {
            for (Foe f : foes) if (f.id() == _commit.targetId()) walkFoe = f;
        }
        _fightWalking = _commit.mode() == Mode.FIGHT && !_commit.perching() && !_commit.gapping() && CombatRules.fightShieldDown(
                mod.getClientBaritone().getPathingBehavior().getCurrent() != null, walkFoe != null ? walkFoe.distance() : Double.POSITIVE_INFINITY,
                walkFoe != null && walkFoe.melee(), adris.altoclef.util.helpers.Tuning.get("fight_shield_melee_walk", 0) > 0);
        _walkNoArrowShield = _fightWalking && target != null && (target.kind() == Kind.FLYER || target.patrol() || _commit.strikeDash());
        // (outside a fight the shield pauses pathing, so it waits until the walk is done instead of pinning us on the edge)
        // (Tuning rim_guard_lava_off, a fix of 20 Nov 2026, on) in the lava already the rim's shield and sneak only hold the buddy
        // in it: knocked into a pool by a cube, the run's guard raised the shield five times a second and the feet stood still for
        // 3 s while forward, sprint and jump were held, burned to death (heel-107-mc2)
        boolean lavaIn = adris.altoclef.util.helpers.Tuning.get("rim_guard_lava_off", 0) > 0 && mod.getPlayer().isInLava();
        _rim = rim && !lavaIn && !_commit.perching() && CombatRules.rimShield(true, blazeContact, foes, CombatCommit.cubeLava(lavaClose, lavaDepth)) && mod.getClientBaritone().getPathingBehavior().getInProgress().isEmpty();
        // a run on a rim with a cube on us has no walk to wait for: the next hit is the knock into the lava, so the shield is up
        // for it, for a leash's worth of ticks (RimHold)
        boolean witherGoes = adris.altoclef.util.helpers.RimWither.on();
        Foe rimRun = _commit.mode() == Mode.RUN && !lavaIn ? CombatRules.rimRunFoe(rim, foes, witherGoes) : null;
        _rimGuardId = _rimHold.step(rimRun == null ? -1 : rimRun.id()) ? rimRun.id() : -1;
        if (_rimGuardId >= 0) {
            _commit.pauseCorner();
            _rim = true;
            _swingAt.add(rimRun.id());
        }
        rimWither(mod, player, mobs, foes, rim, lavaIn, witherGoes);
        // the perch task swings for itself, the aura would be a second hand on the same sword (and the gap's task too: in the
        // tunnel its pickaxe and its sword are its own)
        if (_commit.perching() || _commit.gapping()) {
            _swingAt.clear();
            _rimGuardId = -1;
        }
        witherTurn(mod, player, mobs, lavaIn);
        cubeLanding(mod, player, book, now);
        piglinGuard(mod, player, now);
        _meleeNear = meleeNear;
        _meleeAround = meleeAround;
        // a shooter that was on us a moment ago still is: the ray flickers behind a tree and the skeleton steps in and out of the
        // range line, and a bite started in that blink was an arrow in the face
        // (only the bite hears it, shotAt() stays the raw answer for the meals that ask the chain)
        // (S137, the repair after smoke8, Tuning risk_calm_bite, on under risk_flee) with the meter reading calm no shooter
        // keeps a meal closed, neither its line nor the latch: the meter prices each shooter by the chance its shots land
        // (nothing for a blaze under fire resistance), so calm is calm. smoke8 r4 stood 116 s at 1.1 hp and hunger 15 among
        // blazes under fire resistance, the meter calm, and its one bite was cut a second in by a blaze stepping into sight
        boolean calmMeal = calmBite();
        if (calmMeal && (shotAt || now <= _shotUntil) && player.getHealth() < player.getMaxHealth()
                && (now - _calmMealSaidAt >= 200 || now < _calmMealSaidAt)) {
            _calmMealSaidAt = now;
            Debug.logInternal("food: the meter reads calm, a shooter in sight keeps no meal closed (hp "
                    + String.format(java.util.Locale.ROOT, "%.1f", player.getHealth()) + ", hunger " + player.getFoodData().getFoodLevel() + ")");
        }
        if (calmMeal) shotAt = false;
        boolean biteShot = shotAt;
        if (shotAt) {
            _shotUntil = Math.max(_shotUntil, now + CombatCommit.SHOT_LATCH);
        } else if (now <= _shotUntil && !calmMeal) {
            biteShot = true;
        }
        _shotAt = shotAt;
        // (Tuning fight_target_bite, a fix of 20 Nov 2026, on) the fight's own target counts for the bite whether or not the foe
        // list holds it this tick: a cornered fight on a spider read 'fighting, no melee mob within 4' with the spider in reach, and
        // the buddy bit into beef at hp 5.3 and 2.7 between its swings (heel-91-mc1 r3; heel-97-mc2 r5 the same at 7.3 and 1.3)
        if (adris.altoclef.util.helpers.Tuning.get("fight_target_bite", 0) > 0 && _commit.mode() == Mode.FIGHT && !_commit.perching()
                && !_commit.gapping() && mod.getWorld().getEntity(_commit.targetId()) instanceof Mob fightMob && fightMob.isAlive()) {
            // (a wither skeleton is a RangedAttackMob by class and never shoots: a melee target, as FoeRules.shoots reads it)
            boolean targetShoots = MobReachability.isRanged(fightMob) && !(fightMob instanceof WitherSkeleton
                    && adris.altoclef.util.helpers.Tuning.get("wither_target_melee", 0) > 0);
            nearestMelee = targetShoots ? Math.min(nearestMelee, fightMob.distanceTo(player)) : 0;
        }
        // (in lava a bite is the wrong thing to be doing, the escape has the wheel)
        boolean burning = mod.getPlayer().isOnFire() && !mod.getPlayer().isInLava();
        // (poison_run_bite) poisoned with the bar short of full, hurt, and poison enough still to come: a run may bite in a
        // shooter's line (CombatCommit.poisonBiteOpen)
        net.minecraft.world.effect.MobEffectInstance poison = player.getEffect(MobEffects.POISON);
        boolean poisonRun = poison != null && CombatCommit.poisonRun(true, player.getFoodData().getFoodLevel(), player.getHealth(),
                adris.altoclef.util.helpers.BurnClock.poisonHp(poison.getDuration(), poison.getAmplifier(), player.getHealth()));
        // (poison_after_bite) low, however much is still to come; and just over, unless another shooter has a line right now
        if (CombatCommit.poisonLow(poison != null, player.getFoodData().getFoodLevel(), player.getHealth())) poisonRun = true;
        boolean afterPoison = poisonOver && !shotAt;
        if (afterPoison) poisonRun = true;
        // (bite_finish) a bite begun in the case keeps it to its end, and goes on past a plain mob whose blows leave the buddy alive
        _biteWatch.bite(biteFinish && chewing, poisonRun, player.getFoodData().getFoodLevel(), player.getUseItemRemainingTicks());
        boolean latched = _biteWatch.latched();
        if (latched) poisonRun = true;
        _commit.biteLeft(chewing && poisonRun && adris.altoclef.util.helpers.Tuning.get("perch_waits_bite", 0) > 0
                ? Math.max(0, player.getUseItemRemainingTicks()) : -1);
        boolean keep = latched && !_commit.perching() && !_commit.gapping() && biteKeeps(mod, player, foes, poison, nearestMelee);
        CombatCommit.Bite bite = new CombatCommit.Bite(biteShot, nearestFast, mod.getFoodChain().isBiting(),
                nearestMelee, CombatRules.fightHungry(mod.getPlayer().getFoodData().getFoodLevel(), burning,
                mod.getPlayer().hasEffect(MobEffects.POISON), CombatRules.poisonHungryOn()), biteWither(player), poisonRun, witchShut, afterPoison, keep);
        boolean wasCalm = _stance == CombatRules.Stance.CALM;
        _stance = stance(mod, nearest, creeperClose, bite);
        // what shut the meal on a bite in the case: the stance's line names the nearest mob whatever it was (hekseten9b-proef run 2)
        if (latched && wasCalm && _stance != CombatRules.Stance.CALM) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "food: bite_finish: a bite cut at hp %.1f, %d ticks left: kept %s, creeper %s, witch %s, poison %s, nearest melee %.1f",
                    player.getHealth(), player.getUseItemRemainingTicks(), keep, creeperClose, witchShut, poison != null, nearestMelee));
        }
        logStance(mod, dimension, now, nearest, creeperClose, bite);
        logHurt(mod, dimension, foes);
    }

    // food in use, not a drink and not a golden apple (its stance is its own)
    private static boolean chewingFood(AltoClef mod, LocalPlayer player) {
        if (!player.isUsingItem() || !mod.getFoodChain().isBiting()) return false;
        net.minecraft.world.item.ItemStack stack = player.getUseItem();
        return stack.has(net.minecraft.core.component.DataComponents.FOOD) && !stack.is(net.minecraft.world.item.Items.GOLDEN_APPLE)
                && !stack.is(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE);
    }

    // (bite_finish) the mobs from the world, not only the foe list: a zombie 4 off was missing from it while the bite went on.
    // an enderman or a zombified piglin counts only as a foe
    private boolean biteKeeps(AltoClef mod, LocalPlayer player, List<Foe> foes, net.minecraft.world.effect.MobEffectInstance poison, double nearestMelee) {
        net.minecraft.world.food.FoodProperties food = player.getUseItem().get(net.minecraft.core.component.DataComponents.FOOD);
        if (food == null) return false;
        int difficulty = mod.getWorld().getDifficulty().getId();
        List<adris.altoclef.util.helpers.BiteFinish.Biter> biters = new java.util.ArrayList<>();
        int shooters = 0;
        for (Mob mob : mod.getWorld().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16), Mob::isAlive)) {
            boolean foe = false;
            for (Foe f : foes) foe |= f.id() == mob.getId();
            boolean calmKind = mob instanceof net.minecraft.world.entity.monster.Enderman || mob instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
            if (!foe && (calmKind || !(mob instanceof net.minecraft.world.entity.monster.Enemy))) continue;
            // (a witch has her own say, witchShut)
            if (mob instanceof net.minecraft.world.entity.monster.Witch) continue;
            if (MobReachability.isRanged(mob) && !(mob instanceof WitherSkeleton)) {
                if (mob.hasLineOfSight(player)) shooters++;
                continue;
            }
            // (bite_baby) a baby on foot with nobody on its back counts as well. a spear reaches farther than the sum knows
            boolean babyKey = adris.altoclef.util.helpers.Tuning.get("bite_baby", 0) > 0;
            boolean baby = babyKey && mob.isBaby() && mob instanceof net.minecraft.world.entity.monster.zombie.Zombie && !calmKind
                    && !mob.isPassenger() && !mob.isVehicle();
            boolean spear = babyKey && mob.getMainHandItem().has(net.minecraft.core.component.DataComponents.ATTACK_RANGE);
            boolean walker = (SkelCoverTask.adultZombie(mob) || baby) && !spear;
            boolean spider = mob instanceof net.minecraft.world.entity.monster.spider.Spider && !(mob instanceof net.minecraft.world.entity.monster.spider.CaveSpider);
            double blow = 0;
            if (walker || spider) {
                double raw = (walker ? 3 : 2) + adris.altoclef.util.helpers.ItemHelper.getAttackDamage(mob.getMainHandItem().getItem()) - 1;
                blow = adris.altoclef.util.helpers.TotemRules.blowRaw(raw, difficulty, player.getArmorValue(),
                        player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS));
            }
            biters.add(new adris.altoclef.util.helpers.BiteFinish.Biter(walker || spider, mob.distanceTo(player),
                    Math.hypot(mob.getX() - player.getX(), mob.getZ() - player.getZ()),
                    spider ? adris.altoclef.util.helpers.BiteFinish.SPIDER_GAIN : baby ? adris.altoclef.util.helpers.BiteFinish.BABY_GAIN : adris.altoclef.util.helpers.BiteFinish.WALKER_GAIN, blow));
        }
        int left = player.getUseItemRemainingTicks();
        double arrows = shooters * (difficulty >= 3 ? 1.6 : 1.0);
        int poisonTicks = poison == null ? 0 : poison.getDuration(), amplifier = poison == null ? 0 : poison.getAmplifier();
        boolean keep = adris.altoclef.util.helpers.BiteFinish.keep(player.getHealth(), player.getFoodData().getFoodLevel(), food.nutrition(),
                left, poisonTicks, amplifier, biters, arrows);
        // said only where the old line would have cut it
        boolean matters = nearestMelee < CombatCommit.POISON_BITE_ABORT;
        if (matters && keep != _biteKept) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "food: bite_finish: %s at hp %.1f, %d ticks left, nearest %.1f, %d mobs, %d shooters, %.1f hp left if all of it lands",
                    keep ? "the bite goes on" : "the bite is let go", player.getHealth(), left, nearestMelee, biters.size(), shooters,
                    adris.altoclef.util.helpers.BiteFinish.after(player.getHealth(), Math.max(0, left), poisonTicks, amplifier, biters, arrows)));
        }
        _biteKept = matters && keep;
        return keep;
    }

    // the cheap foe check first, the cell scan only when one is close enough to matter (rimScan). same edge the kill task steps back from.
    // a blaze that its own task keeps out of the foes still counts when it is in contact
    private static boolean onRim(AltoClef mod, LocalPlayer player, List<Foe> foes, boolean blazeContact) {
        if (mod.getClientBaritone().bsi == null) return false;
        if (!CombatRules.rimScan(blazeContact, foes)) return false;
        return LavaShore.edgeNear(CliffAvoidance.of(mod.getClientBaritone().bsi), player.getX(), player.getY(), player.getZ());
    }

    // same lava the walk off a shore looks for (LavaShore.groundCell), a knock carries about that far. only a cube asks, so 49
    // columns of cell lookups only happen with one about. the target counts too, it can be missing from a hostile pass
    private static boolean lavaClose(AltoClef mod, LocalPlayer player, List<Foe> foes, Foe target) {
        if (mod.getClientBaritone().bsi == null || !CombatRules.cubeAbout(foes, target)) return false;
        return LavaShore.lavaDeepNear(CliffAvoidance.of(mod.getClientBaritone().bsi), player.getX(), player.getY(), player.getZ(), LavaShore.GROUND_CLEAR);
    }

    // (one_melee_fight) any melee mob among the foes within range: only then is the bag asked for a blade
    private static boolean meleeWithinRange(List<Foe> foes, double range) {
        for (Foe foe : foes) {
            if (foe.melee() && foe.distance() <= range) return true;
        }
        return false;
    }

    // (skel_cover_over_runs) a plain melee mob among the foes within range (no skeleton kind, creeper, witch, heavy hitter or
    // enderman): the cover against it is the dug-in one
    private static boolean meleeWithin(List<Foe> foes, SkelCoverTask.Seen seen, double range) {
        for (Foe foe : foes) {
            if (foe.melee() && foe.kind() == CombatCommit.Kind.NORMAL && foe.distance() <= range && !seen.kinds().contains(foe.id())) return true;
        }
        return false;
    }

    // (mounted_no_run) the foes that are melee mobs riding a living mount (a zombie on a zombie horse, a baby zombie on a chicken;
    // a boat or a minecart is no mount): mobs and foes are the same list in the same order
    private static Set<Integer> mountedIds(List<Mob> mobs, List<Foe> foes) {
        Set<Integer> out = new HashSet<>();
        for (int i = 0; i < mobs.size() && i < foes.size(); i++) {
            Mob mob = mobs.get(i);
            if (foes.get(i).id() == mob.getId() && foes.get(i).melee() && mob.isPassenger() && mob.getVehicle() instanceof net.minecraft.world.entity.LivingEntity) out.add(mob.getId());
        }
        return out;
    }

    // (mount_hole) a mounted melee mob is about on this step and the key is on
    private boolean _mountHole;

    // (mount_no_perch) the mounted foes that look out high enough over the buddy's feet to reach up a pillar
    private static Set<Integer> tallMounts(LocalPlayer player, List<Mob> mobs, Set<Integer> mounted) {
        if (mounted.isEmpty()) return Set.of();
        Set<Integer> out = new HashSet<>();
        for (Mob mob : mobs) {
            if (mounted.contains(mob.getId()) && MountRules.tall(mob.getEyeY() - mob.getVehicle().getY())) out.add(mob.getId());
        }
        return out;
    }

    // (cover_melee_hold) the ids of the melee foes that are adult zombie kinds (SkelCoverTask.adultZombie), none with a spear: it
    // reaches farther than a wall is wide
    private static Set<Integer> adultZombieIds(List<Mob> mobs, List<Foe> foes) {
        Set<Integer> out = new HashSet<>();
        for (int i = 0; i < mobs.size() && i < foes.size(); i++) {
            Mob mob = mobs.get(i);
            if (foes.get(i).id() == mob.getId() && foes.get(i).melee() && SkelCoverTask.adultZombie(mob)
                    && !mob.getMainHandItem().has(net.minecraft.core.component.DataComponents.ATTACK_RANGE)) out.add(mob.getId());
        }
        return out;
    }

    // (mounted_no_run) the nearest mounted melee foe the runs are about (MountRules.about), null for none
    private static Foe nearestMounted(List<Foe> foes, Set<Integer> mounted) {
        Foe best = null;
        if (mounted.isEmpty()) return null;
        for (Foe foe : foes) {
            if (!mounted.contains(foe.id()) || !MountRules.about(foe.distance(), foe.hitUs())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // (mounted_no_run) the nearest mounted melee foe at all, for the cover's hold (infinity for none)
    private static double nearestMountedDistance(List<Foe> foes, Set<Integer> mounted) {
        double best = Double.POSITIVE_INFINITY;
        for (Foe foe : foes) {
            if (mounted.contains(foe.id())) best = Math.min(best, foe.distance());
        }
        return best;
    }

    // (Tuning cave_notch_cover, off) a notch in a cave wall within reach of the feet where the floor will not dig
    // (CornerWallTask.notch), looked for again only when the feet move to another cell or after NOTCH_LOOK ticks
    private static final long NOTCH_LOOK = 20;
    private BlockPos _notchFeet;
    private long _notchAt = Long.MIN_VALUE / 2;
    private boolean _notchHere;

    private boolean notchHere(AltoClef mod, LocalPlayer player, long now) {
        if (!adris.altoclef.util.helpers.CaveNotch.on() || !player.onGround()) return false;
        BlockPos feet = player.blockPosition();
        if (!feet.equals(_notchFeet) || now - _notchAt >= NOTCH_LOOK || now < _notchAt) {
            _notchFeet = feet;
            _notchAt = now;
            _notchHere = !CornerWallTask.diggable(mod, mod.getWorld(), feet) && CornerWallTask.notch(mod, mod.getWorld(), feet) != null;
        }
        return _notchHere;
    }

    // (skel_cover_over_runs) lava within a knock of the feet (GROUND_CLEAR), at the feet's level or under an open edge: a hit
    // there can put the buddy in it, the run keeps away from it
    private static boolean lavaAbout(AltoClef mod, LocalPlayer player) {
        if (mod.getClientBaritone().bsi == null) return false;
        var cells = CliffAvoidance.of(mod.getClientBaritone().bsi);
        return LavaShore.lavaNear(cells, player.getX(), player.getY(), player.getZ(), LavaShore.GROUND_CLEAR)
                || LavaShore.lavaDeepNear(cells, player.getX(), player.getY(), player.getZ(), LavaShore.GROUND_CLEAR);
    }

    private static boolean blazeInContact(AltoClef mod, LocalPlayer player) {
        try {
            for (Entity entity : mod.getEntityTracker().getHostiles()) {
                if (entity instanceof Blaze && entity.isAlive() && entity.distanceTo(player) <= CombatRules.CONTACT_RANGE) {
                    return true;
                }
            }
        } catch (ConcurrentModificationException ignored) {
            // same story as gatherFoes
        }
        return false;
    }

    // fills mobs and foes (in step) from the tracker's hostiles. hands back whether a mob some task kept for itself is
    // shooting at us: a task's own blaze is not ours to fight, but it still counts for "do not eat right now"
    private static boolean gatherFoes(AltoClef mod, Dimension dimension, Provocations book, long now, LocalPlayer player,
                                      List<Mob> mobs, List<Foe> foes, boolean fighting) {
        boolean shotByExcluded = false;
        try {
            for (Entity entity : mod.getEntityTracker().getHostiles()) {
                if (!(entity instanceof Mob mob) || !mob.isAlive()) continue;
                double distance = mob.distanceTo(player);
                if (distance > FOE_RANGE) continue;
                FoeRules.Candidate candidate = candidate(mod, dimension, mob, distance, book, now, player, fighting);
                Foe foe = FoeRules.accept(dimension, candidate);
                if (foe != null) {
                    mobs.add(mob);
                    foes.add(tridentRun(withSplit(foe.withFast(fast(mob)).withWet(wet(mob, player)).withPatrol(patrol(mod, mob, player)), mob, player), mob, player));
                } else if (!shotByExcluded) {
                    shotByExcluded = FoeRules.excludedShooterOnUs(dimension, candidate);
                }
            }
        } catch (ConcurrentModificationException ignored) {
            // the tracker rebuilds its lists on another thread sometimes, one tick of stale combat state is fine
        }
        return shotByExcluded;
    }

    // the hostile list only holds a blaze while it is charged, and it stops being charged right after the volley that hit us. then
    // it is gone for five seconds, and it did not stop being the problem. same lookup as the fight target, no angry check to fail
    private static void addBlazesThatHitUs(AltoClef mod, Dimension dimension, Provocations book, long now, LocalPlayer player,
                                           List<Mob> mobs, List<Foe> foes) {
        try {
            for (Blaze blaze : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (!blaze.isAlive() || mobs.contains(blaze)) continue;
                double distance = blaze.distanceTo(player);
                if (distance > FOE_RANGE || !FoeRules.liftsExclusion(typeOf(blaze), true, book.sinceHit(blaze.getId(), now))) continue;
                mobs.add(blaze);
                foes.add(foe(dimension, blaze, distance, book, now, player));
            }
        } catch (ConcurrentModificationException ignored) {
            // same as gatherFoes, one tick of stale state is fine
        }
    }

    // (risk_blaze_bite) the blazes the danger meter has in their bite, as melee foes: one already a foe turns melee, one a task
    // kept for itself is added
    private static void addBlazesInBite(AltoClef mod, Dimension dimension, Provocations book, long now, LocalPlayer player,
                                        List<Mob> mobs, List<Foe> foes) {
        java.util.Set<Integer> biting = adris.altoclef.util.helpers.DangerShadow.biting();
        if (biting.isEmpty()) return;
        for (int i = 0; i < foes.size(); i++) {
            if (biting.contains(foes.get(i).id())) foes.set(i, foes.get(i).inBite());
        }
        try {
            for (Blaze blaze : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (!blaze.isAlive() || !biting.contains(blaze.getId()) || mobs.contains(blaze)) continue;
                double distance = blaze.distanceTo(player);
                if (distance > FOE_RANGE) continue;
                mobs.add(blaze);
                foes.add(foe(dimension, blaze, distance, book, now, player).inBite());
            }
        } catch (ConcurrentModificationException ignored) {
            // same as gatherFoes, one tick of stale state is fine
        }
    }

    private static void addNearCreepers(AltoClef mod, LocalPlayer player, List<Mob> mobs, List<Foe> foes) {
        try {
            for (Creeper creeper : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (!creeper.isAlive() || mobs.contains(creeper)) continue;
                double distance = creeper.distanceTo(player);
                if (distance > CombatCommit.LOW_HP_RANGE) continue;
                mobs.add(creeper);
                foes.add(new Foe(creeper.getId(), distance, false, true, CombatCommit.NEVER));
            }
        } catch (ConcurrentModificationException ignored) {
            // same as gatherFoes, one tick of stale state is fine
        }
    }

    // a stance change is a line, but a follower hovering right on the bite line would flip it every tick, so a line is at most
    // one per STANCE_LOG_GAP ticks and carries from the last stance we said to the one we are in now. the reason string is only
    // built when the line goes out
    private void logStance(AltoClef mod, Dimension dimension, long now, double nearest, boolean creeperClose, CombatCommit.Bite bite) {
        if (_stance == _loggedStance || (now >= _stanceLogAt && now - _stanceLogAt < STANCE_LOG_GAP)) return;
        LocalPlayer player = mod.getPlayer();
        String why = CombatCommit.stanceWhy(_commit.mode(), player.getHealth(), nearest, creeperClose, bite, _commit.recovering() || covering());
        Debug.logInternal(CombatLog.stance(dimension, _loggedStance, _stance, why, Math.round(player.getHealth())));
        _loggedStance = _stance;
        _stanceLogAt = now;
    }

    // hp went down: one line per new damage source object (the client makes a fresh one per hit), naming who if it knows
    // wither, poison or burning (fire resistance covers the fire) keep hurting after the hit that started them
    private static boolean lingering(LocalPlayer player) {
        return player.hasEffect(MobEffects.WITHER) || player.hasEffect(MobEffects.POISON)
                || (player.isOnFire() && !player.isInLava() && !adris.altoclef.util.helpers.FireRes.has(player));
    }

    // (Tuning wither_turn_swing, off: test C4 of 28 Nov 2026) at a run's start with a wither skeleton in reach on our floor, the
    // rim's shield guard is put on it (KillAura.rimGuard: faced, shield up, standing still, no swing) until its swing lands on the
    // raised shield or WitherTurnHold.CAP ticks pass, then the run turns and goes. the rim's own guard comes first. with the key
    // off only a note, so the would-be holds can be counted in A
    private void witherTurn(AltoClef mod, LocalPlayer player, List<Mob> mobs, boolean lavaIn) {
        boolean run = _commit.mode() == Mode.RUN;
        boolean runStart = run && _turnPrevMode != Mode.RUN;
        _turnPrevMode = _commit.mode();
        if (_commit.perching() || _commit.gapping() || _rimGuardId >= 0) {
            if (_turnHold.holding() >= 0) {
                Debug.logInternal("wither turn: the run goes after " + _turnHold.held() + " ticks: " + (_rimGuardId >= 0 ? "the rim's guard" : "a perch or a gap"));
                _turnHold.reset();
            }
            return;
        }
        float hp = player.getHealth();
        if (_turnHold.holding() < 0) {
            if (!runStart) return;
            Mob skel = null;
            double best = Double.POSITIVE_INFINITY;
            for (Mob mob : mobs) {
                if (!(mob instanceof WitherSkeleton) || !mob.isAlive()) continue;
                double d = flat(player, mob);
                if (d < best) {
                    best = d;
                    skel = mob;
                }
            }
            if (skel == null) return;
            double dy = skel.getY() - player.getY();
            boolean behind = meleeBehind(player, mobs, skel);
            boolean shield = player.getOffhandItem().is(Items.SHIELD) || mod.getItemStorage().hasItem(Items.SHIELD);
            String at = String.format(java.util.Locale.ROOT, "#%d at %.1f (hp %.1f, %s)", skel.getId(), best, hp, _commit.why());
            String whyNot = !shield ? "no shield" : adris.altoclef.util.helpers.WitherTurnHold.whyNot(best, dy, hp, false, lavaIn, behind);
            if (whyNot != null) {
                // (a line for a run start with one near that is let be, so a smoke shows why no hold came)
                if (best <= WITHER_TURN_SAY) Debug.logInternal("wither turn: no hold on " + at + ": " + whyNot);
                return;
            }
            if (!adris.altoclef.util.helpers.WitherTurnHold.on()) {
                Debug.logInternal("wither turn would hold: " + at);
                return;
            }
            _turnHold.begin(skel.getId(), skel.isSwinging());
            Debug.logInternal("wither turn: the shield up on " + at + " before the run");
        }
        int id = _turnHold.holding();
        Entity entity = mod.getWorld().getEntity(id);
        Mob skel = entity instanceof Mob mob && mob.isAlive() ? mob : null;
        double distance = skel != null ? flat(player, skel) : Double.POSITIVE_INFINITY;
        boolean behind = skel != null && meleeBehind(player, mobs, skel);
        adris.altoclef.util.helpers.WitherTurnHold.End end = _turnHold.step(run, skel != null, distance, hp, lavaIn, behind,
                player.isBlocking(), skel != null && skel.isSwinging());
        if (end == adris.altoclef.util.helpers.WitherTurnHold.End.NONE) {
            _commit.pauseCorner();
            _rim = true;
            _rimGuardId = id;
            _swingAt.add(id);
            return;
        }
        Debug.logInternal(String.format(java.util.Locale.ROOT, "wither turn: the run goes after %d ticks: %s (hp %.1f, at %.1f)",
                _turnHold.held(), end.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), hp, distance));
        _turnHold.reset();
    }

    // (Tuning rim_wither_run, off: a test of 19 Dec 2026, RimWither) a run on a rim and a wither skeleton that has hit us. with the
    // key on the run goes on, but for one blow whose knock would leave the rim: the shield up till its swing (WitherTurnHold),
    // then on. with the key off the rim's guard has it as before and this only says so, for the count in A
    private void rimWither(AltoClef mod, LocalPlayer player, List<Mob> mobs, List<Foe> foes, boolean rim, boolean lavaIn, boolean witherGoes) {
        long now = mod.getWorld().getGameTime();
        boolean run = _commit.mode() == Mode.RUN && !_commit.perching() && !_commit.gapping();
        Foe near = run && !lavaIn && rim ? CombatRules.rimRunFoe(true, foes.stream().filter(Foe::wither).toList()) : null;
        Entity entity = mod.getWorld().getEntity(_rimTurn.holding() >= 0 ? _rimTurn.holding() : near != null ? near.id() : -1);
        Mob skel = entity instanceof Mob mob && mob.isAlive() ? mob : null;
        boolean behind = skel != null && meleeBehind(player, mobs, skel);
        float hp = player.getHealth();
        if (!witherGoes) {
            boolean stands = near != null && _rimGuardId == near.id();
            if (stands && _rimStandSince < 0) {
                _rimStandSince = now;
                Debug.logInternal(rimLine("the run stands for", player, near, skel, hp, behind, mod));
            } else if (!stands && _rimStandSince >= 0) {
                Debug.logInternal("rim guard: the run goes after " + (now - _rimStandSince) + " ticks");
                _rimStandSince = -1;
            }
            return;
        }
        // (a cube's or a piglin's guard comes first, as it was)
        if (_rimGuardId >= 0) {
            _rimTurn.reset();
            return;
        }
        if (_rimTurn.holding() < 0) {
            if (near == null || skel == null) return;
            boolean shield = player.getOffhandItem().is(Items.SHIELD) || mod.getItemStorage().hasItem(Items.SHIELD);
            String whyNot = adris.altoclef.util.helpers.RimWither.whyNot(flat(player, skel), skel.getY() - player.getY(), hp, shield,
                    knockOver(mod, player, skel), behind, now - _rimStoodAt);
            if (whyNot != null) {
                if (now - _rimGoesSaidAt >= 60 || now < _rimGoesSaidAt) {
                    _rimGoesSaidAt = now;
                    Debug.logInternal(rimLine("the run goes on past", player, near, skel, hp, behind, mod) + ": " + whyNot);
                }
                return;
            }
            _rimTurn.begin(skel.getId(), skel.isSwinging());
            Debug.logInternal(rimLine("the shield for one blow of", player, near, skel, hp, behind, mod));
        }
        int id = _rimTurn.holding();
        adris.altoclef.util.helpers.WitherTurnHold.End end = _rimTurn.step(run, skel != null, skel != null ? flat(player, skel) : Double.POSITIVE_INFINITY,
                hp, lavaIn, behind, player.isBlocking(), skel != null && skel.isSwinging());
        if (end == adris.altoclef.util.helpers.WitherTurnHold.End.NONE) {
            _commit.pauseCorner();
            _rim = true;
            _rimGuardId = id;
            _swingAt.add(id);
            return;
        }
        Debug.logInternal("rim guard: the run goes after " + _rimTurn.held() + " ticks: " + end.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
        _rimTurn.reset();
        _rimStoodAt = now;
    }

    // (Tuning cube_land_guard: CubeLanding) nothing committed and a magma cube coming down on us at an edge: the rim's guard
    // (KillAura.rimGuard: faced, sneaking, the shield up, the path paused, no swing) until it lands. the cubes come from the
    // tracker, not from the foes: one 8 up is in no list of theirs. over lava too, there the knock kills. with the key off only a
    // note, for the count
    private void cubeLanding(AltoClef mod, LocalPlayer player, Provocations book, long now) {
        List<adris.altoclef.util.helpers.CubeLanding.Cube> cubes = new ArrayList<>();
        boolean near = false;
        for (net.minecraft.world.entity.monster.cubemob.MagmaCube cube : mod.getEntityTracker().getTrackedEntities(net.minecraft.world.entity.monster.cubemob.MagmaCube.class)) {
            if (!cube.isAlive()) continue;
            var to = cube.getInterpolation() == null ? null : cube.getInterpolation().target();
            net.minecraft.world.phys.Vec3 sent = to == null ? cube.position() : to.position();
            double flat = Math.hypot(sent.x - player.getX(), sent.z - player.getZ());
            if (flat > 16) continue;
            cubes.add(new adris.altoclef.util.helpers.CubeLanding.Cube(cube.getId(), cube.getSize(), sent.y - player.getY(), flat, sent.y,
                    cube.onGround(), book.sinceHit(cube.getId(), now)));
            near |= flat <= adris.altoclef.util.helpers.CubeLanding.reach(cube.getSize()) && !cube.onGround();
        }
        // (the edge is only looked at with one in the air over us, and not again once the shield is up)
        boolean open = _commit.mode() == Mode.NONE && _rimGuardId < 0 && !player.isInLava() && !player.isInWater()
                && (_cubeLanding.holding() >= 0 || near && mod.getClientBaritone().bsi != null
                && (player.getOffhandItem().is(Items.SHIELD) || mod.getItemStorage().hasItem(Items.SHIELD))
                && LavaShore.edgeNear(CliffAvoidance.of(mod.getClientBaritone().bsi), player.getX(), player.getY(), player.getZ()));
        int was = _cubeLanding.holding();
        int id = _cubeLanding.step(now, cubes, open);
        boolean on = adris.altoclef.util.helpers.CubeLanding.on();
        if (id >= 0 && was < 0) {
            for (var cube : cubes) {
                if (cube.id() == id) Debug.logInternal(String.format(java.util.Locale.ROOT, "cube landing: %s magma cube #%d of size %d coming down, %.1f up and %.1f off (hp %.1f)",
                        on ? "the shield for" : "would raise the shield for", id, cube.size(), cube.up(), cube.flat(), player.getHealth()));
            }
        } else if (id < 0 && was >= 0) {
            long held = _cubeLanding.held(now);
            String at = "gone";
            for (var cube : cubes) if (cube.id() == was) at = String.format(java.util.Locale.ROOT, "%.1f up and %.1f off, %s", cube.up(), cube.flat(),
                    cube.sinceHit() <= held ? "its blow came" : "no blow");
            Debug.logInternal("cube landing: over after " + held + " ticks, " + _cubeLanding.ended().name().toLowerCase(java.util.Locale.ROOT) + ": " + at
                    + (player.isBlocking() ? ", blocking" : ", not blocking"));
        }
        if (id < 0 || !on) return;
        _rim = true;
        _rimGuardId = id;
        _swingAt.add(id);
    }

    // (Tuning zp_pack_guard: PiglinPack.Guard) nothing committed and the nearest of an angry pack about to strike: the rim's guard on it, as
    // for a landing cube. a blow the shield takes marks it as one that hit us (logShieldBlock), and the fight or the run begins
    private void piglinGuard(AltoClef mod, LocalPlayer player, long now) {
        boolean open = (!_piglins.pack().isEmpty() || _dimension == Dimension.NETHER && adris.altoclef.util.helpers.PiglinPackWatch.guarded(mod.getWorld(), player))
                && adris.altoclef.util.helpers.Tuning.get(adris.altoclef.util.helpers.PiglinPack.GUARD, 0) > 0
                && _commit.mode() == Mode.NONE && _rimGuardId < 0 && !player.isInLava() && !player.isInWater()
                && (player.getOffhandItem().is(Items.SHIELD) || mod.getItemStorage().hasItem(Items.SHIELD));
        int was = _piglinGuard.holding();
        long held = _piglinGuard.held(now);
        int id = _piglinGuard.step(now, _piglins.nearestId(), _piglins.nearest(), open);
        if (id >= 0 && was < 0) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "piglin guard: the shield for zombified piglin #%d at %.1f, %d after the buddy (hp %.1f)",
                    id, _piglins.nearest(), _piglins.pack().size(), player.getHealth()));
        } else if (id < 0 && was >= 0) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "piglin guard: over after %d ticks, %s, nearest %.1f (hp %.1f%s)", held,
                    _commit.mode() == Mode.NONE ? "no blow came" : "the " + _commit.mode().name().toLowerCase(java.util.Locale.ROOT) + " takes over",
                    _piglins.nearest(), player.getHealth(), player.isBlocking() ? ", blocking" : ""));
        }
        if (id < 0) return;
        _rim = true;
        _rimGuardId = id;
        _swingAt.add(id);
    }

    // (Tuning zp_pack_next, a fault fix of 27 Dec 2026, on) the pack is no foe before its first blow, so with the one fought dead and the next at
    // two blocks the fight was over: the task had the wheel for half a second, the head turned off and the shield down. 72 blows within a second
    // of 205 such ends in seven hours, 0.94 hp each time. that one counts as having struck, so the machine fights it on its next step, after its own
    // say on a run
    private void piglinNext(AltoClef mod, LocalPlayer player, Dimension dimension, long now, boolean rim) {
        if (dimension != Dimension.NETHER || rim || player.isInLava() || !"zombified_piglin".equals(_fightName)
                || adris.altoclef.util.helpers.Tuning.get(adris.altoclef.util.helpers.PiglinPack.NEXT, 0) <= 0
                || adris.altoclef.util.helpers.PiglinPackWatch.walking(mod.getWorld())) return;
        int id = adris.altoclef.util.helpers.PiglinPackWatch.next(mod.getWorld(), player);
        if (id < 0) return;
        mod.getEntityTracker().getProvocations().markHit(id, now);
        Debug.logInternal(String.format(java.util.Locale.ROOT, "piglin next: zombified piglin #%d at %.1f after the one just killed, %d after the buddy (hp %.1f, zp_pack_next)",
                id, mod.getWorld().getEntity(id).distanceTo(player), adris.altoclef.util.helpers.PiglinPackWatch.count(), player.getHealth()));
    }

    private static boolean knockOver(AltoClef mod, LocalPlayer player, Mob skel) {
        return LavaShore.backUnsafe(CliffAvoidance.of(mod.getClientBaritone().bsi), player.getX(), player.getY(), player.getZ(), skel.getX(), skel.getZ());
    }

    private static String rimLine(String what, LocalPlayer player, Foe foe, Mob skel, float hp, boolean behind, AltoClef mod) {
        return String.format(java.util.Locale.ROOT, "rim guard: %s wither skeleton #%d at %.1f (hp %.1f, its knock %s, %s behind)",
                what, foe.id(), foe.distance(), hp,
                skel != null && knockOver(mod, player, skel) ? "over the edge" : "on the floor", behind ? "another" : "nobody");
    }

    // a run start with a wither skeleton this close (flat) and no hold says why
    private static final double WITHER_TURN_SAY = 6;

    // centre to centre on the flat
    private static double flat(LocalPlayer player, Entity mob) {
        double dx = mob.getX() - player.getX();
        double dz = mob.getZ() - player.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    // another melee mob in reach on our floor behind the shield's line when it faces the skeleton
    private static boolean meleeBehind(LocalPlayer player, List<Mob> mobs, Mob skel) {
        double ax = skel.getX() - player.getX();
        double az = skel.getZ() - player.getZ();
        for (Mob mob : mobs) {
            if (mob == skel || !mob.isAlive() || MobReachability.isRanged(mob) && !(mob instanceof WitherSkeleton)) continue;
            if (flat(player, mob) > adris.altoclef.util.helpers.WitherTurnHold.BEHIND_RANGE
                    || Math.abs(mob.getY() - player.getY()) > adris.altoclef.util.helpers.WitherTurnHold.FLOOR) continue;
            if (adris.altoclef.util.helpers.WitherTurnHold.behind(ax, az, mob.getX() - player.getX(), mob.getZ() - player.getZ())) return true;
        }
        return false;
    }

    // (lines only, 28 Nov 2026) the off hand shield's wear last tick: a blow the shield blocks costs it durability and nothing else
    // tells the client (the server's SHIELD_BLOCK sound aside), so a rise is the count of blocked blows beside the hurts
    private int _shieldWear = -1;
    private long _shieldWearToldAt = -100;

    private void logShieldBlock(AltoClef mod, Dimension dimension, LocalPlayer player, List<Foe> foes) {
        net.minecraft.world.item.ItemStack off = player.getOffhandItem();
        int wear = off.is(Items.SHIELD) ? off.getDamageValue() : -1;
        int was = _shieldWear;
        _shieldWear = wear;
        if (was < 0 || wear <= was) return;
        long now = mod.getWorld().getGameTime();
        // (Tuning shield_takeover) the blow goes on the nearest melee foe in reach, for the takeover
        if (shieldTakeoverOn()) {
            Foe by = CombatCommit.blockedBy(foes);
            if (by != null) _commit.shieldBlocked(by.id(), now);
        }
        // (zp_pack_guard) the blow the shield was up for: it struck at us, so it is a foe from here on
        if (_piglinGuard.holding() >= 0) mod.getEntityTracker().getProvocations().markHit(_piglinGuard.holding(), now);
        if (now - _shieldWearToldAt < 2) return;
        _shieldWearToldAt = now;
        String near = null;
        double best = 6;
        for (Mob mob : mod.getWorld().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(6))) {
            double d = mob.distanceTo(player);
            if (mob.isAlive() && d < best) {
                best = d;
                near = MobReachability.shortName(mob) + String.format(java.util.Locale.ROOT, " at %.1f", d);
            }
        }
        Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] shield blocked a blow (wear +" + (wear - was)
                + ", " + player.getTicksUsingItem() + " ticks of use" + (near == null ? "" : ", nearest " + near) + ")");
    }

    private void logHurt(AltoClef mod, Dimension dimension, List<Foe> foes) {
        LocalPlayer player = mod.getPlayer();
        logShieldBlock(mod, dimension, player, foes);
        float hp = player.getHealth();
        float before = _lastHealth;
        _lastHealth = hp;
        if (before < 0 || hp >= before) return;
        DamageSource source = player.getLastDamageSource();
        // wither and fire hand back the same cached source every tick, so "new object" hid all of their damage. a source with
        // no attacker gets a line at most every STANCE_LOG_GAP ticks instead
        long now = mod.getWorld().getGameTime();
        if (source != null && source == _lastSource && (source.getEntity() != null || now - _lastHurtAt < STANCE_LOG_GAP)) return;
        _lastSource = source;
        _lastHurtAt = now;
        String who = null;
        String how = null;
        if (source != null) {
            how = source.getMsgId();
            Entity attacker = source.getEntity();
            if (attacker != null) {
                who = attacker instanceof Mob mob ? MobReachability.shortName(mob)
                        : BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()).getPath();
            }
        }
        String line = CombatLog.hurt(dimension, before - hp, who, how);
        if (source != null && source.is(DamageTypes.HOT_FLOOR)) {
            line += CombatLog.hotFloor(player.input.keyPresses.shift(), player.onGround(), player.getY(), player.input.getClass().getSimpleName());
        }
        Debug.logInternal(line);
        // (lines only, 27 Nov 2026) the shield's state at this hurt, on a line of its own (bin/odd.py reads the hurt line to its
        // end): the log's "shield up" is the raise, while 26.3 blocks only after 5 ticks of use and within 90 degrees of the
        // head's yaw, and wither skeleton blows of 4.5-4.8 landed with "shield up" logged (E1127-2105.4)
        if (player.getOffhandItem().is(Items.SHIELD)) {
            boolean shieldUse = player.isUsingItem() && player.getUseItem().is(Items.SHIELD);
            String line2 = CombatLog.shieldAtHurt(player.isBlocking(), shieldUse, shieldUse ? player.getTicksUsingItem() : 0);
            // (lines only, 28 Nov 2026) and where the blow came from against the head's yaw: over 90 degrees the shield cannot block
            // it (LivingEntity.applyItemBlocking); "blocking" with a wither skeleton's 4.5 landed twice in test vroegdrank
            Entity from = source != null ? source.getEntity() : null;
            if (from != null) {
                line2 += String.format(java.util.Locale.ROOT, " (the blow from %.0f degrees off the head's yaw)",
                        adris.altoclef.util.helpers.WitherTurnHold.angleTo(player.getYHeadRot(), from.getX() - player.getX(), from.getZ() - player.getZ()));
            }
            Debug.logInternal(line2);
        }
    }

    private final CombatCommit.Drive _drive = new CombatCommit.Drive();

    // the run is really trying to get somewhere: a path executing, or the search came back with none, and we are not using an
    // item (a run bite crawls by design), in the air or in water. the no room rule only counts these ticks
    private boolean tryingToMove(AltoClef mod, LocalPlayer player) {
        var pathing = mod.getClientBaritone().getPathingBehavior();
        return _drive.trying(_commit.mode() == Mode.RUN, pathing.isPathing(), pathing.getInProgress().isPresent(), pathing.calcFailures(),
                player.isUsingItem(), player.onGround(), player.isInWater());
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    // every side of us is a wall (feet or head cell baritone would not walk through) or has a mob standing in it: a run has
    // nowhere to go. only asked while something is close enough for a run to be on the table
    private static boolean boxedIn(AltoClef mod, LocalPlayer player, List<Mob> mobs, List<Foe> foes) {
        if (foes.isEmpty() || foes.get(0).distance() > CombatCommit.LOW_HP_RANGE) return false;
        BlockStateInterface bsi = mod.getClientBaritone().bsi;
        if (bsi == null) return false;
        BlockPos pos = player.blockPosition();
        // a jump out of a one deep pit needs the cell over our head clear
        boolean headroom = walkable(bsi, pos.getX(), pos.getY() + 2, pos.getZ());
        boolean[] open = new boolean[SIDES.length];
        boolean[] filled = new boolean[SIDES.length];
        for (int i = 0; i < SIDES.length; i++) {
            int x = pos.getX() + SIDES[i][0];
            int z = pos.getZ() + SIDES[i][1];
            // (a side we could step up onto is a way out too, a one deep pit is not a box)
            open[i] = walkable(bsi, x, pos.getY(), z) && walkable(bsi, x, pos.getY() + 1, z)
                    || headroom && walkable(bsi, x, pos.getY() + 1, z) && walkable(bsi, x, pos.getY() + 2, z);
            if (!open[i]) continue;
            AABB cell = new AABB(x, pos.getY(), z, x + 1, pos.getY() + 2, z + 1);
            for (int m = 0; m < mobs.size() && !filled[i]; m++) {
                if (foes.get(m).distance() <= CombatCommit.CONTACT + 1) filled[i] = cell.intersects(mobs.get(m).getBoundingBox());
            }
        }
        return BoxRules.boxedIn(open, filled);
    }

    private static boolean walkable(BlockStateInterface bsi, int x, int y, int z) {
        return MovementHelper.canWalkThrough(bsi, x, y, z) && !MovementHelper.avoidWalkingInto(bsi.get0(x, y, z));
    }

    // a sword, an axe, or a tool that hits harder than a fist (the fight task swings those, see useToolsWhenUnarmed). only the
    // machine's idle and run ask, so the bag is only walked when something is on us or we are already running
    private boolean armed(AltoClef mod, List<Foe> foes) {
        boolean asked = _commit.mode() == Mode.RUN;
        for (Foe foe : foes) {
            // (a sniper that is shooting us is a fight we would start, so it wants to know too)
            if (foe.distance() <= CombatCommit.CONTACT || (foe.sniper() && foe.shooting()) || witherClose(foe)) asked = true;
        }
        if (!asked) return true;
        List<WeaponPick.Candidate> candidates = bagCandidates(mod);
        return WeaponPick.best(candidates) != null || WeaponPick.bestTool(candidates) != null;
    }

    // the bag is only walked when something is in contact: that is the only time an in the way fight can start
    // (or a sniper shooting us, the walk up to it wants a sword too. same ask as armed)
    private static boolean weaponIfNear(AltoClef mod, List<Foe> foes) {
        for (Foe foe : foes) {
            if (foe.distance() <= CombatCommit.CONTACT || (foe.sniper() && foe.shooting()) || witherClose(foe)) return hasWeapon(mod);
        }
        return true;
    }

    // the wither skeleton start rule picks its fight from out here, so the bag gets asked before it does
    private static boolean witherClose(Foe foe) {
        return foe.wither() && foe.sight() && foe.distance() <= CombatCommit.WITHER_START_RANGE;
    }

    // a sword or an axe only, for the fights we pick (a pickaxe is fine for the one that is already hitting us)
    private static boolean patrol(AltoClef mod, Mob mob, LocalPlayer player) {
        return FoeRules.patrol(typeOf(mob), player.getArmorValue(), () -> hasWeapon(mod));
    }

    private static boolean hasWeapon(AltoClef mod) {
        return WeaponPick.best(bagCandidates(mod)) != null;
    }

    // (skel_close_rule) a sword in hand or in the bag, the walk up to a skeleton's weapon (an axe is not); (wither_gap) the gap's
    // fight is the sword's too, it never hops or walks up
    private static boolean hasSword(AltoClef mod) {
        for (WeaponPick.Candidate c : bagCandidates(mod)) {
            if (c.item() != null && ItemHelper.isSword(c.item())) return true;
        }
        return false;
    }

    // (witch_melee_reach) a sword or an axe in hand or in the bag: what a fight on a witch in reach takes
    private static boolean hasBlade(AltoClef mod) {
        for (WeaponPick.Candidate c : bagCandidates(mod)) {
            if (c.item() != null && (ItemHelper.isSword(c.item()) || ItemHelper.isAxe(c.item()))) return true;
        }
        return false;
    }

    // (witch_melee_reach) a witch among the foes within reach
    private static boolean witchInReach(List<Foe> foes) {
        for (Foe foe : foes) {
            if (foe.kind() == Kind.LOBBER && foe.inReach()) return true;
        }
        return false;
    }

    // (witch_close_fight) a witch among the foes within this many blocks
    // (witch_strike at 3) the skeletons and strays about: a plain arrow, the stray's slowness with it
    private static java.util.Set<Integer> plainSkeletons(AltoClef mod) {
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (Entity entity : mod.getEntityTracker().getHostiles()) {
            if (entity.getType() == EntityTypes.SKELETON || entity.getType() == EntityTypes.STRAY) ids.add(entity.getId());
        }
        return ids;
    }

    // (strike_no_way) the witches among the foes that are banned for want of a path
    private static java.util.Set<Integer> refusedWitches(AltoClef mod, List<Foe> foes) {
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        boolean fight = adris.altoclef.util.helpers.Tuning.get("creeper_way_fight", 0) > 0;
        for (Foe foe : foes) {
            if (foe.kind() == Kind.LOBBER && adris.altoclef.trackers.BanPolicy.fightRefused(mod.getBans(), foe.id(), fight)) ids.add(foe.id());
        }
        return ids;
    }

    // (witch_strike) a raider that is no witch within STRIKE_RAID_RANGE: this witch is a raid's or a patrol's
    private static boolean raiderAbout(AltoClef mod) {
        return !mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.raid.Raider.class,
                mod.getPlayer().getBoundingBox().inflate(WitchRules.STRIKE_RAID_RANGE),
                raider -> raider.isAlive() && !(raider instanceof net.minecraft.world.entity.monster.Witch)).isEmpty();
    }

    private static boolean witchWithin(List<Foe> foes, double range) {
        for (Foe foe : foes) {
            if (foe.kind() == Kind.LOBBER && foe.distance() <= range) return true;
        }
        return false;
    }

    // (witch_cover) a witch within WitchRules.RANGE whose throw or poison hit the buddy within WitchRules.HIT_TICKS
    private static boolean witchHitLately(List<Foe> foes) {
        for (Foe foe : foes) {
            if (foe.kind() == Kind.LOBBER && foe.distance() <= WitchRules.RANGE && foe.sinceHit() <= WitchRules.HIT_TICKS) return true;
        }
        return false;
    }

    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    // (skel_close_rule) the armour pieces worn: none at all when they give no armour (a carved pumpkin)
    private static int armourPieces(LocalPlayer player) {
        if (player.getArmorValue() <= 0) return 0;
        int n = 0;
        for (EquipmentSlot slot : ARMOUR) {
            if (!player.getItemBySlot(slot).isEmpty()) n++;
        }
        return n;
    }

    private static List<WeaponPick.Candidate> bagCandidates(AltoClef mod) {
        List<WeaponPick.Candidate> candidates = new ArrayList<>();
        candidates.add(WeaponPick.Candidate.of(StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot())));
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            candidates.add(WeaponPick.Candidate.of(stack));
        }
        return candidates;
    }

    // how many path nodes ahead count as "in the way". three is the next couple of steps, further out the mob has time to move
    private static final int WAY_NODES = 3;

    // the path's side of the tick: which of the mobs in contact sit in the next few nodes (feet or head) or in the block the
    // current movement would place under its dest (a bridge or a step up into a zombie). baritone does wait for a mob to
    // leave the place cell, but only 20 ticks, then it replans into the same cell
    private static CombatCommit.Way way(AltoClef mod, List<Mob> mobs, List<Foe> foes) {
        IPathingBehavior pathing = mod.getClientBaritone().getPathingBehavior();
        boolean moving = pathing.isPathing() || pathing.getInProgress().isPresent();
        double y = mod.getPlayer().getY();
        IPathExecutor current = pathing.getCurrent();
        if (current == null) return new CombatCommit.Way(Set.of(), moving, y, weaponIfNear(mod, foes));
        List<AABB> cells = new ArrayList<>();
        try {
            IPath path = current.getPath();
            List<BetterBlockPos> positions = path.positions();
            int from = Math.max(0, current.getPosition());
            // (from + 1: the node we are standing on is ours, a zombie hugging us is not "in the path")
            for (int i = from + 1; i < positions.size() && i <= from + WAY_NODES; i++) {
                BetterBlockPos p = positions.get(i);
                cells.add(new AABB(p.x, p.y, p.z, p.x + 1, p.y + 2, p.z + 1));
            }
            List<IMovement> movements = path.movements();
            if (from < movements.size()) {
                BetterBlockPos dest = movements.get(from).getDest();
                cells.add(new AABB(dest.x, dest.y - 1, dest.z, dest.x + 1, dest.y, dest.z + 1));
            }
        } catch (IndexOutOfBoundsException e) {
            // the executor moved on between two reads, next tick has it
        }
        Set<Integer> inWay = new HashSet<>();
        for (int i = 0; i < foes.size(); i++) {
            if (foes.get(i).distance() > CombatCommit.CONTACT) continue;
            // a hair bigger, a zombie leaning into the cell is in it
            AABB box = mobs.get(i).getBoundingBox().inflate(0.05);
            for (AABB cell : cells) {
                if (cell.intersects(box)) {
                    inWay.add(foes.get(i).id());
                    break;
                }
            }
        }
        return new CombatCommit.Way(inWay, moving, y, weaponIfNear(mod, foes));
    }

    private CombatRules.Stance stance(AltoClef mod, double nearest, boolean creeperClose, CombatCommit.Bite bite) {
        // gapples are never picked as food (FoodSelector keeps them for exactly this), so check the bag ourselves
        boolean gapple = mod.getItemStorage().hasItem(Items.GOLDEN_APPLE) || mod.getItemStorage().hasItem(Items.ENCHANTED_GOLDEN_APPLE);
        // a perch is a fight that may eat: "no meals mid fight" is for fights we cannot step out of, up here nothing reaches us. calm
        // even at the flee line (that one is for runs and fights on the ground), a lit creeper is still a reason not to sit down
        // (only once the pillar is up: a meal while stacking eats the placement clicks and the pillar gives up)
        if (_commit.perching() && !creeperClose && _perch != null && _perch.onTop()) return CombatRules.Stance.CALM;
        // (Tuning wither_gap) the same in the gap's cell: nothing on our floor reaches in there, the meal is safe
        if (_commit.notching() && _notchTask != null && _notchTask.safe()) return CombatRules.Stance.CALM;
        if (_commit.gapping() && !creeperClose && _gapTask != null && _gapTask.inCell()) return CombatRules.Stance.CALM;
        // (skel_cover: in cover the meal goes by the heal hold's lines too: none while a skeleton still has a line)
        CombatRules.Stance stance = CombatCommit.stance(_commit.mode(), mod.getPlayer().getHealth(), nearest, creeperClose, gapple, bite,
                _commit.recovering() || covering(), mod.getFoodChain().hasFood());
        // (Tuning perch_climb_no_bite, a fix of 20 Nov 2026, on) a perch not yet on top never eats: a bite pauses the clicks
        // (FoodChain setInteractionPaused), baritone then has no block to place and the pillar goes nowhere. 29 of 70 perch
        // starts on 19-20 Nov had a bite within a second (the fight's bite once no melee mob was within 4), and of those 18 ended
        // "pillar went nowhere" and 4 died on the floor with zombies hitting (heel-79-mc2: 7.6 to 0 in 2.4 s, 0 swings)
        if (perchClimbNoBiteOn() && _commit.perching() && _perch != null && !_perch.onTop()
                && (stance == CombatRules.Stance.CALM || stance == CombatRules.Stance.EAT)) {
            return CombatRules.Stance.FIGHT;
        }
        return stance;
    }

    private static boolean perchClimbNoBiteOn() {
        return adris.altoclef.util.helpers.Tuning.get("perch_climb_no_bite", 0) > 0;
    }

    // projectile hits, every tick. the game hands a fresh source object per hit and keeps it for a couple of seconds
    private void countShots(LocalPlayer player, long now) {
        DamageSource source = player.getLastDamageSource();
        if (source == null || source == _shotCounted) return;
        _shotCounted = source;
        boolean ranged = source.getEntity() instanceof Mob mob && MobReachability.isRanged(mob);
        if (source.getDirectEntity() instanceof Projectile) {
            _shots++;
            _shotTick = now;
        }
        // a shooter past FOE_RANGE is no foe, so shotAt never sees it and the 60 tick latch never starts: a trident from 18
        // blocks hit us mid meal after the run ended. the hit itself keeps the bite closed for a full SHOT_MEMORY
        if (ranged || source.getDirectEntity() instanceof Projectile) _shotUntil = CombatCommit.hitLatch(_shotUntil, now);
    }

    // the world's side of the perch for this tick, null when nothing is close enough to matter (and we are not on one already)
    private PerchRules.Facts perchFacts(AltoClef mod, LocalPlayer player, List<Mob> mobs, List<Foe> foes, long now) {
        boolean near = _commit.perching() || !_piglins.pack().isEmpty() && adris.altoclef.util.helpers.PackPillar.on();
        for (int i = 0; i < foes.size() && !near; i++) {
            near = foes.get(i).distance() <= PerchRules.RANGE;
        }
        if (!near) return null;
        Map<Integer, Double> heights = new HashMap<>();
        double tallest = 0;
        for (int i = 0; i < mobs.size(); i++) {
            Mob mob = mobs.get(i);
            if (foes.get(i).distance() > PerchRules.RANGE || !PerchRules.species(typeOf(mob))) continue;
            double height = mob.getBbHeight();
            heights.put(mob.getId(), height);
            tallest = Math.max(tallest, height);
        }
        // the angry perch species near the pillar and any creeper, off the world: the foe list drops what cannot reach us
        int near6 = 0;
        int near4 = 0;
        boolean creeper8 = false;
        boolean creeper4 = false;
        try {
            for (Entity entity : mod.getEntityTracker().getHostiles()) {
                if (!(entity instanceof Mob mob) || !mob.isAlive() || !PerchRules.species(typeOf(mob))) continue;
                double d = mob.distanceTo(player);
                if (d > PerchRules.LEAVE_RANGE || !EntityHelper.isAngryAtPlayer(mod, mob)) continue;
                near6++;
                if (d <= PerchRules.CAP_RANGE) near4++;
            }
            for (Creeper creeper : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (!creeper.isAlive()) continue;
                double d = creeper.distanceTo(player);
                creeper8 |= d <= PerchRules.RANGE;
                creeper4 |= d <= PerchRules.LEAVE_RANGE; // (named for the old 4, the perch leaves at LEAVE_RANGE now)
            }
        } catch (ConcurrentModificationException ignored) {
            // one tick of stale mobs is fine
        }
        // (zp_pack_pillar) the pack at the foot of it, no foe of the list before its first blow
        for (Mob mob : _commit.perching() && adris.altoclef.util.helpers.PackPillar.on() ? adris.altoclef.util.helpers.PiglinPackWatch.afterMobs(mod.getWorld(), player) : List.<Mob>of()) {
            double d = mob.distanceTo(player);
            if (d <= adris.altoclef.util.helpers.PackPillar.stay(now - _commit.startTick())) near6 = Math.max(near6, 1);
            if (d <= PerchRules.CAP_RANGE) near4 = Math.max(near4, 1);
        }
        var level = mod.getWorld();
        BlockPos here = player.blockPosition();
        double feetY = player.getY();
        // the same step-beside-us math the golem fight uses, for the tallest chaser we have to clear
        int cells = Math.max(2, (int) Math.ceil(tallest));
        double rise = Math.max(0, MobFooting.groundBeside(level, here, feetY, cells) - feetY);
        // free cells straight up from our feet cell, a few is plenty (h + 2 is the most anyone asks)
        int air = 0;
        while (air < 6) {
            BlockPos cell = here.above(air);
            var state = level.getBlockState(cell);
            if (!state.getCollisionShape(level, cell).isEmpty() || !state.getFluidState().isEmpty()) break;
            air++;
        }
        return new PerchRules.Facts(player.onGround(), feetY, rise, StorageHelper.getBuildingMaterialCount(mod), air,
                mod.getFoodChain().hasFood(), _shots, _shotTick, _perch != null && _perch.failed(), heights, near6, near4, creeper8, creeper4);
    }

    // what the heal-up hold wants to know. barred: a task that fights on its own terms (golem, dragon, blaze rods) has mob
    // defense excluded, or this is the end, where standing still next to the dragon is not healing
    private static RecoverHold.Body body(AltoClef mod, Dimension dimension) {
        LocalPlayer player = mod.getPlayer();
        boolean barred = dimension == Dimension.END || mod.getBehaviour().hasMobDefenseExclusion();
        FoodChain food = mod.getFoodChain();
        return new RecoverHold.Body(player.getFoodData().getFoodLevel(), food != null && food.hasHealFood(), barred,
                food != null && food.isTryingToEat(), lingering(player));
    }

    // the blaze or skeleton whose projectile hit us lately, or null. the damage source is only kept by the game for a moment, so it
    // is read every tick and the thrower remembered here. the window only gates starting the re-run (see tick): once it is running
    // the thrower stays in the run's crowd until the run is over, or the run would turn back toward it after two seconds
    private Mob rangedSource(LocalPlayer player, long now) {
        DamageSource source = player.getLastDamageSource();
        if (source != null && source != _shotSeen) {
            _shotSeen = source;
            if (source.getDirectEntity() instanceof Projectile && source.getEntity() instanceof Mob mob
                    && RecoverHold.rerunSource(typeOf(mob))) {
                _shooter = mob;
                _shooterAt = now;
            }
        }
        boolean stale = now - _shooterAt > RecoverHold.SHOT_SOURCE_TICKS && _commit.mode() != Mode.RUN;
        if (_shooter != null && (stale || !_shooter.isAlive())) _shooter = null;
        return _shooter;
    }

    // a blaze with a line on us that the hostile list does not carry (it only lists the charged ones and the ones in melee). asked
    // only while the heal-up hold is on: the hold re-runs on it, so the meal is not eaten in front of a blaze that has not hit us yet
    private static boolean blazeWatching(AltoClef mod, LocalPlayer player) {
        double let = Double.POSITIVE_INFINITY;
        int fireRes = FireRes.left(player);
        try {
            for (Blaze blaze : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                double distance = player.distanceTo(blaze);
                // the ray only for the ones close enough to matter
                if (blaze.isAlive() && distance <= BlazeFightRules.SIGHT_RANGE && BlazeFightRules.watching(distance, blaze.hasLineOfSight(player))) {
                    if (!BlazeFightRules.harmlessWatch(distance, fireRes)) return true;
                    let = Math.min(let, distance);
                }
            }
        } catch (ConcurrentModificationException ignored) {
            // one tick of stale blazes is fine
        }
        long now = player.level().getGameTime();
        if (let < Double.POSITIVE_INFINITY && (now < watchLetSaid || now - watchLetSaid > WATCH_LET_SAY)) {
            watchLetSaid = now;
            Debug.logInternal(String.format(java.util.Locale.ROOT, "combat: heal hold kept with a blaze in line at %.1f, fire resistance for %d more ticks (watch_fireproof)", let, fireRes));
        }
        return false;
    }

    // (watch_fireproof) its line at most once in this many ticks
    private static final long WATCH_LET_SAY = 200;
    private static long watchLetSaid = Long.MIN_VALUE / 2;

    // the fight target looked up on its own: it can have stopped being angry (or being a candidate at all) and still be the
    // one we are fighting
    private static Foe foe(Dimension dimension, Mob mob, double distance, Provocations book, long now, LocalPlayer player) {
        Kind kind = FoeRules.kindOf(dimension, typeOf(mob));
        long sinceHit = book.sinceHit(mob.getId(), now);
        return withSplit(new Foe(mob.getId(), distance, FoeRules.shoots(typeOf(mob), MobReachability.isRanged(mob), kind), mob instanceof Creeper, sinceHit, kind,
                reachGap(player, mob), sees(dimension, mob, sinceHit, player), book.sinceHitBefore(mob.getId(), now), fast(mob)).withBrute(dimension == Dimension.NETHER && typeOf(mob).equals("piglin_brute"))
                .withWither(dimension == Dimension.NETHER && typeOf(mob).equals("wither_skeleton")).withWet(wet(mob, player)), mob, player);
    }

    // the buddy's fork: a drowned with a trident throws for eight on hard from ten blocks, three throws through no armour. with
    // less on than a set of copper it is a run at any hp, as the warden is: a bare start's food search along a beach went back
    // to the water after the first hit and died of the next two (the practice runner, 2 Nov 2026, attempt 83)
    static final int TRIDENT_ARMOUR = 10;

    private static Foe tridentRun(Foe foe, Mob mob, LocalPlayer player) {
        // (Tuning guardian_run, a fix of 19 Nov 2026, on) a guardian in its water is out of a sword's reach and beams for 6 (an
        // elder for 8) through armour from 16 blocks: a run at any hp, out of its sight
        boolean guardian = mob instanceof net.minecraft.world.entity.monster.Guardian
                && adris.altoclef.util.helpers.Tuning.get("guardian_run", 0) > 0;
        if (foe.kind() != Kind.NORMAL || !guardian && (!(mob instanceof net.minecraft.world.entity.monster.zombie.Drowned)
                || !mob.isHolding(Items.TRIDENT) || player.getArmorValue() >= TRIDENT_ARMOUR)) {
            return foe;
        }
        return runFrom(foe);
    }

    // the same foe as one to run from at any hp
    private static Foe runFrom(Foe foe) {
        return new Foe(foe.id(), foe.distance(), foe.ranged(), foe.creeper(), foe.sinceHit(), Kind.UNTOUCHABLE, foe.reachGap(), foe.sight(),
                foe.sinceHitBefore(), foe.fast(), foe.splitType(), foe.splits(), foe.x(), foe.y(), foe.z(), foe.knocker(), foe.brute(), foe.wet(),
                foe.wither());
    }

    // it is in the water, or we are afloat with no floor (wading with our feet on the bottom is still a fight we can take)
    static boolean wet(Mob mob, LocalPlayer player) {
        return mob.isInWater() || (player.isInWater() && !player.onGround());
    }

    // the slimes and magma cubes carry where they stand, CombatCommit wants it to find the splits of one that died
    // (a wither skeleton carries its height over us in y instead, the pack rule only wants to know about the ones on our floor.
    // a blaze too, CombatCommit.blazeToSwap only walks to one that is not hovering, and a witch, WitchRules.strike leaves one on a
    // ledge)
    private static Foe withSplit(Foe foe, Mob mob, LocalPlayer player) {
        String type = typeOf(mob);
        boolean cube = type.equals("slime") || type.equals("magma_cube");
        // a size 1 cube has 1 max health (size squared) and leaves nothing behind
        Foe out = cube ? foe.withSplit(type, mob.getMaxHealth() > 1, mob.getX(), mob.getY(), mob.getZ()) : foe;
        if (CombatCommit.carriesHeight(foe)) out = out.withSplit(null, false, 0, mob.getY() - player.getY(), 0);
        // the ones whose hit shoves us, the rim rules ask for them (an angry piglin is only ever a foe once it is angry)
        return cube || type.equals("zombified_piglin") ? out.withKnocker(true) : out;
    }

    // slimes and magma cubes set their speed from their size (0.2 + 0.1 per size, so 0.3 at the smallest), spiders are 0.3, so all
    // of them count: the run bite lines and the "it comes along on the run" fight both read this
    private static boolean fast(Mob mob) {
        return mob.getAttributeValue(Attributes.MOVEMENT_SPEED) >= CombatRules.FAST_MOB_SPEED;
    }

    // a line to us, asked of every shooter in the tracker (FOE_RANGE): the in-the-way pick wants to know about one that has not hit
    // us yet, a skeleton in the open is the case. the ray is the costly bit, but there are never many shooters in 16 blocks.
    // "shooter" is the same word the Foe gets (a blaze is one, though it is not a ranged attack mob by class)
    private static boolean sees(Dimension dimension, Mob mob, long sinceHit, LocalPlayer player) {
        // a brute is the odd one: melee, but the run wants to know it sees us before it has hit anything
        if (dimension == Dimension.NETHER && typeOf(mob).equals("piglin_brute")) {
            return mob.distanceTo(player) <= CombatCommit.BRUTE_RUN_RANGE && mob.hasLineOfSight(player);
        }
        // and the wither skeleton: not a shooter, but the start rule (witherComing) wants its line when it is close
        if (dimension == Dimension.NETHER && typeOf(mob).equals("wither_skeleton")) {
            return mob.distanceTo(player) <= CombatCommit.WITHER_START_RANGE && mob.hasLineOfSight(player);
        }
        if (mob instanceof Creeper) return false;
        Kind kind = FoeRules.kindOf(dimension, typeOf(mob));
        return FoeRules.shoots(typeOf(mob), MobReachability.isRanged(mob), kind) && mob.hasLineOfSight(player);
    }

    // eye to its box, the number the reach rules use
    private static double reachGap(LocalPlayer player, Mob mob) {
        Vec3 eye = player.getEyePosition();
        AABB box = mob.getBoundingBox();
        return ReachRules.gap(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    private static void sortNearestFirst(List<Mob> mobs, List<Foe> foes) {
        // tiny lists, insertion sort keeps the two in step without a pairing record
        for (int i = 1; i < foes.size(); i++) {
            for (int j = i; j > 0 && foes.get(j).distance() < foes.get(j - 1).distance(); j--) {
                java.util.Collections.swap(foes, j, j - 1);
                java.util.Collections.swap(mobs, j, j - 1);
            }
        }
    }

    // one line per transition, never per tick (the text is CombatLog's)
    private void log(AltoClef mod, Dimension dimension, Event event, String fighting, List<Mob> mobs, int blocks) {
        LocalPlayer player = mod.getPlayer();
        String crowd = describe(mobs);
        // (risk_flee: a run the meter starts is from what the meter counts, and that reaches further than the commitment's
        // own list of foes: blazes shooting from 30 blocks off were "nothing in sight")
        if (_commit.why() == CombatCommit.Why.DANGER && mobs.isEmpty()) {
            String top = adris.altoclef.util.helpers.DangerMeter.top(adris.altoclef.util.helpers.DangerShadow.last());
            if (!top.equals("none")) crowd = top;
        }
        String line = CombatLog.line(dimension, event, _commit.why(), _commit.cornered(), _commit.noRoom(), _commit.cornerKind(), nameOf(mod, _commit.targetId()), fighting,
                crowd, Math.round(player.getHealth()), blocks);
        if (line != null) Debug.logInternal(line);
        // (19 Nov 2026, read of heel's zombie deaths, fault C suspected) a run called clear with a zombie still about: the zombie
        // kinds within 16, their distance and the game's aggressive flag, which a zombie raises only for half of each attack
        // cycle and which the foe list goes by. a log line only, to see whether the run ends on a flag that blinks
        if (event == CombatCommit.Event.RUN_CLEAR) {
            StringBuilder z = new StringBuilder();
            for (Entity e : mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
                    player.getBoundingBox().inflate(16))) {
                Mob m = (Mob) e;
                if (!m.isAlive()) continue;
                z.append(String.format(java.util.Locale.ROOT, " %s %.1f%s", typeOf(m), m.distanceTo(player), m.isAggressive() ? " aggressive" : ""));
            }
            if (z.length() > 0) Debug.logInternal("combat: run clear with zombies within 16:" + z);
        }
    }

    // (Tuning creeper_way_ban, 20 Nov 2026) a run from a creeper that kept coming back ended clear: the task walked straight back
    // past the same unlit creeper to the same oak log every ~17 s for 4.8 minutes and got no log. the logs and ores by that creeper,
    // or whose straight way from here passes it, are out for a minute and a half (the shared ban book, so the task's pursuit of one
    // goes invalid and the next pick is another tree). the creeper is the one still near where the run began, or that spot itself
    private void creeperWayBan(AltoClef mod, Dimension dimension, LocalPlayer player) {
        if (_commit.lastRunWhy() != CombatCommit.Why.REPEAT_CREEPER || adris.altoclef.util.helpers.Tuning.get("creeper_way_ban", 0) <= 0) return;
        double ox = _commit.lastRunX(), oz = _commit.lastRunZ();
        List<double[]> spots = new ArrayList<>();
        for (Creeper c : mod.getWorld().getEntitiesOfClass(Creeper.class, player.getBoundingBox().inflate(48))) {
            if (!c.isAlive() || Math.abs(c.getY() - player.getY()) > adris.altoclef.util.helpers.CreeperWay.LEVEL) continue;
            if (Math.hypot(c.getX() - ox, c.getZ() - oz) > adris.altoclef.util.helpers.CreeperWay.ORIGIN) continue;
            spots.add(new double[]{c.getX(), c.getZ()});
        }
        if (spots.isEmpty()) spots.add(new double[]{ox, oz});
        java.util.Set<adris.altoclef.trackers.Bans.Key> keys = new java.util.LinkedHashSet<>();
        adris.altoclef.trackers.BlockTracker tracker = mod.getBlockTracker();
        for (BlockPos b : tracker.knownPositions()) {
            net.minecraft.world.level.block.Block kind = tracker.knownBlockAt(b);
            if (kind == null || !adris.altoclef.util.helpers.CreeperWay.gathered(BuiltInRegistries.BLOCK.getKey(kind).getPath())) continue;
            for (double[] c : spots) {
                if (adris.altoclef.util.helpers.CreeperWay.onTheWay(player.getX(), player.getZ(), c[0], c[1], b.getX() + 0.5, b.getZ() + 0.5)) {
                    keys.add(adris.altoclef.trackers.Bans.Key.block(dimension, b.getX(), b.getY(), b.getZ()));
                    break;
                }
            }
        }
        if (!keys.isEmpty()) {
            adris.altoclef.trackers.BanPolicy.creeperWay(mod.getBans(), keys, (int) Math.floor(spots.get(0)[0]), (int) Math.floor(spots.get(0)[1]));
        }
        // (Tuning creeper_way_mobs, a fix of 21 Dec 2026, on) and the mobs a task hunts there: the pursuit of one is a way back to
        // the creeper as much as a log is. in realfort-nooit2 run 51 (spider eyes) the run ended clear 28 blocks off, the ban
        // took seven logs and ores, 'Staying with the current pursuit' walked straight back to the spider beside the creeper,
        // and the blast took 18.9 to 0. a creeper is never banned: the step and the run need it in view
        if (adris.altoclef.util.helpers.Tuning.get("creeper_way_mobs", 0) <= 0) return;
        java.util.Set<adris.altoclef.trackers.Bans.Key> mobs = new java.util.LinkedHashSet<>();
        for (Mob m : mod.getWorld().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(48))) {
            if (!m.isAlive() || m instanceof Creeper || Math.abs(m.getY() - player.getY()) > adris.altoclef.util.helpers.CreeperWay.LEVEL) continue;
            for (double[] c : spots) {
                if (adris.altoclef.util.helpers.CreeperWay.onTheWay(player.getX(), player.getZ(), c[0], c[1], m.getX(), m.getZ())) {
                    mobs.add(adris.altoclef.trackers.Bans.Key.entity(m.getId()));
                    break;
                }
            }
        }
        if (!mobs.isEmpty()) {
            adris.altoclef.trackers.BanPolicy.creeperWayMobs(mod.getBans(), mobs, (int) Math.floor(spots.get(0)[0]), (int) Math.floor(spots.get(0)[1]));
        }
    }

    private static String nameOf(AltoClef mod, int id) {
        return mod.getWorld().getEntity(id) instanceof Mob mob ? MobReachability.shortName(mob) : "it";
    }

    private static String typeOf(Mob mob) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
    }

    // the costly questions are asked lazily, FoeRules only asks them when the cheap ones left the mob in the running
    private static FoeRules.Candidate candidate(AltoClef mod, Dimension dimension, Mob mob, double distance, Provocations book, long now,
                                                LocalPlayer player, boolean fighting) {
        long sinceHit = book.sinceHit(mob.getId(), now);
        return new FoeRules.Candidate(typeOf(mob), mob.getId(), distance,
                () -> !FoeRules.liftsExclusion(typeOf(mob), fighting, sinceHit) && mod.getBehaviour().shouldExcludeFromMobDefense(mob),
                () -> EntityHelper.isAngryAtPlayer(mod, mob),
                () -> EntityHelper.canMobHarmPlayer(mod, mob),
                sinceHit, mob instanceof Slime slime ? slime.getSize() : 0, MobReachability.isRanged(mob), mob instanceof Creeper,
                reachGap(player, mob), sees(dimension, mob, sinceHit, player), book.sinceHitBefore(mob.getId(), now));
    }

    // how many of each kind, in the order they showed up
    private static String describe(List<Mob> mobs) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Mob mob : mobs) counts.merge(MobReachability.shortName(mob), 1, Integer::sum);
        if (counts.isEmpty()) return "nothing in sight";
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (out.length() > 0) out.append(", ");
            out.append(e.getValue()).append(' ').append(e.getKey()).append(e.getValue() == 1 ? "" : "s");
        }
        return out.toString();
    }

    // (creeper_alive_run) a living creeper near, one that the reach check ignores included
    private static boolean creeperAliveNear(AltoClef mod, LocalPlayer player) {
        try {
            for (Creeper creeper : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (creeper.isAlive() && creeper.distanceTo(player) <= CombatCommit.CREEPER_ALIVE_RANGE) return true;
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // the tracker rebuilds on another thread sometimes: not known to be gone, asked again next tick
            return true;
        }
        return false;
    }
}
