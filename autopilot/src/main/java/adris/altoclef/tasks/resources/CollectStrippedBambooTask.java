package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.construction.PlaceBlockNearbyTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// stripped bamboo blocks. a bamboo block never stands in the world (it is nine bamboo, crafted), so the log stripper had
// nothing to strip and wandered until the order ran out (bamboo hanging sign, 0 of 9 on the rig). this one does what a player
// does: craft the blocks, put one down beside the buddy, strip it with an axe, break it, pick it up, then the next one.
// the strip and the break are the log stripper's own (same axes, InteractWithBlockTask, DestroyBlockTask)
public class CollectStrippedBambooTask extends ResourceTask {
    // a stack at most in one fetch: the matching-materials crafts ask "until told to stop" (a huge count) unless they say
    // otherwise, and that must not send the buddy off for a million bamboo
    static final int MAX_BATCH = 64;
    // how long a broken block's drop gets to land in the bag before the count is trusted again
    private static final double DROP_WAIT_SECONDS = 2;
    private static final Block[] STRIPPED = new Block[]{Blocks.STRIPPED_BAMBOO_BLOCK};

    private final int _targetCount;
    private final TimerGame _dropWait = new TimerGame(DROP_WAIT_SECONDS);
    private PlaceBlockNearbyTask _placer;
    // the bamboo block this task put down, kept through an interruption: it is ours, and a new one costs nine bamboo
    private BlockPos _placed;
    private int _heldWhileStanding;
    private boolean _waitingForDrop;
    private boolean _begun;

    public CollectStrippedBambooTask(int count) {
        super(new ItemTarget(Items.STRIPPED_BAMBOO_BLOCK, count));
        _targetCount = count;
    }

    // whether a stripped log is this task's (placed, then stripped) rather than the log stripper's (stripped where it stands)
    public static boolean isFor(Item stripped) {
        return stripped == Items.STRIPPED_BAMBOO_BLOCK;
    }

    // how many bamboo blocks the bag should hold after a fetch, 0 for no fetch now. before the first block goes down the bag
    // is topped up to what is still owed (one trip); after that only once it is out of blocks, or a huge count would craft
    // one block between every two strips
    static int blocksToHold(int target, int strippedHeld, int blocksHeld, boolean begun) {
        int owed = Math.min(target - strippedHeld, MAX_BATCH);
        if (owed <= blocksHeld) {
            return 0;
        }
        if (begun && blocksHeld > 0) {
            return 0;
        }
        return owed;
    }

    // (18 Dec 2026) a placer runs only with a bamboo block in the bag. the placer's "place where we look" click puts a block down
    // that it does not count as its own (the sneak it holds shows only a tick later), and then it puts down a second one: of six
    // blocks three were stripped and three stood unstripped beside them, and the fourth placer, started on the last block,
    // placed it the same way and then wandered with nothing to place for four minutes (bamboo hanging sign, lane t2). without
    // a block the next step fetches more: the blocks standing about are mined back, or bamboo in the bag is crafted
    static boolean placerMayRun(int blocksHeld) {
        return blocksHeld > 0;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(STRIPPED);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (!mod.getItemStorage().hasItem(CollectStrippedLogTask._axes)) {
            setDebugState("Getting axe for stripping");
            return TaskCatalogue.getItemTask(Items.WOODEN_AXE, 1);
        }
        int held = mod.getItemStorage().getItemCount(Items.STRIPPED_BAMBOO_BLOCK);
        if (_placer != null) {
            boolean placed = _placer.isFinished(mod);
            if (!placed && placerMayRun(mod.getItemStorage().getItemCount(Items.BAMBOO_BLOCK))) {
                setDebugState("Placing a bamboo block to strip");
                return _placer;
            }
            if (placed) {
                _placed = _placer.getPlaced();
            } else {
                Debug.logInternal("bamboo: no bamboo block left in the bag for the placer, on to the next step");
                dropChild(mod);
            }
            _placer = null;
            _waitingForDrop = false;
        }
        if (_placed != null && mod.getBlockTracker().unreachable(_placed)) {
            _placed = null;
        }
        if (_placed != null) {
            BlockState state = mod.getWorld().getBlockState(_placed);
            if (state.is(Blocks.STRIPPED_BAMBOO_BLOCK)) {
                _heldWhileStanding = held;
                _waitingForDrop = false;
                setDebugState("Breaking the bamboo block we stripped");
                return new DestroyBlockTask(_placed);
            }
            if (state.is(Blocks.BAMBOO_BLOCK)) {
                _heldWhileStanding = held;
                _waitingForDrop = false;
                setDebugState("Stripping the bamboo block we placed");
                return new InteractWithBlockTask(new ItemTarget(CollectStrippedLogTask._axes), _placed);
            }
            // broken: the drop lands in the bag by itself or the pickup in ResourceTask fetches it. until it does the count is
            // one short, and that would send the buddy off for another block
            if (!_waitingForDrop) {
                _waitingForDrop = true;
                _dropWait.reset();
            }
            if (held <= _heldWhileStanding && !_dropWait.elapsed()) {
                setDebugState("Waiting for the stripped block to land in the bag");
                return null;
            }
            _placed = null;
            _waitingForDrop = false;
        }
        // stripped bamboo already standing (one placed earlier), mined as the log stripper mines standing stripped logs
        if (mod.getBlockTracker().getNearestTracking(STRIPPED).isPresent()) {
            setDebugState("Getting stripped bamboo block");
            return new MineAndCollectTask(new ItemTarget(Items.STRIPPED_BAMBOO_BLOCK), STRIPPED, MiningRequirement.HAND);
        }
        int blocks = mod.getItemStorage().getItemCount(Items.BAMBOO_BLOCK);
        int hold = blocksToHold(_targetCount, held, blocks, _begun);
        if (hold > 0) {
            setDebugState("Getting bamboo blocks to strip");
            return TaskCatalogue.getItemTask(Items.BAMBOO_BLOCK, hold);
        }
        if (!placerMayRun(blocks)) {
            // nothing owed and no block: the count is met, nothing to place
            setDebugState("No bamboo block to place");
            return null;
        }
        _begun = true;
        // (18 Dec 2026) the placer from before an interruption is still this task's stopped child, and PlaceBlockNearbyTask
        // equals any other placer of the same block, so Task.tick kept ticking the old one while this task waited on the new
        // one, which never ran: every block went down and none was stripped, then "Nothing to place" for 13 minutes
        // (realfort-bambord-proef r1). the old child goes first, so the placer asked is the placer ticked
        dropChild(mod);
        _placer = new PlaceBlockNearbyTask(Blocks.BAMBOO_BLOCK);
        setDebugState("Placing a bamboo block to strip");
        return _placer;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        // a placement cut short starts over, but a block it already put down is ours to strip (the placer forgets it on restart)
        if (_placer != null && _placer.getPlaced() != null) {
            _placed = _placer.getPlaced();
            _waitingForDrop = false;
        }
        _placer = null;
        mod.getBlockTracker().stopTracking(STRIPPED);
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof CollectStrippedBambooTask task) {
            return task._targetCount == _targetCount;
        }
        return false;
    }

    @Override
    protected String toHudString() {
        return "Stripping bamboo blocks";
    }

    @Override
    protected String toDebugStringName() {
        return "Collect Stripped Bamboo";
    }
}
