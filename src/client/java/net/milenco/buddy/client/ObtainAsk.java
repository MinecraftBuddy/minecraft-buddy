package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * An order asked first and started only at a yes (docs/obtain.md, Ordering). The panel, the Telegram bridge and a
 * whisper ask: the buddy works the order out (item, count, who gets it, the base), says how likely it is to come home and
 * what to know about it (the notes), and holds it for five minutes. A yes starts it as a plain order; a no, a stop or
 * the five minutes drop it. One order waits at a time, in memory only.
 *
 * <p>Exchange: {@code "ask":true} with an order holds it (event {@code obtain} {@code asked}), {@code "confirm":true}
 * starts it, {@code "confirm":false} drops it (event {@code dropped}), {@code "say":"<words>"} hands over a player's words
 * ({@link ObtainWords}: an order, yes, no, stop or nothing), {@code "from":"<player>"} who asks. A command with none of
 * {@code ask}, {@code confirm} and {@code say} is no business of this class: it starts at once, as it always did.
 *
 * <p>An order asked by whisper gets its answers by whisper, to that player only: the question, and one line when the
 * order starts, is done, is given up or ends in a death; also when it lapses, is replaced or called off before the yes, and
 * when a costly piece could not be left at the base. Each says what happens in the player's terms, never the internals.
 */
final class ObtainAsk {
	private ObtainAsk() {}

	/** How long an asked order waits for its yes. */
	static final long WAIT_MS = 5 * 60_000L;
	/**
	 * The longest text of a whisper where no msg command gives its room (room): the chat's 256 characters less a msg command
	 * and a long name.
	 */
	static final int LINE = 200;
	static final String OVERWORLD = "minecraft:overworld";

	/** The order that waits for a yes. {@code via} is "pm" for a whisper, null otherwise. */
	static final class Pending {
		final String item, by, from, via;
		final int count;
		final BlockPos base;
		/** The order's own fields that go on with it unchanged at the yes ("place", "place_dim"). */
		final JsonObject extra;
		/** The order's own choice of the costly things, on top of the switches (ObtainCostly.Own), and its words that name none. */
		final Map<ObtainCostly.Thing, Boolean> own;
		final List<String> ownUnknown;
		final long at;
		/** The estimate and the notes; worked out again when a costly switch changes while the order waits (switched). */
		volatile ObtainChance.Est chance;
		volatile List<String> notes = List.of();

		Pending(String item, int count, String by, String from, String via, BlockPos base, JsonObject extra, ObtainCostly.Own own, long at, ObtainChance.Est chance) {
			this.item = item;
			this.count = count;
			this.by = by;
			this.from = from;
			this.via = via;
			this.base = base;
			this.extra = extra;
			this.own = own.things();
			this.ownUnknown = own.unknown();
			this.at = at;
			this.chance = chance;
		}

		/** The order in words: "4 diamond blocks", with "for Alex" when someone else gets them, and its own choice of the costly things. */
		String what() {
			return ObtainWords.said(item, count) + (by != null && !by.equalsIgnoreCase(from) ? " for " + by : "") + ObtainCostly.said(own);
		}
	}

	private static volatile Pending pending;

	static Pending pending() { return pending; }

	/** A command for this class: it asks, answers or says something in words. */
	static boolean takes(JsonObject o) {
		return o.has("ask") && bool(o, "ask") || o.has("confirm") || o.has("say");
	}

	// ---------- the exchange's command ----------

	static void command(JsonObject o) {
		lapse(System.currentTimeMillis());
		String from = str(o, "from");
		if (o.has("confirm")) {
			if (bool(o, "confirm")) confirm(ObtainCostly.own(o));
			else if (!drop("cancelled")) Exchange.emit("error", "msg", "obtain: no order waits for an answer");
			return;
		}
		JsonObject order = o;
		if (o.has("say")) {
			String say = str(o, "say");
			ObtainWords.Said s = ObtainWords.parse(say, from, Obtain::orderable);
			switch (s.kind()) {
				case YES -> { confirm(s.own()); return; }
				case NO -> { no(); return; }
				case STOP -> { stopAll(); return; }
				case STATUS -> { Obtain.command(cmd()); return; }
				case COUNT -> { Exchange.emit("error", "msg", "obtain: a count from 1 to " + ObtainWords.MAX); return; }
				case UNKNOWN -> { Exchange.emit("error", "msg", "obtain: no way known to " + (s.rest().isEmpty() ? say : s.rest())); return; }
				// the costly things: the event costly says what changed and what is off (ObtainCostly.say)
				case EXCLUDE, INCLUDE -> { ObtainCostly.say(s.kind() == ObtainWords.Kind.EXCLUDE, s.rest()); return; }
				case ORDER -> order = words(o, s, from);
				default -> { Exchange.emit("error", "msg", "obtain: not understood: " + say); return; }
			}
		}
		// words without ask: the order at once, as a plain command
		if (!bool(o, "ask")) { Obtain.command(plain(order)); return; }
		ask(order, from, null);
	}

	/** The order said in words as the command's fields: item, count, and who gets it (the words', the command's, the asker). */
	private static JsonObject words(JsonObject o, ObtainWords.Said s, String from) {
		JsonObject c = plain(o);
		c.addProperty("item", s.item());
		c.addProperty("count", s.count());
		String to = s.to() != null ? s.to() : str(o, "by") != null ? str(o, "by") : from;
		c.remove("by");
		if (to != null && !to.isBlank()) c.addProperty("by", to);
		own(c, s.own());
		return c;
	}

	/** The words' own choice of the costly things into the command's fields, the words that name none too (they come back as a note). */
	private static void own(JsonObject c, ObtainCostly.Own own) {
		ObtainCostly.put(c, own.things());
		for (boolean with : new boolean[]{false, true}) {
			String k = with ? "with" : "without";
			for (String w : with ? own.unknownWith() : own.unknownWithout()) {
				if (!c.has(k)) c.add(k, new JsonArray());
				c.getAsJsonArray(k).add(w);
			}
		}
	}

	/** The command without this class's fields: what Obtain.command takes the old way. */
	private static JsonObject plain(JsonObject o) {
		JsonObject c = o.deepCopy();
		for (String k : List.of("ask", "confirm", "say", "from")) c.remove(k);
		if (!c.has("cmd")) c.addProperty("cmd", "obtain");
		return c;
	}

	private static JsonObject cmd() {
		JsonObject c = new JsonObject();
		c.addProperty("cmd", "obtain");
		return c;
	}

	// ---------- asking ----------

	/**
	 * Holds the order until a yes: worked out as Obtain.command does, its base found (the command's, else the asker's, the
	 * receiver's or the base kept now), its estimate and notes said in the event {@code asked}. A pending order before it is
	 * dropped. Null, with an error event, for an order that cannot be asked.
	 */
	static Pending ask(JsonObject o, String from, String via) {
		String it = o.has("item") ? VanillaData.plain(o.get("item").getAsString().trim().toLowerCase(Locale.ROOT)) : "";
		int n = o.has("count") ? Math.max(1, Math.min(ObtainWords.MAX, o.get("count").getAsInt())) : 1;
		if (it.isEmpty()) { Exchange.emit("error", "msg", "obtain: which item?"); return null; }
		if (!VanillaData.present()) { Exchange.emit("error", "msg", "obtain: the game's data is not on the classpath"); return null; }
		if (!Obtain.orderable(it)) { Exchange.emit("error", "msg", "obtain: no way known to " + it); return null; }
		// the mod off or a server not on its list: the order would never run (Follow's chain waits), so it is not asked
		if (!AfkHelperClient.active()) { Exchange.emit("error", "msg", "obtain: the mod is off, or this server is not one it plays on"); return null; }
		String by = str(o, "by");
		if (by == null || by.isBlank()) by = from == null || from.isBlank() ? null : from;
		if (from != null && from.isBlank()) from = null;
		BlockPos base = Obtain.baseOf(o);
		if (base == null) base = firstBase(java.util.Arrays.asList(from, by, Base.keeper()), name -> Tap.base(name, OVERWORLD));
		LocalPlayer p = AfkHelperClient.mc().player;
		JsonObject extra = new JsonObject();
		for (String k : List.of("place", "place_dim")) if (o.has(k)) extra.add(k, o.get(k));
		ObtainCostly.Own own = ObtainCostly.own(o);
		ObtainChance.Est chance = ObtainChance.of(it, n, elytra(p, own.things()));
		// (the asker's own new order needs no line about the one it replaces)
		drop("another order asked", from);
		Pending q = new Pending(it, n, by, from, via, base, extra, own, System.currentTimeMillis(), chance);
		q.notes = List.copyOf(notes(q, p));
		pending = q;
		Map<String, Object> ev = new LinkedHashMap<>();
		ev.put("action", "asked");
		ev.put("item", it);
		ev.put("count", n);
		ev.put("by", by);
		ev.put("from", from);
		ev.put("what", q.what());
		if (chance != null) {
			ev.put("chance", chance.pct());
			ev.put("chance_said", chance.line(true));
			ev.put("chance_runs", chance.runs());
			ev.put("chance_died", chance.died());
			ev.put("chance_from", chance.from());
			ev.put("chance_kit", chance.kit());
		}
		ev.put("notes", q.notes);
		ev.put("expires_s", WAIT_MS / 1000);
		ev.put("until", q.at + WAIT_MS);
		if (base != null) ev.put("base", List.of(base.getX(), base.getY(), base.getZ()));
		if (via != null) ev.put("via", via);
		Exchange.emit("obtain", ev);
		return q;
	}

	/**
	 * The estimate's kit as the order's start reads it: an elytra in the bag or worn (Obtain.start), and the elytra not
	 * switched off, nor left out by the order itself (a costly thing that stays at the base).
	 */
	private static boolean elytra(LocalPlayer p, Map<ObtainCostly.Thing, Boolean> own) {
		return p != null && (ObtainSteps.count(p, "elytra") > 0
			|| AfkHelperClient.itemId(p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)).equals("elytra"))
			&& !ObtainCostly.off(own).contains(ObtainCostly.Thing.ELYTRA);
	}

	/** The first of these players with a base on file, as {@code lookup} finds it; null for none. Blank names are skipped. */
	static <T> T firstBase(List<String> names, Function<String, T> lookup) {
		for (String n : names) {
			if (n == null || n.isBlank()) continue;
			T b = lookup.apply(n);
			if (b != null) return b;
		}
		return null;
	}

	/**
	 * What to know about the order before the yes, in plain sentences without a name or a pronoun for the buddy (a whisper,
	 * the bridge and the panel all say them as they are): each says what will happen in the player's terms, then what it
	 * means for this order, and where there is one, what the player can do. The one place for them: the base, the place the
	 * order heads for (Places, when none was given with it), the order under way here, and last a structure known that
	 * serves it (Structures).
	 */
	static List<String> notes(Pending q, LocalPlayer p) {
		List<String> n = new ArrayList<>();
		String unknown = ObtainCostly.unknownNote(q.ownUnknown);
		if (unknown != null) n.add(unknown);
		double dist = -1, flat = -1;
		int dy = 0;
		boolean overworld = p != null && p.level().dimension().equals(Level.OVERWORLD);
		if (q.base != null && overworld) {
			dist = p.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(q.base));
			// along the ground, as home first's give-up measures it (Obtain.homeFirstGivesUp)
			flat = Math.hypot(p.getX() - (q.base.getX() + 0.5), p.getZ() - (q.base.getZ() + 0.5));
			dy = p.blockPosition().getY() - q.base.getY();
		}
		String b = baseNote(q.base != null, Alto.playsWhole(q.item), dist, flat, dy, q.chance != null);
		if (b != null) n.add(b);
		// an order takes blocks where it finds them; round the base only ground (the base guard's box and its grounds)
		n.add(q.base != null ? BUILDS_NOTE : BUILDS_NOTE_NO_BASE);
		// what the base's chests already hold of it, as the buddy last saw them on this server (heldInBase); a container the
		// world in view shows gone is none
		if (q.base != null) {
			Level level = overworld ? p.level() : null;
			int held = heldInBase(ObtainSteps.kinds(q.item), Profiles.key(), "minecraft:overworld", q.base, Obtain.PACK_NEAR,
				Containers.looks(), Stash.looks(),
				pos -> level != null && level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof net.minecraft.world.Container));
			String h = heldNote(q.item, held);
			if (h != null) n.add(h);
		}
		// (places_known) the place known for an order that needs a far biome; a place given with the order wins
		if (!q.extra.has("place")) {
			String pl = Places.note(q.item, q.base);
			if (pl != null) n.add(pl);
		}
		n.addAll(costlyNotes(q, p));
		// AFK mode holds the buddy where it stands: a yes takes it off for the order (afkOff)
		if (AfkConfig.get().afk) n.add(AFK_NOTE);
		if (Obtain.item() != null) n.add(replaceNote(ObtainWords.said(Obtain.item(), Obtain.count())));
		// the nearest structure known that serves the item: what the buddy knows, not where the order goes; last, so a whisper
		// too long for its lines cuts this one rather than one that changes the order
		String st = Structures.note(q.item, q.base);
		if (st != null) n.add(st);
		return n;
	}

	/**
	 * (the costly things, ObtainCostly) The notes for the things switched off that matter for this order: what the buddy
	 * wears or carries of them (left at the base first, or along when there is none), what the base's chests keep back, the
	 * fire resistance of a nether order, the elytra of a far biome, and that the estimate is for the full kit. None with
	 * every switch on.
	 */
	private static List<String> costlyNotes(Pending q, LocalPlayer p) {
		java.util.Set<ObtainCostly.Thing> off = ObtainCostly.off(q.own);
		if (off.isEmpty()) return List.of();
		boolean base = q.base != null && Alto.playsWhole(q.item) && Alto.packOn();
		// the autopilot's filter as this order would have it while the bag is counted, then the order under way's again
		Alto.costly(off);
		Map<String, Integer> carried;
		try {
			carried = carriedOf(p);
		} finally {
			ObtainCostly.push();
		}
		List<String> pieces = new ArrayList<>();
		for (var e : carried.entrySet()) pieces.add(ObtainCostly.piece(e.getKey(), e.getValue()));
		java.util.Set<String> biomes = Places.wanted(q.item);
		String far = null;
		if (!biomes.isEmpty()) {
			java.util.Set<String> kinds = new java.util.TreeSet<>();
			for (String b : biomes) kinds.add(PlaceBook.kind(b));
			far = String.join(" or ", kinds);
		}
		boolean nether = Alto.needsNether(q.item);
		boolean pick = base && off.contains(ObtainCostly.Thing.DIAMOND_TOOLS) && takesDiamondPickaxe(q.item);
		return ObtainCostly.notes(off, pieces, base, nether, far, pick, q.chance != null, q.chance != null && "none".equals(q.chance.kit()));
	}

	/** Per item: the planner's way from an empty bag takes a diamond pickaxe (obsidian, ancient debris and what is made of them). */
	private static final Map<String, Boolean> DIAMOND_PICK = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * The order takes a diamond pickaxe: the planner's way to it from an empty bag makes one, or mines a block only a diamond
	 * pickaxe breaks. False for an item the planner has no way to (the autopilot's catalogue then decides on the way).
	 */
	static boolean takesDiamondPickaxe(String item) {
		if (item == null || !VanillaData.present()) return false;
		return DIAMOND_PICK.computeIfAbsent(VanillaData.plain(item), it -> {
			try {
				ObtainPlan.Plan plan = ObtainPlan.plan(it, 1, new ObtainPlan.Have() { public int inv(String x) { return 0; } });
				for (ObtainPlan.Step st : plan.steps()) {
					if ("diamond_pickaxe".equals(st.item())) return true;
					if (st.act() != ObtainPlan.Act.MINE) continue;
					for (String block : st.sources()) {
						String[] tool = ObtainPlan.toolFor(block);
						if (tool != null && "pickaxe".equals(tool[0]) && "3".equals(tool[1])) return true;
					}
				}
			} catch (RuntimeException e) {
				// no plan: nothing said
			}
			return false;
		});
	}

	/**
	 * (the costly things) A switch changed while an order waits for its yes: its estimate and notes worked out again, so the
	 * panel's card and the yes go by the switches as they are now. True when an order waits.
	 */
	static boolean switched() {
		Pending q = pending;
		if (q == null) return false;
		LocalPlayer p = AfkHelperClient.mc().player;
		q.chance = ObtainChance.of(q.item, q.count, elytra(p, q.own));
		q.notes = List.copyOf(notes(q, p));
		return true;
	}

	/** What the buddy wears and carries of the things the autopilot's filter leaves at the base, item id to count. */
	private static Map<String, Integer> carriedOf(LocalPlayer p) {
		Map<String, Integer> carried = new java.util.TreeMap<>();
		if (p == null) return carried;
		for (int i = 0; i < 36; i++) carriedAdd(carried, p.getInventory().getItem(i));
		for (var sl : new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD,
				net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS,
				net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.OFFHAND})
			carriedAdd(carried, p.getItemBySlot(sl));
		return carried;
	}

	private static void carriedAdd(Map<String, Integer> carried, net.minecraft.world.item.ItemStack st) {
		if (Alto.leaves(st)) carried.merge(AfkHelperClient.itemId(st), st.getCount(), Integer::sum);
	}

	/**
	 * The base's note. {@code whole}: the autopilot plays the order (only then is the base packed from and gone home to);
	 * {@code dist}: from the bed in the overworld, -1 elsewhere; {@code flat}: the same along the ground; {@code dy}: blocks
	 * the buddy stands above the bed (below: negative); {@code figure}: an estimate is said with the order.
	 */
	static String baseNote(boolean base, boolean whole, double dist, double flat, int dy, boolean figure) {
		if (!base) return "No base is set: nothing comes from chests, only what is in the bag now is used."
			+ (figure ? " The estimate counts on a stocked base, so expect less." : "")
			+ " A base is set by tapping a bed with an empty hand close by.";
		if (!whole) return "An order for this item does not use the base yet: nothing comes from its chests, only what is in the bag now is used."
			+ (figure ? " Expect less than the estimate." : "");
		if (dist < 0) return "First goes home to the base in the overworld, to take armour, tools and food from its chests.";
		// far, or close by but above or under it (Obtain.homeFirstDue): home first, the base's place in the words of its give-up
		if (!Obtain.homeFirstDue(dist, dy)) return null;
		return "First goes home to the base, " + Obtain.baseWhere(dist, flat, -dy) + ", to take armour, tools and food from its chests.";
	}

	/** The note when the base's chests already hold some of the item, as last seen; null for none. */
	static String heldNote(String item, int held) {
		return held <= 0 ? null : "The base's chests already hold " + ObtainWords.said(item, held) + ".";
	}

	/** The slots of a double chest's menu: a look of that size is of a double chest, kept under both halves. */
	static final int DOUBLE_CHEST = 54;
	/**
	 * A chest record (Stash) this much later than the container's last look (Containers) is an open that look missed: the
	 * buddy's own visit closes the chest within seconds of the last change it records.
	 */
	static final long MISSED_OPEN_MS = 60_000;

	/**
	 * How many of these items the base's containers held when the buddy last had each open, for heldNote: only containers of
	 * {@code server} (Profiles.key) in {@code dim}, within r blocks each way of the bed. The count is {@code opened}'s
	 * (Containers: the last look into every container the buddy had open, kept per server); one look per container, so a
	 * double chest, kept under both halves with one time, counts once. A container is left out when its look cannot be
	 * trusted: a double chest's look without its other half's (split since, or half of it forgotten), a later look of the
	 * buddy's in {@code kept} (Stash's chest records) that the container's look missed, or a block {@code gone} (the world in
	 * view has no container there now). A chest with no look on this server (a record of another server's) is none. The
	 * autopilot's memory knows no server and no time, so it is not asked: too few said is fine, too many is not.
	 */
	static int heldInBase(java.util.Set<String> ids, String server, String dim, BlockPos base, int r, List<Containers.Look> opened,
			List<Containers.Look> kept, java.util.function.Predicate<BlockPos> gone) {
		// the looks round the base, one block farther so that a double chest across the edge finds its other half
		Map<BlockPos, Containers.Look> here = new java.util.HashMap<>();
		for (Containers.Look l : opened)
			if (server.equals(l.server()) && dim.equals(l.dim()) && near(l.pos(), base, r + 1)) here.put(l.pos(), l);
		Map<BlockPos, Long> lastKept = new java.util.HashMap<>();
		for (Containers.Look l : kept)
			if (server.equals(l.server()) && dim.equals(l.dim()) && here.containsKey(l.pos())) lastKept.merge(l.pos(), l.seen(), Math::max);
		java.util.Set<BlockPos> counted = new java.util.HashSet<>();
		int n = 0;
		for (Containers.Look l : here.values()) {
			if (counted.contains(l.pos())) continue;
			// the other half: the block beside it written by the same look (one menu, one time)
			Containers.Look twin = null;
			for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				Containers.Look o = here.get(l.pos().offset(d[0], 0, d[1]));
				if (o != null && o.seen() == l.seen() && !counted.contains(o.pos())) { twin = o; break; }
			}
			counted.add(l.pos());
			if (twin != null) counted.add(twin.pos());
			if (!near(l.pos(), base, r) && (twin == null || !near(twin.pos(), base, r))) continue;
			if (twin == null && l.size() >= DOUBLE_CHEST) continue;
			if (gone.test(l.pos()) || twin != null && gone.test(twin.pos())) continue;
			long later = Math.max(lastKept.getOrDefault(l.pos(), 0L), twin == null ? 0L : lastKept.getOrDefault(twin.pos(), 0L));
			if (later > l.seen() + MISSED_OPEN_MS) continue;
			for (String id : ids) n += l.items().getOrDefault(id, 0);
		}
		return n;
	}

	private static boolean near(BlockPos a, BlockPos b, int r) {
		return Math.abs(a.getX() - b.getX()) <= r && Math.abs(a.getY() - b.getY()) <= r && Math.abs(a.getZ() - b.getZ()) <= r;
	}

	/** The note with AFK mode on. */
	static final String AFK_NOTE = "AFK mode is on: it goes off for this order and back on when the order ends.";
	/**
	 * An order mines and chops what it needs wherever that stands. Within 64 blocks of the bed only ground is broken (the
	 * autopilot's base_grounds); farther off nothing tells a build from the wild.
	 */
	static final String BUILDS_NOTE = "Within 64 blocks of the base's bed only ground is dug. Farther off the order takes what it needs where it stands, also out of a build.";
	static final String BUILDS_NOTE_NO_BASE = "Takes what the order needs where it stands, also out of a build nearby.";

	/** The note when an order is under way: a yes ends it. */
	static String replaceNote(String under) {
		return "A yes stops the order under way (" + under + ") and starts this one.";
	}

	// ---------- the answer ----------

	/** The order that waits starts, as a plain command with its base (home first when it is far). */
	static void confirm() { confirm(ObtainCostly.Own.NONE); }

	/**
	 * As confirm, the yes with a choice of its own on top of the order's ("yes, but without totems"). With words after
	 * "without" that name no costly thing the order does not start: it would take along what the player wanted left out.
	 */
	static void confirm(ObtainCostly.Own more) {
		lapse(System.currentTimeMillis());
		Pending q = pending;
		if (q == null) { Exchange.emit("error", "msg", "obtain: no order waits for a yes"); return; }
		if (!more.unknownWithout().isEmpty()) {
			Exchange.emit("error", "msg", "obtain: " + ObtainCostly.unknownNote(more.unknownWithout()));
			return;
		}
		pending = null;
		JsonObject c = cmd();
		c.addProperty("item", q.item);
		c.addProperty("count", q.count);
		if (q.by != null) c.addProperty("by", q.by);
		// (an asked order: its goods go into the base's chests where it has one, Obtain.hand)
		c.addProperty("asked", true);
		if (q.base != null) {
			JsonArray a = new JsonArray();
			a.add(q.base.getX());
			a.add(q.base.getY());
			a.add(q.base.getZ());
			c.add("base", a);
			c.addProperty("home_first", true);
		}
		for (var e : q.extra.entrySet()) c.add(e.getKey(), e.getValue());
		Map<ObtainCostly.Thing, Boolean> own = new java.util.HashMap<>(q.own);
		own.putAll(more.things());
		ObtainCostly.put(c, own);
		// (the order under way keeps its Told until its stop event: that one says another order came first)
		starting = new Told("pm".equals(q.via) ? q.from : null, q.item, q.count, q.by);
		Obtain.command(c);
		// its start event took it, or the order could not start: nothing said for it
		starting = null;
		if (!q.item.equals(Obtain.item())) return;
		// Follow's chain, where the order runs, waits in AFK mode and walks a goto's spots first: the yes is the newest word
		afkOff();
		Follow.endGoto("an order");
	}

	// ---------- AFK mode for the order ----------

	/**
	 * A yes with AFK mode on: AFK mode off for the order and back on when it ends (afkBack), whatever the end (done, stopped,
	 * given up, a death, the mod off). The hold is kept in buddy.json beside AFK mode itself (afkAfterOrder), written with it in
	 * one save: an order resumed after a restart keeps AFK mode off, and with none resumed it is on again at the first tick.
	 * AFK mode set by hand meanwhile drops the hold (Switches.setAfk). An order that replaces this one keeps the hold.
	 */
	private static void afkOff() {
		AfkConfig c = AfkConfig.get();
		if (!c.afk) return;
		c.afkAfterOrder = true;
		Switches.setAfk(false, "an order");
	}

	/** Every tick: the order that took AFK mode off is over (also its night's rest after a give-up): AFK mode on again. */
	private static void afkBack() {
		AfkConfig c = AfkConfig.get();
		if (!c.afkAfterOrder || Obtain.on()) return;
		c.afkAfterOrder = false;
		if (c.afk) { AfkConfig.save(); return; }
		Switches.setAfk(true, "the order is over");
	}

	/** Drops the order that waits, said with why; false when none waits. */
	static boolean drop(String why) {
		return drop(why, null);
	}

	/**
	 * Drops the order that waits, said with why; false when none waits. An order asked by whisper: its asker hears of it,
	 * unless {@code by} (the player whose word dropped it) is that asker, who gets the answer to that word instead.
	 */
	static boolean drop(String why, String by) {
		Pending q = pending;
		if (q == null) return false;
		pending = null;
		Exchange.emit("obtain", "action", "dropped", "item", q.item, "count", q.count, "by", q.by, "from", q.from, "why", why);
		if ("pm".equals(q.via) && q.from != null && !q.from.equalsIgnoreCase(by)) tell(q.from, droppedLine(q.what(), why));
		return true;
	}

	/** The whisper to the asker of an order dropped by something else than that player's own answer. */
	static String droppedLine(String what, String why) {
		if (why != null && why.startsWith("no answer")) return "No answer in " + WAIT_MS / 60_000 + " minutes, so I'm not fetching " + what
			+ ". Ask again if you still want it.";
		if ("another order asked".equals(why)) return "Another order came in, so I'm not fetching " + what + ". Ask again if you still want it.";
		return "Your order for " + what + " was called off, so I'm not going.";
	}

	/** No: the order that waits dropped; with none waiting, the one under way stops. */
	private static void no() {
		if (drop("cancelled")) return;
		if (Obtain.on()) Obtain.stop("stopped");
		else Exchange.emit("error", "msg", "obtain: no order to cancel");
	}

	/** Stop: the order under way stops and the one that waits is dropped. */
	private static void stopAll() {
		boolean any = drop("stopped");
		if (Obtain.on()) { Obtain.stop("stopped"); any = true; }
		if (!any) Exchange.emit("error", "msg", "obtain: no order to stop");
	}

	/** Five minutes without an answer: dropped. */
	static boolean lapsed(long at, long now) { return now - at >= WAIT_MS; }

	private static void lapse(long now) {
		Pending q = pending;
		if (q != null && lapsed(q.at, now)) drop("no answer in " + WAIT_MS / 60_000 + " minutes", null);
	}

	/** Every tick: an order that waited five minutes is dropped, and AFK mode is back once an asked order that took it off is over. */
	static void tick() {
		if (pending != null) lapse(System.currentTimeMillis());
		afkBack();
	}

	/** For state.json's {@code obtain.pending}: the order that waits, null for none. */
	static Map<String, Object> details() {
		Pending q = pending;
		if (q == null) return null;
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("item", q.item);
		m.put("count", q.count);
		m.put("by", q.by == null ? "" : q.by);
		m.put("from", q.from == null ? "" : q.from);
		m.put("what", q.what());
		if (q.chance != null) m.put("chance", q.chance.line(true));
		m.put("notes", q.notes);
		m.put("until", q.at + WAIT_MS);
		m.put("base", q.base != null);
		return m;
	}

	/** The status event's fields for the order that waits (Obtain.command without an item), null for none. */
	static Map<String, Object> statusOf() {
		Pending q = pending;
		if (q == null) return null;
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("item", q.item);
		m.put("count", q.count);
		m.put("by", q.by);
		m.put("what", q.what());
		m.put("until", q.at + WAIT_MS);
		return m;
	}

	// ---------- by whisper ----------

	/**
	 * A whisper from a trusted player that is this class's (Alt.pm): an order ("get 4 diamond blocks", also with obtain or
	 * fetch, or inside a sentence: "can you get me 4 diamond blocks please?"), or a bare answer ("yes please", "no thanks")
	 * from the player whose whispered order waits (ObtainWords.heard). A line that only holds "get" with no item, or a bare
	 * answer with no order of that player waiting, is left to the other whisper commands. Only reads: safe off the client's
	 * thread.
	 */
	static boolean isOrder(String from, String text) {
		ObtainWords.Heard h = ObtainWords.heard(text, from, Obtain::orderable);
		if (h == null) return false;
		if (!h.bare()) return true;
		Pending q = pending;
		return q != null && "pm".equals(q.via) && from.equalsIgnoreCase(q.from);
	}

	/** The whisper isOrder took, on the client's thread: asked, answered and told back by whisper. */
	static void whisper(String from, String text) {
		lapse(System.currentTimeMillis());
		ObtainWords.Heard h = ObtainWords.heard(text, from, Obtain::orderable);
		if (h == null) return;
		boolean bare = h.bare();
		ObtainWords.Said s = h.said();
		ObtainWords.Verb v = ObtainWords.verb(text);
		String rest = v == null ? text : v.rest();
		Pending q = pending;
		// a bare answer is to that player's own whispered order (it may have lapsed or been replaced since isOrder)
		if (bare && (q == null || !"pm".equals(q.via) || !from.equalsIgnoreCase(q.from))) {
			if (s.kind() == ObtainWords.Kind.YES || s.kind() == ObtainWords.Kind.NO) tell(from, "No order of yours waits for an answer.");
			return;
		}
		switch (s.kind()) {
			case ORDER -> {
				JsonObject o = cmd();
				o.addProperty("item", s.item());
				o.addProperty("count", s.count());
				o.addProperty("by", s.to() != null ? s.to() : from);
				own(o, s.own());
				Pending a = ask(o, from, "pm");
				if (a == null) tell(from, "I can't work that order out now.");
				else tell(from, askLines(a.what(), chanceWords(a.chance), a.notes, room(from)));
			}
			case YES -> {
				// a bare yes only from the asker; "obtain yes" from any trusted player
				if (q == null || bare && !from.equalsIgnoreCase(q.from)) { tell(from, "No order waits for a yes."); return; }
				boolean armed = "pm".equals(q.via) && from.equalsIgnoreCase(q.from);
				String unknown = ObtainCostly.unknownNote(s.own().unknownWithout());
				if (unknown != null) { tell(from, unknown + " The order still waits."); return; }
				confirm(s.own());
				// the asker of a whispered order hears of the start from its event; anyone else here
				if (!q.item.equals(Obtain.item())) tell(from, "That order could not start.");
				else if (!armed) tell(from, "On my way: " + q.what() + ".");
			}
			case NO, STOP -> {
				boolean dropped = drop(bare || s.kind() == ObtainWords.Kind.NO ? "cancelled" : "stopped", from);
				boolean stopped = false;
				// (a bare answer is to the question that waits: it drops that alone)
				if (!bare && (s.kind() == ObtainWords.Kind.STOP || !dropped) && Obtain.on()) {
					String was = Obtain.item() == null ? null : ObtainWords.said(Obtain.item(), Obtain.count());
					// the asker's own stop needs no second line from the order's end
					Told t = told;
					if (t != null && from.equalsIgnoreCase(t.to)) t.quiet = true;
					Obtain.stop("stopped");
					stopped = true;
					tell(from, was == null ? "Stopped." : "Stopped: " + was + ".");
				}
				if (dropped && !stopped) tell(from, q != null && !from.equalsIgnoreCase(q.from) ? "OK, dropped: " + q.what() + "." : "OK, I'm not going.");
				if (!dropped && !stopped) tell(from, "No order to stop.");
			}
			case STATUS -> tell(from, statusLine());
			case COUNT -> tell(from, "Say a count from 1 to " + ObtainWords.MAX + ".");
			case EXCLUDE, INCLUDE -> tell(from, ObtainCostly.whisperLine(ObtainCostly.say(s.kind() == ObtainWords.Kind.EXCLUDE, s.rest())));
			default -> tell(from, "I know no way to get " + (s.rest().isEmpty() ? (bare ? text : rest) : s.rest().replace('_', ' ')) + ".");
		}
	}

	/** How things stand, for a whisper of "obtain" alone. */
	private static String statusLine() {
		Pending q = pending;
		String wait = q == null ? "" : " Waiting for a yes: " + q.what() + ".";
		if (Obtain.item() == null) return (q == null ? "No order under way." : wait.trim());
		LocalPlayer p = AfkHelperClient.mc().player;
		Map<String, Object> d = p == null ? null : Obtain.details(p);
		Object have = d == null ? null : d.get("have");
		return "Fetching " + ObtainWords.said(Obtain.item(), Obtain.count()) + (have == null ? "" : ", " + have + " so far") + "." + wait;
	}

	/** The question that ends the whisper of an asked order. */
	static final String QUESTION = " Shall I go? Say yes or no.";

	/**
	 * The question by whisper: "4 diamond blocks: about 9 in 10 such orders come home. Shall I go? Say yes or no.", with the
	 * notes in between when one line of {@code max} characters has room for all of them. When it has not, every note comes
	 * first, in order, in lines of their own (fit), and the question is the last line.
	 */
	static List<String> askLines(String what, String chance, List<String> notes, int max) {
		String head = Character.toUpperCase(what.charAt(0)) + what.substring(1) + (chance == null ? "." : ": " + chance + ".");
		String all = head + (notes.isEmpty() ? "" : " " + String.join(" ", notes)) + QUESTION;
		if (all.length() <= max) return List.of(all);
		List<String> out = new ArrayList<>(fit(String.join(" ", notes), max));
		out.addAll(fit(head + QUESTION, max));
		return out;
	}

	/** As askLines, in lines of LINE characters. */
	static List<String> askLines(String what, String chance, List<String> notes) {
		return askLines(what, chance, notes, LINE);
	}

	/**
	 * The text in lines of at most {@code max} characters, nothing left out and nothing added: whole sentences, as many to a
	 * line as fit, and a sentence longer than a line split at a word (at a character only for a word longer than a line).
	 * The whisper of an asked order cut its notes with "..." and two of them never arrived.
	 */
	static List<String> fit(String text, int max) {
		List<String> out = new ArrayList<>();
		if (text == null || text.isBlank()) return out;
		StringBuilder line = new StringBuilder();
		for (String sentence : text.trim().split("(?<=[.!?])\\s+")) {
			for (String piece : words(sentence, max)) {
				if (line.length() > 0 && line.length() + 1 + piece.length() <= max) {
					line.append(' ').append(piece);
					continue;
				}
				if (line.length() > 0) out.add(line.toString());
				line = new StringBuilder(piece);
			}
		}
		if (line.length() > 0) out.add(line.toString());
		return out;
	}

	/** A sentence in pieces of at most max characters, split at the last space that fits; one piece when it fits whole. */
	private static List<String> words(String sentence, int max) {
		List<String> out = new ArrayList<>();
		String s = sentence.trim();
		while (s.length() > max) {
			int sp = s.lastIndexOf(' ', max);
			int end = sp > 0 ? sp : max;
			out.add(s.substring(0, end).trim());
			s = s.substring(end).trim();
		}
		if (!s.isEmpty()) out.add(s);
		return out;
	}

	/**
	 * The characters a whisper to that player has room for: the chat's limit (ChatText.MAX, the slash included) less the
	 * profile's msg command with the name in it. LINE when there is no msg command.
	 */
	static int room(String to) {
		return roomBy(Profiles.cmd("msg", to, "x"), Profiles.cmd("msg", to, "xy"));
	}

	/**
	 * The room left by a msg command, made once with the text "x" and once with "xy" (Profiles.cmd): the command less its
	 * text. LINE for no command, or one with no place for the text.
	 */
	static int roomBy(String withX, String withXy) {
		if (withX == null || withXy == null || withXy.length() != withX.length() + 1) return LINE;
		return Math.max(40, ChatText.MAX - (withX.length() - 1));
	}

	/**
	 * The estimate in a player's words: "about 9 in 10 such orders come home", a guess said as what it is ("a guess: this item
	 * was not practised enough", ObtainChance.NOT_PRACTISED), deaths when over 1 in 20.
	 */
	static String chanceWords(ObtainChance.Est e) {
		if (e == null) return null;
		String s = "about " + e.in10() + " in 10 such orders come home";
		if (e.guess()) s += " (a guess: " + ObtainChance.NOT_PRACTISED + ")";
		if (e.runs() > 0 && e.died() * 20 > e.runs()) s += "; 1 in " + Math.round((double) e.runs() / e.died()) + " ended in a death";
		return s;
	}

	// ---------- after the yes ----------

	/**
	 * An asked order under way, from its start event to its stop or done: its stop event says how it ended in a player's
	 * terms (ended). {@code to}: the asker of a whispered order, told when it starts and ends; null for one asked from the
	 * panel or Telegram. {@code quiet}: the asker has heard the end already (a stop by whisper, a death).
	 */
	static final class Told {
		final String to, item, by;
		final int count;
		volatile boolean quiet;

		Told(String to, String item, int count, String by) {
			this.to = to;
			this.item = item;
			this.count = count;
			this.by = by;
		}
	}

	/** The asked order under way; the one the yes is starting, until its start event. */
	private static volatile Told told, starting;

	/** Whom the asked order of this item under way whispers to (Obtain saves it for a restart); null for none. */
	static String toldTo(String item) {
		Told t = told;
		return t == null || item == null || !t.item.equals(item) ? null : t.to;
	}

	/** An asked order taken up again after a restart (Obtain's file): its end is told as before. */
	static void resumed(String item, int count, String by, String to) {
		if (item != null) told = new Told(to, item, count, by);
	}

	/** Every event of type obtain (Exchange.emit): which order under way was asked, and the whispers to its asker. */
	static void event(Map<String, Object> f) {
		if (f == null) return;
		Object a = f.get("action");
		if ("start".equals(a)) {
			// the order the yes starts is the asked one from now on (the order before it said its stop already); any other
			// start is a plain command's
			Told s = starting;
			boolean asked = s != null && s.item.equals(f.get("item"));
			told = asked ? s : null;
			if (asked) {
				starting = null;
				if (s.to != null) tell(s.to, "On my way: " + ObtainWords.said(s.item, s.count) + ".");
			}
			return;
		}
		Told t = told;
		if (t == null) return;
		String what = ObtainWords.said(t.item, t.count);
		boolean whisper = t.to != null && !t.quiet;
		if ("pack".equals(a) && f.get("along") instanceof Map<?, ?> along && !along.isEmpty()) {
			if (whisper) tell(t.to, alongLine(along, f.get("left_why"), f.get("why")));
		} else if ("done".equals(a)) {
			told = null;
			if (whisper) tell(t.to, doneLine(what, t.count, f, t.by, t.to));
		} else if ("died".equals(a)) {
			// the asker hears the death and where the things lie; the stop that follows says the end on its event
			t.quiet = true;
			String where = f.get("x") instanceof Number x && f.get("y") instanceof Number y && f.get("z") instanceof Number z
				? " My things lie at " + x + " " + y + " " + z + dimWords(String.valueOf(f.get("world"))) + "." : "";
			if (whisper) tell(t.to, "I died fetching " + what + ", so the order is off." + where);
		} else if ("stop".equals(a)) {
			told = null;
			if (whisper) tell(t.to, stopLine(what, t.count, f));
		}
	}

	/**
	 * The stop event's own fields for an asked order (Obtain.stop): how it ended, in a player's terms (endSaid). Null for an
	 * order that was not asked, such as the practice rig's plain commands: their stop event stays as it was.
	 */
	static Map<String, Object> ended(String item, String why, boolean gaveUp) {
		Told t = told;
		if (t == null || item == null || !t.item.equals(item)) return null;
		return endSaid(why, gaveUp, t.count);
	}

	/**
	 * How an order ended, in a player's terms, from the stop's reason: {@code end} is {@code stopped} (by a player),
	 * {@code replaced} (a new order), {@code died}, {@code gave up} or {@code interrupted} (another job, the mod switched
	 * off, an emergency); a give-up whose reason a player knows has it in {@code why_said} (gaveUpWhy), never the buddy's
	 * internals. The one mapping for the whisper (stopLine) and the Telegram bridge.
	 */
	static Map<String, Object> endSaid(String why, boolean gaveUp, int count) {
		Map<String, Object> m = new LinkedHashMap<>();
		String end = "stopped".equals(why) ? "stopped"
			: "a new order".equals(why) ? "replaced"
			: why != null && why.startsWith("died") ? "died"
			: gaveUp ? "gave up" : "interrupted";
		m.put("end", end);
		String reason = gaveUp ? gaveUpWhy(why, count == 1 ? "it" : "them") : null;
		if (reason != null) m.put("why_said", reason);
		return m;
	}

	/**
	 * The whisper at an order's stop, from its event's {@code end} and {@code why_said} (endSaid): stopped, replaced, given
	 * up (with why, where a player knows the reason) or stopped for something else.
	 */
	static String stopLine(String what, int count, Map<?, ?> f) {
		Object end = f.get("end"), why = f.get("why_said");
		if ("stopped".equals(end)) return "Stopped: " + what + ".";
		if ("replaced".equals(end)) return "Another order came first, so I stopped fetching " + what + ".";
		if ("died".equals(end)) return "I died fetching " + what + ", so the order is off.";
		if (!"gave up".equals(end)) return "I stopped fetching " + what + ": something else came first.";
		// no way home first: the order never began
		if (why != null && String.valueOf(why).startsWith("the buddy can't find a way"))
			return firstPerson(String.valueOf(why)) + ", so I'm not fetching " + what + ".";
		return "I gave up on " + what + (why == null ? "" : ": " + firstPerson(String.valueOf(why))) + ", so "
			+ (count == 1 ? "it isn't" : "they aren't") + " coming.";
	}

	/**
	 * A give-up's reason in a player's words, null for one that is only the buddy's internals. Where the buddy is the
	 * subject it says "the buddy": the bridge puts the name in (named), a whisper says I (firstPerson).
	 */
	static String gaveUpWhy(String why, String them) {
		if (why == null) return null;
		// (Obtain.noWayHome) home first found no way to the base: "the buddy can't find a way up to the base, 65 blocks up"
		if (why.startsWith("home first: no way")) return "the buddy can't find a way" + why.substring("home first: no way".length());
		if (why.startsWith("no safe way")) return "every way to " + them + " was too risky";
		if (why.startsWith("no way")) return "the buddy found no way to get " + them;
		if (why.startsWith("the line")) return "the buddy didn't find where " + (them.equals("it") ? "it is" : "they are");
		if (why.startsWith("the slime hunt")) return "the buddy found no slimes";
		if (why.startsWith("the creeper hunt")) return "the creepers were too dangerous";
		if (why.startsWith("the wheat field")) return "the buddy couldn't get a wheat field going";
		if (why.startsWith("nothing golden worn")) return "the buddy had no gold to wear against the piglins";
		return null;
	}

	/** A reason of gaveUpWhy as a whisper says it: "the buddy found no slimes" is "I found no slimes". */
	static String firstPerson(String reason) {
		return reason.startsWith("the buddy ") ? "I " + reason.substring("the buddy ".length()) : reason;
	}

	/**
	 * The whisper when the leave at home could not put every costly piece in the base's chests: what comes along, why, and
	 * that a death would lose it. {@code along}: item id to count; {@code leftWhy}: the store's reason; {@code why}: the pass's.
	 */
	static String alongLine(Map<?, ?> along, Object leftWhy, Object why) {
		List<String> pieces = new ArrayList<>();
		int total = 0;
		for (var e : along.entrySet()) {
			int n = e.getValue() instanceof Number x ? x.intValue() : 1;
			total += n;
			pieces.add(ObtainCostly.piece(String.valueOf(e.getKey()), n));
		}
		String lw = leftWhy == null ? "" : String.valueOf(leftWhy), w = why == null ? "" : String.valueOf(why);
		String cause = lw.startsWith("no room") ? "The base's chests are full"
			: w.contains("away from the base") ? "I'm not at the base"
			: w.contains("no chest") ? "The base has no chest"
			: "I couldn't put everything in the base's chests";
		boolean one = total == 1;
		return cause + ", so " + ObtainCostly.list(pieces) + (one ? " comes" : " come") + " along: a death on the way would lose "
			+ (one ? "it." : "them.");
	}

	/**
	 * The done whisper from the done event's {@code goods} and {@code kept} (Obtain.hand): where the goods are, in the base's
	 * chests, on their way to the receiver, or in the bag at its spot, and why they were not handed over.
	 */
	static String doneLine(String what, int count, Map<?, ?> f, String by, String to) {
		Object goods = f.get("goods"), kept = f.get("kept");
		boolean one = count == 1;
		String you = by == null ? null : by.equalsIgnoreCase(to) ? "you" : by;
		String bag = "in my bag" + (f.get("x") instanceof Number x && f.get("y") instanceof Number y && f.get("z") instanceof Number z
			? " at " + x + " " + y + " " + z + dimWords(String.valueOf(f.get("world"))) : "");
		if ("chests".equals(goods)) return "Done: " + what + (one ? " is" : " are") + " in the chests at the base.";
		if ("chests and bag".equals(goods)) {
			int n = f.get("stored") instanceof Number s ? s.intValue() : 0;
			return "Done: " + what + ". " + n + (n == 1 ? " is" : " are") + " in the chests at the base, the rest " + bag + ".";
		}
		if ("bringing".equals(goods) && you != null) return "Done: " + what + ". Bringing " + (one ? "it" : "them") + " to " + you + " now.";
		if (!"bag".equals(goods)) return "Done: " + what + ".";
		String why = you == null ? null
			: "not online".equals(kept) ? (you.equals("you") ? "You're not" : you + " isn't") + " online"
			: "far".equals(kept) ? (you.equals("you") ? "You're" : you + " is") + " too far away"
			: "told to stay".equals(kept) ? "I was told to stay"
			: "keeps the base".equals(kept) ? "I'm keeping the base"
			: "afk".equals(kept) ? "AFK mode is back on"
			: null;
		if (why == null) return "Done: " + what + (one ? " is " : " are ") + bag + ".";
		return "Done: " + what + ". " + why + ", so " + (one ? "it's " : "they're ") + bag + ".";
	}

	private static String dimWords(String world) {
		return switch (world) {
			case "the_nether" -> " in the nether";
			case "the_end" -> " in the End";
			default -> "";
		};
	}

	/**
	 * A whisper to that player by the profile's msg command, after a second or two as typed; never a line in public chat
	 * (a msg command that is no command is not sent).
	 */
	static void tell(String to, String text) {
		tell(to, List.of(text));
	}

	/**
	 * Whispers to that player in this order: the first after a second or two, each next one a few seconds after the one
	 * before (more while a job types slowly, AfkHelperClient.sendTyped), so that a server sees no burst of lines. The lines
	 * wait in the outbox behind any still unsent, and while the buddy is dead (pump).
	 */
	static void tell(String to, List<String> lines) {
		// a player who left hears nothing (the server would answer the whisper with an error); Telegram and the panel read
		// the end from the events
		if (!lines.isEmpty() && !Alt.online(to)) {
			Exchange.emit("alt_cmd", "from", to, "answer", lines.get(0), "cmd", "obtain", "reason", "not online");
			return;
		}
		// every line within what a whisper to that player has room for, at sentence ends: the game's chat cuts a longer one
		List<String> fitted = new ArrayList<>();
		int room = room(to);
		for (String text : lines) fitted.addAll(fit(text, room));
		for (String text : fitted) {
			String send = Profiles.cmd("msg", to, text);
			if (send == null || !send.startsWith("/")) {
				Exchange.emit("alt_cmd", "from", to, "answer", text, "cmd", "obtain", "reason", "no msg command in the profile");
				break;
			}
			OUTBOX.add(new Out(to, text, send));
			Exchange.emit("alt_cmd", "from", to, "answer", text, "cmd", "obtain");
		}
		if (!OUTBOX.isEmpty() && PUMPING.compareAndSet(false, true)) AfkHelperClient.later(ThreadLocalRandom.current().nextDouble(1, 2.5), ObtainAsk::pump);
	}

	/** A whisper line waiting its turn: to whom, its text, and the command that sends it. */
	private record Out(String to, String text, String send) {}

	/** The whisper lines not sent yet, in their order; the pump sends the first. */
	private static final java.util.concurrent.ConcurrentLinkedQueue<Out> OUTBOX = new java.util.concurrent.ConcurrentLinkedQueue<>();
	/** The pump is due (scheduled): one at a time keeps the lines in order and spaced. */
	private static final java.util.concurrent.atomic.AtomicBoolean PUMPING = new java.util.concurrent.atomic.AtomicBoolean();
	/** Since when the first line waits for the buddy to live again (System.currentTimeMillis); 0 while it does not. */
	private static volatile long heldSince;

	/** How long a whisper waits for the buddy to live again before it is dropped (the mod respawns at once; a kick may not). */
	static final long HOLD_MS = 5 * 60_000L;

	/** What the pump does with the first line now. */
	enum Pump { SEND, HOLD, AFTER_RESPAWN, NOT_ONLINE, GIVE_UP }

	/**
	 * The first line's turn. A line sent while the buddy is dead never reaches the server, as the whisper of a death did
	 * (made at the death, before the respawn): it waits while the buddy is dead or in no world, and once alive again a
	 * moment more, as a player takes after the respawn; after HOLD_MS of waiting the lines are given up. Sent only to a
	 * player online at that moment. {@code inWorld}, {@code dead}: the buddy now; {@code heldFor}: ms the line has waited
	 * for that, -1 when it has not.
	 */
	static Pump pumpStep(boolean inWorld, boolean dead, long heldFor, boolean online) {
		if (!inWorld || dead) return heldFor >= HOLD_MS ? Pump.GIVE_UP : Pump.HOLD;
		if (heldFor >= 0) return Pump.AFTER_RESPAWN;
		return online ? Pump.SEND : Pump.NOT_ONLINE;
	}

	/** Sends the outbox's first line when its turn has come (pumpStep), and schedules itself for the next. */
	static void pump() {
		Out o = OUTBOX.peek();
		if (o == null) {
			PUMPING.set(false);
			// a line added between the peek and the reset: the pump goes on for it
			if (!OUTBOX.isEmpty() && PUMPING.compareAndSet(false, true)) AfkHelperClient.later(ThreadLocalRandom.current().nextDouble(1, 2.5), ObtainAsk::pump);
			return;
		}
		LocalPlayer p = AfkHelperClient.mc().player;
		long now = System.currentTimeMillis();
		boolean inWorld = p != null, dead = p != null && p.isDeadOrDying();
		Pump step = pumpStep(inWorld, dead, heldSince == 0 ? -1 : now - heldSince, inWorld && !dead && Alt.online(o.to()));
		switch (step) {
			case HOLD -> {
				if (heldSince == 0) heldSince = now;
				AfkHelperClient.later(0.5, ObtainAsk::pump);
			}
			case GIVE_UP -> {
				heldSince = 0;
				for (Out x; (x = OUTBOX.poll()) != null; )
					Exchange.emit("alt_cmd", "from", x.to(), "answer", x.text(), "cmd", "obtain", "reason", "not sent: the buddy was dead or out of the game");
				PUMPING.set(false);
			}
			case AFTER_RESPAWN -> {
				heldSince = 0;
				AfkHelperClient.later(ThreadLocalRandom.current().nextDouble(1.5, 3), ObtainAsk::pump);
			}
			case NOT_ONLINE -> {
				OUTBOX.poll();
				Exchange.emit("alt_cmd", "from", o.to(), "answer", o.text(), "cmd", "obtain", "reason", "not online");
				AfkHelperClient.later(0.05, ObtainAsk::pump);
			}
			case SEND -> {
				OUTBOX.poll();
				AfkHelperClient.sendTyped(o.send(), AfkHelperClient.nearbyPlayer(o.to()));
				AfkHelperClient.later(gap(o.send().length(), Lumberjack.isOn() || Grinder.active()), ObtainAsk::pump);
			}
		}
	}

	/**
	 * Seconds from one whisper line to the next: three to four and a half, and while a job types before it sends (the
	 * lumberjack, the grinder: up to 140 ms a character) the typing of the line before as well, so the lines keep their order.
	 */
	static double gap(int chars, boolean typed) {
		return ThreadLocalRandom.current().nextDouble(3, 4.5) + (typed ? 0.3 + chars * 0.14 : 0);
	}

	// ---------- fields ----------

	private static String str(JsonObject o, String k) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : null;
	}

	private static boolean bool(JsonObject o, String k) {
		try {
			return o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsBoolean();
		} catch (RuntimeException e) {
			return false;
		}
	}
}
