package baritone.pathing.movement.movements;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

// the pure half of MovementAscend's "we might be standing where the block goes, step back". backing up only ever fixes our
// own box in the cell (a mob in it is not moved by us walking away), and a sneak walk back with nothing behind ends with
// the bot pinned on the far edge of the source block by a hair. so back up only while we are actually in the way, and
// stop well before the back edge
public final class AscendBackUp {

    // how far inside the source block the box centre has to stay. sneak pins the box, not the centre, so past this the
    // centre is out over whatever is behind
    public static final double EDGE_MARGIN = 0.15;
    // the old patience, kept
    public static final int PATIENCE = 10;

    private AscendBackUp() {
    }

    public static boolean mayBack(int ticksWithoutPlacement, boolean boxInPlaceCell, double centreToBackEdge) {
        return ticksWithoutPlacement > PATIENCE && boxInPlaceCell && centreToBackEdge >= EDGE_MARGIN;
    }

    // our box overlaps the cell the block goes in
    public static boolean boxInCell(AABB box, BlockPos cell) {
        return box.intersects(new AABB(cell));
    }

    // distance from the box centre to the source block's edge on the side away from dest. dx/dz is src -> dest, one of
    // them is 0. negative when the centre is already past that edge
    public static double centreToBackEdge(double cx, double cz, int srcX, int srcZ, int dx, int dz) {
        if (dx != 0) {
            return dx > 0 ? cx - srcX : srcX + 1 - cx;
        }
        return dz > 0 ? cz - srcZ : srcZ + 1 - cz;
    }

    // ---- (Tuning ascend_beside, a fault fix of 19 Dec 2026, on) back along the step's line, and never past the step's side

    // the keys of a walk without a turn: forward 1, back -1; left 1, right -1
    public record Keys(int forward, int left) {
    }

    // the keys that walk nearest to (vx, vz) with the look at yaw (degrees, the game's: 0 is +z, 90 is -x), never more than 22.5
    // degrees off. the look is on the face the block goes against while we back up, and that is seldom along the step: with it
    // 26 degrees round, back alone carried the body 0.8 to the side of the source block in 15 ticks
    public static Keys keysToward(double yaw, double vx, double vz) {
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r), fz = Math.cos(r); // ahead
        double lx = Math.cos(r), lz = Math.sin(r); // to the left
        Keys best = new Keys(-1, 0);
        double bestDot = Double.NEGATIVE_INFINITY;
        for (int f = -1; f <= 1; f++) {
            for (int l = -1; l <= 1; l++) {
                if (f == 0 && l == 0) continue;
                double dot = (f * (fx * vx + fz * vz) + l * (lx * vx + lz * vz)) / Math.sqrt(f * f + l * l);
                if (dot > bestDot) {
                    bestDot = dot;
                    best = new Keys(f, l);
                }
            }
        }
        return best;
    }

    // the way back out of the cell for the block: to the source block's middle line, EDGE_MARGIN inside its back edge
    public static Keys back(double yaw, double cx, double cz, int srcX, int srcZ, int dx, int dz) {
        double in = 0.5 - EDGE_MARGIN;
        double vx = srcX + 0.5 - dx * in - cx, vz = srcZ + 0.5 - dz * in - cz;
        // (there already: straight back, mayBack ends it)
        return vx * vx + vz * vz < 1.0E-4 ? keysToward(yaw, -dx, -dz) : keysToward(yaw, vx, vz);
    }

    // half a block and half a body: this far to the side the body no longer meets the step, it walks by
    public static final double BESIDE = 0.8;

    // straight for the middle of the step from here (flat: along the step's line to its middle, side: off that line) the body
    // goes by its side, not up against its front: off the source block's edge where nothing lies beside the step
    public static boolean passesBeside(double flat, double side) {
        return side >= BESIDE - 0.05 && side * BESIDE > (BESIDE - 0.05) * flat;
    }
}
