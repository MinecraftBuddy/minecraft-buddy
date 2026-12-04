package adris.altoclef.util.helpers;

// (Tuning bricks_home, a rule of 1 Dec 2026, on: all making at home as far as the base's stock allows, rule 213) an order
// for nether bricks (the block) from a base: the netherrack is dug in the nether by the base's portal (4 for a block: 128 for
// 32), carried home through that portal kept up to the need, smelted in the overworld only, within SMELT_NEAR of the base's
// bed, in the base's own furnaces (two of them share the batch, SmeltSplit.homeLoads: 64 + 64 cook in 10.7 minutes, not 21.3),
// with fuel from the base's chests, and the bricks crafted into blocks there. nether brick blocks in view (within
// BRICKS_IN_VIEW of the buddy, in the nether) are still mined first; a fortress at the edge of view pulled the buddy across a
// lava sea, so farther ones are ignored. without a base (a plain #get) or with the switch off the order runs as it always did.
// on 30 Nov 8 of 15 nether bricks orders came home and 7 stalled: furnaces made on the way, fuel trips, logs chopped by hand,
// and dimension_first moved the smelt into the nether, where the fuel lookup fetched from the overworld (no dimension check).
// the rules here are pure; CollectNetherBricksTask plays them
public final class BricksHome {
    public static final String SWITCH = "bricks_home";

    // netherrack (and nether bricks, the item) a block takes: the 2x2 recipe
    public static final int PER_BLOCK = 4;
    // nether brick blocks farther than this from the buddy are not walked to: those are a fortress seen across the nether's
    // lava seas, not blocks in view
    public static final double BRICKS_IN_VIEW = 56;
    // the smelt happens within this of the base's bed, the base's furnaces are the ones this near it
    public static final double SMELT_NEAR = 24;
    // a smelt begun goes on this much farther out: the walk between two furnaces at the edge must not flip it to the walk home
    public static final double SMELT_SLACK = 8;

    private BricksHome() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // (Tuning bricks_smelt_hold, a fix of 4 Dec 2026, on) a smelt begun in the overworld holds however far its own walks go (a
    // fuel trip to a coal ore 39 blocks from the bed turned the step to the walk home at 32 and back to the smelt at 24, 94
    // times in 19 game minutes till the stall clock, 0 blocks made: 16 of 37 nether bricks orders since 3 Dec stalled in the
    // smelt); and the base's furnaces counted for the netherrack reach SMELT_SLACK past SMELT_NEAR (the plain smelt's own two
    // furnaces stood 25 blocks off, so 0 counted and each load sent the buddy to the nether for 59 netherrack more). Off: the
    // band of SMELT_SLACK and furnaces within SMELT_NEAR, as before
    public static final String HOLD_SWITCH = "bricks_smelt_hold";

    public static boolean hold() {
        return Tuning.get(HOLD_SWITCH, 0) > 0;
    }

    // how far from the bed a furnace counts as the base's for the netherrack it holds
    public static double furnaceReach(boolean hold) {
        return SMELT_NEAR + (hold ? SMELT_SLACK : 0);
    }

    // nether bricks (the item) still to make for the order: four for every block not in the bag
    public static int bricksNeed(int count, int blocksHave) {
        return PER_BLOCK * Math.max(0, count - Math.max(0, blocksHave));
    }

    // the netherrack the bag must hold for the bricks still to make: what the bag's bricks and the base's furnaces (their
    // netherrack and bricks at the last look) do not cover. kept up to this much the whole way home
    public static int netherrackNeed(int count, int blocksHave, int bricksHave, int inFurnaces) {
        return Math.max(0, bricksNeed(count, blocksHave) - Math.max(0, bricksHave) - Math.max(0, inFurnaces));
    }

    // the netherrack still to dig
    public static int netherrackShort(int count, int blocksHave, int bricksHave, int inFurnaces, int netherrackHave) {
        return Math.max(0, netherrackNeed(count, blocksHave, bricksHave, inFurnaces) - Math.max(0, netherrackHave));
    }

    // a nether brick block this far from the buddy is one to mine (in view)
    public static boolean inView(double distance) {
        return distance <= BRICKS_IN_VIEW;
    }

    // the smelt may run here: the overworld, within SMELT_NEAR of the bed, or within SMELT_SLACK more once it has begun (with
    // hold: anywhere in the overworld once begun). never in the nether: a smelt there fetches its fuel and a furnace from the
    // overworld, the lookup has no dimension check
    public static boolean smeltHere(boolean overworld, double bedDistance, boolean begun, boolean hold) {
        if (!overworld) return false;
        if (begun && hold) return true;
        return bedDistance <= SMELT_NEAR + (begun ? SMELT_SLACK : 0);
    }

    public enum Where {
        OVERWORLD, NETHER, OTHER
    }

    public enum Step {
        // every block is in the bag
        DONE,
        // the bag holds the bricks for the rest: crafted into blocks in the inventory's grid
        CRAFT,
        // nether brick blocks in view in the nether: mined, as the order always did
        MINE_BLOCKS,
        // the base's chests hold nether bricks or netherrack: taken before a trip
        STOCK,
        // netherrack short, not in the nether: through the base's portal
        TO_NETHER,
        // netherrack short in the nether: dug there, by the portal
        DIG,
        // the netherrack in the bag, still in the nether: home through the portal
        HOME,
        // home in the overworld, too far from the bed to smelt
        TO_BED,
        // by the bed: the smelt in the base's furnaces
        SMELT
    }

    // the step of the order now. blocksInView counts in the nether only (in the overworld a nether brick block is a player's
    // build); stockAtBase: a chest within SMELT_NEAR of the bed holds nether bricks (the item) or netherrack at the last look
    public static Step step(int count, int blocksHave, int bricksHave, int netherrackHave, int inFurnaces, Where where,
                            double bedDistance, boolean smelting, boolean blocksInView, boolean stockAtBase, boolean hold) {
        int need = bricksNeed(count, blocksHave);
        if (need <= 0) return Step.DONE;
        if (bricksHave >= need) return Step.CRAFT;
        if (where == Where.NETHER && blocksInView) return Step.MINE_BLOCKS;
        if (netherrackShort(count, blocksHave, bricksHave, inFurnaces, netherrackHave) > 0) {
            if (where == Where.OVERWORLD && stockAtBase) return Step.STOCK;
            return where == Where.NETHER ? Step.DIG : Step.TO_NETHER;
        }
        if (where != Where.OVERWORLD) return Step.HOME;
        return smeltHere(true, bedDistance, smelting, hold) ? Step.SMELT : Step.TO_BED;
    }

    public static Where where(boolean overworld, boolean nether) {
        return overworld ? Where.OVERWORLD : nether ? Where.NETHER : Where.OTHER;
    }
}
