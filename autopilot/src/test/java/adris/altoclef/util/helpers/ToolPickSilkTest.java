package adris.altoclef.util.helpers;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

// (tool_silk_last) a Silk Touch tool only when no other tool in the list (not a sword) is right for the block
public class ToolPickSilkTest {

    // a Silk Touch iron pickaxe next to die, a fresh plain iron one, a sword
    private static final ToolPick.Option SILK_IRON = new ToolPick.Option(true, true, false, 6.0, false, false, 250, 20);
    private static final ToolPick.Option IRON = new ToolPick.Option(true, true, false, 6.0, false, false, 250, 250);
    private static final ToolPick.Option SWORD = new ToolPick.Option(true, true, false, 1.5, true, false, 1561, 1000);

    @Test
    public void onByDefault() {
        assertTrue(ToolPick.silkLastOn());
    }

    @Test
    public void plainToolBeforeSilk() {
        // the wear chain alone takes the Silk Touch one (next to die); with it set aside the plain iron one digs the ore
        List<ToolPick.Option> bag = List.of(SILK_IRON, IRON);
        assertEquals(0, ToolPick.best(bag, 1.0, true, false));
        assertEquals(1, ToolPick.best(ToolPick.withoutKit(bag, List.of(true, false)), 1.0, true, false));
        // without the chain the fastest right tool, still not the Silk Touch one
        assertEquals(1, ToolPick.best(ToolPick.withoutKit(bag, List.of(true, false)), 1.0, false, false));
    }

    @Test
    public void silkWhenNothingElseIsRight() {
        // alone, or beside a sword only: the Silk Touch pickaxe still digs
        assertEquals(0, ToolPick.best(ToolPick.withoutKit(List.of(SILK_IRON), List.of(true)), 1.0, true, false));
        assertEquals(0, ToolPick.best(ToolPick.withoutKit(List.of(SILK_IRON, SWORD), List.of(true, false)), 1.0, true, false));
    }
}
