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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A dry check of the biome line's heading for warm orders against the game's own biome source, offline: no server and no
 * world on disk, only the seed. It compares, per base, (a) the heading BiomeLine.heading gives the flight now (toward the
 * warm land seen, else away from the cold seen, else outward), (b) the same with "away from cold" replaced by the
 * temperature gradient of the columns whose biome the overworld's biome builder fixes to one temperature level, and (c) the
 * bearing of the nearest desert or badlands column and of the nearest jungle column; and whether each heading's line
 * (LINE blocks from the base) passes within NEAR blocks of such a column.
 * <p>
 * Run only when asked: the seed and the bases come from a file (system property headingDrycheck, environment variable
 * HEADING_DRYCHECK, or build/heading-drycheck/input.txt), and the check is skipped without one. The file's lines:
 * {@code seed <long>} and {@code base <name> <x> <z> [note]}. The table goes to stdout and to table.md beside the input.
 * <p>
 * The rings are taken as an annulus RING_IN to RING_OUT round the base, one column per chunk (its middle) counted as the
 * chunk's sixteen columns at BiomeWant.STEP, oceans left out. A column's biome is read at its preliminary surface level
 * (the noise router's estimate, at least sea level), where a player sees it.
 */
public class BiomeHeadingDryCheck {
    static final int RING_IN = 100, RING_OUT = 600, RING_STEP = 16;
    static final int SEARCH = 4000, SEARCH_STEP = 32;
    /** With no target column within SEARCH, the nearest one is looked for out to FAR, every FAR_STEP blocks. */
    static final int FAR = 8000, FAR_STEP = 64;
    static final double LINE = 3600, NEAR = 300;
    /** The gradient's fall-back to outward: the sample's smaller spread under this (blocks)... */
    static final double[] SPREAD_MIN = {150, 200};
    /** ...or the fitted change across the sample under this (temperature levels). */
    static final double CHANGE_MIN = 0.5;

    /** The biomes OverworldBiomeBuilder (26.3) places at one temperature level only; the rest span levels and are left out. */
    static final Map<String, Integer> LEVEL = new HashMap<>();

    static {
        for (String b : List.of("snowy_plains", "ice_spikes", "snowy_taiga", "snowy_beach", "frozen_river")) LEVEL.put(b, 0);
        for (String b : List.of("old_growth_spruce_taiga", "old_growth_pine_taiga", "dappled_forest")) LEVEL.put(b, 1);
        for (String b : List.of("flower_forest", "sunflower_plains", "birch_forest", "old_growth_birch_forest", "dark_forest", "pale_garden"))
            LEVEL.put(b, 2);
        for (String b : List.of("savanna", "savanna_plateau", "jungle", "sparse_jungle", "bamboo_jungle", "stony_peaks")) LEVEL.put(b, 3);
        for (String b : List.of("desert", "badlands", "eroded_badlands", "wooded_badlands")) LEVEL.put(b, 4);
    }

    static final Predicate<String> DRY = id -> id.equals("desert") || id.contains("badlands");
    static final Predicate<String> JUNGLE = id -> id.contains("jungle");

    private Climate.Sampler sampler;
    private Climate.ParameterList<ResourceKey<Biome>> biomes;
    private RandomState random;
    private DensityFunction surface;

    @Test
    public void headings() throws Exception {
        String named = System.getProperty("headingDrycheck", System.getenv("HEADING_DRYCHECK"));
        Path input = Path.of(named != null ? named : "build/heading-drycheck/input.txt");
        Assume.assumeTrue("no input for the heading dry check", Files.isRegularFile(input));

        Long seed = null;
        List<String[]> bases = new ArrayList<>();
        for (String line : Files.readAllLines(input)) {
            String[] w = line.trim().split("\\s+", 5);
            if (w[0].equals("seed")) seed = Long.parseLong(w[1]);
            else if (w[0].equals("base")) bases.add(w);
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

        StringBuilder out = new StringBuilder();
        out.append("Headings as the game's yaw: 0 south (+z), 90 west, 180 north, -90 east. Reach: the line's first point within ")
                .append((int) NEAR).append(" blocks of a target column, along the line from the base (max ").append((int) LINE)
                .append("); out k/8: outward, so the side depends on where the buddy stands; k of eight sides reach.\n\n");
        out.append("| base | x z | note | land warm cold fixed | (a) now | a dry | a jungle | (b) gradient rule | b dry | b jungle"
                + " | pure gradient: yaw spread change | nearest dry | nearest jungle |\n");
        out.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        long t0 = System.currentTimeMillis();
        for (String[] b : bases) {
            out.append(row(b[1], Integer.parseInt(b[2]), Integer.parseInt(b[3]), b.length > 4 ? b[4] : "")).append('\n');
            System.out.println(out.substring(out.lastIndexOf("\n", out.length() - 2) + 1).trim());
        }
        out.append("\n").append(String.format(Locale.ROOT, "%d bases in %d s\n", bases.size(), (System.currentTimeMillis() - t0) / 1000));
        System.out.println(out);
        Files.writeString(input.resolveSibling("table.md"), out.toString());
    }

    /** The biome a player sees at the top of column (x, z). */
    String biomeAt(int x, int z) {
        int y = Math.max((int) Math.floor(random.sampleBlockValueUncached(surface, x, 0, z)), 63);
        return biomes.findValue(sampler.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z))).identifier().getPath();
    }

    String row(String name, int bx, int bz, String note) {
        double cx = bx + 0.5, cz = bz + 0.5;
        BiomeLine.Sums seen = new BiomeLine.Sums();
        List<double[]> fixed = new ArrayList<>();
        int land = 0;
        for (int x = Math.floorDiv(bx - RING_OUT, 16) * 16 + 8; x <= bx + RING_OUT; x += RING_STEP) {
            for (int z = Math.floorDiv(bz - RING_OUT, 16) * 16 + 8; z <= bz + RING_OUT; z += RING_STEP) {
                double r = Math.hypot(x - bx, z - bz);
                if (r < RING_IN || r > RING_OUT) continue;
                String id = biomeAt(x, z);
                if (BiomeLine.in(BiomeLine.Band.OCEAN, id)) continue;
                land++;
                for (int k = 0; k < 16; k++) seen.add(id, x + 0.5, z + 0.5);
                Integer level = LEVEL.get(id);
                if (level != null) fixed.add(new double[]{x + 0.5, z + 0.5, level});
            }
        }
        List<double[]> dry = new ArrayList<>(), jungle = new ArrayList<>();
        int n = SEARCH / SEARCH_STEP;
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                if (i * i + j * j > n * n) continue;
                int x = bx + i * SEARCH_STEP, z = bz + j * SEARCH_STEP;
                String id = biomeAt(x, z);
                if (DRY.test(id)) dry.add(new double[]{x - cx, z - cz});
                else if (JUNGLE.test(id)) jungle.add(new double[]{x - cx, z - cz});
            }
        }

        // (a) the flight's heading now; the buddy east of the base, which only matters when it falls back to outward
        BiomeLine.Heading a = BiomeLine.heading(BiomeLine.Aim.WARM, cx, cz, cx + 300, cz, seen, true);
        boolean aOut = a.bent().equals("none");
        Gradient g = gradient(fixed);
        // (b) the warm land seen still wins; else the gradient, unless it falls back to outward
        String bText, bDry, bJungle;
        if (a.bent().equals("warm")) {
            bText = a.yaw() + " warm";
            bDry = reach(a.dx(), a.dz(), dry);
            bJungle = reach(a.dx(), a.dz(), jungle);
        } else if (g.fallback(SPREAD_MIN[0]) != null) {
            bText = "out (" + g.fallback(SPREAD_MIN[0]) + ")";
            bDry = outward(dry);
            bJungle = outward(jungle);
        } else {
            bText = yaw(g.hx, g.hz) + " gradient" + (g.fallback(SPREAD_MIN[1]) != null ? " (out at 200)" : "");
            bDry = reach(g.hx, g.hz, dry);
            bJungle = reach(g.hx, g.hz, jungle);
        }
        return String.format(Locale.ROOT, "| %s | %d %d | %s | %d %d %d %d | %s | %s | %s | %s | %s | %s | %s | %s | %s |",
                name, bx, bz, note, land * 16, seen.count(BiomeLine.Band.WARM_LAND), seen.count(BiomeLine.Band.COLD), fixed.size(),
                aOut ? "out" : a.yaw() + " " + a.bent(),
                aOut ? outward(dry) : reach(a.dx(), a.dz(), dry), aOut ? outward(jungle) : reach(a.dx(), a.dz(), jungle),
                bText, bDry, bJungle,
                g.n < 3 ? "-" : String.format(Locale.ROOT, "%d %.0f %.2f", yaw(g.hx, g.hz), g.spread, g.change),
                nearest(dry, bx, bz, DRY), nearest(jungle, bx, bz, JUNGLE));
    }

    /** The least-squares temperature gradient of the fixed-level columns (x, z, level): slope = C_pos^-1 cov(pos, level). */
    static final class Gradient {
        int n;
        double hx, hz, spread, change;

        String fallback(double spreadMin) {
            if (n < 3) return "few";
            if (spread < spreadMin) return String.format(Locale.ROOT, "narrow %.0f", spread);
            if (change < CHANGE_MIN) return String.format(Locale.ROOT, "flat %.2f", change);
            return null;
        }
    }

    static Gradient gradient(List<double[]> pts) {
        Gradient g = new Gradient();
        g.n = pts.size();
        if (g.n < 3) return g;
        double mx = 0, mz = 0, ml = 0;
        for (double[] p : pts) {
            mx += p[0];
            mz += p[1];
            ml += p[2];
        }
        mx /= g.n;
        mz /= g.n;
        ml /= g.n;
        double sxx = 0, sxz = 0, szz = 0, sxl = 0, szl = 0;
        for (double[] p : pts) {
            double dx = p[0] - mx, dz = p[1] - mz, dl = p[2] - ml;
            sxx += dx * dx;
            sxz += dx * dz;
            szz += dz * dz;
            sxl += dx * dl;
            szl += dz * dl;
        }
        sxx /= g.n;
        sxz /= g.n;
        szz /= g.n;
        sxl /= g.n;
        szl /= g.n;
        double det = sxx * szz - sxz * sxz, half = (sxx + szz) / 2;
        g.spread = Math.sqrt(Math.max(0, half - Math.sqrt(Math.max(0, half * half - det))));
        if (det <= 1e-9) return g;
        double gx = (szz * sxl - sxz * szl) / det, gz = (sxx * szl - sxz * sxl) / det, len = Math.hypot(gx, gz);
        if (len == 0) return g;
        g.hx = gx / len;
        g.hz = gz / len;
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double[] p : pts) {
            double s = p[0] * g.hx + p[1] * g.hz;
            lo = Math.min(lo, s);
            hi = Math.max(hi, s);
        }
        g.change = len * (hi - lo);
        return g;
    }

    static int yaw(double dx, double dz) {
        return (int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)));
    }

    /** The along-line distance of the line's first point within NEAR of a target column, from the base along (hx, hz). */
    static String reach(double hx, double hz, List<double[]> targets) {
        double best = Double.MAX_VALUE;
        for (double[] t : targets) {
            double along = Math.max(0, Math.min(LINE, t[0] * hx + t[1] * hz));
            double off = Math.hypot(t[0] - along * hx, t[1] - along * hz);
            if (off <= NEAR) best = Math.min(best, Math.max(0, along - Math.sqrt(NEAR * NEAR - off * off)));
        }
        return best == Double.MAX_VALUE ? "no" : "yes@" + Math.round(best);
    }

    /** Of eight sides outward, how many reach a target column. */
    static String outward(List<double[]> targets) {
        int k = 0;
        for (int i = 0; i < 8; i++) {
            double ang = Math.PI * i / 4;
            if (!reach(Math.cos(ang), Math.sin(ang), targets).equals("no")) k++;
        }
        return "out " + k + "/8";
    }

    String nearest(List<double[]> targets, int bx, int bz, Predicate<String> want) {
        double[] best = null;
        for (double[] t : targets) if (best == null || Math.hypot(t[0], t[1]) < Math.hypot(best[0], best[1])) best = t;
        if (best != null) return yaw(best[0], best[1]) + " @" + Math.round(Math.hypot(best[0], best[1]));
        int n = FAR / FAR_STEP, in = SEARCH / FAR_STEP;
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                int r2 = i * i + j * j;
                if (r2 > n * n || r2 <= in * in) continue;
                double dx = i * FAR_STEP, dz = j * FAR_STEP;
                if ((best == null || Math.hypot(dx, dz) < Math.hypot(best[0], best[1])) && want.test(biomeAt(bx + i * FAR_STEP, bz + j * FAR_STEP)))
                    best = new double[]{dx, dz};
            }
        }
        return "none in " + SEARCH + (best == null ? ", none in " + FAR : "; " + yaw(best[0], best[1]) + " @" + Math.round(Math.hypot(best[0], best[1])));
    }
}
