package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.AirWay;
import adris.altoclef.util.helpers.CreeperTurn;
import adris.altoclef.util.helpers.LookHelper;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import baritone.behavior.look.CombatAimMath;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

// (Tuning drown_air_way) the swim along AirWay's cells, the next one asked for anew every tick from where the feet are: round a
// corner and through a doorway at its height, where SwimToAirTask goes straight at its cell with the jump held
public class SwimWayTask extends Task {

    private List<BlockPos> _way;

    public SwimWayTask(List<BlockPos> way) {
        _way = way;
    }

    public void way(List<BlockPos> way) {
        _way = way;
    }

    @Override
    protected void onStart(AltoClef mod) {
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        BlockPos to = _way.get(0);
        double dx = to.getX() + 0.5 - player.getX();
        double dz = to.getZ() + 0.5 - player.getZ();
        CreeperTurn.Keys k = new CreeperTurn.Keys(false, false, false, false, false);
        // (straight over or under the cell: no heading to turn to)
        if (dx * dx + dz * dz >= 0.04) {
            float heading = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float yaw = CreeperTurn.step(player.getYRot(), heading, CreeperTurn.cap(Long.MAX_VALUE),
                    CombatAimMath.mouseQuantum(Minecraft.getInstance().options.sensitivity().get()));
            LookHelper.lookAt(mod, new Rotation(yaw, player.getXRot()));
            k = CreeperTurn.keys(yaw, heading);
        }
        AirWay.Lift lift = AirWay.lift(player, to);
        key(mod, Input.MOVE_FORWARD, k.forward());
        key(mod, Input.MOVE_BACK, k.back());
        key(mod, Input.MOVE_LEFT, k.left());
        key(mod, Input.MOVE_RIGHT, k.right());
        // (no sprint: a sprint under water is the swim pose, which goes where the head pitches)
        key(mod, Input.SPRINT, false);
        key(mod, Input.JUMP, lift == AirWay.Lift.UP);
        key(mod, Input.SNEAK, lift == AirWay.Lift.SINK);
        return null;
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
        for (Input i : List.of(Input.MOVE_FORWARD, Input.MOVE_BACK, Input.MOVE_LEFT, Input.MOVE_RIGHT, Input.SPRINT, Input.JUMP, Input.SNEAK)) {
            mod.getInputControls().release(i);
        }
    }

    @Override
    protected boolean isEqual(Task other) {
        // (the chain keeps the first of two equal tasks, and this one is told its way from outside)
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Swim the way to air, " + _way.size() + " cells to " + _way.get(_way.size() - 1).toShortString();
    }
}
