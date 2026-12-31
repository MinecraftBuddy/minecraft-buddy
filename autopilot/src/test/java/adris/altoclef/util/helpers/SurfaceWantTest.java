package adris.altoclef.util.helpers;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (surface_wander) what only grows on the surface, how deep is under the ground, and the holder the wander sets: a tulip
// wander spent its last 13 minutes in dripstone caves (realfort-nooit r14)
public class SurfaceWantTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @After
    public void tearDown() {
        SurfaceWant.clear();
    }

    @Test
    public void surfacePlantsAndTheBiomeBoundTreesAreSurfaceOnly() {
        for (String id : new String[]{"red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "minecraft:orange_tulip", "cornflower",
                "dandelion", "poppy", "sunflower", "rose_bush", "sugar_cane", "cactus", "pumpkin", "melon", "melon_slice", "bamboo",
                "sweet_berry_bush", "sweet_berries", "cocoa", "cocoa_beans", "acacia_log", "acacia_leaves", "acacia_sapling", "acacia_wood",
                "stripped_acacia_log", "cherry_log", "cherry_sapling", "jungle_log", "jungle_sapling", "mangrove_log", "mangrove_roots",
                "mangrove_propagule", "dark_oak_log", "dark_oak_sapling", "pale_oak_log", "pale_oak_sapling", "poplar_log",
                "stripped_poplar_wood", "poplar_sapling", "red_poplar_leaves", "wheat", "hay_block", "bell",
                "carrots", "potatoes", "beetroots"}) {
            assertTrue(id, SurfaceWant.surfaceOnly(id));
        }
    }

    // apples and saplings come out of oak leaves, which no cave has; the logs stay out (below)
    @Test
    public void oakLeavesAreAndTheAnyLogSearchIsNot() {
        assertTrue(SurfaceWant.surfaceOnly("minecraft:oak_leaves"));
        assertTrue(SurfaceWant.surfaceOnly("oak_sapling"));
        assertTrue(SurfaceWant.surfaceOnly("red_sand"));
        assertTrue(SurfaceWant.surfaceOnly("minecraft:red_sandstone"));
        assertNull(SurfaceWant.firstIfAll("oak_log", "birch_log"));
    }

    // lush caves have grass, ferns and azalea; oak wood is every run's first wood, which the log climbs see to;
    // the rest also generates under the ground, or is no plant
    @Test
    public void whatCavesHaveTooAndTheCommonTreesAreNot() {
        for (String id : new String[]{"short_grass", "tall_grass", "fern", "large_fern", "azalea", "flowering_azalea", "azalea_leaves",
                "oak_log", "oak_wood", "stripped_oak_log", "minecraft:oak_log",
                "glow_berries", "cave_vines", "moss_block", "moss_carpet", "pointed_dripstone", "dripstone_block", "red_mushroom",
                "brown_mushroom", "spore_blossom", "big_dripleaf", "small_dripleaf", "iron_ore", "stone", "rotten_flesh", "crimson_stem",
                "warped_stem", "sand", "sandstone", "wheat_seeds", "nether_wart"}) {
            assertFalse(id, SurfaceWant.surfaceOnly(id));
        }
    }

    // a typo in the lists would never match a block
    @Test
    public void everyListedIdIsABlockOrAnItem() {
        java.util.Set<String> all = new java.util.HashSet<>(SurfaceWant.FLOWERS);
        all.addAll(SurfaceWant.PLANTS);
        all.addAll(SurfaceWant.FIELDS);
        all.add("mangrove_roots");
        all.add("mangrove_propagule");
        for (String tree : SurfaceWant.BIOME_TREES) {
            all.add(tree + "_log");
            all.add(tree + "_wood");
            // the poplar's leaves are listed by colour
            if (!tree.equals("poplar")) all.add(tree + "_leaves");
            // the mangrove's sapling is the propagule
            if (!tree.equals("mangrove")) all.add(tree + "_sapling");
        }
        for (String id : all) {
            Identifier key = Identifier.withDefaultNamespace(id);
            assertTrue(id, BuiltInRegistries.BLOCK.containsKey(key) || BuiltInRegistries.ITEM.containsKey(key));
        }
        assertTrue(SurfaceWant.surfaceOnly(Blocks.ORANGE_TULIP));
        assertTrue(SurfaceWant.surfaceOnly(Items.SWEET_BERRIES));
        assertFalse(SurfaceWant.surfaceOnly(Blocks.OAK_LOG));
    }

    // every block of the wander surface only, or no want: any log may be oak, found in a cave's mineshaft as well
    @Test
    public void aWanderIsASurfaceWantOnlyWhenAllItLooksForIs() {
        assertEquals("orange_tulip", SurfaceWant.firstIfAll("minecraft:orange_tulip"));
        assertEquals("red_tulip", SurfaceWant.firstIfAll("red_tulip", "cornflower", "dandelion"));
        assertNull(SurfaceWant.firstIfAll("acacia_log", "oak_log"));
        assertNull(SurfaceWant.firstIfAll());
        SurfaceWant.wander(new Block[]{Blocks.ACACIA_LOG, Blocks.OAK_LOG}, 1000);
        assertNull(SurfaceWant.what(1000));
        SurfaceWant.wander(new Block[]{Blocks.ACACIA_LOG}, 1000);
        assertEquals("acacia_log", SurfaceWant.what(1000));
    }

    @Test
    public void eightOrMoreUnderTheSurfaceIsDeep() {
        assertTrue(SurfaceWant.deep(60, 68));
        assertFalse(SurfaceWant.deep(61, 68));
        // r2's cave at y 3 under land at 60
        assertTrue(SurfaceWant.deep(3, 60));
        assertFalse("on a hill over the column's top", SurfaceWant.deep(70, 68));
    }

    @Test
    public void theWantLapsesThreeSecondsAfterTheWandersLastTick() {
        assertNull(SurfaceWant.what(1000));
        assertFalse(SurfaceWant.active(1000));
        SurfaceWant.want("orange_tulip", 1000);
        assertTrue(SurfaceWant.active(1000));
        assertEquals("orange_tulip", SurfaceWant.what(1000 + SurfaceWant.HOLD_TICKS));
        assertFalse(SurfaceWant.active(1001 + SurfaceWant.HOLD_TICKS));
        assertFalse("a clock that went back (a new world)", SurfaceWant.active(999));
    }

    @Test
    public void noClimbForFifteenGameMinutesAfterOneGivenUp() {
        assertFalse("none given up", SurfaceWant.climbHeld(5000));
        SurfaceWant.givenUp(10_000);
        assertTrue(SurfaceWant.climbHeld(10_000));
        assertTrue(SurfaceWant.climbHeld(10_000 + SurfaceWant.GIVEN_UP_HOLD - 1));
        assertFalse(SurfaceWant.climbHeld(10_000 + SurfaceWant.GIVEN_UP_HOLD));
        assertFalse("a clock that went back", SurfaceWant.climbHeld(9_000));
        assertEquals(15 * 1200, SurfaceWant.GIVEN_UP_HOLD);
    }

    // a new wander takes over the climb an earlier one left a moment ago here, not one from long ago or far off
    @Test
    public void aNewWanderTakesOverARecentClimbNearby() {
        assertFalse("no climb yet", SurfaceWant.resumes(Long.MIN_VALUE, 1000, 0));
        assertTrue(SurfaceWant.resumes(1000, 1001, 0));
        assertTrue(SurfaceWant.resumes(1000, 1000 + SurfaceWant.RESUME_TICKS, SurfaceWant.RESUME_NEAR));
        assertFalse(SurfaceWant.resumes(1000, 1001 + SurfaceWant.RESUME_TICKS, 0));
        assertFalse(SurfaceWant.resumes(1000, 1001, SurfaceWant.RESUME_NEAR + 1));
        assertFalse("a clock that went back", SurfaceWant.resumes(1000, 900, 0));
    }

    @Test
    public void theDepthLine() {
        assertEquals("wander depth: feet y 34, surface y 88, sky closed, surface want orange_tulip (surface_wander off)",
                SurfaceWant.depthLine(34, 88, false, "orange_tulip", false));
        assertEquals("wander depth: feet y 70, surface y 70, sky open, surface want none (surface_wander on)",
                SurfaceWant.depthLine(70, 70, true, null, true));
    }

    // after any climb's end a new one waits half a minute (realfort-oppervlak-proef run 1: begun and ended 1456 times)
    @Test
    public void aClimbEndedHoldsTheNextHalfAMinute() {
        assertTrue(SurfaceWant.endedHeld(1000, 1000));
        assertTrue(SurfaceWant.endedHeld(1000, 1000 + SurfaceWant.ENDED_HOLD - 1));
        assertFalse(SurfaceWant.endedHeld(1000, 1000 + SurfaceWant.ENDED_HOLD));
        assertFalse(SurfaceWant.endedHeld(Long.MIN_VALUE, 1000));
        SurfaceWant.clear();
        SurfaceWant.ended(5000);
        assertTrue(SurfaceWant.climbHeld(5100));
        assertFalse(SurfaceWant.climbHeld(5000 + SurfaceWant.ENDED_HOLD));
        SurfaceWant.clear();
    }

    @Test
    public void anAnimalOfTheSurfaceIsAWantAndAMonsterOrASquidIsNone() {
        SurfaceWant.clear();
        SurfaceWant.wanderAnimal(net.minecraft.world.entity.monster.zombie.Zombie.class, 100);
        SurfaceWant.wanderAnimal(null, 100);
        assertNull(SurfaceWant.what(100));
        SurfaceWant.wanderAnimal(net.minecraft.world.entity.animal.sheep.Sheep.class, 100);
        assertEquals("sheep", SurfaceWant.what(100));
        assertTrue(SurfaceWant.surfaceOnly("lily_pad"));
        SurfaceWant.clear();
    }

    // cod lives in the sea alone and its order's flight wants open sky; salmon swims in rivers too and has no line. (fish_swim off:
    // BiomeWantTest.codIsLookedForByTheBeach)
    @Test
    public void codIsAWantOfItsLine() {
        SurfaceWant.clear();
        SurfaceWant.wanderFish("salmon", 100);
        assertNull(SurfaceWant.what(100));
        SurfaceWant.wanderFish("cod", 100);
        assertEquals("cod", SurfaceWant.what(100));
        SurfaceWant.clear();
    }
}
