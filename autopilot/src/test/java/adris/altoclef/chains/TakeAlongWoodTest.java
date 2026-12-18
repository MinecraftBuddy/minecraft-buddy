package adris.altoclef.chains;

import adris.altoclef.util.helpers.RecipeBill;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** take_along_wood: the take-along's logs are the woods the order's bill names, not every log (TakeAlongChain.logItems). */
public class TakeAlongWoodTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final RecipeBill.World NEAR = new RecipeBill.World(true, true, 0, n -> false);

    // acacia planks from acacia logs, the logs gathered
    private static final RecipeBill.Book ACACIA = new RecipeBill.Book() {
        @Override
        public RecipeBill.Way wayOf(String name) {
            return "acacia_planks".equals(name) ? new RecipeBill.Way(RecipeBill.Kind.CRAFT, Map.of("acacia_log", 1), 4) : null;
        }

        @Override
        public int gatherTier(String name) {
            return "acacia_log".equals(name) ? 0 : -1;
        }

        @Override
        public int held(String name) {
            return 0;
        }
    };

    // sticks from any planks from any log: the bill names no wood
    private static final RecipeBill.Book ANY = new RecipeBill.Book() {
        @Override
        public RecipeBill.Way wayOf(String name) {
            return switch (name) {
                case "stick" -> new RecipeBill.Way(RecipeBill.Kind.CRAFT, Map.of("planks", 2), 4);
                case "planks" -> new RecipeBill.Way(RecipeBill.Kind.CRAFT, Map.of("log", 1), 4);
                default -> null;
            };
        }

        @Override
        public int gatherTier(String name) {
            return "log".equals(name) ? 0 : -1;
        }

        @Override
        public int held(String name) {
            return 0;
        }
    };

    @Test
    public void anAcaciaOrderTakesAcaciaLogsOnly() {
        // realfort-oppervlak4-proef r3: with 16 oak logs in the bag the acacia order's take-along counted the oak as its own
        Set<net.minecraft.world.item.Item> woods = TakeAlongChain.logItems(RecipeBill.of(Map.of("acacia_planks", 4), ACACIA, NEAR));
        assertEquals(Set.of(Items.ACACIA_LOG), woods);
    }

    // a stripped acacia log is a leaf of its own (stripping is no recipe): its wood is acacia
    private static final RecipeBill.Book STRIPPED = new RecipeBill.Book() {
        @Override
        public RecipeBill.Way wayOf(String name) {
            return null;
        }

        @Override
        public int gatherTier(String name) {
            return "stripped_acacia_log".equals(name) ? 0 : -1;
        }

        @Override
        public int held(String name) {
            return 0;
        }
    };

    @Test
    public void aStrippedAcaciaOrderTakesAcaciaLogs() {
        // realfort-oppervlak6-proef r3: the leaf's name matched no log, so every log counted and the oak began 148 detours
        assertEquals(Set.of(Items.ACACIA_LOG), TakeAlongChain.logItems(RecipeBill.of(Map.of("stripped_acacia_log", 4), STRIPPED, NEAR)));
        assertEquals("acacia_log", TakeAlongChain.woodLog("minecraft:stripped_acacia_log"));
        assertEquals("oak_log", TakeAlongChain.woodLog("oak_log"));
    }

    @Test
    public void aBillThatNamesNoWoodTakesEveryLog() {
        assertTrue(TakeAlongChain.logItems(RecipeBill.of(Map.of("stick", 4), ANY, NEAR)).isEmpty());
        assertTrue(TakeAlongChain.logItems(null).isEmpty());
    }
}
