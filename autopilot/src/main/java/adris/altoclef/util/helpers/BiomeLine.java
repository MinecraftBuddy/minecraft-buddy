package adris.altoclef.util.helpers;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Locale;
import java.util.Set;

/**
 * (Tuning biome_line, off; the critic's change of 9 Dec 2026) A wander for a block that grows in some biomes only (BiomeWant)
 * goes out along a line once the rings have had their time. The explore's rings go round where each wander began
 * (ExploreProcess), so an order from a base for mangrove, jungle or acacia wood, cactus or red sand stood a median 1057 blocks
 * from the base after 40 game minutes: still inside the base's temperature band (26.3's temperature noise has a main wave of
 * 4096 blocks).
 * <p>
 * The rings first, for RINGS_TICKS of the order's wandering for such blocks in all, counted across the wander's restarts
 * (every interrupt starts the wander again round where it stands); meanwhile the surface biomes of the loaded chunks go into
 * bands (sample). Then one heading for the order (heading): outward from the base through where the buddy stands, or by the
 * bands the rings saw. The explore aims at a point AHEAD blocks along it, and AHEAD further once that point is less than REAIM
 * ahead (reaim). The explore's water handling stays as it is: the line only moves the point its frontier scan is measured
 * from. Pure but for the world read in sample (BiomeLineTest).
 * <p>
 * (Tuning fly_line, off; the critic's change of 9 Dec 2026) The buddy's flight along the line (FlyHome, FlyLine) takes the
 * same rings and bands, so with fly_line on they run with biome_line off too (ringsOn); the walk then keeps to the rings.
 * The flight's heading is the walk's with the warm oceans left out of the warm band (flight): a warm line never aims at the
 * sea.
 */
public final class BiomeLine {
    private BiomeLine() {}

    public static final String SWITCH = "biome_line";

    /** The order's wander for biome-bound blocks this long (game ticks) on the rings before the line: 12 game minutes. */
    static final long RINGS_TICKS = 12 * 60 * 20;
    /** How far ahead on the heading the explore aims (as far as a crossing aims, LandFrontier.CROSSING_BLOCKS). */
    static final double AHEAD = 1024;
    /** The point aimed at this near ahead along the heading: AHEAD further. */
    static final double REAIM = 64;
    /** While the rings run, the loaded chunks are looked over once this often (game ticks), each chunk once. */
    static final long SAMPLE_TICKS = 200;
    /** (fly_second_line) The half-width of the strip along the first flight's line whose halves choose the second line's
     * side: the 128 blocks a flight loads (the rig's view-distance 8), as the dry check's VIEW. */
    static final double STRIP = 128;
    /** A band counts with this many columns seen (a chunk's worth at BiomeWant.STEP)... */
    static final int MIN_COLUMNS = 16;
    /** ...and its columns' middle this far or more from the base: a band all round the base shows no side. */
    static final double MIN_PULL = 32;

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    /** (fly_line) The buddy flies the order's line after the rings (FlyHome's line). */
    public static final String FLY_SWITCH = "fly_line";

    public static boolean flyOn() {
        return Tuning.get(FLY_SWITCH, 0) > 0;
    }

    /** (fly_second_line) After a flown line that saw nothing, a second whole line from the base (Line.second) before the order is given up. */
    public static final String SECOND_SWITCH = "fly_second_line";

    public static boolean secondOn() {
        return flyOn() && Tuning.get(SECOND_SWITCH, 0) > 0;
    }

    /**
     * (20 Dec 2026, off: 0) With fly_line, the rings' time (game minutes) after which the order's flight may leave already, on
     * the heading the bands give by then; the walk keeps to the rings until RINGS_TICKS. The flight still leaves only where the
     * day and the rockets allow (the buddy's FlyLine.notFlown). With 192 rockets that is from 06:00 to about 12:00, and twelve
     * minutes of rings are more than fourteen hours of the game's clock: an order begun in the morning never flew that day, and
     * 158 of 643 orders for a far biome were put off as too late in the day, a quarter of those for good. Not for a village's
     * hay (BiomeWant.forHay): there the walk still finds as much later on.
     */
    public static final String FLOOR_SWITCH = "fly_rings_floor";

    static long floorTicks() {
        return Math.round(Tuning.get(FLOOR_SWITCH, 0) * 1200);
    }

    /** The rings' clock and the bands run: for the walked line (biome_line) or for the flight along it (fly_line). */
    public static boolean ringsOn() {
        return on() || flyOn() || placeGiven();
    }

    // ---------- a place given with the order (steering 235 point 1) ----------

    /** A place: the dimension's id without the namespace ("overworld"), and x and z. */
    public record Place(String dimension, double x, double z) {}

    /**
     * (steering 235, 236) Where the block is, given with the order (the player's word; later what the buddy remembers),
     * null for none. With one in the overworld the order's line skips the rings and heads for it, walked (whatever
     * biome_line says) and flown (fly_line). Set by the buddy at each order's command (its one seam, Alto.givePlace), so an
     * order without a place clears it; never cleared by the line's reset, which comes at the order's start after the command.
     */
    private static volatile Place given;

    public static void give(Place place) {
        given = place;
    }

    /** The place given, null for none. */
    public static Place place() {
        return given;
    }

    /** The place given in the overworld, where the order's line runs, as {x, z}; null for none. */
    public static double[] given() {
        Place g = given;
        return g == null || !g.dimension().equals("overworld") ? null : new double[]{g.x(), g.z()};
    }

    public static boolean placeGiven() {
        return given() != null;
    }

    /** The heading from (x, z) to the place (pure); east when standing on it, as heading's none. */
    public static Heading toward(double px, double pz, double x, double z) {
        double ox = px - x, oz = pz - z, len = Math.hypot(ox, oz);
        return len < 1 ? new Heading(1, 0, "place") : new Heading(ox / len, oz / len, "place");
    }

    // ---------- the bands, by biome id: never Biome's temperature floats, which do not follow the generator's bands ----------

    /** WARM_LAND: the warm band without its oceans, for the flight's heading (flight). */
    enum Band { WARM, COLD, MOUNTAIN, OCEAN, WARM_LAND }

    static boolean in(Band band, String id) {
        return switch (band) {
            case COLD -> id.startsWith("snowy_") || id.startsWith("frozen_") || id.equals("deep_frozen_ocean") || id.equals("ice_spikes")
                    || id.equals("taiga") || (id.startsWith("old_growth_") && id.endsWith("_taiga")) || id.equals("grove")
                    || id.equals("jagged_peaks");
            case WARM -> id.contains("savanna") || id.contains("jungle") || id.equals("desert") || id.contains("badlands")
                    || id.equals("lukewarm_ocean") || id.equals("deep_lukewarm_ocean") || id.equals("warm_ocean")
                    || id.equals("mangrove_swamp");
            case MOUNTAIN -> id.equals("meadow") || id.equals("cherry_grove") || id.equals("grove") || id.equals("snowy_slopes")
                    || id.endsWith("_peaks") || id.startsWith("windswept_");
            case OCEAN -> id.contains("ocean");
            case WARM_LAND -> in(Band.WARM, id) && !in(Band.OCEAN, id);
        };
    }

    /** What a line looks for: the warm side, the cold side, the mountains away from the sea, the sea, or no side (straight outward). */
    enum Aim { WARM, COLD, MOUNTAIN, OUTWARD, SEA }

    static Aim aim(Set<String> biomes) {
        if (biomes.contains("beach")) return Aim.SEA;
        // cherry groves and pale gardens lie up in the mountains, never by the sea
        if (biomes.contains("cherry_grove") || biomes.contains("pale_garden")) return Aim.MOUNTAIN;
        // the dark forest follows humidity, which changes every thousand blocks or so: no side to read from the rings
        if (biomes.contains("dark_forest")) return Aim.OUTWARD;
        for (String b : biomes) if (in(Band.WARM, b)) return Aim.WARM;
        // spruce (BiomeWant.SPRUCE). Offline on the rig's seed (BiomeTemperateDryCheck.spruces): of 218 bases with hardly any of its
        // woods round them, a line this way passes one from 73 in 100, straight outward from 59
        if (biomes.contains("taiga") || biomes.contains("snowy_plains")) return Aim.COLD;
        return Aim.OUTWARD;
    }

    /** The aim of a want: an animal's land lies on every side (BiomeWant.ANIMALS), a nest's too, so straight outward; else by its biomes. */
    static Aim aim(BiomeWant.Where w) {
        return BiomeWant.animalIn(w) != null || BiomeWant.forNest(w) ? Aim.OUTWARD : aim(w.biomes());
    }

    /** (animal_line) The rings' time after which the flight for an animal may leave where the land seen holds none of it... */
    static final long BARREN_TICKS = 5 * 1200;
    /** ...under this share of the columns seen in the animal's biomes. */
    static final double BARREN_SHARE = 0.1;

    /**
     * (24 Dec 2026, on; as minecraft-critic changed it) The flight for cod may leave after COD_TICKS of rings where they
     * saw no water cod lives in: by a frozen sea or inland no cod came of the first twelve minutes in 21 orders, and every
     * flight that got away met some. The heading stays the sea's, the frozen one's too: the sea goes on where it is warmer.
     */
    public static final String COD_SWITCH = "cod_line_early";

    /**
     * Three minutes, not the animals' five: the buddy comes out of its shelter at 7:00, five minutes of rings are six hours on the
     * clock, and from a little past 12:00 the day is too short for the flight's line (the buddy's FlyLine.notFlown). three of nine
     * flights in kabeljauw2 were refused so, at 12:36, 12:49 and 13:18, and each waited a night of seven to nine minutes
     */
    static final long COD_TICKS = 3 * 1200;

    /** The biomes cod spawns in (26.3: BiomeDefaultFeatures.oceanSpawns): not the frozen, warm sea or a river. */
    static boolean codWater(String id) {
        return switch (id) {
            case "ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean", "lukewarm_ocean", "deep_lukewarm_ocean" -> true;
            default -> false;
        };
    }

    /** Whether the rings are long enough for the cod's flight, none of its water seen (pure). */
    static boolean codEarly(boolean on, boolean forCod, long ticks, long columns, long codColumns) {
        return on && forCod && ticks >= COD_TICKS && columns >= MIN_COLUMNS && codColumns < MIN_COLUMNS;
    }

    /** The columns seen per band: how many, and the sums of their x and z. */
    static final class Sums {
        private final long[] n = new long[Band.values().length];
        private final double[] x = new double[n.length], z = new double[n.length];

        void add(String biome, double cx, double cz) {
            for (Band b : Band.values()) {
                if (!in(b, biome)) continue;
                n[b.ordinal()]++;
                x[b.ordinal()] += cx;
                z[b.ordinal()] += cz;
            }
        }

        long count(Band b) {
            return n[b.ordinal()];
        }

        /** The unit vector from (fromX, fromZ) toward the band's middle; null with too few columns, or the middle too near. */
        double[] toward(Band b, double fromX, double fromZ) {
            int i = b.ordinal();
            if (n[i] < MIN_COLUMNS) return null;
            double dx = x[i] / n[i] - fromX, dz = z[i] / n[i] - fromZ, len = Math.hypot(dx, dz);
            return len < MIN_PULL ? null : new double[]{dx / len, dz / len};
        }

        void clear() {
            java.util.Arrays.fill(n, 0);
            java.util.Arrays.fill(x, 0);
            java.util.Arrays.fill(z, 0);
        }
    }

    /** A heading: a unit vector in x and z, and what bent it (warm, cold, mountain, ocean, mountain+ocean or none). */
    public record Heading(double dx, double dz, String bent) {
        /** As the game's yaw shows it: 0 south (+z), 90 west, 180 north, -90 east. */
        public int yaw() {
            return (int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)));
        }
    }

    /**
     * The line's heading (pure): straight outward from the base through the buddy, unless the bands say a side. Warm targets:
     * toward the warm columns' middle if warm was seen, else away from the cold ones' if cold was seen. Spruce: the other way
     * round. Cherry and pale oak:
     * toward the mountains' middle and away from the ocean's. The middles are taken from the base: which side of it they lie.
     */
    static Heading heading(Aim aim, double baseX, double baseZ, double meX, double meZ, Sums seen) {
        return heading(aim, baseX, baseZ, meX, meZ, seen, false);
    }

    /**
     * The same, for the flight (fly_line) with {@code flight}: the warm side is read from the warm land alone (WARM_LAND), so
     * the lukewarm, warm and deep lukewarm oceans seen never pull a warm line out to sea.
     */
    static Heading heading(Aim aim, double baseX, double baseZ, double meX, double meZ, Sums seen, boolean flight) {
        double ox = meX - baseX, oz = meZ - baseZ, len = Math.hypot(ox, oz);
        // standing on the base there is no outward: east, as a crossing picks then (LandFrontier.crossingTarget)
        Heading out = len < 1 ? new Heading(1, 0, "none") : new Heading(ox / len, oz / len, "none");
        switch (aim) {
            case WARM -> {
                double[] w = seen.toward(flight ? Band.WARM_LAND : Band.WARM, baseX, baseZ);
                if (w != null) return new Heading(w[0], w[1], "warm");
                double[] c = seen.toward(Band.COLD, baseX, baseZ);
                if (c != null) return new Heading(-c[0], -c[1], "cold");
            }
            case COLD -> {
                double[] c = seen.toward(Band.COLD, baseX, baseZ);
                if (c != null) return new Heading(c[0], c[1], "cold");
                double[] w = seen.toward(Band.WARM_LAND, baseX, baseZ);
                if (w != null) return new Heading(-w[0], -w[1], "warm");
            }
            case MOUNTAIN -> {
                double[] m = seen.toward(Band.MOUNTAIN, baseX, baseZ), o = seen.toward(Band.OCEAN, baseX, baseZ);
                double hx = 0, hz = 0;
                if (m != null) {
                    hx += m[0];
                    hz += m[1];
                }
                if (o != null) {
                    hx -= o[0];
                    hz -= o[1];
                }
                double l = Math.hypot(hx, hz);
                // mountains on the sea's side cancel out: no side then
                if (l > 0.1) return new Heading(hx / l, hz / l, m != null && o != null ? "mountain+ocean" : m != null ? "mountain" : "ocean");
            }
            case SEA -> {
                double[] o = seen.toward(Band.OCEAN, baseX, baseZ);
                if (o != null) return new Heading(o[0], o[1], "ocean");
            }
            case OUTWARD -> {
            }
        }
        return out;
    }

    /**
     * The next point to aim at (pure): null while (tx, tz) lies REAIM or more ahead of the buddy along the heading; else AHEAD
     * further along it, as often as it takes to lie ahead again (a crossing may have carried the buddy past it).
     */
    static double[] reaim(double tx, double tz, Heading h, double meX, double meZ) {
        double ahead = (tx - meX) * h.dx() + (tz - meZ) * h.dz();
        if (ahead >= REAIM) return null;
        double k = Math.max(1, Math.ceil((REAIM - ahead) / AHEAD));
        return new double[]{tx + h.dx() * AHEAD * k, tz + h.dz() * AHEAD * k};
    }

    // ---------- the order's line ----------

    /** What one tick of a wander under the switch did. */
    public enum Step { RINGS, START, REAIM, LINE }

    /** The order's line: the rings' time, the base, the bands seen, the heading and the point aimed at. */
    public static final class Line {
        private BiomeWant.Where want;
        private long ticks, lastTick = Long.MIN_VALUE, nextSample = Long.MIN_VALUE;
        private double baseX, baseZ, fromX, fromZ, tx, tz;
        private String baseFrom = "";
        private final Sums seen = new Sums();
        private final LongOpenHashSet looked = new LongOpenHashSet();
        private Heading heading;
        /** (fly_line) The flight's heading, worked out with the walk's (heading with flight). */
        private Heading flight;
        /** Where the buddy was at the line's last tick: the flight's heading before the rings are done (fly_rings_floor). */
        private double atX, atZ;
        /** The flight's heading as the bands gave it after 5 and after 8 minutes, for the start's log line. */
        private Heading after5, after8;
        /** The want's aim (aim), and per chunk seen the sum of its columns' scores for that aim (score): the second line's side. */
        private Aim aim = Aim.OUTWARD;
        private final Long2IntOpenHashMap chunkScore = new Long2IntOpenHashMap();
        /** (steering 235) The line heads for a place given with the order. */
        private boolean placed;
        /** The columns seen, and those of them in the want's biomes. */
        private long columns, wanted;
        /** The columns seen of the sea cod lives in (cod_line_early). */
        private long codColumns;

        /**
         * One tick of a wander for w at game tick now, the buddy at (x, z). base: the order's base (BaseGuard's box), null
         * for none (then the first wander's spot is taken). Another want than the last starts the line over. Each game tick
         * counts once, however often it is asked.
         */
        public synchronized Step tick(BiomeWant.Where w, long now, double x, double z, BaseGuard.Box base, boolean crossing) {
            if (!w.equals(want)) {
                reset();
                want = w;
                aim = BiomeLine.aim(w);
                if (base != null) {
                    baseX = base.x() + 0.5;
                    baseZ = base.z() + 0.5;
                    baseFrom = "base";
                } else {
                    baseX = x;
                    baseZ = z;
                    baseFrom = "first wander";
                }
            }
            if (now != lastTick) {
                lastTick = now;
                ticks++;
                if (heading == null && ticks == 5 * 1200) after5 = BiomeLine.heading(aim, baseX, baseZ, x, z, seen, true);
                if (heading == null && ticks == 8 * 1200) after8 = BiomeLine.heading(aim, baseX, baseZ, x, z, seen, true);
            }
            atX = x;
            atZ = z;
            if (heading == null) {
                // (steering 235) a place given with the order: no rings, the line heads for it from where the buddy stands
                double[] g = given();
                if (g != null) {
                    heading = toward(g[0], g[1], x, z);
                    flight = heading;
                    fromX = x;
                    fromZ = z;
                    tx = g[0];
                    tz = g[1];
                    placed = true;
                    return Step.START;
                }
                if (ticks < RINGS_TICKS) return Step.RINGS;
                heading = BiomeLine.heading(aim, baseX, baseZ, x, z, seen);
                // (fly_rings_floor) a flight that left before keeps its heading for the order
                if (flight == null) flight = BiomeLine.heading(aim, baseX, baseZ, x, z, seen, true);
                fromX = x;
                fromZ = z;
                tx = x + heading.dx() * AHEAD;
                tz = z + heading.dz() * AHEAD;
                return Step.START;
            }
            // a crossing aims where the gate says; the point is looked at again once it is over
            if (crossing) return Step.LINE;
            double[] t = reaim(tx, tz, heading, x, z);
            if (t == null) return Step.LINE;
            tx = t[0];
            tz = t[1];
            return Step.REAIM;
        }

        /** The point the explore aims at, null while the rings run. */
        public synchronized int[] target() {
            return heading == null ? null : new int[]{(int) Math.floor(tx), (int) Math.floor(tz)};
        }

        /** While the rings run, true once every SAMPLE_TICKS: the loaded chunks are looked over (sample). */
        public synchronized boolean sampleDue(long now) {
            if (heading != null) return false;
            if (now >= nextSample || nextSample - now > SAMPLE_TICKS) {
                nextSample = now + SAMPLE_TICKS;
                return true;
            }
            return false;
        }

        /** True the first time a chunk is asked about: its columns go into the bands then. */
        synchronized boolean firstLook(int chunkX, int chunkZ) {
            return looked.add(ChunkPos.pack(chunkX, chunkZ));
        }

        synchronized void see(String biome, double x, double z) {
            seen.add(biome, x, z);
            columns++;
            if (want != null && want.biomes().contains(biome)) wanted++;
            if (codWater(biome)) codColumns++;
            int sc = score(aim, biome);
            if (sc != 0) chunkScore.addTo(ChunkPos.pack((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4), sc);
        }

        /**
         * (fly_second_line) The second line's heading after a first flight that saw nothing: the flight's heading turned 90
         * toward the half of its strip (STRIP across, ahead of the first line's take-off at (ox, oz)) whose columns scored
         * higher for the want's aim, the rings' and the flight's alike; right on a tie. In the offline check on the rig's seed (13 Dec 2026, P7b) a second
         * whole line so turned reached the target biome in 45% of 421 cases against one line's 35%, at 180 43%. Null before
         * the flight's heading, or for another want.
         */
        public synchronized Heading second(BiomeWant.Where w, double ox, double oz) {
            if (flight == null || w == null || !w.equals(want)) return null;
            long[] lr = halves(ox, oz, flight.dx(), flight.dz());
            int side = lr[0] > lr[1] ? -1 : 1;
            double y = Math.atan2(-flight.dx(), flight.dz()) + Math.toRadians(90 * side);
            return new Heading(-Math.sin(y), Math.cos(y), String.format(Locale.ROOT, "second line, %s (left %d, right %d)",
                    side > 0 ? "right" : "left", lr[0], lr[1]));
        }

        /** The strip's two halves along (hx, hz) from (ox, oz): {left, right}, each the sum of its chunks' scores. */
        long[] halves(double ox, double oz, double hx, double hz) {
            double nx = -hz, nz = hx;
            long left = 0, right = 0;
            for (Long2IntOpenHashMap.Entry e : chunkScore.long2IntEntrySet()) {
                long k = e.getLongKey();
                double x = ChunkPos.getX(k) * 16 + 8 - ox, z = ChunkPos.getZ(k) * 16 + 8 - oz;
                double u = x * hx + z * hz, v = x * nx + z * nz;
                if (u < 0 || Math.abs(v) > STRIP || Math.abs(v) < 1e-6) continue;
                if (v > 0) right += e.getIntValue();
                else left += e.getIntValue();
            }
            return new long[]{left, right};
        }

        synchronized long ticks() {
            return ticks;
        }

        synchronized Heading heading() {
            return heading;
        }

        /**
         * (fly_line) The heading of the order's flight once the rings have had their time, while w is still the line's want;
         * null before, or for another want. Fixed for the order, as the walk's. (fly_rings_floor) From the floor on, until the
         * rings are done or the flight has left (flew), the heading by the bands seen so far.
         */
        public synchronized Heading flight(BiomeWant.Where w) {
            if (w == null || !w.equals(want)) return null;
            if (flight != null) return flight;
            // (animal_line) snow, sea or sand all round: no sheep comes of more rings
            if (BiomeWant.animalIn(want) != null && ticks >= BARREN_TICKS && columns >= MIN_COLUMNS && wanted < BARREN_SHARE * columns)
                return BiomeLine.heading(aim, baseX, baseZ, atX, atZ, seen, true);
            // (nest_line) the rings run only while no nest that fills is in view, and the day is short (COD_TICKS)
            if (BiomeWant.forNest(want) && ticks >= COD_TICKS) return BiomeLine.heading(aim, baseX, baseZ, atX, atZ, seen, true);
            // (cod_line_early) no water with cod in it seen: none comes of more rings
            if (codEarly(Tuning.get(COD_SWITCH, 0) > 0, BiomeWant.FISH.get("cod").equals(want), ticks, columns, codColumns))
                return BiomeLine.heading(aim, baseX, baseZ, atX, atZ, seen, true);
            long floor = floorTicks();
            return floor > 0 && ticks >= floor && !BiomeWant.forHay(want) ? BiomeLine.heading(aim, baseX, baseZ, atX, atZ, seen, true) : null;
        }

        /** (fly_rings_floor) The order's flight for w left on h: its heading from here on, for the second line too. */
        public synchronized void flew(BiomeWant.Where w, Heading h) {
            if (flight == null && w != null && w.equals(want)) flight = h;
        }

        /** The rings' time so far, in seconds of the game. */
        public synchronized long ringSeconds() {
            return ticks / 20;
        }

        /** The game log's line at the line's start. */
        public synchronized String startLog(String forBlock) {
            if (heading == null) return "";
            if (placed)
                return String.format(Locale.ROOT, "biome line: a place given with the order, %d %d, %d blocks off; heading %d deg from %d %d, for %s",
                        (int) Math.floor(tx), (int) Math.floor(tz), Math.round(Math.hypot(tx - fromX, tz - fromZ)), heading.yaw(),
                        (int) Math.floor(fromX), (int) Math.floor(fromZ), forBlock);
            String fly = flight != null && flyOn() ? String.format(Locale.ROOT, "; the flight's heading %d deg, bent by %s", flight.yaw(), flight.bent())
                    + (after5 != null && after8 != null ? String.format(Locale.ROOT, " (after 5 min %d, after 8 min %d)", after5.yaw(), after8.yaw()) : "") : "";
            return String.format(Locale.ROOT, "biome line: rings done after %d s, heading %d deg from %d %d, bent by %s, for %s; aiming at %d %d,"
                            + " outward from %d %d (the %s), columns seen warm %d cold %d mountain %d ocean %d",
                    ticks / 20, heading.yaw(), (int) Math.floor(fromX), (int) Math.floor(fromZ), heading.bent(), forBlock,
                    (int) Math.floor(tx), (int) Math.floor(tz), (int) Math.floor(baseX), (int) Math.floor(baseZ), baseFrom,
                    seen.count(Band.WARM), seen.count(Band.COLD), seen.count(Band.MOUNTAIN), seen.count(Band.OCEAN)) + fly;
        }

        /**
         * (fly_line) The columns seen per band so far, for the reason of an order given up after its flight: the rings' and,
         * once the buddy's flight samples into the line (sample), what the flight loaded.
         */
        public synchronized String bands() {
            return String.format(Locale.ROOT, "warm %d, cold %d, mountain %d, ocean %d",
                    seen.count(Band.WARM), seen.count(Band.COLD), seen.count(Band.MOUNTAIN), seen.count(Band.OCEAN));
        }

        /** The game log's line at a re-aim. */
        public synchronized String reaimLog() {
            return String.format(Locale.ROOT, "biome line: re-aim to %d %d", (int) Math.floor(tx), (int) Math.floor(tz));
        }

        public synchronized void reset() {
            want = null;
            ticks = 0;
            lastTick = Long.MIN_VALUE;
            nextSample = Long.MIN_VALUE;
            baseX = baseZ = fromX = fromZ = tx = tz = 0;
            baseFrom = "";
            seen.clear();
            looked.clear();
            heading = null;
            flight = null;
            atX = atZ = 0;
            after5 = after8 = null;
            aim = Aim.OUTWARD;
            chunkScore.clear();
            placed = false;
            columns = wanted = codColumns = 0;
        }
    }

    /** (fly_second_line) A column's score for the aim: its land minus its opposite (mountain minus ocean for a mountain aim,
     * cold minus warm land for a cold aim, warm land minus cold for the rest), as the offline check's side choice. */
    static int score(Aim aim, String id) {
        if (aim == Aim.COLD) return -score(Aim.WARM, id);
        return aim == Aim.MOUNTAIN ? (in(Band.MOUNTAIN, id) ? 1 : 0) - (in(Band.OCEAN, id) ? 1 : 0)
                : (in(Band.WARM_LAND, id) ? 1 : 0) - (in(Band.COLD, id) ? 1 : 0);
    }

    /** The line of the order under way, begun anew at every order's start (RunMemory.orderStart). */
    public static final Line ORDER = new Line();

    public static void orderStart() {
        ORDER.reset();
    }

    /** (fly_line) The biome at the top of column (x, z), where a player sees it, is an ocean; false where it is not loaded. */
    public static boolean oceanAt(Level level, int x, int z) {
        // not level.hasChunkAt: ClientLevel's hasChunk is a flat 'return true' (the empty chunk would read as plains)
        if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) return false;
        int top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), level.getMinY());
        return level.getBiome(new BlockPos(x, top, z)).unwrapKey().map(k -> in(Band.OCEAN, k.identifier().getPath())).orElse(false);
    }

    /**
     * (while the rings run) Every loaded chunk not looked at yet: the biome at the top of every BiomeWant.STEP-th column (where
     * a player sees it; below lie the cave biomes) goes into the line's bands.
     */
    public static void sample(Level level, Iterable<ChunkPos> loaded, Line line) {
        for (ChunkPos c : loaded) {
            if (!level.hasChunk(c.x(), c.z()) || !line.firstLook(c.x(), c.z())) continue;
            for (int dx = 1; dx < 16; dx += BiomeWant.STEP) {
                for (int dz = 1; dz < 16; dz += BiomeWant.STEP) {
                    final int x = c.getMinBlockX() + dx, z = c.getMinBlockZ() + dz;
                    int top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), level.getMinY());
                    level.getBiome(new BlockPos(x, top, z)).unwrapKey().ifPresent(k -> line.see(k.identifier().getPath(), x + 0.5, z + 0.5));
                }
            }
        }
    }
}
