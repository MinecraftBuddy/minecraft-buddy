package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.trackers.storage.ContainerType;
import adris.altoclef.util.helpers.BaseStand;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.Tuning;
import adris.altoclef.util.helpers.WorldHelper;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

/**
 * Opens a STORAGE container and does whatever you want inside of it
 */
public abstract class AbstractDoToStorageContainerTask extends Task {

    private ContainerType _currentContainerType = null;

    // (Tuning base_open_any_side) set by fromWhereAPlayerStands: the walk ends where a player stands to open the container
    // (ContainerStand), and no block on a chest's lid is broken first. for the base's containers, whose list holds only chests
    // the game opens as they stand (the buddy's Base.containers)
    private boolean _anySide;
    private ContainerStand _stand;
    private InteractWithBlockTask _open;
    private BlockPos _openFor;
    // (pair_open_seen) the block the open clicks: the target, or the half of its pair a stand sees
    private BlockPos _openClick;
    // (container_menu_match) the other container whose open menu was last logged as not the target's
    private BlockPos _toldMismatch;

    static boolean menuMatchOn() {
        return Tuning.get("container_menu_match", 0) > 0;
    }

    public AbstractDoToStorageContainerTask fromWhereAPlayerStands() {
        _anySide = true;
        return this;
    }

    @Override
    protected void onStart(AltoClef mod) {

    }

    @Override
    protected Task onTick(AltoClef mod) {
        Optional<BlockPos> containerTarget = getContainerTarget();

        // No container found
        if (containerTarget.isEmpty()) {
            setDebugState("Wandering");
            _currentContainerType = null;
            return onSearchWander(mod);
        }

        BlockPos targetPos = containerTarget.get();

        // We're open
        if (_currentContainerType != null && ContainerType.screenHandlerMatches(_currentContainerType)) {

            // (Tuning container_menu_match, 15 Dec 2026, off: a candidate) the open menu is the target's only when the click that
            // opened it went to the target (either half of a double chest); the stock check was left commented out. a fetch from
            // a chest with item frames sat 60 s at a time for 5 minutes with a menu open and nothing taken (a round in a
            // copy of a base), read as the chest below opened by an aim 0.03 above the face's bottom edge; unproven, and the
            // round's branch had a filter fault of its own. so the mismatch is logged always, and acted on with the switch on:
            // the menu shut, its aim not used again for this container, the open counted as given up (ContainerSkip)
            Optional<BlockPos> lastInteracted = mod.getItemStorage().getLastBlockPosInteraction();
            boolean another = lastInteracted.isPresent() && mod.getWorld() != null
                    && !WorldHelper.containerKey(mod.getWorld(), lastInteracted.get()).equals(WorldHelper.containerKey(mod.getWorld(), targetPos));
            if (another && !lastInteracted.get().equals(_toldMismatch)) {
                _toldMismatch = lastInteracted.get().immutable();
                Debug.logInternal("container: the menu open is " + lastInteracted.get().toShortString() + "'s, not "
                        + targetPos.toShortString() + "'s" + (menuMatchOn() ? ": shut, another aim" : "") + " (container_menu_match)");
            }
            if (another && menuMatchOn()) {
                _toldMismatch = null;
                adris.altoclef.tasks.ClearAim.openedAnother(targetPos);
                adris.altoclef.util.helpers.ContainerSkip.gaveUp(targetPos.asLong(), mod.getWorld().getGameTime());
                StorageHelper.closeScreen();
                _open = null;
                return null;
            }
            Optional<ContainerCache> cache = mod.getItemStorage().getContainerAtPosition(targetPos);
            if (cache.isPresent()) {
                return onContainerOpenSubtask(mod, cache.get());
            }
        }

        // Get to the container
        if (mod.getChunkTracker().isChunkLoaded(targetPos)) {
            Block type = mod.getWorld().getBlockState(targetPos).getBlock();
            _currentContainerType = ContainerType.getFromBlock(type);
        }
        if (_anySide && BaseStand.on()) {
            if (_stand == null) _stand = new ContainerStand(mod);
            BlockPos click = _stand.seenHalf(targetPos);
            if (_open == null || !targetPos.equals(_openFor) || !click.equals(_openClick)) {
                _openFor = targetPos.immutable();
                _openClick = click.immutable();
                _open = new InteractWithBlockTask(click).standAt(_stand);
            }
            _stand.watch(_open);
            setDebugState("Opening container: " + targetPos.toShortString());
            return _open;
        }
        if (WorldHelper.isChest(mod, targetPos) && WorldHelper.isSolid(mod, targetPos.above()) && WorldHelper.canBreak(mod, targetPos.above())) {
            setDebugState("Clearing block above chest");
            return new DestroyBlockTask(targetPos.above());
        }
        // (pair_open_seen) a double chest by the half a stand sees here too: a fetch in an order (a boat for the water ahead, the
        // gold) opens by this way, not the pack's, and clicked the back half of the storage room's pairs
        BlockPos click = targetPos;
        if (ContainerStand.pairOpenSeenOn() && mod.getWorld() != null && WorldHelper.isChest(mod, targetPos)) {
            if (_stand == null) _stand = new ContainerStand(mod);
            click = _stand.seenHalf(targetPos);
        }
        setDebugState("Opening container: " + click.toShortString());
        return new InteractWithBlockTask(click);
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected String toHudString() {
        return "Finding a container";
    }

    @Override
    protected boolean isHudPlumbing() {
        return true;
    }

    protected abstract Optional<BlockPos> getContainerTarget();

    protected abstract Task onContainerOpenSubtask(AltoClef mod, ContainerCache containerCache);

    // Virtual
    // TODO: Interface this
    protected Task onSearchWander(AltoClef mod) {
        return new TimeoutWanderTask();
    }
}
