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
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.CreeperTurn;
import adris.altoclef.util.helpers.HangingWater;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.LowDoor;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import baritone.behavior.look.CombatAimMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

// (Tuning drown_swim_straight, a fault fix of 14 Dec 2026) the swim to an air cell by hand: with the head under water no
// Baritone path starts (a water cell with water above it is no walk-through, MovementHelper.canWalkThrough), so every search
// for the walk to air ended at once with no step and the buddy drowned two blocks from air (realfort-mobs11 r120). The head
// turns toward the cell like a hand on a mouse (CreeperTurn, quantised to mouse pixels), the jump is held to rise, and the
// move keys carry the buddy the cell's way from where the head points now
public class SwimToAirTask extends Task {

    private final BlockPos _cell;
    private boolean _doorSaid;

    public SwimToAirTask(BlockPos cell) {
        _cell = cell;
    }

    public BlockPos cell() {
        return _cell;
    }

    @Override
    protected void onStart(AltoClef mod) {
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        // (drown_low_door) under a roof with the way out lower beside it: to that doorway first, at its height
        LowDoor.Door door = LowDoor.toward(player, _cell);
        if (door != null && !_doorSaid) {
            _doorSaid = true;
            Debug.logInternal("to air: the way out is a low doorway at " + door.cell().toShortString() + ", "
                    + door.move() + " to it from y " + String.format("%.2f", player.getY()) + " (drown_low_door)");
        }
        BlockPos to = door == null ? _cell : door.cell();
        double dx = to.getX() + 0.5 - player.getX();
        double dz = to.getZ() + 0.5 - player.getZ();
        // (straight over or under the cell: no heading to turn to, the jump alone)
        if (dx * dx + dz * dz < 0.09) {
            keys(mod, new CreeperTurn.Keys(false, false, false, false, false));
            rise(mod, player, door);
            return null;
        }
        float heading = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float yaw = CreeperTurn.step(player.getYRot(), heading, CreeperTurn.cap(Long.MAX_VALUE),
                CombatAimMath.mouseQuantum(Minecraft.getInstance().options.sensitivity().get()));
        LookHelper.lookAt(mod, new Rotation(yaw, player.getXRot()));
        CreeperTurn.Keys k = CreeperTurn.keys(yaw, heading);
        // (no sprint: a sprint under water is the swim pose, which goes where the head pitches, not up with the jump)
        keys(mod, new CreeperTurn.Keys(k.forward(), k.back(), k.left(), k.right(), false));
        rise(mod, player, door);
        return null;
    }

    // up with the jump, except under water that hangs over air: there the way to air is down (HangingWater)
    private static void rise(AltoClef mod, LocalPlayer player, LowDoor.Door door) {
        key(mod, Input.JUMP, door == null ? HangingWater.stand(player) == null : door.move() == LowDoor.Move.RISE);
        key(mod, Input.SNEAK, door != null && door.move() == LowDoor.Move.SINK);
    }

    private static void keys(AltoClef mod, CreeperTurn.Keys k) {
        key(mod, Input.MOVE_FORWARD, k.forward());
        key(mod, Input.MOVE_BACK, k.back());
        key(mod, Input.MOVE_LEFT, k.left());
        key(mod, Input.MOVE_RIGHT, k.right());
        key(mod, Input.SPRINT, false);
    }

    private static void key(AltoClef mod, Input input, boolean down) {
        if (down) {
            mod.getInputControls().hold(input);
        } else {
            mod.getInputControls().release(input);
        }
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getInputControls().release(Input.MOVE_FORWARD);
        mod.getInputControls().release(Input.MOVE_BACK);
        mod.getInputControls().release(Input.MOVE_LEFT);
        mod.getInputControls().release(Input.MOVE_RIGHT);
        mod.getInputControls().release(Input.SPRINT);
        mod.getInputControls().release(Input.JUMP);
        mod.getInputControls().release(Input.SNEAK);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof SwimToAirTask t && t._cell.equals(_cell);
    }

    @Override
    protected String toHudString() {
        return "Swimming to air at " + _cell.toShortString();
    }

    @Override
    protected String toDebugString() {
        return "Swim to air " + _cell.toShortString();
    }
}
