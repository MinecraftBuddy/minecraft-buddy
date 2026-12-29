package adris.altoclef.util.helpers;

import java.util.Map;

/**
 * What a stonecutter makes with far less than the crafting table does: the copper blocks' cut kinds. At the table four waxed cut
 * copper stairs take eight copper blocks (72 ingots) and four honeycombs, for cut copper is made four at a time from four blocks;
 * a stonecutter makes them from one waxed block (9 ingots and one honeycomb). The stonecutter itself is one iron ingot and three
 * stone. Numbers per block are the game's own recipes (StonecutTest reads them from its data).
 */
public final class Stonecut {

    /** One cut: {@code per} of the item from one {@code input}. */
    public record Cut(String input, int per) {
        /** Blocks to cut for what is still short. */
        public int blocks(int wanted, int held) {
            return CraftMath.craftsStillOwed(wanted, held, per);
        }
    }

    private static final Map<String, Integer> PER_BLOCK = Map.of("cut_copper", 4, "cut_copper_stairs", 4, "cut_copper_slab", 8,
            "chiseled_copper", 4, "copper_grate", 4);
    private static final String WAXED = "waxed_";

    private Stonecut() {
    }

    /** The cut for a catalogue name, null when the stonecutter is no better way to it. */
    public static Cut of(String name) {
        boolean waxed = name.startsWith(WAXED);
        Integer per = PER_BLOCK.get(waxed ? name.substring(WAXED.length()) : name);
        return per == null ? null : new Cut(waxed ? WAXED + "copper_block" : "copper_block", per);
    }

    public static boolean on() {
        return Tuning.get("copper_stonecut", 0) > 0;
    }
}
