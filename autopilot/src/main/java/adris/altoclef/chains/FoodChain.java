package adris.altoclef.chains;

import baritone.Baritone;
import adris.altoclef.AltoClef;
import adris.altoclef.AltoSettings;
import adris.altoclef.Debug;
import adris.altoclef.tasks.resources.CollectFoodTask;
import adris.altoclef.tasks.speedrun.DragonBreathTracker;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.util.helpers.*;
import adris.altoclef.util.slots.PlayerSlot;
import baritone.api.utils.input.Input;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import baritone.api.utils.Pair;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import adris.altoclef.util.slots.Slot;

@SuppressWarnings("OptionalUsedAsFieldOrParameterType")
public class FoodChain extends SingleTaskChain {
    private static FoodChainConfig _config;
    private static boolean _hasFood;

    static {
        ConfigHelper.loadConfig("configs/food_chain_settings.json", FoodChainConfig::new, FoodChainConfig.class, newConfig -> _config = newConfig);
    }

    private final DragonBreathTracker _dragonBreathTracker = new DragonBreathTracker();
    private boolean _isTryingToEat = false;
    private boolean _requestFillup = false;
    private boolean _needsFood = false;
    private Optional<Item> _cachedPerfectFood = Optional.empty();
    private static final int FOOD_RECALC_TICKS = 10;
    private int _cachedFoodScore = 0;
    private int _foodCalcAge = FOOD_RECALC_TICKS;
    private int _lastFoodHunger = -1;
    private float _lastFoodSaturation = -1;
    private float _lastFoodHealth = -1;
    private boolean shouldStop = false;
    private boolean _eatBlocked = false;
    // where the fillup latch stops. a full bar for any meal the older rules asked for, the regen line for one that only the heal
    // rule wanted (hurt, hunger under 18): that is the point of the meal, the rest is food spent for nothing
    private int _fillTo = 20;
    // what we are chewing and how things stood when the bite started, so the log line can say what a meal was for
    private Item _bite;
    // the food the current meal picked, see FoodSelector.latch
    private Item _mealFood;
    private int _biteCount = -1;
    private int _biteHunger;
    private float _biteSaturation;
    private float _biteHealth;
    // BiteRules has the rules, these are what the chain remembers between ticks: whether we hold the use key, whether the
    // meal began standing (and so the pause is ours until stopEat), and the counters for the log lines
    private final BiteRules.Waiting _waiting = new BiteRules.Waiting();
    private final BiteRules.UseWatch _useWatch = new BiteRules.UseWatch();
    // (Tuning meal_hand_hold) the bites cut off before the swallow, for the back off when the hand is taken again and again
    private final BiteRules.CutWatch _cutWatch = new BiteRules.CutWatch();
    private boolean _biting = false;
    private boolean _standing = false;
    // the starving escape is on: this meal is eaten on the move, no matter what the table says, until stopEat
    private boolean _onTheMove = false;
    // the last hit by something with a body (a mob, an arrow), and when. getLastDamageSource forgets after 40 ticks and
    // is replaced by a poison tick, this keeps the hit. a fresh source object is a fresh hit, same as the combat log goes by
    private DamageSource _hitSource;
    private long _hitAt = Long.MIN_VALUE;
    // the same, minus arrows and fireballs: only a hit in contact ends a standing meal (BiteRules.contactHit)
    private long _contactHitAt = Long.MIN_VALUE;
    private LocalPlayer _hitPlayer;
    // the rule said not now this tick (somebody just hit us): needsToEat() keeps its mouth shut about it
    private boolean _notNow = false;
    // the "use did not start" line is for the first press of a stuck bite, not every lap of the back off
    private boolean _stuckLogged = false;
    // (Tuning fire_drink_hold, FireDrink) the last game tick a drink for a burn was pressed; the cut watch of such a drink, for
    // its line; and whether this drink has said already that a swap of the hand was refused
    private long _fireDrinkAt = Long.MIN_VALUE;
    // (fire_drink_edge) the last tick an edge in a blaze's sight asked for the drink
    private long _exposedAt = Long.MIN_VALUE;
    private final FireDrink.Cuts _fireCuts = new FireDrink.Cuts();
    private boolean _handKeptSaid = false;
    // (Tuning fire_drink_gap, FireDrink.burnLately) the last game tick the buddy burned (in lava or on fire)
    private long _burnAt = Long.MIN_VALUE;
    // (Tuning fire_drink_exposed) the last log line of an edge drink, one in ten seconds
    private long _exposedSaidAt = Long.MIN_VALUE / 2;
    // (Tuning drink_hold_contact) when the hold's line last went out
    private long _contactSaidAt = Long.MIN_VALUE / 2;

    private final AltoClef _mod;

    public FoodChain(TaskRunner runner) {
        super(runner);
        _mod = runner.getMod();
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {
        // Nothing.
    }

    // once a tick that the eat branch wants to chew. BiteRules says whether that is now: outside a fight a bite only starts
    // standing, because chewing is a 0.2 move multiplier and no movement knows about it
    private void tryEat(AltoClef mod, Item food, boolean avoidInteractable) {
        if (_useWatch.backingOff()) {
            // the use would not start, leave it be for a bit (the path walks on, the key is up)
            stopEat(mod);
            return;
        }
        // a last meal that is still putting the shield back is not a bite, finish that before we judge anything
        if (_isTryingToEat && !_biting) {
            stopEat(mod);
        }
        BiteRules.Scene scene = scene(mod);
        BiteRules.Verdict verdict = BiteRules.verdict(scene);
        if (verdict == BiteRules.Verdict.WAIT) {
            verdict = starvingEscape(mod, scene);
        }
        boolean waiting = verdict == BiteRules.Verdict.ASK_STOP || verdict == BiteRules.Verdict.WAIT;
        String line = _waiting.tick(verdict, waiting ? BiteRules.why(scene) : null);
        if (line != null) {
            Debug.logInternal(line);
        }
        switch (verdict) {
            // nothing but the pause: a slot swap now would fight the tool the path is using, and the use key would
            // freeze the clicks it needs. the latch is only granted at a tick where the movement says it is safe
            case ASK_STOP -> mod.getClientBaritone().getPathingBehavior().requestPause();
            case NOT_NOW -> {
                // key up, muzzle off, no pause: the path moves this very tick, and the fight code decides what happens next
                _notNow = true;
                stopEat(mod);
            }
            case WAIT -> {
                // a container left open is how the old code ate too: looking at the screen closes it (or puts the cursor
                // away), and then the bite can start. the player's own inventory is the task's to close
                if (scene.screen() && !(mod.getPlayer().containerMenu instanceof InventoryMenu)) {
                    LookHelper.tryAvoidingInteractable(mod);
                }
            }
            case EAT_NOW -> {
                // asked again every tick of the meal, like the shield does, so one stop covers every bite of a fillup.
                // with nothing pathing there is nothing to pause, and a latch with nobody to grant it just sits there
                // until some later path trips over it
                _standing = true;
                if (scene.pathLive()) mod.getClientBaritone().getPathingBehavior().requestPause();
                if (avoidInteractable) LookHelper.tryAvoidingInteractable(mod);
                startEat(mod, food);
            }
            case CHEW_ON_THE_MOVE -> {
                // the fight owns the wheel and the legs. no pause here, ever: it must not hold us still under a mob
                _standing = false;
                if (avoidInteractable) LookHelper.tryAvoidingInteractable(mod);
                startEat(mod, food);
            }
        }
    }

    // a swim or a boat ride can outlast any hunger bar. after long enough of that and starving, the bite goes ahead on the
    // move, the same way a fight's does (the combat path of the rule). never in the air or on a ladder, those end soon
    private BiteRules.Verdict starvingEscape(AltoClef mod, BiteRules.Scene scene) {
        LocalPlayer player = mod.getPlayer();
        String why = BiteRules.why(scene);
        int hunger = player.getFoodData().getFoodLevel();
        if (!BiteRules.starvingEscape(_waiting.ticks(), hunger, player.getHealth(), why, boatBite())) {
            return BiteRules.Verdict.WAIT;
        }
        _onTheMove = true;
        Debug.logInternal("food: no safe stop for " + _waiting.ticks() + "t, eating on the move (" + why + ")");
        return BiteRules.Verdict.CHEW_ON_THE_MOVE;
    }

    private void noteHit(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (player == null) return;
        if (player != _hitPlayer) {
            _hitPlayer = player;
            _hitSource = null;
            _hitAt = Long.MIN_VALUE;
            _contactHitAt = Long.MIN_VALUE;
        }
        DamageSource source = player.getLastDamageSource();
        if (source == null || source == _hitSource) return;
        _hitSource = source;
        long now = mod.getWorld().getGameTime();
        boolean attacker = source.getEntity() != null;
        boolean direct = source.getDirectEntity() != null;
        if (BiteRules.entityHit(attacker, direct)) {
            _hitAt = now;
        }
        if (BiteRules.contactHit(attacker, direct, source.getDirectEntity() instanceof Projectile)) {
            _contactHitAt = now;
        }
    }

    // ticks since a mob or an arrow last hit us, Integer.MAX_VALUE for never. the nether death trip's walk reads it
    public int ticksSinceBodyHit(AltoClef mod) {
        return age(mod, _hitAt);
    }

    // the bite's own clock: arrows and fireballs left out
    private int hitAge(AltoClef mod) {
        return age(mod, _contactHitAt);
    }

    // a bite is going (the shield asks, it does not want to yank the food out of the hand under it)
    public boolean biting() {
        return _biting;
    }

    private static int age(AltoClef mod, long at) {
        if (at == Long.MIN_VALUE) return BiteRules.NO_HIT;
        return (int) Math.max(Math.min(mod.getWorld().getGameTime() - at, BiteRules.NO_HIT - 1L), Integer.MIN_VALUE);
    }

    private BiteRules.Scene scene(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        Baritone baritone = mod.getClientBaritone();
        // a search that has not landed yet counts: the bot is standing between segments and about to walk
        boolean hasCurrent = baritone.getPathingBehavior().getCurrent() != null;
        boolean pathLive = hasCurrent || baritone.getPathingBehavior().getInProgress().isPresent();
        MobDefenseChain defense = mod.getMobDefenseChain();
        // a committed run or fight, or a stance that is not calm (the quick bite and the gapple live there)
        boolean combat = defense != null && (defense.combatMode() != CombatCommit.Mode.NONE || stance(mod) != CombatRules.Stance.CALM);
        // (an escape in progress rides the same road as a fight's meal until it is done: no pause, no standing)
        return new BiteRules.Scene(combat || _onTheMove, _biting, Minecraft.getInstance().gui.screen() != null, player.onGround(), player.isInWater(),
                player.onClimbable(), player.isPassenger(), player.getDeltaMovement().horizontalDistance(), pathLive,
                hasCurrent && !baritone.getPathingBehavior().isPathing(), baritone.getPathingBehavior().isSafeToCancel(), hitAge(mod));
    }

    // a potion that gives fire resistance, short or long
    static boolean isFireRes(ItemStack stack) {
        if (!stack.is(Items.POTION)) return false;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.is(MobEffects.FIRE_RESISTANCE)) return true;
        }
        return false;
    }

    // (Tuning drink_hotbar_first) the hotbar slot (0 to 8) of a fire resistance potion, -1 with none there
    private static int fireResHotbar(AltoClef mod) {
        var inventory = mod.getPlayer().getInventory();
        for (int i = 0; i < 9; i++) {
            if (isFireRes(inventory.getItem(i))) return i;
        }
        return -1;
    }

    private static Optional<Slot> fireResSlot(AltoClef mod) {
        for (Slot slot : mod.getItemStorage().getSlotsWithItemScreen(Items.POTION)) {
            if (isFireRes(StorageHelper.getItemStackInSlot(slot))) return Optional.of(slot);
        }
        return Optional.empty();
    }

    // a fire resistance drink that is to go down: the mob defense stands down for it (FireDrink.standDown), its shields,
    // swings and weapon swaps cut the drink. in lava (the drink waits while blocking, and the shield keys are not ours to let
    // go: a buddy in lava with the potion in the bag never drank), and with Tuning fire_drink_hold on fire out of it too
    public boolean drinkFirst(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (player == null) return false;
        boolean on = FireDrink.on();
        boolean inLava = player.isInLava();
        boolean onFire = player.isOnFire();
        // (the bag and the blazes are read only where the answer can be yes)
        if (!inLava && !(on && onFire)) return false;
        boolean boxedIn = mod.getMobDefenseChain() != null && mod.getMobDefenseChain().creeperBoxedIn();
        return FireDrink.standDown(on, inLava, onFire, wantsFireRes(mod), _useWatch.backingOff(), boxedIn);
    }

    // (Tuning fire_drink_hold) a drink for a burn is under way (FireDrink.holds): needsToEat() says busy, so the aura, the kill
    // tasks and the slot handler keep their hands off it, and the holds for the blazes are not asked again
    public boolean fireDrinkHolds() {
        LocalPlayer player = _mod == null ? null : _mod.getPlayer();
        if (player == null || _mod.getWorld() == null || !FireDrink.on()) return false;
        long now = _mod.getWorld().getGameTime();
        return FireDrink.holds(true, FireDrink.pressedLately(true, now, _fireDrinkAt), usingFireRes(player),
                burnLately(player, now), _useWatch.backingOff());
    }

    // (Tuning fire_drink_gap) the burn now or within FireDrink.BURN_GAP ticks; a burn now is stamped. read by the chains that
    // ask before this one's turn too, so the stamp is the tick's whoever asks first
    private boolean burnLately(LocalPlayer player, long now) {
        boolean burning = FireDrink.burning(player.isInLava(), player.isOnFire());
        if (burning) _burnAt = now;
        return FireDrink.burnLately(FireDrink.gapOn(), burning, now, _burnAt);
    }

    // (Tuning fire_drink_gap) a drink for a burn under way (pressed lately or the potion in use) while the burn is lately: the
    // gap in the on-fire flag between a fire block's hits does not end it
    private boolean drinkInGap(LocalPlayer player, long now) {
        if (!FireDrink.gapOn()) return false;
        boolean underWay = FireDrink.pressedLately(true, now, _fireDrinkAt) || usingFireRes(player);
        return underWay && burnLately(player, now);
    }

    private static boolean usingFireRes(LocalPlayer player) {
        return player.isUsingItem() && isFireRes(player.getUseItem());
    }

    // (Tuning fire_drink_hold) the slot handler refused a swap of the hand for the drink: said once a drink
    public void noteHandKept(Item refused) {
        if (_handKeptSaid) return;
        _handKeptSaid = true;
        Debug.logInternal("food: the hand kept for the fire drink, a swap to " + BuiltInRegistries.ITEM.getKey(refused).getPath() + " refused");
    }

    private boolean wantsFireRes(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        // (zp_pack_run_wheel) not on a run from an angry pack: chewing speed is no run
        if (mod.getMobDefenseChain() != null && mod.getMobDefenseChain().packRun(mod)) return false;
        boolean has = isFireRes(player.getMainHandItem()) || fireResSlot(mod).isPresent();
        if (!has) return false;
        MobEffectInstance effect = player.getEffect(MobEffects.FIRE_RESISTANCE);
        double blaze = mod.getEntityTracker().getClosestEntity(player.position(), Blaze.class)
                .map(b -> (double) b.distanceTo(player)).orElse(Double.POSITIVE_INFINITY);
        // (the buddy's fork: a drink a task asked for counts as the fire, FireRes.ask: the brew box's potion goes down inside)
        long now = mod.getWorld().getGameTime();
        boolean asked = adris.altoclef.util.helpers.FireRes.asked(now);
        // (Tuning fire_drink_exposed, steering 217) a blaze in range with a line to us while we stand at an edge over lava or a
        // drop: the effect takes the fireball's push too. the cell scan only once a blaze sees us and nothing else says drink
        int left = effect == null ? 0 : effect.getDuration();
        boolean exposed = !player.isOnFire() && !asked && left <= FireResRules.REDRINK_TICKS && exposedToBlaze(mod, player);
        // (Tuning fire_drink_edge: that drink, once at the mouth, goes on though the step down took the edge or the sight away)
        if (exposed) _exposedAt = now;
        else exposed = !player.isOnFire() && !asked && left <= FireResRules.REDRINK_TICKS
                && FireDrink.edgeHolds(FireDrink.edgeOn(), usingFireRes(player), now, _exposedAt);
        // (Tuning fire_drink_gap: a drink under way for a burn goes on through a gap in the on-fire flag)
        boolean gap = !player.isOnFire() && drinkInGap(player, now);
        if (!FireResRules.wantsToDrink(true, left, player.isOnFire() || asked || exposed || gap, blaze)) return false;
        // (Tuning fire_drink_hold: a drink for a burn under way goes on to its end, the holds below are not asked again)
        if (FireDrink.skipsHolds(FireDrink.on(), fireDrinkHolds())) return true;
        // (steering 217: the holds below keep a potion for the spawner; at an edge in a blaze's sight it is needed now)
        if (exposed) {
            if (now - _exposedSaidAt > 200) {
                _exposedSaidAt = now;
                Debug.logInternal(String.format(java.util.Locale.ROOT, "food: fire resistance at an edge, a blaze %.0f off has a line to us", blaze));
            }
            return true;
        }
        // (Tuning drink_hold_contact, a fix of 3 Dec 2026) a melee foe on us holds the drink; in lava, burning and the edge above
        // still drink (the holds before this one)
        if (contactHold(mod, player, now, left)) return false;
        // (the buddy's fork, Tuning fr_trade_hold, off by default: the traded potion, merely on fire on the way, waits for the
        // blazes; in lava or low on health it goes down)
        // (Tuning box_home, off by default: any potion waits for the first blaze in the box, FireRes.holdsForBox)
        // (Tuning fr_hold, off by default: any potion, the kit's too, waits as the traded one, FireRes.holdsAny)
        return !adris.altoclef.util.helpers.FireRes.holdsTraded(player, blaze, asked, now)
                && !adris.altoclef.util.helpers.FireRes.holdsForBox(player, blaze, asked, now)
                && !adris.altoclef.util.helpers.FireRes.holdsAny(player, blaze, asked, now)
                // (Tuning route_hold: any potion waits while the route's phase 3 runs, FireRes.holdsRoute)
                && !adris.altoclef.util.helpers.FireRes.holdsRoute(player, blaze, asked, now);
    }

    // (Tuning drink_hold_contact, FireResRules.contactHolds) the nearest melee foe within CONTACT_HOLD with a line, or within
    // RUN_HOLD during a committed run: the drink waits, and one under way is let go (the shield and the speed come back). the
    // ray only for one close enough to matter. in an anchor death the drink went down with a wither skeleton at 0.9: 1.6 s at
    // a fifth of the speed, no shield
    private boolean contactHold(AltoClef mod, LocalPlayer player, long now, int left) {
        if (Tuning.get(FireResRules.CONTACT_SWITCH, 0) <= 0 || mod.getMobDefenseChain() == null) return false;
        net.minecraft.world.entity.Mob melee = mod.getMobDefenseChain().nearestMeleeFoe();
        if (melee == null || !melee.isAlive()) return false;
        double d = melee.distanceTo(player);
        boolean running = mod.getMobDefenseChain().combatMode() == CombatCommit.Mode.RUN;
        if (d > (running ? FireResRules.RUN_HOLD : FireResRules.CONTACT_HOLD)) return false;
        boolean sees = d <= FireResRules.CONTACT_HOLD && player.hasLineOfSight(melee);
        // (Tuning drink_hold_effect: a burn under an effect that still runs hurts nothing, so it does not press the drink)
        boolean burn = FireResRules.burnPresses(Tuning.get(FireResRules.EFFECT_SWITCH, 0) > 0, player.isOnFire(), left);
        if (!FireResRules.contactHolds(true, player.isInLava(), burn, false, running, d, sees)) return false;
        if (now - _contactSaidAt > 100 || now < _contactSaidAt) {
            _contactSaidAt = now;
            Debug.logInternal(String.format(java.util.Locale.ROOT, "food: fire resistance held: melee %s within %.1f%s%s",
                    MobReachability.shortName(melee), d, running ? " (running)" : "",
                    player.isOnFire() ? ", burning with " + left + " ticks of it left" : ""));
        }
        return true;
    }

    // (Tuning fire_drink_exposed, steering 217) a live blaze within FireResRules.EXPOSED_RANGE with a clear line to our eyes, and
    // lava or a lethal drop within a knock of our feet (LavaShore.edgeNear, the edge the fights step back from)
    private static boolean exposedToBlaze(AltoClef mod, LocalPlayer player) {
        if (Tuning.get(FireResRules.EXPOSED_SWITCH, 0) <= 0 || mod.getClientBaritone().bsi == null) return false;
        double near = Double.POSITIVE_INFINITY;
        for (Blaze b : mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
            if (!b.isAlive()) continue;
            double d = b.distanceTo(player);
            if (d < near && d <= FireResRules.EXPOSED_RANGE && player.hasLineOfSight(b)) near = d;
        }
        if (near == Double.POSITIVE_INFINITY) return false;
        boolean edge = LavaShore.edgeNear(baritone.pathing.movement.CliffAvoidance.of(mod.getClientBaritone().bsi),
                player.getX(), player.getY(), player.getZ());
        return FireResRules.exposed(true, near, true, edge);
    }

    // the drink: no stop asked for and no hit rules, the same press and watch as a bite. a screen still keeps the use key from
    // starting anything, so that waits
    private void tryDrink(AltoClef mod) {
        if (_useWatch.backingOff()) {
            stopEat(mod);
            return;
        }
        if (_isTryingToEat && !_biting) stopEat(mod);
        if (Minecraft.getInstance().gui.screen() != null && !(mod.getPlayer().containerMenu instanceof InventoryMenu)) {
            LookHelper.tryAvoidingInteractable(mod);
            return;
        }
        _standing = false;
        // (Tuning fire_drink_hold) a press for a burn: the hand and the use key are the drink's till it ends (FireDrink)
        LocalPlayer player = mod.getPlayer();
        if (FireDrink.on() && (FireDrink.burning(player.isInLava(), player.isOnFire())
                || drinkInGap(player, mod.getWorld().getGameTime()))) {
            long now = mod.getWorld().getGameTime();
            if (!FireDrink.pressedLately(true, now, _fireDrinkAt)) _handKeptSaid = false;
            _fireDrinkAt = now;
            watchFireCut(mod, player, now);
        } else {
            _fireCuts.clear();
        }
        // (Tuning drink_look_away, a fix, on) a block that opens or works when clicked takes the press before the potion does: the
        // brewing stand the potions came from opened at each press and no drink began (anchor run 113, 18 Dec 2026)
        if (Tuning.get("drink_look_away", 0) > 0) LookHelper.tryAvoidingInteractable(mod);
        startEat(mod, Items.POTION);
    }

    // a drink for a burn cut short says what had the hand then (the cut was silent: four or five starts in 5 s and no line on
    // why). read before the potion is selected again this tick
    private void watchFireCut(AltoClef mod, LocalPlayer player, long now) {
        if (!_fireCuts.step(usingFireRes(player), player.getUseItemRemainingTicks(), now)) return;
        var wheel = mod.getTaskRunner().getCurrentTaskChain();
        Debug.logInternal(String.format(java.util.Locale.ROOT, "food: the fire drink was cut with %d ticks to go (hand %s, use key %s, blocking %s, in lava %s, wheel %s)",
                _fireCuts.left(), BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).getPath(),
                mod.getInputControls().isHeldDown(Input.CLICK_RIGHT) ? "down" : "up", player.isBlocking(), player.isInLava(),
                wheel == null ? "none" : wheel.getName()));
    }

    private void startEat(AltoClef mod, Item food) {
        //Debug.logInternal("EATING " + toUse.getTranslationKey() + " : " + test);
        // a stale server side use (a shield that broke while up) would swallow the bite's press. letting go first is free
        if (!_isTryingToEat && !mod.getPlayer().isUsingItem()) {
            mod.getController().releaseUsingItem(mod.getPlayer());
        }
        _isTryingToEat = true;
        // (a drink is one swallow, not a meal to top up)
        if (food != Items.POTION) _requestFillup = true;
        // (the gapple meal is not a pick, it never gets latched)
        if (_mealFood == null && _cachedPerfectFood.isPresent() && _cachedPerfectFood.get() == food) _mealFood = food;
        if (food != _bite) {
            snapshotBite(mod, food);
        }
        if (food == Items.POTION) {
            // the stack by what is in it: a bag can hold more than one kind of potion
            // (the buddy's fork, Tuning drink_hotbar_first, on, a fix: a fire resistance potion already in the hotbar is selected,
            // never one from the bag swapped over it. the bag's first potion went into the hotbar each tick the hand held
            // something else, the one there went back to the bag, and each swap broke the drink off: with five traded potions
            // 76 swaps in 4 s and no swallow, fireballed (box 2's drankjes smoke, 10 Nov 2026); the brew's three the same)
            if (!isFireRes(mod.getPlayer().getMainHandItem())) {
                int inHotbar = adris.altoclef.util.helpers.Tuning.get("drink_hotbar_first", 1) > 0 ? fireResHotbar(mod) : -1;
                if (inHotbar >= 0) mod.getPlayer().getInventory().setSelectedSlot(inHotbar);
                else fireResSlot(mod).ifPresent(slot -> mod.getSlotHandler().forceEquipSlot(slot));
            }
        } else {
            mod.getSlotHandler().forceEquipItem(new Item[]{food}, true); //"true" because it's food
        }
        watchUse(mod);
    }

    // the bite that never starts: the key is down and the game never begins using the item (a stale key with no rising edge
    // is the lead suspect). so after a while we let go of it for a tick and press it again
    private void watchUse(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        // (Tuning knock_steer_free, a fault fix of 19 Dec 2026, on) thrown off a stand, the steer back needs the whole input and a
        // bite leaves a fifth of it: no press till the body is down again. it is half a second, and the meal goes on after it
        if (adris.altoclef.control.KnockSteer.steering() && adris.altoclef.control.KnockSteer.freeOn()) {
            mod.getInputControls().release(Input.CLICK_RIGHT);
            return;
        }
        // (anything eaten or drunk: a potion has no food component, only the consumable one)
        boolean using = player.isUsingItem() && player.getUseItem().has(DataComponents.CONSUMABLE);
        BiteRules.Press press = _useWatch.step(using, player.getUseItemRemainingTicks());
        // (Tuning meal_hand_hold, a fix of 13 Nov 2026, on) a bite started and cut off five times in 10 s: something else takes
        // the hand each time, so the meal backs off 3 s and lets it, rather than start a bite every 4 ticks that never ends
        // (Tuning fire_drink_hold: never a drink for a burn, which starts again at once; its cuts count for no later meal)
        boolean mealHandHold = adris.altoclef.util.helpers.Tuning.get("meal_hand_hold", 0) > 0;
        boolean fireDrink = _bite == Items.POTION && fireDrinkHolds();
        if (mealHandHold && !FireDrink.cutWatchApplies(true, FireDrink.on(), fireDrink)) {
            _cutWatch.clear();
        } else if (mealHandHold) {
            int cuts = _cutWatch.step(using, player.getUseItemRemainingTicks(), player.tickCount);
            if (cuts > 0) {
                Debug.logInternal(String.format("food: the bite is cut off again and again (%d times in %d s), backing off %d s",
                        cuts, BiteRules.CUT_WINDOW / 20, BiteRules.CUT_BACKOFF / 20));
                _useWatch.backOff(BiteRules.CUT_BACKOFF);
                stopEat(mod);
                return;
            }
        }
        if (_useWatch.startedThisTick()) {
            _stuckLogged = false;
            logBiteStart(mod, player);
        }
        switch (press) {
            case HOLD -> {
                // the key with a pickaxe in hand is a block placed or a door opened. the swap lands before the bite
                if (player.getMainHandItem().getItem() == _bite) {
                    holdBite(mod);
                } else {
                    mod.getInputControls().release(Input.CLICK_RIGHT);
                    mod.getExtraBaritoneSettings().setInteractionPaused(true);
                    _biting = true;
                }
            }
            case RELEASE -> {
                // the server never finished this use, so tell it to drop it before the next press
                mod.getController().releaseUsingItem(player);
                mod.getInputControls().release(Input.CLICK_RIGHT);
                mod.getExtraBaritoneSettings().setInteractionPaused(true);
                _biting = true;
            }
            case PRESS_AGAIN -> {
                // once per stuck bite is plenty
                if (!_stuckLogged) {
                    _stuckLogged = true;
                    Screen screen = Minecraft.getInstance().gui.screen();
                    Debug.logInternal(String.format("food: use did not start (held=%s using=false key=%s screen=%s), pressing again",
                            BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).getPath(),
                            mod.getInputControls().isHeldDown(Input.CLICK_RIGHT) ? "down" : "up",
                            screen == null ? "none" : screen.getClass().getSimpleName()));
                }
                // the muzzle stays on, a click getting through while the key is up for a tick would break or place something
                mod.getInputControls().release(Input.CLICK_RIGHT);
                mod.getExtraBaritoneSettings().setInteractionPaused(true);
                _biting = true;
            }
            case BACK_OFF -> {
                Debug.logInternal(String.format("food: use still not starting after %d presses, backing off %dt",
                        BiteRules.RETRIES, BiteRules.BACKOFF_TICKS));
                stopEat(mod);
            }
        }
    }

    // (Tuning boat_bite, a fault fix, on) the last player tick a bite in a boat waited for the oars to rest (BiteRules.oarsRest)
    private static int _oarsRestAt = Integer.MIN_VALUE / 2;

    private static boolean boatBite() {
        return Tuning.get("boat_bite", 1) > 0;
    }

    /** Whether a boat's crossing keeps its four keys up this tick, so that the bite can begin. */
    public static boolean oarsRest(LocalPlayer player) {
        int since = player.tickCount - _oarsRestAt;
        return since >= 0 && since <= 1;
    }

    private void holdBite(AltoClef mod) {
        _biting = true;
        LocalPlayer player = mod.getPlayer();
        if (BiteRules.oarsRest(boatBite(), player.isPassenger(), true, player.isUsingItem(),
                player.getMainHandItem().getItem() == _bite)) {
            if (player.tickCount - _oarsRestAt > 20 || player.tickCount < _oarsRestAt) {
                Debug.logInternal("food: the oars rest for the bite (boat_bite)");
            }
            _oarsRestAt = player.tickCount;
        }
        mod.getInputControls().hold(Input.CLICK_RIGHT);
        // the click muzzle goes on with the key and not before: asking for a stop is not chewing, and the movement that
        // wants to place or break while we wait for the stop has to be able to
        mod.getExtraBaritoneSettings().setInteractionPaused(true);
    }

    private void logBiteStart(AltoClef mod, LocalPlayer player) {
        Item item = _bite != null ? _bite : player.getUseItem().getItem();
        String when = _standing ? "stopped " + _useWatch.ticksToStart() + "t ago" : "on the move";
        Debug.logInternal(String.format("food: bite started %s (%s, hp %.1f, hunger %d)%s",
                BuiltInRegistries.ITEM.getKey(item).getPath(), when, player.getHealth(), player.getFoodData().getFoodLevel(),
                _netherTopupMeal ? ", a top-up in the nether (nether_topup)" : _topup ? ", a top-up under the ground (cave_topup)" : ""));
    }

    // (Tuning drink_shield_rising, a fix of 10 Dec 2026, on) the shield counts from the tick it is raised, not from the fifth,
    // when it blocks (Player.isBlocking: blockDelaySeconds 0.25). On a rim with a blaze in contact (the anchor's fall deaths of
    // 10 Dec, t1z r146 and dag1212 r3) the edge drink pressed through the four rising ticks and on the blocking tick the meal's
    // stop let go of the right click for every hand, so the aura's shield came down and went up again, 3 to 4 times a second,
    // never blocking: the blaze's third blow threw the buddy off the ledge with no potion drunk. Off: blocking only, as before
    private static boolean shieldUp(LocalPlayer player) {
        if (Tuning.get(FireResRules.SHIELD_RISING_SWITCH, 0) <= 0) return player.isBlocking();
        return FireResRules.shieldHoldsMeal(player.isBlocking(), player.isUsingItem() && player.getUseItem().is(Items.SHIELD));
    }

    private void stopEat(AltoClef mod) {
        // whatever the meal was, the next one starts from scratch (a back off in progress is not part of the meal)
        _waiting.reset();
        _useWatch.reset();
        _biting = false;
        _standing = false;
        _onTheMove = false;
        if (_isTryingToEat) {
            if (mod.getItemStorage().hasItem(Items.SHIELD) || mod.getItemStorage().hasItemInOffhand(Items.SHIELD)) {
                if (StorageHelper.getItemStackInSlot(PlayerSlot.OFFHAND_SLOT).getItem() != Items.SHIELD) {
                    mod.getSlotHandler().forceEquipItemToOffhand(Items.SHIELD);
                } else {
                    _isTryingToEat = false;
                    _requestFillup = false;
                }
            } else {
                _isTryingToEat = false;
                _requestFillup = false;
            }
            mod.getInputControls().release(Input.CLICK_RIGHT);
            mod.getExtraBaritoneSettings().setInteractionPaused(false);
        }
    }

    public boolean isTryingToEat() {
        return _isTryingToEat;
    }

    /**
     * A meal under way, for the rules that let a bite begun go on (CombatCommit.Bite). (Tuning drink_no_bite, a fault fix of 19
     * Dec 2026, on) not a drink: a fire potion's press counted as a bite begun, so the beef after it passed run_bite_wither with a
     * wither skeleton 11 off and the run slowed to a walk before it (realfort-dag1222b-proef r6).
     */
    public boolean isBiting() {
        return biting(_isTryingToEat, _bite == Items.POTION, adris.altoclef.util.helpers.Tuning.get("drink_no_bite", 0) > 0);
    }

    static boolean biting(boolean trying, boolean drink, boolean drinkNoBite) {
        return trying && !(drink && drinkNoBite);
    }

    private void snapshotBite(AltoClef mod, Item food) {
        LocalPlayer player = mod.getPlayer();
        _bite = food;
        _biteCount = mod.getItemStorage().getItemCount(food);
        _biteHunger = player.getFoodData().getFoodLevel();
        _biteSaturation = player.getFoodData().getSaturationLevel();
        _biteHealth = player.getHealth();
    }

    // one line per item actually eaten, with the hunger it was eaten at. the stack going down is the bite landing: the hunger bar
    // can't tell a gapple at full hunger, and starting to chew is not eating (a fight spits it out). the gamer reads these to see
    // how fast a cave leg burns food
    private void watchBite(AltoClef mod) {
        if (_bite == null) {
            return;
        }
        int count = mod.getItemStorage().getItemCount(_bite);
        if (count < _biteCount) {
            Debug.logInternal(String.format("food: ate %s at hunger %d (saturation %.1f, hp %.1f)",
                    BuiltInRegistries.ITEM.getKey(_bite).getPath(), _biteHunger, _biteSaturation, _biteHealth));
            // the next one in a fillup starts from here, and picks its food fresh
            snapshotBite(mod, _bite);
            _mealFood = null;
        } else if (count > _biteCount) {
            // picked one up mid bite, or the stack would have to drop twice to show the bite
            _biteCount = count;
        }
        if (!_isTryingToEat) {
            _bite = null;
            _biteCount = -1;
            _mealFood = null;
        }
    }

    @Override
    public float getPriority(AltoClef mod) {
        _dragonBreathTracker.updateBreath(mod);
        // the clock runs whether or not anybody is eating, that is what a back off is
        _useWatch.tickBackoff();
        _notNow = false;
        noteHit(mod);
        watchBite(mod);
        sampleNetherTopup(mod);
        // one list of reasons we will not eat right now. the eat branch below and needsToEat() both go by it, so
        // everything that pauses for a meal (progress checkers, container waits) stops waiting when we refuse to eat.
        // before, "needs to eat" stayed true through a fall or a lava dip and no watchdog could fire
        _eatBlocked = eatingBlocked(mod);
        // blocking is NOT in the shared list (the creeper and projectile shields are, they ask this chain to stay off the key): counting it
        // would make a shielding bot unable to ever get hungry enough to put the shield down
        if (_eatBlocked) {
            stopEat(mod);
            return Float.NEGATIVE_INFINITY;
        }

        /*
        - Eats if:
        - We're hungry and have food that fits
            - We're low on health and maybe a little bit hungry
            - We're very low on health and are even slightly hungry
        - We're kind of hungry and have food that fits perfectly
         */
        if (shouldRecalculateFood(mod)) {
            Pair<Integer, Optional<Item>> calculation = calculateFood(mod);
            _cachedFoodScore = calculation.first();
            _cachedPerfectFood = FoodSelector.latch(calculation.second(), _mealFood, _isTryingToEat,
                    _mealFood == null ? 0 : mod.getItemStorage().getItemCount(_mealFood));
            // a last resort food (rotten flesh while starving) counts as having food but adds no score
            _hasFood = _cachedPerfectFood.isPresent();
            _foodCalcAge = 0;
        } else {
            _foodCalcAge++;
        }
        // If we requested a fillup but we're full, stop.
        if (_requestFillup && mod.getPlayer().getFoodData().getFoodLevel() >= _fillTo) {
            _requestFillup = false;
        }
        // If we no longer have food, we no longer can eat.
        if (!_hasFood) {
            _requestFillup = false;
        }
        // mid fight we do not start a meal, and one already going gets spat out. you cannot swing a sword while chewing
        // and the thing hitting us does not wait for the bar. once the fight is over _requestFillup picks it back up
        CombatRules.Stance stance = stance(mod);
        boolean shieldUp = shieldUp(mod.getPlayer());
        // (nether_topup_sight) a nether top-up under way stops for a wither skeleton seeing or chasing us close, or anything
        // hostile closer; the meal is no longer one once the fill-up is over
        if (!_isTryingToEat && !_requestFillup) _netherTopupMeal = false;
        boolean topupBroke = netherTopupBreaks(mod.getPlayer());
        if (topupBroke) {
            _netherTopupMeal = false;
            _requestFillup = false;
        }
        if (wantsFireRes(mod) && !shieldUp) {
            // a potion of fire resistance with fire about (FireResRules): on the move and whatever the fight is doing, the drink
            // is the point of it like the gapple, and a fireball would put any bite's rules on NOT_NOW for good
            tryDrink(mod);
        } else if ((stance == CombatRules.Stance.EAT_GAPPLE || burnGapple(mod, stance)) && !shieldUp) {
            // not in the food list on purpose, this is the one fight where the gapple is the point
            Item gapple = mod.getItemStorage().hasItem(Items.GOLDEN_APPLE) ? Items.GOLDEN_APPLE : Items.ENCHANTED_GOLDEN_APPLE;
            // (a gapple meal tops up like an ordinary one afterwards, not to the last heal meal's line)
            _fillTo = 20;
            tryEat(mod, gapple, true);
        } else if (!topupBroke && stance.mayEat() && _hasFood && (wantsToEat() || _requestFillup) && _cachedPerfectFood.isPresent() &&
                !mod.getMLGBucketChain().isChorusFruiting() && !shieldUp) {
            Item toUse = _cachedPerfectFood.get();
            // (healing up fills the bar: saturation regen only runs at 20, and that is the fast one)
            // (cave_topup: a top-up under the ground fills the bar too; _topup says so in the bite's log line)
            _topup = !rawNeedsToEat(true) && !recoverMeal() && !_requestFillup && caveTopupMeal();
            if (_topup && WorldHelper.getCurrentDimension() == baritone.api.utils.Dimension.NETHER) _netherTopupMeal = true;
            if (!_requestFillup) _fillTo = rawNeedsToEat(false) || recoverMeal() || _topup ? RecoverHold.FILL_TO : CombatRules.REGEN_HUNGER;
            // (tryEat makes sure we're not facing a container, once it is actually time to chew: looking around while a
            // path is still walking is not ours to do)
            tryEat(mod, toUse, true);
        } else {
            stopEat(mod);
        }

        // read once so a #set in the middle of this can't make the checks below disagree with each other
        int minimumFood = Baritone.settings().altoMinimumFoodAllowed.value;
        int foodToCollect = Baritone.settings().altoFoodUnitsToCollect.value;

        if (_needsFood || _cachedFoodScore < minimumFood) {
            _needsFood = _cachedFoodScore < foodToCollect;

            // Only collect if we don't have enough food.
            // If the user inputs invalid settings, the bot would get stuck here.
            if (_cachedFoodScore < foodToCollect) {
                setTask(new CollectFoodTask(foodToCollect));
                return 55f;
            }
        }


        // Food eating is handled asynchronously.
        return Float.NEGATIVE_INFINITY;
    }

    @Override
    public boolean isActive() {
        // We're always checking for food.
        return true;
    }

    @Override
    public String getName() {
        return "Food";
    }

    @Override
    public String getHudName() {
        return "Eating";
    }

    @Override
    protected void onStop(AltoClef mod) {
        super.onStop(mod);
        stopEat(mod);
        _useWatch.clear();
        _cutWatch.clear();
    }

    // everything that makes the eat branch back off. cheap enough to read from getPriority, needsToEat() uses the cached answer
    private boolean eatingBlocked(AltoClef mod) {
        if (WorldHelper.isInNetherPortal(mod)) return true;
        // (the buddy's fork: the forced drills' fight holds the hand, its bow drawn; it lets go for a meal of its own below
        // DangerForceChain.MEAL_HP. a bite swapped the food in, the bow swapped back the same tick, and the bite backed off
        // every four seconds, 9 Nov 2026)
        if (DangerForceChain.holdsTheHand()) return true;
        // (Tuning totem_hand) a tick of wither, fire or lava that kills comes before a bite would end: the totem holds the hand and
        // the pop is the cure (TotemRules.lethal)
        if (adris.altoclef.control.TotemHand.holdsThrough()) return true;
        for (BlockPos playerIn : WorldHelper.getBlocksTouchingPlayer(mod)) {
            if (_dragonBreathTracker.isTouchingDragonBreath(playerIn)) return true;
        }
        if (!Baritone.settings().altoAutoEat.value) return true;
        // a lit creeper with nowhere to run: the shield or the cap has the hands
        if (mod.getMobDefenseChain().creeperBoxedIn()) return true;
        // (Tuning drown_lid, a fix of 22 Nov 2026, on) in water and low on air the escape has the hands: a bite heals nothing
        // drowning takes, and it cut the break through the lid, which began again and the buddy drowned under it (look 223)
        if (WorldSurvivalChain.drownLidOn() && mod.getPlayer() != null && WorldSurvivalChain.drowningLow(mod.getPlayer())) return true;
        // a fireball or an arrow is on its way and the shield is up for it: a bite swaps the food into the hand and lets go of the use
        // key, and that is the shield gone
        if (mod.getMobDefenseChain().projectileDodging(mod)) return true;
        // a splash fire resistance potion about to be thrown at the feet: the bite holds the use key, and the potion swapped in
        // under it was thrown ahead (FireResTrade.ThrowAtFeetTask, route jar 3)
        if (mod.getWorld() != null && adris.altoclef.tasks.resources.FireResTrade.throwDue(mod.getWorld().getGameTime())) return true;
        // do NOT eat while in lava if we are escaping it (spaghetti code dependencies go brrrr)
        // (the buddy's fork: but a fire resistance drink goes down in lava too. sinking in a lava column under the potion, the
        // third potion stayed in the bag and the buddy died in the lava as the second ran out, realfort-ab-fpreach-1 run 8)
        boolean inLava = mod.getPlayer().isInLava();
        boolean onFire = mod.getPlayer().isOnFire();
        boolean fireDrinkOn = FireDrink.on();
        // (Tuning fire_drink_hold: on fire out of the lava too, the bob at the surface, the hop out and the shore. each tick of
        // those let the escape's stop below drop the use key, and the drink began four or five times in 5 s and never ended)
        // (Tuning fire_drink_gap: and a drink under way through a gap in the on-fire flag)
        boolean drink = (inLava || fireDrinkOn && (onFire || mod.getWorld() != null
                && drinkInGap(mod.getPlayer(), mod.getWorld().getGameTime()))) && wantsFireRes(mod);
        boolean lavaDrink = inLava && drink;
        if (inLava && !lavaDrink) return true;
        // We're in danger, don't eat now!!
        // (the buddy's fork: the lava escape's stop let the drink above in and then held it here, so a buddy knocked into the
        // lava sea died there in 5 s with the potion in the bag, row W-lavadrink. FireResRules.stopHolds lets that drink by.
        // the escape's stair and Baritone's block placing do not fight it for the hand or the use key: every tick of the press
        // sets the click muzzle (holdBite, watchUse), this chain asks after the ones that clear it and before the escape ticks,
        // and selectThrowawayForLocation picks nothing under the muzzle; the escape keeps swimming and goes on after the drink)
        return !mod.getMLGBucketChain().doneMLG() || mod.getMLGBucketChain().isFallingOhNo(mod)
                || FireDrink.stopHolds(fireDrinkOn, shouldStop, inLava, onFire, drink);
    }

    // this is also "are we busy chewing", half the codebase asks it to know whether it may swing or click. so it says no
    // when a fight stops us eating, and yes when the fight is the reason we are eating (the gapple)
    // (a meal we are standing for counts as needing to eat even after the rules stop asking for it: the fillup tail is
    // still chewing, and the progress checkers that forgive a meal must not see 6 seconds of a bot standing still)
    // (a stop that does not come for a few seconds, or a use that will not start, is not a meal: the checkers that forgive
    // eating, the defense and the swings get to carry on while we keep trying)
    public boolean needsToEat() {
        // (Tuning fire_drink_hold) a drink for a burn is the busiest of all: a swing, a shield or a swap of the hand cuts it
        if (fireDrinkHolds()) return true;
        if (_notNow) return false;
        boolean stuck = BiteRules.waitedTooLong(_waiting.ticks()) || _useWatch.backingOff();
        return (!stuck && wantsToEat()) || (_standing && !shouldStop && !_eatBlocked && stance(_mod).mayEat());
    }

    // what the eat branch goes by. needsToEat() adds the standing meal on top, and the branch cannot go by that or a meal
    // would keep itself alive forever
    private boolean wantsToEat() {
        if (shouldStop || _eatBlocked) return false;
        CombatRules.Stance stance = stance(_mod);
        if (stance == CombatRules.Stance.EAT_GAPPLE || burnGapple(_mod, stance)) return true;
        if (!stance.mayEat()) return false;
        return rawNeedsToEat(true) || recoverMeal() || caveTopupMeal();
    }

    // (Tuning cave_topup) under the ground of the overworld, nothing near and nobody shooting, a heal food in the bag above the
    // reserve: the bar is topped up to full (CombatRules.caveTopup), so a witch's poison meets a full bar with saturation in it
    private boolean caveTopupMeal() {
        if (_mod == null) return false;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        if (netherTopupMeal(player)) return true;
        if (!CombatRules.caveTopupOn()) return false;
        boolean calm = stance(_mod) == CombatRules.Stance.CALM && hasHealFood() && healsWithoutHarm();
        return CombatRules.caveTopup(true, WorldHelper.getCurrentDimension() == baritone.api.utils.Dimension.OVERWORLD,
                player.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, player.blockPosition()),
                player.getFoodData().getFoodLevel(), _cachedFoodScore, calm);
    }

    // (Tuning nether_topup, 13 Dec 2026, on) in the nether the bar is topped up to full too, with the run's bite gates and not
    // the stance alone: no wither skeleton within CombatRules.RUN_BITE_WITHER (14), tracked, a foe or not, no blaze within
    // CombatRules.RUN_BITE_START (10), nobody shooting at us. a fight at a bar under 20 has no saturation and heals 1 hp in 4 s
    // against Wither I's 1 in 2: t2c r130 fought wither skeletons at 16 with 59 cooked beef in the hotbar and no meal all run
    // (13 Dec); wither skeletons killed 11 of the anchor's 27 deaths on its last three day versions. the stance alone read
    // calm with one walking in at 4.4 blocks (t2c r76)
    private boolean netherTopupMeal(LocalPlayer player) {
        if (!CombatRules.netherTopupOn() || WorldHelper.getCurrentDimension() != baritone.api.utils.Dimension.NETHER) return false;
        if (player.getFoodData().getFoodLevel() >= 20 || _cachedFoodScore < CombatRules.CAVE_TOPUP_RESERVE) return false;
        if (stance(_mod) != CombatRules.Stance.CALM || !hasHealFood() || !healsWithoutHarm()) return false;
        if (CombatRules.netherTopupSightOn()) {
            NetherSight seen = netherSight(player);
            return seen != null && CombatRules.netherTopupSight(player.getFoodData().getFoodLevel(), _cachedFoodScore, seen.witherNear(),
                    seen.witherSeen(), seen.blazeNear(), seen.blazeSeen(), hostileNear(player), fireResLasting(player));
        }
        double wither = Double.POSITIVE_INFINITY, blaze = Double.POSITIVE_INFINITY;
        try {
            for (net.minecraft.world.entity.monster.skeleton.WitherSkeleton w : _mod.getEntityTracker().getTrackedEntities(net.minecraft.world.entity.monster.skeleton.WitherSkeleton.class)) {
                if (w.isAlive()) wither = Math.min(wither, w.distanceTo(player));
            }
            for (Blaze b : _mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (b.isAlive()) blaze = Math.min(blaze, b.distanceTo(player));
            }
        } catch (java.util.ConcurrentModificationException e) {
            return false;
        }
        return CombatRules.netherTopup(true, true, player.getFoodData().getFoodLevel(), _cachedFoodScore, wither, blaze);
    }

    // (nether_topup_sight) what can reach a chewing buddy in the nether: the nearest live wither skeleton, the nearest with a
    // line to us or chasing (isAggressive) within CombatRules.TOPUP_WITHER_SEEN, the nearest blaze, the nearest with a line
    // within CombatRules.SHOOTER_RANGE. null when the tracker changed under us
    private record NetherSight(double witherNear, double witherSeen, double blazeNear, double blazeSeen) {
    }

    private NetherSight netherSight(LocalPlayer player) {
        double witherNear = Double.POSITIVE_INFINITY, witherSeen = Double.POSITIVE_INFINITY;
        double blazeNear = Double.POSITIVE_INFINITY, blazeSeen = Double.POSITIVE_INFINITY;
        try {
            for (net.minecraft.world.entity.monster.skeleton.WitherSkeleton w : _mod.getEntityTracker().getTrackedEntities(net.minecraft.world.entity.monster.skeleton.WitherSkeleton.class)) {
                if (!w.isAlive()) continue;
                double d = w.distanceTo(player);
                witherNear = Math.min(witherNear, d);
                if (d <= CombatRules.TOPUP_WITHER_SEEN && d < witherSeen
                        && (w.isAggressive() || adris.altoclef.util.helpers.LookHelper.seesPlayer(w, player, CombatRules.TOPUP_WITHER_SEEN))) witherSeen = d;
            }
            for (Blaze b : _mod.getEntityTracker().getTrackedEntities(Blaze.class)) {
                if (!b.isAlive()) continue;
                double d = b.distanceTo(player);
                blazeNear = Math.min(blazeNear, d);
                if (d <= CombatRules.SHOOTER_RANGE && d < blazeSeen
                        && adris.altoclef.util.helpers.LookHelper.seesPlayer(b, player, CombatRules.SHOOTER_RANGE)) blazeSeen = d;
            }
        } catch (java.util.ConcurrentModificationException e) {
            return null;
        }
        return new NetherSight(witherNear, witherSeen, blazeNear, blazeSeen);
    }

    // (nether_topup_sight) the nearest hostile within CombatRules.TOPUP_BREAK_NEAR: an Enemy, a neutral one only while it is
    // after somebody (a zombified piglin minding its own business is no threat to a meal)
    private static double hostileNear(LocalPlayer player) {
        double near = Double.POSITIVE_INFINITY;
        for (net.minecraft.world.entity.Mob m : player.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                player.getBoundingBox().inflate(CombatRules.TOPUP_BREAK_NEAR))) {
            if (!m.isAlive() || !(m instanceof net.minecraft.world.entity.monster.Enemy)) continue;
            if (m instanceof net.minecraft.world.entity.NeutralMob && !m.isAggressive()) continue;
            near = Math.min(near, m.distanceTo(player));
        }
        return near;
    }

    // fire resistance with more than its lava margin left: a blaze's line is no reason to skip a meal under it
    private static boolean fireResLasting(LocalPlayer player) {
        return adris.altoclef.util.helpers.FireRes.has(player) && !adris.altoclef.util.helpers.FireRes.endingSoon(player);
    }

    // (nether_topup_sight) the meal under way began as a top-up in the nether: it stops for what CombatRules.netherTopupBreaks
    // names, the gate being checked only when a meal starts and _requestFillup carrying it on while the stance is calm
    private boolean _netherTopupMeal;

    // a nether top-up under way that has to stop now, said once
    private boolean netherTopupBreaks(LocalPlayer player) {
        if (!_netherTopupMeal || !CombatRules.netherTopupSightOn() || player == null) return false;
        NetherSight seen = netherSight(player);
        if (seen == null) return false;
        double near = hostileNear(player);
        if (!CombatRules.netherTopupBreaks(seen.witherSeen(), near)) return false;
        Debug.logInternal(String.format(java.util.Locale.ROOT,
                "food: the top-up in the nether stopped at hunger %d: a wither skeleton seeing or chasing us %s, a hostile %s (nether_topup_sight)",
                player.getFoodData().getFoodLevel(), dist(seen.witherSeen()), dist(near)));
        return true;
    }

    private static String dist(double d) {
        return Double.isInfinite(d) ? "none near" : String.format(java.util.Locale.ROOT, "%.1f off", d);
    }

    // (nether_topup_sight) once a second in the nether, whether the gate's mob part is clear; once a minute the count, so a
    // smoke tells how much of a fortress leaves room for a meal
    private long _topupSampleAt = Long.MIN_VALUE;
    private int _topupSamples;
    private int _topupClear;
    private int _topupHungry;

    private void sampleNetherTopup(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (player == null || !CombatRules.netherTopupSightOn() || WorldHelper.getCurrentDimension() != baritone.api.utils.Dimension.NETHER) {
            _topupSamples = _topupClear = _topupHungry = 0;
            return;
        }
        long now = mod.getWorld().getGameTime();
        if (_topupSampleAt != Long.MIN_VALUE && now >= _topupSampleAt && now - _topupSampleAt < 20) return;
        _topupSampleAt = now;
        NetherSight seen = netherSight(player);
        if (seen == null) return;
        _topupSamples++;
        if (CombatRules.netherTopupClear(seen.witherNear(), seen.witherSeen(), seen.blazeNear(), seen.blazeSeen(), hostileNear(player),
                fireResLasting(player))) _topupClear++;
        if (player.getFoodData().getFoodLevel() < 20) _topupHungry++;
        if (_topupSamples < 60) return;
        Debug.logInternal(String.format(java.util.Locale.ROOT,
                "food: the nether top-up's way was clear %d of the last 60 s, the bar under 20 for %d, now %d (nether_topup_sight)",
                _topupClear, _topupHungry, player.getFoodData().getFoodLevel()));
        _topupSamples = _topupClear = _topupHungry = 0;
    }

    // (cave_topup) the meal under way is a top-up under the ground and nothing else
    private boolean _topup;

    // the heal-up hold is on and the bar is not full: eat, the bar being full is what makes the hold short. the stance has
    // already said whether anything is close enough to stop us (the hold eats by the run's bite lines)
    private boolean recoverMeal() {
        // (skel_cover: in cover from skeletons the same)
        if (_mod == null || _mod.getMobDefenseChain() == null
                || !(_mod.getMobDefenseChain().isRecovering() || _mod.getMobDefenseChain().isCovering())) return false;
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.getFoodData().getFoodLevel() < RecoverHold.FILL_TO && hasHealFood();
    }

    // the food we would pick heals without hurting us. the heal-up hold only starts on this (or a bar already at the regen
    // line), same filter the heal meal uses
    public boolean hasHealFood() {
        return _hasFood && _cachedPerfectFood.isPresent() && healFood(_cachedPerfectFood.get());
    }

    // (raw chicken is the same kind of bad idea as chorus fruit, the hunger effect eats the bar we are trying to fill. rotten
    // flesh too, it is only ever the pick when starving, and the older rules eat it there anyway)
    static boolean healFood(Item item) {
        return item != Items.CHORUS_FRUIT && item != Items.CHICKEN && item != Items.ROTTEN_FLESH;
    }

    // on fire with nothing putting it out and half the hearts gone: a gapple is the one food vanilla lets us eat on a full
    // bar, and its regen outheals the burn for a while. ordinary food still waits for the bar to drop
    static boolean burnGapple(boolean burning, float health, boolean hasGapple, boolean mayEat) {
        return burning && health <= 10 && hasGapple && mayEat;
    }

    // (Tuning poison_eat, a fix of 14 Nov 2026, on: WitchRules.gapple) poisoned under 10 hp the gapple goes down the same way: its
    // regen outheals the poison, which took 10 to 17 hp of each of test heel's witch deaths with nothing eaten
    private static boolean burnGapple(AltoClef mod, CombatRules.Stance stance) {
        LocalPlayer player = mod == null ? null : mod.getPlayer();
        if (player == null) return false;
        boolean gapple = mod.getItemStorage().hasItem(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE);
        return burnGapple(player.isOnFire() && !adris.altoclef.util.helpers.FireRes.has(player), player.getHealth(), gapple, stance.mayEat())
                || adris.altoclef.util.helpers.WitchRules.gapple(adris.altoclef.util.helpers.WitchRules.poisonEatOn(),
                player.hasEffect(MobEffects.POISON), player.getHealth(), gapple, stance.mayEat());
    }

    // the chains are built one after another, so early on there may be no mob defense to ask yet
    private static CombatRules.Stance stance(AltoClef mod) {
        if (mod == null || mod.getMobDefenseChain() == null) return CombatRules.Stance.CALM;
        return mod.getMobDefenseChain().getCombatStance(mod);
    }

    // the heal rule fires a lot more often than the old ones (any hp under 18), so it is the careful one
    private boolean healsWithoutHarm() {
        if (_cachedPerfectFood.isPresent() && !healFood(_cachedPerfectFood.get())) return false;
        return _mod == null || _mod.getMobDefenseChain() == null || !_mod.getMobDefenseChain().isShotAt(_mod);
    }

    // heal: whether the hurt-and-under-the-regen-line rule counts (the meal's fillup line asks without it)
    private boolean rawNeedsToEat(boolean heal) {
        if (!hasFood()) {
            return false;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        assert player != null;
        int foodLevel = player.getFoodData().getFoodLevel();
        float health = player.getHealth();

        if (CombatRules.desperateMeal(health, foodLevel)) {
            return true;
        }
        // hurt with a hunger bar too low to regenerate: eat until it is back at 18. not on last resort food (chorus fruit
        // throws us across the map), not in front of a shooter, and the meal stops at the regen line (_fillTo)
        if (heal && CombatRules.healingMeal(health, foodLevel) && healsWithoutHarm()) {
            return true;
        }
        //Debug.logMessage("FOOD: " + foodLevel + " -- HEALTH: " + health);
        if (foodLevel >= 20) {
            // We can't eat.
            return false;
        } else {
            // Eat if we're desperate/need to heal ASAP
            // (Tuning poison_hungry) poison as fire and wither: a meal at any bar short of full (CombatRules.poisonHungryOn)
            if (player.isOnFire() || player.hasEffect(MobEffects.WITHER) || health < _config.alwaysEatWhenWitherOrFireAndHealthBelow
                    || (CombatRules.poisonHungryOn() && player.hasEffect(MobEffects.POISON))) {
                return true;
            } else if (foodLevel > _config.alwaysEatWhenBelowHunger) {
                if (health < _config.alwaysEatWhenBelowHealth) {
                    return true;
                }
            } else {
                // We have half hunger
                return true;
            }
        }

        // Eat if we're  units hungry and we have a perfect fit.
        if (foodLevel < _config.alwaysEatWhenBelowHungerAndPerfectFit && _cachedPerfectFood.isPresent()) {
            int need = 20 - foodLevel;
            Item best = _cachedPerfectFood.get();
            int fills = (best.components().get(DataComponents.FOOD) != null) ? Objects.requireNonNull(best.components().get(DataComponents.FOOD)).nutrition() : -1;
            return fills == need;
        }

        return false;
    }

    private Pair<Integer, Optional<Item>> calculateFood(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        float health = player != null ? player.getHealth() : 20;
        float hunger = player != null ? player.getFoodData().getFoodLevel() : 20;
        float saturation = player != null ? player.getFoodData().getSaturationLevel() : 20;
        // the buddy's fork: "may we eat it" is not "may we throw it away". the food task protects every food from the bin while
        // it runs (and a frame that is not popped keeps doing so), and with canThrowAwayStack as the test the selector found
        // nothing to eat in a bag of eight cooked porkchops: it stood at 5 hp with hunger 16 for six game minutes, never
        // healed, and a skeleton shot it (the runner, 2 Nov 2026, attempt 49). only the important items stay out of a meal
        FoodSelector.Result result = FoodSelector.select(mod.getItemStorage().getItemStacksPlayerInventory(true),
                FoodChain::mayEat, health, hunger, saturation, _config);
        return new Pair<>(result.foodTotal(), result.best());
    }

    // "may we eat it" is not "may we throw it away". CollectFoodTask protects every food from the bin while it runs, so
    // with canThrowAwayStack here a bot out getting food sat at 5 hp next to eight cooked porkchops and never ate one.
    // only altoImportantItems stay out of a meal, the selector's own kinds already keep gapples and pufferfish out
    static boolean mayEat(ItemStack stack) {
        return !stack.isEmpty() && !AltoSettings.isImportant(stack.getItem());
    }

    // walking the whole inventory and scoring every stack 20 times a second is a lot of work for an answer
    // that only changes when we eat, pick something up or the bars move. so: recompute when the bars move,
    // while eating (the stack we're chewing on is about to run out) or every FOOD_RECALC_TICKS otherwise
    private boolean shouldRecalculateFood(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (player == null) return true;
        int hunger = player.getFoodData().getFoodLevel();
        float saturation = player.getFoodData().getSaturationLevel();
        float health = player.getHealth();
        boolean barsMoved = hunger != _lastFoodHunger || saturation != _lastFoodSaturation || health != _lastFoodHealth;
        if (barsMoved || _isTryingToEat || _foodCalcAge >= FOOD_RECALC_TICKS) {
            _lastFoodHunger = hunger;
            _lastFoodSaturation = saturation;
            _lastFoodHealth = health;
            return true;
        }
        return false;
    }

    // If we need to eat like, NOW.
    public boolean needsToEatCritical() {
        return false;
    }

    public boolean hasFood() {
        return _hasFood;
    }

    // the food a meal would pick now (the forced fight asks whether it is in the hotbar)
    public Optional<Item> pickedFood() {
        return _cachedPerfectFood;
    }

    public void shouldStop(boolean shouldStopInput) {
        shouldStop = shouldStopInput;
    }

    public boolean isShouldStop() {
        return shouldStop;
    }

    static class FoodChainConfig {
        public int alwaysEatWhenWitherOrFireAndHealthBelow = 6;
        public int alwaysEatWhenBelowHunger = CombatRules.HUNGRY_AT;
        public int alwaysEatWhenBelowHealth = CombatRules.BRUISED_HEALTH;
        public int alwaysEatWhenBelowHungerAndPerfectFit = 20 - 5;
        public int prioritizeSaturationWhenBelowHealth = 8;
        public float foodPickPrioritizeSaturationSaturationMultiplier = 8;
        public float foodPickSaturationWastePenaltyMultiplier = 1;
        public float foodPickHungerWastePenaltyMultiplier = 2;
        public float foodPickHungerNotFilledPenaltyMultiplier = 1;
        public float foodPickRottenFleshPenalty = 100;
        public float runDontEatMaxHealth = 3;
        public int runDontEatMaxHunger = 3;
        public int canTankHitsAndEatArmor = 15;
        public int canTankHitsAndEatMaxHunger = 3;
    }
}
