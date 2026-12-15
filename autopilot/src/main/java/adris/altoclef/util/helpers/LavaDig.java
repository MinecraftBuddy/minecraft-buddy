package adris.altoclef.util.helpers;

// (Tuning lava_dig_keep_tool, a fault fix of 14 Dec 2026, on) the lava escape's path mining a block in its way: the mob
// defense keeps its hands off, as in the cover's dig (cover_dig_keep_tool): no weapon swap, no swing, no shield. A raised shield
// breaks nothing (the client's attack and break stop while an item is in use) and a sword swapped in for the pickaxe resets the
// block's crack, so at b4 one nether brick stood between the buddy and dry ground for 40 ticks while a size-4 magma cube in the
// lava hit its back nine times (realfort-ghastvloer-proef r4). One brick under a diamond pickaxe takes well under a second, and
// the cell past it was out of the cube's reach. The hands come back the tick the movement stops mining.
public final class LavaDig {

    private LavaDig() {
    }

    public static boolean on() {
        return Tuning.get("lava_dig_keep_tool", 1) > 0;
    }

    // escaping: the lava escape holds the wheel this tick; preparedHold: the path's current movement's Movement.preparedHold(),
    // "break x,y,z <block> .." while its prepared() mines a block in the way, null or another hold otherwise
    public static boolean handsOff(boolean on, boolean escaping, String preparedHold) {
        return on && escaping && preparedHold != null && preparedHold.startsWith("break ");
    }
}
