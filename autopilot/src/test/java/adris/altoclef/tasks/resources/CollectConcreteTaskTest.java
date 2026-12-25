package adris.altoclef.tasks.resources;

import static adris.altoclef.tasks.resources.CollectConcreteTask.SCOOP_TICKS;
import static adris.altoclef.tasks.resources.CollectConcreteTask.Step.*;
import static adris.altoclef.tasks.resources.CollectConcreteTask.step;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import adris.altoclef.TaskCatalogue;
import adris.altoclef.util.helpers.ItemFixture;
import net.minecraft.world.item.DyeColor;
import org.junit.BeforeClass;
import org.junit.Test;

public class CollectConcreteTaskTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void pourScoopBreak() {
        assertEquals(POUR, step(true, false, false, false, 0));
        assertEquals(SCOOP, step(false, true, true, true, 0));
        assertEquals(BREAK, step(false, true, false, false, 0));
        assertEquals(NONE, step(false, false, true, true, 0));
    }

    @Test
    public void waterThatStaysDoesNotHoldTheBlock() {
        assertEquals(BREAK, step(false, true, true, true, SCOOP_TICKS));
        // the bucket went back full, or is gone: nothing to scoop with
        assertEquals(BREAK, step(false, true, true, false, 0));
    }

    @Test
    public void everyColour() {
        for (DyeColor colour : DyeColor.values()) {
            for (String kind : new String[]{"_concrete", "_concrete_slab", "_concrete_stairs"}) {
                assertTrue(colour.getName() + kind, TaskCatalogue.taskExists(colour.getName() + kind));
            }
        }
    }
}
