package net.milenco.buddy.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import net.milenco.buddy.client.StructureBook.Dim;
import net.milenco.buddy.client.StructureBook.Kind;

/**
 * The structures the buddy has seen (StructureBook says which, and by what), in every dimension the nether included.
 * Whenever the game runs, beside Places and as cheaply: one loaded chunk a tick, the nearest not yet read in this game
 * first, and the chunks near the buddy again every two minutes (AGAIN_RADIUS), so a structure built, dug free or broken
 * there is seen. A chunk is read by its sections' palettes (does the section hold a marked block at all); only a chunk whose
 * palettes hold one of the rarer marks has those sections counted, and only a section that holds nether portal is looked
 * through block by block for where the portal is. Its spawners come from its block entities, with the mob each spawns.
 * Kept per server ({@link Profiles#key()}, as a folder name) and dimension in the folder of the places,
 * {@code places/<server>/<dimension>.structures.json}, written at most once a minute and only when it changed; a file that
 * is no book is kept aside as {@code .bad}.
 * <p>
 * It only remembers: no order goes to a structure yet. An order that is asked gets a note of the nearest one that serves it
 * (ObtainAsk.notes), and the panel lists them with the places (Places.summary). The memory is forgotten with the places
 * (RunMemories, "places": with fresh_run at a run's first order, its files too, unless places_keep is on), and not counted
 * in that memory's size, so the measure of the places reads as before.
 */
final class Structures {
	private Structures() {}

	/** The chunks looked at round the buddy (as Places). */
	private static final int RADIUS = 12;
	/** The files at most this often (ms); after a whole round with nothing to read, the look rests this long or until the buddy moves. */
	private static final long SAVE_EVERY = 60_000, REST = 5_000;
	/**
	 * The chunks this near the buddy (in chunks) are read again, each at most every AGAIN ms: what a player builds or digs
	 * free beside the buddy (a portal, a spawner) comes in, and what is broken or mined goes. About 50 chunks every two
	 * minutes, one a tick as the first reads: a read in about one tick of 50.
	 */
	static final int AGAIN_RADIUS = 4;
	static final long AGAIN = 2 * 60_000;
	/** How far a portal in the nether may lie from where the base's place leads (blocks), to be the base's portal. */
	static final double PORTAL_NEAR = 128;
	/** Of each kind and dimension the panel lists this many, the nearest first. */
	static final int LIST_EACH = 3;
	private static final int[][] SPIRAL = spiral();

	/** The books read or begun, by server folder and dimension ("server|minecraft:the_nether"). */
	private static final Map<String, StructureBook> BOOKS = new HashMap<>();
	/** Per item, the planner's steps that break blocks or kill mobs (their sources): the same for every order. */
	private static final Map<String, List<List<String>>> STEPS = new HashMap<>();
	private static Map<Dim, Marks> marks;
	private static int next, lastCx = Integer.MIN_VALUE, lastCz;
	private static boolean readThisRound;
	private static long restUntil, nextSave;
	private static String lastServer = "", lastDim = "";

	/** The marked blocks of a dimension, by the game's block: their ids, and which of their bits are gates. */
	private record Marks(Map<Block, Integer> index, String[] ids, long gates, long all) {}

	private static int[][] spiral() {
		List<int[]> out = new ArrayList<>();
		for (int dx = -RADIUS; dx <= RADIUS; dx++) for (int dz = -RADIUS; dz <= RADIUS; dz++) if (dx * dx + dz * dz <= RADIUS * RADIUS) out.add(new int[]{dx, dz});
		out.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));
		return out.toArray(new int[0][]);
	}

	private static Marks marks(Dim d) {
		if (marks == null) {
			Map<Dim, Marks> m = new EnumMap<>(Dim.class);
			for (Map.Entry<Dim, Map<String, Boolean>> e : StructureBook.MARKS.entrySet()) {
				Map<Block, Integer> index = new IdentityHashMap<>();
				List<String> ids = new ArrayList<>();
				long gates = 0;
				for (Map.Entry<String, Boolean> b : e.getValue().entrySet()) {
					var block = BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace(b.getKey()));
					if (block.isEmpty() || ids.size() >= 64) continue;
					index.put(block.get(), ids.size());
					if (b.getValue()) gates |= 1L << ids.size();
					ids.add(b.getKey());
				}
				m.put(e.getKey(), new Marks(index, ids.toArray(new String[0]), gates, ids.size() == 64 ? -1L : (1L << ids.size()) - 1));
			}
			marks = m;
		}
		return marks.get(d);
	}

	// ---------- the recorder ----------

	/** Once a client tick. */
	static synchronized void tick(Minecraft mc) {
		long now = System.currentTimeMillis();
		if (now >= nextSave) { nextSave = now + SAVE_EVERY; save(); }
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (p == null || level == null) return;
		String server = MapMemory.folder(Profiles.key()), dim = Work.dimOf(level);
		int pcx = p.getBlockX() >> 4, pcz = p.getBlockZ() >> 4;
		if (!server.equals(lastServer) || !dim.equals(lastDim) || pcx != lastCx || pcz != lastCz) {
			lastServer = server;
			lastDim = dim;
			lastCx = pcx;
			lastCz = pcz;
			next = 0;
			restUntil = 0;
			readThisRound = false;
			book(server, dim).prune(pcx, pcz, AGAIN_RADIUS);
		}
		if (now < restUntil) return;
		StructureBook book = book(server, dim);
		Dim d = StructureBook.dimOf(dim);
		// at most a quarter of the circle looked at a tick, and one chunk read
		for (int k = 0; k < SPIRAL.length / 4; k++) {
			int[] o = SPIRAL[next];
			next = (next + 1) % SPIRAL.length;
			int cx = pcx + o[0], cz = pcz + o[1];
			boolean read = false;
			// not level.hasChunk: the client's says yes for every chunk
			boolean near = o[0] * o[0] + o[1] * o[1] <= AGAIN_RADIUS * AGAIN_RADIUS;
			if (book.due(cx, cz, near, now, AGAIN) && level.getChunkSource().hasChunk(cx, cz)) {
				StructureBook.Signs s = signs(level, d, cx, cz);
				if (s != null) {
					book.see(d, s, now);
					read = true;
				}
				readThisRound |= read;
			}
			if (next == 0) {
				if (!readThisRound) { restUntil = now + REST; return; }
				readThisRound = false;
			}
			if (read) return;
		}
	}

	/**
	 * What the chunk shows, null when it could not be read now (a packet changing it meanwhile: it is read again later). Each
	 * section's palette is asked which marks it holds (the global palette, of a section with very many kinds of block, names
	 * none: then any may be there); with a gate among them anywhere in the chunk, the sections holding marks are counted.
	 */
	private static StructureBook.Signs signs(ClientLevel level, Dim d, int cx, int cz) {
		Marks m = marks(d);
		try {
			LevelChunk ch = level.getChunk(cx, cz);
			LevelChunkSection[] secs = ch.getSections();
			Map<Integer, Map<String, Integer>> sections = new HashMap<>();
			List<int[]> portal = new ArrayList<>();
			if (m != null) {
				long[] masks = new long[secs.length];
				long any = 0;
				for (int i = 0; i < secs.length; i++) {
					LevelChunkSection sec = secs[i];
					if (sec == null || sec.hasOnlyAir()) continue;
					long[] bits = {0};
					boolean unlisted = sec.maybeHas(st -> {
						Integer j = m.index().get(st.getBlock());
						if (j != null) bits[0] |= 1L << j;
						return false;
					});
					masks[i] = unlisted ? m.all() : bits[0];
					any |= masks[i];
				}
				if ((any & m.gates()) != 0) {
					for (int i = 0; i < secs.length; i++) {
						if (masks[i] == 0) continue;
						Map<String, Integer> c = new HashMap<>();
						secs[i].getStates().count((st, n) -> {
							Integer j = m.index().get(st.getBlock());
							if (j != null && n > 0) c.merge(m.ids()[j], n, Integer::sum);
						});
						if (c.isEmpty()) continue;
						int sy = ch.getSectionYFromSectionIndex(i);
						sections.put(sy, c);
						if (c.containsKey("nether_portal")) portalBlocks(secs[i], cx, sy, cz, portal);
					}
				}
			}
			List<StructureBook.Spawner> spawners = new ArrayList<>();
			for (BlockEntity be : ch.getBlockEntities().values()) {
				if (!(be instanceof SpawnerBlockEntity sp)) continue;
				BlockPos at = be.getBlockPos();
				spawners.add(new StructureBook.Spawner(at.getX(), at.getY(), at.getZ(), mob(level, sp)));
			}
			return new StructureBook.Signs(cx, cz, sections, spawners, portal);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static void portalBlocks(LevelChunkSection sec, int cx, int sy, int cz, List<int[]> out) {
		for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
			if (sec.getBlockState(x, y, z).is(Blocks.NETHER_PORTAL)) out.add(new int[]{(cx << 4) + x, (sy << 4) + y, (cz << 4) + z});
	}

	/** The mob a spawner spawns, as the server sent it with the chunk ("blaze"); empty where it is not known. */
	private static String mob(ClientLevel level, SpawnerBlockEntity sp) {
		try {
			String id = sp.saveCustomOnly(level.registryAccess()).getCompoundOrEmpty("SpawnData").getCompoundOrEmpty("entity").getStringOr("id", "");
			return PlaceBook.plain(id);
		} catch (RuntimeException e) {
			return "";
		}
	}

	private static StructureBook book(String server, String dim) {
		return BOOKS.computeIfAbsent(server + "|" + dim, k -> {
			Path f = file(server, dim);
			try {
				StructureBook b = StructureBook.read(f);
				b.fileTime = PlaceBook.timeOf(f);
				return b;
			} catch (Exception e) {
				// a file that is no book is kept aside (.bad), not written over with an empty one at the next save
				try {
					Files.move(f, f.resolveSibling(f.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException | RuntimeException ignored) { }
				Exchange.emit("error", "msg", "structures: " + f.getFileName() + " not read, kept as .bad: " + e.getMessage());
				return new StructureBook();
			}
		});
	}

	private static Path file(String server, String dim) {
		return Paths.get(AfkConfig.get().exchangeDir, "places", server, MapMemory.dimFolder(dim) + ".structures.json");
	}

	/** The books that changed, to disk. */
	private static void save() {
		for (var it = BOOKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<String, StructureBook> e = it.next();
			StructureBook b = e.getValue();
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
				Exchange.emit("error", "msg", "structures: " + ex.getMessage());
			}
		}
	}

	// ---------- the run memory ----------

	/** Structures known in the books read. */
	static synchronized long remembered() {
		long n = 0;
		for (StructureBook b : BOOKS.values()) n += b.size();
		return n;
	}

	/**
	 * (fresh_run) Forgotten with the places, at a run's first order, with this server's files; with places_keep on the files
	 * stay and are read again (Places.forgetRun).
	 */
	static synchronized void forgetRun() {
		forgetBooks();
		if (Places.keep()) return;
		Path dir = Paths.get(AfkConfig.get().exchangeDir, "places", MapMemory.folder(Profiles.key()));
		if (!Files.isDirectory(dir)) return;
		try (var files = Files.list(dir)) {
			for (Path f : files.toList()) if (f.getFileName().toString().endsWith(".structures.json")) Files.deleteIfExists(f);
		} catch (IOException e) {
			Exchange.emit("error", "msg", "structures: not forgotten: " + e.getMessage());
		}
	}

	/** The books in memory dropped: the next look reads the files. */
	static synchronized void forgetBooks() {
		BOOKS.clear();
		next = 0;
		restUntil = 0;
		readThisRound = false;
	}

	/**
	 * What the panel's list depends on besides the base: a count that moves with every change of this server's books, and
	 * away from the overworld where the buddy stands (to 32 blocks), which distances there count from when no portal does.
	 */
	static synchronized String summaryKey() {
		String server = MapMemory.folder(Profiles.key()) + "|";
		long n = 0;
		for (Map.Entry<String, StructureBook> e : BOOKS.entrySet()) if (e.getKey().startsWith(server)) n += e.getValue().changes() + 1;
		LocalPlayer p = AfkHelperClient.mc().player;
		if (p == null || StructureBook.dimOf(Work.dimOf(p.level())) == Dim.OVERWORLD) return String.valueOf(n);
		return n + "," + Work.dimOf(p.level()) + "," + Math.round(p.getX() / 32) + "," + Math.round(p.getZ() / 32);
	}

	// ---------- lookups ----------

	/** This server's books, the three dimensions of a world read from disk where not read yet: dimension id to book. */
	private static Map<String, StructureBook> books() {
		String server = MapMemory.folder(Profiles.key());
		for (String d : List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end")) book(server, d);
		Map<String, StructureBook> out = new LinkedHashMap<>();
		for (Map.Entry<String, StructureBook> e : BOOKS.entrySet()) {
			String[] k = e.getKey().split("\\|", 2);
			if (k[0].equals(server)) out.put(k[1], e.getValue());
		}
		return out;
	}

	/** The nearest known record of one of these kinds in this dimension ("the_nether" or "minecraft:the_nether"), from (x, z); null for none. */
	static synchronized StructureBook.Found nearest(String dim, java.util.Set<Kind> kinds, double x, double z) {
		String d = dim.contains(":") ? dim : "minecraft:" + dim;
		return book(MapMemory.folder(Profiles.key()), d).nearest(kinds, x, z);
	}

	/**
	 * The nearest known structure in this dimension ("the_nether" or "minecraft:the_nether") that serves an order of this
	 * item (StructureBook.serves: it offers the item, or a step of the planner's way to it can be done only there), from
	 * (x, z); null for none. The seam for an order that heads for one (not built: no order does yet).
	 */
	static synchronized StructureBook.Found serving(String item, String dim, double x, double z) {
		if (item == null || !VanillaData.present()) return null;
		String d = dim.contains(":") ? dim : "minecraft:" + dim;
		return serving(book(MapMemory.folder(Profiles.key()), d), VanillaData.plain(item), x, z);
	}

	private static StructureBook.Found serving(StructureBook book, String item, double x, double z) {
		List<List<String>> steps = steps(item);
		return book.nearest(r -> book.serves(r, item, steps), x, z);
	}

	/** What an order can fetch at this record, as items an order knows a way to. */
	static synchronized List<String> offers(StructureBook book, StructureBook.Structure r) {
		List<String> out = new ArrayList<>();
		for (String it : book.offers(r)) if (Obtain.orderable(it)) out.add(it);
		return out;
	}

	/** The planner's steps to this item from an empty bag that break blocks or kill mobs, by their sources; none without a way. */
	private static List<List<String>> steps(String item) {
		if (!VanillaData.present()) return List.of();
		return STEPS.computeIfAbsent(VanillaData.plain(item), it -> {
			try {
				ObtainPlan.Plan plan = ObtainPlan.plan(it, 1, new ObtainPlan.Have() { public int inv(String x) { return 0; } });
				List<List<String>> out = new ArrayList<>();
				for (ObtainPlan.Step s : plan.steps()) if (s.act() == ObtainPlan.Act.MINE || s.act() == ObtainPlan.Act.KILL) out.add(s.sources());
				return out;
			} catch (RuntimeException e) {
				return List.of();
			}
		});
	}

	/**
	 * Where distances count from in a dimension: {x, z} and its word ("base", "here", "portal"), null for nowhere (then a
	 * place is said by its coordinates). {@code from}: the base's bed {x, z, 1}, else where the buddy stands in the overworld
	 * {x, z, 0}, else null. The overworld counts from it; the nether from the portal there that it leads to (one known
	 * within {@link #PORTAL_NEAR} of its eighth), else from the buddy standing in the nether; the End from the buddy there.
	 */
	private static Object[] origin(Dim d, String dimId, double[] from) {
		LocalPlayer p = AfkHelperClient.mc().player;
		boolean inIt = p != null && Work.dimOf(p.level()).equals(dimId);
		switch (d) {
			case OVERWORLD -> {
				if (from != null) return new Object[]{from[0], from[1], from[2] > 0 ? "base" : "here"};
			}
			case NETHER -> {
				if (from != null) {
					StructureBook.Found f = book(MapMemory.folder(Profiles.key()), dimId).nearest(java.util.EnumSet.of(Kind.PORTAL), from[0] / 8, from[1] / 8);
					if (f != null && f.dist() <= PORTAL_NEAR) return new Object[]{f.x(), f.z(), "portal"};
				}
			}
			case END -> { }
		}
		return inIt ? new Object[]{p.getX(), p.getZ(), "here"} : null;
	}

	// ---------- the order ----------

	/**
	 * The note for an order asked (ObtainAsk.notes): the nearest known structure that serves the item, said as what the buddy
	 * knows and nothing more ("Knows a nether fortress 310 blocks from the portal."); no order heads for it yet. Null when
	 * none is known, or the item needs none. {@code base}: the order's base (distances from its bed; null: from where the
	 * buddy stands).
	 */
	static synchronized String note(String item, BlockPos base) {
		if (item == null || !VanillaData.present()) return null;
		String it = VanillaData.plain(item);
		double[] from = base != null ? new double[]{base.getX() + 0.5, base.getZ() + 0.5, 1} : overworldHere();
		String best = null;
		double bestDist = Double.POSITIVE_INFINITY;
		for (Map.Entry<String, StructureBook> e : books().entrySet()) {
			StructureBook book = e.getValue();
			Dim d = StructureBook.dimOf(e.getKey());
			Object[] o = origin(d, e.getKey(), from);
			double ox = o == null ? 0 : (double) o[0], oz = o == null ? 0 : (double) o[1];
			StructureBook.Found f = serving(book, it, ox, oz);
			if (f == null) continue;
			// a place with nothing to count from ranks after every one with a distance
			double rank = o == null ? Double.MAX_VALUE : f.dist();
			if (best != null && rank >= bestDist) continue;
			bestDist = rank;
			best = StructureBook.note(f.s(), d, o == null ? f.s().midX() : f.x(), o == null ? f.s().midZ() : f.z(), f.dist(), o == null ? null : (String) o[2]);
		}
		return best;
	}

	/** Where the buddy stands in the overworld {x, z, 0}, null elsewhere. */
	private static double[] overworldHere() {
		LocalPlayer p = AfkHelperClient.mc().player;
		return p != null && StructureBook.dimOf(Work.dimOf(p.level())) == Dim.OVERWORLD ? new double[]{p.getX(), p.getZ(), 0} : null;
	}

	// ---------- the panel ----------

	/**
	 * The panel's list, into Places' summary: {@code "structures": [{"kind", "name", "where", "dim", "x", "y", "z", "dist",
	 * "offers": [item ids]}]}, of each kind and dimension the {@link #LIST_EACH} nearest (where there is nothing to count from,
	 * the last seen), the overworld first, then the nether and the End; and {@code "structures_more"}, how many more are known.
	 * {@code from}: as Places counts the places from.
	 */
	static synchronized void summary(double[] from, Map<String, Object> out) {
		List<Map<String, Object>> list = new ArrayList<>();
		int more = 0;
		for (Map.Entry<String, StructureBook> e : books().entrySet()) {
			StructureBook book = e.getValue();
			Dim d = StructureBook.dimOf(e.getKey());
			Object[] o = origin(d, e.getKey(), from);
			Map<Kind, List<Map<String, Object>>> per = new EnumMap<>(Kind.class);
			for (StructureBook.Structure r : book.all()) {
				if (!r.kind.shown()) continue;
				double[] at = o == null ? new double[]{r.midX(), r.midZ(), 0} : r.nearestTo((double) o[0], (double) o[1]);
				Map<String, Object> m = new LinkedHashMap<>();
				m.put("kind", r.kind.id);
				m.put("name", StructureBook.upFirst(r.words()));
				m.put("where", StructureBook.upFirst(StructureBook.where(d, o == null ? r.midX() : at[0], o == null ? r.midZ() : at[1], at[2],
					o == null ? null : (String) o[2])));
				m.put("dim", d.name().toLowerCase(java.util.Locale.ROOT));
				m.put("x", (long) Math.floor(r.midX()));
				m.put("y", r.y);
				m.put("z", (long) Math.floor(r.midZ()));
				if (o != null) m.put("dist", PlaceBook.roundDist(at[2]));
				m.put("offers", offers(book, r));
				m.put("d", o == null ? -(double) r.seen : at[2]);
				per.computeIfAbsent(r.kind, k -> new ArrayList<>()).add(m);
			}
			List<Map<String, Object>> here = new ArrayList<>();
			for (List<Map<String, Object>> each : per.values()) {
				each.sort(Comparator.comparingDouble(m -> (double) m.get("d")));
				here.addAll(each.subList(0, Math.min(LIST_EACH, each.size())));
				more += Math.max(0, each.size() - LIST_EACH);
			}
			here.sort(Comparator.comparingDouble(m -> (double) m.get("d")));
			for (Map<String, Object> m : here) { m.remove("d"); m.put("o", d.ordinal()); }
			list.addAll(here);
		}
		// the overworld first, each dimension's nearest first (a stable sort keeps that order)
		list.sort(Comparator.comparingInt(m -> (int) m.get("o")));
		for (Map<String, Object> m : list) m.remove("o");
		out.put("structures", list);
		out.put("structures_more", more);
	}
}
