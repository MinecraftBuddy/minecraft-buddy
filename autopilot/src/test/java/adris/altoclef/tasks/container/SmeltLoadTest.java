package adris.altoclef.tasks.container;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.FuelPolicy;
import adris.altoclef.util.helpers.ItemFixture;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;

// a furnace job bigger than its input slot goes load by load: 128 netherrack for 32 nether bricks never started when the whole
// job was asked of a slot that holds 64, and the fuel check wanted all 128 smelts in the bag first
public class SmeltLoadTest {
    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @After
    public void cleanUp() {
        FuelPolicy.clear();
    }

    @Test
    public void aSlotTakesAStack() {
        assertEquals(64, SmeltLoad.slotCap(64));
        assertEquals(16, SmeltLoad.slotCap(16));
        assertEquals(1, SmeltLoad.slotCap(1));
        assertEquals(1, SmeltLoad.slotCap(0));
        assertEquals(64, SmeltLoad.slotCap(99));
    }

    @Test
    public void aJobGoesInLoadByLoad() {
        // 128 owed: 64 now, and 64 again once the first load is out
        assertEquals(64, SmeltLoad.load(128, 64));
        assertEquals(64, SmeltLoad.load(128 - 64, 64));
        // a job that fits is one load, as before
        assertEquals(40, SmeltLoad.load(40, 64));
        assertEquals(0, SmeltLoad.load(0, 64));
        assertEquals(0, SmeltLoad.load(-3, 64));
        // the slot is kept full while it cooks: 10 out, 118 owed, 54 left in it, filled to 64 again (a count in the slot)
        assertEquals(64, SmeltLoad.load(118, 64));
        // the last of it
        assertEquals(20, SmeltLoad.load(20, 64));
    }

    @Test
    public void theFuelCheckAsksOneLoad() {
        // 14 coal are 112 smelts: the whole job (128) sent the buddy for fuel before anything went in, one load (64) does not
        double bag = 14 * 8;
        assertTrue(FuelShortage.needed(false, 0, 128, 0, 0, 0) > bag);
        assertEquals(64, FuelShortage.needed(false, 0, SmeltLoad.load(128, 64), 0, 0, 0), 1e-9);
        assertTrue(FuelShortage.needed(false, 0, SmeltLoad.load(128, 64), 0, 0, 0) <= bag);
        // the first load out (64 bricks in the bag) and 6 coal left: the second load's fuel is short, a trip for 16 more
        int owed = 128 - 64;
        assertEquals(64, FuelShortage.needed(false, 0, SmeltLoad.load(owed, 64) + 64, 64, 0, 0), 1e-9);
        assertEquals(16, FuelShortage.missing(SmeltLoad.load(owed, 64), 0, 0, 6 * 8), 1e-9);
    }

    @Test
    public void theLoadsFuelGoesInFromTheBag() {
        FuelPolicy.set(0, 0, true);
        // the slot holds the load: the bag's coal covers it, and goes in
        FuelPolicy.Pick pick = FuelShortage.fill(List.of(new ItemStack(Items.COAL, 14)), ItemStack.EMPTY, SmeltLoad.load(128, 64), 0, 0,
                item -> true, SmeltLoadTest::fuel);
        assertNotNull(pick);
        assertEquals(Items.COAL, pick.stack().getItem());
        assertTrue(pick.count() * 8 >= 64);
    }

    private static double fuel(Item item) {
        return item == Items.COAL || item == Items.CHARCOAL ? 8 : 1.5;
    }
}
