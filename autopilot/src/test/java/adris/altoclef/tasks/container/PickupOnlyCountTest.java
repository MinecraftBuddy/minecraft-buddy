package adris.altoclef.tasks.container;

import adris.altoclef.util.helpers.Costly;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

// (the costly things) a take with a filter counts only the stacks of its own item: with diamond armour switched off the take
// of an iron chestplate counted the bag's cobblestone and food, was done before it began, and the pass took nothing
public class PickupOnlyCountTest {

    // a stack as "item count"; "" for an empty slot
    private static int count(List<String> bag, String item, Predicate<String> only) {
        return PickupFromContainerTask.counted(bag, s -> s.split(" ")[0].equals(item), only, String::isEmpty,
            s -> Integer.parseInt(s.split(" ")[1]));
    }

    // the costly filter, as Costly.KEEPS says it for a stack with no enchantment or potion
    private static Predicate<String> keeps(Set<Costly.Kind> off) {
        return s -> Costly.keeps(s.split(" ")[0], List.of(), null, off);
    }

    private static final List<String> BAG = List.of("cobblestone 64", "bread 32", "", "iron_pickaxe 1", "iron_helmet 1",
        "diamond_chestplate 1", "");

    @Test
    public void otherItemsDoNotCountForTheTake() {
        Predicate<String> diamondOff = keeps(Set.of(Costly.Kind.DIAMOND_ARMOUR));
        // no iron chestplate in the bag: the take of one has not begun (it counted 99 before)
        assertEquals(0, count(BAG, "iron_chestplate", diamondOff));
        // the diamond one the switch leaves at home does not count either
        assertEquals(0, count(BAG, "diamond_chestplate", diamondOff));
        assertEquals(64, count(BAG, "cobblestone", diamondOff));
    }

    @Test
    public void theTakenPieceCounts() {
        List<String> after = new java.util.ArrayList<>(BAG);
        after.set(2, "iron_chestplate 1");
        assertEquals(1, count(after, "iron_chestplate", keeps(Set.of(Costly.Kind.ELYTRA))));
    }

    @Test
    public void withNothingOffEveryStackOfTheItemCounts() {
        assertEquals(1, count(BAG, "diamond_chestplate", keeps(Set.of())));
        assertEquals(32, count(BAG, "bread", s -> true));
    }
}
