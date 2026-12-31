package adris.altoclef.chains;

import adris.altoclef.AltoClef;
import adris.altoclef.AltoSettings;
import adris.altoclef.Debug;
import adris.altoclef.control.KillAura;
import adris.altoclef.tasks.movement.CreeperStepTask;
import adris.altoclef.tasks.movement.HealUpTask;
import adris.altoclef.tasks.movement.IdleTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.util.baritone.CachedProjectile;
import adris.altoclef.util.helpers.BiteRules;
import adris.altoclef.util.helpers.CombatCommit;
import adris.altoclef.util.helpers.CombatLog;
import adris.altoclef.util.helpers.CombatRules;
import adris.altoclef.util.helpers.CreeperCap;
import adris.altoclef.util.helpers.CreeperEscape;
import adris.altoclef.util.helpers.CreeperStep;
import adris.altoclef.util.helpers.EntityHelper;
import adris.altoclef.util.helpers.FoeRules;
import adris.altoclef.util.helpers.GameClock;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.NightSleepHook;
import adris.altoclef.util.helpers.ProjectileHelper;
import adris.altoclef.util.helpers.ReachRules;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.slots.Slot;
import baritone.Baritone;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.utils.BetterBlockPos;
import baritone.api.utils.Dimension;
import baritone.api.utils.RayTraceUtils;
import baritone.altoclef.AltoClefSettings;
import baritone.api.utils.input.Input;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.entity.projectile.arrow.SpectralArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownLingeringPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Optional;

import static java.lang.Math.abs;

// the mob defense chain. mobs are scenery until the commitment machine (CombatBrain, CombatCommit) says one really needs
// dealing with, in every dimension, and then the chain holds the wheel with a fight or a run until the machine lets go.
// nothing else here takes the wheel for a mob except a creeper within a few blocks, lit or not (CreeperStep, a few steps and
// straight back). fire, falls and the arrow shield were never about the wheel
public class MobDefenseChain extends SingleTaskChain {
    private static final double ARROW_KEEP_DISTANCE_HORIZONTAL = 2;
    private static final double ARROW_KEEP_DISTANCE_VERTICAL = 10;
    private static boolean _shielding = false;
    private final KillAura _killAura = new KillAura();
    // above a fight (65) and the food chain (55), under a run (80, which keeps its own number while it steps), lava and fire
    private static final float CREEPER_STEP_PRIORITY = 70;
    private final CreeperStep _creeperStep = new CreeperStep();
    // a new player or dimension is a new world, creeper ids from the old one mean nothing (same reset as CombatBrain's)
    private LocalPlayer _creeperPlayer;
    private Dimension _creeperDimension;
    // the block over our head (CreeperCap). when the step started, whether it is done with, and the creeper above us in a shaft
    private long _capSince = Long.MIN_VALUE;
    private boolean _capDone;
    // the cell over our head is solid (we put it there, or it always was)
    private boolean _capPlaced;
    private boolean _capAbove;
    // the wall beside us (CreeperCap.besideCell): the cell picked for this step, kept once picked so the block landing in it
    // does not make the wall look done-and-forgotten
    private BlockPos _capBeside;
    // CreeperEscape found nowhere to run, as of this tick's stepCreepers
    private boolean _creeperNoHeading;
    // (cover_dig_keep_tool) the hands-off state last noted in the log, so a dig shows once when it starts and once when it ends
    private boolean _coverDigNoted;
    // (lava_dig_keep_tool) the same for the lava escape's dig
    private boolean _lavaDigNoted;
    // (corner_bite) the last mob, no creeper, that hit us with its own body, and the game tick of that hit
    private int _biterId = -1;
    private long _bitAt = Long.MIN_VALUE / 2;
    // (corner_bite) the biter the hands are on this tick while a creeper is held, null for none; and the one last told in the log
    private Mob _cornerBiter;
    // (wet_run_swing) the mob in reach the hands go to in a run through water, this tick, or null; and the pause for the blow
    private Mob _wetBiter;
    private final adris.altoclef.util.helpers.WetSwing _wetSwing = new adris.altoclef.util.helpers.WetSwing();
    private int _cornerBiteSaid = -1;
    // sneak while clicking, same reason as PlaceStationTask: a chest or a table in the wall opens instead of taking the block
    // game time of the last tick the projectile shield was called for. the food chain asks projectileDodging() and keeps its hands off
    // the use key for it: its swap back to the food and release on the way out is what dropped the shield mid volley
    private long _dodgeTick = Long.MIN_VALUE;
    // ticks until the closest incoming projectile reaches us, as of the last isProjectileClose (for the shield line; whether a
    // bite gives way is _beatsBite, a held shield swaps the food out of the hand, which throws the bite away)
    private double _impactTicks = Double.POSITIVE_INFINITY;
    // a close projectile of the last isProjectileClose was a ghast ball (the escape bridge keeps its shield down for those)
    private boolean _closeFireball;
    // a skeleton lets go when its bow has been drawn this long (RangedBowAttackGoal: getTicksUsingItem() >= 20)
    private static final int BOW_RELEASE_TICKS = 20;
    // the shield goes up for a bow drawn this far: ten ticks left, five of them for the shield to take, the rest for lag
    private static final int DRAW_SHIELD_TICKS = 10;
    // a skeleton's attack radius is 15
    private static final double DRAW_RANGE = 16;
    // ticks until the drawn bow of the last drawingShooter lets go
    private double _drawImpactTicks = Double.POSITIVE_INFINITY;
    // the drawer last logged, so a held draw is one line
    private int _drawLoggedId = -1;
    // (land_trident_limit) the ticks stood on land for raised tridents, and the last of them
    private int _tridentStood = 0;
    private long _tridentStoodAt = Long.MIN_VALUE / 2;
    // what that closest one was and how far, for the shield line
    private Type _impactType;
    private double _impactDist;
    // one close projectile is near enough to be worth dropping a bite for, each by its own clock (BiteRules.shieldMayStart)
    private boolean _beatsBite;
    private boolean _capSneak;
    private final Object _capOwner = new Object();
    // anything that is not a block, for the main hand while the shield is up
    private static final Item[] SHIELD_HAND = {Items.NETHERITE_PICKAXE, Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE,
            Items.WOODEN_PICKAXE, Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.IRON_SWORD, Items.STONE_SWORD, Items.WOODEN_SWORD,
            Items.NETHERITE_AXE, Items.DIAMOND_AXE, Items.IRON_AXE, Items.STONE_AXE, Items.WOODEN_AXE,
            Items.NETHERITE_SHOVEL, Items.DIAMOND_SHOVEL, Items.IRON_SHOVEL, Items.STONE_SHOVEL, Items.WOODEN_SHOVEL};
    private int _capCreeper = -1;

    // everything below is worked out once per game tick by snapshot(), no matter how many things ask
    private long _snapshotTick = Long.MIN_VALUE;
    private CombatRules.Stance _stance = CombatRules.Stance.CALM;
    // the crit timing and the weapon pick want how many melee mobs are on us / around us
    private int _meleeNear;
    private int _meleeAround;

    private final CombatBrain _brain = new CombatBrain();
    private final LavaKnockGuard _lavaGuard = new LavaKnockGuard();

    // ---- for the gamer card: the commitment as it stands, plain field reads, nothing here moves the machine

    // (edge_wait_ban) the kill task let go of the foe the fight may be on
    public void letGo(int id) {
        _brain.commit().letGo(id);
    }

    // (zp_pack_run_wheel) a run from an angry pack is under way that nothing but lava or low health breaks off. the fire step (over this chain) and the
    // fire drink (this chain stands down for it) took the wheel by turns: 83 ticks of run, 0.3 s of it at a sprint, caught from 9.8 blocks
    // (realfort-eerder-proef r14, 27 Dec 2026)
    public boolean packRun(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        return player != null && adris.altoclef.util.helpers.PiglinPack.runKeepsWheel(
                adris.altoclef.util.helpers.Tuning.get(adris.altoclef.util.helpers.PiglinPack.WHEEL, 0) > 0, combatMode() == CombatCommit.Mode.RUN,
                adris.altoclef.util.helpers.PiglinPackWatch.packCount(), player.isInLava(), player.getHealth());
    }

    public CombatCommit.Mode combatMode() {
        return _brain.mode();
    }

    // (Tuning drink_hold_contact) the nearest melee foe of the last snapshot, null for none
    public Mob nearestMeleeFoe() {
        return _brain.nearestMelee();
    }

    // the heal-up hold is on (CombatCommit.recovering), a re-run from it included
    public boolean isRecovering() {
        return _brain.recovering();
    }

    // (Tuning skel_cover) in cover from skeletons in the overworld, with nothing committed: the meal there fills the bar as the
    // heal hold's does (FoodChain.recoverMeal)
    public boolean isCovering() {
        return _brain.covering();
    }

    // the wheel is the hold's stand still right now, not a re-run or a creeper step that came up in the middle of it
    public boolean isHealingUp() {
        return _brain.recovering() && _mainTask instanceof HealUpTask;
    }

    // game time the last combat run ended (far in the past for never)
    public long lastCombatRunEnd() {
        return _brain.lastRunEnd();
    }

    // (the repair after smoke8, risk_camp_back) the most hp (less the burn) a run for the danger meter began at in the last
    // run, -1 when none of it was the meter's
    public float lastCombatRunHp() {
        return _brain.lastRunHp();
    }

    public String combatFightName() {
        return _brain.fightName();
    }

    // the entity id the fight is after, -1 for none (the snapshots, Snapshots)
    public int combatTargetId() {
        return _brain.fightTarget();
    }

    public double combatRunOriginX() {
        return _brain.commit().originX();
    }

    public double combatRunOriginZ() {
        return _brain.commit().originZ();
    }

    public MobDefenseChain(TaskRunner runner) {
        super(runner);
    }

    // squared distance, a lit one counts as five times closer. less is WORSE
    private static double getCreeperSafety(Vec3 pos, Creeper creeper) {
        double distance = creeper.position().distanceToSqr(pos);
        if (creeper.getSwelling(1) <= 0.001f) return distance;
        return distance * 0.2;
    }

    // standing still is the default. a fight raises the shield on the move: no sneak (it is walking at a third of the
    // speed), no pause, and the caller lowers it the moment the arrow is gone.
    // the keys carry our name, same as KillAura's: the two shields come and go in the same tick, and a plain release from
    // one used to lift the other's (5 ticks before a raised shield blocks, all over again)
    private void startShielding(AltoClef mod, boolean standStill) {
        // (boat_shield_no_sneak) the stand's sneak is the key that gets out of a boat
        standStill = adris.altoclef.util.helpers.WaterShield.standsStill(standStill, inBoat(mod.getPlayer()));
        // (the buddy's fork: no shield while a pillbox goes up, see BlazeShelter.building)
        if (adris.altoclef.util.helpers.BlazeShelter.building(mod)) return;
        // (knock_air_steer: no shield while a knock's steer holds the keys, a raised one cuts the steer to a fifth)
        if (adris.altoclef.control.KnockSteer.steering()) return;
        // (the buddy's fork, Tuning rod_snowball: no held use key with a snowball in the main hand, ShieldRaise.handClear)
        if (!adris.altoclef.util.helpers.ShieldRaise.handClear(mod)) return;
        _shielding = true;
        if (standStill) {
            mod.getInputControls().hold(Input.SNEAK, this);
        }
        mod.getInputControls().hold(Input.CLICK_RIGHT, this);
        if (standStill) {
            mod.getClientBaritone().getPathingBehavior().requestPause();
            mod.getExtraBaritoneSettings().setInteractionPaused(true);
        }
        adris.altoclef.util.helpers.ShieldRaise.raise(mod);
        if (!mod.getPlayer().isBlocking()) {
            ItemStack handItem = StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot());
            if (handItem.getItem().components().has(DataComponents.FOOD)) {
                // (the buddy's fork: a player picks another hotbar slot, the food stays where it is. the shift-click of the
                // whole stack into the bag came back by a swap at the next meal, once per raise: food went from the hotbar to the
                // bag and back for nothing, 4 Nov 2026)
                int free = adris.altoclef.control.SlotHandler.nonFoodSlot(mod.getPlayer().getInventory());
                if (free >= 0) {
                    mod.getPlayer().getInventory().setSelectedSlot(free);
                    return;
                }
                List<ItemStack> spaceSlots = mod.getItemStorage().getItemStacksPlayerInventory(false);
                if (!spaceSlots.isEmpty()) {
                    for (ItemStack spaceSlot : spaceSlots) {
                        if (spaceSlot.isEmpty()) {
                            mod.getSlotHandler().clickSlot(PlayerSlot.getEquipSlot(), 0, ContainerInput.QUICK_MOVE);
                            adris.altoclef.Debug.logInternal("slot: swapped " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(handItem.getItem()).getPath() + " out of the hand for the shield");
                            return;
                        }
                    }
                }
                Optional<Slot> garbage = StorageHelper.getGarbageSlot(mod);
                garbage.ifPresent(slot -> mod.getSlotHandler().forceEquipItem(StorageHelper.getItemStackInSlot(slot).getItem()));
            }
        }
    }

    @Override
    public float getPriority(AltoClef mod) {
        return getPriorityInner(mod);
    }

    @Override
    protected void onStop(AltoClef mod) {
        _lavaGuard.release(mod);
        super.onStop(mod);
    }

    private void stopShielding(AltoClef mod) {
        if (_shielding) {
            ItemStack cursor = StorageHelper.getItemStackInCursorSlot();
            if (cursor.getItem().components().has(DataComponents.FOOD)) {
                Optional<Slot> toMoveTo = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(cursor, false).or(() -> StorageHelper.getGarbageSlot(mod));
                if (toMoveTo.isPresent()) {
                    Slot garbageSlot = toMoveTo.get();
                    mod.getSlotHandler().clickSlot(garbageSlot, 0, ContainerInput.PICKUP);
                }
            }
            // (only ours: the aura's shield may be the one up)
            mod.getInputControls().releaseOwnedBy(this);
            mod.getExtraBaritoneSettings().setInteractionPaused(false);
            _shielding = false;
        }
    }

    public float getPriorityInner(AltoClef mod) {
        float priority = computePriority(mod);
        if (priority <= 0) return priority;
        Task held = getCurrentTask();
        if (CombatRules.wheelPriority(priority, held != null, held != null && held.isFinished(mod)) > 0) return priority;
        // every branch that asks for the wheel just installed something to hold it with. if that something is gone or was
        // born finished (a run we are already outside of), the wheel is not ours. (shielding and the force field act without
        // a task, and never needed the wheel to do it)
        if (held != null) onTaskFinish(mod);
        return 0;
    }

    private float computePriority(AltoClef mod) {
        // (small_cube_blow) set again by the aura below, and none on any tick that stands down before it
        _cubeBlowId = -1;
        if (!AltoClef.inGame()) {
            _lavaGuard.reset(mod);
            return Float.NEGATIVE_INFINITY;
        }

        if (!Baritone.settings().altoMobDefense.value) {
            // (nothing moves the machine while we are off, so a hold would read as on until the next respawn, and the night
            // trip asks it)
            _brain.dropHold();
            dropCapSneak(mod);
            _lavaGuard.release(mod);
            return Float.NEGATIVE_INFINITY;
        }

        // before anything can stand down below: the commitment moves once per tick whether or not we get to hold the wheel,
        // otherwise a stretch of eating would be a stretch of the machine not knowing what happened
        snapshot(mod);
        // every tick, not just in the hold: the ghast ball that sent us there is older than the game's 40 tick memory of it
        HealUpTask.noteGhastHit(mod.getPlayer(), mod.getWorld().getGameTime());

        // the fire handling that lived here is gone (WorldSurvivalChain.breakFireWeTouch), this line stays: it ran every tick for
        // ages and other tasks' forced clicks may be counting on it to let go
        mod.getClientBaritone().getInputOverrideHandler().setInputForceState(Input.CLICK_LEFT, false);

        // a commitment does not stand down for a meal. eating is async (the food chain holds the use key and picks the food,
        // it never needed the wheel), so the run walks on at chewing speed and the fight just stops swinging while it
        // chews. handing the wheel to the user task for the bite is a cycle at every crossing of the 8 block line, and the
        // user task walks its own route, often straight back at what we ran from
        // (a creeper step does not stand down for a meal either: the line says we stepped, so we step. nor does the heal-up
        // hold: the meal is half of what it is holding for)
        boolean committed = _brain.mode() != CombatCommit.Mode.NONE || _creeperStep.active() || _brain.recovering() || _brain.covering();
        // (in lava with a fire resistance drink to go down, as for a meal: the shields come down, FoodChain.drinkFirst; with
        // Tuning fire_drink_hold on fire out of the lava too, FireDrink)
        // (Tuning ghast_ball_plan: not for a meal while a ghast's ball comes at us, look 123: eating on open ground, no punch
        // and no shield went out for the balls that took the last hp; the bite gives way to the shield by BiteRules)
        boolean mealWaits = ballPlanOn() && ghastBallComing(mod);
        if ((!committed && mod.getFoodChain().needsToEat() && !mealWaits) || mod.getFoodChain().drinkFirst(mod) || mod.getMLGBucketChain().isFallingOhNo(mod) ||
                !mod.getMLGBucketChain().doneMLG() || mod.getMLGBucketChain().isChorusFruiting()) {
            _killAura.stopShielding(mod);
            stopShielding(mod);
            dropCapSneak(mod);
            _lavaGuard.release(mod);
            return Float.NEGATIVE_INFINITY;
        }

        // up on a pillar with a bed (NightSleep): a zombie at the foot of it is the reason we are up here, not a fight, and a run
        // would walk us off the top. same stand down as a meal, minus the lit creeper (it can still blow the pillar up) and minus
        // low health, which hands the wheel back inside standsDown
        LocalPlayer self = mod.getPlayer();
        var hitBy = self.getLastDamageSource();
        // (the mob swung at us itself, an arrow on the pillar is not "still in reach of the ground")
        if (self.hurtTime > 0 && hitBy != null && hitBy.getEntity() instanceof Mob && hitBy.getDirectEntity() == hitBy.getEntity()) {
            NightSleepHook.noteMeleeHit(mod.getWorld().getGameTime());
        }
        if (!_creeperStep.active() && NightSleepHook.standsDown(self.getHealth(), mod.getWorld().getGameTime())) {
            _killAura.stopShielding(mod);
            stopShielding(mod);
            _lavaGuard.release(mod);
            return Float.NEGATIVE_INFINITY;
        }
        // (the buddy's fork, Tuning brew_box: walled in for the brew, with nothing hostile inside and no fire, the rods task's
        // stamp: the same stand down. nothing outside can reach the buddy, and a run or a fight would break the box open. low
        // health hands the wheel back at once, a mob inside or the box broken within a few ticks, see BrewBoxTask.holds)
        if (!_creeperStep.active() && adris.altoclef.util.helpers.BlazeShelter.brewBoxHolds(mod.getWorld().getGameTime())
                && self.getHealth() >= adris.altoclef.util.helpers.BrewBox.LOW_HP) {
            _killAura.stopShielding(mod);
            stopShielding(mod);
            _lavaGuard.release(mod);
            return Float.NEGATIVE_INFINITY;
        }

        // Force field
        doForceField(mod);
        // a perch: the pillar top reads as a ledge over a drop, but nothing up there can knock us off it, so no leaning toward the foe
        if (_brain.perching()) {
            _lavaGuard.release(mod);
        } else {
            _lavaGuard.tick(mod, _brain);
        }

        return commitPriority(mod);
    }

    // the wheel. mobs are scenery until the commitment says otherwise, so what takes it is whatever the machine is holding,
    // and a creeper close enough to hurt. the old step away fired for any lit creeper within 7 and the bot spent half its
    // life backing off from creepers it could have walked past, this one is 4 and a creeper that close is not walked past. fire, lava and falls were
    // settled before we got here
    private float commitPriority(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        CombatCommit.Mode mode = _brain.mode();
        float hold = _brain.holdPriority();
        Item offhandItem = StorageHelper.getItemStackInSlot(PlayerSlot.OFFHAND_SLOT).getItem();

        // a creeper right next to us, lit or not: a few steps out of the blast, or the shield when boxed in. not a commitment,
        // the machine only hears of one that keeps coming back, and whatever it was holding (a fight, a run) gets the wheel
        // back after the bang
        boolean creeperShield = false;
        float stepPriority = Float.NaN;
        if (_creeperStep.active()) {
            Entity creeper = mod.getWorld().getEntity(_creeperStep.creeperId());
            // a block over our head first, when the creeper is up the shaft with us. it takes the wheel (nothing else may swap
            // the pickaxe back in under the click), and gives up to the shield once its share of the fuse is gone or a click
            // is refused
            boolean capBegins = !_capSneak;
            if ((_capAbove || _capBeside != null) && !_capDone && CreeperCap.mayCap(_creeperStep.cornered(), _shielding)
                    && CreeperCap.inWindow(GameClock.since(_capSince, mod.getWorld().getGameTime())) && placeCap(mod)) {
                if (capBegins) {
                    Debug.logInternal("creeper step: a block " + (_capAbove ? "over the head" : "beside us") + " first, the shield after it");
                }
                setTask(new IdleTask());
                _killAura.stopShielding(mod);
                stopShielding(mod);
                return Math.max(CREEPER_STEP_PRIORITY, hold);
            }
            dropCapSneak(mod);
            // capped: the wheel stays ours and goes nowhere. the step's own task would walk
            // straight through the block we just put up
            // (a wall beside us is no door in the way: with a way out open the step runs, it does not sit behind a block)
            boolean capped = _capPlaced && (_capBeside == null || _creeperNoHeading);
            if (_creeperStep.cornered() && _cornerBiter != null) {
                // (corner_bite) the creeper unlit and low on charge, a mob in reach biting: the aura has the hands and its own
                // shield this tick (doForceField), the hold keeps the feet still. the creeper's shield is back the tick it lights
                stopShielding(mod);
                creeperShield = true;
                setTask(new IdleTask());
                stepPriority = Math.max(CREEPER_STEP_PRIORITY, hold);
            } else if (_creeperStep.cornered()) {
                if (creeper != null) LookHelper.lookAt(mod, creeper.getEyePosition());
                if (StorageHelper.getItemStackInSlot(PlayerSlot.OFFHAND_SLOT).getItem() != Items.SHIELD) {
                    mod.getSlotHandler().forceEquipItemToOffhand(Items.SHIELD);
                } else {
                    // a block in the main hand eats the right click: the placement fails on our own body and vanilla never
                    // tries the off hand after that
                    if (StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot()).getItem() instanceof BlockItem) {
                        mod.getSlotHandler().forceEquipItem(SHIELD_HAND, true);
                    }
                    startShielding(mod, true);
                }
                creeperShield = true;
                // the buddy's fork: the wheel stays ours with the shield up, capped or not. without a cap the step priority was
                // never set, the chain handed the wheel back at 0, and the user task walked and mined on over the use key: the
                // shield never once went up, its durability 336 after every attempt, and a creeper "held, shield up" did 19.3
                // through it (the runner, 2 Nov 2026, attempts 54 to 58)
                setTask(new IdleTask());
                stepPriority = Math.max(CREEPER_STEP_PRIORITY, hold);
            } else if (capped) {
                setTask(new IdleTask());
                mod.getClientBaritone().getPathingBehavior().requestPause();
                stepPriority = Math.max(CREEPER_STEP_PRIORITY, hold);
            } else {
                setTask(new CreeperStepTask(_creeperStep.creeperId()));
                stepPriority = Math.max(CREEPER_STEP_PRIORITY, hold);
            }
        }

        // arrows: a shield that does not take the wheel. a fight walks on with it up, nothing else stops for an arrow, and a
        // run is feet's job. (not mid creeper step either, the arrow shield pauses the path and that is the step gone)
        // the buddy's fork: a drawn bow raises the shield too. an arrow in the air from twelve blocks lands in four ticks, inside
        // the five a raised shield needs, so the arrow shield alone was up for the volley's tail (2 Nov 2026, three skeletons
        // in a cave: eleven arrows in eight seconds, every one past a shield that was down or still rising)
        boolean fighting = mode == CombatCommit.Mode.FIGHT;
        // (skel_cover: not while a block of the cover goes in, the block is the better answer and the shield would take its click;
        // cover_dig_no_shield: nor while its hole is dug, a raised shield breaks no block)
        // (lava_dig_keep_tool: nor while the lava escape's path mines its way out, LavaDig)
        boolean mayShield = !creeperShield && !_creeperStep.active() && Baritone.settings().altoDodgeProjectiles.value && hasShield(mod)
                && !lavaDigging(mod)
                // (run_sprint_swim) nor in the swim to the shore under water
                && !adris.altoclef.util.helpers.RunWet.dashing(mod.getWorld().getGameTime())
                && !adris.altoclef.util.helpers.SkelCover.coverKeepsShieldDown(_brain.coverPlacing(), _brain.coverDigging(),
                adris.altoclef.util.helpers.SkelCover.digNoShieldOn());
        // (never for a ghast's ball, whatever the behaviour's noFireballShield says: the shield takes its damage and none of its
        // blast's knock, which blew it off a platform in the air three times in three in the ghast drill, 3 Nov 2026, and a
        // punch with the shield up is a hit while blocking. punchGhastBall sends it back instead, at no durability)
        // (route jar 2, Tuning ghast_punch_min: a ghast's ball inside the punch's minimum, not punched, gets the shield after all)
        long nowTick = mod.getWorld().getGameTime();
        boolean ballInside = nowTick >= _ballInsideAt && nowTick - _ballInsideAt <= 2;
        // (ghast_ball_plan) a ball punchGhastBall gave the shield this tick: up, whatever the closest-approach test of the
        // projectile list says, and on its own clock for the bite rule
        // (perch_ball_no_stand, 13 Dec 2026) on a narrow stand over the sea no shield for a ghast's ball, punched or not: the
        // shield stands the body still and the blast's push takes it off whatever the shield blocked (PerchBall)
        boolean perch = (_ballShieldAt == nowTick || ballInside) && onPerch(mod);
        boolean ballShield = mayShield && mode != CombatCommit.Mode.RUN && _ballShieldAt == nowTick && !perch;
        boolean arrowClose = mayShield && mode != CombatCommit.Mode.RUN
                && isProjectileClose(mod) && (!_closeFireball || ballInside && !perch);
        Mob drawer = mayShield ? drawingShooter(mod, mode, player) : null;
        double impact = arrowClose ? _impactTicks : Double.POSITIVE_INFINITY;
        if (ballShield) {
            impact = Math.min(impact, _ballShieldTicks);
            arrowClose = true;
        }
        if (drawer != null) impact = Math.min(impact, _drawImpactTicks);
        if (creeperShield) {
            // the creeper's shield is up, leave it be
        } else if ((arrowClose || drawer != null) && !_brain.walkNoArrowShield()
                && BiteRules.shieldMayStart(mod.getFoodChain().biting(), impact, false)
                && !mod.getEntityTracker().entityFound(ThrownSplashPotion.class, ThrownLingeringPotion.class)
                && !player.getCooldowns().isOnCooldown(new ItemStack(offhandItem))
                && (fighting || mod.getClientBaritone().getPathingBehavior().isSafeToCancel())) {
            _dodgeTick = mod.getWorld().getGameTime();
            if (StorageHelper.getItemStackInSlot(PlayerSlot.OFFHAND_SLOT).getItem() != Items.SHIELD) {
                mod.getSlotHandler().forceEquipItemToOffhand(Items.SHIELD);
            } else {
                // (a fight faces its target, which is the drawer when one counts there; otherwise face the bow)
                if (drawer != null && !fighting) LookHelper.lookAt(mod, drawer.getEyePosition());
                // without this nobody can tell whether the shield came up in time or at all
                if (!_shielding) Debug.logInternal(ProjectileHelper.shieldLine(_impactType, _impactTicks, _impactDist));
                if (ballShield) clearHandForBall(mod);
                // (Tuning run_shield_no_pause, a fix of 19 Nov 2026, on) a run's shield never pauses the path: the pause held the
                // run still, the still run kept the drowned's raised trident a reason to shield, and the run stood "stuck 0
                // blocks" for two minutes while two tridents of 7.7 came through (heel-51, read of heel's zombie deaths)
                // (Tuning water_shield_no_pause, a fix of 10 Dec 2026, on) in the water the shield never stands still either: the
                // stand holds sneak, which sinks a swimmer, and pauses the path, so a drowned's raised trident (up for as long as
                // it has a target) held the buddy afloat with the shield up for 45 s, 6 blocks, until the shield broke at 12 hp
                // and three drowned killed it (t1z run 65, 9 Dec 2026)
                boolean stand = !fighting && !(mode == CombatCommit.Mode.RUN && runShieldNoPause());
                boolean wet = waterShieldNoPause() && player.isInWater() || inBoat(player);
                if (!_shielding && stand && wet) Debug.logInternal("combat: shield in the water, no stand (water_shield_no_pause)");
                boolean stands = adris.altoclef.util.helpers.WaterShield.standsStill(stand, wet);
                if (stands && drawer instanceof Drowned) {
                    _tridentStood = adris.altoclef.util.helpers.WaterShield.stood(_tridentStood, nowTick - _tridentStoodAt);
                    _tridentStoodAt = nowTick;
                    if (_tridentStood == adris.altoclef.util.helpers.WaterShield.LAND_STAND_TICKS && landTridentLimit())
                        Debug.logInternal("combat: stood 3 s for a raised trident, the path goes on (land_trident_limit)");
                }
                startShielding(mod, stands);
            }
        } else {
            stopShielding(mod);
        }
        if (!Float.isNaN(stepPriority)) return stepPriority;

        // (with nothing committed this is the heal-up hold's stand still, or nothing)
        Task wheel = _brain.wheelTask(mod);
        if (wheel == null) {
            // nothing committed: whatever we were holding belonged to the commitment that just ended
            if (_mainTask != null) onTaskFinish(mod);
            return 0;
        }
        setTask(wheel);
        return hold;
    }

    private void doForceField(AltoClef mod) {

        snapshot(mod);
        _killAura.tickStart();
        // all feet and no hands on a run, the shield only in a committed melee fight or when boxed in. a committed fight keeps the aura going under the flee
        // line and raises the shield mid move, the machine already decided this is a fight
        // (Tuning creeper_no_heading_block) a creeper step that stands with no heading keeps its hands: a run's aura is all feet,
        // and a zombie hit the buddy 9 times while the step stood on its path (test heel). under the flee line too, as a fight
        boolean standHit = creeperStandHit();
        _cornerBiter = cornerBiter(mod);
        // (Tuning pillbox_hold_melee, a fix of 14 Nov 2026, on: shut in the skeleton cover, the hands stay on what hits in reach with
        // a line, under the flee line too: a melee mob there is no reason to leave, and the swing list keeps to the ones that hit)
        boolean coverHands = _brain.coverHands();
        // (Tuning cover_dig_keep_tool, a fix of 24 Nov 2026, on) while the cover's dig path runs the aura is all feet and no hands,
        // as on a run: its weapon pick and the dig's pickaxe traded the hand every tick, a swap resets the sword's charge and the
        // block's crack alike, so the dig took twice as long under a biting zombie and no swing landed
        boolean coverDig = adris.altoclef.util.helpers.Tuning.get("cover_dig_keep_tool", 1) > 0 && _brain.coverDigging()
                && mod.getClientBaritone().getPathingBehavior().isPathing();
        if (coverDig != _coverDigNoted) {
            _coverDigNoted = coverDig;
            Debug.logInternal("cover dig: " + (coverDig ? "hands off, the pickaxe kept" : "hands back"));
        }
        // (Tuning lava_dig_keep_tool, a fix of 14 Dec 2026, on) the lava escape's path mining its way out: all feet and no hands as
        // in the cover's dig, and no rim shield either (a raised shield breaks nothing): LavaDig
        boolean lavaDig = lavaDigging(mod);
        if (lavaDig != _lavaDigNoted) {
            _lavaDigNoted = lavaDig;
            Debug.logInternal("lava escape dig: " + (lavaDig ? "hands off, the pickaxe kept, no shield" : "hands back"));
        }
        coverDig = coverDig || lavaDig;
        // (Tuning small_cube_blow) a small magma cube about to hit gets the aura's blow, in a run and under the flee line too
        net.minecraft.world.entity.monster.cubemob.MagmaCube cubeBlow = coverDig || standHit ? null : smallCubeBlow(mod);
        _wetBiter = coverDig || standHit || cubeBlow != null || _cornerBiter != null ? null : wetBiter(mod);
        if (cubeBlow != null) {
            // the hands on the cube as in a committed fight (its target first, the flee line the blow's own call), and the path
            // paused for the blow: the aim never takes the head from a walking path (CombatAim)
            _killAura.setPolicy(false, _brain.auraShield(), true, cubeBlow.getId());
            _killAura.setRimGuard(-1);
            mod.getClientBaritone().getPathingBehavior().requestPause();
        } else if (_wetBiter != null) {
            // (wet_run_swing) no shield: it slows the swim and stops the blow
            _killAura.setPolicy(false, false, true, _wetBiter.getId());
            _killAura.setRimGuard(-1);
            mod.getClientBaritone().getPathingBehavior().requestPause();
        } else {
            _killAura.setPolicy((_brain.auraKiting() && !standHit && _cornerBiter == null) || coverDig, _brain.auraShield(),
                    !coverDig && (_brain.auraFighting() || standHit || coverHands || _cornerBiter != null),
                    _cornerBiter != null ? _cornerBiter.getId() : standHit ? -1 : _brain.fightTarget());
            _killAura.setRimGuard(lavaDig ? -1 : _brain.auraRimGuard(), _brain.auraRimGuard() >= 0 && _brain.auraRimGuard() == _brain.landGuard());
        }

        // hit what is on us.
        List<Entity> entities = mod.getEntityTracker().getCloseEntities();
        int fightId = _cornerBiter != null ? _cornerBiter.getId() : _wetBiter != null ? _wetBiter.getId() : _brain.fightTarget();
        boolean fightApplied = false;
        boolean cubeApplied = false;
        try {
            if (!entities.isEmpty()) {
                for (Entity entity : entities) {
                    boolean shouldForce = false;
                    if (mod.getBehaviour().shouldExcludeFromForcefield(entity)) continue;
                    if (entity instanceof Mob) {
                        if (EntityHelper.isGenerallyHostileToPlayer(mod, entity)) {
                            // the aura swings at the fight target and at what is hitting us in contact, nothing else. and at
                            // what a task kept out of mob defense without taking it off the aura (a blaze beside us in
                            // the rod task), that one is the aura's by the task's own say
                            if (LookHelper.seesPlayer(entity, mod.getPlayer(), 10)
                                    && FoeRules.auraMaySwingAt(_brain.swingsAt(entity.getId()) || standHit && inArmReach(mod, entity)
                                            || _cornerBiter != null && entity.getId() == _cornerBiter.getId()
                                            || _wetBiter != null && entity.getId() == _wetBiter.getId(),
                                    mod.getBehaviour().shouldExcludeFromMobDefense(entity))) {
                                shouldForce = true;
                            }
                        }
                    } else if (entity instanceof LargeFireball ball) {
                        // Ghast ball (not inside Tuning ghast_punch_min: a blind swing there bursts it on us, see punchGhastBall)
                        // (nor one the shield takes, ghast_ball_plan: a swing with the shield up is a hit while blocking)
                        shouldForce = !insidePunchMin(mod, ball) && !_ballShield.containsKey(ball.getId());
                    } else if (entity instanceof Player player && mod.getBehaviour().shouldForceFieldPlayers()) {
                        if (!player.equals(mod.getPlayer())) {
                            String name = player.getName().getString();
                            if (!mod.getButler().isUserSpared(name)) {
                                shouldForce = true;
                            }
                        }
                    }
                    if (shouldForce) {
                        applyForceField(entity);
                        if (entity.getId() == fightId) fightApplied = true;
                        if (cubeBlow != null && entity.getId() == cubeBlow.getId()) cubeApplied = true;
                    }
                }
            }
            // the fight target is the aura's for the whole fight. the close list ends at 4 blocks (our own swing knocks it out
            // that far) and the hostile test drops a cube past 3 or an enderman between hits, and every tick it is missing the
            // aura has nothing to shield against: down comes the shield and its 5 tick raise starts over, right as it walks back in.
            // (still only one with a line to us: behind a wall the shield would pause the walk round to it, for nothing)
            if (fightId != -1 && !fightApplied && mod.getWorld().getEntity(fightId) instanceof Mob target && target.isAlive()
                    && !mod.getBehaviour().shouldExcludeFromForcefield(target) && LookHelper.seesPlayer(target, mod.getPlayer(), 10)) {
                applyForceField(target);
            }
            // (small_cube_blow) the cube is the aura's while the blow holds, whatever the swing list says
            if (cubeBlow != null && !cubeApplied) applyForceField(cubeBlow);
            // (cube_land_guard) the cube the shield waits for is still over the close list's four blocks
            if (cubeBlow == null && _brain.landGuard() >= 0 && _brain.landGuard() == _brain.auraRimGuard()
                    && mod.getWorld().getEntity(_brain.landGuard()) instanceof Mob falling && falling.isAlive()) {
                applyForceField(falling);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        // (before the aura: one swing a tick, and the aimed punch is the one that should get it)
        punchGhastBall(mod);
        _killAura.tickEnd(mod);
    }

    private void applyForceField(Entity entity) {
        _killAura.applyAura(entity);
    }

    // (Tuning small_cube_blow, a fix of 29 Nov 2026, on) a magma cube of size 1 or 2 about to hit (CubeReach.aboutToHit), in the
    // aura's reach with a line, gets the aura's blow in a fight, a run, or under the flee line: CubeReach.BLOW_TICKS of the
    // hands at most, then CubeReach.REST_TICKS of the run before the next (CubeReach.Window). a blow, not a chase: nothing
    // walks to the cube, the aura swings only within its reach, through its own rules (onTarget, the charge, one swing a tick).
    // the blow was for size-1 cubes in a committed fight only, and size-2 cubes knocked the buddy off a rim into the lava and
    // hit the swimming buddy there from behind (CubeReach). not in lava without fire resistance (the escape first), nor in lava
    // with nothing committed (the escape gives the wheel only to a fight's or a run's task, tinyCubeBlow), not for a cube
    // the fight is already after, nor while the rim guard's shield is up for a knocker, a perch or a wither gap swings, or a
    // creeper step runs
    private final adris.altoclef.util.helpers.CubeReach.Window _cubeBlowWindow = new adris.altoclef.util.helpers.CubeReach.Window();
    private int _cubeBlowId = -1;
    private int _cubeBlowSaid = -1;

    // the cube the blow is at this tick, -1 for none (WorldSurvivalChain's lava escape gives way to it)
    public int smallCubeBlowId() {
        return _cubeBlowId;
    }

    // (lava_dig_keep_tool) the lava escape holds the wheel and its path's movement mines a block in its way (LavaDig). the path's
    // own state, not isPathing: a raised shield pauses the path, and a paused dig is the one that must get its hands back
    private boolean lavaDigging(AltoClef mod) {
        if (!adris.altoclef.util.helpers.LavaDig.on()) return false;
        if (!(mod.getTaskRunner().getCurrentTaskChain() instanceof WorldSurvivalChain survival) || !survival.escaping(mod)) return false;
        baritone.pathing.path.PathExecutor exec = mod.getClientBaritone().getPathingBehavior().getCurrent();
        IPath path = exec == null ? null : exec.getPath();
        int index = exec == null ? -1 : exec.getPosition();
        if (path == null || index < 0 || index >= path.movements().size()) return false;
        String hold = path.movements().get(index) instanceof baritone.pathing.movement.Movement movement ? movement.preparedHold() : null;
        return adris.altoclef.util.helpers.LavaDig.handsOff(true, true, hold);
    }

    private net.minecraft.world.entity.monster.cubemob.MagmaCube smallCubeBlow(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        CombatCommit.Mode mode = _brain.mode();
        net.minecraft.world.entity.monster.cubemob.MagmaCube cube = null;
        if (adris.altoclef.util.helpers.CubeReach.blowOn() && player != null
                && (mode != CombatCommit.Mode.NONE || _stance == CombatRules.Stance.FLEE)
                && !(player.isInLava() && (mode == CombatCommit.Mode.NONE || !adris.altoclef.util.helpers.FireRes.has(player)))
                && _brain.auraRimGuard() < 0 && !_brain.perching() && !_brain.gapping() && !_creeperStep.active()
                && adris.altoclef.util.helpers.CubeReach.blowAllowed(mode == CombatCommit.Mode.FIGHT, _brain.cubeHazard() || player.isInLava(),
                        witherInReach(mod, player), adris.altoclef.util.helpers.CubeReach.runHazardOn(), adris.altoclef.util.helpers.CubeReach.witherFirstOn())) {
            cube = cubeAboutToHit(mod, player);
        }
        boolean hands = _cubeBlowWindow.tick(now, cube != null);
        _cubeBlowId = hands ? cube.getId() : -1;
        if (!hands) return null;
        if (_cubeBlowSaid != cube.getId()) {
            _cubeBlowSaid = cube.getId();
            Debug.logInternal(String.format(java.util.Locale.ROOT, "combat: a size-%d magma cube %.1f off about to hit, the aura's blow first (%s, small_cube_blow)",
                    cube.getSize(), player.distanceTo(cube), mode == CombatCommit.Mode.NONE ? "fleeing" : mode.name().toLowerCase(java.util.Locale.ROOT)));
        }
        return cube;
    }

    // (wither_before_cube) a live wither skeleton the aura can swing at from here: in its reach, the eye to the box
    private static boolean witherInReach(AltoClef mod, LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        for (var skel : mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.monster.skeleton.WitherSkeleton.class,
                player.getBoundingBox().inflate(ReachRules.MELEE_REACH + 1))) {
            if (!skel.isAlive()) continue;
            AABB box = skel.getBoundingBox();
            if (ReachRules.gap(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ) <= ReachRules.MELEE_REACH) return true;
        }
        return false;
    }

    // the nearest small cube about to hit that the aura can swing at from here: in its reach (the eye to the box), with a line,
    // and not the fight's own target (the fight swings at that one already)
    private net.minecraft.world.entity.monster.cubemob.MagmaCube cubeAboutToHit(AltoClef mod, LocalPlayer player) {
        net.minecraft.world.entity.monster.cubemob.MagmaCube best = null;
        double bestD = Double.MAX_VALUE;
        Vec3 eye = player.getEyePosition();
        for (var cube : mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.monster.cubemob.MagmaCube.class,
                player.getBoundingBox().inflate(ReachRules.MELEE_REACH + 1))) {
            if (!cube.isAlive() || cube.getId() == _brain.fightTarget() || mod.getBehaviour().shouldExcludeFromForcefield(cube)) continue;
            if (!adris.altoclef.util.helpers.CubeReach.aboutToHit(cube.getSize(), cube.getX() - player.getX(), cube.getZ() - player.getZ(),
                    cube.getY(), player.getY())) continue;
            AABB box = cube.getBoundingBox();
            if (ReachRules.gap(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ) > ReachRules.MELEE_REACH) continue;
            if (!LookHelper.seesPlayer(cube, player, 10)) continue;
            double d = cube.distanceToSqr(player);
            if (d < bestD) {
                bestD = d;
                best = cube;
            }
        }
        return best;
    }

    // (creeper_no_heading_block) the creeper step stands with no heading and its hands are free: behind its wall or waiting on
    // the path (CreeperStepTask.handsFree), or behind the chain's cap; never with the shield up (cornered) or a cap going in
    private boolean creeperStandHit() {
        if (!_creeperStep.active() || _creeperStep.cornered() || _capSneak) return false;
        if (adris.altoclef.util.helpers.Tuning.get("creeper_no_heading_block", 0) <= 0) return false;
        if (_mainTask instanceof CreeperStepTask step) return step.handsFree();
        return _capPlaced && _creeperNoHeading;
    }

    // (corner_bite) the mob the hands go to while a creeper is held with the shield up, or null: see CornerBite. the bite is read
    // here every tick (getLastDamageSource forgets after 40 ticks): a mob, no creeper, that hit with its own body
    private Mob cornerBiter(AltoClef mod) {
        LocalPlayer self = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        DamageSource source = self.hurtTime > 0 ? self.getLastDamageSource() : null;
        if (source != null && source.getEntity() instanceof Mob mob && !(mob instanceof Creeper) && source.getDirectEntity() == mob) {
            if (_biterId != mob.getId() || self.hurtTime >= 9) _bitAt = now - (10 - self.hurtTime);
            _biterId = mob.getId();
        }
        if (!adris.altoclef.util.helpers.CornerBite.on() || !_creeperStep.cornered() || _biterId < 0) return null;
        if (!(mod.getWorld().getEntity(_biterId) instanceof Mob biter) || !biter.isAlive()) return null;
        if (!(mod.getWorld().getEntity(_creeperStep.creeperId()) instanceof Creeper creeper)) return null;
        boolean lit = creeper.getSwellDir() > 0 || creeper.isIgnited();
        boolean on = adris.altoclef.util.helpers.CornerBite.handsOn(true, lit, creeper.getSwelling(1), inArmReach(mod, biter),
                now - _bitAt);
        if (!on) return null;
        if (_cornerBiteSaid != biter.getId()) {
            _cornerBiteSaid = biter.getId();
            Debug.logInternal("creeper held, unlit: the hands on the " + biter.getType().toShortString() + " that bites, the shield back at the hiss");
        }
        return biter;
    }

    // (wet_run_swing) the mob to hit in a run through water, while WetSwing has the path wait for the blow, or null: the one that
    // bit last (cornerBiter reads it), or a drowned with its trident up; within reach, in sight and no creeper near. an idle
    // drowned is left: a blow calls the others
    private Mob wetBiter(AltoClef mod) {
        LocalPlayer self = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        Mob at = null;
        if (adris.altoclef.util.helpers.WetSwing.on() && !adris.altoclef.util.helpers.RunWet.dashing(now) && _brain.mode() == CombatCommit.Mode.RUN && self.isInWater() && !self.onGround()
                && !self.isUsingItem() && !mod.getFoodChain().needsToEat() && _brain.auraRimGuard() < 0 && !_creeperStep.active()) {
            if (now - _bitAt <= adris.altoclef.util.helpers.WetSwing.BITE_TICKS && mod.getWorld().getEntity(_biterId) instanceof Mob biter
                    && wetTarget(mod, self, biter)) {
                at = biter;
            } else {
                for (var d : mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Drowned.class,
                        self.getBoundingBox().inflate(ReachRules.MELEE_REACH + 1))) {
                    if (d.isAggressive() && d.getMainHandItem().is(Items.TRIDENT) && wetTarget(mod, self, d)
                            && (at == null || d.distanceToSqr(self) < at.distanceToSqr(self))) at = d;
                }
            }
            if (at != null && !mod.getWorld().getEntitiesOfClass(Creeper.class,
                    self.getBoundingBox().inflate(adris.altoclef.util.helpers.WetSwing.CREEPER), Creeper::isAlive).isEmpty()) at = null;
        }
        boolean hands = _wetSwing.tick(now, at != null, self.getAttackStrengthScale(0), self.getCurrentItemAttackStrengthDelay());
        if (_wetSwing.said() != null) {
            Debug.logInternal("combat: wet_run_swing: " + _wetSwing.said() + (at == null ? "" : String.format(java.util.Locale.ROOT,
                    " at the %s %.1f off", adris.altoclef.util.helpers.MobReachability.shortName(at), self.distanceTo(at))));
        }
        return hands ? at : null;
    }

    private static boolean wetTarget(AltoClef mod, LocalPlayer self, Mob mob) {
        return mob.isAlive() && inArmReach(mod, mob) && !mod.getBehaviour().shouldExcludeFromForcefield(mob) && LookHelper.seesPlayer(mob, self, 10);
    }

    // (creeper_no_heading_block) a mob, no creeper, within the arm's reach of the buddy's eye
    private static boolean inArmReach(AltoClef mod, Entity entity) {
        if (entity instanceof Creeper) return false;
        Vec3 eye = mod.getPlayer().getEyePosition();
        AABB box = entity.getBoundingBox();
        return ReachRules.gap(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ) <= ReachRules.MELEE_REACH;
    }

    // a ghast's ball is a redirectable projectile: a punch sends it off along our look, and it costs nothing (no durability, no
    // charge to wait for). the shield took its damage and none of its blast's knock, which blew us off a platform in the air
    // three times in three, and the aura's swing at it went out blind and never once sent one back (the ghast drill, 3 Nov
    // 2026). so the ball coming at us gets our head from PUNCH_WATCH out, on the ghast that shot it and not on the ball: sent
    // back along our look it flies at the ghast, where a look on the ball at arm's length is a look down and the ball went
    // into our own floor. the server's ball is a tick or two ahead of the copy we see (the server put one punch at 0.5 blocks
    // that we sent at 2.4), so the punch goes out when the server's ball is within PUNCH_REACH by that lead, and once a ball:
    // our copy still comes at us until the server's new heading arrives, and every punch sends it along wherever we look then
    static final double PUNCH_REACH = ReachRules.MELEE_REACH;
    static final double PUNCH_WATCH = 12;
    // (ghast_ball_plan) how far out a ball is judged for the shield: at PUNCH_WATCH a ball is only about 8 ticks from the hit,
    // while the shield needs 5 on the server, a tick to leave a bow and the server's lead; in the check of 18 Nov a shield
    // raised at 11.4 blocks, 8 ticks out, still let the ball through. the plan itself waits till the hit is within its lead
    static final double PLAN_WATCH = 24;
    // how many of its own ticks our copy of the ball is behind the server's, at twenty ticks a second and no ping. it is time
    // more than ticks: at a hundred ticks a second the same delay was five times the ticks, and punches sent at 3.2 and 3.6
    // found the server's balls already burst against us (the practice server at five times speed, 3 Nov 2026)
    static final double PUNCH_LEAD_TICKS = 1.5;
    // a ball we punched that our copy still has coming at us gets another after this many ticks: the first may have come too
    // early or too late for the server. our look is on its ghast, so one more on a ball that went back sends it the same way
    static final int PUNCH_AGAIN_TICKS = 3;
    private final java.util.Map<Integer, Long> _punched = new java.util.HashMap<>();
    // (Tuning ghast_punch_no_keep) the balls not punched for a zombified piglin by their way back, and when
    private final java.util.Map<Integer, Long> _punchRefused = new java.util.HashMap<>();
    private int _punchLoggedId = -1;
    // the ghast a ball was last sent back to, and when, for the line that it died of it
    private Entity _sentBackTo;
    private long _sentBackAt;
    private int _punchSkipLoggedId = -1;
    private long _ballInsideAt = Long.MIN_VALUE / 2;
    // (Tuning ghast_ball_plan) the balls the shield takes instead of the punch, by id, with the tick each was chosen; and
    // the nearest one's ticks to its hit, for the shield's bite rule
    private final java.util.Map<Integer, Long> _ballShield = new java.util.HashMap<>();
    private double _ballShieldTicks = Double.POSITIVE_INFINITY;
    private long _ballShieldAt = Long.MIN_VALUE / 2;

    private static boolean ballPlanOn() {
        return adris.altoclef.util.helpers.Tuning.get("ghast_ball_plan", 0) > 0;
    }

    // (ghast_ball_plan) a ball the shield takes, this tick or the last: the bow's draw waits for it (ForcedBowTask)
    public boolean ballShieldNow(AltoClef mod) {
        if (!ballPlanOn() || mod.getWorld() == null) return false;
        long now = mod.getWorld().getGameTime();
        return now >= _ballShieldAt && now - _ballShieldAt <= 1;
    }

    // (ghast_ball_plan) a bow, or anything else with a use of its own, in the main hand takes the held key before the off
    // hand's shield, and ShieldRaise never raises it then: in the check of 18 Nov two of the first five balls the shield was
    // chosen for hit the buddy with the bow in hand. for such a ball the hand goes to a sword, else a pickaxe, else an
    // empty slot, as a player picks a hotbar slot (food has its own way in startShielding)
    private static void clearHandForBall(AltoClef mod) {
        LocalPlayer p = mod.getPlayer();
        ItemStack main = p.getMainHandItem();
        if (main.isEmpty() || main.getUseAnimation() == net.minecraft.world.item.ItemUseAnimation.NONE
                || main.getItem().components().has(DataComponents.FOOD)) return;
        var inventory = p.getInventory();
        int[] kinds = new int[9];
        for (int i = 0; i < 9; i++) {
            ItemStack s = inventory.getItem(i);
            kinds[i] = s.isEmpty() ? adris.altoclef.util.helpers.SnowballAim.KIND_EMPTY
                    : s.is(net.minecraft.tags.ItemTags.SWORDS) ? adris.altoclef.util.helpers.SnowballAim.KIND_SWORD
                    : s.is(net.minecraft.tags.ItemTags.PICKAXES) ? adris.altoclef.util.helpers.SnowballAim.KIND_PICKAXE
                    : adris.altoclef.util.helpers.SnowballAim.KIND_OTHER;
        }
        int slot = adris.altoclef.util.helpers.SnowballAim.shieldSlot(kinds);
        if (slot < 0 || slot == inventory.getSelectedSlot()) return;
        inventory.setSelectedSlot(slot);
        Debug.logInternal("slot: " + BuiltInRegistries.ITEM.getKey(main.getItem()).getPath() + " out of the hand for the shield, slot "
                + (slot + 1) + " for a ghast's ball");
    }

    // (ghast_ball_plan) a ghast's ball within PLAN_WATCH coming at us: the meal's stand down waits for it, as no bite
    // outlasts a ball, and while it stands down neither the punch nor the shield runs
    private static boolean ghastBallComing(AltoClef mod) {
        Vec3 eye = mod.getPlayer().getEyePosition();
        for (LargeFireball ball : mod.getEntityTracker().getTrackedEntities(LargeFireball.class)) {
            if (!ball.isAlive()) continue;
            Vec3 moved = ball.position().subtract(ball.xo, ball.yo, ball.zo);
            if (moved.lengthSqr() < 1e-6) moved = ball.getDeltaMovement();
            AABB box = ball.getBoundingBox();
            if (moved.dot(eye.subtract(box.getCenter())) <= 0) continue;
            if (ReachRules.gap(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ) <= PLAN_WATCH) return true;
        }
        return false;
    }

    // a ghast's ball nearer our eye than Tuning ghast_punch_min (0: no such line)
    private static boolean insidePunchMin(AltoClef mod, LargeFireball ball) {
        double min = adris.altoclef.util.helpers.Tuning.get("ghast_punch_min", 0);
        if (min <= 0) return false;
        Vec3 eye = mod.getPlayer().getEyePosition();
        AABB box = ball.getBoundingBox();
        return ReachRules.gap(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ) < min;
    }

    // same as PlaceObsidianBucketTask.pingMs
    private static int pingMs(AltoClef mod) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return 0;
        }
        PlayerInfo info = connection.getPlayerInfo(mod.getPlayer().getUUID());
        return info == null ? 0 : info.getLatency();
    }

    private void punchGhastBall(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        _punched.values().removeIf(t -> now - t > 40);
        _punchRefused.values().removeIf(t -> now - t > 200);
        _ballShield.values().removeIf(t -> now - t > 40);
        if (_sentBackTo != null) {
            boolean dead = _sentBackTo instanceof net.minecraft.world.entity.LivingEntity ghast && ghast.isDeadOrDying();
            if (dead) Debug.logInternal("combat: the ghast died " + (now - _sentBackAt) + " ticks after its ball was punched back");
            if (dead || _sentBackTo.isRemoved() || now - _sentBackAt > 80) _sentBackTo = null;
        }
        Vec3 eye = player.getEyePosition();
        double rate = Math.max(1, mod.getWorld().tickRateManager().tickrate());
        double lead = PUNCH_LEAD_TICKS * Math.max(1, rate / 20) + pingMs(mod) / 2.0 * rate / 1000;
        // (Tuning ghast_ball_plan, a fix of 18 Nov 2026, on) punch or shield is chosen per ball while the shield still has time
        // to come up, see GhastBallPlan; only where the shield can go up at all (a run keeps its feet, as commitPriority's arrow
        // shield does, and with no shield the punch is all there is)
        boolean plan = ballPlanOn() && _brain.mode() != CombatCommit.Mode.RUN && hasShield(mod);
        double punchMin = adris.altoclef.util.helpers.Tuning.get("ghast_punch_min", 0);
        double armReach = Baritone.settings().altoEntityReachRange.value;
        Vec3 me = player.position().subtract(player.xo, player.yo, player.zo);
        LargeFireball best = null, shieldBall = null;
        double bestGap = Double.POSITIVE_INFINITY, bestSpeed = 0, shieldGap = Double.POSITIVE_INFINITY;
        int shieldTicks = Integer.MAX_VALUE;
        for (LargeFireball ball : mod.getEntityTracker().getTrackedEntities(LargeFireball.class)) {
            Long punchedAt = _punched.get(ball.getId());
            if (!ball.isAlive() || punchedAt != null && now - punchedAt < PUNCH_AGAIN_TICKS) continue;
            AABB box = ball.getBoundingBox();
            // how it moved last tick, the velocity when it stood still (just spawned): one going away, or sent back already, is
            // not ours to punch
            Vec3 moved = ball.position().subtract(ball.xo, ball.yo, ball.zo);
            if (moved.lengthSqr() < 1e-6) moved = ball.getDeltaMovement();
            if (moved.dot(eye.subtract(box.getCenter())) <= 0) continue;
            double gap = ReachRules.gap(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
            if (plan && gap <= PLAN_WATCH && punchedAt == null) {
                double speed = moved.length();
                // how fast the gap closes: the ball's way and ours, along the line between
                double closing = moved.subtract(me).dot(eye.subtract(box.getCenter()).normalize());
                // the window's top: the arm's reach, or where the server's ball, lead ticks ahead, is in the punch's reach
                double top = Math.min(armReach, PUNCH_REACH + lead * speed);
                // (perch_ball_punch) no shield on a narrow stand over the sea: the punch at any distance, PerchBall
                boolean perch = adris.altoclef.util.helpers.PerchBall.punchOn() && onPerch(mod);
                if (perch) _ballShield.remove(ball.getId());
                if (!_ballShield.containsKey(ball.getId()) && adris.altoclef.util.helpers.GhastBallPlan.shield(gap, closing, speed,
                        adris.altoclef.util.helpers.PerchBall.punchMin(perch, punchMin), top, adris.altoclef.util.helpers.GhastBallPlan.SHIELD_RAISE_TICKS + lead + 4)) {
                    _ballShield.put(ball.getId(), now);
                    Debug.logInternal("combat: a ghast's ball at " + String.format("%.1f", gap) + ", "
                            + adris.altoclef.util.helpers.GhastBallPlan.ticksToHit(gap, closing, speed)
                            + " ticks out, no tick in the punch's reach on its way: the shield");
                }
                if (_ballShield.containsKey(ball.getId()) && gap < shieldGap) {
                    shieldBall = ball;
                    shieldGap = gap;
                    shieldTicks = adris.altoclef.util.helpers.GhastBallPlan.ticksToHit(gap, closing, speed);
                }
            }
            if (gap < bestGap) {
                best = ball;
                bestGap = gap;
                bestSpeed = moved.length();
            }
        }
        // (ghast_ball_plan) a ball the shield takes: the shield goes up (commitPriority reads _ballInsideAt), the look on its
        // ghast so the shield faces the blast, and no punch at any ball while it is up: a punch with the shield up is a hit
        // while blocking
        if (shieldBall != null) {
            _ballInsideAt = now;
            _ballShieldAt = now;
            _ballShieldTicks = shieldTicks;
            Entity owner = shieldBall.getOwner();
            mod.getControllerExtras().aimAtOverPath(owner != null && owner.isAlive() && owner.distanceTo(player) < 64 ? owner : shieldBall);
            return;
        }
        // (perch_ball_no_bite) on a narrow stand over the sea no shield goes up for the ball and ends a bite, so the hands are called
        // for here: the food chain lets go of a meal or a drink and begins none (PerchBall)
        if (best != null && adris.altoclef.util.helpers.PerchBall.keepsHandFree(adris.altoclef.util.helpers.PerchBall.noBiteOn(),
                bestGap <= PLAN_WATCH && onPerch(mod), bestGap, PLAN_WATCH)) {
            if (mod.getFoodChain().biting() && best.getId() != _perchBiteLoggedId) {
                _perchBiteLoggedId = best.getId();
                Debug.logInternal("perch: the bite lets go for a ghast's ball at " + String.format("%.1f", bestGap) + " (perch_ball_no_bite)");
            }
            _dodgeTick = now;
        }
        if (best == null || bestGap > PLAN_WATCH) return;
        // (perch_ball_turn) on a narrow stand over the sea the head starts as early as the turn needs, PUNCH_WATCH elsewhere
        if (bestGap > PUNCH_WATCH) {
            if (!adris.altoclef.util.helpers.PerchBall.turnOn() || !onPerch(mod)) return;
            Entity from = best.getOwner();
            Vec3 at = (from != null && from.isAlive() && from.distanceTo(player) < 64 ? from : best).getBoundingBox().getCenter();
            double off = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, player.getLookAngle().normalize().dot(at.subtract(eye).normalize())))));
            boolean begun = best.getId() == _perchTurnId;
            if (bestGap > adris.altoclef.util.helpers.PerchBall.aimFrom(true, true, begun, off, PUNCH_WATCH, PLAN_WATCH)) return;
            if (!begun) {
                _perchTurnId = best.getId();
                Debug.logInternal("perch: the head goes to a ghast's ball at " + String.format("%.1f", bestGap) + ", "
                        + String.format("%.0f", off) + " degrees off (perch_ball_turn)");
            }
        }
        // (Tuning ghast_punch_min, 3.3 by default, route jar 2: a ball closer than that is not punched, the shield is raised for
        // it instead. punched at 2.6 to 3.2, as our copy is late, the ball burst on the buddy four times in ten, the server's
        // ball already at it: twice the knock into the lava, once its death; none of twelve punched from 3.5 to 4.0 did. the
        // shield takes the ball's damage, not its knock, and takes a few ticks to come up)
        if (bestGap < adris.altoclef.util.helpers.Tuning.get("ghast_punch_min", 0) && !_punched.containsKey(best.getId())
                && !(adris.altoclef.util.helpers.PerchBall.punchOn() && onPerch(mod))) {
            _ballInsideAt = now;
            if (best.getId() != _punchSkipLoggedId) {
                _punchSkipLoggedId = best.getId();
                Debug.logInternal("combat: a ghast's ball at " + String.format("%.1f", bestGap) + ", inside " + String.format("%.1f",
                        adris.altoclef.util.helpers.Tuning.get("ghast_punch_min", 0)) + ": not punched, the shield");
            }
            return;
        }
        Entity shooter = best.getOwner();
        boolean atShooter = shooter != null && shooter.isAlive() && shooter.distanceTo(player) < 64;
        // (Tuning ghast_punch_zp_guard, a fix of 13 Nov 2026, on: no punch while a zombified piglin stands by the line the ball
        // would fly back on, from the ball through its ghast and on past it; the shield is raised for it instead, as for a ball
        // inside the punch's minimum. a ball sent back that hits one counts as the buddy's hit and its pack bites: two deaths
        // in phase 2 of the route series of 13 Nov, each hit for 5.5 to 6 about 20 blocks off, the pack on the buddy 1 to 6 s
        // later; see PunchLine)
        // (perch_zp_line: on a narrow stand over the sea, where no shield goes up for the ball either, only for a piglin close by
        // and in the line itself, PerchBall)
        boolean perchLine = adris.altoclef.util.helpers.PerchBall.zpLineOn() && onPerch(mod);
        double lineLength = perchLine ? adris.altoclef.util.helpers.PerchBall.ZP_LENGTH : adris.altoclef.util.helpers.PunchLine.LENGTH;
        double lineRadius = perchLine ? adris.altoclef.util.helpers.PerchBall.ZP_RADIUS : adris.altoclef.util.helpers.PunchLine.RADIUS;
        // (Tuning ghast_punch_no_keep, on, a fix of 25 Dec 2026) a ball refused for a piglin by its way back stays refused. the line is
        // measured from the ball, so as the ball came nearer a piglin at the far end fell off it and the ball was punched after all: it
        // burst on the pack 51 blocks off, and the pack killed the buddy
        if (!perchLine && _punchRefused.containsKey(best.getId()) && !_punched.containsKey(best.getId())
                && adris.altoclef.util.helpers.Tuning.get("ghast_punch_no_keep", 1) > 0) {
            _ballInsideAt = now;
            return;
        }
        if (adris.altoclef.util.helpers.Tuning.get("ghast_punch_zp_guard", 0) > 0 && !_punched.containsKey(best.getId())) {
            Vec3 from = best.getBoundingBox().getCenter();
            Vec3 dir = atShooter ? shooter.getBoundingBox().getCenter().subtract(from) : from.subtract(eye);
            for (ZombifiedPiglin zp : mod.getEntityTracker().getTrackedEntities(ZombifiedPiglin.class)) {
                if (!zp.isAlive()) continue;
                Vec3 c = zp.getBoundingBox().getCenter();
                if (!adris.altoclef.util.helpers.PunchLine.near(from.x, from.y, from.z, dir.x, dir.y, dir.z,
                        lineLength, lineRadius, c.x, c.y, c.z)) continue;
                _ballInsideAt = now;
                if (!perchLine) _punchRefused.put(best.getId(), now);
                if (best.getId() != _punchSkipLoggedId) {
                    _punchSkipLoggedId = best.getId();
                    Debug.logInternal("combat: a ghast's ball at " + String.format("%.1f", bestGap) + ", a zombified piglin "
                            + String.format("%.0f", c.distanceTo(eye)) + " blocks off by its way back: not punched, the shield");
                }
                return;
            }
        }
        // (Tuning ghast_punch_zp_near, blocks, a fix of 13 Nov 2026, on at 6: no punch either while a zombified piglin is this
        // near the buddy or the ball; the shield instead. a ball punched that bursts close by, on a wall or the piglin itself,
        // counts as the buddy's blast and the pack bites: two phase-2 deaths of route-60 and route-61 had the pack 2 to 6 blocks
        // off, not by the ball's way back)
        double zpNear = adris.altoclef.util.helpers.Tuning.get("ghast_punch_zp_near", 0);
        // (perch_zp_line: not on that stand, the ball's blast reaches 2 blocks)
        if (zpNear > 0 && !perchLine && !_punched.containsKey(best.getId())) {
            Vec3 ballAt = best.getBoundingBox().getCenter();
            for (ZombifiedPiglin zp : mod.getEntityTracker().getTrackedEntities(ZombifiedPiglin.class)) {
                if (!zp.isAlive()) continue;
                Vec3 c = zp.getBoundingBox().getCenter();
                double d = Math.min(c.distanceTo(eye), c.distanceTo(ballAt));
                if (d > zpNear) continue;
                _ballInsideAt = now;
                if (best.getId() != _punchSkipLoggedId) {
                    _punchSkipLoggedId = best.getId();
                    Debug.logInternal("combat: a ghast's ball at " + String.format("%.1f", bestGap) + ", a zombified piglin "
                            + String.format("%.1f", d) + " blocks off: not punched, the shield");
                }
                return;
            }
        }
        // (Tuning ghast_punch_aim) along the ball's way back and not just on the ghast: on a narrow stand over the sea this is the only ask
        // for the look (perch_ball_no_stand skips the one in isProjectileClose), and there the balls flew 4 to 9 degrees wide of a ghast 10 to
        // 20 off (ghastslag3-aan run 5, 20 Dec 2026)
        if (atShooter && adris.altoclef.util.helpers.PunchAim.on()) {
            mod.getControllerExtras().aimAtOverPath(shooter, sendBack(player, best, shooter));
            _ballLookAt = now;
        } else {
            mod.getControllerExtras().aimAtOverPath(atShooter ? shooter : best);
        }
        // (again only with the look on its ghast: with the look on the ball itself a second punch sends it into the floor)
        if (_punched.containsKey(best.getId()) && !atShooter) return;
        double serverGap = bestGap - lead * bestSpeed;
        // the look is on the ball (its box out to where we see it), the reach is the server's ball: the look test at arm's
        // length went true at a ball we see at 3.4 and the server has at 1.7, which left one tick for the punch, and a tick
        // the hand was busy with something else let the ball through (3 Nov 2026)
        if (serverGap > PUNCH_REACH || !mod.getControllerExtras().onTarget(best, bestGap + 1)) return;
        Vec3 ballNow = best.getBoundingBox().getCenter();
        Vec3 look = player.getLookAngle();
        // (Tuning ghast_punch_aim) the ball flies along the look, so the guard above asks again for the look as it is now: a look that
        // is not on the ghast sends the ball where the line to the ghast said nothing about (PunchAim)
        if (adris.altoclef.util.helpers.PunchAim.on() && adris.altoclef.util.helpers.Tuning.get("ghast_punch_zp_guard", 0) > 0
                && !_punched.containsKey(best.getId())) {
            for (ZombifiedPiglin zp : mod.getEntityTracker().getTrackedEntities(ZombifiedPiglin.class)) {
                if (!zp.isAlive()) continue;
                Vec3 c = zp.getBoundingBox().getCenter();
                if (!adris.altoclef.util.helpers.PunchLine.near(ballNow.x, ballNow.y, ballNow.z, look.x, look.y, look.z,
                        lineLength, lineRadius, c.x, c.y, c.z)) continue;
                _ballInsideAt = now;
                if (!perchLine) _punchRefused.put(best.getId(), now);
                if (best.getId() != _punchSkipLoggedId) {
                    _punchSkipLoggedId = best.getId();
                    Debug.logInternal("combat: a ghast's ball at " + String.format("%.1f", bestGap) + ", a zombified piglin "
                            + String.format("%.0f", c.distanceTo(eye)) + " blocks off along the look: not punched, the shield (ghast_punch_aim)");
                }
                return;
            }
        }
        if (mod.getControllerExtras().attack(best)) {
            _punched.put(best.getId(), now);
            if (best.getId() != _punchLoggedId) {
                _punchLoggedId = best.getId();
                Vec3 way = atShooter ? shooter.getBoundingBox().getCenter().subtract(ballNow) : null;
                Debug.logInternal("combat: punched a ghast's ball back at " + String.format("%.1f", bestGap) + (atShooter ? ", at its ghast" : "")
                        + ", lead " + String.format("%.1f", lead) + " ticks" + (way == null ? "" : ", the look " + String.format("%.1f",
                        adris.altoclef.util.helpers.PunchAim.degrees(look.x, look.y, look.z, way.x, way.y, way.z)) + " degrees off it, "
                        + String.format("%.0f", way.length()) + " away"
                        + (adris.altoclef.util.helpers.PunchAim.on() ? now - _ballLookAt <= 2 ? ", aimed" : ", not aimed" : ""))
                        + beyondLine(mod, ballNow, look));
                _sentBackTo = atShooter ? shooter : null;
                _sentBackAt = now;
            }
        }
    }

    // for the punch's line in the log only, nothing is decided by it: the zombified piglins past PunchLine.LENGTH along the look, out to
    // twice that. the ball flies on, and one it burst on 51 blocks off brought its pack (realfort-t3e r29, 25 Dec 2026): counted
    // first how often a longer line would refuse a punch
    private static String beyondLine(AltoClef mod, Vec3 ball, Vec3 look) {
        double nearest = Double.POSITIVE_INFINITY;
        int n = 0;
        for (ZombifiedPiglin zp : mod.getEntityTracker().getTrackedEntities(ZombifiedPiglin.class)) {
            if (!zp.isAlive()) continue;
            Vec3 c = zp.getBoundingBox().getCenter();
            double d = c.distanceTo(ball);
            if (d <= adris.altoclef.util.helpers.PunchLine.LENGTH || !adris.altoclef.util.helpers.PunchLine.near(ball.x, ball.y, ball.z,
                    look.x, look.y, look.z, 2 * adris.altoclef.util.helpers.PunchLine.LENGTH, adris.altoclef.util.helpers.PunchLine.RADIUS,
                    c.x, c.y, c.z)) continue;
            n++;
            nearest = Math.min(nearest, d);
        }
        return n == 0 ? "" : ", past the line " + n + " zombified piglin(s), the nearest " + String.format("%.0f", nearest) + " off";
    }

    // (ghast_punch_aim) the last tick the look was set by ballLook, for the punch's line
    private long _ballLookAt = Long.MIN_VALUE / 2;

    // (Tuning ghast_punch_aim) where to look for the ghast's ball at this place, to send it back into its ghast (PunchAim.point); null with
    // the switch off, no such ball, or its ghast dead or too far to aim at
    private static Vec3 ballLook(AltoClef mod, Vec3 at) {
        if (!adris.altoclef.util.helpers.PunchAim.on()) return null;
        // (the place is the tracker's, up to a tick or two old: a ball asked for within a block of it was not found at 1.4 blocks a tick,
        // and the look stayed on its feet, 8 to 10 degrees wide of the ghast, ghastslag2-aan run 2, 20 Dec 2026)
        List<LargeFireball> balls = new ArrayList<>();
        for (LargeFireball ball : mod.getEntityTracker().getTrackedEntities(LargeFireball.class)) if (ball.isAlive()) balls.add(ball);
        double[][] feet = new double[balls.size()][];
        for (int i = 0; i < feet.length; i++) feet[i] = new double[]{balls.get(i).getX(), balls.get(i).getY(), balls.get(i).getZ()};
        int i = adris.altoclef.util.helpers.PunchAim.ballAt(feet, at.x, at.y, at.z);
        Entity shooter = i < 0 ? null : balls.get(i).getOwner();
        if (shooter == null || !shooter.isAlive() || shooter.distanceTo(mod.getPlayer()) >= 64) return null;
        return sendBack(mod.getPlayer(), balls.get(i), shooter);
    }

    private static Vec3 sendBack(LocalPlayer player, LargeFireball ball, Entity shooter) {
        Vec3 eye = player.getEyePosition(), b = ball.getBoundingBox().getCenter(), g = shooter.getBoundingBox().getCenter();
        double[] p = adris.altoclef.util.helpers.PunchAim.point(eye.x, eye.y, eye.z, b.x, b.y, b.z, g.x, g.y, g.z);
        return new Vec3(p[0], p[1], p[2]);
    }

    private Creeper getClosestFusingCreeper(AltoClef mod) {
        double worstSafety = Float.POSITIVE_INFINITY;
        Creeper target = null;
        try {
            // every creeper, not just the closest one: a lit fuse further away used to be hidden behind a calm one next to us
            for (Creeper creeperEntity : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (creeperEntity.getSwelling(1) < 0.001) continue;
                // We want to pick the closest creeper, but FIRST pick creepers about to blow
                // At max fuse, the cost goes to basically zero.
                double safety = getCreeperSafety(mod.getPlayer().position(), creeperEntity);
                if (safety < worstSafety) {
                    // (worstSafety never got updated, so it was always the last one in line that won)
                    worstSafety = safety;
                    target = creeperEntity;
                }
            }
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
            // IDK why but these exceptions happen sometimes. It's extremely bizarre and I have no idea why.
            Debug.logWarning("Weird Exception caught and ignored while scanning for creepers: " + e.getMessage());
            return target;
        }
        return target;
    }

    // also stops the path and turns to face the shooter when one is about to land, so only ask with a shield to put up.
    // without one that is the user task standing still for no reason
    // the buddy's fork: a skeleton about to let go at us, its bow drawn DRAW_SHIELD_TICKS or more with a line to us. the
    // client sees a mob's drawn bow (the using item flag is synced), and the shield then goes up before the arrow leaves.
    // a fight only counts its own target (turning to another shooter is the target's free hits), a run only while the run is
    // standing still (a raised shield walks at a fifth of the speed), a perch shields for nothing
    // (perch_ball_no_stand) the feet on a narrow stand over the sea in the nether, read at most once a tick
    private long _perchAt = Long.MIN_VALUE;
    private int _perchBiteLoggedId = -1;
    // the ball the head went to early on a narrow stand (perch_ball_turn)
    private int _perchTurnId = -1;
    private boolean _perch;

    private boolean onPerch(AltoClef mod) {
        if (!adris.altoclef.util.helpers.PerchBall.noStandOn() || mod.getPlayer() == null || mod.getWorld() == null
                || !baritone.utils.ExperimentalMovement.inNether(mod.getWorld())) return false;
        long now = mod.getWorld().getGameTime();
        if (now != _perchAt) {
            _perchAt = now;
            net.minecraft.core.BlockPos feet = mod.getPlayer().blockPosition();
            baritone.pathing.movement.CliffAvoidance.Cells cells = baritone.pathing.movement.CliffAvoidance.of(
                    new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
            boolean was = _perch;
            // (perch_carry) the column that carries the body, the one under its middle may be air
            int[] col = adris.altoclef.util.helpers.PerchBall.carryOn()
                    ? adris.altoclef.util.helpers.PerchBall.column(cells, mod.getPlayer().getX(), feet.getY(), mod.getPlayer().getZ())
                    : new int[]{feet.getX(), feet.getZ()};
            _perch = adris.altoclef.util.helpers.PerchBall.perch(cells, col[0], feet.getY(), col[1]);
            if (_perch && !was) Debug.logInternal("perch: a ghast's ball on a narrow stand over the sea at " + feet.toShortString()
                    + ", no pause and no shield for it (perch_ball_no_stand)");
        }
        return _perch;
    }

    static boolean runShieldNoPause() {
        return adris.altoclef.util.helpers.Tuning.get("run_shield_no_pause", 0) > 0;
    }

    static boolean landTridentLimit() {
        return adris.altoclef.util.helpers.Tuning.get("land_trident_limit", 0) > 0;
    }

    /**
     * (Tuning boat_shield_no_sneak, a fix of 31 Dec 2026, on) Seated in a boat the shield goes up without the stand: its sneak
     * got the buddy out of its own boat at sea, 169 of 172 falls out of one in three days, two of them killed by drowned.
     */
    public static boolean inBoat(net.minecraft.world.entity.player.Player player) {
        return adris.altoclef.util.helpers.Tuning.get("boat_shield_no_sneak", 0) > 0
                && player.getVehicle() instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat;
    }

    static boolean waterShieldNoPause() {
        return adris.altoclef.util.helpers.Tuning.get("water_shield_no_pause", 0) > 0;
    }

    // a skeleton kind with its bow drawn (the using item flag is synced to the client); also the committed run's "under fire"
    // (CombatBrain.underFire, run_break_line)
    static boolean drawsBow(Mob mob) {
        return mob instanceof AbstractSkeleton && mob.isUsingItem() && mob.getUseItem().is(Items.BOW);
    }

    private Mob drawingShooter(AltoClef mod, CombatCommit.Mode mode, LocalPlayer player) {
        _drawImpactTicks = Double.POSITIVE_INFINITY;
        if (_brain.perching()) return null;
        if (mode == CombatCommit.Mode.RUN && !(player.onGround() && player.getDeltaMovement().horizontalDistanceSqr() < 0.0025)) return null;
        // (Tuning run_shield_no_pause, a fix of 19 Nov 2026, on) and in a run only while no path is under way: the raised shield
        // walks at a fifth of the speed, so a path that moves that slowly read as standing still and kept it up
        if (mode == CombatCommit.Mode.RUN && runShieldNoPause() && mod.getClientBaritone().getPathingBehavior().isPathing()) return null;
        int fightTarget = mode == CombatCommit.Mode.FIGHT ? _brain.fightTarget() : -1;
        Mob best = null;
        int bestDrawn = DRAW_SHIELD_TICKS - 1;
        // the hostiles and not getTrackedEntities(AbstractSkeleton.class): the tracker files an entity under its own class, so
        // the abstract one finds nothing and this never fired in two attempts full of arrows (the runner, 3 Nov 2026)
        for (Entity e : new ArrayList<>(mod.getEntityTracker().getHostiles())) {
            // a drowned holds its trident up for as long as it is attacking and throws every two seconds, so a raised one is a
            // bow at full draw. five tridents in eight seconds from the water, every one past a shield that was up but facing
            // the way it walked, took it from 20 to 0 (the runner, 3 Nov 2026, attempt 123; and 57 and 83 before it)
            boolean bow = e instanceof Mob m && drawsBow(m);
            boolean trident = e instanceof Drowned && ((Mob) e).getUseItem().is(Items.TRIDENT);
            if (!bow && !trident) continue;
            if (adris.altoclef.util.helpers.WaterShield.tridentSkipped(waterShieldNoPause(), trident, player.isInWater(), mod.getClientBaritone().getPathingBehavior().isPathing())) continue;
            // in a boat it rows on: out of a trident's reach in two seconds
            if (trident && inBoat(player)) continue;
            // (land_trident_limit: hasPath and not isPathing, the stand itself pauses the path)
            if (adris.altoclef.util.helpers.WaterShield.landTridentSkipped(landTridentLimit(), trident, mode != CombatCommit.Mode.NONE,
                    mod.getClientBaritone().getPathingBehavior().hasPath(), _tridentStood, mod.getWorld().getGameTime() - _tridentStoodAt)) continue;
            Mob shooter = (Mob) e;
            if (!shooter.isAlive() || !shooter.isUsingItem()) continue;
            int drawn = trident ? BOW_RELEASE_TICKS : shooter.getTicksUsingItem();
            if (drawn <= bestDrawn) continue;
            if (shooter.distanceToSqr(player) > DRAW_RANGE * DRAW_RANGE) continue;
            if (mode == CombatCommit.Mode.FIGHT && shooter.getId() != fightTarget) continue;
            if (!shooter.hasLineOfSight(player)) continue;
            best = shooter;
            bestDrawn = drawn;
        }
        if (best == null) return null;
        _drawImpactTicks = Math.max(0, BOW_RELEASE_TICKS - bestDrawn);
        if (best.getId() != _drawLoggedId) {
            _drawLoggedId = best.getId();
            Debug.logInternal("combat: shield for a " + (best instanceof Drowned ? "raised trident" : "drawn bow") + ", " + BuiltInRegistries.ENTITY_TYPE.getKey(best.getType()).getPath()
                    + " at " + String.format("%.1f", best.distanceTo(player)) + " drawn " + bestDrawn + " [" + mode + "]");
        }
        return best;
    }

    private boolean isProjectileClose(AltoClef mod) {
        List<CachedProjectile> projectiles = mod.getEntityTracker().getProjectiles();
        // a run keeps walking: stopping to turn round for a fireball is how the ghast gets a free volley on a bot that was
        // leaving. a fight keeps swinging at its target for the same reason, only an idle chain stops to face the shooter
        boolean committed = _brain.mode() != CombatCommit.Mode.NONE;
        boolean close = false;
        _closeFireball = false;
        _impactTicks = Double.POSITIVE_INFINITY;
        _impactType = null;
        _beatsBite = false;
        try {
            if (!projectiles.isEmpty()) {
                for (CachedProjectile projectile : projectiles) {
                    double distSq = projectile.position.distanceToSqr(mod.getPlayer().position());
                    if (distSq < ProjectileHelper.watchRangeSq(projectile.projectileType)) {
                        if (projectile.projectileType == DragonFireball.class) {
                            // dragon fireballs are the dragon fight's problem, not the shield's. (continue, not return: the
                            // rest of the list still has arrows in it)
                            continue;
                        }
                        // (Tuning fr_no_fireball_shield, on by default, 12 Nov 2026: under fire resistance a blaze's small
                        // fireball does nothing, and the shield went up for it 15 to 122 times in a dying minute, slowing the
                        // walk; a ghast's ball still counts, its blast knocks)
                        if (projectile.projectileType == SmallFireball.class && adris.altoclef.util.helpers.FireRes.has(mod.getPlayer())
                                && adris.altoclef.util.helpers.Tuning.get("fr_no_fireball_shield", 0) > 0) {
                            continue;
                        }
                        // (a ghast ball goes through the same closest approach as the rest: the shield is the answer to it, and
                        // the pause and the turn to face it below only happen for one that is actually coming at us)
                        if (projectile.projectileType == Arrow.class || projectile.projectileType == SpectralArrow.class
                                || projectile.projectileType == SmallFireball.class || projectile.projectileType == LargeFireball.class) {
                            // check if the velocity of the projectile is going away from us
                            // oh no fancy math
                            Vec3 velocity = projectile.velocity;
                            Vec3 delta = mod.getPlayer().position().subtract(projectile.position);
                            // the dot product scales with the fireball's speed and our distance, so 0.25 of slack can throw out one
                            // that is coming straight at us. only a real "away" counts for those
                            double epsilon = projectile.projectileType == Arrow.class || projectile.projectileType == SpectralArrow.class ? 0.25 : 0;
                            // signed on purpose: abs() ignored the arrows sailing sideways past us and kept dodging the ones already flying away
                            if (velocity.dot(delta) <= epsilon) {
                                // Arrow is going away from us, ignore it.
                                continue;
                            }
                        }

                        Vec3 expectedHit = ProjectileHelper.calculateArrowClosestApproach(projectile, mod.getPlayer());

                        Vec3 delta = mod.getPlayer().position().subtract(expectedHit);

                        double horizontalDistanceSq = delta.x * delta.x + delta.z * delta.z;
                        double verticalDistance = abs(delta.y);
                        if (horizontalDistanceSq < ARROW_KEEP_DISTANCE_HORIZONTAL * ARROW_KEEP_DISTANCE_HORIZONTAL && verticalDistance < ARROW_KEEP_DISTANCE_VERTICAL) {
                            // every close one counts for the impact clock, so a far arrow listed first does not hide a near fireball
                            double impact = ProjectileHelper.ticksToClosest(projectile.position, projectile.velocity, mod.getPlayer().position());
                            // an arrow at 12 next to a ghast ball at 25 is still an arrow at 12, so not the min against one rule
                            _beatsBite |= BiteRules.shieldMayStart(true, impact, projectile.projectileType == LargeFireball.class);
                            if (impact < _impactTicks || _impactType == null) {
                                _impactTicks = impact;
                                _impactType = projectile.projectileType;
                                _impactDist = Math.sqrt(distSq);
                            }
                            _closeFireball |= projectile.projectileType == LargeFireball.class;
                            if (close) continue;
                            close = true;
                            // (a fight keeps walking at its target: no pause, no turning round to face the shooter)
                            // (perch_ball_no_stand: nor for a ghast's ball on a narrow stand over the sea, PerchBall)
                            if (!committed
                                    && mod.getClientBaritone().getPathingBehavior().isSafeToCancel()
                                    && !(projectile.projectileType == LargeFireball.class && onPerch(mod))) {
                                mod.getClientBaritone().getPathingBehavior().requestPause();
                                // (ghast_punch_aim: on the point of a ghast's ball that sends it back into the ghast, not on its feet. this
                                // look wins over punchGhastBall's ask for the ghast, LookBehavior.resolveCombat)
                                Vec3 sendBack = projectile.projectileType == LargeFireball.class ? ballLook(mod, projectile.position) : null;
                                if (sendBack != null) _ballLookAt = mod.getWorld().getGameTime();
                                LookHelper.lookAt(mod, sendBack != null ? sendBack : projectile.position);
                            }
                        }
                    }
                }
            }
        } catch (ConcurrentModificationException ignored) {
        }
        return close;
    }

    private static boolean hasShield(AltoClef mod) {
        return mod.getItemStorage().hasItem(Items.SHIELD) || mod.getItemStorage().hasItemInOffhand(Items.SHIELD);
    }

    // fight / flee / eat, worked out once per tick no matter how many things ask (the food chain asks a lot, needsToEat
    // is everywhere). the answer lives here because the hostile list and the reach rules do
    public CombatRules.Stance getCombatStance(AltoClef mod) {
        if (!AltoClef.inGame()) return CombatRules.Stance.CALM;
        snapshot(mod);
        return _stance;
    }

    // the whole picture, built once per game tick: the machine moves, and the stance and the crit counts follow from it
    private void snapshot(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (now == _snapshotTick) return;
        _snapshotTick = now;

        LocalPlayer player = mod.getPlayer();
        Creeper fusing = getClosestFusingCreeper(mod);
        double fuseDistance = fusing == null ? Double.POSITIVE_INFINITY : fusing.distanceTo(player);
        // the off switch: no commitments, mobs are scenery. the safety stays (fire, falls, the arrow shield, the aura at what
        // is on us), and the foes are still counted for the stance and the crits
        boolean enabled = Baritone.settings().altoMobDefense.value && Baritone.settings().altoKillOrAvoidAnnoyingHostiles.value
                && Baritone.settings().altoCommitCombat.value
                // (the night trip's stand down: nothing gets committed to up there, and one already held is let go of)
                && !NightSleepHook.standsDown(player.getHealth(), mod.getWorld().getGameTime());
        // the step goes first so a creeper that came back is a run on this same tick, not one tick of nobody at the wheel
        // (it reads the mode the machine left last tick, which is the one that had the wheel anyway)
        stepCreepers(mod, now, enabled);
        _brain.tick(mod, now, fuseDistance <= CombatRules.CREEPER_RANGE, enabled, _creeperStep.escalate());
        // a jump that lands short next to a mob has nobody to catch it, so while we're committed or sidestepping a creeper the
        // planner gets no jumps. a two tick stamp and not a flag, so it lapses on its own if this stops running
        if (_brain.mode() != CombatCommit.Mode.NONE || _creeperStep.active()) {
            AltoClefSettings.getInstance().noJumpsFor(now);
        }
        _stance = _brain.stance();
        _meleeNear = _brain.meleeNear();
        _meleeAround = _brain.meleeAround();
    }

    // the sneak the cap click holds. every way out of the step (and every stand down) has to let go of it
    private void dropCapSneak(AltoClef mod) {
        if (_capSneak) {
            _capSneak = false;
            mod.getInputControls().releaseOwnedBy(_capOwner);
        }
    }

    // the projectile shield was wanted this tick or last. the food chain reads this before mob defense has run for the tick, so last
    // tick's answer counts, and a stamp from before a world change (the clock went backwards) does not
    public boolean projectileDodging(AltoClef mod) {
        return Baritone.settings().altoMobDefense.value && BiteRules.dodgeHolds(mod.getWorld().getGameTime(), _dodgeTick);
    }
    // a creeper step is running: the crit module keeps its hands off the jump and the sprint until it is over
    public boolean creeperStepActive() {
        return Baritone.settings().altoMobDefense.value && _creeperStep.active();
    }

    // boxed in by a lit creeper: the shield is up or going up, or a block is going over our head. the food chain keeps its hands
    // off the use key for this (its release on the way out drops a raised shield, and a bite is no answer to a blast)
    public boolean creeperBoxedIn() {
        // (the snapshot does not run with mob defense off, so a step frozen mid way must not hold the food chain hostage)
        return Baritone.settings().altoMobDefense.value && _creeperStep.active()
                && (_creeperStep.cornered() || ((_capAbove || _capBeside != null) && !_capDone));
    }

    // one tick of putting a block in the cell over our head, clicked against the shaft wall beside it (or the roof). true =
    // still at it (equipping, aiming, or just clicked and waiting to see it land), false = nothing more to do here: it is there,
    // there is nothing to place or nothing to click, or the click was refused. same click as PlaceStationTask.aim
    private boolean placeCap(AltoClef mod) {
        if (_capBeside != null) return placeCell(mod, _capBeside, BESIDE_SUPPORT);
        LocalPlayer player = mod.getPlayer();
        // the cell over the top of the head, not feet + 2: standing on a slab the body reaches into that one
        return placeCell(mod, BlockPos.containing(player.getX(), player.getBoundingBox().maxY, player.getZ()).above(), CAP_SUPPORT);
    }

    // the cap clicks the shaft walls and then the roof. the wall beside us goes on the floor first: in a one wide tunnel the
    // side walls are grazing clicks that never pass the ray check, and the floor's top face one block ahead is in plain view
    private static final Direction[] CAP_SUPPORT = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};
    private static final Direction[] BESIDE_SUPPORT = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};

    private boolean placeCell(AltoClef mod, BlockPos cell, Direction[] supportOrder) {
        LocalPlayer player = mod.getPlayer();
        Level level = mod.getWorld();
        if (!level.getBlockState(cell).canBeReplaced()) {
            _capDone = true;
            _capPlaced = true;
            return false;
        }
        Item[] blocks = capBlocks(mod);
        if (blocks.length == 0) {
            _capDone = true;
            return false;
        }
        // which neighbour of the cell has a sturdy, dry face to click: the four shaft walls, then the roof
        Direction clickFace = null;
        BlockPos support = null;
        for (Direction d : supportOrder) {
            BlockPos n = cell.relative(d);
            Direction face = d.getOpposite();
            if (level.getFluidState(n).isEmpty()
                    && adris.altoclef.tasks.speedrun.gamer.tasks.CornerWallTask.takesBlock(level, n, face)) {
                support = n;
                clickFace = face;
                break;
            }
        }
        if (support == null) {
            _capDone = true;
            return false;
        }
        // sneak goes down a tick before the click, the equip tick is that tick
        _capSneak = true;
        mod.getInputControls().hold(Input.SNEAK, _capOwner);
        if (!StorageHelper.isEquipped(mod, blocks)) {
            mod.getSlotHandler().forceEquipItem(blocks, true);
            return true;
        }
        Vec3 face = Vec3.atCenterOf(support).add(clickFace.getStepX() * 0.5, clickFace.getStepY() * 0.5, clickFace.getStepZ() * 0.5);
        mod.getClientBaritone().getPathingBehavior().requestPause();
        LookHelper.lookAt(mod, face);
        // our own ray along the look we just set, the crosshair is a frame behind it
        HitResult hit = RayTraceUtils.rayTraceTowards(player, LookHelper.getLookRotation(player), 4.5);
        // (wall_through_grass) or on the grass in the cell, where the block goes just the same
        if (!(hit instanceof BlockHitResult bhit) || (!bhit.getBlockPos().equals(support) || bhit.getDirection() != clickFace)
                && !adris.altoclef.tasks.speedrun.gamer.tasks.CornerWallTask.throughGrass(player, level, cell, bhit.getBlockPos())) {
            return true;
        }
        InteractionResult result = Minecraft.getInstance().gameMode.useItemOn(player, InteractionHand.MAIN_HAND, bhit);
        if (result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            // the block shows up next tick, and then the cell is not replaceable and we are done
            return true;
        }
        _capDone = true;
        return false;
    }

    // the first block in the bag that is ours to throw away and stays where it is put. sand and gravel are on the throwaway
    // list and would land on our head
    private static Item[] capBlocks(AltoClef mod) {
        for (Item item : AltoSettings.getThrowawayItems(mod, true)) {
            if (item instanceof BlockItem block && !(block.getBlock() instanceof FallingBlock) && mod.getItemStorage().hasItem(item)) {
                return new Item[]{item};
            }
        }
        return new Item[0];
    }

    // the creeper preempt moves once per tick too, wheel or not, so its 2.5 s clock is a real 2.5 s
    private void stepCreepers(AltoClef mod, long now, boolean enabled) {
        LocalPlayer player = mod.getPlayer();
        Dimension dimension = WorldHelper.getCurrentDimension();
        if (player != _creeperPlayer || dimension != _creeperDimension) {
            _creeperStep.reset();
            _creeperPlayer = player;
            _creeperDimension = dimension;
        }
        // on a perch the step would walk us off the pillar (and a creeper that close is the perch's rules to call off), so it never
        // starts and one that was running ends here, cap and all
        if (_brain.perching()) {
            _creeperStep.reset();
            _capSince = Long.MIN_VALUE;
            _capDone = false;
            _capPlaced = false;
            _capBeside = null;
            _capCreeper = -1;
            _capAbove = false;
            _creeperNoHeading = false;
            dropCapSneak(mod);
            return;
        }
        CombatCommit.Mode mode = _brain.mode();
        boolean running = mode == CombatCommit.Mode.RUN;
        List<CreeperStep.Seen> seen = new ArrayList<>();
        List<int[]> ahead = null;
        try {
            for (Creeper creeper : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (!creeper.isAlive()) continue;
                double distance = creeper.distanceTo(player);
                // the one we hold stays in the list further out, or it reads as gone the moment the step gets us to 8
                if (distance > CreeperStep.PATH_RANGE && !(_creeperStep.active() && creeper.getId() == _creeperStep.creeperId()
                        && distance <= CreeperStep.PATH_RANGE + 4)) continue;
                // swell dir and ignited are both synced to the client, so the fuse counts from its very first tick
                boolean lit = creeper.getSwellDir() > 0 || creeper.isIgnited();
                boolean pathNear = false;
                // a run only steps for its own path walking into one, close or not (see CreeperStep.step)
                if (lit && (running || distance > CreeperStep.TRIGGER)) {
                    if (ahead == null) ahead = pathAhead(mod, running);
                    pathNear = CreeperStep.pathPassesNear(creeper.getX(), creeper.getY(), creeper.getZ(), ahead);
                }
                // swell progress above zero = the fuse still has charge, even when it is deflating (swell dir -1)
                seen.add(new CreeperStep.Seen(creeper.getId(), lit, distance, pathNear, lit || creeper.getSwelling(1) > 0.001f,
                        CreeperStep.inView(creeper.getY() - player.getY(), creeper.hasLineOfSight(player)), creeper.getSwelling(1) * 28));
            }
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
            // same weirdness as getClosestFusingCreeper. a tick with no creepers ends a step, the next tick starts it again
            seen.clear();
        }
        boolean hasShield = hasShield(mod);
        boolean potions = mod.getEntityTracker().entityFound(ThrownSplashPotion.class, ThrownLingeringPotion.class);
        boolean cooldown = player.getCooldowns().isOnCooldown(new ItemStack(StorageHelper.getItemStackInSlot(PlayerSlot.OFFHAND_SLOT).getItem()));
        boolean shieldReady = hasShield && !potions && !cooldown;
        boolean noHeading = noWayOut(mod, seen);
        CreeperStep.Event event = _creeperStep.step(now, seen, shieldReady, mode, enabled, noHeading);
        String turned = _creeperStep.takeTurned();
        if (turned != null) Debug.logInternal("combat: " + turned);
        // (a step that starts boxed in comes back as CORNERED, it is still the start of the step)
        // (the buddy's fork: with what the shield did, a shield that was never once raised in seventy game minutes of creepers
        // and skeletons, its durability still 336 at the death, said nothing of why, the runner, 2 Nov 2026)
        if ((event == CreeperStep.Event.START || event == CreeperStep.Event.CORNERED) && _creeperStep.shouldLog()) {
            String shield = event == CreeperStep.Event.CORNERED ? "shield up"
                    : !hasShield ? "no shield" : potions ? "shield not up: potions about" : cooldown ? "shield not up: cooldown" : "shield ready, stepping";
            Debug.logInternal(CombatLog.creeperStep(dimension, _creeperStep.startedAt()) + " [" + shield + ", " + mode + "]");
        } else if (event == CreeperStep.Event.CORNERED) {
            Debug.logInternal("combat: [" + dimension.name().toLowerCase(java.util.Locale.ROOT) + "] creeper held, shield up at "
                    + Math.round(_creeperStep.startedAt()) + " [" + mode + "]");
        }
        // the cap's clock runs from the step's first tick, and a creeper that is gone resets it
        if (!_creeperStep.active() || _capCreeper != _creeperStep.creeperId()) {
            _capSince = Long.MIN_VALUE;
            _capDone = false;
            _capPlaced = false;
            _capBeside = null;
            _capCreeper = _creeperStep.active() ? _creeperStep.creeperId() : -1;
            dropCapSneak(mod);
        }
        _capAbove = false;
        if (_creeperStep.active() && noHeading) {
            Entity held = mod.getWorld().getEntity(_creeperStep.creeperId());
            _capAbove = held != null && CreeperCap.creeperAbove(true, held.getY() - player.getY(),
                    Math.hypot(held.getX() - player.getX(), held.getZ() - player.getZ()));
        }
        _creeperNoHeading = noHeading;
        // a way out opened before the block went up: nobody needs the wall
        if (!noHeading && !_capPlaced) _capBeside = null;
        // no way out and the creeper down the tunnel with us: a wall beside us, picked once per step
        if (_creeperStep.active() && noHeading && !_capAbove && _capBeside == null && !_capDone) {
            Entity held = mod.getWorld().getEntity(_creeperStep.creeperId());
            _capBeside = held == null ? null : besideTarget(mod, held);
        }
        // the cap's share of the fuse counts from the first tick there is something to cap (we may have been in the air
        // for the start of the step, and then there was no answer to give)
        if ((_capAbove || _capBeside != null) && _capSince == Long.MIN_VALUE) _capSince = now;
        // out of time: the shield has it, and the food chain gets its hands back if there is no shield
        if (_capSince != Long.MIN_VALUE && !CreeperCap.inWindow(GameClock.since(_capSince, now))) _capDone = true;
    }

    // the cell for the wall beside us, or null when there is no point: only a cell a block can still go in, with nobody
    // standing in it. whether there is anything to click on is placeCell's problem
    private BlockPos besideTarget(AltoClef mod, Entity creeper) {
        LocalPlayer player = mod.getPlayer();
        Level level = mod.getWorld();
        int[] off = CreeperCap.besideCell(true, creeper.getX() - player.getX(), player.getY(), creeper.getY(),
                creeper.getZ() - player.getZ());
        if (off == null) return null;
        BlockPos cell = player.blockPosition().offset(off[0], off[1], off[2]);
        if (!level.getBlockState(cell).canBeReplaced()
                || !level.isUnobstructed(Blocks.STONE.defaultBlockState(), cell, CollisionContext.of(player))) {
            return null;
        }
        return cell;
    }

    // the same question CreeperStepTask asks before it sprints: is there anywhere to run. asked about the creeper the step
    // holds, or the nearest one inside TRIGGER when there is no step yet, with every other lit or close one counted in the
    // heading. airborne is nobody's answer (the task keeps what it was doing there too)
    private boolean noWayOut(AltoClef mod, List<CreeperStep.Seen> seen) {
        LocalPlayer player = mod.getPlayer();
        if (!player.onGround() && !player.isInWater()) return false;
        int id = -1;
        double best = Double.POSITIVE_INFINITY;
        for (CreeperStep.Seen s : seen) {
            boolean ask = _creeperStep.active() ? s.id() == _creeperStep.creeperId()
                    : s.distance() <= CreeperStep.TRIGGER && CreeperStep.triggers(s) && s.distance() < best;
            if (ask) {
                id = s.id();
                best = s.distance();
            }
        }
        if (id < 0) return false;
        Entity creeper = mod.getWorld().getEntity(id);
        if (creeper == null) return false;
        return CreeperEscape.choose(player.getX(), player.getY(), player.getZ(), CreeperStepTask.threats(mod, creeper),
                CreeperStepTask.cells(mod.getWorld())) == null;
    }

    // the next few nodes of the path we are walking, as block corners. empty when nothing is pathing. skipCurrent leaves out
    // the node we are standing on: for a run that only asks where it is going, and we stand next to the creeper either way
    private static List<int[]> pathAhead(AltoClef mod, boolean skipCurrent) {
        List<int[]> nodes = new ArrayList<>();
        IPathExecutor current = mod.getClientBaritone().getPathingBehavior().getCurrent();
        if (current == null) return nodes;
        IPath path = current.getPath();
        List<BetterBlockPos> positions = path.positions();
        int from = Math.max(0, current.getPosition()) + (skipCurrent ? 1 : 0);
        for (int i = from; i < positions.size() && i <= from + CreeperStep.PATH_LOOKAHEAD; i++) {
            BetterBlockPos p = positions.get(i);
            nodes.add(new int[]{p.x, p.y, p.z});
        }
        return nodes;
    }

    // a shooter has a line on us right now (the heal meal does not sit down in front of one)
    public boolean isShotAt(AltoClef mod) {
        if (!AltoClef.inGame()) return false;
        snapshot(mod);
        return _brain.shotAt();
    }

    // melee mobs we are dealing with within contact range, and within the swarm range
    public int meleeNear(AltoClef mod) {
        if (!AltoClef.inGame()) return 0;
        snapshot(mod);
        return _meleeNear;
    }

    public int meleeAround(AltoClef mod) {
        if (!AltoClef.inGame()) return 0;
        snapshot(mod);
        return _meleeAround;
    }

    public void setForceFieldRange(double range) {
        _killAura.setRange(range);
    }

    public void resetForceField() {
        _killAura.setRange(Double.POSITIVE_INFINITY);
    }

    @Override
    public boolean isActive() {
        // We're always checking for mobs
        return true;
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {
        // this used to be "i guess we move on?" which is the whole bug: the finished task stayed installed, never ticked,
        // and the priority it was started with kept the wheel for over a minute. let go of it properly
        Task done = _mainTask;
        _mainTask = null;
        if (done != null) done.stop(mod);
    }

    @Override
    public String getName() {
        return "Mob Defense";
    }

    @Override
    public String getHudName() {
        return "Defending";
    }
}
