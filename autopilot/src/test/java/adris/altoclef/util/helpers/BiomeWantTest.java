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
        assertEquals(java.util.Set.of("cherry_grove"), BiomeWant.of("cherry_leaves").biomes());
    }

    @Test
    public void madeOrWidespreadBlocksWalk() {
        // terracotta, mud and packed ice are made; dead bushes, huge mushrooms, tulips and spruce grow in many biomes
        for (String id : new String[]{"terracotta", "mud", "packed_ice", "dead_bush", "red_mushroom_block", "red_tulip", "spruce_log",
                "sand", "oak_log", "stone"}) {
            assertNull(id, BiomeWant.of(id));
        }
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
}
