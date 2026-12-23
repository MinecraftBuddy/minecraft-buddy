package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.entity.KillEntitiesTask;
import adris.altoclef.tasks.entity.AbstractDoToEntityTask;
import adris.altoclef.tasks.entity.KillEntityTask;
import adris.altoclef.tasks.movement.RunAwayFromPositionTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasks.speedrun.gamer.tasks.LavaSpot;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.ui.HudText;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.time.TimerGame;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.item.Items;

public class KillEndermanTask extends ResourceTask {

    private final int _count;

    private final TimerGame _lookDelay = new TimerGame(0.2);

    // (Tuning pearl_order_lava_leave, a fix of 13 Dec 2026, on) PearlHuntTask's lava spot for the plain pearl order: after 20 s of
    // the last minute standing by lava for a foe (AbstractDoToEntityTask's lava hold), walk LEAVE_BLOCKS off that spot once and skip
    // endermen within LavaSpot.RADIUS of it for its lifetime. a pearl order held the buddy 13 minutes at a lava pool in a cave:
    // eleven endermen banned 'lava by it' in turn, each new one with fresh patience, the shore walk and the wander flipping once a
    // second (realfort-schild-proef r6, 13 Dec 2026)
    static final double LEAVE_BLOCKS = 32;
    static final long LEAVE_TICKS = 300;
    private final LavaSpot _lavaSpot = new LavaSpot();
    private RunAwayFromPositionTask _leaveSpot;
    private long _leaveUntil = Long.MIN_VALUE;

    static boolean lavaLeaveOn() {
        return adris.altoclef.util.helpers.Tuning.get("pearl_order_lava_leave", 0) > 0;
    }

    public KillEndermanTask(int count) {
        super(new ItemTarget(Items.ENDER_PEARL, count));
        _count = count;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {

    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        boolean leave = lavaLeaveOn();
        long now = mod.getWorld().getGameTime();
        if (leave) {
            var me = mod.getPlayer();
            if (LavaSpot.trigger(false, AbstractDoToEntityTask.lavaHoldTicks(me.tickCount))) {
                AbstractDoToEntityTask.clearLavaHolds();
                if (_lavaSpot.arm(me.getX(), me.getY(), me.getZ(), now)) {
                    _leaveSpot = new RunAwayFromPositionTask(LEAVE_BLOCKS, me.blockPosition());
                    _leaveUntil = now + LEAVE_TICKS;
                    Debug.logInternal("pearl order: 20 s of the last minute by lava for a foe, leaving the spot at " + me.blockPosition().toShortString()
                            + ", endermen within " + (int) LavaSpot.RADIUS + " of it skipped for 3 minutes (pearl_order_lava_leave)");
                }
            }
            if (_leaveSpot != null) {
                if (now < _leaveUntil && !_leaveSpot.isFinished(mod)) {
                    setDebugState("Leaving the lava");
                    return _leaveSpot;
                }
                _leaveSpot = null;
            }
        }
        // (pearl_order_lava_leave) an enderman inside the lava spot is not there for this order while the spot lasts
        // (the game time read in the test: an equal KillEntitiesTask is kept, and with it the first predicate)
        // (warden_spot) nor is one under the ground near where a warden was seen
        // (sea_roof_skip) nor is one in a cave under the sea, from up here
        boolean pick = leave || adris.altoclef.util.helpers.WardenSpot.on() || adris.altoclef.util.helpers.SeaRoof.on();
        Predicate<Entity> fair = e -> (!leave || !_lavaSpot.covers(e.getX(), e.getY(), e.getZ(), e.level().getGameTime()))
                && !adris.altoclef.util.helpers.WardenSpot.refuses(e) && !adris.altoclef.util.helpers.SeaRoof.refuses(mod.getPlayer(), e);
        // Dimension
        if (pick ? mod.getEntityTracker().getClosestEntity(fair, Enderman.class).isEmpty() : !mod.getEntityTracker().entityFound(Enderman.class)) {
            // the target dimension is null unless somebody forced one, and a null dimension is an NPE in the switch
            // of DefaultGoToDimensionTask. nothing forced = hunt right here, like KillAndLootTask does
            if (isInWrongDimension(mod)) {
                return getToCorrectDimensionTask(mod);
            }
            if (leave) setDebugState("Looking for endermen");
            adris.altoclef.util.helpers.WardenSpot.wander("enderman", now);
            return new TimeoutWanderTask();
        }

        // Kill the angry one
        Optional<Entity> enderman = pick ? mod.getEntityTracker().getClosestEntity(fair, Enderman.class) : mod.getEntityTracker().getClosestEntity(Enderman.class);
        if (enderman.isPresent()) {
            Enderman endermanEntity = (Enderman) enderman.get();
            final int TOO_FAR_AWAY = 256;
            if (endermanEntity.isCreepy() && endermanEntity.position().closerThan(mod.getPlayer().position(), TOO_FAR_AWAY)) {
                if (leave) setDebugState("Killing an angry enderman");
                return new KillEntityTask(endermanEntity);
            }
        }
        // Attack the closest one
        if (pick) {
            setDebugState("Hunting the closest enderman");
            return new KillEntitiesTask(fair, Enderman.class);
        }
        return new KillEntitiesTask(Enderman.class);
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof KillEndermanTask task) {
            return task._count == _count;
        }
        return false;
    }

    @Override
    protected String toHudString() {
        return "Hunting Endermen for " + HudText.count(_count, "Ender Pearl");
    }

    @Override
    protected String toDebugStringName() {
        return "Hunting enderman for " + _count + " pearls.";
    }
}