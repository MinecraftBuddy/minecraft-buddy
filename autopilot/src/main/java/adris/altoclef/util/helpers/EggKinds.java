package adris.altoclef.util.helpers;

import java.util.Arrays;

/**
 * Which egg a chicken lays, by its variant (26.3's loot table gameplay/chicken_lay): temperate egg, warm brown_egg, cold
 * blue_egg. Ids without namespace; no game classes, so the rule is testable on its own.
 */
public final class EggKinds {

    private EggKinds() {
    }

    /** The egg a chicken of this variant lays, by the variant's id path; null for a variant the game may add later. */
    public static String eggOf(String variantPath) {
        return switch (variantPath == null ? "" : variantPath) {
            case "temperate" -> "egg";
            case "warm" -> "brown_egg";
            case "cold" -> "blue_egg";
            default -> null;
        };
    }

    /** Whether a chicken of this variant lays one of the eggs asked for (their ids, no namespace). */
    public static boolean lays(String variantPath, String[] askedIds) {
        String egg = eggOf(variantPath);
        return egg != null && Arrays.asList(askedIds).contains(egg);
    }
}
