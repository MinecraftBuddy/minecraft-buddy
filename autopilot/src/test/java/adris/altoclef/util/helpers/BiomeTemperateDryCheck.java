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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

/**
 * A dry check, offline, of the heading of a flight to a biome of the temperate band: the flower forest (tulips, lilies of the
 * valley; temperature level 2 of OverworldBiomeBuilder's 0 to 4, its lowest humidity) and the meadow (allium grows in both).
 * BiomeLine.aim gives them OUTWARD, so the line goes wherever the buddy happens to stand; a smoke flew one 3500 blocks into
 * the snow. Compared on the same bases, over the cases whose rings (RING_IN to RING_OUT round the base) hold none:
 * <ul>
 * <li>out: straight outward, the mean of EVEN even headings (the side depends on where the buddy stands);</li>
 * <li>leave: away from the middle of the cold or of the warm land seen, whichever has more columns; outward with neither;</li>
 * <li>level: up the fitted temperature slope when the fixed-level columns' mean lies under 1.5, down it over 2.5; else leave;</li>
 * <li>seen: toward the middle of the level 2 columns seen; else leave;</li>
 * <li>mountain: BiomeLine's heading for cherry (toward the mountains, away from the sea), for the meadow.</li>
 * </ul>
 * A case is reached when the line (LINE out, SIDE to the right, back) passes within NEAR of a target column on a GRID grid.
 * <p>
 * Run only when asked, as BiomeHeadingDryCheck: input in build/temperate-drycheck/input.txt (or the environment variable
 * TEMPERATE_DRYCHECK), lines {@code seed <long>}, {@code base <name> <x> <z>} and {@code random <n> <x0> <x1> <z0> <z1> <seed>};
 * the table goes to stdout and to table.md beside it.
 */
public class BiomeTemperateDryCheck {
    static final int RING_IN = 100, RING_OUT = 600, RING_STEP = 16, GRID = 32, EVEN = 8;
    static final double LINE = 3600, SIDE = 200;
    static final double[] NEAR = {128, 200, 300};
    static final String[] RULES = {"out (now)", "leave", "level", "seen", "mountain"};

    static final Map<String, Predicate<String>> GROUPS = new LinkedHashMap<>();

    static {
        GROUPS.put("flower forest", id -> id.equals("flower_forest"));
        GROUPS.put("meadow", id -> id.equals("meadow"));
        GROUPS.put("either", id -> id.equals("flower_forest") || id.equals("meadow"));
    }

    private Climate.Sampler sampler;
    private Climate.ParameterList<ResourceKey<Biome>> biomes;
    private RandomState random;
    private DensityFunction surface;
    private long seed;

    /** Per group, rule and distance: the sum and the sum of squares of (rule's hit minus outward's mean), and the hits. */
    private final double[][][] hit = new double[3][RULES.length][NEAR.length], diff = new double[3][RULES.length][NEAR.length],
            sq = new double[3][RULES.length][NEAR.length];
    private final int[] need = new int[3], ring = new int[3];
    private final int[][] bent = new int[3][RULES.length];

    @Test
    public void temperate() throws Exception {
        String named = System.getenv("TEMPERATE_DRYCHECK");
        Path input = Path.of(named != null ? named : "build/temperate-drycheck/input.txt");
        Assume.assumeTrue("no input for the temperate dry check", Files.isRegularFile(input));
        List<int[]> bases = open(input);
        long t0 = System.currentTimeMillis();
        for (int[] b : bases) base(b[0], b[1]);

        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.ROOT, "%d bases, %d s. Reached by the line (%.0f out, %.0f right, back) at %s blocks; the gain is against outward's mean of %d "
                + "headings, per case, with its standard error.\n\n| biome | cases (rings hold one) | rule | cases it bends | @128 | @200 | @300 | gain @128 | gain @300 |\n"
                + "|---|---|---|---|---|---|---|---|---|\n", bases.size(), (System.currentTimeMillis() - t0) / 1000, LINE, SIDE, "128, 200, 300", EVEN));
        int g = 0;
        for (String name : GROUPS.keySet()) {
            int n = need[g];
            for (int r = 0; r < RULES.length && n > 0; r++)
                out.append(String.format(Locale.ROOT, "| %s | %d (%d) | %s | %d | %.0f%% | %.0f%% | %.0f%% | %s | %s |\n", name, n, ring[g], RULES[r], bent[g][r],
                        100 * hit[g][r][0] / n, 100 * hit[g][r][1] / n, 100 * hit[g][r][2] / n, gain(g, r, 0), gain(g, r, 2)));
            g++;
        }
        System.out.println(out);
        Files.writeString(input.resolveSibling("table.md"), out.toString());
    }

    /** The seed's biome source, and the bases of the input: given, and drawn on land. */
    private List<int[]> open(Path input) throws Exception {
        Long read = null;
        String[] draw = null;
        List<int[]> bases = new ArrayList<>();
        for (String line : Files.readAllLines(input)) {
            String[] w = line.trim().split("\\s+");
            if (w[0].equals("seed")) read = Long.parseLong(w[1]);
            else if (w[0].equals("base")) bases.add(new int[]{Integer.parseInt(w[2]), Integer.parseInt(w[3])});
            else if (w[0].equals("random")) draw = w;
        }
        if (read == null) throw new IllegalStateException("no seed in " + input);

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider lookup = VanillaRegistries.createWorldLookup();
        NoiseGeneratorSettings settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        random = RandomState.create(lookup.lookupOrThrow(Registries.NOISE), seed = read, settings);
        sampler = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
        surface = settings.aquifers().orElseThrow().surfaceLevel();
        biomes = MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD);

        if (draw != null) {
            int count = Integer.parseInt(draw[1]), x0 = Integer.parseInt(draw[2]), x1 = Integer.parseInt(draw[3]);
            int z0 = Integer.parseInt(draw[4]), z1 = Integer.parseInt(draw[5]);
            Random r = new Random(Long.parseLong(draw[6]));
            for (int k = 0; k < count; ) {
                int x = x0 + r.nextInt(x1 - x0 + 1), z = z0 + r.nextInt(z1 - z0 + 1);
                String id = biomeAt(x, z);
                if (BiomeLine.in(BiomeLine.Band.OCEAN, id) || id.endsWith("river")) continue;
                bases.add(new int[]{x, z});
                k++;
            }
        }
        return bases;
    }

    // ---------- villages: a flight for wheat and hay ----------

    /** Where a village may start (BiomeTagsProvider's HAS_VILLAGE_*, 26.3). */
    static final java.util.Set<String> VILLAGE = java.util.Set.of("plains", "meadow", "desert", "savanna", "snowy_plains", "taiga");
    /** StructureSets.VILLAGES: one try a SPACING by SPACING chunks, in its first SPACING - SEPARATION of each side. */
    static final int SPACING = 34, SEPARATION = 8, SALT = 10387312;
    /** A village's middle this near the line: the view to either side (128), and its fields some way out of the middle. */
    static final double[] VILLAGE_NEAR = {96, 128, 160};
    static final String[] VILLAGE_RULES = {"a heading at random (mean of 8)", "away from the sea seen", "toward the village land seen", "the best of 8"};

    /**
     * Ripe wheat and hay stand in villages alone; the wander that looks for them goes round the base on foot. How often one
     * line of the biome flight passes a village, over the bases with none within RING_OUT, and how far the nearest one is.
     * Whether a village there has a wheat field is not read (its pieces are not laid out here).
     */
    @Test
    public void villages() throws Exception {
        String named = System.getenv("TEMPERATE_DRYCHECK");
        Path input = Path.of(named != null ? named : "build/temperate-drycheck/input.txt");
        Assume.assumeTrue("no input for the village dry check", Files.isRegularFile(input));
        List<int[]> bases = open(input);
        double[][] got = new double[VILLAGE_RULES.length][VILLAGE_NEAR.length];
        int[] bends = new int[VILLAGE_RULES.length];
        List<Double> nearest = new ArrayList<>(), along = new ArrayList<>();
        int need = 0, ring = 0;
        for (int[] b : bases) {
            List<double[]> at = new ArrayList<>();
            double best = Double.MAX_VALUE;
            int r = 1 + (int) (2 * LINE / (SPACING * 16));
            for (int i = -r; i <= r; i++) {
                for (int j = -r; j <= r; j++) {
                    int gx = Math.floorDiv(Math.floorDiv(b[0], 16), SPACING) + i, gz = Math.floorDiv(Math.floorDiv(b[1], 16), SPACING) + j;
                    net.minecraft.world.level.levelgen.WorldgenRandom rnd = new net.minecraft.world.level.levelgen.WorldgenRandom(
                            new net.minecraft.world.level.levelgen.LegacyRandomSource(0L));
                    rnd.setLargeFeatureWithSalt(seed, gx, gz, SALT);
                    int x = (gx * SPACING + rnd.nextInt(SPACING - SEPARATION)) * 16, z = (gz * SPACING + rnd.nextInt(SPACING - SEPARATION)) * 16;
                    if (!VILLAGE.contains(biomeAt(x, z))) continue;
                    double[] t = {x - b[0], z - b[1]};
                    at.add(t);
                    best = Math.min(best, Math.hypot(t[0], t[1]));
                }
            }
            nearest.add(best);
            if (best <= RING_OUT) {
                ring++;
                continue;
            }
            need++;
            BiomeLine.Sums seen = new BiomeLine.Sums();
            double lx = 0, lz = 0;
            int land = 0;
            for (int x = Math.floorDiv(b[0] - RING_OUT, 16) * 16 + 8; x <= b[0] + RING_OUT; x += RING_STEP) {
                for (int z = Math.floorDiv(b[1] - RING_OUT, 16) * 16 + 8; z <= b[1] + RING_OUT; z += RING_STEP) {
                    double d = Math.hypot(x - b[0], z - b[1]);
                    if (d < RING_IN || d > RING_OUT) continue;
                    String id = biomeAt(x, z);
                    for (int k = 0; k < 16; k++) seen.add(id, x + 0.5, z + 0.5);
                    if (!VILLAGE.contains(id)) continue;
                    lx += x - b[0];
                    lz += z - b[1];
                    land++;
                }
            }
            double[] sea = seen.toward(BiomeLine.Band.OCEAN, b[0], b[1]);
            double ll = land == 0 ? 0 : Math.hypot(lx / land, lz / land);
            double[][] h = {null, sea == null ? null : new double[]{-sea[0], -sea[1]},
                    ll < BiomeLine.MIN_PULL ? null : new double[]{lx / land / ll, lz / land / ll}, null};
            for (int d = 0; d < VILLAGE_NEAR.length; d++) {
                double even = 0;
                for (int k = 0; k < EVEN; k++) {
                    double hx = Math.cos(2 * Math.PI * k / EVEN), hz = Math.sin(2 * Math.PI * k / EVEN);
                    if (!reach(hx, hz, at, VILLAGE_NEAR[d])) continue;
                    even += 1.0 / EVEN;
                    if (d != 1) continue;
                    double first = Double.MAX_VALUE;
                    for (double[] t : at) if (reach(hx, hz, List.of(t), VILLAGE_NEAR[d])) first = Math.min(first, Math.max(0, t[0] * hx + t[1] * hz));
                    along.add(first);
                }
                for (int k = 0; k < h.length; k++) {
                    if (d == 0 && h[k] != null) bends[k]++;
                    got[k][d] += k == 3 ? (even > 0 ? 1 : 0) : h[k] == null ? even : reach(h[k][0], h[k][1], at, VILLAGE_NEAR[d]) ? 1 : 0;
                }
            }
        }
        java.util.Collections.sort(nearest);
        java.util.Collections.sort(along);
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%d bases, %d with a village within %d (found on foot). Nearest village: quartiles %.0f, %.0f, "
                        + "%.0f, the farthest %.0f.\n\n| heading (line %.0f out, %.0f right, back) | bases it bends of %d | village within %.0f | %.0f | %.0f |\n|---|---|---|---|---|\n",
                bases.size(), ring, RING_OUT, nearest.get(nearest.size() / 4), nearest.get(nearest.size() / 2), nearest.get(nearest.size() * 3 / 4),
                nearest.get(nearest.size() - 1), LINE, SIDE, need, VILLAGE_NEAR[0], VILLAGE_NEAR[1], VILLAGE_NEAR[2]));
        for (int k = 0; k < VILLAGE_RULES.length; k++)
            out.append(String.format(Locale.ROOT, "| %s | %d | %.0f%% | %.0f%% | %.0f%% |\n", VILLAGE_RULES[k], bends[k], 100 * got[k][0] / need, 100 * got[k][1] / need, 100 * got[k][2] / need));
        if (!along.isEmpty()) out.append(String.format(Locale.ROOT, "\nThe first village lies at %.0f, %.0f, %.0f along the line (quartiles of the lines that pass one within %.0f).\n",
                along.get(along.size() / 4), along.get(along.size() / 2), along.get(along.size() * 3 / 4), VILLAGE_NEAR[1]));
        System.out.println(out);
        Files.writeString(input.resolveSibling("villages.md"), out.toString());
    }

    /** The village kinds with hay enough for an order (plains and meadow, desert, savanna; none in the snowy, a bale in the taiga). */
    static final java.util.Set<String> HAY = java.util.Set.of("plains", "meadow", "desert", "savanna");

    /** A flight's shape from the base at (0, 0), heading east, as the points flown to in turn. */
    record Shape(String name, double[][] points) {}

    private static Shape line(double out) {
        return new Shape(String.format(Locale.ROOT, "line %.0f out", out), new double[][]{{0, 0}, {out, 0}, {out, SIDE}, {0, SIDE}, {0, 0}});
    }

    private static Shape loop(double h) {
        return new Shape(String.format(Locale.ROOT, "square loop, half-side %.0f", h),
                new double[][]{{0, 0}, {h, 0}, {h, h}, {-h, h}, {-h, -h}, {h, -h}, {h, 0}, {0, 0}});
    }

    static final List<Shape> SHAPES = List.of(line(3600), line(2400), line(1600), loop(600), loop(800), loop(1000));

    /**
     * The shape of a flight for hay: each shape turned to EVEN headings, over the bases with no village that holds hay within
     * RING_OUT: how often it passes one within 128, and how far it has flown by then. A miss has flown the whole shape; a hit goes
     * straight home from the village.
     */
    @Test
    public void hay() throws Exception {
        String named = System.getenv("TEMPERATE_DRYCHECK");
        Path input = Path.of(named != null ? named : "build/temperate-drycheck/input.txt");
        Assume.assumeTrue("no input for the hay dry check", Files.isRegularFile(input));
        List<int[]> bases = open(input);
        int n = SHAPES.size(), need = 0;
        double[] hits = new double[n], sq = new double[n], flown = new double[n], first = new double[n];
        double[] vsLine = new double[n], vsSq = new double[n], gain = new double[HAY_HEADINGS.length], gainSq = new double[HAY_HEADINGS.length];
        int[] turns = new int[HAY_HEADINGS.length];
        StringBuilder areas = new StringBuilder();
        List<Double> nearest = new ArrayList<>();
        for (int[] b : bases) {
            List<double[]> at = new ArrayList<>();
            double best = Double.MAX_VALUE;
            int r = 1 + (int) (2 * LINE / (SPACING * 16));
            for (int i = -r; i <= r; i++) {
                for (int j = -r; j <= r; j++) {
                    int gx = Math.floorDiv(Math.floorDiv(b[0], 16), SPACING) + i, gz = Math.floorDiv(Math.floorDiv(b[1], 16), SPACING) + j;
                    net.minecraft.world.level.levelgen.WorldgenRandom rnd = new net.minecraft.world.level.levelgen.WorldgenRandom(
                            new net.minecraft.world.level.levelgen.LegacyRandomSource(0L));
                    rnd.setLargeFeatureWithSalt(seed, gx, gz, SALT);
                    int x = (gx * SPACING + rnd.nextInt(SPACING - SEPARATION)) * 16, z = (gz * SPACING + rnd.nextInt(SPACING - SEPARATION)) * 16;
                    if (!HAY.contains(biomeAt(x, z))) continue;
                    at.add(new double[]{x - b[0], z - b[1]});
                    best = Math.min(best, Math.hypot(x - b[0], z - b[1]));
                }
            }
            nearest.add(best);
            if (nearest.size() <= 16) areas.append(String.format(Locale.ROOT, "%s%d %.0f", nearest.size() == 1 ? "" : ", ", nearest.size(), best));
            if (best <= RING_OUT) continue;
            need++;
            double[][] h = hayHeadings(b);
            double even = 0;
            for (int e = 0; e < EVEN; e++)
                if (reach(Math.cos(2 * Math.PI * e / EVEN), Math.sin(2 * Math.PI * e / EVEN), at, VILLAGE_NEAR[1])) even += 1.0 / EVEN;
            // the WARM aim's line of a named base: what a flight from there should meet, and how far along
            if (nearest.size() <= 16) {
                if (h[1] == null) areas.append(" (no side)");
                else {
                    double met = Double.MAX_VALUE, c = h[1][0], sn = h[1][1];
                    for (double[] t : at) met = Math.min(met, firstSeen(SHAPES.get(0).points(), new double[]{t[0] * c + t[1] * sn, -t[0] * sn + t[1] * c}, VILLAGE_NEAR[1]));
                    areas.append(String.format(Locale.ROOT, " (yaw %d: %s)", Math.round(Math.toDegrees(Math.atan2(-c, sn))), met == Double.MAX_VALUE ? "none" : "after " + Math.round(met)));
                }
            }
            for (int k = 0; k < h.length; k++) {
                double g = (h[k] == null ? even : reach(h[k][0], h[k][1], at, VILLAGE_NEAR[1]) ? 1 : 0) - even;
                if (h[k] != null) turns[k]++;
                gain[k] += g;
                gainSq[k] += g * g;
            }
            double base = 0;
            for (int k = 0; k < n; k++) {
                double got = 0;
                for (int e = 0; e < EVEN; e++) {
                    double ang = 2 * Math.PI * e / EVEN, c = Math.cos(ang), s = Math.sin(ang), whole = length(SHAPES.get(k).points()), seen = Double.MAX_VALUE;
                    double[] home = null;
                    for (double[] t : at) {
                        // (the village turned back into the shape's own frame)
                        double[] q = {t[0] * c + t[1] * s, -t[0] * s + t[1] * c};
                        double d = firstSeen(SHAPES.get(k).points(), q, VILLAGE_NEAR[1]);
                        if (d < seen) {
                            seen = d;
                            home = q;
                        }
                    }
                    if (home != null) {
                        got += 1.0 / EVEN;
                        first[k] += seen;
                        flown[k] += (seen + 128 + Math.hypot(home[0], home[1])) / EVEN;
                    } else flown[k] += whole / EVEN;
                }
                if (k == 0) base = got;
                hits[k] += got;
                sq[k] += got * got;
                vsLine[k] += got - base;
                vsSq[k] += (got - base) * (got - base);
            }
        }
        java.util.Collections.sort(nearest);
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%d bases, %d with no village that holds hay within %d. The nearest one: quartiles %.0f, %.0f, %.0f, 90%% %.0f, "
                        + "the farthest %.0f.\n\n| shape | blocks flown on a miss (rockets) | passes one within 128 | against the 3600 line (se) | seen after, mean | flown with the way home, mean |\n|---|---|---|---|---|---|\n",
                bases.size(), need, RING_OUT, nearest.get(nearest.size() / 4), nearest.get(nearest.size() / 2), nearest.get(nearest.size() * 3 / 4),
                nearest.get(nearest.size() * 9 / 10), nearest.get(nearest.size() - 1)));
        for (int k = 0; k < n; k++) {
            double whole = length(SHAPES.get(k).points()), m = vsLine[k] / need, se = Math.sqrt(Math.max(0, vsSq[k] / need - m * m) / need);
            out.append(String.format(Locale.ROOT, "| %s | %.0f (%.0f) | %.0f%% | %+.1f (%.1f) | %.0f | %.0f |\n", SHAPES.get(k).name(), whole, whole * 19 / 1000,
                    100 * hits[k] / need, 100 * m, 100 * se, first[k] / Math.max(1e-9, hits[k] * EVEN), flown[k] / need));
        }
        out.append("\n| the 3600 line's heading | bases it turns | against an even heading (se) |\n|---|---|---|\n");
        for (int k = 0; k < gain.length; k++) {
            double m = gain[k] / need;
            out.append(String.format(Locale.ROOT, "| %s | %d | %+.1f (%.1f) |\n", HAY_HEADINGS[k], turns[k], 100 * m, 100 * Math.sqrt(Math.max(0, gainSq[k] / need - m * m) / need)));
        }
        out.append("\nThe nearest village with hay, the first bases of the input by number (in brackets the WARM aim's line from it): ").append(areas).append('\n');
        System.out.println(out);
        Files.writeString(input.resolveSibling("hay.md"), out.toString());
    }

    static final String[] HAY_HEADINGS = {"away from the sea seen", "toward the warm land seen, else away from the cold (the WARM aim)", "toward the hay villages' biomes seen"};

    /** The line's headings for hay from what the rings round b see, null where a rule has no side. */
    private double[][] hayHeadings(int[] b) {
        BiomeLine.Sums seen = new BiomeLine.Sums();
        double lx = 0, lz = 0;
        int land = 0;
        for (int x = Math.floorDiv(b[0] - RING_OUT, 16) * 16 + 8; x <= b[0] + RING_OUT; x += RING_STEP) {
            for (int z = Math.floorDiv(b[1] - RING_OUT, 16) * 16 + 8; z <= b[1] + RING_OUT; z += RING_STEP) {
                double d = Math.hypot(x - b[0], z - b[1]);
                if (d < RING_IN || d > RING_OUT) continue;
                String id = biomeAt(x, z);
                for (int k = 0; k < 16; k++) seen.add(id, x + 0.5, z + 0.5);
                if (!HAY.contains(id)) continue;
                lx += x - b[0];
                lz += z - b[1];
                land++;
            }
        }
        double[] sea = seen.toward(BiomeLine.Band.OCEAN, b[0], b[1]), warm = seen.toward(BiomeLine.Band.WARM_LAND, b[0], b[1]);
        double[] cold = seen.toward(BiomeLine.Band.COLD, b[0], b[1]);
        double ll = land == 0 ? 0 : Math.hypot(lx / land, lz / land);
        return new double[][]{sea == null ? null : new double[]{-sea[0], -sea[1]}, warm != null ? warm : cold == null ? null : new double[]{-cold[0], -cold[1]},
                ll < BiomeLine.MIN_PULL ? null : new double[]{lx / land / ll, lz / land / ll}};
    }

    // ---------- the animals of the surface, and lily pads (animal_line) ----------

    /** Where 26.3 spawns none of sheep, cows, pigs and chickens though it is land (OverworldBiomes, BiomeDefaultFeatures.farmAnimals). */
    static final java.util.Set<String> NO_FARM = java.util.Set.of("snowy_plains", "ice_spikes", "desert", "river", "frozen_river", "beach", "snowy_beach",
            "stony_shore", "snowy_slopes", "grove", "frozen_peaks", "jagged_peaks", "stony_peaks", "mangrove_swamp", "pale_garden", "mushroom_fields",
            "meadow", "cherry_grove");
    static final java.util.Set<String> RABBIT = java.util.Set.of("desert", "snowy_plains", "ice_spikes", "grove", "taiga", "snowy_taiga",
            "old_growth_pine_taiga", "old_growth_spruce_taiga", "flower_forest", "snowy_slopes", "meadow", "cherry_grove");
    static final Map<String, Predicate<String>> ANIMAL = new LinkedHashMap<>();

    static {
        ANIMAL.put("sheep, cow", id -> !NO_FARM.contains(id) && !id.contains("ocean"));
        ANIMAL.put("rabbit", RABBIT::contains);
        ANIMAL.put("lily pad", id -> id.equals("swamp") || id.equals("mangrove_swamp"));
    }

    static final String[] ANIMAL_RULES = {"outward (mean of 8)", "away from the sea", "away from ice and peaks", "away from both", "toward its land seen",
            "toward the cold land seen, else away from the warm"};

    /**
     * For the bases whose ring (RING_IN to RING_OUT) is under a tenth the wanted land: how often a line passes such land within 128,
     * per heading, and how far along it lies first.
     */
    @Test
    public void animals() throws Exception {
        lines(ANIMAL, "animals.md");
    }

    /** The same for the poplars' one biome. */
    @Test
    public void poplars() throws Exception {
        lines(Map.of("dappled forest", id -> id.equals("dappled_forest")), "poplars.md");
    }

    /** The same for spruce wood: the woods alone, and with the biomes that hold scattered spruces. */
    @Test
    public void spruces() throws Exception {
        java.util.Set<String> woods = java.util.Set.of("taiga", "snowy_taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "grove");
        Map<String, Predicate<String>> g = new LinkedHashMap<>();
        g.put("spruce woods", woods::contains);
        g.put("spruce woods and windswept forest", id -> woods.contains(id) || id.equals("windswept_forest"));
        lines(g, "spruces.md");
    }

    /** The same for birch wood: the birch forests alone, and with the forest, where one tree in five is a birch. */
    @Test
    public void birches() throws Exception {
        java.util.Set<String> woods = java.util.Set.of("birch_forest", "old_growth_birch_forest");
        Map<String, Predicate<String>> g = new LinkedHashMap<>();
        g.put("birch forests", woods::contains);
        g.put("birch forests and forest", id -> woods.contains(id) || id.equals("forest"));
        lines(g, "birches.md");
    }

    private void lines(Map<String, Predicate<String>> groups, String file) throws Exception {
        String named = System.getenv("TEMPERATE_DRYCHECK");
        Path input = Path.of(named != null ? named : "build/temperate-drycheck/input.txt");
        Assume.assumeTrue("no input for the animal dry check", Files.isRegularFile(input));
        List<int[]> bases = open(input);
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Predicate<String>> g : groups.entrySet()) {
            int need = 0;
            double[] got = new double[ANIMAL_RULES.length];
            int[] bends = new int[got.length];
            List<Double> along = new ArrayList<>();
            StringBuilder areas = new StringBuilder();
            for (int n = 0; n < bases.size(); n++) {
                int[] b = bases.get(n);
                double[][] sum = new double[5][3];
                int all = 0;
                for (int x = b[0] - RING_OUT; x <= b[0] + RING_OUT; x += RING_STEP) {
                    for (int z = b[1] - RING_OUT; z <= b[1] + RING_OUT; z += RING_STEP) {
                        double d = Math.hypot(x - b[0], z - b[1]);
                        if (d < RING_IN || d > RING_OUT) continue;
                        String id = biomeAt(x, z);
                        all++;
                        boolean ice = id.startsWith("snowy_") && !id.equals("snowy_taiga") || id.startsWith("frozen_") || id.equals("deep_frozen_ocean")
                                || id.equals("ice_spikes") || id.equals("grove") || id.endsWith("_peaks");
                        boolean[] in = {id.contains("ocean"), ice, g.getValue().test(id),
                                BiomeLine.in(BiomeLine.Band.COLD, id), BiomeLine.in(BiomeLine.Band.WARM_LAND, id)};
                        for (int k = 0; k < sum.length; k++) {
                            if (!in[k]) continue;
                            sum[k][0]++;
                            sum[k][1] += x - b[0];
                            sum[k][2] += z - b[1];
                        }
                    }
                }
                double share = sum[2][0] / all;
                if (share >= 0.1) {
                    if (n < 16) areas.append(String.format(Locale.ROOT, "%d %.0f%%; ", n + 1, 100 * share));
                    continue;
                }
                need++;
                double[] sea = side(sum[0], -1), cold = side(sum[1], -1), both = sea == null ? cold : cold == null ? sea : unit(sea[0] + cold[0], sea[1] + cold[1]);
                double[][] h = {null, sea, cold, both, side(sum[2], 1), side(sum[3], 1) != null ? side(sum[3], 1) : side(sum[4], -1)};
                double even = 0;
                for (int k = 0; k < EVEN; k++) {
                    double f = first(b, Math.cos(2 * Math.PI * k / EVEN), Math.sin(2 * Math.PI * k / EVEN), g.getValue());
                    if (f == Double.MAX_VALUE) continue;
                    even += 1.0 / EVEN;
                    along.add(f);
                }
                if (n < 16) areas.append(String.format(Locale.ROOT, "**%d** %.0f%%, %.0f of 8", n + 1, 100 * share, even * 8));
                for (int k = 0; k < h.length; k++) {
                    double f = h[k] == null ? -1 : first(b, h[k][0], h[k][1], g.getValue());
                    if (h[k] != null) bends[k]++;
                    got[k] += h[k] == null ? even : f < Double.MAX_VALUE ? 1 : 0;
                    if (n < 16 && k > 0) areas.append(h[k] == null ? " -" : f < Double.MAX_VALUE ? String.format(Locale.ROOT, " %.0f", f) : " none");
                }
                if (n < 16) areas.append("; ");
            }
            java.util.Collections.sort(along);
            out.append(String.format(Locale.ROOT, "%n### %s: %d bases, %d with under a tenth of its land round them%n%n| heading | bases it bends | passes it within 128 |%n|---|---|---|%n",
                    g.getKey(), bases.size(), need));
            for (int k = 0; k < got.length && need > 0; k++)
                out.append(String.format(Locale.ROOT, "| %s | %d | %.0f%% |%n", ANIMAL_RULES[k], bends[k], 100 * got[k] / need));
            if (!along.isEmpty()) out.append(String.format(Locale.ROOT, "%nFirst seen at %.0f, %.0f, %.0f along (quartiles).%n", along.get(along.size() / 4),
                    along.get(along.size() / 2), along.get(along.size() * 3 / 4)));
            out.append("\nThe first 16 bases (share; bold: hits of 8 even headings, then the rules' first sight): ").append(areas).append('\n');
        }
        System.out.println(out);
        Files.writeString(input.resolveSibling(file), out.toString());
    }

    /** The way to (sign 1) or from (-1) the middle of columns summed as {n, x, z}; null with too few of them or no side. */
    private static double[] side(double[] sum, int sign) {
        if (sum[0] < BiomeLine.MIN_COLUMNS) return null;
        double x = sum[1] / sum[0], z = sum[2] / sum[0];
        return Math.hypot(x, z) < BiomeLine.MIN_PULL ? null : unit(sign * x, sign * z);
    }

    private static double[] unit(double x, double z) {
        double l = Math.hypot(x, z);
        return l < 0.1 ? null : new double[]{x / l, z / l};
    }

    /** How far along the line from b the land is first within 128 to either side; MAX_VALUE for never. */
    private double first(int[] b, double hx, double hz, Predicate<String> land) {
        for (int u = 128; u <= LINE; u += GRID)
            for (int v = -128; v <= 128; v += GRID)
                if (land.test(biomeAt((int) Math.round(b[0] + hx * u - hz * v), (int) Math.round(b[1] + hz * u + hx * v)))) return u;
        return Double.MAX_VALUE;
    }

    // where the common flowers of the plains stand (the world generation files of 26.3): oxeye daisy, cornflower, azure bluet
    static final java.util.Set<String> DAISY = java.util.Set.of("plains", "sunflower_plains", "meadow", "flower_forest");
    static final double[] WALKS = {300, 600, 1000, 1500, 2500};

    /**
     * How far the nearest ground with the common flowers of the plains is from a base, and, for the bases with none within RING_OUT, on
     * how many of EVEN even headings the line passes one within the view. An order for one walks; with none near it walks its half
     * hour for nothing.
     */
    @Test
    public void flowers() throws Exception {
        String named = System.getenv("TEMPERATE_DRYCHECK");
        Path input = Path.of(named != null ? named : "build/temperate-drycheck/input.txt");
        Assume.assumeTrue("no input for the flower dry check", Files.isRegularFile(input));
        List<int[]> bases = open(input);
        int[] within = new int[WALKS.length];
        int need = 0, none = 0;
        double hits = 0;
        List<Double> nearest = new ArrayList<>();
        StringBuilder named16 = new StringBuilder();
        int n = (int) ((LINE + SIDE + NEAR[0]) / GRID) + 1;
        for (int[] b : bases) {
            List<double[]> at = new ArrayList<>();
            double best = Double.MAX_VALUE;
            for (int i = -n; i <= n; i++) {
                for (int j = -n; j <= n; j++) {
                    if (i * i + j * j > n * n || !DAISY.contains(biomeAt(b[0] + i * GRID, b[1] + j * GRID))) continue;
                    at.add(new double[]{i * GRID, j * GRID});
                    best = Math.min(best, Math.hypot(i, j) * GRID);
                }
            }
            nearest.add(best);
            for (int k = 0; k < WALKS.length; k++) if (best <= WALKS[k]) within[k]++;
            double even = 0;
            if (best > RING_OUT) {
                need++;
                if (at.isEmpty()) none++;
                for (int k = 0; k < EVEN; k++)
                    if (reach(Math.cos(2 * Math.PI * k / EVEN), Math.sin(2 * Math.PI * k / EVEN), at, NEAR[0])) even += 1.0 / EVEN;
                hits += even;
            }
            if (nearest.size() <= 16) named16.append(String.format(Locale.ROOT, "%d: %s%s; ", nearest.size(), at.isEmpty() ? "none" : Math.round(best),
                    best > RING_OUT ? String.format(Locale.ROOT, " (line %.0f%%)", 100 * even) : ""));
        }
        List<Double> sorted = new ArrayList<>(nearest);
        java.util.Collections.sort(sorted);
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "FLOWERS %d bases, the nearest daisy ground at %.0f, %.0f, %.0f (quartiles), 90%% within %.0f\n",
                bases.size(), sorted.get(sorted.size() / 4), sorted.get(sorted.size() / 2), sorted.get(sorted.size() * 3 / 4), sorted.get(sorted.size() * 9 / 10)));
        for (int k = 0; k < WALKS.length; k++) out.append(String.format(Locale.ROOT, "FLOWERS within %.0f: %d (%.0f%%)\n", WALKS[k], within[k], 100.0 * within[k] / bases.size()));
        out.append(String.format(Locale.ROOT, "FLOWERS none within %d: %d bases, %d of them none within the line's reach; a line passes one within %.0f on %.0f%% of headings\n",
                RING_OUT, need, none, NEAR[0], need == 0 ? 0 : 100 * hits / need));
        out.append("FLOWERS the 16 areas: ").append(named16).append('\n');
        System.out.println(out);
        Files.writeString(input.resolveSibling("flowers.md"), out.toString());
    }

    static double length(double[][] p) {
        double sum = 0;
        for (int i = 1; i < p.length; i++) sum += Math.hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1]);
        return sum;
    }

    /** The blocks flown along the points until t lies within near, Double.MAX_VALUE when it never does. */
    static double firstSeen(double[][] p, double[] t, double near) {
        double before = 0;
        for (int i = 1; i < p.length; i++) {
            double dx = p[i][0] - p[i - 1][0], dz = p[i][1] - p[i - 1][1], len = Math.hypot(dx, dz);
            double ux = dx / len, uz = dz / len, rx = t[0] - p[i - 1][0], rz = t[1] - p[i - 1][1];
            double along = rx * ux + rz * uz, off = Math.abs(-rx * uz + rz * ux);
            if (off <= near) {
                double half = Math.sqrt(near * near - off * off), in = Math.max(0, along - half);
                if (in <= Math.min(len, along + half)) return before + in;
            }
            before += len;
        }
        return Double.MAX_VALUE;
    }

    private String gain(int g, int r, int d) {
        int n = need[g];
        double m = diff[g][r][d] / n, se = Math.sqrt(Math.max(0, sq[g][r][d] / n - m * m) / n);
        return r == 0 ? "-" : String.format(Locale.ROOT, "%+.1f (%.1f)", 100 * m, 100 * se);
    }

    /** The biome a player sees at the top of column (x, z), as BiomeHeadingDryCheck reads it. */
    String biomeAt(int x, int z) {
        int y = Math.max((int) Math.floor(random.sampleBlockValueUncached(surface, x, 0, z)), 63);
        return biomes.findValue(sampler.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z))).identifier().getPath();
    }

    void base(int bx, int bz) {
        double cx = bx + 0.5, cz = bz + 0.5;
        BiomeLine.Sums seen = new BiomeLine.Sums();
        List<double[]> fixed = new ArrayList<>();
        double lx = 0, lz = 0, level = 0;
        int two = 0;
        for (int x = Math.floorDiv(bx - RING_OUT, 16) * 16 + 8; x <= bx + RING_OUT; x += RING_STEP) {
            for (int z = Math.floorDiv(bz - RING_OUT, 16) * 16 + 8; z <= bz + RING_OUT; z += RING_STEP) {
                double r = Math.hypot(x - bx, z - bz);
                if (r < RING_IN || r > RING_OUT) continue;
                String id = biomeAt(x, z);
                for (int k = 0; k < 16; k++) seen.add(id, x + 0.5, z + 0.5);
                Integer lv = BiomeHeadingDryCheck.LEVEL.get(id);
                if (lv == null) continue;
                fixed.add(new double[]{x + 0.5, z + 0.5, lv});
                level += lv;
                if (lv == 2) {
                    lx += x + 0.5 - cx;
                    lz += z + 0.5 - cz;
                    two++;
                }
            }
        }
        level = fixed.isEmpty() ? 2 : level / fixed.size();

        double[] leave = null;
        long c = seen.count(BiomeLine.Band.COLD), w = seen.count(BiomeLine.Band.WARM_LAND);
        double[] from = c > w ? seen.toward(BiomeLine.Band.COLD, cx, cz) : w > c ? seen.toward(BiomeLine.Band.WARM_LAND, cx, cz) : null;
        if (from != null) leave = new double[]{-from[0], -from[1]};
        double[] slope = leave;
        BiomeHeadingDryCheck.Gradient grad = BiomeHeadingDryCheck.gradient(fixed);
        if (grad.fallback(150) == null && (level < 1.5 || level > 2.5))
            slope = level < 1.5 ? new double[]{grad.hx, grad.hz} : new double[]{-grad.hx, -grad.hz};
        double ll = two == 0 ? 0 : Math.hypot(lx / two, lz / two);
        double[] toTwo = two > 0 && ll >= BiomeLine.MIN_PULL ? new double[]{lx / two / ll, lz / two / ll} : leave;
        BiomeLine.Heading m = BiomeLine.heading(BiomeLine.Aim.MOUNTAIN, cx, cz, cx + 300, cz, seen, true);
        double[] mountain = m.bent().equals("none") ? null : new double[]{m.dx(), m.dz()};
        double[][] heading = {null, leave, slope, toTwo, mountain};

        List<List<double[]>> targets = new ArrayList<>();
        boolean[] near = new boolean[3];
        for (int g = 0; g < 3; g++) targets.add(new ArrayList<>());
        int n = (int) ((LINE + SIDE + NEAR[NEAR.length - 1]) / GRID) + 1;
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                if (i * i + j * j > n * n) continue;
                String id = biomeAt(bx + i * GRID, bz + j * GRID);
                int g = 0;
                for (Predicate<String> in : GROUPS.values()) {
                    if (in.test(id)) {
                        targets.get(g).add(new double[]{i * GRID, j * GRID});
                        if (Math.hypot(i, j) * GRID <= RING_OUT) near[g] = true;
                    }
                    g++;
                }
            }
        }
        for (int g = 0; g < 3; g++) {
            if (near[g]) {
                ring[g]++;
                continue;
            }
            need[g]++;
            for (int d = 0; d < NEAR.length; d++) {
                double even = 0;
                for (int k = 0; k < EVEN; k++)
                    even += reach(Math.cos(2 * Math.PI * k / EVEN), Math.sin(2 * Math.PI * k / EVEN), targets.get(g), NEAR[d]) ? 1.0 / EVEN : 0;
                for (int r = 0; r < RULES.length; r++) {
                    double[] h = heading[r];
                    if (d == 0 && h != null) bent[g][r]++;
                    double got = h == null ? even : reach(h[0], h[1], targets.get(g), NEAR[d]) ? 1 : 0;
                    hit[g][r][d] += got;
                    diff[g][r][d] += got - even;
                    sq[g][r][d] += (got - even) * (got - even);
                }
            }
        }
    }

    /** Whether the line along (hx, hz) from the base, or its way back SIDE to the right, passes within near of a target. */
    static boolean reach(double hx, double hz, List<double[]> targets, double near) {
        for (double[] t : targets) {
            double s = t[0] * hx + t[1] * hz, off = -t[0] * hz + t[1] * hx;
            double past = s < 0 ? -s : s > LINE ? s - LINE : 0;
            double side = off < 0 ? -off : off > SIDE ? off - SIDE : 0;
            // (the strip between the two legs is SIDE wide, less than the view to either side: all of it is seen)
            if (Math.hypot(past, side) <= near) return true;
        }
        return false;
    }
}
