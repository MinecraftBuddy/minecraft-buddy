package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.junit.Test;

// (portal_relight) the frame round a portal whose blocks went out, read as the game's fire reads it: what stands lights, what
// is broken does not
public class PortalRelightTest {

    // netherrack all round, the cells set on top
    private static final class World implements PortalRelight.Grid {
        final Map<BlockPos, PortalRelight.Cell> cells = new HashMap<>();
        BlockPos unseenFrom;

        @Override
        public PortalRelight.Cell at(int x, int y, int z) {
            if (unseenFrom != null && x >= unseenFrom.getX()) return PortalRelight.Cell.UNSEEN;
            return cells.getOrDefault(new BlockPos(x, y, z), PortalRelight.Cell.OTHER);
        }

        void set(int x, int y, int z, PortalRelight.Cell c) {
            cells.put(new BlockPos(x, y, z), c);
        }
    }

    // a frame of obsidian with its inside of air, the inside's bottom corner at (x, y, z), w wide and h high, along x or z;
    // the four corners left out (the game lights a frame without them)
    private static World frame(int x, int y, int z, int w, int h, boolean alongX) {
        World g = new World();
        for (int i = -1; i <= w; i++) {
            for (int j = -1; j <= h; j++) {
                boolean corner = (i == -1 || i == w) && (j == -1 || j == h);
                if (corner) continue;
                boolean ring = i == -1 || i == w || j == -1 || j == h;
                int cx = alongX ? x + i : x, cz = alongX ? z : z + i;
                g.set(cx, y + j, cz, ring ? PortalRelight.Cell.FRAME : PortalRelight.Cell.AIR);
            }
        }
        return g;
    }

    private static final BlockPos KEPT = new BlockPos(10, 64, 20);

    @Test
    public void theUsualFrameAlongXStandsAndIsLitAtTheKeptCell() {
        PortalRelight.Look l = PortalRelight.look(frame(10, 64, 20, 2, 3, true), KEPT);
        assertEquals(PortalRelight.State.STANDS, l.state());
        assertEquals(KEPT, l.light());
        assertEquals(2, l.width());
        assertEquals(3, l.height());
        assertTrue(l.alongX());
    }

    @Test
    public void theUsualFrameAlongZStandsToo() {
        PortalRelight.Look l = PortalRelight.look(frame(10, 64, 20, 2, 3, false), KEPT);
        assertEquals(PortalRelight.State.STANDS, l.state());
        assertFalse(l.alongX());
        assertEquals(KEPT, l.light());
    }

    @Test
    public void theKeptCellOnTheFarSideOfTheInsideFindsTheSameFrame() {
        // the kept cell is the inside's second column: the look walks back along the row to the frame's side
        PortalRelight.Look l = PortalRelight.look(frame(9, 64, 20, 2, 3, true), KEPT);
        assertEquals(PortalRelight.State.STANDS, l.state());
        assertEquals(2, l.width());
    }

    @Test
    public void aCellHigherInTheInsideIsLitAtTheBottom() {
        PortalRelight.Look l = PortalRelight.look(frame(10, 64, 20, 2, 3, true), KEPT.above(2));
        assertEquals(PortalRelight.State.STANDS, l.state());
        assertEquals(KEPT, l.light());
    }

    @Test
    public void aBiggerFrameStands() {
        PortalRelight.Look l = PortalRelight.look(frame(10, 64, 20, 4, 5, true), KEPT);
        assertEquals(PortalRelight.State.STANDS, l.state());
        assertEquals(4, l.width());
        assertEquals(5, l.height());
    }

    @Test
    public void aSideCellGoneIsBroken() {
        World g = frame(10, 64, 20, 2, 3, true);
        g.set(12, 65, 20, PortalRelight.Cell.AIR);
        assertEquals(PortalRelight.State.BROKEN, PortalRelight.look(g, KEPT).state());
    }

    @Test
    public void aTopCellGoneIsBroken() {
        World g = frame(10, 64, 20, 2, 3, true);
        g.set(11, 67, 20, PortalRelight.Cell.AIR);
        assertEquals(PortalRelight.State.BROKEN, PortalRelight.look(g, KEPT).state());
    }

    @Test
    public void aBottomCellGoneIsBroken() {
        World g = frame(10, 64, 20, 2, 3, true);
        g.set(11, 63, 20, PortalRelight.Cell.OTHER);
        assertEquals(PortalRelight.State.BROKEN, PortalRelight.look(g, KEPT).state());
    }

    @Test
    public void aBlockInTheInsideIsBroken() {
        World g = frame(10, 64, 20, 2, 3, true);
        g.set(11, 65, 20, PortalRelight.Cell.OTHER);
        assertEquals(PortalRelight.State.BROKEN, PortalRelight.look(g, KEPT).state());
    }

    @Test
    public void tooLowAnInsideIsBroken() {
        assertEquals(PortalRelight.State.BROKEN, PortalRelight.look(frame(10, 64, 20, 2, 2, true), KEPT).state());
    }

    @Test
    public void noFrameAtAllIsBroken() {
        assertEquals(PortalRelight.State.BROKEN, PortalRelight.look(new World(), KEPT).state());
    }

    @Test
    public void fireLeftInTheInsideStillLightsAtACellOfAir() {
        // the ghast's ball leaves fire; the game's portal fills fire as it fills air, the flint goes into air
        World g = frame(10, 64, 20, 2, 3, true);
        g.set(10, 64, 20, PortalRelight.Cell.FIRE);
        g.set(10, 66, 20, PortalRelight.Cell.FIRE);
        PortalRelight.Look l = PortalRelight.look(g, KEPT);
        assertEquals(PortalRelight.State.STANDS, l.state());
        assertEquals(new BlockPos(11, 64, 20), l.light());
    }

    @Test
    public void fireInTheWholeBottomRowStandsWithNoCellToLightYet() {
        World g = frame(10, 64, 20, 2, 3, true);
        g.set(10, 64, 20, PortalRelight.Cell.FIRE);
        g.set(11, 64, 20, PortalRelight.Cell.FIRE);
        PortalRelight.Look l = PortalRelight.look(g, KEPT);
        assertEquals(PortalRelight.State.STANDS, l.state());
        assertNull(l.light());
    }

    @Test
    public void aFrameNotAllLoadedIsNotJudged() {
        World g = frame(10, 64, 20, 2, 3, true);
        g.unseenFrom = new BlockPos(12, 0, 0);
        assertEquals(PortalRelight.State.UNSEEN, PortalRelight.look(g, KEPT).state());
    }

    @Test
    public void theCellsAreReadAsTheGameReadsThem() {
        assertEquals(PortalRelight.Cell.FRAME, PortalRelight.cell(true, false, false));
        assertEquals(PortalRelight.Cell.AIR, PortalRelight.cell(false, true, false));
        assertEquals(PortalRelight.Cell.FIRE, PortalRelight.cell(false, false, true));
        assertEquals(PortalRelight.Cell.OTHER, PortalRelight.cell(false, false, false));
    }

    @Test
    public void theSwitchIsOnByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get(PortalRelight.SWITCH), 0);
    }
}
