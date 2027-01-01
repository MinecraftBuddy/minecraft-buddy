package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.Test;

public class AirWayTest {

    // rows from the top layer down, x to the right, one z: # solid, ~ water, | falling water, . air
    private static AirWay.Water room(int top, String... rows) {
        return new AirWay.Water() {
            private char at(int x, int y, int z) {
                int r = top - y;
                return z != 0 || r < 0 || r >= rows.length || x < 0 || x >= rows[r].length() ? '#' : rows[r].charAt(x);
            }

            @Override
            public boolean open(int x, int y, int z) {
                return at(x, y, z) != '#';
            }

            @Override
            public boolean wet(int x, int y, int z) {
                return at(x, y, z) == '~' || at(x, y, z) == '|';
            }

            @Override
            public boolean falls(int x, int y, int z) {
                return at(x, y, z) == '|';
            }
        };
    }

    @Test
    public void aLedgeInTheRoomBesideIsFound() {
        List<BlockPos> way = AirWay.way(new BlockPos(6, 22, 0), room(25,
                "..~~~~~#",
                "#~~~~~~#",
                "####~~~#",
                "######~#"));
        assertEquals(new BlockPos(1, 24, 0), way.get(way.size() - 1));
        assertEquals(7, way.size());
    }

    @Test
    public void airUnderALintelIsReachedByGoingDown() {
        List<BlockPos> way = AirWay.way(new BlockPos(3, 25, 0), room(26,
                "###~",
                "###~",
                "#..~",
                "#..~"));
        assertEquals(List.of(new BlockPos(3, 24, 0), new BlockPos(3, 23, 0), new BlockPos(2, 23, 0)), way);
    }

    @Test
    public void noWayWithNoAirOrTooFar() {
        assertNull(AirWay.way(new BlockPos(1, 23, 0), room(24, "#~~#", "#~~#")));
        String far = "~".repeat(AirWay.MOST + 2) + ".";
        assertNull(AirWay.way(new BlockPos(0, 23, 0), room(24, far, "~".repeat(far.length()))));
    }

    @Test
    public void aWaterfallIsNoWayUp() {
        assertNull(AirWay.way(new BlockPos(0, 22, 0), room(24, ".", "|", "|")));
        assertEquals(1, AirWay.way(new BlockPos(0, 22, 0), room(24, ".", "~", "~")).size());
    }

    @Test
    public void theHeightOfTheNextCell() {
        assertEquals(AirWay.Lift.UP, AirWay.lift(22.5, 23, true));
        assertEquals(AirWay.Lift.KEEP, AirWay.lift(23.1, 23, true));
        assertEquals(AirWay.Lift.SINK, AirWay.lift(23.2, 23, true));
        assertEquals(AirWay.Lift.UP, AirWay.lift(23.2, 23, false));
        assertEquals(AirWay.Lift.SINK, AirWay.lift(24.0, 23, false));
    }
}
