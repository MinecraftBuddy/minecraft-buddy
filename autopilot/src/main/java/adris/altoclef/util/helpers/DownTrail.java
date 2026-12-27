package adris.altoclef.util.helpers;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

// (the buddy's fork, Tuning pickless_way_out, a fix of 14 Nov 2026, on) the way the buddy came down from the sky: the cells the
// feet stood in since they were last in the open (LogReach.ROOF or less under the sky's height), one each STEP blocks, a loop
// cut out where the trail comes back within STEP of an older cell. with no pickaxe above wood the way back up is that trail
// backwards, cells the buddy stood in, most of them open still: on a test heel run with no pickaxe at all at y 10 to 26 in a
// dripstone cave baritone priced the rock at 153 a block, every climb by hand got "no way up in three game minutes" and every
// log was banned. a jump of more than JUMP blocks in a tick (a death, a teleport) or another dimension ends the trail; a trail
// past KEEP cells loses its oldest and with them its open start. pure, the caller passes the feet each tick
public final class DownTrail {
    public static final int STEP = 3;
    public static final int KEEP = 4096;
    public static final double JUMP = 24;

    // the one the game feeds (AltoClef's tick) and the way out reads
    public static final DownTrail GLOBAL = new DownTrail();

    private final ArrayDeque<int[]> cells = new ArrayDeque<>();
    private String dim;
    // the oldest cell is not the open one any more (the trail ran past KEEP)
    private boolean cut;

    public static boolean on() {
        return Tuning.get("pickless_way_out", 0) > 0;
    }

    // (Tuning trail_shaft, a fix of 27 Dec 2026, on) the foot of a shaft or a ravine has the sky over it and is no open ground: the
    // buddy had dug straight down from 64 to 4, the trail began anew at the shaft's foot, and the way back up ended there, from
    // where the walk home went back under the sea (realfort-ijszee3 run 8, 18 minutes home). in a hole when the ground HOLE_OFF to
    // HOLE_SIDES of the eight sides stands more than HOLE_DEEP over the feet; the trail then goes on
    public static final int HOLE_OFF = 6;
    public static final int HOLE_SIDES = 6;
    public static final int HOLE_DEEP = 6;

    public static boolean shaftOn() {
        return Tuning.get("trail_shaft", 0) > 0;
    }

    // around: the sky's height over the columns about the feet
    public static boolean inHole(int feet, int[] around) {
        int over = 0;
        for (int h : around) if (h - feet > HOLE_DEEP) over++;
        return over >= HOLE_SIDES;
    }

    // one tick: the feet, and whether they are in the open
    public synchronized void note(String dimension, int x, int y, int z, boolean open) {
        if (dimension == null || !dimension.equals(dim)) {
            clear();
            dim = dimension;
        }
        int[] last = cells.peekLast();
        if (last != null && dist(last, x, y, z) > JUMP) {
            clear();
            last = null;
        }
        if (open) {
            cells.clear();
            cut = false;
            cells.addLast(new int[]{x, y, z});
            return;
        }
        // no open cell to start from (the buddy came into the world under a roof, or a jump ended the trail): no trail
        if (last == null || dist(last, x, y, z) < STEP) return;
        // back within STEP of an older cell: the loop since then is cut out
        int i = 0;
        for (int[] c : cells) {
            if (dist(c, x, y, z) < STEP) {
                while (cells.size() > i + 1) cells.removeLast();
                return;
            }
            i++;
        }
        cells.addLast(new int[]{x, y, z});
        if (cells.size() > KEEP) {
            cells.removeFirst();
            cut = true;
        }
    }

    // the way back up: the cells from the newest to the oldest, the open one last (unless cut); empty with no trail
    public synchronized List<int[]> wayBack() {
        List<int[]> out = new ArrayList<>(cells.size());
        Iterator<int[]> it = cells.descendingIterator();
        while (it.hasNext()) {
            int[] c = it.next();
            out.add(new int[]{c[0], c[1], c[2]});
        }
        return out;
    }

    // the trail still starts in the open
    public synchronized boolean fromOpen() {
        return !cut && !cells.isEmpty();
    }

    public synchronized int size() {
        return cells.size();
    }

    public synchronized void clear() {
        cells.clear();
        cut = false;
    }

    private static double dist(int[] c, int x, int y, int z) {
        double dx = c[0] - x, dy = c[1] - y, dz = c[2] - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // the way back up for a climb with no pickaxe above wood (the log climb, pickless_way_out; the food climb, food_climb_trail),
    // or null: the key off, a pickaxe above wood in the bag, or no trail of two cells or more that starts in the open
    public static List<int[]> wayOut(boolean on, boolean pickAboveWood, DownTrail trail) {
        if (!on || pickAboveWood || !trail.fromOpen()) {
            return null;
        }
        List<int[]> way = trail.wayBack();
        return way.size() >= 2 ? way : null;
    }

    // wayOut for the buddy now, from GLOBAL
    public static List<int[]> wayOut(adris.altoclef.AltoClef mod) {
        return on() ? wayOut(true, pickAboveWood(mod), GLOBAL) : null;
    }

    // (Tuning home_trail_back) the way back up for a walk home that found no other, whatever the pickaxe; null with no such trail
    public static List<int[]> wayHome() {
        return on() && Tuning.get("home_trail_back", 0) > 0 ? wayOut(true, false, GLOBAL) : null;
    }

    // a pickaxe above wood (not wooden or golden) in the bag
    public static boolean pickAboveWood(adris.altoclef.AltoClef mod) {
        var inv = mod.getPlayer().getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            net.minecraft.world.item.ItemStack st = inv.getItem(i);
            if (st.isEmpty() || st.is(net.minecraft.world.item.Items.WOODEN_PICKAXE) || st.is(net.minecraft.world.item.Items.GOLDEN_PICKAXE)) continue;
            if ("pickaxe".equals(ItemHelper.toolKind(st.getItem()))) return true;
        }
        return false;
    }

    // AltoClef's tick: the player's feet, in the open when no more than LogReach.ROOF under the sky's height over the column
    public static void tick(adris.altoclef.AltoClef mod) {
        var player = mod.getPlayer();
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (player == null || level == null || !on()) return;
        net.minecraft.core.BlockPos feet = player.blockPosition();
        int sky = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        boolean open = sky - feet.getY() <= LogReach.ROOF;
        if (open && shaftOn()) {
            int[] around = new int[8];
            int n = 0;
            for (int dx = -HOLE_OFF; dx <= HOLE_OFF; dx += HOLE_OFF) {
                for (int dz = -HOLE_OFF; dz <= HOLE_OFF; dz += HOLE_OFF) {
                    if (dx == 0 && dz == 0) continue;
                    around[n++] = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX() + dx, feet.getZ() + dz);
                }
            }
            open = !inHole(feet.getY(), around);
        }
        GLOBAL.note(level.dimension().identifier().toString(), feet.getX(), feet.getY(), feet.getZ(), open);
    }
}
