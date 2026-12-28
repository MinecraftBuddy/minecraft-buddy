package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.Test;

public class BaseStationsTest {
    private static final BaseGuard.Box BASE = new BaseGuard.Box(0, 64, 0, 16);
    private static final BlockPos FEET = new BlockPos(0, 64, 0);
    private static final String FURNACE = "furnace", TABLE = "crafting_table";

    // both furnaces of the base count beside the buddy's own, nearest first, each once
    @Test
    public void theBasesFurnacesJoinTheOwnOne() {
        BlockPos own = new BlockPos(3, 65, 0), a = new BlockPos(5, 64, 0), b = new BlockPos(7, 64, 0), table = new BlockPos(2, 64, 0);
        Map<BlockPos, String> world = Map.of(own, FURNACE, a, FURNACE, b, FURNACE, table, TABLE);
        assertEquals(List.of(own, a, b), BaseStations.merge(FURNACE, BASE, List.of(b, table, own, a), world::get, List.of(own), FEET, 25));
    }

    // a furnace outside the box is left to the scan, and with nothing new its list stays as it was
    @Test
    public void outsideTheBoxNothingChanges() {
        BlockPos far = new BlockPos(17, 64, 0);
        List<BlockPos> scanned = List.of(new BlockPos(40, 64, 0));
        assertSame(scanned, BaseStations.merge(FURNACE, BASE, List.of(far), p -> FURNACE, scanned, FEET, 25));
    }

    @Test
    public void onlyTheStationsAskedFor() {
        assertEquals(List.of(FURNACE), BaseStations.wanted(List.of("dirt", FURNACE), Set.of(FURNACE, TABLE)));
    }

    @Test
    public void noLookFromFarOff() {
        assertTrue(BaseStations.inSight(BASE, 144, 0));
        assertFalse(BaseStations.inSight(BASE, 145, 0));
        assertFalse(BaseStations.inSight(BASE, 0, -145));
    }
}
