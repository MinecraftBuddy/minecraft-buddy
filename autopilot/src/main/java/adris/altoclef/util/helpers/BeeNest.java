package adris.altoclef.util.helpers;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// (Tuning nest_known, a fault fix of 20 Dec 2026, on) the bee nest an order of honeycomb shears. Breaking one is forbidden
// (Settings.blocksToDisallowBreaking), and the tracker's scan drops whatever cannot be broken, so the order never had a nest:
// sixteen searches ended at chunks that held one, the first 150 blocks from the base, and the order walked its 30 minutes out
// with none (cascade, realfort-nooit run 79). The scan keeps nests now. Only the scan: plausibleToBreak still says no, so
// nothing takes that for leave to dig one out
public final class BeeNest {
    public static final String SWITCH = "nest_known";
    // honey at which shears give honeycomb
    public static final int RIPE = 5;

    private BeeNest() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // does the scan keep this block though it may not be broken. alto: altoclef runs, its tracker asks; #mine keeps the old rule
    public static boolean kept(BlockState state, boolean alto) {
        return alto && on() && state.is(Blocks.BEE_NEST);
    }

    public enum Step {FORGET, GET_FIRE, GET_SHEARS, GO, PLACE_FIRE, WAIT, SHEAR}

    // what the order does next about the nest it picked. loaded: its chunk is in view, and only then do stands (a nest is
    // still there), fire (a campfire under it) and honey say anything: fetching shears can lead out of view, where every
    // block reads as air. near: close enough for its chunk to go on ticking
    public static Step step(boolean loaded, boolean stands, boolean fireWanted, boolean fire, boolean hasFire, boolean hasShears,
                            int honey, boolean near) {
        if (loaded && !stands) return Step.FORGET;
        if (fireWanted && !fire && !hasFire) return Step.GET_FIRE;
        if (fireWanted && !fire) return loaded ? Step.PLACE_FIRE : Step.GO;
        if (!hasShears) return Step.GET_SHEARS;
        if (!loaded) return Step.GO;
        if (honey >= RIPE) return Step.SHEAR;
        return near ? Step.WAIT : Step.GO;
    }
}
