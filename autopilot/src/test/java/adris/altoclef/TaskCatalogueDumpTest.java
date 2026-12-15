package adris.altoclef;

import adris.altoclef.util.helpers.ItemFixture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

// writes every catalogue entry as one line of a table, for the rig's wide draw of orders (orders.py builds its list from
// it): name, the item ids it accepts, the stack size, whether the way to it goes through the nether, whether it is a
// shaped recipe. Runs only with CATALOGUE_DUMP set to the file to write; a normal test run skips it
public class TaskCatalogueDumpTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void dump() throws IOException {
        String out = System.getenv("CATALOGUE_DUMP");
        Assume.assumeTrue(out != null && !out.isEmpty());
        List<String> lines = new ArrayList<>();
        lines.add("name\titems\tstack\tnether\tshaped\talias");
        for (String name : new TreeSet<>(TaskCatalogue.resourceNames())) {
            Item[] matches = TaskCatalogue.getItemMatches(name);
            if (matches == null || matches.length == 0) {
                continue;
            }
            List<String> ids = new ArrayList<>();
            int stack = 64;
            boolean nether = false;
            for (Item item : matches) {
                ids.add(BuiltInRegistries.ITEM.getKey(item).getPath());
                stack = Math.min(stack, item.getDefaultMaxStackSize());
                nether |= TaskCatalogue.needsNether(item);
            }
            lines.add(name + "\t" + String.join(",", ids) + "\t" + stack + "\t" + (nether ? 1 : 0) + "\t"
                    + (TaskCatalogue.recipeOf(name) != null ? 1 : 0) + "\t" + (TaskCatalogue.isAlias(name) ? 1 : 0));
        }
        Files.write(Path.of(out), lines);
    }
}
