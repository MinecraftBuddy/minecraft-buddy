package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

// (Tuning no_safe_way, a fix of 8 Dec 2026, on; read by the buddy, Alto.noSafeWay) an order whose only way is one the buddy
// keeps off ends at once, given up alive with the reason, where it stalled until the rig stopped it at 40 game minutes. In a
// sweep of random orders from a stocked base:
// - tall grass and large fern: 26.3's loot gives shears two short grass or two ferns, no shears a chance of wheat seeds; the
//   plant's own item never drops, only village chests hold it. One order broke 2446 tall grass in 40 minutes.
// - netherite gear and the upgrade template: the template comes only from a bastion's chests, and the buddy keeps away from
//   bastions (FireResTradeRules.BASTION_KEEP_OFF); helmet, sword, shovel and hoe went 0 of 36, stalled in the nether.
// - potato and baked potato: potatoes grow in the wild in villages' fields, and a village is made with them just planted
//   (26.3's farm processors swap wheat for the crop at age 0), so none is ripe; baked potato went 0 of 9. Rabbit stew takes a baked potato and the poisonous one comes from the same
//   crop: 0 of 3 and 0 of 2, the half hour or more walked for a potato that is nowhere (22 Dec 2026).
// - beetroot and its soup: the same fields, just planted too, in few villages; 0 of 3 (22 Dec 2026). Beetroot seeds and
//   carrots keep their walk: orders for them did come home.
// The way is there when the bag holds the key item for every piece the order still needs, or a container the autopilot knows
// (the base's chests, looked into by the stocking pass) holds the key item or the order's item: the resource task fetches
// from those.
public final class NoSafeWay {
    public static final String SWITCH = "no_safe_way";

    private NoSafeWay() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 1) > 0;
    }

    // what an order's way hangs on (by item id, no namespace), and why it has none without it
    // also: another item that serves as the key does (a baked potato for the stew), or null
    private record Way(String key, String also, String why) {
        Way(String key, String why) {
            this(key, null, why);
        }
    }

    static final String PLANT = "the plant's own item never drops (shears give the small plant), only village chests have it";
    static final String TEMPLATE = "the netherite upgrade template comes only from a bastion";
    static final String POTATO = "a village's potatoes are only just planted, none of them ripe";
    static final String BEETROOT = "a village's beetroots are only just planted, none of them ripe";

    private static final Map<String, Way> WAYS = new HashMap<>();

    static {
        WAYS.put("tall_grass", new Way("tall_grass", PLANT));
        WAYS.put("large_fern", new Way("large_fern", PLANT));
        String template = "netherite_upgrade_smithing_template";
        WAYS.put(template, new Way(template, TEMPLATE));
        for (String piece : new String[]{"helmet", "chestplate", "leggings", "boots", "pickaxe", "axe", "shovel", "sword", "hoe"}) {
            WAYS.put("netherite_" + piece, new Way(template, TEMPLATE));
        }
        WAYS.put("potato", new Way("potato", POTATO));
        WAYS.put("baked_potato", new Way("potato", POTATO));
        WAYS.put("poisonous_potato", new Way("poisonous_potato", POTATO));
        WAYS.put("beetroot", new Way("beetroot", BEETROOT));
        WAYS.put("beetroot_soup", new Way("beetroot", BEETROOT));
        WAYS.put("rabbit_stew", new Way("potato", "baked_potato", POTATO));
    }

    // why an order for `count` of `item` has no safe way, or null. `bag` counts an item id in the bag; `stored` says a container
    // the autopilot knows holds some of an item id
    public static String why(String item, int count, ToIntFunction<String> bag, Predicate<String> stored) {
        if (item == null) return null;
        String id = item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
        Way way = WAYS.get(id);
        if (way == null) return null;
        int needed = count - bag.applyAsInt(id);
        if (needed <= 0) return null;
        // the key item as the order itself: every one still needed has to come by that way
        int keys = way.key().equals(id) ? 0 : bag.applyAsInt(way.key());
        if (way.also() != null) keys += bag.applyAsInt(way.also());
        if (keys >= needed) return null;
        if (way.also() != null && stored.test(way.also())) return null;
        if (stored.test(way.key()) || stored.test(id)) return null;
        return way.why();
    }
}
