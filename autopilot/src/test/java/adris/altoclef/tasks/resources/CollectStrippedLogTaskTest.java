package adris.altoclef.tasks.resources;

import adris.altoclef.util.helpers.BiomeLine;
import adris.altoclef.util.helpers.BiomeWant;
import adris.altoclef.util.helpers.ItemFixture;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.MineStick;
import adris.altoclef.util.helpers.Tuning;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// a log the strip never takes on is given up, the drops of the logs broken already never wait till they despawn, and the
// search for logs to strip wants the biome the log grows in, as the log's own order does
public class CollectStrippedLogTaskTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void aStripThatTakesIsNeverGivenUp() {
        assertFalse(CollectStrippedLogTask.logGivenUp(0, 0));
        // the first click without the server knowing of the sneak, the second strips, a lagging answer a few more
        assertFalse(CollectStrippedLogTask.logGivenUp(5, 0));
        // one wander of the click task (a stalled walk) is no verdict yet
        assertFalse(CollectStrippedLogTask.logGivenUp(CollectStrippedLogTask.STRIP_CLICKS - 1, CollectStrippedLogTask.STRIP_GIVE_UPS - 1));
    }

    @Test
    public void aLogTheClicksNeverStripIsGivenUp() {
        // the warped stem clicked 17,661 times in 30 minutes, the bark still on it
        assertTrue(CollectStrippedLogTask.logGivenUp(17661, 0));
        assertTrue(CollectStrippedLogTask.logGivenUp(CollectStrippedLogTask.STRIP_CLICKS, 0));
    }

    @Test
    public void aLogTheClickTaskKeepsGivingUpOnIsGivenUp() {
        // no way there from here, a walk that stalls: each time it came back to the same log after its wander
        assertTrue(CollectStrippedLogTask.logGivenUp(0, CollectStrippedLogTask.STRIP_GIVE_UPS));
        assertTrue(CollectStrippedLogTask.logGivenUp(0, 3));
    }

    @Test
    public void theDropsWaitAMinuteAtMost() {
        assertTrue(CollectStrippedLogTask.dropsMayWait(0));
        assertTrue(CollectStrippedLogTask.dropsMayWait(CollectStrippedLogTask.DROP_WAIT_TICKS - 1));
        assertFalse(CollectStrippedLogTask.dropsMayWait(CollectStrippedLogTask.DROP_WAIT_TICKS));
        // 30 minutes of clicking: long gone
        assertFalse(CollectStrippedLogTask.dropsMayWait(36000));
        // and the wait ends with minutes to spare before the drops go
        assertTrue(CollectStrippedLogTask.DROP_WAIT_TICKS * 3 < MineStick.DESPAWN_SOON_AGE);
    }

    // the want is kept with the line's flight on (fly_line, as on the rig), in a tuning file of the test's own
    private interface WithLine {
        void run() throws Exception;
    }

    // the logs the task strips for an order of this stripped log, as the catalogue's task gets them
    private static Item[] logsOf(Item stripped) {
        return new Item[]{ItemHelper.strippedToLogs(stripped)};
    }

    private static void withLine(WithLine body) throws Exception {
        String was = System.getProperty("buddy.tuning");
        Path tuning = Files.createTempFile("tuning", ".properties");
        Files.writeString(tuning, BiomeLine.FLY_SWITCH + "=1");
        System.setProperty("buddy.tuning", tuning.toString());
        Tuning.now(BiomeLine.FLY_SWITCH, 0);
        BiomeWant.clear();
        try {
            body.run();
        } finally {
            BiomeWant.clear();
            Files.writeString(tuning, "");
            Tuning.now(BiomeLine.FLY_SWITCH, 0);
            Files.deleteIfExists(tuning);
            if (was == null) System.clearProperty("buddy.tuning");
            else System.setProperty("buddy.tuning", was);
        }
    }

    @Test
    public void theSearchForCherryLogsWantsTheCherryGroveAsTheLogOrderDoes() throws Exception {
        // stripped cherry wood walked 9.3 km round the base for 40 minutes: no line, no flight, no give-up
        withLine(() -> {
            CollectStrippedLogTask.sayWhatWeSearch(logsOf(Items.STRIPPED_CHERRY_LOG), 1000);
            BiomeWant.Where stripped = BiomeWant.current(1000);
            assertNotNull(stripped);
            assertEquals(Set.of("cherry_grove"), stripped.biomes());
            // the give-up names the log ("no cherry log found")
            assertEquals("cherry_log", BiomeWant.currentFor());
            // the very want the cherry log order's own wander says
            BiomeWant.clear();
            BiomeWant.wander(new Block[]{Blocks.CHERRY_LOG}, 1000);
            assertEquals(BiomeWant.current(1000), stripped);
        });
    }

    @Test
    public void everyBiomeBoundLogIsSearchedForInItsBiome() throws Exception {
        withLine(() -> {
            for (var kind : new Item[][]{{Items.STRIPPED_ACACIA_LOG, Items.ACACIA_LOG},
                    {Items.STRIPPED_JUNGLE_LOG, Items.JUNGLE_LOG}, {Items.STRIPPED_MANGROVE_LOG, Items.MANGROVE_LOG},
                    {Items.STRIPPED_DARK_OAK_LOG, Items.DARK_OAK_LOG}, {Items.STRIPPED_PALE_OAK_LOG, Items.PALE_OAK_LOG}}) {
                BiomeWant.clear();
                BiomeWant.wander(new Block[]{Block.byItem(kind[1])}, 1000);
                BiomeWant.Where log = BiomeWant.current(1000);
                BiomeWant.clear();
                CollectStrippedLogTask.sayWhatWeSearch(logsOf(kind[0]), 1000);
                assertNotNull(kind[0].toString(), log);
                assertEquals(kind[0].toString(), log, BiomeWant.current(1000));
            }
        });
    }

    @Test
    public void logsThatGrowAnywhereAndTheNethersStemsWantNoBiome() throws Exception {
        withLine(() -> {
            CollectStrippedLogTask.sayWhatWeSearch(logsOf(Items.STRIPPED_OAK_LOG), 1000);
            assertNull(BiomeWant.current(1000));
            CollectStrippedLogTask.sayWhatWeSearch(logsOf(Items.STRIPPED_WARPED_STEM), 1000);
            assertNull(BiomeWant.current(1000));
        });
    }
}
