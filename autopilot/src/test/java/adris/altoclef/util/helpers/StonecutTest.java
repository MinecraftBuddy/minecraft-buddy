package adris.altoclef.util.helpers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.world.item.Items;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class StonecutTest {

    private static final List<String> KINDS = List.of("cut_copper", "cut_copper_stairs", "cut_copper_slab", "chiseled_copper", "copper_grate");

    // each cut is a recipe of the game with that block and that number
    @Test
    public void cutsAreTheGamesOwn() throws Exception {
        for (String wax : List.of("", "waxed_")) {
            for (String kind : KINDS) {
                String name = wax + kind;
                Stonecut.Cut cut = Stonecut.of(name);
                assertNotNull(name, cut);
                String file = "/data/minecraft/recipe/" + name + "_from_" + cut.input() + "_stonecutting.json";
                try (InputStream in = Items.class.getResourceAsStream(file)) {
                    assertNotNull(file, in);
                    JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                    assertEquals("minecraft:stonecutting", o.get("type").getAsString());
                    assertEquals("minecraft:" + cut.input(), o.get("ingredient").getAsString());
                    assertEquals("minecraft:" + name, o.getAsJsonObject("result").get("id").getAsString());
                    assertEquals(name, o.getAsJsonObject("result").get("count").getAsInt(), cut.per());
                }
            }
        }
    }

    @Test
    public void blocksForWhatIsShort() {
        Stonecut.Cut stairs = Stonecut.of("waxed_cut_copper_stairs");
        assertEquals("waxed_copper_block", stairs.input());
        assertEquals(1, stairs.blocks(4, 0));
        assertEquals(2, stairs.blocks(5, 0));
        assertEquals(1, stairs.blocks(5, 4));
        assertEquals(0, stairs.blocks(4, 4));
        assertEquals(8, Stonecut.of("cut_copper_slab").blocks(64, 0));
    }

    @Test
    public void othersStayAtTheTable() {
        for (String name : List.of("copper_block", "waxed_copper_block", "copper_chest", "waxed_copper_chest", "stone_stairs", "oak_stairs", "waxed_")) {
            assertNull(name, Stonecut.of(name));
        }
    }
}
