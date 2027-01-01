package adris.altoclef.chains;

import baritone.Baritone;
import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.control.InputControls;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.movement.EnterNetherPortalTask;
import adris.altoclef.tasks.movement.EscapeFromLavaTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.IdleTask;
import adris.altoclef.tasks.movement.SafeRandomShimmyTask;
import adris.altoclef.tasks.movement.StepIntoPortalTask;
import adris.altoclef.tasks.movement.StepOffTask;
import adris.altoclef.tasks.speedrun.DragonBreathTracker;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.ArrivalRules;
import adris.altoclef.util.helpers.BreathDodge;
import adris.altoclef.util.helpers.BucketPour;
import adris.altoclef.util.helpers.DunkRules;
import adris.altoclef.util.helpers.EntityHelper;
import adris.altoclef.util.helpers.EndermanWater;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import baritone.api.utils.Dimension;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.block.state.BlockState;
import adris.altoclef.util.helpers.FireDanger;
import adris.altoclef.util.helpers.FireStep;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class WorldSurvivalChain extends SingleTaskChain {

    private final TimerGame _wasInLavaTimer = new TimerGame(1);
    // the lava escape keeps the wheel after the first dry tick until we stand clear of the lava (EscapeFromLavaTask.clearOfLava),
    // ten game seconds after the last lava at most, so an escape that finds no safe ground still lets go
    static final int ESCAPE_HOLD_TICKS = 200;
    private long _lastLavaTick = Long.MIN_VALUE / 2;
    private boolean _wasAvoidingDrowning;
    private TimerGame _portalStuckTimer = new TimerGame(5);

    // the first seconds after a dimension change (see ArrivalRules): the level we last saw, when it changed, and whether the
    // arrival line went out. a step back into the portal latches so it can wait there for the teleport
    private net.minecraft.world.level.Level _arrivalWorld;
    private Dimension _arrivalDim;
    private int _sinceArrival;
    private boolean _arrivalLogged;
    private boolean _stepBackLatched;
    private long _lastStepBackMs;
    // ticks since the step back started, whether we ever stood in a portal block since, the cell it locked onto (a new cell
    // would be a new task and reset its wait), and whether it quit so it doesn't relatch while we are still in lava
    private int _sinceStepBack;
    private boolean _stepBackInside;
    private BlockPos _stepBackPortal;
    private boolean _stepBackGaveUp;
    // step backs per portal, so a portal that keeps dropping us by lava can't lap us between dimensions forever
    private BlockPos _lastStepBackPortal;
    private int _stepBackCount;

    // our name on the sneak key, so letting go never lifts the shield's hold and the fix chain knows to leave it be
    static final Object MAGMA_SNEAK = new Object();
    private InputControls _magmaKeys;

    private BlockPos _extinguishWaterPosition;
    // the block and face the dunk clicked, the pickup clicks the same ones
    private BlockPos _extinguishHit;
    private Direction _extinguishFace = Direction.UP;
    private int _dunkAimTicks;
    private boolean _dunkGaveUp;
    // where the dunk gave up and whether we have been off the ground since, see DunkRules.retry
    private BlockPos _dunkGaveUpAt;
    private boolean _dunkLeftGround;
    private boolean _trackingWater;
    // ticks spent fetching the dunk water back, the End gives up on it fast and everywhere else on a slow one
    private int _pickupTicks;

    // our own tracker (FoodChain has one too, each is cheap and caches per tick). one task per kind of dodge, dropped once
    // out of the cloud: the run away goal freezes on the first cloud it saw
    private final DragonBreathTracker _breath = new DragonBreathTracker();
    private Task _breathTask;
    private BreathDodge.Move _breathMove = BreathDodge.Move.NONE;
    private BreathDodge.Move _breathEscalated = BreathDodge.Move.NONE;
    private int _breathClearTicks;
    private Vec3 _breathRunFrom;
    private int _breathRunTicks;

    // (Tuning fire_is_danger) the step out of the fire under way, when it began and ends at the latest, and when the next may
    // begin
    private GetToBlockTask _fireStep;
    private long _fireStepSince, _fireStepUntil, _fireStepNextAt = Long.MIN_VALUE;
    private static final long FIRE_STEP_TICKS = 60;
    private static final long FIRE_STEP_AGAIN = 10;
    // (Tuning fire_loop_punch, FireDanger.Loop) the step outs by cell, and the hold that stands still to punch the fire out in
    // place of another step: under way until _firePunchUntil, the next no sooner than _firePunchNextAt
    private final FireDanger.Loop _fireLoop = new FireDanger.Loop();
    private IdleTask _firePunch;
    private long _firePunchSince, _firePunchUntil, _firePunchNextAt = Long.MIN_VALUE;
    // (fire_step_reset) the level, the body and the game tick of the last call of fireStep
    private Object _fireLevel, _firePlayer;
    private long _fireSeenAt;
    // (Tuning fire_avoid_cells, a fix of 30 Nov 2026, on) the cells the body stood in at a fire hit, kept out of the paths for
    // BURNT_MS: after each step out the fortress search's wander spliced its path back through the same burning cell, 16 step
    // outs and 22 hits in 90 s, ended by chance (cascade, look 246). the client saw the fire beside the body, not in its cells,
    // so its own fire test let the path through
    private static final long BURNT_MS = 30_000;
    private static final java.util.Map<BlockPos, Long> _burnt = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.function.Predicate<BlockPos> BURNT = p -> {
        Long until = _burnt.get(p);
        return until != null && System.currentTimeMillis() < until;
    };

    public WorldSurvivalChain(TaskRunner runner) {
        super(runner);
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {

    }

    @Override
    public float getPriority(AltoClef mod) {
        if (!AltoClef.inGame()) {
            letGoOfMagmaSneak();
            return Float.NEGATIVE_INFINITY;
        }

        // Drowning
        // (drown_lid) the lid break of the last tick, read by handleDrowning before this tick's pick
        boolean lidWas = _lidBreaking;
        _lidBreaking = false;
        handleDrowning(mod, lidWas);
        // (drown_ore_ban) the escape's first tick: the block the task was breaking under water is left a while
        boolean drowning = drowningLow(mod.getPlayer());
        if (drownBanNow(drownOreBanOn(), mod.getControllerExtras().isBreakingBlock(), _drowningWas, drowning)) drownedAtBan(mod);
        _drowningWas = drowning;
        // (the buddy's fork: low on air in water under a solid block, ice over a frozen ocean: swimming up only bumps the
        // head on it. the block is broken instead. attempts 194 and 197 drowned under packed ice, 4 Nov 2026)
        // (Tuning drown_escape_keep, a fix of 19 Nov 2026, on) the swim to air first when a cell is near, the break only with
        // none: the two took turns every tick as the feet bobbed a block (18 path starts in 87 ticks), a stone over the head
        // breaks 25 times slower afloat than on the ground, and the buddy drowned with air one step up (heel-58, cascade)
        boolean keep = drownEscapeKeepOn();
        Task toAir = keep ? toAir(mod) : null;
        if (toAir != null) {
            setTask(toAir);
            return 100;
        }
        Task upThrough = blockOverhead(mod);
        if (upThrough != null) {
            _lidBreaking = true;
            setTask(upThrough);
            return 100;
        }
        // (and with water over the head, to the nearest cell where the head is in air: the mob defense stood idle behind
        // its shield at y -10 in a cave's water and the buddy drowned with no block over its head, attempt 213)
        toAir = keep ? null : toAir(mod);
        if (toAir != null) {
            setTask(toAir);
            return 100;
        }

        Task breathe = breathe(mod);
        if (breathe != null) {
            setTask(breathe);
            return 100;
        }

        // magma only burns what is not sneaking, so a bot stuck standing on it keeps its shift down
        handleMagmaSneak(mod);

        trackArrival(mod);
        // before anything returns: the arrival line must go out even when a lava escape takes the wheel
        boolean holding = arrivalHold(mod);

        // up here so the lava return can't skip it, burning in a fire on the way out of lava is still burning in a fire
        breakFireWeTouch(mod);

        // Lava Escape
        if (mod.getPlayer().isInLava()) {
            _lastLavaTick = mod.getWorld().getGameTime();
        }
        boolean lava = isInLavaOhShit(mod) && mod.getBehaviour().shouldEscapeLava();
        // a portal that dropped us by lava is the safest way out, the other side is home
        Task stepBack = portalStepBack(mod, lava);
        if (stepBack != null) {
            setTask(stepBack);
            return 100;
        }
        if (lava) {
            // (route jar 2, Tuning route_hold_fight: a splash fire resistance potion goes down at once in shallow lava,
            // FireResTrade.lavaThrow; the escape after it)
            Task splash = adris.altoclef.tasks.resources.FireResTrade.lavaThrow(mod);
            if (splash != null) {
                setTask(splash);
                return 100;
            }
            if (tinyCubeBlow(mod)) return Float.NEGATIVE_INFINITY;
            setTask(new EscapeFromLavaTask());
            return 100;
        }
        if (_mainTask instanceof EscapeFromLavaTask escape && isCurrentlyRunning(mod)
                && holdEscape(escape.clearOfLava(mod), mod.getWorld().getGameTime() - _lastLavaTick)) {
            if (tinyCubeBlow(mod)) return Float.NEGATIVE_INFINITY;
            return 100;
        }
        // (route jar 7, Tuning route_way_throw: burning on the way at the way rule's health, the splash potion goes down over
        // the mob defense, FireResTrade.burnThrow)
        Task burn = adris.altoclef.tasks.resources.FireResTrade.burnThrow(mod);
        if (burn != null) {
            setTask(burn);
            return 100;
        }

        // Sand or gravel landed on us. it is 1 damage every half second for as long as our eyes are in it, so it goes
        // before anything polite. the task knows to dig rather than step aside when the block is the one we stand in
        // not canBreak: that one says no for anything ever marked unreachable, and being unreachable is not a thing for
        // the block our head is in. only the hard nos (bedrock-hard, the never-break list) stop this
        BlockPos buried = WorldHelper.buriedInFallenBlock(mod);
        if (buried != null && mod.getWorld().getBlockState(buried).getDestroySpeed(mod.getWorld(), buried) >= 0
                && !mod.getExtraBaritoneSettings().shouldAvoidBreaking(buried)) {
            setTask(new DestroyBlockTask(buried));
            return 100;
        }

        // (Tuning fire_is_danger, a fix of 29 Nov 2026, on) fire in a cell the body is in, or a hit by fire beside it: a step out
        // to the nearest cell out of the fire at once, over the mob chains and the user task; the dunk below after it if the
        // buddy keeps burning
        Task fireStep = fireStep(mod);
        if (fireStep != null) {
            setTask(fireStep);
            return 90;
        }

        // standing in dragon breath burns through whatever else holds the wheel (below the lava and the falls, above the pickup
        // and the mob chains). the breath ticks damage every half second, a long walk to a bucket is not worth it
        Task dodge = breathDodge(mod);
        if (dodge != null) {
            setTask(dodge);
            return 85;
        }

        // no chunks yet after a dimension change means the planner sees air where the lava is, so the user task waits until they
        // land. under the fights (mob defense) and the lava above, over everything the user task does
        if (holding) {
            setTask(new IdleTask());
            return 70;
        }

        // an angry enderman at the bottom of the health bar: water at our feet (see EndermanWater)
        double angryEnderman = nearestAngryEnderman(mod);
        boolean endermanDunk = EndermanWater.dunkNow(mod.getPlayer().getHealth(), angryEnderman,
                mod.getItemStorage().hasItem(Items.WATER_BUCKET), WorldHelper.waterEvaporates(mod.getWorld()), mod.getPlayer().isInWater());

        // Extinguish with water
        // (endBurn would hand the dunk a fresh aim budget every tick, and it is the budget that stops a look that never lands)
        if (!mod.getPlayer().isOnFire() && !endermanDunk) {
            endBurn(mod);
        }
        if (Baritone.settings().altoExtinguishSelfWithWater.value) {
            if (!(_mainTask instanceof EscapeFromLavaTask && isCurrentlyRunning(mod)) && mod.getPlayer().isOnFire() && !adris.altoclef.util.helpers.FireRes.has(mod.getPlayer()) && !WorldHelper.waterEvaporates(mod.getWorld())) {
                // Extinguish ourselves
                trackWaterWhileBurning(mod);
                float dunk = dunkOrWalk(mod, true);
                if (dunk != Float.NEGATIVE_INFINITY) {
                    return dunk;
                }
            } else if (EndermanWater.keepWater(angryEnderman) && _extinguishWaterPosition != null) {
                // the water stays up while an angry enderman is about, it is the thing it is afraid of. the pickup clock
                // starts when it leaves, or a long enderman fight used up the whole pickup window before it ever opened
                _pickupTicks = 0;
            } else if (mod.getItemStorage().hasItem(Items.BUCKET) && _extinguishWaterPosition != null && mod.getBlockTracker().blockIsValid(_extinguishWaterPosition, Blocks.WATER) && !pickupGaveUp(mod)) {
                // Pick up the water
                InteractWithBlockTask pickup = new InteractWithBlockTask(new ItemTarget(Items.BUCKET, 1), _extinguishFace, _extinguishHit, true);
                // in the End the water is only worth a click from here, never a walk. unless it was the last bucket: that
                // one is the fall bucket for every fling the dragon has left in it
                setTask(WorldHelper.getCurrentDimension() == Dimension.END && !lastBucket(mod) ? pickup.stayPut() : pickup);
                return 60;
            } else {
                _extinguishWaterPosition = null;
                _pickupTicks = 0;
            }
        }

        if (endermanDunk) {
            float dunk = dunkOrWalk(mod, false);
            if (dunk != Float.NEGATIVE_INFINITY) {
                return dunk;
            }
        }

        // (Tuning sea_stuck_retreat) stuck over the lava sea with no way on: back to firm ground, over whatever task holds the path
        Task seaBack = seaStuckBack(mod);
        if (seaBack == null) seaBack = iceHoleOut(mod);
        // (zp_pack_away) an angry pack of zombified piglins after the buddy, and the task under way walks nearer to it: away over the own trail
        Task packAway = packAway(mod);
        if (packAway != null) {
            setTask(packAway);
            return SEA_STUCK_PRIORITY;
        }
        if (seaBack != null) {
            setTask(seaBack);
            return SEA_STUCK_PRIORITY;
        }

        // Portal stuck
        if (isStuckInNetherPortal(mod)) {
            // We can't break or place while inside a portal (not really)
            mod.getExtraBaritoneSettings().setInteractionPaused(true);
        } else {
            // We're no longer stuck, but we might want to move AWAY from our stuck position.
            _portalStuckTimer.reset();
            mod.getExtraBaritoneSettings().setInteractionPaused(false);
        }
        if (_portalStuckTimer.elapsed()) {
            // We're stuck inside a portal, so get out.
            // Don't allow breaking while we're inside the portal.
            setTask(new SafeRandomShimmyTask());
            return 60;
        }

        return Float.NEGATIVE_INFINITY;
    }

    // (Tuning lava_exit_clear, LavaShoreClear) under fire resistance, in the lava or on the escape's way out of it, the mob
    // defense's fight with a size-1 magma cube in a blow's reach takes the wheel for TINY_YIELD_TICKS: the cube has 1 hp and
    // one blow kills it. the escape held the wheel while four of them hit the swimming buddy 22 times for 0.9 and killed it
    // with the potion on (realfort-t1-kamp-proef run 3). then TINY_REST_TICKS of the escape before the next, so a fight that
    // swings at nothing cannot keep the escape from its way out
    static final int TINY_YIELD_TICKS = 20;
    static final int TINY_REST_TICKS = 40;
    static final double TINY_REACH = 3.0;
    private long _tinySince = Long.MIN_VALUE;
    private long _tinyRestUntil = Long.MIN_VALUE;

    // (Tuning small_cube_blow, a fix of 29 Nov 2026, on) a size-2 cube too, and the blow the mob defense gives a small cube about to
    // hit in a run (MobDefenseChain.smallCubeBlow): the escape gives way to the run's task, paused for the blow, the same
    // TINY_YIELD_TICKS. only with a fight or a run under way, whose task then holds the wheel: with nothing committed the wheel
    // would go to the user task in the lava. size-2 cubes hit the buddy from behind for 32 s of the escape (CubeReach)
    private boolean tinyCubeBlow(AltoClef mod) {
        var player = mod.getPlayer();
        MobDefenseChain defense = mod.getMobDefenseChain();
        var mode = defense == null ? null : defense.combatMode();
        boolean blowOn = adris.altoclef.util.helpers.CubeReach.blowOn();
        int targetId = mode == adris.altoclef.util.helpers.CombatCommit.Mode.FIGHT ? defense.combatTargetId() : -1;
        if (blowOn && mode != null && mode != adris.altoclef.util.helpers.CombatCommit.Mode.NONE && defense.smallCubeBlowId() >= 0) {
            targetId = defense.smallCubeBlowId();
        }
        if (player == null || targetId < 0 || !EscapeFromLavaTask.clearRule(mod)) {
            _tinySince = Long.MIN_VALUE;
            return false;
        }
        net.minecraft.world.entity.Entity target = mod.getWorld().getEntity(targetId);
        if (!(target instanceof net.minecraft.world.entity.monster.cubemob.MagmaCube cube) || !cube.isAlive()
                || cube.getSize() > adris.altoclef.util.helpers.CubeReach.smallest(blowOn) || player.distanceTo(cube) > TINY_REACH) {
            _tinySince = Long.MIN_VALUE;
            return false;
        }
        long now = mod.getWorld().getGameTime();
        if (_tinyRestUntil != Long.MIN_VALUE && now < _tinyRestUntil && now >= _tinyRestUntil - TINY_REST_TICKS) return false;
        if (_tinySince == Long.MIN_VALUE || now < _tinySince) {
            _tinySince = now;
            Debug.logInternal(String.format(java.util.Locale.ROOT, "lava: a size-%d magma cube %.1f off in the lava under fire resistance, %s blow first (%s)",
                    cube.getSize(), player.distanceTo(cube), targetId == defense.combatTargetId() ? "the fight's" : "the mob defense's",
                    blowOn ? "small_cube_blow" : "lava_exit_clear"));
        }
        if (now - _tinySince >= TINY_YIELD_TICKS) {
            _tinyRestUntil = now + TINY_REST_TICKS;
            _tinySince = Long.MIN_VALUE;
            return false;
        }
        return true;
    }

    // (Tuning sea_stuck_retreat, SeaStuck) over the user task (50), under the ghast shelter (55) and the mob defense
    static final float SEA_STUCK_PRIORITY = 52;
    private final adris.altoclef.util.helpers.SeaStuck _seaStuck = new adris.altoclef.util.helpers.SeaStuck();
    // (portal_drop) the same watch for a stand right above the portal
    private final adris.altoclef.util.helpers.SeaStuck _portalStuck = new adris.altoclef.util.helpers.SeaStuck();
    private final adris.altoclef.util.helpers.RimRetreat _seaRim = new adris.altoclef.util.helpers.RimRetreat();
    private boolean _seaBackOn;
    private boolean _overSea;
    private static final int SEA_LOOK_EVERY = 5;

    // the walk back to firm ground from a stand over the lava sea (or a deep drop, sea_stuck_deep) that the searches found no
    // way on from (SeaStuck), urged on RimRetreat whatever task asked for the searches; it keeps the wheel till it is over.
    // null when none is due
    private Task seaStuckBack(AltoClef mod) {
        var player = mod.getPlayer();
        // (way_out_trail) the way walked since the portal, on firm ground and (way_out_bridge) over the own bridges; one walk back over it a nether visit
        boolean nether = WorldHelper.getCurrentDimension() == Dimension.NETHER;
        if (player != null && adris.altoclef.util.helpers.WayOut.on()) {
            adris.altoclef.util.helpers.WayOut.tick(nether, player.onGround() && !player.isInLava(), _overSea,
                    player.blockPosition().getX(), player.blockPosition().getY(), player.blockPosition().getZ());
            // (last_bridge_plain) the bridge price near the portal asks it
            if (nether && mod.getWorld().getGameTime() % 20 == 0) adris.altoclef.util.helpers.WayOut.homeward(toOverworld(mod));
        }
        if (!nether) {
            _wayOutTried = false;
            _wayOutWalk = null;
            _wayBest = Double.MAX_VALUE;
        }
        if (!adris.altoclef.util.helpers.SeaStuck.on() || !nether || player == null) {
            _seaBackOn = false;
            _seaStuck.startOver();
            _portalStuck.startOver();
            return null;
        }
        long now = mod.getWorld().getGameTime();
        // (sea_stuck_no_chase: every tick, so each failure is put down to the goal of its own tick)
        int walkFails = walkFailures(mod);
        // (last_sea_cross) the last way over the sea to the portal: the exit's own walk goes on, no walk back meanwhile
        if (adris.altoclef.util.helpers.LastCross.crossing()) {
            BlockPos at = player.blockPosition();
            var end = adris.altoclef.util.helpers.LastCross.tick(now, at.getX(), at.getY(), at.getZ());
            if (end == adris.altoclef.util.helpers.LastCross.End.ON) {
                if (adris.altoclef.util.helpers.LastCross.askDrop(player.getHealth(), foeAtPortal(mod), at.getX(), at.getY(), at.getZ())) {
                    Debug.logInternal("last cross: the portal is below " + at.toShortString() + ", a fall onto it may cost hp (portal_drop)");
                }
                return null;
            }
            _seaStuck.startOver();
            Debug.logInternal("last cross: over at " + at.toShortString() + ", " + switch (end) {
                case THERE -> "at the portal";
                case STILL -> "no step nearer in " + adris.altoclef.util.helpers.LastCross.STILL_S + " s";
                default -> "past its cap";
            } + " (last_sea_cross)");
        }
        Task wayOut = wayOutWalk(mod, now);
        if (wayOut == null) wayOut = wayOutStill(mod, now);
        if (wayOut != null) return wayOut;
        if (_seaBackOn) {
            Task back = _seaRim.next(mod);
            if (back != null) return back;
            _seaBackOn = false;
            Debug.logInternal("sea stuck: the walk back over at " + player.blockPosition().toShortString());
            return null;
        }
        // (portal_drop) stuck right above the portal on rock, not over the sea: the buddy's own tunnel in the nether's roof, one layer of
        // rock under it, seven blocks of air and the frame (portaalval r2, 30 Dec 2026)
        BlockPos stand = player.blockPosition();
        boolean above = toOverworld(mod) && adris.altoclef.util.helpers.LastCross.above(stand.getX(), stand.getY(), stand.getZ());
        if (_portalStuck.tick(now, above, walkFails) && lastCross(mod, now)) return null;
        if (now % SEA_LOOK_EVERY == 0) {
            BlockPos feet = player.blockPosition();
            var cells = baritone.pathing.movement.CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
            boolean fortress = baritone.pathing.movement.CliffAvoidance.onFortressBricks(mod.getWorld().getBlockState(feet.below()));
            _overSea = player.onGround() && !player.isInLava()
                    && adris.altoclef.util.helpers.SeaStuck.overSea(cells, fortress, feet.getX(), feet.getY(), feet.getZ());
        }
        if (!_seaStuck.tick(now, _overSea, walkFails)) return null;
        // (camp_sea_drop, CampSeaDrop) a blaze camp walk stuck over the sea drops its spawner at once; the walk back below goes on
        if (adris.altoclef.util.helpers.CampSeaDrop.on()) {
            adris.altoclef.tasks.resources.CollectBlazeRodsTask blaze = blazeTask(mod.getUserTaskChain().getCurrentTask());
            if (blaze != null) blaze.seaStuckDrop(mod, player.blockPosition());
        }
        if (adris.altoclef.util.helpers.CampRefill.on()) {
            adris.altoclef.tasks.resources.CollectBlazeRodsTask blaze = blazeTask(mod.getUserTaskChain().getCurrentTask());
            if (blaze != null) blaze.campRefillAsk(mod, player.blockPosition());
        }
        dropChunkOnRepeat(mod, player.blockPosition(), now);
        if (toOverworld(mod) && lastCross(mod, now)) return null;
        // (way_out_trail) stuck over the sea on the way to the portal: back the way the buddy came in, once a visit
        Task wayBack = toOverworld(mod) ? wayOutStart(mod, now, "sea stuck") : null;
        if (wayBack != null) return wayBack;
        // (sea_stuck_deep: a drop of SeaStuck.DEEP or more counts too, and the line says so)
        String over = adris.altoclef.util.helpers.SeaStuck.deepOn() ? " s over the lava sea or a deep drop at " : " s over the lava sea at ";
        _seaRim.urge();
        Task back = _seaRim.next(mod);
        if (back == null) {
            Debug.logInternal("sea stuck: " + adris.altoclef.util.helpers.SeaStuck.FAILS + " searches with no way on in "
                    + adris.altoclef.util.helpers.SeaStuck.STUCK_TICKS / 20 + over + player.blockPosition().toShortString()
                    + ", no firm ground known to go back to (sea_stuck_retreat)");
            return null;
        }
        _seaBackOn = true;
        adris.altoclef.util.helpers.PassedPortalTry.retreated(now);
        Debug.logInternal("sea stuck: " + adris.altoclef.util.helpers.SeaStuck.FAILS + " searches with no way on in "
                + adris.altoclef.util.helpers.SeaStuck.STUCK_TICKS / 20 + over + player.blockPosition().toShortString()
                + ": " + _seaRim.what() + " (sea_stuck_retreat)");
        return back;
    }

    // (Tuning ice_hole_out, IceHole) in the water of a hole in the ice with no way on, whatever task asked for the searches: out over its rim.
    // null when none is due
    private final adris.altoclef.util.helpers.SeaStuck _iceStuck = new adris.altoclef.util.helpers.SeaStuck();
    private adris.altoclef.tasks.movement.IceHoleTask _iceOut;
    private long _wetAt = Long.MIN_VALUE / 2;

    private Task iceHoleOut(AltoClef mod) {
        var player = mod.getPlayer();
        if (player == null || !adris.altoclef.util.helpers.IceHole.on() || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
            _iceOut = null;
            _iceStuck.startOver();
            return null;
        }
        long now = mod.getWorld().getGameTime();
        if (_iceOut != null) {
            if (!_iceOut.isFinished(mod)) return _iceOut;
            Debug.logInternal("ice hole: " + (_iceOut.out() ? "out after " : "given up after ") + _iceOut.ticks() / 20 + " s at "
                    + player.blockPosition().toShortString() + " (ice_hole_out)");
            _iceOut = null;
            _iceStuck.startOver();
            return null;
        }
        // (afloat the feet bob in and out of the water)
        if (player.isInWater() || now < _wetAt) _wetAt = now;
        if (!_iceStuck.tick(now, now - _wetAt <= 40 && !player.onGround(), walkFailures(mod))) return null;
        BlockPos feet = player.blockPosition();
        var way = adris.altoclef.util.helpers.IceHole.find(adris.altoclef.tasks.movement.IceHoleTask.cells(mod.getWorld()),
                feet.getX(), feet.getY(), feet.getZ());
        if (way == null) return null;
        Debug.logInternal("ice hole: no way on in 10 s in the water at " + feet.toShortString() + ", out by the ice at " + way.iceX() + " "
                + way.y() + " " + way.iceZ() + " (ice_hole_out)");
        _iceOut = new adris.altoclef.tasks.movement.IceHoleTask(way);
        return _iceOut;
    }

    // (zp_pack_away, PackAway) the walk away from an angry pack, or the wait above it; null for none
    private final adris.altoclef.util.helpers.PackAway _packAway = new adris.altoclef.util.helpers.PackAway();
    private adris.altoclef.tasks.movement.TrailBackTask _packWalk;
    private final Task _packStill = new IdleTask();
    private long _packSaidAt = Long.MIN_VALUE / 2;

    private Task packAway(AltoClef mod) {
        var player = mod.getPlayer();
        var away = _packAway;
        if (player == null || !adris.altoclef.util.helpers.PackAway.on()) return null;
        long now = mod.getWorld().getGameTime();
        if (WorldHelper.getCurrentDimension() != Dimension.NETHER) {
            away.clear();
            _packWalk = null;
            return null;
        }
        java.util.List<net.minecraft.world.entity.Mob> mobs = adris.altoclef.util.helpers.PiglinPackWatch.pack(mod.getWorld(), player);
        java.util.List<double[]> pack = new java.util.ArrayList<>();
        for (var m : mobs) pack.add(new double[]{m.getX(), m.getY(), m.getZ()});
        double[] feet = {player.getX(), player.getY(), player.getZ()};
        double nearest = adris.altoclef.util.helpers.PackAway.nearest(pack, feet[0], feet[1], feet[2]);
        boolean above = adris.altoclef.util.helpers.PackAway.above(feet[1], pack);
        if (away.mode() == adris.altoclef.util.helpers.PackAway.Mode.NONE) {
            if (packBelow(mod, now, feet)) return _packStill;
            if (!player.onGround() || !away.asks(now, pack, nearest)
                    || mod.getMobDefenseChain().combatMode() != adris.altoclef.util.helpers.CombatCommit.Mode.NONE) return null;
            var current = mod.getClientBaritone().getPathingBehavior().getCurrent();
            if (current == null) return null;
            java.util.List<int[]> ahead = new java.util.ArrayList<>();
            var cells = current.getPath().positions();
            for (int i = Math.max(0, current.getPosition()); i < cells.size() && ahead.size() < 32; i++) {
                ahead.add(new int[]{cells.get(i).getX(), cells.get(i).getY(), cells.get(i).getZ()});
            }
            if (!adris.altoclef.util.helpers.PackAway.toward(ahead, feet, pack)) return null;
            java.util.List<int[]> way = packTrail(mod, mobs, pack, feet);
            boolean ledge = way == null && above && !shotAt(mod);
            if (way == null && !ledge) {
                // (once a second at most, from the last line: on every twentieth tick it stayed silent through a death, a jump or no path on each of them)
                if (now >= _packSaidAt && now - _packSaidAt < 20) return null;
                _packSaidAt = now;
                Debug.logInternal(String.format(java.util.Locale.ROOT, "pack away: none, %d angry zombified piglins after the buddy, nearest %.1f: no way back off from them and %s (zp_pack_away)",
                        pack.size(), nearest, above ? "a ghast or a blaze has a line to the ledge" : "not all of them below"));
                return null;
            }
            _packWalk = way == null ? null : new adris.altoclef.tasks.movement.TrailBackTask(way, "zp_pack_away");
            away.begin(way == null ? adris.altoclef.util.helpers.PackAway.Mode.LEDGE : adris.altoclef.util.helpers.PackAway.Mode.WALK, now);
            int[] end = way == null ? null : way.get(way.size() - 1);
            Debug.logInternal(String.format(java.util.Locale.ROOT, "pack away: %d angry zombified piglins after the buddy, nearest %.1f, the way on goes nearer to them: %s (hp %.1f, zp_pack_away)",
                    pack.size(), nearest, end == null ? "no way back off from them, the feet stay above them at " + player.blockPosition().toShortString()
                            : "back the way came to " + end[0] + ", " + end[1] + ", " + end[2] + ", " + way.size() + " cells", player.getHealth()));
        }
        // (a run from them has the wheel: after it the way back is looked for anew, from where it ended)
        if (mod.getMobDefenseChain().combatMode() == adris.altoclef.util.helpers.CombatCommit.Mode.RUN) {
            _packWalk = null;
            Debug.logInternal("pack away: over after " + away.held(now) / 20 + " s, " + away.cut(now, "a run took over") + " (zp_pack_away)");
            return null;
        }
        boolean ledge = away.mode() == adris.altoclef.util.helpers.PackAway.Mode.LEDGE;
        long held = away.held(now);
        String over = ledge && now % 10 == 0 && shotAt(mod) ? away.cut(now, "a ghast or a blaze has a line") : away.over(now, !pack.isEmpty()
                || !ledge && adris.altoclef.util.helpers.PiglinPackWatch.packKnown(mod.getWorld(), player), above);
        if (over == null) over = away.still(now, _packWalk == null, nearest);
        // (zp_pack_trail_clear) another one has come to the way back: the walk is over, and the run from them may begin
        if (over == null && _packWalk != null && now % 10 == 0 && adris.altoclef.util.helpers.PackAway.clearOn()
                && adris.altoclef.util.helpers.PackAway.passes(_packWalk.ahead(adris.altoclef.util.helpers.PackAway.COMING), adris.altoclef.util.helpers.PackAway.COMING, feet,
                adris.altoclef.util.helpers.PiglinPackWatch.others(player))) {
            over = away.cut(now, "another zombified piglin on the way back");
        }
        if (over != null) {
            _packWalk = null;
            Debug.logInternal(String.format(java.util.Locale.ROOT, "pack away: over after %d s, %s, nearest %.1f (hp %.1f, zp_pack_away)", held / 20, over, nearest, player.getHealth()));
            return null;
        }
        if (ledge) return _packStill;
        // (at the walk's end with the pack still coming: on along the trail from there)
        if (_packWalk != null && _packWalk.isFinished(mod)) _packWalk = null;
        if (_packWalk == null && !pack.isEmpty() && now % 20 == 0 && player.onGround()) {
            java.util.List<int[]> way = packTrail(mod, mobs, pack, feet);
            if (way != null) _packWalk = new adris.altoclef.tasks.movement.TrailBackTask(way, "zp_pack_away");
        }
        if (_packWalk != null) adris.altoclef.util.helpers.PiglinPackWatch.walked(mod.getWorld());
        return _packWalk != null ? _packWalk : _packStill;
    }

    // (zp_pack_no_descent) the task's path goes down to a known pack: dropped, and looked for anew a second on
    private boolean packBelow(AltoClef mod, long now, double[] feet) {
        if (adris.altoclef.util.helpers.Tuning.get(adris.altoclef.util.helpers.PackAway.NO_DESCENT, 0) <= 0) return false;
        boolean known = adris.altoclef.util.helpers.PiglinPackWatch.packKnown(mod.getWorld(), mod.getPlayer());
        java.util.List<double[]> pack = adris.altoclef.util.helpers.PiglinPackWatch.knownFeet();
        boolean free = mod.getMobDefenseChain().combatMode() == adris.altoclef.util.helpers.CombatCommit.Mode.NONE && mod.getPlayer().onGround();
        var current = known && free ? mod.getClientBaritone().getPathingBehavior().getCurrent() : null;
        boolean into = false;
        if (current != null) {
            java.util.List<int[]> ahead = new java.util.ArrayList<>();
            var cells = current.getPath().positions();
            for (int i = Math.max(0, current.getPosition()); i < cells.size() && ahead.size() < 16; i++) {
                ahead.add(new int[]{cells.get(i).getX(), cells.get(i).getY(), cells.get(i).getZ()});
            }
            into = adris.altoclef.util.helpers.PackAway.into(ahead, feet[1], pack);
        }
        var refusal = _packAway.refuse(now, known, into);
        if (refusal == adris.altoclef.util.helpers.PackAway.Refusal.LET_THROUGH) {
            Debug.logInternal("pack away: only ways down to the pack for two minutes, the task goes on (zp_pack_no_descent)");
        } else if (refusal == adris.altoclef.util.helpers.PackAway.Refusal.BEGUN) {
            adris.altoclef.util.helpers.PiglinPackWatch.refused(mod.getWorld());
            Debug.logInternal(String.format(java.util.Locale.ROOT, "pack away: the way on goes down to within 4 of %d angry zombified piglins, nearest %.1f: not that way, looking anew (hp %.1f, zp_pack_no_descent)",
                    pack.size(), adris.altoclef.util.helpers.PackAway.nearest(pack, feet[0], feet[1], feet[2]), mod.getPlayer().getHealth()));
        }
        return free && (refusal == adris.altoclef.util.helpers.PackAway.Refusal.BEGUN || refusal == adris.altoclef.util.helpers.PackAway.Refusal.ON);
    }

    private static boolean packPasses(AltoClef mod, java.util.List<int[]> way, double[] feet) {
        return adris.altoclef.util.helpers.PackAway.clearOn() && adris.altoclef.util.helpers.PackAway.passes(way, way.size(), feet,
                adris.altoclef.util.helpers.PiglinPackWatch.others(mod.getPlayer()));
    }

    // the trail back to its newest cell far from them all and out of their sight, null when there is none or it leads past them
    private static java.util.List<int[]> packTrail(AltoClef mod, java.util.List<net.minecraft.world.entity.Mob> mobs, java.util.List<double[]> pack, double[] feet) {
        var far = packTrailFar(mod, mobs, pack, feet);
        if (far != null) return far;
        // the newest such cell, and only one farther off than the feet are
        double least = Math.max(adris.altoclef.util.helpers.PackAway.FAIR, adris.altoclef.util.helpers.PackAway.nearest(pack, feet[0], feet[1], feet[2]) + 2);
        var way = mod.getClientBaritone().getPathingBehavior().trailWayBackFit(4, adris.altoclef.util.helpers.PackAway.TRAIL_AGE,
                p -> adris.altoclef.util.helpers.PackAway.nearest(pack, p.x() + 0.5, p.y(), p.z() + 0.5) >= least);
        return adris.altoclef.util.helpers.PackAway.wayFits(way, feet, pack) && !packPasses(mod, way, feet) ? way : null;
    }

    private static java.util.List<int[]> packTrailFar(AltoClef mod, java.util.List<net.minecraft.world.entity.Mob> mobs, java.util.List<double[]> pack, double[] feet) {
        var way = mod.getClientBaritone().getPathingBehavior().trailWayBackFit(8, adris.altoclef.util.helpers.PackAway.TRAIL_AGE, p -> {
            double off = adris.altoclef.util.helpers.PackAway.nearest(pack, p.x() + 0.5, p.y(), p.z() + 0.5);
            if (off < adris.altoclef.util.helpers.PackAway.FAR) return false;
            if (off >= adris.altoclef.util.helpers.PackAway.LOST) return true;
            var head = new net.minecraft.world.phys.Vec3(p.x() + 0.5, p.y() + 1.62, p.z() + 0.5);
            for (var m : mobs) {
                if (mod.getWorld().clip(new net.minecraft.world.level.ClipContext(m.getEyePosition(), head, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, m)).getType() == net.minecraft.world.phys.HitResult.Type.MISS) return false;
            }
            return true;
        });
        return adris.altoclef.util.helpers.PackAway.wayFits(way, feet, pack) && !packPasses(mod, way, feet) ? way : null;
    }

    // a ghast or a blaze that sees the buddy
    private static boolean shotAt(AltoClef mod) {
        for (var e : mod.getWorld().entitiesForRendering()) {
            boolean shoots = e instanceof net.minecraft.world.entity.monster.Ghast && e.distanceTo(mod.getPlayer()) < 64
                    || e instanceof net.minecraft.world.entity.monster.Blaze && e.distanceTo(mod.getPlayer()) < 32;
            if (shoots && e.isAlive() && mod.getPlayer().hasLineOfSight(e)) return true;
        }
        return false;
    }

    // (portal_drop) a hostile about the portal's end of the way, calm zombified piglins left out
    private static final double DROP_FOE = 10;

    private boolean foeAtPortal(AltoClef mod) {
        int[] end = adris.altoclef.util.helpers.WayOut.first();
        if (end == null) return true;
        for (var e : mod.getWorld().entitiesForRendering()) {
            if (!(e instanceof net.minecraft.world.entity.monster.Enemy) || !e.isAlive()) continue;
            if (e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin z && !z.isAggressive()) continue;
            if (e.distanceToSqr(end[0] + 0.5, end[1], end[2] + 0.5) <= DROP_FOE * DROP_FOE) return true;
        }
        return false;
    }

    // (last_sea_cross) begun at a sea stuck near the portal, with nothing about that shoots or shoves the buddy off a one wide bridge
    private boolean lastCross(AltoClef mod, long now) {
        var player = mod.getPlayer();
        BlockPos feet = player.blockPosition();
        if (!adris.altoclef.util.helpers.LastCross.on() || player.getHealth() < adris.altoclef.util.helpers.LastCross.MIN_HP) return false;
        for (var e : mod.getWorld().entitiesForRendering()) {
            boolean ghast = e instanceof net.minecraft.world.entity.monster.Ghast && e.distanceTo(player) < 64;
            boolean near = (e instanceof net.minecraft.world.entity.monster.Blaze || e instanceof net.minecraft.world.entity.monster.cubemob.MagmaCube)
                    && e.distanceTo(player) < 16;
            if ((ghast || near) && e.isAlive() && player.hasLineOfSight(e)) return false;
        }
        int spare = mod.getClientBaritone().getInventoryBehavior().spareThrowawayCount();
        if (!adris.altoclef.util.helpers.LastCross.begin(now, spare, feet.getX(), feet.getY(), feet.getZ())) return false;
        int[] end = adris.altoclef.util.helpers.WayOut.first();
        Debug.logInternal("last cross: stuck over the sea or above the portal at " + feet.toShortString() + ", the portal at " + end[0] + ", " + end[1] + ", " + end[2]
                + ", " + spare + " blocks in the bag: straight over the sea (last_sea_cross)");
        return true;
    }

    // (Tuning way_out_trail, WayOut) the walk back over the way the buddy came in the nether, begun at the first sea stuck on the
    // way to the overworld's portal (the critic, 30 Nov 16:55: at the first one, not after rounds of them). Its own cap: the way
    // out took 4 to 9 game minutes at b6, TrailBackTask's 10 would cut a slow one short. A failed or capped walk leaves the
    // retreat as it was; a second walk is not tried this visit
    static final long WAY_OUT_CAP = 24000;
    private adris.altoclef.tasks.movement.TrailBackTask _wayOutWalk;
    private long _wayOutSince;
    private boolean _wayOutTried;

    // (way_out_trail, 30 Nov 17:45) the second way in: no step WAY_OUT_GAIN nearer the portal's end of the way for WAY_OUT_STILL
    // ticks on the way to the overworld, with WAY_OUT_FAILS failed searches meanwhile. The smoke omweg r1 (box 1) stood 15
    // minutes on a fortress bridge at y 96, 14 above and 21 across from its portal: fortress bricks are no sea, so the sea
    // trigger never fired (look 247 the same, 16 minutes). Stricter than the critic's dropped arm (3 failed searches in 30 s):
    // a minute with no gain and five failures, which a shelter (no searches) or a walk that gains does not meet
    static final long WAY_OUT_STILL = 1200;
    static final double WAY_OUT_GAIN = 4;
    static final int WAY_OUT_FAILS = 5;
    // this near the portal the exit's own next steps go first (a walk to within a few blocks of it): the trail begins with the
    // way the exit itself came, so 14 blocks short of the portal it led back to the fortress and round, 6 minutes, and the exit was
    // through 45 s after (realfort-eigenbrug-proef r2). a portal passed over still gets the trail walk (way_out_passed)
    static final double WAY_OUT_NEAR = 24;
    private double _wayBest = Double.MAX_VALUE;
    private long _wayBestAt;
    private int _wayFailsAt;

    private Task wayOutStill(AltoClef mod, long now) {
        if (!adris.altoclef.util.helpers.WayOut.on() || _wayOutTried) return null;
        if (now % 10 != 0) return null;
        int[] end = adris.altoclef.util.helpers.WayOut.first();
        if (end == null || !toOverworld(mod)) {
            _wayBest = Double.MAX_VALUE;
            return null;
        }
        BlockPos feet = mod.getPlayer().blockPosition();
        double d = Math.sqrt(feet.distSqr(new BlockPos(end[0], end[1], end[2])));
        int fails = mod.getClientBaritone().getPathingBehavior().calcFailures();
        // (Tuning way_out_passed) the exit passed the portal over, so the next thing after its last walk is a second portal: the way
        // came in first, whatever the searches say. a way home that looped through a burning cell failed no search in 7 minutes, so
        // the trigger below never fired; from the same fortress the trail had another run at the portal in 56 s
        if (d > 8 && adris.altoclef.util.helpers.Tuning.get("way_out_passed", 0) > 0
                && adris.altoclef.util.helpers.PassedPortalTry.underWay(now)) {
            return wayOutStart(mod, now, "the portal passed over by the exit");
        }
        if (d < _wayBest - WAY_OUT_GAIN || now < _wayBestAt) {
            _wayBest = d;
            _wayBestAt = now;
            _wayFailsAt = fails;
            return null;
        }
        if (d <= WAY_OUT_NEAR || now - _wayBestAt < WAY_OUT_STILL || fails - _wayFailsAt < WAY_OUT_FAILS) return null;
        return wayOutStart(mod, now, "no step nearer the portal in " + (now - _wayBestAt) / 20 + " s, " + (fails - _wayFailsAt)
                + " failed searches");
    }

    private Task wayOutStart(AltoClef mod, long now, String why) {
        if (!adris.altoclef.util.helpers.WayOut.on() || _wayOutTried) return null;
        java.util.List<int[]> way = adris.altoclef.util.helpers.WayOut.wayBack();
        if (way == null) return null;
        _wayOutTried = true;
        // (a rim retreat under way gives way: the walk back takes the buddy off the stand as well)
        _seaBackOn = false;
        int[] end = way.get(way.size() - 1);
        BlockPos feet = mod.getPlayer().blockPosition();
        _wayOutWalk = new adris.altoclef.tasks.movement.TrailBackTask(way, "way_out_trail");
        _wayOutSince = now;
        adris.altoclef.util.helpers.PassedPortalTry.trailed(now);
        adris.altoclef.util.helpers.WayOutProbe.start(mod, end);
        Debug.logInternal(why + " on the way to the portal at " + feet.toShortString() + ": back the way came in, " + way.size()
                + " points to " + end[0] + ", " + end[1] + ", " + end[2] + " (" + Math.round(Math.sqrt(feet.distSqr(new BlockPos(end[0], end[1], end[2]))))
                + " blocks straight) (way_out_trail)");
        return _wayOutWalk;
    }

    private Task wayOutWalk(AltoClef mod, long now) {
        if (_wayOutWalk == null) return null;
        boolean capped = now < _wayOutSince || now - _wayOutSince > WAY_OUT_CAP;
        if (!_wayOutWalk.isFinished(mod) && !capped) return _wayOutWalk;
        Debug.logInternal("way back over the way came in: " + (_wayOutWalk.failed() ? "failed, " + _wayOutWalk.left() + " points short"
                : capped ? "past " + WAY_OUT_CAP / 1200 + " game minutes, " + _wayOutWalk.left() + " points short" : "at the portal's end")
                + " at " + mod.getPlayer().blockPosition().toShortString() + " after " + Math.max(0, now - _wayOutSince) / 20 + " s, " + _wayOutWalk.hops()
                + " (way_out_trail)");
        _wayOutWalk = null;
        return null;
    }

    // ---- (Tuning sea_stuck_no_chase, a fault fix of 14 Dec 2026, on) the failed searches SeaStuck counts leave out those of a
    // chase (a GoalFollowEntity, a blaze in the air most often): a target out of reach says nothing of the way under the feet.
    // a camp walk had found its whole way to the camp (24 cells) when a blaze chase took the wheel, its three searches timed
    // out and sea_stuck_retreat sent the buddy 38 blocks down; three such retreats ran out camp_stall's 90 s and both of the
    // fortress's spawners were dropped for the run (realfort-vloer-proef r3, a stall with 0 rods). the goal is read when the
    // count goes up: the chase keeps its goal for seconds, so a failure is put down to the goal of its tick
    private int _failsSeen = Integer.MIN_VALUE;
    private int _chaseFails;

    private int walkFailures(AltoClef mod) {
        var pathing = mod.getClientBaritone().getPathingBehavior();
        int fails = pathing.calcFailures();
        if (fails < _failsSeen) _chaseFails = 0;
        if (_failsSeen != Integer.MIN_VALUE && fails > _failsSeen && seaStuckNoChaseOn()
                && pathing.getGoal() instanceof adris.altoclef.util.baritone.GoalFollowEntity) {
            _chaseFails += fails - _failsSeen;
        }
        _failsSeen = fails;
        return walkFails(fails, _chaseFails);
    }

    // pure, for the test: every failed search less those of chases (never below none; a new world starts the count again)
    static int walkFails(int fails, int chaseFails) {
        return Math.max(0, fails - chaseFails);
    }

    static boolean seaStuckNoChaseOn() {
        return adris.altoclef.util.helpers.Tuning.get("sea_stuck_no_chase", 0) > 0;
    }

    // the user task is on its way out of the nether (DefaultGoToDimensionTask to the overworld, or a blaze rod order's exit)
    private static boolean toOverworld(AltoClef mod) {
        Task user = mod.getUserTaskChain().getCurrentTask();
        if (user == null) return false;
        boolean dimTask = user.thisOrChildSatisfies(t -> t instanceof adris.altoclef.tasks.movement.DefaultGoToDimensionTask d
                && d.target() == Dimension.OVERWORLD);
        if (dimTask || !blazeExitOn()) return dimTask;
        adris.altoclef.tasks.resources.CollectBlazeRodsTask blaze = blazeTask(user);
        return blaze != null && blaze.exitUnderWay();
    }

    // (Tuning way_out_blaze_exit, a fault fix of 14 Dec 2026, on) a blaze rod order's exit to the portal is a way out of the
    // nether too: it runs inside CollectBlazeRodsTask, not as a DefaultGoToDimensionTask, so way_out_trail never started for it.
    // the exit bridged straight over the lava sea instead of the way the buddy came in, ran out of blocks twice and the second
    // time a ghast's ball pushed the buddy off its pillar (realfort-brug-proef r1, fort a2)
    static boolean blazeExitOn() {
        return adris.altoclef.util.helpers.Tuning.get("way_out_blaze_exit", 0) > 0;
    }

    // (Tuning sea_stuck_drop_chunk, SeaStuckRepeat) a walk back from about the same stand as an earlier one drops the chunk the
    // chunk search heads for: its part path ends on that stand each time, and the search would take the same chunk again.
    // (Tuning camp_level_first, CampLevelFirst) with no chunk search under way, a blaze camp walk whose camp lies far below
    // goes down to the spawner's level first: its part path ends on that stand each time too, and goes no lower from there.
    // (Tuning camp_route_level, CampRouteLevel) before both: a blaze camp walk far above its camp drops its spawner, no level
    // route found with the high sea dear (with camp_level_first on too, the drop comes first)
    private final adris.altoclef.util.helpers.SeaStuckRepeat _seaRepeat = new adris.altoclef.util.helpers.SeaStuckRepeat();

    private void dropChunkOnRepeat(AltoClef mod, BlockPos feet, long now) {
        boolean dropChunk = adris.altoclef.util.helpers.SeaStuckRepeat.on();
        boolean levelFirst = adris.altoclef.util.helpers.CampLevelFirst.on();
        boolean routeLevel = adris.altoclef.util.helpers.CampRouteLevel.on();
        if (!dropChunk && !levelFirst && !routeLevel) return;
        if (!_seaRepeat.start(now, feet.getX(), feet.getY(), feet.getZ())) return;
        Task user = mod.getUserTaskChain().getCurrentTask();
        if (routeLevel) {
            adris.altoclef.tasks.resources.CollectBlazeRodsTask blaze = blazeTask(user);
            if (blaze != null && blaze.routeLevelDrop(mod, feet)) return;
        }
        if (!dropChunk) {
            if (levelFirst) levelFirstOnRepeat(mod, user, feet);
            return;
        }
        adris.altoclef.tasks.movement.GetToChunkTask[] walk = new adris.altoclef.tasks.movement.GetToChunkTask[1];
        if (user != null) {
            user.thisOrChildSatisfies(task -> {
                if (task instanceof adris.altoclef.tasks.movement.GetToChunkTask g) {
                    walk[0] = g;
                    return true;
                }
                return false;
            });
        }
        if (walk[0] == null) {
            if (levelFirst && levelFirstOnRepeat(mod, user, feet)) return;
            if (sweepDropOnRepeat(mod, user, feet)) return;
            String sighted = blazeTask(user) == null ? null : adris.altoclef.tasks.resources.ObtainSweep.stuckAgain(mod);
            if (sighted != null) {
                Debug.logInternal("sea stuck: again from " + feet.toShortString() + ": " + sighted + " (sweep_stuck_park)");
                return;
            }
            Debug.logInternal("sea stuck: again from " + feet.toShortString() + ", no chunk search under way to drop a chunk from (sea_stuck_drop_chunk)");
            return;
        }
        net.minecraft.world.level.ChunkPos chunk = walk[0].chunk();
        boolean fresh = adris.altoclef.util.helpers.ChunkUnreachable.mark(WorldHelper.getCurrentDimension().name(), chunk.x(), chunk.z());
        Debug.logInternal("sea stuck: again from " + feet.toShortString() + ": chunk [" + chunk.x() + ", " + chunk.z() + "] "
                + (fresh ? "dropped from the chunk searches" : "already dropped") + ", " + adris.altoclef.util.helpers.ChunkUnreachable.size()
                + " dropped this run (sea_stuck_drop_chunk)");
    }

    // (Tuning sweep_stuck_drop, a fix of 25 Dec 2026, on) the same for the sweep of the structure cells, which walks to its waypoints
    // with no chunk search: at b6 the buddy bridged 57 blocks out toward one, ran out of blocks, and went back to firm ground and out
    // to the same tip nine times (2 to 7 minutes in 12 of 91 runs there). true when a waypoint was dropped
    private static boolean sweepDropOnRepeat(AltoClef mod, Task user, BlockPos feet) {
        if (user == null || adris.altoclef.util.helpers.Tuning.get("sweep_stuck_drop", 0) <= 0) return false;
        adris.altoclef.tasks.speedrun.gamer.tasks.FindNetherStructureTask[] sweep = new adris.altoclef.tasks.speedrun.gamer.tasks.FindNetherStructureTask[1];
        user.thisOrChildSatisfies(task -> {
            if (task instanceof adris.altoclef.tasks.speedrun.gamer.tasks.FindNetherStructureTask f) {
                sweep[0] = f;
                return true;
            }
            return false;
        });
        String dropped = sweep[0] == null ? null : sweep[0].dropWaypoint(mod);
        if (dropped == null) return false;
        Debug.logInternal("sea stuck: again from " + feet.toShortString() + ": the sweep's waypoint " + dropped
                + " dropped, on to the next (sweep_stuck_drop)");
        return true;
    }

    // the blaze task under the user task, null when there is none
    private static adris.altoclef.tasks.resources.CollectBlazeRodsTask blazeTask(Task user) {
        if (user == null) return null;
        adris.altoclef.tasks.resources.CollectBlazeRodsTask[] blaze = new adris.altoclef.tasks.resources.CollectBlazeRodsTask[1];
        user.thisOrChildSatisfies(task -> {
            if (task instanceof adris.altoclef.tasks.resources.CollectBlazeRodsTask b) {
                blaze[0] = b;
                return true;
            }
            return false;
        });
        return blaze[0];
    }

    // (camp_level_first) the blaze task under the user task, asked whether its camp walk goes down to the spawner's level first
    // (CollectBlazeRodsTask.levelFirstAsk). true when it does
    private static boolean levelFirstOnRepeat(AltoClef mod, Task user, BlockPos feet) {
        adris.altoclef.tasks.resources.CollectBlazeRodsTask blaze = blazeTask(user);
        if (blaze == null || !blaze.levelFirstAsk(mod, feet)) return false;
        BlockPos spawner = blaze.currentSpawner();
        Debug.logInternal("sea stuck: again from " + feet.toShortString() + " on the walk to the blaze camp, the spawner at "
                + (spawner == null ? "?" : spawner.toShortString()) + " far below: the walk goes down to its level first (camp_level_first)");
        return true;
    }

    // pure so it can be tested: on magma and nobody walking us anywhere. onGround has no say: sneaking on a ladder cancels the
    // downward motion, so resting right on the magma there is no collision and it reads false. letting go for that means the
    // next tick lands with shift up, and that's the burn. and shift in the air over magma costs nothing
    static boolean magmaSneakNow(boolean onMagma, boolean pathing) {
        return onMagma && !pathing;
    }

    private void handleMagmaSneak(AltoClef mod) {
        var pathing = mod.getClientBaritone().getPathingBehavior();
        boolean onMagma = mod.getWorld().getBlockState(mod.getPlayer().getOnPos()).is(Blocks.MAGMA_BLOCK);
        // (a search still thinking is not a walk: we are standing here until the path actually starts)
        if (magmaSneakNow(onMagma, pathing.isPathing())) {
            _magmaKeys = mod.getInputControls();
            // pinned: mining and placing tasks let go of sneak by hand every tick they run, and one tick up is a burn
            _magmaKeys.pin(Input.SNEAK, MAGMA_SNEAK);
        } else {
            letGoOfMagmaSneak();
        }
    }

    private void letGoOfMagmaSneak() {
        if (_magmaKeys != null) {
            _magmaKeys.unpin(Input.SNEAK, MAGMA_SNEAK);
            _magmaKeys = null;
        }
    }

    // distance to the closest enderman that is angry at us, infinity for none
    private static double nearestAngryEnderman(AltoClef mod) {
        double nearest = Double.POSITIVE_INFINITY;
        try {
            for (Enderman man : mod.getEntityTracker().getTrackedEntities(Enderman.class)) {
                if (man.isAlive() && EntityHelper.isAngryAtPlayer(mod, man)) {
                    nearest = Math.min(nearest, mod.getPlayer().distanceTo(man));
                }
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // one tick of stale endermen is fine
        }
        return nearest;
    }

    // the burn is over (or never was): next one gets a fresh aim budget
    private void endBurn(AltoClef mod) {
        _dunkAimTicks = 0;
        _dunkGaveUp = false;
        _dunkGaveUpAt = null;
        _dunkLeftGround = false;
        if (_trackingWater) {
            _trackingWater = false;
            mod.getBlockTracker().stopTracking(Blocks.WATER);
        }
    }

    // the far-water check needs the tracker to know about water before any task is walking there to ask for it
    private void trackWaterWhileBurning(AltoClef mod) {
        if (!_trackingWater) {
            _trackingWater = true;
            mod.getBlockTracker().trackBlock(Blocks.WATER);
        }
    }

    // dunk where we stand if a face puts the water in our cell, and hold still until the look lands (a walk's pathing
    // rewrites the camera every tick, so the old fall-through to a pond never got to click). only when there is no face,
    // or the aim gave up, do we walk, and then only to water that is close. NEGATIVE_INFINITY means nothing to do here
    private float dunkOrWalk(AltoClef mod, boolean walk) {
        BlockPos feet = mod.getPlayer().blockPosition();
        // a click mid jump lands in the cell we were in, not the one we are in by the time it goes through
        boolean airborne = !mod.getPlayer().onGround() && !mod.getPlayer().onClimbable() && !mod.getPlayer().isInWater();
        if (_dunkGaveUp) {
            _dunkLeftGround |= airborne;
            if (DunkRules.retry(_dunkGaveUpAt, feet, _dunkLeftGround, airborne)) {
                _dunkGaveUp = false;
                _dunkAimTicks = 0;
            }
        }
        if (airborne && !_dunkGaveUp) {
            return Float.NEGATIVE_INFINITY;
        }
        // (base_no_break) in a base under the order's guard the water goes down all the same: it is scooped up again
        boolean placeable = WorldHelper.canPlace(mod, feet)
                || mod.getExtraBaritoneSettings().onlyTheOrderAvoidsPlacingAt(feet) && WorldHelper.canReach(mod, feet);
        if (mod.getItemStorage().hasItem(Items.WATER_BUCKET) && !_dunkGaveUp && placeable) {
            for (DunkRules.Face face : DunkRules.candidates(mod.getWorld(), feet)) {
                Optional<Rotation> reach = LookHelper.getReach(face.hit(), face.face());
                if (reach.isEmpty()) {
                    continue;
                }
                if (!DunkRules.keepAiming(_dunkAimTicks)) {
                    _dunkGaveUp = true;
                    _dunkGaveUpAt = feet;
                    _dunkLeftGround = false;
                    break;
                }
                _dunkAimTicks++;
                setTask(null);
                mod.getClientBaritone().getPathingBehavior().cancelEverything();
                mod.getClientBaritone().getLookBehavior().updateTarget(reach.get(), true);
                if (aimedAt(mod, face) && mod.getSlotHandler().forceEquipItem(Items.WATER_BUCKET)) {
                    _extinguishWaterPosition = face.lands();
                    _pickupTicks = 0;
                    _extinguishHit = face.hit();
                    _extinguishFace = face.face();
                    mod.getInputControls().tryPress(Input.CLICK_RIGHT);
                }
                return 90;
            }
        }
        Optional<BlockPos> water = mod.getBlockTracker().getNearestTracking(Blocks.WATER);
        // below the mob defense run (80) and fight (65) so a pond walk never keeps them off the wheel
        if (walk && water.isPresent() && DunkRules.walkWorthIt(mod.getPlayer().position().distanceTo(WorldHelper.toVec3d(water.get())))) {
            // the exact block we measured, not whichever one the closest-block task likes better
            setTask(new GetToBlockTask(water.get()));
            return 60;
        }
        return Float.NEGATIVE_INFINITY;
    }

    // the End has no water to refill from, so there the bucket only comes back when the water is a step away
    private boolean pickupGaveUp(AltoClef mod) {
        _pickupTicks++;
        double distance = mod.getPlayer().position().distanceTo(WorldHelper.toVec3d(_extinguishWaterPosition));
        return BreathDodge.pickupExpired(WorldHelper.getCurrentDimension() == Dimension.END, lastBucket(mod), _pickupTicks / 20.0, distance);
    }

    // the water out there is the only water we have
    private static boolean lastBucket(AltoClef mod) {
        return !mod.getItemStorage().hasItem(Items.WATER_BUCKET);
    }

    // null when we are not in a cloud (or in the air, MLG owns that), else the task that gets us out of it
    private Task breathDodge(AltoClef mod) {
        _breath.updateBreath(mod);
        boolean inCloud = false;
        for (BlockPos in : WorldHelper.getBlocksTouchingPlayer(mod)) {
            if (_breath.isTouchingDragonBreath(in)) {
                inCloud = true;
                break;
            }
        }
        BlockPos feet = mod.getPlayer().blockPosition();
        // the fire dunk (90) comes first when we can do it, a dodge would just hide it behind the 85
        if (mod.getPlayer().isOnFire() && mod.getItemStorage().hasItem(Items.WATER_BUCKET) && !_dunkGaveUp
                && !adris.altoclef.util.helpers.FireRes.has(mod.getPlayer())) {
            return null;
        }
        BreathDodge.Move move = BreathDodge.choose(inCloud, mod.getPlayer().onGround(), floorAround(mod, feet), spareWater(mod));
        move = escalateStuckRun(mod, feet, move);
        _breathClearTicks = move == BreathDodge.Move.NONE ? _breathClearTicks + 1 : 0;
        move = BreathDodge.follow(move, _breathMove, _breath.isNearDragonBreath(feet, BreathDodge.CLEAR_BLOCKS), _breathClearTicks,
                mod.getPlayer().onGround(), mod.getPlayer().getDeltaMovement().y);
        // a drop is committed: sliding half a block along the pillar top would otherwise see the pillar as floor and swap
        // it for a run before we ever fall
        if (_breathMove == BreathDodge.Move.DROP && inCloud && mod.getPlayer().onGround()) {
            move = BreathDodge.Move.DROP;
        }
        if (move != _breathMove) {
            Debug.logMessage(move == BreathDodge.Move.NONE ? "dragon breath: out of the cloud at " + feet.toShortString()
                    : "dragon breath: " + move + " at " + feet.toShortString());
            _breathTask = null;
            _breathMove = move;
        }
        if (move == BreathDodge.Move.NONE) {
            return null;
        }
        // a finished run (a newer cloud over its goal) gets a fresh goal
        if (_breathTask == null || _breathTask.isFinished(mod)) {
            _breathTask = switch (move) {
                case DROP -> new StepOffTask();
                case DIG -> new DestroyBlockTask(feet.below());
                default -> _breath.getRunAwayTask();
            };
        }
        return _breathTask;
    }

    // a run that sits in the cloud for 2 s without getting a block away switches to a drop or a dig, and stays switched
    // until the cloud is gone (the floor check would flip it straight back to a run)
    private BreathDodge.Move escalateStuckRun(AltoClef mod, BlockPos feet, BreathDodge.Move move) {
        if (move == BreathDodge.Move.NONE) {
            _breathEscalated = BreathDodge.Move.NONE;
            _breathRunTicks = 0;
            return move;
        }
        BlockPos below = feet.below();
        float hardness = mod.getWorld().getBlockState(below).getDestroySpeed(mod.getWorld(), below);
        boolean hard = hardness >= BreathDodge.HARD_BLOCK_HARDNESS || hardness < 0;
        // the block under us can change while a dig is latched, obsidian is not something we dig our way out of
        if (_breathEscalated == BreathDodge.Move.DIG && hard) {
            _breathEscalated = BreathDodge.Move.NONE;
        }
        if (_breathEscalated != BreathDodge.Move.NONE) {
            return _breathEscalated;
        }
        if (move == BreathDodge.Move.RUN) {
            // exact position, block coords would reset the clock every time we wobble over a block line
            Vec3 at = mod.getPlayer().position();
            if (_breathRunFrom == null || _breathRunFrom.distanceToSqr(at) >= 1) {
                _breathRunFrom = at;
                _breathRunTicks = 0;
            } else {
                _breathRunTicks++;
            }
        }
        BreathDodge.Move out = BreathDodge.escalate(move, _breathRunTicks >= BreathDodge.STUCK_RUN_TICKS, spareWater(mod),
                mod.getItemStorage().hasItem(Items.WATER_BUCKET), hard);
        if (out != move && out != BreathDodge.Move.RUN) {
            _breathEscalated = out;
        }
        return out;
    }

    // a breath drop never bets the last water bucket (see BreathDodge.spareWater)
    private static boolean spareWater(AltoClef mod) {
        return BreathDodge.spareWater(mod.getItemStorage().getItemCount(Items.WATER_BUCKET));
    }

    // somewhere to run to: floor under any cell in the 5x5 around us. a pillar top has none
    private static boolean floorAround(AltoClef mod, BlockPos feet) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if ((dx != 0 || dz != 0) && WorldHelper.isSolid(mod, feet.offset(dx, -1, dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    // the crosshair is on the block and the face we picked, anything else puts the water somewhere else
    private static boolean aimedAt(AltoClef mod, DunkRules.Face face) {
        HitResult hit = mod.getClientBaritone().getPlayerContext().objectMouseOver();
        return hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && BucketPour.aimedRight(b.getBlockPos(), b.getDirection(), face.hit(), face.face());
    }

    // six seconds of air of fifteen
    private static final int LOW_AIR = 120;

    private Task _upThrough;
    private Task _toAir;
    private BlockPos _toAirCell;
    // (the buddy's fork: a cell the walk to air got no closer to in TO_AIR_STUCK ticks is off the list until the air is back.
    // the pick took the air five blocks straight up a column of falling water, which no swim gets up, and the buddy drowned
    // at the bottom with the jump held, attempt 225, 4 Nov 2026)
    private static final int TO_AIR_STUCK = 30;
    private final java.util.Set<BlockPos> _toAirBanned = new java.util.HashSet<>();
    private long _toAirSince;
    private double _toAirBest;
    // (drown_lid) when the cell under way was picked, and whether the lid break ran last tick
    private long _toAirPick;
    private boolean _lidBreaking;
    // (drown_lid) the stuck clock waits this long at most for the first path: a search of 1.5 s used the whole 30 ticks, and
    // the three cells of one column were shut out in 4 s with no step taken (look 223)
    static final int TO_AIR_CALC = 40;

    // in water, low on air: the nearest cell up to 8 above and 6 aside where the head is in air, or null
    private Task toAir(AltoClef mod) {
        var player = mod.getPlayer();
        if (!player.isInWater() || player.getAirSupply() >= LOW_AIR) {
            _toAir = null;
            _toAirCell = null;
            _toAirBanned.clear();
            _lidBoatId = -1;
            _toAirSwam = false;
            _airWay = null;
            return null;
        }
        var level = mod.getWorld();
        BlockPos feet = player.blockPosition();
        long now = level.getGameTime();
        // (drown_hanging_water) dry room right under the water the head is in: down into it, no walk and no dig
        BlockPos under = adris.altoclef.util.helpers.HangingWater.stand(player);
        if (under != null) {
            if (!(_toAir instanceof adris.altoclef.tasks.movement.SwimToAirTask s && s.cell().equals(under))) {
                Debug.logInternal("to air: the water overhead hangs over air, sinks to " + under.toShortString());
                _toAir = new adris.altoclef.tasks.movement.SwimToAirTask(under);
            }
            _toAirCell = null;
            return _toAir;
        }
        Task lidBoat = lidBoatBreak(mod, now);
        if (lidBoat != null) {
            return lidBoat;
        }
        // (drown_air_way) a way begun is kept until the head is out or the way is gone
        if (_airWay != null) {
            Task way = airWay(mod);
            if (way != null) return way;
        }
        if (_toAirCell != null) {
            double d = player.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(_toAirCell));
            if (d < _toAirBest - 0.5) {
                _toAirBest = d;
                _toAirSince = now;
            } else if (toAirClockWaits(drownLidOn(), mod.getClientBaritone().getPathingBehavior().isPathing(), now - _toAirPick)) {
                _toAirSince = now;
            } else if (now - _toAirSince > TO_AIR_STUCK) {
                Debug.logInternal("to air: no closer to " + _toAirCell.toShortString() + " in " + TO_AIR_STUCK + " ticks, another cell");
                _toAirBanned.add(_toAirCell);
                _toAirCell = null;
                _toAir = null;
            }
        }
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        // (the buddy's fork: a boat on the water is a lid. one floated over the buddy after it got out, every air cell picked was
        // within a block of its feet and under the boat, and it drowned two blocks under the surface, attempt 233, 4 Nov 2026)
        java.util.List<net.minecraft.world.phys.AABB> lids = new java.util.ArrayList<>();
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.vehicle.boat.AbstractBoat.class, player.getBoundingBox().inflate(8, 10, 8))) {
            lids.add(e.getBoundingBox().inflate(0.3, 0, 0.3));
        }
        for (int dy = 0; dy <= 8; dy++) {
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    double d = dx * dx + dz * dz + dy * dy * 0.5;
                    if (d >= bestD) continue;
                    BlockPos c = feet.offset(dx, dy, dz);
                    if (_toAirBanned.contains(c)) continue;
                    var at = level.getBlockState(c);
                    var head = level.getBlockState(c.above());
                    if (!at.getCollisionShape(level, c).isEmpty() || !head.getFluidState().isEmpty()
                            || !head.getCollisionShape(level, c.above()).isEmpty() || at.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) continue;
                    if (dy > 0 && fallingWaterUnder(level, c, feet.getY())) continue;
                    if (dy > 0 && drownOpenColumnOn() && !openColumn(level, c, feet.getY())) continue;
                    if (underLid(lids, c, feet.getY())) continue;
                    best = c;
                    bestD = d;
                }
            }
        }
        // (drown_escape_keep) the cell under way is kept while its head is still in air and the new pick is not clearly nearer:
        // the nearest moved with every bob of the feet and each move began the walk again
        if (drownEscapeKeepOn() && _toAirCell != null && !_toAirBanned.contains(_toAirCell) && !_toAirCell.equals(best)
                && airCell(level, _toAirCell)) {
            int dx = _toAirCell.getX() - feet.getX(), dy = _toAirCell.getY() - feet.getY(), dz = _toAirCell.getZ() - feet.getZ();
            double cur = dx * dx + dz * dz + dy * dy * 0.5;
            if (best == null || bestD > cur - TO_AIR_KEEP) best = _toAirCell;
        }
        // (drown_air_way) no air over an open column: round the corner, before any dig
        if (best == null) return airWay(mod);
        if (!best.equals(_toAirCell)) {
            _toAirCell = best;
            _toAir = new adris.altoclef.tasks.movement.GetToBlockTask(best);
            _toAirSince = now;
            _toAirPick = now;
            _toAirBest = player.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(best));
            _toAirStartD = _toAirBest;
        }
        // (drown_swim_straight) with the head under water no Baritone path starts: the swim by hand once the walk got no closer
        if (swimStraight(drownSwimStraightOn(), player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER),
                _toAir instanceof adris.altoclef.tasks.movement.SwimToAirTask, now - _toAirPick, _toAirSwam,
                _toAirBest >= _toAirStartD)) {
            Task way = airWay(mod);
            if (way != null) return way;
            Debug.logInternal("to air: the head under water and no closer to " + _toAirCell.toShortString() + " in " + (now - _toAirPick)
                    + " ticks, swims straight to it");
            _toAir = new adris.altoclef.tasks.movement.SwimToAirTask(_toAirCell);
            _toAirSwam = true;
        }
        return _toAir;
    }

    // ---- (Tuning drown_air_way) the swim cell by cell to the nearest air the water leads to, or null (AirWay)
    private adris.altoclef.tasks.movement.SwimWayTask _airWay;

    private Task airWay(AltoClef mod) {
        var player = mod.getPlayer();
        java.util.List<BlockPos> way = adris.altoclef.util.helpers.AirWay.on() && player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)
                ? adris.altoclef.util.helpers.AirWay.from(player) : null;
        if (way == null) {
            _airWay = null;
            return null;
        }
        if (_airWay == null) {
            Debug.logInternal("to air: through the water to " + way.get(way.size() - 1).toShortString() + ", " + way.size()
                    + " cells from " + player.blockPosition().toShortString() + ", air " + player.getAirSupply() + " (drown_air_way)");
            _airWay = new adris.altoclef.tasks.movement.SwimWayTask(way);
        } else {
            _airWay.way(way);
        }
        _toAir = null;
        _toAirCell = null;
        return _airWay;
    }

    // ---- (Tuning drown_swim_straight, a fault fix of 14 Dec 2026, on) the walk to air from under water: a water cell with water
    // above is no walk-through for Baritone (MovementHelper.canWalkThrough), so from a submerged start every search ended at
    // once with no node, the cells were banned one by one with no step taken, and the buddy drowned two blocks from air under a
    // deepslate roof (realfort-mobs11 r120). the swim by hand (SwimToAirTask) once the walk got no closer in SWIM_AFTER ticks,
    // at once for the later cells of the same escape
    static final int SWIM_AFTER = 10;
    private double _toAirStartD;
    private boolean _toAirSwam;

    static boolean drownSwimStraightOn() {
        return adris.altoclef.util.helpers.Tuning.get("drown_swim_straight", 0) > 0;
    }

    static boolean swimStraight(boolean on, boolean eyesInWater, boolean swimming, long sincePick, boolean swamBefore, boolean noCloser) {
        return on && eyesInWater && !swimming && noCloser && sincePick >= (swamBefore ? 0 : SWIM_AFTER);
    }

    // (drown_escape_keep) a new pick takes over from the cell under way only this much nearer (the pick's measure)
    private static final double TO_AIR_KEEP = 2;

    // ---- (Tuning boat_board_sink, a fix of 10 Dec 2026, on) a boat over the columns of the feet with the eyes under water is
    // broken before any walk to air: the walk's cells left out the 3x3 under the hull (underLid), yet each path to a cell two
    // blocks off began up the buddy's own column into the hull (baritone does not see entities), the buddy did not move one
    // block in 17 s and drowned at full health under the boat a given-up board left (10 Dec 2026). no walk to it: the jump
    // the drowning holds swims up to the hull, and the hit goes only with the look on its box in reach and no block between
    // (onTarget), at full charge, through the controller's attack as every swing of the fights
    private static final double LID_BOAT_UP = 8; // over the head: the height the walk to air looks up to
    private static final long LID_BOAT_MAX = 80; // ticks on one boat at most, then the walk to air as before
    private int _lidBoatId = -1;
    private long _lidBoatSince;
    private boolean _lidBoatGaveUp;
    private final Task _lidBoatHold = new IdleTask();

    private Task lidBoatBreak(AltoClef mod, long now) {
        var player = mod.getPlayer();
        if (adris.altoclef.util.helpers.Tuning.get("boat_board_sink", 0) <= 0 || !player.isUnderWater()) {
            return null;
        }
        var body = player.getBoundingBox();
        Vec3 eye = player.getEyePosition();
        net.minecraft.world.entity.vehicle.boat.AbstractBoat lid = null;
        double best = Double.MAX_VALUE;
        for (var b : mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.vehicle.boat.AbstractBoat.class,
                body.inflate(2, LID_BOAT_UP, 2))) {
            // one somebody sits in is theirs, not a lid to break
            if (b.isRemoved() || !b.getPassengers().isEmpty()) continue;
            if (!adris.altoclef.util.helpers.BoatSink.overFeet(body, b.getBoundingBox(), LID_BOAT_UP)) continue;
            // a block between (ice over the water) is the lid, not the boat: the block break and the walk deal with that
            Vec3 mid = b.getBoundingBox().getCenter();
            if (mod.getWorld().clip(new net.minecraft.world.level.ClipContext(eye, mid, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) continue;
            double d = mid.distanceToSqr(eye);
            if (d < best) {
                best = d;
                lid = b;
            }
        }
        if (lid == null) {
            return null;
        }
        if (lid.getId() != _lidBoatId) {
            _lidBoatId = lid.getId();
            _lidBoatSince = now;
            _lidBoatGaveUp = false;
            Debug.logInternal("drowning under a boat " + String.format("%.1f", lid.getBoundingBox().minY - body.maxY)
                    + " over the head: breaking it before the walk to air (boat_board_sink)");
        } else if (_lidBoatGaveUp) {
            return null;
        } else if (now - _lidBoatSince > LID_BOAT_MAX) {
            _lidBoatGaveUp = true;
            Debug.logInternal("the boat over the head did not break in " + LID_BOAT_MAX + " ticks, the walk to air instead (boat_board_sink)");
            return null;
        }
        // the walk begins afresh once the hull is gone: the cells under it are open then
        _toAir = null;
        _toAirCell = null;
        var extras = mod.getControllerExtras();
        extras.aimAtOverPath(lid);
        if (extras.attackReady() && extras.onTarget(lid)) {
            extras.attack(lid);
        }
        return _lidBoatHold;
    }

    // ---- (Tuning drown_breathe, a fault fix of 24 Dec 2026, on) the escape let go the tick the air was back at LOW_AIR: the task
    // took the body down again at once and the way back to that breath was not found (realfort-dag06mobs-proef r6). once low, the
    // body stays where the head came out until the air is nearly full: two seconds, at four a tick
    static final int BREATHED = 280;
    static final long BREATHE_MAX = 100;
    private boolean _lowSpell;
    private Task _breathe;
    private long _breatheSince;

    private Task breathe(AltoClef mod) {
        var player = mod.getPlayer();
        if (drowningLow(player)) {
            _lowSpell = adris.altoclef.util.helpers.Tuning.get("drown_breathe", 0) > 0;
            _breathe = null;
            return null;
        }
        if (!_lowSpell) return null;
        long now = mod.getWorld().getGameTime();
        if (breathed(player.isInWater(), player.getAirSupply(), player.hurtTime > 0, _breathe == null ? 0 : now - _breatheSince)) {
            _lowSpell = false;
            _breathe = null;
            return null;
        }
        if (_breathe == null) {
            if (player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) return null;
            BlockPos at = player.blockPosition();
            Debug.logInternal("to air: the head is out at " + at.toShortString() + ", breathes first (drown_breathe)");
            _breathe = new adris.altoclef.tasks.movement.SwimToAirTask(at);
            _breatheSince = now;
        }
        return _breathe;
    }

    // over: on land, full enough, hit by something, or a clock that went on too long or back
    static boolean breathed(boolean inWater, int air, boolean hurt, long ticks) {
        return !inWater || air >= BREATHED || hurt || ticks > BREATHE_MAX || ticks < 0;
    }

    static boolean drownEscapeKeepOn() {
        return adris.altoclef.util.helpers.Tuning.get("drown_escape_keep", 0) > 0;
    }

    // ---- (Tuning drown_lid, a fix of 22 Nov 2026, on) the escape under a lid, look 223 (heel-202-mc3 r4): the walk to air shut
    // its cells out while the first path was still being searched, the lid break ran afloat with the jump held, and a bite cut
    // the break and began it again; the buddy drowned under one diorite
    static boolean drownLidOn() {
        return adris.altoclef.util.helpers.Tuning.get("drown_lid", 0) > 0;
    }

    // in water and low on air: what the escapes go by. a bite then only takes the hands from the escape (FoodChain)
    static boolean drowningLow(net.minecraft.world.entity.player.Player player) {
        return player.isInWater() && player.getAirSupply() < LOW_AIR;
    }

    // the jump is let go for the lid break only with the floor right under the feet: deeper water would sink the buddy away
    // from the lid
    static boolean lidStands(boolean on, boolean lidBreaking, boolean floorUnder) {
        return on && lidBreaking && floorUnder;
    }

    // the walk to air's stuck clock waits while no path runs yet, for TO_AIR_CALC ticks from the pick at most
    static boolean toAirClockWaits(boolean on, boolean pathing, long sincePick) {
        return on && !pathing && sincePick <= TO_AIR_CALC;
    }

    // ---- (Tuning drown_ore_ban, a fix of 22 Nov 2026, on) the walk to air got the buddy out, the air came back, and the task
    // walked straight back into the same flooded cells for the same copper ore, which takes 28 s to break afloat: the second
    // escape failed and the buddy drowned (look 223, heel-202-mc3 r4). the block being broken when the escape begins, and the
    // same kind within two of it, are out of the picks two minutes
    private boolean _drowningWas;

    static boolean drownOreBanOn() {
        return adris.altoclef.util.helpers.Tuning.get("drown_ore_ban", 0) > 0;
    }

    // the first tick low on air in water, with a block being broken
    static boolean drownBanNow(boolean on, boolean breaking, boolean drowningWas, boolean drowning) {
        return on && breaking && drowning && !drowningWas;
    }

    private void drownedAtBan(AltoClef mod) {
        BlockPos at = mod.getControllerExtras().getBreakingBlockPos();
        if (at == null) return;
        var level = mod.getWorld();
        net.minecraft.world.level.block.Block kind = level.getBlockState(at).getBlock();
        if (kind == Blocks.AIR || kind == Blocks.WATER) return;
        Dimension dim = WorldHelper.getCurrentDimension();
        java.util.Set<adris.altoclef.trackers.Bans.Key> keys = new java.util.LinkedHashSet<>();
        keys.add(adris.altoclef.trackers.Bans.Key.block(dim, at.getX(), at.getY(), at.getZ()));
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 2, 2))) {
            if (level.getBlockState(p).getBlock() == kind) keys.add(adris.altoclef.trackers.Bans.Key.block(dim, p.getX(), p.getY(), p.getZ()));
        }
        // (a fault fix of 21 Dec 2026) the block the pursuit is after goes too, with its kind within two: the block being broken may be
        // only the path's way to it (dirt over sand under water, realfort-nooit2 run 56)
        BlockPos target = adris.altoclef.tasks.resources.MineAndCollectTask.targetNow(WorldHelper.getTicks());
        if (target != null && banTargetToo(true, target.equals(at), target.distToCenterSqr(mod.getPlayer().position()))) {
            net.minecraft.world.level.block.Block want = level.getBlockState(target).getBlock();
            if (want != Blocks.AIR && want != Blocks.WATER) {
                for (BlockPos p : BlockPos.betweenClosed(target.offset(-2, -2, -2), target.offset(2, 2, 2))) {
                    if (level.getBlockState(p).getBlock() == want) keys.add(adris.altoclef.trackers.Bans.Key.block(dim, p.getX(), p.getY(), p.getZ()));
                }
                keys.add(adris.altoclef.trackers.Bans.Key.block(dim, target.getX(), target.getY(), target.getZ()));
            }
        }
        adris.altoclef.trackers.BanPolicy.drownedAt(mod.getBans(), keys, at.getX(), at.getY(), at.getZ());
    }

    // the pursuit's own target is left with the block being broken when it is another block, near (six blocks) the feet
    static boolean banTargetToo(boolean target, boolean sameAsBreaking, double distSqFromFeet) {
        return target && !sameAsBreaking && distSqFromFeet <= 36;
    }

    // a cell to stand in with the head in air: nothing solid in it or over it, no fluid at the head, no lava
    private static boolean airCell(net.minecraft.world.level.Level level, BlockPos c) {
        var at = level.getBlockState(c);
        var head = level.getBlockState(c.above());
        return at.getCollisionShape(level, c).isEmpty() && head.getFluidState().isEmpty()
                && head.getCollisionShape(level, c.above()).isEmpty() && !at.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
    }

    // a boat over the column from the feet's height up to this cell's head
    private static boolean underLid(java.util.List<net.minecraft.world.phys.AABB> lids, BlockPos cell, int fromY) {
        if (lids.isEmpty()) return false;
        var column = new net.minecraft.world.phys.AABB(cell.getX(), Math.min(fromY, cell.getY()), cell.getZ(), cell.getX() + 1, cell.getY() + 2, cell.getZ() + 1);
        for (var lid : lids) if (lid.intersects(column)) return true;
        return false;
    }

    // (Tuning drown_open_column, a fix of 20 Nov 2026, on) an air cell over the feet counts only with nothing solid in the column
    // under it down to the feet's height, the way a swimmer comes up: the cells on top of sea or river ice passed, baritone never
    // breaks ice ('up ice=avoid'), every pick had no path and was banned in turn (14 and 9 of them), the break of the block
    // overhead never ran, and the buddy drowned with the head against the ice and open water 2 blocks off (heel-81 r3,
    // heel-78-mc3 r2)
    static boolean drownOpenColumnOn() {
        return adris.altoclef.util.helpers.Tuning.get("drown_open_column", 0) > 0;
    }

    private static boolean openColumn(net.minecraft.world.level.Level level, BlockPos cell, int fromY) {
        for (int y = cell.getY() - 1; y >= fromY; y--) {
            BlockPos p = new BlockPos(cell.getX(), y, cell.getZ());
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return false;
        }
        return true;
    }

    // falling water in the column under this cell, down to the feet's height: a waterfall pushes a swimmer down
    private static boolean fallingWaterUnder(net.minecraft.world.level.Level level, BlockPos cell, int fromY) {
        for (int y = cell.getY() - 1; y >= fromY; y--) {
            var fluid = level.getFluidState(new BlockPos(cell.getX(), y, cell.getZ()));
            if (fluid.is(net.minecraft.tags.FluidTags.WATER) && !fluid.isSource()
                    && fluid.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING)) return true;
        }
        return false;
    }

    // in water, low on air, and a solid block one or two cells over the feet: that block to break
    private Task blockOverhead(AltoClef mod) {
        var player = mod.getPlayer();
        if (!player.isInWater() || player.getAirSupply() >= LOW_AIR) {
            _upThrough = null;
            return null;
        }
        if (adris.altoclef.util.helpers.HangingWater.stand(player) != null) {
            _upThrough = null;
            return null;
        }
        BlockPos feet = player.blockPosition();
        for (int dy = 1; dy <= 2; dy++) {
            BlockPos c = feet.above(dy);
            var state = mod.getWorld().getBlockState(c);
            if (!state.getFluidState().isEmpty()) continue;
            if (state.getCollisionShape(mod.getWorld(), c).isEmpty()) return null;
            if (state.getBlock() == Blocks.BEDROCK) return null;
            if (!(_upThrough instanceof DestroyBlockTask d) || !d.equals(new DestroyBlockTask(c))) {
                _upThrough = new DestroyBlockTask(c);
            }
            return _upThrough;
        }
        return null;
    }

    private void handleDrowning(AltoClef mod, boolean lidWas) {
        // Swim
        boolean avoidedDrowning = false;
        if (Baritone.settings().altoAvoidDrowning.value) {
            // (the buddy's fork: with little air left a path does not hold it back. it stood still at y 31 in a cave's water
            // while baritone worked out a path, forty game seconds, and drowned in its armour, the practice runner, 2 Nov 2026,
            // attempt 65)
            boolean lowAir = mod.getPlayer().getAirSupply() < LOW_AIR;
            // (Tuning drown_lid, a fix of 22 Nov 2026, on) breaking the lid with the floor right under the feet: the jump is let
            // go so the feet stand on the floor. held, it kept the buddy afloat against the lid and a block breaks five times
            // slower off the ground than on it (25 times slower than dry, not 5): 12 s on one diorite overhead with a stone
            // pickaxe and the buddy drowned under it (look 223, heel-202-mc3 r4)
            BlockPos under = mod.getPlayer().blockPosition().below();
            boolean floor = !mod.getWorld().getBlockState(under).getCollisionShape(mod.getWorld(), under).isEmpty();
            boolean lidStand = lidStands(drownLidOn(), lidWas, floor);
            if ((!mod.getClientBaritone().getPathingBehavior().isPathing() || lowAir) && !lidStand
                    && adris.altoclef.util.helpers.HangingWater.stand(mod.getPlayer()) == null
                    // (drown_air_way) that swim holds its own height
                    && _airWay == null
                    // (drown_low_door) the swim to a low doorway holds its own height
                    && !(_toAir instanceof adris.altoclef.tasks.movement.SwimToAirTask s
                    && adris.altoclef.util.helpers.LowDoor.toward(mod.getPlayer(), s.cell()) != null)) {
                if (mod.getPlayer().isInWater() && mod.getPlayer().getAirSupply() < mod.getPlayer().getMaxAirSupply()) {
                    // Swim up!
                    mod.getInputControls().hold(Input.JUMP);
                    //mod.getClientBaritone().getInputOverrideHandler().setInputForceState(Input.JUMP, true);
                    avoidedDrowning = true;
                    _wasAvoidingDrowning = true;
                }
            }
        }
        // Stop swimming up if we just swam.
        if (_wasAvoidingDrowning && !avoidedDrowning) {
            _wasAvoidingDrowning = false;
            mod.getInputControls().release(Input.JUMP);
            //mod.getClientBaritone().getInputOverrideHandler().setInputForceState(Input.JUMP, false);
        }
    }

    private void trackArrival(AltoClef mod) {
        Dimension dim = WorldHelper.getCurrentDimension();
        if (mod.getWorld() != _arrivalWorld || dim != _arrivalDim) {
            _arrivalWorld = mod.getWorld();
            _arrivalDim = dim;
            _sinceArrival = 0;
            _arrivalLogged = false;
            _stepBackLatched = false;
            _stepBackGaveUp = false;
            // a fresh arrival gets a fresh five seconds in a portal, the old clock was for the other side
            _portalStuckTimer.reset();
        } else if (_sinceArrival < Integer.MAX_VALUE) {
            _sinceArrival++;
        }
    }

    private Task portalStepBack(AltoClef mod, boolean inLava) {
        if (_arrivalDim != Dimension.NETHER || _stepBackGaveUp) {
            return null;
        }
        java.util.function.Predicate<BlockPos> isPortal = p -> mod.getWorld().getBlockState(p).is(Blocks.NETHER_PORTAL);
        BlockPos portal = _stepBackLatched && _stepBackPortal != null && isPortal.test(_stepBackPortal) ? _stepBackPortal
                : ArrivalRules.nearestPortal(mod.getPlayer().blockPosition(), isPortal);
        int since = _stepBackLatched ? _sinceStepBack : -1;
        if (!ArrivalRules.stepBack(true, _sinceArrival, inLava, since, portal != null)) {
            _stepBackLatched = false;
            return null;
        }
        if (!_stepBackLatched) {
            long now = System.currentTimeMillis();
            if (ArrivalRules.loopCapped(_lastStepBackPortal, _stepBackCount, portal)) {
                return null;
            }
            Debug.logInternal("arrival: lava next to the portal, stepping back in at " + portal.toShortString()
                    + (now - _lastStepBackMs < ArrivalRules.REPEAT_MS ? " (again, the last one was " + (now - _lastStepBackMs) / 1000 + " s ago)" : ""));
            _stepBackCount = _lastStepBackPortal != null && _lastStepBackPortal.distSqr(portal) <= ArrivalRules.SAME_PORTAL_RADIUS * ArrivalRules.SAME_PORTAL_RADIUS
                    ? _stepBackCount + 1 : 1;
            _lastStepBackPortal = portal;
            _lastStepBackMs = now;
            _sinceStepBack = 0;
            _stepBackInside = false;
        } else {
            _sinceStepBack++;
        }
        _stepBackInside |= WorldHelper.isStandingInPortal(mod);
        if (ArrivalRules.gaveUp(_sinceStepBack, _stepBackInside)) {
            // lava or a wall in the way: the lava escape knows more than a straight walk does
            Debug.logInternal("arrival: step back never reached the portal, handing it to the lava escape");
            _stepBackGaveUp = true;
            _stepBackLatched = false;
            return null;
        }
        _stepBackLatched = true;
        _stepBackPortal = portal;
        return new StepIntoPortalTask(portal);
    }

    // true while the ground around us has not arrived, once per arrival it also writes down what the box around us holds
    private boolean arrivalHold(AltoClef mod) {
        if (_arrivalLogged) {
            return false;
        }
        BlockPos at = mod.getPlayer().blockPosition();
        int r = ArrivalRules.LOOK_RADIUS;
        boolean loaded = true;
        for (int dx = -r; dx <= r && loaded; dx += 2 * r) {
            for (int dz = -r; dz <= r && loaded; dz += 2 * r) {
                loaded = mod.getWorld().getChunkSource().hasChunk((at.getX() + dx) >> 4, (at.getZ() + dz) >> 4);
            }
        }
        if (ArrivalRules.hold(_sinceArrival, loaded)) {
            return true;
        }
        _arrivalLogged = true;
        if (_arrivalDim == Dimension.NETHER) {
            int lava = 0;
            int portal = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -1, -r), at.offset(r, 1, r))) {
                Block b = mod.getWorld().getBlockState(p).getBlock();
                if (b == Blocks.LAVA) lava++;
                else if (b == Blocks.NETHER_PORTAL) portal++;
            }
            Debug.logInternal("arrival: nether at " + at.toShortString() + ", 5x3x5 has lava " + lava + " portal " + portal
                    + arrivalState(mod) + ", build blocks " + StorageHelper.getBuildingMaterialCount(mod)
                    + (loaded ? "" : " (chunks never all showed up)"));
        } else if (_arrivalDim == Dimension.END) {
            Debug.logInternal("arrival: end at " + at.toShortString() + arrivalState(mod) + ", build blocks " + StorageHelper.getBuildingMaterialCount(mod)
                    + (loaded ? "" : " (chunks never all showed up)"));
        }
        return false;
    }

    // (lava_dig_keep_tool) the lava escape holds the wheel this tick: MobDefenseChain keeps its hands off while its path mines
    public boolean escaping(AltoClef mod) {
        return _mainTask instanceof EscapeFromLavaTask && isCurrentlyRunning(mod);
    }

    static boolean holdEscape(boolean clearOfLava, long ticksSinceLava) {
        return !clearOfLava && ticksSinceLava >= 0 && ticksSinceLava < ESCAPE_HOLD_TICKS;
    }

    // what we walked in with: water at the feet, something in the hand, keys still down from the other side. log only
    private static String arrivalState(AltoClef mod) {
        BlockPos feet = mod.getPlayer().blockPosition();
        BlockPos eyes = BlockPos.containing(mod.getPlayer().getEyePosition());
        StringBuilder keys = new StringBuilder();
        StringBuilder forced = new StringBuilder();
        for (Input input : new Input[]{Input.MOVE_FORWARD, Input.MOVE_BACK, Input.MOVE_LEFT, Input.MOVE_RIGHT, Input.SPRINT, Input.JUMP, Input.SNEAK}) {
            if (mod.getInputControls().isHeldDown(input)) {
                keys.append(keys.isEmpty() ? "" : " ").append(input.name().toLowerCase());
            }
            if (mod.getClientBaritone().getInputOverrideHandler().isInputForcedDown(input)) {
                forced.append(forced.isEmpty() ? "" : " ").append(input.name().toLowerCase());
            }
        }
        return ", fluid feet " + fluidName(mod.getWorld().getFluidState(feet)) + " eyes " + fluidName(mod.getWorld().getFluidState(eyes))
                + ", holding " + ItemHelper.stripItemName(mod.getPlayer().getMainHandItem().getItem())
                + ", keys [" + keys + "] baritone [" + forced + "]";
    }

    private static String fluidName(FluidState fluid) {
        if (fluid.isEmpty()) return "none";
        return fluid.is(FluidTags.WATER) ? "water" : fluid.is(FluidTags.LAVA) ? "lava" : "other";
    }

    private boolean isInLavaOhShit(AltoClef mod) {
        // (the buddy's fork: under the potion too once it is about to end, FireRes.endingSoon, or with the eyes under the lava.
        // knocked off a bridge into a lava column under the potion, the walk to the spawner tunnelled sideways from inside it
        // for three and a half minutes, each hole filling with lava, sinking from y 59 to 20, and the escape began only as the
        // potion ran out: dead in four seconds, realfort-ab-fpreach-1 run 8)
        if (mod.getPlayer().isInLava() && (!adris.altoclef.util.helpers.FireRes.has(mod.getPlayer())
                || adris.altoclef.util.helpers.FireRes.endingSoon(mod.getPlayer())
                || mod.getPlayer().isEyeInFluid(net.minecraft.tags.FluidTags.LAVA))) {
            _wasInLavaTimer.reset();
            return true;
        }
        return mod.getPlayer().isOnFire() && !_wasInLavaTimer.elapsed();
    }

    // no task and no wheel: a task at the top of the pile stops the path and the fight while it waits on a click that a
    // raised shield can hold off forever, and the fire keeps biting the whole time. one fire a tick, and only the one the
    // crosshair is on, broken by the face the look came in by (the face toward the eye): a dig on a block the look never
    // reached, by a face the eye can't see, or several digs in one tick is what the anti-cheat's break checks flag.
    // standing still we turn to the nearest one; a walking path keeps the head (movement goes where the yaw points), and
    // the escape or the dunk gets us out of the fire instead
    private void breakFireWeTouch(AltoClef mod) {
        // (fire_loop_near) in the hold against a loop a fire beside the body counts too, burning or not: a brush past sets nobody alight
        boolean beside = _firePunch != null && FireDanger.loopNearOn();
        if (!mod.getPlayer().isOnFire() && !beside || adris.altoclef.util.helpers.FireRes.has(mod.getPlayer())) return;
        MultiPlayerGameMode controller = mod.getController();
        if (controller == null) return;
        List<BlockPos> fires = loopFires(mod, beside);
        if (fires.isEmpty()) return;
        HitResult hit = mod.getClientBaritone().getPlayerContext().objectMouseOver();
        if (hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && fires.contains(b.getBlockPos())) {
            // startDestroyBlock aborts the old dig to the server but leaves isDestroying up on our side, so stop it properly.
            // a dig that loses its progress starts again, it is a cheap price for not being on fire
            controller.stopDestroyBlock();
            controller.startDestroyBlock(b.getBlockPos(), b.getDirection());
            // (the buddy's fork, upstream bug, PR #6: a dig goes to the server with its punch, or Vulcan sees a dig nobody swung)
            baritone.behavior.LegacyCombat.swing(mod.getPlayer(), net.minecraft.world.InteractionHand.MAIN_HAND);
            Debug.logInternal("fire: broke 1 of " + fires.size() + (beside ? " touching or beside" : " touching") + ", using=" + mod.getPlayer().isUsingItem());
            return;
        }
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) return;
        Vec3 eye = mod.getPlayer().getEyePosition();
        fires.sort(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(eye)));
        for (BlockPos fire : fires) {
            Optional<Rotation> reach = LookHelper.getReach(fire);
            if (reach.isPresent()) {
                mod.getClientBaritone().getLookBehavior().updateTarget(reach.get(), true);
                return;
            }
        }
    }

    // the step out of the fire (FireDanger): one at a time, FIRE_STEP_TICKS at most, the next FIRE_STEP_AGAIN after the last
    private Task fireStep(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        ClientLevel world = mod.getWorld();
        long now = world.getGameTime();
        // (fire_step_reset) since the last call another level, a body since dead, or a clock gone back: the step or hold under
        // way and the waits before the next (in the old clock) are dropped
        if (FireDanger.stepResetOn() && _fireLevel != null && FireDanger.stepStale(_fireLevel, _firePlayer, _fireSeenAt, world, player, now)) {
            if (_fireStep != null || _firePunch != null) {
                Debug.logInternal("fire: " + (_fireStep != null ? "step" : "punch hold") + " dropped, begun "
                        + (world != _fireLevel ? "in another level" : player != _firePlayer ? "by a body since dead" : "before the clock went back")
                        + " (fire_step_reset)");
            }
            _fireStep = null;
            _firePunch = null;
            _fireStepNextAt = Long.MIN_VALUE;
            _firePunchNextAt = Long.MIN_VALUE;
            _fireLoop.clear();
        }
        _fireLevel = world;
        _firePlayer = player;
        _fireSeenAt = now;
        // (zp_pack_run_wheel) the run from an angry pack leads out of the fire too
        if (mod.getMobDefenseChain() != null && mod.getMobDefenseChain().packRun(mod)) {
            if (_fireStep != null || _firePunch != null) Debug.logInternal("fire: the step gives way to the run from the piglin pack (zp_pack_run_wheel)");
            _fireStep = null;
            _firePunch = null;
            return null;
        }
        if (_fireStep != null) {
            boolean done = _fireStep.stopped() || _fireStep.isFinished(mod);
            if (!done && now < _fireStepUntil && FireDanger.on()) return _fireStep;
            Debug.logInternal("fire: step over after " + (now - _fireStepSince) / 20.0 + " s ("
                    + (done ? (DangerForceChain.inFire(world, player) ? "there, still in fire" : "out of the fire") : "the step taking too long") + ")");
            _fireStep = null;
            _fireStepNextAt = now + FIRE_STEP_AGAIN;
        }
        // (fire_loop_punch) the hold under way: standing still while breakFireWeTouch turns to the fire and punches it out
        if (_firePunch != null) {
            boolean touching = !loopFires(mod, FireDanger.loopNearOn()).isEmpty();
            if (touching && now < _firePunchUntil && FireDanger.on() && !adris.altoclef.util.helpers.FireRes.has(player)) return _firePunch;
            Debug.logInternal("fire: punch hold over after " + (now - _firePunchSince) / 20.0 + " s ("
                    + (touching ? "the time up, still in fire" : "no fire touching") + ")");
            _firePunch = null;
            if (!touching) _fireLoop.clear();
        }
        if (now < _fireStepNextAt || !FireDanger.on()) return null;
        boolean body = DangerForceChain.inFire(world, player);
        DamageSource source = player.hurtTime > 0 ? player.getLastDamageSource() : null;
        String type = source == null ? null : source.typeHolder().unwrapKey().map(k -> k.identifier().getPath()).orElse(null);
        boolean hit = FireDanger.stepHit(type, FireDanger.stepNoBurnOn());
        if (!FireDanger.stepOut(true, adris.altoclef.util.helpers.FireRes.has(player), player.isInLava(), body, hit, hit && fireNear(world, player))) {
            return null;
        }
        // (only for a fire block in or beside the body: burning from a blaze's fireball, "on_fire", leaves no cell to keep out,
        // and it marked cells in every blaze fight)
        if (adris.altoclef.util.helpers.Tuning.get("fire_avoid_cells", 0) > 0 && (body || "in_fire".equals(type))) burnt(mod, player);
        // (fire_loop_punch) the third step out from the same cell in a minute: the path keeps walking back into this fire, so stand
        // and punch it out (only a fire block the buddy's box touches, which the client sees)
        int bx = player.getBlockX(), by = player.getBlockY(), bz = player.getBlockZ();
        if (FireDanger.loopPunchOn() && now >= _firePunchNextAt && _fireLoop.repeat(now, bx, by, bz)
                && !loopFires(mod, FireDanger.loopNearOn()).isEmpty()) {
            _firePunch = new IdleTask();
            _firePunchSince = now;
            _firePunchUntil = now + FireDanger.PUNCH_TICKS;
            _firePunchNextAt = now + FireDanger.PUNCH_AGAIN;
            Debug.logInternal("fire: in fire at " + bx + " " + by + " " + bz + " after " + _fireLoop.near(now, bx, by, bz)
                    + " step outs from there in " + FireDanger.LOOP_TICKS / 20 + " s: stands and punches the fire out (fire_loop_punch)");
            return _firePunch;
        }
        _fireLoop.note(now, bx, by, bz);
        FireStep.Spot spot = FireStep.find((x, y, z) -> DangerForceChain.fireCell(world, x, y, z), player.getBlockX(), player.getBlockY(), player.getBlockZ());
        if (spot == null) {
            _fireStepNextAt = now + 20;
            Debug.logInternal("fire: " + (body ? "in fire" : "hit by " + type) + ", no cell out of it within " + FireStep.RADIUS + " blocks");
            return null;
        }
        _fireStep = new GetToBlockTask(new BlockPos(spot.x(), spot.y(), spot.z()));
        _fireStepSince = now;
        _fireStepUntil = now + FIRE_STEP_TICKS;
        Debug.logInternal("fire: " + (body ? "in fire" : "hit by " + type) + " at " + player.getHealth() + " hp, steps out to " + spot.x() + " "
                + spot.y() + " " + spot.z() + (spot.byFire() ? ", beside fire" : ""));
        return _fireStep;
    }

    // (fire_loop_punch) the fire blocks in the cells the body box touches; (fire_loop_near) beside: and in those round it at the
    // body's height
    private static List<BlockPos> loopFires(AltoClef mod, boolean beside) {
        return allMatches(WorldHelper.getBlocksTouchingBox(mod, FireDanger.loopBox(mod.getPlayer().getBoundingBox(), beside)),
                pos -> mod.getWorld().getBlockState(pos).getBlock() instanceof BaseFireBlock);
    }

    // (fire_avoid_cells) the body box's cells at the hit kept out of the paths for BURNT_MS; the predicate goes into the running
    // task's behaviour once a cell is new to the list (a task's end drops it with its behaviour; the next new cell adds it again)
    private static void burnt(AltoClef mod, LocalPlayer player) {
        long now = System.currentTimeMillis();
        _burnt.values().removeIf(until -> until <= now);
        net.minecraft.world.phys.AABB box = player.getBoundingBox();
        boolean added = false;
        for (int x = (int) Math.floor(box.minX); x <= (int) Math.floor(box.maxX); x++) {
            for (int y = (int) Math.floor(box.minY); y <= (int) Math.floor(box.maxY - 1e-3); y++) {
                for (int z = (int) Math.floor(box.minZ); z <= (int) Math.floor(box.maxZ); z++) {
                    added |= _burnt.put(new BlockPos(x, y, z), now + BURNT_MS) == null;
                }
            }
        }
        if (added) {
            mod.getBehaviour().avoidWalkingThrough(BURNT);
            Debug.logInternal("fire: " + _burnt.size() + " cells kept out of the paths for " + BURNT_MS / 1000 + " s (fire_avoid_cells)");
        }
    }

    // fire or lava in a cell beside the body (its box and one block round it)
    private static boolean fireNear(ClientLevel world, LocalPlayer player) {
        net.minecraft.world.phys.AABB box = player.getBoundingBox().inflate(1);
        for (int x = (int) Math.floor(box.minX); x <= (int) Math.floor(box.maxX); x++) {
            for (int y = (int) Math.floor(box.minY); y <= (int) Math.floor(box.maxY); y++) {
                for (int z = (int) Math.floor(box.minZ); z <= (int) Math.floor(box.maxZ); z++) {
                    BlockState state = world.getBlockState(new BlockPos(x, y, z));
                    if (state.getBlock() instanceof BaseFireBlock || state.getFluidState().is(FluidTags.LAVA)) return true;
                }
            }
        }
        return false;
    }

    // scanRegion may hand back the same mutable pos every step, so the hits are copied
    static List<BlockPos> allMatches(Iterable<BlockPos> positions, java.util.function.Predicate<BlockPos> test) {
        List<BlockPos> hits = new ArrayList<>();
        for (BlockPos pos : positions) {
            if (test.test(pos)) hits.add(pos.immutable());
        }
        return hits;
    }

    private boolean isStuckInNetherPortal(AltoClef mod) {
        if (!WorldHelper.isInNetherPortal(mod) || _stepBackLatched) return false;
        // nothing running means nobody asked us to be anywhere, so a player standing in a portal gets left alone
        Task userTask = mod.getUserTaskChain().getCurrentTask();
        return userTask != null && !userTask.thisOrChildSatisfies(task -> task instanceof EnterNetherPortalTask);
    }

    @Override
    public String getName() {
        return "Misc World Survival Chain";
    }

    @Override
    public String getHudName() {
        return "Staying safe";
    }

    @Override
    public boolean isActive() {
        // Always check for survival.
        return true;
    }

    @Override
    protected void onStop(AltoClef mod) {
        letGoOfMagmaSneak();
        super.onStop(mod);
    }
}
