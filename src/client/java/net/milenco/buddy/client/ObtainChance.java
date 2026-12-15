package net.milenco.buddy.client;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The estimated success rate of an order, said once when the order is given: how many in ten such orders came home with
 * the goods on the practice rig. The table ships in the jar ({@code obtain-success.json}), made from the rig's runs from a
 * full base on its last day versions: per kit (an elytra with the buddy or not), per item and count, per item, per group
 * and for all drawn orders. The estimate takes the narrowest of those with at least {@code min_runs} runs; an item never
 * tried takes its group's, said as a guess. The range is a Wilson 80% interval, in tens.
 */
final class ObtainChance {
	private ObtainChance() {}

	/** One estimate: the share home in percent, its range, the runs and deaths behind it, and what it is taken from. */
	record Est(int pct, int in10, int lo, int hi, int runs, int died, String from, String kit) {
		/** "about 9 in 10 (80-90%)"; a range within one ten is said once. */
		String said() {
			return "about " + in10 + " in 10 (" + (lo == hi ? lo + "%" : lo + "-" + hi + "%") + ")";
		}

		/** The source in words: the tries of this order or item, a guess from a group, or a guess from all orders. */
		String source() {
			if (from.startsWith("group:")) return "a guess from " + groupWords(from.substring(6)) + " orders";
			if (from.equals("all")) return "a guess from all orders";
			return runs + " tries";
		}

		/** The figure is a guess: the item was tried fewer than min_runs times (or never), so its group's or all orders' figure. */
		boolean guess() {
			return from.startsWith("group:") || from.equals("all");
		}

		/**
		 * The source in words for a player who asked the order: a guess says what it is, "a guess from other gathered orders:
		 * this item was not practised enough". "(a guess)" alone left the player to wonder at it on every plain order.
		 */
		String sourceExplained() {
			if (from.startsWith("group:")) return "a guess from other " + groupWords(from.substring(6)) + " orders: " + NOT_PRACTISED;
			if (from.equals("all")) return "a guess from all orders: " + NOT_PRACTISED;
			return source();
		}

		/**
		 * The line said at the order: "about 9 in 10 come home (80-90%, 292 tries; 5% died)". Deaths are named when more
		 * than 1 in 20 died. A plain command's (the practice rig's start event) as it always was.
		 */
		String line() {
			return line(false);
		}

		/** The line, with a guess said as what it is ({@code explained}, sourceExplained) for an order a player asked. */
		String line(boolean explained) {
			String range = lo == hi ? lo + "%" : lo + "-" + hi + "%";
			String dead = runs > 0 && died * 20 > runs ? "; " + Math.round(100.0 * died / runs) + "% died" : "";
			return "about " + in10 + " in 10 come home (" + range + ", " + (explained ? sourceExplained() : source()) + dead + ")";
		}
	}

	/** Why a figure is a guess, in a player's words: the item has fewer practice runs than an estimate of its own needs. */
	static final String NOT_PRACTISED = "this item was not practised enough";

	/** A group of the rig's lists in a player's words. */
	static String groupWords(String group) {
		return switch (group) {
			case "mobs" -> "mob drop";
			case "made", "wide-made" -> "crafted";
			case "surface", "wide-raw" -> "gathered";
			case "deep" -> "deep mining";
			case "nether", "wide-nether" -> "nether";
			case "anchor" -> "blaze rod";
			case "apart" -> "slime ball";
			default -> group;
		};
	}

	/** The table as read from the jar: kits of keys to {runs, home, died}, the item's list group, the far biome's names. */
	record Table(Map<String, Map<String, int[]>> kits, Map<String, String> groups, List<String> farPrefix, List<String> farItems,
			int minRuns) {}

	private static Table table;
	private static boolean read;

	/** The estimate for an order, or null when the jar holds no table. */
	static Est of(String item, int count, boolean elytra) {
		Table t = table();
		return t == null ? null : estimate(t, item, count, elytra);
	}

	private static synchronized Table table() {
		if (read) return table;
		read = true;
		try (InputStream in = ObtainChance.class.getClassLoader().getResourceAsStream("obtain-success.json")) {
			if (in != null) table = parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
		} catch (Exception e) {
			table = null;
		}
		return table;
	}

	static Table parse(JsonObject o) {
		Map<String, Map<String, int[]>> kits = new HashMap<>();
		for (var k : o.getAsJsonObject("kits").entrySet()) {
			Map<String, int[]> rows = new HashMap<>();
			for (var r : k.getValue().getAsJsonObject().entrySet()) {
				JsonObject c = r.getValue().getAsJsonObject();
				rows.put(r.getKey(), new int[]{c.get("runs").getAsInt(), c.get("home").getAsInt(), c.get("died").getAsInt()});
			}
			kits.put(k.getKey(), rows);
		}
		Map<String, String> groups = new HashMap<>();
		if (o.has("groups")) for (var g : o.getAsJsonObject("groups").entrySet()) groups.put(g.getKey(), g.getValue().getAsString());
		return new Table(kits, groups, strings(o, "far_prefix"), strings(o, "far_items"),
			o.has("min_runs") ? o.get("min_runs").getAsInt() : 10);
	}

	private static List<String> strings(JsonObject o, String key) {
		List<String> out = new ArrayList<>();
		if (o.has(key)) for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsString());
		return out;
	}

	/** The group an item's estimate falls back on: slime balls apart, the far biomes, the drawn lists' group, or none. */
	static String group(Table t, String item) {
		if (item.equals("slime_ball")) return "apart";
		for (String p : t.farPrefix()) if (item.startsWith(p)) return "far biome";
		if (t.farItems().contains(item)) return "far biome";
		return t.groups().get(item);
	}

	static Est estimate(Table t, String item, int count, boolean elytra) {
		String kit = elytra ? "elytra" : "none";
		Map<String, int[]> rows = t.kits().get(kit);
		// (the rig has run one kit only so far: its figures stand for the other)
		if (rows == null) {
			kit = elytra ? "none" : "elytra";
			rows = t.kits().get(kit);
		}
		if (rows == null) return null;
		String g = group(t, item);
		List<String> keys = new ArrayList<>(List.of(item + " " + count, item));
		if (g != null) keys.add("group:" + g);
		keys.add("all");
		for (String key : keys) {
			int[] c = rows.get(key);
			if (c == null || (c[0] < t.minRuns() && !key.equals("all")) || c[0] == 0) continue;
			double[] w = wilson(c[1], c[0]);
			// (half up, as the rig's table script says it)
			return new Est((int) Math.floor(100.0 * c[1] / c[0] + 0.5), (int) Math.floor(10.0 * c[1] / c[0] + 0.5), tens(w[0]),
				tens(w[1]), c[0], c[2],
				key.equals(item + " " + count) ? "order" : key.equals(item) ? "item" : key, kit);
		}
		return null;
	}

	/** The Wilson interval at 80% (z 1.2816), as shares. */
	static double[] wilson(int home, int n) {
		double z = 1.2816, p = (double) home / n, d = 1 + z * z / n;
		double c = (p + z * z / (2.0 * n)) / d;
		double h = z * Math.sqrt(p * (1 - p) / n + z * z / (4.0 * n * n)) / d;
		return new double[]{Math.max(0, c - h), Math.min(1, c + h)};
	}

	static int tens(double share) {
		return (int) Math.floor(share * 10 + 0.5) * 10;
	}
}
