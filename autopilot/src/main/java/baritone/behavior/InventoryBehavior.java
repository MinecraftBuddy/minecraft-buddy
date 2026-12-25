/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.behavior;

import adris.altoclef.trace.Trace;
import baritone.Baritone;
import baritone.altoclef.AltoClefSettings;
import baritone.api.event.events.TickEvent;
import baritone.api.utils.Helper;
import baritone.pathing.movement.CliffAvoidance;
import baritone.process.PlaceRules;
import baritone.utils.ExperimentalMovement;
import baritone.utils.ToolSet;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

public final class InventoryBehavior extends Behavior implements Helper {

    private static final int THROWAWAY_SLOT = 7;

    int ticksSinceLastInventoryMove;
    int[] lastTickRequestedMove; // not everything asks every tick, so remember the request while coming to a halt
    private String lastTickRequestedWho; // who asked for it, so the replay in the trace says whose it was
    // the item throwaway() selected slot 7 for while its swap was throttled, and when. lastTickRequestedMove can't answer
    // this: the pick and the throwaway refill overwrite it every tick before the click is looked at
    private Item awaitedItem;
    private long awaitedAt;
    private long tickCount;
    // what was in hand last tick, for the trace. a flickering hotbar is invisible in a log otherwise
    private int lastSelected = -1;
    private Item lastHeld;

    public InventoryBehavior(Baritone baritone) {
        super(baritone);
    }

    @Override
    public void onTick(TickEvent event) {
        if (event.getType() != TickEvent.Type.OUT) {
            tickCount++;
            traceHand();
        }
        boolean shuffle = Baritone.settings().allowInventory.value;
        // the clutch item only works from the hotbar (nobody shuffles the inventory mid fall), so that one move is allowed
        // even when the user keeps allowInventory off
        boolean clutch = ExperimentalMovement.allowLadderClutch();
        boolean bucket = waterBucketHotbar();
        if (!(shuffle || clutch || bucket) || AltoClefSettings.getInstance().isInteractionPaused()) {
            return; // paused means the hotbar is somebody else's problem right now
        }
        if (event.getType() == TickEvent.Type.OUT) {
            return;
        }
        if (ctx.player().containerMenu != ctx.player().inventoryMenu) {
            // we have a crafting table or a chest or something open
            return;
        }
        ticksSinceLastInventoryMove++;
        boolean creativeBuild = creativeBuild();
        if (clutch && !creativeBuild && baritone.getPathingBehavior().isPathing()) {
            keepClutchItemOnHotbar();
        }
        if (bucket && !creativeBuild && baritone.getPathingBehavior().isPathing()) {
            keepWaterBucketOnHotbar();
        }
        if (shuffle && !creativeBuild && baritone.getPathingBehavior().isPathing()) {
            if (firstValidThrowaway() >= 9) { // aka there are none on the hotbar, but there are some in main inventory
                requestSwapWithHotBar(firstValidThrowaway(), 8, "tool");
            }
            int pick = bestToolAgainst(Blocks.STONE);
            if (pick >= 9) {
                requestSwapWithHotBar(pick, 0, "tool");
            }
        }
        if (lastTickRequestedMove != null) {
            logDebug("Remembering to move " + lastTickRequestedMove[0] + " " + lastTickRequestedMove[1] + " from a previous tick");
            requestSwapWithHotBar(lastTickRequestedMove[0], lastTickRequestedMove[1], lastTickRequestedWho, true);
        }
    }

    private void traceHand() {
        LocalPlayer p = ctx.player();
        if (p == null) {
            return;
        }
        int slot = p.getInventory().getSelectedSlot();
        Item held = p.getInventory().getNonEquipmentItems().get(slot).getItem();
        if (lastSelected >= 0 && (slot != lastSelected || held != lastHeld)) {
            Trace.record("held " + lastHeld + "->" + held + " slot " + lastSelected + "->" + slot);
        }
        lastSelected = slot;
        lastHeld = held;
    }

    // a creative build hands itself every block it places into the hotbar (BuilderProcess.creativeSlot), breaks anything in
    // one hit and can't take fall damage. a pickaxe, a clutch ladder or a bag swap into slot 7 would just land on one of
    // its blocks and it'd hand it back next click, so while it runs the hotbar is the builder's
    private boolean creativeBuild() {
        return ctx.player() != null && ctx.player().hasInfiniteMaterials() && baritone.getBuilderProcess().isActive();
    }

    // ladders crafted or picked up land wherever there was room, and the clutch only looks at the hotbar
    private void keepClutchItemOnHotbar() {
        if (pickClutchItem(false) != null) {
            return;
        }
        NonNullList<ItemStack> inv = ctx.player().getInventory().getNonEquipmentItems();
        for (int i = 9; i < 36; i++) {
            if (inv.get(i).is(Items.VINE) || inv.get(i).is(Items.LADDER)) {
                // fetchClutchItemNow is the one for an actual fall, this is the calm version
                attemptToPutOnHotbar(i, slot -> false, "clutch");
                return;
            }
        }
    }

    // (Tuning water_bucket_hotbar, a default of 15 Dec 2026 by the maintainer's word, on) in the overworld a water bucket
    // stays on the hotbar while a path runs, so a fall is caught without a swap from the bag first: a creeper's blast on a
    // cave rim threw the buddy 24 blocks with the bucket in slot 13 and a full hotbar (realfort-parel-proef r3, 13 Dec
    // 2026). in the nether water boils away, so there it may stay in the bag
    static boolean waterBucketHotbar() {
        return adris.altoclef.util.helpers.Tuning.get("water_bucket_hotbar", 0) > 0;
    }

    private void keepWaterBucketOnHotbar() {
        if (ctx.world() == null || ctx.world().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }
        NonNullList<ItemStack> inv = ctx.player().getInventory().getNonEquipmentItems();
        for (int i = 0; i < 9; i++) {
            if (inv.get(i).is(Items.WATER_BUCKET)) {
                return;
            }
        }
        for (int i = 9; i < 36; i++) {
            if (inv.get(i).is(Items.WATER_BUCKET)) {
                attemptToPutOnHotbar(i, slot -> false, "water bucket");
                return;
            }
        }
    }

    // a fall doesn't wait for the move delay or for us to stand still (we're not going to be, that's the whole problem), so
    // this just does the swap. altoclef's unplanned fall calls it when the ladder is still in the main inventory
    public boolean fetchClutchItemNow() {
        if (AltoClefSettings.getInstance().isInteractionPaused() || ctx.player().containerMenu != ctx.player().inventoryMenu || !ctx.player().containerMenu.getCarried().isEmpty()) {
            return false;
        }
        if (pickClutchItem(false) != null) {
            return true; // already there
        }
        if (creativeBuild()) {
            return false; // no fall damage to clutch against, and the slot it'd take is one of the builder's
        }
        NonNullList<ItemStack> inv = ctx.player().getInventory().getNonEquipmentItems();
        for (int i = 9; i < 36; i++) {
            if (inv.get(i).is(Items.VINE) || inv.get(i).is(Items.LADDER)) {
                OptionalInt slot = getTempHotbarSlot(s -> false);
                if (slot.isEmpty()) {
                    return false;
                }
                ctx.playerController().windowClick(ctx.player().inventoryMenu.containerId, i, slot.getAsInt(), ContainerInput.SWAP, ctx.player());
                ticksSinceLastInventoryMove = 0;
                Trace.record("swap inv" + i + "<->hot" + slot.getAsInt() + " by clutch");
                return true;
            }
        }
        return false;
    }

    public boolean attemptToPutOnHotbar(int inMainInvy, Predicate<Integer> disallowedHotbar) {
        return attemptToPutOnHotbar(inMainInvy, disallowedHotbar, "other");
    }

    public boolean attemptToPutOnHotbar(int inMainInvy, Predicate<Integer> disallowedHotbar, String who) {
        if (AltoClefSettings.getInstance().isInteractionPaused()) {
            return false;
        }
        OptionalInt destination = getTempHotbarSlot(disallowedHotbar);
        if (destination.isEmpty()) {
            // nowhere to put it is not "it's on the hotbar". this said true and the builder went on to stand in the goal
            // with nothing to click. movePending tells this apart from a swap that's only throttled
            return false;
        }
        return requestSwapWithHotBar(inMainInvy, destination.getAsInt(), who);
    }

    // a swap somebody asked for that the move delay is still holding back. the builder's stall check counts it as
    // something happening
    public boolean movePending() {
        return lastTickRequestedMove != null;
    }

    // the one place a placement click is vetted (see InputOverrideHandler): throwaway() selects slot 7 even when the swap into
    // it was throttled, and a right click with a bucket or a steak in hand empties the bucket or eats the steak
    public boolean handWaitingOnSwap() {
        if (awaitedItem == null) {
            return false;
        }
        LocalPlayer p = ctx.player();
        return ThrowawayPicks.handWaiting(awaitedItem, p.getInventory().getNonEquipmentItems().get(THROWAWAY_SLOT).getItem(), THROWAWAY_SLOT,
                p.getInventory().getSelectedSlot(), awaitedAt, tickCount);
    }

    // put a hotbar slot in hand for someone who is borrowing it (SelfDefenseProcess swaps to a sword and back). nothing
    // is clicked, so the throwaway wait above stays true: picking slot 7 back up while its swap is pending is still
    // "waiting on the swap", and handWaitingOnSwap keeps saying so. false when the hand is somebody else's right now
    public boolean selectHotbar(int slot, String who) {
        LocalPlayer p = ctx.player();
        if (p == null || slot < 0 || slot > 8 || AltoClefSettings.getInstance().isInteractionPaused()) {
            return false;
        }
        if (p.getInventory().getSelectedSlot() != slot) {
            p.getInventory().setSelectedSlot(slot);
            Trace.record("select hot" + slot + " by " + who);
        }
        return true;
    }

    public OptionalInt getTempHotbarSlot(Predicate<Integer> disallowedHotbar) {
        // we're using 0 and 8 for pickaxe and throwaway. the rest goes through ThrowawayPicks so a temp swap can't stomp
        // the slot in hand or the one the next placement is about to pull from (that one was a fun afternoon)
        NonNullList<ItemStack> inv = ctx.player().getInventory().getNonEquipmentItems();
        boolean[] empty = new boolean[9];
        int throwawaySlot = -1;
        for (int i = 0; i < 9; i++) {
            empty[i] = inv.get(i).isEmpty();
            if (throwawaySlot < 0 && Baritone.settings().acceptableThrowawayItems.value.contains(inv.get(i).getItem())) {
                throwawaySlot = i;
            }
        }
        int pending = lastTickRequestedMove == null ? -1 : lastTickRequestedMove[1];
        Random rng = new Random();
        return ThrowawayPicks.tempHotbarSlot(empty, disallowedHotbar::test, ctx.player().getInventory().getSelectedSlot(), throwawaySlot, pending, rng::nextInt);
    }

    private boolean requestSwapWithHotBar(int inInventory, int inHotbar, String who) {
        return requestSwapWithHotBar(inInventory, inHotbar, who, false);
    }

    private boolean requestSwapWithHotBar(int inInventory, int inHotbar, String who, boolean replay) {
        if (AltoClefSettings.getInstance().isInteractionPaused()) {
            return false; // and don't remember it either, it'd go off the second the pause ended
        }
        lastTickRequestedMove = new int[]{inInventory, inHotbar};
        lastTickRequestedWho = who;
        if (!moveReady()) {
            return false;
        }
        ctx.playerController().windowClick(ctx.player().inventoryMenu.containerId, inInventory < 9 ? inInventory + 36 : inInventory, inHotbar, ContainerInput.SWAP, ctx.player());
        ticksSinceLastInventoryMove = 0;
        lastTickRequestedMove = null;
        lastTickRequestedWho = null;
        Trace.record("swap inv" + inInventory + "<->hot" + inHotbar + " by " + who + (replay ? "/replay" : ""));
        return true;
    }

    // the move delay first, so a throttled move doesn't also stop us to wait for it (stationaryForInventoryMove asks for a pause)
    private boolean moveReady() {
        if (ticksSinceLastInventoryMove < Baritone.settings().ticksBetweenInventoryMoves.value) {
            logDebug("Inventory move requested but delaying " + ticksSinceLastInventoryMove + " " + Baritone.settings().ticksBetweenInventoryMoves.value);
            return false;
        }
        if (Baritone.settings().inventoryMoveOnlyIfStationary.value && !baritone.getInventoryPauserProcess().stationaryForInventoryMove()) {
            logDebug("Inventory move requested but delaying until stationary");
            return false;
        }
        return true;
    }

    // someone else's inventory click, held to the same rules as ours: allowInventory, the move delay, standing still. the click
    // itself stays theirs (altoclef's SlotHandler has its own cooldown) and only counts as a move if it went out. no
    // remembering a throttled one like requestSwapWithHotBar does, callers ask again next tick and their slots may have moved
    public boolean inventoryMoveIfAllowed(BooleanSupplier click) {
        if (!Baritone.settings().allowInventory.value || AltoClefSettings.getInstance().isInteractionPaused()
                || ctx.player().containerMenu != ctx.player().inventoryMenu || !moveReady()) {
            return false;
        }
        if (!click.getAsBoolean()) {
            return false;
        }
        ticksSinceLastInventoryMove = 0;
        Trace.record("inventory click by hotbartools");
        return true;
    }

    private int firstValidThrowaway() { // TODO offhand idk
        NonNullList<ItemStack> invy = ctx.player().getInventory().getNonEquipmentItems();
        // same list the movements place from, so the hotbar never gets a stack that has nothing above its reserve
        List<Item> usable = movementThrowaways(true);
        for (int i = 0; i < invy.size(); i++) {
            if (usable.contains(invy.get(i).getItem())) {
                return i;
            }
        }
        return -1;
    }

    private int bestToolAgainst(Block against) {
        NonNullList<ItemStack> invy = ctx.player().getInventory().getNonEquipmentItems();
        int bestInd = -1;
        double bestSpeed = -1;
        for (int i = 0; i < invy.size(); i++) {
            ItemStack stack = invy.get(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (Baritone.settings().itemSaver.value && (stack.getDamageValue() + Baritone.settings().itemSaverThreshold.value) >= stack.getMaxDamage() && stack.getMaxDamage() > 1) {
                continue;
            }
            if (stack.is(ItemTags.PICKAXES)) {
                double speed = ToolSet.calculateSpeedVsBlock(stack, against.defaultBlockState()); // takes into account enchants
                if (speed > bestSpeed) {
                    bestSpeed = speed;
                    bestInd = i;
                }
            }
        }
        return bestInd;
    }

    // movement scope: the planner and the movements both ask this, so they can't disagree about what's in the bag.
    // altoclef saving cobble for a recipe doesn't make a parkour any less in need of a block under its feet, but only the
    // cobble above what it's saving counts. (the planner asks once when the context is built and the movements ask again
    // every placement, so a path planned on a surplus that's since been spent fails in the movement and replans)
    public boolean hasGenericThrowaway() {
        for (Item item : movementThrowaways(true)) {
            if (throwaway(false, stack -> item.equals(stack.getItem()))) {
                return true;
            }
        }
        heldButReserved();
        return false;
    }

    // (a log line only, 14 Dec 2026) no block free to place while the bag holds some of the list: which reserve keeps them, once
    // a minute. at a bridge tip over the lava sea the planner had "0.0 blocks" with 12 basalt and 12 cobblestone in the hotbar,
    // which were placed at once when the survival chain took the wheel (realfort-brug-proef r1): a reserve on the user task's
    // behaviour level, from which task is not known
    private long heldButReservedSaid = Long.MIN_VALUE;

    private void heldButReserved() {
        long now = System.currentTimeMillis();
        if (now - heldButReservedSaid < 60_000) return;
        AltoClefSettings alto = AltoClefSettings.getInstance();
        StringBuilder held = new StringBuilder();
        for (Item item : new LinkedHashSet<>(Baritone.settings().acceptableThrowawayItems.value)) {
            int n = heldCount(item);
            if (n <= 0) continue;
            int reserve = alto.reservedCount(item);
            held.append(held.length() == 0 ? "" : ", ").append(n).append(' ').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath())
                    .append(" (reserve ").append(reserve == AltoClefSettings.FULLY_RESERVED ? "all" : String.valueOf(reserve))
                    .append(alto.isItemProtected(item) ? ", protected" : "").append(')');
        }
        if (held.length() == 0) return;
        heldButReservedSaid = now;
        StringBuilder sources = new StringBuilder();
        adris.altoclef.AltoClef mod = adris.altoclef.AltoClef.getInstance();
        // (the planner asks from its own thread while the main thread may push or pop a level: a read that trips says so)
        try {
            if (mod != null && mod.getBehaviour() != null) {
                for (Item item : new LinkedHashSet<>(Baritone.settings().acceptableThrowawayItems.value)) {
                    if (heldCount(item) <= 0) continue;
                    String says = mod.getBehaviour().reserveSources(item);
                    if (!says.isEmpty()) sources.append(sources.length() == 0 ? "" : "; ")
                            .append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath()).append(" by ").append(says);
                }
            }
        } catch (RuntimeException e) {
            sources.append("unread (").append(e.getClass().getSimpleName()).append(')');
        }
        adris.altoclef.Debug.logInternal("throwaways: none free to place, the bag holds " + held + "; levels: "
                + (sources.length() == 0 ? "none" : sources));
    }

    // how many blocks a path could actually burn right now, the same spare-above-the-reserve count the movements use.
    // the trip ask takes this off what a what-if path needs before it goes collecting
    public int spareThrowawayCount() {
        AltoClefSettings alto = AltoClefSettings.getInstance();
        int total = 0;
        for (Item item : new LinkedHashSet<>(movementThrowaways(true))) {
            total += ThrowawayPicks.spare(heldCount(item), alto.reservedCount(item));
        }
        return total;
    }

    private List<Item> movementThrowaways(boolean allowProtected) {
        AltoClefSettings alto = AltoClefSettings.getInstance();
        // blocks only: every pick of a block to place, the hotbar's throwaway slot and the planner's "can we bridge" come from here
        List<Item> usable = ThrowawayPicks.order(Baritone.settings().acceptableThrowawayItems.value, BlockItem.class::isInstance, alto::isItemProtected, item -> ThrowawayPicks.spare(heldCount(item), alto.reservedCount(item)), allowProtected);
        // (Tuning nether_logs_last) none of those left in the nether: the logs in the bag, above what a recipe keeps
        if (allowProtected && adris.altoclef.util.helpers.Tuning.get("nether_logs_last", 0) > 0 && ctx.world() != null
                && ctx.world().dimension() == net.minecraft.world.level.Level.NETHER) {
            usable = ThrowawayPicks.logsLast(usable, item -> heldCount(item) > 0, heldLogs(), item -> ThrowawayPicks.spare(heldCount(item), alto.reservedCount(item)));
        }
        // (Tuning home_climb_wood) on a walk home the planks and then the logs in the bag, above what the order keeps, are blocks
        // to place after the rest, held or not: they count in the climb's blocks (HomeWalkTask cuts the logs into planks first
        // where the climb is short)
        if (allowProtected && ctx.world() != null && adris.altoclef.tasks.movement.HomeWalkTask.woodClimbs(ctx.world().getGameTime())) {
            usable = ThrowawayPicks.logsLast(usable, item -> false, heldWood(), item -> ThrowawayPicks.spare(heldCount(item), alto.reservedCount(item)));
        }
        return usable;
    }

    // the planks in the bag, then the logs: planks are the ones a walk home cuts its logs into
    private List<Item> heldWood() {
        List<Item> wood = new ArrayList<>();
        for (ItemStack stack : ctx.player().getInventory().getNonEquipmentItems()) {
            if (stack.is(ItemTags.PLANKS) && stack.getItem() instanceof BlockItem && !wood.contains(stack.getItem())) wood.add(stack.getItem());
        }
        wood.addAll(heldLogs().stream().filter(item -> !wood.contains(item)).toList());
        return wood;
    }

    private List<Item> heldLogs() {
        List<Item> logs = new ArrayList<>();
        for (ItemStack stack : ctx.player().getInventory().getNonEquipmentItems()) {
            if (stack.is(ItemTags.LOGS) && stack.getItem() instanceof BlockItem && !logs.contains(stack.getItem())) logs.add(stack.getItem());
        }
        return logs;
    }

    // the same spare-above-the-reserve rule movementThrowaways applies, for the lookups that match a stack by what the builder
    // wants there. those skipped it and would grab a cobble the recipe was saving as long as it was the right block
    private boolean mayBurn(Item item, boolean allowProtected) {
        AltoClefSettings alto = AltoClefSettings.getInstance();
        boolean isProtected = alto.isItemProtected(item);
        int spare = isProtected ? ThrowawayPicks.spare(heldCount(item), alto.reservedCount(item)) : 0;
        return ThrowawayPicks.mayBurn(isProtected, allowProtected, spare);
    }

    // everywhere it could be, a stack in the offhand is just as placeable. read fresh every ask: a placement takes one off
    // the stack, and the next ask has to see that or we'd spend the reserve one block at a time
    private int heldCount(Item item) {
        int total = 0;
        for (ItemStack stack : ctx.player().getInventory().getNonEquipmentItems()) {
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        ItemStack offhand = ctx.player().getItemBySlot(EquipmentSlot.OFFHAND);
        return offhand.is(item) ? total + offhand.getCount() : total;
    }

    // why the lookups came back empty, for the log. same inputs as the real thing, just asked a different way
    public String whyNoThrowaway(boolean allowProtected, int x, int y, int z) {
        AltoClefSettings alto = AltoClefSettings.getInstance();
        List<Item> acceptable = Baritone.settings().acceptableThrowawayItems.value;
        List<Item> usable = movementThrowaways(allowProtected);
        boolean haveAny = false;
        boolean haveUsable = false;
        boolean usableOnHotbar = false;
        NonNullList<ItemStack> inv = ctx.player().getInventory().getNonEquipmentItems();
        for (int i = 0; i <= inv.size(); i++) {
            boolean offhand = i == inv.size();
            Item item = (offhand ? ctx.player().getItemBySlot(EquipmentSlot.OFFHAND) : inv.get(i)).getItem();
            haveAny |= acceptable.contains(item) && item instanceof BlockItem; // a non-block on the list is not a throwaway we have
            if (usable.contains(item)) {
                haveUsable = true;
                usableOnHotbar |= i < 9 || offhand;
            }
        }
        return ThrowawayPicks.classify(alto.isInteractionPaused(), alto.shouldAvoidPlacingAt(x, y, z), haveAny, haveUsable, usableOnHotbar).why;
    }

    // a clutch is a parachute for fall damage. creative and friends take none, and the builder's ladders are schematic
    // blocks, a clutch would hang one where the file wants air and the builder would break it again right under us
    public boolean clutchAllowed() {
        return ExperimentalMovement.allowLadderClutch() && clutchWanted();
    }

    // the half of that altoclef's water bucket clutch asks too (MLGBucketFallChain), its bucket or hay bale is just as
    // much a block in the build as our ladder
    public boolean clutchWanted() {
        LocalPlayer player = ctx.player();
        return player != null && !player.getAbilities().invulnerable
                && baritone.getPathingControlManager().mostRecentInControl().orElse(null) != baritone.getBuilderProcess();
    }

    // vine first, it has no collision box so we can't land on top of it or get the placement refused for standing in it
    // hotbar only, same as the water bucket: there's no time to shuffle the inventory in the middle of a fall
    public Item pickClutchItem(boolean select) {
        if (throwaway(select, stack -> stack.is(Items.VINE), false)) {
            return Items.VINE;
        }
        if (throwaway(select, stack -> stack.is(Items.LADDER), false)) {
            return Items.LADDER;
        }
        return null;
    }

    // allowProtected is the movement scope: a path that needs a block under it right now beats a recipe's stash.
    // anything that isn't mid-movement (backfill) passes false and leaves altoclef's items alone
    public boolean selectThrowawayForLocation(boolean select, int x, int y, int z, boolean allowProtected) {
        AltoClefSettings alto = AltoClefSettings.getInstance();
        if (alto.isInteractionPaused() || alto.shouldAvoidPlacingAt(x, y, z)) {
            return false;
        }
        BlockState maybe = baritone.getBuilderProcess().placeAt(x, y, z, baritone.bsi.get0(x, y, z));
        // only on the builder's own paths, its costOfPlacingAt already went around these cells. anybody else's planner
        // priced them like any other cell and would just fail the movement over and over
        boolean builderPath = maybe != null && baritone.getPathingControlManager().mostRecentInControl().orElse(null) == baritone.getBuilderProcess();
        if (builderPath && !PlaceRules.aimProof(maybe)) {
            // anything short of aim proof: a stair or a slab from a movement comes out however it's aimed, and a fence
            // isn't a full cube so it isn't aim proof either. the builder does all of those itself
            return false;
        }
        // somebody else's movement placing an aimed block puts it down however it happened to be looking (a ladder facing
        // wherever we were turned, the guess below fakes the click), so those get a plain throwaway and the builder sorts
        // the cell out later. slabs count as aimed too (type, see PlaceRules.AIMED). a fence or a wall has nothing to
        // aim and still gets the real thing
        boolean aimed = maybe != null && PlaceRules.aimed(maybe);
        if (maybe != null && !aimed && throwaway(select, stack -> stack.getItem() instanceof BlockItem && mayBurn(stack.getItem(), allowProtected) && maybe.equals(((BlockItem) stack.getItem()).getBlock().getStateForPlacement(new BlockPlaceContext(new UseOnContext(ctx.world(), ctx.player(), InteractionHand.MAIN_HAND, stack, new BlockHitResult(new Vec3(ctx.player().position().x, ctx.player().position().y, ctx.player().position().z), Direction.UP, ctx.playerFeet(), false)) {}))))) {
            return true; // gotem
        }
        if (maybe != null && !aimed && throwaway(select, stack -> stack.getItem() instanceof BlockItem && mayBurn(stack.getItem(), allowProtected) && ((BlockItem) stack.getItem()).getBlock().equals(maybe.getBlock()))) {
            return true;
        }
        // creative and not on the hotbar yet: the builder hands it over like one of its own clicks. its costOfPlacingAt
        // already priced this cell as placeable, so saying no here would be the recalc forever from above
        if (builderPath && baritone.getBuilderProcess().creativeHand(maybe, select)) {
            return true;
        }
        if (builderPath) {
            // no cobble in a cell the build wants filled: it got kept as scaffolding and broken back out at cleanup
            return false;
        }
        List<Item> order = movementThrowaways(allowProtected);
        List<Item> picks = netherBridgeStone(order, x, y, z);
        for (Item item : picks) {
            if (throwaway(select, stack -> item.equals(stack.getItem()))) {
                if (select && picks != order) {
                    noteBridgeStone(order, item);
                }
                return true;
            }
        }
        return false;
    }

    // (Tuning nether_bridge_stone, on) the stones a ghast's ball never breaks, see ThrowawayPicks.stoneFirst
    private static final List<Item> BLAST_PROOF_STONES = List.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.BLACKSTONE);
    private long bridgeStoneLoggedAt = Long.MIN_VALUE / 2;

    // (nether_bridge_stone) the order for the cell (x, y, z): in the nether with lava or a deep drop under it, the stones ahead of
    // every block a ghast's ball breaks, a blast-proof block ahead of them staying there (the resistance is the block's own).
    // what lies under the cell is read from the loaded chunks only (CliffAvoidance.of reads an unloaded chunk as solid)
    private List<Item> netherBridgeStone(List<Item> order, int x, int y, int z) {
        if (adris.altoclef.util.helpers.Tuning.get("nether_bridge_stone", 0) <= 0) {
            return order;
        }
        boolean nether = ExperimentalMovement.inNether(ctx.world());
        // the cell is the floor of feet one above it: deepUnder counts the open cells from under the cell down
        // (a rim's step too, with the drop beside it and solid ground right under it)
        CliffAvoidance.Cells cells = CliffAvoidance.of(baritone.bsi);
        boolean deep = nether && (CliffAvoidance.deepUnder(cells, x, y + 1, z, ThrowawayPicks.DEEP_DROP)
                || CliffAvoidance.deepBeside(cells, x, y + 1, z, ThrowawayPicks.DEEP_DROP));
        return ThrowawayPicks.stoneFirst(order, nether, deep, BLAST_PROOF_STONES,
                InventoryBehavior::blastProof, this::heldCount, ThrowawayPicks.STONE_FLOOR);
    }

    // (Tuning wall_blast_proof, a fix of 13 Dec 2026, on) the same order for a block put in by hand rather than by a path
    // (CornerWallTask.wallItems with a cell: a rim guard's drop side, a cover's wall): the rim guard put netherrack on the
    // drop side of a bridge tip over the lava sea with 10 blackstone in the bag, and a ghast's ball blew that block from
    // under the feet. order: the blocks in the bag in the placer's own sequence; held: how many of an item the bag holds
    public static List<Item> wallOrder(List<Item> order, boolean nether, boolean deepUnder, java.util.function.ToIntFunction<Item> held) {
        return ThrowawayPicks.stoneFirst(order, nether, deepUnder, BLAST_PROOF_STONES, InventoryBehavior::blastProof, held, ThrowawayPicks.STONE_FLOOR);
    }

    // a block a ghast's ball cannot break (ThrowawayPicks.blastProof on the block's own resistance)
    public static boolean blastProof(Item item) {
        return item instanceof BlockItem block && ThrowawayPicks.blastProof(block.getBlock().getExplosionResistance());
    }

    // (wall_blast_proof) what a wall cell over lava or a deep drop wants in hand: a block a ball cannot break, a stone only while
    // the bag holds more than the floor of them all together (as stoneFirst: the stand's and the pickaxe's stone stay)
    public static java.util.function.Predicate<Item> wallProof(java.util.function.ToIntFunction<Item> held) {
        long total = 0;
        for (Item stone : BLAST_PROOF_STONES) {
            total += held.applyAsInt(stone);
        }
        boolean spare = total > ThrowawayPicks.STONE_FLOOR;
        return item -> blastProof(item) && (spare || !BLAST_PROOF_STONES.contains(item));
    }

    // the depth under a cell that counts for wallOrder, as for the bridge (ThrowawayPicks.DEEP_DROP)
    public static int blastDeepDrop() {
        return ThrowawayPicks.DEEP_DROP;
    }

    // (nether_bridge_stone) said when the pick is not what the plain order would have put there, at most once in ten seconds
    private void noteBridgeStone(List<Item> order, Item picked) {
        long now = System.currentTimeMillis();
        if (now - bridgeStoneLoggedAt < 10_000) {
            return;
        }
        for (Item item : order) {
            if (throwaway(false, stack -> item.equals(stack.getItem()))) {
                if (!item.equals(picked)) {
                    bridgeStoneLoggedAt = now;
                    logDebug("bridging with " + BuiltInRegistries.ITEM.getKey(picked).getPath() + ", not " + BuiltInRegistries.ITEM.getKey(item).getPath()
                            + ": lava or a drop of " + ThrowawayPicks.DEEP_DROP + " or more under or beside the cell, a ghast's ball cannot break it (nether_bridge_stone)");
                }
                return;
            }
        }
    }

    public boolean throwaway(boolean select, Predicate<? super ItemStack> desired) {
        // no bag swaps into slot 7 during a creative build, see creativeBuild
        return throwaway(select, desired, Baritone.settings().allowInventory.value && !creativeBuild());
    }

    public boolean throwaway(boolean select, Predicate<? super ItemStack> desired, boolean allowInventory) {
        if (AltoClefSettings.getInstance().isInteractionPaused()) {
            return false; // no selecting, no swapping, and nothing counts as being in the hotbar
        }
        // the totem has the hand in lava at the last hp (TotemRules.lavaHold): the climb goes on, without its block
        if (adris.altoclef.control.TotemHand.lavaHold()) {
            select = false;
        }
        LocalPlayer p = ctx.player();
        NonNullList<ItemStack> inv = p.getInventory().getNonEquipmentItems();
        if (select) {
            awaitedItem = null; // whatever we pick now is picked fresh, an old wait is not about it
        }
        for (int i = 0; i < 9; i++) {
            ItemStack item = inv.get(i);
            // this usage of settings() is okay because it's only called once during pathing
            // (while creating the CalculationContext at the very beginning)
            // and then it's called during execution
            // since this function is never called during cost calculation, we don't need to migrate
            // acceptableThrowawayItems to the CalculationContext
            if (desired.test(item)) {
                if (select) {
                    p.getInventory().setSelectedSlot(i);
                }
                return true;
            }
        }
        if (desired.test(p.getItemBySlot(EquipmentSlot.OFFHAND))) {
            // main hand takes precedence over off hand
            // that means that if we have block A selected in main hand and block B in off hand, right clicking places block B
            // we've already checked above ^ and the main hand can't possible have an acceptablethrowawayitem
            // so we need to select in the main hand something that doesn't right click
            // so not a shovel, not a hoe, not a block, etc
            for (int i = 0; i < 9; i++) {
                ItemStack item = inv.get(i);
                if (item.isEmpty() || item.is(ItemTags.PICKAXES)) {
                    if (select) {
                        p.getInventory().setSelectedSlot(i);
                    }
                    return true;
                }
            }
        }

        if (allowInventory) {
            for (int i = 9; i < 36; i++) {
                if (desired.test(inv.get(i))) {
                    if (select) {
                        // a throttled swap stays pending and lands on a later tick, slot 7 is selected so it lands in hand.
                        // until then nothing may click, see handWaitingOnSwap
                        boolean landed = requestSwapWithHotBar(i, THROWAWAY_SLOT, "throwaway");
                        p.getInventory().setSelectedSlot(THROWAWAY_SLOT);
                        awaitedItem = landed ? null : inv.get(i).getItem();
                        awaitedAt = tickCount;
                    }
                    return true;
                }
            }
        }

        return false;
    }
}
