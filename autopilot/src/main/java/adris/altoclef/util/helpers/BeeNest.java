package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

// (Tuning nest_known, a fault fix of 20 Dec 2026, on) the bee nest an order of honeycomb shears. Breaking one is forbidden
// (Settings.blocksToDisallowBreaking), and the tracker's scan drops whatever cannot be broken, so the order never had a nest:
// sixteen searches ended at chunks that held one, the first 150 blocks from the base, and the order walked its 30 minutes out
// with none (cascade, realfort-nooit run 79). The scan keeps nests now. Only the scan: plausibleToBreak still says no, so
// nothing takes that for leave to dig one out
public final class BeeNest {
    public static final String SWITCH = "nest_known";
    // honey at which shears give honeycomb
    public static final int RIPE = 5;

    // a nest takes five trips to fill, each with 2400 ticks of a bee inside (BeehiveBlockEntity), by day and out of the rain:
    // two or three bees need some minutes. one sheared this long ago may well be full again
    public static final long REFILL = 6000;
    // a nest sheared is gone back to from this far
    public static final double BACK_RANGE = 300;
    // the usual simulation distance, ten chunks: a nest farther off stands still
    public static final double REACH = 160;

    // how far a nest still fills on this server, which tells its simulation distance in chunks; REACH when it is not told
    public static double reach(int simulationChunks) {
        return simulationChunks > 0 ? Math.min(REACH, simulationChunks * 16.0) : REACH;
    }

    // (Tuning nest_wait, a fault fix of 21 Dec 2026, on) a nest waited at whose honey has not risen in this many ticks of day
    // or rain (waitCounts) is let go, for another nest or a search for one: two orders waited out their half hour at one nest that
    // never filled while a second nest stood unvisited 70 blocks off (cascade, realfort-nooit2 runs 79 and 123: honeycomb 16,
    // candle 4). A clear night does not count: the order sleeps through it
    public static final String WAIT_SWITCH = "nest_wait";
    public static final long STALE = 4800;
    // a nest let go is tried again after this long: after a night slept through its bees may well have found a flower
    public static final long STALE_FOR = 12000;

    // one let go at no honey stays let go for the whole order: with three empty nests in reach the first came back before the last
    // was let go, and the order went round them for 38 minutes and never searched (cascade, realfort-honing7-trap run 1)
    public static final long EMPTY_FOR = 96000;

    // (Tuning nest_flower, a fault fix of 28 Dec 2026, on) a nest at no honey, never sheared, with no flower within FLOWERS of it or
    // with its exit shut is passed over on sight. of 24 nests with bees and an open exit on two servers all 16 with a flower that near
    // were full, and one of the 8 without. a nest with some honey is waited at as before: its bees bring it from somewhere
    public static final String FLOWER_SWITCH = "nest_flower";
    public static final int FLOWERS = 22;

    // the nests last seen full: out of view such a nest counted as one nothing is known of, and the order waited at another while
    // it stood full 184 blocks off (cascade, realfort-herkans4 run 11)
    private static final java.util.Set<BlockPos> FULL = new java.util.HashSet<>();

    // the nests let go, with the game time it lasts until
    private static final Map<BlockPos, Long> LET_GO = new HashMap<>();

    // the nests sheared, with the game time: their bees know flowers. static: the order is begun anew after a break (a boat, a
    // night) and went to the nearest nest then, whose bees had never found a flower, while the first one filled up 137 blocks
    // off (cascade, realfort-honing-proef run 1)
    private static final Map<BlockPos, Long> SHEARED = new HashMap<>();

    // (Tuning nest_line) what a look from afar said of a nest at no honey: true when it fills (look), so each is scanned once an order
    private static final Map<BlockPos, Boolean> LOOKED = new HashMap<>();

    private BeeNest() {
    }

    public enum Look {UNKNOWN, FILLS, NEVER}

    // whether bees ever fill this nest (nest_flower): some honey or sheared before, or its exit open with a flower within FLOWERS.
    // unknown while part of the ground round it is out of view
    public static Look look(Level level, Predicate<ChunkPos> inView, BlockPos nest, BlockState state, boolean sheared) {
        int honey = state.getValue(BlockStateProperties.LEVEL_HONEY);
        if (Tuning.get(FLOWER_SWITCH, 0) <= 0 || !hopeless(honey, sheared, true, true)) return Look.FILLS;
        int r = FLOWERS;
        for (int cx = nest.getX() - r >> 4; cx <= nest.getX() + r >> 4; cx++)
            for (int cz = nest.getZ() - r >> 4; cz <= nest.getZ() + r >> 4; cz++)
                if (!inView.test(new ChunkPos(cx, cz))) return Look.UNKNOWN;
        if (exitShut(level, nest, state)) return Look.NEVER;
        for (BlockPos p : BlockPos.betweenClosed(nest.offset(-r, -r, -r), nest.offset(r, r, r)))
            if (level.getBlockState(p).is(BlockTags.BEE_ATTRACTIVE)) return Look.FILLS;
        return Look.NEVER;
    }

    public static boolean exitShut(Level level, BlockPos nest, BlockState state) {
        BlockPos exit = nest.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        return !level.getBlockState(exit).getCollisionShape(level, exit).isEmpty();
    }

    // (nest_line) whether the order's flight may land for this nest: not let go, and it fills. a look that knew is kept
    public static boolean worth(Level level, Predicate<ChunkPos> inView, BlockPos nest, BlockState state) {
        long now = level.getGameTime();
        if (letGone(nest, now) && !seenFull(nest)) return false;
        Boolean known = LOOKED.get(nest);
        if (known != null && (known || state.getValue(BlockStateProperties.LEVEL_HONEY) <= 0)) return known;
        Look l = look(level, inView, nest, state, since(nest, now) >= 0);
        if (l != Look.UNKNOWN) LOOKED.put(nest.immutable(), l == Look.FILLS);
        return l == Look.FILLS;
    }

    public static void sheared(BlockPos nest, long time) {
        // the clock went back: another world
        SHEARED.values().removeIf(t -> t > time);
        SHEARED.put(nest.immutable(), time);
    }

    // a nest thought full again and found not to be: its clock starts over, or two such nests keep sending the order to each other
    public static void notFull(BlockPos nest, long time) {
        if (since(nest, time) >= REFILL) SHEARED.put(nest.immutable(), time);
    }

    public static void forget(BlockPos nest) {
        SHEARED.remove(nest);
    }

    public static boolean waitOn() {
        return Tuning.get(WAIT_SWITCH, 0) > 0;
    }

    // whether a tick at the nest counts toward letting it go: by day, and in the rain, dark or not. bees stay in the nest while
    // it rains, so no honey comes however long the wait, while a full nest elsewhere is as good as ever (realfort-honing3-blok
    // run 1: a whole day of rain at honey 3, not counted, to the run's end). the night in clear weather does not count
    public static boolean waitCounts(boolean brightOutside, boolean raining) {
        return brightOutside || raining;
    }

    // a campfire calms the bees from up to this many blocks under the nest (CampfireBlock.isSmokeyPos)
    public static final int SMOKE = 5;

    // how far under the nest its campfire goes: on the ground straight below, within SMOKE, for the order put it two under the
    // nest always: with the ground four under it that was a cell in the air, and it tried for ten minutes (cascade,
    // realfort-honing5-blok run 2). open[i]: the cell i + 1 under the nest takes a block; solid[i]: that cell bears one.
    // no ground in reach, or something in between: two under the nest as before, against the trunk
    public static int fireBelow(boolean[] open, boolean[] solid) {
        for (int i = 0; i < SMOKE && open[i]; i++)
            if (solid[i + 1]) return i + 1;
        return 2;
    }

    // whether the nest waited at is let go: its honey has not risen in STALE ticks that count
    public static boolean letGo(long goodTicksSinceRise) {
        return goodTicksSinceRise >= STALE;
    }

    // whether a nest let go stays so for the order: at no honey, and never sheared, or a whole wait of clear daylight went by since
    // the shears (nest_shorn_empty, a fault fix of 29 Dec 2026, on): its bees are gone. A shorn nest without bees was gone back to
    // twice, from 700 and 900 blocks off, and took the order's second day (realfort-herkans5 run 20)
    public static boolean empty(int honey, boolean shearedBefore, long clearTicksSinceRise) {
        return honey <= 0 && (!shearedBefore || clearTicksSinceRise >= STALE && Tuning.get("nest_shorn_empty", 0) > 0);
    }

    // for how long: an empty one for the order, another until it may have filled
    public static void letGo(BlockPos nest, long time, boolean empty) {
        // the clock went back: another world
        LET_GO.values().removeIf(t -> t - time > EMPTY_FOR);
        LET_GO.put(nest.immutable(), time + (empty ? EMPTY_FOR : STALE_FOR));
    }

    // whether no honey is to be waited for here (nest_flower)
    public static boolean hopeless(int honey, boolean shearedBefore, boolean exitShut, boolean flowerNear) {
        return honey <= 0 && !shearedBefore && (exitShut || !flowerNear);
    }

    // what a look at a nest in view says of it
    public static void seen(BlockPos nest, boolean full) {
        if (full) FULL.add(nest.immutable());
        else FULL.remove(nest);
    }

    public static boolean seenFull(BlockPos nest) {
        return FULL.contains(nest);
    }

    public static List<BlockPos> fullNests() {
        return List.copyOf(FULL);
    }

    // a nest let go not long ago, passed over when the order picks one
    public static boolean letGone(BlockPos nest, long time) {
        Long t = LET_GO.get(nest);
        return t != null && time < t && t - time <= EMPTY_FOR;
    }

    // a fresh run (RunMemory)
    public static void forgetAll() {
        SHEARED.clear();
        LET_GO.clear();
        FULL.clear();
        LOOKED.clear();
    }

    public static List<BlockPos> shearedNests() {
        return List.copyOf(SHEARED.keySet());
    }

    // ticks since it was sheared, -1 for never
    public static long since(BlockPos nest, long time) {
        Long t = SHEARED.get(nest);
        return t == null || t > time ? -1 : time - t;
    }

    // how soon a nest gives honeycomb, less is sooner. honey: -1 out of view. 0 full in view, 1 sheared long enough ago to be
    // full again, 2 known to fill (some honey, or sheared before), 3 nothing known: its bees may have no flower at all
    public static int rank(int honey, long since) {
        if (honey >= RIPE) return 0;
        if (honey < 0 && since >= REFILL) return 1;
        if (honey > 0 || since >= 0) return 2;
        return 3;
    }

    public record Nest(BlockPos pos, double distance, int rank) {
    }

    // the nest to go to: the soonest, of those the nearest. null without any
    public static Nest best(List<Nest> nests) {
        Nest best = null;
        for (Nest n : nests)
            if (best == null || n.rank() < best.rank() || n.rank() == best.rank() && n.distance() < best.distance()) best = n;
        return best;
    }

    // leave the nest waited at for this one: for one seen full; for one that may well be full from a nest nothing is known of,
    // or when it stands within reach. Out of the server's reach a nest gets no honey while its clock runs on: two nests sheared
    // before, 290 blocks apart, sent the order to and fro for its last 19 minutes (cascade, realfort-honing4-blok run 1)
    public static boolean rather(Nest other, int rankHere) {
        return rather(other, rankHere, REACH);
    }

    public static boolean rather(Nest other, int rankHere, double reach) {
        return other != null && other.rank() < rankHere && (other.rank() == 0 || other.rank() == 1 && (rankHere == 3 || other.distance() <= reach));
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // does the scan keep this block though it may not be broken. alto: altoclef runs, its tracker asks; #mine keeps the old rule
    public static boolean kept(BlockState state, boolean alto) {
        return alto && on() && state.is(Blocks.BEE_NEST);
    }

    public enum Step {FORGET, GET_FIRE, GET_SHEARS, GO, PLACE_FIRE, WAIT, SHEAR}

    // what the order does next about the nest it picked. loaded: its chunk is in view, and only then do stands (a nest is
    // still there), fire (a campfire under it) and honey say anything: fetching shears can lead out of view, where every
    // block reads as air. near: close enough for its chunk to go on ticking
    public static Step step(boolean loaded, boolean stands, boolean fireWanted, boolean fire, boolean hasFire, boolean hasShears,
                            int honey, boolean near) {
        if (loaded && !stands) return Step.FORGET;
        if (fireWanted && !fire && !hasFire) return Step.GET_FIRE;
        // the shears before the campfire is put down: fetched after it, the buddy walked home for their iron and back, four
        // minutes (cascade, realfort-herkans4 run 6)
        if (!hasShears) return Step.GET_SHEARS;
        if (fireWanted && !fire) return loaded ? Step.PLACE_FIRE : Step.GO;
        if (!loaded) return Step.GO;
        if (honey >= RIPE) return Step.SHEAR;
        return near ? Step.WAIT : Step.GO;
    }
}
