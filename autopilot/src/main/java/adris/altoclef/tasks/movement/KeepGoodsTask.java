package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.BotBehaviour;
import adris.altoclef.tasksystem.Task;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.Map;

// (Tuning home_keeps_goods, a fix of 1 Dec 2026, on) a walk that carries an order's goods keeps them: the goods are reserved up
// to the order's count on a level of its own for as long as the walk runs, so the movements build with whatever is held above
// it and never with the goods themselves. the walk home of a cobblestone order climbed out of its shaft on its own 64
// cobblestone, came to the bed short, went back to mine and round again, until the third try ended the order at the mine
// (box 1, 30 Nov and 1 Dec: the collect's reserve goes with its finished task, root_done_unwind)
public class KeepGoodsTask extends Task {

    private final Task _inner;
    private final Item[] _goods;
    private final int _count;
    private BotBehaviour.State _level;

    public KeepGoodsTask(Task inner, Item[] goods, int count) {
        _inner = inner;
        _goods = goods == null ? new Item[0] : goods;
        _count = count;
    }

    @Override
    protected void onStart(AltoClef mod) {
        _level = mod.getBehaviour().push();
        Map<Item, Integer> keep = new HashMap<>();
        for (Item item : _goods) {
            keep.put(item, Math.max(1, _count));
        }
        if (!keep.isEmpty()) {
            mod.getBehaviour().reserveProtectedItems(_level, keep);
        }
    }

    @Override
    protected Task onTick(AltoClef mod) {
        // (Tuning order_end_stations) the station the order's last craft or smelt put down, back in the bag before the walk
        if (adris.altoclef.tasks.misc.StationsBack.orderEndOn()) {
            Task back = adris.altoclef.tasks.misc.StationsBack.task(mod);
            if (back != null) {
                setDebugState("A station it put down, back in the bag");
                return back;
            }
        }
        // (Tuning order_end_places) once home, the blocks the buddy put into the base's box during the order, taken back
        if (adris.altoclef.tasks.misc.OwnPlacesBack.on() && _inner.isFinished(mod)) {
            Task back = adris.altoclef.tasks.misc.OwnPlacesBack.task(mod);
            if (back != null) {
                setDebugState("A block it put into the base, taken back");
                return back;
            }
        }
        // (the state of the station before stayed on for the whole walk)
        setDebugState("Home with the goods");
        return _inner;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        // only its own level, never one somebody pushed above it
        if (_level != null && mod.getBehaviour().contains(_level)) {
            if (mod.getBehaviour().isTop(_level)) {
                mod.getBehaviour().pop();
            } else {
                mod.getBehaviour().remove(_level);
            }
        }
        _level = null;
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _inner.isFinished(mod)
                && !(adris.altoclef.tasks.misc.StationsBack.orderEndOn() && adris.altoclef.tasks.misc.StationsBack.busy(mod))
                && !(adris.altoclef.tasks.misc.OwnPlacesBack.on() && adris.altoclef.tasks.misc.OwnPlacesBack.busy(mod));
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof KeepGoodsTask k && k._count == _count && java.util.Arrays.equals(k._goods, _goods)
                && k._inner.equals(_inner);
    }

    @Override
    protected String toDebugString() {
        return _inner.toString();
    }
}
