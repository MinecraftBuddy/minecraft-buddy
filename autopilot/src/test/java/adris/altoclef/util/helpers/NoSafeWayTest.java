package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import org.junit.Test;

// (no_safe_way) the orders whose only way is one the buddy keeps off, and what in the bag or the known chests leaves them one
public class NoSafeWayTest {

    private static ToIntFunction<String> bag(Map<String, Integer> have) {
        return id -> have.getOrDefault(id, 0);
    }

    private static final ToIntFunction<String> EMPTY = id -> 0;
    private static final Predicate<String> NOWHERE = id -> false;

    private static Predicate<String> stored(String... ids) {
        Set<String> set = Set.of(ids);
        return set::contains;
    }

    @Test
    public void tallGrassAndLargeFernHaveNoWay() {
        assertEquals(NoSafeWay.PLANT, NoSafeWay.why("tall_grass", 1, EMPTY, NOWHERE));
        assertEquals(NoSafeWay.PLANT, NoSafeWay.why("minecraft:large_fern", 4, EMPTY, NOWHERE));
        // some in the bag but short of the count: the rest still cannot be got
        assertEquals(NoSafeWay.PLANT, NoSafeWay.why("tall_grass", 4, bag(Map.of("tall_grass", 2)), NOWHERE));
        // in a known chest: the resource task fetches it
        assertNull(NoSafeWay.why("tall_grass", 1, EMPTY, stored("tall_grass")));
        // done already
        assertNull(NoSafeWay.why("tall_grass", 2, bag(Map.of("tall_grass", 2)), NOWHERE));
    }

    @Test
    public void netheriteGearNeedsTheTemplate() {
        for (String piece : new String[]{"netherite_helmet", "netherite_sword", "netherite_shovel", "netherite_hoe", "netherite_chestplate"}) {
            assertEquals(piece, NoSafeWay.TEMPLATE, NoSafeWay.why(piece, 1, EMPTY, NOWHERE));
            assertNull(piece, NoSafeWay.why(piece, 1, bag(Map.of("netherite_upgrade_smithing_template", 1)), NOWHERE));
            assertNull(piece, NoSafeWay.why(piece, 1, EMPTY, stored("netherite_upgrade_smithing_template")));
        }
        // a template for each piece still needed
        assertEquals(NoSafeWay.TEMPLATE, NoSafeWay.why("netherite_sword", 2, bag(Map.of("netherite_upgrade_smithing_template", 1)), NOWHERE));
        assertNull(NoSafeWay.why("netherite_sword", 2, bag(Map.of("netherite_upgrade_smithing_template", 1, "netherite_sword", 1)), NOWHERE));
        // the template as the order
        assertEquals(NoSafeWay.TEMPLATE, NoSafeWay.why("netherite_upgrade_smithing_template", 1, EMPTY, NOWHERE));
        // the netherite ingot and the debris keep their ways
        assertNull(NoSafeWay.why("netherite_ingot", 1, EMPTY, NOWHERE));
        assertNull(NoSafeWay.why("ancient_debris", 1, EMPTY, NOWHERE));
    }

    @Test
    public void potatoesComeFromTheBagOrAChest() {
        assertEquals(NoSafeWay.POTATO, NoSafeWay.why("baked_potato", 3, EMPTY, NOWHERE));
        assertEquals(NoSafeWay.POTATO, NoSafeWay.why("potato", 1, EMPTY, NOWHERE));
        assertNull(NoSafeWay.why("baked_potato", 3, bag(Map.of("potato", 3)), NOWHERE));
        assertEquals(NoSafeWay.POTATO, NoSafeWay.why("baked_potato", 3, bag(Map.of("potato", 2)), NOWHERE));
        assertNull(NoSafeWay.why("baked_potato", 3, bag(Map.of("potato", 2, "baked_potato", 1)), NOWHERE));
        assertNull(NoSafeWay.why("baked_potato", 3, EMPTY, stored("potato")));
        assertNull(NoSafeWay.why("baked_potato", 3, EMPTY, stored("baked_potato")));
        assertNull(NoSafeWay.why("potato", 1, EMPTY, stored("potato")));
    }

    @Test
    public void beetrootsComeFromTheBagOrAChest() {
        for (String id : new String[]{"beetroot", "beetroot_soup"}) {
            assertEquals(id, NoSafeWay.BEETROOT, NoSafeWay.why(id, 1, EMPTY, NOWHERE));
            assertNull(id, NoSafeWay.why(id, 1, EMPTY, stored(id)));
        }
        assertNull(NoSafeWay.why("beetroot_soup", 1, EMPTY, stored("beetroot")));
        assertNull(NoSafeWay.why("beetroot_soup", 1, bag(Map.of("beetroot", 6)), NOWHERE));
        // seeds and carrots did come home from a walk
        assertNull(NoSafeWay.why("beetroot_seeds", 16, EMPTY, NOWHERE));
        assertNull(NoSafeWay.why("carrot", 16, EMPTY, NOWHERE));
    }

    @Test
    public void rabbitStewNeedsAPotatoToo() {
        assertEquals(NoSafeWay.POTATO, NoSafeWay.why("rabbit_stew", 1, EMPTY, NOWHERE));
        assertNull(NoSafeWay.why("rabbit_stew", 1, bag(Map.of("potato", 1)), NOWHERE));
        assertNull(NoSafeWay.why("rabbit_stew", 1, bag(Map.of("baked_potato", 1)), NOWHERE));
        assertNull(NoSafeWay.why("rabbit_stew", 2, bag(Map.of("baked_potato", 1, "potato", 1)), NOWHERE));
        assertEquals(NoSafeWay.POTATO, NoSafeWay.why("rabbit_stew", 2, bag(Map.of("baked_potato", 1)), NOWHERE));
        assertNull(NoSafeWay.why("rabbit_stew", 1, EMPTY, stored("baked_potato")));
        assertNull(NoSafeWay.why("rabbit_stew", 1, EMPTY, stored("potato")));
        assertEquals(NoSafeWay.POTATO, NoSafeWay.why("poisonous_potato", 4, EMPTY, stored("potato")));
        assertNull(NoSafeWay.why("poisonous_potato", 4, EMPTY, stored("poisonous_potato")));
    }

    @Test
    public void otherOrdersAreLeftAlone() {
        assertNull(NoSafeWay.why("short_grass", 1, EMPTY, NOWHERE));
        assertNull(NoSafeWay.why("glow_lichen", 1, EMPTY, NOWHERE));
        assertNull(NoSafeWay.why("kelp", 1, EMPTY, NOWHERE));
        assertNull(NoSafeWay.why(null, 1, EMPTY, NOWHERE));
    }
}
