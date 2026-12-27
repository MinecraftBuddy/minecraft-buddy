package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import baritone.Baritone;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.calc.AStarPathFinder;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.movement.Movement;
import baritone.utils.pathing.Favoring;
import net.minecraft.core.BlockPos;

// (Tuning way_out_probe, 27 Dec 2026, off: a measurement of trial lines, it moves nothing) at the start of the walk back over the
// way in, one search to the portal of up to MS beside the walk, on a thread of its own. of 56 such walks the last search before it
// ended on the clock of 2 s in 44: this says whether a longer one would have found the way
public final class WayOutProbe {
    static final long MS = 10000;

    private WayOutProbe() {
    }

    // on the game thread: the search is made here, as the pathing makes its own
    public static void start(AltoClef mod, int[] end) {
        if (Tuning.get("way_out_probe", 0) <= 0) return;
        var baritone = mod.getClientBaritone();
        BetterBlockPos feet = baritone.getPlayerContext().playerFeet();
        CalculationContext context = new CalculationContext(baritone, true);
        AStarPathFinder search = new AStarPathFinder(feet, feet.getX(), feet.getY(), feet.getZ(),
                new GoalNear(new BlockPos(end[0], end[1], end[2]), 2), new Favoring(null, context), context);
        Baritone.getExecutor().execute(() -> {
            long at = System.nanoTime();
            var result = search.calculate(WallScale.ms(MS), WallScale.ms(MS));
            long ms = (System.nanoTime() - at) / 1_000_000;
            String way = result.getPath().map(p -> {
                int places = 0;
                for (var m : p.movements()) if (m instanceof Movement mv) places += mv.toPlace(context.bsi).size();
                return ", " + p.length() + " steps, " + Math.round(p.ticksRemainingFrom(0) / 20) + " s, " + places + " blocks to place, ends at "
                        + p.getDest().toShortString();
            }).orElse("");
            Debug.logInternal("way back probe: from " + feet.toShortString() + " to the portal's end " + end[0] + ", " + end[1] + ", " + end[2] + ": "
                    + result.getType() + " in " + ms + " ms, " + search.numNodesConsidered + " nodes" + way + " (way_out_probe)");
        });
    }
}
