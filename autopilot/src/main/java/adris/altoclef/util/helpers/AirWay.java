package adris.altoclef.util.helpers;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.phys.AABB;

// (Tuning drown_air_way, a fault fix of 1 Jan 2027, on) the way through the water to the nearest cell with the head in air, cell
// by cell. the pick of the walk to air looks at each cell's own column only (drown_open_column): a ledge with air in the room
// beside it, its floor a block over the feet, was left out, so nothing was done for six seconds, then the stone overhead was dug
// for nine, and the buddy drowned eight blocks' swim from air. twice in one cave (realfort-dag06mobs-proef r6, realfort-ghast16-mobs-proef r6)
public final class AirWay {

    public static final String SWITCH = "drown_air_way";
    // the swim makes about two blocks a second; low on air there are six seconds left and ten more of hits
    static final int MOST = 16;
    static final int DOWN = 4;

    /** What the search asks of a cell. */
    interface Water {
        // room for the body: nothing solid, no lava, no boat
        boolean open(int x, int y, int z);

        boolean wet(int x, int y, int z);

        // falling water: no swim gets up it
        boolean falls(int x, int y, int z);
    }

    /** What the keys do for the height. */
    public enum Lift { UP, KEEP, SINK }

    private AirWay() {}

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    /** The cells from the one beside the feet to the one with the head in air, or null when there is no such way near. */
    public static List<BlockPos> from(LocalPlayer player) {
        var level = player.level();
        List<AABB> boats = new java.util.ArrayList<>();
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.vehicle.boat.AbstractBoat.class,
                player.getBoundingBox().inflate(MOST))) {
            boats.add(e.getBoundingBox().inflate(0.3, 0, 0.3));
        }
        return way(player.blockPosition(), new Water() {
            @Override
            public boolean open(int x, int y, int z) {
                BlockPos p = new BlockPos(x, y, z);
                var state = level.getBlockState(p);
                if (!state.getCollisionShape(level, p).isEmpty() || state.getFluidState().is(FluidTags.LAVA)) return false;
                for (AABB b : boats) if (b.intersects(new AABB(p))) return false;
                return true;
            }

            @Override
            public boolean wet(int x, int y, int z) {
                return !level.getFluidState(new BlockPos(x, y, z)).isEmpty();
            }

            @Override
            public boolean falls(int x, int y, int z) {
                var f = level.getFluidState(new BlockPos(x, y, z));
                return f.is(FluidTags.WATER) && !f.isSource() && f.getValue(FlowingFluid.FALLING);
            }
        });
    }

    private static final int[][] STEPS = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};

    static List<BlockPos> way(BlockPos feet, Water w) {
        Map<BlockPos, BlockPos> came = new HashMap<>();
        Map<BlockPos, Integer> far = new HashMap<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        next.add(feet);
        far.put(feet, 0);
        while (!next.isEmpty()) {
            BlockPos c = next.poll();
            int d = far.get(c);
            if (d > 0 && !w.wet(c.getX(), c.getY() + 1, c.getZ())) {
                java.util.LinkedList<BlockPos> out = new java.util.LinkedList<>();
                for (BlockPos p = c; !p.equals(feet); p = came.get(p)) out.addFirst(p);
                return out;
            }
            if (d >= MOST) continue;
            for (int[] s : STEPS) {
                BlockPos n = c.offset(s[0], s[1], s[2]);
                if (far.containsKey(n) || n.getY() < feet.getY() - DOWN) continue;
                if (!w.open(n.getX(), n.getY(), n.getZ()) || !w.open(n.getX(), n.getY() + 1, n.getZ())) continue;
                // up only by swimming, and not up a waterfall
                if (s[1] > 0 && (!w.wet(c.getX(), c.getY(), c.getZ()) || w.falls(c.getX(), c.getY(), c.getZ()))) continue;
                far.put(n, d + 1);
                came.put(n, c);
                next.add(n);
            }
        }
        return null;
    }

    /** Up, down or neither to have the body in the next cell's height; roofed: something solid right over that cell's head. */
    static Lift lift(double feetY, int cellY, boolean roofed) {
        if (feetY < cellY - 0.01) return Lift.UP;
        // (the body is 1.8 high: under a roof it goes in with its feet up to 0.2 over the cell's floor)
        if (feetY > cellY + (roofed ? 0.15 : 0.9)) return Lift.SINK;
        return roofed ? Lift.KEEP : Lift.UP;
    }

    public static Lift lift(LocalPlayer player, BlockPos next) {
        BlockPos over = next.above(2);
        var level = player.level();
        return lift(player.getY(), next.getY(), !level.getBlockState(over).getCollisionShape(level, over).isEmpty());
    }
}
