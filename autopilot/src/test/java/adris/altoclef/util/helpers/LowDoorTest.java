package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;

import java.util.Set;
import org.junit.Test;

public class LowDoorTest {

    private static LowDoor.Column solid(Integer... ys) {
        Set<Integer> s = Set.of(ys);
        return s::contains;
    }

    // floor at 23, roof at 27; beside it the floor at 23 and the lintel at 26 (realfort-dag06mobs-proef r6)
    private final LowDoor.Column own = solid(23, 27);
    private final LowDoor.Column door = solid(23, 26, 27);

    @Test
    public void sinksFromTheRoofToTheDoorway() {
        assertEquals(LowDoor.Move.SINK, LowDoor.move(25.2, own, door));
        assertEquals(LowDoor.Move.SINK, LowDoor.move(24.5, own, door));
        assertEquals(LowDoor.Move.LEVEL, LowDoor.move(24.17, own, door));
        assertEquals(LowDoor.Move.LEVEL, LowDoor.move(24.0, own, door));
    }

    @Test
    public void theJumpIsRightWithTheWayOpenAtTheRoof() {
        assertEquals(LowDoor.Move.OPEN, LowDoor.move(25.2, own, solid(23)));
        assertEquals(LowDoor.Move.OPEN, LowDoor.move(24.0, own, solid(23, 24, 27)));
    }

    @Test
    public void theJumpIsRightWithNoRoofNear() {
        assertEquals(LowDoor.Move.OPEN, LowDoor.move(25.2, solid(23), door));
    }

    @Test
    public void aWallIsNoDoorway() {
        assertEquals(LowDoor.Move.SHUT, LowDoor.move(25.2, own, solid(23, 24, 25, 26, 27)));
        assertEquals(LowDoor.Move.SHUT, LowDoor.move(25.2, own, solid(23, 25, 27)));
    }

    @Test
    public void aFloorBetweenShutsTheDoorway() {
        assertEquals(LowDoor.Move.SHUT, LowDoor.move(25.0, solid(24, 27), door));
    }

    @Test
    public void risesToADoorwayOverTheFeet() {
        assertEquals(LowDoor.Move.RISE, LowDoor.move(23.5, solid(21, 27), solid(21, 22, 23, 26, 27)));
    }

    @Test
    public void inTheDoorwayItselfTheJumpIsRight() {
        assertEquals(LowDoor.Move.OPEN, LowDoor.move(24.1, solid(23, 26), solid(23)));
    }
}
