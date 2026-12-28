/*
 * This file is part of Soprano.
 *
 * Soprano is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Soprano is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Soprano.  If not, see <https://www.gnu.org/licenses/>.
 */
package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.IceHole;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.StorageHelper;
import baritone.api.utils.input.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// (Tuning ice_hole_out) out of a hole in sea ice by hand (IceHole): the rim's block broken from the water, afloat, then a swim into
// the cell it leaves and up onto the ice beside it
public class IceHoleTask extends Task {

    static final int CAP = 900;
    private final IceHole.Way _way;
    private final BlockPos _ice;
    private final BlockPos _exit;
    private int _ticks;
    private boolean _out;

    public IceHoleTask(IceHole.Way way) {
        _way = way;
        _ice = new BlockPos(way.iceX(), way.y(), way.iceZ());
        _exit = new BlockPos(way.exitX(), way.y() + 1, way.exitZ());
    }

    public static IceHole.Cells cells(Level level) {
        return (x, y, z) -> {
            BlockPos at = new BlockPos(x, y, z);
            BlockState state = level.getBlockState(at);
            if (state.is(Blocks.ICE)) return IceHole.Cell.ICE;
            if (state.getFluidState().is(FluidTags.WATER)) return IceHole.Cell.WATER;
            return state.getFluidState().isEmpty() && state.getCollisionShape(level, at).isEmpty() ? IceHole.Cell.OPEN : IceHole.Cell.SOLID;
        };
    }

    public boolean out() {
        return _out;
    }

    public int ticks() {
        return _ticks;
    }

    @Override
    protected void onStart(AltoClef mod) {
        mod.getClientBaritone().getPathingBehavior().cancelWhenSafe();
    }

    @Override
    protected Task onTick(AltoClef mod) {
        _ticks++;
        LocalPlayer player = mod.getPlayer();
        if (player.onGround() && !player.isInWater() && player.getY() > _way.y() + 0.9) {
            _out = true;
            return null;
        }
        BlockState state = mod.getWorld().getBlockState(_ice);
        if (state.is(Blocks.ICE)) {
            // (the head stays over the water: the break is five times as slow with the eyes under it)
            mod.getInputControls().hold(Input.JUMP);
            if (_ticks % 10 == 1) {
                StorageHelper.getBestToolSlot(mod, state).ifPresent(slot -> {
                    var best = StorageHelper.getItemStackInSlot(slot);
                    if (best.getItem() != player.getMainHandItem().getItem()) mod.getSlotHandler().forceEquipItem(best.getItem());
                });
            }
            LookHelper.lookAt(mod, _ice);
            click(mod, LookHelper.isLookingAt(mod, _ice));
            return null;
        }
        click(mod, false);
        boolean inGap = player.blockPosition().getX() == _ice.getX() && player.blockPosition().getZ() == _ice.getZ();
        return new SwimToAirTask(inGap && player.getY() > _way.y() - 0.2 ? _exit : _ice);
    }

    private static void click(AltoClef mod, boolean down) {
        mod.getClientBaritone().getInputOverrideHandler().setInputForceState(Input.CLICK_LEFT, down);
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        click(mod, false);
        mod.getInputControls().release(Input.JUMP);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _out || _ticks > CAP;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof IceHoleTask t && t._way.equals(_way);
    }

    @Override
    protected String toDebugString() {
        return "Out of the ice hole by " + _ice.toShortString();
    }
}
