package adris.altoclef.tasks.resources;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class KillAndLootPursuitTest {
    @Test
    public void aDeadTargetIsNotPursuedAnymore() {
        assertEquals(7, KillAndLootTask.pursuedId(true, true, 7));
        // the kill walk still holds it, but nobody is ticking the kill walk while we wander
        assertEquals(-1, KillAndLootTask.pursuedId(true, false, 7));
        assertEquals(-1, KillAndLootTask.pursuedId(false, false, -1));
    }

    @Test
    public void slimesAreDugForOnlyUnderTheirOwnConditions() {
        Class<?> slime = net.minecraft.world.entity.monster.cubemob.Slime.class;
        assertTrue(KillAndLootTask.slimeDigWanted(slime, true, true, true));
        // the switch off, ores shown to the client (a branch mine would be x-ray), the nether: the old wander
        assertFalse(KillAndLootTask.slimeDigWanted(slime, false, true, true));
        assertFalse(KillAndLootTask.slimeDigWanted(slime, true, false, true));
        assertFalse(KillAndLootTask.slimeDigWanted(slime, true, true, false));
        // any other mob is looked for on the ground as before
        assertFalse(KillAndLootTask.slimeDigWanted(net.minecraft.world.entity.monster.zombie.Zombie.class, true, true, true));
    }

    // slime_chase_near: the chase begins within 48, keeps to 64, and holds 5 s past the last such sight; never begun from afar
    @Test
    public void theSlimeChaseHoldsNearAndLetsGoOfAFarOne() {
        assertTrue(KillAndLootTask.slimeChase(false, 40, 48, 1000, -10000));
        assertFalse(KillAndLootTask.slimeChase(false, 60, 48, 1000, -10000));
        assertTrue(KillAndLootTask.slimeChase(true, 60, 48, 1000, 990));
        assertTrue(KillAndLootTask.slimeChase(true, 120, 48, 1000, 950));
        assertFalse(KillAndLootTask.slimeChase(true, 120, 48, 1000, 900));
        assertFalse(KillAndLootTask.slimeChase(true, Double.MAX_VALUE, 48, 1000, 800));
        assertFalse(KillAndLootTask.slimeChase(false, 120, 48, 1000, 990));
    }

    // slime_chase_flat: the distance across, a slime more than 40 above or below out of the chase
    @Test
    public void slimeChaseDistanceIsAcrossWithAHeightCap() {
        assertEquals(45.0, KillAndLootTask.chaseDistance(27, 35, 36), 1e-9);
        assertTrue(KillAndLootTask.slimeChase(false, KillAndLootTask.chaseDistance(27, 35, 36), 48, 1000, 0));
        assertEquals(Double.MAX_VALUE, KillAndLootTask.chaseDistance(3, -41, 4), 0);
        assertEquals(5.0, KillAndLootTask.chaseDistance(3, -40, 4), 1e-9);
    }

    // slime_chase_deep: a slime below y 40 chased up to 64 above or below; off, or a slime at 40 or higher, the cap stays 40
    @Test
    public void slimeChaseReachesDeeperForASlimeChunkSlime() {
        assertEquals(64.0, KillAndLootTask.chaseDy(true, 31), 0);
        assertEquals(40.0, KillAndLootTask.chaseDy(true, 40), 0);
        assertEquals(40.0, KillAndLootTask.chaseDy(false, 31), 0);
        // the stall's slime at y 31, 48 above a tunnel at -17 and 30 across: out with the switch off, chased with it on
        assertEquals(Double.MAX_VALUE, KillAndLootTask.chaseDistance(18, 48, 24, KillAndLootTask.chaseDy(false, 31)), 0);
        assertEquals(30.0, KillAndLootTask.chaseDistance(18, 48, 24, KillAndLootTask.chaseDy(true, 31)), 1e-9);
        assertEquals(Double.MAX_VALUE, KillAndLootTask.chaseDistance(18, 65, 24, KillAndLootTask.chaseDy(true, 31)), 0);
    }

    // (creeper_bow_hunt) the bow hunt only for a hunt of any creeper, the switch on, a bow and arrows in the bag
    @Test
    public void creepersAreShotOnlyWithTheSwitchAndABow() {
        assertTrue(KillAndLootTask.bowHuntWanted(true, -1, true, true));
        assertFalse(KillAndLootTask.bowHuntWanted(true, -1, false, true));
        assertFalse(KillAndLootTask.bowHuntWanted(true, -1, true, false));
        assertFalse(KillAndLootTask.bowHuntWanted(false, -1, true, true));
        assertFalse(KillAndLootTask.bowHuntWanted(true, 42, true, true));
    }

    // (slime_dig_own, test slijmhoogte) the slime dig at y 10 with the switch on, else at the gold mine's height
    @Test
    public void theSlimeDigsOwnHeightOnlyWithTheSwitch() {
        assertEquals(10, KillAndLootTask.slimeDigHeight(true, -17));
        assertEquals(-17, KillAndLootTask.slimeDigHeight(false, -17));
        assertEquals(-16, KillAndLootTask.slimeDigHeight(false, -16.4));
    }

    // (loot_no_baby) a young animal is left be; a baby zombie, which is not of the ageable kind, still drops its loot
    @Test
    public void youngAnimalsAreNotHuntedForLoot() {
        assertTrue(KillAndLootTask.youngWithoutLoot(true, true, true));
        assertFalse(KillAndLootTask.youngWithoutLoot(true, false, true));
        assertFalse(KillAndLootTask.youngWithoutLoot(false, true, true));
        assertFalse(KillAndLootTask.youngWithoutLoot(true, true, false));
    }
}
