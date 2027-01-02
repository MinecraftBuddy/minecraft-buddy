package net.milenco.buddy.client;

/**
 * AltoClef (MIT, in Soprano's fork, github.com/AverWasTaken/soprano) keeps the buddy alive while it gets an order: its
 * chains that fight (mob defense: the force field, the shield up against arrows and creepers, running from a crowd),
 * eat, get out of lava, fire and water, and catch a fall with a bucket. The buddy's own planner, kit, mines, nights and
 * walls stay; its own fight, flight, creeper shield and meals stand down while this is on. What holds up here is meant
 * to be taken into the buddy itself later.
 *
 * <p>AltoClef runs its chains only while its task runner is up, which {@code altoRunsWhenIdle} keeps up without a task
 * of its own; it is switched on for an order and off again after it. When one of its chains holds the wheel (its pick
 * of the chains asks above nothing), the buddy lets go of every key and of Baritone and waits; a chain that only acts
 * without the wheel (the force field) lets the order go on. Only this class names AltoClef's classes, and only after
 * {@link #present()}. And it hands their objects on only as their own type or as Object, never as a supertype: the
 * verifier loads both types to check that, when the class is linked, and without the jar the mod then failed on its
 * first tick (AutopilotLinkTest).
 */
final class Alto {
	private Alto() {}

	private static Boolean present;
	private static boolean up;
	private static String holder, told, toldWait;
	private static long toldSince;
	/** A task of AltoClef's that the buddy started for a step of its order (food) runs. */
	private static boolean delegated;
	private static boolean savedBoats, savedFreeLook = true, savedBucketFall = true, savedAvoid, savedBlast = true, savedInv, savedInvStill;
	private static java.util.List<net.minecraft.world.item.Item> savedImportant;

	/** What an order keeps whatever the bag's room: the brew, the portal, the nether's gear, what it is all for. */
	private static final net.minecraft.world.item.Item[] KEEP = {
		net.minecraft.world.item.Items.NETHER_WART, net.minecraft.world.item.Items.MAGMA_CREAM, net.minecraft.world.item.Items.BLAZE_POWDER,
		net.minecraft.world.item.Items.REDSTONE, net.minecraft.world.item.Items.POTION, net.minecraft.world.item.Items.OBSIDIAN,
		net.minecraft.world.item.Items.FLINT_AND_STEEL, net.minecraft.world.item.Items.GOLDEN_HELMET, net.minecraft.world.item.Items.GOLDEN_BOOTS, net.minecraft.world.item.Items.SHIELD,
		net.minecraft.world.item.Items.WATER_BUCKET, net.minecraft.world.item.Items.BLAZE_ROD, net.minecraft.world.item.Items.ENDER_PEARL,
		net.minecraft.world.item.Items.GOLDEN_APPLE, net.minecraft.world.item.Items.TOTEM_OF_UNDYING };

	private static java.util.List<net.minecraft.world.item.Item> withKeep(java.util.List<net.minecraft.world.item.Item> base) {
		var out = new java.util.ArrayList<>(base);
		for (var i : KEEP) if (!out.contains(i)) out.add(i);
		// (fly_home, off) and the flight home's elytra and rockets, packed at the base for the way back
		if (flyHomeOn())
			for (var i : new net.minecraft.world.item.Item[] { net.minecraft.world.item.Items.ELYTRA, net.minecraft.world.item.Items.FIREWORK_ROCKET })
				if (!out.contains(i)) out.add(i);
		return java.util.List.copyOf(out);
	}

	/** Soprano with AltoClef is loaded. */
	static boolean present() {
		if (present == null) {
			boolean p = Bari.present();
			if (p) try { Class.forName("adris.altoclef.AltoClef"); } catch (Throwable t) { p = false; }
			present = p;
			if (p) orderGate();
		}
		return present;
	}

	/**
	 * (the autopilot's OrderGate) The autopilot's knock steer and its edge brake's idle keys act only while an order is under
	 * way: they were decided and measured for orders, and a companion with no order falls as it did without the autopilot.
	 * Handed over once, as the autopilot is found; an older autopilot without the gate acts always, as before.
	 */
	private static void orderGate() {
		try {
			adris.altoclef.control.OrderGate.set(Obtain::on);
		} catch (LinkageError e) {
			// an autopilot before the gate
		}
	}

	/**
	 * AltoClef's one instance once it is up (its task runner and user chain made), else null. Soprano makes it on its
	 * first tick with a world, which can come after the first tick of an order: a client that starts with an order under
	 * way has one before AltoClef is there. And it is gone for the session when its start or its ticks keep failing.
	 */
	private static adris.altoclef.AltoClef instance() {
		var mod = adris.altoclef.AltoClef.getInstance();
		return mod == null || mod.getTaskRunner() == null || mod.getUserTaskChain() == null ? null : mod;
	}

	/** AltoClef keeps the buddy alive for the order under way, while the gate (Jobs.autopilot) is open. */
	static boolean on() {
		boolean on = present() && AfkConfig.get().obtainAltoSurvival && Obtain.on() && gateOpen && !gone();
		ObtainKit.sopranoBrews = on;
		return on;
	}

	/** AltoClef's instance was there this session; and whether it is gone for the session. */
	private static boolean seenUp, gone;

	/**
	 * AltoClef off for the session: its instance was up and is not any more (its bridge gives up after repeated errors and
	 * discards it), or it never came up for a task (Run). Then the buddy's own defences and planner take over again: with
	 * on() still true they stood down for good, and every Run waited for an AltoClef that never came.
	 */
	private static boolean gone() {
		if (gone) return true;
		if (instance() != null) { seenUp = true; return false; }
		if (seenUp && adris.altoclef.AltoClef.getInstance() == null) giveUp("AltoClef was switched off for the session");
		return gone;
	}

	private static void giveUp(String why) {
		if (gone) return;
		gone = true;
		Exchange.emit("alto", "action", "gone", "why", why);
	}

	/** The gate of Jobs.autopilot: the mod on, a server it may play on, the panel's hands off. */
	private static boolean gateOpen = true;
	/** How often the gate shut: a task of AltoClef's begun before the last shut was cancelled with it (Run begins it again). */
	private static int shuts;

	/**
	 * Every tick before anything returns early (Jobs.autopilot). Shut: AltoClef's runner goes down at once, its own chains
	 * and the order's task with it, and Baritone's path with them. Open: the next tick brings it up again for the order.
	 */
	static void gate(boolean open) {
		if (open == gateOpen) return;
		gateOpen = open;
		if (open) return;
		shuts++;
		if (!present() || !up) return;
		tick();
		if (net.minecraft.client.Minecraft.getInstance().player != null)
			baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
	}

	/** Once a tick, before the chain: AltoClef's task runner up for an order and down after it. */
	static void tick() {
		if (!present()) return;
		if (up) watchDoing();
		if (up) shieldWatch();
		if (up) spareWoodKeep();
		scaleTimeouts();
		boolean want = on();
		if (want != up) {
			up = want;
			var s = baritone.api.BaritoneAPI.getSettings();
			// no task of AltoClef's own, ever: it is the buddy that wants the order
			s.altoIdleCommand.value = "";
			s.altoMobDefense.value = true;
			s.altoRunsWhenIdle.value = want;
			// across water in a boat when one is in the bag: Soprano's Baritone places it from the shore, rows the path's water
			// and breaks and picks it up on the far side, so a long way over water is no swim
			if (want) { savedBoats = s.allowBoats.value; s.allowBoats.value = true; } else s.allowBoats.value = savedBoats;
			// looking where it walks: with freeLook (Baritone's default) only the server got the aim and the camera stayed, so
			// it walked sideways and backwards, which looks wrong to anyone watching. A mode Soprano allows for (its AscendHop
			// knows the view lags a tick then); while a task of Soprano's runs nothing of the buddy's turns the head
			if (want) { savedFreeLook = s.freeLook.value; s.freeLook.value = false; } else s.freeLook.value = savedFreeLook;
			// no drop planned on a water bucket: Soprano's Baritone plans one while a miss leaves half a heart, and a fall of 24
			// left it at 1 hp among skeletons, dead. AltoClef's bucket for a fall it did not plan stays
			if (want) { savedBucketFall = s.allowWaterBucketFall.value; s.allowWaterBucketFall.value = false; } else s.allowWaterBucketFall.value = savedBucketFall;
			// round monsters where it can: Baritone's mob avoidance makes a path near one dearer (off by default; on in the
			// buddy's own Baritone walk already, not in Soprano's), so a way down or along goes past a cave's crowd and not
			// through it (most deaths came in caves)
			if (want) { savedAvoid = s.avoidance.value; s.avoidance.value = true; s.mobAvoidanceCoefficient.value = 2.0; } else s.avoidance.value = savedAvoid;
			// no blast furnace of its own: five iron, a furnace and three smooth stone (stone smelted twice) for faster ingots,
			// where iron is the slow part of the kit: making one ate the kit's time, which ran out with the boots' iron in the
			// bag. Soprano's #gamer does the same; one standing in a village is still used
			if (want) { savedBlast = s.altoUseBlastFurnace.value; s.altoUseBlastFurnace.value = false; } else s.altoUseBlastFurnace.value = savedBlast;
			// blocks and tools from the whole bag, not only the hotbar: with allowInventory off (Baritone's default, and Soprano
			// never sets it) a throwaway block counts only on the hotbar. with the hotbar's last deepslate placed and 32
			// cobblestone in the bag, every path in the nether came out empty: thirteen game minutes back and forth on a ledge,
			// the trip home for food among them, until a ghast's ball knocked the buddy into the lava sea. a swap into the
			// hotbar only standing still (a click mid sprint is what anti-cheats look for)
			if (want) {
				savedInv = s.allowInventory.value; savedInvStill = s.inventoryMoveOnlyIfStationary.value;
				s.allowInventory.value = true; s.inventoryMoveOnlyIfStationary.value = true;
			} else { s.allowInventory.value = savedInv; s.inventoryMoveOnlyIfStationary.value = savedInvStill; }
			// the order's own things never go as garbage: with the bag full, AltoClef makes room by throwing whatever no task
			// uses right then, and the brew's nether wart went while crafting pickaxes at home, the redstone while crafting a boat
			if (want) { savedImportant = s.altoImportantItems.value; s.altoImportantItems.value = withKeep(savedImportant); }
			else if (savedImportant != null) s.altoImportantItems.value = savedImportant;
			if (!want) { holder = null; cancel(); }
			Exchange.emit("alto", "action", want ? "up" : "down");
		}
		takeAlong();
	}

	// ---------- taking things along on the way (ObtainWish, Soprano's TakeAlongChain) ----------

	/** Game ticks between two workings out of the wishes with the same bag: five game seconds. */
	private static final long WISH_TICKS = 100;

	/**
	 * What one food point saves, in seconds: what a food run costs a point. Runs that gathered some sixty points took three
	 * to seven game minutes (attempts 104 to 172), five minutes for sixty is five seconds a point. A cow in sight (sixteen
	 * points) is then worth 80 s while a food run is near, against some twelve for the walk and the kill.
	 */
	static final double FOOD_POINT_SECONDS = 5;

	/**
	 * Food as Soprano's take-along weighs it: the bag count under which a food run comes (the sky rule's, three quarters of
	 * NETHER_FOOD for an order into the nether, 24 otherwise) in full, up to what a food run gathers (NETHER_FOOD or 60)
	 * at the lower urgency, half as much again as the reserve.
	 */
	static adris.altoclef.takealong.TakeAlong.Food takeAlongFood(net.minecraft.client.player.LocalPlayer p) {
		boolean nether = kitDanger(p).ordinal() >= ObtainKit.Danger.NETHER.ordinal();
		return new adris.altoclef.takealong.TakeAlong.Food(nether ? NETHER_FOOD * 3 / 4 : 24, nether ? NETHER_FOOD : 60, FOOD_POINT_SECONDS);
	}
	private static boolean wishing;
	private static long wishedAt;
	private static int wishedBag;
	private static long saidStart = -1, saidEnd = -1;

	/**
	 * Once a tick: while Soprano is up for an order and obtainTakeAlong is on, the wishes go to Soprano every five game
	 * seconds and when the bag changes, the buddy's own reasons to leave detours alone with them (Obtain.takeAlongHold),
	 * and each detour is an event when it starts and when it ends. Junk the buddy threw away is never taken along as a
	 * drop (ObtainSafe.thrown), or it would go round, thrown and picked up again.
	 */
	private static void takeAlong() {
		var mc = AfkHelperClient.mc();
		var p = mc == null ? null : mc.player;
		if (!up || p == null || !AfkConfig.get().obtainTakeAlong) {
			if (wishing) { adris.altoclef.takealong.TakeAlong.off(); wishing = false; }
			return;
		}
		// (on the orders' clock, OrderClock, which does not jump at a change of dimension as the world's game time does)
		long t = OrderClock.ticks(p.level());
		int bag = bag(p);
		if (!wishing || bag != wishedBag || t - wishedAt >= WISH_TICKS || t < wishedAt) {
			if (!wishing) {
				// a detour of an earlier order is not this one's to report
				var c = adris.altoclef.takealong.TakeAlong.current();
				var l = adris.altoclef.takealong.TakeAlong.last();
				saidStart = c == null ? -1 : c.id();
				saidEnd = l == null ? -1 : l.id();
			}
			wishing = true;
			adris.altoclef.takealong.TakeAlong.thrown(ObtainSafe::thrown);
			wishedAt = t;
			wishedBag = bag;
			try {
				var w = wishes(p);
				adris.altoclef.takealong.TakeAlong.wishes(w.now(), w.later(), w.values());
				adris.altoclef.takealong.TakeAlong.food(takeAlongFood(p));
			} catch (RuntimeException e) {
				adris.altoclef.takealong.TakeAlong.off();
				Exchange.emit("obtain", "action", "take along", "state", "error", "why", String.valueOf(e));
			}
		}
		adris.altoclef.takealong.TakeAlong.hold(Obtain.takeAlongHold(p));
		var cur = adris.altoclef.takealong.TakeAlong.current();
		if (cur != null && cur.id() != saidStart) {
			saidStart = cur.id();
			Exchange.emit("obtain", "action", "take along", "state", "start", "of", cur.drops() ? "drops" : "blocks", "item", cur.items(),
				"blocks", cur.blocks(), "value", cur.value(), "cost", cur.cost());
		}
		var last = adris.altoclef.takealong.TakeAlong.last();
		if (last != null && last.id() != saidEnd) {
			saidEnd = last.id();
			Exchange.emit("obtain", "action", "take along", "state", last.state(), "why", last.why(), "of", last.drops() ? "drops" : "blocks",
				"item", last.items(), "blocks", last.blocks(), "value", last.value(), "cost", last.cost(), "seconds", last.seconds(), "got", last.got());
		}
	}

	/** The wishes now (ObtainWish): the kit for the order's gate, the order, the buddy's own step, the planner's prices. */
	static ObtainWish.Wishes wishes(net.minecraft.client.player.LocalPlayer p) {
		var gh = new Obtain.GameHave(p);
		java.util.List<ObtainKit.Need> missing = ObtainKit.missingAll(kitDanger(p), gh);
		ObtainPlan.Step s = Obtain.step();
		boolean own = s != null && s.act() != ObtainPlan.Act.SPECIAL;
		return ObtainWish.of(missing, Obtain.item(), Obtain.count(), own ? s.item() : null, own ? s.count() : 0, tableAndPlanks(p, missing),
			copperPieces(p, missing), gh);
	}

	/** The copper pieces kit() makes meanwhile: a slot empty, its iron piece missing and its iron not in the bag, no copper one in the bag. */
	private static java.util.List<String> copperPieces(net.minecraft.client.player.LocalPlayer p, java.util.List<ObtainKit.Need> missing) {
		java.util.List<String> out = new java.util.ArrayList<>();
		java.util.Set<String> names = new java.util.HashSet<>();
		for (ObtainKit.Need n : missing) names.add(n.name());
		for (String slot : new String[] { "chestplate", "leggings", "helmet", "boots" }) {
			if (!names.contains(slot) || !worn(p, slot).isEmpty() || ironFor(p, slot) || ObtainSteps.count(p, "copper_" + slot) > 0) continue;
			out.add("copper_" + slot);
		}
		return out;
	}

	/**
	 * The kit fetches a table and planks before any iron: with a piece of armour still missing, near the surface, and no
	 * table or under eight planks in the bag (as kit() asks for them).
	 */
	/**
	 * Near the surface of the overworld, where the trees are: the pieces made of wood (stone pickaxes, a table and planks)
	 * are asked only there. In the nether there is no wood at all: an order for quartz with an iron pickaxe in hand
	 * wandered 96 seconds for a stick before 14.5 seconds of quartz, the same kit again the next run.
	 */
	static boolean woodLand(net.minecraft.client.player.LocalPlayer p) {
		return p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD) && !ObtainSafe.deepUnder(p);
	}

	private static boolean tableAndPlanks(net.minecraft.client.player.LocalPlayer p, java.util.List<ObtainKit.Need> missing) {
		boolean armour = false;
		for (ObtainKit.Need n : missing)
			if (java.util.Set.of("helmet", "chestplate", "leggings", "boots", "shield").contains(n.name())) armour = true;
		return armour && woodLand(p) && (ObtainSteps.count(p, "crafting_table") < 1 || planks(p) < 8);
	}

	/** The bag in one number: a change of any stack changes it. */
	private static int bag(net.minecraft.client.player.LocalPlayer p) {
		int h = 1;
		for (net.minecraft.world.item.ItemStack st : p.getInventory().getNonEquipmentItems())
			h = 31 * h + (st.isEmpty() ? 0 : System.identityHashCode(st.getItem()) * 67 + st.getCount());
		return h;
	}

	private static String lastDoing;
	private static long doingLook;

	/**
	 * What Soprano does now, in its own words: the chain at the wheel when it is not the order's own, the order's outer task
	 * and its deepest, with their states ("Collect 60.0 units of food. › Killing entity.minecraft.cow: Approaching target").
	 * Null while nothing of Soprano's runs.
	 */
	static String doing() {
		if (!up) return null;
		var mod = instance();
		if (mod == null || mod.getTaskRunner() == null) return null;
		var chain = mod.getTaskRunner().getCurrentTaskChain();
		if (chain == null) return null;
		var tasks = chain.getTasks();
		if (tasks.isEmpty()) return null;
		StringBuilder b = new StringBuilder();
		if (!(chain instanceof adris.altoclef.chains.UserTaskChain)) b.append(chain.getClass().getSimpleName().replace("Chain", "")).append(": ");
		// the outer task, past our night's wrapper, and the deepest
		int outer = tasks.size() > 1 && tasks.get(0) instanceof adris.altoclef.tasks.misc.SleepThroughNightsTask ? 1 : 0;
		var first = tasks.get(outer);
		var deepest = tasks.get(tasks.size() - 1);
		b.append(first.getDebugName());
		if (deepest != first) {
			b.append(" › ").append(deepest.getDebugName());
			String st = deepest.getDebugState();
			if (st != null && !st.isBlank()) b.append(": ").append(st);
		} else {
			String st = first.getDebugState();
			if (st != null && !st.isBlank()) b.append(": ").append(st);
		}
		String out = b.toString().replace('\n', ' ');
		return out.length() > 200 ? out.substring(0, 197) + "..." : out;
	}

	/**
	 * Soprano's plan for the panel, as rows of {@code t} (the task) and {@code s} (its state): {@code tasks}, the order's own
	 * chain from its outer task to its deepest; and while another chain has the wheel (monsters, food, lava, a fall), that
	 * chain's name in {@code by} and its rows in {@code by_tasks}. A chain that loses the wheel keeps its last tasks until
	 * it ticks again, so the rows of the order's chain are the plan that waits. Null while nothing of Soprano's runs.
	 */
	static java.util.Map<String, Object> plan() {
		if (!up) return null;
		var mod = instance();
		if (mod == null || mod.getTaskRunner() == null) return null;
		java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
		var user = mod.getUserTaskChain();
		if (user != null && !user.getTasks().isEmpty()) out.put("tasks", rows(user.getTasks()));
		var chain = mod.getTaskRunner().getCurrentTaskChain();
		if (chain != null && chain != user) {
			out.put("by", chain.getClass().getSimpleName());
			if (!chain.getTasks().isEmpty()) out.put("by_tasks", rows(chain.getTasks()));
		}
		return out.isEmpty() ? null : out;
	}

	/** A chain's tasks as the panel's rows, past our night's wrapper; a stack deeper than twelve keeps its outer four and deepest eight. */
	private static java.util.List<java.util.Map<String, String>> rows(java.util.List<adris.altoclef.tasksystem.Task> tasks) {
		int from = tasks.size() > 1 && tasks.get(0) instanceof adris.altoclef.tasks.misc.SleepThroughNightsTask ? 1 : 0;
		java.util.List<java.util.Map<String, String>> rows = new java.util.ArrayList<>();
		for (int i = from; i < tasks.size(); i++) {
			if (tasks.size() - from > 12 && i == from + 4) { rows.add(java.util.Map.of("t", "…")); i = tasks.size() - 9; continue; }
			var t = tasks.get(i);
			java.util.Map<String, String> r = new java.util.LinkedHashMap<>();
			r.put("t", cut(t.getDebugName()));
			String st = t.getDebugState();
			if (st != null && !st.isBlank()) r.put("s", cut(st));
			rows.add(r);
		}
		return rows;
	}

	private static String cut(String s) {
		s = String.valueOf(s).replace('\n', ' ').trim();
		return s.length() > 140 ? s.substring(0, 137) + "..." : s;
	}

	/**
	 * Once a second: a line for the panel's Activity tab when the kinds of Soprano's tasks change, not their places or their
	 * state (a staircase down is one line, not one a step).
	 */
	private static void watchDoing() {
		long now = System.currentTimeMillis();
		if (now < doingLook) return;
		doingLook = now + 1000;
		var mod = instance();
		if (mod == null || mod.getTaskRunner() == null || mod.getTaskRunner().getCurrentTaskChain() == null) return;
		var tasks = mod.getTaskRunner().getCurrentTaskChain().getTasks();
		if (tasks.isEmpty()) return;
		StringBuilder kinds = new StringBuilder();
		for (var t : tasks) kinds.append(t.getClass().getSimpleName()).append('>');
		String key = kinds.toString();
		if (key.equals(lastDoing)) return;
		lastDoing = key;
		String d = doing();
		if (d != null) Exchange.emit("alto", "action", "doing", "what", d);
	}

	private static float scaledFor;

	/**
	 * A practice server at a faster tick rate (practiceFastTicks): Baritone's path search runs on the wall clock (half a
	 * second, two when it struggles, five to plan ahead), so at five times the speed it stood still five times as long in
	 * game time while it worked a path out, mostly when it had to run, and died far more often for it. Its budget is cut
	 * by the rate, the same game time as at 20 ticks a second. AltoClef puts the defaults back when its runner comes up,
	 * so this is looked at every tick.
	 */
	private static void scaleTimeouts() {
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.level == null) return;
		float rate = AfkConfig.get().practiceFastTicks ? mc.level.tickRateManager().tickrate() : 20f;
		var s = baritone.api.BaritoneAPI.getSettings();
		float f = Math.max(1f, rate / 20f);
		long primary = Math.round(500 / f), failure = Math.round(2000 / f), ahead = Math.round(5000 / f);
		if (f == scaledFor && s.primaryTimeoutMS.value == primary && s.failureTimeoutMS.value == failure) return;
		scaledFor = f;
		s.primaryTimeoutMS.value = primary;
		s.failureTimeoutMS.value = failure;
		s.planAheadPrimaryTimeoutMS.value = (long) Math.round(4000 / f);
		s.planAheadFailureTimeoutMS.value = ahead;
		if (f > 1f) Exchange.emit("alto", "action", "timeouts", "rate", rate, "primary_ms", primary, "failure_ms", failure);
	}

	/** One of AltoClef's chains holds the wheel now: the buddy lets go. */
	static boolean inControl() {
		if (!up) return false;
		var mod = instance();
		if (mod == null) return false;
		var runner = mod.getTaskRunner();
		var chain = runner == null || !runner.isActive() ? null : runner.getCurrentTaskChain();
		boolean holds = chain != null && !(chain instanceof adris.altoclef.chains.UserTaskChain) && runner.winnerPriority() > 0;
		String name = holds ? chain.getClass().getSimpleName() : null;
		if (!java.util.Objects.equals(name, holder)) {
			if (name != null && holder == null) { HeldKeys.releaseAll(); Bari.yieldTo(); }
			holder = name;
		}
		// told once it held for a second: the mob defence takes and lets go several times a second near a monster, which
		// filled the Activity tab with pairs of lines
		long now = System.currentTimeMillis();
		if (!java.util.Objects.equals(name, toldWait)) { toldWait = name; toldSince = now; }
		else if (!java.util.Objects.equals(name, told) && now - toldSince >= 1000) {
			Exchange.emit("alto", "action", name != null ? "takes" : "lets go", "chain", name != null ? name : told);
			told = name;
		}
		return holds;
	}

	/** AltoClef is at work on something: a task of the user's chain, or one of its own chains holding the wheel. */
	static boolean working() {
		if (!up) return false;
		var mod = instance();
		if (mod == null) return false;
		if (mod.getUserTaskChain().isActive()) return true;
		var runner = mod.getTaskRunner();
		return runner != null && runner.isActive() && runner.winnerPriority() > 0;
	}

	/**
	 * A task of AltoClef's runs for a step of the order: it walks and works, the buddy's chain lets it and only its
	 * order's safety (the night, a wound, out of the water) may stop it.
	 */
	static boolean delegating() {
		if (!up || !delegated) return false;
		var mod = instance();
		if (mod != null && mod.getUserTaskChain().isActive()) return true;
		delegated = false;
		return false;
	}

	private static void cancel() {
		if (!delegated) return;
		delegated = false;
		var mod = instance();
		if (mod != null && mod.getUserTaskChain().isActive()) mod.cancelUserTask();
	}

	/** AltoClef's food task said it was done at once, twice (its count of food is not the planner's): the buddy's own for a while. */
	private static long foodOffUntil;
	private static int quickDone;

	/** The food task held off, or a quick end counted (RunMemories). */
	static int foodOffKept() { return (foodOffUntil > System.currentTimeMillis() ? 1 : 0) + quickDone; }

	static void forgetFoodOff() { foodOffUntil = 0; quickDone = 0; }

	// ---------- the run's memory (the autopilot's RunMemory) ----------

	/**
	 * The autopilot's fresh_run switch (each run a first visit, the practice rig) on and naming a run not yet started fresh:
	 * an order left open at a disconnect belongs to an earlier run. Off without the autopilot.
	 */
	static boolean freshNewRun() {
		return present() && adris.altoclef.util.helpers.RunMemory.newRun();
	}

	/** The autopilot's tick_log switch: the client's tick time written as events (ClientTicks, the practice rig). */
	static boolean tickLog() {
		return present() && adris.altoclef.util.helpers.Tuning.get("tick_log", 0) > 0;
	}

	/** The autopilot's sight_log switch: things seen on the way written as events (Sightings, the practice rig). */
	static boolean sightLog() {
		return present() && adris.altoclef.util.helpers.Tuning.get("sight_log", 0) > 0;
	}

	private static boolean memoriesIn;

	/**
	 * An obtain order starts: the buddy's own memories go into the autopilot's registry (the first time), its measure line
	 * becomes the event run_memory, and on a fresh run everything registered is forgotten before the order's first tick.
	 * Without the autopilot nothing happens.
	 */
	static void orderStart() {
		if (!present()) return;
		if (!memoriesIn) {
			memoriesIn = true;
			for (RunMemories.Memory m : RunMemories.ALL) adris.altoclef.util.helpers.RunMemory.register(m.name(), m.size(), m.clear(), m.fields());
		}
		Exchange.emit("run_memory", adris.altoclef.util.helpers.RunMemory.orderStart("obtain"));
	}

	/**
	 * (the autopilot's creeper_bow_hunt and creeper_hunt_giveup) Why this order's creeper hunt gave up: two blasts that hurt the
	 * buddy, or ten game minutes of the hunt without a gunpowder. Null while it goes on, and without the autopilot (or an older
	 * one). The give-up holds for the rest of the order (the tally starts again only at the next order's start), so one whose
	 * reason is gone still ends the order: an autopilot before obtain.109 took the reason itself while a run from a creeper
	 * held the wheel, the hunt's task did nothing more, and the buddy set the task again and stood idle by it for 28 minutes.
	 */
	static String creeperHuntGaveUp() {
		if (!present()) return null;
		try {
			var tally = adris.altoclef.util.helpers.CreeperBowHunt.ORDER;
			String why = tally.take();
			return why != null ? why : tally.gaveUp() ? "given up, the reason already taken" : null;
		} catch (LinkageError e) {
			return null;
		}
	}

	/**
	 * (the autopilot's wheat_field) Why this order's wheat field gave up: no grass for the seeds, no hoe, no site or no water,
	 * or no wheat gained in thirty game minutes after the planting. Null while it goes on, and without the autopilot (or an
	 * older one). The give-up holds for the rest of the order, as the creeper hunt's does.
	 */
	static String wheatFieldGaveUp() {
		if (!present()) return null;
		try {
			var field = adris.altoclef.util.helpers.WheatField.ORDER;
			String why = field.take();
			return why != null ? why : field.gaveUp() ? "given up, the reason already taken" : null;
		} catch (LinkageError e) {
			return null;
		}
	}

	/**
	 * (the autopilot's slime_hunt_giveup) Why this order's slime hunt gives up: twenty game minutes of the hunt with no slime
	 * in reach and no slime ball gained. Null while it goes on, with the switch off, and without the autopilot (or an older one).
	 * Only a slime ball order is given up for it (Obtain): a kit's slime ball step keeps its own clock.
	 */
	static String slimeHuntGaveUp() {
		if (!present()) return null;
		try {
			if (!adris.altoclef.util.helpers.SlimeHunt.on()) return null;
			return adris.altoclef.util.helpers.SlimeHunt.giveUpWhy(adris.altoclef.util.helpers.SlimeHunt.ORDER.dry());
		} catch (LinkageError e) {
			return null;
		}
	}

	/**
	 * (the autopilot's mob_search_giveup) Why this order's search for a wild animal gives up: its limit of game minutes with
	 * none of the kind in sight (a cow for leather, a sheep for wool). Null while it goes on, with the switch off, and without
	 * the autopilot (or an older one). Any order whose hunt searched so long is given up (Obtain): the order cannot go on
	 * without the drop, and a food hunt is of one animal already seen, which the clock does not count.
	 */
	static String mobSearchGaveUp() {
		if (!present()) return null;
		try {
			if (!adris.altoclef.util.helpers.MobSearch.on()) return null;
			var search = adris.altoclef.util.helpers.MobSearch.ORDER;
			return adris.altoclef.util.helpers.MobSearch.giveUpWhy(search.dry(), adris.altoclef.util.helpers.MobSearch.limitTicks(),
				search.kind());
		} catch (LinkageError e) {
			return null;
		}
	}

	/**
	 * (the autopilot's no_safe_way) Why an order for count of item has no safe way: its only way is one the buddy keeps off (the
	 * netherite upgrade template's bastion, a village's potato field, a plant whose own item never drops). Null when it has one,
	 * with the switch off, and without the autopilot (or an older one). The bag counts as the order counts it; a container the
	 * autopilot knows (the base's chests, once the stocking pass looked into them) counts too: its resource task fetches from there.
	 */
	static String noSafeWay(String item, int count, net.minecraft.client.player.LocalPlayer p) {
		if (!present() || item == null || p == null) return null;
		try {
			if (!adris.altoclef.util.helpers.NoSafeWay.on()) return null;
			var mod = instance();
			return adris.altoclef.util.helpers.NoSafeWay.why(item, count, id -> ObtainSteps.count(p, id), id -> {
				if (mod == null) return false;
				var it = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace(id));
				return it.isPresent() && mod.getItemStorage().hasItemContainer(it.get());
			});
		} catch (LinkageError e) {
			return null;
		}
	}

	/** The things a step for food gathers: AltoClef's food task does that better than a hunt for one kind. */
	private static final java.util.Set<String> FOODISH = new java.util.HashSet<>(ObtainKit.ANY_FOOD);
	static {
		FOODISH.addAll(java.util.List.of("chicken", "wheat", "beetroot", "melon", "pumpkin", "glow_berries", "hay_block"));
	}

	/** This step only gathers food for the kit or a meal, while the order is no food itself. */
	static boolean forFood(ObtainPlan.Step s, String order) {
		return on() && System.currentTimeMillis() >= foodOffUntil && (s.act() == ObtainPlan.Act.KILL || s.act() == ObtainPlan.Act.MINE) && FOODISH.contains(s.item())
			&& !FOODISH.contains(order);
	}

	/**
	 * Soprano first: an item AltoClef's catalogue knows is got by its #get, which plans, walks, mines, crafts, smelts,
	 * eats and fights for itself. Its navigating, staying alive and obtaining are better than the buddy's own, which is
	 * used only where Soprano has no answer.
	 */
	static boolean knows(String item) {
		return on() && AfkConfig.get().obtainSopranoFirst && adris.altoclef.TaskCatalogue.taskExists(item);
	}

	/**
	 * (Tuning junk_spares_protected, a fix of 1 Dec 2026, on) the autopilot's task under way protects this kind: its own
	 * targets and their makings, such as the netherrack a nether bricks order smelts. The buddy's full-bag throw leaves it.
	 */
	static boolean protects(net.minecraft.world.item.ItemStack st) {
		if (st.isEmpty() || !present()) return false;
		try {
			if (adris.altoclef.util.helpers.Tuning.get("junk_spares_protected", 0) <= 0) return false;
			var mod = instance();
			return mod != null && mod.getBehaviour() != null && mod.getBehaviour().isProtected(st.getItem());
		} catch (Throwable t) {
			return false;
		}
	}

	/**
	 * As knows, with the gate left out: the autopilot plays this order whole, also while its gate is shut for a moment (the
	 * panel's hands, another server). An order from a base waits for it then, rather than ending away from the bed.
	 */
	static boolean playsWhole(String item) {
		return present() && AfkConfig.get().obtainAltoSurvival && AfkConfig.get().obtainSopranoFirst && !gone()
			&& adris.altoclef.TaskCatalogue.taskExists(item);
	}

	/**
	 * The route through the nether (the autopilot's RouteRules): an order of blaze rods that the autopilot plays whole is not
	 * done with its count in the bag while the buddy is still in the nether; its rods task goes back through a portal first.
	 * Done all the same once that way out is given up (no portal known, or its cap). Out of the nether the arrival is said
	 * once, here or by the rods task, whichever sees it first.
	 */
	static boolean routeExitHolds(net.minecraft.client.player.LocalPlayer p, String item) {
		String it = item == null ? "" : item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
		if (!"blaze_rod".equals(it) || !knows(it)) return false;
		boolean nether = p.level().dimension().equals(net.minecraft.world.level.Level.NETHER);
		if (!nether) adris.altoclef.util.helpers.RouteRules.out();
		return adris.altoclef.util.helpers.RouteRules.exitHolds(adris.altoclef.util.helpers.RouteRules.exitOn(), nether,
			adris.altoclef.util.helpers.RouteRules.exitGaveUp());
	}

	/** A step of the buddy's own plan (for an order AltoClef does not know whole: the elytra) for an item it does know. */
	static boolean forCatalogue(ObtainPlan.Step s) {
		return (s.act() == ObtainPlan.Act.KILL || s.act() == ObtainPlan.Act.MINE || s.act() == ObtainPlan.Act.CRAFT
			|| s.act() == ObtainPlan.Act.SMELT) && s.item() != null && knows(s.item());
	}

	/**
	 * Food by AltoClef's CollectFoodTask in Soprano's version: the animals, a village's hay and fields, berries, food on
	 * the ground, cooked in a smoker it makes, and a walk on to new ground in one direction when nothing is in sight. Its
	 * units are food points, raw meat counted as cooked; done when the bag holds that much.
	 */
	static Run food(double units) {
		// (fifteen game minutes: a run to 96 points took three to seven, and the one before the nether goes to 160)
		return new Run("collect food, " + Math.round(units) + " points", 15 * 60_000, () -> night(new adris.altoclef.tasks.resources.CollectFoodTask(units)));
	}

	/**
	 * Out of the nether for food, by AltoClef's way to the overworld (the portal it came through, or a new one). Food in
	 * the nether is a hoglin among piglins or a stew by the blazes: a fortress fight with eight blazes about ate 89 points
	 * in four and a half game minutes, the food search that followed went for the chickens and mushrooms by the spawner
	 * and the fire burnt it down from twelve hp. The food run follows in the overworld (Obtain).
	 */
	// (thirty game minutes: the way back to its portal across the nether, digging and bridging, took more than the ten it
	// had, and in the three minutes before it was asked again it looked for food in the nether with none in the bag)
	static Run homeForFood() {
		return new Run("home for food", 30 * 60_000,
			() -> new adris.altoclef.tasks.movement.DefaultGoToDimensionTask(baritone.api.utils.Dimension.OVERWORLD));
	}

	static final String PACK = "pack from the base", LEAVE = "leave at the base", BASE_HOME = "home to the base", BREW_HOME = "brew at home", STORE_HOME = "store at home", GIVE_BACK = "give back at home",
		GOLD_HOME = "gold from the base", GOLD_WALK = "to the base for gold", BASE_PORTAL = "portal at home",
		SECOND_ROCKETS = "rockets for the second line", SECOND_WAIT = "the second line's wait", SECOND_WALK = "to the second line's take-off";

	/** The autopilot's base_pack switch (steering 212, on): an order that carries its base packs from it first; off without the autopilot. */
	static boolean packOn() {
		return present() && adris.altoclef.util.helpers.BasePack.on();
	}

	/** The autopilot's fly_home switch (steering 215, off): the way home of an order from a base by elytra (FlyHome); off without the autopilot. */
	static boolean flyHomeOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("fly_home", 0) > 0;
	}

	/** The autopilot's fly_scout switch (steering 215, off): a wander for a biome-bound block may be flown (FlyHome's scout). */
	static boolean flyScoutOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("fly_scout", 0) > 0;
	}

	/** The autopilot's biome_line switch (off): a wander for a biome-bound block goes out along a line after its rings (BiomeLine). */
	static boolean biomeLineOn() {
		return present() && adris.altoclef.util.helpers.BiomeLine.on();
	}

	/** A tulip, allium or blue orchid with the autopilot's tulip_line on (off): bound to the flower forest (allium to the meadow too) or the swamp, as FlyHome's scout items are by name. */
	static boolean tulipBound(String item) {
		return item != null && (item.endsWith("_tulip") || item.endsWith("allium") || item.endsWith("blue_orchid")) && present() && adris.altoclef.util.helpers.BiomeWant.of(item) != null;
	}

	/** The autopilot's fly_line switch (off): after the rings, the order's line is flown instead of walked (FlyHome's line, FlyLine). */
	static boolean flyLineOn() {
		return present() && adris.altoclef.util.helpers.BiomeLine.flyOn();
	}

	/**
	 * The autopilot's land_open_sky switch: a spot to land on from the air needs the sky open over the five by five
	 * round it (Glide.openOverhead), not only its own column: no landing into a gap between tree crowns.
	 */
	static boolean landOpenSkyOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("land_open_sky", 0) > 0;
	}

	/**
	 * The autopilot's fly_second_line switch (off, with fly_line): a flown line that saw nothing is followed by a second whole
	 * line from the base, after the rockets are restocked there (FlyHome's second line), before the order is given up.
	 * False with an older autopilot.
	 */
	static boolean flySecondLineOn() {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.BiomeLine.secondOn();
		} catch (LinkageError e) {
			return false;
		}
	}

	/**
	 * (fly_second_line) The second line's heading for w (BiomeLine.Line.second), the first line's strip measured from its
	 * take-off (ox, oz); null before the first line's heading, or with an older autopilot.
	 */
	static adris.altoclef.util.helpers.BiomeLine.Heading flySecondHeading(adris.altoclef.util.helpers.BiomeWant.Where w, double ox, double oz) {
		if (!present() || w == null) return null;
		try {
			return adris.altoclef.util.helpers.BiomeLine.ORDER.second(w, ox, oz);
		} catch (LinkageError e) {
			return null;
		}
	}

	/**
	 * (steering 235, 236) The one seam for a place: where the block is, in a dimension ("overworld", "the_nether"), into the
	 * autopilot's order line (BiomeLine.give), which heads for it without the rings, walked and flown. The order's
	 * {@code "place"} comes in here (Obtain.command); the buddy's memory of places is to come in here too, a place given with
	 * the order winning. clearPlace for an order without one.
	 */
	static void givePlace(String dimension, double x, double z) {
		if (present()) adris.altoclef.util.helpers.BiomeLine.give(new adris.altoclef.util.helpers.BiomeLine.Place(dimension, x, z));
	}

	/** (steering 235) No place for the order (every order's command sets or clears it). */
	static void clearPlace() {
		if (present()) adris.altoclef.util.helpers.BiomeLine.give(null);
	}

	/** (steering 235) The place given with the order under way, null for none. */
	static double[] givenPlace() {
		return present() ? adris.altoclef.util.helpers.BiomeLine.given() : null;
	}

	/** (steering 235) The heading from (x, z) to a place (BiomeLine.toward). */
	static adris.altoclef.util.helpers.BiomeLine.Heading toward(double[] place, double x, double z) {
		return adris.altoclef.util.helpers.BiomeLine.toward(place[0], place[1], x, z);
	}

	/** (fly_line) The heading of the order's flight for w once its rings have had their time (BiomeLine); null before. */
	static adris.altoclef.util.helpers.BiomeLine.Heading flyLineHeading(adris.altoclef.util.helpers.BiomeWant.Where w) {
		return present() && w != null ? adris.altoclef.util.helpers.BiomeLine.ORDER.flight(w) : null;
	}

	/** (fly_rings_floor) The order's flight for w left on h (BiomeLine.Line.flew); nothing with an older autopilot. */
	static void lineFlew(adris.altoclef.util.helpers.BiomeWant.Where w, adris.altoclef.util.helpers.BiomeLine.Heading h) {
		if (!present()) return;
		try {
			adris.altoclef.util.helpers.BiomeLine.ORDER.flew(w, h);
		} catch (LinkageError e) {
			// an older autopilot: its flight leaves after the rings, with its heading fixed then
		}
	}

	/** (fly_line) The seconds of rings the order has walked, -1 without the autopilot or with an older one. */
	static long lineRings() {
		if (!present()) return -1;
		try {
			return adris.altoclef.util.helpers.BiomeLine.ORDER.ringSeconds();
		} catch (LinkageError e) {
			return -1;
		}
	}

	/**
	 * (fly_line) The loaded chunks within r chunks of (x, z) go into the order's line's bands (BiomeLine.sample, each chunk
	 * once): the flight's ground counts beside the rings'. Only chunks the client has: ClientLevel's hasChunk says true for
	 * any, and an empty chunk would read as plains.
	 */
	static void lineSample(net.minecraft.world.level.Level level, double x, double z, int r) {
		if (!present()) return;
		try {
			int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
			java.util.List<net.minecraft.world.level.ChunkPos> near = new java.util.ArrayList<>();
			for (int dx = -r; dx <= r; dx++)
				for (int dz = -r; dz <= r; dz++)
					if (level.getChunkSource().hasChunk(cx + dx, cz + dz)) near.add(new net.minecraft.world.level.ChunkPos(cx + dx, cz + dz));
			adris.altoclef.util.helpers.BiomeLine.sample(level, near, adris.altoclef.util.helpers.BiomeLine.ORDER);
		} catch (LinkageError e) {
			// an older autopilot: no bands
		}
	}

	/** (fly_line) The order's line's columns per band ("warm 0, cold 11, mountain 0, ocean 4"); "" without the autopilot or an older one. */
	static String lineBands() {
		if (!present()) return "";
		try {
			return adris.altoclef.util.helpers.BiomeLine.ORDER.bands();
		} catch (LinkageError e) {
			return "";
		}
	}

	/** (fly_line) The surface biome at column (x, z) is an ocean; false where not loaded, or without the autopilot. */
	static boolean oceanAt(net.minecraft.world.level.Level level, int x, int z) {
		return present() && adris.altoclef.util.helpers.BiomeLine.oceanAt(level, x, z);
	}

	/** (village_line, off) What is made of wheat, and wheat and hay themselves: their orders may fly to a village's hay. */
	private static final java.util.Set<String> OF_WHEAT = java.util.Set.of("wheat", "hay_block", "bread", "cake", "cookie", "target");

	/** An order of OF_WHEAT with the autopilot's village_line on: it takes the line's rockets. */
	static boolean villageBound(String item) {
		return item != null && OF_WHEAT.contains(item.replace("minecraft:", "")) && present() && adris.altoclef.util.helpers.BiomeWant.villageLine();
	}

	/** (animal_line, on) An order that hunts an animal of the surface: it takes the line's rockets. */
	static boolean animalBound(String item) {
		return present() && adris.altoclef.util.helpers.BiomeWant.animalLine() && adris.altoclef.util.helpers.BiomeWant.animalOf(item) != null;
	}

	/** (nest_line, off) An order that takes honeycomb: its flight looks for a bee nest, with the line's rockets. False with an older autopilot. */
	static boolean nestBound(String item) {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.BiomeWant.nestLine() && adris.altoclef.util.helpers.BiomeWant.ofHoneycomb(item);
		} catch (LinkageError e) {
			return false;
		}
	}

	/** (animal_line) The order's item, for the autopilot to know which hunt is the order's own (BiomeWant.orderFor); null for none. */
	static void orderAnimal(String item) {
		if (present()) adris.altoclef.util.helpers.BiomeWant.orderFor(item);
	}

	/** (village_line, animal_line) The line was for a village's hay or an animal: having seen none it does not give the order up, the walk goes on. */
	static boolean walksOn(adris.altoclef.util.helpers.BiomeWant.Where w) {
		return present() && adris.altoclef.util.helpers.BiomeWant.walksOn(w);
	}

	/**
	 * (fly_line) The autopilot shimmies loose (its SafeRandomShimmyTask, which its wander and walks start when the progress
	 * check finds the buddy stuck in a block): in the chain at the wheel, or in the order's own chain that waits behind it.
	 */
	static boolean unsticking() {
		if (!up) return false;
		var mod = instance();
		if (mod == null || mod.getTaskRunner() == null) return false;
		var chain = mod.getTaskRunner().getCurrentTaskChain();
		if (chain != null && shimmies(chain.getTasks())) return true;
		var user = mod.getUserTaskChain();
		return user != null && shimmies(user.getTasks());
	}

	private static boolean shimmies(java.util.List<adris.altoclef.tasksystem.Task> tasks) {
		for (var t : tasks) if (t instanceof adris.altoclef.tasks.movement.SafeRandomShimmyTask) return true;
		return false;
	}

	/** (fly_scout) What the autopilot's mine task wanders for now, when it grows in some biomes only; null otherwise. */
	static adris.altoclef.util.helpers.BiomeWant.Where biomeWant(long gameTime) {
		return present() ? adris.altoclef.util.helpers.BiomeWant.current(gameTime) : null;
	}

	/** (fly_scout) The block the wander under way is for, for the log. */
	static String biomeWantFor() {
		return present() ? adris.altoclef.util.helpers.BiomeWant.currentFor() : "";
	}

	/** (fly_scout) The nearest column top in the loaded chunks showing w's block in its biome, minDist or more across; null with none. */
	static net.minecraft.core.BlockPos biomeSign(net.minecraft.world.level.Level level, adris.altoclef.util.helpers.BiomeWant.Where w,
			double x, double z, double minDist) {
		var mod = present() ? adris.altoclef.AltoClef.getInstance() : null;
		if (mod == null || w == null) return null;
		return adris.altoclef.util.helpers.BiomeWant.signNear(level, adris.altoclef.util.helpers.BiomeWant.copy(mod.getChunkTracker().getLoadedChunks()),
			w, x, z, minDist);
	}

	/** (fly_home) The least distance across from the base's bed for a flight home, in blocks (fly_home_min, 300). */
	static double flyHomeMin() {
		return present() ? adris.altoclef.util.helpers.Tuning.get("fly_home_min", FlyHome.MIN_DIST) : FlyHome.MIN_DIST;
	}

	/**
	 * (the autopilot's base_no_break, on) The order from the base at bed keeps its base whole: no block within r of the bed
	 * broken or placed by the autopilot, only the ore of the item itself mined there (BaseGuard); a null bed clears it.
	 */
	static void guardBase(net.minecraft.core.BlockPos bed, int r, String item) {
		if (!present()) return;
		if (bed == null) adris.altoclef.util.helpers.BaseGuard.clear();
		else adris.altoclef.util.helpers.BaseGuard.set(bed, r, item);
	}

	/**
	 * (the costly things, ObtainCostly) The things switched off, to the autopilot's filter (Costly): a chest's piece of them is
	 * not seen, a pickup leaves it. Nothing without the autopilot; with none off every stack passes.
	 */
	static void costly(java.util.Set<ObtainCostly.Thing> off) {
		if (!present()) return;
		java.util.List<adris.altoclef.util.helpers.Costly.Kind> kinds = new java.util.ArrayList<>();
		for (ObtainCostly.Thing t : off) kinds.add(adris.altoclef.util.helpers.Costly.Kind.valueOf(t.name()));
		adris.altoclef.util.helpers.Costly.set(kinds);
	}

	/** (the costly things) The switches leave this stack at the base now; false without the autopilot or with none off. */
	static boolean leaves(net.minecraft.world.item.ItemStack s) {
		return present() && adris.altoclef.util.helpers.Costly.leaves(s);
	}

	/** The pass under way or last run, for its outcome (packResult). */
	// (Object, not the task's type: reflection on Alto loads its fields' types, and the mod must link without the autopilot;
	// AutopilotLinkTest, RunMemoriesGuardTest. The same for portalTask, brewTask and storeTask; each is cast where it is read)
	private static Object packTask;

	/** (the costly things) The leave at home under way or last run, for its outcome (leaveResult); Object as packTask. */
	private static Object leaveTask;

	/** (the costly things) The buddy wears or carries a piece the switches leave at the base; false without the autopilot. */
	static boolean leavesAny(net.minecraft.client.player.LocalPlayer p) {
		return present() && p != null && !adris.altoclef.tasks.container.LeaveAtBaseTask.along(p).isEmpty();
	}

	/**
	 * (the costly things, ObtainCostly) The pack leg's first step with a costly thing switched off: what the buddy wears of it
	 * comes off, and all of it goes into the base's chests (the autopilot's LeaveAtBaseTask), before the pass takes anything.
	 */
	static Run leave(java.util.List<net.minecraft.core.BlockPos> chests, net.minecraft.core.BlockPos bed) {
		var task = new adris.altoclef.tasks.container.LeaveAtBaseTask(chests, bed);
		leaveTask = task;
		// (five game minutes: a few pieces into one or two chests; the rest for a wait on a mob)
		return new Run(LEAVE, 5 * 60_000L, () -> task);
	}

	/**
	 * What the leave at home came to, for the pack event: {@code left} (item id to count, into the base's chests), {@code along}
	 * (what the buddy still wears or carries of the things switched off: it comes along), {@code left_why} (why the rest
	 * stayed out: no room, chests that would not open). Only {@code along} without a leave run.
	 */
	static java.util.Map<String, Object> leaveResult(net.minecraft.client.player.LocalPlayer p) {
		java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
		if (!present()) return out;
		var t = (adris.altoclef.tasks.container.LeaveAtBaseTask) leaveTask;
		if (t != null) out.put("left", t.left());
		out.put("along", adris.altoclef.tasks.container.LeaveAtBaseTask.along(p));
		if (t != null && t.why() != null) out.put("left_why", t.why());
		return out;
	}

	/** A new order's leave at home: the last one's is not this one's. */
	static void leaveForget() {
		leaveTask = null;
	}

	/**
	 * The stocking pass (steering 212): every chest of the base looked into, then the loadout of the order's deepest leg
	 * (ObtainKit.loadout) taken line by line, the best tier first, the bag counted again after each take (the autopilot's
	 * PackFromBaseTask). The bag is counted as the buddy's kit counts it: carried and worn, worn-out pieces not.
	 */
	/** (the autopilot's pack_order_makings) the order's recipe tree's takes in the pack; off without the autopilot (or an older one). */
	static boolean packOrderMakingsOn() {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.BasePack.orderMakings();
		} catch (LinkageError e) {
			return false;
		}
	}

	/**
	 * (the autopilot's pack_order_makings) The lines of what the order's own recipe tree takes from the base: the planner plays
	 * the order out with the bag as packed so far and the base's containers as the pass read them, less what it took
	 * (ObtainKit.orderTakes). A warped hanging sign order went to the nether for its stems and walked home mid-order for the
	 * chains' iron, out of time at the base's chest.
	 */
	private static java.util.List<adris.altoclef.util.helpers.BasePack.Line> orderLines(java.util.function.ToIntFunction<String> base) {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		if (p == null || Obtain.item() == null || !packOrderMakingsOn()) return java.util.List.of();
		ObtainPlan.Plan plan = ObtainPlan.plan(Obtain.item(), Obtain.count(), ObtainPlan.withBase(new Obtain.GameHave(p), base));
		java.util.Map<String, Integer> takes = ObtainKit.orderTakes(plan);
		adris.altoclef.Debug.logInternal("base pack: the order's makings from the base " + (takes.isEmpty() ? "none" : takes)
			+ (plan != null && !plan.ok() ? " (no plan: " + plan.missing() + ")" : "") + " (pack_order_makings)");
		return adris.altoclef.util.helpers.BasePack.forOrder(takes, packBag(p));
	}

	/** (the autopilot's pack_order_tool) the order's own tool in the pack; off without the autopilot (or an older one). */
	static boolean packOrderToolOn() {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.Tuning.get("pack_order_tool", 0) > 0;
		} catch (LinkageError e) {
			return false;
		}
	}

	/** (the autopilot's pack_trade_gold) the piglins' gold in the pack of a blaze order; off without the autopilot (or an older one). */
	static boolean packTradeGoldOn() {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.Tuning.get("pack_trade_gold", 0) > 0;
		} catch (LinkageError e) {
			return false;
		}
	}

	/** (pack_trade_gold) ObtainKit.tradeGold for the order, from what the bag and the base's chests hold together; one log line says it. */
	private static ObtainKit.Need tradeGoldLine(java.util.function.ToIntFunction<String> bag, java.util.function.ToIntFunction<String> base,
			net.minecraft.core.BlockPos bed) {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		if (p == null || Obtain.item() == null) return null;
		ObtainPlan.Plan plan = ObtainPlan.plan(Obtain.item(), Obtain.count(), ObtainPlan.withBase(new Obtain.GameHave(p), base));
		ObtainKit.Need gold = ObtainKit.tradeGold(plan, id -> bag.applyAsInt(id) + base.applyAsInt(id),
			brewHomeOn() && ObtainCostly.on(ObtainCostly.Thing.POTIONS) && bed != null && adris.altoclef.tasks.container.BrewAtHomeTask.standNear(
				p.level(), bed, adris.altoclef.util.helpers.HomeBrew.STAND_NEAR) != null);
		adris.altoclef.Debug.logInternal("base pack: " + (gold == null ? "no gold for the piglins" : "up to " + gold.count() + " gold for the piglins")
			+ ", the bag holds " + bag.applyAsInt("gold_ingot") + " and the base " + base.applyAsInt("gold_ingot") + " (pack_trade_gold)");
		return gold;
	}

	/** (the autopilot's wool_shears) shears in the pack of an order of wool; off without the autopilot (or an older one). */
	static boolean woolShearsOn() {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.Tuning.get("wool_shears", 0) > 0;
		} catch (LinkageError e) {
			return false;
		}
	}

	/** (the autopilot's home_spawn_tap) the base's bed tapped after an order that napped elsewhere; off without the autopilot. */
	static boolean homeSpawnTapOn() {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.Tuning.get("home_spawn_tap", 0) > 0;
		} catch (LinkageError e) {
			return false;
		}
	}

	/** (the autopilot's pack_bed_phantoms) a bed in the pack of an overworld order once phantoms are near; off without the autopilot. */
	static boolean packBedPhantomsOn() {
		if (!present()) return false;
		try {
			return adris.altoclef.util.helpers.Tuning.get("pack_bed_phantoms", 0) > 0;
		} catch (LinkageError e) {
			return false;
		}
	}

	/** (the autopilot's pack_nether_blocks) the blocks a nether order packs; the loadout's own count without the autopilot. */
	static int packNetherBlocks() {
		if (!present()) return 0;
		try {
			return (int) adris.altoclef.util.helpers.Tuning.get("pack_nether_blocks", 0);
		} catch (LinkageError e) {
			return 0;
		}
	}

	/** The order's item is one the autopilot looks for by its biome, beyond FlyHome's own list. */
	private static boolean biomeBound(String item) {
		return tulipBound(item) || villageBound(item) || animalBound(item) || nestBound(item);
	}

	/**
	 * (the autopilot's pack_elytra_far, on) The elytra and its rockets go along only on an order that travels far: an item found by
	 * its biome, or a place given with the order that lies far from the bed (FlyHome.far). With the switch off, on any order.
	 */
	private static boolean elytraFar(net.minecraft.core.BlockPos bed) {
		if (adris.altoclef.util.helpers.Tuning.get("pack_elytra_far", 0) <= 0) return true;
		double[] place = givenPlace();
		double off = place == null || bed == null ? 0 : Math.hypot(place[0] - bed.getX(), place[1] - bed.getZ());
		boolean far = FlyHome.far(Obtain.item(), biomeBound(Obtain.item()), off);
		adris.altoclef.Debug.logInternal("base pack: the elytra " + (far ? "goes along, the order may travel far" : "stays home, the order is near")
			+ " (pack_elytra_far)");
		return far;
	}

	/** (the autopilot's pack_leaf_hoe) a hoe in the pack of an order for apples or saplings; off without the autopilot (or an older one). */
	private static boolean packLeafHoeOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("pack_leaf_hoe", 0) > 0;
	}

	/** (pack_leaf_hoe) ObtainKit.leafHoe for the order, from what the bag and the base's chests hold together. */
	private static java.util.List<ObtainKit.Need> leafHoeLines(java.util.function.ToIntFunction<String> bag, java.util.function.ToIntFunction<String> base) {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		if (p == null || Obtain.item() == null) return java.util.List.of();
		ObtainPlan.Plan plan = ObtainPlan.plan(Obtain.item(), Obtain.count(), ObtainPlan.withBase(new Obtain.GameHave(p), base));
		return ObtainKit.leafHoe(plan, id -> bag.applyAsInt(id) + base.applyAsInt(id));
	}

	static Run pack(java.util.List<net.minecraft.core.BlockPos> chests, ObtainKit.Danger leg, boolean fire, boolean creepers,
			net.minecraft.core.BlockPos bed) {
		java.util.List<adris.altoclef.util.helpers.BasePack.Line> lines = new java.util.ArrayList<>();
		for (ObtainKit.Need n : ObtainKit.withBlocks(ObtainKit.loadout(leg, netherSticksWanted(), creepers), packNetherBlocks())) {
			lines.add(new adris.altoclef.util.helpers.BasePack.Line(n.name(), n.any(), n.count()));
			// (the autopilot's base_pack_spare_shield, on) an order that stays in the overworld takes a second shield along when
			// the base holds one: the kit's spare shield is otherwise made on the way, and with no iron smelted in the bag that
			// is a walk home to the base's furnace (steering 213: nothing is made on the way that could be made at home). An ender
			// pearl order's shield broke deep in a cave; the walk home for the spare went twice into the cave's group of
			// creepers and skeletons, the second time to the death (cascade, mobs3 run 47). (pack_spare_shield_nether, on) So does an
			// order into the nether: a pack's 32 blows broke the only shield in 12 seconds, and 13 hp went in the next six
			if (n.name().equals("shield") && packSpareShield(leg))
				lines.add(new adris.altoclef.util.helpers.BasePack.Line("spare shield", n.any(), 2));
		}
		// (the autopilot's pack_order_tool, on) the order's own tool, an axe for logs or a shovel for sand (ObtainKit.orderTool)
		ObtainKit.Need tool = packOrderToolOn() ? ObtainKit.orderTool(Obtain.item()) : null;
		if (tool != null) lines.add(new adris.altoclef.util.helpers.BasePack.Line(tool.name(), tool.any(), tool.count()));
		// (the autopilot's pack_bed_phantoms, off) an order that stays in the overworld takes a bed from the base when the phantom
		// count is past two days (Rest.due): with a bed in the bag Soprano's night round the order puts it down at nightfall and
		// lies down, which sets the count to 0 (ServerPlayer.startSleeping), and the night is taken outside in armour of 15 instead
		// of a hole (ObtainSafe.needsShelter). With phantoms due every night outside was a hole in any armour: a leather order in
		// diamond spent 17.6 of 60 game minutes in two of them (realfort-zoek-proef r1, 16 Dec 2026). The nether's loadout has its bed
		if (packBedPhantomsOn() && !fire && leg.ordinal() < ObtainKit.Danger.NETHER.ordinal()
				&& lines.stream().noneMatch(l -> l.name().equals("bed"))) {
			// (an unknown count counts as due: the server answers the statistics ten seconds after a join, and an order given at
			// once, as every run on the rig, packed before it with the count -1 and no bed, realfort-dutje2-proef. A bed is one
			// slot; a night in a hole was 11 to 14 game minutes)
			boolean due = Rest.due() || Rest.estimate() < 0;
			// the count the decision read (-1: no answer from the server yet), for the smoke and the A/B block's reading
			Exchange.emit("obtain", "action", "bed for the phantoms", "count", Rest.estimate(), "packs", due);
			adris.altoclef.Debug.logInternal("base pack: phantom count " + Rest.estimate() + ", " + (due ? "a bed packed" : "no bed") + " (pack_bed_phantoms)");
			if (due) lines.add(new adris.altoclef.util.helpers.BasePack.Line("bed", VanillaData.tag("item", "beds"), 1));
		}
		// (totem_hand, on since 21 Dec 2026: the player's word, a totem along on a nether order) an order that goes into the nether
		// takes one totem of undying when the base holds one and the player lets it (the costly things): the autopilot holds it
		// while a run goes wrong (TotemHand). A deep order in the overworld takes none: only the nether was asked
		if (totemHandOn() && leg.ordinal() >= ObtainKit.Danger.NETHER.ordinal() && ObtainCostly.on(ObtainCostly.Thing.TOTEM))
			lines.add(new adris.altoclef.util.helpers.BasePack.Line("totem", java.util.List.of("totem_of_undying"), 1));
		// (fly_home, off) an order whose way stays in the overworld takes an elytra and a stack of rockets as well, when the base
		// holds them, for the flight home (FlyHome); the elytra stays in the bag until then (Stash.armour). (biome_line) An order
		// whose wander goes out along a line goes as far as a scout: the scout's rockets; (fly_line) one that flies it takes the base's whole stock
		// (the costly things) with the elytra switched off, neither the elytra nor its rockets
		if (flyHomeOn() && !fire && leg.ordinal() < ObtainKit.Danger.NETHER.ordinal() && FlyHome.packs(Obtain.item()) && elytraFar(bed)
				&& ObtainCostly.on(ObtainCostly.Thing.ELYTRA)) {
			lines.add(new adris.altoclef.util.helpers.BasePack.Line("elytra", java.util.List.of("elytra"), 1));
			lines.add(new adris.altoclef.util.helpers.BasePack.Line("firework rockets", java.util.List.of("firework_rocket"),
				FlyHome.rocketsFor(Obtain.item(), flyScoutOn() || biomeLineOn() || flyLineOn(), flyLineOn(), biomeBound(Obtain.item()),
					adris.altoclef.util.helpers.Tuning.get("line_far", 0) > 0)));
		}
		java.util.function.Supplier<java.util.function.ToIntFunction<String>> bag = () -> {
			var p = net.minecraft.client.Minecraft.getInstance().player;
			if (p == null) return id -> 0;
			return packBag(p);
		};
		// (base_brew_home) after the loadout, for an order into the nether whose bag then holds no fire resistance: the brew's
		// makings (HomeBrew.makings), brewed at the base's stand before the order sets out (Obtain.brewTick); with
		// base_cream_home a slime ball and a second blaze powder where the base holds no magma cream, for a cream crafted there
		java.util.function.Supplier<java.util.List<adris.altoclef.util.helpers.BasePack.Line>> more = () -> {
			var p = net.minecraft.client.Minecraft.getInstance().player;
			// (the costly things) with the potions switched off nothing is brewed at home for the order
			if (!fire || !brewHomeOn() || p == null || fireResPotions(p) > 0 || !ObtainCostly.on(ObtainCostly.Thing.POTIONS)) return java.util.List.of();
			int[] wa = brewBottles(p);
			return adris.altoclef.util.helpers.HomeBrew.makings(wa[0] + wa[1]);
		};
		var task = new adris.altoclef.tasks.container.PackFromBaseTask(chests, lines, bag, more);
		// (base_portal_cast) once every chest is looked into, for an order into the nether: the lava buckets of a cast at home,
		// when no portal stands at the base and its obsidian is short of a frame; (pack_order_makings) and what the order's own
		// recipe tree takes from the base
		task.afterLooks(base -> {
			java.util.List<adris.altoclef.util.helpers.BasePack.Line> after = new java.util.ArrayList<>(fire ? portalLines(base, bed) : java.util.List.of());
			after.addAll(orderLines(base));
			// (the autopilot's pack_trade_gold) the base's gold for the piglins' fire resistance, when none is to be had at home; one
			// slot or two, so it is taken whatever room the bag has left
			if (fire && packTradeGoldOn()) {
				ObtainKit.Need gold = tradeGoldLine(bag.get(), base, bed);
				if (gold != null) after.add(adris.altoclef.util.helpers.BasePack.Line.whole(gold.name(), gold.any(), gold.count()));
			}
			// (the autopilot's wool_shears) shears for an order of wool, or the iron for a pair where the base has none
			if (woolShearsOn() && ObtainKit.shearsOrder(Obtain.item())) {
				if (base.applyAsInt("shears") > 0) after.add(new adris.altoclef.util.helpers.BasePack.Line("shears", java.util.List.of("shears"), 1));
				else if (bag.get().applyAsInt("shears") < 1 && base.applyAsInt("iron_ingot") >= 2)
					after.add(new adris.altoclef.util.helpers.BasePack.Line("iron for shears", java.util.List.of("iron_ingot"), 2));
			}
			// (the autopilot's pack_leaf_hoe) a hoe for an order of apples or saplings, or the makings of one where the base has none
			if (packLeafHoeOn()) for (ObtainKit.Need n : leafHoeLines(bag.get(), base))
				after.add(new adris.altoclef.util.helpers.BasePack.Line(n.name(), n.any(), n.count()));
			return after;
		});
		packTask = task;
		// (eight game minutes: six chests looked into and some 25 takes)
		return new Run(PACK, 8 * 60_000L, () -> task);
	}

	/**
	 * What the last pass took (item to count), which lines of the loadout the bag still lacks (what the base did not have),
	 * and how many chests it looked into and passed over.
	 */
	static java.util.Map<String, Object> packResult(net.minecraft.client.player.LocalPlayer p) {
		java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
		var t = (adris.altoclef.tasks.container.PackFromBaseTask) packTask;
		if (t == null) return out;
		out.put("took", new java.util.TreeMap<>(t.took()));
		java.util.List<String> missing = t.missing();
		if (missing == null) {
			// cut short (its time, the gate): the lines short now
			missing = adris.altoclef.util.helpers.BasePack.missing(t.lines(), packBag(p));
		}
		out.put("missing", missing);
		out.put("looked", t.looked());
		out.put("skipped", t.skipped());
		return out;
	}

	/**
	 * The bag as the stocking pass counts it, by item id: carried and worn, worn-out pieces not; a potion of a kind
	 * ("potion{fire_resistance}", BasePack.kind) by the potion in it.
	 */
	static java.util.function.ToIntFunction<String> packBag(net.minecraft.client.player.LocalPlayer p) {
		// (the costly things) with a thing switched off, a piece of it carried or worn does not meet its line: one that could
		// not be left at the base comes along, and the next best is taken all the same
		if (adris.altoclef.util.helpers.Costly.any()) {
			Obtain.GameHave kept = new Obtain.GameHave(p, adris.altoclef.util.helpers.Costly.KEEPS);
			return id -> adris.altoclef.util.helpers.BasePack.kind(id) ? keptKind(p, id) : kept.inv(id) + kept.worn(id);
		}
		Obtain.GameHave gh = new Obtain.GameHave(p);
		return id -> adris.altoclef.util.helpers.BasePack.kind(id) ? adris.altoclef.util.helpers.PotionHelper.countKind(p, id) : gh.inv(id) + gh.worn(id);
	}

	/** (the costly things) The potions of a kind in the 36 slots and the off hand that the switches let come along. */
	private static int keptKind(net.minecraft.client.player.LocalPlayer p, String kind) {
		int n = 0;
		for (int i = 0; i <= 36; i++) {
			var st = i < 36 ? p.getInventory().getItem(i) : p.getOffhandItem();
			if (kind.equals(adris.altoclef.util.helpers.PotionHelper.kindKey(st)) && adris.altoclef.util.helpers.Costly.keeps(st)) n += st.getCount();
		}
		return n;
	}

	/**
	 * (the autopilot's base_portal_cast) What the pass takes for a cast at home, from what the bag and the base's chests hold
	 * together (HomePortal.packLines): the lava buckets the obsidian leaves short of a frame, the water bucket and the flint and
	 * steel; none with a portal standing within 48 blocks of the bed. One line in the autopilot's log says what and why.
	 */
	private static java.util.List<adris.altoclef.util.helpers.BasePack.Line> portalLines(java.util.function.ToIntFunction<String> base,
			net.minecraft.core.BlockPos bed) {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		var mod = instance();
		if (!basePortalOn() || p == null || mod == null || bed == null) return java.util.List.of();
		var bag = packBag(p);
		java.util.function.ToIntFunction<String> both = id -> bag.applyAsInt(id) + base.applyAsInt(id);
		int obsidian = both.applyAsInt("obsidian"), lava = both.applyAsInt("lava_bucket");
		int water = both.applyAsInt("water_bucket"), flint = both.applyAsInt("flint_and_steel");
		var standing = adris.altoclef.util.helpers.HomePortal.standingNear(mod, bed);
		var lines = adris.altoclef.util.helpers.HomePortal.packLines(true, standing.isPresent(), obsidian, lava, water, flint);
		String held = "the bag and the base hold " + obsidian + " obsidian, " + lava + " lava buckets, " + water + " water buckets, "
			+ flint + " flint and steel";
		if (!lines.isEmpty())
			adris.altoclef.Debug.logInternal("base pack: " + lines.get(0).count() + " lava buckets for a cast at home, no portal within 48 blocks of the bed; "
				+ held + " (base_portal_cast)");
		else if (standing.isEmpty() && obsidian < adris.altoclef.util.helpers.HomePortal.FRAME)
			adris.altoclef.Debug.logInternal("base pack: no cast at home, " + held + " (base_portal_cast)");
		return lines;
	}

	/** The autopilot's base_portal_cast switch (on): an order into the nether from a stocked base makes its portal at home; off without the autopilot. */
	static boolean basePortalOn() {
		return present() && adris.altoclef.util.helpers.HomePortal.on();
	}

	/** The portal at home under way or last run, for its outcome (basePortalResult). */
	private static Object portalTask;

	/**
	 * The portal at home (base_portal_cast): a portal standing within 48 blocks of the bed is the base's; else a frame of the
	 * bag's obsidian or a cast from its lava buckets, near the bed outside the r blocks the order keeps whole, lit (the
	 * autopilot's HomePortalTask). Ends lit, found, or with no way at home; the order then goes its own way.
	 */
	static Run basePortal(net.minecraft.core.BlockPos bed, int r) {
		var task = new adris.altoclef.tasks.construction.compound.HomePortalTask(bed, r);
		portalTask = task;
		// (a quarter of an hour: a cast of ten cells at some 30 s each, the walk out and the inside cleared)
		return new Run(BASE_PORTAL, 15 * 60_000L, () -> task);
	}

	/** What the last portal at home came to: standing, a frame of obsidian, a cast from lava buckets or none; why; where. */
	static java.util.Map<String, Object> basePortalResult() {
		java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
		var t = (adris.altoclef.tasks.construction.compound.HomePortalTask) portalTask;
		if (t == null) return out;
		out.put("way", t.result());
		out.put("why", t.why());
		var at = t.portal();
		if (at != null) out.put("at", java.util.List.of(at.getX(), at.getY(), at.getZ()));
		out.put("sites", t.sites().size());
		out.put("obsidian", t.obsidian());
		out.put("lava buckets", t.lava());
		return out;
	}

	/** The base's portal of the order under way (built, cast or found at home), null for none or without the autopilot. */
	static net.minecraft.core.BlockPos homePortal() {
		return present() ? adris.altoclef.util.helpers.HomePortal.portal() : null;
	}

	/** The base's portal taken up again (an order resumed after a restart), or forgotten (null: a new order, the order's end). */
	static void homePortal(net.minecraft.core.BlockPos at) {
		if (!present()) return;
		if (at == null) adris.altoclef.util.helpers.HomePortal.forget();
		else adris.altoclef.util.helpers.HomePortal.remember(at);
	}

	/** The base's portal stands (base_portal_cast): the route asks no obsidian for a frame of its own. */
	static boolean homePortalStands() {
		return basePortalOn() && adris.altoclef.util.helpers.HomePortal.standing(instance());
	}

	/** The autopilot's base_brew_home switch (on): an order into the nether from a stocked base brews at the base's stand; off without the autopilot. */
	static boolean brewHomeOn() {
		return present() && adris.altoclef.util.helpers.HomeBrew.on();
	}

	/**
	 * (the autopilot's base_cream_home) The bag's fire resistance covers the route's own trade and brew (route_base_fire): the
	 * route asks no slime ball for a cream, whose ball the brew at home may have crafted. False without the autopilot.
	 */
	static boolean routeNeedsNoBall() {
		if (!present()) return false;
		var mod = instance();
		if (mod == null || mod.getPlayer() == null) return false;
		return adris.altoclef.util.helpers.HomeBrew.routeNeedsNoBall(adris.altoclef.util.helpers.HomeBrew.creamOn(),
			adris.altoclef.tasks.resources.FireResTrade.fireTicks(mod), adris.altoclef.util.helpers.RouteRules.baseFireTicks());
	}

	/**
	 * The autopilot plays the order whole and its catalogue fetches the item in the nether (needsNether): the order goes
	 * there whatever the buddy's own plan finds (ObtainKit.orderDanger).
	 */
	static boolean fetchesInNether(String item) {
		return (knows(item) || playsWhole(item)) && needsNether(item);
	}

	/** The autopilot's catalogue says the item needs the nether (a blaze rod somewhere in its making); false for a name of no item. */
	static boolean needsNether(String item) {
		if (!present() || item == null) return false;
		try {
			var it = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace(item));
			return it.isPresent() && it.get() != net.minecraft.world.item.Items.AIR && adris.altoclef.TaskCatalogue.needsNether(it.get());
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** The water and the awkward bottles in the bag (AfkHelperClient.potionKind): what a round of the stand brews from. */
	static int[] brewBottles(net.minecraft.client.player.LocalPlayer p) {
		int water = 0, awkward = 0;
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			var st = inv.getItem(i);
			if (st.isEmpty() || !"potion".equals(AfkHelperClient.itemId(st))) continue;
			String kind = AfkHelperClient.potionKind(st);
			if ("water".equals(kind)) water += st.getCount();
			else if ("awkward".equals(kind)) awkward += st.getCount();
		}
		return new int[] { water, awkward };
	}

	/** What the brew at home would do now: the base's stand and the round's count, or why it does not brew (HomeBrew.skip). */
	record BrewPlan(net.minecraft.core.BlockPos stand, int count, String why) {}

	static BrewPlan brewPlan(net.minecraft.client.player.LocalPlayer p, net.minecraft.core.BlockPos bed) {
		return brewPlan(p, bed, false);
	}

	/** topUp: a turn home in the middle of an order (brew_home_topup), where less than one round of fire resistance counts as none. */
	static BrewPlan brewPlan(net.minecraft.client.player.LocalPlayer p, net.minecraft.core.BlockPos bed, boolean topUp) {
		if (!present()) return new BrewPlan(null, 0, "base_brew_home is off");
		int r = adris.altoclef.util.helpers.HomeBrew.STAND_NEAR;
		var stand = adris.altoclef.tasks.container.BrewAtHomeTask.standNear(p.level(), bed, r);
		int[] wa = brewBottles(p);
		int glass = ObtainSteps.count(p, "glass_bottle");
		// water for the glass bottles: the bag's bucket, or a source near the bed (looked for only when it is wanted)
		boolean waterAt = glass > 0 && wa[0] + wa[1] < adris.altoclef.util.helpers.BrewRules.BATCH
			&& (ObtainSteps.count(p, "water_bucket") > 0 || adris.altoclef.tasks.container.BrewAtHomeTask.waterNear(p.level(), bed, r) != null);
		// (base_cream_home) a slime ball and a blaze powder count as the cream: it is crafted at the base when the stand asks for it
		int creams = adris.altoclef.util.helpers.HomeBrew.creams(ObtainSteps.count(p, "magma_cream"), ObtainSteps.count(p, "slime_ball"),
			ObtainSteps.count(p, "blaze_powder"), adris.altoclef.util.helpers.HomeBrew.creamOn());
		var batch = adris.altoclef.util.helpers.HomeBrew.batch(wa[0], wa[1], glass, waterAt, ObtainSteps.count(p, "nether_wart"), creams);
		int fire = adris.altoclef.util.helpers.HomeBrew.topUpFireRes(topUp, adris.altoclef.util.helpers.HomeBrew.topUpOn(), fireResPotions(p));
		String why = adris.altoclef.util.helpers.HomeBrew.skip(adris.altoclef.util.helpers.HomeBrew.on(), true, fire, stand != null, batch);
		return new BrewPlan(stand, batch.count(), why);
	}

	/** The brew's makings in the bag, for its events. */
	static java.util.Map<String, Object> brewMakings(net.minecraft.client.player.LocalPlayer p) {
		java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
		int[] wa = brewBottles(p);
		out.put("water_bottle", wa[0]);
		out.put("awkward", wa[1]);
		for (String id : new String[] { "glass_bottle", "nether_wart", "magma_cream", "slime_ball", "blaze_powder", "redstone", "water_bucket" })
			out.put(id, ObtainSteps.count(p, id));
		return out;
	}

	/** The brew at home under way or last run, for its outcome (brewResult). */
	private static Object brewTask;

	/**
	 * The brew at home (base_brew_home): the round's bottles filled, then one round of the base's stand from the bag (the
	 * autopilot's BrewAtHomeTask). Ends brewed or given up; given up, the route trades or brews on the way as before.
	 */
	static Run brewHome(net.minecraft.core.BlockPos bed, net.minecraft.core.BlockPos stand, int count) {
		var task = new adris.altoclef.tasks.container.BrewAtHomeTask(bed, stand, count);
		brewTask = task;
		// (eight game minutes: the bottles filled and the bucket's water scooped back, three steps of twenty seconds at the stand;
		// the task gives up by itself after two minutes with nothing changed)
		return new Run(BREW_HOME, 8 * 60_000L, () -> task);
	}

	/**
	 * What the last brew at home came to: the potions brewed, why it was given up, how the bottles came (bag, source,
	 * bucket), whether the bucket's water was left where it was poured, and the bag's fire resistance potions, long and short.
	 */
	static java.util.Map<String, Object> brewResult(net.minecraft.client.player.LocalPlayer p) {
		java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
		var t = (adris.altoclef.tasks.container.BrewAtHomeTask) brewTask;
		if (t == null) return out;
		out.put("brewed", t.brewed());
		out.put("why", t.why());
		out.put("water", t.water());
		out.put("water left", t.waterLeft());
		int lng = 0, shrt = 0;
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			var st = inv.getItem(i);
			if (st.isEmpty() || !"potion".equals(AfkHelperClient.itemId(st))) continue;
			String kind = AfkHelperClient.potionKind(st);
			if ("long_fire_resistance".equals(kind)) lng += st.getCount();
			else if ("fire_resistance".equals(kind)) shrt += st.getCount();
		}
		out.put("long", lng);
		out.put("short", shrt);
		return out;
	}

	/** The autopilot's base_store_home switch (on): an order from a stocked base puts its goods into the base's chests; off without the autopilot. */
	static boolean storeOn() {
		return present() && adris.altoclef.util.helpers.BaseStore.on();
	}

	/** The store at home under way or last run, for its puts and its outcome. */
	private static Object storeTask;

	/**
	 * The store at home (base_store_home): back by the base's bed with the order's count and nobody to hand it to, the goods
	 * (every kind of a general name) into the base's chests, the nearest to the bed with room first, until the bag's 36 slots
	 * hold no more of them than keep (the autopilot's StoreAtBaseTask). Ends with the goods in, or short with why.
	 */
	static Run store(java.util.List<net.minecraft.core.BlockPos> chests, net.minecraft.core.BlockPos bed, java.util.Set<String> kinds, int keep) {
		var task = new adris.altoclef.tasks.container.StoreAtBaseTask(chests, bed, kinds, keep);
		storeTask = task;
		// (fifteen game minutes: a few chests and a bag's worth of stacks take one or two; the rest is for a wait on a mob)
		return new Run(STORE_HOME, 15 * 60_000L, () -> task);
	}

	/** A new order's store: the last one's puts are not this one's. */
	static void storeForget() {
		storeTask = null;
	}

	/** (the autopilot's base_give_back) What the order took and did not use goes back into the base's chests at its end. */
	static boolean giveBackAny(net.minecraft.client.player.LocalPlayer p, java.util.Set<String> goods) {
		return present() && adris.altoclef.util.helpers.BaseTaken.on() && adris.altoclef.tasks.container.GiveBackTask.any(p, goods);
	}

	/** (the autopilot's base_giveup_home) An order given up on a hunt goes home to its base first (Obtain.givesUpHome); off without the autopilot. */
	static boolean giveUpHomeOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("base_giveup_home", 0) > 0;
	}

	/** A new order: what the last one took is not this one's. */
	static void giveBackForget() {
		if (present()) adris.altoclef.tasks.container.GiveBackTask.forget();
		giveBackTask = null;
	}

	/** The give-back under way or last run, for what went in. */
	private static Object giveBackTask;

	static Run giveBack(java.util.List<net.minecraft.core.BlockPos> chests, net.minecraft.core.BlockPos bed, java.util.Set<String> goods) {
		var task = new adris.altoclef.tasks.container.GiveBackTask(chests, bed, goods);
		giveBackTask = task;
		// (four game minutes: a few chests; the goods are in already, so a wait on a mob ends the order rather than hold it)
		return new Run(GIVE_BACK, 4 * 60_000L, () -> task);
	}

	/** What the last give-back put into the base's chests, by item id. */
	static java.util.Map<String, Integer> gaveBack() {
		return giveBackTask == null ? java.util.Map.of() : ((adris.altoclef.tasks.container.GiveBackTask) giveBackTask).back();
	}

	/** One container the store put goods into: where, how many by item id, and in all. */
	record StorePut(net.minecraft.core.BlockPos pos, java.util.Map<String, Integer> kinds, int count) {}

	/** What the store under way or last run put into each container, in order; empty before the first. */
	static java.util.List<StorePut> storePuts() {
		var t = (adris.altoclef.tasks.container.StoreAtBaseTask) storeTask;
		if (t == null) return java.util.List.of();
		java.util.List<StorePut> out = new java.util.ArrayList<>();
		for (var put : t.puts()) out.add(new StorePut(put.pos(), put.kinds(), put.count()));
		return out;
	}

	/** Why the last store ended short (null when it did not), why it waits now, its waits and the chests it passed over. */
	static java.util.Map<String, Object> storeResult() {
		java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
		var t = (adris.altoclef.tasks.container.StoreAtBaseTask) storeTask;
		if (t == null) return out;
		out.put("why", t.why());
		out.put("waiting", t.waiting());
		out.put("waits", t.waits());
		out.put("passed", t.passed());
		return out;
	}

	/** Why the store under way waits now (a mob close by, low health), null when it does not. */
	static String storeWaiting() {
		var t = (adris.altoclef.tasks.container.StoreAtBaseTask) storeTask;
		return t == null ? null : t.waiting();
	}

	/**
	 * Home to the base's bed (steering 212): from another dimension the autopilot's way to the overworld (the portal it came
	 * by, as homeForFood), in the overworld a walk to within three blocks of the bed (a bed is no cell to stand in).
	 */
	static Run baseHome(net.minecraft.core.BlockPos bed, boolean overworld) { return baseHome(bed, overworld, null, 0); }

	/**
	 * The walk home, with (Tuning home_keeps_goods, a fix of 1 Dec 2026, on) the order's goods kept up to its count while it
	 * runs: the movements build with what is held above it, never with the goods (a cobblestone order climbed out of its
	 * shaft on its own 64, three times).
	 */
	static Run baseHome(net.minecraft.core.BlockPos bed, boolean overworld, String goods, int count) {
		return new Run(BASE_HOME, 30 * 60_000L, () -> {
			Object walk = walkHome(bed, overworld);
			if (goods == null || count <= 0 || adris.altoclef.util.helpers.Tuning.get("home_keeps_goods", 0) <= 0) return walk;
			net.minecraft.world.item.Item[] items = adris.altoclef.TaskCatalogue.taskExists(goods)
				? adris.altoclef.TaskCatalogue.getItemMatches(goods) : null;
			if (items == null || items.length == 0) return walk;
			return new adris.altoclef.tasks.movement.KeepGoodsTask((adris.altoclef.tasksystem.Task) walk, items, count);
		});
	}

	// (two returns, not one ?: of two task types: the verifier would load their common supertype to link this class; and
	// Object, not Task, as the return type: a task type returned as its supertype Task made the verifier load both, so the
	// mod no longer linked without the autopilot, AutopilotLinkTest; the cast to Task where it is used checks at run time)
	private static Object walkHome(net.minecraft.core.BlockPos bed, boolean overworld) {
		// (home_climb_blocks, on) the same walk, the blocks for a climb to a bed on a height got first where it stalls without them
		if (overworld && adris.altoclef.util.helpers.Tuning.get("home_climb_blocks", 0) > 0) return homeWalk(bed);
		if (overworld) return new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(bed, 3);
		return new adris.altoclef.tasks.movement.DefaultGoToDimensionTask(baritone.api.utils.Dimension.OVERWORLD);
	}

	// (home_surface_first: whether the night at the surface would hold the buddy is asked of the buddy's own night rules)
	private static Object homeWalk(net.minecraft.core.BlockPos bed) {
		return new adris.altoclef.tasks.movement.HomeWalkTask(bed, () -> {
			net.minecraft.client.player.LocalPlayer p = AfkHelperClient.mc().player;
			return p != null && ObtainSafe.nightHoldsOutside(p);
		});
	}

	/**
	 * Whether the walk home gets blocks for its climb now (home_climb_blocks) or goes up to the open sky first
	 * (home_surface_first): no time without getting nearer the bed.
	 */
	static boolean homeGathers(long now) {
		return present() && (adris.altoclef.tasks.movement.HomeWalkTask.gathering(now) || adris.altoclef.tasks.movement.HomeWalkTask.climbing(now));
	}

	/** Whether the walk home climbs beside a base above the buddy now (home_climb_blocks): it ends on the bed's floor. */
	static boolean homeBeside(long now) {
		return present() && adris.altoclef.tasks.movement.HomeWalkTask.beside(now);
	}

	/** In the nether, eatable food under this sends it home for more: two or three minutes of a blaze fight's healing. */
	static final int NETHER_FOOD_RESERVE = 36;

	/**
	 * Food points gathered before the nether (and after a trip home from it). It was 96, which left 60 points above the
	 * reserve: some ten game minutes of a blaze fight's healing, and each trip home took about as long again (attempts 104
	 * to 172: 29 trips in 522 nether minutes, one of them ending in the lava sea). One that went in with 271 points
	 * needed none. 160 is twenty steaks, one slot.
	 */
	static final int NETHER_FOOD = 160;

	/**
	 * The food points a food run gathers: NETHER_FOOD for an order into the nether while in the overworld, 60 otherwise.
	 * On the route (ObtainRoute) the nether's only from its portal phase on, where the food for the nether is topped up;
	 * the deep's before it: 96 on the deep stretch (routeDeep), ONE_TRIP_FOOD with the autopilot's food_one_trip.
	 */
	static int foodUnits(net.minecraft.client.player.LocalPlayer p) {
		if (kitDanger(p).ordinal() >= ObtainKit.Danger.NETHER.ordinal() && !routeBefore(p, ObtainRoute.M3_4)) return NETHER_FOOD;
		// (on the route's deep stretch twelve steaks: a run to 60 from its floor of 40 would bring two and a half, and the next
		// climb soon after)
		if (!routeDeep(p)) return 60;
		return oneTrip() ? ONE_TRIP_FOOD : 96;
	}

	/**
	 * The food points one trip up from the deep stretch gathers with the autopilot's food_one_trip (a fix of 13 Nov 2026, on):
	 * twenty-four steaks, from the floor of 40 about an hour of mining and fighting. Up to 96 the gold phase climbed three or
	 * four times, 8 to 12 game minutes each, some 35 minutes of the 146 of M3.3's smoke 5 run 3 (and 19 of run 1's 64); one
	 * trip brings the rest of the phase, cooked in one batch at the end of the hunt (CollectFoodTask).
	 */
	static final int ONE_TRIP_FOOD = 192;

	/** The autopilot's food_one_trip switch (on by default); off without the autopilot. */
	static boolean oneTrip() {
		return present() && adris.altoclef.util.helpers.Tuning.get("food_one_trip", 0) > 0;
	}

	/**
	 * The night on the route's deep stretch with no bed in the bag, under food_one_trip: the mine is the night's shelter. No
	 * hole at the surface (one shut the buddy in for 15 minutes after a full bag had thrown its bed, M3.3's smoke 5), a food
	 * run under way gives way and the order's staircase takes the buddy down; the next food run waits for the morning unless
	 * it is hurt with nothing to eat. With a bed the night is slept where it is, as before.
	 */
	static boolean deepNight(net.minecraft.client.player.LocalPlayer p) {
		return oneTrip() && routeDeep(p) && Obtain.dark(p) && !bedTonight(p);
	}

	/**
	 * A bed in the bag that may still end tonight: none once Soprano's night trip gave up this night (the autopilot's
	 * bed_failed_hole, a fix of 21 Nov 2026, on: the night did not pass with others awake). The night's hole waited on that
	 * bed, the trip gave up twice, and the buddy worked the night in the open with no armour till a creeper blew.
	 */
	static boolean bedTonight(net.minecraft.client.player.LocalPlayer p) {
		if (!ObtainSafe.hasBed(p)) return false;
		return !present() || !adris.altoclef.util.helpers.NightSleepHook.bedGaveUpTonight(p.level().getGameTime(), NIGHT_SPAN);
	}

	/** (the autopilot's night_hole_late, on) the night's hole waits for the dark when only the phantoms ask for it (ObtainSafe.holeWaits). */
	static boolean nightHoleLate() {
		return up && present() && adris.altoclef.util.helpers.Tuning.get("night_hole_late", 0) > 0;
	}

	/** The autopilot is on its way to a bed for the night, or in it. */
	static boolean bedTrip(net.minecraft.client.player.LocalPlayer p) {
		return present() && adris.altoclef.util.helpers.NightSleepHook.stage(p.level().getGameTime()) != null;
	}

	/** A bed stands within the autopilot's reach for the night that it would sleep in, and no bed of tonight was given up. */
	static boolean standingBed(net.minecraft.client.player.LocalPlayer p) {
		var mod = instance();
		return mod != null && mod.getPlayer() != null
			&& !adris.altoclef.util.helpers.NightSleepHook.bedGaveUpTonight(p.level().getGameTime(), NIGHT_SPAN)
			&& adris.altoclef.tasks.speedrun.gamer.tasks.NightBeds.find(mod, BED_REACH) != null;
	}

	/** BuildNightSleep.BASE_BED_RADIUS. */
	private static final int BED_REACH = 49;

	/** The nearest bed the autopilot knows, and what it thinks of it, for the log. */
	static String standingBedWhy() {
		var mod = instance();
		return mod == null || mod.getPlayer() == null ? "no bed known"
			: adris.altoclef.tasks.speedrun.gamer.tasks.NightBeds.nearestWhy(mod, BED_REACH);
	}

	/** Longer than one night's dark (11520 to 23300) and shorter than a day: a give-up counts for the night it fell in. */
	static final long NIGHT_SPAN = 12_000;

	/**
	 * A nether portal being built: a portal build anywhere in Soprano's task stack, or a frame half built nearby (a whole
	 * one by the way home is a portal, not a build). doing() sees
	 * only the outer task and the deepest, and the deepest is a click or a block placed, so portalUnderWay() missed it: the
	 * boat rule broke a frame off twice for a boat (attempt 224, 4 Nov 2026).
	 */
	static boolean buildingPortal() {
		if (!up) return false;
		var mod = instance();
		if (mod == null || mod.getTaskRunner() == null || mod.getPlayer() == null) return false;
		if (frameUnderWay()) return true;
		var chain = mod.getTaskRunner().getCurrentTaskChain();
		if (chain == null) return false;
		for (var t : chain.getTasks()) {
			if (t instanceof adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask
				|| t instanceof adris.altoclef.tasks.construction.compound.ConstructNetherPortalBucketTask) return true;
		}
		return false;
	}

	/** A frame of obsidian begun nearby and not whole yet: one to nine of its ten blocks stand. */
	static boolean frameUnderWay() {
		if (!up) return false;
		var mod = instance();
		if (mod == null || mod.getPlayer() == null) return false;
		int n = adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask.obsidianInLastFrame(mod);
		return n > 0 && n < 10;
	}

	/** Soprano's task under way is a nether portal's (a frame cast or built, or the walk into one). */
	static boolean portalUnderWay() {
		String d = doing();
		return d != null && d.toLowerCase(java.util.Locale.ROOT).contains("portal");
	}

	/**
	 * In the nether with little to eat, or with nothing golden worn any more: go home (homeForFood) rather than stay. A
	 * golden helmet has 77 points of durability, and a nether order's fights wore one through: from then every piglin
	 * was on it, with a hoglin, and a crossbow bolt knocked it off a ledge into the lava sea. Home, the kit puts a new one on.
	 */
	static boolean wantsHome(net.minecraft.client.player.LocalPlayer p) {
		return on() && p.level().dimension().equals(net.minecraft.world.level.Level.NETHER)
			&& (foodScore(false) < netherFoodReserve(p) || wantsFood(p) || wantsGold(p));
	}

	/** Nothing golden worn and no golden piece in the bag to put on: the piglins turn on the buddy in the nether. */
	static boolean wantsGold(net.minecraft.client.player.LocalPlayer p) {
		return !goldOn(p) && goldInBag(p) == null;
	}

	/** The golden armour piece in the bag to put on, the piglins' piece first (ObtainKit.goldInBag); null for none. */
	static String goldInBag(net.minecraft.client.player.LocalPlayer p) {
		return ObtainKit.goldInBag(id -> ObtainSteps.count(p, id), goldPiece(p));
	}

	/**
	 * (steering 217) The piglins' piece for what is carried and worn (ObtainRoute.goldPieceOf, ObtainKit.goldPiece): the golden
	 * helmet where one is had with boots of iron or better, else the golden boots.
	 */
	static String goldPiece(net.minecraft.client.player.LocalPlayer p) {
		return ObtainRoute.goldPieceOf(routeBag(p));
	}

	/**
	 * The nether's food reserve with the autopilot's fireproof_food_reserve (off by default): FIREPROOF_FOOD_RESERVE while an
	 * order of blaze rods is fire-proof (the effect on, or a fire resistance potion in the bag), else NETHER_FOOD_RESERVE. The
	 * route's rods under the brewed potions went home for food at 36 points in 10 of 59 whole runs, 9 of them lost: the trip
	 * left the blazes with the potions running and came back, if at all, a quarter of an hour later. Under 12 the hungry rule
	 * (wantsFood) still sends the buddy home.
	 */
	static int netherFoodReserve(net.minecraft.client.player.LocalPlayer p) {
		if (!fireproofReserve()) return NETHER_FOOD_RESERVE;
		String it = Obtain.item() == null ? "" : Obtain.item();
		if (it.startsWith("minecraft:")) it = it.substring("minecraft:".length());
		return ObtainSafe.netherFoodReserve(true, "blaze_rod".equals(it), p.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE), fireResPotions(p));
	}

	/** The reserve while fire-proof in the rods: the hungry rule's own line, so only hunger sends the buddy home. */
	static final int FIREPROOF_FOOD_RESERVE = 12;

	/** The autopilot's fireproof_food_reserve switch (off by default); off without the autopilot. */
	static boolean fireproofReserve() {
		return present() && adris.altoclef.util.helpers.Tuning.get("fireproof_food_reserve", 0) > 0;
	}

	/** Fire resistance potions in the bag that go down by drinking (AfkHelperClient.potionKind), short or long. */
	static int fireResPotions(net.minecraft.client.player.LocalPlayer p) {
		int n = 0;
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			var st = inv.getItem(i);
			if (st.isEmpty() || !"potion".equals(AfkHelperClient.itemId(st))) continue;
			String kind = AfkHelperClient.potionKind(st);
			if (kind != null && kind.endsWith("fire_resistance")) n += st.getCount();
		}
		return n;
	}

	/**
	 * The piglins' piece made when none is had (steering 202 of 19 Nov 2026): one pair of golden boots, no spare. Since
	 * steering 217 a golden helmet had goes on in its place over boots of iron or better (goldPiece).
	 */
	static final String GOLD_PIECE = "golden_boots";

	/**
	 * In the nether with nothing golden worn and a golden piece in the bag (the piglins' piece first, or any other one a base's
	 * chests gave): that one on, at once (wantsHome otherwise).
	 */
	static boolean wantsSpareGold(net.minecraft.client.player.LocalPlayer p) {
		return on() && p.level().dimension().equals(net.minecraft.world.level.Level.NETHER) && !goldOn(p) && goldInBag(p) != null;
	}

	static Run spareGold(net.minecraft.client.player.LocalPlayer p) {
		String piece = goldInBag(p) != null ? goldInBag(p) : GOLD_PIECE;
		return new Run("equip " + piece, 60_000L, () -> new adris.altoclef.tasks.misc.EquipArmorTask(new adris.altoclef.util.ItemTarget(piece, 1)));
	}

	/**
	 * (29 Nov 2026) A turn home for gold on an order from a base: one golden piece from the base's chests, the way the stocking
	 * pass takes its lines (PackFromBaseTask): the helmet first over boots of iron or better, else the boots (ObtainKit.golden,
	 * steering 217). Before, the turn went out of the nether and back with nothing golden, round after round. Put on in the
	 * nether by wantsSpareGold.
	 */
	static Run packGold(java.util.List<net.minecraft.core.BlockPos> chests) {
		var me = net.minecraft.client.Minecraft.getInstance().player;
		java.util.List<String> golden = me == null ? ObtainKit.GOLDEN : ObtainKit.golden(packBag(me));
		java.util.List<adris.altoclef.util.helpers.BasePack.Line> lines = java.util.List.of(
			new adris.altoclef.util.helpers.BasePack.Line("golden armour", golden, 1));
		java.util.function.Supplier<java.util.function.ToIntFunction<String>> bag = () -> {
			var p = net.minecraft.client.Minecraft.getInstance().player;
			if (p == null) return id -> 0;
			Obtain.GameHave gh = new Obtain.GameHave(p);
			return id -> gh.inv(id) + gh.worn(id);
		};
		var task = new adris.altoclef.tasks.container.PackFromBaseTask(chests, lines, bag);
		packTask = task;
		return new Run(GOLD_HOME, 3 * 60_000L, () -> task);
	}

	/**
	 * (fly_second_line) The rockets for the order's second line from the base's chests, the way the stocking pass takes its
	 * lines (PackFromBaseTask): up to {@code count} in the bag.
	 */
	static Run packRockets(java.util.List<net.minecraft.core.BlockPos> chests, int count) {
		java.util.List<adris.altoclef.util.helpers.BasePack.Line> lines = java.util.List.of(
			new adris.altoclef.util.helpers.BasePack.Line("firework rockets", java.util.List.of("firework_rocket"), count));
		java.util.function.Supplier<java.util.function.ToIntFunction<String>> bag = () -> {
			var p = net.minecraft.client.Minecraft.getInstance().player;
			if (p == null) return id -> 0;
			return packBag(p);
		};
		var task = new adris.altoclef.tasks.container.PackFromBaseTask(chests, lines, bag);
		packTask = task;
		return new Run(SECOND_ROCKETS, 3 * 60_000L, () -> task);
	}

	/**
	 * (fly_second_line) By the base's bed until the second line takes off (FlyHome.scoutBegins, asked by Obtain each tick): the
	 * buddy stands, and at night sleeps in the bed (the night round every side step, SleepThroughNightsTask). Never done by itself.
	 */
	static Run secondWait() {
		return new Run(SECOND_WAIT, 40 * 60_000L, () -> night(new adris.altoclef.tasks.movement.IdleTask()));
	}

	/** (fly_second_line) The walk to the open spot by the base the second line takes off from (FlyHome.secondSpot), with the night round it. */
	static Run secondWalk(net.minecraft.core.BlockPos spot) {
		return new Run(SECOND_WALK, 5 * 60_000L, () -> night(new adris.altoclef.tasks.movement.GetToBlockTask(spot, false)));
	}

	/** The walk to the base's bed for its chests' gold, when the turn home came out of the nether far from it. */
	static Run goldWalk(net.minecraft.core.BlockPos bed) {
		return new Run(GOLD_WALK, 10 * 60_000L, () -> new adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask(bed, 3));
	}

	/** An item by AltoClef's catalogue, the way its #get takes: done when the bag holds {@code count}. */
	static Run get(String item, int count) {
		return new Run("get " + count + " " + item, 40 * 60_000, () -> adris.altoclef.TaskCatalogue.getItemTask(item, count));
	}

	/** A boat by AltoClef's catalogue (its planks of whatever wood is near), for the water ahead. */
	static Run boat() {
		return new Run("get 1 boat", 3 * 60_000, () -> adris.altoclef.TaskCatalogue.getItemTask("boat", 1));
	}

	/**
	 * Water ahead on its way and no boat or raft in the bag (and none under it), in the overworld: more than 32 blocks of
	 * it in Baritone's path, or a run of more than 32 water columns straight ahead towards the path's far end, as far as
	 * the world is loaded. The client sees that far, so it knows how much water lies ahead, and a boat is made before the
	 * swim. The rowing from eight blocks on is Baritone's own (boatMinWaterLength).
	 */
	static boolean wantsBoat(net.minecraft.client.player.LocalPlayer p) {
		if (!on() || p.getVehicle() != null || !p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return false;
		// the portal is the way out of here: no water lies ahead of it
		if (buildingPortal()) return false;
		// on the surface only: under the ground a path through a cave's water asked for a boat at y -28, and the walk up for
		// wood brought it among the night's zombies and a skeleton, dead
		if (!p.level().canSeeSky(p.blockPosition().above()) || p.getY() < p.level().getSeaLevel() - 4) return false;
		var in = p.getInventory();
		for (int i = 0; i < 36; i++) {
			String id = AfkHelperClient.itemId(in.getItem(i));
			if (id.endsWith("_boat") || id.endsWith("_raft")) return false;
		}
		// no boat is made in a fight: poisoned, in the line of a witch 8 blocks off, the order was put aside for one and the
		// buddy swam for the shore with the shield down, dead six seconds later (a client is not told that a witch is
		// aggressive, so foes alone does not see it)
		if (p.hasEffect(net.minecraft.world.effect.MobEffects.POISON) || !ObtainSafe.foes(p).isEmpty()
				|| !p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Witch.class, p.getBoundingBox().inflate(16),
						w -> w.isAlive() && p.hasLineOfSight(w)).isEmpty()) return false;
		// the water keeps turning it back: twice in five game minutes its explore swam out and Soprano's open water rule
		// brought it ashore again (LandFinder). the food search did that 98 times on one coast and found nothing in 74 game
		// minutes, and the night found it at sea; with a boat the explore crosses, and a boat is no open water to be turned
		// back from
		if (adris.altoclef.util.helpers.LandFinder.steersSince(p.level().getGameTime() - 6000) >= 2) return true;
		var path = baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().getPath();
		if (path.isEmpty()) return false;
		var level = p.level();
		// as plain BlockPos: Baritone's own kind of it, handed to the game, makes the verifier load Baritone with this class
		java.util.List<?> nodes = path.get().positions();
		int wet = 0;
		for (Object n : nodes) if (level.getFluidState((net.minecraft.core.BlockPos) n).is(net.minecraft.tags.FluidTags.WATER)) wet++;
		if (wet > 32) return true;
		var end = (net.minecraft.core.BlockPos) nodes.get(nodes.size() - 1);
		double dx = end.getX() + 0.5 - p.getX(), dz = end.getZ() + 0.5 - p.getZ(), len = Math.hypot(dx, dz);
		if (len < 4) return false;
		dx /= len; dz /= len;
		int run = 0;
		for (int d = 1; d <= 256; d++) {
			int x = (int) Math.floor(p.getX() + dx * d), z = (int) Math.floor(p.getZ() + dz * d);
			if (!level.hasChunkAt(new net.minecraft.core.BlockPos(x, p.getBlockY(), z))) break;
			int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
			if (level.getFluidState(new net.minecraft.core.BlockPos(x, y, z)).is(net.minecraft.tags.FluidTags.WATER)) {
				if (++run > 32) return true;
			} else if (run > 0) run = 0;
		}
		return false;
	}

	/**
	 * The whole order by AltoClef's catalogue, with the gamer's night round it (SleepThroughNightsTask, our fork): at dusk a
	 * bed, a sleep, on in the morning. Hours, for an order from nothing goes through the whole early game.
	 */
	static Run whole(String item, int count) {
		return new Run("get " + count + " " + item, 6 * 3600_000L, () -> {
			var get = adris.altoclef.TaskCatalogue.getItemTask(item, count);
			return get == null ? null : night(get);
		});
	}

	/**
	 * The kit before the deep, for an order whose way goes down there: what the buddy's own kit rule says the deep takes
	 * (ObtainKit: the iron armour and a shield, a good sword, torches, a water bucket, blocks), got by Soprano. A #get
	 * from nothing went down to the diamonds at once and skeletons shot it dead in its clothes, four a hit; Soprano's
	 * #gamer plans a kit first, a #get does not. The armour by its own #equip (EquipArmorTask, billed: the whole set's
	 * iron in one go, put on, the shield in the other hand), the rest by its GatherBillTask. Food is a step of its own
	 * (wantsFood); a table and planks come first, in the bag; a spare pickaxe is left to Soprano. Null when nothing is
	 * missing.
	 */
	/** Three wool in the bag, or a sheep within 48 blocks: the bed is near at hand. */
	static boolean woolAbout(net.minecraft.client.player.LocalPlayer p, Obtain.GameHave gh) {
		int wool = 0;
		for (String w : VanillaData.tag("item", "wool")) wool += ObtainSteps.count(p, w);
		if (wool >= 3) return true;
		double sheep = gh.nearMob("sheep");
		return sheep >= 0 && sheep <= 48;
	}

	/** Kit pieces that did not come, by the run's name, and when (the order's game clock): not asked again for ten minutes. */
	private static final java.util.Map<String, Long> KIT_FAILED = new java.util.HashMap<>();

	static void kitFailed(Run r, long now) {
		KIT_FAILED.put(r.detail(), now);
		// (Tuning kit_failed_skip, a fix of 13 Nov 2026, on) a piece of the route that ran out of its time or failed waits ten
		// minutes too, while the phase's next piece goes on, as in the old kit: the route asked it again at once, and "equip
		// copper_leggings" ran its 20 minutes and came straight back, in the same flooded cave
		if (r.piece == null || !routeSkipOn()) return;
		ObtainRoute.failed(r.piece, now);
		var pc = ObtainRoute.piece(r.piece);
		int tries = pc == null ? ObtainRoute.TRIES : pc.tries(), n = ObtainRoute.tries(r.piece);
		String why = r.why() != null ? r.why() : "still wanted when its task ended";
		String line = "route: piece " + r.piece + " failed (" + why + "), " + (n < tries ? "skipped for 10 minutes, " : "given up, ")
			+ "try " + n + " of " + tries;
		if (present()) adris.altoclef.Debug.logInternal(line);
		Exchange.emit("obtain", "action", "route piece failed", "piece", r.piece, "why", why, "try", n, "tries", tries);
	}

	/** The autopilot's kit_failed_skip switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean routeSkipOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("kit_failed_skip", 0) > 0;
	}

	/** A new order: every piece may be asked again (the gold's clock is reset by ObtainRoute.reset). */
	/**
	 * A new order: every piece may be asked again (the gold's clock is reset by ObtainRoute.reset); the golden piece's equips
	 * (gold_equip_cap), the spare shield's skip line and the shield watch start afresh, as for the session's first order.
	 */
	static void kitReset() {
		KIT_FAILED.clear();
		goldEquipAsks.clear();
		goldEquipToldAt = -GOLD_EQUIP_WINDOW_MS;
		spareSkipSaidAt = -600_001L;
		shieldsSeen = -1;
		shieldLow = false;
	}

	/** The autopilot's slime_on_way switch (test bal-onderweg, 22 Nov 2026, off): a slime met at the diamonds or the obsidian (M3.1, M3.2) taken along, Obtain. */
	static boolean slimeOnWayOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("slime_on_way", 0) > 0;
	}

	/** (slime_on_way) the slime met taken along: the slime ball's own fetch, five minutes at most. */
	static Run slimeOnWay() {
		return new Run(SLIME_ON_WAY, 5 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("slime_ball", 1)));
	}

	static final String SLIME_ON_WAY = "take a slime along";

	/** The autopilot's slime_post switch (test slijmpost, 22 Nov 2026, off): the slime hunt's post by a slime seen earlier, Sightings. */
	static boolean slimePostOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("slime_post", 0) > 0;
	}

	/** The autopilot's gold_runs_on switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean slimeSearchWholeOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("slime_search_whole", 0) > 0;
	}

	/** The autopilot's slime_clock_fix switch (a fix of 26 Nov 2026, on by default); off without the autopilot. */
	static boolean slimeClockFixOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("slime_clock_fix", 0) > 0;
	}

	static boolean goldRunsOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("gold_runs_on", 0) > 0;
	}

	/** The autopilot's gold_clock_fix switch (a fix of 16 Nov 2026, on by default); off without the autopilot. */
	static boolean goldClockFixOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("gold_clock_fix", 0) > 0;
	}

	/** A line of a gold piece's clock, in the autopilot's log and the events. */
	private static void goldSay(String piece, String line, String action, int gold, long ranMs) {
		if (present()) adris.altoclef.Debug.logInternal(line);
		Exchange.emit("obtain", "action", action, "piece", piece, "gold", gold, "min", ranMs / 60_000);
	}

	/** How far the order under way goes (Obtain.deepOrder): the deep at least, for the kit. */
	static volatile ObtainKit.Danger orderDanger = ObtainKit.Danger.DEEP;

	/**
	 * The kit's danger: the order's, while still in the overworld, the deep's once out of it. In the nether the overworld's
	 * pieces (a diamond sword's diamonds, a bow's string) are not to be had, and they were asked anyway every ten minutes.
	 */
	static ObtainKit.Danger kitDanger(net.minecraft.client.player.LocalPlayer p) {
		boolean overworld = p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
		return overworld && orderDanger.ordinal() > ObtainKit.Danger.DEEP.ordinal() ? orderDanger : ObtainKit.Danger.DEEP;
	}

	/**
	 * The next piece of the kit that was not tried in vain in the last ten game minutes, or null. The redstone is tried
	 * once an order: a gain for the brew, no gate, and its eight minutes a time down at the ore were a fifth of an order
	 * that never left the overworld (attempt 167, four times, never any).
	 */
	static Run kit(net.minecraft.client.player.LocalPlayer p, long now) {
		return kit(p, now, k -> { Long at = KIT_FAILED.get("AltoClef: " + k); return at != null && (now - at < 600_000 || k.equals("kit redstone")); });
	}

	static Run kit(net.minecraft.client.player.LocalPlayer p) { return kit(p, Long.MIN_VALUE, k -> false); }

	/**
	 * The kit's spare shield, while the one in the off hand is at its last uses and no other is in the bag; or null. Outside the
	 * overworld only with the makings in the bag: with no iron in the nether, Soprano's bill for the shield built a portal of its
	 * own, went home for iron ore and came back, six game minutes out of a blaze run (8 Nov 2026). On the route's deep stretch
	 * the same with the autopilot's spare_shield_deep (on since 19 Nov 2026, test obsidiaan): the bill climbed to the surface for wood, in M3.1 and
	 * M3.2 of whole runs, and one such climb ended drowned at y 70.
	 */
	private static Run spareShield(net.minecraft.client.player.LocalPlayer p, java.util.function.Predicate<String> skip) {
		var off = p.getOffhandItem();
		if (!off.is(net.minecraft.world.item.Items.SHIELD) || !adris.altoclef.util.helpers.ToolWear.wornOut(off.getDamageValue(), off.getMaxDamage())
				|| ObtainSteps.count(p, "shield") >= 2 || skip.test("kit a spare shield")) return null;
		boolean overworld = p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
		boolean bagOnly = ObtainSafe.spareShieldBagOnly(spareShieldDeep(), overworld, routeDeep(p));
		// (nether_shield_ingots) outside the overworld the bill's own ask: it crafts two shields, the worn one in the off hand not
		// counted, so two iron ingots and twelve planks, no smelt
		if (bagOnly && !(overworld || !netherShieldIngots() ? shieldMakings(p) : shieldMakings(p, 2, 12, false))) return null;
		return new Run("kit a spare shield", pieceMinutes("shield") * 60_000L, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
			new adris.altoclef.util.ItemTarget("shield", 2))));
	}

	/**
	 * Whether the stocking pass takes a spare shield: the autopilot's base_pack_spare_shield (on), for an order that stays in the
	 * overworld, and its pack_spare_shield_nether (on) for one into the nether.
	 */
	static boolean packSpareShield(ObtainKit.Danger leg) {
		return present() && adris.altoclef.util.helpers.Tuning.get("base_pack_spare_shield", 0) > 0
			&& (leg.ordinal() < ObtainKit.Danger.NETHER.ordinal()
				|| adris.altoclef.util.helpers.Tuning.get("pack_spare_shield_nether", 0) > 0);
	}

	/** The autopilot's spare_shield_deep switch (on since 19 Nov 2026); off without the autopilot. */
	static boolean spareShieldDeep() {
		return present() && adris.altoclef.util.helpers.Tuning.get("spare_shield_deep", 0) > 0;
	}

	/**
	 * A shield again on the route's way in the overworld, when none is in the off hand and the bag holds one or its makings:
	 * the route never goes back to M2.1's shield, and one worn through in M3.3's gold mine left the buddy without one for a
	 * creeper's blast at full health, twice in the goudslijm smoke (12 Nov 2026), with iron and logs in the bag. Null otherwise.
	 */
	private static Run shieldAgain(net.minecraft.client.player.LocalPlayer p, java.util.function.Predicate<String> skip) {
		// (only past the armour's phase, M2.1, whose first piece is the shield)
		if (ObtainRoute.phase() <= ObtainRoute.M2_1) return null;
		if (p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD) || skip.test("equip shield again")) return null;
		if (!p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return null;
		if (ObtainSteps.count(p, "shield") < 1 && !shieldMakings(p)) return null;
		return new Run("equip shield again", pieceMinutes("shield") * 60_000L, () -> night(new adris.altoclef.tasks.misc.EquipArmorTask(
			new adris.altoclef.util.ItemTarget("shield", 1))));
	}

	/**
	 * Whether the spare shield goes before the food run: the shield in hand at its last uses and the makings in the bag (an
	 * iron, raw or smelted, and wood), so it is a minute at a table and no trip. A food run that went first dug into a cave
	 * of skeletons with seven uses left on the shield, and it broke at 40 s (attempt 166).
	 */
	static boolean spareShieldFirst(net.minecraft.client.player.LocalPlayer p, long now) {
		if (!on() || spareShield(p, k -> { Long at = KIT_FAILED.get("AltoClef: " + k); return at != null && now - at < 600_000; }) == null) return false;
		return shieldMakings(p);
	}

	/** Whether "equip shield" can do something here: anywhere in the overworld; elsewhere a shield in the bag beside the one in hand, or the makings. */
	private static boolean shieldToEquip(net.minecraft.client.player.LocalPlayer p) {
		if (p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return true;
		int inHand = p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD) ? 1 : 0;
		return ObtainSteps.count(p, "shield") > inHand || (netherShieldIngots() ? shieldMakings(p, 1, 6, false) : shieldMakings(p));
	}

	/** Whether a shield's makings are in the bag: an iron, raw or smelted, and six planks of wood (logs and stems count four). */
	private static boolean shieldMakings(net.minecraft.client.player.LocalPlayer p) {
		return shieldMakings(p, 1, 6, true);
	}

	/**
	 * (nether_shield_ingots, a fix of 25 Nov 2026, on) Outside the overworld raw iron is no shield's makings: its smelt asked
	 * fuel, and the bill went through the portal for logs, slept and came back, and the nether route began at its gold again
	 * (heel-253-mc1 run 22, a shield worn out by a ghast's fireballs). The autopilot's switch; on without the autopilot too.
	 */
	static boolean netherShieldIngots() {
		return !present() || adris.altoclef.util.helpers.Tuning.get("nether_shield_ingots", 0) > 0;
	}

	/** Whether the bag holds this many irons (raw ones too when raw) and planks of wood (logs and stems count four). */
	private static boolean shieldMakings(net.minecraft.client.player.LocalPlayer p, int irons, int planks, boolean raw) {
		if ((raw ? ObtainSteps.count(p, "raw_iron") : 0) + ObtainSteps.count(p, "iron_ingot") < irons) return false;
		int wood = 0;
		var inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			var s = inv.getItem(i);
			if (s.isEmpty()) continue;
			String id = AfkHelperClient.itemId(s);
			if (id.endsWith("_planks")) wood += s.getCount();
			else if (id.endsWith("_log") || id.endsWith("_stem")) wood += 4 * s.getCount();
		}
		return wood >= planks;
	}

	/**
	 * When the spare shield's skip was last said, wall clock ms: at most once in ten minutes. (Long.MIN_VALUE overflowed in
	 * now - spareSkipSaidAt, so the line never came: a start ten minutes back says the first skip.)
	 */
	private static long spareSkipSaidAt = -600_001L;

	/**
	 * (spare_shield_m2) The spare shield's makings with no trip and no smelt: an iron ingot, six planks of wood, and a crafting
	 * table carried or four planks more for one. Without them the piece is passed over, said once in ten minutes.
	 */
	private static boolean spareMakings(net.minecraft.client.player.LocalPlayer p) {
		int wood = planks(p);
		// (25 Nov 2026) raw iron counts with a furnace in the bag: a smelt of one, no trip. After the sword the bag held 1-8 raw
		// iron and often no ingot, and the piece was passed over
		int iron = ObtainSteps.count(p, "iron_ingot") + (furnaceAtHand(p) ? ObtainSteps.count(p, "raw_iron") : 0);
		boolean ok = iron >= 1 && wood >= (ObtainSteps.count(p, "crafting_table") >= 1 ? 6 : 10);
		long now = System.currentTimeMillis();
		if (!ok && now - spareSkipSaidAt > 600_000) {
			spareSkipSaidAt = now;
			adris.altoclef.Debug.logInternal("route: piece m2.2/spare shield passed over: " + ObtainSteps.count(p, "iron_ingot")
				+ " iron ingots, " + ObtainSteps.count(p, "raw_iron") + " raw iron, " + ObtainSteps.count(p, "furnace") + " furnaces and "
				+ wood + " planks of wood in the bag (spare_shield_m2)");
		}
		return ok;
	}

	/**
	 * (spare_shield_wood, a fix of 25 Nov 2026, on) The spare shield's planks kept from the furnace from the armour phase until
	 * the spare shield is made or tried: six with a crafting table in the bag, ten without. At M3.1's start the bag held coal 4-15
	 * and wood worth 1-5 planks in most runs, and the spare shield was passed over on all but one lane of 24.
	 */
	private static void spareWoodKeep() {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		int keep = 0;
		if (p != null && ObtainRoute.on() && adris.altoclef.util.helpers.Tuning.get("spare_shield_wood", 0) > 0
				&& adris.altoclef.util.helpers.Tuning.get("spare_shield_m2", 0) > 0
				&& (ObtainRoute.phase() == ObtainRoute.M2_1 || ObtainRoute.phase() == ObtainRoute.M2_2)
				&& ObtainSteps.count(p, "shield") < 2 && ObtainRoute.triedCount("m2.2/spare shield") == 0
				// (until the spare shield's turn: with the tools made it is asked now or passed over, and the planks kept past that
				// took the raw meat cook's fuel, kook-rook3 r1)
				&& !(ObtainRoute.phase() == ObtainRoute.M2_2 && ObtainRoute.met(ObtainRoute.M2_2, routeBag(p), false)))
			keep = ObtainSteps.count(p, "crafting_table") >= 1 ? 6 : 10;
		adris.altoclef.util.helpers.WoodFuel.keepForShield(keep);
	}

	/**
	 * A furnace at hand for a smelt of the bag's own: in the bag, or put down to smelt this order (ObtainRoute.furnaceHeld). At the
	 * end of the tools phase it still stood with the last iron in it, so the cook and the spare shield's raw iron read none
	 * (kook-rook4 r1, 25 Nov 2026); the furnace task takes the one near, or places or makes one from the bag's cobblestone.
	 */
	static boolean furnaceAtHand(net.minecraft.client.player.LocalPlayer p) {
		return ObtainSteps.count(p, "furnace") >= 1 || ObtainRoute.on() && ObtainRoute.furnaceHeld();
	}

	/** The shields carried at the last tick (-1 before the first) and whether the one in the off hand was at its last uses. */
	private static int shieldsSeen = -1;
	private static boolean shieldLow;

	/**
	 * A line when a shield breaks ("kit: shield broke, N left"), with every switch: the log never said so, and the overworld
	 * deaths without a shield (17 of 53 after M2.1, 24 Nov 2026) could only be read from its absence. A shield that leaves
	 * the bag another way (a chest, a throw) is not near its last uses and says nothing.
	 */
	private static void shieldWatch() {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		if (p == null) { shieldsSeen = -1; return; }
		var off = p.getOffhandItem();
		int n = ObtainSteps.count(p, "shield");
		if (shieldsSeen >= 0 && n < shieldsSeen && shieldLow) {
			adris.altoclef.Debug.logInternal("kit: shield broke, " + n + " left, "
				+ (p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD) ? "overworld" : "not the overworld")
				+ ", route phase " + (ObtainRoute.on() ? ObtainRoute.PHASES.get(ObtainRoute.phase()) : "off"));
			Exchange.emit("obtain", "action", "shield broke", "left", n);
		}
		if (off.is(net.minecraft.world.item.Items.SHIELD)) shieldLow = off.getMaxDamage() - off.getDamageValue() <= 50;
		else if (n == 0) shieldLow = false;
		shieldsSeen = n;
	}

	// (Tuning gold_equip_cap, a fix of 28 Nov 2026, on) the golden piece's equip below is never given up while nothing golden is
	// worn, and on a trip home something took the golden boots off again within seconds of every equip: equip, the rods task
	// for five seconds, equip again, 761 task starts in 37 minutes under the portal until the stall ended the run (heel-258-mc3
	// run 13; the same loop briefly in 15 other logs). In the overworld GOLD_EQUIP_ASKS asks within GOLD_EQUIP_WINDOW_MS are
	// the last: the order goes on, and in the nether wantsSpareGold puts the piece on again
	static final int GOLD_EQUIP_ASKS = 3;
	static final long GOLD_EQUIP_WINDOW_MS = 120_000L;
	private static final java.util.ArrayDeque<Long> goldEquipAsks = new java.util.ArrayDeque<>();

	static boolean goldEquipCapped(net.minecraft.client.player.LocalPlayer p, long now) {
		// (kit(p) asks with no time, to see what is missing: that is no ask)
		if (now == Long.MIN_VALUE) return false;
		while (!goldEquipAsks.isEmpty() && now - goldEquipAsks.peekFirst() > GOLD_EQUIP_WINDOW_MS) goldEquipAsks.pollFirst();
		boolean capped = adris.altoclef.util.helpers.Tuning.get("gold_equip_cap", 0) > 0
			&& !p.level().dimension().equals(net.minecraft.world.level.Level.NETHER) && goldEquipAsks.size() >= GOLD_EQUIP_ASKS;
		if (capped && now - goldEquipToldAt > GOLD_EQUIP_WINDOW_MS) {
			goldEquipToldAt = now;
			if (present()) adris.altoclef.Debug.logInternal("kit: the golden piece asked " + goldEquipAsks.size() + " times in two minutes and taken off again each time; on without it for now (gold_equip_cap)");
		}
		return capped;
	}

	private static long goldEquipToldAt = -GOLD_EQUIP_WINDOW_MS;

	private static Run kit(net.minecraft.client.player.LocalPlayer p, long now, java.util.function.Predicate<String> skip) {
		// an order into the nether begun in the overworld fetches its kit by the route's phases (ObtainRoute) until it is out
		// of the overworld; the old kit from then on, as for any order
		if (ObtainRoute.on() && routeWalks(p)) return routeKit(p, now, skip);
		var gh = new Obtain.GameHave(p);
		java.util.List<String> armour = new java.util.ArrayList<>();
		java.util.List<adris.altoclef.util.ItemTarget> rest = new java.util.ArrayList<>();
		java.util.List<String> names = new java.util.ArrayList<>();
		int blocks = 0;
		boolean bottles = false, redstone = false;
		// (no torches or water bucket out of the overworld: ObtainKit.skip, which the order's own check of the kit reads too.
		// the torches sent Soprano home through a portal it had no obsidian for)
		for (ObtainKit.Need n : ObtainKit.missingAll(kitDanger(p), gh)) {
			switch (n.name()) {
				case "helmet", "chestplate", "leggings", "boots" -> { armour.add("iron_" + n.name()); names.add(n.name()); }
				case "shield" -> { armour.add("shield"); names.add("shield"); }
				case "good sword" -> { rest.add(new adris.altoclef.util.ItemTarget("iron_sword", 1)); names.add("iron sword"); }
				case "torches" -> { rest.add(new adris.altoclef.util.ItemTarget("torch", 16)); names.add("torches"); }
				// (anywhere in the bag: the buddy's kit rule wants it in the hotbar, and Soprano, holding it in the bag, was asked
				// for it again every ten minutes)
				case "water bucket" -> { if (ObtainSteps.count(p, "water_bucket") < 1) armour.add("water_bucket"); }
				case "blocks" -> blocks = Math.max(blocks, 16);
				// the nether's, for an order that goes there and only in the overworld (kitDanger): the piglins leave the buddy be
				// in a golden helmet, a wither skeleton is fewer blows with a diamond sword, a blaze over a fortress' floor wants a
				// bow (ObtainKit's own reasons). its food is wantsFood's
				// (missing only with no golden helmet or boots had: the boots are made, GOLD_PIECE; a golden piece had goes on below)
				case "gold piece" -> armour.add(GOLD_PIECE);
				// (Soprano counts the bag and not what is worn, so one in the bag is the spare)
				// (Soprano counts the bag, not what is worn: the bag's count and the one missing. a bill for one, with one in the
				// bag, was met at once and came back seven times in one order, attempt 167)
				// (no spare since steering 202: one golden piece)
				case "more blocks" -> blocks = Math.max(blocks, 48);
				case "flint and steel" -> { rest.add(new adris.altoclef.util.ItemTarget("flint_and_steel", 1)); names.add("flint and steel"); }
				// (the diamond sword only with its two diamonds in the bag, and no bow or arrows: Soprano's blaze task fights them
				// close, an iron sword takes a blaze in four blows, and the diamonds, the string and the feathers kept the kit
				// fourteen real minutes in the caves, where skeletons knocked it into lava and a witch poisoned it)
				case "nether sword" -> { if (ObtainSteps.count(p, "diamond") >= 2) { rest.add(new adris.altoclef.util.ItemTarget("diamond_sword", 1)); names.add("diamond sword"); } }
				case "water bottles" -> bottles = true;
				case "redstone" -> redstone = true;
				default -> { }
			}
		}
		if (blocks > 0) { rest.add(new adris.altoclef.util.ItemTarget("cobblestone", blocks)); names.add("blocks"); }
		// a table and planks in the bag before anything of iron: without them Soprano walks to any table it sees within 128
		// blocks rather than make one, and it went 55 blocks through the caves to a table left behind at y -2, where a zombie
		// knocked it into lava. with one in the bag it puts it down where it stands
		// (only while a piece of armour is still missing: the planks the craft uses up sent it from y -14 back up for wood
		// for the sword and the torches, with its armour on already)
		// (and only near the surface, with twenty planks, five tables' worth, to take down: asked again deep under the ground
		// it climbed from y 18 to the trees at y 120 for a table's planks, twice in one order, and its kit took 146 game
		// minutes. down there Soprano makes do with what it carries or walks back to its own table)
		if (!armour.isEmpty() && woodLand(p) && (ObtainSteps.count(p, "crafting_table") < 1 || planks(p) < 8) && !skip.test("kit a table and planks"))
			return new Run("kit a table and planks", 10 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
				new adris.altoclef.util.ItemTarget("crafting_table", 1), new adris.altoclef.util.ItemTarget("planks", 20))));
		// a bed before the first iron, near the surface: a night in a bed is seconds where one passes for one sleeper, and
		// without one the night's hole took about two thirds of every day, from 11520 to the morning's last monster at 4000,
		// over a quarter of an order shut in. three sheep and three planks
		// (a bed standing beside it is its own, put down for the night and not picked up yet)
		// (and only with a sheep within 48 blocks or three wool in the bag: asked with none about, it went 350 blocks through
		// the open in its clothes, and skeletons in the shade of a forest shot it dead on the way. without a bed the night is
		// a hole)
		if (!ObtainSafe.hasBed(p) && !ObtainSafe.bedNear(p, 6) && !ObtainSafe.deepUnder(p) && woolAbout(p, gh) && !skip.test("kit a bed"))
			return new Run("kit a bed", 8 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("bed", 1)));
		// a stone sword before the first iron, for two cobblestone and a stick: on its way down for the shield's ingot, in
		// its clothes with a wooden sword, four zombies in a cave at y 26 killed it; the stone one takes a zombie in four
		// blows where the wooden one takes five
		if (!armour.isEmpty() && !blade(p) && !skip.test("kit a stone sword"))
			return new Run("kit a stone sword", 5 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
				new adris.altoclef.util.ItemTarget("stone_sword", 1))));
		// three stone pickaxes, a table and sticks near the surface: the rock goes to them (Soprano's wear chain) and the
		// iron pickaxe is kept for the ore. without them an iron one wore out on every staircase down, it climbed to its
		// furnace for the iron of the next, and down there no stone one could be made with no table and three planks
		// (before the first iron too, not only once the armour is on: with one at a time each wore out on the staircase down
		// for the shield's ingot, every new one and its table took planks, and at y 16 with the raw iron in the bag there was
		// nothing left to burn. it went up a staircase for coal, the shield's time ran out, and it went for copper in its
		// clothes among skeletons)
		// (twelve sticks, handles for six more: the branch mines for copper and iron went through five stone pickaxes in
		// twenty game minutes, with eight stacks of cobble in the bag, and with the sticks and the table spent it had to
		// climb from y 37 to the trees for planks)
		// (base_pick_digs, since 1 Dec 2026 here too) with an iron, diamond or netherite pickaxe in the bag that one digs, as a
		// player's would: a nether bricks order from a base made three stone pickaxes from the base's cobblestone beside the
		// packed diamond and iron ones and mined the netherrack with stone (steen2, look of 1 Dec 02:00)
		if (woodLand(p) && !skip.test("kit stone pickaxes") && !goodPickDigs(p)) {
			int cheap = cheapPicks(p);
			if (cheap < 3 || ObtainSteps.count(p, "crafting_table") < 1 || ObtainSteps.count(p, "stick") < 4) {
				int stone = ObtainSteps.count(p, "stone_pickaxe") + Math.max(0, 3 - cheap);
				return new Run("kit stone pickaxes", 8 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("stone_pickaxe", stone), new adris.altoclef.util.ItemTarget("crafting_table", 1),
					new adris.altoclef.util.ItemTarget("stick", 12))));
			}
		}
		// one piece at a time, worn at once, the most protection per ingot first (a shield of one ingot, then the
		// chestplate): the whole set's thirty raw iron in one go took it into the caves in its clothes, from 20 to 2 hp among
		// skeletons, the same lesson the buddy's own kit has (AS_IT_COMES)
		// the water bucket right after the chestplate, a piece of its own: in the rest of the kit with the sword and the
		// torches it ran out of time, and on fire beside lava at y -14 with nothing to put it out, in full iron, it burned to
		// death
		if (armour.contains("water_bucket") && !armour.contains("shield") && !armour.contains("iron_chestplate") && !skip.test("kit water bucket"))
			return new Run("kit water bucket", 15 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("water_bucket", 1)));
		// a shield at its last uses counts as the kit's shield, and broke on the first arrows: a creeper's blast then caught
		// it with none, 30 through iron (7 uses of 336 left at the start). a spare in the bag, which the mob defense takes
		// into the other hand once the worn one is gone. before "equip shield": the kit counts the worn one as missing, and
		// equipping saw the shield already held and ended at once, a step that did nothing until it was skipped for ten
		// minutes, and the food run went first meanwhile (attempt 166: broken at 40 s among skeletons)
		Run spare = spareShield(p, skip);
		if (spare != null) return spare;
		// outside the overworld only a shield to put on, or its makings: in the nether the step saw the worn one in hand as
		// missing, set the order again (the route back to its first phase, the brew errand's clock afresh: phase 4 had 51 s)
		// and, once that shield broke, went home through the portal for iron (route-10 run 2, 9 Nov 2026)
		if (armour.contains("shield") && !skip.test("equip shield") && shieldToEquip(p))
			return new Run("equip shield", pieceMinutes("shield") * 60_000L, () -> night(new adris.altoclef.tasks.misc.EquipArmorTask(new adris.altoclef.util.ItemTarget("shield", 1))));
		// copper before the iron, a piece for every empty slot whose iron is not in the bag yet: iron came at an ore in three
		// to eight game minutes and the chestplate's eight timed out twice in one order, in its clothes all the while, and
		// the deaths of the kit were in the caves without armour (zombies, a witch, skeletons). copper is common and an ore
		// gives two to five; a set is ten points of armour where nothing is none, and the iron takes its place piece by piece
		// (the kit still asks for iron, ObtainKit's IRON_UP)
		// (23 Nov 2026) and out of the overworld no armour piece is made, only one in the bag put on: the iron helmet broke
		// during the trade, the kit asked a copper one, its raw copper sent the order home through a portal it could not
		// reach, and 20 minutes went to that walk and a portal build until the stall (box 1 heel-233-mc1 r1)
		boolean madeHere = p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
		for (String slot : new String[] { "chestplate", "leggings", "helmet", "boots" }) {
			if (!madeHere) break;
			if (!armour.contains("iron_" + slot) || !worn(p, slot).isEmpty() || ironFor(p, slot)) continue;
			if (ObtainSteps.count(p, "copper_" + slot) > 0 || skip.test("equip copper_" + slot)) continue;
			String piece = "copper_" + slot;
			return new Run("equip " + piece, (6 + 2 * ingots(slot)) * 60_000L, () -> night(new adris.altoclef.tasks.misc.EquipArmorTask(new adris.altoclef.util.ItemTarget(piece, 1))));
		}
		for (String piece : new String[] { "iron_chestplate", "iron_leggings", "iron_helmet", "iron_boots" })
			if (armour.contains(piece) && !skip.test("equip " + piece) && (madeHere || ObtainSteps.count(p, piece) > 0))
				return new Run("equip " + piece, pieceMinutes(piece) * 60_000L, () -> night(new adris.altoclef.tasks.misc.EquipArmorTask(new adris.altoclef.util.ItemTarget(piece, 1))));
		// the golden helmet for an order into the nether, worn in place of the iron one (as much armour, and the piglins
		// leave the buddy be): five ingots of gold, the time of five of iron
		// (and never given up while nothing golden is worn: after twenty-five game minutes for three raw gold the piece
		// counted as failed, the order went through the portal in iron, and the piglins shot it with six rods in the bag. the
		// order waits for its gold: slow beats a piglin pack)
		// (and one in the bag while nothing golden is worn goes on too: the kit counts it as the helmet, so the piece is not
		// missing, and the order went on in an iron helmet; a bill for the spare had taken the worn one off, attempt 167)
		// (steering 202: the golden boots in place of the iron ones, four ingots)
		// (steering 217 of 1 Dec 2026: the piece is goldPiece's, the golden helmet where one is had over boots of iron or
		// better, else the golden boots; put on when it is in the bag and not worn, also with golden boots worn: once the head
		// is golden, Stash.wearBest weighs those boots by their armour alone and puts the good ones back on)
		String piece = armour.contains(GOLD_PIECE) ? GOLD_PIECE : goldPiece(p);
		boolean goldInBag = kitDanger(p).ordinal() >= ObtainKit.Danger.NETHER.ordinal() && ObtainSteps.count(p, piece) > 0
			&& !piece.equals(AfkHelperClient.itemId(worn(p, piece.substring("golden_".length()))));
		if ((armour.contains(GOLD_PIECE) || goldInBag) && (!skip.test("equip " + piece) || !goldOn(p)) && !goldEquipCapped(p, now)) {
			if (now != Long.MIN_VALUE) goldEquipAsks.addLast(now);
			return new Run("equip " + piece, (10 + 3 * 4) * 60_000L, () -> night(new adris.altoclef.tasks.misc.EquipArmorTask(new adris.altoclef.util.ItemTarget(piece, 1))));
		}
		String what = "kit " + String.join(", ", names.stream().filter(n -> !armour.contains(n) && !armour.contains("iron_" + n)).toList());
		if (!rest.isEmpty() && !skip.test(what))
			return new Run(what, 20 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
				rest.toArray(adris.altoclef.util.ItemTarget[]::new))));
		// the brew's water bottles and redstone (ObtainKit), last and each a piece of its own with its own time: sand for the
		// glass or a dust that does not come holds none of the rest up, and the order goes without (the brew is a gain, no gate)
		if (bottles && !skip.test("kit water bottles"))
			return new Run("kit water bottles", 10 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("water_bottle", 3)));
		if (redstone && !skip.test("kit redstone"))
			return new Run("kit redstone", 8 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("redstone", 1)));
		return null;
	}

	// ---------- the route through the overworld (ObtainRoute) ----------

	/** The order's danger is known (Obtain.deepOrder): the route on for an order into the nether begun in the overworld. */
	static void routeBegin(net.minecraft.client.player.LocalPlayer p, ObtainKit.Danger danger) {
		ObtainRoute.begin(danger == ObtainKit.Danger.NETHER, routeBag(p), Alto::routeSay);
	}

	/** The route still walks: out of the overworld it is behind the buddy for the rest of the order. */
	private static boolean routeWalks(net.minecraft.client.player.LocalPlayer p) {
		if (!p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) ObtainRoute.out();
		return ObtainRoute.walking();
	}

	/** On the route, in the overworld, and not yet at that phase (the food rules). */
	private static boolean routeBefore(net.minecraft.client.player.LocalPlayer p, int phase) {
		return ObtainRoute.before(phase) && p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
	}

	/**
	 * A phase's line: in the autopilot's log, where the rig reads the nether's route lines too ("route: phase m2.1 armour";
	 * the nether's "route: phase N" never matches it), and as an event.
	 */
	private static void routeSay(int phase, String state) {
		String line = ObtainRoute.BEGUN.equals(state) ? ObtainRoute.line(phase) : ObtainRoute.shortLine(phase);
		if (present()) adris.altoclef.Debug.logInternal(line);
		// (25 Nov 2026) the spare shield's inputs as M2.2 is left: in heel-254/255 the piece was asked on one lane of 24 with
		// the makings in the bag, and its passed-over line never came (spareSkipSaidAt's overflow); this says which input held it
		if (present() && phase == ObtainRoute.M3_1 && ObtainRoute.BEGUN.equals(state)) {
			var p = net.minecraft.client.Minecraft.getInstance().player;
			if (p != null) adris.altoclef.Debug.logInternal("route: m2.2 left: spare shield switch " + adris.altoclef.util.helpers.Tuning.get("spare_shield_m2", 0)
				+ ", shields " + ObtainSteps.count(p, "shield") + " (off hand " + AfkHelperClient.itemId(p.getOffhandItem()) + "), iron ingots "
				+ ObtainSteps.count(p, "iron_ingot") + ", wood " + planks(p) + " planks, tables " + ObtainSteps.count(p, "crafting_table")
				+ ", tried " + ObtainRoute.triedCount("m2.2/spare shield") + "; cook switch " + adris.altoclef.util.helpers.Tuning.get("cook_raw_m2", 0)
				+ ", tried " + ObtainRoute.triedCount("m2.2/cook raw meat"));
		}
		// (the trade's gold the M3 kit asks: 0 with nether_gold, so the rig's m3.3 asks the helmets alone, steering 200)
		Exchange.emit("obtain", "action", "route phase", "phase", ObtainRoute.PHASES.get(phase), "word", ObtainRoute.WORDS.get(phase),
			"state", state, "trade_gold", netherGoldOn() ? 0 : ObtainRoute.GOLD);
	}

	/** The bag as the route reads it: carried with the off hand (every wear), and what is worn. */
	private static ObtainRoute.Bag routeBag(net.minecraft.client.player.LocalPlayer p) {
		return new ObtainRoute.Bag() {
			public int inv(String item) { return ObtainSteps.count(p, item); }

			public String wornIn(String slot) {
				var s = worn(p, slot);
				return s.isEmpty() ? "" : AfkHelperClient.itemId(s);
			}

			public int invEnding(String suffix) {
				int n = 0;
				var in = p.getInventory();
				for (int i = 0; i < 36; i++) { var s = in.getItem(i); if (!s.isEmpty() && AfkHelperClient.itemId(s).endsWith(suffix)) n += s.getCount(); }
				var o = p.getOffhandItem();
				if (!o.isEmpty() && AfkHelperClient.itemId(o).endsWith(suffix)) n += o.getCount();
				return n;
			}

			public int cheapPicks() { return Alto.cheapPicks(p); }

			public boolean bedNear() { return ObtainSafe.bedNear(p, 6); }

			public boolean deepUnder() { return ObtainSafe.deepUnder(p); }

			public boolean slimeNear() { return ObtainSafe.slimeNear(p, ObtainSafe.SLIME_SIGHT); }

			// (Tuning base_no_slime_dig, a fix of 1 Dec 2026, on) an order from a base asks no slime ball of the route: the blind
			// slime dig at y -17 is the bare playthrough's (dropped by steering 212); with no fire resistance at home the buddy goes
			// through the base's portal without it. A lean base (no cream, no slime) dug 20 minutes at y -17 in both of its smoke's runs
			public boolean noBallWanted() { return routeNeedsNoBall() || baseNoSlimeDig() && Obtain.fromBase(); }

			public boolean restMissing() { return !routeRest(p, new java.util.ArrayList<>()).isEmpty(); }

			public boolean spareShieldOn() { return present() && adris.altoclef.util.helpers.Tuning.get("spare_shield_m2", 0) > 0; }

			public boolean shieldMakings() { return spareMakings(p); }

			public boolean cookRawOn() { return present() && adris.altoclef.util.helpers.Tuning.get("cook_raw_m2", 0) > 0; }

			public int cookableMeat() {
				var mod = instance();
				// (a cook under way keeps the piece: its meat is in the furnace, not the bag)
				if (mod == null) return 0;
				if (adris.altoclef.tasks.resources.CookCarriedMeatTask.active()) return ObtainRoute.COOK_MIN;
				return adris.altoclef.tasks.resources.CookCarriedMeatTask.cookable(mod, furnaceAtHand(p));
			}

			public boolean kitAgain() { return kitAgainOn(); }

			public int netherSticks() { return netherSticksWanted(); }

			public int foodPoints() { return m34FoodPointsOn() ? foodScore(false) : -1; }

			public boolean portalStands() { return homePortalStands(); }

			public int obsidianInFrames() {
				if (!present() || adris.altoclef.util.helpers.Tuning.get("frame_obsidian_counts", 0) <= 0) return 0;
				var mod = instance();
				return mod == null ? 0 : adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask.obsidianOfOurFrames(mod);
			}

			public boolean goldClockFix() { return goldClockFixOn(); }

			public boolean rawGoldSmelt() { return present() && adris.altoclef.util.helpers.Tuning.get("gold_raw_smelt", 0) > 0; }

			public boolean netherGold() { return netherGoldOn(); }
		};
	}

	/** The autopilot's nether_gold switch (steering 200, on by default): the trade's gold dug in the nether; off without the autopilot. */
	static boolean netherGoldOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("nether_gold", 0) > 0;
	}

	/** The autopilot's m34_food_points switch (a fix of 20 Nov 2026, on by default); off without the autopilot. */
	static boolean m34FoodPointsOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("m34_food_points", 0) > 0;
	}

	/** The autopilot's m34_kit_again switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean kitAgainOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("m34_kit_again", 0) > 0;
	}

	/** The autopilot's nether_sticks (a fix of 21 Nov 2026, 16 by default: eight stone pickaxes); 0 without the autopilot. */
	static int netherSticksWanted() {
		return present() ? Math.max(0, (int) adris.altoclef.util.helpers.Tuning.get("nether_sticks", 0)) : 0;
	}

	/**
	 * The kit by the route's phases: the next piece of the phase under way, each the task the old kit has for it, and null
	 * only once the portal's phase has nothing left to ask, when the whole order builds the frame from the bag, lights it
	 * and goes through. A piece that did not come waits ten minutes while the phase's next piece goes on (kit_failed_skip),
	 * three tries in all (ObtainRoute); when every piece left in the phase waits, the one that failed first is asked again
	 * at once: a null between two pieces would start the whole order, which goes its own way from the bag it has. A spare
	 * shield while the one in hand is at its last uses comes first, as in the old kit. Long.MIN_VALUE for now: no piece waits.
	 */
	private static Run routeKit(net.minecraft.client.player.LocalPlayer p, long now, java.util.function.Predicate<String> skip) {
		Run spare = spareShield(p, skip);
		if (spare != null) return spare;
		Run again = shieldAgain(p, skip);
		if (again != null) return again;
		ObtainRoute.Bag bag = routeBag(p);
		ObtainRoute.Piece pc = ObtainRoute.next(bag, routeSkipOn() ? now : Long.MIN_VALUE, Alto::routeSay);
		// (gold_clock_fix, gold_keep_picks) M3.4 passes its gold over once the gold is over: said once
		String passed = ObtainRoute.goldPassedOver(bag);
		if (passed != null) {
			int gold = ObtainRoute.goldCount(bag);
			String key = ObtainRoute.PICKS_WORN.equals(passed) ? "gold_keep_picks" : "gold_clock_fix";
			goldSay(ObtainRoute.GOLD_KEY_34, "route: piece " + ObtainRoute.GOLD_KEY_34 + " passed over (" + passed + "): the portal goes on with "
				+ gold + " gold (" + key + ")", "gold passed over", gold, ObtainRoute.goldSpent());
		}
		return pc == null ? null : routePiece(p, bag, pc.name()).piece(pc.key());
	}

	/**
	 * (night_route_m34) The key of this run's piece when it waits for the morning at night (ObtainRoute.waitsForMorning: a
	 * piece of the portal's phase done on the surface), or null: another piece, or no piece of the route (a spare shield).
	 */
	static String nightPiece(Run r, net.minecraft.client.player.LocalPlayer p, boolean hurtAndNoFood) {
		if (r == null || r.piece == null) return null;
		ObtainRoute.Piece pc = ObtainRoute.piece(r.piece);
		return pc != null && ObtainRoute.waitsForMorning(pc, routeBag(p), hurtAndNoFood) ? r.piece : null;
	}

	/** The autopilot's night_route_m34 switch (test of 26 Nov 2026, on since 27 Nov 2026): the night's rules on the route's last stretch, Obtain. */
	static boolean nightRouteOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("night_route_m34", 0) > 0;
	}

	/** The autopilot's portal_walk_night switch (on since 21 Dec 2026): the last steps to the base's own portal do not wait for the morning, Obtain. */
	static boolean portalWalkNightOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("portal_walk_night", 0) > 0;
	}

	/** The task of a piece of the route. */
	private static Run routePiece(net.minecraft.client.player.LocalPlayer p, ObtainRoute.Bag bag, String name) {
		switch (name) {
			case "wood": {
				// a table and a wooden pickaxe when there are none, and sixteen logs while the wood is short: the bill crafts the
				// first two of its logs
				java.util.List<adris.altoclef.util.ItemTarget> bill = new java.util.ArrayList<>();
				if (ObtainSteps.count(p, "crafting_table") < 1) bill.add(new adris.altoclef.util.ItemTarget("crafting_table", 1));
				if (!ObtainRoute.met(ObtainRoute.M1_1, bag, false)) bill.add(new adris.altoclef.util.ItemTarget("wooden_pickaxe", 1));
				if (ObtainRoute.wood(bag) < ObtainRoute.WOOD) bill.add(new adris.altoclef.util.ItemTarget("log", 16));
				return new Run("kit wood", 10 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					bill.toArray(adris.altoclef.util.ItemTarget[]::new))));
			}
			case "stone pickaxes": {
				int stone = ObtainSteps.count(p, "stone_pickaxe") + Math.max(0, 3 - cheapPicks(p));
				return new Run("kit stone pickaxes", 8 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("stone_pickaxe", stone), new adris.altoclef.util.ItemTarget("crafting_table", 1),
					new adris.altoclef.util.ItemTarget("stick", 12))));
			}
			case "stone sword":
				return new Run("kit a stone sword", 5 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("stone_sword", 1))));
			case "furnace":
				return new Run("kit a furnace", 5 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("furnace", 1))));
			case "food":
				// eight steaks' worth: the phase is met with eight food in the bag; (m34_food_points) in the portal phase what a food
				// run before the nether gathers (foodUnits: NETHER_FOOD)
				if (m34FoodPointsOn() && ObtainRoute.phase() == ObtainRoute.M3_4) return food(foodUnits(p));
				return food(64);
			case "bed":
				// (asked with no sheep about too: the route's bed is the first night's, wherever the sheep are)
				return new Run("kit a bed", 8 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("bed", 1)));
			case "sand":
				return new Run("kit sand", 5 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("sand", 3)));
			case "shield":
				return new Run("equip shield", pieceMinutes("shield") * 60_000L, () -> night(new adris.altoclef.tasks.misc.EquipArmorTask(
					new adris.altoclef.util.ItemTarget("shield", 1))));
			// (spare_shield_m2) the second shield, only asked with its makings in the bag (spareMakings): a craft, no trip. The bill
			// counts the bag, not the off hand: asked for two it made two more (three shields, kook-rook5 r1, 25 Nov 2026), so one
			case "spare shield":
				return new Run("kit the spare shield (m2.2)", 3 * 60_000L, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("shield", 1))));
			// (cook_raw_m2) the raw meat carried, cooked in the bag's furnace as far as its fuel goes, no trip: 12 s an item and a
			// minute to put the furnace down and take it up, at most five minutes, one try
			case "cook raw meat": {
				var mod = instance();
				int n = mod == null ? 0 : adris.altoclef.tasks.resources.CookCarriedMeatTask.cookable(mod, furnaceAtHand(p));
				// (named "kit ..." as every piece of the kit: under another name the step machine took it for no kit piece and put a
				// fresh copy of it in its place every five seconds, which stopped the cook with the meat in the furnace, kook-rook5 r1)
				return new Run("kit the raw meat cooked (m2.2)", Math.min(5 * 60_000L, 60_000L + 12_000L * n),
					() -> night(new adris.altoclef.tasks.resources.CookCarriedMeatTask()));
			}
			case "copper_chestplate", "copper_leggings", "copper_boots":
				return new Run("equip " + name, (6 + 2 * ingots(name.substring("copper_".length()))) * 60_000L,
					() -> night(new adris.altoclef.tasks.misc.EquipArmorTask(new adris.altoclef.util.ItemTarget(name, 1))));
			// (iron_helmet since steering 202: M2's armour has the helmet, the golden boots replace the iron ones later)
			case "iron_chestplate", "iron_leggings", "iron_boots", "iron_helmet":
				return new Run("equip " + name, pieceMinutes(name) * 60_000L,
					() -> night(new adris.altoclef.tasks.misc.EquipArmorTask(new adris.altoclef.util.ItemTarget(name, 1))));
			case "water bucket":
				return new Run("kit water bucket", 15 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("water_bucket", 1)));
			case "iron pickaxes": {
				// to two of iron or better: three ingots each
				int up = ObtainSteps.count(p, "iron_pickaxe") + ObtainSteps.count(p, "diamond_pickaxe") + ObtainSteps.count(p, "netherite_pickaxe");
				int more = Math.max(1, 2 - up), iron = ObtainSteps.count(p, "iron_pickaxe") + more;
				return new Run("kit iron pickaxes", (10 + 3 * 3 * more) * 60_000L, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("iron_pickaxe", iron))));
			}
			case "iron sword":
				return new Run("kit iron sword", (10 + 3 * 2) * 60_000L, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("iron_sword", 1))));
			case "diamonds": {
				// the pickaxe and the sword still missing, in one bill: one trip down to the diamonds' depth
				java.util.List<adris.altoclef.util.ItemTarget> bill = new java.util.ArrayList<>();
				java.util.List<String> names = new java.util.ArrayList<>();
				if (ObtainSteps.count(p, "diamond_pickaxe") + ObtainSteps.count(p, "netherite_pickaxe") < 1) {
					bill.add(new adris.altoclef.util.ItemTarget("diamond_pickaxe", 1));
					names.add("diamond pickaxe");
				}
				if (ObtainSteps.count(p, "diamond_sword") + ObtainSteps.count(p, "netherite_sword") < 1) {
					bill.add(new adris.altoclef.util.ItemTarget("diamond_sword", 1));
					names.add("diamond sword");
				}
				return new Run("kit " + String.join(", ", names), 30 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					bill.toArray(adris.altoclef.util.ItemTarget[]::new))));
			}
			case "redstone":
				return new Run("kit redstone", 8 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("redstone", 1)));
			case "obsidian":
				return new Run("kit obsidian", 30 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("obsidian", 10)));
			case "gold": {
				// the trade's gold and the two helmets' ten, so that making the helmets leaves the trade's
				int need = ObtainRoute.goldNeed(bag);
				return new Run("kit gold", 40 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("gold_ingot", need)));
			}
			case "raw gold": {
				// (gold_raw_smelt) the bag's raw gold into ingots, nothing mined: the ingots there are and the raw, up to the need
				int to = Math.min(ObtainRoute.goldNeed(bag), ObtainSteps.count(p, "gold_ingot") + ObtainSteps.count(p, "raw_gold"));
				return new Run("kit smelt raw gold", 10 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("gold_ingot", to)));
			}
			// (steering 202 of 19 Nov 2026: golden boots in place of the iron ones, no spare; since steering 217 the golden helmet
			// in place of the iron or diamond one where one is had over boots of iron or better, ObtainRoute.goldPieceOf)
			case "golden boots":
			case "golden boots again": {
				String piece = ObtainRoute.goldPieceOf(bag);
				return new Run("equip " + piece, (10 + 3 * 4) * 60_000L, () -> night(new adris.altoclef.tasks.misc.EquipArmorTask(
					new adris.altoclef.util.ItemTarget(piece, 1))));
			}
			case "slime ball":
				// (the fetch as an order of one slime ball does it; bal on 9-10 Nov: 14 of 20, a median 9 game minutes)
				return new Run("kit a slime ball", 40 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("slime_ball", 1)));
			case "flint and steel":
				return new Run("kit flint and steel", 10 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("flint_and_steel", 1))));
			case "rest": {
				java.util.List<String> names = new java.util.ArrayList<>();
				java.util.List<adris.altoclef.util.ItemTarget> rest = routeRest(p, names);
				return new Run("kit " + String.join(", ", names), 20 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					rest.toArray(adris.altoclef.util.ItemTarget[]::new))));
			}
			case "water bottles":
				return new Run("kit water bottles", 10 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("water_bottle", 3)));
			case "sticks": {
				// (nether_sticks) the sticks the nether's stone pickaxes take, from the bag's wood or a log fetched for it
				int to = netherSticksWanted();
				return new Run("kit sticks", 8 * 60_000, () -> night(adris.altoclef.TaskCatalogue.getItemTask("stick", to)));
			}
			case "crafting table":
			case "crafting table last":
				// (m34_kit_again) the bottles' table and the nether's crafts: a table and four planks more. (nether_gold: once more,
				// last before the portal, for the nuggets' fold in the nether)
				return new Run("kit a crafting table", 8 * 60_000, () -> night(new adris.altoclef.tasks.squashed.GatherBillTask(
					new adris.altoclef.util.ItemTarget("crafting_table", 1), new adris.altoclef.util.ItemTarget("planks", 4))));
			default:
				throw new IllegalStateException("no task for the route's piece " + name);
		}
	}

	/**
	 * The rest of the nether's kit as the old kit bills it (a good sword, torches, blocks, the diamond sword with its two
	 * diamonds in the bag), less what the route asks as pieces of their own: flint and steel and the golden piece.
	 */
	private static java.util.List<adris.altoclef.util.ItemTarget> routeRest(net.minecraft.client.player.LocalPlayer p, java.util.List<String> names) {
		java.util.List<adris.altoclef.util.ItemTarget> rest = new java.util.ArrayList<>();
		int blocks = 0;
		for (ObtainKit.Need n : ObtainKit.missingAll(kitDanger(p), new Obtain.GameHave(p))) {
			switch (n.name()) {
				case "good sword" -> { rest.add(new adris.altoclef.util.ItemTarget("iron_sword", 1)); names.add("iron sword"); }
				case "torches" -> { rest.add(new adris.altoclef.util.ItemTarget("torch", 16)); names.add("torches"); }
				case "blocks" -> blocks = Math.max(blocks, 16);
				case "more blocks" -> blocks = Math.max(blocks, 48);
				case "nether sword" -> { if (ObtainSteps.count(p, "diamond") >= 2) { rest.add(new adris.altoclef.util.ItemTarget("diamond_sword", 1)); names.add("diamond sword"); } }
				default -> { }
			}
		}
		if (blocks > 0) { rest.add(new adris.altoclef.util.ItemTarget("cobblestone", blocks)); names.add("blocks"); }
		return rest;
	}

	/** A piece of golden armour worn: the piglins leave the buddy be. */
	static boolean goldOn(net.minecraft.client.player.LocalPlayer p) {
		for (var slot : new net.minecraft.world.entity.EquipmentSlot[] { net.minecraft.world.entity.EquipmentSlot.HEAD,
				net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET }) {
			String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(p.getItemBySlot(slot).getItem()).getPath();
			if (id.startsWith("golden_")) return true;
		}
		return false;
	}

	/**
	 * (the autopilot's totem_hand, on since 21 Dec 2026) a totem of undying comes along on a nether order and is held in the main hand while a run goes wrong, so
	 * during an order the buddy leaves the off hand to the shield (Stash.totem).
	 */
	static boolean totemHandOn() { return present() && adris.altoclef.util.helpers.Tuning.get("totem_hand", 0) > 0; }

	// the stone and copper pickaxes in the bag that are not worn past Soprano's line
	/** The autopilot's base_no_slime_dig switch (a fix of 1 Dec 2026, on); off without the autopilot. */
	static boolean baseNoSlimeDig() { return present() && adris.altoclef.util.helpers.Tuning.get("base_no_slime_dig", 0) > 0; }

	/** (Tuning base_pick_digs) an iron, diamond or netherite pickaxe in the bag digs the rock: no stone ones made for it. */
	static boolean goodPickDigs(net.minecraft.client.player.LocalPlayer p) {
		if (adris.altoclef.util.helpers.Tuning.get("base_pick_digs", 0) <= 0) return false;
		return ObtainSteps.count(p, "iron_pickaxe") + ObtainSteps.count(p, "diamond_pickaxe") + ObtainSteps.count(p, "netherite_pickaxe") > 0;
	}

	private static int cheapPicks(net.minecraft.client.player.LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			var st = p.getInventory().getItem(i);
			if ((st.is(net.minecraft.world.item.Items.STONE_PICKAXE) || st.is(net.minecraft.world.item.Items.COPPER_PICKAXE))
					&& !adris.altoclef.util.helpers.ToolWear.wornOut(st.getDamageValue(), st.getMaxDamage())) n++;
		}
		return n;
	}

	// a sword better than a wooden one in the bag
	private static boolean blade(net.minecraft.client.player.LocalPlayer p) {
		for (String id : new String[] { "stone_sword", "copper_sword", "iron_sword", "diamond_sword", "netherite_sword" })
			if (ObtainSteps.count(p, id) > 0) return true;
		return false;
	}

	// planks in the bag, a log counted as the four it makes
	private static int planks(net.minecraft.client.player.LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			var st = p.getInventory().getItem(i);
			if (st.isEmpty()) continue;
			String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
			if (id.endsWith("_planks")) n += st.getCount();
			else if (id.endsWith("_log") || id.endsWith("_stem")) n += 4 * st.getCount();
		}
		return n;
	}

	/**
	 * Game minutes a piece of the kit may take: ten and three for each ingot it needs. Fifteen for every piece ran out on
	 * the chestplate's eight ingots twice in a row, with its trips up to the furnace at the surface.
	 */
	private static int pieceMinutes(String piece) {
		return 10 + 3 * (piece.startsWith("iron_") ? ingots(piece.substring(5)) : 1);
	}

	private static int ingots(String slot) {
		return switch (slot) { case "chestplate" -> 8; case "leggings" -> 7; case "helmet" -> 5; case "boots" -> 4; default -> 1; };
	}

	// what is worn in that armour slot
	private static net.minecraft.world.item.ItemStack worn(net.minecraft.client.player.LocalPlayer p, String slot) {
		var es = switch (slot) {
			case "chestplate" -> net.minecraft.world.entity.EquipmentSlot.CHEST;
			case "leggings" -> net.minecraft.world.entity.EquipmentSlot.LEGS;
			case "helmet" -> net.minecraft.world.entity.EquipmentSlot.HEAD;
			default -> net.minecraft.world.entity.EquipmentSlot.FEET;
		};
		return p.getItemBySlot(es);
	}

	// the bag holds the iron for that piece already, ingots and raw iron counted together
	private static boolean ironFor(net.minecraft.client.player.LocalPlayer p, String slot) {
		return ObtainSteps.count(p, "iron_ingot") + ObtainSteps.count(p, "raw_iron") >= ingots(slot)
				|| ObtainSteps.count(p, "iron_" + slot) > 0;
	}

	/**
	 * A side step of the order with Soprano's night round it, as the whole order has: the evening's wool and bed, and the
	 * night asleep. Food and the kit had none, so at night it hunted on the surface in its clothes among zombies with
	 * spears and skeletons, and was shot dead.
	 */
	private static Object night(Object t) {
		return new adris.altoclef.tasks.misc.SleepThroughNightsTask((adris.altoclef.tasksystem.Task) t, ObtainSafe::sopranoSleeps);
	}

	private static long hungrySince = -1;

	/**
	 * Soprano lets it starve: hunger at 6 or under for ten game seconds with food in the bag. Its food chain went without
	 * a bite at hunger 0 with seven cooked beef in the bag for ten minutes; the buddy's own bite then. Why its chain would
	 * not eat is in the order's status (eatblock).
	 */
	static boolean starving(net.minecraft.client.player.LocalPlayer p) {
		// (on the orders' clock, OrderClock: the world's game time jumps at a change of dimension, and the ten seconds read
		// as over at once on the other side)
		long t = OrderClock.ticks(p.level());
		if (p.getFoodData().getFoodLevel() > 6 || foodScore() <= 0) { hungrySince = -1; return false; }
		if (hungrySince < 0) hungrySince = t;
		return t - hungrySince > 200;
	}

	/** (meal_hand_hold) the autopilot's food chain in a meal: from its first press of the bite to the last swallow. */
	static boolean eatingNow() {
		var mod = instance();
		if (mod == null || mod.getPlayer() == null) return false;
		try {
			return mod.getFoodChain().isTryingToEat();
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** What keeps Soprano's food chain from eating now, for the order's status; empty when nothing does. */
	static String eatBlock() {
		var mod = instance();
		if (mod == null || mod.getPlayer() == null) return "";
		StringBuilder b = new StringBuilder();
		try {
			if (!mod.getMLGBucketChain().doneMLG()) b.append("fall clutch ");
			if (mod.getMLGBucketChain().isFallingOhNo(mod)) b.append("falling ");
			if (mod.getMobDefenseChain().creeperBoxedIn()) b.append("creeper ");
			if (mod.getMobDefenseChain().projectileDodging(mod)) b.append("arrows ");
			if (!mod.getMobDefenseChain().getCombatStance(mod).mayEat()) b.append("stance ").append(mod.getMobDefenseChain().getCombatStance(mod)).append(' ');
			if (mod.getFoodChain().needsToEat()) b.append("wants to eat ");
		} catch (RuntimeException e) {
			b.append("? ").append(e.getClass().getSimpleName());
		}
		return b.toString().trim();
	}

	/**
	 * Food points in the bag that Soprano eats to heal: rotten flesh, raw chicken, spider eyes and the like are left out.
	 * With them counted it went on at 4 hp and hunger 7 with "36 points" of rotten flesh in the bag, which Soprano only
	 * eats when starving, and a creeper finished it.
	 */
	static int foodScore() { return foodScore(false); }

	/**
	 * With cooking: raw chicken counts as what it is once cooked, for whether to gather food at all. Soprano gathers raw
	 * chicken and cooks it, and counted as nothing it was sent to gather food every morning for four days.
	 */
	static int foodScore(boolean cooking) {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		if (p == null) return 0;
		int result = 0;
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			var st = inv.getItem(i);
			if (st.isEmpty()) continue;
			String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
			if (cooking && id.equals("chicken")) { result += 6 * st.getCount(); continue; }
			var food = st.get(net.minecraft.core.component.DataComponents.FOOD);
			if (food == null || NOT_HEALING.contains(id)) continue;
			result += food.nutrition() * st.getCount();
		}
		return result;
	}

	private static final java.util.Set<String> NOT_HEALING = java.util.Set.of("rotten_flesh", "chicken", "spider_eye",
		"poisonous_potato", "pufferfish", "chorus_fruit", "suspicious_stew");


	/**
	 * Food first, before the order goes on: below 12 points anywhere, below 24 under the open sky. A task of its own,
	 * which AltoClef's mob defense may cut into; as a stock of its food chain (altoMinimumFoodAllowed) it was a chain over
	 * the fight's flight and gathered hay with a crowd round it at 4 hp, and died.
	 */
	static boolean wantsFood(net.minecraft.client.player.LocalPlayer p) {
		if (!on()) return false;
		int score = foodScore(true);
		// and hurt or hungry with too little to eat now (raw chicken is food once a food step cooks it, nobody else does)
		boolean hungryNow = foodScore(false) < 12 && (p.getHealth() < 14 || p.getFoodData().getFoodLevel() < 14);
		// on the route (ObtainRoute) before its surface phase only when hungry now: the food is a piece of that phase, after
		// the wood and the stone
		if (routeBefore(p, ObtainRoute.M1_3)) return hungryNow;
		// (48 under the sky for an order into the nether, while still in the overworld: food in the nether is a hoglin in a
		// crimson forest, and a food search there among them and the piglins killed it)
		// (72 when it gathered to 96 for the nether: under 48 it went in with some fifty and ate it in a fortress; three
		// quarters of NETHER_FOOD since, the rule for every stock of the kit)
		// (on the route the deep's stock until its portal phase, where the food for the nether is topped up)
		boolean nether = kitDanger(p).ordinal() >= ObtainKit.Danger.NETHER.ordinal() && !routeBefore(p, ObtainRoute.M3_4);
		int sky = nether ? NETHER_FOOD * 3 / 4 : 24;
		// (and at the way in, wherever the frame goes up: one in a mineshaft at y 7 never saw the sky, the buddy went into the
		// nether with 19 points, turned home for food at once under blaze fire, and died to zombies in a village at night,
		// attempt 180)
		boolean open = p.level().canSeeSky(p.blockPosition().above()) || nether && atNetherPortal();
		// (on the route's deep stretch, by day: under DEEP_FOOD_FLOOR the food comes from the surface (deepFood) while some is
		// left; at 12 in the deep the food run hunted through caves at low health, and both deaths of gold smoke 2 followed)
		// (food_climb_stuck: not while a climb that got no higher was given up lately; hunger and an empty bag still send it up)
		if (routeDeep(p) && !open && score < deepFoodFloor() && !Obtain.dark(p) && !climbGivenUp(p)) return true;
		// (food_top_deep, off: test voorraad) one food run by day before the obsidian when the bag is under ObtainRoute.FOOD_TOP,
		// so that no trip up for food breaks the phase (ObtainRoute.topUpDue)
		if (foodTopOn() && ObtainRoute.topUpDue(score, p.getInventory().countItem(net.minecraft.world.item.Items.OBSIDIAN))
				&& !Obtain.dark(p) && !climbGivenUp(p)) {
			if (!ObtainRoute.topUpSaid) {
				ObtainRoute.topUpSaid = true;
				// (on the orders' clock, as the whole order's now that topUpRunOver compares it with)
				ObtainRoute.topUpAt = OrderClock.ms(p.level());
				Exchange.emit("obtain", "action", "food top-up before the obsidian", "food", score, "phase", ObtainRoute.phase(), "y", p.getBlockY());
			}
			return true;
		}
		return score < 12 || score < sky && open || hungryNow;
	}

	/** The autopilot's food_top_deep switch (off: test voorraad of 27 Nov 2026): a food run before the obsidian, ObtainRoute.topUpDue. */
	static boolean foodTopOn() {
		return present() && adris.altoclef.util.helpers.Tuning.get("food_top_deep", 0) > 0;
	}

	/** (food_climb_stuck) a climb for food was given up lately, by the autopilot's clock; never without the autopilot. */
	static boolean climbGivenUp(net.minecraft.client.player.LocalPlayer p) {
		return present() && adris.altoclef.tasks.resources.SurfaceFoodTask.climbGivenUp(p.level().getGameTime());
	}

	/** The bag's food points under which the route's deep stretch goes up for food by day: five steaks. */
	static final int DEEP_FOOD_FLOOR = 40;

	/** The same in M3.2 with deep_food_late: two steaks. */
	static final int DEEP_FOOD_LATE = 16;

	/**
	 * The deep stretch's daytime floor for a food trip to the surface: DEEP_FOOD_LATE in M3.2 with the autopilot's
	 * deep_food_late (on since 19 Nov 2026, test obsidiaan), else DEEP_FOOD_FLOOR. A trip in the middle of the obsidian took 10 to 17 game minutes,
	 * nearly always into the night, and the cast was built again where the trip ended, at the surface or halfway up: 17 of 28
	 * logged M3.2 losses of whole runs had one. Hungry now and under 12 points still send the buddy up.
	 */
	static int deepFoodFloor() {
		return ObtainSafe.deepFoodFloor(deepFoodLate(), ObtainRoute.phase());
	}

	/** The autopilot's deep_food_late switch (on since 19 Nov 2026); off without the autopilot. */
	static boolean deepFoodLate() {
		return present() && adris.altoclef.util.helpers.Tuning.get("deep_food_late", 0) > 0;
	}

	/** The route's deep stretch in the overworld: from the diamonds (M3.1) to the slime ball (M3.3b), before the portal's phase. */
	static boolean routeDeep(net.minecraft.client.player.LocalPlayer p) {
		return ObtainRoute.walking() && ObtainRoute.phase() >= ObtainRoute.M3_1 && ObtainRoute.phase() < ObtainRoute.M3_4
			&& p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
	}

	/**
	 * (Tuning food_home_surface, a fix of 22 Nov 2026, on) Back in the overworld from the route's nether: the trip home for
	 * food. The portal often stands in a cave, and the food run there searched where it stood: in a dead-end tunnel at y 43,
	 * 716 searches that got no further than 0 blocks in 35 minutes, the run stalled (heel-217 on box 2, look 232).
	 */
	static boolean routeHome(net.minecraft.client.player.LocalPlayer p) {
		return ObtainRoute.on() && !ObtainRoute.walking() && p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
			&& adris.altoclef.util.helpers.Tuning.get("food_home_surface", 1) > 0;
	}

	/**
	 * The food run a food step starts: from the surface when it begins under the ground on the route's deep stretch or on a
	 * trip home from its nether (SurfaceFoodTask: up a staircase first, then the hunt under the sky), else where it stands.
	 * Twenty game minutes for the climb and the hunt, thirty with food_one_trip and for a trip home's NETHER_FOOD.
	 */
	static Run foodRun(net.minecraft.client.player.LocalPlayer p, double units) {
		// (thirty game minutes for food_one_trip's twice as much, and for the trip home's 160 points: fifteen were asked
		// for them where the hunt began under the sky)
		if (routeHome(p) && !p.level().canSeeSky(p.blockPosition().above()))
			return new Run("collect food from the surface, " + Math.round(units) + " points", 30 * 60_000L,
				() -> night(new adris.altoclef.tasks.resources.SurfaceFoodTask(units)));
		if (routeDeep(p) && !p.level().canSeeSky(p.blockPosition().above()))
			return new Run("collect food from the surface, " + Math.round(units) + " points", (oneTrip() ? 30 : 20) * 60_000L,
				() -> night(new adris.altoclef.tasks.resources.SurfaceFoodTask(units)));
		// (and begun under the sky on the deep stretch, twenty-five instead of fifteen for food_one_trip's twice as much)
		if (routeDeep(p) && oneTrip())
			return new Run("collect food, " + Math.round(units) + " points", 25 * 60_000L,
				() -> night(new adris.altoclef.tasks.resources.CollectFoodTask(units)));
		return food(units);
	}

	/** Soprano's order is at its way into the nether: a frame from the bag, a cast, or the walk into a portal. */
	static boolean atNetherPortal() {
		if (!up) return false;
		var mod = instance();
		if (mod == null || mod.getUserTaskChain() == null) return false;
		var t = mod.getUserTaskChain().getCurrentTask();
		return t != null && t.thisOrChildSatisfies(x -> x instanceof adris.altoclef.tasks.movement.DefaultGoToDimensionTask
			|| x instanceof adris.altoclef.tasks.movement.EnterNetherPortalTask);
	}

	/** A step of the order done by a task of AltoClef's: it runs while the buddy's chain lets it, and ends with the task. */
	static final class Run extends ObtainSteps.Exec {
		private final String what;
		private final long limit;
		private final java.util.function.Supplier<Object> make;
		private long startedAt = -1;
		/** Since when the step waits for AltoClef to come up; -1 while it does not. */
		private long waitFrom = -1;
		/** The gate's shuts when the task began: one since then cancelled it. */
		private int shutsAtStart;
		private static final long WAIT_UP = 120_000;

		/** The route's piece this step is (ObtainRoute's key), or null: its end counts one of the piece's tries. */
		private String piece;
		/** The autopilot's branch mine give-ups when the task began (mine_water_roof): a new one fails a piece of the kit. */
		private int gaveUpsAtStart;
		/** (gold_keep_picks) the gold mine's ends for worn pickaxes when the task began: a new one ends a gold try. */
		private int picksWornAtStart;
		/** (gold_runs_on) the most gold the bag held in this try, when it last rose, the run on past the time said, the try's time banked. */
		private int goldMax = -1;
		private long goldRiseAt;
		private boolean goldOnSaid, goldBanked;
		/** (gold_clock_fix) the gold at the try's first look, whether it ended for no rise, the order its clock is of. */
		private int goldFirst = -1;
		private boolean goldNoRise;
		private int goldOrder;
		/** The clock of the last tick (game ms): a try stopped from outside banks up to it. */
		private long lastNow = Long.MIN_VALUE;
		/** (slime_clock_fix) this try's time went into the slime search's sum; the order the try began in. */
		private boolean slimeBanked;
		private int slimeOrder;

		Run(String what, long limit, java.util.function.Supplier<Object> make) { this.what = what; this.limit = limit; this.make = make; }

		Run piece(String key) { piece = key; return this; }

		/** The route's piece this step is (ObtainRoute's key), or null. */
		String routePiece() { return piece; }

		boolean food() { return what.startsWith("collect food"); }

		boolean home() { return what.equals("home for food"); }

		boolean boat() { return what.equals("get 1 boat"); }

		/** The stocking pass of an order from a stocked base (Alto.pack). */
		boolean pack() { return what.equals(PACK); }

		/** (the costly things) The leave at home before the pass (Alto.leave). */
		boolean leave() { return what.equals(LEAVE); }

		/** The walk home to the base with the goods (Alto.baseHome). */
		boolean baseHome() { return what.equals(BASE_HOME); }

		/** The brew at home of an order from a stocked base (Alto.brewHome). */
		boolean brewHome() { return what.equals(BREW_HOME); }

		/** The portal at home of an order from a stocked base (Alto.basePortal). */
		boolean basePortal() { return what.equals(BASE_PORTAL); }

		/** The store at home of an order from a stocked base (Alto.store). */
		boolean store() { return what.equals(STORE_HOME); }

		/** What the order did not use, back into the base's chests (Alto.giveBack). */
		boolean giveBack() { return what.equals(GIVE_BACK); }

		/** A turn home for gold at the base: the walk to its bed (goldWalk) or the take from its chests (packGold). */
		boolean goldWalk() { return what.equals(GOLD_WALK); }

		boolean goldHome() { return what.equals(GOLD_HOME); }

		/** (fly_second_line) The second line's rockets from the base's chests (packRockets) or its wait by the bed (secondWait). */
		boolean secondRockets() { return what.equals(SECOND_ROCKETS); }

		boolean secondWait() { return what.equals(SECOND_WAIT); }

		boolean secondWalk() { return what.equals(SECOND_WALK); }

		boolean kit() { return what.startsWith("equip ") || what.startsWith("kit "); }

		boolean slimeSearch() { return what.equals("kit a slime ball"); }

		/** The slime phase's search or a slime on the way (slime_on_way): never cut in on by another slime. */
		boolean slimeRun() { return slimeSearch() || what.equals(SLIME_ON_WAY); }

		@Override
		ObtainSteps.Result tick(net.minecraft.client.Minecraft mc, net.minecraft.client.player.LocalPlayer p, long now) {
			lastNow = now;
			ObtainSteps.Result r = run(mc, p, now);
			// a piece of the route counts a try when its task ends by itself, done or not: one the order stops (for food, the
			// night's hole) is asked again without one
			if (piece != null && (r == ObtainSteps.Result.DONE || r == ObtainSteps.Result.FAIL)) ObtainRoute.tried(piece);
			if (r == ObtainSteps.Result.DONE || r == ObtainSteps.Result.FAIL) {
				goldTryOff();
				// (gold_clock_fix) how the try ended tells M3.4 whether the gold still rose
				if (goldPiece() && goldClockFixOn() && startedAt >= 0) ObtainRoute.goldTryEnded(goldNoRise, goldFirst >= 0 && goldMax > goldFirst);
				bankGold(now);
			}
			return r;
		}

		/** (gold_keep_picks) a gold piece's try, M3.3's or M3.4's: its gold mine ends it for worn pickaxes. */
		private boolean goldTry() { return ObtainRoute.goldPiece(piece, true); }

		/** (gold_keep_picks) tells the autopilot's gold mine, a few seconds ahead, that a gold try of the route runs. */
		private void goldTryOn() {
			if (goldTry()) adris.altoclef.tasks.movement.BranchMineTask.goldTryUntil = System.currentTimeMillis() + 5000;
		}

		private void goldTryOff() {
			if (goldTry()) adris.altoclef.tasks.movement.BranchMineTask.goldTryUntil = 0;
		}

		/** The piece is on the gold clock: M3.3's gold, and with gold_clock_fix M3.4's. */
		private boolean goldPiece() { return ObtainRoute.goldPiece(piece, goldClockFixOn()); }

		/** The gold piece's try, under gold_runs_on. */
		private boolean gold() { return goldPiece() && goldRunsOn(); }

		/** (gold_runs_on) this try's time into the pieces' sum, once. */
		private void bankGold(long now) {
			if (goldBanked || startedAt < 0 || !goldPiece()) return;
			goldBanked = true;
			if (now > startedAt) ObtainRoute.goldBank(now - startedAt);
		}

		/**
		 * (gold_clock_fix) a gold try stopped from outside (food, the night's hole, a piece that gives way) banks its time up to
		 * its last tick, on the game clock its start was taken on, and only into the order it began in. Without the fix stop()
		 * banked up to the wall clock (System.currentTimeMillis, about 1.8e12 ms) against a start in game ms (game time x 50,
		 * some 1e7): the first stop put decades into the six hours, and the next try ended at its first tick "6 game hours
		 * over all its tries", a median 52 minutes into M3.3 (53 such lines, 14 to 16 Nov 2026).
		 */
		private void bankStopped() {
			if (!goldClockFixOn()) {
				bankGold(System.currentTimeMillis());
				return;
			}
			if (goldBanked || startedAt < 0 || !goldPiece() || lastNow < startedAt) return;
			if (goldOrder != ObtainRoute.goldOrder()) {
				goldBanked = true;
				return;
			}
			bankGold(lastNow);
			int gold = Math.max(goldMax, 0);
			goldSay(piece, "route: piece " + piece + " stopped after " + (lastNow - startedAt) / 60_000 + " minutes, its game time banked: "
				+ ObtainRoute.goldSpent() / 60_000 + " of " + ObtainRoute.GOLD_ALL / 60_000 + " minutes spent (gold_clock_fix)", "gold banked", gold,
				lastNow - startedAt);
		}

		/**
		 * (gold_runs_on) the gold piece's clock, in place of the try's plain limit: null while it goes on, else why it ends. A line
		 * when the try runs on past its time, and when it ends for no rise or for the six hours.
		 */
		private String goldEnd(net.minecraft.client.player.LocalPlayer p, long now) {
			int gold = ObtainRoute.goldCount(routeBag(p));
			if (goldFirst < 0) goldFirst = gold;
			if (gold > goldMax) {
				goldMax = gold;
				goldRiseAt = now;
			}
			long ran = now - startedAt;
			switch (ObtainRoute.goldClock(ran, now - goldRiseAt, ObtainRoute.goldSpent(), limit)) {
				case EXTENDED -> {
					if (!goldOnSaid) {
						goldOnSaid = true;
						goldSay(piece, "route: piece " + piece + " runs on past its " + limit / 60_000 + " minutes, the gold rose "
							+ (now - goldRiseAt) / 60_000 + " minutes ago (" + gold + " in the bag) (gold_runs_on)", "gold runs on", gold, ran);
					}
					return null;
				}
				case NO_RISE -> {
					goldNoRise = true;
					goldSay(piece, "route: piece " + piece + " ends after " + ran / 60_000 + " minutes, no rise in the gold in "
						+ ObtainRoute.GOLD_NO_RISE / 60_000 + " minutes (" + gold + " in the bag) (gold_runs_on)", "gold no rise", gold, ran);
					return "no rise in the gold for " + ObtainRoute.GOLD_NO_RISE / 60_000 + " minutes after " + ran / 60_000 + " minutes";
				}
				case ALL_TIME -> {
					ObtainRoute.lastTry(piece);
					goldSay(piece, "route: piece " + piece + " ends, " + ObtainRoute.GOLD_ALL / 3_600_000 + " game hours over all its tries ("
						+ gold + " in the bag) (gold_runs_on)", "gold all time", gold, ran);
					return "the gold's " + ObtainRoute.GOLD_ALL / 3_600_000 + " game hours over all its tries";
				}
				default -> {
					return null;
				}
			}
		}

		private ObtainSteps.Result run(net.minecraft.client.Minecraft mc, net.minecraft.client.player.LocalPlayer p, long now) {
			// the gate shut since the task began (the mod off, another server, the panel's hands): it was cancelled then, and
			// begins again now, not taken for done
			if (startedAt >= 0 && shutsAtStart != shuts) {
				startedAt = -1;
				waitFrom = -1;
				Exchange.emit("alto", "action", "task again", "task", what, "why", "the autopilot was held");
			}
			if (startedAt < 0) {
				// AltoClef up first (instance()): till then the step stands, with one event to say it waits. Two game minutes
				// without it is AltoClef off for the session, and the step fails with that
				var mod = instance();
				if (mod == null) {
					if (waitFrom < 0) Exchange.emit("alto", "action", "waits", "task", what, "why", "AltoClef is not up yet");
					if (waitFrom < 0 || now < waitFrom) waitFrom = now;
					if (now - waitFrom > WAIT_UP) { giveUp("AltoClef did not come up in two minutes"); return fail("AltoClef did not come up in two minutes"); }
					Follow.stand();
					return ObtainSteps.Result.WAIT;
				}
				startedAt = now;
				shutsAtStart = shuts;
				goldOrder = ObtainRoute.goldOrder();
				slimeOrder = ObtainRoute.goldOrder();
				gaveUpsAtStart = adris.altoclef.tasks.movement.BranchMineTask.gaveUps;
				picksWornAtStart = adris.altoclef.tasks.movement.BranchMineTask.picksWornStops;
				goldTryOn();
				Bari.yieldTo();
				HeldKeys.releaseAll();
				Object t = make.get();
				if (t == null) return fail("AltoClef has no task for " + what);
				mod.runUserTask((adris.altoclef.tasksystem.Task) t);
				delegated = true;
				Exchange.emit("alto", "action", "task", "task", what);
				return ObtainSteps.Result.RUN;
			}
			if (delegating()) {
				// (gold_keep_picks) the gold mine found no pickaxe for the ore but the kit's worn ones: the try ends and the piece is
				// given up, the kit's kept; M3.4 mines no gold after it either (ObtainRoute.goldOver)
				if (goldTry() && adris.altoclef.tasks.movement.BranchMineTask.picksWornStops != picksWornAtStart) {
					cancel();
					ObtainRoute.lastTry(piece);
					ObtainRoute.goldPicksWorn();
					int gold = ObtainRoute.goldCount(routeBag(p));
					goldSay(piece, "route: piece " + piece + " ends after " + (now - startedAt) / 60_000 + " minutes, pickaxes worn, the kit's kept ("
						+ gold + " in the bag) (gold_keep_picks)", "gold pickaxes worn", gold, now - startedAt);
					return fail("pickaxes worn: no unworn pickaxe above wood left for the gold, the kit's kept");
				}
				goldTryOn();
				if (gold()) {
					// (gold_runs_on) on past the limit while the gold rises
					String end = goldEnd(p, now);
					if (end != null) { cancel(); return fail(end); }
				} else if (now - startedAt + slimeBefore() > limit) { cancel(); return fail("AltoClef did not " + what + " in " + limit / 60_000 + " minutes"); }
				// (mine_water_roof) the branch mine under a piece of the kit gave up its depth where it stood: the piece fails
				// and the next one goes on, rather than its whole time in the same place
				// (slime_search_whole, a fix of 21 Nov 2026, on) except the slime ball's: its one try is one search of forty minutes
				// (steering 204), and the mine walks on and begins afresh by itself; a give-up near the surface ended 13 of 68
				// searches within five minutes and the run went to the nether without the ball
				if (kit() && !(slimeSearch() && slimeSearchWholeOn())
						&& adris.altoclef.tasks.movement.BranchMineTask.gaveUps != gaveUpsAtStart) {
					cancel();
					return fail(adris.altoclef.tasks.movement.BranchMineTask.gaveUpLine);
				}
				return ObtainSteps.Result.RUN;
			}
			Exchange.emit("alto", "action", "task done", "task", what, "s", (now - startedAt) / 1000);
			if (food() && now - startedAt < 5000 && ++quickDone >= 2) { quickDone = 0; foodOffUntil = now + 600_000; Exchange.emit("alto", "action", "food off", "why", "done at once twice"); }
			return ObtainSteps.Result.DONE;
		}

		/** (slime_clock_fix) the slime search's time in its earlier tries of this order, stopped from outside; 0 for any other step. */
		private long slimeBefore() { return slimeSearch() && slimeClockFixOn() ? ObtainRoute.slimeSpent() : 0; }

		/** (slime_clock_fix) a slime search stopped from outside banks its time up to its last tick, once, into the order it began in. */
		private void bankSlime() {
			if (!slimeSearch() || !slimeClockFixOn() || slimeBanked || startedAt < 0 || lastNow < startedAt) return;
			slimeBanked = true;
			if (slimeOrder != ObtainRoute.goldOrder()) return;
			ObtainRoute.slimeBank(lastNow - startedAt);
			String line = "route: the slime search stopped after " + (lastNow - startedAt) / 60_000 + " minutes, its time banked: "
				+ ObtainRoute.slimeSpent() / 60_000 + " of " + limit / 60_000 + " minutes spent (slime_clock_fix)";
			if (present()) adris.altoclef.Debug.logInternal(line);
			Exchange.emit("obtain", "action", "slime banked", "min", ObtainRoute.slimeSpent() / 60_000);
		}

		@Override
		void stop() {
			bankStopped();
			bankSlime();
			goldTryOff();
			cancel();
		}

		@Override
		String detail() { return "AltoClef: " + what; }
	}
}
