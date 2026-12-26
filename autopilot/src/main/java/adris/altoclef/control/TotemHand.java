package adris.altoclef.control;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.util.helpers.CombatCommit;
import adris.altoclef.util.helpers.TotemRules;
import baritone.api.utils.input.Input;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;

// (Tuning totem_hand; TotemRules has the numbers and why) a totem in the hotbar is selected while a run goes wrong, and whoever needs
// the hand takes it back by selecting its own slot. nothing is clicked in a run: the totem comes into the hotbar while standing still
public final class TotemHand {
    private int _count;
    private boolean _held;
    // the slot this class selected last, -1 for none, and the tick somebody else selected another
    private int _slot = -1;
    private long _takenAt = -1;
    private long _broughtAt = Long.MIN_VALUE / 2;
    private boolean _said;
    private int _takes;
    // ticks the totem stood before a dig, and the last of them
    private int _overDig;
    private long _overDigAt = Long.MIN_VALUE / 2;
    private long _foeAt = Long.MIN_VALUE / 2;
    private boolean _lethalSaid;
    private boolean _meleeHeld;
    private boolean _biteHeld;
    // the last tick the next tick or blow killed (TotemRules.lethalHeld)
    private long _lethalAt = Long.MIN_VALUE / 2;
    // (TotemRules.lethal) the totem in the hotbar holds the hand through a tick of wither, fire or lava that would kill: no bite or
    // drink starts (FoodChain.eatingBlocked) and no weapon is swapped in (AbstractKillEntityTask.equipWeapon). set every tick
    private static volatile boolean _holdsThrough;

    public static boolean holdsThrough() {
        return _holdsThrough;
    }

    // (TotemRules.lavaHold) the path picks no block to put down either (InventoryBehavior.throwaway). set every tick
    private static volatile boolean _lavaHold;

    public static boolean lavaHold() {
        return _lavaHold;
    }

    public void tick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        _holdsThrough = false;
        _lavaHold = false;
        if (player == null || mod.getWorld() == null || !TotemRules.on()) return;
        var inventory = player.getInventory();
        long now = mod.getWorld().getGameTime();
        int count = 0;
        int slot = -1;
        for (int i = 0; i < 36; i++) {
            if (!inventory.getItem(i).is(Items.TOTEM_OF_UNDYING)) continue;
            count += inventory.getItem(i).getCount();
            if (i < 9 && slot < 0) slot = i;
        }
        if (TotemRules.popped(_count, count, _held, player.getHealth())) {
            log("went off at " + player.blockPosition().toShortString() + ", hp " + Math.round(player.getHealth()) + ", " + count + " left");
            _slot = -1;
        }
        _count = count;
        _held = player.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        if (count == 0) {
            _said = false;
            _lethalSaid = false;
            return;
        }
        CombatCommit.Mode mode = mod.getMobDefenseChain() == null ? CombatCommit.Mode.NONE : mod.getMobDefenseChain().combatMode();
        boolean burns = player.isInLava() || player.isOnFire() && !player.hasEffect(MobEffects.FIRE_RESISTANCE)
                || player.hasEffect(MobEffects.POISON) || player.hasEffect(MobEffects.WITHER);
        if (slot < 0) {
            _lethalSaid = false;
            bring(mod, player, mode, now);
            return;
        }
        boolean fireRes = player.hasEffect(MobEffects.FIRE_RESISTANCE);
        var wither = player.getEffect(MobEffects.WITHER);
        float life = player.getHealth() + player.getAbsorptionAmount();
        boolean tickKills = TotemRules.lethal(life, wither == null ? -1 : wither.getAmplifier(),
                player.isOnFire() && !fireRes, player.isInLava() && !fireRes);
        // (a fault fix of 21 Dec 2026, TotemRules.fallKills, fallYields) a fall whose landing kills is a lethal tick too, and the fall
        // chain has the hand only while it has something to clutch with (no water bucket in the nether)
        boolean falling = mod.getMLGBucketChain().isFallingOhNo(mod);
        boolean clutch = falling && adris.altoclef.tasks.movement.MLGBucketTask.hasClutchItem(mod);
        var landing = falling ? adris.altoclef.tasks.movement.MLGBucketTask.forecast(mod) : java.util.Optional.<adris.altoclef.tasks.movement.MLGBucketTask.FallForecast>empty();
        boolean fallKills = TotemRules.fallKills(falling, landing.isPresent(), landing.map(f -> f.damage()).orElse(0.0), life);
        boolean fallYields = TotemRules.fallYields(falling, clutch);
        // (the critic, 18 Dec 2026 00:50) the nearest melee mob's next blow, worked out for this armour and difficulty
        var melee = nearestMeleeFoe(mod, player);
        double meleeAt = melee == null ? Double.POSITIVE_INFINITY : melee.distanceTo(player);
        double blow = 0;
        if (melee != null && meleeAt <= (_meleeHeld ? TotemRules.MELEE_OUT : TotemRules.MELEE_IN)) {
            String kind = BuiltInRegistries.ENTITY_TYPE.getKey(melee.getType()).getPath();
            int size = adris.altoclef.util.helpers.CubeReach.sizeOf(melee);
            blow = TotemRules.blow(TotemRules.hitOf(kind, size), mod.getWorld().getDifficulty().getId(), player.getArmorValue(),
                    player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS));
        }
        boolean blowKills = TotemRules.meleeKills(life, blow);
        _meleeHeld = blowKills;
        // (Tuning totem_blaze_bite) a blaze close enough to bite counts beside the nearest melee mob, whichever blow kills
        var blaze = adris.altoclef.util.helpers.Tuning.get("totem_blaze_bite", 0) > 0 ? nearestBlaze(mod, player) : null;
        double biteAt = blaze == null ? Double.POSITIVE_INFINITY : blaze.distanceTo(player);
        double bite = TotemRules.bite(biteAt, _biteHeld, mod.getWorld().getDifficulty().getId(), player.getArmorValue(),
                player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS));
        _biteHeld = TotemRules.meleeKills(life, bite);
        if (_biteHeld && !blowKills) {
            melee = blaze;
            meleeAt = biteAt;
            blow = bite;
            blowKills = true;
        }
        boolean lethal = tickKills || blowKills || fallKills;
        if (lethal) _lethalAt = now;
        lethal = TotemRules.lethalHeld(lethal, now - _lethalAt);
        _holdsThrough = lethal;
        if (lethal && !_lethalSaid) log("holds through at hp " + String.format("%.1f", life)
                + (blowKills ? ", the blow of a " + BuiltInRegistries.ENTITY_TYPE.getKey(melee.getType()).getPath() + " at "
                + String.format("%.1f", meleeAt) + " does " + String.format("%.1f", blow) : "")
                + (tickKills && wither != null ? ", withered" : "") + (tickKills && player.isInLava() ? ", in lava" : tickKills && player.isOnFire() ? ", on fire" : "")
                + (fallKills ? String.format(", the landing does %.1f", landing.get().damage()) + (clutch ? ", the bucket has the fall" : "") : "")
                + ", for " + BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).getPath());
        _lethalSaid = lethal;
        if (!TotemRules.wants(mode == CombatCommit.Mode.RUN, mode == CombatCommit.Mode.FIGHT, player.getHealth(), burns, lethal)) {
            if (_said) log("no more needed, hp " + Math.round(player.getHealth()) + ", the hand taken " + _takes + " times");
            _said = false;
            _slot = -1;
            _takenAt = -1;
            _takes = 0;
            return;
        }
        int selected = inventory.getSelectedSlot();
        if (adris.altoclef.util.helpers.Tuning.get("totem_lava_hold", 0) > 0 && TotemRules.lavaHold(player.isInLava(), fireRes, life)) {
            _lavaHold = true;
            if (player.isUsingItem() && player.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {
                mod.getInputControls().release(Input.CLICK_RIGHT);
                mod.getController().releaseUsingItem(player);
            }
            if (selected != slot) {
                log("in the hand to the end at hp " + String.format("%.1f", life) + ", in lava, for "
                        + BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).getPath());
                inventory.setSelectedSlot(slot);
                mod.getClientBaritone().getPlayerContext().playerController().syncHeldItem();
            }
            _slot = slot;
            _said = true;
            return;
        }
        if (_slot >= 0 && selected != _slot) {
            _takenAt = now;
            _takes++;
            _slot = -1;
        }
        var keys = mod.getClientBaritone().getInputOverrideHandler();
        boolean working = TotemRules.working(keys.isInputForcedDown(Input.CLICK_LEFT), keys.isInputForcedDown(Input.CLICK_RIGHT), lethal);
        float health = player.getHealth() + player.getAbsorptionAmount();
        double foe = health <= TotemRules.OVER_DIG_HP && mode == CombatCommit.Mode.RUN ? nearestMelee(mod, player) : Double.POSITIVE_INFINITY;
        if (foe <= TotemRules.OVER_DIG_OUT) _foeAt = now;
        if (now - _foeAt > TotemRules.OVER_DIG_REST) _overDig = 0;
        boolean holding = now - _overDigAt <= 1;
        // (digs: the path breaks a block now, or took a tool for one this moment; the pause below lets both go. not any item with
        // the tool component: a sword has one, and a run's blow at a small cube needs it)
        var hand = player.getMainHandItem();
        boolean digs = holding || keys.isInputForcedDown(Input.CLICK_LEFT) || _takenAt >= 0 && now - _takenAt < TotemRules.YIELD_TICKS
                && (hand.is(net.minecraft.tags.ItemTags.PICKAXES) || hand.is(net.minecraft.tags.ItemTags.SHOVELS) || hand.is(net.minecraft.tags.ItemTags.AXES));
        boolean otherUse = keys.isInputForcedDown(Input.CLICK_RIGHT) || player.isUsingItem() && player.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                || fallYields;
        boolean escapes = player.isInLava() || player.isInWall() || !player.onGround();
        if (TotemRules.overDig(mode == CombatCommit.Mode.RUN, digs, otherUse, escapes, health, foe, holding, _overDig, lethal)) {
            var path = mod.getClientBaritone().getPathingBehavior();
            path.requestPause();
            // (a pause lands only where the path may stop, else the path takes its tool back this same tick; when the next tick or
            // blow kills, the totem takes the hand mid-movement too, and the path's tool switch waits: MovementHelper)
            if (path.isSafeToCancel() || lethal) {
                if (!holding) log("before the dig at hp " + String.format("%.1f", health) + (foe <= TotemRules.OVER_DIG_OUT
                        ? ", a foe at " + String.format("%.1f", foe) : ", the next tick kills"));
                _overDig++;
                _overDigAt = now;
                inventory.setSelectedSlot(slot);
                _slot = slot;
                _said = true;
                return;
            }
        }
        boolean mainUse = player.isUsingItem() && player.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                && !player.getUseItem().is(Items.TOTEM_OF_UNDYING);
        if (TotemRules.endsUse(lethal, mainUse, fallYields)) {
            log("ends the use of " + BuiltInRegistries.ITEM.getKey(player.getUseItem().getItem()).getPath() + " at hp "
                    + String.format("%.1f", player.getHealth() + player.getAbsorptionAmount()) + ", the next " + (blowKills ? "blow" : "tick") + " kills");
            mod.getInputControls().release(Input.CLICK_RIGHT);
            mod.getController().releaseUsingItem(player);
            working = false;
        }
        if (TotemRules.yields(player.isUsingItem(), working, fallYields, _takenAt < 0 ? -1 : now - _takenAt, lethal)) {
            // (a shield up is an item in use too, but of the other hand: changing the slot leaves it up)
            if (!(player.isUsingItem() && player.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND && !working
                    && (_takenAt < 0 || now - _takenAt >= TotemRules.YIELD_TICKS))) return;
        }
        if (selected != slot) {
            if (!_said) {
                log("in the hand at hp " + Math.round(player.getHealth()) + (blowKills ? ", the next blow kills" : fallKills ? ", the landing kills" : lethal ? ", the next tick kills" : mode == CombatCommit.Mode.RUN ? ", a run" : ", burning or poisoned")
                        + ", for " + BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).getPath());
            }
            _said = true;
            inventory.setSelectedSlot(slot);
            // (18 Dec 2026) when the next tick or blow kills the slot goes to the server now, not with the next tick's game mode:
            // totem13-proef run 2 held the totem three ticks before the blow that killed it, and no totem went off
            if (lethal) mod.getClientBaritone().getPlayerContext().playerController().syncHeldItem();
        }
        _slot = slot;
    }

    private static net.minecraft.world.entity.LivingEntity nearestBlaze(AltoClef mod, LocalPlayer player) {
        net.minecraft.world.entity.LivingEntity best = null;
        for (var e : player.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Blaze.class,
                player.getBoundingBox().inflate(TotemRules.BITE_OUT + 1), net.minecraft.world.entity.LivingEntity::isAlive)) {
            if (best == null || e.distanceTo(player) < best.distanceTo(player)) best = e;
        }
        return best;
    }

    // the nearest mob that hits by hand and stands about level, in blocks; looked at in a run at the last health only. not a creeper
    // (its blast comes through the stand) nor a blaze (its bite is counted apart: nearestBlaze)
    private static double nearestMelee(AltoClef mod, LocalPlayer player) {
        var foe = nearestMeleeFoe(mod, player);
        return foe == null ? Double.POSITIVE_INFINITY : foe.distanceTo(player);
    }

    private static net.minecraft.world.entity.LivingEntity nearestMeleeFoe(AltoClef mod, LocalPlayer player) {
        net.minecraft.world.entity.LivingEntity best = null;
        double bestAt = Double.POSITIVE_INFINITY;
        for (var e : new java.util.ArrayList<>(mod.getEntityTracker().getHostiles())) {
            if (!(e instanceof net.minecraft.world.entity.LivingEntity foe) || !foe.isAlive()) continue;
            if (e instanceof net.minecraft.world.entity.monster.Creeper || e instanceof net.minecraft.world.entity.monster.Blaze
                    || e instanceof net.minecraft.world.entity.monster.Ghast) continue;
            if (foe.getMainHandItem().is(Items.BOW) || foe.getMainHandItem().is(Items.CROSSBOW)) continue;
            if (TotemRules.outOfLevel(foe.getY() - player.getY(), foe.getBbHeight(), adris.altoclef.util.helpers.Tuning.get("totem_jump_reach", 0) > 0)) continue;
            double at = foe.distanceTo(player);
            if (at < bestAt) {
                bestAt = at;
                best = foe;
            }
        }
        return best;
    }

    // into the hotbar, once, with nothing about and the feet still
    private void bring(AltoClef mod, LocalPlayer player, CombatCommit.Mode mode, long now) {
        if (mode != CombatCommit.Mode.NONE || now - _broughtAt < TotemRules.BRING_TICKS || Minecraft.getInstance().gui.screen() != null
                || player.isUsingItem() || !player.onGround() || player.getDeltaMovement().horizontalDistanceSqr() > 1.0E-4
                || player.hurtTime > 0) return;
        _broughtAt = now;
        if (mod.getSlotHandler().forceEquipItem(Items.TOTEM_OF_UNDYING)) log("into the hotbar, slot " + (player.getInventory().getSelectedSlot() + 1));
    }

    private static void log(String line) {
        Debug.logInternal(TotemRules.SWITCH + ": " + line);
    }
}
