package net.milenco.buddy.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The places the buddy has seen, for an order of something that grows in some biomes only. Whenever the game runs
 * (following, flying, on an order, standing), beside MapMemory and as cheaply, one loaded chunk a tick, the nearest not yet
 * known first: its surface biome, where a player sees it (the biome at the top of every fourth column, as the autopilot's
 * BiomeLine.sample reads it; below lie the cave biomes), the biome most of its sixteen columns show. Kept per server
 * ({@link Profiles#key()}, as a folder name) and dimension in the exchange folder, {@code places/<server>/<dimension>.json}
 * (PlaceBook says the format), written at most once a minute and only when it changed. A dimension with a roof (the nether)
 * has no surface and is not kept.
 * <p>
 * (the autopilot's places_known, on) An order with no place given, for a block that grows in some biomes only, gets the
 * nearest known place of such a biome through the order's one seam for a place (Alto.givePlace), when it lies within
 * PlaceBook.reach of where the order begins. (places_keep, off) The memory is one of the run memories: with fresh_run on
 * (the practice rig) it is forgotten at a run's first order, its files too, unless places_keep is on (then read from them again).
 * <p>
 * The panel's list is {@code places.json} in the exchange folder (summary): each biome known that an order can use, how far
 * from the base, and what it offers; and the structures seen (Structures).
 */
final class Places {
	private Places() {}

	static final String OVERWORLD = "minecraft:overworld";
	/** The chunks looked at round the buddy (a server's view distance is 10 by default; the rig's is 8). */
	private static final int RADIUS = 12;
	/** The files at most this often (ms); after a whole round with nothing new, the look rests this long or until the buddy moves. */
	private static final long SAVE_EVERY = 60_000, REST = 5_000;
	private static final int[][] SPIRAL = spiral();

	/** The books read or begun, by server folder and dimension ("server|minecraft:overworld"). */
	private static final Map<String, PlaceBook> BOOKS = new HashMap<>();
	/** Per item, the biomes its order needs (the planner's, from an empty bag): the same for every order. */
	private static final Map<String, Set<String>> WANTED = new HashMap<>();
	private static Map<String, Set<String>> table;
	private static int next, lastCx = Integer.MIN_VALUE, lastCz;
	private static boolean foundThisRound;
	private static long restUntil, nextSave;
	private static String lastServer = "", lastDim = "", summaryKey = "";

	private static int[][] spiral() {
		List<int[]> out = new ArrayList<>();
		for (int dx = -RADIUS; dx <= RADIUS; dx++) for (int dz = -RADIUS; dz <= RADIUS; dz++) if (dx * dx + dz * dz <= RADIUS * RADIUS) out.add(new int[]{dx, dz});
		out.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));
		return out.toArray(new int[0][]);
	}

	// ---------- the switches (the autopilot's tuning.properties) ----------

	/** (places_known, on) Orders use the places known. Off without the autopilot. */
	static boolean used() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("places_known", 1) > 0;
	}

	/** (places_keep, off) A fresh run keeps the places known. */
	static boolean keep() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("places_keep", 0) > 0;
	}

	/** The autopilot's table of biome-bound blocks (BiomeWant), null without the autopilot. */
	private static Map<String, Set<String>> table() {
		if (table == null && Alto.present()) table = adris.altoclef.util.helpers.BiomeWant.biomesByBlock();
		return table;
	}

	// ---------- the recorder ----------

	/** Once a client tick. */
	static synchronized void tick(Minecraft mc) {
		long now = System.currentTimeMillis();
		if (now >= nextSave) { nextSave = now + SAVE_EVERY; save(); }
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return;
		Level level = p.level();
		if (level.dimensionType().hasCeiling()) return;
		String server = MapMemory.folder(Profiles.key()), dim = Work.dimOf(level);
		int pcx = p.getBlockX() >> 4, pcz = p.getBlockZ() >> 4;
		if (!server.equals(lastServer) || !dim.equals(lastDim) || pcx != lastCx || pcz != lastCz) {
			lastServer = server;
			lastDim = dim;
			lastCx = pcx;
			lastCz = pcz;
			next = 0;
			restUntil = 0;
			foundThisRound = false;
		}
		if (now < restUntil) return;
		PlaceBook book = book(server, dim);
		// at most a quarter of the circle looked at a tick, and one chunk read
		for (int k = 0; k < SPIRAL.length / 4; k++) {
			int[] o = SPIRAL[next];
			next = (next + 1) % SPIRAL.length;
			int cx = pcx + o[0], cz = pcz + o[1];
			boolean read = false;
			// not level.hasChunk: the client's says yes for every chunk (an empty one reads as plains)
			if (!book.known(cx, cz) && level.getChunkSource().hasChunk(cx, cz)) {
				String b = chunkBiome(level, cx, cz);
				read = b != null && book.put(cx, cz, b);
				foundThisRound |= read;
			}
			if (next == 0) {
				if (!foundThisRound) { restUntil = now + REST; return; }
				foundThisRound = false;
			}
			if (read) return;
		}
	}

	/** The biome most of the chunk's columns show at their top, null where none was read. */
	private static String chunkBiome(Level level, int cx, int cz) {
		String[] cols = new String[16];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int n = 0;
		for (int dx = 1; dx < 16; dx += 4) {
			for (int dz = 1; dz < 16; dz += 4) {
				int x = (cx << 4) + dx, z = (cz << 4) + dz;
				at.set(x, Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), level.getMinY()), z);
				cols[n++] = level.getBiome(at).unwrapKey().map(key -> key.identifier().toString()).orElse(null);
			}
		}
		return PlaceBook.chunkBiome(cols);
	}

	private static PlaceBook book(String server, String dim) {
		return BOOKS.computeIfAbsent(server + "|" + dim, k -> {
			Path f = file(server, dim);
			try {
				PlaceBook b = PlaceBook.read(f);
				b.fileTime = PlaceBook.timeOf(f);
				return b;
			} catch (Exception e) {
				// a file that is no book is kept aside (.bad), not written over with an empty one at the next save
				try {
					Files.move(f, f.resolveSibling(f.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException | RuntimeException ignored) { }
				Exchange.emit("error", "msg", "places: " + f.getFileName() + " not read, kept as .bad: " + e.getMessage());
				return new PlaceBook();
			}
		});
	}

	private static Path file(String server, String dim) {
		return Paths.get(AfkConfig.get().exchangeDir, "places", server, MapMemory.dimFolder(dim) + ".json");
	}

	/** The books that changed to disk, and the panel's list when it changed. */
	private static void save() {
		for (var it = BOOKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<String, PlaceBook> e = it.next();
			PlaceBook b = e.getValue();
			if (!b.dirty()) continue;
			String[] k = e.getKey().split("\\|", 2);
			try {
				Path f = file(k[0], k[1]);
				// the file put in its place by someone else since (the rig, the next run's base): that one stays and is read anew
				if (PlaceBook.timeOf(f) != b.fileTime) { it.remove(); continue; }
				b.write(f);
				b.fileTime = PlaceBook.timeOf(f);
				b.saved();
			} catch (Exception ex) {
				Exchange.emit("error", "msg", "places: " + ex.getMessage());
			}
		}
		writeSummary();
	}

	// ---------- the run memory ----------

	/** Chunks known in the books read (RunMemories). */
	static synchronized long remembered() {
		long n = 0;
		for (PlaceBook b : BOOKS.values()) n += b.chunks();
		return n;
	}

	/**
	 * (fresh_run) Forgotten at a run's first order, with this server's files (RunMemories). With places_keep on the files stay
	 * and are read again: the rig puts the ones of the base the run starts from in their place, and the books in memory, still
	 * those of the run before at another base, were used and written over them.
	 */
	static synchronized void forgetRun() {
		forgetBooks();
		if (keep()) return;
		Path dir = Paths.get(AfkConfig.get().exchangeDir, "places", MapMemory.folder(Profiles.key()));
		if (!Files.isDirectory(dir)) return;
		try (var files = Files.list(dir)) {
			for (Path f : files.toList()) if (f.getFileName().toString().endsWith(".json")) Files.deleteIfExists(f);
		} catch (IOException e) {
			Exchange.emit("error", "msg", "places: not forgotten: " + e.getMessage());
		}
	}

	/** The books in memory dropped: the next look reads the files. */
	static synchronized void forgetBooks() {
		BOOKS.clear();
		next = 0;
		restUntil = 0;
		foundThisRound = false;
		summaryKey = "";
	}

	// ---------- lookups ----------

	/** The nearest known place in this dimension ("overworld" or "minecraft:overworld") of any of these biomes, from (x, z). */
	static synchronized PlaceBook.Found nearest(String dim, Set<String> biomes, double x, double z) {
		String d = dim.contains(":") ? dim : "minecraft:" + dim;
		return book(MapMemory.folder(Profiles.key()), d).nearest(biomes, x, z);
	}

	/** What an order can fetch in this biome (the autopilot's BiomeWant), empty without the autopilot. */
	static synchronized List<String> offers(String biome) {
		Map<String, Set<String>> t = table();
		return t == null ? List.of() : PlaceBook.offers(biome, t);
	}

	/**
	 * The biomes an order of this item needs one of: PlaceBook.wanted on the planner's steps from an empty bag, else by the
	 * item's name (PlaceBook.wantedByName: cocoa beans have no way of the planner's). Empty for none.
	 */
	static synchronized Set<String> wanted(String item) {
		Map<String, Set<String>> t = table();
		if (t == null || item == null || !VanillaData.present()) return Set.of();
		return WANTED.computeIfAbsent(VanillaData.plain(item), it -> {
			try {
				ObtainPlan.Plan plan = ObtainPlan.plan(it, 1, new ObtainPlan.Have() { public int inv(String x) { return 0; } });
				List<List<String>> mines = new ArrayList<>();
				for (ObtainPlan.Step s : plan.steps()) if (s.act() == ObtainPlan.Act.MINE) mines.add(s.sources());
				Set<String> w = PlaceBook.wanted(mines, t);
				return w.isEmpty() ? PlaceBook.wantedByName(it, t) : w;
			} catch (RuntimeException e) {
				return PlaceBook.wantedByName(it, t);
			}
		});
	}

	/** Where an order's distances count from: its base's bed {x, z, 1}, else where the buddy stands in the overworld {x, z, 0}. */
	private static double[] fromOrder(BlockPos base) {
		if (base != null) return new double[]{base.getX() + 0.5, base.getZ() + 0.5, 1};
		LocalPlayer p = AfkHelperClient.mc().player;
		return p != null && Work.dimOf(p.level()).equals(OVERWORLD) ? new double[]{p.getX(), p.getZ(), 0} : null;
	}

	/** The panel's: the buddy's own base (the player followed, else the base kept), else where the buddy stands in the overworld. */
	private static double[] fromPanel() {
		String boss = Follow.boss();
		BlockPos bed = boss == null ? null : Tap.base(boss, OVERWORLD);
		return fromOrder(bed);
	}

	// ---------- the order ----------

	/**
	 * (places_known) An order with no place given (Obtain.command): the nearest known place of a biome its item needs, given
	 * through the order's seam (Alto.givePlace) and said in an {@code obtain} event (action {@code place}, {@code from}
	 * memory), when it lies within PlaceBook.reach of the order's base (else of where the buddy stands). Farther, nothing is
	 * given (action {@code place unused}, why too far). Nothing either with places_known off, without the autopilot, for an
	 * item that needs no biome, or on a fresh run that forgets the places at this order's start. True when a place was given.
	 */
	static synchronized boolean giveKnown(String item, BlockPos base) {
		if (!used() || (Alto.freshNewRun() && !keep())) return false;
		// a fresh run that keeps the places is asked here before its memories are forgotten (forgetRun): the books in memory are
		// the run before's, the files this base's
		if (Alto.freshNewRun()) {
			forgetBooks();
			Structures.forgetBooks();
		}
		Set<String> want = wanted(item);
		if (want.isEmpty()) return false;
		double[] from = fromOrder(base);
		if (from == null) return false;
		PlaceBook.Found f = book(MapMemory.folder(Profiles.key()), OVERWORLD).nearest(want, from[0], from[1]);
		if (f == null) return false;
		double reach = PlaceBook.reach();
		if (f.dist() > reach) {
			Exchange.emit("obtain", "action", "place unused", "why", "too far", "from", "memory", "biome", f.biome(),
				"dist", Math.round(f.dist()), "reach", Math.round(reach));
			return false;
		}
		Alto.givePlace("overworld", f.x(), f.z());
		Exchange.emit("obtain", "action", "place", "dim", "overworld", "x", Math.round(f.x()), "z", Math.round(f.z()), "from", "memory",
			"biome", f.biome(), "dist", Math.round(f.dist()), "inside", f.inside(), "from_base", from[2] > 0);
		return true;
	}

	/**
	 * The note for an order with no place given, for the asking side to show before the yes (ObtainAsk.notes): "Heads
	 * straight for a known jungle, 2100 blocks from the base.", no place known yet, or the nearest too far. {@code base}: the
	 * order's base (distances from its bed; null: from where the buddy stands). Null when the item needs no biome, with
	 * places_known off, or without the autopilot.
	 */
	static synchronized String note(String item, BlockPos base) {
		if (!used()) return null;
		Set<String> want = wanted(item);
		if (want.isEmpty()) return null;
		PlaceBook book = book(MapMemory.folder(Profiles.key()), OVERWORLD);
		double[] from = fromOrder(base);
		// away from the overworld with no base: only whether one is known at all
		if (from == null) return book.nearest(want, 0, 0) == null ? PlaceBook.note(want, null, 0, false) : null;
		return PlaceBook.note(want, book.nearest(want, from[0], from[1]), PlaceBook.reach(), from[2] > 0);
	}

	// ---------- the panel ----------

	/**
	 * The panel's list: {@code {"t", "from": "base"|"here"|"", "used", "reach", "places": [{"biome", "name", "x", "z",
	 * "dist", "far", "offers": [item ids]}], "structures": [...], "structures_more"}}, a place per overworld biome known that an
	 * order can use, the nearest first ({@code dist} and {@code far} only with a {@code from}; none without the autopilot),
	 * and the structures seen (Structures.summary).
	 */
	static synchronized Map<String, Object> summary() {
		Map<String, Object> out = new LinkedHashMap<>();
		double[] from = fromPanel();
		double reach = PlaceBook.reach();
		out.put("t", System.currentTimeMillis());
		out.put("from", from == null ? "" : from[2] > 0 ? "base" : "here");
		out.put("used", used());
		out.put("reach", Math.round(reach));
		List<Map<String, Object>> list = new ArrayList<>();
		Map<String, Set<String>> t = table();
		if (t != null) {
			PlaceBook book = book(MapMemory.folder(Profiles.key()), OVERWORLD);
			double x = from == null ? 0 : from[0], z = from == null ? 0 : from[1];
			for (Map.Entry<String, PlaceBook.Found> each : book.nearestEach(x, z).entrySet()) {
				String biome = each.getKey();
				List<String> offers = PlaceBook.offers(biome, t);
				PlaceBook.Found f = offers.isEmpty() ? null : each.getValue();
				if (f == null) continue;
				Map<String, Object> e = new LinkedHashMap<>();
				e.put("biome", biome);
				e.put("name", PlaceBook.name(biome));
				e.put("x", Math.round(f.x()));
				e.put("z", Math.round(f.z()));
				if (from != null) {
					e.put("dist", PlaceBook.roundDist(f.dist()));
					e.put("far", f.dist() > reach);
				}
				e.put("offers", offers);
				e.put("d", f.dist());
				list.add(e);
			}
			if (from != null) list.sort(Comparator.comparingDouble(e -> (double) e.get("d")));
			for (Map<String, Object> e : list) e.remove("d");
		}
		out.put("places", list);
		// the structures seen, with or without the autopilot
		Structures.summary(from, out);
		return out;
	}

	/** places.json for the panel, when what it would say changed (the memory, the structures, the base, the buddy moved, the switch). */
	private static void writeSummary() {
		double[] from = fromPanel();
		String key = MapMemory.folder(Profiles.key()) + "|" + book(MapMemory.folder(Profiles.key()), OVERWORLD).chunks() + "|" + used() + "|"
			+ (from == null ? "" : Math.round(from[0] / 32) + "," + Math.round(from[1] / 32) + "," + from[2]) + "|" + Structures.summaryKey();
		if (key.equals(summaryKey)) return;
		try {
			Path f = Paths.get(AfkConfig.get().exchangeDir, "places.json"), part = f.resolveSibling("places.json.part");
			Files.writeString(part, new com.google.gson.Gson().toJson(summary()));
			Files.move(part, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			summaryKey = key;
		} catch (Exception e) {
			Exchange.emit("error", "msg", "places.json: " + e.getMessage());
		}
	}
}
