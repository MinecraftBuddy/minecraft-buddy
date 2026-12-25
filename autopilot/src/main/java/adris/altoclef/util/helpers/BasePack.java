package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

// the stocking pass of an order from a stocked base (steering 212, PackFromBaseTask): which line of the loadout is taken
// next, and of which item. pure, so the choice is tested without a game. a line is met by anything of its list in the bag
// or worn, so one diamond sword meets every sword line after it; of a line not met, the best tier the base's chests hold
// is taken, never the list's order (the kit's helmet and boots lists end on golden pieces, after netherite). the bag and
// the chests are counted again before each take
public final class BasePack {
    // (pack_dress_first) a monster this near makes the armour go on before the next chest, for this many ticks of the pass at most:
    // four pieces take under two seconds, and a second and a half passes after the last click on a chest
    public static final double DRESS_NEAR = 12;
    public static final int DRESS_TICKS = 80;

    public static boolean dressFirst(boolean monsterNear, int bareSlots, int ticks) {
        return monsterNear && bareSlots > 0 && ticks < DRESS_TICKS;
    }

    private BasePack() {}

    // one line of the loadout: any of these items, this many in all (carried or worn). counts: items that meet the line as
    // well but are never taken for it (the brew's second blaze powder is met by a magma cream in the bag: no cream to craft).
    // whole: never a stock, taken whatever room the bag has left (a cast's lava buckets: emptied at home before the order
    // sets out, and a cast short of them fetches its lava in the world)
    public record Line(String name, List<String> any, int count, List<String> counts, boolean whole) {
        public Line(String name, List<String> any, int count) {
            this(name, any, count, List.of(), false);
        }

        public Line(String name, List<String> any, int count, List<String> counts) {
            this(name, any, count, counts, false);
        }

        public static Line whole(String name, List<String> any, int count) {
            return new Line(name, any, count, List.of(), true);
        }

        // a stock (food, blocks, torches, arrows): it waits while the bag is nearly full, and takes no upgrade
        public boolean stock() {
            return !whole && count >= STOCK;
        }
    }

    // one take: of this line, this item, this many more in the bag
    public record Take(String line, String id, int count) {}

    // a line of this count or more is a stock (food, blocks, torches, arrows): those wait while the bag is nearly full
    public static final int STOCK = 8;
    // free bag slots under which no stock is taken: the order's junk throw starts at three free (Obtain), and a full bag
    // would throw the loadout's own stocks out again
    public static final int STOCK_FREE = 6;

    // (base_pack, on) the pass runs only for an order that carries its base; this turns it off for a block
    public static boolean on() {
        return Tuning.get("base_pack", 0) > 0;
    }

    // netherite over diamond over iron over golden and copper over stone over wooden; 0 for an item of no tier
    public static int tier(String id) {
        String i = plain(id);
        if (i.startsWith("netherite_")) return 6;
        if (i.startsWith("diamond_")) return 5;
        if (i.startsWith("iron_")) return 4;
        if (i.startsWith("golden_") || i.startsWith("copper_") || i.startsWith("chainmail_")) return 3;
        if (i.startsWith("stone_")) return 2;
        if (i.startsWith("wooden_") || i.startsWith("leather_")) return 1;
        return 0;
    }

    // the line's items, best tier first; within a tier (food, wood, blocks) the list's own order
    public static List<String> ranked(List<String> any) {
        List<String> out = new ArrayList<>(any);
        out.sort(Comparator.comparingInt((String id) -> -tier(id)));
        return out;
    }

    // how much of the line the bag and the worn pieces hold, what only counts for it included
    public static int have(Line l, ToIntFunction<String> bag) {
        int n = 0;
        for (String id : l.any()) n += bag.applyAsInt(plain(id));
        for (String id : l.counts()) n += bag.applyAsInt(plain(id));
        return n;
    }

    // (base_pack_as_it_goes, on) the pass takes from each container as soon as it has looked into it, and passes over one that
    // does not open: the pass that read every chest first and took only after read 12 of a house's 114 in its 8 minutes and
    // took nothing
    public static boolean asItGoes() {
        return Tuning.get("base_pack_as_it_goes", 0) > 0;
    }

    // a container whose walk ran this many ticks without it opening is passed over for the rest of the pass
    public static final long PASS_OVER_TICKS = 15 * 20;

    // the container is passed over: the walk to it gave up, or it has not opened in PASS_OVER_TICKS ticks of the walk
    public static boolean passOver(long ranTicks, boolean opened, boolean walkGaveUp) {
        return walkGaveUp || !opened && ranTicks >= PASS_OVER_TICKS;
    }

    // (Tuning pack_pass_again, a fault fix of 20 Dec 2026, on) the clock of that walk counts the ticks that bring the buddy no
    // closer, and starts again after a break, and what was passed over is asked once more at the pass's end. it counted every
    // tick with the container shut: two flights from zombies and the way back ran it out 20 blocks from the chest with the
    // armour and the shields, the pass ended with a helmet 4 blocks from it, and a creeper killed the buddy 85 s later
    // (cascade, realfort-brug2.B run 5); and four chests went while a way through the base was shut for 10 s
    // (realfort-doorren3.A run 42)
    public static final String AGAIN = "pack_pass_again";
    // containers asked once more, nearest first
    public static final int AGAIN_MAX = 4;

    public static boolean passAgain() {
        return Tuning.get(AGAIN, 0) > 0;
    }

    /** The clock of one walk to a container: the ticks it came no closer. */
    public static final class WalkClock {
        // a gap in the ticks longer than this: something else (a flight, a fight) had the feet
        static final long BREAK = 10;
        static final double CLOSER = 0.5;
        private long _ran, _last = Long.MIN_VALUE;
        private double _best = Double.MAX_VALUE;

        // a tick of the walk with the container shut, this far from it. again off: every tick counts, as before
        public void tick(long now, double distance, boolean again) {
            if (again) {
                if (_last != Long.MIN_VALUE && now - _last > BREAK) {
                    _ran = 0;
                    _best = Double.MAX_VALUE;
                }
                _last = now;
                if (distance < _best - CLOSER) {
                    _best = distance;
                    _ran = 0;
                    return;
                }
            }
            _ran++;
        }

        public long ran() {
            return _ran;
        }
    }

    // is a container passed over worth another walk: with a line short, one never opened, or one that holds some of it
    public static boolean worthAgain(boolean shortOfSomething, boolean read, boolean holdsSome) {
        return shortOfSomething && (!read || holdsSome);
    }

    // the next take, or null when every line is met or has nothing left to take from. bag: carried and worn, by id; cached:
    // what the base's chests hold, by id; tried: the pairs (key) whose take brought nothing, passed over from then on (the
    // caller marks them; a take that brought some is asked again while the chests hold more, so a stock split over two
    // chests is taken from both); freeSlots: the bag's empty slots now
    public static Take next(List<Line> lines, ToIntFunction<String> bag, ToIntFunction<String> cached, Set<String> tried, int freeSlots) {
        return next(lines, bag, cached, tried, freeSlots, false);
    }

    // upgrade: a line met already by a piece (fewer than STOCK) takes a piece of a better tier than the best the bag holds of
    // it, when cached has one: the pass that takes as it goes meets a line with what the first chest holds, and a better piece
    // in a later chest is taken then (the worse one may stay in the bag)
    public static Take next(List<Line> lines, ToIntFunction<String> bag, ToIntFunction<String> cached, Set<String> tried, int freeSlots,
                            boolean upgrade) {
        for (Line l : lines) {
            int have = have(l, bag);
            if (have >= l.count()) {
                if (!upgrade || l.stock() || l.whole()) continue;
                int held = bestHeld(l, bag);
                for (String id : ranked(l.any())) {
                    String i = plain(id);
                    if (tier(i) <= held) break;
                    if (tried.contains(key(l.name(), i))) continue;
                    int c = cached.applyAsInt(i);
                    if (c <= 0) continue;
                    return new Take(l.name(), i, Math.min(l.count(), c));
                }
                continue;
            }
            if (l.stock() && freeSlots <= STOCK_FREE) continue;
            for (String id : ranked(l.any())) {
                String i = plain(id);
                if (tried.contains(key(l.name(), i))) continue;
                int c = cached.applyAsInt(i);
                if (c <= 0) continue;
                return new Take(l.name(), i, Math.min(l.count() - have, c));
            }
        }
        return null;
    }

    // the best tier of the line's items the bag holds, 0 for none
    static int bestHeld(Line l, ToIntFunction<String> bag) {
        int best = 0;
        for (String id : l.any()) if (bag.applyAsInt(plain(id)) > 0) best = Math.max(best, tier(id));
        return best;
    }

    // the pair a take is of, for the tried set
    public static String key(String line, String id) {
        return line + "|" + plain(id);
    }

    // (pack_order_makings, on) what the order's own recipe tree takes from the base is packed with the loadout
    public static boolean orderMakings() {
        return Tuning.get("pack_order_makings", 0) > 0;
    }

    // the name of an order's line, "for the order: iron_ingot"
    public static final String FOR_ORDER = "for the order: ";

    // the order's takes from the base (item to count, as the buddy's planner plays the order out with the bag and the base
    // as they are; the planner uses the bag first, so a take is what the bag lacks) as lines: one an item, met once the bag
    // holds what it holds now and the take on top, so a take brings what the recipe takes and no more. whole: the order's
    // makings are no stock (a nearly full bag still takes them) and no better tier stands in. an item twice in takes is one
    // line of the sum; nothing taken, no line. in the takes' order
    public static List<Line> forOrder(java.util.Map<String, Integer> takes, ToIntFunction<String> bag) {
        java.util.Map<String, Integer> sum = new java.util.LinkedHashMap<>();
        if (takes != null) takes.forEach((id, n) -> {
            if (id != null && n != null && n > 0) sum.merge(plain(id), n, Integer::sum);
        });
        List<Line> out = new ArrayList<>();
        sum.forEach((id, n) -> out.add(Line.whole(FOR_ORDER + id, List.of(id), bag.applyAsInt(id) + n)));
        return out;
    }

    // the lines the bag does not meet: what the base did not have, for the pass's event
    public static List<String> missing(List<Line> lines, ToIntFunction<String> bag) {
        List<String> out = new ArrayList<>();
        for (Line l : lines) if (have(l, bag) < l.count()) out.add(l.name());
        return out;
    }

    // an item id without its namespace, as the bag counts it
    public static String plain(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    // a potion of a kind: the item id and the potion in braces, "potion{fire_resistance}", "splash_potion{long_fire_resistance}"
    // (PotionHelper.kindKey writes a stack so). the item alone says "potion" for a water bottle and a fire resistance potion
    // alike: the fire resistance line, any "potion", took the base's three water bottles (a fix of 29 Nov 2026)
    public static boolean kind(String id) {
        return id.indexOf('{') > 0 && id.endsWith("}");
    }

    // the item of an id, its potion's braces left off
    public static String kindItem(String id) {
        String i = plain(id);
        return kind(i) ? i.substring(0, i.indexOf('{')) : i;
    }
}
