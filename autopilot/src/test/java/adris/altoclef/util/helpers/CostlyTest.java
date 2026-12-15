package adris.altoclef.util.helpers;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// the costly things of an order: which kinds a stack is of, and that with none switched off every stack passes
public class CostlyTest {

    private static final Set<Costly.Kind> NONE = Set.of();

    @After
    public void clear() {
        Costly.set(List.of());
    }

    private static Set<Costly.Kind> k(String id) {
        return Costly.kinds(id, List.of(), null);
    }

    @Test
    public void theKindsOfAnItem() {
        assertEquals(EnumSet.of(Costly.Kind.ELYTRA), k("elytra"));
        assertEquals(EnumSet.of(Costly.Kind.ELYTRA), k("minecraft:firework_rocket"));
        assertEquals(EnumSet.of(Costly.Kind.DIAMOND_ARMOUR), k("diamond_chestplate"));
        assertEquals(EnumSet.of(Costly.Kind.NETHERITE_ARMOUR), k("netherite_boots"));
        assertEquals(EnumSet.of(Costly.Kind.DIAMOND_TOOLS), k("diamond_pickaxe"));
        assertEquals(EnumSet.of(Costly.Kind.DIAMOND_TOOLS), k("diamond_sword"));
        assertEquals(EnumSet.of(Costly.Kind.NETHERITE_TOOLS), k("netherite_axe"));
        assertEquals(EnumSet.of(Costly.Kind.NETHERITE_TOOLS), k("netherite_spear"));
        assertEquals(EnumSet.of(Costly.Kind.TOTEM), k("totem_of_undying"));
        assertEquals(EnumSet.of(Costly.Kind.SHULKERS), k("shulker_box"));
        assertEquals(EnumSet.of(Costly.Kind.SHULKERS), k("light_blue_shulker_box"));
        // what is not costly
        for (String id : List.of("iron_pickaxe", "iron_chestplate", "golden_helmet", "diamond", "diamond_block", "diamond_horse_armor",
                "netherite_ingot", "shulker_shell", "mace", "trident", "bow", "shield", "potion"))
            assertEquals(id, Set.of(), k(id));
    }

    @Test
    public void mendingOrUnbreakingMakesAnyPieceEnchanted() {
        assertEquals(EnumSet.of(Costly.Kind.ENCHANTED), Costly.kinds("iron_pickaxe", List.of("minecraft:mending"), null));
        assertEquals(EnumSet.of(Costly.Kind.ENCHANTED), Costly.kinds("bow", List.of("unbreaking", "power"), null));
        assertEquals(EnumSet.of(Costly.Kind.DIAMOND_TOOLS, Costly.Kind.ENCHANTED),
            Costly.kinds("diamond_pickaxe", List.of("efficiency", "mending"), null));
        assertEquals(Set.of(), Costly.kinds("iron_sword", List.of("sharpness"), null));
    }

    @Test
    public void aPotionWithAnEffectIsAPotionAWaterBottleIsNot() {
        assertEquals(EnumSet.of(Costly.Kind.POTIONS), Costly.kinds("potion", List.of(), "fire_resistance"));
        assertEquals(EnumSet.of(Costly.Kind.POTIONS), Costly.kinds("splash_potion", List.of(), "long_fire_resistance"));
        assertEquals(EnumSet.of(Costly.Kind.POTIONS), Costly.kinds("lingering_potion", List.of(), "minecraft:healing"));
        assertEquals(Set.of(), Costly.kinds("potion", List.of(), "water"));
        assertEquals(Set.of(), Costly.kinds("potion", List.of(), "awkward"));
        assertEquals(Set.of(), Costly.kinds("potion", List.of(), null));
        assertEquals(Set.of(), Costly.kinds("tipped_arrow", List.of(), "poison"));
    }

    @Test
    public void withNoneOffEveryStackPasses() {
        for (String id : List.of("elytra", "diamond_chestplate", "netherite_sword", "totem_of_undying", "shulker_box", "potion"))
            assertTrue(id, Costly.keeps(id, List.of("mending"), "fire_resistance", NONE));
        assertFalse(Costly.any());
        assertEquals(Set.of(), Costly.off());
    }

    @Test
    public void aKindOffLeavesItsPiecesOnly() {
        Set<Costly.Kind> off = EnumSet.of(Costly.Kind.ELYTRA, Costly.Kind.ENCHANTED);
        assertFalse(Costly.keeps("elytra", List.of(), null, off));
        assertFalse(Costly.keeps("firework_rocket", List.of(), null, off));
        assertFalse(Costly.keeps("iron_pickaxe", List.of("mending"), null, off));
        assertTrue(Costly.keeps("iron_pickaxe", List.of(), null, off));
        assertTrue(Costly.keeps("diamond_pickaxe", List.of("efficiency"), null, off));
        assertTrue(Costly.keeps("potion", List.of(), "fire_resistance", off));
        Costly.set(off);
        assertTrue(Costly.any());
        assertEquals(off, Costly.off());
        Costly.set(null);
        assertFalse(Costly.any());
    }
}
