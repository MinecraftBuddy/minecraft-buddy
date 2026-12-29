package adris.altoclef.util.helpers;

import adris.altoclef.tasks.resources.PreyScan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * (Tuning fly_scout, steering 215: the long legs of an order by elytra) The blocks that grow in some biomes only, the biomes
 * they grow in, and what a chunk there shows on top (the sign a flight lands by). The mine task says here what it wanders
 * for (MineAndCollectTask's wander, wander()); the buddy's scouting flight reads it (current()) and looks over the loaded
 * chunks for a sign (signNear). (Tuning biome_line) The wander itself reads it too, for its line (BiomeLine).
 * <p>
 * Only blocks no other biome has, as 26.3 generates them (the critic, 2 Dec 2026, from OverworldBiomeBuilder and
 * BiomeDefaultFeatures): terracotta, mud and packed ice are made, huge mushrooms grow in the dark forest too, dead bushes in
 * swamps and old-growth taiga too, and the plains' tulips only where a noise allows; those walk. The biome is read where a
 * player sees it, at the top of a column: below lie the cave biomes.
 */
public final class BiomeWant {
    private BiomeWant() {}

    /** Where a block grows (biome ids without the namespace) and what a column there shows on top. */
    public record Where(Set<String> biomes, Set<String> signs) {}

    private static final List<String> BADLANDS = List.of("badlands", "eroded_badlands", "wooded_badlands");
    private static final List<String> DESERT_BADLANDS = List.of("desert", "badlands", "eroded_badlands", "wooded_badlands");
    private static final List<String> SAVANNA = List.of("savanna", "savanna_plateau", "windswept_savanna");
    private static final List<String> JUNGLE = List.of("jungle", "sparse_jungle", "bamboo_jungle");

    private static Where where(List<String> biomes, String... signs) {
        return new Where(Set.copyOf(biomes), Set.of(signs));
    }

    private static final Where RED_SAND = where(BADLANDS, "red_sand");
    private static final Where CACTUS = where(DESERT_BADLANDS, "cactus");
    private static final Where ACACIA = where(SAVANNA, "acacia_leaves", "acacia_log");
    private static final Where CHERRY = where(List.of("cherry_grove"), "cherry_leaves", "cherry_log");
    private static final Where JUNGLE_WOOD = where(JUNGLE, "jungle_leaves", "jungle_log");
    private static final Where MANGROVE = where(List.of("mangrove_swamp"), "mangrove_leaves", "mangrove_log", "mangrove_roots");
    private static final Where DARK_OAK = where(List.of("dark_forest"), "dark_oak_leaves", "dark_oak_log");
    // 26.3 grows poplars in the dappled forest alone (trees_dappled_forest, its only user). Left out of this table until 21 Dec
    // 2026: all fifteen orders for poplar since 8 Dec wandered on foot, none came home with it
    private static final Where POPLAR = where(List.of("dappled_forest"), "orange_poplar_leaves", "red_poplar_leaves", "yellow_poplar_leaves", "poplar_log");
    // (23 Dec 2026, as minecraft-critic changed it) the woods full of spruce (26.3's VegetationPlacements: 10 tries a chunk, 3 in the
    // windswept forest). Not the windswept hills nor the snowy plains, a tree in ten chunks or more: a flight would land on their
    // bare biome. Left out until then as widespread: an order from a base in the jungle walked its 40 minutes with none in sight
    // (realfort-herkans2 r5), four others the same
    static final Where SPRUCE = where(List.of("taiga", "snowy_taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "grove", "windswept_forest"),
            "spruce_leaves", "spruce_log");
    // (26 Dec 2026, as minecraft-critic changed it) the woods birches grow in: the birch forests, and the forest with two birch tries a
    // chunk (26.3's VegetationPlacements and VegetationFeatures). Not the meadow (a tree in a hundred chunks) nor the dark forest,
    // under its roof. Left out until then as widespread: an order from a base between badlands, desert and savanna walked its 40
    // minutes with none in sight (realfort-wide5 r15)
    static final Where BIRCH = where(List.of("birch_forest", "old_growth_birch_forest", "forest"), "birch_leaves", "birch_log");
    // (28 Dec 2026, as minecraft-critic changed it) oak by its leaves alone, for apples and saplings: the forests, at least two trees in
    // three an oak. Never the log, every run's first wood. Not plains (an odd tree, and a landing on bare grass), nor the dark
    // forest's roof. An order for golden apples from a cold base walked half an hour to its first oak (realfort-trekzo4 r32)
    static final Where OAK = where(List.of("forest", "flower_forest"), "oak_leaves");
    private static final Where PALE_OAK = where(List.of("pale_garden"), "pale_oak_leaves", "pale_oak_log");

    private static final Where DRY_GRASS = where(DESERT_BADLANDS, "short_dry_grass", "tall_dry_grass");
    // (25 Dec 2026) where snow lies on the ground whatever the height. The cold peaks are left out: no landing there
    private static final Where SNOW = where(List.of("snowy_plains", "ice_spikes", "snowy_taiga", "snowy_beach", "snowy_slopes", "grove"),
            "snow", "snow_block");

    /** Block id (no namespace) to where it grows. */
    static final Map<String, Where> MAP = Map.ofEntries(
            Map.entry("red_sand", RED_SAND),
            // natural red sandstone lies under the badlands' red sand: the flight lands by the sand
            Map.entry("red_sandstone", RED_SAND),
            Map.entry("cactus", CACTUS),
            Map.entry("cactus_flower", where(DESERT_BADLANDS, "cactus_flower")),
            Map.entry("short_dry_grass", DRY_GRASS),
            Map.entry("tall_dry_grass", DRY_GRASS),
            Map.entry("snow", SNOW),
            Map.entry("snow_block", SNOW),
            Map.entry("sweet_berry_bush", where(List.of("taiga", "snowy_taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga"),
                    "sweet_berry_bush")),
            Map.entry("wildflowers", where(List.of("birch_forest", "old_growth_birch_forest", "meadow"), "wildflowers")),
            Map.entry("pink_petals", where(List.of("cherry_grove"), "pink_petals")),
            Map.entry("red_shrub", where(List.of("dappled_forest"), "red_shrub")),
            // 26.3's waterlily feature is in the two swamps alone, 40 tries a chunk. Left out until 22 Dec 2026: three orders wandered
            // on foot, none came home with it
            Map.entry("lily_pad", where(List.of("swamp", "mangrove_swamp"), "lily_pad")),
            Map.entry("acacia_log", ACACIA),
            Map.entry("acacia_leaves", ACACIA),
            Map.entry("cherry_log", CHERRY),
            Map.entry("cherry_leaves", CHERRY),
            Map.entry("jungle_log", JUNGLE_WOOD),
            Map.entry("jungle_leaves", JUNGLE_WOOD),
            // cocoa hangs on the jungle's trunks, under the leaves the flight sees
            Map.entry("cocoa", JUNGLE_WOOD),
            Map.entry("bamboo", where(List.of("jungle", "bamboo_jungle"), "bamboo")),
            Map.entry("melon", where(JUNGLE, "melon")),
            Map.entry("mangrove_log", MANGROVE),
            Map.entry("mangrove_leaves", MANGROVE),
            Map.entry("mangrove_roots", MANGROVE),
            Map.entry("dark_oak_log", DARK_OAK),
            Map.entry("dark_oak_leaves", DARK_OAK),
            Map.entry("spruce_log", SPRUCE),
            Map.entry("spruce_leaves", SPRUCE),
            Map.entry("birch_log", BIRCH),
            Map.entry("birch_leaves", BIRCH),
            Map.entry("oak_leaves", OAK),
            Map.entry("poplar_log", POPLAR),
            Map.entry("orange_poplar_leaves", POPLAR),
            Map.entry("red_poplar_leaves", POPLAR),
            Map.entry("yellow_poplar_leaves", POPLAR),
            Map.entry("pale_oak_log", PALE_OAK),
            Map.entry("pale_oak_leaves", PALE_OAK));

    /**
     * (with fish_swim) Cod, by item id: it lives in the sea alone, all but the frozen and the warm one, and a beach borders just
     * those (26.3's OverworldBiomeBuilder.pickBeachBiome: snowy beach by the frozen sea, desert by the warm one). The flight lands
     * on the sand and the fish hunt looks for the water from there. With no sea in view the order wandered the land for its whole
     * half hour (realfort-vis-proef run 2, vis2 run 2, vis3 run 2, 17 Dec 2026). Salmon lives in rivers too, found on foot.
     */
    static final Map<String, Where> FISH = Map.of("cod", where(List.of("beach"), "sand"));

    /**
     * (Tuning tulip_line, off: 18 Dec 2026) The four tulips, allium and the blue orchid, by block id: the flower forest grows all four, and a column there
     * shows the wanted tulip itself on top (the sign a flight lands by). In the plains they grow only where a noise allows, so
     * without the switch they walk; with it the order gets the line and the flight to a flower forest. An order of 16 orange
     * tulips walked its 30 minutes, the last 13 in dripstone caves (realfort-nooit r14); red tulips the same (wide2/wide3 r25).
     * The cornflower is no want: it grows in the plains and the meadow as well.
     */
    public static final String TULIP_SWITCH = "tulip_line";
    private static final List<String> FLOWER_FOREST = List.of("flower_forest");
    static final Map<String, Where> TULIPS = Map.of(
            "red_tulip", where(FLOWER_FOREST, "red_tulip"),
            "orange_tulip", where(FLOWER_FOREST, "orange_tulip"),
            "white_tulip", where(FLOWER_FOREST, "white_tulip"),
            "pink_tulip", where(FLOWER_FOREST, "pink_tulip"),
            // (19 Dec 2026) allium grows in the flower forest and the meadow alone; azure bluets and oxeye daisies stand in the
            // plains as well and walk, as the cornflower. An order of 16 allium walked its half hour round a base in frozen land
            // (realfort-nooit r47); a line passes one of the two biomes from about half of the bases with none near
            "allium", where(List.of("flower_forest", "meadow"), "allium"),
            // (19 Dec 2026) the blue orchid grows in the swamp alone (26.3's flower_swamp feature, a patch in 32 chunks): an order
            // of 16 walked its half hour through forests and groves (realfort-nooit r59)
            "blue_orchid", where(List.of("swamp"), "blue_orchid"));

    static boolean tulipLine() {
        return Tuning.get(TULIP_SWITCH, 0) > 0;
    }

    /**
     * (Tuning village_line, off: 19 Dec 2026, as minecraft-critic changed it) Wheat and hay, by block id: a village's hay bales.
     * A bale is nine wheat and a village's fields stand mostly unripe (laid out from 26.3's own pieces: a median of 0 to 9 ripe
     * wheat a village, against 44 to 67 bales in the plains', the desert's and the savanna's kinds, a bale in the taiga's, none in
     * the snowy), so the flight looks for hay, in those kinds' biomes. 91 of 470 orders of 16 wheat walked their half hour with no
     * village in reach. The biome alone says nothing (most plains hold no village): hay itself is the sign (hayNear), and the
     * want stays out of biomesByBlock, or the buddy's Places would send the order to any plains it knows.
     */
    public static final String VILLAGE_SWITCH = "village_line";
    static final Where HAY = where(List.of("plains", "meadow", "desert", "savanna"), "hay_block");
    static final Map<String, Where> VILLAGE = Map.of("wheat", HAY, "hay_block", HAY);

    public static boolean villageLine() {
        return Tuning.get(VILLAGE_SWITCH, 0) > 0;
    }

    /**
     * (village_line) The want is for a village's hay: no landing on its biome alone, and a line that saw none does not give the
     * order up (the walk goes on: from its twelfth minute it still brought home half of the wheat orders).
     */
    public static boolean forHay(Where w) {
        return HAY.equals(w);
    }

    /**
     * A line for hay, an animal, a bee nest, spruce, birch or oak leaves that saw none does not give the order up: on foot it may still turn up (three of nine spruce
     * orders came home after half an hour's walk). Spruce and birch by the whole want: the search for any log or sapling holds it too.
     */
    public static boolean walksOn(Where w) {
        return forHay(w) || forNest(w) || animalIn(w) != null || SPRUCE.equals(w) || BIRCH.equals(w) || OAK.equals(w);
    }

    /**
     * (Tuning animal_line, on since 22 Dec 2026; 21 Dec 2026, as minecraft-critic changed it) The animals an order hunts, by entity id, and the
     * biomes 26.3 spawns them in (OverworldBiomes, BiomeDefaultFeatures.farmAnimals). No sheep, cow, pig or chicken lives in snow,
     * on ice, in a desert, by a river or on a peak; rabbits live just there, in the taigas and in flower forests. The sign is the animal itself
     * (animalNear): a group stands in a chunk in ten, and a cow is sent to a client 128 blocks across at the rig's view, however
     * high it flies. Out of biomesByBlock, as hay: the biome alone is no place to go to.
     * Offline on the rig's seed (BiomeTemperateDryCheck.animals): 10 of 316 bases have under a tenth of farm land round them, and
     * a line at any heading reaches it from 99 in 100, half within 576 blocks; for rabbits 148 bases, 86 in 100. So the heading is
     * straight outward (BiomeLine.aim).
     */
    public static final String ANIMAL_SWITCH = "animal_line";
    private static final String ANIMAL = "animal:";
    private static final List<String> FARM = List.of("plains", "sunflower_plains", "forest", "flower_forest", "birch_forest",
            "old_growth_birch_forest", "dark_forest", "dappled_forest", "taiga", "snowy_taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga",
            "savanna", "savanna_plateau", "windswept_savanna", "jungle", "sparse_jungle", "bamboo_jungle", "windswept_hills",
            "windswept_gravelly_hills", "windswept_forest", "swamp", "badlands", "eroded_badlands", "wooded_badlands");
    static final Map<String, Where> ANIMALS = Map.of(
            "sheep", where(FARM, ANIMAL + "sheep"),
            "cow", where(FARM, ANIMAL + "cow"),
            "pig", where(FARM, ANIMAL + "pig"),
            "chicken", where(FARM, ANIMAL + "chicken"),
            "rabbit", where(List.of("desert", "snowy_plains", "ice_spikes", "grove", "taiga", "snowy_taiga", "old_growth_pine_taiga",
                    "old_growth_spruce_taiga", "flower_forest", "dappled_forest", "snowy_slopes", "meadow", "cherry_grove"), ANIMAL + "rabbit"));

    public static boolean animalLine() {
        return Tuning.get(ANIMAL_SWITCH, 0) > 0;
    }

    /** The animal the want is for (its entity id), null for a want of blocks. */
    static String animalIn(Where w) {
        if (w == null || w.signs().size() != 1) return null;
        String sign = w.signs().iterator().next();
        return sign.startsWith(ANIMAL) ? sign.substring(ANIMAL.length()) : null;
    }

    /**
     * The animal an order for this item hunts, by the item's id, null for none. Not for what is dyed green, lime or cyan: that
     * order's one line is for the dye's cactus. Pure.
     */
    public static String animalOf(String item) {
        if (item == null) return null;
        String i = item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
        if (i.startsWith("green_") || i.startsWith("lime_") || i.startsWith("cyan_")) return null;
        if (i.equals("wool") || i.endsWith("_wool") || i.endsWith("_carpet") && !i.startsWith("moss") && !i.startsWith("pale_moss") || i.equals("bed")
                || i.endsWith("_bed") || i.endsWith("_banner") || i.equals("painting") || i.equals("mutton") || i.equals("cooked_mutton")) return "sheep";
        if (i.equals("leather") || i.startsWith("leather_") || i.equals("beef") || i.equals("cooked_beef") || i.equals("item_frame")
                || i.equals("saddle")) return "cow";
        if (i.equals("porkchop") || i.equals("cooked_porkchop")) return "pig";
        if (i.equals("chicken") || i.equals("cooked_chicken") || i.equals("feather")) return "chicken";
        if (i.equals("rabbit") || i.equals("cooked_rabbit") || i.startsWith("rabbit_")) return "rabbit";
        return null;
    }

    /**
     * The animal of the order under way, set by the buddy at each order's start (Alto.orderAnimal), null for none. Only its hunt
     * is a want: a hunt for dinner goes through the same task, and another want would start the order's line over.
     */
    private static volatile String ordered;

    public static void orderFor(String item) {
        ordered = animalOf(item);
    }

    /** A tick of a wander for this animal (its entity id): a want when the order is for it and animal_line is on. */
    public static synchronized void wanderAnimal(String animal, long now) {
        if (animal == null || !animal.equals(ordered) || !animalLine() || !kept()) return;
        want = ANIMALS.get(animal);
        wantAt = now;
        wantFor = animal;
    }

    /**
     * The nearest animal of this kind the hunt would take, minDist or more across: grown, a sheep with its wool, none a player keeps
     * (PreyScan), under the open sky, off the base's ground. The block it stands on; null with none.
     */
    public static BlockPos animalNear(Level level, String animal, double fromX, double fromZ, double minDist) {
        if (!(level instanceof net.minecraft.client.multiplayer.ClientLevel client)) return null;
        BaseGuard.Box base = BaseGuard.box();
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (net.minecraft.world.entity.Entity e : client.entitiesForRendering()) {
            if (!e.isAlive() || !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(animal)) continue;
            if (e instanceof net.minecraft.world.entity.LivingEntity l && l.isBaby()) continue;
            if (e instanceof net.minecraft.world.entity.animal.sheep.Sheep s && s.isSheared()) continue;
            double d = Math.hypot(e.getX() - fromX, e.getZ() - fromZ);
            BlockPos at = e.blockPosition();
            if (d < minDist || d >= bestD || !level.canSeeSky(at) || PreyScan.keptAnimal(e)) continue;
            if (base != null && (base.contains(at.getX(), at.getY(), at.getZ()) || base.inGrounds(at.getX(), at.getY(), at.getZ()))) continue;
            best = at.below();
            bestD = d;
        }
        return best;
    }

    /**
     * (Tuning nest_line, on since 29 Dec 2026: 29 of 36 such orders home against 21 on foot) A wild bee nest, for an order of honeycomb: the biomes whose
     * trees grow one. The sign is the nest itself (nestNear), and only one that fills: a line flown over most of these passes many
     * without a flower near. Counted in 229,700 chunks of two worlds: 87 nests a thousand chunks of flower forest, 61 of cherry
     * grove, 7 to 18 of the swamp, the birch and other forests and the meadow, under 2 of the plains. Three of eight such orders
     * walked half an hour and met none that fills. Out of biomesByBlock, as hay: the biome alone is no place to go to.
     */
    public static final String NEST_SWITCH = "nest_line";
    static final Where NEST = where(List.of("flower_forest", "cherry_grove", "mangrove_swamp", "old_growth_birch_forest", "birch_forest",
            "forest", "meadow", "plains", "sunflower_plains"), "bee_nest");

    public static boolean nestLine() {
        return Tuning.get(NEST_SWITCH, 0) > 0;
    }

    static boolean forNest(Where w) {
        return NEST.equals(w);
    }

    /** What is made with honeycomb, and what holds it, by item id: these orders may fly for a nest. Pure. */
    public static boolean ofHoneycomb(String item) {
        if (item == null) return false;
        String i = item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
        return i.startsWith("honeycomb") || i.startsWith("waxed_") || i.equals("candle") || i.endsWith("_candle") || i.equals("beehive");
    }

    /**
     * (nest_line) The nearest nest that fills (BeeNest.worth), minDist or more across, in any loaded chunk: the top of its column, a
     * tree's crown as a rule, where a flight looks for its landing. Not on the base's ground. Null with none.
     */
    static BlockPos nestNear(Level level, Iterable<ChunkPos> loaded, double fromX, double fromZ, double minDist) {
        BaseGuard.Box base = BaseGuard.box();
        java.util.function.Predicate<ChunkPos> inView = c -> level.getChunkSource().hasChunk(c.x(), c.z());
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (ChunkPos c : loaded) {
            if (!inView.test(c)) continue;
            // a nest is a block entity: no scan of the sections
            for (Map.Entry<BlockPos, net.minecraft.world.level.block.entity.BlockEntity> e : level.getChunk(c.x(), c.z()).getBlockEntities().entrySet()) {
                BlockPos at = e.getKey();
                net.minecraft.world.level.block.state.BlockState state = e.getValue().getBlockState();
                if (!state.is(net.minecraft.world.level.block.Blocks.BEE_NEST)) continue;
                double d = Math.hypot(at.getX() + 0.5 - fromX, at.getZ() + 0.5 - fromZ);
                if (d < minDist || d >= bestD) continue;
                if (base != null && (base.contains(at.getX(), at.getY(), at.getZ()) || base.inGrounds(at.getX(), at.getY(), at.getZ()))) continue;
                if (!BeeNest.worth(level, inView, at, level.getBlockState(at))) continue;
                best = at;
                bestD = d;
            }
        }
        return best == null ? null : best.atY(Math.max(best.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, best.getX(), best.getZ()) - 1));
    }

    /** The order for this fish has a line to its shore: FISH holds it and fish_swim is on. */
    static boolean fishLine(String fish) {
        return FishSwim.on() && FISH.containsKey(fish);
    }

    private static Where entry(String id) {
        Where w = MAP.get(id);
        if (w == null && FishSwim.on()) w = FISH.get(id);
        if (w == null && tulipLine()) w = TULIPS.get(id);
        if (w == null && villageLine()) w = VILLAGE.get(id);
        if (w == null && id.equals("bee_nest") && nestLine()) w = NEST;
        return w;
    }

    /**
     * (the buddy's Places) Every biome-bound block of MAP (id without the namespace), and cod with fish_swim on, the tulips with
     * tulip_line on, and the biomes
     * it grows in, read-only: what a place the buddy remembers offers an order, and which orders need one.
     */
    public static Map<String, Set<String>> biomesByBlock() {
        Map<String, Set<String>> out = new java.util.TreeMap<>();
        for (Map.Entry<String, Where> e : MAP.entrySet()) out.put(e.getKey(), e.getValue().biomes());
        if (FishSwim.on()) for (Map.Entry<String, Where> e : FISH.entrySet()) out.put(e.getKey(), e.getValue().biomes());
        if (tulipLine()) for (Map.Entry<String, Where> e : TULIPS.entrySet()) out.put(e.getKey(), e.getValue().biomes());
        return java.util.Collections.unmodifiableMap(out);
    }

    /** Where any of these blocks grows (the union), null when none of them is biome-bound. Pure, for the test. */
    public static Where of(String... blockIds) {
        Set<String> biomes = new LinkedHashSet<>(), signs = new LinkedHashSet<>();
        for (String id : blockIds) {
            Where w = entry(id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id);
            if (w == null) continue;
            biomes.addAll(w.biomes());
            signs.addAll(w.signs());
        }
        return biomes.isEmpty() ? null : new Where(Set.copyOf(biomes), Set.copyOf(signs));
    }

    public static Where of(Block[] blocks) {
        String[] ids = new String[blocks.length];
        for (int i = 0; i < blocks.length; i++) ids[i] = BuiltInRegistries.BLOCK.getKey(blocks[i]).getPath();
        return of(ids);
    }

    // ---------- what the mine task wanders for ----------

    /** A wander older than this (game ticks) is no longer under way. */
    static final long FRESH_TICKS = 60;

    private static Where want;
    private static String wantFor = "";
    private static long wantAt = Long.MIN_VALUE;

    /**
     * The want is kept for the scouting flight (fly_scout), for the wander's line (biome_line, BiomeLine) and for the flight
     * along it (fly_line); with all three off nothing is kept and current() stays null.
     */
    static boolean kept() {
        return Tuning.get("fly_scout", 0) > 0 || Tuning.get(BiomeLine.SWITCH, 0) > 0 || Tuning.get(BiomeLine.FLY_SWITCH, 0) > 0;
    }

    /** The mine task wanders for these blocks at game tick now (its wander, every tick it wanders); nothing for the rest. */
    public static synchronized void wander(Block[] blocks, long now) {
        if (!kept()) return;
        String[] ids = new String[blocks.length];
        for (int i = 0; i < blocks.length; i++) ids[i] = BuiltInRegistries.BLOCK.getKey(blocks[i]).getPath();
        wander(ids, now);
    }

    /** The same by ids (no namespace): the hunt after cod, and the test. */
    public static synchronized void wander(String[] ids, long now) {
        if (!kept()) return;
        Where w = of(ids);
        if (w == null) return;
        want = w;
        wantAt = now;
        wantFor = ids[0];
    }

    /** What the mine task wanders for now, null when it does not (or for nothing biome-bound). */
    public static synchronized Where current(long now) {
        return want != null && now >= wantAt && now - wantAt <= FRESH_TICKS ? want : null;
    }

    /** The first block of the wander under way, for the log. */
    public static synchronized String currentFor() {
        return wantFor;
    }

    public static synchronized void clear() {
        want = null;
        wantFor = "";
        wantAt = Long.MIN_VALUE;
    }

    // ---------- the look over the loaded chunks ----------

    /** Every STEP-th column of a chunk is looked at (4 by 4 a chunk: the biomes come in cells of 4 too). */
    static final int STEP = 4;

    /**
     * (tulip_line) The want is for flowers alone: their biome by itself is no place to land. A meadow grows one to three kinds of
     * its flowers, by a noise, and many a meadow has no allium; a swamp has an orchid patch in one chunk of 32. A flight that came
     * down on bare meadow counted as a find, so the order was not given up, and walked its last 22 minutes through taiga and
     * groves (realfort-allium-proef r1, 19 Dec 2026). The flight looks at every column instead, as a player sees a flower from
     * the air, and flies on over a biome that shows none.
     */
    static boolean forFlowers(Where w) {
        if (w == null || w.signs().isEmpty()) return false;
        for (String sign : w.signs()) if (!TULIPS.containsKey(sign)) return false;
        return true;
    }

    /** The columns apart the look takes in a chunk: every one for a flower, every STEP-th for the rest. */
    static int step(Where w) {
        return forFlowers(w) ? 1 : STEP;
    }

    /**
     * The nearest column top showing one of w's signs, in a loaded chunk, where the biome at that top is one of w's, at
     * least minDist blocks across from (fromX, fromZ); with none, the top of the nearest chunk centre in one of w's biomes
     * (a cactus or a bamboo stalk is one column in sixteen at best and the look takes every fourth: in its biome the
     * autopilot's own search finds it), but never for flowers (forFlowers); null with neither. A chunk whose centre column is of none of w's biomes is passed
     * over (a patch's edge chunk may be missed; the next look takes it once nearer).
     */
    public static BlockPos signNear(Level level, Iterable<ChunkPos> loaded, Where w, double fromX, double fromZ, double minDist) {
        if (forHay(w)) return hayNear(level, loaded, fromX, fromZ, minDist);
        if (forNest(w)) return nestNear(level, loaded, fromX, fromZ, minDist);
        String animal = animalIn(w);
        if (animal != null) return animalNear(level, animal, fromX, fromZ, minDist);
        boolean biomeWillDo = !forFlowers(w);
        int step = step(w), first = step > 1 ? 1 : 0;
        List<double[]> sea = forCod(w) && Tuning.get(COD_BEACH_SWITCH, 1) > 0 ? codSea(level, loaded) : null;
        if (sea != null && sea.isEmpty()) return null;
        BlockPos best = null, inBiome = null;
        double bestD = Double.POSITIVE_INFINITY, biomeD = Double.POSITIVE_INFINITY;
        for (ChunkPos c : loaded) {
            int cx = c.getMinBlockX() + 8, cz = c.getMinBlockZ() + 8;
            if (!biomeIs(level, cx, cz, w)) continue;
            if (sea != null && !bySea(sea, cx, cz)) continue;
            double dc = Math.hypot(cx + 0.5 - fromX, cz + 0.5 - fromZ);
            if (biomeWillDo && dc >= minDist && dc < biomeD) {
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cx, cz) - 1;
                if (top > level.getMinY()) {
                    inBiome = new BlockPos(cx, top, cz);
                    biomeD = dc;
                }
            }
            for (int dx = first; dx < 16; dx += step) {
                for (int dz = first; dz < 16; dz += step) {
                    int x = c.getMinBlockX() + dx, z = c.getMinBlockZ() + dz;
                    double d = Math.hypot(x + 0.5 - fromX, z + 0.5 - fromZ);
                    if (d < minDist || d >= bestD) continue;
                    int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                    if (top <= level.getMinY()) continue;
                    BlockPos at = new BlockPos(x, top, z);
                    String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).getPath();
                    if (!w.signs().contains(id) || !biomeIs(level, x, z, w)) continue;
                    best = at;
                    bestD = d;
                }
            }
        }
        return best != null ? best : inBiome;
    }

    /**
     * (Tuning cod_beach_sea, a fault fix, on) A beach is a place to land for cod only with cod's own water within COD_BEACH
     * blocks of it: a flight came down by a strip of sand with no sea near, spent the order's one flight on it, and the order
     * walked the land for its last 27 minutes. Off: any beach.
     */
    public static final String COD_BEACH_SWITCH = "cod_beach_sea";
    static final double COD_BEACH = 96;

    static boolean forCod(Where w) {
        return w != null && w.equals(FISH.get("cod"));
    }

    /** The middles of the loaded chunks whose centre column is of a sea with cod. */
    private static List<double[]> codSea(Level level, Iterable<ChunkPos> loaded) {
        List<double[]> sea = new ArrayList<>();
        for (ChunkPos c : loaded) {
            if (!level.getChunkSource().hasChunk(c.x(), c.z())) continue;
            int x = c.getMinBlockX() + 8, z = c.getMinBlockZ() + 8;
            String id = level.getBiome(new BlockPos(x, level.getSeaLevel(), z)).unwrapKey().map(k -> k.identifier().getPath()).orElse("");
            if (BiomeLine.codWater(id)) sea.add(new double[]{x, z});
        }
        return sea;
    }

    /** Whether one of sea's points lies within COD_BEACH blocks of (x, z). */
    static boolean bySea(List<double[]> sea, double x, double z) {
        for (double[] s : sea) if (Math.hypot(s[0] - x, s[1] - z) <= COD_BEACH) return true;
        return false;
    }

    /** (village_line) Hay within this many chunks of a pillager outpost's wood is the outpost's (its targets are of hay). */
    static final int OUTPOST_CHUNKS = 4;

    /**
     * (village_line) The nearest hay bale with nothing over it, minDist or more across from (fromX, fromZ), in
     * any loaded chunk: the sections that can hold hay are read whole (a look at every fourth column misses half the piles).
     * Not the base's own (BaseGuard's box and grounds), and not a pillager outpost's: no village has the dark oak of its tower
     * beside birch planks. Null with none.
     */
    static BlockPos hayNear(Level level, Iterable<ChunkPos> loaded, double fromX, double fromZ, double minDist) {
        List<ChunkPos> outposts = new ArrayList<>();
        List<BlockPos> hay = new ArrayList<>();
        BaseGuard.Box base = BaseGuard.box();
        for (ChunkPos c : loaded) {
            if (!level.getChunkSource().hasChunk(c.x(), c.z())) continue;
            net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunk(c.x(), c.z());
            net.minecraft.world.level.chunk.LevelChunkSection[] sections = chunk.getSections();
            boolean darkOak = false, birch = false;
            for (int i = 0; i < sections.length; i++) {
                net.minecraft.world.level.chunk.LevelChunkSection s = sections[i];
                if (s == null || s.hasOnlyAir()) continue;
                darkOak |= s.maybeHas(b -> b.is(net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS));
                birch |= s.maybeHas(b -> b.is(net.minecraft.world.level.block.Blocks.BIRCH_PLANKS));
                if (!s.maybeHas(b -> b.is(net.minecraft.world.level.block.Blocks.HAY_BLOCK))) continue;
                int y0 = chunk.getSectionYFromSectionIndex(i) * 16;
                for (int x = 0; x < 16; x++)
                    for (int z = 0; z < 16; z++)
                        for (int y = 15; y >= 0; y--) {
                            if (!s.getBlockState(x, y, z).is(net.minecraft.world.level.block.Blocks.HAY_BLOCK)) continue;
                            hay.add(new BlockPos(c.getMinBlockX() + x, y0 + y, c.getMinBlockZ() + z));
                            break;
                        }
            }
            if (darkOak && birch) outposts.add(c);
        }
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (BlockPos at : hay) {
            double d = Math.hypot(at.getX() + 0.5 - fromX, at.getZ() + 0.5 - fromZ);
            if (d < minDist || d >= bestD || ofOutpost(at.getX() >> 4, at.getZ() >> 4, outposts)) continue;
            if (base != null && (base.contains(at.getX(), at.getY(), at.getZ()) || base.inGrounds(at.getX(), at.getY(), at.getZ()))) continue;
            // under a roof the flight cannot land by it: the walk finds that one
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) - 1 > at.getY()) continue;
            best = at;
            bestD = d;
        }
        return best;
    }

    /** A chunk this near one of the outposts' (pure, BiomeWantTest). */
    static boolean ofOutpost(int chunkX, int chunkZ, List<ChunkPos> outposts) {
        for (ChunkPos o : outposts)
            if (Math.abs(o.x() - chunkX) <= OUTPOST_CHUNKS && Math.abs(o.z() - chunkZ) <= OUTPOST_CHUNKS) return true;
        return false;
    }

    /** The biome at the top of the column (x, z) is one of w's. */
    static boolean biomeIs(Level level, int x, int z, Where w) {
        int top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), level.getMinY());
        return level.getBiome(new BlockPos(x, top, z)).unwrapKey().map(k -> w.biomes().contains(k.identifier().getPath())).orElse(false);
    }

    /** A copy of the loaded chunks, so the caller may walk it while the tracker changes. */
    public static List<ChunkPos> copy(Iterable<ChunkPos> loaded) {
        List<ChunkPos> out = new ArrayList<>();
        for (ChunkPos c : loaded) out.add(c);
        return out;
    }
}
