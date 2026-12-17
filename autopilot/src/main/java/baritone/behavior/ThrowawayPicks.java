/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.behavior;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

// the pure decisions behind InventoryBehavior's throwaway handling, split out so they can be tested without a world
// (and without minecraft's registries, which is why nothing in here knows what an Item is)
final class ThrowawayPicks {

    private ThrowawayPicks() {
    }

    enum Failure {
        PAUSED("interactions are paused"),
        AVOIDED("something told us not to place there"),
        NONE_IN_INVENTORY("no throwaway blocks in the inventory at all"),
        ALL_PROTECTED("every throwaway we have is protected by altoclef, nothing held above what it's saving"),
        NOT_ON_HOTBAR("throwaway is in the main inventory but not on the hotbar (allowInventory is off)"),
        NO_MATCH("have throwaways but none of them can be placed there");

        final String why;

        Failure(String why) {
            this.why = why;
        }
    }

    // throwaway() selects the hotbar slot before the item is in it when the swap into it was throttled (or waits for us to
    // stand still), and whatever sits there meanwhile is not what we picked. the wait is only believed for a couple of ticks:
    // the movement that picked asks again every tick, so a stamp nobody refreshed is a movement that moved on
    static <T> boolean handWaiting(T awaited, T inSlot, int awaitedSlot, int selectedSlot, long stampedAt, long now) {
        return awaited != null && selectedSlot == awaitedSlot && !awaited.equals(inSlot) && now - stampedAt <= 2;
    }

    // what a movement may burn of a protected stack: whatever is held above the reserve. a recipe waiting on 6 cobble
    // doesn't care about the 7th, but it very much cares about the 6th (building a staircase out of the recipe is how the
    // bot spent a whole minute mining the same cobble over and over). long math because "all of it" is MAX_VALUE
    static int spare(int held, int reserve) {
        return (int) Math.max(0L, (long) held - reserve);
    }

    // the same call for one stack picked by some other rule than the acceptable list (the builder asking for the exact block):
    // nobody is saving an unprotected item, and a protected one is only fair game for a movement with something above its reserve
    static boolean mayBurn(boolean isProtected, boolean allowProtected, int spare) {
        return !isProtected || (allowProtected && spare > 0);
    }

    // (Tuning nether_logs_last) the list to place from when not one of it is held: the logs in the bag behind it, the ones with
    // something above their reserve. as long as one block of the list is held it stays as it is
    static <T> List<T> logsLast(List<T> usable, Predicate<? super T> held, Collection<T> logs, ToIntFunction<? super T> spare) {
        if (usable.stream().anyMatch(held)) return usable;
        List<T> out = new ArrayList<>(usable);
        for (T log : logs) if (spare.applyAsInt(log) > 0 && !out.contains(log)) out.add(log);
        return out;
    }

    // unprotected first, so a path burns dirt it was going to throw out anyway before it touches the cobble a recipe is
    // waiting on. protected ones only show up at all when the caller is a movement that needs the block right now, and
    // then only if there's something above their reserve (spare says how much): a failed path costs more than a cobble
    // that can be mined again, but a recipe short of its last cobble costs more than a path that can dig instead.
    // anything that is no block never shows up (placeable): a click with it in hand places nothing, and counted as a
    // throwaway it had the planner plan bridges and the sneak bridge hang over the drop until its stall bail
    static <T> List<T> order(Collection<T> acceptable, Predicate<? super T> placeable, Predicate<? super T> isProtected, ToIntFunction<? super T> spare, boolean allowProtected) {
        List<T> out = new ArrayList<>();
        List<T> held = new ArrayList<>();
        for (T item : acceptable) {
            if (!placeable.test(item)) {
                continue;
            }
            (isProtected.test(item) ? held : out).add(item);
        }
        if (allowProtected) {
            for (T item : held) {
                if (spare.applyAsInt(item) > 0) {
                    out.add(item);
                }
            }
        }
        return out;
    }

    // (Tuning nether_bridge_stone, a fix of 10 Dec 2026, on) a ghast's ball (blast power 1) breaks netherrack (blast resistance
    // 0.4) but never cobblestone, blackstone or cobbled deepslate (6): a ray of the blast starts at 0.7 to 1.3 and each block on
    // it costs (resistance + 0.3) x 0.3, 0.21 for netherrack and 1.89 for those stones (ServerExplosion). a ball on the shield
    // blew a one-wide netherrack bridge over the lava sea from under the buddy's feet, and the fall of 37 blocks killed it. so
    // in the nether, with lava or a drop of DEEP_DROP or more under the cell to place, the stones order already allows go ahead
    // of every block a ball can break (blastProof false: netherrack, dirt, soul sand), while the bag holds more than floor of
    // them all together (STONE_FLOOR: a brewing stand's 3 and a stone pickaxe's 3, any of the three stones for either). a block
    // a ball cannot break either (nether bricks, basalt) stays ahead of the stones: bridging with cobblestone where nether
    // bricks hold just as well spent the stone the bag keeps for the stand and the pickaxe. so the order splits in two, the
    // stones and every other blast-proof block first, each half in the order's own sequence. each stone's own reserve stays
    // what order made of it. elsewhere, or with no stone in the order: order as it is
    static final int STONE_FLOOR = 6;
    static final int DEEP_DROP = 10;
    // the strongest ray of a ghast's ball: power 1 times the most a ray starts with (0.7 + 0.6 x random)
    static final float GHAST_RAY_MAX = 1.3f;

    // a block a ghast's ball cannot break: the first block on a ray costs it (resistance + 0.3) x 0.3, and the block only goes
    // if the ray has some left after that (ServerExplosion). so a resistance of about 4.03 or more holds (basalt 4.2 does)
    static boolean blastProof(float resistance) {
        return (resistance + 0.3f) * 0.3f >= GHAST_RAY_MAX;
    }

    static <T> List<T> stoneFirst(List<T> order, boolean nether, boolean deepUnder, Collection<? extends T> stones, Predicate<? super T> blastProof, ToIntFunction<? super T> held, int floor) {
        if (!nether || !deepUnder) {
            return order;
        }
        long total = 0;
        for (T stone : stones) {
            total += held.applyAsInt(stone);
        }
        if (total <= floor) {
            return order;
        }
        boolean anyStone = false;
        List<T> out = new ArrayList<>();
        List<T> rest = new ArrayList<>();
        for (T item : order) {
            boolean stone = stones.contains(item);
            anyStone |= stone;
            (stone || blastProof.test(item) ? out : rest).add(item);
        }
        if (!anyStone) {
            return order;
        }
        out.addAll(rest);
        return out.equals(order) ? order : out;
    }

    // slots 1..7 are the temp slots (0 is the pickaxe, 8 the conventional throwaway). a temp swap sends whatever was in
    // the slot to the main inventory, so it can never be the slot in hand, the one holding the block we're about to place,
    // or the one a queued swap is already aimed at. empty slots first because they cost nothing
    static OptionalInt tempHotbarSlot(boolean[] hotbarEmpty, IntPredicate disallowed, int selected, int throwawaySlot, int pendingTarget, IntUnaryOperator pick) {
        List<Integer> empty = new ArrayList<>();
        List<Integer> any = new ArrayList<>();
        for (int i = 1; i < 8; i++) {
            if (i == selected || i == throwawaySlot || i == pendingTarget || disallowed.test(i)) {
                continue;
            }
            any.add(i);
            if (hotbarEmpty[i]) {
                empty.add(i);
            }
        }
        List<Integer> candidates = empty.isEmpty() ? any : empty;
        if (candidates.isEmpty()) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(candidates.get(pick.applyAsInt(candidates.size())));
    }

    static Failure classify(boolean paused, boolean avoided, boolean haveAny, boolean haveUsable, boolean usableOnHotbar) {
        if (paused) {
            return Failure.PAUSED;
        }
        if (avoided) {
            return Failure.AVOIDED;
        }
        if (!haveAny) {
            return Failure.NONE_IN_INVENTORY;
        }
        if (!haveUsable) {
            return Failure.ALL_PROTECTED;
        }
        if (!usableOnHotbar) {
            return Failure.NOT_ON_HOTBAR;
        }
        return Failure.NO_MATCH;
    }
}
