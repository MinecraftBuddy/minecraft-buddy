package adris.altoclef.util.helpers;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.data.registries.VanillaRegistries;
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
import java.util.Set;

/**
 * The rig's stand-in for a player's word on where a block grows (steering 235 point 1, the places block): offline, the
 * game's own biome source on the rig's seed as BiomeSearchPatternDryCheck, no server. Over a region it looks at the
 * surface biome of every GRID-th column and writes, per biome-bound order item (BiomeWant), the columns of its biomes that
 * lie in a patch (MIN_PATCH of the 3 by 3 columns round them in its biomes), on every second column each way, to
 * places.tsv beside the input: {@code item x z n}. The rig's bin/orderplace.py takes the nearest of them to a run's base
 * and gives it with the order (the B arm). The buddy itself never uses a seed (steering 140).
 * <p>
 * Run only when asked: the input file (system property orderPlaces, environment variable ORDER_PLACES, or
 * build/order-places/input.txt) holds {@code seed <long>} and {@code region <xMin> <xMax> <zMin> <zMax>}; skipped without one.
 */
public class OrderPlaceDryCheck {
    /** The columns looked at, every GRID blocks each way. */
    static final int GRID = 32;
    /** A column counts for an item with this many of the 3 by 3 round it (itself among them) in the item's biomes. */
    static final int MIN_PATCH = 4;

    /** The order items (bin/orders.py's biome list) and the block whose biomes they grow in (BiomeWant.MAP). */
    static final Map<String, String> ITEMS = new LinkedHashMap<>();

    static {
        ITEMS.put("red_sandstone", "red_sandstone");
        ITEMS.put("cactus", "cactus");
        ITEMS.put("acacia_log", "acacia_log");
        ITEMS.put("cherry_log", "cherry_log");
        ITEMS.put("jungle_log", "jungle_log");
        ITEMS.put("cocoa_beans", "cocoa");
        ITEMS.put("mangrove_log", "mangrove_log");
        ITEMS.put("dark_oak_log", "dark_oak_log");
    }

    @Test
    public void places() throws Exception {
        String in = System.getProperty("orderPlaces", System.getenv("ORDER_PLACES"));
        Path input = Path.of(in != null ? in : "build/order-places/input.txt");
        Assume.assumeTrue("no input for the order places", Files.exists(input));
        Long seed = null;
        int x0 = 0, x1 = 0, z0 = 0, z1 = 0;
        for (String line : Files.readAllLines(input)) {
            String[] w = line.trim().split("\\s+");
            if (w[0].equals("seed")) seed = Long.parseLong(w[1]);
            else if (w[0].equals("region")) {
                x0 = Integer.parseInt(w[1]);
                x1 = Integer.parseInt(w[2]);
                z0 = Integer.parseInt(w[3]);
                z1 = Integer.parseInt(w[4]);
            }
        }
        if (seed == null || x1 <= x0 || z1 <= z0) throw new IllegalStateException("no seed or region in " + input);

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider lookup = VanillaRegistries.createWorldLookup();
        NoiseGeneratorSettings settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        RandomState random = RandomState.create(lookup.lookupOrThrow(Registries.NOISE), seed, settings);
        Climate.Sampler sampler = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
        DensityFunction surface = settings.aquifers().orElseThrow().surfaceLevel();
        Climate.ParameterList<ResourceKey<Biome>> biomes = MultiNoiseBiomeSourceParameterList.knownPresets()
                .get(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD);

        List<String> items = new ArrayList<>(ITEMS.keySet());
        List<Set<String>> sets = new ArrayList<>();
        for (String it : items) sets.add(BiomeWant.of(ITEMS.get(it)).biomes());
        int ni = (x1 - x0) / GRID + 1, nj = (z1 - z0) / GRID + 1;
        // per column a bit per item: its surface biome is one of the item's
        int[][] in2 = new int[ni][nj];
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < ni; i++) {
            for (int j = 0; j < nj; j++) {
                int x = x0 + i * GRID, z = z0 + j * GRID;
                int y = Math.max((int) Math.floor(random.sampleBlockValueUncached(surface, x, 0, z)), 63);
                String id = biomes.findValue(sampler.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)))
                        .identifier().getPath();
                int bits = 0;
                for (int k = 0; k < sets.size(); k++) if (sets.get(k).contains(id)) bits |= 1 << k;
                in2[i][j] = bits;
            }
        }
        StringBuilder out = new StringBuilder("item\tx\tz\tn\n");
        int[] rows = new int[items.size()];
        for (int i = 1; i + 1 < ni; i += 2) {
            for (int j = 1; j + 1 < nj; j += 2) {
                for (int k = 0; k < items.size(); k++) {
                    if ((in2[i][j] & (1 << k)) == 0) continue;
                    int n = 0;
                    for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if ((in2[i + a][j + b] & (1 << k)) != 0) n++;
                    if (n < MIN_PATCH) continue;
                    out.append(items.get(k)).append('\t').append(x0 + i * GRID).append('\t').append(z0 + j * GRID).append('\t').append(n).append('\n');
                    rows[k]++;
                }
            }
        }
        Path dir = input.toAbsolutePath().getParent();
        Files.writeString(dir.resolve("places.tsv"), out);
        StringBuilder sum = new StringBuilder(String.format(Locale.ROOT, "seed %d, region %d..%d x %d..%d, grid %d, %d s:",
                seed, x0, x1, z0, z1, GRID, (System.currentTimeMillis() - t0) / 1000));
        for (int k = 0; k < items.size(); k++) sum.append(' ').append(items.get(k)).append(' ').append(rows[k]);
        Files.writeString(dir.resolve("places.txt"), sum.append('\n'));
        System.out.println(sum);
    }
}
