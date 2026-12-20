package adris.altoclef.util.helpers;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.junit.Assume;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

import static adris.altoclef.util.helpers.BiomeHeadingDryCheck.RING_IN;
import static adris.altoclef.util.helpers.BiomeHeadingDryCheck.RING_OUT;
import static adris.altoclef.util.helpers.BiomeHeadingDryCheck.RING_STEP;

/**
 * A dry check of the flight's search pattern for a biome-bound order (fly_line), offline as BiomeHeadingDryCheck: the game's
 * own biome source on a seed, no server. Per base and target group it lays each pattern's flown path out from the base, on a
 * budget of blocks flown with the way home counted, and finds the path's first point within NEAR of a target column (one
 * whose surface biome is in the group), for the bases whose rings (a target column within RING_OUT) do not hold one already.
 * <p>
 * The patterns, all from the heading BiomeLine.heading gives the flight (the rings as in BiomeHeadingDryCheck). A line is
 * flown as FlyLine flies it: out, SIDE to the right, back abreast of the base, SIDE back to it (2 out + 2 SIDE).
 * <ul>
 * <li>P0: one line OUT long, as now.</li>
 * <li>P1: two lines on the same budget: the heading, then 90 degrees to the warmer side.</li>
 * <li>P2: a fan of three lines on the same budget: the heading, 60 degrees to the warmer side, 60 to the other.</li>
 * <li>P3a, P3b: a triangle on the same budget: out on the heading, 90 degrees to the warmer side, home straight; P3a out
 * OUT, P3b with two equal legs.</li>
 * <li>P4, P5: P0 and P2 on twice the budget.</li>
 * <li>P6: steered in flight on what the flight sees: out OUT from the heading, every STEER_STEP blocks a bend toward the
 * temperature gradient (BiomeHeadingDryCheck's fixed-level columns, land only) of the strip's last GRADIENT_TAIL blocks
 * and the rings, at most 30 degrees a 500 blocks and never toward the base; then straight home. For a cherry order the
 * gradient of mountains (1) against ocean (-1).</li>
 * <li>P6b: the same, but bent first toward the side where the order's own biomes or their neighbours (sign) showed in
 * the strip's last SIGN_TAIL blocks; the gradient only where none did. P6c: P6 at 60 degrees a 500 blocks.</li>
 * </ul>
 * The warmer side is read from the first out leg's strip, VIEW to each side: warm land less cold columns (for a cherry
 * order mountains less ocean), the right on a tie. A flight that reaches a target is counted as flown to that point and
 * straight home; one that does not, as its whole budget. For scale, P0's line is also laid on EVEN headings round the
 * base (the mean: a heading at random; any of them: the best of EVEN), and the nearest target column bounds what any
 * straight line of P0's or P4's length reaches.
 * <p>
 * Run only when asked: the input file (system property searchPatterns, environment variable SEARCH_PATTERNS, or
 * build/search-patterns/input.txt) holds {@code seed <long>}, {@code base <name> <x> <z> [set]} and
 * {@code random <count> <xMin> <xMax> <zMin> <zMax> <rngSeed>} (land points drawn at random, set "random"); the check is
 * skipped without one. The table goes to table.md beside the input, a line per base and group to details.tsv.
 */
public class BiomeSearchPatternDryCheck {
    /** Target columns are looked at on this grid round the base. */
    static final int GRID = 32;
    /** The strip a flight loads to each side: the server's view distance (chunks) in blocks. */
    static final double VIEW = 128;
    /** "Reached": the path passes this near a target column; MAIN is the one the means are taken at. */
    static final double[] NEAR = {128, 200, 300, 400};
    static final int MAIN = 2;
    /** FlyLine.SIDE: the back leg's shift to the right of the out leg. */
    static final double SIDE = 200;
    /** P0's out leg, and the budget every same-budget pattern flies. */
    static final double OUT = 3600, BUDGET = 2 * OUT + 2 * SIDE;
    /** Rockets a block of flight (FlyLine.RATE). */
    static final double RATE = 19 / 1000.0;
    /** The headings, evenly spaced, P0's line is also laid on: what a heading at random would reach. */
    static final int EVEN = 8;
    /** The nearest target column: on GRID out to SEARCH, then every FAR_STEP out to FAR. */
    static final int SEARCH = 4000, FAR = 8000, FAR_STEP = 64;

    record Group(String name, BiomeLine.Aim aim, Predicate<String> in) {}

    /** The orders' biomes (BiomeWant): cactus and red sandstone, cocoa and jungle log, mangrove, acacia and cherry log. */
    static final List<Group> GROUPS = List.of(
            new Group("dry", BiomeLine.Aim.WARM, id -> id.equals("desert") || id.contains("badlands")),
            new Group("jungle", BiomeLine.Aim.WARM, id -> id.contains("jungle")),
            new Group("mangrove", BiomeLine.Aim.WARM, id -> id.equals("mangrove_swamp")),
            new Group("acacia", BiomeLine.Aim.WARM, id -> id.contains("savanna")),
            new Group("cherry", BiomeLine.Aim.MOUNTAIN, id -> id.equals("cherry_grove")));

    /** The warmer side of a line out {@code len} along (hx, hz): 1 right, -1 left. */
    interface Sider {
        int side(double hx, double hz, double len);

        /** P7c: 1 right, -1 left, the side of the strip that held more of the aim's land than none and than the other; 0
         * neither did (a line over cold land or sea). */
        default int lean(double hx, double hz, double len) {
            return 0;
        }
    }

    interface Build {
        List<double[]> path(double hx, double hz, Sider side);
    }

    /** A pattern steered in flight: at most {@code per500} degrees a 500 blocks; {@code signs}: P6b's neighbours first. */
    record Steer(double per500, boolean signs) {}

    record Pattern(String name, String what, double budget, Build build, Steer steer) {
        Pattern(String name, String what, double budget, Build build) {
            this(name, what, budget, build, null);
        }
    }

    /** Steered patterns: a bend every STEER_STEP blocks, read from the strip's last GRADIENT_TAIL (temperature) or SIGN_TAIL (signs). */
    static final double STEER_STEP = 250, GRADIENT_TAIL = 1000, SIGN_TAIL = 500;
    /** P6b: signs this near the line across count as on it (no bend). */
    static final double SIGN_ON_LINE = 32;

    static final List<Pattern> PATTERNS = List.of(
            new Pattern("P0", "one line (now)", BUDGET, (hx, hz, s) -> lines(hx, hz, OUT)),
            new Pattern("P1", "two lines, then 90 to the warmer side", BUDGET, (hx, hz, s) -> {
                double len = (BUDGET - 4 * SIDE) / 4;
                List<double[]> p = lines(hx, hz, len);
                double[] h = turn(hx, hz, 90 * s.side(hx, hz, len));
                outAndBack(p, h[0], h[1], len);
                return p;
            }),
            new Pattern("P2", "fan of three: 0, 60 warmer, 60 other", BUDGET, (hx, hz, s) -> fan(hx, hz, s, (BUDGET - 6 * SIDE) / 6)),
            new Pattern("P3a", "triangle, P0's out leg", BUDGET, (hx, hz, s) -> triangle(hx, hz, s, OUT, BUDGET)),
            new Pattern("P3b", "triangle, equal legs", BUDGET, (hx, hz, s) -> triangle(hx, hz, s, BUDGET / (2 + Math.sqrt(2)), BUDGET)),
            new Pattern("P4", "P0 on twice the budget", 2 * BUDGET, (hx, hz, s) -> lines(hx, hz, (2 * BUDGET - 2 * SIDE) / 2)),
            new Pattern("P5", "P2 on twice the budget", 2 * BUDGET, (hx, hz, s) -> fan(hx, hz, s, (2 * BUDGET - 6 * SIDE) / 6)),
            // P7 (13 Dec 2026, E1212-2105.2): a second whole P0 line from the base after the first saw nothing, on the next
            // day's rockets: the second at 180, at 90 to the warmer side, or (the critic's) at 90 to a side that held the aim's
            // land, else 180
            new Pattern("P7a", "P0, then a second P0 at 180", 2 * BUDGET, (hx, hz, s) -> {
                List<double[]> p = lines(hx, hz, OUT);
                outAndBack(p, -hx, -hz, OUT);
                return p;
            }),
            new Pattern("P7b", "P0, then a second P0 at 90 to the warmer side", 2 * BUDGET, (hx, hz, s) -> {
                List<double[]> p = lines(hx, hz, OUT);
                double[] h = turn(hx, hz, 90 * s.side(hx, hz, OUT));
                outAndBack(p, h[0], h[1], OUT);
                return p;
            }),
            new Pattern("P7c", "P0, then a second P0: 90 to a side with the aim's land, else 180", 2 * BUDGET, (hx, hz, s) -> {
                List<double[]> p = lines(hx, hz, OUT);
                int l = s.lean(hx, hz, OUT);
                double[] h = l == 0 ? new double[] {-hx, -hz} : turn(hx, hz, 90 * l);
                outAndBack(p, h[0], h[1], OUT);
                return p;
            }),
            new Pattern("P6", "steered by temperature, 30/500", BUDGET, null, new Steer(30, false)),
            new Pattern("P6b", "steered by signs, else temperature, 30/500", BUDGET, null, new Steer(30, true)),
            new Pattern("P6c", "steered by temperature, 60/500", BUDGET, null, new Steer(60, false)));

    record Base(String name, int x, int z, String set) {}

    /** The counts of one set of bases. */
    static final class Stats {
        int bases, flownN;
        final int[] ring = new int[GROUPS.size()], need = new int[GROUPS.size()];
        /** Some straight line from the base reaches: the nearest target within OUT + NEAR, or within P4's out + NEAR. */
        final int[][] ceil1 = new int[GROUPS.size()][NEAR.length], ceil2 = new int[GROUPS.size()][NEAR.length];
        final int[][][] hit = new int[PATTERNS.size()][GROUPS.size()][NEAR.length];
        /** P0's line on EVEN headings instead of BiomeLine's: the mean of them (a heading at random), and whether any reaches. */
        final double[][] even = new double[GROUPS.size()][NEAR.length];
        final int[][] evenBest = new int[GROUPS.size()][NEAR.length];
        final double[] flown = new double[PATTERNS.size()];
    }

    private Climate.Sampler sampler;
    private Climate.ParameterList<ResourceKey<Biome>> biomes;
    private RandomState random;
    private DensityFunction surface;
    private final Map<Long, String> cache = new HashMap<>();
    /** The temperature level (0-4, OverworldBiomeBuilder's bands) of a grid point, beside its biome. */
    private final Map<Long, Integer> levels = new HashMap<>();
    /** Per aim, the rings' columns that feed the steered patterns' gradient (x, z, value). */
    private final Map<BiomeLine.Aim, List<double[]>> ringValues = new HashMap<>();
    private int bx, bz;

    @Test
    public void patterns() throws Exception {
        String named = System.getProperty("searchPatterns", System.getenv("SEARCH_PATTERNS"));
        Path input = Path.of(named != null ? named : "build/search-patterns/input.txt");
        Assume.assumeTrue("no input for the search pattern dry check", Files.isRegularFile(input));
        List<Base> bases = load(input, 1);

        Map<String, Stats> sets = new LinkedHashMap<>();
        StringBuilder details = new StringBuilder("set\tbase\tx\tz\tgroup\trings\tnearest\theading");
        for (Pattern p : PATTERNS)
            details.append('\t').append(p.name()).append("@").append((int) NEAR[0]).append('\t').append(p.name()).append("@").append((int) NEAR[MAIN]);
        details.append('\n');
        long t0 = System.currentTimeMillis();
        for (Base b : bases) {
            Stats st = sets.computeIfAbsent(b.set(), k -> new Stats());
            base(b, st, details);
            System.out.println(b.name() + " done, " + (System.currentTimeMillis() - t0) / 1000 + " s");
        }

        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.ROOT, "Budget %d blocks flown (P4, P5 twice that), lines out-and-back with the back leg %d to the right; "
                + "view strip %d to each side; reached = the path within %s of a target column; rockets at %.0f a 1000 blocks.\n\n",
                (int) BUDGET, (int) SIDE, (int) VIEW, joined(), RATE * 1000));
        for (Map.Entry<String, Stats> e : sets.entrySet()) table(out, e.getKey(), e.getValue());
        out.append(String.format(Locale.ROOT, "%d bases in %d s\n", bases.size(), (System.currentTimeMillis() - t0) / 1000));
        System.out.println(out);
        Files.writeString(input.resolveSibling("table.md"), out.toString());
        Files.writeString(input.resolveSibling("details.tsv"), details.toString());
    }

    /** The world and the bases of the input file, with {@code times} as many random ones as it asks for (the first ones the same). */
    private List<Base> load(Path input, int times) throws Exception {
        Long seed = null;
        String[] draw = null;
        List<Base> bases = new ArrayList<>();
        for (String line : Files.readAllLines(input)) {
            String[] w = line.trim().split("\\s+");
            if (w[0].equals("seed")) seed = Long.parseLong(w[1]);
            else if (w[0].equals("base")) bases.add(new Base(w[1], Integer.parseInt(w[2]), Integer.parseInt(w[3]), w.length > 4 ? w[4] : "given"));
            else if (w[0].equals("random")) draw = w;
        }
        if (seed == null) throw new IllegalStateException("no seed in " + input);

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider lookup = VanillaRegistries.createWorldLookup();
        NoiseGeneratorSettings settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        random = RandomState.create(lookup.lookupOrThrow(Registries.NOISE), seed, settings);
        sampler = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
        surface = settings.aquifers().orElseThrow().surfaceLevel();
        biomes = MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD);

        if (draw != null) {
            int count = times * Integer.parseInt(draw[1]), x0 = Integer.parseInt(draw[2]), x1 = Integer.parseInt(draw[3]);
            int z0 = Integer.parseInt(draw[4]), z1 = Integer.parseInt(draw[5]);
            Random r = new Random(Long.parseLong(draw[6]));
            for (int k = 0; k < count; ) {
                int x = x0 + r.nextInt(x1 - x0 + 1), z = z0 + r.nextInt(z1 - z0 + 1);
                String id = biomeAt(x, z);
                if (BiomeLine.in(BiomeLine.Band.OCEAN, id) || id.endsWith("river")) continue;
                bases.add(new Base(String.format(Locale.ROOT, "r%03d", ++k), x, z, "random"));
            }
        }
        return bases;
    }

    /** rings: the outer radius of the rings the heading is read from; the first is what the flight has now. */
    static final int[] SEEN_OUT = {RING_OUT, 400, 300, 200};

    /**
     * What a shorter walk round the base costs the flight's heading: P0's line on the heading from rings out to each of
     * SEEN_OUT, on the same bases (no target column within RING_OUT, whatever the rings read). Four times the input's random
     * bases. To rings.md beside the input.
     */
    @Test
    public void rings() throws Exception {
        String named = System.getProperty("searchPatterns", System.getenv("SEARCH_PATTERNS"));
        Path input = Path.of(named != null ? named : "build/search-patterns/input.txt");
        Assume.assumeTrue("no input for the search pattern dry check", Files.isRegularFile(input));
        List<Base> bases = load(input, 4);
        int[] reach = {0, MAIN}, need = new int[GROUPS.size()];
        int[][][] hit = new int[SEEN_OUT.length][GROUPS.size()][reach.length], lost = new int[SEEN_OUT.length][GROUPS.size()][reach.length],
                won = new int[SEEN_OUT.length][GROUPS.size()][reach.length];
        long[] turned = new long[SEEN_OUT.length];
        int headings = 0;
        long t0 = System.currentTimeMillis();
        for (Base b : bases) {
            bx = b.x();
            bz = b.z();
            cache.clear();
            levels.clear();
            boolean[] rings = new boolean[GROUPS.size()];
            int n = RING_OUT / GRID;
            for (int i = -n; i <= n; i++)
                for (int j = -n; j <= n; j++)
                    if (GRID * Math.hypot(i, j) <= RING_OUT)
                        for (int g = 0; g < GROUPS.size(); g++) if (!rings[g] && GROUPS.get(g).in().test(at(i, j))) rings[g] = true;
            BiomeLine.Sums[] seen = new BiomeLine.Sums[SEEN_OUT.length];
            for (int k = 0; k < seen.length; k++) seen[k] = new BiomeLine.Sums();
            for (int x = Math.floorDiv(bx - RING_OUT, 16) * 16 + 8; x <= bx + RING_OUT; x += RING_STEP) {
                for (int z = Math.floorDiv(bz - RING_OUT, 16) * 16 + 8; z <= bz + RING_OUT; z += RING_STEP) {
                    double r = Math.hypot(x - bx, z - bz);
                    if (r < RING_IN || r > RING_OUT) continue;
                    String id = biomeAt(x, z);
                    if (BiomeLine.in(BiomeLine.Band.OCEAN, id)) continue;
                    for (int k = 0; k < seen.length; k++)
                        if (r <= SEEN_OUT[k]) for (int c = 0; c < 16; c++) seen[k].add(id, x + 0.5, z + 0.5);
                }
            }
            for (BiomeLine.Aim aim : List.of(BiomeLine.Aim.WARM, BiomeLine.Aim.MOUNTAIN)) {
                boolean[][][] got = new boolean[SEEN_OUT.length][GROUPS.size()][reach.length];
                double cx = bx + 0.5, cz = bz + 0.5;
                BiomeLine.Heading first = null;
                for (int k = 0; k < SEEN_OUT.length; k++) {
                    BiomeLine.Heading h = BiomeLine.heading(aim, cx, cz, cx + 300, cz, seen[k], true);
                    if (first == null) first = h;
                    turned[k] += Math.round(Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, h.dx() * first.dx() + h.dz() * first.dz())))));
                    List<double[]> path = lines(h.dx(), h.dz(), OUT);
                    List<int[]> near = near(path, NEAR[MAIN]);
                    for (int g = 0; g < GROUPS.size(); g++) {
                        if (rings[g] || GROUPS.get(g).aim() != aim) continue;
                        List<double[]> targets = new ArrayList<>();
                        for (int[] c : near) if (GROUPS.get(g).in().test(at(c[0], c[1]))) targets.add(new double[]{c[0] * GRID, c[1] * GRID});
                        for (int r = 0; r < reach.length; r++) got[k][g][r] = first(path, targets, NEAR[reach[r]]) >= 0;
                    }
                }
                headings++;
                for (int g = 0; g < GROUPS.size(); g++) {
                    if (rings[g] || GROUPS.get(g).aim() != aim) continue;
                    need[g]++;
                    for (int k = 0; k < SEEN_OUT.length; k++)
                        for (int r = 0; r < reach.length; r++) {
                            if (got[k][g][r]) hit[k][g][r]++;
                            if (got[0][g][r] && !got[k][g][r]) lost[k][g][r]++;
                            if (!got[0][g][r] && got[k][g][r]) won[k][g][r]++;
                        }
                }
            }
        }
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%d bases; per radius and group: lines that pass a target within %d / %d, of the cases with none within %d\n\n",
                bases.size(), (int) NEAR[0], (int) NEAR[MAIN], RING_OUT));
        for (int k = 0; k < SEEN_OUT.length; k++) {
            int all = 0;
            int[] h = new int[reach.length], l = new int[reach.length], w = new int[reach.length];
            out.append("rings to ").append(SEEN_OUT[k]).append(':');
            for (int g = 0; g < GROUPS.size(); g++) {
                out.append(String.format(Locale.ROOT, " %s %d/%d of %d;", GROUPS.get(g).name(), hit[k][g][0], hit[k][g][1], need[g]));
                all += need[g];
                for (int r = 0; r < reach.length; r++) {
                    h[r] += hit[k][g][r];
                    l[r] += lost[k][g][r];
                    w[r] += won[k][g][r];
                }
            }
            out.append(String.format(Locale.ROOT, " all %.1f%% / %.1f%% of %d; against the first: lost %d won %d / lost %d won %d; heading turned %.0f deg on average\n",
                    100.0 * h[0] / all, 100.0 * h[1] / all, all, l[0], w[0], l[1], w[1], (double) turned[k] / headings));
        }
        out.append((System.currentTimeMillis() - t0) / 1000).append(" s\n");
        System.out.println(out);
        Files.writeString(input.resolveSibling("rings.md"), out.toString());
    }

    static String joined() {
        StringBuilder s = new StringBuilder();
        for (int r = 0; r < NEAR.length; r++) s.append(r == 0 ? "" : r == NEAR.length - 1 ? " or " : ", ").append((int) NEAR[r]);
        return s.toString();
    }

    void base(Base b, Stats st, StringBuilder details) {
        bx = b.x();
        bz = b.z();
        cache.clear();
        levels.clear();
        ringValues.clear();
        st.bases++;
        double cx = bx + 0.5, cz = bz + 0.5;
        BiomeLine.Sums seen = new BiomeLine.Sums();
        for (int x = Math.floorDiv(bx - RING_OUT, 16) * 16 + 8; x <= bx + RING_OUT; x += RING_STEP) {
            for (int z = Math.floorDiv(bz - RING_OUT, 16) * 16 + 8; z <= bz + RING_OUT; z += RING_STEP) {
                double r = Math.hypot(x - bx, z - bz);
                if (r < RING_IN || r > RING_OUT) continue;
                String id = biomeAt(x, z);
                if (BiomeLine.in(BiomeLine.Band.OCEAN, id)) continue;
                for (int k = 0; k < 16; k++) seen.add(id, x + 0.5, z + 0.5);
            }
        }

        // the nearest target column per group, and whether the rings hold one
        double[] nearest = new double[GROUPS.size()];
        boolean[] rings = new boolean[GROUPS.size()];
        java.util.Arrays.fill(nearest, Double.MAX_VALUE);
        int n = SEARCH / GRID, far = FAR / GRID, coarse = FAR_STEP / GRID;
        for (int i = -far; i <= far; i++) {
            for (int j = -far; j <= far; j++) {
                int r2 = i * i + j * j;
                if (r2 > far * far || r2 > n * n && (i % coarse != 0 || j % coarse != 0)) continue;
                double d = GRID * Math.sqrt(r2);
                String id = null;
                for (int g = 0; g < GROUPS.size(); g++) {
                    if (d >= nearest[g]) continue;
                    if (id == null) id = at(i, j);
                    if (GROUPS.get(g).in().test(id)) {
                        nearest[g] = d;
                        if (d <= RING_OUT) rings[g] = true;
                    }
                }
            }
        }

        Map<BiomeLine.Aim, BiomeLine.Heading> headings = new HashMap<>();
        Map<String, List<double[]>> paths = new HashMap<>();
        Map<String, List<int[]>> nearPath = new HashMap<>();
        for (int g = 0; g < GROUPS.size(); g++) {
            Group group = GROUPS.get(g);
            BiomeLine.Heading h = headings.computeIfAbsent(group.aim(), a -> BiomeLine.heading(a, cx, cz, cx + 300, cz, seen, true));
            details.append(String.format(Locale.ROOT, "%s\t%s\t%d\t%d\t%s\t%d\t%s\t%d %s", b.set(), b.name(), bx, bz, group.name(), rings[g] ? 1 : 0,
                    nearest[g] == Double.MAX_VALUE ? "none" : String.valueOf(Math.round(nearest[g])), h.yaw(), h.bent()));
            if (rings[g]) {
                st.ring[g]++;
                details.append("\trings".repeat(2 * PATTERNS.size())).append('\n');
                continue;
            }
            st.need[g]++;
            for (int r = 0; r < NEAR.length; r++) {
                if (nearest[g] <= OUT + NEAR[r]) st.ceil1[g][r]++;
                if (nearest[g] <= (2 * BUDGET - 2 * SIDE) / 2 + NEAR[r]) st.ceil2[g][r]++;
            }
            Sider sider = new Sider() {
                @Override
                public int side(double hx, double hz, double len) {
                    return BiomeSearchPatternDryCheck.this.side(group.aim(), hx, hz, len);
                }

                @Override
                public int lean(double hx, double hz, double len) {
                    return BiomeSearchPatternDryCheck.this.lean(group.aim(), hx, hz, len);
                }
            };
            for (int p = 0; p < PATTERNS.size(); p++) {
                String key = p + " " + group.aim();
                Pattern pattern = PATTERNS.get(p);
                // a steered path differs per group (P6b's signs): laid out each time; the others once per aim
                List<double[]> path = pattern.steer() != null ? steered(group, h.dx(), h.dz(), pattern.steer())
                        : paths.computeIfAbsent(key, k -> pattern.build().path(h.dx(), h.dz(), sider));
                List<int[]> near = pattern.steer() != null ? near(path, NEAR[NEAR.length - 1])
                        : nearPath.computeIfAbsent(key, k -> near(path, NEAR[NEAR.length - 1]));
                List<double[]> targets = new ArrayList<>();
                for (int[] c : near) if (group.in().test(at(c[0], c[1]))) targets.add(new double[]{c[0] * GRID, c[1] * GRID});
                double main = -1, view = -1;
                for (int r = 0; r < NEAR.length; r++) {
                    double s = first(path, targets, NEAR[r]);
                    if (s >= 0) st.hit[p][g][r]++;
                    if (r == MAIN) main = s;
                    if (r == 0) view = s;
                }
                double[] there = main >= 0 ? pointAt(path, main) : null;
                st.flown[p] += there != null ? main + Math.hypot(there[0], there[1]) : length(path);
                details.append('\t').append(view >= 0 ? String.valueOf(Math.round(view)) : "no")
                        .append('\t').append(main >= 0 ? String.valueOf(Math.round(main)) : "no");
            }
            boolean[] any = new boolean[NEAR.length];
            for (int k = 0; k < EVEN; k++) {
                String key = "even " + k;
                double ang = 2 * Math.PI * k / EVEN;
                List<double[]> path = paths.computeIfAbsent(key, x -> lines(Math.cos(ang), Math.sin(ang), OUT));
                List<int[]> near = nearPath.computeIfAbsent(key, x -> near(path, NEAR[NEAR.length - 1]));
                List<double[]> targets = new ArrayList<>();
                for (int[] c : near) if (group.in().test(at(c[0], c[1]))) targets.add(new double[]{c[0] * GRID, c[1] * GRID});
                for (int r = 0; r < NEAR.length; r++) {
                    if (first(path, targets, NEAR[r]) < 0) continue;
                    st.even[g][r] += 1.0 / EVEN;
                    any[r] = true;
                }
            }
            for (int r = 0; r < NEAR.length; r++) if (any[r]) st.evenBest[g][r]++;
            st.flownN++;
            details.append('\n');
        }
    }

    void table(StringBuilder out, String set, Stats st) {
        out.append("## ").append(set).append(" (").append(st.bases).append(" bases)\n\n");
        out.append("Rings hold one (of ").append(st.bases).append("):");
        for (int g = 0; g < GROUPS.size(); g++) out.append(' ').append(GROUPS.get(g).name()).append(' ').append(st.ring[g]);
        out.append(". The rest need the flight (n below). A group's cell: reached at ").append((int) NEAR[MAIN]).append(" (at ")
                .append((int) NEAR[1]).append("-").append((int) NEAR[3]).append(").\n\n");
        out.append("| pattern | budget (rockets) |");
        for (int g = 0; g < GROUPS.size(); g++) out.append(' ').append(GROUPS.get(g).name()).append(" n=").append(st.need[g]).append(" |");
        for (double r : NEAR) out.append(" all @").append((int) r).append(" |");
        out.append(" mean flown (rockets) |\n|---|---|");
        out.append("---|".repeat(GROUPS.size() + NEAR.length + 1)).append('\n');
        for (int p = 0; p < PATTERNS.size(); p++) {
            Pattern pt = PATTERNS.get(p);
            out.append(String.format(Locale.ROOT, "| %s %s | %d (%d) |", pt.name(), pt.what(), Math.round(pt.budget()), Math.round(pt.budget() * RATE)));
            row(out, st, st.hit[p]);
            double mean = st.flownN == 0 ? 0 : st.flown[p] / st.flownN;
            out.append(String.format(Locale.ROOT, " %d (%d) |\n", Math.round(mean), Math.round(mean * RATE)));
        }
        out.append(String.format(Locale.ROOT, "| P0 on a heading at random (mean of %d even) | %d (%d) |", EVEN, Math.round(BUDGET), Math.round(BUDGET * RATE)));
        row(out, st, st.even);
        out.append(" - |\n");
        out.append(String.format(Locale.ROOT, "| P0 on the best of %d even headings | %d (%d) |", EVEN, Math.round(BUDGET), Math.round(BUDGET * RATE)));
        row(out, st, st.evenBest);
        out.append(" - |\n");
        out.append(String.format(Locale.ROOT, "| ceiling: some straight line %d out | - |", (int) OUT));
        row(out, st, st.ceil1);
        out.append(" - |\n");
        out.append(String.format(Locale.ROOT, "| ceiling: some straight line %d out | - |", (int) ((2 * BUDGET - 2 * SIDE) / 2)));
        row(out, st, st.ceil2);
        out.append(" - |\n\n");
    }

    static void row(StringBuilder out, Stats st, int[][] hits) {
        double[][] d = new double[hits.length][];
        for (int g = 0; g < hits.length; g++) d[g] = java.util.Arrays.stream(hits[g]).asDoubleStream().toArray();
        row(out, st, d);
    }

    static void row(StringBuilder out, Stats st, double[][] hits) {
        double[] all = new double[NEAR.length];
        int needAll = 0;
        for (int g = 0; g < GROUPS.size(); g++) {
            out.append(String.format(Locale.ROOT, " %s (%s-%s) |", num(hits[g][MAIN]), num(hits[g][1]), num(hits[g][3])));
            for (int r = 0; r < NEAR.length; r++) all[r] += hits[g][r];
            needAll += st.need[g];
        }
        for (int r = 0; r < NEAR.length; r++)
            out.append(String.format(Locale.ROOT, " %s/%d %.0f%% |", num(all[r]), needAll, needAll == 0 ? 0 : 100.0 * all[r] / needAll));
    }

    static String num(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-9 ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }

    /** The biome a player sees at the top of column (x, z), as in BiomeHeadingDryCheck. */
    String biomeAt(int x, int z) {
        int y = Math.max((int) Math.floor(random.sampleBlockValueUncached(surface, x, 0, z)), 63);
        return biomes.findValue(sampler.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z))).identifier().getPath();
    }

    /** The biome at grid point (i, j) round the base, looked up once. */
    String at(int i, int j) {
        long key = ((long) i << 32) ^ (j & 0xffffffffL);
        String id = cache.get(key);
        if (id == null) {
            int x = bx + i * GRID, z = bz + j * GRID;
            int y = Math.max((int) Math.floor(random.sampleBlockValueUncached(surface, x, 0, z)), 63);
            Climate.TargetPoint t = sampler.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
            id = biomes.findValue(t).identifier().getPath();
            long c = t.temperature();
            cache.put(key, id);
            levels.put(key, c < -4500 ? 0 : c < -1500 ? 1 : c < 2000 ? 2 : c < 5500 ? 3 : 4);
        }
        return id;
    }

    int level(int i, int j) {
        at(i, j);
        return levels.get(((long) i << 32) ^ (j & 0xffffffffL));
    }

    /** What a column adds to the steered gradient: its fixed temperature level (warm), or mountain 1 / ocean -1 (cherry). */
    static Double value(BiomeLine.Aim aim, String id) {
        if (aim == BiomeLine.Aim.MOUNTAIN)
            return BiomeLine.in(BiomeLine.Band.MOUNTAIN, id) ? 1.0 : BiomeLine.in(BiomeLine.Band.OCEAN, id) ? -1.0 : 0.0;
        Integer l = BiomeHeadingDryCheck.LEVEL.get(id);
        return l == null ? null : l.doubleValue();
    }

    /** P6b's signs: the order's own biomes, and the neighbours they lie beside. */
    boolean sign(Group g, int i, int j) {
        String id = at(i, j);
        if (g.in().test(id)) return true;
        return switch (g.name()) {
            case "dry" -> id.equals("savanna") || id.equals("windswept_savanna") || id.equals("plains") && level(i, j) == 3;
            case "mangrove" -> id.equals("swamp");
            case "cherry" -> id.equals("meadow");
            default -> false;
        };
    }

    /**
     * A steered pattern's path: out OUT from the base in STEER_STEP pieces, from (hx, hz); after each piece the heading
     * turns toward what the strip saw, by at most the steer's rate, and never toward the base; then straight home.
     */
    List<double[]> steered(Group group, double hx, double hz, Steer steer) {
        List<double[]> p = new ArrayList<>();
        p.add(new double[]{0, 0});
        double x = 0, z = 0, flown = 0, max = Math.toRadians(steer.per500() * STEER_STEP / 500);
        List<double[]> rings = ringValues.computeIfAbsent(group.aim(), a -> {
            List<double[]> out = new ArrayList<>();
            int n = RING_OUT / GRID + 1;
            for (int i = -n; i <= n; i++) {
                for (int j = -n; j <= n; j++) {
                    double r = GRID * Math.hypot(i, j);
                    if (r < RING_IN || r > RING_OUT) continue;
                    Double v = value(a, at(i, j));
                    if (v != null) out.add(new double[]{i * GRID, j * GRID, v});
                }
            }
            return out;
        });
        while (flown < OUT - 1e-9) {
            double step = Math.min(STEER_STEP, OUT - flown);
            x += hx * step;
            z += hz * step;
            flown += step;
            p.add(new double[]{x, z});
            if (flown >= OUT - 1e-9) break;
            double want = Double.NaN;
            if (steer.signs()) {
                // the signs' middle across the line through where the flight is: a side, or on the line
                double nx = -hz, nz = hx, across = 0;
                int n = 0;
                for (int[] c : near(tail(p, SIGN_TAIL), VIEW)) {
                    if (!sign(group, c[0], c[1])) continue;
                    across += (c[0] * GRID - x) * nx + (c[1] * GRID - z) * nz;
                    n++;
                }
                if (n > 0) want = Math.abs(across / n) < SIGN_ON_LINE ? 0 : Math.copySign(Math.PI / 2, across);
            }
            if (Double.isNaN(want)) {
                List<double[]> pts = new ArrayList<>(rings);
                for (int[] c : near(tail(p, GRADIENT_TAIL), VIEW)) {
                    Double v = value(group.aim(), at(c[0], c[1]));
                    if (v != null) pts.add(new double[]{c[0] * GRID, c[1] * GRID, v});
                }
                BiomeHeadingDryCheck.Gradient g = BiomeHeadingDryCheck.gradient(pts);
                if (g.n >= 3 && (g.hx != 0 || g.hz != 0) && g.change >= BiomeHeadingDryCheck.CHANGE_MIN) {
                    double d = Math.atan2(-g.hx, g.hz) - Math.atan2(-hx, hz);
                    want = Math.atan2(Math.sin(d), Math.cos(d));
                }
            }
            if (Double.isNaN(want) || want == 0) continue;
            double[] h = turn(hx, hz, Math.toDegrees(Math.max(-max, Math.min(max, want))));
            // never toward the base: at most square to the line from it
            double len = Math.hypot(x, z), rx = x / len, rz = z / len;
            if (h[0] * rx + h[1] * rz < 0) {
                double sx = -rz, sz = rx, k = h[0] * sx + h[1] * sz >= 0 ? 1 : -1;
                h = new double[]{sx * k, sz * k};
            }
            hx = h[0];
            hz = h[1];
        }
        p.add(new double[]{0, 0});
        return p;
    }

    /** The path's last {@code len} blocks. */
    static List<double[]> tail(List<double[]> path, double len) {
        List<double[]> out = new ArrayList<>();
        out.add(path.get(path.size() - 1));
        for (int k = path.size() - 1; k > 0 && len > 0; k--) {
            double[] a = path.get(k - 1), b = path.get(k);
            double l = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (l >= len) {
                out.add(0, new double[]{b[0] + (a[0] - b[0]) * len / l, b[1] + (a[1] - b[1]) * len / l});
                break;
            }
            out.add(0, a);
            len -= l;
        }
        return out;
    }

    /** The warmer side of the out leg's strip: 1 right, -1 left (ties right). */
    int side(BiomeLine.Aim aim, double hx, double hz, double len) {
        long[] lr = strip(aim, hx, hz, len);
        return lr[0] > lr[1] ? -1 : 1;
    }

    /** P7c's side (Sider.lean): the side whose half of the strip scored above zero and above the other, else 0. */
    int lean(BiomeLine.Aim aim, double hx, double hz, double len) {
        long[] lr = strip(aim, hx, hz, len);
        if (Math.max(lr[0], lr[1]) <= 0) return 0;
        return lr[0] > lr[1] ? -1 : 1;
    }

    /** The two halves of a line's strip ({left, right}), each scored by the aim's land minus its opposite (side). */
    long[] strip(BiomeLine.Aim aim, double hx, double hz, double len) {
        double nx = -hz, nz = hx;
        long left = 0, right = 0;
        double[] xs = {nx * VIEW, -nx * VIEW, hx * len + nx * VIEW, hx * len - nx * VIEW};
        double[] zs = {nz * VIEW, -nz * VIEW, hz * len + nz * VIEW, hz * len - nz * VIEW};
        int i0 = (int) Math.floor(min(xs) / GRID), i1 = (int) Math.ceil(max(xs) / GRID);
        int j0 = (int) Math.floor(min(zs) / GRID), j1 = (int) Math.ceil(max(zs) / GRID);
        for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
                double x = i * GRID, z = j * GRID, u = x * hx + z * hz, v = x * nx + z * nz;
                if (u < 0 || u > len || Math.abs(v) > VIEW || Math.abs(v) < 1e-6) continue;
                String id = at(i, j);
                int w = aim == BiomeLine.Aim.MOUNTAIN
                        ? (BiomeLine.in(BiomeLine.Band.MOUNTAIN, id) ? 1 : 0) - (BiomeLine.in(BiomeLine.Band.OCEAN, id) ? 1 : 0)
                        : (BiomeLine.in(BiomeLine.Band.WARM_LAND, id) ? 1 : 0) - (BiomeLine.in(BiomeLine.Band.COLD, id) ? 1 : 0);
                if (v > 0) right += w;
                else left += w;
            }
        }
        return new long[] {left, right};
    }

    /** The grid points within r of the path. */
    static List<int[]> near(List<double[]> path, double r) {
        Set<Long> seen = new HashSet<>();
        List<int[]> out = new ArrayList<>();
        for (int k = 0; k + 1 < path.size(); k++) {
            double[] a = path.get(k), b = path.get(k + 1);
            int i0 = (int) Math.floor((Math.min(a[0], b[0]) - r) / GRID), i1 = (int) Math.ceil((Math.max(a[0], b[0]) + r) / GRID);
            int j0 = (int) Math.floor((Math.min(a[1], b[1]) - r) / GRID), j1 = (int) Math.ceil((Math.max(a[1], b[1]) + r) / GRID);
            for (int i = i0; i <= i1; i++) {
                for (int j = j0; j <= j1; j++) {
                    if (segmentDistance(i * GRID, j * GRID, a, b) > r) continue;
                    if (seen.add(((long) i << 32) ^ (j & 0xffffffffL))) out.add(new int[]{i, j});
                }
            }
        }
        return out;
    }

    static double segmentDistance(double x, double z, double[] a, double[] b) {
        double dx = b[0] - a[0], dz = b[1] - a[1], l2 = dx * dx + dz * dz;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
        return Math.hypot(x - a[0] - t * dx, z - a[1] - t * dz);
    }

    /** The path's first arc length within r of a target, or -1. */
    static double first(List<double[]> path, List<double[]> targets, double r) {
        double cum = 0;
        for (int k = 0; k + 1 < path.size(); k++) {
            double[] a = path.get(k), b = path.get(k + 1);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (len < 1e-9) continue;
            double dx = (b[0] - a[0]) / len, dz = (b[1] - a[1]) / len, best = Double.MAX_VALUE;
            for (double[] t : targets) {
                double tx = t[0] - a[0], tz = t[1] - a[1], along = tx * dx + tz * dz, off2 = tx * tx + tz * tz - along * along;
                if (off2 > r * r) continue;
                double h = Math.sqrt(Math.max(0, r * r - off2)), lo = Math.max(0, along - h), hi = Math.min(len, along + h);
                if (lo <= hi) best = Math.min(best, lo);
            }
            if (best < Double.MAX_VALUE) return cum + best;
            cum += len;
        }
        return -1;
    }

    static double[] pointAt(List<double[]> path, double s) {
        for (int k = 0; k + 1 < path.size(); k++) {
            double[] a = path.get(k), b = path.get(k + 1);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (s <= len) return len < 1e-9 ? a : new double[]{a[0] + (b[0] - a[0]) * s / len, a[1] + (b[1] - a[1]) * s / len};
            s -= len;
        }
        return path.get(path.size() - 1);
    }

    static double length(List<double[]> path) {
        double l = 0;
        for (int k = 0; k + 1 < path.size(); k++) l += Math.hypot(path.get(k + 1)[0] - path.get(k)[0], path.get(k + 1)[1] - path.get(k)[1]);
        return l;
    }

    static List<double[]> lines(double hx, double hz, double len) {
        List<double[]> p = new ArrayList<>();
        p.add(new double[]{0, 0});
        outAndBack(p, hx, hz, len);
        return p;
    }

    /** One line from the base as FlyLine flies it: out, SIDE to the right, back abreast of the base, and SIDE to it. */
    static void outAndBack(List<double[]> p, double hx, double hz, double len) {
        double nx = -hz, nz = hx;
        p.add(new double[]{hx * len, hz * len});
        p.add(new double[]{hx * len + nx * SIDE, hz * len + nz * SIDE});
        p.add(new double[]{nx * SIDE, nz * SIDE});
        p.add(new double[]{0, 0});
    }

    static List<double[]> fan(double hx, double hz, Sider s, double len) {
        List<double[]> p = lines(hx, hz, len);
        int side = s.side(hx, hz, len);
        double[] a = turn(hx, hz, 60 * side), b = turn(hx, hz, -60 * side);
        outAndBack(p, a[0], a[1], len);
        outAndBack(p, b[0], b[1], len);
        return p;
    }

    /** Out {@code out} on the heading, a right angle to the warmer side for what the budget leaves, home straight. */
    static List<double[]> triangle(double hx, double hz, Sider s, double out, double budget) {
        double rest = budget - out, across = (rest * rest - out * out) / (2 * rest);
        int side = s.side(hx, hz, out);
        double nx = -hz * side, nz = hx * side;
        List<double[]> p = new ArrayList<>();
        p.add(new double[]{0, 0});
        p.add(new double[]{hx * out, hz * out});
        p.add(new double[]{hx * out + nx * across, hz * out + nz * across});
        p.add(new double[]{0, 0});
        return p;
    }

    /** The heading turned by {@code deg} as the game's yaw counts (positive to the right). */
    static double[] turn(double hx, double hz, double deg) {
        double y = Math.atan2(-hx, hz) + Math.toRadians(deg);
        return new double[]{-Math.sin(y), Math.cos(y)};
    }

    static double min(double[] v) {
        double m = v[0];
        for (double d : v) m = Math.min(m, d);
        return m;
    }

    static double max(double[] v) {
        double m = v[0];
        for (double d : v) m = Math.max(m, d);
        return m;
    }
}
