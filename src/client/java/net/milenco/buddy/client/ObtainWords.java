package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * An order in a player's words, as typed in Telegram ({@code !obtain 4 diamond blocks}) or whispered in the game
 * ({@code get 4 diamond blocks for Alex}): one grammar for both, so the bridge and the whisper hand over the raw words.
 * <ul>
 * <li>the count first or last, in digits ({@code 4}, {@code 4x}, {@code x4}) or words ({@code four}, {@code a},
 * {@code a stack of}, {@code two stacks of}), 1 when left out, 1 to 2304;</li>
 * <li>the item as in the game ({@code diamond_block}, {@code minecraft:diamond_block}) or in words
 * ({@code diamond blocks}): a name the planner does not know is tried without its plural ending;</li>
 * <li>{@code for Alex} or {@code to Alex} at the end, or {@code me} first, names who gets it (the name keeps its
 * capitals);</li>
 * <li>{@code yes}, {@code no}, {@code stop} and no words at all are answers and a question, not orders.</li>
 * </ul>
 * Pure: what the planner knows comes in as a predicate. A verb of its own (such as {@code exclude <thing>}) is one more
 * {@link Kind} and one more entry in {@link #VERBS}; its words are in {@link Said#rest()}.
 */
final class ObtainWords {
	private ObtainWords() {}

	/** What the words are. */
	enum Kind {
		/** An item, a count and maybe who gets it. */
		ORDER,
		/** Go: the order that waits starts. */
		YES,
		/** Not that one: the order that waits is dropped (with none waiting, the one under way stops). */
		NO,
		/** Stop the order under way, and drop the one that waits. */
		STOP,
		/** No words: how things stand. */
		STATUS,
		/** An item the planner knows no way to, or words that are no item. */
		UNKNOWN,
		/** A count outside 1 to 2304. */
		COUNT
	}

	/**
	 * The words worked out. {@code item}, {@code count} and {@code to} for an order ({@code to} null when nobody was
	 * named); {@code rest} the words after a verb, or the name tried for an unknown item.
	 */
	record Said(Kind kind, String item, int count, String to, String rest) {
		static Said of(Kind k) { return new Said(k, null, 0, null, ""); }
	}

	/** The words that start an order in a whisper ("get 4 diamond blocks"); the rest is the order. */
	static final List<String> ORDER_VERBS = List.of("obtain", "fetch", "get");

	static final Set<String> YES = Set.of("yes", "y", "ok", "okay", "go", "yep", "yeah", "sure");
	static final Set<String> NO = Set.of("no", "n", "nope", "cancel");
	static final Set<String> STOP = Set.of("stop", "off");

	/** Answers as the whole text: a word of one of these sets and nothing else. */
	static final Map<Set<String>, Kind> ANSWERS = Map.of(YES, Kind.YES, NO, Kind.NO, STOP, Kind.STOP);

	/**
	 * A verb at the start of the words with a kind of its own (package C's {@code exclude}, {@code include}): the first
	 * word to its kind, the words after it in {@link Said#rest()}. Empty for now.
	 */
	static final Map<String, Kind> VERBS = Map.of();

	static final int MAX = 64 * 36;

	private static final Pattern NAME = Pattern.compile("\\.?[A-Za-z0-9_]{2,16}");
	private static final Pattern ITEM = Pattern.compile("[a-z0-9_]{1,64}");
	private static final Pattern DIGITS = Pattern.compile("x?(\\d{1,6})x?");
	private static final List<String> UNITS = List.of("zero", "one", "two", "three", "four", "five", "six", "seven", "eight",
		"nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen");
	private static final List<String> TENS = List.of("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety");

	/**
	 * The text with an order verb at its start ("obtain", "fetch", "get") without it, or null when it starts otherwise.
	 * "get" alone is the verb with no words after it.
	 */
	static String afterVerb(String text) {
		if (text == null) return null;
		String t = text.trim();
		int sp = t.indexOf(' ');
		String first = (sp < 0 ? t : t.substring(0, sp)).toLowerCase(Locale.ROOT);
		if (first.startsWith("!")) return null;
		return ORDER_VERBS.contains(first) ? (sp < 0 ? "" : t.substring(sp + 1).trim()) : null;
	}

	/**
	 * The words of an order, an answer or a question. {@code asker}: who says them, for "me" ("get me a diamond pickaxe",
	 * "for me"); null when unknown. {@code known}: the planner knows a way to this item id.
	 */
	static Said parse(String text, String asker, Predicate<String> known) {
		String t = text == null ? "" : text.trim().replaceAll("[.!?]+$", "").trim();
		if (t.isEmpty()) return Said.of(Kind.STATUS);
		String low = t.toLowerCase(Locale.ROOT);
		for (var a : ANSWERS.entrySet()) if (a.getKey().contains(low)) return Said.of(a.getValue());
		List<String> w = new ArrayList<>(Arrays.asList(t.split("\\s+")));
		Kind verb = VERBS.get(w.get(0).toLowerCase(Locale.ROOT));
		if (verb != null) return new Said(verb, null, 0, null, String.join(" ", w.subList(1, w.size())));
		// who gets it: "for Alex" / "to Alex" at the end (Dutch "voor" and "aan" as the bridge took them), or "me" first
		String to = null;
		if (w.size() >= 3 && Set.of("for", "to", "voor", "aan").contains(w.get(w.size() - 2).toLowerCase(Locale.ROOT))
				&& NAME.matcher(w.get(w.size() - 1)).matches()) {
			to = w.get(w.size() - 1);
			w = w.subList(0, w.size() - 2);
			if (to.equalsIgnoreCase("me")) to = asker;
		}
		if (w.size() >= 2 && w.get(0).equalsIgnoreCase("me")) {
			if (to == null) to = asker;
			w = w.subList(1, w.size());
		}
		List<String> words = new ArrayList<>();
		for (String x : w) words.add(x.toLowerCase(Locale.ROOT));
		// the count, first or last
		int count = 1;
		int[] first = count(words, true);
		if (first != null) {
			count = first[0];
			words = words.subList(first[1], words.size());
		} else {
			int[] last = count(words, false);
			if (last != null) {
				count = last[0];
				words = words.subList(0, words.size() - last[1]);
			}
		}
		// "the" and "some" before the name add nothing
		while (!words.isEmpty() && Set.of("the", "some", "of").contains(words.get(0))) words = words.subList(1, words.size());
		if (words.isEmpty()) return new Said(Kind.UNKNOWN, null, count, to, "");
		String name = String.join("_", words).replace("minecraft:", "");
		if (!ITEM.matcher(name).matches()) return new Said(Kind.UNKNOWN, null, count, to, name);
		if (count < 1 || count > MAX) return new Said(Kind.COUNT, name, count, to, "");
		for (String c : singulars(name)) if (known.test(c)) return new Said(Kind.ORDER, c, count, to, "");
		return new Said(Kind.UNKNOWN, null, count, to, name);
	}

	/**
	 * A count at the start (first) or the end of the words: {count, how many words it took}, or null. At the start also
	 * "a", "an", "a stack of", "two stacks of"; "of" after a count is taken with it.
	 */
	static int[] count(List<String> w, boolean first) {
		if (w.size() < 2) return null;
		if (first) {
			// "a stack of", "two stacks of", "3 stacks"
			if (w.size() >= 3 && (w.get(1).equals("stack") || w.get(1).equals("stacks"))) {
				Integer n = w.get(0).equals("a") || w.get(0).equals("one") ? Integer.valueOf(1) : number(w.get(0));
				if (n != null) {
					int took = w.get(2).equals("of") ? 3 : 2;
					return took < w.size() ? new int[]{n * 64, took} : null;
				}
			}
			if (w.get(0).equals("a") || w.get(0).equals("an")) return new int[]{1, 1};
			Integer n = number(w.get(0));
			if (n == null) return null;
			int took = w.get(1).equals("of") && w.size() >= 3 ? 2 : 1;
			return new int[]{n, took};
		}
		Integer n = number(w.get(w.size() - 1));
		return n == null ? null : new int[]{n, 1};
	}

	/** A number in digits ("4", "4x", "x4") or in words ("four", "twenty", "sixty-four"), or null. */
	static Integer number(String s) {
		var d = DIGITS.matcher(s);
		if (d.matches()) return Integer.parseInt(d.group(1));
		int u = UNITS.indexOf(s);
		if (u >= 0) return u;
		int t = TENS.indexOf(s);
		if (t >= 2) return t * 10;
		int dash = s.indexOf('-');
		if (dash > 0) {
			int tt = TENS.indexOf(s.substring(0, dash)), uu = UNITS.indexOf(s.substring(dash + 1));
			if (tt >= 2 && uu >= 1 && uu <= 9) return tt * 10 + uu;
		}
		return null;
	}

	/** The name as said, then without a plural ending: "blocks" "block", "torches" "torch", "berries" "berry". */
	static List<String> singulars(String name) {
		List<String> out = new ArrayList<>(List.of(name));
		if (name.endsWith("ies") && name.length() > 4) out.add(name.substring(0, name.length() - 3) + "y");
		if (name.endsWith("es") && name.length() > 3) out.add(name.substring(0, name.length() - 2));
		if (name.endsWith("s") && !name.endsWith("ss") && name.length() > 2) out.add(name.substring(0, name.length() - 1));
		return out;
	}

	/**
	 * An item and count in words, for the buddy's whisper: "4 diamond blocks", "a diamond pickaxe", "64 cobblestone".
	 * The id's words with a plain English plural on the last one; a name that is already plural, or stuff such as
	 * cobblestone, stays as it is.
	 */
	static String said(String item, int count) {
		String name = (item.startsWith("minecraft:") ? item.substring(10) : item).replace('_', ' ');
		if (count == 1) return (name.matches("[aeiou].*") ? "an " : "a ") + name;
		return count + " " + plural(name);
	}

	/** Names that read as stuff or are plural already: no -s. */
	private static final Set<String> AS_IS = Set.of("cobblestone", "stone", "dirt", "sand", "gravel", "glass", "netherrack",
		"obsidian", "deepslate", "redstone", "gunpowder", "string", "leather", "wool", "clay", "snow", "ice", "coal",
		"charcoal", "glowstone", "quartz", "lapis lazuli", "sugar", "wheat", "bread", "flint", "basalt", "blackstone",
		"tuff", "calcite", "andesite", "diorite", "granite", "mud", "kelp", "bamboo", "sugar cane", "cactus",
		"glow lichen", "scaffolding", "honeycomb", "beef", "pork", "porkchop", "mutton", "cod", "salmon", "rabbit", "chicken");

	static String plural(String name) {
		if (AS_IS.contains(name) || name.endsWith("s") && !name.endsWith("ss")) return name;
		for (String stuff : AS_IS) if (name.endsWith(" " + stuff) && !stuff.contains(" ") && !name.endsWith("block")) return name;
		if (name.endsWith("y") && name.length() > 1 && "aeiou".indexOf(name.charAt(name.length() - 2)) < 0) return name.substring(0, name.length() - 1) + "ies";
		if (name.endsWith("ch") || name.endsWith("sh") || name.endsWith("x") || name.endsWith("ss")) return name + "es";
		return name + "s";
	}
}
