package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.CraftInInventoryTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.CraftingRecipe;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.helpers.BaseGuard;
import adris.altoclef.util.helpers.ItemHelper;
import java.util.Arrays;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/**
 * Light gray dye from what is at hand: an azure bluet, an oxeye daisy or a white tulip, each one dye; with none of them seen for a
 * while and a squid in sight, one black dye and two white, three dyes. With the bluet as the only source an order for four panes
 * walked 36 of its 40 minutes round a base with none of the flowers near, 265 squid in view on the way (realfort-nieuw6 r31, 25 Dec
 * 2026). In every order that came home the flower was found within seven minutes.
 */
public class CollectLightGrayDyeTask extends ResourceTask {

    enum Source {FLOWER_CRAFT, FLOWER, INK}

    static final Item[] FLOWERS = {Items.AZURE_BLUET, Items.OXEYE_DAISY, Items.WHITE_TULIP};
    private static final Block[] FLOWER_BLOCKS = ItemHelper.itemsToBlocks(FLOWERS);
    // counted over the whole order (SearchClock). one minute, counted anew at each interruption, sent 24 orders of a trial round to the
    // ink too soon: 7.7 game minutes in the middle where the flower took 2.9, the ink itself takes eight to eleven
    static final int FLOWER_TICKS = 5 * 60 * 20;
    static final int INK_YIELD = 3;
    // the hunt for ink goes on this long after the last squid in sight: the way to other water leads out of sight of them
    static final int INK_HOLD = 3 * 60 * 20;

    private final int _count;
    private static final SearchClock CLOCK = new SearchClock();
    private int _ticks;
    private int _inkUntil;
    private Source _last;

    /**
     * How long an order has been looking, over the task's instances: a fight, a meal or a night ends the task and a new one takes its
     * place. Begun anew for another count, after a break of GAP ticks, or when the buddy is FAR from where it last looked (a death, another
     * order elsewhere).
     */
    static final class SearchClock {
        static final long GAP = 5 * 60 * 20;
        static final double FAR = 200;
        private int ticks, count;
        private long at = Long.MIN_VALUE;
        private double x, z;

        int tick(long now, int count, double x, double z) {
            if (at == Long.MIN_VALUE || now < at || now - at > GAP || count != this.count || Math.hypot(x - this.x, z - this.z) > FAR) ticks = 0;
            at = now;
            this.count = count;
            this.x = x;
            this.z = z;
            return ++ticks;
        }

        void reset() {
            at = Long.MIN_VALUE;
        }

        boolean running() {
            return at != Long.MIN_VALUE;
        }
    }

    // the clock as a memory of the run (RunMemory)
    public static long clockKept() {
        return CLOCK.running() ? 1 : 0;
    }

    public static void forgetClock() {
        CLOCK.reset();
    }

    public CollectLightGrayDyeTask(int count) {
        super(Items.DYE.lightGray(), count);
        _count = count;
    }

    // needed: the dyes still short; flowers: those in the bag; ink: black dye and ink sacs in the bag
    static Source choose(int needed, int flowers, int ink, boolean flowerSeen, boolean squidSeen, int ticks) {
        if (flowers >= needed) return Source.FLOWER_CRAFT;
        if (ink * INK_YIELD >= needed) return Source.INK;
        if (flowerSeen) return Source.FLOWER;
        if (ink > 0 || squidSeen && ticks >= FLOWER_TICKS) return Source.INK;
        return Source.FLOWER;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(FLOWER_BLOCKS);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        _ticks = CLOCK.tick(mod.getWorld().getGameTime(), _count, mod.getPlayer().getX(), mod.getPlayer().getZ());
        var storage = mod.getItemStorage();
        int have = storage.getItemCount(Items.DYE.lightGray());
        var tracker = mod.getBlockTracker();
        boolean flowerSeen = tracker.anyFound(p -> !tracker.unreachable(p) && !BaseGuard.refusesTarget(mod.getWorld(), p), FLOWER_BLOCKS);
        boolean squid = mod.getEntityTracker().entityFound(Squid.class);
        Source source = choose(_count - have, storage.getItemCount(FLOWERS),
                storage.getItemCount(Items.DYE.black(), Items.INK_SAC), flowerSeen, squid || _ticks < _inkUntil, _ticks);
        if (source == Source.INK && squid) _inkUntil = _ticks + INK_HOLD;
        if (source != _last) {
            Debug.logInternal("light gray dye: " + source + " after " + _ticks / 20 + " s, " + have + " of " + _count);
            _last = source;
        }
        switch (source) {
            case FLOWER_CRAFT -> {
                Item flower = Arrays.stream(FLOWERS).filter(f -> storage.getItemCount(f) > 0).findFirst().orElse(Items.AZURE_BLUET);
                setDebugState("Dye from " + flower);
                return craft(Math.min(_count, have + Math.max(1, storage.getItemCount(flower))), 1, new ItemTarget(flower, 1), null, null);
            }
            case INK -> {
                setDebugState("Dye from ink and bone meal");
                return craft(_count, INK_YIELD, new ItemTarget("black_dye", 1), new ItemTarget("white_dye", 1), new ItemTarget("white_dye", 1));
            }
            default -> {
                setDebugState("Looking for a flower for the dye");
                return new MineAndCollectTask(new ItemTarget(FLOWERS, _count - have), FLOWER_BLOCKS, MiningRequirement.HAND);
            }
        }
    }

    private static Task craft(int target, int out, ItemTarget a, ItemTarget b, ItemTarget c) {
        return new CraftInInventoryTask(new RecipeTarget(Items.DYE.lightGray(), target,
                CraftingRecipe.newShapedRecipe("light_gray_dye", new ItemTarget[]{a, b, c, null}, out)));
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(FLOWER_BLOCKS);
        if (mod.getItemStorage().getItemCount(Items.DYE.lightGray()) >= _count) CLOCK.reset();
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectLightGrayDyeTask o && o._count == _count;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + _count + " light gray dye";
    }
}
