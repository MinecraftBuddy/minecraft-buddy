package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.speedrun.gamer.tasks.CornerWallTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.RimFirm;
import adris.altoclef.util.helpers.SafeStand;
import baritone.api.utils.input.Input;
import baritone.pathing.movement.CliffAvoidance;
import baritone.utils.BlockStateInterface;
import baritone.utils.EdgeSettle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

// (Tuning rim_retreat_firm, RimFirm, a fix of 29 Nov 2026, on) blocks on the drop side of a rim stand until no ordinary hit from
// it throws the body into lava or a fall that hurts (SafeStand): the cell beside the feet the worst knock goes through first,
// on a floor put in first when it has none (RimFirm.guardCells). the click is CornerWallTask's (MobDefenseChain.placeCell's):
// sneak, the block in hand, the look on a face in reach and in sight, a ray along that look, then the use. a cell under the
// drop-side cell whose one face is the stand block's own side is reached as a player bridges: sneak, which keeps the body on
// the block, and a lean out over that side until the face is in sight, LEAN_TICKS at most. the walk back from a rim
// (RimRetreat) hands this the stand when neither the walk nor a step to firm ground near by found a path. it ends with the
// stand safe, or with nothing more it can do (failed): MAX_BLOCKS in, no block in the bag, no cell with a face to click,
// CAP_TICKS, the feet off the stand
public class RimGuardTask extends Task {
    static final int MAX_BLOCKS = 10;
    static final long CELL_TICKS = 20;
    static final long LEAN_TICKS = 30;
    static final long CAP_TICKS = 400;
    // the centre this far from the stand's centre is off it (a lean goes about 0.8 out)
    static final double OFF_STAND = 1.2;

    private final BlockPos _stand;
    private final Object _keys = new Object();
    private final Object _moveKeys = new Object();
    private final Set<BlockPos> _skipped = new HashSet<>();
    private BlockPos _cell;
    private long _cellSince;
    private long _since = Long.MIN_VALUE;
    private int _placed;
    private boolean _done;
    private boolean _failed;

    // the feet's cell to guard
    public RimGuardTask(BlockPos feet) {
        _stand = feet.immutable();
    }

    public boolean failed() {
        return _failed;
    }

    public BlockPos stand() {
        return _stand;
    }

    @Override
    protected void onStart(AltoClef mod) {
        _since = Long.MIN_VALUE;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (_done || _failed) return null;
        LocalPlayer player = mod.getPlayer();
        Level level = mod.getWorld();
        long now = level.getGameTime();
        if (_since == Long.MIN_VALUE || now < _since) _since = now;
        if (Math.hypot(player.getX() - (_stand.getX() + 0.5), player.getZ() - (_stand.getZ() + 0.5)) > OFF_STAND
                || Math.abs(player.getY() - _stand.getY()) > 0.6) {
            return end(mod, true, "the feet left the stand");
        }
        // a knock under way: wait for the landing (the feet off the stand's height; pinned to an edge on sneak, onGround reads
        // false with the feet still on it, EdgeSettle)
        if (!player.onGround() && Math.abs(player.getY() - _stand.getY()) > 1e-3) {
            letGoOfMove(mod);
            return null;
        }
        CliffAvoidance.Cells cells = CliffAvoidance.of(new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        if (!SafeStand.unsafe(cells, _stand.getX(), _stand.getY(), _stand.getZ())) {
            return end(mod, false, "no hit from the stand ends in lava or a fall now");
        }
        if (_placed >= MAX_BLOCKS) return end(mod, true, MAX_BLOCKS + " blocks in and the stand still over the drop");
        if (now - _since > CAP_TICKS) return end(mod, true, "out of time");
        if (CornerWallTask.wallItems(mod).length == 0) return end(mod, true, "no block in the bag to put in");
        // the cell under way took its block: the next
        if (_cell != null && !level.getBlockState(_cell).getCollisionShape(level, _cell).isEmpty()) {
            _placed++;
            _cell = null;
        }
        if (_cell != null && now - _cellSince > CELL_TICKS + LEAN_TICKS) {
            _skipped.add(_cell);
            _cell = null;
        }
        if (_cell == null) {
            for (int[] c : RimFirm.guardCells(cells, _stand.getX(), _stand.getY(), _stand.getZ())) {
                BlockPos pos = new BlockPos(c[0], c[1], c[2]);
                if (_skipped.contains(pos) || !takes(level, pos, player)) continue;
                _cell = pos;
                _cellSince = now;
                break;
            }
            if (_cell == null) return end(mod, true, "no cell on the drop side takes a block");
        }
        // the body in the cell (off the stand's middle, or still leaning over the floor just put in): back to the middle first,
        // on sneak
        if (player.getBoundingBox().intersects(new AABB(_cell))) {
            mod.getInputControls().hold(Input.SNEAK, _keys);
            mod.getClientBaritone().getPathingBehavior().requestPause();
            move(mod, EdgeSettle.keysToward(player.getYRot(), _stand.getX() + 0.5 - player.getX(), _stand.getZ() + 0.5 - player.getZ()));
            setDebugState("Back to the middle of the stand for the block at " + _cell.toShortString());
            return null;
        }
        if (CornerWallTask.support(level, player, _cell, CornerWallTask.BESIDE_SUPPORT) != null) {
            letGoOfMove(mod);
            mod.getClientBaritone().getPathingBehavior().requestPause();
            CornerWallTask.click(mod, player, level, _cell, CornerWallTask.BESIDE_SUPPORT, _keys);
            setDebugState("A block on the drop side at " + _cell.toShortString());
            return null;
        }
        Direction side = leanSide(_cell);
        if (side != null && now - _cellSince <= LEAN_TICKS) {
            // sneak first: the edge holds the body only with it down
            mod.getInputControls().hold(Input.SNEAK, _keys);
            mod.getClientBaritone().getPathingBehavior().requestPause();
            BlockPos block = _stand.below();
            LookHelper.lookAt(mod, Vec3.atCenterOf(block).add(side.getStepX() * 0.5, 0, side.getStepZ() * 0.5));
            move(mod, EdgeSettle.keysToward(player.getYRot(), side.getStepX(), side.getStepZ()));
            setDebugState("Leaning out to put a floor in at " + _cell.toShortString());
            return null;
        }
        letGoOfMove(mod);
        _skipped.add(_cell);
        _cell = null;
        return null;
    }

    // the side of the stand block the cell is on, when it is the cell beside that block at its height (its one face to click
    // is the stand block's side); else null
    private Direction leanSide(BlockPos cell) {
        BlockPos block = _stand.below();
        if (cell.getY() != block.getY()) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (block.relative(d).equals(cell)) return d;
        }
        return null;
    }

    // a cell a block can go in: replaceable (air, a plant, a fluid) and no mob in it (the buddy's own body steps out first)
    private static boolean takes(Level level, BlockPos cell, LocalPlayer player) {
        return level.getBlockState(cell).canBeReplaced()
                && level.getEntitiesOfClass(LivingEntity.class, new AABB(cell), e -> e != player && e.isAlive()).isEmpty();
    }

    // these walk keys down, the others up
    private void move(AltoClef mod, EdgeSettle.Keys keys) {
        letGoOfMove(mod);
        if (keys.forward()) mod.getInputControls().hold(Input.MOVE_FORWARD, _moveKeys);
        if (keys.back()) mod.getInputControls().hold(Input.MOVE_BACK, _moveKeys);
        if (keys.left()) mod.getInputControls().hold(Input.MOVE_LEFT, _moveKeys);
        if (keys.right()) mod.getInputControls().hold(Input.MOVE_RIGHT, _moveKeys);
    }

    private void letGoOfMove(AltoClef mod) {
        mod.getInputControls().releaseOwnedBy(_moveKeys);
    }

    private Task end(AltoClef mod, boolean failed, String why) {
        if (failed) _failed = true;
        else _done = true;
        letGoOfMove(mod);
        mod.getInputControls().releaseOwnedBy(_keys);
        Debug.logInternal("rim guard at " + _stand.toShortString() + ": " + _placed + " blocks in, " + why + " (rim_retreat_firm)");
        return null;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getInputControls().releaseOwnedBy(_moveKeys);
        mod.getInputControls().releaseOwnedBy(_keys);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _done || _failed;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof RimGuardTask task && task._stand.equals(_stand);
    }

    @Override
    protected String toDebugString() {
        return "Blocks on the drop side of " + _stand.toShortString();
    }

    @Override
    protected String toHudString() {
        return "Walling the rim's drop side";
    }
}
