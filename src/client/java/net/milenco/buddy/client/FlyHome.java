package net.milenco.buddy.client;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import net.milenco.buddy.version.Game;

/**
 * (the autopilot's fly_home, off; steering 215) The way home of an order from a stocked base by elytra. The stocking pass
 * of an order whose way stays in the overworld takes the base's elytra and a stack of rockets (Alto.pack); the elytra
 * stays in the bag meanwhile and the chestplate stays on (elytraCounts, Stash.armour). With the goods in the bag on the
 * walk home in the overworld, the bed at least fly_home_min blocks across, the buddy standing in the open with room to
 * climb, dry, and no monster or creeper within a landing spot's clearances (LandingSafety), the buddy stands still, opens
 * the inventory (E), swaps the chestplate for the elytra, closes it, and flies to the bed (Glide.flyHome); after the
 * landing the chestplate goes back on the same way, and the walk home takes up again for the last blocks. The autopilot
 * is held from the stand still to the swap back (holds, Jobs.autopilot), for its chains would fight the flight.
 * <p>
 * Never with the inventory open while hurt or with a monster near: the swap stops, the inventory shuts, and a swap back
 * that cannot be made standing still is left to Stash.wearBest. A flight that cannot start or does not land is not tried
 * again for a minute; a spot not open enough is looked at again after ten seconds, the walk going on meanwhile.
 */
final class FlyHome {
	private FlyHome() {}

	/** Blocks across from the bed under which the buddy walks home (fly_home_min's fallback); the rockets the pass takes. */
	static final double MIN_DIST = 300;
	static final int ROCKETS = 64;
	/** A spot not open enough is looked at again after LOOK_MS; a flight home that failed is not tried for RETRY_MS (game ms). */
	static final long LOOK_MS = 10_000, RETRY_MS = 60_000;
	/** Ticks standing still before the inventory opens; ticks the stand still may take before it is given up. */
	private static final int STILL_TICKS = 5, STILL_MAX = 60;
	/** How far around the buddy monsters are looked for. */
	private static final int MOB_REACH = 24;
	/** The chest's slot in the inventory's menu (5 head, 6 chest, 7 legs, 8 feet). */
	private static final int CHEST_SLOT = 6;

	private enum Phase { IDLE, STILL_ON, SWAP_ON, FLY, STILL_BACK, SWAP_BACK }

	private static Phase phase = Phase.IDLE;
	private static BlockPos bed;
	/** On the orders' game clock: when the open sky is looked at next. */
	private static long nextLook = Long.MIN_VALUE;
	/** The wall clock of the last tick: a flight home no longer ticked holds the autopilot no more (holds). */
	private static long lastTickAt;
	private static int phaseTicks, stillTicks, wait, click, from = -1;
	private static boolean screenOpen, chatWasOpen;
	private static long flownAt;

	// ---------- the decision (pure) ----------

	/**
	 * Why the buddy does not fly home now, null when it does (pure, FlyHomeTest): the switch on, in the overworld with the
	 * order's goods in the bag, the bed at least {@code min} blocks across, an elytra above Glide's landing margin and rockets
	 * in the bag, out of the water, standing in the open with room to climb, no monster within LandingSafety.HOSTILE_CLEAR
	 * and no creeper within LandingSafety.CREEPER_CLEAR (a landing spot's clearances).
	 */
	static String no(boolean on, boolean overworld, boolean goods, double dist, double min, boolean open, boolean inWater,
			double nearestHostile, double nearestCreeper, int elytraLeft, int rockets) {
		if (!on) return "fly_home off";
		if (!overworld) return "not in the overworld";
		if (!goods) return "no goods in the bag";
		if (dist < min) return "the bed is near";
		if (elytraLeft <= Glide.LOW_ELYTRA) return "no elytra fit to fly";
		if (rockets <= 0) return "no rockets";
		if (inWater) return "in water";
		if (!open) return "no open sky";
		if (nearestHostile < LandingSafety.HOSTILE_CLEAR) return "a monster near";
		if (nearestCreeper < LandingSafety.CREEPER_CLEAR) return "a creeper near";
		return null;
	}

	/** The buddy flies home now (no gives no reason). */
	static boolean shouldFly(boolean on, boolean overworld, boolean goods, double dist, double min, boolean open, boolean inWater,
			double nearestHostile, double nearestCreeper, int elytraLeft, int rockets) {
		return no(on, overworld, goods, dist, min, open, inWater, nearestHostile, nearestCreeper, elytraLeft, rockets) == null;
	}

	/** The pass takes the flight's elytra and rockets for this order: not for an order of either, which the pass would bring. */
	static boolean packs(String item) {
		String i = item == null ? "" : item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
		return !i.equals("elytra") && !i.equals("firework_rocket");
	}

	// ---------- what the rest of the buddy asks ----------

	/** The flight home under way: its tick in Follow's chain comes before the wait behind a menu. */
	static boolean busy() { return phase != Phase.IDLE; }

	/** The autopilot held (Jobs.autopilot): the flight home under way on an order, and ticked within the last two seconds. */
	static boolean holds() {
		return phase != Phase.IDLE && Obtain.item() != null && System.currentTimeMillis() - lastTickAt < 2000;
	}

	/**
	 * An elytra counts as the best chest piece (Stash.armour): always, except on an order with fly_home on, where only while
	 * a flight wants it (Glide flies, or the flight home puts it on or flies). Otherwise the chestplate stays worn and the
	 * packed elytra in the bag.
	 */
	static boolean elytraCounts() {
		if (Obtain.item() == null || !Alto.flyHomeOn()) return true;
		return Glide.active() || phase == Phase.STILL_ON || phase == Phase.SWAP_ON || phase == Phase.FLY;
	}

	// ---------- the start ----------

	/**
	 * On the walk home in the overworld (Obtain.homeTick), at most once every LOOK_MS: true when the flight home begins here
	 * (the stand still for the swap first). False with the switch off, and wherever it does not fly (the walk goes on).
	 */
	static boolean begins(LocalPlayer p, BlockPos homeBed) {
		if (phase != Phase.IDLE || homeBed == null || !Alto.flyHomeOn()) return false;
		long now = OrderClock.ms(p.level());
		// (a wait longer than the retry is one from another order's clock: none)
		if (now < nextLook && nextLook - now <= RETRY_MS) return false;
		nextLook = now + LOOK_MS;
		Vec3 to = Vec3.atBottomCenterOf(homeBed);
		double dist = Math.hypot(to.x - p.getX(), to.z - p.getZ());
		String item = Obtain.item();
		boolean overworld = p.level().dimension().equals(Level.OVERWORLD);
		boolean goods = item != null && ObtainSteps.count(p, item) > 0;
		boolean wet = p.isInLiquid();
		int elytra = elytraLeft(p), rockets = Glide.rockets(p);
		double min = Alto.flyHomeMin();
		// the cheap checks first; the sky and the monsters only where the rest would fly
		if (no(true, overworld, goods, dist, min, true, wet, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, elytra, rockets) != null) return false;
		boolean open = !p.isPassenger() && p.onGround() && p.level().canSeeSky(p.blockPosition().above()) && Glide.canClimbToward(p, to);
		double[] near = nearest(p);
		if (no(true, overworld, goods, dist, min, open, wet, near[0], near[1], elytra, rockets) != null) return false;
		bed = homeBed.immutable();
		to(Phase.STILL_ON);
		lastTickAt = System.currentTimeMillis();
		return true;
	}

	// ---------- the tick ----------

	/** Every tick while busy, from Follow's chain. True: the flight home has the keys. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		lastTickAt = System.currentTimeMillis();
		phaseTicks++;
		if (!p.isAlive()) {
			screenOpen = false;
			Exchange.emit("flight", "action", "home failed", "why", "dead", "phase", phaseName());
			retryLater(p);
			to(Phase.IDLE);
			return false;
		}
		if (Obtain.item() == null || !AfkHelperClient.active() || AfkConfig.get().afk) {
			closeInventory(mc, p);
			Exchange.emit("flight", "action", "home failed", "why", "the order is off", "phase", phaseName());
			to(Phase.IDLE);
			return false;
		}
		switch (phase) {
			case STILL_ON -> stillOn(mc, p);
			case SWAP_ON -> swapOn(mc, p);
			case FLY -> fly(p);
			case STILL_BACK -> stillBack(mc, p);
			case SWAP_BACK -> swapBack(mc, p);
			default -> { }
		}
		return true;
	}

	/** Standing still for the swap: the inventory opens once the buddy stands, with no monster near and unhurt. */
	private static void stillOn(Minecraft mc, LocalPlayer p) {
		String d = danger(p);
		if (d != null) { fail(mc, p, d); return; }
		if (standStill(mc, p)) {
			openInventory(mc, p);
			to(Phase.SWAP_ON);
		} else if (phaseTicks > STILL_MAX) fail(mc, p, "could not stand still");
	}

	/**
	 * With E open, a click at a time at a player's pace: the elytra picked up, put on the chest (the chestplate comes up on
	 * the cursor), the chestplate put where the elytra lay, rockets onto an empty hotbar slot when none are there; then the
	 * inventory shuts and the flight to the bed begins.
	 */
	private static void swapOn(Minecraft mc, LocalPlayer p) {
		String d = danger(p);
		if (d != null) { fail(mc, p, d); return; }
		if (!(Game.openScreen(mc) instanceof InventoryScreen)) { screenOpen = false; fail(mc, p, "the inventory closed"); return; }
		if (wait-- > 0) return;
		wait = pause();
		int id = p.inventoryMenu.containerId;
		switch (click) {
			case 0 -> {
				if (fitElytraWorn(p)) { click = 3; wait = 0; return; }
				int e = bestElytra(p);
				if (e < 0) { fail(mc, p, "no elytra in the bag"); return; }
				from = menuSlot(e);
				Game.click(mc.gameMode, id, from, p);
				click = 1;
			}
			case 1 -> {
				if (!LivingEntity.canGlideUsing(p.inventoryMenu.getCarried(), EquipmentSlot.CHEST)) { fail(mc, p, "the elytra was not picked up"); return; }
				Game.click(mc.gameMode, id, CHEST_SLOT, p);
				click = 2;
			}
			case 2 -> {
				// the chestplate that came off onto the cursor goes where the elytra lay (none worn: nothing on the cursor)
				if (!p.inventoryMenu.getCarried().isEmpty() && p.inventoryMenu.getSlot(from).getItem().isEmpty()) Game.click(mc.gameMode, id, from, p);
				else wait = 0;
				click = 3;
			}
			case 3 -> {
				if (!rocketsToHotbar(mc, p)) wait = 0;
				click = 4;
			}
			default -> {
				closeInventory(mc, p);
				if (!fitElytraWorn(p)) { fail(mc, p, "the elytra did not go on"); return; }
				Vec3 to = Vec3.atBottomCenterOf(bed);
				double dist = Math.hypot(to.x - p.getX(), to.z - p.getZ());
				// Glide says why it cannot ("cannot"), and the chestplate goes back on
				if (!Glide.flyHome(p, to)) { fail(mc, p, "cannot fly"); return; }
				flownAt = OrderClock.ms(p.level());
				to(Phase.FLY);
				Exchange.emit("flight", "action", "home", "dist", Math.round(dist), "bed", where(bed), "rockets", Glide.rockets(p),
					"elytra", Glide.elytraLeft(p));
			}
		}
	}

	/** The flight under way (Glide steers); once down, how it ended, and the chestplate back on. */
	private static void fly(LocalPlayer p) {
		if (Glide.active()) return;
		String why = Glide.lastEnd();
		long s = (OrderClock.ms(p.level()) - flownAt) / 1000;
		double left = Math.round(across(p) * 10) / 10.0;
		if ("landed".equals(why) && !p.isInLiquid()) {
			Exchange.emit("flight", "action", "home landed", "dist", left, "s", s);
		} else {
			Exchange.emit("flight", "action", "home failed", "why", why == null ? "the flight ended" : why, "dist", left, "s", s);
			retryLater(p);
		}
		to(Phase.STILL_BACK);
	}

	/** Standing still for the swap back; hurt or with a monster near, the swap is left to Stash.wearBest and the walk goes on. */
	private static void stillBack(Minecraft mc, LocalPlayer p) {
		if (!LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST) || chestplate(p) < 0) {
			// no elytra worn, or no chestplate to put on: nothing to swap
			to(Phase.IDLE);
			return;
		}
		String d = danger(p);
		if (d != null) { backLeft(mc, p, d); return; }
		if (standStill(mc, p)) {
			openInventory(mc, p);
			to(Phase.SWAP_BACK);
		} else if (phaseTicks > STILL_MAX) backLeft(mc, p, "could not stand still");
	}

	/** With E open: the chestplate picked up, put on the chest (the elytra comes up on the cursor), the elytra where it lay. */
	private static void swapBack(Minecraft mc, LocalPlayer p) {
		String d = danger(p);
		if (d != null) { backLeft(mc, p, d); return; }
		if (!(Game.openScreen(mc) instanceof InventoryScreen)) { screenOpen = false; backLeft(mc, p, "the inventory closed"); return; }
		if (wait-- > 0) return;
		wait = pause();
		int id = p.inventoryMenu.containerId;
		switch (click) {
			case 0 -> {
				int c = chestplate(p);
				if (c < 0) { backLeft(mc, p, "no chestplate in the bag"); return; }
				from = menuSlot(c);
				Game.click(mc.gameMode, id, from, p);
				click = 1;
			}
			case 1 -> {
				if (p.inventoryMenu.getCarried().isEmpty()) { backLeft(mc, p, "the chestplate was not picked up"); return; }
				Game.click(mc.gameMode, id, CHEST_SLOT, p);
				click = 2;
			}
			case 2 -> {
				if (!p.inventoryMenu.getCarried().isEmpty() && p.inventoryMenu.getSlot(from).getItem().isEmpty()) Game.click(mc.gameMode, id, from, p);
				else wait = 0;
				click = 3;
			}
			default -> {
				closeInventory(mc, p);
				Exchange.emit("flight", "action", "home swap back", "on", AfkHelperClient.itemId(p.getItemBySlot(EquipmentSlot.CHEST)));
				to(Phase.IDLE);
			}
		}
	}

	// ---------- the pieces ----------

	private static void to(Phase next) {
		phase = next;
		phaseTicks = 0;
		stillTicks = 0;
		click = 0;
		wait = pause();
		if (next == Phase.IDLE) { from = -1; bed = null; }
	}

	/** The flight home ends short of its flight or without the landing: the inventory shut, the elytra off again where it went on. */
	private static void fail(Minecraft mc, LocalPlayer p, String why) {
		closeInventory(mc, p);
		Exchange.emit("flight", "action", "home failed", "why", why, "phase", phaseName(), "dist", Math.round(across(p)));
		retryLater(p);
		boolean on = LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST);
		to(on && phase != Phase.STILL_ON ? Phase.STILL_BACK : Phase.IDLE);
	}

	/** The swap back left to Stash.wearBest (the elytra counts for nothing once idle): the inventory shut, the walk on. */
	private static void backLeft(Minecraft mc, LocalPlayer p, String why) {
		closeInventory(mc, p);
		Exchange.emit("flight", "action", "home swap back", "on", AfkHelperClient.itemId(p.getItemBySlot(EquipmentSlot.CHEST)), "why", why);
		to(Phase.IDLE);
	}

	private static void retryLater(LocalPlayer p) {
		nextLook = OrderClock.ms(p.level()) + RETRY_MS;
	}

	/** Hurt, wet, burning, or a monster or creeper within a landing spot's clearances: no inventory open, no swap. */
	private static String danger(LocalPlayer p) {
		if (p.hurtTime > 0) return "hurt";
		if (p.isInLiquid()) return "in water";
		if (p.isOnFire()) return "on fire";
		double[] n = nearest(p);
		if (n[0] < LandingSafety.HOSTILE_CLEAR) return "a monster near";
		if (n[1] < LandingSafety.CREEPER_CLEAR) return "a creeper near";
		return null;
	}

	/** The nearest monster that is no creeper and the nearest creeper within MOB_REACH (neutral ones left out, as Glide's). */
	private static double[] nearest(LocalPlayer p) {
		double hostile = Double.POSITIVE_INFINITY, creeper = Double.POSITIVE_INFINITY;
		for (Monster m : p.level().getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(MOB_REACH), x -> x.isAlive() && !(x instanceof NeutralMob))) {
			double d = m.distanceTo(p);
			if (m instanceof Creeper) creeper = Math.min(creeper, d);
			else hostile = Math.min(hostile, d);
		}
		return new double[] { hostile, creeper };
	}

	/**
	 * Every movement key let go; true once the buddy has stood still on the ground for STILL_TICKS, with no other screen up,
	 * nothing on the cursor and not eating (an item moves only standing still, never while walking).
	 */
	private static boolean standStill(Minecraft mc, LocalPlayer p) {
		var o = mc.options;
		for (var k : new net.minecraft.client.KeyMapping[] { o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keySprint, o.keyShift, o.keyAttack, o.keyUse })
			HeldKeys.set(k, false);
		var screen = Game.openScreen(mc);
		boolean free = screen == null || screen instanceof ChatScreen || screen instanceof PauseScreen;
		boolean still = free && p.onGround() && p.getDeltaMovement().horizontalDistance() < 0.01 && !AfkHelperClient.isEating()
			&& p.containerMenu == p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty();
		stillTicks = still ? stillTicks + 1 : 0;
		return stillTicks >= STILL_TICKS;
	}

	/** E: the inventory screen, as the game opens it. The chat comes back after it, as after a chest (else the pause menu opens). */
	private static void openInventory(Minecraft mc, LocalPlayer p) {
		chatWasOpen = Game.openScreen(mc) instanceof ChatScreen;
		mc.setScreenAndShow(new InventoryScreen(p));
		screenOpen = true;
	}

	/** The inventory shut as the game shuts it (the close sent to the server), when it is still the one opened here. */
	private static void closeInventory(Minecraft mc, LocalPlayer p) {
		if (!screenOpen) return;
		screenOpen = false;
		if (!(Game.openScreen(mc) instanceof InventoryScreen)) return;
		p.closeContainer();
		if (chatWasOpen) mc.setScreenAndShow(new ChatScreen("", false));
	}

	/**
	 * A stack of rockets onto an empty hotbar slot with the inventory open, when the hotbar holds none: the first rocket of
	 * the take-off then needs no click mid-air (Glide's rocketSlot). False when there was nothing to do.
	 */
	private static boolean rocketsToHotbar(Minecraft mc, LocalPlayer p) {
		var inv = p.getInventory();
		int empty = -1;
		for (int i = 0; i < 9; i++) {
			if (Glide.plainRocket(inv.getItem(i))) return false;
			if (empty < 0 && inv.getItem(i).isEmpty()) empty = i;
		}
		if (empty < 0) return false;
		for (int i = 9; i < 36; i++)
			if (Glide.plainRocket(inv.getItem(i))) {
				Game.swapWithHotbar(mc.gameMode, p.inventoryMenu.containerId, i, empty, p);
				return true;
			}
		return false;
	}

	/** The bag's slot of the elytra with the most gliding left, above Glide's landing margin; -1 for none. */
	private static int bestElytra(LocalPlayer p) {
		int best = -1, most = Glide.LOW_ELYTRA;
		for (int i = 0; i < 36; i++) {
			ItemStack st = p.getInventory().getItem(i);
			if (!LivingEntity.canGlideUsing(st, EquipmentSlot.CHEST)) continue;
			int left = st.getMaxDamage() - st.getDamageValue();
			if (left > most) { most = left; best = i; }
		}
		return best;
	}

	/** The gliding left of the best elytra worn or in the bag. */
	private static int elytraLeft(LocalPlayer p) {
		int e = bestElytra(p);
		ItemStack st = e < 0 ? ItemStack.EMPTY : p.getInventory().getItem(e);
		return Math.max(Glide.elytraLeft(p), st.isEmpty() ? 0 : st.getMaxDamage() - st.getDamageValue());
	}

	private static boolean fitElytraWorn(LocalPlayer p) {
		return LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST) && Glide.elytraLeft(p) > Glide.LOW_ELYTRA;
	}

	/** The bag's slot of the best chestplate (no elytra), -1 for none. */
	private static int chestplate(LocalPlayer p) {
		int best = -1;
		double most = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack st = p.getInventory().getItem(i);
			Equippable e = st.get(DataComponents.EQUIPPABLE);
			if (e == null || e.slot() != EquipmentSlot.CHEST || st.has(DataComponents.GLIDER)) continue;
			double a = Stash.armour(st, EquipmentSlot.CHEST);
			if (a > most) { most = a; best = i; }
		}
		return best;
	}

	/** The inventory's menu slot of a bag slot: the hotbar is 36 to 44 there. */
	private static int menuSlot(int i) { return i < 9 ? 36 + i : i; }

	/** Blocks across from the bed, 0 without one. */
	private static double across(LocalPlayer p) {
		if (bed == null) return 0;
		return Math.hypot(bed.getX() + 0.5 - p.getX(), bed.getZ() + 0.5 - p.getZ());
	}

	/** A player's pause between two clicks, in ticks (150 to 350 ms). */
	private static int pause() { return ThreadLocalRandom.current().nextInt(3, 8); }

	private static String phaseName() { return phase.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '); }

	private static String where(BlockPos b) { return b == null ? "" : b.getX() + "," + b.getY() + "," + b.getZ(); }
}
