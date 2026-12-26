package baritone.pathing.movement.movements;

import adris.altoclef.util.helpers.Tuning;
import baritone.api.utils.input.Input;
import baritone.pathing.movement.MovementOption;
import java.util.Comparator;
import net.minecraft.util.Mth;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

// up a vine under a jungle tree the yaw to the middle of the column flipped 180 degrees in one tick, nine anti-cheat flags
public class ClimbSteerTest {

    @Test
    public void inTheColumnTheLookStays() {
        assertTrue("on by default", Tuning.get("climb_still_look", 0) > 0);
        assertEquals(MovementPillar.ClimbSteer.STILL, MovementPillar.climbSteer(0.01, -0.02, true));
        assertEquals(MovementPillar.ClimbSteer.STILL, MovementPillar.climbSteer(-0.01, 0.02, true));
        assertEquals(MovementPillar.ClimbSteer.STRAFE, MovementPillar.climbSteer(0.25, 0.0, true));
        assertEquals(MovementPillar.ClimbSteer.STRAFE, MovementPillar.climbSteer(0.0, -0.45, true));
        assertEquals("not in the column yet", MovementPillar.ClimbSteer.TURN, MovementPillar.climbSteer(0.7, 0.0, true));
    }

    @Test
    public void offIsTheOldTurn() {
        assertEquals(MovementPillar.ClimbSteer.TURN, MovementPillar.climbSteer(0.01, 0.0, false));
    }

    // looking south (yaw 0) with the middle to the north, the back key goes there; with it to the east, the left key
    @Test
    public void theStrafeKeyGoesTowardsTheMiddle() {
        assertEquals(Input.MOVE_BACK, best(0, 180).input1());
        assertEquals(Input.MOVE_LEFT, best(0, -90).input1());
        assertEquals(Input.MOVE_RIGHT, best(0, 90).input1());
    }

    private static MovementOption best(float yaw, float ideal) {
        float r = Mth.DEG_TO_RAD;
        return MovementOption.getOptions(Mth.sin(yaw * r), Mth.cos(yaw * r), false)
                .min(Comparator.comparing(o -> o.distanceToSq(Mth.sin(ideal * r), Mth.cos(ideal * r)))).orElseThrow();
    }
}
