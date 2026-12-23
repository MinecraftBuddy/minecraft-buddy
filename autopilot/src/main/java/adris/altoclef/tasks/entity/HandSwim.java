package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.util.helpers.CreeperTurn;
import adris.altoclef.util.helpers.LookHelper;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import baritone.behavior.look.CombatAimMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

// the sprint swim by the buddy's own hands, about three times the pace Baritone swims at the surface: FishHuntTask's after its fish,
// and CommittedRunTask's to the shore (run_sprint_swim)
public final class HandSwim {
    private boolean _keysHeld;

    // the head toward the point like a hand on a mouse, the sprint key once the eyes are under (no sprint begins in water with
    // them out): the swim then goes where the head points, down and up too
    public void swim(AltoClef mod, LocalPlayer player, Vec3 to) {
        Vec3 eye = player.getEyePosition();
        double dx = to.x - eye.x, dy = to.y - eye.y, dz = to.z - eye.z, flat = Math.hypot(dx, dz);
        float heading = flat < 0.2 ? player.getYRot() : (float) Math.toDegrees(Math.atan2(-dx, dz));
        float down = (float) Math.max(-85, Math.min(85, -Math.toDegrees(Math.atan2(dy, flat))));
        float quantum = CombatAimMath.mouseQuantum(Minecraft.getInstance().options.sensitivity().get());
        float cap = CreeperTurn.cap(mod.getWorld().getGameTime() - mod.getControllerExtras().lastSwingTick());
        float yaw = CreeperTurn.step(player.getYRot(), heading, cap, quantum);
        float pitch = CreeperTurn.step(player.getXRot(), down, cap, quantum);
        LookHelper.lookAt(mod, new Rotation(yaw, pitch));
        boolean facing = Math.abs(CombatAimMath.wrap(heading - yaw)) < 60;
        boolean under = player.isUnderWater();
        // at the surface with the target lower: sink till the eyes are under
        boolean sink = !under && dy < -0.5;
        key(mod, Input.SNEAK, sink);
        key(mod, Input.JUMP, !under && dy > 0.3);
        keys(mod, facing, facing && !sink);
    }

    public void keys(AltoClef mod, boolean forward, boolean sprint) {
        key(mod, Input.MOVE_FORWARD, forward);
        key(mod, Input.SPRINT, sprint);
        if (!forward) key(mod, Input.SNEAK, false);
    }

    public void key(AltoClef mod, Input input, boolean down) {
        if (down) {
            _keysHeld = true;
            mod.getInputControls().hold(input);
        } else {
            mod.getInputControls().release(input);
        }
    }

    // (once: the walk's own keys are Baritone's)
    public void release(AltoClef mod) {
        if (!_keysHeld) return;
        _keysHeld = false;
        for (Input input : new Input[]{Input.MOVE_FORWARD, Input.SPRINT, Input.SNEAK, Input.JUMP}) mod.getInputControls().release(input);
    }
}
