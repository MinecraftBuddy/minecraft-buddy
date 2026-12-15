package adris.altoclef.util.helpers;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

// the costly things of an order (docs/obtain.md, "Costly things"): kinds of the player's own pieces that stay at the base. a
// kind switched off is not taken from a chest (ContainerCache does not see it, the pickups that fetch gear leave it), and
// what the buddy wears or carries of it when the order starts goes into the base's chests first (the mod's pack leg). what
// the buddy makes or finds on the way is its own and is used. set by the mod from its settings at an order's start and when
// a setting changes; with none off (the default, and every rig run) every stack passes and nothing anywhere is different.
// the core is pure (an item id, its enchantments and its potion in, a kind out), so it is tested without a game
public final class Costly {
    private Costly() {}

    public enum Kind {
        // the elytra, with its rockets
        ELYTRA,
        DIAMOND_ARMOUR,
        NETHERITE_ARMOUR,
        // tools and weapons: sword, spear, pickaxe, axe, shovel, hoe
        DIAMOND_TOOLS,
        NETHERITE_TOOLS,
        // any piece with Mending or Unbreaking
        ENCHANTED,
        TOTEM,
        // a potion, splash or lingering potion with an effect; water bottles and the brew's plain bases are no potion here
        POTIONS,
        // a shulker box of any colour, with what is in it
        SHULKERS
    }

    private static final Set<String> ARMOUR = Set.of("helmet", "chestplate", "leggings", "boots");
    private static final Set<String> TOOLS = Set.of("sword", "spear", "pickaxe", "axe", "shovel", "hoe");
    private static final Set<String> POTION_ITEMS = Set.of("potion", "splash_potion", "lingering_potion");
    // a potion's contents that hold no effect: the water bottle and the brew's first steps
    private static final Set<String> PLAIN = Set.of("water", "mundane", "thick", "awkward");
    private static final Set<String> KEEP_ENCHANTS = Set.of("mending", "unbreaking");

    // the kinds switched off now; empty: every stack passes
    private static volatile Set<Kind> off = Set.of();

    public static void set(Collection<Kind> kinds) {
        off = kinds == null || kinds.isEmpty() ? Set.of() : Set.copyOf(kinds);
    }

    public static Set<Kind> off() {
        return off;
    }

    // some kind is off: only then does anything filter
    public static boolean any() {
        return !off.isEmpty();
    }

    // the kinds a stack is of (a Mending diamond pickaxe is both diamond tools and enchanted): its item id without the
    // namespace, the ids of its enchantments, its potion (null for none)
    public static Set<Kind> kinds(String id, Collection<String> enchantments, String potion) {
        Set<Kind> out = EnumSet.noneOf(Kind.class);
        if (id == null) return out;
        String item = id.startsWith("minecraft:") ? id.substring(10) : id;
        if (item.equals("elytra") || item.equals("firework_rocket")) out.add(Kind.ELYTRA);
        if (item.equals("totem_of_undying")) out.add(Kind.TOTEM);
        if (item.equals("shulker_box") || item.endsWith("_shulker_box")) out.add(Kind.SHULKERS);
        int us = item.indexOf('_');
        if (us > 0) {
            String tier = item.substring(0, us), piece = item.substring(us + 1);
            if (tier.equals("diamond") && ARMOUR.contains(piece)) out.add(Kind.DIAMOND_ARMOUR);
            if (tier.equals("netherite") && ARMOUR.contains(piece)) out.add(Kind.NETHERITE_ARMOUR);
            if (tier.equals("diamond") && TOOLS.contains(piece)) out.add(Kind.DIAMOND_TOOLS);
            if (tier.equals("netherite") && TOOLS.contains(piece)) out.add(Kind.NETHERITE_TOOLS);
        }
        if (POTION_ITEMS.contains(item) && potion != null && !PLAIN.contains(plain(potion))) out.add(Kind.POTIONS);
        if (enchantments != null)
            for (String e : enchantments) if (e != null && KEEP_ENCHANTS.contains(plain(e))) out.add(Kind.ENCHANTED);
        return out;
    }

    // the stack may come into the bag: none of its kinds is off
    public static boolean keeps(String id, Collection<String> enchantments, String potion, Set<Kind> off) {
        if (off == null || off.isEmpty()) return true;
        for (Kind k : kinds(id, enchantments, potion)) if (off.contains(k)) return false;
        return true;
    }

    private static String plain(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    // ---------- the game's side

    // the kinds of a stack in the game
    public static Set<Kind> kindsOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return EnumSet.noneOf(Kind.class);
        return kinds(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), enchantments(stack), potion(stack));
    }

    // the stack may come into the bag with the switches as they are now: always true with none off
    public static boolean keeps(ItemStack stack) {
        Set<Kind> o = off;
        if (o.isEmpty() || stack == null || stack.isEmpty()) return true;
        return keeps(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), enchantments(stack), potion(stack), o);
    }

    // one predicate for every pickup, so a task made again each tick is the same task (PickupFromContainerTask.isEqual)
    public static final Predicate<ItemStack> KEEPS = Costly::keeps;

    // a stack the switches leave at the base now (the reverse of keeps)
    public static boolean leaves(ItemStack stack) {
        return stack != null && !stack.isEmpty() && !keeps(stack);
    }

    private static Set<String> enchantments(ItemStack stack) {
        Set<String> out = new java.util.HashSet<>();
        for (var h : stack.getEnchantments().keySet()) h.unwrapKey().ifPresent(k -> out.add(k.identifier().getPath()));
        return out;
    }

    private static String potion(ItemStack stack) {
        String kind = PotionHelper.kindKey(stack);
        if (kind == null) return null;
        int open = kind.indexOf('{');
        return open < 0 ? null : kind.substring(open + 1, kind.length() - 1);
    }
}
