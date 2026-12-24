package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.util.helpers.ShoreDash;
import baritone.api.utils.input.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

// the dash to a shore by the buddy's own hands (ShoreDash has the rule): CommittedRunTask's from a foe (run_sprint_swim), and
// FishHuntTask's from a trident drowned (fish_leave_land). decide first, then steer once the caller's path is out of the way
public final class ShoreSwim {
    private final HandSwim _hands;
    private final ShoreDash _dash;
    private final String _name;
    private double _dx, _dz, _off;
    private int _top;

    public ShoreSwim(HandSwim hands, double far, String name) {
        _hands = hands;
        _dash = new ShoreDash(far);
        _name = name;
    }

    public ShoreDash.Do doing() {
        return _dash.doing();
    }

    // once a tick, shore null for none. anything but NONE: the hands have the body this tick (steer); the keys are let go at the end
    public ShoreDash.Do decide(AltoClef mod, LocalPlayer player, BlockPos shore) {
        _dx = shore == null ? 0 : shore.getX() + 0.5 - player.getX();
        _dz = shore == null ? 0 : shore.getZ() + 0.5 - player.getZ();
        _off = Math.hypot(_dx, _dz);
        // the water's top face over the buddy, the level the lane is looked at
        _top = shore == null ? 0 : waterTop(player);
        ShoreDash.Do was = _dash.doing();
        ShoreDash.Do to = _dash.tick(mod.getWorld().getGameTime(), shore != null && !player.isPassenger(), player.isInWater(), player.onGround(), _off,
                player.getFoodData().getFoodLevel(), player.getAirSupply(), () -> openLane(player, _dx, _dz, _off, _top));
        if (to != was) {
            Debug.logInternal(_name + ": " + (to == ShoreDash.Do.NONE ? "over" : to == ShoreDash.Do.SWIM ? "to the shore under water" : "up and out")
                    + ", " + Math.round(_off) + " off");
            if (to == ShoreDash.Do.NONE) _hands.release(mod);
        }
        return to;
    }

    public void steer(AltoClef mod, LocalPlayer player) {
        double ahead = Math.min(1, 6 / Math.max(_off, 0.1));
        if (_dash.doing() == ShoreDash.Do.SWIM) {
            _hands.swim(mod, player, new Vec3(player.getX() + _dx * ahead, _top - 1.1, player.getZ() + _dz * ahead));
        } else {
            _hands.swim(mod, player, new Vec3(player.getX() + _dx * ahead, player.getEyeY() + 1, player.getZ() + _dz * ahead));
            _hands.key(mod, Input.SNEAK, false);
            _hands.key(mod, Input.JUMP, true);
        }
    }

    public void fresh() {
        _dash.fresh();
    }

    public void stop(AltoClef mod) {
        _dash.stop();
        _hands.release(mod);
    }

    private static int waterTop(LocalPlayer player) {
        BlockPos.MutableBlockPos p = player.blockPosition().mutable();
        for (int i = 0; i < 6 && player.level().getFluidState(p.above()).is(FluidTags.WATER); i++) p.move(0, 1, 0);
        return player.level().getFluidState(p).is(FluidTags.WATER) ? p.getY() + 1 : p.getY();
    }

    // open water two deep in the lane, half a block to either side as well, but for the last blocks before the shore
    private static boolean openLane(LocalPlayer player, double dx, double dz, double off, int top) {
        if (off < 0.1) return false;
        double ux = dx / off, uz = dz / off;
        for (double d = 0; d <= off - ShoreDash.SHORE; d += 0.7) {
            for (double side = -0.5; side <= 0.5; side += 0.5) {
                for (int y = top - 2; y < top; y++) {
                    BlockPos at = BlockPos.containing(player.getX() + ux * d - uz * side, y, player.getZ() + uz * d + ux * side);
                    var state = player.level().getBlockState(at);
                    if (!state.getFluidState().is(FluidTags.WATER) || !state.getCollisionShape(player.level(), at).isEmpty()
                            || state.is(Blocks.BUBBLE_COLUMN)) return false;
                }
            }
        }
        return true;
    }
}
