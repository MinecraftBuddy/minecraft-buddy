package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.*;

public class DebrisHoldTest {
    private static DebrisHold.View see(boolean drop, boolean blocked, boolean reach, boolean lavaIn, int had) {
        return new DebrisHold.View(drop, blocked, reach, 15.2, lavaIn, false, null, had, false, lavaIn, false, false);
    }

    private static DebrisHold begun() {
        DebrisHold h = new DebrisHold();
        h.begin(100, 1, "1 15 2");
        return h;
    }

    @Test
    public void nothingMinedNoHold() {
        assertFalse(new DebrisHold().hold(5, see(true, true, true, false, 0)));
    }

    @Test
    public void standsTillItIsInTheBag() {
        DebrisHold h = begun();
        assertTrue(h.hold(100, see(false, false, false, false, 1)));
        for (int t = 102; t < 112; t++) assertTrue(h.hold(t, see(true, true, true, false, 1)));
        assertFalse(h.hold(112, see(false, false, false, false, 2)));
        assertTrue(h.log().contains("picked up after 12 ticks"));
        assertNull(h.log());
    }

    @Test
    public void aDropTheTrackerTakesIsNotOurs() {
        DebrisHold h = begun();
        assertFalse(h.hold(102, see(true, false, true, false, 1)));
        assertTrue(h.hold(105, see(true, true, true, true, 1)));
        assertFalse(h.hold(120, see(true, false, true, false, 1)));
        assertFalse(h.isLive());
        assertNull(h.log());
    }

    @Test
    public void aSecondAtMostAndLessWithLavaInTheCell() {
        DebrisHold h = begun();
        assertTrue(h.hold(119, see(true, true, true, false, 1)));
        assertFalse(h.hold(120, see(true, true, true, false, 1)));
        h = begun();
        assertTrue(h.hold(114, see(true, true, true, true, 1)));
        assertFalse(h.hold(115, see(true, true, true, true, 1)));
        assertTrue(h.log().contains("lava in the emptied cell"));
    }

    @Test
    public void outOfReachCountsFromThePickupDelay() {
        DebrisHold h = begun();
        assertTrue(h.hold(109, see(true, true, false, false, 1)));
        assertFalse(h.hold(110, see(true, true, false, false, 1)));
        assertTrue(h.log().contains("out of reach"));
    }

    @Test
    public void dangerAndLavaAtUsEndIt() {
        DebrisHold h = begun();
        assertTrue(h.hold(102, see(true, true, true, false, 1)));
        assertFalse(h.hold(103, new DebrisHold.View(true, true, true, 15, false, true, null, 1, false, true, false, false)));
        h = begun();
        assertFalse(h.hold(103, new DebrisHold.View(true, true, true, 15, false, false, "hit", 1, false, false, false, false)));
    }

    @Test
    public void noDropNoLongWait() {
        DebrisHold h = begun();
        assertTrue(h.hold(109, see(false, false, false, false, 1)));
        assertFalse(h.hold(110, see(false, false, false, false, 1)));
        assertNull(h.log());
    }

    private static DebrisHold.View over(boolean drop, boolean blocked, boolean reach, boolean lavaIn, boolean under) {
        return new DebrisHold.View(drop, blocked, reach, 14.2, lavaIn, false, null, 1, under, true, false, false);
    }

    @Test
    public void overLavaABlockGoesUnderItAndTheDropGetsItsTime() {
        DebrisHold h = begun();
        assertTrue(h.hold(100, over(false, false, false, false, true)));
        assertTrue(h.plug());
        assertTrue(h.hold(112, over(true, true, false, false, true)));
        // the block is in: out of reach still, and time for it to come up
        assertTrue(h.hold(113, over(true, true, false, false, false)));
        assertFalse(h.plug());
        assertTrue(h.hold(132, over(true, true, false, false, false)));
        assertFalse(h.hold(133, over(true, true, false, false, false)));
        assertTrue(h.log().contains("a block under it after 13 ticks"));
    }

    @Test
    public void withTheLavaShutOffThePickupTakesIt() {
        DebrisHold h = begun();
        assertTrue(h.hold(103, over(true, true, false, false, true)));
        assertFalse(h.hold(106, over(true, false, true, false, false)));
        assertFalse(h.isLive());
        assertTrue(h.log().contains("an ordinary pickup now"));
    }

    @Test
    public void lavaInTheEmptiedCellCutsThePlugShort() {
        DebrisHold h = begun();
        assertTrue(h.hold(114, over(true, true, false, true, true)));
        assertFalse(h.hold(115, over(true, true, false, true, true)));
        assertFalse(h.plug());
    }

    @Test
    public void noClickWithoutLavaUnderIt() {
        DebrisHold h = begun();
        assertTrue(h.hold(105, over(true, true, true, false, false)));
        assertFalse(h.plug());
    }

    // a debris by lava let go before its drop showed said nothing (realfort-lava22c-puin-proef r1)
    @Test
    public void everyEndByLavaIsSaid() {
        DebrisHold h = begun();
        assertFalse(h.hold(101, new DebrisHold.View(false, false, false, 0, false, false, "magma_cube 3.0 off", 1, false, true, false, false)));
        assertTrue(h.log().contains("danger: magma_cube 3.0 off"));
        h = begun();
        assertTrue(h.hold(101, new DebrisHold.View(false, false, false, 0, false, false, null, 1, false, true, false, false)));
        h.clear();
        assertTrue(h.log().contains("cut off"));
        h = begun();
        h.clear();
        assertNull(h.log());
    }

    private static DebrisHold.View stuck(boolean under, boolean lavaIn, boolean step, int had) {
        return new DebrisHold.View(had == 1, had == 1, false, 15.0, lavaIn, false, null, had, under, true, step, false);
    }

    @Test
    public void aDropThatStaysLyingGetsAStep() {
        DebrisHold h = begun();
        assertTrue(h.hold(100, stuck(true, false, true, 1)));
        for (int t = 103; t < 114; t++) {
            assertTrue(h.hold(t, stuck(false, false, true, 1)));
            assertFalse(h.step());
        }
        assertTrue(h.hold(114, stuck(false, false, true, 1)));
        assertTrue(h.step());
        assertFalse(h.hold(120, stuck(false, false, true, 2)));
        assertFalse(h.step());
        assertTrue(h.log().contains("a step to it from tick 14"));
    }

    @Test
    public void theStepHasItsEnd() {
        DebrisHold h = begun();
        assertTrue(h.hold(100, stuck(true, false, true, 1)));
        assertTrue(h.hold(103, stuck(false, false, true, 1)));
        assertTrue(h.hold(142, stuck(false, false, true, 1)));
        assertFalse(h.hold(143, stuck(false, false, true, 1)));
        // lava in the emptied cell: no step
        h = begun();
        assertTrue(h.hold(100, stuck(true, false, true, 1)));
        assertFalse(h.hold(116, stuck(false, true, true, 1)));
        assertFalse(h.step());
    }

    // 5485 19 471 of the run that lost it: netherrack round it, lava under the cells from x 5485 on, mined from 5484 19 472
    private static int[] stand(int fx, int fz, java.util.Set<String> lava, java.util.Set<String> rock) {
        ItemPickupRules.Terrain t = new ItemPickupRules.Terrain() {
            public boolean water(int x, int y, int z) {
                return false;
            }

            public boolean solid(int x, int y, int z) {
                return (y < 19 || rock.contains(x + " " + z)) && !lava.contains(x + " " + y + " " + z);
            }

            public boolean open(int x, int y, int z) {
                return y >= 19 && !rock.contains(x + " " + z) && !lava.contains(x + " " + y + " " + z);
            }
        };
        return ItemPickupRules.squareStand(t, (x, y, z) -> lava.contains(x + " " + y + " " + z), 5485, 19, 471, fx, 19, fz);
    }

    @Test
    public void theSquareCellWithNoLavaByIt() {
        java.util.Set<String> lava = java.util.Set.of("5485 18 472", "5486 18 471");
        java.util.Set<String> rock = java.util.Set.of("5485 472", "5486 471");
        assertArrayEquals(new int[]{5484, 19, 471}, stand(5484, 472, lava, rock));
        assertArrayEquals(new int[]{5484, 19, 471}, stand(5484, 471, lava, rock));
        assertArrayEquals(new int[]{5484, 19, 471}, stand(5483, 471, lava, rock));
        // the lava under the drop still open: no step
        assertNull(stand(5484, 472, java.util.Set.of("5485 18 471", "5485 18 472"), rock));
        assertNull(stand(5482, 471, lava, rock));
    }

    private static DebrisHold.View full(boolean full, boolean under) {
        return new DebrisHold.View(true, true, true, 15.0, false, false, null, 1, under, true, false, full);
    }

    // a tunnel's bag is full of netherrack: a stack goes out, and then the drop gets its time
    @Test
    public void aFullBagMakesRoomFirst() {
        DebrisHold h = begun();
        assertTrue(h.hold(100, full(true, true)));
        assertFalse(h.makeRoom());
        assertTrue(h.hold(103, full(true, false)));
        assertTrue(h.makeRoom());
        assertTrue(h.hold(130, full(true, false)));
        assertTrue(h.hold(131, full(false, false)));
        assertFalse(h.makeRoom());
        assertTrue(h.hold(150, full(false, false)));
        assertFalse(h.hold(151, full(false, false)));
        assertTrue(h.log().contains("room made by tick 31"));
        // never done with it: an end all the same
        h = begun();
        assertTrue(h.hold(100, full(true, true)));
        assertTrue(h.hold(103, full(true, false)));
        assertFalse(h.hold(143, full(true, false)) && h.makeRoom());
    }
}
