package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (fly_scout) which blocks grow in some biomes only, and where: what 26.3 generates (the critic, 2 Dec 2026)
public class BiomeWantTest {
    @Test
    public void biomeBoundBlocksAndTheirBiomes() {
        BiomeWant.Where w = BiomeWant.of("minecraft:red_sand");
        assertEquals(java.util.Set.of("badlands", "eroded_badlands", "wooded_badlands"), w.biomes());
        assertEquals(java.util.Set.of("red_sand"), w.signs());
        assertTrue(BiomeWant.of("cactus").biomes().contains("desert"));
        assertTrue(BiomeWant.of("cocoa").signs().contains("jungle_leaves"));
        // the sapling's want: the three autumn leaves together
        assertEquals(java.util.Set.of("dappled_forest"), BiomeWant.of("orange_poplar_leaves", "red_poplar_leaves", "yellow_poplar_leaves").biomes());
        assertEquals(java.util.Set.of("dappled_forest"), BiomeWant.of("poplar_log").biomes());
        assertEquals(java.util.Set.of("swamp", "mangrove_swamp"), BiomeWant.of("lily_pad").biomes());
        assertFalse(BiomeWant.forFlowers(BiomeWant.of("lily_pad")));
        assertEquals(java.util.Set.of("cherry_grove"), BiomeWant.of("cherry_leaves").biomes());
    }

    @Test
    public void madeOrWidespreadBlocksWalk() {
        // terracotta, mud and packed ice are made; dead bushes, huge mushrooms, tulips and oak grow in many biomes
        for (String id : new String[]{"terracotta", "mud", "packed_ice", "dead_bush", "red_mushroom_block", "red_tulip",
                "sand", "oak_log", "stone"}) {
            assertNull(id, BiomeWant.of(id));
        }
    }

    // spruce has its line, to the woods full of it alone, and an empty line leaves the order walking; the search for any log does not
    @Test
    public void spruceFliesAndWalksOn() {
        BiomeWant.Where w = BiomeWant.of("minecraft:spruce_log");
        assertEquals(w, BiomeWant.of("spruce_leaves"));
        assertTrue(w.biomes().contains("old_growth_spruce_taiga"));
        assertFalse(w.biomes().contains("snowy_plains"));
        assertFalse(w.biomes().contains("windswept_hills"));
        assertTrue(SurfaceWant.surfaceOnly("stripped_spruce_log"));
        assertTrue(BiomeWant.walksOn(w));
        assertFalse(BiomeWant.walksOn(BiomeWant.of("oak_log", "spruce_log", "acacia_log")));
        assertFalse(BiomeWant.walksOn(BiomeWant.of("cherry_log")));
    }

    // oak by its leaves alone (apples, saplings): the logs are every run's first wood and never fly
    @Test
    public void oakLeavesFlyAndWalkOnAndOakLogsDoNot() {
        BiomeWant.Where w = BiomeWant.of("minecraft:oak_leaves");
        assertTrue(w.biomes().contains("forest"));
        assertFalse(w.biomes().contains("plains"));
        assertTrue(BiomeWant.walksOn(w));
        assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(w));
        assertNull(BiomeWant.of("oak_log"));
    }

    // birch the same: the woods it grows in, not the meadow with its odd tree
    @Test
    public void birchFliesAndWalksOn() {
        BiomeWant.Where w = BiomeWant.of("minecraft:birch_log");
        assertEquals(w, BiomeWant.of("birch_leaves"));
        assertTrue(w.biomes().contains("forest"));
        assertFalse(w.biomes().contains("meadow"));
        assertTrue(SurfaceWant.surfaceOnly("stripped_birch_log"));
        assertTrue(BiomeWant.walksOn(w));
        assertFalse(BiomeWant.walksOn(BiomeWant.of("oak_log", "birch_log", "spruce_log")));
        assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(w));
    }

    @Test
    public void severalBlocksJoinTheirBiomes() {
        BiomeWant.Where w = BiomeWant.of("stone", "acacia_leaves", "jungle_log");
        assertTrue(w.biomes().contains("savanna"));
        assertTrue(w.biomes().contains("jungle"));
        assertTrue(w.signs().contains("acacia_leaves"));
    }

    // cod is for the sea's shore, with fish_swim on only
    @Test
    public void codIsLookedForByTheBeach() throws Exception {
        assertEquals(java.util.Set.of("beach"), BiomeWant.of("cod").biomes());
        assertEquals(java.util.Set.of("beach"), BiomeWant.biomesByBlock().get("cod"));
        assertNull(BiomeWant.of("salmon"));
        String was = System.getProperty("buddy.tuning");
        java.nio.file.Path tuning = java.nio.file.Files.createTempFile("tuning", ".properties");
        java.nio.file.Files.writeString(tuning, FishSwim.SWITCH + "=0");
        System.setProperty("buddy.tuning", tuning.toString());
        assertEquals(0, Tuning.now(FishSwim.SWITCH, 1), 0);
        try {
            assertNull(BiomeWant.of("cod"));
            assertFalse(BiomeWant.fishLine("cod"));
            assertFalse(BiomeWant.biomesByBlock().containsKey("cod"));
        } finally {
            java.nio.file.Files.writeString(tuning, "");
            Tuning.now(FishSwim.SWITCH, 0);
            java.nio.file.Files.deleteIfExists(tuning);
            if (was == null) System.clearProperty("buddy.tuning");
            else System.setProperty("buddy.tuning", was);
        }
        // the line for it goes to the sea seen, else straight on
        assertEquals(BiomeLine.Aim.SEA, BiomeLine.aim(java.util.Set.of("beach")));
        BiomeLine.Sums seen = new BiomeLine.Sums();
        assertEquals("none", BiomeLine.heading(BiomeLine.Aim.SEA, 0, 0, 10, 0, seen).bent());
        for (int i = 0; i < 64; i++) seen.add("cold_ocean", 0, 300);
        assertEquals("ocean", BiomeLine.heading(BiomeLine.Aim.SEA, 0, 0, 10, 0, seen).bent());
        assertEquals(1, BiomeLine.heading(BiomeLine.Aim.SEA, 0, 0, 10, 0, seen).dz(), 1e-9);
    }

    // (tulip_line, off) the tulips are wanted in the flower forest, each tulip its own sign; the cornflower walks either way
    @Test
    public void tulipsAreLookedForInTheFlowerForestWithTheSwitchOn() throws Exception {
        assertNull("off by default", BiomeWant.of("orange_tulip"));
        assertFalse(BiomeWant.biomesByBlock().containsKey("orange_tulip"));
        String was = System.getProperty("buddy.tuning");
        java.nio.file.Path tuning = java.nio.file.Files.createTempFile("tuning", ".properties");
        java.nio.file.Files.writeString(tuning, BiomeWant.TULIP_SWITCH + "=1");
        System.setProperty("buddy.tuning", tuning.toString());
        assertEquals(1, Tuning.now(BiomeWant.TULIP_SWITCH, 0), 0);
        try {
            for (String tulip : new String[]{"red_tulip", "orange_tulip", "white_tulip", "pink_tulip"}) {
                BiomeWant.Where w = BiomeWant.of("minecraft:" + tulip);
                assertEquals(tulip, java.util.Set.of("flower_forest"), w.biomes());
                assertEquals(tulip, java.util.Set.of(tulip), w.signs());
                assertEquals(java.util.Set.of("flower_forest"), BiomeWant.biomesByBlock().get(tulip));
            }
            assertNull(BiomeWant.of("cornflower"));
            assertNull(BiomeWant.of("azure_bluet", "oxeye_daisy"));
            assertEquals(java.util.Set.of("flower_forest", "meadow"), BiomeWant.of("allium").biomes());
            assertEquals(java.util.Set.of("allium"), BiomeWant.of("allium").signs());
            assertEquals(java.util.Set.of("swamp"), BiomeWant.of("blue_orchid").biomes());
            assertEquals(java.util.Set.of("blue_orchid"), BiomeWant.of("blue_orchid").signs());
            assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(BiomeWant.of("allium").biomes()));
            // a flower's biome by itself is no place to land: every column is looked at for the flower itself, and the rest as before
            for (String flower : new String[]{"allium", "blue_orchid", "red_tulip"}) {
                assertTrue(flower, BiomeWant.forFlowers(BiomeWant.of(flower)));
                assertEquals(flower, 1, BiomeWant.step(BiomeWant.of(flower)));
            }
            for (String other : new String[]{"cactus", "jungle_log", "red_sandstone"}) {
                assertFalse(other, BiomeWant.forFlowers(BiomeWant.of(other)));
                assertEquals(other, BiomeWant.STEP, BiomeWant.step(BiomeWant.of(other)));
            }
            assertFalse("a want for both lands by either", BiomeWant.forFlowers(BiomeWant.of("allium", "cactus")));
            // a flower forest is no warm, mountain or sea biome: the line heads outward
            assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(BiomeWant.of("orange_tulip").biomes()));
            // the rest as before
            assertEquals(java.util.Set.of("cherry_grove"), BiomeWant.of("cherry_leaves").biomes());
        } finally {
            java.nio.file.Files.writeString(tuning, "");
            Tuning.now(BiomeWant.TULIP_SWITCH, 0);
            java.nio.file.Files.deleteIfExists(tuning);
            if (was == null) System.clearProperty("buddy.tuning");
            else System.setProperty("buddy.tuning", was);
        }
    }

    // (village_line, on by default since realfort-dorp4, 21 Dec 2026) wheat and hay are looked for where a village holds hay, by the
    // hay itself, and no place is known by it
    @Test
    public void wheatIsLookedForByAVillagesHayWithTheSwitchOn() throws Exception {
        org.junit.Assert.assertNotNull("on by default", BiomeWant.of("wheat"));
        org.junit.Assert.assertNotNull(BiomeWant.of("hay_block"));
        String was = System.getProperty("buddy.tuning");
        java.nio.file.Path tuning = java.nio.file.Files.createTempFile("tuning", ".properties");
        java.nio.file.Files.writeString(tuning, BiomeWant.VILLAGE_SWITCH + "=1");
        System.setProperty("buddy.tuning", tuning.toString());
        assertEquals(1, Tuning.now(BiomeWant.VILLAGE_SWITCH, 0), 0);
        try {
            for (String id : new String[]{"minecraft:wheat", "hay_block"}) {
                BiomeWant.Where w = BiomeWant.of(id);
                assertEquals(id, java.util.Set.of("plains", "meadow", "desert", "savanna"), w.biomes());
                assertEquals(id, java.util.Set.of("hay_block"), w.signs());
                assertTrue(id, BiomeWant.forHay(w));
                // the desert's and the savanna's side is the warm one: the line heads there (the dry check: 11 points better)
                assertEquals(id, BiomeLine.Aim.WARM, BiomeLine.aim(w.biomes()));
            }
            // a plains the buddy knows is no village: the Places' table stays without them
            assertFalse(BiomeWant.biomesByBlock().containsKey("wheat"));
            assertFalse(BiomeWant.biomesByBlock().containsKey("hay_block"));
            assertNull(BiomeWant.of("carrots"));
            assertFalse(BiomeWant.forHay(BiomeWant.of("cactus")));
            assertFalse(BiomeWant.forHay(null));
        } finally {
            java.nio.file.Files.writeString(tuning, "");
            Tuning.now(BiomeWant.VILLAGE_SWITCH, 0);
            java.nio.file.Files.deleteIfExists(tuning);
            if (was == null) System.clearProperty("buddy.tuning");
            else System.setProperty("buddy.tuning", was);
        }
    }

    // the hay of a pillager outpost's targets is no village's: none within OUTPOST_CHUNKS of its tower
    @Test
    public void hayByAnOutpostIsPassedOver() {
        java.util.List<net.minecraft.world.level.ChunkPos> tower = java.util.List.of(new net.minecraft.world.level.ChunkPos(10, -20));
        assertTrue(BiomeWant.ofOutpost(10, -20, tower));
        assertTrue(BiomeWant.ofOutpost(14, -24, tower));
        assertFalse(BiomeWant.ofOutpost(15, -20, tower));
        assertFalse(BiomeWant.ofOutpost(10, -20, java.util.List.of()));
    }

    // (animal_line) which orders hunt an animal, and where it lives
    @Test
    public void ordersThatHuntAnAnimal() {
        assertEquals("sheep", BiomeWant.animalOf("minecraft:light_blue_wool"));
        assertEquals("sheep", BiomeWant.animalOf("white_bed"));
        assertEquals("cow", BiomeWant.animalOf("leather"));
        assertEquals("cow", BiomeWant.animalOf("leather_boots"));
        assertEquals("chicken", BiomeWant.animalOf("feather"));
        assertEquals("rabbit", BiomeWant.animalOf("rabbit_hide"));
        // the cactus for the dye has the order's line; the rest hunts nothing
        for (String id : new String[]{"green_wool", "lime_carpet", "moss_carpet", "pale_moss_carpet", "white_dye", "bedrock", "egg", null})
            assertNull(id, BiomeWant.animalOf(id));
        for (String animal : BiomeWant.ANIMALS.keySet()) {
            assertEquals(animal, BiomeWant.animalIn(BiomeWant.ANIMALS.get(animal)));
            assertTrue(BiomeWant.walksOn(BiomeWant.ANIMALS.get(animal)));
            assertFalse(BiomeWant.biomesByBlock().containsKey(animal));
        }
        assertFalse(BiomeWant.ANIMALS.get("sheep").biomes().contains("snowy_plains"));
        assertTrue(BiomeWant.ANIMALS.get("rabbit").biomes().contains("snowy_plains"));
        assertNull(BiomeWant.animalIn(BiomeWant.of("cactus")));
        assertFalse(BiomeWant.walksOn(BiomeWant.of("cactus")));
    }

    // cod_beach_sea: a beach counts for cod with its water within 96 blocks, for no other want
    @Test
    public void aBeachForCodLiesByItsSea() {
        java.util.List<double[]> sea = java.util.List.of(new double[]{1000, 0}, new double[]{0, 90});
        assertTrue(BiomeWant.bySea(sea, 0, 0));
        assertTrue(BiomeWant.bySea(sea, 904, 0));
        assertFalse(BiomeWant.bySea(sea, 500, 0));
        assertFalse(BiomeWant.bySea(java.util.List.of(), 0, 0));
        assertTrue(BiomeWant.forCod(BiomeWant.FISH.get("cod")));
        assertFalse(BiomeWant.forCod(BiomeWant.TULIPS.get("red_tulip")));
        assertFalse(BiomeWant.forCod(null));
    }

    // (nest_line) the orders that fly for a bee nest; its want walks on, lands by the nest alone and is no place to remember
    @Test
    public void ordersThatWantABeeNest() {
        for (String id : new String[]{"honeycomb", "minecraft:honeycomb_block", "candle", "blue_candle", "beehive", "waxed_copper_chest", "waxed_cut_copper_stairs"})
            assertTrue(id, BiomeWant.ofHoneycomb(id));
        for (String id : new String[]{"copper_chest", "honey_bottle", "bee_nest", "diamond", null}) assertFalse(id, BiomeWant.ofHoneycomb(id));
        assertTrue(BiomeWant.forNest(BiomeWant.NEST));
        assertFalse(BiomeWant.forNest(null));
        assertTrue(BiomeWant.walksOn(BiomeWant.NEST));
        assertNull(BiomeWant.animalIn(BiomeWant.NEST));
        assertFalse(BiomeWant.biomesByBlock().containsKey("bee_nest"));
    }
}
