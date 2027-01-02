package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.milenco.buddy.version.Game;

/**
 * Obtain items: an order of an item and a count, fetched outside the base with every step in between (docs/obtain.md
 * has the design). The way is {@link ObtainPlan}'s, asked again after every step; the steps are {@link ObtainSteps}'.
 * It runs as a step of Follow's chain, after what keeps the buddy alive there (air, fire, a creeper, a fight, getting
 * loose), and the following waits meanwhile.
 *
 * <p>Exchange: {@code {"cmd":"obtain","item":"diamond_block","count":4,"by":"Steve"}}, {@code "stop":true}, and
 * {@code "plan":true} for the plan alone (event {@code obtain} {@code plan}), and {@code "base":[x,y,z]} for an order
 * from a stocked base (its bed): the loadout from its chests first, home to the bed with the goods before done. Events of
 * type {@code obtain}: {@code start}, {@code step} (what it does now), {@code done}, {@code failed} (a step that did not
 * come off, and why), {@code gives up}, {@code stop}, {@code status}; with a base {@code base}, {@code pack} (what the
 * pass took and what the base lacked), {@code got} (the count in the bag), {@code home} (at the bed), {@code home short},
 * {@code home again}, {@code the walk home dropped} (a try of the walk), {@code home failed} (the walk given up).
 */
final class Obtain {
	private Obtain() {}

	private static String item, by;
	private static int count, startHad;
	private static long since, stepSince;
	private static ObtainPlan.Step step;
	private static ObtainSteps.Exec exec;
	/** Ways that did not come off, until when they are left alone. */
	private static final Map<String, Long> blocked = new HashMap<>();
	/** Ways the kit was not to take because they lead as deep as the step it is for; not cleared with the blocked ones. */
	private static final Map<String, Long> tooDeep = new HashMap<>();
	/** The ores the plan will mine further on (ObtainSteps.Mine takes one that lies open in reach on the way). */
	static volatile java.util.Set<String> wantedLater = java.util.Set.of();
	private static final Map<String, Integer> fails = new HashMap<>();
	private static int steps, retries;
	/** Stations this order placed, where: picked up again before it goes on elsewhere. */
	private static final Map<BlockPos, String> placed = new HashMap<>();
	/** The kit needs reported, once each (and once per step for the ones being fetched). */
	private static final java.util.Set<String> kitNoted = new java.util.HashSet<>();
	private static long nextStatus;

	static boolean on() { return item != null || resting; }

	/**
	 * An order given up in the night: shut in until the morning all the same. It stood still in the open after giving up
	 * at dusk and phantoms killed it; a buddy without an order has nothing that digs it in.
	 */
	private static boolean resting;
	private static ObtainSafe.Shelter rest;

	private static boolean restTick(Minecraft mc, LocalPlayer p, long now) {
		if (!ObtainSafe.needsShelter(p)) {
			resting = false;
			rest = null;
			HeldKeys.releaseAll();
			Exchange.emit("obtain", "action", "rested", "why", "morning");
			return false;
		}
		if (rest == null) rest = new ObtainSafe.Shelter();
		ObtainSteps.Result r = rest.tick(mc, p, now);
		if (r == ObtainSteps.Result.DONE || r == ObtainSteps.Result.FAIL) rest = null;
		return true;
	}

	/** Gold on for the piglins: an order in the nether, or one whose step is the way there. */
	static boolean wantsGold(LocalPlayer p) {
		if (!on()) return false;
		if (p.level().dimension().equals(Level.NETHER)) return true;
		ObtainPlan.Step s = step;
		return s != null && s.act() == ObtainPlan.Act.SPECIAL && "@nether".equals(s.item());
	}

	/**
	 * No order, nobody to follow, and the last order done out in the wild: the buddy stays in Follow's chain, so that it
	 * fights what comes at it and does not stand there to be killed (a zombie killed it while it stood idle at the spawn
	 * at night). Ends with the next order or a follow; after an asked order also in the buddy's base (watchGoesOn).
	 */
	private static boolean watching;
	/** (order-ui) The watch is an asked order's: it ends in the buddy's base (watchGoesOn). */
	private static boolean watchAsked;

	static boolean watching() { return watching && !on() && Follow.target() == null; }

	/**
	 * (order-ui) Whether the watch goes on this tick; {@code kept}: the buddy's base keeps it (in its base, following nobody).
	 * Over for good when it does not.
	 */
	static boolean watchGoesOn(boolean kept) {
		if (watchGoesOn(watchAsked, kept)) return true;
		watching = false;
		return false;
	}

	/**
	 * (order-ui) After an asked order the watch ends in the buddy's base: there the base's own step keeps the buddy in the
	 * chain (its fights as the base's setting says, its chores, its bed), and the watch, which comes before it, held all of
	 * that off until the next order or a restart. Out in the wild it goes on: nothing else keeps the buddy fighting there.
	 * After a plain command (the practice rig's) the watch goes on as it always did.
	 */
	static boolean watchGoesOn(boolean asked, boolean kept) { return !asked || !kept; }

	/** Watching: standing where it is; the chain before this step fights. */
	static boolean watchTick(Minecraft mc, LocalPlayer p) {
		Follow.stand();
		return false;
	}

	/** The order on disk, so that a restart of the game carries on with it. */
	private static java.nio.file.Path file() { return java.nio.file.Paths.get(AfkConfig.get().exchangeDir, "obtain.json"); }

	private static void save() {
		try {
			if (item == null) { java.nio.file.Files.deleteIfExists(file()); return; }
			JsonObject o = new JsonObject();
			o.addProperty("item", item);
			o.addProperty("count", count);
			if (by != null) o.addProperty("by", by);
			if (homeBed != null) {
				com.google.gson.JsonArray b = new com.google.gson.JsonArray();
				b.add(homeBed.getX());
				b.add(homeBed.getY());
				b.add(homeBed.getZ());
				o.add("base", b);
				// the pass is not run again after a restart once it ran, nor the brew at home
				o.addProperty("packed", !packPending);
				o.addProperty("brewed", !brewPending);
				// and the portal at home, with the base's portal it made or found (base_portal_cast)
				o.addProperty("portal_home", !portalPending);
				BlockPos hp = Alto.homePortal();
				if (hp != null) {
					com.google.gson.JsonArray a = new com.google.gson.JsonArray();
					a.add(hp.getX());
					a.add(hp.getY());
					a.add(hp.getZ());
					o.add("base_portal", a);
				}
				// (order-ui) the way home first goes on after a restart
				if (homeFirst) o.addProperty("home_first", true);
				// (base_give_back) after a restart what was taken is no longer known: the order ends, and is not begun again
				if (returnPending && lineHome == null) o.addProperty("returning", true);
				// (base_store_home) a store under way goes on after a restart down to the same bag count
				if (storePending) {
					o.addProperty("storing", true);
					o.addProperty("store_keep", storeKeep);
					o.addProperty("store_fails", storeFails);
					o.addProperty("stored", storeTotal);
				}
			}
			o.addProperty("since", since);
			ObtainCostly.put(o, ObtainCostly.order());
			// (order-ui) an asked order stays one after a restart, and its asker by whisper hears its end
			if (asked) {
				o.addProperty("asked", true);
				String to = ObtainAsk.toldTo(item);
				if (to != null) o.addProperty("asked_to", to);
			}
			// the turns home for gold of this order (GOLD_TURNS), and the base's gold still to take
			if (goldTurns > 0) o.addProperty("gold_turns", goldTurns);
			if (goldPending) o.addProperty("gold_pending", true);
			java.nio.file.Files.writeString(file(), o.toString());
		} catch (java.io.IOException ignored) {}
	}

	private static boolean listed;

	/**
	 * What can be ordered, for the panel's list (obtain-items.json in the exchange folder): every item the planner gets to
	 * from an empty bag. Once per start of the game, off its thread (about a second).
	 */
	static void writeList() {
		if (listed) return;
		listed = true;
		Thread t = new Thread(() -> {
			try {
				List<String> items = ObtainPlan.obtainable();
				java.nio.file.Path f = java.nio.file.Paths.get(AfkConfig.get().exchangeDir, "obtain-items.json"), tmp = f.resolveSibling("obtain-items.json.tmp");
				java.nio.file.Files.writeString(tmp, new com.google.gson.Gson().toJson(Map.of("items", items, "t", System.currentTimeMillis())));
				java.nio.file.Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			} catch (Exception e) {
				Exchange.emit("error", "msg", "obtain-items.json: " + e.getMessage());
			}
		}, "buddy-obtain-list");
		t.setDaemon(true);
		t.start();
	}

	/** On a new connection: an order that was under way when the game stopped is taken up again. */
	static void newConnection() {
		writeList();
		portalRoom = null;
		// the danger marks are places of the world just left
		ObtainSafe.forget();
		if (on()) { if (exec != null) exec.stop(); exec = null; step = null; return; }
		try {
			if (!java.nio.file.Files.exists(file())) return;
			if (Alto.freshNewRun()) {
				java.nio.file.Files.deleteIfExists(file());
				Exchange.emit("obtain", "action", "not resumed", "why", "an earlier run's order");
				return;
			}
			JsonObject o = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file())).getAsJsonObject();
			start(o.get("item").getAsString(), o.get("count").getAsInt(), o.has("by") ? o.get("by").getAsString() : null, baseOf(o), false,
				ObtainCostly.own(o).things());
			boolean packed = o.has("packed") && o.get("packed").getAsBoolean();
			if (packed) packPending = false;
			// (the costly things) the leave at home is the pack leg's first step: over once packed
			if (packed) leavePending = false;
			// (an order saved before the brew at home: brewed once packed)
			if (o.has("brewed") ? o.get("brewed").getAsBoolean() : packed) brewPending = false;
			// (an order saved before the portal at home: done once brewed)
			if (o.has("portal_home") ? o.get("portal_home").getAsBoolean() : !brewPending) portalPending = false;
			if (o.has("base_portal") && o.get("base_portal").isJsonArray() && o.get("base_portal").getAsJsonArray().size() == 3) {
				var a = o.get("base_portal").getAsJsonArray();
				Alto.homePortal(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
			}
			if (o.has("storing") && o.get("storing").getAsBoolean()) {
				storePending = true;
				storeKeep = o.has("store_keep") ? o.get("store_keep").getAsInt() : 0;
				storeFails = o.has("store_fails") ? o.get("store_fails").getAsInt() : 0;
				storeTotal = o.has("stored") ? o.get("stored").getAsInt() : 0;
			}
			returnPending = o.has("returning") && o.get("returning").getAsBoolean();
			if (o.has("since")) since = o.get("since").getAsLong();
			if (o.has("gold_turns")) goldTurns = o.get("gold_turns").getAsInt();
			goldPending = homeBed != null && o.has("gold_pending") && o.get("gold_pending").getAsBoolean();
			homeFirst = homeBed != null && o.has("home_first") && o.get("home_first").getAsBoolean();
			asked = o.has("asked") && o.get("asked").getAsBoolean();
			if (asked) ObtainAsk.resumed(item, count, by, o.has("asked_to") ? o.get("asked_to").getAsString() : null);
			save();
			Exchange.emit("obtain", "action", "resumed", "item", item, "count", count);
		} catch (Exception ignored) {}
	}

	static boolean steering() { return on(); }

	static String item() { return item; }

	/** The order's count, a bag count. */
	static int count() { return count; }

	/** The step under way, null between two. */
	static ObtainPlan.Step step() { return step; }

	/**
	 * The buddy's own reasons to leave taking along on the way alone right now (Soprano's TakeAlongChain), null for none:
	 * a portal under way, the boat, the trip home or a food run, the pass of a base's chests or the walk home to it,
	 * monsters about.
	 */
	static String takeAlongHold(LocalPlayer p) {
		if (!on()) return "no order";
		if (exec instanceof Alto.Run r) {
			if (r.boat()) return "the boat";
			if (r.home()) return "the trip home for food";
			if (r.food()) return "a food run";
			if (r.pack()) return "the pass of the base's chests";
			if (r.brewHome()) return "the brew at home";
			if (r.basePortal()) return "the portal at home";
			if (r.store()) return "the store at home";
			if (r.giveBack()) return "the unused kit back into the chests";
			if (r.baseHome()) return "the walk home to the base";
			if (r.secondRockets() || r.secondWait() || r.secondWalk()) return "the second line's rockets and wait";
		}
		if (Alto.portalUnderWay()) return "a portal under way";
		if (!ObtainSafe.foes(p).isEmpty()) return "monsters about";
		return null;
	}

	/** How the last order ended, for the panel once it is over: the item, the count, done or why not, and when. */
	private static Map<String, Object> last;

	/**
	 * The order for the panel (state.json's {@code obtain}): the item and count, how many it has of them, the step under
	 * way and how long it runs, the steps done; and when none runs, how the last one ended.
	 */
	static Map<String, Object> details(LocalPlayer p) {
		Map<String, Object> o = new java.util.LinkedHashMap<>();
		// (order-ui) an order that waits for a yes, beside the one under way or the last one's end
		Map<String, Object> waits = ObtainAsk.details();
		if (!on()) {
			if (last == null && waits == null) return null;
			o.put("on", false);
			if (last != null) o.putAll(last);
			if (waits != null) o.put("pending", waits);
			return o;
		}
		o.put("on", true);
		o.put("item", item);
		o.put("count", count);
		o.put("have", Math.max(0, ObtainSteps.count(p, item) - startHad));
		o.put("by", by == null ? "" : by);
		o.put("since", since);
		if (chanceLine != null) o.put("chance", chanceLine);
		o.put("steps", steps);
		o.put("step", step == null ? "" : step.toString());
		o.put("step_s", step == null ? 0 : (System.currentTimeMillis() - stepSince) / 1000);
		if (exec instanceof ObtainSafe.Shelter sh) o.put("sheltering", sh.wound ? "to heal" : "for the night");
		// what Soprano does now, in its own words; its lines with their times are in the panel's Activity tab, where a log
		// reads well
		String d = Alto.present() ? Alto.doing() : null;
		if (d != null) o.put("doing", d);
		// and its whole plan, task by task, with what holds the wheel when that is not the order (the panel's plan while watching)
		Map<String, Object> pl = Alto.present() ? Alto.plan() : null;
		if (pl != null) o.put("plan", pl);
		if (waits != null) o.put("pending", waits);
		return o;
	}

	private static void ended(String how, String why) {
		// the order's own choice of the costly things ends with it: the switches hold again
		ObtainCostly.order(Map.of());
		// the base's guard is the order's: off with it, and so is the base's portal
		Alto.guardBase(null, 0, null);
		Alto.homePortal(null);
		last = new java.util.LinkedHashMap<>();
		last.put("item", item);
		last.put("count", count);
		last.put("end", how);
		last.put("why", why == null ? "" : why);
		last.put("at", System.currentTimeMillis());
		last.put("s", (System.currentTimeMillis() - since) / 1000);
		// (order-ui) the watch that follows is this order's: an asked one's ends in the base (watchGoesOn)
		watchAsked = asked;
	}

	static String by() { return by; }

	static void command(JsonObject o) {
		// (order-ui) an order asked first and confirmed later, or said in words (ask, confirm, say): ObtainAsk. A command with
		// none of those goes on below as it always did
		if (ObtainAsk.takes(o)) { ObtainAsk.command(o); return; }
		// (a stop drops an order that waits for a yes too; only an ask makes one)
		if (o.has("stop") && o.get("stop").getAsBoolean()) { ObtainAsk.drop("stopped"); stop("stopped"); return; }
		String it = o.has("item") ? VanillaData.plain(o.get("item").getAsString().trim().toLowerCase(java.util.Locale.ROOT)) : null;
		int n = o.has("count") ? Math.max(1, Math.min(64 * 36, o.get("count").getAsInt())) : 1;
		if (it == null || it.isEmpty()) {
			Map<String, Object> waits = ObtainAsk.statusOf();
			if (waits == null) Exchange.emit("obtain", "action", "status", "item", item, "count", count, "step", step == null ? null : step.toString());
			else Exchange.emit("obtain", "action", "status", "item", item, "count", count, "step", step == null ? null : step.toString(), "pending", waits);
			return;
		}
		if (!VanillaData.present()) { Exchange.emit("error", "msg", "obtain: the game's data is not on the classpath"); return; }
		// (a general name of the autopilot's catalogue, "log" or "wool", is no recipe or drop of the buddy's own planner: the
		// autopilot plays it, and ObtainSteps.count counts its kinds)
		if (!ObtainPlan.known(it) && !Alto.knows(it) && !Alto.playsWhole(it)) { Exchange.emit("error", "msg", "obtain: no way known to " + it); return; }
		if (o.has("plan") && o.get("plan").getAsBoolean()) {
			LocalPlayer p = AfkHelperClient.mc().player;
			ObtainPlan.Plan pl = ObtainPlan.plan(it, n, p == null ? new ObtainPlan.Have() { public int inv(String x) { return 0; } } : new GameHave(p));
			Exchange.emit("obtain", "action", "plan", "item", it, "count", n, "ok", pl.ok(), "missing", pl.missing(),
				"steps", pl.steps().stream().map(ObtainPlan.Step::toString).toList());
			return;
		}
		String who = o.has("by") ? o.get("by").getAsString() : null;
		ObtainCostly.Own own = ObtainCostly.own(o);
		// (an asked order said its unknown words in its notes, before the yes)
		if (!own.known()) { Exchange.emit("error", "msg", "obtain: " + ObtainCostly.unknownNote(own.unknown())); return; }
		// (steering 212) the order names its base, the bed in the overworld: the base to pack from and to come home to. Kept
		// with the order only, never in base.json: there it would replace the base a player tapped, and the buddy would keep
		// and grow it after the order
		BlockPos base = baseOf(o);
		if (base != null) Exchange.emit("obtain", "action", "base", "x", base.getX(), "y", base.getY(), "z", base.getZ());
		// (steering 235) where the player said the block is, given with the order: the order's line heads for it (BiomeLine);
		// an order without one gets a place the buddy remembers (Places, places_known), or clears the last
		double[] place = placeOf(o);
		String dim = o.has("place_dim") ? o.get("place_dim").getAsString().replace("minecraft:", "") : "overworld";
		if (place != null) {
			Alto.givePlace(dim, place[0], place[1]);
			Exchange.emit("obtain", "action", "place", "dim", dim, "x", Math.round(place[0]), "z", Math.round(place[1]));
		} else if (!Places.giveKnown(it, base)) Alto.clearPlace();
		start(it, n, who, base, o.has("asked") && o.get("asked").getAsBoolean(), own.things());
		// (order-ui) an asked order: where its goods go at done (hand); only ObtainAsk sends it
		if (o.has("asked") && o.get("asked").getAsBoolean() && item != null) {
			asked = true;
			save();
		}
		// (order-ui) an asked order, confirmed away from its base: home to the bed first (homeFirstTick); only ObtainAsk sends it
		if (base != null && o.has("home_first") && o.get("home_first").getAsBoolean()) homeFirstBegins(AfkHelperClient.mc().player);
	}

	/** (order-ui) Some way to this item is known: the buddy's own planner's, or the autopilot's catalogue (as command takes it). */
	static boolean orderable(String it) {
		return VanillaData.present() && (ObtainPlan.known(it) || Alto.playsWhole(it));
	}

	/** (steering 235) An order's {@code "place":[x,z]} (its dimension {@code "place_dim"}, the overworld without), where the
	 * block is; null without one. */
	static double[] placeOf(JsonObject o) {
		if (!o.has("place") || !o.get("place").isJsonArray()) return null;
		var a = o.get("place").getAsJsonArray();
		if (a.size() != 2) return null;
		try {
			double x = a.get(0).getAsDouble(), z = a.get(1).getAsDouble();
			return Double.isFinite(x) && Double.isFinite(z) ? new double[]{x, z} : null;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** An order's {@code "base":[x,y,z]}, the bed of the base it is fetched from; null without one. */
	static BlockPos baseOf(JsonObject o) {
		if (!o.has("base") || !o.get("base").isJsonArray()) return null;
		var a = o.get("base").getAsJsonArray();
		if (a.size() != 3) return null;
		try {
			return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
		} catch (RuntimeException e) {
			return null;
		}
	}

	static void start(String it, int n, String who) { start(it, n, who, null); }

	/** (order_stops_chores, on) whether a new order stops a chest visit, a chore and a furnace round under way. On without the
	 * autopilot too. */
	static boolean stopsChores() {
		if (!Alto.present()) return true;
		try {
			return adris.altoclef.util.helpers.Tuning.get("order_stops_chores", 1) > 0;
		} catch (LinkageError e) {
			return true;
		}
	}

	/**
	 * (steering 212) The bed of the base this order is fetched from, null for an order without one (then nothing below is
	 * different): the loadout is packed from its chests first (packPending, Alto.pack), and the order is done only once the
	 * buddy is back by the bed with the count in the bag.
	 */
	private static BlockPos homeBed;

	/** The order under way is fetched from a base (its bed known): steering 212's orders, not the bare playthrough. */
	static boolean fromBase() { return homeBed != null && item != null; }

	private static boolean packPending, gotSaid;
	/**
	 * (the costly things, ObtainCostly) The leave at home is still to come (or under way): with a thing switched off, the
	 * pack leg first puts what the buddy wears or carries of it into the base's chests (Alto.leave). leaveSaid: what it came
	 * to, for the pack event; null with nothing switched off, so the pack event is as it was.
	 */
	private static boolean leavePending;
	private static Map<String, Object> leaveSaid;
	/** (the autopilot's no_safe_way) This order's way asked after, once the stocking pass is over (whole). */
	private static boolean safeWayAsked;
	/** The brew at home is still to come (or under way): after the pass, before the order sets out (brewTick). */
	private static boolean brewPending;
	// (brew_home_topup) the brew asked by a turn home for gold in the middle of an order, not at its start
	private static boolean brewTopUp;
	/** The portal at home is still to come (or under way): after the brew, before the order sets out (portalTick). */
	private static boolean portalPending;
	private static int homeTries;
	/** The home run under way began in the overworld: its end there away from the bed counts as a try. */
	private static boolean homeRunHere;
	/** The walk home given up after HOME_TRIES: the order ends as one without a base. */
	private static boolean homeOff;
	/**
	 * (fly_line) The order given up after its line's flight saw nothing (FlyHome.lineGaveUp), its reason: the buddy goes home
	 * to the base's bed first, and the order ends there as given up (lineHomeTick). Null for none.
	 */
	private static String lineHome;
	/** What gave the order up, before lineHome in the end's reason (ObtainAsk.ended reads it): the line, or a hunt (givesUpHome). */
	private static final String LINE_LABEL = "the line: ";
	private static String homeLabel = LINE_LABEL;
	/**
	 * (fly_second_line, off) The order's first line got going and saw nothing (FlyHome.secondDue), its reason: home to the
	 * base's bed, the rockets restocked from its chests, and the wait there until the second line takes off (secondTick).
	 * Null for none, and again once the second line is in the air. secondWaitFrom: when the wait began (order clock).
	 */
	private static String secondHome;
	private static long secondWaitFrom;
	/** (fly_second_line) The second line's take-off under way (secondTick); the next walk to the open spot not before secondWalkAt. */
	private static boolean secondAir;
	private static long secondWalkAt = Long.MIN_VALUE;
	/**
	 * (base_store_home) the store at home is to come or under way: the order's count, back by the bed with nobody to hand it
	 * to, goes into the base's chests before done (storeTick). storeKeep: the bag's count of the goods (its 36 slots) at which
	 * the store is through, what the bag held besides the order's count; storeFails: stores that ended short; storeTotal: what
	 * went in, in all; storeSaid: the puts of the store under way said so far.
	 */
	private static boolean storePending;
	private static int storeKeep, storeFails, storeTotal, storeSaid;
	/**
	 * (29 Nov 2026) The turns home for gold this order made (ObtainKit.GOLD_TURNS), and on an order from a base the golden
	 * piece still to take from its chests once the turn is out of the nether (goldTick).
	 */
	private static int goldTurns;
	private static boolean goldPending;
	/**
	 * (the autopilot's base_give_back) What the order took from the base and did not use goes back into its chests, after the goods
	 * and before the order's end (returnTick); returnDone: it ran on this order, once.
	 */
	private static boolean returnPending, returnDone;
	private static long storeWaitSaidAt;
	private static String storeWaitWhy;
	/**
	 * (order-ui) The order was asked and said yes to (ObtainAsk sends {@code asked}): its goods go into the base's chests
	 * when it has a base, the asker and the receiver hear of them (hand); never set on an order without {@code asked}.
	 */
	private static boolean asked;

	static void start(String it, int n, String who, BlockPos base) { start(it, n, who, base, false); }

	/**
	 * A new order. {@code askedWords}: a player asked it (ObtainAsk sends {@code asked}), so its estimate is said as a player
	 * reads it (ObtainChance.Est.line(true)); a plain command's, the practice rig's, as it always was.
	 */
	static void start(String it, int n, String who, BlockPos base, boolean askedWords) { start(it, n, who, base, askedWords, Map.of()); }

	/** As start, with the order's own choice of the costly things on top of the switches (ObtainCostly.Own). */
	static void start(String it, int n, String who, BlockPos base, boolean askedWords, Map<ObtainCostly.Thing, Boolean> own) {
		homeBed = base;
		// (fly_scout) a new order may scout once again
		FlyHome.orderBegins();
		packPending = base != null && Alto.packOn();
		// (the costly things) the switches to the autopilot's filter; the leave at home only with one switched off
		ObtainCostly.order(own);
		leavePending = packPending && !ObtainCostly.off().isEmpty();
		leaveSaid = null;
		Alto.leaveForget();
		brewPending = base != null;
		brewTopUp = false;
		portalPending = base != null;
		// the last order's base portal is not this one's (an order resumed takes its own up again from the file)
		Alto.homePortal(null);
		gotSaid = false;
		safeWayAsked = false;
		homeTries = 0;
		homeOff = false;
		lineHome = null;
		homeLabel = LINE_LABEL;
		secondHome = null;
		secondAir = false;
		storePending = false;
		spawnTapSince = 0;
		storeKeep = storeFails = storeTotal = storeSaid = 0;
		storeWaitWhy = null;
		storeWaitSaidAt = 0;
		returnPending = returnDone = false;
		Alto.giveBackForget();
		goldTurns = 0;
		goldPending = false;
		homeFirst = false;
		homeFirstTries = 0;
		homeFirstTyped = 0;
		homeFirstHere = false;
		homeFirstBest = homeFirstTryBest = -1;
		homeFirstStill = homeFirstTryStill = 0;
		asked = false;
		Alto.storeForget();
		sopranoEnds = 0;
		deep = null;
		foodAfterHome = false;
		nightWait = null;
		nightWaitGaveUpAt = null;
		deepNightTold = false;
		stretchHoleFrom = 0;
		Alto.orderDanger = ObtainKit.Danger.DEEP;
		Alto.kitReset();
		LocalPlayer p = AfkHelperClient.mc().player;
		// the route through the overworld off until the order's danger is known (deepOrder), and where the order began
		ObtainRoute.reset(p != null && p.level().dimension().equals(Level.OVERWORLD));
		if (on()) {
			stop("a new order");
			// (the stop cleared the choice of the order before this one, and with it this one's)
			ObtainCostly.order(own);
		}
		// (order_stops_chores, on; a fault fix of 17 Dec 2026) a chest visit, a chore or a furnace round under way when the
		// order begins would go on beside it: their menus come before the order's in Follow.tick, so the chest the pack or
		// the store opens was taken over and the goods moved before the store counted them ('done' with nothing stored)
		if (stopsChores()) {
			Stash.stop("an order");
			Chores.stop("an order");
			Ovens.stop("an order");
		}
		// what this order starts with, one event, and on a fresh run (the practice rig) all of it forgotten first
		Alto.orderStart();
		// nothing of the base broken or built while the order runs (after the stop above, which clears the last order's)
		Alto.guardBase(base, PACK_NEAR, it);
		Alto.orderAnimal(it);
		item = it;
		count = n;
		by = who;
		since = System.currentTimeMillis();
		startHad = p == null ? 0 : ObtainSteps.count(p, it);
		blocked.clear();
		tooDeep.clear();
		fails.clear();
		placed.clear();
		kitNoted.clear();
		kitUnmet = 0;
		kitRetryAt = 0;
		kitLookAt = 0;
		furnaceFull = null;
		steps = 0;
		retries = 0;
		step = null;
		exec = null;
		watching = false;
		watchAsked = false;
		// and the waits and marks of the order before: kept, a food run, a trip home or a boat tried late in that order held
		// this one's back for minutes, a station out of reach stayed so for ten, and danger marks outlived the order, the
		// connection and the world. On a practice rig one run then depended on the run before it
		foodTriedAt = homeTriedAt = -180_000;
		goldTriedAt = -60_000;
		boatTriedAt = -600_000;
		boatLook = holeOffUntil = holeStarted = upFailedAt = dryFailedAt = armourLook = 0;
		slimeWayNext = 0;
		slimeWays = 0;
		shelterGaveUpAt = null;
		wasMidFrame = false;
		armourFor = null;
		badStations.clear();
		fleeFrom = standUntil = beatenAt = 0;
		junkHeld.clear();
		junkThrows.clear();
		junkBrakeUntil = 0;
		thrownId = null;
		junkAsk = -1;
		ObtainSafe.forget();
		Jobs.switchedOn(Jobs.Job.OBTAIN, "obtain");
		save();
		// (steering 229) the estimated success rate, said once at the order: the bridge and the panel read it from this event
		// (the costly things) with the elytra switched off, the figure without it
		ObtainChance.Est chance = ObtainChance.of(it, n, p != null && (ObtainSteps.count(p, "elytra") > 0
			|| AfkHelperClient.itemId(p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)).equals("elytra"))
			&& ObtainCostly.on(ObtainCostly.Thing.ELYTRA));
		chanceLine = chance == null ? null : chance.line(askedWords);
		if (chance == null) Exchange.emit("obtain", "action", "start", "item", it, "count", n, "by", who, "had", startHad);
		else Exchange.emit("obtain", "action", "start", "item", it, "count", n, "by", who, "had", startHad,
			"chance", chance.pct(), "chance_said", chanceLine, "chance_runs", chance.runs(), "chance_died", chance.died(),
			"chance_from", chance.from(), "chance_kit", chance.kit());
	}

	/** (steering 229) The order's estimated success rate in words, as said at its start; null with no table in the jar. */
	private static String chanceLine;

	static void stop(String why) { stop(why, false); }

	/** Given up by the buddy itself, not stopped: ended as given up, and shut in until the morning if it is night. */
	private static void giveUp(String why) {
		stop(why, true);
		if (last != null) last.put("end", "gave up");
	}

	private static void stop(String why, boolean gaveUp) {
		if (!on()) return;
		ended("stopped", why);
		if (exec != null) exec.stop();
		Map<String, Object> ev = new java.util.LinkedHashMap<>();
		ev.put("action", "stop");
		ev.put("item", item);
		ev.put("count", count);
		ev.put("why", why);
		ev.put("steps", steps);
		ev.put("s", (System.currentTimeMillis() - since) / 1000);
		// (order-ui) an asked order's end in a player's terms, for the bridge and the whisper; a plain command's stop has none
		Map<String, Object> said = ObtainAsk.ended(item, why, gaveUp);
		if (said != null) ev.putAll(said);
		Exchange.emit("obtain", ev);
		// given up (not stopped by whoever ordered it) in the night: shut in until the morning
		LocalPlayer me = AfkHelperClient.mc() == null ? null : AfkHelperClient.mc().player;
		resting = gaveUp && me != null && ObtainSafe.needsShelter(me);
		rest = null;
		item = null;
		step = null;
		exec = null;
		lineHome = null;
		secondHome = null;
		secondAir = false;
		save();
		watching = true;
		HeldKeys.releaseAll();
		Follow.release();
	}

	// ---------- the tick ----------

	static void startTick(Minecraft mc) {
		if (mc.player != null) newLife(mc.player);
		throwJunk(mc);
		if (exec != null) exec.startTick(mc);
		// the shelter of an order given up at night places its walls by the same click
		else if (resting && rest != null) rest.startTick(mc);
	}

	/** The player object and the dimension of the last tick: a step outlives neither (newLife). */
	private static LocalPlayer lastPlayer;
	private static net.minecraft.resources.ResourceKey<Level> lastDim;

	/**
	 * A death, a respawn, a reconnect or another dimension: the step under way and what it held (a shelter shut round the
	 * cell it stood in, a block to break, a walk) were of the place before, and a roof broken over the respawn point could
	 * be anyone's build. Stopped and cleared, and the next tick plans from where the buddy is. A step whose end is the
	 * other dimension (a portal, the walk through one) ends by its own tick; the autopilot's runs go on, it respawns into
	 * them itself.
	 */
	private static void newLife(LocalPlayer p) {
		var dim = p.level().dimension();
		LocalPlayer was = lastPlayer;
		boolean other = was != null && was != p, moved = lastDim != null && !lastDim.equals(dim);
		lastPlayer = p;
		lastDim = dim;
		if (!other && !moved && p.isAlive()) return;
		// a death: the buddy seen dead (the respawn waits 4 to 10 s on the death screen), or a new player object whose last one
		// was at no health. A portal's crossing makes a new player object too, with the old one alive: no death (taken for one,
		// it ended every order from a base at its first portal and left the buddy standing in the nether, box 2's smoke of
		// 29 Nov 2026)
		boolean died = !p.isAlive() || other && was.getHealth() <= 0;
		// (steering 212) a death: the walk home with the goods is over, the count is got again before the next one
		if (died) gotSaid = false;
		// (steering 213, 29 Nov 2026: a death ends an order from a base) the order is given up and reported, with what was
		// ordered and where the buddy died (the pile): no second go, no packing again, no trip to the pile. Not the night's
		// shelter of a give-up: the respawn is at the base's bed
		if (homeBed != null && item != null && died) {
			String it = item;
			int n = count;
			net.minecraft.world.phys.Vec3 at = p.isAlive() ? null : p.position();
			Exchange.emit("obtain", "action", "died", "item", it, "count", n, "world", p.level().dimension().identifier().getPath(),
				"x", at == null ? null : (int) Math.floor(at.x), "y", at == null ? null : (int) Math.floor(at.y),
				"z", at == null ? null : (int) Math.floor(at.z));
			stop(DIED_WHY, false);
			if (last != null) last.put("end", diedEnd(asked));
			if (rest != null) { rest.stop(); rest = null; }
			return;
		}
		if (rest != null) { rest.stop(); rest = null; }
		boolean crossing = moved && (exec instanceof ObtainSteps.Portal || exec instanceof ObtainSteps.Through || exec instanceof ObtainSteps.EndPortal);
		if (exec == null || exec instanceof Alto.Run || crossing) return;
		Exchange.emit("obtain", "action", "step dropped", "step", step == null ? null : step.toString(),
			"why", !p.isAlive() ? "died" : moved ? "another dimension" : "respawned");
		exec.stop();
		exec = null;
		step = null;
		HeldKeys.releaseAll();
	}

	/** The stop's reason when a death ends an order from a base (newLife). */
	static final String DIED_WHY = "died: an order from a base ends at a death (no second go)";

	/**
	 * How the last order's end reads in state.json (the panel's last order) after a death: for an asked order as its stop
	 * event says it (ObtainAsk.endSaid: died); for a plain command, the practice rig's, as it always was (gave up).
	 */
	static String diedEnd(boolean asked) {
		return asked ? "died" : "gave up";
	}

	// ---------- junk out of a nearly full bag ----------

	/** The slot of junk asked to go at the end of the last tick, -1 for none; since when it waits to go. */
	private static int junkAsk = -1;
	private static long junkAskTick, junkWaitFrom;
	private static int stillTicks;
	/** The junk thrown last, how much of it, and the bag's count of it since: a jump back up is the stack picked up again. */
	private static String thrownId;
	private static int thrownN, thrownPrev;
	private static long thrownTick;
	/** The game ticks of the throws in the last game minute, and the tick until which none is thrown (throwJunk's brake). */
	private static final java.util.ArrayDeque<Long> junkThrows = new java.util.ArrayDeque<>();
	private static long junkBrakeUntil;
	private static final int JUNK_BRAKE = 10;
	/** Kinds of junk that came back after a throw, with the game tick until which they are not thrown again. */
	private static final Map<String, Long> junkHeld = new HashMap<>();

	/**
	 * The junk asked for at the end of the last tick, thrown at the start of this one where the buddy looks: no turn first,
	 * for a look sent to the server by hand, round and back in an instant, is what anti-cheats look for, and so is a click
	 * mid sprint: only standing still on the ground. Baritone holds its walk for the throw as for its own inventory moves;
	 * a throw that gets no standing still within two seconds waits a while.
	 */
	private static void throwJunk(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (junkAsk < 0 || p == null || mc.gameMode == null) return;
		long tk = OrderClock.ticks(p.level());
		// (12 Nov 2026, the goudslijm smoke run 1: a nearly full bag threw four kinds in turn, 1.8 a second for 25 minutes, and
		// picked each back up in the pit it stood in; each throw took the watch off the kind before, so none was ever held.
		// over JUNK_BRAKE throws in a game minute, no throw for three)
		if (tk < junkBrakeUntil) { junkAsk = -1; return; }
		while (!junkThrows.isEmpty() && tk - junkThrows.peekFirst() > 1200) junkThrows.pollFirst();
		if (junkThrows.size() >= JUNK_BRAKE) {
			junkBrakeUntil = tk + 3600;
			junkThrows.clear();
			junkAsk = -1;
			Exchange.emit("obtain", "action", "junk brake", "throws", JUNK_BRAKE, "why", "too many throws in a game minute, none for three");
			return;
		}
		if (tk - junkAskTick > 1 || item == null || p.containerMenu != p.inventoryMenu) { junkAsk = -1; stillTicks = 0; return; }
		if (tk - junkWaitFrom > 40) {
			junkAsk = -1;
			stillTicks = 0;
			nextThrow = System.currentTimeMillis() + 15_000;
			return;
		}
		stillTicks = p.onGround() && p.getDeltaMovement().horizontalDistanceSqr() < 1e-6 ? stillTicks + 1 : 0;
		boolean still = Bari.present() ? Bari.stillForClick() : stillTicks > 1;
		if (!still || p.isSprinting() || !p.onGround()) return;
		int j = junkAsk;
		junkAsk = -1;
		stillTicks = 0;
		ItemStack st = p.getInventory().getItem(j);
		if (st.isEmpty()) return;
		String junk = AfkHelperClient.itemId(st);
		int n = st.getCount();
		nextThrow = System.currentTimeMillis() + 400;
		Game.drop(mc.gameMode, p.inventoryMenu.containerId, j < 9 ? 36 + j : j, p);
		junkThrows.addLast(tk);
		ObtainSafe.threw(junk, p.position());
		thrownId = junk;
		thrownN = n;
		thrownPrev = ObtainSteps.count(p, junk);
		thrownTick = tk;
		Exchange.emit("obtain", "action", "throws away", "item", junk);
	}

	/**
	 * Thrown ahead, junk can lie where the buddy steps next and be picked up again once the game lets it (two seconds):
	 * in a staircase it went round, thrown and picked up, for minutes. A stack back in the bag within ten seconds of its
	 * throw keeps that kind in the bag for a game minute.
	 */
	private static void watchJunk(LocalPlayer p, long tk) {
		if (thrownId == null) return;
		int c = ObtainSteps.count(p, thrownId);
		if (c - thrownPrev >= Math.max(1, (thrownN + 1) / 2)) {
			junkHeld.put(thrownId, tk + 1200);
			Exchange.emit("obtain", "action", "junk came back", "item", thrownId, "count", c - thrownPrev);
			thrownId = null;
			return;
		}
		thrownPrev = c;
		if (tk - thrownTick > 200) thrownId = null;
	}

	static boolean inMenu(LocalPlayer p) { return exec != null && exec.inMenu(p); }

	private static boolean inMenuNow(LocalPlayer p) { return p.containerMenu != p.inventoryMenu; }

	static boolean menuTick(Minecraft mc, LocalPlayer p) {
		ObtainSteps.Result r = exec.menuTick(mc, p, System.currentTimeMillis());
		return end(r, p);
	}

	/** Every tick while an order is on, from Follow's chain: the next step, or the one under way. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		long now = System.currentTimeMillis();
		if (item == null && resting) return restTick(mc, p, now);
		BlockScan.tick(mc.level, p.blockPosition());
		if (now >= nextStatus) {
			nextStatus = now + 5000;
			Exchange.emit("obtain", "action", "status", "item", item, "count", count, "have", ObtainSteps.count(p, item),
				"step", step == null ? null : step.toString(), "s", step == null ? 0 : (now - stepSince) / 1000, "at", exec == null ? "" : exec.detail(),
				"pos", p.blockPosition().toShortString(), "hp", p.getHealth(), "sees", Work.sight(mc), "hand", AfkHelperClient.itemId(p.getMainHandItem()),
				"yaw", Math.round(p.getYRot()), "pitch", Math.round(p.getXRot()),
				// what the food step goes by: it starved at 4 hp with no food step, and these say why next time
				"hunger", p.getFoodData().getFoodLevel(), "food", Alto.present() ? Alto.foodScore() : -1, "wantsfood", Alto.wantsFood(p),
				"foodago", (OrderClock.ms(p.level()) - foodTriedAt) / 1000, "eatblock", Alto.present() ? Alto.eatBlock() : "",
				// the client's ticks and the world's time, to see the game keep up with a faster tick rate (practiceFastTicks)
				"ticks", Follow.ticks(), "gametime", p.level().getGameTime());
		}
		// (steering 212) the count in the bag on an order from a base: said once, the walk home then (whole's home branch)
		if (homeWalks() && !gotSaid && !storePending && !brewingHome() && ObtainSteps.count(p, item) >= count) {
			gotSaid = true;
			Exchange.emit("obtain", "action", "got", "item", item, "have", ObtainSteps.count(p, item), "dim", Work.dimOf(p.level()),
				"s", (now - since) / 1000);
		}
		// (an order of blaze rods counts as done only once out of the nether: the route's way out, Alto.routeExitHolds)
		if (finished(p)) return finish(p);
		// (the autopilot's creeper_bow_hunt) the order's creeper hunt gave up alive: the order ends here, given up with its reason.
		// a give-up while another chain of the autopilot held the wheel (a run from a creeper) waits for this tick: the order is
		// not ended in the middle of the run, which would turn the autopilot and its run down with it
		String hunt = lineHome != null ? null : Alto.creeperHuntGaveUp();
		if (hunt != null) {
			Exchange.emit("obtain", "action", "gives up", "item", item, "why", hunt);
			if (!givesUpHome(p, "the creeper hunt: ", hunt)) return false;
		}
		// (the autopilot's wheat_field) the order's wheat field gave up alive: the order ends here, given up with its reason
		String field = lineHome != null ? null : Alto.wheatFieldGaveUp();
		if (field != null) {
			Exchange.emit("obtain", "action", "gives up", "item", item, "why", field);
			if (!givesUpHome(p, "the wheat field: ", field)) return false;
		}
		// (the autopilot's slime_hunt_giveup) a slime ball order's hunt went twenty game minutes with no slime in reach: the order
		// ends here, given up alive with its reason (the hunt had no end of its own and mined on until stopped from outside)
		if (item != null && item.replace("minecraft:", "").equals("slime_ball")) {
			String slime = lineHome != null ? null : Alto.slimeHuntGaveUp();
			if (slime != null) {
				Exchange.emit("obtain", "action", "gives up", "item", item, "why", slime);
				if (!givesUpHome(p, "the slime hunt: ", slime)) return false;
			}
		}
		// (the autopilot's mob_search_giveup) the order's search for a wild animal's drop went its limit with none of the kind in
		// sight: the order ends here, given up alive with its reason (the search was a wander with no end of its own)
		String search = lineHome != null ? null : Alto.mobSearchGaveUp();
		if (search != null) {
			Exchange.emit("obtain", "action", "gives up", "item", item, "why", search);
			if (!givesUpHome(p, "the animal search: ", search)) return false;
		}
		// (fly_line, off) the order's line got going and saw nothing: given up with its reason, said now (the rig ends the
		// attempt on it); the order then only takes the buddy home to the base's bed (lineHomeTick) and ends there
		// (fly_second_line, off) the order's first line got going and saw nothing: not given up yet; home, the rockets and the
		// second line first (secondTick)
		if (lineHome == null && secondHome == null) {
			String first = FlyHome.secondDue();
			if (first != null) {
				if (homeBed == null || !Alto.knows(item)) {
					Exchange.emit("obtain", "action", "gives up", "item", item, "why", first);
					giveUp("the line: " + first);
					return false;
				}
				secondHome = first;
				Exchange.emit("obtain", "action", "second line due", "item", item, "first", first, "dist", Math.round(homeDist(p)),
					"rockets", Glide.rockets(p));
			}
		}
		if (lineHome == null) {
			String line = FlyHome.lineGaveUp();
			if (line != null) {
				Exchange.emit("obtain", "action", "gives up", "item", item, "why", line);
				lineHome = line;
				homeLabel = LINE_LABEL;
				if (homeBed == null || !Alto.knows(item)) {
					giveUp("the line: " + line);
					return false;
				}
			}
		}
		// Soprano first: an item its catalogue knows is got by it whole, and the buddy's own layer (the kit, the night's
		// hole, out of the water, digging out, throwing junk away) keeps out of its way; the order, its status, a stop and
		// the delivery stay the buddy's
		// on the orders' game clock (OrderClock, in ms): its checks and waits then take the same game time at any tick rate, a
		// practice server's five times the speed included, where the wall clock made them five times as slow in the game; and
		// unlike the world's own game time it does not jump at a change of dimension (on Paper the nether's ran five minutes
		// ahead of the overworld's, and the 180 s wait after a turn home for gold read over at once)
		// nearly full: what is worth nothing out first, between two of its clicks; for Soprano's order too (a staircase's
		// cobblestone filled 29 slots, there was no room for iron or wood, and the kit went round for three hours). Over 96
		// blocks of stone and the like go, the rest stays for steps, pillars and the night's hole; in the nether (nether_keep_rack)
		// 96 of netherrack, blackstone and basalt stay whatever the count, and the barter's junk goes first. Asked here, thrown at
		// the start of the next tick (throwJunk)
		long tk = OrderClock.ticks(p.level());
		watchJunk(p, tk);
		if (Work.freeSlots(p) <= 3 && p.containerMenu == p.inventoryMenu && now >= nextThrow) {
			int j = ObtainSafe.junkSlot(p, id -> junkHeld.getOrDefault(id, Long.MIN_VALUE) > tk);
			if (j >= 0) {
				if (junkAsk < 0) junkWaitFrom = tk;
				junkAsk = j;
				junkAskTick = tk;
			}
		}
		stretchHoleLine(p, tk * 50);
		if (Alto.knows(item)) return whole(mc, p, tk * 50);
		// (steering 212) the goods in the bag on an order from a base while the autopilot is held (the panel's hands, its gate):
		// the walk home is its, so the order waits for it rather than the buddy's own planner ending it away from the bed
		if (returnPending) {
			if (!Alto.playsWhole(item)) returnEnd(p, "the autopilot is off");
			return false;
		}
		if (homeWalks() && ObtainSteps.count(p, item) >= count) return false;
		// (base_store_home) and so does the store at home; with the autopilot gone for good the order is done with the goods in the bag
		if (storePending) {
			if (!Alto.playsWhole(item)) storeEnd(p, "the autopilot is off");
			return false;
		}
		ObtainSafe.watch(p, now);
		// where it last stood under the sky in this world: the way back up without a pickaxe
		if (p.onGround() && !p.isInWater() && p.level().canSeeSky(p.blockPosition().above())) { lastSky = p.blockPosition().immutable(); lastSkyDim = p.level().dimension(); }
		// in water under the ground and not getting anywhere in it (a swim across a cave's lake is the walker's): out of it
		// first, to a dry cell across the ground, not up and down: up for air and down again is no way out of a lake
		if (wetPos == null || Math.hypot(p.getX() - wetPos.x, p.getZ() - wetPos.z) > 2) { wetPos = p.position(); wetMovedAt = now; }
		// at night at once: the drowned come up out of the water then (one killed it at sea after dusk)
		if (ObtainSafe.wetUnder(p) && (now - wetMovedAt > 8000 || ObtainSafe.night(p.level())) && !(exec instanceof ObtainSafe.Dry) && !(exec instanceof ObtainSteps.Cast) && !inMenuNow(p) && now > dryFailedAt) {
			if (exec != null) exec.stop();
			exec = new ObtainSafe.Dry();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@dry", 1, null, 0, List.of(), "out of the water");
			stepSince = now;
			Exchange.emit("obtain", "action", "step", "step", "out of the water", "way", "dry");
		}
		// stuck underground: 45 seconds in one place and no sky over it while a step wants to walk: a stair up first
		if (lastPos == null || p.blockPosition().distSqr(lastPos) > 4) { lastPos = p.blockPosition(); lastMovedAt = now; }
		boolean still = exec instanceof ObtainSafe.Shelter || exec instanceof ObtainSafe.Bed || exec instanceof ObtainSteps.Smelt || exec instanceof ObtainSteps.Craft
			|| exec instanceof ObtainSteps.DigOut || exec instanceof ObtainSteps.Cast || inMenuNow(p) || Bari.busy() || exec instanceof Alto.Run;
		// time standing in a shelter or at a station is no time stuck: the first look after a shelter came 45 seconds after
		// the last step and dug it out among the spiders it had walled itself in from, three times
		if (still) lastMovedAt = now;
		if (!still && now - lastMovedAt > 45_000 && !p.level().canSeeSky(p.blockPosition().above()) && !ObtainSafe.needsShelter(p)) {
			if (exec != null) exec.stop();
			exec = new ObtainSteps.DigOut(p);
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@sky", 1, null, 0, List.of(), "dig out");
			stepSince = now;
			lastMovedAt = now;
			Exchange.emit("obtain", "action", "step", "step", "dig out: stuck underground", "way", "digout", "x", p.getBlockX(), "y", p.getBlockY(), "z", p.getBlockZ());
		}
		// night without iron armour, or hurt with no fight on: into the ground first, whatever step was under way (it starts
		// again in the morning, or healed)
		// hurt and no food to heal by: food first, not the hole (it sat in one at half health and food 14, came out after 45
		// seconds unhealed and went straight back in, again and again)
		// and not while AltoClef gathers food: the food is what heals (on normal it was sent to heal in a hole every twenty
		// seconds of the food task, healed nothing there with a raw rabbit that AltoClef does not eat, and walked at 2 hp for
		// ten minutes until a skeleton shot it)
		boolean wound = !ObtainSafe.needsShelter(p) && ObtainSafe.hurt(p) && ObtainSafe.foes(p).isEmpty() && ObtainSafe.canHeal(p)
			&& !(exec instanceof Alto.Run r && r.food());
		// a bed it carries first: the night skipped where the server lets it, the hole when it does not
		if (ObtainSafe.needsShelter(p) && !(exec instanceof ObtainSafe.Bed) && !(exec instanceof ObtainSafe.Shelter) && !(exec instanceof ObtainSafe.Dry)
				&& !inMenuNow(p) && ObtainSafe.bedNight(p)) {
			if (exec != null) exec.stop();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@bed", 1, null, 0, List.of(), "bed");
			stepSince = now;
			exec = new ObtainSafe.Bed();
			Exchange.emit("obtain", "action", "step", "step", "a night in bed", "way", "bed");
		}
		// out of the water first: the night's hole and the walk out of the water took the step from each other every tick
		if ((ObtainSafe.needsShelter(p) || wound) && !(exec instanceof ObtainSafe.Shelter) && !(exec instanceof ObtainSafe.Bed)
				&& !(exec instanceof ObtainSafe.Dry) && !inMenuNow(p)) {
			if (exec != null) exec.stop();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@shelter", 1, null, 0, List.of(), "shelter");
			stepSince = now;
			exec = new ObtainSafe.Shelter(wound);
			Exchange.emit("obtain", "action", "step", "step", wound ? "shelter to heal" : "shelter for the night", "way", "shelter", "armour", p.getArmorValue(), "hp", p.getHealth());
		}
		// (Tuning slime_on_way, off: test bal-onderweg, 22 Nov 2026) a slime met while the diamonds or the obsidian (M3.1, M3.2)
		// are mined, and no slime ball in the bag: the piece under way stops (asked again, no try spent) and the slime is taken
		// along, five minutes at most, ten minutes between two and three in an order. 35 of the 49 runs with no ball after the
		// slime phase's one search had met a slime below y 40 earlier in the run; only the gold (M3.3) gave way to one, every
		// 30 s through kitGivesWay and the route's piece, and that stays as it is
		if (exec instanceof Alto.Run run && !run.slimeRun() && !run.food() && !run.home() && slimeWayWanted(p, now)) {
			exec.stop();
			slimeWays++;
			slimeWayNext = now + SLIME_WAY_GAP;
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@slime", 1, null, 0, List.of(), "a slime on the way");
			stepSince = now;
			exec = Alto.slimeOnWay();
			Exchange.emit("obtain", "action", "step", "step", "a slime on the way", "way", "slime_on_way", "phase", ObtainRoute.phase(),
				"n", slimeWays, "x", p.getBlockX(), "y", p.getBlockY(), "z", p.getBlockZ());
		}
		if (exec == null) {
			// the first round of the scan has to be in, or every block counts as far away
			if (BlockScan.age() == Long.MAX_VALUE) return false;
			// and the round of this place, after a teleport or a respawn far off (it went for oak in a birch forest it had not
			// looked at yet)
			if (!BlockScan.covers(p.blockPosition(), 64)) {
				if (scanWaitFrom == 0) scanWaitFrom = now;
				if (now - scanWaitFrom < 8000) { Follow.stand(); return false; }
			} else scanWaitFrom = 0;
			// a furnace that still holds what a smelt put in: emptied first, near or not (it is the buddy's own)
			if (furnaceFull != null && furnaceFull.distSqr(p.blockPosition()) < 64 * 64 && !badStation(furnaceFull)
					&& "furnace".equals(ObtainSteps.id(p.level().getBlockState(furnaceFull)))) {
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "furnace", 1, null, 0, List.of(), "empty the furnace");
				stepSince = now;
				exec = new ObtainSteps.Empty(furnaceFull);
				Exchange.emit("obtain", "action", "step", "step", "empty the furnace", "way", "empty");
				return exec.tick(mc, p, now) == ObtainSteps.Result.RUN;
			}
			blocked.values().removeIf(until -> until < now);
			tooDeep.values().removeIf(until -> until < now);
			ObtainPlan.Plan plan = ObtainPlan.plan(item, count, new GameHave(p));
			// what the rest of the plan will mine: taken on the way when it lies open in reach (ObtainSteps.Mine)
			{
				java.util.Set<String> later = new java.util.HashSet<>();
				for (ObtainPlan.Step x : plan.steps()) if (x.act() == ObtainPlan.Act.MINE) later.addAll(x.sources());
				later.removeIf(b -> !BlockScan.ore(b));
				wantedLater = later;
			}
			if (!plan.ok()) {
				// a way left alone for a while may be the only one: those tried again first, a few times, before giving up
				if (!blocked.isEmpty() && retries < 8) {
					if (now < retryAt) { Follow.stand(); return false; }
					retries++;
					retryAt = now + 15_000;
					Exchange.emit("obtain", "action", "no way now", "item", item, "why", plan.missing(), "blocked", new ArrayList<>(blocked.keySet()), "retry", retries);
					blocked.clear();
					fails.clear();
					return false;
				}
				Exchange.emit("obtain", "action", "gives up", "item", item, "why", plan.missing());
				giveUp("no way: " + plan.missing());
				return false;
			}
			ObtainPlan.Step s = plan.next();
			if (s == null) { done(p); return false; }
			// the gear gate of where this step takes it: what the kit lacks first, by steps of a safer kind
			GameHave gh = new GameHave(p);
			gh.kit = true;
			ObtainKit.Need food = ObtainKit.hungry(p, gh);
			if (food != null) {
				ObtainPlan.Plan fp = ObtainPlan.planAny(food.any(), food.count(), gh);
				if (fp.ok() && fp.next() != null) {
					if (kitNoted.add("food@" + steps)) Exchange.emit("obtain", "action", "kit", "need", food.name(), "food", p.getFoodData().getFoodLevel());
					s = fp.next();
				}
			}
			// a bed while sheep are about and it has none: a night skipped in it is a night not spent in a hole
			if (!ObtainSafe.hasBed(p) && gh.dim() == Nature.Dim.OVERWORLD && !ObtainSafe.needsShelter(p)) {
				double sheep = gh.nearMob("sheep");
				if (sheep >= 0 && sheep < 40) {
					ObtainPlan.Plan bp = ObtainPlan.planAny(VanillaData.tag("item", "beds"), 1, gh);
					ObtainPlan.Step b = bp.ok() ? bp.next() : null;
					if (b != null && ObtainKit.of(b, gh.dim()) == ObtainKit.Danger.SURFACE) {
						if (kitNoted.add("bed@" + steps)) Exchange.emit("obtain", "action", "kit", "need", "bed", "sheep", Math.round(sheep));
						s = b;
					}
				}
			}
			// a piece of armour the iron in the bag pays for, first, whatever the step: then the rest of the kit
			{
				ObtainKit.Need a = ObtainKit.affordableArmour(gh);
				if (a != null) {
					ObtainPlan.Plan ap = ObtainPlan.planAny(a.any(), 1, gh);
					ObtainPlan.Step k = ap.ok() ? ap.next() : null;
					if (k != null && ObtainKit.of(k, gh.dim()) == ObtainKit.Danger.SURFACE) {
						if (kitNoted.add(a.name() + "@" + steps)) Exchange.emit("obtain", "action", "kit", "need", a.name(), "for", "now", "before", s.toString());
						s = k;
					}
				}
			}
			// all the kit lacks in one plan first: the gathering for every piece in one go (one mine for all the armour's iron)
			{
				ObtainKit.Danger d = ObtainKit.of(s, gh.dim());
				List<ObtainKit.Need> all = ObtainKit.missingAll(d, gh);
				if (all.size() > 1) {
					ObtainPlan.Plan kp = ObtainPlan.planAll(all.stream().map(ObtainKit.Need::any).toList(), all.stream().map(ObtainKit.Need::count).toList(), gh);
					ObtainPlan.Step k = kp == null ? null : kp.next();
					if (k != null && ObtainKit.of(k, gh.dim()).ordinal() < d.ordinal()) {
						if (kitNoted.add("all@" + steps)) Exchange.emit("obtain", "action", "kit", "need", all.stream().map(ObtainKit.Need::name).toList(), "for", d.name().toLowerCase(), "before", s.toString());
						s = k;
					}
				}
			}
			for (int i = 0; i < 6; i++) {
				ObtainKit.Danger d = ObtainKit.of(s, gh.dim());
				ObtainKit.Need need = ObtainKit.missing(d, gh);
				if (need == null) break;
				ObtainPlan.Plan kp = ObtainPlan.planAny(need.any(), need.count(), gh);
				ObtainPlan.Step k = kp.ok() ? kp.next() : null;
				// on the surface a surface step is fine for the kit (the stone sword is a craft there, as safe as the step)
				int kd = k == null ? 0 : ObtainKit.of(k, gh.dim()).ordinal();
				// a way for the kit as dangerous as the step only because the one it saw lies deep (deepslate iron beside it, where
				// iron is had higher up too): that way out for ten minutes, and the plan again, for the same thing the safe way. It
				// gave the whole order up three times over such iron
				if (k != null && (kd > d.ordinal() || kd == d.ordinal() && d != ObtainKit.Danger.SURFACE) && (k.act() == ObtainPlan.Act.MINE || k.act() == ObtainPlan.Act.KILL)
						&& tooDeep.size() < 12 && tooDeep.putIfAbsent(k.way(), now + 600_000) == null) {
					Exchange.emit("obtain", "action", "kit the safe way", "need", need.name(), "not", k.toString());
					i--;
					continue;
				}
				if (k == null || kd > d.ordinal() || kd == d.ordinal() && d != ObtainKit.Danger.SURFACE) {
					if (kitNoted.add(need.name())) Exchange.emit("obtain", "action", "kit unmet", "need", need.name(), "for", d.name().toLowerCase(), "why", kp.ok() ? "it would take a step as dangerous" : kp.missing());
					// never into the deep without its kit: a way blocked for a while left the armour unmet, and it went down to y 8
					// without it. The blocked ways once more, three times, then the order is given up: rather no item than a death
					if (d.ordinal() >= ObtainKit.Danger.DEEP.ordinal()) {
						if (now < kitRetryAt) { Follow.stand(); return false; }
						if (++kitUnmet > 3) {
							Exchange.emit("obtain", "action", "gives up", "item", item, "why", "the kit for the " + d.name().toLowerCase() + ": " + need.name());
							giveUp("no safe way: the kit for the " + d.name().toLowerCase() + " lacks " + need.name());
							return false;
						}
						Exchange.emit("obtain", "action", "kit again", "need", need.name(), "for", d.name().toLowerCase(), "try", kitUnmet, "blocked", new ArrayList<>(blocked.keySet()));
						blocked.clear();
						fails.clear();
						kitNoted.remove(need.name());
						kitRetryAt = now + 15_000;
						return false;
					}
					break;
				}
				kitUnmet = 0;
				if (kitNoted.add(need.name() + "@" + steps)) Exchange.emit("obtain", "action", "kit", "need", need.name(), "count", need.count(), "for", d.name().toLowerCase(), "before", s.toString());
				s = k;
			}
			// a station it placed and this step does not use: taken along first
			String usesStation = s.recipe() == null ? null : s.act() == ObtainPlan.Act.SMELT ? "furnace" : s.act() == ObtainPlan.Act.CRAFT && !s.recipe().small() ? "crafting_table" : null;
			for (Map.Entry<BlockPos, String> e : new ArrayList<>(placed.entrySet())) {
				boolean gone = !e.getValue().equals(ObtainSteps.id(p.level().getBlockState(e.getKey())));
				if (gone) { placed.remove(e.getKey()); continue; }
				if (e.getValue().equals(usesStation) && e.getKey().distSqr(p.blockPosition()) < 12 * 12) continue;
				placed.remove(e.getKey());
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, e.getValue(), 1, null, 0, List.of(), "pick up");
				stepSince = now;
				exec = new ObtainSteps.Retrieve(e.getKey(), e.getValue(), p);
				Exchange.emit("obtain", "action", "step", "step", "pick up the " + e.getValue(), "way", "pickup:" + e.getValue());
				return exec.tick(mc, p, now) == ObtainSteps.Result.RUN;
			}
			// a step on the surface while it is deep underground: a stair of its own up to the sky first, never a walk through
			// the caves (it went after cows from y 33 through a lush cave without armour, and a skeleton there killed it)
			// at night not up among the monsters: shut in down here until the morning
			if (wantsSurface(s, p) && ObtainSafe.night(p.level()) && ObtainSafe.kitArmour(p) < 15) {
				ObtainSafe.Shelter sh = new ObtainSafe.Shelter();
				sh.tillMorning = true;
				exec = sh;
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@shelter", 1, null, 0, List.of(), "shelter");
				stepSince = now;
				Exchange.emit("obtain", "action", "step", "step", "the morning down here, then " + s, "way", "shelter", "y", p.getBlockY());
				return exec.tick(mc, p, now) == ObtainSteps.Result.RUN;
			}
			if (wantsSurface(s, p) && now - upFailedAt > 300_000) {
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@sky", 1, null, 0, List.of(), "up to the surface");
				stepSince = now;
				exec = new ObtainSteps.DigOut(p);
				Exchange.emit("obtain", "action", "step", "step", "up to the surface for " + s, "way", "digout", "y", p.getBlockY());
				return exec.tick(mc, p, now) == ObtainSteps.Result.RUN;
			}
			// food for the kit or a meal: AltoClef's food task, which looks for every kind at once and moves on to new ground
			// (the buddy's own hunt went after chickens alone, round and round one place)
			// and blaze rods and ender pearls: AltoClef's catalogue, the way to them and the camp included
			if (Alto.forFood(s, item) || Alto.forCatalogue(s)) {
				boolean eat = Alto.forFood(s, item);
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, eat ? "@food" : "@alto:" + s.item(), s.count(), null, 0, List.of(), eat ? "food by AltoClef" : "by AltoClef");
				stepSince = now;
				steps++;
				exec = eat ? Alto.food(Math.max(20, s.count() * 6.0)) : Alto.get(s.item(), s.count());
				Exchange.emit("obtain", "action", "step", "step", (eat ? "food" : s.item()) + " by AltoClef, for " + s, "way", eat ? "alto:food" : "alto:get");
				return exec.tick(mc, p, now) == ObtainSteps.Result.RUN;
			}
			step = s;
			stepSince = now;
			steps++;
			exec = ObtainSteps.of(s, p);
			Exchange.emit("obtain", "action", "step", "step", s.toString(), "way", s.way(), "left", plan.steps().size());
			if (exec == null) { fail(s, "no step made for " + s.act()); return false; }
		}
		// a mine under way and iron in the bag now for a piece of armour it lacks: the mine ends here, and the kit makes the
		// piece first (a mine for thirty raw iron went on with six in the bag and no shield)
		if (exec instanceof ObtainSteps.Mine && now >= armourLook) {
			armourLook = now + 2000;
			ObtainKit.Need a = ObtainKit.affordableArmour(new GameHave(p));
			// once a piece: the mine for its coal is a mine too, and was stopped every two seconds
			if (a == null) armourFor = null;
			if (a != null && !a.name().equals(armourFor)) {
				armourFor = a.name();
				Exchange.emit("obtain", "action", "stops for armour", "need", a.name(), "step", step == null ? "" : step.toString());
				exec.stop();
				exec = null;
				step = null;
				return true;
			}
		}
		ObtainSteps.Result r = exec.tick(mc, p, now);
		return end(r, p);
	}

	/** The whole order by Soprano; three ends of its task without the item and the order is given up. */
	private static boolean whole(Minecraft mc, LocalPlayer p, long now) {
		// (steering 212) an order from a stocked base: the loadout of its deepest leg from the base's chests first, before
		// deepOrder fixes the route's first phase from the bag, so the route begins from the packed bag. Before the night's
		// hole too: at night it was dug in the base's floor, and the pass waited for the morning
		// (order-ui: the pass, the question of a safe way, the brew and the portal wait for the way home first, homeFirstTick)
		if (packPending && !homeFirst) {
			Boolean pr = packTick(mc, p, now);
			if (pr != null) return pr;
		}
		// (the autopilot's no_safe_way) once the pass has looked into the base's chests, and before the brew and the portal at home:
		// an order whose only way is one the buddy keeps off (a bastion's template, a village's potatoes, a plant whose own item
		// never drops) ends here, given up alive with its reason, where it went on until stopped from outside. Asked once an order
		if (!safeWayAsked && !homeFirst) {
			safeWayAsked = true;
			String none = Alto.noSafeWay(item, count, p);
			if (none != null) {
				Exchange.emit("obtain", "action", "gives up", "item", item, "why", none);
				giveUp("no safe way: " + none);
				return false;
			}
		}
		// and after the pass the fire resistance brewed at the base's stand, before the order sets out (base_brew_home)
		if (brewPending && !homeFirst) {
			Boolean br = brewTick(mc, p, now);
			if (br != null) return br;
		}
		// and the portal made at home when none stands there (base_portal_cast), last before the order sets out
		if (portalPending && !homeFirst) {
			Boolean pt = portalTick(mc, p, now);
			if (pt != null) return pt;
		}
		// the night without a bed: Soprano's own night is a bed (its evening's wool and bed, SleepThroughNightsTask), and
		// where it has none by sunset, or its bed would not take it (put down where it had no room, then left behind), it
		// worked the night on the surface in its clothes: three creepers, zombies and skeletons killed it with three pieces
		// of iron on. Then the buddy's own hole until the morning (ObtainSafe.Shelter)
		if (exec instanceof ObtainSafe.Shelter sh) {
			ObtainSteps.Result sr = sh.tick(mc, p, System.currentTimeMillis());
			if (sr == ObtainSteps.Result.RUN || sr == ObtainSteps.Result.WAIT) return sr == ObtainSteps.Result.RUN;
			// (the autopilot's shelter_none_go_on) no way to shelter here: the order goes on, and no new hole till it may look again
			if (sh.noWay) {
				shelterGaveUpAt = p.blockPosition().immutable();
				shelterGaveUpTime = now;
			}
			// (night_route_m34) the wait for the morning said with its minutes
			if (sh == nightWait) nightWaitEnded(p, now, sh.noWay);
			// a hole that ends the moment it starts is not tried again for a game minute: it started and ended forty times a
			// second, a hole for the night that said "morning" at once; what differed is told
			if (now - holeStarted < 2000) {
				holeOffUntil = now + 60_000;
				Exchange.emit("obtain", "action", "hole ended at once", "needs", ObtainSafe.needsShelter(p), "deep", ObtainSafe.deepUnder(p),
					"night", ObtainSafe.night(p.level()), "armour", p.getArmorValue(), "bed", ObtainSafe.hasBed(p),
					"time", Math.floorMod(p.level().getOverworldClockTime(), 24000L));
			}
			exec = null;
			step = null;
			return true;
		}
		// (shelter_none_go_on) the day, or a world without the night's need: the give-up is over
		if (shelterGaveUpAt != null && !ObtainSafe.needsShelter(p)) shelterGaveUpAt = null;
		// (night_route_m34) and a wait's give-up for want of a way to shut in: over with the dark, the next night waits again
		if (nightWaitGaveUpAt != null && !dark(p)) nightWaitGaveUpAt = null;
		if (now >= holeOffUntil && holeNight(p) && !inMenuNow(p) && shelterLooksAgain(p, now)) {
			holeStarted = now;
			if (exec != null) exec.stop();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@shelter", 1, null, 0, List.of(), "shelter");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			ObtainSafe.Shelter night = new ObtainSafe.Shelter();
			// (shelter_none_go_on: this hole may give up where no way to shelter is left, the order's step then)
			night.mayGiveUp = true;
			exec = night;
			// a bed in the bag here was set aside for tonight (Alto.bedTonight, the autopilot's bed_failed_hole): Soprano lay in a
			// bed and the night did not pass (the others on the server awake) or it was woken. The step said "no bed" with a red
			// bed in the bag, two nights in a row (29 Nov 2026); "route" says whether the night route shut it in at any armour
			boolean bedAside = ObtainSafe.hasBed(p);
			Exchange.emit("obtain", "action", "step", "step", bedAside ? "shelter for the night, Soprano's bed did not end this night"
				: "shelter for the night, Soprano has no bed", "way", "shelter", "armour", p.getArmorValue(), "hp", p.getHealth(),
				"bed", bedAside, "route", routeNightStretch(p));
			return true;
		}
		// badly hurt with next to nothing to eat and the night out there: a hole till the morning before any walk for food,
		// bed or no bed. poisoned by a witch to under one heart with two points of food in the bag, it went up from y -11 at
		// dusk for food and skeletons shot it on the way. on normal the hunger stops at half a heart, the night does not
		if (now >= holeOffUntil && p.getHealth() < 8 && Alto.foodScore(false) < 4 && ObtainSafe.night(p.level())
				&& p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD) && !inMenuNow(p)) {
			holeStarted = now;
			if (exec != null) exec.stop();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@shelter", 1, null, 0, List.of(), "shelter");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			ObtainSafe.Shelter sh = new ObtainSafe.Shelter();
			sh.tillMorning = true;
			exec = sh;
			Exchange.emit("obtain", "action", "step", "step", "a hole till the morning: hurt, nothing to eat, the night out there", "way", "shelter", "hp", p.getHealth());
			return true;
		}
		// (29 Nov 2026) a turn home for gold on an order from a base, out of the nether: a golden piece from the base's chests
		// before the food and the order. After the night's rules, as the store
		if (goldPending && p.level().dimension().equals(Level.OVERWORLD) && !(exec instanceof Alto.Run turnHome && turnHome.home())) {
			Boolean gt = goldTick(mc, p, now);
			if (gt != null) return gt;
		}
		// (base_store_home) the order's count back by the bed with nobody to hand it to: into the base's chests before done.
		// After the night's rules above, which may stop it for the hole; it begins again after them
		if (storePending) return storeTick(mc, p, now);
		// (base_give_back) then what the order took and did not use, before its end
		if (returnPending) return returnTick(mc, p, now);
		// (fly_line) the order given up on its line: home to the base's bed, then the end
		if (lineHome != null) return lineHomeTick(mc, p, now);
		// (fly_second_line) the first line saw nothing: home, the rockets, the wait for the second line
		if (secondHome != null) return secondTick(mc, p, now);
		// (order-ui) an asked order confirmed away from its base: home to the bed first, after the night's rules above
		if (homeFirst) return homeFirstTick(mc, p, now);
		// (steering 212) the count in the bag and the way out of the nether behind it: home to the base's bed before done
		if (homeHolds(p)) return homeTick(mc, p, now);
		// a walk home whose goods are gone (none left in the bag, or a death): the order again, and the walk dropped is a try
		// of the walk home, so that a get, a walk and a loss do not go round for ever
		if (exec instanceof Alto.Run hr && hr.baseHome()) {
			exec.stop();
			exec = null;
			step = null;
			homeTry(p, "the goods are gone", "the walk home dropped");
			if (finished(p)) return finish(p);
		}
		// a boat first where much water lies ahead (Alto.wantsBoat), or food (Alto.wantsFood), then the order again
		if (exec instanceof Alto.Run b && (b.boat() || b.food() || b.kit() || b.home())) {
			// (food_top_deep) the top-up's food run ends after ObtainRoute.TOP_UP_MS with what the bag holds, unless hurt with
			// nothing to eat: the obsidian goes on below
			if (b.food() && ObtainRoute.topUpRunOver(now) && !hurtAndNoFood(p)) {
				Exchange.emit("obtain", "action", "food top-up over", "why", "six minutes of the food run before the obsidian",
					"food", Alto.foodScore(true), "y", p.getBlockY());
				foodTriedAt = now;
				ObtainRoute.foodRunEnded();
				exec.stop();
				exec = null;
				step = null;
				return true;
			}
			// (the autopilot's food_one_trip, a fix of 13 Nov 2026: the night on the deep stretch with no bed is spent in the mine,
			// not up in a hole or among the night's monsters: a food run under way gives way, unless the buddy is hurt with
			// nothing to eat, and the order goes on down; the rest of the food the next morning, Alto.deepNight)
			if (b.food() && Alto.deepNight(p) && !hurtAndNoFood(p)) {
				Exchange.emit("obtain", "action", "food run gives way", "why", "night on the deep stretch with no bed: down into the mine (food_one_trip)",
					"food", Alto.foodScore(true), "y", p.getBlockY());
				foodTriedAt = now;
				// (food_top_deep) a top-up cut by the night is spent too: its clock would end the next food run at once
				ObtainRoute.foodRunEnded();
				exec.stop();
				exec = null;
				step = null;
				return true;
			}
			// (food_boat, a fix of 22 Nov 2026) a food run that keeps turning back from the sea gives way to the boat: the boat's
			// check came only after the food step, and a food run under way was ticked here and returned, so the boat of attempt
			// 97 never came (box 1 t3 heel-191-mc1 r4: one island circled for 46 game minutes, the sea turned back from 11 times,
			// the food bar at 5 with nothing in the bag)
			// (22 Nov 2026, look 219) only after real turn-backs from the sea (LandFinder): wantsBoat's water on the path or ahead
			// alone fired at once at a swamp start, two seconds into a food run that had turned back from nothing
			if (b.food() && now - boatTriedAt > 600_000
					&& adris.altoclef.util.helpers.LandFinder.steersSince(p.level().getGameTime() - 6000) >= 2 && Alto.wantsBoat(p)) {
				exec.stop();
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:boat", 1, null, 0, List.of(), "a boat by Soprano");
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				exec = Alto.boat();
				Exchange.emit("obtain", "action", "step", "step", "a boat by Soprano, for the water ahead: the food run turned back from the sea", "way", "soprano:boat");
				return true;
			}
			// a piece of the kit gives way to food when it is hurt or hungry with nothing to eat: at 9 hp it went on for the
			// leggings with an empty bag, never healed (no food, so the bar stayed under 18) and spiders killed it at night; the
			// piece is asked again after the meal, not counted as failed
			// (not waiting for a quiet spot: in a cave there is none, and it sat at 3 hp with monsters about for fifteen game
			// minutes until a skeleton finished it; Soprano's own mob defense keeps it while it looks for food)
			if (b.kit() && hurtAndNoFood(p) && now - foodTriedAt > 180_000) {
				exec.stop();
				exec = null;
				step = null;
				return true;
			}
			// (the autopilot's base_portal_cast) a piece of the route under way with the buddy out of the overworld: the route is
			// behind, and the order goes on from where the buddy is. A step to the base's chest after the portal at home walked
			// through that portal, and the piece (48 cobblestone) went on in the nether for 18 minutes till the stall, the order
			// never begun there (smoke of 29 Nov 2026, lane t2)
			if (b.kit() && ObtainRoute.pieceBehind(b.routePiece(), Alto.basePortalOn(), p.level().dimension().equals(Level.OVERWORLD))) {
				Exchange.emit("obtain", "action", "piece gives way", "piece", b.detail(), "why", "out of the overworld: the route is behind, the order goes on from here");
				ObtainRoute.out();
				exec.stop();
				exec = null;
				step = null;
				return true;
			}
			// (12 Nov 2026, the goudslijm smoke: a piece runs up to 40 minutes and only the check above broke into it. the shield
			// wore out mid "kit gold" with its makings in the bag, and a creeper's blast at full health killed twice; the food
			// floor and a slime met on the way never got their turn. every 30 s a piece now gives way to a shield, food or the
			// route's slime ball; it is asked again after, not counted as failed)
			if (b.kit() && now - kitLookAt >= 30_000) {
				kitLookAt = now;
				String why = kitGivesWay(p, now, b);
				if (why != null) {
					Exchange.emit("obtain", "action", "piece gives way", "piece", b.detail(), "why", why);
					exec.stop();
					exec = null;
					step = null;
					return true;
				}
			}
			ObtainSteps.Result br = exec.tick(mc, p, now);
			if (br == ObtainSteps.Result.RUN || br == ObtainSteps.Result.WAIT) return br == ObtainSteps.Result.RUN;
			// a piece of the kit that came is followed by the next at once; one that did not come is not asked again for ten
			// game minutes, and the other pieces go on meanwhile: a wait after the shield had come sent it down to the diamonds
			// in its clothes for ten minutes, where a creeper and skeletons killed it
			if (b.food()) { foodTriedAt = now; ObtainRoute.foodRunEnded(); }
			else if (b.home()) {
				homeTriedAt = now;
				foodAfterHome = p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
				// (29 Nov 2026) out of the nether after the last turn for gold with none to take at a base: given up here, alive
				if (foodAfterHome && !goldPending && ObtainKit.goldGivesUp(goldTurns, !Alto.wantsGold(p))) {
					exec.stop();
					exec = null;
					step = null;
					return goldGiveUp(p, "nothing golden worn after " + goldTurns + " turns home for gold");
				}
			}
			else if (b.kit()) { Alto.Run next = Alto.kit(p, now); if (br == ObtainSteps.Result.FAIL || next != null && next.detail().equals(b.detail())) Alto.kitFailed(b, now); }
			else boatTriedAt = now;
			exec.stop();
			exec = null;
			step = null;
			return true;
		}
		// between two steps too, not only every five seconds of the whole order: the whole order started in the second
		// between two pieces of the kit went straight for diamonds it saw at y -8, by a cave spiders' spawner, without its
		// armour, and it died running from them through lava
		boolean between = exec == null;
		// a frame half built is finished before the food run: a spider held the run back until the frame stood half up, and
		// then it took the buddy off it (attempt 225). the moment the frame is whole the checks run at once, so the food
		// comes before the walk in and not after it
		boolean midFrame = Alto.frameUnderWay();
		boolean frameWhole = wasMidFrame && !midFrame;
		wasMidFrame = midFrame;
		if (between || exec instanceof Alto.Run && (now >= boatLook || frameWhole)) {
			boatLook = now + 5000;
			// in the nether with little to eat, or without gold: home first (Alto.wantsHome): a blaze fight is
			// what eats it. one that did not get home is not asked again for three minutes, and the food search there is what is left
			// the golden piece from the bag on before anything else (the helmet over good boots, steering 217): the piglins turn on
			// the buddy the moment nothing golden is worn
			if (now - goldTriedAt > 20_000 && Alto.wantsSpareGold(p)) {
				goldTriedAt = now;
				if (exec != null) exec.stop();
				String what = "the " + Alto.goldInBag(p).replace('_', ' ');
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:gold", 1, null, 0, List.of(), what);
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				exec = Alto.spareGold(p);
				Exchange.emit("obtain", "action", "step", "step", what + " on, nothing golden was worn", "way", "soprano:gold");
				return true;
			}
			// for food (not for gold) it waits while foes are in sight or it burns, unless the bag is all but empty: begun at
			// 35 points in a crowd of blazes, the home run took the fight off them (whose own retreat breaks their sight), the
			// mob defense then ran 24 blocks in the open, burning, past two skeletons, and it burned to death at 10 hp. out of
			// their sight, which is where the fight's retreat ends, the run begins
			// (and not for food with the order one short: six rods of seven, home through the portal for food, and a skeleton
			// shot it on the food run in the overworld, attempt 200. the last one first, unless the bag is all but empty)
			// (and for gold the same: the golden helmet worn through at nine rods of ten, the trip home for gold left the blaze
			// fight's corner under fire and the buddy burned on the way with all ten in the bag, the blazeroom drill, 4 Nov 2026;
			// the last one first with or without gold)
			// (and never with the whole order in the bag: the route's exit is the way home then, with its own portal, the frames it
			// passed over and its stall rules; with nine rods of nine and 11 points the home run took over from the exit and walked
			// to a frame the exit had passed over, 10 minutes and 159 searches "no path" till the stall, box 3 heel-232-mc3 r3)
			boolean lastOne = lastOneFirst(count, ObtainSteps.count(p, item), Alto.foodScore(false));
			if (!lastOne && now - homeTriedAt > 180_000 && Alto.wantsHome(p) && homeIsSafe(p)) {
				// (29 Nov 2026) a turn for gold: on an order from a base the base's chests give a golden piece after it
				// (goldTick); past ObtainKit.GOLD_TURNS the order is given up. The glowstone run went in and out of the
				// base's portal 47 times in 40 minutes, home for gold, food, in again, with no gold anywhere on the way
				boolean forGold = Alto.wantsGold(p);
				if (forGold) {
					ObtainKit.GoldTurn turn = ObtainKit.goldTurn(goldTurns, homeBed != null);
					if (turn == ObtainKit.GoldTurn.GIVE_UP) return goldGiveUp(p, "nothing golden worn after " + goldTurns + " turns home for gold");
					goldTurns++;
					goldPending = turn == ObtainKit.GoldTurn.HOME_TO_THE_CHESTS;
					save();
				}
				if (exec != null) exec.stop();
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:home", 1, null, 0, List.of(), "home for food by Soprano");
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				exec = Alto.homeForFood();
				String why = forGold ? "home for gold, nothing golden worn" : "home for food, " + Alto.foodScore(false) + " points in the bag";
				Exchange.emit("obtain", "action", "step", "step", why, "way", "soprano:home", "turn", forGold ? goldTurns : 0);
				return true;
			}
			// and home, the food run at once, before the order takes it straight back through the portal: the sky rule may not
			// hold by a portal under the ground, and the monsters there are Soprano's mob defense's (see the kit's food above)
			if (foodAfterHome && p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
				foodAfterHome = false;
				if (exec != null) exec.stop();
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:food", 1, null, 0, List.of(), "food by Soprano");
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				exec = Alto.foodRun(p, Alto.foodUnits(p));
				Exchange.emit("obtain", "action", "step", "step", "food by Soprano after coming home, " + Alto.foodScore(true) + " points in the bag", "way", "soprano:food");
				return true;
			}
			// food before the kit: with the kit first it never got round to food while pieces were left. but not before a spare
			// shield made from the bag while the one in hand is at its last uses (Alto.spareShieldFirst), unless hungry now
			boolean shieldFirst = deepOrder(p) && !hurtAndNoFood(p) && Alto.spareShieldFirst(p, now);
			// (and at night only when it must: under the nether's reserve, or hungry and hurt now. a food run in the dark dug
			// from the surface to y -29 after a cow, into a cave of zombies, skeletons and an enderman, and died there,
			// attempt 183, as 166 and 159 before it; the morning, or the animals on the way, bring the rest)
			boolean foodNow = foodNow(p);
			if (!shieldFirst && foodNow && (!midFrame || hurtAndNoFood(p)) && now - foodTriedAt > 180_000 && Alto.wantsFood(p)
					&& (ObtainSafe.foes(p).isEmpty() || hurtAndNoFood(p))) {
				if (exec != null) exec.stop();
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:food", 1, null, 0, List.of(), "food by Soprano");
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				// (to NETHER_FOOD for an order into the nether, while still in the overworld: in a fortress the blazes' fire keeps it
				// healing, and healing at a full bar eats; 52 points went in forty real seconds there, and the food search that
				// followed in the nether ended in lava)
				exec = Alto.foodRun(p, Alto.foodUnits(p));
				Exchange.emit("obtain", "action", "step", "step", "food by Soprano, " + Alto.foodScore(true) + " points in the bag", "way", "soprano:food",
					"to", Alto.foodUnits(p));
				return true;
			}
			// food on the way is Soprano's take-along now (Alto.takeAlongFood): an animal in sight is weighed like an ore
			// the kit for the deep first, for an order whose way goes down there (Alto.kit); a piece that did not come is not
			// asked again for ten minutes, so a piece it cannot get holds nothing up for good
			// (and never in a blaze fight: the blazes are no foes to that list, ObtainSafe.blazesAbout)
			if (deepOrder(p) && (between || ObtainSafe.foes(p).isEmpty()) && !ObtainSafe.blazesAbout(p)) {
				Alto.Run k = Alto.kit(p, now);
				// with the whole order under way only armour and the shield break into it: a stock (blocks, torches, a table) waits
				// for the order's own end. its portal's mold took the cobblestone under the kit's 48, the kit stopped the portal
				// for cobblestone every five seconds, and round it went
				if (k != null && exec instanceof Alto.Run run && run.detail().startsWith("AltoClef: get ")
						&& !k.detail().startsWith("AltoClef: equip ") && !k.detail().contains("spare shield")) k = null;
				// (night_route_m34, on since 27 Nov 2026) a surface piece of the portal's phase in the dark waits shut in for the morning
				if (k != null && routeNight(p) && nightWait(p, now, Alto.nightPiece(k, p, hurtAndNoFood(p)))) return true;
				if (k != null) {
					if (exec != null) exec.stop();
					step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:kit", 1, null, 0, List.of(), "kit by Soprano");
					stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
					exec = k;
					Exchange.emit("obtain", "action", "step", "step", "the kit for the deep by Soprano: " + k.detail(), "way", "soprano:kit");
					return true;
				}
			}
			if (now - boatTriedAt > 600_000 && Alto.wantsBoat(p)) {
				if (exec != null) exec.stop();
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:boat", 1, null, 0, List.of(), "a boat by Soprano");
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				exec = Alto.boat();
				Exchange.emit("obtain", "action", "step", "step", "a boat by Soprano, for the water ahead", "way", "soprano:boat");
				return true;
			}
		}
		if (!(exec instanceof Alto.Run)) {
			// (night_route_m34, on since 27 Nov 2026) after the portal phase's last piece the whole order walks or climbs to the portal's site and
			// builds the frame under the sky ("Going to nether"): begun in the dark, it waits shut in for the morning too
			// (portal_walk_night) not for the few steps to the base's own standing portal
			if (ObtainRoute.phase() == ObtainRoute.M3_4 && routeNight(p) && !portalWalkGoes(p) && nightWait(p, now, ObtainRoute.PORTAL_WALK)) return true;
			if (exec != null) exec.stop();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:" + item, count, null, 0, List.of(), "by Soprano");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			steps++;
			exec = Alto.whole(item, count);
			Exchange.emit("obtain", "action", "step", "step", "the whole order by Soprano", "way", "soprano:get", "item", item, "count", count);
		}
		// (fly_scout, off) the autopilot wanders for a block that grows in some biomes only: from a base, the packed elytra may
		// take the buddy to look for one (FlyHome's scout; with fly_line, off, along the order's line); the autopilot is held
		// meanwhile
		if (homeBed != null && FlyHome.scoutBegins(p, homeBed)) return true;
		ObtainSteps.Result r = exec.tick(mc, p, now);
		if (r == ObtainSteps.Result.RUN || r == ObtainSteps.Result.WAIT) return r == ObtainSteps.Result.RUN;
		String why = exec.why();
		exec.stop();
		exec = null;
		step = null;
		if (finished(p)) return finish(p);
		// (steering 212) the count in the bag away from the base: the home branch next tick, not a try of the order's task
		if (homeHolds(p)) return true;
		if (++sopranoEnds >= 3) {
			Exchange.emit("obtain", "action", "gives up", "item", item, "why", "Soprano's task ended three times without it" + (why == null ? "" : ": " + why));
			giveUp("Soprano did not get " + item + (why == null ? "" : ": " + why));
			return false;
		}
		Exchange.emit("obtain", "action", "soprano again", "item", item, "why", why == null ? "its task ended" : why, "try", sopranoEnds);
		return true;
	}

	/**
	 * The night on the surface without a bed and without iron armour, from before sunset; a thunderstorm is night as well.
	 */
	private static long holeStarted, holeOffUntil;

	/**
	 * (the autopilot's shelter_none_go_on, a fix of 14 Nov 2026, on) where and when the night's hole last gave up for want of a
	 * way (ObtainSafe.Shelter.noWay), on the whole order's clock; null while none is given up. A live look at the test heel: a
	 * night start with an empty bag on frozen-ocean ice waited in the open 6 minutes, and after a creeper's run of 24 blocks the
	 * shelter never searched again on the new ground.
	 */
	private static BlockPos shelterGaveUpAt;
	private static long shelterGaveUpTime;

	/**
	 * (shelter_none_go_on) the night's hole may start: none given up, or the given-up one may look again (DigIn.lookAgain: the
	 * bag holds blocks or logs enough, or the buddy is 16 or more off where it last searched, 30 s after at the soonest).
	 */
	private static boolean shelterLooksAgain(LocalPlayer p, long now) {
		if (shelterGaveUpAt == null) return true;
		double moved = Math.sqrt(p.blockPosition().distSqr(shelterGaveUpAt));
		int have = ObtainSafe.blocksOrLogs(p);
		if (!DigIn.lookAgain(now, shelterGaveUpTime, moved, have)) return false;
		Exchange.emit("obtain", "action", "shelter", "what", "looks again", "why", have >= DigIn.BLOCKS_FIRST_UNDER ? "blocks or logs in the bag" : "away from where it gave up",
			"blocks", have, "moved", Math.round(moved), "s", (now - shelterGaveUpTime) / 1000);
		shelterGaveUpAt = null;
		return true;
	}

	/** Night or a thunderstorm in the overworld: the hours the surface belongs to the monsters. */
	static boolean dark(LocalPlayer p) {
		if (!p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return false;
		long t = Math.floorMod(p.level().getOverworldClockTime(), 24000L);
		return p.level().isThundering() || t >= 11520 && t < 23300;
	}

	/**
	 * (night_route_m34, on since 27 Nov 2026) The route's last stretch to the nether, where the night's rules hold whatever the armour
	 * (ObtainRoute.nightStretch): the order walks the route at M3.3b or M3.4, in the overworld, with no bed for tonight
	 * (Alto.bedTonight) and no slime search under way. No clock here: the night's hole reads its own (ObtainSafe.needsShelter,
	 * the night from 11500 till 1000).
	 */
	static boolean routeNightStretch(LocalPlayer p) {
		boolean on = Alto.nightRouteOn();
		if (!on) return false;
		boolean slimeSearch = exec instanceof Alto.Run r && r.slimeSearch();
		return ObtainRoute.nightStretch(on, item != null, ObtainRoute.walking(), ObtainRoute.phase(),
			p.level().dimension().equals(Level.OVERWORLD), Alto.bedTonight(p), slimeSearch);
	}

	/** (night_route_m34) the stretch in the dark (dark: from 11520 till 23300, or a thunderstorm): a surface piece waits. */
	static boolean routeNight(LocalPlayer p) {
		return routeNightStretch(p) && dark(p);
	}

	/**
	 * (night_route_m34) The wait for the morning under way (null for none), what waits (a piece's key or the walk to the
	 * portal), and when it began (the whole order's game clock). Where and when a wait found no way to shut in: the pieces go
	 * on in the dark, the old way, until a wait may look again (DigIn.lookAgain) or the dark is over.
	 */
	private static ObtainSafe.Shelter nightWait;
	private static String nightWaitFor;
	private static long nightWaitFrom;
	private static BlockPos nightWaitGaveUpAt;
	private static long nightWaitGaveUpTime;

	/**
	 * (night_route_m34, on since 27 Nov 2026) A surface piece of the portal's phase, or the whole order's walk to the portal's site, about to
	 * start in the dark on the route's last stretch: the buddy is shut in on the spot until the morning instead, as the morning
	 * down here of a plan step is (a Shelter till the morning: dug in under the open sky, the open sides shut under the
	 * ground). The one place a piece waits; the night's hole on the surface (holeNight) stops whatever runs. True when the
	 * wait began; false lets the piece start: off the stretch, by day, a game minute after a hole that ended at once, in a
	 * menu, or after a wait that found no way to shut in until it may look again.
	 */
	private static boolean nightWait(LocalPlayer p, long now, String what) {
		if (what == null || now < holeOffUntil || inMenuNow(p) || !routeNight(p)) return false;
		if (nightWaitGaveUpAt != null) {
			double moved = Math.sqrt(p.blockPosition().distSqr(nightWaitGaveUpAt));
			if (!DigIn.lookAgain(now, nightWaitGaveUpTime, moved, ObtainSafe.blocksOrLogs(p))) return false;
			nightWaitGaveUpAt = null;
		}
		if (exec != null) exec.stop();
		ObtainSafe.Shelter sh = new ObtainSafe.Shelter();
		sh.tillMorning = true;
		// (no way to shut in: no blocks, no hole; given up rather than a wait in the open, and the piece goes on, nightWaitEnded)
		sh.mayGiveUp = true;
		exec = sh;
		nightWait = sh;
		nightWaitFor = what;
		nightWaitFrom = now;
		holeStarted = now;
		step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@shelter", 1, null, 0, List.of(), "shelter");
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
		String clock = ObtainRoute.clock(p.level().getOverworldClockTime());
		String phase = ObtainRoute.PHASES.get(ObtainRoute.phase());
		routeLine("route: " + what + " waits for the morning, shut in from " + clock + " (night_route_m34)");
		Exchange.emit("obtain", "action", "step", "step", "shut in till the morning, then " + what, "way", "shelter", "y", p.getBlockY());
		Exchange.emit("obtain", "action", "night wait", "what", "begins", "piece", what, "phase", phase, "time", clock,
			"deep", ObtainSafe.deepUnder(p), "y", p.getBlockY());
		return true;
	}

	/**
	 * (portal_walk_night, on since 21 Dec 2026) The walk to the portal goes on in the dark: it is the base's own portal, it
	 * stands, and it is near (ObtainRoute.portalWalkGoes). Told in the events, once per start of the whole order.
	 */
	private static boolean portalWalkGoes(LocalPlayer p) {
		BlockPos portal = Alto.homePortal();
		if (!Alto.portalWalkNightOn() || homeBed == null || portal == null || !Alto.homePortalStands()) return false;
		int armour = ObtainSafe.kitArmour(p);
		if (!ObtainRoute.portalWalkGoes(Math.sqrt(portal.distSqr(homeBed)), homeDist(p), armour, p.getHealth(),
			ObtainSafe.phantomsDue(), !ObtainSafe.foes(p).isEmpty())) return false;
		String clock = ObtainRoute.clock(p.level().getOverworldClockTime());
		long off = Math.round(Math.sqrt(portal.distSqr(p.blockPosition())));
		routeLine("route: " + ObtainRoute.PORTAL_WALK + " goes on at " + clock + ", the base's portal " + off + " blocks off (portal_walk_night)");
		Exchange.emit("obtain", "action", "night wait", "what", "goes", "piece", ObtainRoute.PORTAL_WALK, "time", clock, "off", off,
			"armour", armour, "hp", p.getHealth());
		return true;
	}

	/** (night_route_m34) the wait for the morning has ended: the morning, or no way to shut in here (the old way then). */
	private static void nightWaitEnded(LocalPlayer p, long now, boolean noWay) {
		long min = Math.max(0, now - nightWaitFrom) / 60_000;
		String clock = ObtainRoute.clock(p.level().getOverworldClockTime());
		if (noWay) {
			nightWaitGaveUpAt = p.blockPosition().immutable();
			nightWaitGaveUpTime = now;
			routeLine("route: no way to shut in here at " + clock + ": " + nightWaitFor + " goes on in the dark, after " + min
				+ " minutes (night_route_m34)");
		} else routeLine("route: the wait for the morning ended at " + clock + " after " + min + " minutes: " + nightWaitFor
			+ " goes on (night_route_m34)");
		Exchange.emit("obtain", "action", "night wait", "what", noWay ? "no way" : "ends", "piece", nightWaitFor, "time", clock, "min", min);
		nightWait = null;
		nightWaitFor = null;
	}

	/** (night_route_m34) when the night's hole the stretch's rule alone asks began (game time in ms), 0 for none. */
	private static long stretchHoleFrom;

	/**
	 * (night_route_m34) The night's hole that only the stretch's rule asks (armour 15 or more, no phantoms due, so the
	 * rule's needsShelter is what holds it), told in the log and the events when it begins and ends. Most of the stretch's
	 * waits went through the night's hole (holeNight, the step's shelter) rather than a piece's wait (nightWait), and wrote no
	 * line of the rule: 2 of about 13 in test nacht's first runs (26 Nov 2026). Only told, nothing decided here.
	 */
	private static void stretchHoleLine(LocalPlayer p, long gameMs) {
		if (!Alto.nightRouteOn()) return;
		boolean in = exec instanceof ObtainSafe.Shelter sh && !sh.wound && sh != nightWait && ObtainSafe.kitArmour(p) >= 15
			&& !ObtainSafe.phantomsDue() && ObtainSafe.needsShelter(p);
		if (in == (stretchHoleFrom != 0)) return;
		String clock = ObtainRoute.clock(p.level().getOverworldClockTime());
		if (in) {
			stretchHoleFrom = Math.max(1, gameMs);
			routeLine("route: the night's hole on the last stretch, shut in from " + clock + " (night_route_m34)");
			Exchange.emit("obtain", "action", "night wait", "what", "hole begins", "phase", ObtainRoute.PHASES.get(ObtainRoute.phase()),
				"time", clock, "deep", ObtainSafe.deepUnder(p), "y", p.getBlockY());
		} else {
			long min = Math.max(0, gameMs - stretchHoleFrom) / 60_000;
			stretchHoleFrom = 0;
			routeLine("route: the night's hole on the last stretch ended at " + clock + " after " + min + " minutes (night_route_m34)");
			Exchange.emit("obtain", "action", "night wait", "what", "hole ends", "time", clock, "min", min);
		}
	}

	/** A line in the autopilot's log, where the rig reads the route's lines. */
	private static void routeLine(String line) {
		if (Alto.present()) adris.altoclef.Debug.logInternal(line);
	}

	/** The night on the deep stretch was told once (holeNight); told again the next night. */
	private static boolean deepNightTold;

	private static boolean holeNight(LocalPlayer p) {
		if (!dark(p)) {
			deepNightTold = false;
			lateHoleTold = false;
		}
		// (a bed Soprano has just put down counts too: it puts its bed down to sleep, the bag held none that moment, and the
		// hole shut it in for the night with the bed beside it, over a quarter of an order in holes)
		// (and a bed on the ground Soprano is taking back: ObtainSafe.bedDropNear)
		if (!ObtainSafe.needsShelter(p) || Alto.bedTonight(p) || ObtainSafe.bedNear(p, 6) || ObtainSafe.bedDropNear(p, 6)) return false;
		// (an order from a base: its bed within 16 blocks is the night's, the autopilot sleeps in it; a draw run walled itself
		// in at nightfall seven blocks from the base's bed and slept there only after the hole, 29 Nov 2026)
		// (the autopilot's base_night_reach, a fault fix of 16 Dec 2026, on) anywhere within the base's radius, not 16 blocks: in
		// a large base the bed refused its first try at dusk (too early), the buddy stood 16.5 blocks from it, and the hole held
		// it still in the base until the morning, 10 and 6 minutes of two orders (realfort-kist5-proef r2 and r7)
		if (baseBedNear(p, baseNightReach())) return false;
		// (the autopilot's food_one_trip, a fix of 13 Nov 2026: on the route's deep stretch the mine is the night's shelter, the
		// order's staircase takes the buddy down and the mine goes on through the night; Alto.deepNight)
		if (Alto.deepNight(p)) {
			if (!deepNightTold) {
				deepNightTold = true;
				Exchange.emit("obtain", "action", "no hole", "why", "night on the deep stretch with no bed: the mine is the shelter (food_one_trip)",
					"y", p.getBlockY(), "food", Alto.foodScore(true));
			}
			return false;
		}
		long t = Math.floorMod(p.level().getOverworldClockTime(), 24000L);
		// (from 11500, before sunset, as the buddy's own hole always did: from 12500, to give Soprano's evening its time, a
		// food step ran into the dusk and it dug in among the night's first spiders and skeletons)
		// (11520: the client's clock steps back a tick or two when the server's time comes in, and a hole begun at 11500 read
		// 11498 the next tick, was no night any more and ended at once; the hole itself keeps the night from 11500,
		// ObtainSafe.night)
		if (p.level().isThundering()) return true;
		if (t < 11520 || t >= 23300) return false;
		if (!holeWaits(p, t)) return true;
		if (!lateHoleTold) {
			lateHoleTold = true;
			Exchange.emit("obtain", "action", "no hole yet", "why", "only the phantoms ask for it, and they come later (night_hole_late)",
				"time", t, "armour", p.getArmorValue(), "bed", Alto.standingBedWhy());
			routeLine("night hole: waits, only the phantoms ask for it; " + Alto.standingBedWhy() + " (night_hole_late)");
		}
		return false;
	}

	/** The wait of the night's hole was told once (night_hole_late); told again the next night. */
	private static boolean lateHoleTold;

	/** (night_hole_late) the night's hole still waits for its phantoms, or for the bed the autopilot goes to. */
	private static boolean holeWaits(LocalPlayer p, long t) {
		if (!Alto.nightHoleLate()) return false;
		boolean phantomsOnly = ObtainSafe.kitArmour(p) >= 15 && !routeNightStretch(p);
		return ObtainSafe.holeWaits(t, phantomsOnly, p.getHealth(), Alto.bedTrip(p), t >= ObtainSafe.HOLE_PHANTOMS && Alto.standingBed(p));
	}

	/**
	 * Hurt or hungry, and not enough in the bag to eat: the bar cannot get back to 18, so it does not heal. The line is
	 * the food step's own (under 12 points): with under 4 it worked on for the helmet at hunger 8 with a rotten flesh in
	 * the bag, never healed from 15 and a zombie and a skeleton finished it.
	 */
	/** When a kit piece last looked whether to give way (kitGivesWay), wall clock ms. */
	private static long kitLookAt;

	/**
	 * Why the kit piece under way gives way now, or null: a shield (a spare for the one at its last uses, or one again when
	 * none is held), food by the food rules as between steps, or a slime ball the route asks while one is about.
	 */
	private static String kitGivesWay(LocalPlayer p, long now, Alto.Run b) {
		boolean foodNow = foodNow(p);
		if (foodNow && now - foodTriedAt > 180_000 && Alto.wantsFood(p) && ObtainSafe.foes(p).isEmpty())
			return "food, " + Alto.foodScore(true) + " points in the bag";
		Alto.Run next = Alto.kit(p, now);
		if (next == null || next.detail().equals(b.detail())) return null;
		String d = next.detail();
		if (d.contains("spare shield") || d.contains("shield again")) return "a shield: " + d;
		if (d.contains("slime ball")) return "a slime met on the way";
		return null;
	}

	/**
	 * Whether a food run may begin now: by day; at night only under the nether's reserve or hurt with nothing to eat; on the
	 * route's deep stretch at night with no bed (Alto.deepNight) only hurt with nothing to eat, the mine is the night's place.
	 */
	private static boolean foodNow(LocalPlayer p) {
		if (Alto.deepNight(p)) return hurtAndNoFood(p);
		// (night_route_m34, on since 27 Nov 2026) on the route's last stretch no food run under the nether's reserve in the dark either: the food
		// waits for the morning (nightWait), unless the buddy is hurt with nothing to eat
		if (routeNight(p)) return hurtAndNoFood(p);
		return !dark(p) || Alto.foodScore(true) < Alto.NETHER_FOOD_RESERVE || hurtAndNoFood(p);
	}

	private static boolean hurtAndNoFood(LocalPlayer p) {
		return Alto.foodScore() < 12 && (p.getHealth() < 14 || p.getFoodData().getFoodLevel() < 14);
	}

	/**
	 * Whether the order's last one comes before a home run for food or gold: an order of 4 or more one short with 12 food points or
	 * more in the bag, or with the whole order in the bag at any food (the way out is the way home then).
	 */
	static boolean lastOneFirst(int count, int have, int foodScore) {
		return count >= 4 && count - have <= 1 && (have >= count || foodScore >= 12);
	}

	/** Whether the home run for food may begin here: nothing in sight is on the buddy and nothing burns, or the bag is all but empty. */
	private static boolean homeIsSafe(LocalPlayer p) {
		// (blazes are not in foes: a blaze fight about is no time to leave either, see ObtainSafe.blazesAbout)
		return ObtainSafe.foes(p).isEmpty() && !ObtainSafe.blazesAbout(p) && !p.isOnFire() || Alto.foodScore() < 12;
	}

	private static int sopranoEnds;
	private static boolean wasMidFrame;
	private static long boatLook, boatTriedAt = -600_000, foodTriedAt = -180_000, homeTriedAt = -180_000, goldTriedAt = -60_000;
	// a home run for food that got home: the food run comes next, whatever wantsFood says by the portal
	private static boolean foodAfterHome;
	private static Boolean deep;

	/** The order's way goes into the deep (its plan, by the buddy's own planner, has a step of that danger); asked once an order. */
	private static boolean deepOrder(LocalPlayer p) {
		if (deep == null) {
			ObtainKit.Danger most = orderMost(p);
			boolean d = most.ordinal() >= ObtainKit.Danger.DEEP.ordinal();
			deep = d;
			Alto.orderDanger = d ? most : ObtainKit.Danger.DEEP;
			Exchange.emit("obtain", "action", "order danger", "item", item, "deep", d, "danger", most.name());
			// an order into the nether begun in the overworld walks the route's phases there (ObtainRoute)
			Alto.routeBegin(p, most);
		}
		return deep;
	}

	/** The danger of the order's deepest step, by the buddy's own plan from the bag as it is now. */
	private static ObtainKit.Danger orderMost(LocalPlayer p) {
		GameHave gh = new GameHave(p);
		ObtainPlan.Plan pl = ObtainPlan.plan(item, count, gh);
		// and how far it goes, for Soprano's kit: an order of blaze rods went into the nether with the deep's kit, no golden
		// helmet and little food, looked for food in a crimson forest and the piglins killed it
		ObtainKit.Danger most = ObtainKit.Danger.SURFACE;
		if (pl != null && pl.steps() != null)
			for (ObtainPlan.Step s : pl.steps()) { ObtainKit.Danger sd = ObtainKit.of(s, gh.dim()); if (sd.ordinal() > most.ordinal()) most = sd; }
		// (29 Nov 2026) and the nether when the autopilot fetches the item there: the plan found glowstone dust on a witch
		return ObtainKit.orderDanger(most, Alto.fetchesInNether(item));
	}

	// ---------- an order from a stocked base (steering 212) ----------

	/** How far from the base's bed its chests are looked for, and the order must begin within for the pass. */
	static final int PACK_NEAR = 16;
	/**
	 * Walks home that end without the order done (away from the bed, short of the count, the goods lost on the way) before
	 * the walk is given up and the order ends as one without a base (the rig then sees it short).
	 */
	private static final int HOME_TRIES = 3;
	private static long packSince;

	/** The part of packing() that takes the kit out of the base's chests: in danger the armour goes on meanwhile (WearPace.inBag). */
	static boolean stocking() { return item != null && exec instanceof Alto.Run r && r.pack(); }

	/** The stocking pass under way, or what the chests get put back: the bag's armour stays where it is meanwhile (Stash.wearBest). */
	static boolean packing() { return item != null && exec instanceof Alto.Run r && (r.pack() || r.goldHome() || r.leave()); }

	/**
	 * The order names its base and the autopilot plays it whole (also while its gate is shut for a moment): the walk home
	 * comes before done, unless given up (homeOff).
	 */
	private static boolean homeWalks() { return homeBed != null && item != null && !homeOff && Alto.playsWhole(item); }

	/**
	 * The walk home holds the order: the count in the bag, or since it was got (a meal of the order's food, a block of it
	 * placed on the way) some of it still, and the way out of the nether behind it.
	 */
	private static boolean homeHolds(LocalPlayer p) {
		if (!homeWalks()) return false;
		int have = ObtainSteps.count(p, item);
		return (have >= count || gotSaid && have > 0) && !Alto.routeExitHolds(p, item);
	}

	/**
	 * A walk home that did not end with the order done: one try of HOME_TRIES. The last one gives the walk up, said, and the
	 * order ends as one without a base (done where the count is in the bag).
	 */
	private static void homeTry(LocalPlayer p, String why, String what) {
		homeTries++;
		Exchange.emit("obtain", "action", what, "item", item, "have", ObtainSteps.count(p, item), "tries", homeTries,
			"dim", Work.dimOf(p.level()), "dist", Math.round(homeDist(p)), "why", why);
		if (homeTries < HOME_TRIES) return;
		homeOff = true;
		Exchange.emit("obtain", "action", "home failed", "item", item, "tries", homeTries, "dim", Work.dimOf(p.level()),
			"dist", Math.round(homeDist(p)), "why", why);
	}

	/** How near the base's bed the night is the bed's, not a hole's: the base's radius (base_night_reach on), else 16 blocks. */
	static double baseNightReach() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("base_night_reach", 0) > 0 ? Base.RADIUS : 16;
	}

	/** How far the buddy stands from the base's bed, in the overworld; -1 elsewhere. */
	/** The order's base bed standing within r blocks in the overworld. */
	private static boolean baseBedNear(LocalPlayer p, double r) {
		double d = homeDist(p);
		return d >= 0 && d <= r && p.level().getBlockState(homeBed).getBlock() instanceof net.minecraft.world.level.block.BedBlock;
	}

	private static double homeDist(LocalPlayer p) {
		if (homeBed == null || !p.level().dimension().equals(Level.OVERWORLD)) return -1;
		return p.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(homeBed));
	}

	private static boolean atHome(LocalPlayer p) {
		double d = homeDist(p);
		return d >= 0 && d <= Base.HOME_NEAR;
	}

	/**
	 * Done: the order's count in the bag and the way out of the nether behind it (Alto.routeExitHolds); an order with a base
	 * also by the base's bed, and the arrival said.
	 */
	private static boolean finished(LocalPlayer p) {
		// (base_store_home) the store at home ends the order itself (storeEnd)
		if (storePending || returnPending) return false;
		// (base_cream_home) nor while the brew at home runs: a magma cream crafted there for the potions is in the bag until the
		// stand takes it, and on an order of magma cream it is no goods
		if (brewingHome()) return false;
		if (ObtainSteps.count(p, item) < count || Alto.routeExitHolds(p, item)) return false;
		if (!homeWalks()) return true;
		if (!homeArrived(homeDist(p), p.blockPosition().getY() - homeBed.getY())) return false;
		Exchange.emit("obtain", "action", "home", "item", item, "have", ObtainSteps.count(p, item), "dist", Math.round(homeDist(p) * 10) / 10.0,
			"s", (System.currentTimeMillis() - since) / 1000);
		return true;
	}

	/**
	 * The stocking pass: begun in the overworld by the base's bed, ticked while it runs, its outcome said once it ends
	 * ({@code pack}: what it took, which lines of the loadout the base did not have). Null once there is no pass (over, or the
	 * order began away from the base), and the order goes on.
	 */
	private static Boolean packTick(Minecraft mc, LocalPlayer p, long now) {
		// (the costly things) the leave at home, under way: once over, the pass begins next tick
		if (exec instanceof Alto.Run r && r.leave()) {
			ObtainSteps.Result lr = exec.tick(mc, p, now);
			if (lr == ObtainSteps.Result.RUN || lr == ObtainSteps.Result.WAIT) return lr == ObtainSteps.Result.RUN;
			String why = lr == ObtainSteps.Result.FAIL ? exec.why() : null;
			exec.stop();
			exec = null;
			step = null;
			leavePending = false;
			leaveSaid = Alto.leaveResult(p);
			if (why != null && !leaveSaid.containsKey("left_why")) leaveSaid.put("left_why", why);
			save();
			return true;
		}
		if (exec instanceof Alto.Run r && r.pack()) {
			ObtainSteps.Result pr = exec.tick(mc, p, now);
			if (pr == ObtainSteps.Result.RUN || pr == ObtainSteps.Result.WAIT) return pr == ObtainSteps.Result.RUN;
			String why = pr == ObtainSteps.Result.FAIL ? exec.why() : null;
			exec.stop();
			exec = null;
			step = null;
			packPending = false;
			save();
			// the route's first phase and the order's kit from the packed bag: deepOrder asked afresh
			deep = null;
			Map<String, Object> res = Alto.packResult(p);
			Map<String, Object> ev = new java.util.LinkedHashMap<>();
			ev.put("action", "pack");
			ev.put("took", res.get("took"));
			ev.put("missing", res.get("missing"));
			ev.put("looked", res.get("looked"));
			ev.put("skipped", res.get("skipped"));
			ev.put("s", (now - packSince) / 1000);
			ev.put("why", why);
			// (the costly things) what was left at the base and what came along, only with a thing switched off
			if (leaveSaid != null) ev.putAll(leaveSaid);
			Exchange.emit("obtain", ev);
			return true;
		}
		double d = homeDist(p);
		if (d < 0 || d > PACK_NEAR) {
			packPending = false;
			save();
			Exchange.emit("obtain", packAway("the order began away from the base", "dist", Math.round(d), p));
			return null;
		}
		List<BlockPos> chests = Base.containers(p.level(), homeBed, PACK_NEAR);
		if (chests.isEmpty()) {
			packPending = false;
			save();
			Exchange.emit("obtain", packAway("no chest in the base", null, null, p));
			return null;
		}
		// (the costly things) before the pass takes anything: what the buddy wears or carries of a thing switched off goes
		// into the base's chests (Alto.leave), so the pass takes the next best and the piece stays at home
		if (leavePending) {
			if (!Alto.leavesAny(p)) {
				leavePending = false;
				leaveSaid = Alto.leaveResult(p);
			} else {
				if (exec != null) exec.stop();
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:leave", 1, null, 0, List.of(), "leave at the base");
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				exec = Alto.leave(chests, homeBed);
				Exchange.emit("obtain", "action", "step", "step", "put what stays at home into the base's chests", "way", "soprano:leave",
					"chests", chests.size(), "pieces", Alto.leaveResult(p).get("along"));
				return true;
			}
		}
		ObtainKit.Danger leg = orderMost(p);
		// (base_brew_home) a way into the nether takes the brew's makings too, when the bag holds no fire resistance after the loadout
		boolean fire = intoNether(leg);
		// a surface order too goes out in armour with a sword
		if (leg.ordinal() < ObtainKit.Danger.DEEP.ordinal()) leg = ObtainKit.Danger.DEEP;
		if (exec != null) exec.stop();
		step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:pack", 1, null, 0, List.of(), "pack from the base");
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
		packSince = now;
		// (creeper_bow_hunt, on or off) an order that hunts creepers takes a bow and arrows at any danger
		boolean creepers = ObtainKit.creepers(ObtainPlan.plan(item, count, new GameHave(p)));
		exec = Alto.pack(chests, leg, fire, creepers, homeBed);
		Exchange.emit("obtain", "action", "step", "step", "the loadout from the base's chests", "way", "soprano:pack", "chests", chests.size(),
			"danger", leg.name(), "creepers", creepers);
		return true;
	}

	/**
	 * The pack event of a pass that did not run: nothing took, with why (and one more field when given); with a thing switched
	 * off, also what comes along of it (nothing can be left at the base from here).
	 */
	private static Map<String, Object> packAway(String why, String key, Object value, LocalPlayer p) {
		Map<String, Object> ev = new java.util.LinkedHashMap<>();
		ev.put("action", "pack");
		ev.put("took", Map.of());
		ev.put("missing", List.of());
		ev.put("why", why);
		if (key != null) ev.put(key, value);
		if (leavePending) {
			leavePending = false;
			ev.putAll(Alto.leaveResult(p));
		}
		return ev;
	}

	/** The order's way goes into the nether: its plan's deepest step, or the autopilot's catalogue for an item it plays whole. */
	private static boolean intoNether(ObtainKit.Danger leg) {
		return leg.ordinal() >= ObtainKit.Danger.NETHER.ordinal() || Alto.needsNether(item);
	}

	/** How far from the base's bed a turn home for gold takes the chests' gold without walking to the bed first. */
	private static final int GOLD_NEAR = 48;

	/**
	 * (29 Nov 2026) The base's gold after a turn home for gold (goldPending, in the overworld): the walk to the bed when the
	 * portal let the buddy out far from it, then one golden piece from the base's chests (Alto.packGold), said with what came
	 * ({@code gold from the base}). After the last turn (ObtainKit.GOLD_TURNS) with none got, the order is given up. Null when
	 * there is nothing to do here.
	 */
	private static Boolean goldTick(Minecraft mc, LocalPlayer p, long now) {
		if (exec instanceof Alto.Run r && (r.goldWalk() || r.goldHome())) {
			ObtainSteps.Result gr = exec.tick(mc, p, now);
			if (gr == ObtainSteps.Result.RUN || gr == ObtainSteps.Result.WAIT) return gr == ObtainSteps.Result.RUN;
			String why = gr == ObtainSteps.Result.FAIL ? exec.why() : null;
			boolean walked = r.goldWalk();
			exec.stop();
			exec = null;
			step = null;
			// at the bed: the chests next tick
			if (walked && gr != ObtainSteps.Result.FAIL) return true;
			goldPending = false;
			save();
			Map<String, Object> res = walked ? Map.of() : Alto.packResult(p);
			Exchange.emit("obtain", "action", "gold from the base", "took", res.get("took"), "missing", res.get("missing"),
				"turn", goldTurns, "why", walked ? "the walk to the bed: " + why : why);
			return goldEnd(p);
		}
		double d = homeDist(p);
		if (d < 0) return null;
		if (exec != null) exec.stop();
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
		if (d > GOLD_NEAR) {
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:gold-walk", 1, null, 0, List.of(), "to the base for gold");
			exec = Alto.goldWalk(homeBed);
			Exchange.emit("obtain", "action", "step", "step", "to the base's bed for its gold", "way", "soprano:gold", "dist", Math.round(d));
			return true;
		}
		List<BlockPos> chests = Base.containers(p.level(), homeBed, PACK_NEAR);
		if (chests.isEmpty()) {
			step = null;
			exec = null;
			goldPending = false;
			save();
			Exchange.emit("obtain", "action", "gold from the base", "took", Map.of(), "missing", List.of("golden armour"), "turn", goldTurns,
				"why", "no chest in the base");
			return goldEnd(p);
		}
		step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:gold", 1, null, 0, List.of(), "gold from the base");
		exec = Alto.packGold(chests);
		Exchange.emit("obtain", "action", "step", "step", "a golden piece from the base's chests", "way", "soprano:gold", "chests", chests.size(),
			"turn", goldTurns);
		return true;
	}

	/** The base's gold taken or not: the order goes on, or after the last turn with nothing golden it is given up. */
	private static boolean goldEnd(LocalPlayer p) {
		if (ObtainKit.goldGivesUp(goldTurns, !Alto.wantsGold(p)))
			return goldGiveUp(p, "nothing golden worn after " + goldTurns + " turns home for gold, and none in the base's chests");
		// (brew_home_topup, the maintainer's rule: all preparation at home) at the base anyway: the fire resistance topped up at
		// its stand before the order goes back (brewTick). The gold turn took the gold, the food and the kit and brewed nothing,
		// and the route then brewed walled in by the portal in the nether, six minutes with a full bag (realfort-t2b r19)
		if (!brewPending && Alto.brewHomeOn() && adris.altoclef.util.helpers.HomeBrew.topUpOn()) {
			brewPending = true;
			brewTopUp = true;
			save();
		}
		return true;
	}

	/** The order given up for want of gold (ObtainKit.GOLD_TURNS), alive, with the reason. */
	private static boolean goldGiveUp(LocalPlayer p, String why) {
		Exchange.emit("obtain", "action", "gives up", "item", item, "why", why, "dim", Work.dimOf(p.level()));
		giveUp(why);
		return false;
	}

	private static long brewSince;

	/**
	 * The brew at home (the autopilot's base_brew_home, on; steering 212, "all preparation at home"): after the pass, an order
	 * whose way goes into the nether brews its fire resistance at the base's own stand from the makings the pass took, so that
	 * nothing is brewed on the way that could be brewed at home. Begun in the overworld by the bed, with no fire resistance in
	 * the bag, a stand within 16 blocks of the bed and the makings for one round (with base_cream_home a slime ball and a blaze
	 * powder count as the cream, crafted at the base); said at its begin and end ({@code brew home}:
	 * what was brewed, or why not). Null once there is none (over, or not begun), and the order goes on; a brew given up
	 * leaves the route's own trade and brew on the way.
	 */
	private static Boolean brewTick(Minecraft mc, LocalPlayer p, long now) {
		if (exec instanceof Alto.Run r && r.brewHome()) {
			ObtainSteps.Result br = exec.tick(mc, p, now);
			if (br == ObtainSteps.Result.RUN || br == ObtainSteps.Result.WAIT) return br == ObtainSteps.Result.RUN;
			String why = br == ObtainSteps.Result.FAIL ? exec.why() : null;
			exec.stop();
			exec = null;
			step = null;
			brewPending = false;
			boolean topUp = brewTopUp;
			brewTopUp = false;
			save();
			// the route's first phase and the order's kit from the bag with the potions in it: deepOrder asked afresh. Not on a
			// turn home in the middle of the order: that would begin the route's phases again
			if (!topUp) deep = null;
			Map<String, Object> res = Alto.brewResult(p);
			Exchange.emit("obtain", "action", "brew home", "phase", "end", "brewed", res.get("brewed"), "long", res.get("long"),
				"short", res.get("short"), "water", res.get("water"), "water left", res.get("water left"), "s", (now - brewSince) / 1000,
				"why", why != null ? why : res.get("why"), "topup", topUp);
			return true;
		}
		// (brewPending stays up while the brew's run is under way: whole() asks this tick only while it is, and the kit and the
		// order's own run took the wheel from a brew begun a tick before, which never ran; box 2's smoke, 29 Nov 2026)
		if (!intoNether(orderMost(p))) return brewOver();
		// (the costly things) with the potions switched off nothing is brewed at home for the order
		if (!ObtainCostly.on(ObtainCostly.Thing.POTIONS)) {
			Exchange.emit("obtain", "action", "brew home", "phase", "skip", "why", "potions switched off", "topup", brewTopUp);
			return brewOver();
		}
		double d = homeDist(p);
		// (a turn home for gold takes the chests' gold within GOLD_NEAR of the bed, so its brew walks to the stand from there)
		if (d < 0 || d > (brewTopUp ? GOLD_NEAR : PACK_NEAR)) {
			Exchange.emit("obtain", "action", "brew home", "phase", "skip", "why", brewTopUp ? "away from the base" : "the order began away from the base",
				"dist", Math.round(d), "topup", brewTopUp);
			return brewOver();
		}
		Alto.BrewPlan plan = Alto.brewPlan(p, homeBed, brewTopUp);
		if (plan.why() != null) {
			Exchange.emit("obtain", "action", "brew home", "phase", "skip", "why", plan.why(), "makings", Alto.brewMakings(p), "topup", brewTopUp);
			return brewOver();
		}
		if (exec != null) exec.stop();
		step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:brew", 1, null, 0, List.of(), "brew at home");
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
		brewSince = now;
		exec = Alto.brewHome(homeBed, plan.stand(), plan.count());
		BlockPos st = plan.stand();
		Exchange.emit("obtain", "action", "brew home", "phase", "begin", "count", plan.count(), "stand", List.of(st.getX(), st.getY(), st.getZ()),
			"makings", Alto.brewMakings(p), "topup", brewTopUp);
		return true;
	}

	/** The brew at home is under way (Alto.brewHome). */
	private static boolean brewingHome() {
		return exec instanceof Alto.Run r && r.brewHome();
	}

	/** No brew at home for this order: not asked again, and the order goes on this tick. */
	private static Boolean brewOver() {
		brewPending = false;
		brewTopUp = false;
		save();
		return null;
	}

	private static long portalSince;

	/**
	 * The portal at home (the autopilot's base_portal_cast, on; the maintainer's rule: a portal that stands at the base is used,
	 * else one is built there from the base's obsidian, else cast there from its lava buckets, only then from the world). After
	 * the pass and the brew, an order whose way goes into the nether, begun in the overworld by the bed: the autopilot's
	 * HomePortalTask finds a portal within 48 blocks of the bed, or builds or casts one near the bed outside the blocks the
	 * order keeps whole, and lights it. Said at its begin and end ({@code base portal}: the way, where, why). Null once there
	 * is none (over, or not begun), and the order goes on; with no way at home the order goes its own way as before.
	 */
	private static Boolean portalTick(Minecraft mc, LocalPlayer p, long now) {
		if (exec instanceof Alto.Run r && r.basePortal()) {
			ObtainSteps.Result pr = exec.tick(mc, p, now);
			if (pr == ObtainSteps.Result.RUN || pr == ObtainSteps.Result.WAIT) return pr == ObtainSteps.Result.RUN;
			String why = pr == ObtainSteps.Result.FAIL ? exec.why() : null;
			exec.stop();
			exec = null;
			step = null;
			portalPending = false;
			save();
			// the route's first phase from the bag as the portal left it: deepOrder asked afresh
			deep = null;
			Map<String, Object> res = Alto.basePortalResult();
			Exchange.emit("obtain", "action", "base portal", "phase", "end", "way", res.get("way"), "at", res.get("at"),
				"sites", res.get("sites"), "obsidian", res.get("obsidian"), "lava buckets", res.get("lava buckets"),
				"s", (now - portalSince) / 1000, "why", why != null ? why : res.get("why"));
			return true;
		}
		// (portalPending stays up while the run is under way, as brewPending does)
		if (!Alto.basePortalOn() || !intoNether(orderMost(p))) return portalOver();
		double d = homeDist(p);
		if (d < 0 || d > PACK_NEAR) {
			Exchange.emit("obtain", "action", "base portal", "phase", "skip", "why", "the order began away from the base", "dist", Math.round(d));
			return portalOver();
		}
		if (exec != null) exec.stop();
		step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:portal", 1, null, 0, List.of(), "portal at home");
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
		portalSince = now;
		exec = Alto.basePortal(homeBed, PACK_NEAR);
		Exchange.emit("obtain", "action", "base portal", "phase", "begin", "obsidian", ObtainSteps.count(p, "obsidian"),
			"lava buckets", ObtainSteps.count(p, "lava_bucket"), "water bucket", ObtainSteps.count(p, "water_bucket"),
			"flint and steel", ObtainSteps.count(p, "flint_and_steel"));
		return true;
	}

	/** No portal at home for this order: not asked again, and the order goes on this tick. */
	private static Boolean portalOver() {
		portalPending = false;
		save();
		return null;
	}

	/**
	 * Home to the base's bed with the goods: the autopilot's way to the overworld (the portal it came by) and then a walk to
	 * the bed. Done at the bed; after HOME_TRIES runs that end in the overworld away from it, done all the same.
	 */
	private static boolean homeTick(Minecraft mc, LocalPlayer p, long now) {
		if (!(exec instanceof Alto.Run r && r.baseHome())) {
			if (exec != null) exec.stop();
			homeRunHere = p.level().dimension().equals(Level.OVERWORLD);
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:base", 1, null, 0, List.of(), "home to the base");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			exec = Alto.baseHome(homeBed, homeRunHere, item, count);
			Exchange.emit("obtain", "action", "step", "step", "home to the base with the goods", "way", "soprano:base", "dim", Work.dimOf(p.level()),
				"dist", Math.round(homeDist(p)));
			return true;
		}
		// (fly_home, off) the walk home in the overworld goes by elytra where the bed is far and the buddy stands in the open
		// (FlyHome); the walk takes up again after the landing, or where the flight did not come
		if (homeRunHere && FlyHome.begins(p, homeBed)) return true;
		ObtainSteps.Result hr = exec.tick(mc, p, now);
		if (hr == ObtainSteps.Result.RUN || hr == ObtainSteps.Result.WAIT) return hr == ObtainSteps.Result.RUN;
		String why = exec.why();
		exec.stop();
		exec = null;
		step = null;
		if (finished(p)) return finish(p);
		// by the bed short of the count (some of it eaten or placed on the way): the rest got again, a try
		if (atHome(p) && ObtainSteps.count(p, item) < count) {
			gotSaid = false;
			homeTry(p, "home with " + ObtainSteps.count(p, item) + " of " + count, "home short");
		}
		// a run that ended in the overworld away from the bed is a try; the way out of the nether is none
		else if (hr == ObtainSteps.Result.FAIL || homeRunHere) homeTry(p, why == null ? "the walk ended away from the bed" : why, "home again");
		if (finished(p)) return finish(p);
		return true;
	}

	// ---------- (order-ui) an asked order from a base, confirmed away from it: home first ----------

	/**
	 * The order was asked and confirmed away from its base (ObtainAsk sends {@code home_first}): the buddy goes to the base's
	 * bed first, and the pass, the brew and the portal at home wait for it, so the order begins by the bed as on the rig.
	 * Never set on an order without {@code home_first}.
	 */
	private static boolean homeFirst;
	/** Ways home first that ended away from the bed; HOME_TRIES of them and the order is given up (homeFirstGivesUp). */
	private static int homeFirstTries;
	/** When the profile's home command was typed for it (wall clock); 0 not yet, -1 not to be. */
	private static long homeFirstTyped;
	/** The run home first under way began in the overworld: its end there away from the bed counts as a try. */
	private static boolean homeFirstHere;
	/**
	 * The way home first's least distance to the bed so far, in all its tries and in the try under way (-1: none yet), and the
	 * ticks of the way since either last got nearer (homeWay).
	 */
	private static double homeFirstBest = -1, homeFirstTryBest = -1;
	private static int homeFirstStill, homeFirstTryStill;

	/**
	 * The level of home around the bed, in blocks up or down: the walk home's goal (Alto.baseHome, within 3 blocks of the bed)
	 * ends within it. A buddy 16 blocks under the bed is within PACK_NEAR and not home.
	 */
	static final int HOME_LEVEL = 3;

	/**
	 * Blocks above or below the bed that are still in the base: a cellar, an upper floor, the roof. Farther up or down, within
	 * PACK_NEAR or not, the buddy is not in the base (16 blocks under the bed in a shaft, the pass found no way to the chests).
	 */
	static final int IN_BASE_DY = 8;

	/**
	 * An asked order begun this far from its base's bed (-1: another dimension), dy blocks above it (below: negative), goes
	 * home first: farther than PACK_NEAR, or so far over or under the bed that the buddy is not in the base (IN_BASE_DY). In
	 * its cellar by the chests, the order begins there.
	 */
	static boolean homeFirstDue(double dist, int dy) {
		return dist < 0 || dist > PACK_NEAR || Math.abs(dy) > IN_BASE_DY;
	}

	/** Blocks nearer the bed than the way's best so far that count as getting nearer: a wander's ups and downs do not. */
	static final double NEARER = 4;
	/** Ticks of the way home first that end a try when it got no nearer the bed in them: a wander never ends by itself. */
	static final int TRY_STILL_TICKS = 80 * 20;
	/** Ticks of the way home first, in all its tries, without getting nearer the bed, that give home first up: four minutes. */
	static final int STILL_TICKS = 4 * 60 * 20;

	/** What the way home first does now. */
	enum HomeWay { GO_ON, NEW_TRY, GIVE_UP }

	/**
	 * The way home first's verdict, from the ticks since it last got nearer the bed (still, in all its tries; tryStill, in
	 * the try under way) and the tries that ended away from it. The walk home's wander toward a base it cannot reach never
	 * ends by itself (its run has half an hour), so no try ever counted: 4 and 6 minutes of "Wander for 20..50 blocks" below
	 * a base 65 blocks up, one of them to a death. A try ends after TRY_STILL_TICKS without getting nearer; home first is
	 * given up after HOME_TRIES tries or STILL_TICKS without getting nearer.
	 */
	static HomeWay homeWay(int still, int tryStill, int tries) {
		if (still >= STILL_TICKS || tries >= HOME_TRIES) return HomeWay.GIVE_UP;
		if (tryStill >= TRY_STILL_TICKS) return tries + 1 >= HOME_TRIES ? HomeWay.GIVE_UP : HomeWay.NEW_TRY;
		return HomeWay.GO_ON;
	}

	/** This distance is nearer the bed than the best so far (-1: none yet), by NEARER blocks. */
	static boolean nearer(double dist, double best) {
		return best < 0 || dist <= best - NEARER;
	}

	/**
	 * Why home first was given up, as the order's reason (gaveUpWhy says it to a player): the base's place from where the
	 * buddy stands. {@code dist}: from the bed, -1 in another dimension; {@code flat}: along the ground; {@code up}: blocks
	 * the bed is above the buddy (below: negative).
	 */
	static String noWayHome(double dist, double flat, int up) {
		if (dist < 0) return "home first: no way back to the base in the overworld";
		return "home first: no way" + (!heightSaid(flat, up) ? "" : up > 0 ? " up" : " down") + " to the base, " + baseWhere(dist, flat, up);
	}

	/**
	 * Where the base is from the buddy, in a player's words, for the note before an asked order (ObtainAsk.baseNote) and the
	 * give-up of home first (noWayHome) alike: the height where it is much of the way ("57 blocks up", "57 blocks up and 55
	 * away"), else the distance ("80 blocks away"). {@code dist}: from the bed; {@code flat}: along the ground; {@code up}:
	 * blocks the bed is above the buddy (below: negative).
	 */
	static String baseWhere(double dist, double flat, int up) {
		if (!heightSaid(flat, up)) return Math.round(dist) + " blocks away";
		return Math.abs(up) + " blocks " + (up > 0 ? "up" : "down") + (flat > PACK_NEAR ? " and " + Math.round(flat) + " away" : "");
	}

	/** The height is said: the bed is off the base's level (IN_BASE_DY), and the way along the ground is at most four times it. */
	static boolean heightSaid(double flat, int up) {
		return Math.abs(up) > IN_BASE_DY && flat <= 4.0 * Math.abs(up);
	}

	/**
	 * Home with the goods: by the bed (Base.HOME_NEAR) and not under the base's floor. At the top of a vine four blocks under
	 * the bed the walk ended as home, just before it would have gone up beside the base, and no chest could be reached from
	 * there. Higher than the bed is home, on an upper floor.
	 */
	static boolean homeArrived(double dist, int dy) {
		return dist >= 0 && dist <= Base.HOME_NEAR && dy >= -HOME_LEVEL;
	}

	/**
	 * Home first is over: by the bed (Base.HOME_NEAR) and on its level, where the walk home ends. A walk that climbs beside a
	 * base high up (Alto.homeBeside) ends on the floor of the bed, not under it: there no chest could be reached.
	 */
	static boolean homeFirstOver(double dist, int dy, boolean beside) {
		return dist >= 0 && dist <= Base.HOME_NEAR && dy >= (beside ? -1 : -HOME_LEVEL) && dy <= HOME_LEVEL;
	}

	static boolean homeFirstOver(double dist, int dy) {
		return homeFirstOver(dist, dy, false);
	}

	/** How many blocks the buddy stands above the base's bed (below: negative). */
	private static int homeDy(LocalPlayer p) {
		return homeBed == null ? 0 : p.blockPosition().getY() - homeBed.getY();
	}

	/** An order begun away from its base's bed (homeFirstDue), or in another dimension, that the autopilot plays: home first. */
	private static void homeFirstBegins(LocalPlayer p) {
		if (p == null || homeBed == null || item == null || !Alto.playsWhole(item)) return;
		double d = homeDist(p);
		if (!homeFirstDue(d, homeDy(p))) return;
		homeFirst = true;
		save();
		Exchange.emit("obtain", "action", "home first", "phase", "begin", "dim", Work.dimOf(p.level()), "dist", Math.round(d));
	}

	/**
	 * Home to the base's bed before the order: where this base is the only one on file, the profile's home command first (the
	 * buddy's home was set at its bed by the tap, as the carrier goes home); then, or without it, the autopilot's way home
	 * (the walk home of an order from a base, by elytra where fly_home flies it). By the bed and on its level (homeFirstOver)
	 * the order begins there; after HOME_TRIES ways that end away from it, or STILL_TICKS without getting nearer (homeWay),
	 * the order is given up. (It ended within PACK_NEAR of the bed once, 16 blocks under it in a shaft, and the pass began
	 * from there.)
	 */
	private static boolean homeFirstTick(Minecraft mc, LocalPlayer p, long now) {
		double d = homeDist(p);
		if (homeFirstOver(d, homeDy(p), Alto.homeBeside(p.level().getGameTime()))) {
			if (exec != null) exec.stop();
			exec = null;
			step = null;
			homeFirst = false;
			// the order begins here: the route from the overworld, its danger from the bag once packed
			ObtainRoute.reset(true);
			deep = null;
			save();
			Exchange.emit("obtain", "action", "home first", "phase", "end", "dist", Math.round(d), "s", (System.currentTimeMillis() - since) / 1000);
			return true;
		}
		long wall = System.currentTimeMillis();
		if (homeFirstTyped == 0) {
			String home = Tap.onlyBase(homeBed) ? Profiles.cmd("home", null) : null;
			homeFirstTyped = home == null ? -1 : wall;
			if (home != null) {
				if (exec != null) exec.stop();
				exec = null;
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@home", 1, null, 0, List.of(), "home to the base first");
				stepSince = wall;
				HeldKeys.releaseAll();
				AfkHelperClient.sendTyped(home, null);
				Exchange.emit("obtain", "action", "step", "step", "home to the base first, by the home command", "way", "home command",
					"dim", Work.dimOf(p.level()), "dist", Math.round(d));
				return true;
			}
		}
		// the teleport's warm-up: standing still, as the carrier waits for it
		if (homeFirstTyped > 0 && wall - homeFirstTyped < Carrier.HOME_WAIT) return true;
		if (!(exec instanceof Alto.Run r && r.baseHome())) {
			if (exec != null) exec.stop();
			homeFirstHere = p.level().dimension().equals(Level.OVERWORLD);
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:base", 1, null, 0, List.of(), "home to the base first");
			stepSince = wall;   // the panel reads it on the wall clock
			exec = Alto.baseHome(homeBed, homeFirstHere);
			Exchange.emit("obtain", "action", "step", "step", "home to the base first", "way", "soprano:base", "dim", Work.dimOf(p.level()),
				"dist", Math.round(d));
			return true;
		}
		// the clock of the way in the overworld: the ticks it runs without getting nearer the bed, in all tries and in this one
		// (counted only while it runs here, not while the night's rules above hold it)
		HomeWay verdict = HomeWay.GO_ON;
		// (not while it gets the blocks for a climb to the bed: home_climb_blocks)
		if (homeFirstHere && d >= 0 && !Alto.homeGathers(p.level().getGameTime())) {
			if (nearer(d, homeFirstBest)) { homeFirstBest = d; homeFirstStill = 0; } else homeFirstStill++;
			if (nearer(d, homeFirstTryBest)) { homeFirstTryBest = d; homeFirstTryStill = 0; } else homeFirstTryStill++;
			verdict = homeWay(homeFirstStill, homeFirstTryStill, homeFirstTries);
		}
		if (verdict == HomeWay.GIVE_UP) {
			homeFirstGivesUp(p, homeFirstStill >= STILL_TICKS ? "no nearer the bed in " + STILL_TICKS / 20 / 60 + " minutes"
				: "no nearer the bed in " + TRY_STILL_TICKS / 20 + " s, the last of " + HOME_TRIES + " tries");
			return false;
		}
		if (verdict == HomeWay.NEW_TRY) {
			// the try ends away from the bed: the next tick begins the way again from here
			exec.stop();
			exec = null;
			step = null;
			homeFirstTries++;
			homeFirstTryBest = -1;
			homeFirstTryStill = 0;
			Exchange.emit("obtain", "action", "home first", "phase", "try", "why", "no nearer the bed in " + TRY_STILL_TICKS / 20 + " s",
				"dist", Math.round(d), "tries", homeFirstTries);
			return true;
		}
		if (homeFirstHere && FlyHome.begins(p, homeBed, true)) return true;
		ObtainSteps.Result hr = exec.tick(mc, p, now);
		if (hr == ObtainSteps.Result.RUN || hr == ObtainSteps.Result.WAIT) return hr == ObtainSteps.Result.RUN;
		String why = exec.why();
		exec.stop();
		exec = null;
		step = null;
		homeFirstTryBest = -1;
		homeFirstTryStill = 0;
		// the way out of another dimension is no try; a walk that ended in the overworld away from the bed is (by the bed, the
		// next tick ends home first)
		if ((hr == ObtainSteps.Result.FAIL || homeFirstHere) && !homeFirstOver(homeDist(p), homeDy(p), false)) {
			homeFirstTries++;
			if (homeFirstTries >= HOME_TRIES) {
				homeFirstGivesUp(p, why == null ? "the walk ended away from the bed" : why);
				return false;
			}
		}
		return true;
	}

	/**
	 * Home first given up: the order does not start. Without the base's kit and with no way home it could bring nothing home,
	 * so it ends as given up (AFK mode back on where the order turned it off), with the base's place as its reason (noWayHome)
	 * for the asker, Telegram and the panel.
	 */
	private static void homeFirstGivesUp(LocalPlayer p, String why) {
		double d = homeDist(p);
		double flat = d < 0 ? -1 : Math.hypot(p.getX() - (homeBed.getX() + 0.5), p.getZ() - (homeBed.getZ() + 0.5));
		homeFirst = false;
		if (exec != null) exec.stop();
		exec = null;
		step = null;
		Exchange.emit("obtain", "action", "home first", "phase", "gave up", "dist", Math.round(d), "tries", homeFirstTries, "why", why);
		String reason = noWayHome(d, flat, -homeDy(p));
		Exchange.emit("obtain", "action", "gives up", "item", item, "why", reason);
		giveUp(reason);
	}

	/**
	 * (the autopilot's base_giveup_home) An order from a base given up on a hunt (creepers, a wheat field, slimes, an animal) goes home
	 * first, as one given up on its line does (lineHomeTick), so that the unused kit goes back into the chests: before, the
	 * buddy stood where the hunt ended, for slimes deep in a mine, with the base's things in the bag. Else the order ends here.
	 * True while the order goes on, home.
	 */
	private static boolean givesUpHome(LocalPlayer p, String label, String why) {
		if (homeWalks() && Alto.giveUpHomeOn() && p.level().dimension().equals(Level.OVERWORLD)) {
			lineHome = why;
			homeLabel = label;
			return true;
		}
		giveUp(label + why);
		return false;
	}

	/**
	 * (fly_line, base_giveup_home) Home to the base's bed after the order was given up on its line (FlyHome.lineGaveUp) or a hunt
	 * (givesUpHome): by elytra where the
	 * rockets keep the reserve for the bed's distance and the buddy stands in the open (FlyHome.begins, givenUp), else on foot
	 * as the walk home with the goods. By the bed, or once the walk ends anywhere else, the order ends as given up with the
	 * line's reason. A walk after the line went on with no direction: 52 minutes to the stall on the rig.
	 */
	private static boolean lineHomeTick(Minecraft mc, LocalPlayer p, long now) {
		if (atHome(p) || !p.level().dimension().equals(Level.OVERWORLD)) {
			if (returnBegins(p)) return true;
			giveUp(homeLabel + lineHome);
			return false;
		}
		if (!(exec instanceof Alto.Run r && r.baseHome())) {
			if (exec != null) exec.stop();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:base", 1, null, 0, List.of(), "home to the base, the order given up");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			exec = Alto.baseHome(homeBed, true);
			double d = homeDist(p);
			int rockets = Glide.rockets(p);
			Exchange.emit("obtain", "action", "step", "step", "home to the base, the order given up", "way", "soprano:base",
				"dist", Math.round(d), "rockets", rockets, "reserve", FlyHome.reserve(d), "by_air", FlyLine.homeByAir(rockets, d));
			return true;
		}
		if (FlyHome.begins(p, homeBed, true)) return true;
		ObtainSteps.Result hr = exec.tick(mc, p, now);
		if (hr == ObtainSteps.Result.RUN || hr == ObtainSteps.Result.WAIT) return hr == ObtainSteps.Result.RUN;
		String why = exec.why();
		exec.stop();
		exec = null;
		step = null;
		if (!atHome(p)) Exchange.emit("obtain", "action", "line home ended", "item", item, "dist", Math.round(homeDist(p)),
			"why", why == null ? "the walk ended away from the bed" : why);
		if (returnBegins(p)) return true;
		giveUp(homeLabel + lineHome);
		return false;
	}

	/** (fly_second_line) How long the wait by the bed may take for the second line's take-off: a game day and a half (order clock, ms). */
	private static final long SECOND_WAIT_MS = 30 * 60_000L;

	/**
	 * (fly_second_line) After a first line that saw nothing (secondHome): home to the base's bed as after a line's give-up (by
	 * elytra where the rockets keep the reserve, else on foot), the rockets restocked there to FlyHome.LINE_ROCKETS
	 * (Alto.packRockets), then the wait by the base (secondStand: under a roof first to an open spot, Alto.secondWalk; then
	 * Alto.secondWait, standing, at night asleep in the bed, by day back to the open spot) until the second line takes off
	 * (FlyHome.scoutBegins on the second heading, from the next window with enough day for a whole line); the order goes on
	 * only once it is airborne (FlyHome.secondFlew), a take-off that fails before goes back to the wait. Given up with the
	 * first line's reason when the walk home ends away from the bed, the base has no chest, the elytra, the rockets or the
	 * heading are not there, or no take-off came in SECOND_WAIT_MS.
	 */
	private static boolean secondTick(Minecraft mc, LocalPlayer p, long now) {
		if (!p.level().dimension().equals(Level.OVERWORLD)) return secondOff(p, "out of the overworld");
		long clock = OrderClock.ms(p.level());
		// the second line's take-off under way (FlyHome's swap and climb): once airborne the order goes on as usual; a take-off
		// that failed before (a monster near, the swap) goes back to the wait
		if (secondAir) {
			if (FlyHome.busy()) return true;
			secondAir = false;
			if (FlyHome.secondFlew()) {
				secondHome = null;
				return true;
			}
			Exchange.emit("obtain", "action", "second line take-off failed", "item", item, "why", FlyHome.lineWhy());
			secondStand(p);
			return true;
		}
		if (exec instanceof Alto.Run w && (w.secondWait() || w.secondWalk())) {
			if (clock - secondWaitFrom > SECOND_WAIT_MS) {
				String said = FlyHome.lineWhy();
				return secondOff(p, "no take-off in " + (clock - secondWaitFrom) / 60_000 + " minutes by the base" + (said.isEmpty() ? "" : " (" + said + ")"));
			}
			if (w.secondWait() && FlyHome.scoutBegins(p, homeBed)) {
				exec.stop();
				exec = null;
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:second-line", 1, null, 0, List.of(), "the second line");
				stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
				secondAir = true;
				Exchange.emit("obtain", "action", "second line takes off", "item", item, "waited_s", (clock - secondWaitFrom) / 1000);
				return true;
			}
			ObtainSteps.Result wr = exec.tick(mc, p, now);
			if (wr == ObtainSteps.Result.RUN || wr == ObtainSteps.Result.WAIT) {
				// by day under a roof (the night's sleep left the buddy in the bed): to the open spot again, at most once a minute
				if (w.secondWait() && !FlyHome.openHere(p) && FlyHome.dayToFly(p.level().getOverworldClockTime()) && clock >= secondWalkAt) {
					secondWalkAt = clock + 60_000;
					exec.stop();
					exec = null;
					secondStand(p);
				}
				return true;
			}
			String why = wr == ObtainSteps.Result.FAIL ? exec.why() : null;
			boolean walked = w.secondWalk();
			exec.stop();
			exec = null;
			if (!walked) return secondOff(p, "the wait ended" + (why == null ? "" : ": " + why));
			// at the open spot, or the walk there ended: the wait from here
			Exchange.emit("obtain", "action", "second line spot", "item", item, "open", FlyHome.openHere(p), "why", why == null ? "" : why,
				"x", Math.round(p.getX()), "y", Math.round(p.getY()), "z", Math.round(p.getZ()));
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:second-wait", 1, null, 0, List.of(), "by the base until the second line");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			exec = Alto.secondWait();
			return true;
		}
		if (exec instanceof Alto.Run r && r.secondRockets()) {
			ObtainSteps.Result pr = exec.tick(mc, p, now);
			if (pr == ObtainSteps.Result.RUN || pr == ObtainSteps.Result.WAIT) return pr == ObtainSteps.Result.RUN;
			Map<String, Object> res = Alto.packResult(p);
			exec.stop();
			exec = null;
			step = null;
			int rockets = Glide.rockets(p);
			String no = FlyHome.secondNo(p, homeBed);
			Exchange.emit("obtain", "action", "rockets from the base", "took", res.get("took"), "missing", res.get("missing"), "rockets", rockets,
				"no", no == null ? "" : no);
			if (no != null) return secondOff(p, no);
			FlyHome.secondBegins();
			secondWaitFrom = clock;
			secondWalkAt = Long.MIN_VALUE;
			secondStand(p);
			return true;
		}
		if (atHome(p)) {
			if (exec != null) exec.stop();
			List<BlockPos> chests = Base.containers(p.level(), homeBed, PACK_NEAR);
			if (chests.isEmpty()) return secondOff(p, "no chest in the base for the rockets");
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:second-rockets", 1, null, 0, List.of(), "rockets for the second line");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			exec = Alto.packRockets(chests, FlyHome.LINE_ROCKETS);
			Exchange.emit("obtain", "action", "step", "step", "rockets from the base's chests for the second line", "way", "soprano:second",
				"chests", chests.size(), "rockets", Glide.rockets(p));
			return true;
		}
		if (!(exec instanceof Alto.Run h && h.baseHome())) {
			if (exec != null) exec.stop();
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:base", 1, null, 0, List.of(), "home to the base, for the second line");
			stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
			exec = Alto.baseHome(homeBed, true);
			double d = homeDist(p);
			int rockets = Glide.rockets(p);
			Exchange.emit("obtain", "action", "step", "step", "home to the base, for the second line", "way", "soprano:base",
				"dist", Math.round(d), "rockets", rockets, "reserve", FlyHome.reserve(d), "by_air", FlyLine.homeByAir(rockets, d));
			return true;
		}
		if (FlyHome.begins(p, homeBed, true)) return true;
		ObtainSteps.Result hr = exec.tick(mc, p, now);
		if (hr == ObtainSteps.Result.RUN || hr == ObtainSteps.Result.WAIT) return hr == ObtainSteps.Result.RUN;
		String why = exec.why();
		exec.stop();
		exec = null;
		step = null;
		// by the bed: the rockets next tick
		if (atHome(p)) return true;
		return secondOff(p, "the walk home ended away from the bed" + (why == null ? "" : ": " + why));
	}

	/**
	 * (fly_second_line) Where the buddy waits for the second line: by a bed under a roof first to the nearest open spot by
	 * the base on the second heading's side (FlyHome.secondSpot, Alto.secondWalk), else here (Alto.secondWait).
	 */
	private static void secondStand(LocalPlayer p) {
		BlockPos spot = FlyHome.openHere(p) ? null : FlyHome.secondSpot(p, homeBed);
		if (spot != null) {
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:second-walk", 1, null, 0, List.of(), "to an open spot for the second line");
			exec = Alto.secondWalk(spot);
			Exchange.emit("obtain", "action", "step", "step", "to an open spot by the base for the second line's take-off", "way", "soprano:second",
				"spot", spot.getX() + "," + spot.getY() + "," + spot.getZ(), "dist", Math.round(Math.sqrt(p.blockPosition().distSqr(spot))));
		} else {
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:second-wait", 1, null, 0, List.of(), "by the base until the second line");
			exec = Alto.secondWait();
			Exchange.emit("obtain", "action", "step", "step", "by the base until the second line takes off", "way", "soprano:second",
				"clock", FlyLine.clock(p.level().getOverworldClockTime()), "rockets", Glide.rockets(p), "open", FlyHome.openHere(p));
		}
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
	}

	/** (fly_second_line) No second line after all: the order is given up with the first line's reason and why not. */
	private static boolean secondOff(LocalPlayer p, String why) {
		if (exec != null) exec.stop();
		exec = null;
		step = null;
		String first = secondHome;
		secondHome = null;
		secondAir = false;
		Exchange.emit("obtain", "action", "gives up", "item", item, "why", first + "; no second line: " + why);
		// (lineHomeTick would end it with the same reason) by the bed the unused kit goes back first
		lineHome = first + "; no second line: " + why;
		homeLabel = LINE_LABEL;
		if (returnBegins(p)) return true;
		giveUp(homeLabel + lineHome);
		return false;
	}

	/**
	 * The order's count where it is to be: done, or first the store at home (base_store_home) when the order names a base,
	 * the buddy stands by its bed and nobody is there to hand the goods to. True while the order goes on.
	 */
	private static boolean finish(LocalPlayer p) {
		if (storeBegins(p) || returnBegins(p)) return true;
		done(p);
		return false;
	}

	/** (base_give_back) Begun by the base's bed at an order's end, once an order, when the bag holds what it took and did not use. */
	private static boolean returnBegins(LocalPlayer p) {
		if (returnPending || returnDone || !homeWalks() || !atHome(p) || !Alto.giveBackAny(p, ObtainSteps.kinds(item))) return false;
		returnPending = true;
		save();
		return true;
	}

	/** The unused kit into the chests it came from (Alto.giveBack); one that ends short leaves the rest in the bag, and the order ends. */
	private static boolean returnTick(Minecraft mc, LocalPlayer p, long now) {
		if (exec instanceof Alto.Run r && r.giveBack()) {
			ObtainSteps.Result rr = exec.tick(mc, p, now);
			if (rr == ObtainSteps.Result.RUN || rr == ObtainSteps.Result.WAIT) return rr == ObtainSteps.Result.RUN;
			returnEnd(p, rr == ObtainSteps.Result.FAIL ? exec.why() : null);
			return false;
		}
		double d = homeDist(p);
		if (d < 0 || d > Base.RADIUS) { returnEnd(p, "away from the base"); return false; }
		List<BlockPos> chests = Base.containers(p.level(), homeBed, PACK_NEAR);
		if (chests.isEmpty() || !Alto.giveBackAny(p, ObtainSteps.kinds(item))) { returnEnd(p, null); return false; }
		if (exec != null) exec.stop();
		step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:give-back", 1, null, 0, List.of(), "give back what was not used");
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
		exec = Alto.giveBack(chests, homeBed, ObtainSteps.kinds(item));
		Exchange.emit("obtain", "action", "step", "step", "what was not used back into the base's chests", "way", "soprano:give-back", "item", item,
			"chests", chests.size());
		return true;
	}

	/** The give-back over: the order ends as it would have, done, or given up on its line. */
	private static void returnEnd(LocalPlayer p, String why) {
		if (exec != null) exec.stop();
		Exchange.emit("obtain", "action", "gave back", "item", item, "items", Alto.gaveBack(), "why", why);
		exec = null;
		step = null;
		returnPending = false;
		returnDone = true;
		if (lineHome != null) giveUp(homeLabel + lineHome);
		else done(p);
	}

	/** Stores that end short before the order is done with the goods in the bag. */
	private static final int STORE_TRIES = 2;

	/** The store at home under way: the bag's armour stays where it is meanwhile (Stash.wearBest), or a piece of the goods put on leaves the bag. */
	static boolean storing() { return item != null && (storePending || returnPending); }

	/**
	 * (base_store_home: the goods end in a chest of the base when there is nobody to hand them to) begun by the base's bed
	 * with the order's count, the switch on, and whoever ordered not on the server (or nobody named), or for an asked order
	 * always (its asker and receiver only hear of the goods, hand): the bag keeps what it held besides the order's count. Not
	 * begun when the goods are all in the offhand, which a chest's screen does not reach.
	 */
	private static boolean storeBegins(LocalPlayer p) {
		if (storePending || !homeWalks() || !atHome(p) || !Alto.storeOn() || !asked && handsTo() != null) return false;
		int bag = bagOfGoods(p);
		if (bag <= 0) return false;
		storePending = true;
		storeKeep = Math.max(0, bag - count);
		storeFails = storeTotal = storeSaid = 0;
		storeWaitWhy = null;
		Alto.storeForget();
		save();
		return true;
	}

	/** Whoever ordered, when on the server to be handed the goods; null for nobody (none named, or not online). */
	private static String handsTo() {
		if (by == null || by.isBlank()) return null;
		var conn = AfkHelperClient.mc().getConnection();
		return conn == null || conn.getPlayerInfo(by) == null ? null : by;
	}

	/** The order's goods in the bag's 36 slots, every kind of a general name (as ObtainSteps.count, the offhand left out). */
	private static int bagOfGoods(LocalPlayer p) {
		java.util.Set<String> kinds = ObtainSteps.kinds(item);
		return ObtainSteps.countMatching(p, kinds::contains);
	}

	/**
	 * The store at home: the autopilot's StoreAtBaseTask from the bed (the base's chests and barrels within 16 blocks of it, the
	 * nearest to the bed with room first), each container the goods went into said ({@code store}); a store that ends short
	 * is begun again once, then the order is done with the rest in the bag ({@code store failed}, with why). A store stopped
	 * from outside (the night's hole) is begun again after it, no try counted.
	 */
	private static boolean storeTick(Minecraft mc, LocalPlayer p, long now) {
		// the puts of a store stopped from outside are said before a new one begins
		storeSay(now);
		if (spawnTap(mc, p)) return true;
		if (exec instanceof Alto.Run r && r.store()) {
			ObtainSteps.Result sr = exec.tick(mc, p, now);
			storeSay(now);
			if (sr == ObtainSteps.Result.RUN || sr == ObtainSteps.Result.WAIT) return sr == ObtainSteps.Result.RUN;
			String why = sr == ObtainSteps.Result.FAIL ? exec.why() : null;
			exec.stop();
			exec = null;
			step = null;
			int left = bagOfGoods(p) - storeKeep;
			if (left <= 0) { storeEnd(p, null); return false; }
			Map<String, Object> res = Alto.storeResult();
			if (why == null) why = (String) res.get("why");
			if (why == null) why = "the store ended with " + left + " still in the bag";
			// (a store that ran out of time waiting on a mob says so)
			if (res.get("waiting") != null) why += ", waiting: " + res.get("waiting");
			storeFails++;
			save();
			if (storeFails >= STORE_TRIES) { storeEnd(p, why); return false; }
			Exchange.emit("obtain", "action", "store again", "item", item, "left", left, "tries", storeFails, "why", why);
			return true;
		}
		int left = bagOfGoods(p) - storeKeep;
		if (left <= 0) { storeEnd(p, null); return false; }
		double d = homeDist(p);
		if (d < 0 || d > Base.RADIUS) { storeEnd(p, "away from the base"); return false; }
		List<BlockPos> chests = Base.containers(p.level(), homeBed, PACK_NEAR);
		if (chests.isEmpty()) { storeEnd(p, "no chest in the base"); return false; }
		if (exec != null) exec.stop();
		step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@soprano:store", 1, null, 0, List.of(), "store at home");
		stepSince = System.currentTimeMillis();   // the panel reads it on the wall clock
		storeSaid = 0;
		storeWaitWhy = null;
		exec = Alto.store(chests, homeBed, ObtainSteps.kinds(item), storeKeep);
		Exchange.emit("obtain", "action", "step", "step", "the goods into the base's chests", "way", "soprano:store", "item", item,
			"count", left, "chests", chests.size(), "tries", storeFails);
		return true;
	}

	// ---------- (home_spawn_tap) the spawn back at the base's bed after a nap in a bed of the order's own ----------

	/**
	 * The buddy's spawn was last set at a bed that is not the base's: a nap on an order puts it at the bed from the bag, which is
	 * then taken back up, so a death would end at the world's spawn. Set by the game's own line (spawnLine), off once a bed
	 * at the base takes the spawn again.
	 */
	private static volatile boolean spawnAway;
	/** When the tap on the base's bed began (wall clock); 0 while none is under way. */
	private static long spawnTapSince;
	/** The tap on the base's bed takes this long at most, the walk to it included. */
	private static final long SPAWN_TAP_MS = 30_000;
	/** Ticks after the click without the game's line: the spawn was at this bed already, and the game says nothing then. */
	private static final int SPAWN_TAP_TICKS = 30;

	static long spawnKept() { return spawnAway ? 1 : 0; }

	static void forgetSpawn() { spawnAway = false; spawnTapSince = 0; }

	/** The spawn set this near the base's bed is at a bed of the base: no order puts one of its own there (the base's guard). */
	static boolean spawnAtBase(boolean overworld, double dist) { return overworld && dist >= 0 && dist <= PACK_NEAR; }

	/**
	 * A line of the game (AfkHelperClient), by its key, the same in every language: the spawn set, at the bed the buddy stands
	 * by, or gone with its bed. Read only during an order from a base.
	 */
	static void spawnLine(net.minecraft.network.chat.Component c) {
		LocalPlayer p = AfkHelperClient.mc().player;
		BlockPos bed = homeBed;
		if (p == null || bed == null || item == null
				|| !(c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t)) return;
		if (t.getKey().equals("block.minecraft.set_spawn")) spawnAway = !spawnAtBase(p.level().dimension().equals(Level.OVERWORLD), homeDist(p));
		else if (t.getKey().equals("block.minecraft.spawn.not_valid")) spawnAway = true;
	}

	/**
	 * Home with the goods and the spawn elsewhere (spawnAway): a tap on the base's bed before the goods go into the chests. By
	 * day, when the bed takes the spawn and nobody lies down; a night at the base is slept in its bed, which does the same.
	 * True while it runs.
	 */
	private static boolean spawnTap(Minecraft mc, LocalPlayer p) {
		long wall = System.currentTimeMillis();
		if (spawnTapSince == 0) {
			if (!spawnAway || homeBed == null || !Alto.homeSpawnTapOn() || Follow.bedtime(p.level()) || exec instanceof Alto.Run r && r.store()) return false;
			if (exec != null) exec.stop();
			exec = null;
			step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@spawn", 1, null, 0, List.of(), "a tap on the base's bed");
			stepSince = spawnTapSince = wall;
		}
		String end = !spawnAway ? "set" : Follow.bedClickAge() >= SPAWN_TAP_TICKS ? "there already"
			: wall - spawnTapSince > SPAWN_TAP_MS ? "not in time" : null;
		if (end == null && Follow.sleepAt(mc, p, homeBed)) return true;
		if (end == null) end = "no free bed";
		Exchange.emit("obtain", "action", "home spawn", "result", end, "s", (wall - spawnTapSince) / 1000);
		Follow.bedLeft();
		HeldKeys.releaseAll();
		step = null;
		spawnAway = false;
		spawnTapSince = 0;
		return false;
	}

	/** Each container the store put goods into, once ({@code store}); and a wait for danger when it begins, at most every 30 seconds. */
	private static void storeSay(long now) {
		var puts = Alto.storePuts();
		boolean any = false;
		while (storeSaid < puts.size()) {
			var put = puts.get(storeSaid++);
			storeTotal += put.count();
			any = true;
			Exchange.emit("obtain", "action", "store", "item", item, "count", put.count(), "x", put.pos().getX(), "y", put.pos().getY(),
				"z", put.pos().getZ(), "kinds", put.kinds().size() > 1 ? put.kinds() : null);
		}
		if (any) save();
		String w = exec instanceof Alto.Run r && r.store() ? Alto.storeWaiting() : null;
		if (w != null && !w.equals(storeWaitWhy) && now - storeWaitSaidAt > 30_000) {
			storeWaitSaidAt = now;
			Exchange.emit("obtain", "action", "store waits", "item", item, "why", w);
		}
		storeWaitWhy = w;
	}

	/** The store over: given up with why (the goods left in the bag), or through; then done. */
	private static void storeEnd(LocalPlayer p, String why) {
		storePending = false;
		if (why != null) Exchange.emit("obtain", "action", "store failed", "item", item, "left", Math.max(0, bagOfGoods(p) - storeKeep),
			"stored", storeTotal, "tries", storeFails, "why", why);
		if (!returnBegins(p)) done(p);
	}

	private static long armourLook;
	private static String armourFor;

	/** A step's outcome: on with the next, or the way blocked for a while. */
	private static boolean end(ObtainSteps.Result r, LocalPlayer p) {
		if (r == ObtainSteps.Result.RUN) return true;
		if (r == ObtainSteps.Result.WAIT) return false;
		ObtainPlan.Step s = step;
		if (exec != null) { BlockPos at = exec.placedAt(); if (at != null) placed.put(at, exec.placedBlock()); }
		String why = exec == null ? null : exec.why();
		ObtainSteps.Exec was = exec;
		if (exec != null) exec.stop();
		exec = null;
		// the furnace is empty once a smelt or an emptying is done (this ran after exec was nulled, so it never held, and it
		// emptied an empty furnace once a second for twenty minutes); one it cannot get at any more is left
		if (r == ObtainSteps.Result.DONE && (was instanceof ObtainSteps.Smelt || was instanceof ObtainSteps.Empty)) furnaceFull = null;
		if (r == ObtainSteps.Result.FAIL && was instanceof ObtainSteps.DigOut) upFailedAt = System.currentTimeMillis();
		if (r == ObtainSteps.Result.FAIL && was instanceof ObtainSafe.Dry) dryFailedAt = System.currentTimeMillis() + 60_000;
		if (r == ObtainSteps.Result.FAIL && was instanceof ObtainSteps.Empty && furnaceFull != null) {
			Exchange.emit("obtain", "action", "furnace left", "x", furnaceFull.getX(), "y", furnaceFull.getY(), "z", furnaceFull.getZ(), "why", why);
			furnaceFull = null;
		}
		if (r == ObtainSteps.Result.DONE) {
			Exchange.emit("obtain", "action", "step done", "step", s.toString(), "s", (System.currentTimeMillis() - stepSince) / 1000);
			fails.remove(s.way());
		} else fail(s, why);
		return false;
	}

	private static void fail(ObtainPlan.Step s, String why) {
		int n = fails.merge(s.way(), 1, Integer::sum);
		// once again at once (a mob gone, a block not reached); twice: that way left for five minutes, another taken
		long rest = n >= 2 ? 300_000 : 0;
		if (rest > 0) blocked.put(s.way(), System.currentTimeMillis() + rest);
		Exchange.emit("obtain", "action", "failed", "step", s.toString(), "way", s.way(), "why", why, "times", n, "rest_s", rest / 1000);
		exec = null;
	}

	private static void done(LocalPlayer p) {
		ended("done", null);
		// (order-ui) an asked order says where its goods are, decided before its done event (the whisper and the bridge read it)
		Hand h = asked ? handOf(p) : null;
		boolean bag = h != null && h.goods().contains("bag");
		Exchange.emit("obtain", "action", "done", "item", item, "count", count, "have", ObtainSteps.count(p, item), "steps", steps,
			"s", (System.currentTimeMillis() - since) / 1000, "stored", storeTotal > 0 ? storeTotal : null,
			"goods", h == null ? null : h.goods(), "kept", h == null ? null : h.kept(),
			"x", bag ? p.getBlockX() : null, "y", bag ? p.getBlockY() : null, "z", bag ? p.getBlockZ() : null,
			"world", bag ? p.level().dimension().identifier().getPath() : null);
		String it = item, who = by;
		item = null;
		step = null;
		exec = null;
		asked = false;
		save();
		HeldKeys.releaseAll();
		if (h == null || h.goods().equals("bringing")) { deliver(p, it, who); return; }
		// kept: the buddy watches where it is, with the goods where the done event said
		watching = true;
		if (h.kept() != null) Exchange.emit("obtain", "action", "keeps", "item", it, "for", who, "why", h.kept());
	}

	/**
	 * (order-ui) Where an asked order's goods are at done. {@code goods}: {@code chests} (all in the base's chests), {@code
	 * chests and bag}, {@code bag}, {@code bringing} (handed over now, Dump) or {@code unknown} (none in the bag and none
	 * stored); {@code kept}: why goods that were to be handed over stay in the bag.
	 */
	record Hand(String goods, String kept) {}

	private static Hand handOf(LocalPlayer p) {
		boolean base = homeBed != null && Alto.playsWhole(item);
		// the goods in the bag, every kind of a general name and the offhand too; and whether the handover (deliver) finds a
		// stack of the item itself in the bag's 36 slots
		int bag = 0;
		boolean gives = false;
		var in = p.getInventory();
		java.util.Set<String> kinds = ObtainSteps.kinds(item);
		for (int i = 0; i < 36; i++) {
			if (in.getItem(i).isEmpty()) continue;
			String id = AfkHelperClient.itemId(in.getItem(i));
			if (kinds.contains(id)) bag += in.getItem(i).getCount();
			if (id.equals(item)) gives = true;
		}
		if (!p.getOffhandItem().isEmpty() && kinds.contains(AfkHelperClient.itemId(p.getOffhandItem()))) bag += p.getOffhandItem().getCount();
		var conn = AfkHelperClient.mc().getConnection();
		boolean online = by != null && conn != null && conn.getPlayerInfo(by) != null;
		boolean seen = false;
		if (by != null) for (var o : p.level().players()) if (o != p && o.getGameProfile().name().equalsIgnoreCase(by)) seen = true;
		String stays = Follow.staying() ? "told to stay" : Follow.target() == null && Base.keeper() != null ? "keeps the base" : null;
		return hand(base, storeTotal, Math.max(0, bag - (storeTotal > 0 ? storeKeep : 0)), gives, by, online, seen, stays,
			AfkConfig.get().afkAfterOrder);
	}

	/**
	 * Where an asked order's goods go, from what the buddy knows at done. With a base the order used ({@code base}): the base's
	 * chests (the store at home put {@code stored} there), and the bag for what it could not; never handed over, the asker
	 * and the receiver only hear where they are. Without: to the receiver {@code to}, only where a handover can begin (Dump
	 * needs the buddy to follow that player): online, in the buddy's world ({@code seen}), the buddy not told to stay or keeping
	 * a base ({@code stays}: which, or null), and AFK mode not coming back on at the end of the order ({@code afk}); else kept
	 * in the bag, and why. {@code bag}: the goods in the bag besides what it held before a store; {@code gives}: the handover
	 * finds a stack of them to throw.
	 */
	static Hand hand(boolean base, int stored, int bag, boolean gives, String to, boolean online, boolean seen, String stays, boolean afk) {
		if (base || to == null || to.isBlank() || !gives)
			return new Hand(stored > 0 ? (bag > 0 ? "chests and bag" : "chests") : bag > 0 ? "bag" : "unknown", null);
		if (!online) return new Hand("bag", "not online");
		if (stays != null) return new Hand("bag", stays);
		if (afk) return new Hand("bag", "afk");
		if (!seen) return new Hand("bag", "far");
		return new Hand("bringing", null);
	}

	/**
	 * To whoever ordered: the stacks of the item handed over the way a dump does (Dump: thrown at their feet, watched,
	 * picked up again and thrown once more, three tries), with the buddy following them for it. Nobody named, or the buddy
	 * follows someone else: it keeps them and watches where it is.
	 */
	private static void deliver(LocalPlayer p, String it, String who) {
		if (who == null || who.isBlank()) { watching = true; return; }
		java.util.Set<Integer> slots = new java.util.HashSet<>();
		var in = p.getInventory();
		for (int i = 0; i < 36; i++) if (!in.getItem(i).isEmpty() && AfkHelperClient.itemId(in.getItem(i)).equals(it)) slots.add(i);
		if (slots.isEmpty()) { watching = true; return; }
		// not on the server: kept, and it watches where it is (a follow of nobody walked off to look)
		var conn = AfkHelperClient.mc().getConnection();
		if (conn == null || conn.getPlayerInfo(who) == null) {
			watching = true;
			Exchange.emit("obtain", "action", "keeps", "item", it, "for", who, "why", "not online");
			return;
		}
		Dump.giveBack(slots, who);
		if (!who.equalsIgnoreCase(Follow.target())) {
			JsonObject f = new JsonObject();
			f.addProperty("cmd", "follow");
			f.addProperty("player", who);
			Follow.command(f);
		}
		watching = Follow.target() == null;
		Exchange.emit("obtain", "action", "deliver", "item", it, "to", who, "stacks", slots.size());
	}

	// ---------- what the planner may know, from the game ----------

	/** The world as the buddy sees it, for {@link ObtainPlan}. */
	static final class GameHave implements ObtainPlan.Have {
		final LocalPlayer p;
		final Level level;
		final Map<String, Integer> inv = new HashMap<>();

		/** (the costly things) Only the stacks this says yes to count, in the bag and worn; null for all (Alto.packBag). */
		final java.util.function.Predicate<ItemStack> only;

		GameHave(LocalPlayer p) {
			this(p, null);
		}

		GameHave(LocalPlayer p, java.util.function.Predicate<ItemStack> only) {
			this.p = p;
			this.level = p.level();
			this.only = only;
			var in = p.getInventory();
			for (int i = 0; i < 36; i++) add(in.getItem(i));
			add(p.getOffhandItem());
		}

		private void add(ItemStack s) {
			// a tool or armour piece near its end counts as gone already, so a new one is made while the old still works (its
			// last two stone pickaxes wore through on the way down and left it shut in with three uses)
			if (s.isEmpty() || Work.lowWear(s)) return;
			if (only != null && !only.test(s)) return;
			inv.merge(AfkHelperClient.itemId(s), s.getCount(), Integer::sum);
		}

		public int inv(String item) { return inv.getOrDefault(item, 0); }

		public int worn(String item) {
			int n = 0;
			for (net.minecraft.world.entity.EquipmentSlot sl : new net.minecraft.world.entity.EquipmentSlot[] { net.minecraft.world.entity.EquipmentSlot.HEAD,
					net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET,
					// the off hand too: the shield held there was not counted, and it made a second one of its iron
					net.minecraft.world.entity.EquipmentSlot.OFFHAND }) {
				ItemStack s = p.getItemBySlot(sl);
				if (!s.isEmpty() && !Work.lowWear(s) && AfkHelperClient.itemId(s).equals(item) && (only == null || only.test(s))) n++;
			}
			return n;
		}

		/** What the base's known chests hold of it in this dimension: an order may take everything. */
		public int base(String item) {
			int n = 0;
			for (BlockPos c : Stash.chestsWith(item, level.dimension().identifier().toString(), p.blockPosition())) n++;
			return n == 0 ? 0 : Stash.inChests(item);
		}

		public boolean station(String block) {
			for (BlockPos q : BlockScan.places(block))
				if (q.distSqr(p.blockPosition()) <= 12 * 12 && !badStation(q) && block.equals(ObtainSteps.id(level.getBlockState(q)))) return true;
			return false;
		}

		public Nature.Dim dim() {
			String d = level.dimension().identifier().getPath();
			return d.equals("the_nether") ? Nature.Dim.NETHER : d.equals("the_end") ? Nature.Dim.END : Nature.Dim.OVERWORLD;
		}

		/**
		 * A place seen far away is no better than one not seen: after a teleport or a death all it knew was 18,000 blocks
		 * off, stone cost more than any way round it, and a stone pickaxe gave up as "too deep".
		 */
		public double near(String block) {
			double d = BlockScan.near(block, p.blockPosition());
			return d > 256 ? -1 : d;
		}

		/** A nether portal in view: the way to the nether from the overworld, or back from the nether. */
		public boolean portal(Nature.Dim to) {
			Nature.Dim here = dim();
			if (here == to || here == Nature.Dim.END) return false;
			for (BlockPos q : BlockScan.places("nether_portal"))
				if (q.distSqr(p.blockPosition()) <= 96 * 96 && "nether_portal".equals(ObtainSteps.id(level.getBlockState(q)))) return true;
			return false;
		}

		/** The stronghold's portal room in view, or found before on this server. */
		public boolean known(String place) {
			if (!place.equals("@stronghold") || dim() != Nature.Dim.OVERWORLD) return false;
			if (portalRoom != null) return true;
			for (BlockPos q : BlockScan.places("end_portal_frame")) { portalRoom = q.immutable(); return true; }
			return false;
		}

		public double nearMob(String mob) {
			double best = -1;
			for (Entity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48, 24, 48))) {
				if (!e.isAlive() || ((LivingEntity) e).isBaby()) continue;
				if (!BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(mob)) continue;
				double d = e.distanceTo(p);
				if (best < 0 || d < best) best = d;
			}
			return best;
		}

		/**
		 * Planning for the kit and the other things fetched beside the order: the ways too deep for the kit are left out
		 * then, and only then (left out of the order's own plan too, they made it give up for want of a water bucket's iron).
		 */
		boolean kit;

		public boolean blocked(String way) {
			long now = System.currentTimeMillis();
			Long u = blocked.get(way), t = kit ? tooDeep.get(way) : null;
			return u != null && u > now || t != null && t > now;
		}

		public boolean silk() {
			var in = p.getInventory();
			for (int i = 0; i < 36; i++) {
				ItemStack s = in.getItem(i);
				if (!s.isEmpty() && s.getEnchantments().keySet().stream().anyMatch(h -> h.is(Enchantments.SILK_TOUCH))) return true;
			}
			return false;
		}
	}

	/** For the panel and the bridge: the order, the step, how long. */
	static Map<String, Object> state() {
		Map<String, Object> m = new java.util.LinkedHashMap<>();
		if (!on()) return m;
		m.put("item", item);
		m.put("count", count);
		m.put("by", by);
		m.put("step", step == null ? null : step.toString());
		m.put("since", since);
		return m;
	}

	static List<String> blockedWays() { return new ArrayList<>(blocked.keySet()); }

	private static final ObtainSafe.Flee flee = new ObtainSafe.Flee();

	/** A furnace of this order with something of it inside, put in by a smelt that was broken off. */
	private static BlockPos furnaceFull;

	static void furnaceHolds(BlockPos at) { furnaceFull = at.immutable(); }

	/** Stations it could not get at, for a while: the planner counts them as not there. */
	private static final Map<BlockPos, Long> badStations = new HashMap<>();

	static void stationOutOfReach(BlockPos at) {
		badStations.put(at.immutable(), System.currentTimeMillis() + 600_000);
		Exchange.emit("obtain", "action", "station out of reach", "x", at.getX(), "y", at.getY(), "z", at.getZ());
	}

	static boolean badStation(BlockPos at) { Long u = badStations.get(at); return u != null && u > System.currentTimeMillis(); }

	/** The order's own step builds or lights a nether portal. */
	static boolean buildingPortal() { return exec instanceof ObtainSteps.Portal; }

	/** A furnace with something in it that is not this order's: on a server another player's work, passed by as well. */
	static void stationInUse(BlockPos at) {
		badStations.put(at.immutable(), System.currentTimeMillis() + 600_000);
		Exchange.emit("obtain", "action", "station in use", "x", at.getX(), "y", at.getY(), "z", at.getZ());
	}

	/** A furnace of this order: one it placed, or the one a broken-off smelt filled. */
	static boolean ownStation(BlockPos at) { return at != null && (placed.containsKey(at) || at.equals(furnaceFull)); }

	/** (slime_on_way) this far apart (ms); at most ObtainRoute.SLIME_WAYS in an order. */
	static final long SLIME_WAY_GAP = 10 * 60_000L;

	private static boolean slimeWayWanted(LocalPlayer p, long now) {
		if (!Alto.slimeOnWayOn() || !ObtainRoute.on()) return false;
		return ObtainRoute.slimeWayDue(ObtainRoute.phase(), now, slimeWayNext, slimeWays, ObtainSteps.count(p, "slime_ball"), inMenuNow(p))
			&& ObtainSafe.slimeNear(p, ObtainSafe.SLIME_SIGHT) && !Alto.routeNeedsNoBall();
	}

	private static long retryAt, nextThrow, lastMovedAt, upFailedAt, dryFailedAt, scanWaitFrom, kitRetryAt;
	private static int kitUnmet;
	/** (slime_on_way) when the next slime on the way may cut in, and how many did in this order. */
	private static long slimeWayNext;
	private static int slimeWays;

	/**
	 * A step only the surface has (trees, the animals of the fields), none of it near, and the buddy deep under the ground
	 * in the overworld: more than six blocks of it overhead and no sky.
	 */
	static boolean wantsSurface(ObtainPlan.Step s, LocalPlayer p) {
		Level level = p.level();
		if (!level.dimension().equals(Level.OVERWORLD) || s.sources().isEmpty()) return false;
		BlockPos f = p.blockPosition();
		if (level.canSeeSky(f.above())) return false;
		int sky = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, f.getX(), f.getZ());
		if (sky - f.getY() <= 6) return false;
		if (s.act() == ObtainPlan.Act.MINE) {
			for (String src : s.sources()) {
				Nature.Place pl = Nature.block(src);
				if (pl == null || pl.where() != Nature.Where.SURFACE) return false;
				for (BlockPos q : BlockScan.places(src)) if (q.distSqr(f) < 24 * 24) return false;
			}
			return true;
		}
		if (s.act() == ObtainPlan.Act.KILL) {
			for (String src : s.sources()) {
				Nature.Place pl = Nature.mob(src);
				if (pl == null || pl.where() != Nature.Where.SURFACE) return false;
				for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, p.getBoundingBox().inflate(24)))
					if (e.isAlive() && ObtainSafe.type(e).equals(src)) return false;
			}
			return true;
		}
		return false;
	}
	private static BlockPos lastPos, lastSky;
	private static net.minecraft.resources.ResourceKey<Level> lastSkyDim;

	/** Where it last stood under the open sky in the world it is in, or null. */
	static BlockPos lastSky() {
		LocalPlayer p = AfkHelperClient.mc().player;
		return p != null && p.level().dimension().equals(lastSkyDim) ? lastSky : null;
	}
	private static net.minecraft.world.phys.Vec3 wetPos;
	private static long wetMovedAt;

	/** The stronghold's portal room, once a frame of it was seen (kept for the order; a new connection forgets it). */
	static BlockPos portalRoom;

	/** The marks that outlive an order (RunMemories): the portal room, the last open sky, the stall's and the swim's watch. */
	static int remembered() {
		return (portalRoom != null ? 1 : 0) + (lastSky != null ? 1 : 0) + (lastPos != null ? 1 : 0) + (wetPos != null ? 1 : 0);
	}

	/** An order on disk with none under way: one left open at a disconnect, taken up by newConnection (RunMemories). */
	static int openOrder() { return !on() && java.nio.file.Files.exists(file()) ? 1 : 0; }

	static void forgetOpenOrder() {
		try { if (!on()) java.nio.file.Files.deleteIfExists(file()); } catch (java.io.IOException ignored) {}
	}

	static void forgetRun() {
		portalRoom = lastSky = lastPos = null;
		lastSkyDim = null;
		wetPos = null;
		lastMovedAt = retryAt = scanWaitFrom = nextThrow = wetMovedAt = 0;
	}

	/**
	 * Before the fight of Follow's chain: monsters it cannot win against are run from (ObtainSafe.outmatched), and the
	 * step under way waits. True while it runs.
	 */
	static boolean flee(Minecraft mc, LocalPlayer p) {
		// no order (resting till the morning after one given up): the rest's own shelter, nothing of an order's
		if (item == null) return false;
		var foes = ObtainSafe.foes(p);
		long now = System.currentTimeMillis();
		// shooters only: into the ground where it stands, before any run or fight (the flight and the fight took the keys
		// back every second, and two skeletons killed it in three arrows each). The shelter runs here, in the flight's place
		// in the chain, until the shooters are gone
		// walled in, the walls hold off the melee ones too; and under the ground monsters on their way are walled out first
		// hit by one at arm's length while it holds: whatever the walls look like, they hold nothing; the fight, not the wait
		// (a zombie hit it four times in a box it took for shut, and it stood and ate)
		if (p.hurtTime > 0 && p.getLastHurtByMob() instanceof net.minecraft.world.entity.monster.Monster && ObtainSafe.meleeNear(p)) beatenAt = now;
		boolean beaten = now - beatenAt < 4000 && ObtainSafe.meleeNear(p);
		if (beaten && exec instanceof ObtainSafe.Shelter bs && bs.duck) {
			if (bs.sealed) Exchange.emit("obtain", "action", "shelter", "what", "hit inside: fights", "hp", p.getHealth());
			bs.sealed = false;
			return false;
		}
		boolean holding = exec instanceof ObtainSafe.Shelter sh && sh.duck && (sh.sealed || !ObtainSafe.meleeNear(p));
		// a skeleton at arm's length while the walls are not shut: the fight (one stood in the cell a wall went into, and the
		// buddy kept trying that wall while it shot five times)
		boolean shut = exec instanceof ObtainSafe.Shelter sh0 && sh0.sealed;
		if (!shut && ObtainSafe.shooterClose(p)) return false;
		boolean seal = !holding && !ObtainSafe.duck(p, foes) && ObtainSafe.seal(p, foes);
		if (holding || seal || ObtainSafe.duck(p, foes)) {
			if (!(exec instanceof ObtainSafe.Shelter sh2 && sh2.duck)) {
				if (exec != null) exec.stop();
				ObtainSafe.Shelter s = new ObtainSafe.Shelter(true);
				s.duck = true;
				s.walls = seal;
				exec = s;
				step = new ObtainPlan.Step(ObtainPlan.Act.SPECIAL, "@shelter", 1, null, 0, List.of(), "shelter");
				stepSince = now;
				Exchange.emit("obtain", "action", "step", "step", seal ? "walled in from monsters" : "dig in from shooters", "way", "shelter", "foes", foes.size(), "hp", p.getHealth());
			}
			ObtainSteps.Result r = exec.tick(mc, p, now);
			if (r == ObtainSteps.Result.DONE || r == ObtainSteps.Result.FAIL) end(r, p);
			lastMovedAt = now;
			return true;
		}
		// under the ground a run is down a tunnel it is caught in: the fight, or the walls above
		boolean run = now >= standUntil && ObtainSafe.outmatched(p, foes) && ObtainSafe.roomToRun(p);
		// a run that does not shake it off: hit again by one at arm's length a second and a half into the flight, it stands
		// and fights (a burning zombie hit it five times from behind down a slope, 20 to 1)
		if (run) {
			if (fleeFrom == 0) { fleeFrom = now; fleeHp = p.getHealth(); }
			else if (now - fleeFrom > 1500 && p.getHealth() < fleeHp - 1 && ObtainSafe.meleeNear(p)) {
				Exchange.emit("obtain", "action", "stands and fights", "hp", p.getHealth(), "foes", foes.size());
				standUntil = now + 10_000;
				fleeFrom = 0;
				run = false;
			}
		} else fleeFrom = 0;
		// standing to fight: no running on (the flight ran two seconds more after it stood, and took two hits)
		if (now < standUntil) flee.reset();
		// a flight with no way away is no flight: the fight takes over (it returned true all the same and stood there)
		return flee.tick(mc, p, run ? foes : List.of(), now);
	}

	private static long fleeFrom, standUntil, beatenAt;
	private static float fleeHp;

	/** The screen of a step shut from outside (a fight): the step starts that part again. */
	static void menuClosed() { if (exec != null) exec.menuClosed(); }
}
