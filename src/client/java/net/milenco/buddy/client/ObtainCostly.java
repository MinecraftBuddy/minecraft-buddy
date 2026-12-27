package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Costly things on an order (docs/obtain.md, "Costly things"): nine switches (settings, all on by default), each a kind of
 * the player's own pieces. Switched off, that kind stays at the base: it is not taken from a chest, and what the buddy wears
 * or carries of it when the order starts goes into the base's chests first (Obtain's pack leg). What the buddy makes or
 * finds on the way is its own and is used. The autopilot holds the filter (Costly); this class keeps the switches, gives
 * them to it (push, at an order's start and when one changes), works out the words that switch them ("exclude elytra")
 * and the notes an asked order gets. With every switch on nothing is different anywhere. An order may carry a choice of its
 * own on top of the switches ("9 blaze rods without totems", Own): it holds for that order alone, and no switch changes.
 */
final class ObtainCostly {
	private ObtainCostly() {}

	/** One switch: its setting, and its name in a sentence. The names match the autopilot's Costly.Kind. */
	enum Thing {
		ELYTRA("obtainUseElytra", "the elytra"),
		DIAMOND_ARMOUR("obtainUseDiamondArmour", "diamond armour"),
		NETHERITE_ARMOUR("obtainUseNetheriteArmour", "netherite armour"),
		DIAMOND_TOOLS("obtainUseDiamondTools", "diamond tools"),
		NETHERITE_TOOLS("obtainUseNetheriteTools", "netherite tools"),
		ENCHANTED("obtainUseEnchanted", "enchanted gear"),
		TOTEM("obtainUseTotem", "totems"),
		POTIONS("obtainUsePotions", "potions"),
		SHULKERS("obtainUseShulkers", "shulker boxes");

		final String setting, said;

		Thing(String setting, String said) {
			this.setting = setting;
			this.said = said;
		}

		/** The thing of a setting's name, null for none. */
		static Thing of(String setting) {
			for (Thing t : values()) if (t.setting.equals(setting)) return t;
			return null;
		}
	}

	// ---------- the switches ----------

	/** Whether the thing may come along on the order under way: its own choice, else the switch. */
	static boolean on(Thing t) {
		return order.getOrDefault(t, standing(t));
	}

	/** The thing's switch, whatever the order under way chose for itself. */
	static boolean standing(Thing t) {
		return on(t, AfkConfig.get());
	}

	/** The choice of the order under way, on top of the switches; empty for none. Not in the settings: it ends with the order. */
	private static volatile Map<Thing, Boolean> order = Map.of();

	static Map<Thing, Boolean> order() {
		return order;
	}

	/** The order under way takes this choice (an empty one at its end), and the autopilot's filter goes by it at once. */
	static void order(Map<Thing, Boolean> own) {
		order = own == null ? Map.of() : Map.copyOf(own);
		push();
	}

	/** Whether the thing may come along in these settings. */
	static boolean on(Thing t, AfkConfig c) {
		return switch (t) {
			case ELYTRA -> c.obtainUseElytra;
			case DIAMOND_ARMOUR -> c.obtainUseDiamondArmour;
			case NETHERITE_ARMOUR -> c.obtainUseNetheriteArmour;
			case DIAMOND_TOOLS -> c.obtainUseDiamondTools;
			case NETHERITE_TOOLS -> c.obtainUseNetheriteTools;
			case ENCHANTED -> c.obtainUseEnchanted;
			case TOTEM -> c.obtainUseTotem;
			case POTIONS -> c.obtainUsePotions;
			case SHULKERS -> c.obtainUseShulkers;
		};
	}

	/** Sets the thing's switch in the settings (not saved, not given to the autopilot: Modes.setting and say do that). */
	static void put(Thing t, boolean v) {
		AfkConfig c = AfkConfig.get();
		switch (t) {
			case ELYTRA -> c.obtainUseElytra = v;
			case DIAMOND_ARMOUR -> c.obtainUseDiamondArmour = v;
			case NETHERITE_ARMOUR -> c.obtainUseNetheriteArmour = v;
			case DIAMOND_TOOLS -> c.obtainUseDiamondTools = v;
			case NETHERITE_TOOLS -> c.obtainUseNetheriteTools = v;
			case ENCHANTED -> c.obtainUseEnchanted = v;
			case TOTEM -> c.obtainUseTotem = v;
			case POTIONS -> c.obtainUsePotions = v;
			case SHULKERS -> c.obtainUseShulkers = v;
		}
	}

	/** The things that stay at the base on the order under way: the switches with its own choice on top; empty by default. */
	static Set<Thing> off() {
		return off(order);
	}

	/** The things that stay at the base on an order with this choice of its own. */
	static Set<Thing> off(Map<Thing, Boolean> own) {
		Set<Thing> out = off(AfkConfig.get());
		for (var e : own.entrySet()) if (e.getValue()) out.remove(e.getKey()); else out.add(e.getKey());
		return out;
	}

	/** The things switched off in these settings. */
	static Set<Thing> off(AfkConfig c) {
		Set<Thing> out = EnumSet.noneOf(Thing.class);
		for (Thing t : Thing.values()) if (!on(t, c)) out.add(t);
		return out;
	}

	/** The switches as they are, to the autopilot's filter (Costly): at an order's start and when one changes. */
	static void push() {
		Alto.costly(off());
	}

	/**
	 * A switch changed, whichever way (the panel's switch, exclude and include, the settings file): the autopilot's filter
	 * at once, and the order that waits for its yes worked out again (its estimate and notes). True when an order waits.
	 */
	static boolean changed() {
		push();
		return ObtainAsk.switched();
	}

	/** The settings file was read again: a costly switch changed in it between these settings and those. */
	static boolean differ(AfkConfig before, AfkConfig after) {
		return !off(before).equals(off(after));
	}

	/**
	 * The settings file was read again (Telegram's !set writes it, and so may a hand): the same as a switch in the panel
	 * when that changed a costly switch; nothing otherwise.
	 */
	static void reloaded(AfkConfig before) {
		if (differ(before, AfkConfig.get())) changed();
	}

	// ---------- an order's own choice ----------

	/**
	 * What an order says of the costly things itself: thing to whether it comes along, and the words after "without" and
	 * after "with" that name none.
	 */
	record Own(Map<Thing, Boolean> things, List<String> unknownWithout, List<String> unknownWith) {
		static final Own NONE = new Own(Map.of(), List.of(), List.of());

		boolean known() {
			return unknownWithout.isEmpty() && unknownWith.isEmpty();
		}

		List<String> unknown() {
			List<String> out = new ArrayList<>(unknownWithout);
			out.addAll(unknownWith);
			return out;
		}
	}

	/** One "without totems" or "with the elytra" of an order: its things, by words or by a setting's name. */
	record Clause(boolean with, String words) {}

	/** The choice of these clauses, the last word on a thing counting. */
	static Own own(List<Clause> clauses) {
		if (clauses.isEmpty()) return Own.NONE;
		Map<Thing, Boolean> things = new java.util.EnumMap<>(Thing.class);
		List<String> without = new ArrayList<>(), with = new ArrayList<>();
		for (Clause c : clauses) {
			Thing one = Thing.of(c.words().trim());
			Named n = one != null ? new Named(Set.of(one), List.of()) : named(c.words());
			for (Thing t : n.things()) things.put(t, c.with());
			(c.with() ? with : without).addAll(n.unknown());
		}
		return new Own(things, without, with);
	}

	/** The choice in a command's fields: {@code "without"} and {@code "with"}, each a list of settings' names or words, or one of them. */
	static Own own(com.google.gson.JsonObject o) {
		List<Clause> out = new ArrayList<>();
		for (String k : List.of("without", "with")) {
			if (!o.has(k) || o.get(k).isJsonNull()) continue;
			var e = o.get(k);
			if (e.isJsonArray()) for (var x : e.getAsJsonArray()) out.add(new Clause(k.equals("with"), x.getAsString()));
			else out.add(new Clause(k.equals("with"), e.getAsString()));
		}
		return own(out);
	}

	/** The choice as a command's fields (own reads them back), into {@code o}; nothing for an empty one. */
	static void put(com.google.gson.JsonObject o, Map<Thing, Boolean> own) {
		for (boolean with : new boolean[]{false, true}) {
			com.google.gson.JsonArray a = new com.google.gson.JsonArray();
			for (Thing t : Thing.values()) if (own.containsKey(t) && own.get(t) == with) a.add(t.setting);
			if (a.size() > 0) o.add(with ? "with" : "without", a);
		}
	}

	/** The choice in words, to follow the order's: " without totems and potions, with the elytra"; empty for none. */
	static String said(Map<Thing, Boolean> own) {
		List<Thing> without = new ArrayList<>(), with = new ArrayList<>();
		for (Thing t : Thing.values()) if (own.containsKey(t)) (own.get(t) ? with : without).add(t);
		String a = without.isEmpty() ? "" : " without " + list(saidOf(without)), b = with.isEmpty() ? "" : " with " + list(saidOf(with));
		return a + (a.isEmpty() || b.isEmpty() ? "" : ",") + b;
	}

	/** The note for words of an order that name no costly thing; null for none. */
	static String unknownNote(List<String> unknown) {
		return unknown.isEmpty() ? null : "Not known: " + list(quoted(unknown)) + ". After \"without\" or \"with\" say " + KNOWN + ".";
	}

	// ---------- in words: exclude and include ----------

	/** The words of each thing; "diamond" and "netherite" alone are armour and tools both, "all" every thing. */
	private static final Map<String, Set<Thing>> WORDS = words();

	private static Map<String, Set<Thing>> words() {
		Map<String, Set<Thing>> m = new LinkedHashMap<>();
		for (String w : List.of("elytra", "elytras", "rockets", "firework rockets", "fireworks")) m.put(w, EnumSet.of(Thing.ELYTRA));
		for (String w : List.of("totem", "totems", "totem of undying", "totems of undying")) m.put(w, EnumSet.of(Thing.TOTEM));
		for (String w : List.of("potion", "potions")) m.put(w, EnumSet.of(Thing.POTIONS));
		for (String w : List.of("shulker", "shulkers", "shulker box", "shulker boxes", "shulkerboxes")) m.put(w, EnumSet.of(Thing.SHULKERS));
		for (String w : List.of("enchanted", "enchanted gear", "enchanted things", "mending", "unbreaking")) m.put(w, EnumSet.of(Thing.ENCHANTED));
		for (String tier : List.of("diamond", "netherite")) {
			Thing armour = tier.equals("diamond") ? Thing.DIAMOND_ARMOUR : Thing.NETHERITE_ARMOUR;
			Thing tools = tier.equals("diamond") ? Thing.DIAMOND_TOOLS : Thing.NETHERITE_TOOLS;
			m.put(tier, EnumSet.of(armour, tools));
			m.put(tier + "s", EnumSet.of(armour, tools));
			m.put(tier + " gear", EnumSet.of(armour, tools));
			m.put(tier + " armour", EnumSet.of(armour));
			for (String w : List.of("tools", "tool", "weapons", "swords")) m.put(tier + " " + w, EnumSet.of(tools));
		}
		for (String w : List.of("all", "everything")) m.put(w, EnumSet.allOf(Thing.class));
		return m;
	}

	/** The things named, and the words that name none. */
	record Named(Set<Thing> things, List<String> unknown) {}

	/**
	 * The things in words: "elytra", "diamond armour" (or armor), "netherite", several with commas or "and" ("elytra and
	 * totems"); "the" and "my" before a name add nothing.
	 */
	static Named named(String words) {
		Set<Thing> out = EnumSet.noneOf(Thing.class);
		List<String> unknown = new ArrayList<>();
		String w = words == null ? "" : words.toLowerCase(Locale.ROOT).replace("armor", "armour").replace("_", " ").trim();
		if (w.isEmpty()) return new Named(out, unknown);
		for (String part : w.split("\\s*(,|&|\\band\\b|\\bor\\b)\\s*")) {
			String p = part.trim().replaceAll("^(the|my|your|all my)\\s+", "").replaceAll("\\s+", " ");
			if (p.isEmpty()) continue;
			Set<Thing> t = WORDS.get(p);
			if (t == null) unknown.add(part.trim());
			else out.addAll(t);
		}
		return new Named(out, unknown);
	}

	/**
	 * What an exclude, include or plain exclude came to: the things that changed, the things off now, the words not known,
	 * and the order that waits for a yes when a change reached it (its notes worked out again), null for none.
	 */
	record Said(String verb, List<Thing> changed, List<Thing> off, List<String> unknown, String waiting) {}

	/**
	 * (ObtainAsk, by whisper or Telegram) "exclude elytra" switches the elytra off, "include elytra" on again, "exclude"
	 * alone lists what is off. The settings are saved and given to the autopilot, and the {@code obtain} event
	 * {@code costly} says what changed and what is off ({@code changed}, {@code off} as the settings' names and in words).
	 */
	static Said say(boolean exclude, String words) {
		Named n = named(words);
		List<Thing> changed = new ArrayList<>();
		boolean list = (words == null || words.isBlank());
		for (Thing t : n.things()) {
			if (standing(t) == !exclude) continue;
			put(t, !exclude);
			changed.add(t);
		}
		String waiting = null;
		if (!changed.isEmpty()) {
			AfkConfig.save();
			for (Thing t : changed) Exchange.emit("setting", "name", t.setting, "value", !exclude);
			// the order that waits for a yes goes by the switches as they are now
			if (changed()) waiting = ObtainAsk.pending().what();
		}
		Said s = new Said(list ? "list" : exclude ? "exclude" : "include", changed, new ArrayList<>(off(Map.of())), n.unknown(), waiting);
		Exchange.emit("obtain", "action", "costly", "verb", s.verb(), "changed", settings(changed), "changed_said", saidOf(changed),
			"off", settings(s.off()), "off_said", saidOf(s.off()), "unknown", n.unknown(), "waiting", waiting);
		return s;
	}

	private static List<String> settings(List<Thing> ts) {
		List<String> out = new ArrayList<>();
		for (Thing t : ts) out.add(t.setting);
		return out;
	}

	static List<String> saidOf(List<Thing> ts) {
		List<String> out = new ArrayList<>();
		for (Thing t : ts) out.add(t.said);
		return out;
	}

	/** "a, b and c". */
	static String list(List<String> words) {
		if (words.isEmpty()) return "";
		if (words.size() == 1) return words.get(0);
		return String.join(", ", words.subList(0, words.size() - 1)) + " and " + words.get(words.size() - 1);
	}

	/** The things a player can name, for an answer to words that name none. */
	static final String KNOWN = "elytra, totems, potions, shulkers, enchanted, diamond or netherite (armour, tools)";

	/** The whisper's answer, in the first person, one line. */
	static String whisperLine(Said s) {
		String unknown = s.unknown().isEmpty() ? "" : "I don't know " + list(quoted(s.unknown())) + ": say " + KNOWN + ". ";
		String now = s.off().isEmpty() ? "Nothing is switched off: I take what an order needs."
			: "On orders I leave these at the base: " + list(saidOf(s.off())) + ".";
		if (s.verb().equals("list") || s.changed().isEmpty()) return (unknown + now).trim();
		String done = s.verb().equals("exclude")
			? "OK, I'll leave " + list(saidOf(s.changed())) + " at the base on orders."
			: "OK, I'll take " + list(saidOf(s.changed())) + " along again.";
		String waiting = s.waiting() == null ? "" : " That goes for " + s.waiting() + " too, if you say yes.";
		return (unknown + done + (s.verb().equals("include") && !s.off().isEmpty() ? " " + now : "") + waiting).trim();
	}

	private static List<String> quoted(List<String> words) {
		List<String> out = new ArrayList<>();
		for (String w : words) out.add("\"" + w + "\"");
		return out;
	}

	// ---------- the notes of an asked order ----------

	/**
	 * The notes for the things switched off that matter for this order, in plain sentences with no name or pronoun for the
	 * buddy (ObtainAsk.notes). {@code off}: the things off; {@code carried}: the buddy's own pieces of those, in words ("the
	 * netherite chestplate", "2 totems of undying"); {@code base}: the order packs from a base, so those can be left there and
	 * its chests would give such pieces; {@code nether}: the order goes into the nether; {@code far}: the biome a far-biome order
	 * looks for ("jungle"), null for none; {@code pick}: the order takes a diamond pickaxe (obsidian) and diamond tools are
	 * off; {@code figure}: an estimate is said; {@code figureWithoutElytra}: the estimate is the table's for no elytra. Empty
	 * with nothing off.
	 */
	static List<String> notes(Set<Thing> off, List<String> carried, boolean base, boolean nether, String far, boolean pick,
			boolean figure, boolean figureWithoutElytra) {
		List<String> n = new ArrayList<>();
		if (off.isEmpty()) return n;
		boolean weaker = false;
		if (!carried.isEmpty()) {
			weaker = true;
			// one piece ("the elytra") or more ("the elytra and 64 firework rockets")
			boolean one = carried.size() == 1 && carried.get(0).startsWith("the ");
			if (base) n.add("First puts " + list(carried) + " in the base's chests, so " + (one ? "it stays" : "they stay")
				+ " at home; the next best is used instead.");
			else n.add("No base is set, so " + list(carried) + (one ? " comes" : " come") + " along: a death on the way would lose "
				+ (one ? "it." : "them."));
		}
		if (base) {
			List<String> stay = new ArrayList<>();
			for (Thing t : List.of(Thing.DIAMOND_ARMOUR, Thing.NETHERITE_ARMOUR, Thing.DIAMOND_TOOLS, Thing.NETHERITE_TOOLS, Thing.ENCHANTED))
				if (off.contains(t)) stay.add(t.said);
			if (!stay.isEmpty()) {
				weaker = true;
				String what = list(stay);
				boolean one = stay.size() == 1 && !stay.get(0).endsWith("s");
				n.add(Character.toUpperCase(what.charAt(0)) + what.substring(1) + (one ? " is" : " are") + " switched off: what the base holds of "
					+ (one ? "it" : "them") + " stays in its chests, and the next best is taken instead.");
			}
			// (an order of obsidian with diamond tools off: no silent detour for the pickaxe it needs)
			if (pick) n.add("This order needs a diamond pickaxe: the base's stay in its chests, so a new one is made on the way, "
				+ "which takes longer.");
			if (off.contains(Thing.POTIONS) && nether) {
				weaker = true;
				n.add("Potions are switched off: no fire resistance is taken or brewed at home, so fire and lava in the nether are a greater risk.");
			}
		}
		boolean elytra = base && far != null && off.contains(Thing.ELYTRA);
		if (elytra) n.add("The elytra is switched off: walks to the " + far + " instead of flying, which takes longer and comes home less often.");
		if (figure && (weaker || elytra && !figureWithoutElytra)) n.add("The estimate is for orders with the full kit, so expect less.");
		return n;
	}

	/** A piece the buddy carries, in words: "the elytra", "the netherite chestplate", "2 totems of undying", "3 potions". */
	static String piece(String id, int count) {
		String name = (id.startsWith("minecraft:") ? id.substring(10) : id).replace('_', ' ');
		if (count <= 1) return "the " + name;
		if (name.equals("totem of undying")) return count + " totems of undying";
		return count + " " + ObtainWords.plural(name);
	}
}
