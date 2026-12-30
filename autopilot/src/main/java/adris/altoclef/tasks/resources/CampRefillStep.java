package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask;
import adris.altoclef.tasks.movement.IdleTask;
import adris.altoclef.tasks.speedrun.gamer.tasks.NetherBlockRestock;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.CampRefill;
import adris.altoclef.util.helpers.PlacedByUs;
import adris.altoclef.util.helpers.SeaStuck;
import baritone.pathing.movement.CliffAvoidance;
import baritone.utils.BlockStateInterface;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// (Tuning camp_refill; CampRefill has the numbers and why) the part of the walk to a blaze camp that goes back over its own
// bridge to firm ground, digs blocks there and hands the walk back: the bridge stands, so the way out is mostly laid
final class CampRefillStep {
    // firm ground the camp walk came over, the last of it last
    private final List<BlockPos> _firm = new ArrayList<>();
    // which of them have room on all sides
    private final java.util.Set<BlockPos> _room = new java.util.HashSet<>();
    private static final int FIRM_APART = 3;
    private static final int FIRM_KEPT = 32;
    private BlockPos _fortress;
    private int _refills;
    private boolean _over;
    // the end of the bridge the searches gave up on (the survival chain's sea stuck), till the next tick of the walk
    private BlockPos _stuckAt;
    private BlockPos _back;
    private Task _backWalk;
    private NetherBlockRestock _dig;
    private long _since;
    // ticks this step ran since _since: another chain's (a ghast's cover, a fight) are neither the walk's nor the dig's. Two digs
    // under a ghast of 34 and 14 s, most of them in cover, counted as dry (realfort-bijvul5-proef run 3, 17 Dec 2026)
    private long _ran;
    // the camp at this fortress was reached once (CampRefill.REACHED)
    private boolean _reached;
    private int _want;
    private int _stopAt;
    private int _had;
    // the bridge's end left for blocks, and the way left from it: the log says when the walk is past it
    private BlockPos _tip;
    private int _tipLeft;
    private long _tipSince;
    private boolean _dry;
    // this refill went further back after a dry dig already
    private boolean _further;
    // (camp_bank_gate) the check before the sea was made at this fortress, and the dig under way is that check's
    private boolean _gated;
    private boolean _gating;
    // (camp_bank_gate) why the check did not act, logged when the reason's kind changes or every GATE_WHY_EVERY ticks: a smoke where it
    // never acted could not tell why (realfort-bijvul7-proef, 18 Dec 2026)
    private static final long GATE_WHY_EVERY = 600;
    private String _gateWhyKind;
    private long _gateWhyAt = Long.MIN_VALUE;

    void stuck(BlockPos feet) {
        _stuckAt = feet.immutable();
    }

    boolean busy() {
        return _back != null || _dig != null;
    }

    // once after a dig that gave next to nothing: the spawner is dropped as without it
    boolean takeDry() {
        boolean dry = _dry;
        _dry = false;
        return dry;
    }

    // the step to take in place of the walk to this spawner's camp, null for the walk itself
    Task step(AltoClef mod, BlockPos spawner) {
        return step(mod, spawner, null);
    }

    // camp: where the walk goes; the check before the sea counts only a path to it
    Task step(AltoClef mod, BlockPos spawner, BlockPos camp) {
        LocalPlayer player = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        BlockPos feet = player.blockPosition();
        int spare = mod.getClientBaritone().getInventoryBehavior().spareThrowawayCount();
        if (now % 5 == 0) _over = overSea(mod, feet);
        if (busy()) _ran++;
        if (!busy()) {
            if (player.onGround() && !_over) firm(mod, feet, now);
            if (_fortress == null || Math.sqrt(_fortress.distSqr(spawner)) > CampRefill.FORTRESS) {
                _fortress = spawner.immutable();
                _refills = 0;
                _tip = null;
                _reached = false;
                _gated = false;
                _gateWhyKind = null;
            }
            if (!_reached && left(feet, spawner) <= CampRefill.REACHED) _reached = true;
            if (_tip != null && left(feet, spawner) < _tipLeft - 1) {
                log("past the old end at " + _tip.toShortString() + ", " + (now - _tipSince) / 20 + " s after it was left, " + spare + " blocks");
                _tip = null;
            }
            if (camp != null && !_gated && now % 10 == 0 && CampRefill.gateOn()) {
                Task gate = gate(mod, spawner, camp, feet, spare, now);
                if (gate != null) return gate;
            }
            boolean stuck = _stuckAt != null;
            BlockPos tip = stuck ? _stuckAt : feet;
            _stuckAt = null;
            int left = left(tip, spawner);
            if (_firm.isEmpty() || !CampRefill.due(_over, stuck, spare, left, tip.getY() - spawner.getY(), _refills, _reached)) return null;
            _refills++;
            _want = CampRefill.want(left);
            _had = spare;
            _tip = tip.immutable();
            _tipLeft = left;
            _tipSince = now;
            clock(now);
            _further = false;
            _gating = false;
            _back = inland(CampRefill.INLAND);
            if (_back == null) _back = _firm.get(0);
            _backWalk = new GetWithinRangeOfBlockTask(_back, 2);
            log(spare + " blocks at " + tip.toShortString() + (stuck ? ", no way on over the lava sea" : " on the bridge") + " and " + left
                    + " to go to the spawner at " + spawner.toShortString() + ": back to firm ground at " + _back.toShortString() + " for " + _want
                    + " (refill " + _refills + " of " + CampRefill.MAX + ")");
        }
        if (_back != null) {
            if (feet.closerThan(_back, 3) && !_over) {
                _back = null;
                _backWalk = null;
                clock(now);
                _dig = new NetherBlockRestock(CampRefill.BAND, true);
                // (the dig counts every placeable block in the bag, the walk only those no recipe keeps)
                _stopAt = _want + Math.max(0, NetherBlockRestock.heldThrowaways(mod) - spare);
            } else if (_ran > CampRefill.BACK_TICKS) {
                log("not back at " + _back.toShortString() + " in " + CampRefill.BACK_TICKS / 20 + " s, the walk goes on as it is");
                _back = null;
                _backWalk = null;
                return null;
            } else {
                // (near enough, but on the bridge's last cell over the sea: onto the place itself. The walk was done there and the
                // dig waited for ground, 28 s and the whole refill, realfort-bijvul5-proef run 3)
                if (_over && feet.closerThan(_back, 3) && !(_backWalk instanceof GetToBlockTask)) _backWalk = new GetToBlockTask(_back);
                return _backWalk;
            }
        }
        Task dig = _dig.tick(mod, _stopAt, _stopAt, _ran / 20.0);
        if (dig != null) return dig;
        // (nothing to dig in view for a moment: the wait for more, not a walk back onto the bridge)
        if (_dig.isActive()) return new IdleTask();
        _dig = null;
        _dry = spare - _had < CampRefill.DRY && spare < _want;
        BlockPos further = _dry && !_further ? inland(CampRefill.FURTHER) : null;
        if (further != null) {
            _further = true;
            _dry = false;
            log(_had + " to " + spare + " blocks in " + (now - _since) / 20 + " s at " + feet.toShortString() + ", a dry dig: further back at "
                    + further.toShortString());
            clock(now);
            _back = further;
            _backWalk = new GetWithinRangeOfBlockTask(_back, 2);
            return _backWalk;
        }
        log(_had + " to " + spare + " blocks in " + (now - _since) / 20 + " s (" + _ran / 20 + " s of digging) at " + feet.toShortString()
                + (_dry ? ", a dry dig" : ", on to the camp again") + (_gating ? " (the check before the sea)" : ""));
        // (a camp that was reached is not dropped for a dry dig: its own clocks say when it gives nothing; nor one whose check
        // before the sea dug little: the bridge is not begun, and the refill on it still can)
        if (_reached || _gating) _dry = false;
        _gating = false;
        return null;
    }

    // (camp_bank_gate) the check before the sea: with the feet on firm ground and the walk's path to the camp placing more than
    // the bag holds and some spare, the difference is dug here (or a little back from the shore) before the bridge begins
    private Task gate(AltoClef mod, BlockPos spawner, BlockPos camp, BlockPos feet, int spare, long now) {
        if (!mod.getPlayer().onGround() || _over || mod.getPlayer().isInLava()) {
            return gateWhy(now, "ground", "not on firm ground (" + (_over ? "over the sea" : mod.getPlayer().isInLava() ? "in lava" : "in the air")
                    + ") at " + feet.toShortString() + ", " + spare + " blocks");
        }
        String[] why = new String[1];
        int[] ahead = ahead(mod, camp, why);
        // (a walk that begins high over the spawner with no path yet: whether its bridge ends too high is not known, and the camp's
        // own height stood for it, so 49 s went into blocks for a bridge that ended 19 over the spawner, realfort-brug.B run 2)
        // (Tuning camp_gate_other_goal, a fix of 27 Dec 2026, on) nor does a path still under way to another goal say it: the straight
        // count of 153 stood for the bridge and 95 blocks were dug that no bridge took (realfort-nachtanker23 run 5)
        if (ahead == null && (mod.getClientBaritone().getPathingBehavior().getCurrent() == null
                || why[0] != null && why[0].startsWith(OTHER_GOAL) && adris.altoclef.util.helpers.Tuning.get("camp_gate_other_goal", 0) > 0)
                && CampRefill.gateWaits(feet.getY() - spawner.getY())) {
            return gateWhy(now, "path", "no path yet at " + feet.toShortString() + ", " + (feet.getY() - spawner.getY())
                    + " over the spawner at " + spawner.toShortString() + ": the check waits for one");
        }
        // the crossing read off the ground, as the path's segments see only a few blocks of it
        int ground = CampRefill.crossing(CliffAvoidance.of(new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true)),
                feet.getX(), feet.getY(), feet.getZ(), camp.getX(), camp.getY(), camp.getZ());
        int places = Math.max(ground, ahead == null ? 0 : ahead[0]);
        int tipOver = ahead == null ? camp.getY() - spawner.getY() : ahead[1] - spawner.getY();
        String count = "the ground " + ground + ", the path's segments " + (ahead == null ? "none (" + why[0] + ")" : String.valueOf(ahead[0]));
        if (!CampRefill.gate(true, spare, places, tipOver, _refills, _gated, _reached)) {
            return gateWhy(now, places <= 0 ? "none" : "rule", "the rule says no at " + feet.toShortString() + ": " + spare
                    + " blocks in the bag, " + places + " to place (" + count + "), the end " + tipOver + " over the spawner at "
                    + spawner.toShortString() + " (too high over " + CampRefill.TOO_HIGH + "), refills " + _refills + ", reached " + _reached);
        }
        BlockPos last = _firm.isEmpty() ? null : _firm.get(_firm.size() - 1);
        boolean here = last != null && last.closerThan(feet, 3) && _room.contains(last);
        // (Tuning camp_gate_across, a fault fix of 30 Dec 2026, on) the place to dig is back over the sea: the shore said no with 95
        // blocks or more, the bridge took them, and on the far land's edge, with no room there, the last place with room was the shore
        // 57 back. 5 of 7 refills at one fortress went back like that, 88 to 181 s each. Not now: the first ground with room on this side
        int place = here || _firm.isEmpty() ? -1 : inlandAt(CampRefill.INLAND);
        if (place >= 0 && adris.altoclef.util.helpers.Tuning.get("camp_gate_across", 0) > 0) {
            BlockPos back = _firm.get(place);
            int sea = CampRefill.sea(CliffAvoidance.of(new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true)),
                    feet.getX(), feet.getY(), feet.getZ(), back.getX(), back.getY(), back.getZ());
            if (CampRefill.across(sea)) {
                return gateWhy(now, "across", "the ground for the dig at " + back.toShortString() + " is back over " + sea + " blocks of sea from "
                        + feet.toShortString() + ": on till there is room on this side, " + spare + " blocks in the bag, " + places
                        + " to place (camp_gate_across)");
            }
        }
        _gateWhyKind = null;
        _gated = true;
        _gating = true;
        _want = CampRefill.want(places);
        _had = spare;
        _tip = null;
        clock(now);
        // (no step further back after a dry dig here: the walk goes on, and the refill on the bridge is still there)
        _further = true;
        _back = here || _firm.isEmpty() ? feet.immutable() : inland(CampRefill.INLAND);
        if (_back == null) _back = feet.immutable();
        _backWalk = new GetWithinRangeOfBlockTask(_back, 2);
        log("the check before the sea: " + spare + " blocks in the bag, the way to the camp at " + camp.toShortString() + " places "
                + places + " more (" + count + "; the end " + tipOver + " over the spawner at " + spawner.toShortString() + "): dig to " + _want + " at "
                + _back.toShortString() + (here ? ", here" : "") + " first");
        return _backWalk;
    }

    // the blocks the current path and the next one planned will still place on the way to the camp, and the height the last of them
    // puts the feet at; null when the pathing walks elsewhere or places nothing
    private Task gateWhy(long now, String kind, String text) {
        if (!kind.equals(_gateWhyKind) || now - _gateWhyAt >= GATE_WHY_EVERY) {
            _gateWhyKind = kind;
            _gateWhyAt = now;
            log("the check before the sea, not now: " + text);
        }
        return null;
    }

    private static final String OTHER_GOAL = "the path's goal";

    private static int[] ahead(AltoClef mod, BlockPos camp, String[] why) {
        baritone.behavior.PathingBehavior pathing = mod.getClientBaritone().getPathingBehavior();
        baritone.pathing.path.PathExecutor current = pathing.getCurrent();
        if (current == null || current.getPath() == null) {
            why[0] = "no path under way";
            return null;
        }
        if (!current.getPath().getGoal().isInGoal(camp)) {
            why[0] = OTHER_GOAL + " (" + current.getPath().getGoal() + ") does not hold the camp " + camp.toShortString();
            return null;
        }
        BlockStateInterface bsi = new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true);
        java.util.Set<BlockPos> place = new java.util.HashSet<>();
        int[] lastY = {Integer.MIN_VALUE};
        count(current.getPath(), Math.max(0, current.getPosition()), bsi, place, lastY);
        baritone.pathing.path.PathExecutor next = pathing.getNext();
        if (next != null && next.getPath() != null) count(next.getPath(), 0, bsi, place, lastY);
        if (place.isEmpty()) {
            why[0] = "the path places nothing (" + (next != null && next.getPath() != null ? "with" : "no") + " next path)";
            return null;
        }
        return new int[]{place.size(), lastY[0] + 1};
    }

    private static void count(baritone.api.pathing.calc.IPath path, int from, BlockStateInterface bsi, java.util.Set<BlockPos> place, int[] lastY) {
        java.util.List<baritone.api.pathing.movement.IMovement> movements = path.movements();
        for (int i = from; i < movements.size(); i++) {
            if (!(movements.get(i) instanceof baritone.pathing.movement.Movement movement)) continue;
            for (BlockPos p : movement.toPlace(bsi)) {
                if (place.add(p.immutable())) lastY[0] = p.getY();
            }
        }
    }

    private void clock(long now) {
        _since = now;
        _ran = 0;
    }

    // some way in from the shore's edge, over the ground the walk came
    private int inlandAt(int apart) {
        BlockPos last = _firm.get(_firm.size() - 1);
        boolean[] room = new boolean[_firm.size()];
        for (int k = 0; k < room.length; k++) room[k] = _room.contains(_firm.get(k));
        return CampRefill.inland(_firm.stream().mapToDouble(p -> Math.sqrt(p.distSqr(last))).toArray(), room, apart);
    }

    private BlockPos inland(int apart) {
        int i = inlandAt(apart);
        if (i < 0) return null;
        log("ground for the dig at " + _firm.get(i).toShortString() + (_room.contains(_firm.get(i)) ? ", room on all sides" : ", near a drop, none with room known")
                + " (" + _room.size() + " of " + _firm.size() + " places with room)");
        return _firm.get(i);
    }

    // natural ground, no block of the buddy's own and no fortress floor
    private void firm(AltoClef mod, BlockPos feet, long now) {
        if (!_firm.isEmpty() && _firm.get(_firm.size() - 1).closerThan(feet, FIRM_APART)) return;
        BlockPos floor = feet.below();
        BlockState state = mod.getWorld().getBlockState(floor);
        if (!state.isSolid() || state.is(Blocks.NETHER_BRICKS)
                || PlacedByUs.GLOBAL.recentWithin(floor.getX(), floor.getY(), floor.getZ(), now, PlacedByUs.KEEP_TICKS)) return;
        _firm.add(feet.immutable());
        if (adris.altoclef.util.helpers.GhastCover.safeGround(adris.altoclef.util.helpers.GhastCover.walkCells(mod),
                adris.altoclef.util.helpers.SafeStand.cells(mod.getWorld()), feet.getX(), feet.getY(), feet.getZ())) _room.add(feet.immutable());
        if (_firm.size() > FIRM_KEPT) _room.remove(_firm.remove(0));
    }

    // (CampSide) on the ground, and no bridge or tip over the sea
    static boolean firm(AltoClef mod, BlockPos feet) {
        return mod.getPlayer().onGround() && !mod.getPlayer().isInLava() && !overSea(mod, feet);
    }

    private static boolean overSea(AltoClef mod, BlockPos feet) {
        if (!mod.getPlayer().onGround() || mod.getPlayer().isInLava()) return false;
        CliffAvoidance.Cells cells = CliffAvoidance.of(new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        boolean fortress = CliffAvoidance.onFortressBricks(mod.getWorld().getBlockState(feet.below()));
        return SeaStuck.overSea(cells, fortress, feet.getX(), feet.getY(), feet.getZ());
    }

    private static int left(BlockPos from, BlockPos to) {
        return CampRefill.left(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
    }

    private static void log(String line) {
        Debug.logInternal(CampRefill.SWITCH + ": " + line);
    }
}
