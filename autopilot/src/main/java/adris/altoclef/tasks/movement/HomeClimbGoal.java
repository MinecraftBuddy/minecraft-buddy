package adris.altoclef.tasks.movement;

import baritone.api.pathing.goals.GoalNear;
import baritone.api.pathing.goals.GoalXZ;
import net.minecraft.core.BlockPos;

// (Tuning home_climb_blocks) near the base's bed, the search led up beside the box the base's guard keeps whole and not into the
// dead end under it (HomeClimb.aside). used once the plain walk home got nowhere: a player's stairs under the base are found
// by that one
final class HomeClimbGoal extends GoalNear {
    private final BlockPos _bed;
    private final int _r;

    HomeClimbGoal(BlockPos bed, int range, int r) {
        super(bed, range);
        _bed = bed;
        _r = r;
    }

    @Override
    public double heuristic(int x, int y, int z) {
        return super.heuristic(x, y, z) + GoalXZ.calculate(HomeClimb.aside(x - _bed.getX(), y - _bed.getY(), z - _bed.getZ(), _r), 0);
    }

    @Override
    public boolean equals(Object o) {
        return super.equals(o) && o instanceof HomeClimbGoal g && g._r == _r;
    }

    @Override
    public int hashCode() {
        return super.hashCode() * 31 + _r;
    }
}
