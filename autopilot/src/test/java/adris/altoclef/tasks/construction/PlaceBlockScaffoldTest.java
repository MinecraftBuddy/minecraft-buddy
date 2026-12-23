package adris.altoclef.tasks.construction;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

// (scaffold_count_all) which blocks in the bag count as scaffold
public class PlaceBlockScaffoldTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void whatThePatherBuildsWithCountsOnce() {
        List<Item> items = List.of(PlaceBlockTask.scaffold(true, List.of(Items.BASALT, Items.NETHERRACK, Items.BLACKSTONE)));
        assertEquals(6, items.size());
        assertTrue(items.contains(Items.BASALT));
        assertTrue(items.contains(Items.DIRT));
    }

    @Test
    public void offIsTheOldFour() {
        assertEquals(4, PlaceBlockTask.scaffold(false, List.of(Items.BASALT)).length);
    }
}
