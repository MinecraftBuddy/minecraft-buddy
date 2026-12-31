package adris.altoclef.util.helpers;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.Set;

/**
 * (Tuning surface_wander, off: 18 Dec 2026) What a wander looks for when that only grows on the surface, and the rules that
 * keep such a wander up there. A wander for a surface plant went into the caves: the XZ goals of Baritone's explore pull every
 * node's heuristic to exploreMaintainY (64), which above y 64 rewards going down, and dripstone caves lie under high inland
 * land. realfort-nooit r14 (16 orange tulips) spent the last 13 of its 30 minutes in dripstone caves; realfort-idnaam5-proef
 * r2 (4 stripped acacia logs) was in a dripstone cave at y 3-60 when its biome flight came due ('line waits: no open sky') and
 * came out too late in the day for it; red tulips (wide2/wide3 r25) and cornflowers (wide1 r256) the same before. With the
 * switch on the explore's heuristic aims at the surface over each node's column instead (ExploreProcess.SurfaceGoal), and a
 * wander begun or ticking DEEP or more under the surface with no sky in view climbs out first (TimeoutWanderTask,
 * SurfaceClimbTask), with a hold of GIVEN_UP_HOLD after a climb given up.
 * <p>
 * The holder is set every tick the mine task wanders (MineAndCollectTask's wander, CollectStrippedLogTask's search,
 * CollectCropTask's for a crop), with the
 * switch off too: the wander's depth line says what it wanders for either way. It lapses HOLD_TICKS after the last tick.
 * <p>
 * Surface only: the small and tall flowers, sugar cane, cactus, red sand and red sandstone, pumpkin, melon, bamboo, sweet berries, cocoa, the fields' crops
 * and hay, and the logs,
 * wood, leaves and saplings of the trees that grow in some biomes only (BiomeWant: acacia, cherry, jungle, mangrove, dark oak,
 * pale oak, poplar, spruce, birch), and oak leaves and saplings. Not grass, ferns or azalea (lush caves have them), not oak logs (every run's first wood: LogReach,
 * log_far_surface and next_pick_more already climb for logs, and two climbs would fight), not what also generates under the
 * ground (glow berries, moss, dripstone, mushrooms, spore blossoms, dripleaves) and not ores, stone or mob drops.
 */
public final class SurfaceWant {
    public static final String SWITCH = "surface_wander";
    // this many blocks or more between the feet and the surface over the column: under the ground, not in a ditch
    // (SmeltSurface.GO_UP_DEPTH's line)
    public static final int DEEP = 8;
    // the holder lapses this long after the wander's last tick (BiomeWant.FRESH_TICKS)
    public static final long HOLD_TICKS = 60;
    // after a climb given up, no new one for this long (SurfaceFoodTask.GIVEN_UP_HOLD): a climb that cannot get out is not
    // begun again after every fight and restart of the wander (r14 began its wander 24 times in 30 minutes)
    public static final long GIVEN_UP_HOLD = 15 * 1200;
    // a wander made anew takes over the climb under way when that last ticked at most this long ago and this near (blocks
    // across): the mine task makes a new wander each time it comes back from a block it saw, and a climb begun afresh each
    // time would start its stuck clock afresh and never be given up
    public static final long RESUME_TICKS = 5 * 1200;
    public static final double RESUME_NEAR = 32;

    static final Set<String> FLOWERS = Set.of(
            "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip",
            "oxeye_daisy", "cornflower", "lily_of_the_valley", "open_eyeblossom", "closed_eyeblossom", "pink_petals", "wildflowers",
            "cactus_flower", "sunflower", "lilac", "rose_bush", "peony");
    static final Set<String> PLANTS = Set.of(
            "sugar_cane", "cactus", "pumpkin", "melon", "melon_slice", "bamboo", "bamboo_sapling", "sweet_berry_bush", "sweet_berries", "cocoa",
            "cocoa_beans", "lily_pad", "bush", "firefly_bush", "red_shrub", "short_dry_grass", "tall_dry_grass", "snow", "snow_block", "snowball",
            // (28 Dec 2026) for apples and saplings, with their want (BiomeWant.OAK): 47 of 52 searches of such an order began in caves
            "oak_leaves", "oak_sapling",
            // (31 Dec 2026) the badlands' own ground: such an order's flight came due in a cave, where the search went on for 13 minutes
            // until a warden killed the buddy
            "red_sand", "red_sandstone",
            // the poplar has leaves in three autumn colours and none plain
            "orange_poplar_leaves", "red_poplar_leaves", "yellow_poplar_leaves");
    // (19 Dec 2026) the fields' crops and hay: villages and outposts, never under the ground. a search for wheat spent at least
    // 9 of its 40 minutes in caves (realfort-dorp2-proef r4). the bell too: it has no recipe, a village's square holds one
    static final Set<String> FIELDS = Set.of("wheat", "hay_block", "bell", "carrots", "potatoes", "beetroots");
    static final Set<String> BIOME_TREES = Set.of("acacia", "cherry", "jungle", "mangrove", "dark_oak", "pale_oak",
            // (22 Dec 2026) a flight for poplar wood came due under the ground and waited there for open sky until too late in the day
            // (cascade, realfort-populier1-hout run 2)
            "poplar",
            // (23 Dec 2026) with its want (BiomeWant.SPRUCE): six of the 40 minutes of such an order went by in caves
            "spruce",
            // (26 Dec 2026) with its want (BiomeWant.BIRCH)
            "birch");

    /** A block or item id (with or without the namespace) that only grows on the surface. Pure. */
    public static boolean surfaceOnly(String id) {
        String s = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
        if (FLOWERS.contains(s) || PLANTS.contains(s) || FIELDS.contains(s) || s.equals("mangrove_roots") || s.equals("mangrove_propagule")) return true;
        for (String part : new String[]{"_log", "_wood", "_leaves", "_sapling"}) {
            if (s.endsWith(part)) {
                String tree = s.substring(0, s.length() - part.length());
                if (tree.startsWith("stripped_")) tree = tree.substring("stripped_".length());
                return BIOME_TREES.contains(tree);
            }
        }
        return false;
    }

    public static boolean surfaceOnly(Block block) {
        return surfaceOnly(BuiltInRegistries.BLOCK.getKey(block).getPath());
    }

    public static boolean surfaceOnly(Item item) {
        return surfaceOnly(BuiltInRegistries.ITEM.getKey(item).getPath());
    }

    /**
     * The first id when every one of them is surface only, else null: a wander that may also find what it wants under the
     * ground (any log, oak among them) is no surface want. Pure.
     */
    public static String firstIfAll(String... ids) {
        if (ids.length == 0) return null;
        for (String id : ids) {
            if (!surfaceOnly(id)) return null;
        }
        String s = ids[0];
        return s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s;
    }

    /** The feet are DEEP or more under the surface over their column (its MOTION_BLOCKING_NO_LEAVES height). Pure. */
    public static boolean deep(int feetY, int surfaceY) {
        return surfaceY - feetY >= DEEP;
    }

    // ---------- the holder ----------

    private record Hold(String what, long at) {
    }

    private static volatile Hold hold;
    private static volatile long givenUpAt = Long.MIN_VALUE;
    // (18 Dec 2026) after any climb's end, no new one for this long: the wander's start and the climb's end read the sky one
    // tick apart, and a climb begun 12 under the heightmap's surface ended at once 'sky in view', 1456 times in 30 minutes
    // (realfort-oppervlak-proef run 1)
    public static final long ENDED_HOLD = 30 * 20;
    private static volatile long endedAt = Long.MIN_VALUE;

    private SurfaceWant() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    /**
     * (21 Dec 2026) The animals that live on the surface alone, by class: 26.3 spawns them on grass, sand or snow in the light. A
     * search for sheep that began at y -16, where the order had dug its lapis, stayed below for some twenty minutes
     * (realfort-wide4 r2, 16 light blue wool).
     */
    static final java.util.Map<Class<?>, String> ANIMALS = java.util.Map.of(
            net.minecraft.world.entity.animal.sheep.Sheep.class, "sheep",
            net.minecraft.world.entity.animal.cow.Cow.class, "cow",
            net.minecraft.world.entity.animal.chicken.Chicken.class, "chicken",
            net.minecraft.world.entity.animal.pig.Pig.class, "pig",
            net.minecraft.world.entity.animal.rabbit.Rabbit.class, "rabbit");

    /** A tick of a wander for an animal of this class: a want when it lives on the surface alone, else nothing. */
    public static void wanderAnimal(Class<?> kind, long now) {
        String what = kind == null ? null : ANIMALS.get(kind);
        if (what == null) return;
        want(what, now);
        // (animal_line) the order's own animal: the wander's rings time out into the order's line
        BiomeWant.wanderAnimal(what, now);
    }

    /**
     * (24 Dec 2026) A tick of a wander for a fish that lives in the sea alone, for the order's line to the shore: a want while that line
     * is on (BiomeWant.FISH, with fish_swim), else nothing.
     */
    public static void wanderFish(String fish, long now) {
        if (BiomeWant.fishLine(fish)) want(fish, now);
    }

    /** A tick of a wander for {@code what} (an id), at game tick now. */
    public static void want(String what, long now) {
        hold = new Hold(what, now);
    }

    /** A tick of the mine task's wander for these blocks: a want when every one of them is surface only, else nothing. */
    public static void wander(Block[] blocks, long now) {
        String[] ids = new String[blocks.length];
        for (int i = 0; i < blocks.length; i++) ids[i] = BuiltInRegistries.BLOCK.getKey(blocks[i]).getPath();
        String what = firstIfAll(ids);
        if (what != null) want(what, now);
    }

    /** A wander for something only on the surface is under way at game tick now. */
    public static boolean active(long now) {
        return what(now) != null;
    }

    /** What the wander under way wants, null when none (or it lapsed). */
    public static String what(long now) {
        Hold h = hold;
        return h != null && now >= h.at() && now - h.at() <= HOLD_TICKS ? h.what() : null;
    }

    public static void clear() {
        hold = null;
        givenUpAt = Long.MIN_VALUE;
        endedAt = Long.MIN_VALUE;
    }

    /** A climb out was given up at game tick now. */
    public static void givenUp(long now) {
        givenUpAt = now;
    }

    /** A climb ended (any way) at game tick now. */
    public static void ended(long now) {
        endedAt = now;
    }

    /** A climb was given up less than GIVEN_UP_HOLD before now, or ended less than ENDED_HOLD before now: no new one yet. */
    public static boolean climbHeld(long now) {
        return climbHeld(givenUpAt, now) || endedHeld(endedAt, now);
    }

    static boolean endedHeld(long at, long now) {
        return at != Long.MIN_VALUE && now >= at && now - at < ENDED_HOLD;
    }

    static boolean climbHeld(long at, long now) {
        return at != Long.MIN_VALUE && now >= at && now - at < GIVEN_UP_HOLD;
    }

    /** A climb that last ticked at lastTick, distAcross blocks from the feet, is taken over by a wander at now. Pure. */
    public static boolean resumes(long lastTick, long now, double distAcross) {
        return lastTick != Long.MIN_VALUE && now >= lastTick && now - lastTick <= RESUME_TICKS && distAcross <= RESUME_NEAR;
    }

    /** The wander's depth line, written with the switch off too. Pure. */
    public static String depthLine(int feetY, int surfaceY, boolean sky, String what, boolean on) {
        return "wander depth: feet y " + feetY + ", surface y " + surfaceY + ", sky " + (sky ? "open" : "closed") + ", surface want "
                + (what != null ? what : "none") + " (" + SWITCH + " " + (on ? "on" : "off") + ")";
    }
}
