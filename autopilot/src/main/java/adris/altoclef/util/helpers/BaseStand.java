package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// (Tuning base_open_any_side, a fix of 29 Nov 2026, on) where to stand to open a container of a player's base: a cell a player
// stands in (feet and head free, a floor under the feet) whose eye is within reach of the container and sees one of its faces
// with no block between, as the click's own ray goes; the nearest to the buddy first, the cell on top of the container only
// when no other cell will do. the stock walk (InteractWithBlockTask's goal with no side) aimed at the cell on top: it dug
// through a bedroom floor to stand on a chest, and for the middle chest of a stack, another chest over it, found no way at
// all and wandered two minutes a chest. pure: the game hands in its cells and its rays (ContainerStand)
public final class BaseStand {
    private BaseStand() {
    }

    // a standing player's eye over the feet (Player's standing pose, 26.3)
    public static final double EYE = 1.62;

    public static boolean on() {
        return Tuning.get("base_open_any_side", 0) > 0;
    }

    public interface Cells {
        // feet and head free (nothing to bump into, no fluid, no fire) over a floor that holds
        boolean standable(int x, int y, int z);

        // from the eye of a player standing in this cell, a ray to a face of the container meets the container first, within reach
        boolean sees(int x, int y, int z);
    }

    // a feet cell to open the container from, and how far it is from the buddy
    public record Stand(int x, int y, int z, double away) {
    }

    // the stands for the container at (tx, ty, tz) within reach, nearest to (fx, fy, fz) first, at most max of them; the cell on
    // top of the container only when no other cell is a stand
    public static List<Stand> stands(int tx, int ty, int tz, double reach, Cells cells, double fx, double fy, double fz, int max) {
        List<Stand> out = new ArrayList<>();
        int r = (int) Math.ceil(reach);
        // the eye is EYE over the feet: feet from about reach + EYE below the container to reach - EYE over its top
        for (int dy = -r - 2; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dz == 0 && (dy == 0 || dy == 1)) continue;
                    int x = tx + dx, y = ty + dy, z = tz + dz;
                    if (!withinReach(x, y, z, tx, ty, tz, reach)) continue;
                    if (!cells.standable(x, y, z) || !cells.sees(x, y, z)) continue;
                    out.add(new Stand(x, y, z, away(x, y, z, fx, fy, fz)));
                }
            }
        }
        if (out.isEmpty() && cells.standable(tx, ty + 1, tz) && cells.sees(tx, ty + 1, tz)) {
            out.add(new Stand(tx, ty + 1, tz, away(tx, ty + 1, tz, fx, fy, fz)));
        }
        out.sort(Comparator.comparingDouble(Stand::away).thenComparingInt(Stand::y).thenComparingInt(Stand::x).thenComparingInt(Stand::z));
        return out.size() > max ? List.copyOf(out.subList(0, max)) : out;
    }

    // the eye of a player standing in (x, y, z) is within reach of the nearest point of the cell (tx, ty, tz): the server's own
    // test (Player.isWithinBlockInteractionRange, 26.3: the cell's box against the eye, blockInteractionRange() plus a buffer)
    static boolean withinReach(int x, int y, int z, int tx, int ty, int tz, double reach) {
        double ex = x + 0.5, ey = y + EYE, ez = z + 0.5;
        double nx = Math.max(tx, Math.min(tx + 1, ex)), ny = Math.max(ty, Math.min(ty + 1, ey)), nz = Math.max(tz, Math.min(tz + 1, ez));
        double ddx = ex - nx, ddy = ey - ny, ddz = ez - nz;
        return ddx * ddx + ddy * ddy + ddz * ddz <= reach * reach;
    }

    private static double away(int x, int y, int z, double fx, double fy, double fz) {
        double ddx = x + 0.5 - fx, ddy = y - fy, ddz = z + 0.5 - fz;
        return Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz);
    }
}
