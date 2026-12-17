package net.milenco.buddy.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/**
 * The structures the buddy has seen in one dimension of one server, and the pure rules around them (StructureBookTest; the
 * game's side is Structures). A client has no structure data: a structure is known by blocks that hardly occur elsewhere,
 * counted per chunk ({@link Signs}), and by the spawners it holds.
 * <p>
 * Two shapes: an area (a fortress, a village, a monument) is one record however many chunks it spans, the chunks that
 * showed it, merged while a new one lies within {@link Kind#gap} chunks of one of them; a point (a spawner, a nether
 * portal) is one block. A point whose chunk is read again without it is gone (a portal broken, a spawner mined); an area
 * stays.
 * <p>
 * On disk ({@code places/<server>/<dimension>.structures.json}, written by Structures), one line of JSON:
 * {@code {"v":1,"structures":[{"kind":"fortress","x":120,"y":72,"z":-340,"chunks":[7,-22,8,-22],"has":["nether_wart"],
 * "t":1765000000000},{"kind":"spawner","x":130,"y":64,"z":-330,"mob":"blaze","t":...}]}}: per record its kind, where it is
 * (an area: the middle of its chunks, at the height its blocks were seen; a point: the block), an area's chunks as x and z
 * pairs, the flags its chunks showed ({@code has}), a spawner's mob, and when it was last seen (ms). A reader takes what
 * it knows: a record of a kind it does not know, or without a place, is left out; one without chunks is an area of the
 * chunk its place lies in.
 */
final class StructureBook {
	static final int VERSION = 1;

	/** The dimension a structure is found in, by the kind of world (a server may name its worlds otherwise). */
	enum Dim { OVERWORLD, NETHER, END }

	/** A dimension's id as a kind of world: "the_nether" or any id with "nether" in it is the nether, "end" the End. */
	static Dim dimOf(String id) {
		String d = id == null ? "" : id.toLowerCase(Locale.ROOT);
		if (d.contains("nether")) return Dim.NETHER;
		if (d.endsWith("the_end") || d.endsWith(":end") || d.endsWith("_end")) return Dim.END;
		return Dim.OVERWORLD;
	}

	/**
	 * What can be recognised, and why each is worth knowing. {@code gap}: an area takes a new chunk within this many chunks
	 * of one of its own (two of a kind generate farther apart); a point kind has none. {@code offers}: the items an order
	 * fetches there; {@code sources}: the blocks and mobs found there, for the planner's steps (an eye of ender takes blaze
	 * rods, so a fortress serves it). {@code flags}: blocks that, seen in its chunks, add an item to what it offers.
	 */
	enum Kind {
		/** Blaze rods, nether wart, wither skeletons: the nether's reason to go. */
		FORTRESS("fortress", "nether fortress", EnumSet.of(Dim.NETHER), 4, List.of("blaze_rod", "nether_wart", "wither_skeleton_skull"),
			Set.of("blaze", "wither_skeleton", "nether_wart"), Map.of()),
		/** Gold blocks and gilded blackstone; piglin brutes to mind. */
		BASTION("bastion", "bastion remnant", EnumSet.of(Dim.NETHER), 3, List.of("gold_block", "gilded_blackstone"),
			Set.of("gold_block", "gilded_blackstone"), Map.of()),
		/** A bell, hay, villagers, and the crops of the fields round it (FIELDS). */
		VILLAGE("village", "village", EnumSet.of(Dim.OVERWORLD), 6, List.of("bell", "hay_block"), Set.of("bell", "hay_block", "villager"), Map.of()),
		/** Farmland with crops: a village's fields, or a player's; never listed by itself, it tells what a village near grows. */
		FIELDS("fields", "fields", EnumSet.of(Dim.OVERWORLD), 2, List.of(), Set.of(),
			linked("wheat", "wheat", "carrots", "carrot", "potatoes", "potato", "beetroots", "beetroot")),
		/** One block; what it spawns is the client's to read (blaze, zombie, cave spider, silverfish in a stronghold). */
		SPAWNER("spawner", "spawner", EnumSet.allOf(Dim.class), -1, List.of(), Set.of(), Map.of()),
		/** The way between the overworld and the nether, a player's or found. */
		PORTAL("portal", "nether portal", EnumSet.of(Dim.OVERWORLD, Dim.NETHER), -1, List.of(), Set.of(), Map.of()),
		/** Obsidian for a portal, sometimes gold blocks and crying obsidian. */
		RUINED_PORTAL("ruined_portal", "ruined portal", EnumSet.of(Dim.OVERWORLD, Dim.NETHER), 1, List.of("obsidian"), Set.of("obsidian"),
			linked("crying_obsidian", "crying_obsidian", "gold_block", "gold_block")),
		/** The portal room: the way to the End. */
		STRONGHOLD("stronghold", "stronghold", EnumSet.of(Dim.OVERWORLD), 4, List.of(), Set.of(), Map.of()),
		/** Nine TNT under its floor (and a trap). */
		DESERT_PYRAMID("desert_pyramid", "desert pyramid", EnumSet.of(Dim.OVERWORLD), 1, List.of("tnt"), Set.of("tnt"), Map.of()),
		/** Chests and traps: nothing an order fetches there yet. */
		JUNGLE_TEMPLE("jungle_temple", "jungle temple", EnumSet.of(Dim.OVERWORLD), 1, List.of(), Set.of(), Map.of()),
		/** Guardians (prismarine), elder guardians (wet sponges); mining fatigue to mind. */
		MONUMENT("monument", "ocean monument", EnumSet.of(Dim.OVERWORLD), 3,
			List.of("prismarine_shard", "prismarine_crystals", "wet_sponge", "sea_lantern"),
			Set.of("guardian", "elder_guardian", "wet_sponge", "sea_lantern"), Map.of()),
		/** Trial keys and breezes. */
		TRIAL_CHAMBER("trial_chamber", "trial chamber", EnumSet.of(Dim.OVERWORLD), 4, List.of("trial_key", "breeze_rod"), Set.of("breeze"), Map.of()),
		/** The warden's: to mind, nothing to fetch. */
		ANCIENT_CITY("ancient_city", "ancient city", EnumSet.of(Dim.OVERWORLD), 8, List.of(), Set.of(), Map.of()),
		/** Shulker shells, and an elytra where its ship was seen (the dragon head on its bow). */
		END_CITY("end_city", "End city", EnumSet.of(Dim.END), 3, List.of("shulker_shell"), Set.of("shulker"),
			linked("dragon_wall_head", "elytra", "dragon_head", "elytra"));

		final String id, words;
		final Set<Dim> dims;
		final int gap;
		final List<String> offers;
		final Set<String> sources;
		/** A block seen in its chunks, and the item that adds to what it offers. */
		final Map<String, String> flags;

		Kind(String id, String words, Set<Dim> dims, int gap, List<String> offers, Set<String> sources, Map<String, String> flags) {
			this.id = id;
			this.words = words;
			this.dims = dims;
			this.gap = gap;
			this.offers = offers;
			this.sources = sources;
			this.flags = flags;
		}

		boolean point() { return gap < 0; }

		/** Listed and noted by itself (fields only tell what a village grows). */
		boolean shown() { return this != FIELDS; }

		static Kind of(String id) {
			for (Kind k : values()) if (k.id.equals(id)) return k;
			return null;
		}
	}

	private static Map<String, String> linked(String... kv) {
		Map<String, String> m = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
		return java.util.Collections.unmodifiableMap(m);
	}

	// ---------- recognising ----------

	/**
	 * The blocks counted, per dimension, and whether each is a gate: a chunk none of whose sections' palettes holds a gate
	 * shows no area, so its sections are not counted at all (the companions, such as orange terracotta in badlands or obsidian
	 * by lava, are common alone). None of them is a block a Paper server's anti-xray sends as a fake (nether bricks and
	 * polished blackstone bricks are: a fortress is known by its fences and stairs, a bastion by its cracked bricks).
	 */
	static final Map<Dim, Map<String, Boolean>> MARKS = Map.of(
		Dim.OVERWORLD, linked2(
			"bell", true, "farmland", true, "nether_portal", true, "netherrack", true, "end_portal_frame", true,
			"blue_terracotta", true, "tnt", true, "tripwire_hook", true, "sticky_piston", true,
			"prismarine", true, "prismarine_bricks", true, "dark_prismarine", true, "sea_lantern", true,
			"trial_spawner", true, "vault", true, "reinforced_deepslate", true,
			"wheat", false, "carrots", false, "potatoes", false, "beetroots", false, "obsidian", false, "crying_obsidian", false,
			"gold_block", false, "orange_terracotta", false, "mossy_cobblestone", false, "dispenser", false, "lever", false),
		Dim.NETHER, linked2(
			"nether_brick_fence", true, "nether_brick_stairs", true, "cracked_polished_blackstone_bricks", true, "gilded_blackstone", true,
			"nether_portal", true, "obsidian", true, "crying_obsidian", true,
			"nether_wart", false, "gold_block", false),
		Dim.END, linked2(
			"purpur_block", true, "purpur_pillar", true, "purpur_stairs", true, "end_rod", true,
			"dragon_wall_head", false, "dragon_head", false));

	private static Map<String, Boolean> linked2(Object... kv) {
		Map<String, Boolean> m = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Boolean) kv[i + 1]);
		return java.util.Collections.unmodifiableMap(m);
	}

	/** A fortress chunk: this many nether brick fences and stairs (a bridge's railings alone hold dozens). */
	static final int FORTRESS_MIN = 8;
	/** A bastion chunk: this many cracked polished blackstone bricks (a nether ruined portal holds at most about 30)... */
	static final int BASTION_MIN = 64;
	/** ...or this many with gilded blackstone beside them. */
	static final int BASTION_GILDED = 16;
	/** A monument chunk: this much prismarine of its three kinds. */
	static final int MONUMENT_MIN = 64;
	/** An End city chunk: this much purpur. */
	static final int END_CITY_MIN = 32;
	/** Fields: this much farmland, and as many crops on it. */
	static final int FIELDS_MIN = 8;
	/** A jungle temple chunk: this much mossy cobblestone beside its traps. */
	static final int TEMPLE_MOSSY = 16;

	private static int n(Map<String, Integer> c, String... ids) {
		int s = 0;
		for (String id : ids) s += c.getOrDefault(id, 0);
		return s;
	}

	/**
	 * The areas a chunk of this dimension shows, from the counts of the marked blocks in it and the mobs of its spawners.
	 * Each rule asks for blocks that hardly occur together elsewhere; where one block alone would mislead, a count or a
	 * second block.
	 */
	static Set<Kind> recognise(Dim dim, Map<String, Integer> c, Set<String> mobs) {
		Set<Kind> out = EnumSet.noneOf(Kind.class);
		switch (dim) {
			case NETHER -> {
				if (n(c, "nether_brick_fence", "nether_brick_stairs") >= FORTRESS_MIN || mobs.contains("blaze")) out.add(Kind.FORTRESS);
				int cracked = n(c, "cracked_polished_blackstone_bricks");
				// (the magma cube spawner is the bastion's treasure room's own)
				if (cracked >= BASTION_MIN || cracked >= BASTION_GILDED && n(c, "gilded_blackstone") >= 2 || mobs.contains("magma_cube"))
					out.add(Kind.BASTION);
				// no obsidian grows in the nether: a frame with no portal in it is ruined (or a player's, unlit)
				if (n(c, "obsidian", "crying_obsidian") >= 3 && n(c, "nether_portal") == 0) out.add(Kind.RUINED_PORTAL);
			}
			case OVERWORLD -> {
				if (n(c, "bell") >= 1) out.add(Kind.VILLAGE);
				if (n(c, "farmland") >= FIELDS_MIN && n(c, "wheat", "carrots", "potatoes", "beetroots") >= FIELDS_MIN) out.add(Kind.FIELDS);
				// netherrack grows nowhere in the overworld but round a ruined portal
				if (n(c, "netherrack") >= 4 && n(c, "obsidian", "crying_obsidian") >= 2 && n(c, "nether_portal") == 0) out.add(Kind.RUINED_PORTAL);
				// (end portal frames: a player cannot place one; the silverfish spawner is the portal room's)
				if (n(c, "end_portal_frame") >= 1 || mobs.contains("silverfish")) out.add(Kind.STRONGHOLD);
				// blue terracotta also in trail ruins, orange in badlands: the pyramid's TNT with them
				if (n(c, "blue_terracotta") >= 1 && n(c, "orange_terracotta") >= 4 && n(c, "tnt") >= 1) out.add(Kind.DESERT_PYRAMID);
				if (n(c, "mossy_cobblestone") >= TEMPLE_MOSSY && (n(c, "tripwire_hook") >= 2 && n(c, "dispenser") >= 1
					|| n(c, "sticky_piston") >= 2 && n(c, "lever") >= 2)) out.add(Kind.JUNGLE_TEMPLE);
				if (n(c, "prismarine", "prismarine_bricks", "dark_prismarine") >= MONUMENT_MIN) out.add(Kind.MONUMENT);
				if (n(c, "trial_spawner", "vault") >= 1) out.add(Kind.TRIAL_CHAMBER);
				if (n(c, "reinforced_deepslate") >= 1) out.add(Kind.ANCIENT_CITY);
			}
			case END -> {
				if (n(c, "purpur_block", "purpur_pillar", "purpur_stairs") >= END_CITY_MIN && n(c, "end_rod") >= 1) out.add(Kind.END_CITY);
			}
		}
		return out;
	}

	/** The blocks a kind's rule reads, for the height it was seen at: the section that holds most of them. */
	private static final Map<Kind, List<String>> HEIGHT_BY = Map.ofEntries(
		Map.entry(Kind.FORTRESS, List.of("nether_brick_fence", "nether_brick_stairs")),
		Map.entry(Kind.BASTION, List.of("cracked_polished_blackstone_bricks", "gilded_blackstone")),
		Map.entry(Kind.VILLAGE, List.of("bell")),
		Map.entry(Kind.FIELDS, List.of("farmland")),
		Map.entry(Kind.RUINED_PORTAL, List.of("obsidian", "crying_obsidian")),
		Map.entry(Kind.STRONGHOLD, List.of("end_portal_frame")),
		Map.entry(Kind.DESERT_PYRAMID, List.of("blue_terracotta")),
		Map.entry(Kind.JUNGLE_TEMPLE, List.of("tripwire_hook", "sticky_piston")),
		Map.entry(Kind.MONUMENT, List.of("prismarine", "prismarine_bricks", "dark_prismarine")),
		Map.entry(Kind.TRIAL_CHAMBER, List.of("trial_spawner", "vault")),
		Map.entry(Kind.ANCIENT_CITY, List.of("reinforced_deepslate")),
		Map.entry(Kind.END_CITY, List.of("purpur_block", "purpur_pillar", "purpur_stairs")));

	/** A spawner of a chunk: its block and the mob it spawns ("blaze"; empty where the client was not told). */
	record Spawner(int x, int y, int z, String mob) {}

	/**
	 * What one chunk showed: per section (its index of 16 blocks up, as {@code y >> 4}) the counts of the marked blocks it
	 * holds, its spawners, and the blocks of nether portal in it.
	 */
	record Signs(int cx, int cz, Map<Integer, Map<String, Integer>> sections, List<Spawner> spawners, List<int[]> portalBlocks) {
		Map<String, Integer> totals() {
			Map<String, Integer> t = new HashMap<>();
			for (Map<String, Integer> s : sections.values()) for (Map.Entry<String, Integer> e : s.entrySet()) t.merge(e.getKey(), e.getValue(), Integer::sum);
			return t;
		}
	}

	/**
	 * Where a portal is stepped into, per portal among these blocks (blocks that touch, also corner to corner, are one portal):
	 * the middle of its lowest row, {x, y, z}.
	 */
	static List<int[]> portalPlaces(List<int[]> blocks) {
		List<int[]> out = new ArrayList<>();
		int n = blocks.size();
		int[] group = new int[n];
		java.util.Arrays.fill(group, -1);
		int groups = 0;
		for (int i = 0; i < n; i++) {
			if (group[i] >= 0) continue;
			group[i] = groups;
			java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>();
			todo.add(i);
			while (!todo.isEmpty()) {
				int[] a = blocks.get(todo.poll());
				for (int j = 0; j < n; j++) {
					if (group[j] >= 0) continue;
					int[] b = blocks.get(j);
					if (Math.abs(a[0] - b[0]) <= 1 && Math.abs(a[1] - b[1]) <= 1 && Math.abs(a[2] - b[2]) <= 1) { group[j] = groups; todo.add(j); }
				}
			}
			groups++;
		}
		for (int g = 0; g < groups; g++) {
			int low = Integer.MAX_VALUE;
			for (int i = 0; i < n; i++) if (group[i] == g) low = Math.min(low, blocks.get(i)[1]);
			long sx = 0, sz = 0;
			int k = 0;
			for (int i = 0; i < n; i++) {
				if (group[i] != g || blocks.get(i)[1] != low) continue;
				sx += blocks.get(i)[0];
				sz += blocks.get(i)[2];
				k++;
			}
			out.add(new int[]{(int) Math.floorDiv(sx * 2 + k, 2L * k), low, (int) Math.floorDiv(sz * 2 + k, 2L * k)});
		}
		return out;
	}

	// ---------- the records ----------

	/** One structure. An area's chunks as keys ({@link #key}); a point's chunks are none. */
	static final class Structure {
		final Kind kind;
		int x, y, z;
		final List<Long> chunks = new ArrayList<>();
		final Set<String> has = new TreeSet<>();
		String mob = "";
		long seen;
		/** An area's bounds in chunks, for a quick test before its chunks. */
		int minCx = Integer.MAX_VALUE, minCz = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE, maxCz = Integer.MIN_VALUE;

		Structure(Kind kind) { this.kind = kind; }

		boolean addChunk(int cx, int cz) {
			long k = key(cx, cz);
			if (chunks.contains(k)) return false;
			chunks.add(k);
			minCx = Math.min(minCx, cx);
			minCz = Math.min(minCz, cz);
			maxCx = Math.max(maxCx, cx);
			maxCz = Math.max(maxCz, cz);
			return true;
		}

		/** One of its chunks lies within {@code gap} chunks of this one (either way along each axis). */
		boolean near(int cx, int cz, int gap) {
			if (cx < minCx - gap || cx > maxCx + gap || cz < minCz - gap || cz > maxCz + gap) return false;
			for (long k : chunks) if (Math.abs(kx(k) - cx) <= gap && Math.abs(kz(k) - cz) <= gap) return true;
			return false;
		}

		/** The middle of its chunks (an area) or its block (a point), in blocks. */
		double midX() {
			if (chunks.isEmpty()) return x + 0.5;
			double s = 0;
			for (long k : chunks) s += PlaceBook.middle(kx(k));
			return s / chunks.size();
		}

		double midZ() {
			if (chunks.isEmpty()) return z + 0.5;
			double s = 0;
			for (long k : chunks) s += PlaceBook.middle(kz(k));
			return s / chunks.size();
		}

		/** The structure's spot nearest (x, z): its block, or the middle of its nearest chunk, {x, z, distance}. */
		double[] nearestTo(double fx, double fz) {
			if (chunks.isEmpty()) return new double[]{x + 0.5, z + 0.5, Math.hypot(x + 0.5 - fx, z + 0.5 - fz)};
			double[] best = null;
			for (long k : chunks) {
				double mx = PlaceBook.middle(kx(k)), mz = PlaceBook.middle(kz(k)), d = Math.hypot(mx - fx, mz - fz);
				if (best == null || d < best[2]) best = new double[]{mx, mz, d};
			}
			return best;
		}

		/** The structure in words: "nether fortress", "blaze spawner". */
		String words() {
			if (kind == Kind.SPAWNER) return mob.isEmpty() ? "spawner" : PlaceBook.name(mob) + " spawner";
			return kind.words;
		}
	}

	static long key(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL); }

	static int kx(long key) { return (int) (key >> 32); }

	static int kz(long key) { return (int) key; }

	/** Two portal places this close (blocks, along each axis) are one portal: its halves in two chunks. */
	static final int PORTAL_SAME = 8;

	private final List<Structure> all = new ArrayList<>();
	/** The chunks read since the book was begun, per cell of 8 by 8 chunks one bit each: not kept on disk. */
	private final Map<Long, Long> read = new HashMap<>();
	/**
	 * When each chunk was last read (ms), for the reads again near the buddy (due): not kept on disk, and only the chunks near
	 * the buddy are kept (prune), so it stays small however far the buddy goes.
	 */
	private final Map<Long, Long> readAt = new HashMap<>();
	private boolean dirty;
	/** The file's time when this book was read from it or last written to it (PlaceBook.timeOf), 0 for no file. */
	long fileTime;
	private long changes;

	/** The chunk was read since the book was begun (in this game). */
	boolean wasRead(int cx, int cz) {
		Long bits = read.get(key(cx >> 3, cz >> 3));
		return bits != null && (bits >>> ((cz & 7) * 8 + (cx & 7)) & 1) != 0;
	}

	/**
	 * The chunk is to be read now: never read in this game, or ({@code near}: the buddy close by) last read {@code again} ms
	 * ago or longer. A chunk is read once a game otherwise, so a spawner dug free or a portal built beside the buddy after
	 * its chunk was read was never seen, and one mined or broken never left the book.
	 */
	boolean due(int cx, int cz, boolean near, long now, long again) {
		if (!wasRead(cx, cz)) return true;
		if (!near) return false;
		Long at = readAt.get(key(cx, cz));
		return at == null || now - at >= again;
	}

	/** Forgets when the chunks farther than r chunks from (cx, cz) were read, once there are more than a few circles' worth. */
	void prune(int cx, int cz, int r) {
		if (readAt.size() <= 16 * (r + 1) * (r + 1)) return;
		readAt.keySet().removeIf(k -> Math.abs(kx(k) - cx) > r || Math.abs(kz(k) - cz) > r);
	}

	/** How many chunks the book keeps a time of (prune). */
	int timed() { return readAt.size(); }

	private void markRead(int cx, int cz, long now) {
		read.merge(key(cx >> 3, cz >> 3), 1L << ((cz & 7) * 8 + (cx & 7)), (a, b) -> a | b);
		readAt.put(key(cx, cz), now);
	}

	/** Every record, in the order first seen. */
	List<Structure> all() { return java.util.Collections.unmodifiableList(all); }

	int size() { return all.size(); }

	/** Changed since the last save. */
	boolean dirty() { return dirty; }

	void saved() { dirty = false; }

	/** A count that goes up with every change: what was said of the book is stale once it moved. */
	long changes() { return changes; }

	private void changed() {
		dirty = true;
		changes++;
	}

	/**
	 * A chunk read: the areas it shows join the record of their kind it lies near (two records it joins become one) or begin
	 * one; its spawners and portals are kept as points; a point of this chunk not seen in it now is gone. True when the book
	 * changed.
	 */
	boolean see(Dim dim, Signs s, long now) {
		markRead(s.cx(), s.cz(), now);
		boolean changed = false;
		Map<String, Integer> totals = s.totals();
		Set<String> mobs = new TreeSet<>();
		for (Spawner sp : s.spawners()) if (!sp.mob().isEmpty()) mobs.add(sp.mob());
		for (Kind k : recognise(dim, totals, mobs)) {
			Set<String> flags = new TreeSet<>();
			for (String f : k.flags.keySet()) if (totals.getOrDefault(f, 0) > 0) flags.add(f);
			changed |= area(k, s.cx(), s.cz(), height(k, s), flags, now);
		}
		List<int[]> portals = portalPlaces(s.portalBlocks());
		// what is gone: a point of this chunk that is not among what it shows now
		for (java.util.Iterator<Structure> it = all.iterator(); it.hasNext(); ) {
			Structure p = it.next();
			if (!p.kind.point() || p.x >> 4 != s.cx() || p.z >> 4 != s.cz()) continue;
			boolean still = p.kind == Kind.SPAWNER
				? s.spawners().stream().anyMatch(sp -> sp.x() == p.x && sp.y() == p.y && sp.z() == p.z)
				: portals.stream().anyMatch(q -> samePortal(p, q));
			if (!still) { it.remove(); changed = true; }
		}
		for (Spawner sp : s.spawners()) changed |= spawner(sp, now);
		for (int[] q : portals) changed |= portal(q, now);
		if (changed) changed();
		return changed;
	}

	/** The height an area of this kind was seen at in the chunk: the middle of the section holding most of its blocks. */
	private static int height(Kind k, Signs s) {
		List<String> ids = HEIGHT_BY.getOrDefault(k, List.of());
		int best = -1, at = Integer.MIN_VALUE;
		for (Map.Entry<Integer, Map<String, Integer>> e : s.sections().entrySet()) {
			int n = 0;
			for (String id : ids) n += e.getValue().getOrDefault(id, 0);
			if (n > best || n == best && e.getKey() < at) { best = n; at = e.getKey(); }
		}
		if (best > 0) return at * 16 + 8;
		// (a fortress known by its blaze spawner alone)
		if (!s.spawners().isEmpty()) return s.spawners().get(0).y();
		return at == Integer.MIN_VALUE ? 64 : at * 16 + 8;
	}

	private boolean area(Kind k, int cx, int cz, int y, Set<String> flags, long now) {
		Structure into = null;
		boolean changed = false;
		for (java.util.Iterator<Structure> it = all.iterator(); it.hasNext(); ) {
			Structure r = it.next();
			if (r.kind != k || !r.near(cx, cz, k.gap)) continue;
			if (into == null) { into = r; continue; }
			// the chunk joins two records of one structure: one record
			for (long c : r.chunks) into.addChunk(kx(c), kz(c));
			into.has.addAll(r.has);
			into.seen = Math.max(into.seen, r.seen);
			it.remove();
			changed = true;
		}
		if (into == null) {
			into = new Structure(k);
			into.y = y;
			all.add(into);
			changed = true;
		}
		changed |= into.addChunk(cx, cz);
		changed |= into.has.addAll(flags);
		into.x = (int) Math.floor(into.midX());
		into.z = (int) Math.floor(into.midZ());
		if (changed) into.seen = now;
		return changed;
	}

	private boolean spawner(Spawner sp, long now) {
		for (Structure r : all) {
			if (r.kind != Kind.SPAWNER || r.x != sp.x() || r.y != sp.y() || r.z != sp.z()) continue;
			if (sp.mob().isEmpty() || sp.mob().equals(r.mob)) return false;
			r.mob = sp.mob();
			r.seen = now;
			return true;
		}
		Structure r = new Structure(Kind.SPAWNER);
		r.x = sp.x();
		r.y = sp.y();
		r.z = sp.z();
		r.mob = sp.mob();
		r.seen = now;
		all.add(r);
		return true;
	}

	private static boolean samePortal(Structure p, int[] q) {
		return Math.abs(p.x - q[0]) <= PORTAL_SAME && Math.abs(p.y - q[1]) <= PORTAL_SAME && Math.abs(p.z - q[2]) <= PORTAL_SAME;
	}

	private boolean portal(int[] q, long now) {
		for (Structure r : all) if (r.kind == Kind.PORTAL && samePortal(r, q)) return false;
		Structure r = new Structure(Kind.PORTAL);
		r.x = q[0];
		r.y = q[1];
		r.z = q[2];
		r.seen = now;
		all.add(r);
		return true;
	}

	// ---------- lookups ----------

	/** A known structure and its spot nearest where the lookup was made ({@code x}, {@code z}), and how far that is. */
	record Found(Structure s, double x, double z, double dist) {}

	/** The nearest record these accept, from (x, z); null for none. */
	Found nearest(Predicate<Structure> which, double x, double z) {
		Found best = null;
		for (Structure r : all) {
			if (!which.test(r)) continue;
			double[] at = r.nearestTo(x, z);
			if (best == null || at[2] < best.dist()) best = new Found(r, at[0], at[1], at[2]);
		}
		return best;
	}

	/** The nearest record of one of these kinds, from (x, z); null for none. */
	Found nearest(Set<Kind> kinds, double x, double z) {
		return nearest(r -> kinds.contains(r.kind), x, z);
	}

	/** A village's fields lie within this many chunks of one of its chunks (a village reaches about 80 blocks from its bell). */
	static final int VILLAGE_FIELDS = 7;

	/**
	 * What an order can fetch at this record, as items: its kind's, what its flags add, a spawner's by its mob, and for a
	 * village the crops of the fields round it.
	 */
	List<String> offers(Structure r) {
		List<String> out = new ArrayList<>();
		if (r.kind == Kind.SPAWNER) return new ArrayList<>(MOB_OFFERS.getOrDefault(r.mob, List.of()));
		out.addAll(r.kind.offers);
		Set<String> flags = new TreeSet<>(r.has);
		if (r.kind == Kind.VILLAGE) flags.addAll(fieldsNear(r));
		for (String f : flags) {
			String item = r.kind == Kind.VILLAGE ? Kind.FIELDS.flags.get(f) : r.kind.flags.get(f);
			if (item != null && !out.contains(item)) out.add(item);
		}
		return out;
	}

	/** The blocks and mobs found at this record, for the planner's steps: its kind's, its flags, a spawner's mob, a village's crops. */
	Set<String> sources(Structure r) {
		Set<String> out = new TreeSet<>(r.kind.sources);
		if (r.kind == Kind.SPAWNER && !r.mob.isEmpty()) out.add(r.mob);
		out.addAll(r.has);
		if (r.kind == Kind.VILLAGE) out.addAll(fieldsNear(r));
		return out;
	}

	/** The crops seen in fields near a village. */
	private Set<String> fieldsNear(Structure village) {
		Set<String> out = new TreeSet<>();
		for (Structure f : all) {
			if (f.kind != Kind.FIELDS) continue;
			for (long c : f.chunks) if (village.near(kx(c), kz(c), VILLAGE_FIELDS)) { out.addAll(f.has); break; }
		}
		return out;
	}

	/** What a spawner's mob drops that an order may want. */
	static final Map<String, List<String>> MOB_OFFERS = Map.of(
		"blaze", List.of("blaze_rod"),
		"zombie", List.of("rotten_flesh"),
		"husk", List.of("rotten_flesh"),
		"skeleton", List.of("bone", "arrow"),
		"stray", List.of("bone", "arrow"),
		"spider", List.of("string", "spider_eye"),
		"cave_spider", List.of("string", "spider_eye"),
		"magma_cube", List.of("magma_cream"));

	/**
	 * The record serves an order of this item: the item is among what it offers, or one step of the planner's way to it
	 * ({@code steps}: per block-breaking or mob-killing step, the blocks or mobs it may take) can be done only with what is
	 * found there (a step that may take any of several mobs, one of them found everywhere, needs no structure).
	 */
	boolean serves(Structure r, String item, List<List<String>> steps) {
		if (!r.kind.shown()) return false;
		if (offers(r).contains(PlaceBook.plain(item))) return true;
		Set<String> src = sources(r);
		for (List<String> step : steps) {
			if (step.isEmpty()) continue;
			boolean all = true;
			for (String id : step) all &= src.contains(PlaceBook.plain(id));
			if (all) return true;
		}
		return false;
	}

	// ---------- words ----------

	/** "a nether fortress", "an ocean monument", "an End city". */
	static String withArticle(String words) {
		return ("aeiou".indexOf(Character.toLowerCase(words.charAt(0))) >= 0 ? "an " : "a ") + words;
	}

	/** "Nether fortress". */
	static String upFirst(String words) {
		return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

	/**
	 * Where a structure is, as the panel and a note say it, by what the distance counts from ({@code from}): "base" (the
	 * order's or the buddy's base, in the overworld), "here" (where the buddy stands), "portal" (in the nether, the portal
	 * that the base's or the buddy's place leads to), or null for none (then where it is). {@code dim}: the structure's.
	 */
	static String where(Dim dim, double x, double z, double dist, String from) {
		String w = far(x, z, dist, from);
		return switch (dim) {
			case OVERWORLD -> w;
			case NETHER -> "in the nether" + (from != null ? ", " : " ") + w;
			case END -> "in the End" + (from != null ? ", " : " ") + w;
		};
	}

	/** "310 blocks from the portal", "640 blocks away", or with nothing to count from "at 120, -340". */
	private static String far(double x, double z, double dist, String from) {
		if (from == null) return "at " + (long) Math.floor(x) + ", " + (long) Math.floor(z);
		return PlaceBook.roundDist(dist) + " blocks " + switch (from) {
			case "base" -> "from the base";
			case "portal" -> "from the portal";
			default -> "away";
		};
	}

	/**
	 * The note for an order this record serves, what the buddy knows and no more: "Knows a nether fortress 310 blocks from
	 * the portal.", "Knows a blaze spawner in the nether at 130, -330.", "Knows a village 640 blocks from the base." The
	 * dimension is left out where the words or the portal already say it.
	 */
	static String note(Structure r, Dim dim, double x, double z, double dist, String from) {
		String words = r.words();
		boolean said = "portal".equals(from) || dim == Dim.OVERWORLD
			|| dim == Dim.NETHER && words.contains("nether") || dim == Dim.END && words.contains("End");
		return "Knows " + withArticle(words) + " " + (said ? far(x, z, dist, from) : where(dim, x, z, dist, from)) + ".";
	}

	// ---------- the file ----------

	/** The book as one line of JSON (the format above). */
	String toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("v", VERSION);
		JsonArray list = new JsonArray();
		for (Structure r : all) {
			JsonObject e = new JsonObject();
			e.addProperty("kind", r.kind.id);
			e.addProperty("x", r.x);
			e.addProperty("y", r.y);
			e.addProperty("z", r.z);
			if (!r.chunks.isEmpty()) {
				JsonArray c = new JsonArray();
				for (long k : r.chunks) { c.add(kx(k)); c.add(kz(k)); }
				e.add("chunks", c);
			}
			if (!r.has.isEmpty()) {
				JsonArray h = new JsonArray();
				for (String f : r.has) h.add(new JsonPrimitive(f));
				e.add("has", h);
			}
			if (!r.mob.isEmpty()) e.addProperty("mob", r.mob);
			if (r.seen > 0) e.addProperty("t", r.seen);
			list.add(e);
		}
		o.add("structures", list);
		return o.toString();
	}

	/** A book read from its JSON; what does not fit the format is left out. Throws on what is no JSON object at all. */
	static StructureBook fromJson(String json) {
		StructureBook b = new StructureBook();
		JsonObject o = JsonParser.parseString(json).getAsJsonObject();
		if (!(o.get("structures") instanceof JsonArray list)) return b;
		for (JsonElement el : list) {
			try {
				if (!(el instanceof JsonObject e) || !e.has("kind") || !e.has("x") || !e.has("z")) continue;
				Kind k = Kind.of(e.get("kind").getAsString());
				if (k == null) continue;
				Structure r = new Structure(k);
				r.x = e.get("x").getAsInt();
				r.y = e.has("y") ? e.get("y").getAsInt() : 64;
				r.z = e.get("z").getAsInt();
				if (!k.point()) {
					if (e.get("chunks") instanceof JsonArray c && c.size() >= 2) {
						for (int i = 0; i + 1 < c.size(); i += 2) r.addChunk(c.get(i).getAsInt(), c.get(i + 1).getAsInt());
					} else r.addChunk(r.x >> 4, r.z >> 4);
				}
				if (e.get("has") instanceof JsonArray h) for (JsonElement f : h) if (f.isJsonPrimitive()) r.has.add(f.getAsString());
				if (e.has("mob")) r.mob = e.get("mob").getAsString();
				if (e.has("t")) r.seen = e.get("t").getAsLong();
				b.all.add(r);
			} catch (RuntimeException ex) {
				// a record that is no record of this format
			}
		}
		return b;
	}

	/** The book in this file; an empty one where there is no file. Throws on a file that cannot be read or is no JSON. */
	static StructureBook read(Path f) throws IOException {
		return Files.exists(f) ? fromJson(Files.readString(f)) : new StructureBook();
	}

	/** The book into this file, through a {@code .part} file beside it and a rename, so a reader never sees half of it. */
	void write(Path f) throws IOException {
		Files.createDirectories(f.getParent());
		Path part = f.resolveSibling(f.getFileName() + ".part");
		Files.writeString(part, toJson());
		Files.move(part, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	/** The kinds of these records, for a quick test. */
	static Set<Kind> kinds(Collection<Structure> rs) {
		Set<Kind> out = EnumSet.noneOf(Kind.class);
		for (Structure r : rs) out.add(r.kind);
		return out;
	}
}
