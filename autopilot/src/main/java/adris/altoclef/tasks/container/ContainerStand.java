package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.ClearAim;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.util.helpers.BaseStand;
import adris.altoclef.util.helpers.ClearClick;
import baritone.api.BaritoneAPI;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalTwoBlocks;
import baritone.api.utils.RayTraceUtils;
import baritone.pathing.movement.MovementHelper;
import baritone.utils.BlockStateInterface;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * (Tuning base_open_any_side) The walk to a container of the base ends where a player stands to open it (BaseStand): the goal
 * is any of the nearest stands, worked out from the world when the walk begins and again every five seconds. The rays go as
 * the click's own does (Baritone's reachable: the shape's middle, then the middle of each face, a block outline ray from the
 * eye that must meet the container first), from the middle of the stand's cell, within the reach less a margin, as the feet
 * may end anywhere in the cell. (Tuning container_click_clear) With an item frame, a painting or an armour stand round the
 * container, a ray counts only when it passes them, to the middle of the shape or of a face, or else to any other point of
 * the faces (ClearClick); the stands with a point steady by ClearClick.STEADY's widest bar first, then the next, then any
 * (a fix of 29 Nov 2026: the nearest stands of the bottom row's framed chests saw them clear by a hair only, and the clicks
 * missed). A stand the buddy stood in for two seconds and could not click from is left out from then on.
 * With no stand at all the stock goal is the fallback: the cell on top of the container.
 */
public final class ContainerStand implements Function<BlockPos, Goal> {
    // the nearest stands the goal holds: Baritone's composite goal costs one heuristic per goal and node
    static final int MAX = 24;
    private static final long AGAIN_TICKS = 5 * 20;
    private static final long STUCK_TICKS = 2 * 20;
    // under the reach: the feet end anywhere in the stand's cell, up to half a block off its middle each way
    static final double MARGIN = 0.6;

    private final AltoClef _mod;
    private final Set<BlockPos> _bad = new HashSet<>();
    private BlockPos _for;
    private Goal _goal;
    private List<BaseStand.Stand> _stands = List.of();
    private long _at = Long.MIN_VALUE;
    private BlockPos _stuckAt;
    private long _stuckSince;

    public ContainerStand(AltoClef mod) {
        _mod = mod;
    }

    @Override
    public Goal apply(BlockPos target) {
        long now = _mod.getWorld().getGameTime();
        if (_goal == null || !target.equals(_for) || now - _at >= AGAIN_TICKS) {
            _for = target.immutable();
            _at = now;
            _stands = find(target);
            if (_stands.isEmpty()) {
                _goal = new GoalTwoBlocks(target.above());
            } else {
                Goal[] goals = new Goal[_stands.size()];
                for (int i = 0; i < goals.length; i++) goals[i] = new GoalBlock(_stands.get(i).x(), _stands.get(i).y(), _stands.get(i).z());
                _goal = new GoalComposite(goals);
            }
        }
        return _goal;
    }

    // (Tuning pair_open_seen, a fix of 16 Dec 2026, on) the half of a double chest some stand sees: either half opens the pair.
    // the container memory names a pair by its left half, and in a storage room that was the back half, its faces against
    // other chests, planks, stairs and air under fences: no stand in the room saw it, the walk fell back to the lid, and the
    // boat and gold chests were given up in every pack (realfort-tcbasis5-proef), the give-way's digging under the floor
    // after them. the half whose nearest stand is nearer the buddy by SWAP_GAIN or more (none at all: infinitely far); again each
    // AGAIN_TICKS. the back half had stands, but behind the wall: a 47-step walk round the outside the pather never found
    // (realfort-kist-proef, the first build kept the back half while any stand saw it)
    static final double SWAP_GAIN = 1.5;
    private BlockPos _halfFor, _half;
    private long _halfAt = Long.MIN_VALUE;

    static boolean pairOpenSeenOn() {
        return adris.altoclef.util.helpers.Tuning.get("pair_open_seen", 0) > 0;
    }

    /**
     * The block to click to open the container at target: target, or the other half of its double chest that a stand sees;
     * (Tuning pair_give_up_other) the other half when the picked one is given up on or banned as out of reach and it is not.
     */
    public BlockPos seenHalf(BlockPos target) {
        BlockPos pick = standHalf(target);
        Level level = _mod.getWorld();
        if (!pairOpenSeenOn() || !adris.altoclef.util.helpers.ContainerSkip.pairOtherOn() || level == null) return pick;
        BlockPos other = pick.equals(target) ? adris.altoclef.util.helpers.WorldHelper.doubleChestPartner(level, target) : target;
        if (other == null || !skipsHalf(pick) || skipsHalf(other)) return pick;
        if (!other.equals(_otherTold)) {
            _otherTold = other.immutable();
            Debug.logInternal("container: " + pick.toShortString() + " given up on or out of reach, its other half "
                    + other.toShortString() + " is clicked (pair_give_up_other)");
        }
        return other;
    }

    private BlockPos _otherTold;

    private boolean skipsHalf(BlockPos pos) {
        long now = _mod.getWorld().getGameTime();
        return adris.altoclef.util.helpers.ContainerSkip.skips(pos.asLong(), now, _mod.getBlockTracker().unreachable(pos))
                || adris.altoclef.util.helpers.ContainerSkip.gaveUpLately(pos.asLong(), now);
    }

    // the half a stand sees, by the stands' distance (pair_open_seen)
    private BlockPos standHalf(BlockPos target) {
        Level level = _mod.getWorld();
        if (!pairOpenSeenOn() || level == null || _mod.getPlayer() == null) return target;
        BlockPos other = adris.altoclef.util.helpers.WorldHelper.doubleChestPartner(level, target);
        if (other == null) return target;
        long now = level.getGameTime();
        if (_half != null && target.equals(_halfFor) && now - _halfAt < AGAIN_TICKS && now >= _halfAt) return _half;
        _halfFor = target.immutable();
        _halfAt = now;
        BlockPos pick = target;
        double own = nearest(find(target)), its = nearest(find(other));
        if (swap(own, its)) {
            pick = other;
            Debug.logInternal("container: " + target.toShortString() + "'s nearest stand " + (Double.isInfinite(own) ? "none" : String.format("%.1f", own))
                    + " away, its other half " + other.toShortString() + "'s " + String.format("%.1f", its) + ": that half is clicked (pair_open_seen)");
        }
        _half = pick;
        return pick;
    }

    private static double nearest(List<BaseStand.Stand> stands) {
        return stands.isEmpty() ? Double.POSITIVE_INFINITY : stands.get(0).away();
    }

    // the other half's nearest stand is nearer by SWAP_GAIN or more; with none for either, the target stays
    static boolean swap(double own, double other) {
        return !Double.isInfinite(other) && other + SWAP_GAIN <= own;
    }

    /** The stands found last, nearest first; empty before the first walk or with none. */
    public List<BaseStand.Stand> stands() {
        return _stands;
    }

    /**
     * Each tick of the walk: a stand the buddy stands in, not walking, with the click out of reach for STUCK_TICKS, is left out
     * and the goal worked out again.
     */
    public void watch(InteractWithBlockTask click) {
        LocalPlayer p = _mod.getPlayer();
        if (p == null || _for == null) return;
        BlockPos feet = p.blockPosition();
        boolean standing = _stands.stream().anyMatch(s -> s.x() == feet.getX() && s.y() == feet.getY() && s.z() == feet.getZ());
        if (!standing || click.getClickStatus() != InteractWithBlockTask.ClickResponse.CANT_REACH
                || _mod.getClientBaritone().getPathingBehavior().isPathing()) {
            _stuckAt = null;
            return;
        }
        long now = _mod.getWorld().getGameTime();
        if (!feet.equals(_stuckAt)) {
            _stuckAt = feet.immutable();
            _stuckSince = now;
            return;
        }
        if (now - _stuckSince < STUCK_TICKS) return;
        _bad.add(_stuckAt);
        Debug.logInternal("container stand: no click from " + _stuckAt.toShortString() + " to " + _for.toShortString()
                + ", that stand left out");
        _stuckAt = null;
        _goal = null;
    }

    private List<BaseStand.Stand> find(BlockPos target) {
        LocalPlayer p = _mod.getPlayer();
        Level level = _mod.getWorld();
        double reach = Math.min(BaritoneAPI.getSettings().blockReachDistance.value, p.blockInteractionRange()) - MARGIN;
        BlockStateInterface bsi = new BlockStateInterface(_mod.getClientBaritone().getPlayerContext());
        BlockState state = level.getBlockState(target);
        VoxelShape shape = state.getShape(level, target);
        AABB box = (shape.isEmpty() ? Shapes.block() : shape).bounds().move(target);
        Vec3[] aims = aims(box);
        // (Tuning container_click_clear) the frames, paintings and armour stands round the container: a stand's ray to a face must
        // pass them, and a face's middle covered by one is looked past for another point of the faces (ClearClick). only what
        // hangs or stands still: a mob in the way at this moment walks off before the click
        List<AABB> fixtures = ClearClick.on() ? fixtures(level, p, box.inflate(reach + 1.0)) : List.of();
        // (container_click_clear) with fixtures in the way, the stands whose steadiest point is steady at ClearClick.STEADY's
        // widest first, then at the next, then any with a point clear by a hair: a stand where the click has room to spare
        // beats a nearer one where it has none. each cell's steadiness is worked out once (need[0] is the pass's bar)
        double[] need = {ClearClick.STEADY[0]};
        java.util.Map<BlockPos, Double> steadiness = new java.util.HashMap<>();
        java.util.List<Vec3> candidates = new java.util.ArrayList<>(java.util.Arrays.asList(aims));
        BaseStand.Cells cells = new BaseStand.Cells() {
            @Override
            public boolean standable(int x, int y, int z) {
                BlockPos at = new BlockPos(x, y, z);
                if (_bad.contains(at) || !level.isLoaded(at)) return false;
                return MovementHelper.canWalkOn(bsi, x, y - 1, z) && MovementHelper.canWalkThrough(bsi, x, y, z)
                        && MovementHelper.canWalkThrough(bsi, x, y + 1, z) && noFire(level, at) && noFire(level, at.above());
            }

            @Override
            public boolean sees(int x, int y, int z) {
                Vec3 eye = new Vec3(x + 0.5, y + BaseStand.EYE, z + 0.5);
                AABB between = ClearAim.span(eye, box).inflate(ClearClick.MARGIN);
                List<AABB> inWay = fixtures.isEmpty() ? fixtures : fixtures.stream().filter(f -> f.intersects(between)).toList();
                if (inWay.isEmpty()) {
                    for (Vec3 aim : aims) {
                        if (meets(level, p, target, eye, aim, reach) != null) return true;
                    }
                    return false;
                }
                double steady = steadiness.computeIfAbsent(new BlockPos(x, y, z), at -> {
                    List<Vec3> pts = new java.util.ArrayList<>(candidates);
                    pts.addAll(ClearClick.points(box, eye));
                    return ClearClick.steadiness(eye, pts, aim -> meets(level, p, target, eye, aim, reach), inWay, reach);
                });
                return steady >= need[0];
            }
        };
        Vec3 from = p.position();
        List<BaseStand.Stand> stands = BaseStand.stands(target.getX(), target.getY(), target.getZ(), reach, cells, from.x, from.y, from.z, MAX);
        if (fixtures.isEmpty()) return stands;
        for (int i = 1; i <= ClearClick.STEADY.length && stands.isEmpty(); i++) {
            need[0] = i < ClearClick.STEADY.length ? ClearClick.STEADY[i] : 0;
            stands = BaseStand.stands(target.getX(), target.getY(), target.getZ(), reach, cells, from.x, from.y, from.z, MAX);
        }
        return stands;
    }

    // where a block outline ray from the eye toward aim meets the target first, within reach; null when it meets another block
    // first or nothing
    private static Vec3 meets(Level level, LocalPlayer p, BlockPos target, Vec3 eye, Vec3 aim, double reach) {
        Vec3 dir = aim.subtract(eye);
        if (dir.lengthSqr() < 1.0E-6) return null;
        Vec3 end = eye.add(dir.normalize().scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, RayTraceUtils.fluidHandling, p));
        if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(target) && hit.getLocation().distanceTo(eye) <= reach) {
            return hit.getLocation();
        }
        return null;
    }

    // (container_click_clear) the boxes of what hangs or stands still round the container and catches a click: item frames,
    // paintings and the other hanging things, armour stands
    private static List<AABB> fixtures(Level level, LocalPlayer p, AABB area) {
        List<AABB> out = new java.util.ArrayList<>();
        for (Entity e : level.getEntities(p, area, x -> !x.isSpectator() && x.isPickable() && (x instanceof HangingEntity || x instanceof ArmorStand))) {
            out.add(e.getBoundingBox().inflate(e.getPickRadius()));
        }
        return out;
    }

    private static boolean noFire(Level level, BlockPos at) {
        return !(level.getBlockState(at).getBlock() instanceof BaseFireBlock);
    }

    // where the click aims, as Baritone's reachable does: the middle of the shape, then the middle of each of its faces
    static Vec3[] aims(AABB box) {
        Vec3 c = box.getCenter();
        return new Vec3[]{c,
                new Vec3(c.x, box.minY, c.z), new Vec3(c.x, box.maxY, c.z),
                new Vec3(c.x, c.y, box.minZ), new Vec3(c.x, c.y, box.maxZ),
                new Vec3(box.minX, c.y, c.z), new Vec3(box.maxX, c.y, c.z)};
    }
}
