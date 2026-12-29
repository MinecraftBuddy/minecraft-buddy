package adris.altoclef.tasks.movement;

import baritone.api.pathing.goals.GoalNear;
import baritone.api.pathing.goals.GoalXZ;
import net.minecraft.core.BlockPos;

// (Tuning home_climb_blocks) near the base's bed, the search led up beside the box the base's guard keeps whole and not into the
// dead end under it (HomeClimb.aside). used once the plain walk home got nowhere: a player's stairs under the base are found
// by that one
final class HomeClimbGoal extends GoalNear implements adris.altoclef.util.baritone.LongSearchGoal {
    private final BlockPos _bed;
    private final int _r;
    private final boolean _toLevel = adris.altoclef.util.helpers.Tuning.get(HomeClimb.CLIMB_UNDER, 0) > 0;

    HomeClimbGoal(BlockPos bed, int range, int r) {
        super(bed, range);
        _bed = bed;
        _r = r;
    }

    // on the bed's level: three blocks under it is under the base's floor
    @Override
    public boolean isInGoal(int x, int y, int z) {
        return HomeClimb.onLevel(y - _bed.getY()) && super.isInGoal(x, y, z);
    }

    @Override
    public double heuristic(int x, int y, int z) {
        return super.heuristic(x, y, z) + GoalXZ.calculate(HomeClimb.detour(x - _bed.getX(), y - _bed.getY(), z - _bed.getZ(), _r, _toLevel), 0);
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
