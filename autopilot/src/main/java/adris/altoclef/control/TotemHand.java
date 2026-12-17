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

    public void tick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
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
            return;
        }
        CombatCommit.Mode mode = mod.getMobDefenseChain() == null ? CombatCommit.Mode.NONE : mod.getMobDefenseChain().combatMode();
        boolean burns = player.isInLava() || player.isOnFire() && !player.hasEffect(MobEffects.FIRE_RESISTANCE)
                || player.hasEffect(MobEffects.POISON) || player.hasEffect(MobEffects.WITHER);
        if (slot < 0) {
            bring(mod, player, mode, now);
            return;
        }
        if (!TotemRules.wants(mode == CombatCommit.Mode.RUN, mode == CombatCommit.Mode.FIGHT, player.getHealth(), burns)) {
            if (_said) log("no more needed, hp " + Math.round(player.getHealth()) + ", the hand taken " + _takes + " times");
            _said = false;
            _slot = -1;
            _takenAt = -1;
            _takes = 0;
            return;
        }
        int selected = inventory.getSelectedSlot();
        if (_slot >= 0 && selected != _slot) {
            _takenAt = now;
            _takes++;
            _slot = -1;
        }
        var keys = mod.getClientBaritone().getInputOverrideHandler();
        boolean working = keys.isInputForcedDown(Input.CLICK_LEFT) || keys.isInputForcedDown(Input.CLICK_RIGHT);
        if (TotemRules.yields(player.isUsingItem(), working, mod.getMLGBucketChain().isFallingOhNo(mod), _takenAt < 0 ? -1 : now - _takenAt)) {
            // (a shield up is an item in use too, but of the other hand: changing the slot leaves it up)
            if (!(player.isUsingItem() && player.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND && !working
                    && (_takenAt < 0 || now - _takenAt >= TotemRules.YIELD_TICKS))) return;
        }
        if (selected != slot) {
            if (!_said) {
                log("in the hand at hp " + Math.round(player.getHealth()) + (mode == CombatCommit.Mode.RUN ? ", a run" : ", burning or poisoned")
                        + ", for " + BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).getPath());
            }
            _said = true;
            inventory.setSelectedSlot(slot);
        }
        _slot = slot;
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
