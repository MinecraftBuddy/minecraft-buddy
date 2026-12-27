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
 * <li>{@code without totems} or {@code with the elytra} after the item: the order's own choice of the costly things
 * (ObtainCostly.Own), also after a yes;</li>
 * <li>{@code yes}, {@code no}, {@code stop} and no words at all are answers and a question, not orders; a line that starts
 * with a yes-word ("yes please", "ok do it") or a no-word ("no thanks", "never mind") is that answer;</li>
 * <li>trailing fillers and punctuation are dropped ("please", "thanks", "thank you", "?", "!", ",").</li>
 * </ul>
 * A whisper may hold the order inside a sentence ("can you help me obtain 4 diamond blocks please?", {@link #heard}).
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
		COUNT,
		/** "exclude elytra": a costly thing stays at the base on an order (ObtainCostly); "exclude" alone lists them. */
		EXCLUDE,
		/** "include elytra": it may come along again. */
		INCLUDE
	}

	/**
	 * The words worked out. {@code item}, {@code count} and {@code to} for an order ({@code to} null when nobody was
	 * named); {@code rest} the words after a verb, or the name tried for an unknown item.
	 */
	record Said(Kind kind, String item, int count, String to, String rest, ObtainCostly.Own own) {
		Said(Kind kind, String item, int count, String to, String rest) { this(kind, item, count, to, rest, ObtainCostly.Own.NONE); }

		static Said of(Kind k) { return new Said(k, null, 0, null, ""); }

		/** The same with the order's (or the yes's) own choice of the costly things. */
		Said with(ObtainCostly.Own o) { return new Said(kind, item, count, to, rest, o); }
	}

	/** A line in two: the words before the first "without" or "with", and what each of those is followed by. */
	record Cut(String line, List<ObtainCostly.Clause> clauses) {}

	private static final Pattern CLAUSE = Pattern.compile("(?:^|[\\s,]+)(?:(?:but|and)\\s+)*(without|with)\\s+", Pattern.CASE_INSENSITIVE);
	private static final Pattern RECEIVER = Pattern.compile("\\s+(?:for|to|voor|aan)\\s+\\.?[A-Za-z0-9_]{2,16}$", Pattern.CASE_INSENSITIVE);

	/**
	 * "9 blaze rods without totems but with the elytra for Alex": the order's words ("9 blaze rods for Alex") and its own
	 * choice of the costly things. A line that begins with either word is left whole.
	 */
	static Cut cut(String text) {
		var m = CLAUSE.matcher(text);
		if (!m.find() || text.substring(0, m.start()).isBlank()) return new Cut(text, List.of());
		String head = text.substring(0, m.start());
		List<ObtainCostly.Clause> out = new ArrayList<>();
		boolean more = true;
		while (more) {
			boolean with = m.group(1).equalsIgnoreCase("with");
			int from = m.end();
			more = m.find();
			String words = text.substring(from, more ? m.start() : text.length()).trim();
			var to = RECEIVER.matcher(words);
			if (to.find()) {
				head += to.group();
				words = words.substring(0, to.start());
			}
			out.add(new ObtainCostly.Clause(with, words));
		}
		return new Cut(head, out);
	}

	/** The words that start an order in a whisper ("get 4 diamond blocks"); the rest is the order. */
	static final List<String> ORDER_VERBS = List.of("obtain", "fetch", "get");

	static final Set<String> YES = Set.of("yes", "y", "ok", "okay", "go", "yep", "yeah", "yup", "sure");
	static final Set<String> NO = Set.of("no", "n", "nope", "nah", "cancel");
	static final Set<String> STOP = Set.of("stop", "off");

	/** Words at the end of a line that add nothing to it; "thank you" too. */
	static final Set<String> FILLERS = Set.of("please", "pls", "plz", "thanks", "thx");

	/** Words in the few before an order verb that make it no order: "don't get", "do not get", "never get". */
	static final Set<String> NOT = Set.of("don't", "dont", "not", "never", "no", "didn't", "didnt", "can't", "cant", "cannot", "won't",
		"wont", "doesn't", "doesnt", "shouldn't", "shouldnt");

	/**
	 * A verb at the start of the words with a kind of its own: the first word to its kind, the words after it in
	 * {@link Said#rest()}. {@code exclude} and {@code include} switch the costly things of an order (ObtainCostly).
	 */
	static final Map<String, Kind> VERBS = Map.of("exclude", Kind.EXCLUDE, "include", Kind.INCLUDE);

	static final int MAX = 64 * 36;

	private static final Pattern NAME = Pattern.compile("\\.?[A-Za-z0-9_]{2,16}");
	private static final Pattern ITEM = Pattern.compile("[a-z0-9_]{1,64}");
	private static final Pattern DIGITS = Pattern.compile("x?(\\d{1,6})x?");
	private static final List<String> UNITS = List.of("zero", "one", "two", "three", "four", "five", "six", "seven", "eight",
		"nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen");
	private static final List<String> TENS = List.of("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety");

	/** An order verb found in a line: the verb, the words after it, and whether it was the line's first word. */
	record Verb(String word, String rest, boolean first) {}

	/**
	 * The first order verb ("obtain", "fetch", "get") in the line, as a whole word, with the words after it; null for none,
	 * for a line that starts with "!" (a bridge command), and when one of the three words just before it (in the same part
	 * of the sentence) negates it: "don't get", "do not get", "never get".
	 */
	static Verb verb(String text) {
		if (text == null) return null;
		String[] w = text.trim().split("\\s+");
		if (w.length == 0 || w[0].isEmpty() || w[0].startsWith("!")) return null;
		for (int i = 0; i < w.length; i++) {
			String word = bare(w[i]);
			if (!ORDER_VERBS.contains(word)) continue;
			for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
				// a comma or a full stop ends the part of the sentence the verb is in
				if (w[j].matches(".*[,.;:!?]$")) break;
				if (NOT.contains(bare(w[j]))) return null;
			}
			return new Verb(word, String.join(" ", Arrays.asList(w).subList(i + 1, w.length)), i == 0);
		}
		return null;
	}

	/** A word without the punctuation round it, lower case, with a typed apostrophe as a plain one. */
	private static String bare(String word) {
		return word.toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("^[\"'(]+|[,.;:!?\")]+$", "");
	}

	/** What a whisper says to this grammar: the words worked out, and whether they came without an order verb (bare). */
	record Heard(Said said, boolean bare) {}

	/**
	 * A whisper in this grammar, or null when it is none of its business. "obtain" or "fetch" first: its words whatever they
	 * are ("obtain" alone asks how things stand, "obtain yes" answers, "obtain exclude elytra" switches). "get" first only
	 * with an item after it, or a known item with a count out of range: "get off", "get lost", "get home" and "get" alone are
	 * ordinary talk, left to the other whisper commands. An order verb inside a sentence ("can you help me obtain 4 diamond
	 * blocks please?") only with a known item after it. Without either, a line that starts with a yes-word, a no-word or is
	 * "stop" is a bare answer. An order's receiver is the asker unless someone else is named.
	 */
	static Heard heard(String text, String asker, Predicate<String> known) {
		Verb v = verb(text);
		if (v != null) {
			Said s = parse(v.rest(), asker, known);
			// (inside a sentence "with" may be anything: "get some bread with me" is an order only when the words after it are known)
			boolean item = s.kind() == Kind.ORDER && s.own().known() || s.kind() == Kind.COUNT && singulars(s.item()).stream().anyMatch(known);
			boolean take = v.first() && !v.word().equals("get") || item;
			if (take) return new Heard(s.kind() == Kind.ORDER && s.to() == null ? new Said(Kind.ORDER, s.item(), s.count(), asker, s.rest(), s.own()) : s, false);
		}
		Kind a = answer(text);
		return a == null ? null : new Heard(yesWith(a, text), true);
	}

	/**
	 * The line as an answer: "stop" as the whole line, a line that starts with a yes-word ("yes please", "yeah go ahead",
	 * "ok do it") or a no-word ("no thanks", "nope", "cancel that", "never mind"); null for none.
	 */
	static Kind answer(String text) {
		String t = trim(text == null ? "" : text).toLowerCase(Locale.ROOT);
		if (t.isEmpty()) return null;
		if (STOP.contains(t)) return Kind.STOP;
		String first = bare(t.split("\\s+")[0]);
		if (YES.contains(first)) return Kind.YES;
		if (NO.contains(first) || first.equals("nevermind") || t.startsWith("never mind")) return Kind.NO;
		return null;
	}

	/** The answer, a yes with its own choice of the costly things ("yes, but without totems"). */
	private static Said yesWith(Kind a, String text) {
		return a == Kind.YES ? Said.of(a).with(ObtainCostly.own(cut(trim(text)).clauses())) : Said.of(a);
	}

	/** The line without the fillers and punctuation at its end: "4 diamond blocks, please!" is "4 diamond blocks". */
	static String trim(String text) {
		String t = text.trim();
		while (true) {
			String was = t;
			t = t.replaceAll("[.!?,;:\\s]+$", "");
			String low = t.toLowerCase(Locale.ROOT);
			int sp = t.lastIndexOf(' ');
			if (low.equals("thank you") || low.endsWith(" thank you")) t = t.substring(0, t.length() - "thank you".length());
			else if (FILLERS.contains(sp < 0 ? low : low.substring(sp + 1))) t = sp < 0 ? "" : t.substring(0, sp);
			t = t.trim();
			if (t.equals(was)) return t;
		}
	}

	/**
	 * The words of an order, an answer or a question. {@code asker}: who says them, for "me" or "us" ("get me a diamond
	 * pickaxe", "for me"); null when unknown. {@code known}: the planner knows a way to this item id.
	 */
	static Said parse(String text, String asker, Predicate<String> known) {
		String t = trim(text == null ? "" : text);
		if (t.replace(',', ' ').isBlank()) return Said.of(Kind.STATUS);
		Kind a = answer(t);
		if (a != null) return yesWith(a, t);
		// (exclude and include take their own words, whatever they are)
		if (!VERBS.containsKey(t.split("[\\s,]+")[0].toLowerCase(Locale.ROOT))) {
			Cut c = cut(t);
			if (!c.clauses().isEmpty()) return parse(c.line(), asker, known).with(ObtainCostly.own(c.clauses()));
		}
		t = t.replace(',', ' ').trim();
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
		if (w.size() >= 2 && (w.get(0).equalsIgnoreCase("me") || w.get(0).equalsIgnoreCase("us"))) {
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
		// "hearts of the sea": the words before the joint without their plural, the rest as said
		for (String j : JOINTS) {
			int at = name.indexOf(j);
			if (at > 0) {
				List<String> out = new ArrayList<>();
				for (String head : singulars(name.substring(0, at))) out.add(head + name.substring(at));
				return out;
			}
		}
		List<String> out = new ArrayList<>(List.of(name));
		if (name.endsWith("feet")) out.add(name.substring(0, name.length() - 4) + "foot");
		if (name.endsWith("shelves")) out.add(name.substring(0, name.length() - 3) + "f");
		if (name.endsWith("ies") && name.length() > 4) out.add(name.substring(0, name.length() - 3) + "y");
		if (name.endsWith("es") && name.length() > 3) out.add(name.substring(0, name.length() - 2));
		if (name.endsWith("s") && !name.endsWith("ss") && name.length() > 2) out.add(name.substring(0, name.length() - 1));
		return out;
	}

	/**
	 * An item and count in words, for the buddy's whisper: "4 diamond blocks", "a diamond pickaxe", "64 cobblestone". The
	 * id's words with a plain English plural on the last one (plural); stuff such as raw iron or bread, or a name that is
	 * plural already, stays as it is, and one of it is "1 bread", not "a bread".
	 */
	static String said(String item, int count) {
		String name = (item.startsWith("minecraft:") ? item.substring(10) : item).replace('_', ' ');
		if (count == 1) return plural(name).equals(name) ? "1 " + name : (name.matches("[aeiou].*") ? "an " : "a ") + name;
		return count + " " + plural(name);
	}

	/**
	 * Last words that read as stuff (a mass noun) or are plural already: no -s. "raw iron", "white wool", "oak wood",
	 * "bone meal", "rotten flesh" stay as they are; "iron ingot", "glass pane", "wool carpet" do not end in one.
	 */
	private static final Set<String> AS_IS = Set.of("cobblestone", "stone", "dirt", "sand", "gravel", "glass", "netherrack",
		"obsidian", "deepslate", "redstone", "gunpowder", "string", "leather", "wool", "clay", "snow", "ice", "coal",
		"charcoal", "glowstone", "quartz", "lazuli", "sugar", "wheat", "bread", "flint", "basalt", "blackstone",
		"tuff", "calcite", "andesite", "diorite", "granite", "mud", "kelp", "bamboo", "cane", "cactus",
		"lichen", "scaffolding", "honeycomb", "beef", "pork", "porkchop", "mutton", "cod", "salmon", "rabbit", "chicken",
		// metals raw and as such, and the rest of the stuff in the game's item names
		"iron", "gold", "copper", "netherite", "scrap", "sandstone", "prismarine", "terracotta", "concrete", "powder", "meal",
		"dust", "paper", "wood", "hyphae", "cream", "sculk", "tnt", "dripstone", "soil", "mycelium", "podzol", "nylium",
		"flesh", "fruit", "seagrass", "grass", "farmland", "moss", "honey", "purpur", "amethyst", "fish", "pufferfish",
		"steel", "slime", "lava", "water", "milk");

	/** The joints after which a name's words are no longer the thing: "heart of the sea", "carrot on a stick". */
	private static final List<String> JOINTS = List.of(" of ", " on a ");

	/**
	 * A name's plural: the last word's (before a joint such as "of", which keeps the rest: "hearts of the sea"), unless that
	 * reads as stuff or is plural already; a name with "and" ("flint and steel") stays as it is.
	 */
	static String plural(String name) {
		for (String j : JOINTS) {
			int at = name.indexOf(j);
			if (at > 0) return plural(name.substring(0, at)) + name.substring(at);
		}
		if (name.contains(" and ")) return name;
		String last = name.substring(name.lastIndexOf(' ') + 1);
		if (AS_IS.contains(last) || last.endsWith("s") && !last.endsWith("ss")) return name;
		String head = name.substring(0, name.length() - last.length());
		if (last.equals("foot")) return head + "feet";
		if (last.endsWith("shelf")) return head + last.substring(0, last.length() - 1) + "ves";
		if (last.endsWith("y") && last.length() > 1 && "aeiou".indexOf(last.charAt(last.length() - 2)) < 0)
			return head + last.substring(0, last.length() - 1) + "ies";
		if (last.endsWith("ch") || last.endsWith("sh") || last.endsWith("x") || last.endsWith("ss") || last.endsWith("potato")
			|| last.endsWith("tomato")) return name + "es";
		return name + "s";
	}
}
