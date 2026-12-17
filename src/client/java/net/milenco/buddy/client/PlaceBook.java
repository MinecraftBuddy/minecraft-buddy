package net.milenco.buddy.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The places the buddy has seen in one dimension of one server, and the pure rules around them (PlaceBookTest; the game's
 * side is Places). Per chunk its surface biome, kept per cell of {@link #CELL_CHUNKS} by {@link #CELL_CHUNKS} chunks
 * ({@link #CELL} blocks across).
 * <p>
 * On disk ({@code places/<server>/<dimension>.json}, written by Places), one line of JSON:
 * {@code {"v":1,"biomes":["plains","jungle"],"cells":[[cellX,cellZ,c0,...,c15],...]}}. {@code biomes} is the dimension's
 * table of biome ids ("minecraft:" left out, another namespace kept); each cell holds its x and z (a chunk's x and z
 * divided by four, rounded down) and its sixteen chunks row by row from the north-west: chunk {@code i} is the chunk at
 * {@code cellX*4 + i%4}, {@code cellZ*4 + i/4}, and {@code c_i} is its biome's place in the table plus one, 0 for a chunk not
 * seen. A cell of one biome takes about 45 bytes.
 */
final class PlaceBook {
	static final int CELL_CHUNKS = 4, CELL = CELL_CHUNKS * 16;
	/** A cell likely inside a biome: at least this many of its chunks, and three quarters of those seen, are of it. */
	static final int INSIDE_MIN = 4;
	/** A cell inside the biome is taken over a nearer one on its rim when it lies at most this much farther (blocks). */
	static final double DETOUR = 256;

	/**
	 * A known place of the biomes asked: the most common of them in the cell ({@code biome}), the middle of the cell's chunks
	 * of them ({@code x}, {@code z}), how many chunks of them the cell holds and how many of it were seen, whether it is
	 * likely inside the biome rather than on its rim, and how far it lies from where the lookup was made.
	 */
	record Found(String biome, double x, double z, int chunks, int seen, boolean inside, double dist) {}

	private final List<String> biomes = new ArrayList<>();
	private final Map<String, Integer> index = new HashMap<>();
	private final Map<Long, short[]> cells = new HashMap<>();
	private int chunks;
	private boolean dirty;
	/** The file's time when this book was read from it or last written to it (PlaceBook.timeOf), 0 for no file. */
	long fileTime;

	// ---------- cells ----------

	/** The cell a chunk coordinate lies in. */
	static int cellOf(int chunk) { return Math.floorDiv(chunk, CELL_CHUNKS); }

	/** A chunk's place within its cell, row by row from the north-west. */
	static int slot(int cx, int cz) { return Math.floorMod(cz, CELL_CHUNKS) * CELL_CHUNKS + Math.floorMod(cx, CELL_CHUNKS); }

	static long key(int cellX, int cellZ) { return ((long) cellX << 32) ^ (cellZ & 0xFFFFFFFFL); }

	/** The middle of a chunk along one axis, in blocks. */
	static double middle(int chunk) { return chunk * 16 + 8; }

	/** A biome id as the book keeps it: "minecraft:" left out. */
	static String plain(String biome) { return biome.startsWith("minecraft:") ? biome.substring("minecraft:".length()) : biome; }

	/** The chunk's biome is known. */
	boolean known(int cx, int cz) {
		short[] c = cells.get(key(cellOf(cx), cellOf(cz)));
		return c != null && c[slot(cx, cz)] != 0;
	}

	/** The chunk's biome, null where not seen. */
	String at(int cx, int cz) {
		short[] c = cells.get(key(cellOf(cx), cellOf(cz)));
		return c == null || c[slot(cx, cz)] == 0 ? null : biomes.get(c[slot(cx, cz)] - 1);
	}

	/** A chunk's biome seen; true when that changed the book. */
	boolean put(int cx, int cz, String biome) {
		if (biome == null || biome.isEmpty()) return false;
		int i = index(plain(biome));
		if (i < 0) return false;
		short[] c = cells.computeIfAbsent(key(cellOf(cx), cellOf(cz)), k -> new short[CELL_CHUNKS * CELL_CHUNKS]);
		int s = slot(cx, cz);
		if (c[s] == i + 1) return false;
		if (c[s] == 0) chunks++;
		c[s] = (short) (i + 1);
		dirty = true;
		return true;
	}

	/** The biome's place in the table, added at the end when new; -1 with the table full. */
	private int index(String b) {
		Integer i = index.get(b);
		if (i != null) return i;
		if (biomes.size() >= Short.MAX_VALUE - 1) return -1;
		biomes.add(b);
		index.put(b, biomes.size() - 1);
		return biomes.size() - 1;
	}

	/** Chunks known. */
	int chunks() { return chunks; }

	/** Changed since the last save. */
	boolean dirty() { return dirty; }

	void saved() { dirty = false; }

	/** The biome most of the cell's chunks seen are of (by name on a tie), null for a cell not seen. */
	String majority(int cellX, int cellZ) {
		short[] c = cells.get(key(cellX, cellZ));
		if (c == null) return null;
		Map<String, Integer> n = new TreeMap<>();
		for (short v : c) if (v != 0) n.merge(biomes.get(v - 1), 1, Integer::sum);
		return most(n);
	}

	/** Per biome, the cells it holds the majority of. */
	Map<String, Integer> cellsByMajority() {
		Map<String, Integer> out = new TreeMap<>();
		for (long k : cells.keySet()) {
			String m = majority((int) (k >> 32), (int) k);
			if (m != null) out.merge(m, 1, Integer::sum);
		}
		return out;
	}

	/** The biomes the book holds a chunk of. */
	Set<String> biomes() {
		Set<String> out = new TreeSet<>();
		for (short[] c : cells.values()) for (short v : c) if (v != 0) out.add(biomes.get(v - 1));
		return out;
	}

	/**
	 * The nearest known cell with a chunk of any of these biomes, from (x, z): the nearest cell likely inside them
	 * ({@link Found#inside}) when it lies at most {@link #DETOUR} farther than the nearest of all, else that nearest. The
	 * place is the middle of the cell's chunks of them, so a cell on the rim points into the patch. Null when none is known.
	 */
	Found nearest(Set<String> want, double x, double z) {
		Found any = null, in = null;
		for (Map.Entry<Long, short[]> e : cells.entrySet()) {
			int cellX = (int) (e.getKey() >> 32), cellZ = (int) (long) e.getKey();
			short[] c = e.getValue();
			int seen = 0, n = 0;
			double sx = 0, sz = 0;
			Map<String, Integer> per = null;
			for (int i = 0; i < c.length; i++) {
				if (c[i] == 0) continue;
				seen++;
				String b = biomes.get(c[i] - 1);
				if (!want.contains(b)) continue;
				n++;
				sx += middle(cellX * CELL_CHUNKS + i % CELL_CHUNKS);
				sz += middle(cellZ * CELL_CHUNKS + i / CELL_CHUNKS);
				if (per == null) per = new TreeMap<>();
				per.merge(b, 1, Integer::sum);
			}
			if (n == 0) continue;
			double px = sx / n, pz = sz / n, d = Math.hypot(px - x, pz - z);
			boolean inside = n >= INSIDE_MIN && n * 4 >= seen * 3;
			Found f = new Found(most(per), px, pz, n, seen, inside, d);
			if (any == null || d < any.dist()) any = f;
			if (inside && (in == null || d < in.dist())) in = f;
		}
		return in != null && in.dist() <= any.dist() + DETOUR ? in : any;
	}

	/**
	 * Per biome the book holds, its nearest known place as {@link #nearest} finds it for that biome alone, in one pass over
	 * the cells (the panel's list: one pass per biome took the client's thread a while once a book grew large).
	 */
	Map<String, Found> nearestEach(double x, double z) {
		Map<String, Found> any = new HashMap<>(), in = new HashMap<>();
		int[] n = new int[biomes.size()];
		double[] sx = new double[biomes.size()], sz = new double[biomes.size()];
		for (Map.Entry<Long, short[]> e : cells.entrySet()) {
			int cellX = (int) (e.getKey() >> 32), cellZ = (int) (long) e.getKey();
			short[] c = e.getValue();
			int seen = 0;
			for (int i = 0; i < c.length; i++) {
				if (c[i] == 0) continue;
				seen++;
				int t = c[i] - 1;
				n[t]++;
				sx[t] += middle(cellX * CELL_CHUNKS + i % CELL_CHUNKS);
				sz[t] += middle(cellZ * CELL_CHUNKS + i / CELL_CHUNKS);
			}
			for (int i = 0; i < c.length; i++) {
				int t = c[i] - 1;
				if (t < 0 || n[t] == 0) continue;
				double px = sx[t] / n[t], pz = sz[t] / n[t], d = Math.hypot(px - x, pz - z);
				boolean inside = n[t] >= INSIDE_MIN && n[t] * 4 >= seen * 3;
				String b = biomes.get(t);
				Found f = new Found(b, px, pz, n[t], seen, inside, d);
				Found a = any.get(b);
				if (a == null || d < a.dist()) any.put(b, f);
				Found was = in.get(b);
				if (inside && (was == null || d < was.dist())) in.put(b, f);
				n[t] = 0;
				sx[t] = 0;
				sz[t] = 0;
			}
		}
		Map<String, Found> out = new TreeMap<>();
		for (Map.Entry<String, Found> e : any.entrySet()) {
			Found i = in.get(e.getKey());
			out.put(e.getKey(), i != null && i.dist() <= e.getValue().dist() + DETOUR ? i : e.getValue());
		}
		return out;
	}

	// ---------- the file ----------

	/** The book as one line of JSON (the format above), its cells in order. */
	String toJson() {
		StringBuilder sb = new StringBuilder(64 + cells.size() * 48);
		sb.append("{\"v\":1,\"biomes\":[");
		for (int i = 0; i < biomes.size(); i++) {
			if (i > 0) sb.append(',');
			sb.append(new com.google.gson.JsonPrimitive(biomes.get(i)));
		}
		sb.append("],\"cells\":[");
		List<Long> keys = new ArrayList<>(cells.keySet());
		keys.sort(null);
		boolean first = true;
		for (long k : keys) {
			short[] c = cells.get(k);
			boolean any = false;
			for (short v : c) any |= v != 0;
			if (!any) continue;
			if (!first) sb.append(',');
			first = false;
			sb.append('[').append((int) (k >> 32)).append(',').append((int) k);
			for (short v : c) sb.append(',').append(v);
			sb.append(']');
		}
		return sb.append("]}").toString();
	}

	/** A book read from its JSON; what does not fit the format is left out. Throws on what is no JSON object at all. */
	static PlaceBook fromJson(String json) {
		PlaceBook b = new PlaceBook();
		JsonObject o = JsonParser.parseString(json).getAsJsonObject();
		List<String> table = new ArrayList<>();
		if (o.get("biomes") instanceof JsonArray a) for (JsonElement el : a) table.add(el.isJsonPrimitive() ? el.getAsString() : "");
		// the table in its order first, so the book writes the same file again
		for (String t : table) if (!t.isEmpty()) b.index(plain(t));
		if (o.get("cells") instanceof JsonArray cs) {
			for (JsonElement el : cs) {
				if (!(el instanceof JsonArray a) || a.size() != 2 + CELL_CHUNKS * CELL_CHUNKS) continue;
				int[] v = new int[a.size()];
				try {
					for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsInt();
				} catch (RuntimeException e) {
					// a cell that is no list of numbers
					continue;
				}
				for (int i = 0; i < CELL_CHUNKS * CELL_CHUNKS; i++) {
					int t = v[2 + i];
					if (t < 1 || t > table.size() || table.get(t - 1).isEmpty()) continue;
					b.put(v[0] * CELL_CHUNKS + i % CELL_CHUNKS, v[1] * CELL_CHUNKS + i / CELL_CHUNKS, table.get(t - 1));
				}
			}
		}
		b.dirty = false;
		return b;
	}

	/** The file's last change in milliseconds, 0 when there is none. */
	static long timeOf(Path f) throws IOException {
		return Files.exists(f) ? Files.getLastModifiedTime(f).toMillis() : 0;
	}

	/** The book in this file; an empty one where there is no file. Throws on a file that cannot be read or is no JSON. */
	static PlaceBook read(Path f) throws IOException {
		return Files.exists(f) ? fromJson(Files.readString(f)) : new PlaceBook();
	}

	/** The book into this file, through a {@code .part} file beside it and a rename, so a reader never sees half of it. */
	void write(Path f) throws IOException {
		Files.createDirectories(f.getParent());
		Path part = f.resolveSibling(f.getFileName() + ".part");
		Files.writeString(part, toJson());
		Files.move(part, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	// ---------- the rules around it ----------

	/** The biome most columns of a chunk are of (by name on a tie), null when none was read. */
	static String chunkBiome(String... columns) {
		Map<String, Integer> n = new TreeMap<>();
		for (String c : columns) if (c != null && !c.isEmpty()) n.merge(c, 1, Integer::sum);
		return most(n);
	}

	private static String most(Map<String, Integer> counts) {
		String best = null;
		int bestN = 0;
		// a TreeMap: on a tie the first by name
		for (Map.Entry<String, Integer> e : counts.entrySet()) if (e.getValue() > bestN) { best = e.getKey(); bestN = e.getValue(); }
		return best;
	}

	/** The item an order names for a block whose item has another id. */
	private static final Map<String, String> ITEM_OF = Map.of("cocoa", "cocoa_beans");

	/**
	 * What an order can fetch in this biome: the blocks of {@code table} (block id to the biomes it grows in, the autopilot's
	 * BiomeWant) that grow there, as items, leaves last. Empty for a biome that offers nothing of the table.
	 */
	static List<String> offers(String biome, Map<String, ? extends Collection<String>> table) {
		String b = plain(biome);
		List<String> out = new ArrayList<>();
		for (Map.Entry<String, ? extends Collection<String>> e : table.entrySet()) {
			if (!e.getValue().contains(b)) continue;
			String item = ITEM_OF.getOrDefault(plain(e.getKey()), plain(e.getKey()));
			if (!out.contains(item)) out.add(item);
		}
		out.sort((p, q) -> p.endsWith("_leaves") != q.endsWith("_leaves") ? (p.endsWith("_leaves") ? 1 : -1) : p.compareTo(q));
		return out;
	}

	/**
	 * The biomes an order needs one of: per block-breaking step of its plan, the blocks it may break ({@code mines}); a step
	 * whose every block grows only in some biomes ({@code table}) needs those biomes. A step that may take any log, among
	 * them an acacia or a jungle log, needs none. Empty for an order that needs no biome.
	 */
	static Set<String> wanted(List<List<String>> mines, Map<String, ? extends Collection<String>> table) {
		Set<String> out = new TreeSet<>();
		for (List<String> blocks : mines) {
			if (blocks.isEmpty()) continue;
			boolean all = true;
			for (String id : blocks) all &= table.containsKey(plain(id));
			if (!all) continue;
			for (String id : blocks) out.addAll(table.get(plain(id)));
		}
		return out;
	}

	/**
	 * The biomes an order of this item needs by its name alone, for an item the planner has no way to (cocoa beans, which the
	 * autopilot fetches): the item is one of the table's blocks. Empty for none.
	 */
	static Set<String> wantedByName(String item, Map<String, ? extends Collection<String>> table) {
		String it = plain(item);
		Set<String> out = new TreeSet<>();
		for (Map.Entry<String, ? extends Collection<String>> e : table.entrySet())
			if (ITEM_OF.getOrDefault(plain(e.getKey()), plain(e.getKey())).equals(it)) out.addAll(e.getValue());
		return out;
	}

	/**
	 * How far a remembered place may lie from where the order begins (blocks): the line the buddy flies for a place goes
	 * {@link FlyLine#PLACE_PAST} beyond it, and the pass packs {@link FlyHome#LINE_ROCKETS}; this is how far such a line
	 * reaches from the bed with the way home kept ({@link FlyLine#length}), less that. About 3750 blocks. A place farther
	 * off would see a line turn before it.
	 */
	static double reach() {
		return FlyLine.length(FlyHome.LINE_ROCKETS, 0, 0, 1, 0, 0, 0, Double.POSITIVE_INFINITY) - FlyLine.PLACE_PAST;
	}

	/** A biome id in words: "bamboo_jungle" is "bamboo jungle". */
	static String name(String biome) {
		String b = biome.contains(":") ? biome.substring(biome.indexOf(':') + 1) : biome;
		return b.replace('_', ' ');
	}

	/** A biome's kind in words, its variants as one: every jungle is "jungle", every savanna "savanna". */
	static String kind(String biome) {
		String n = name(biome);
		for (String k : List.of("jungle", "savanna", "badlands")) if (n.startsWith(k) || n.endsWith(" " + k)) return k;
		return n;
	}

	/** "a jungle", "a cherry grove"; a name that is a plural takes none: "badlands". */
	static String withArticle(String words) {
		if (words.endsWith("s")) return words;
		return ("aeiou".indexOf(words.charAt(0)) >= 0 ? "an " : "a ") + words;
	}

	/** A distance as a player reads it: to ten blocks under 300, to fifty under 1000, else to a hundred. */
	static long roundDist(double d) {
		return d < 300 ? Math.round(d / 10) * 10 : d < 1000 ? Math.round(d / 50) * 50 : Math.round(d / 100) * 100;
	}

	/**
	 * The note for an order (plain English, without a name or a pronoun for the buddy): what the order will do about the
	 * biome and what it means for it, null for an order that needs no biome ({@code want} empty). {@code found}: the nearest
	 * known place of those biomes, null for none; {@code fromBase}: its distance is from the base, else from where the buddy
	 * stands.
	 */
	static String note(Set<String> want, Found found, double reach, boolean fromBase) {
		if (want == null || want.isEmpty()) return null;
		String round = fromBase ? "round the base" : "round here";
		if (found == null) {
			Set<String> kinds = new java.util.LinkedHashSet<>();
			for (String b : new TreeSet<>(want)) kinds.add(kind(b));
			List<String> k = new ArrayList<>(kinds);
			String words = k.size() == 1 ? k.get(0) : String.join(", ", k.subList(0, k.size() - 1)) + " or " + k.get(k.size() - 1);
			return "No " + words + " is known yet: searches " + round + " instead, which takes longer. Go to one together once and it is remembered.";
		}
		String far = roundDist(found.dist()) + (fromBase ? " blocks from the base" : " blocks away");
		if (found.dist() > reach)
			return "The nearest known " + name(found.biome()) + " is " + far + ", too far to go: searches " + round + " instead, which takes longer.";
		String words = name(found.biome());
		return "Heads straight for " + (words.endsWith("s") ? "known " : "a known ") + words + ", " + far + ".";
	}
}
