package adris.altoclef.util.helpers;

import org.junit.Test;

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
}
