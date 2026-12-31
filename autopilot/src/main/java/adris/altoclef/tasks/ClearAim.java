package adris.altoclef.tasks;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.trackers.storage.ContainerType;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.ClearClick;
import adris.altoclef.util.helpers.LookHelper;
import baritone.api.utils.IPlayerContext;
import baritone.api.utils.RayTraceUtils;
import baritone.api.utils.Rotation;
import baritone.api.utils.RotationUtils;
import baritone.api.utils.input.Input;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * (Tuning container_click_clear, a fix of 29 Nov 2026, on) The aim of a click that opens a container, clear of the entities in
 * front of it (ClearClick): while nothing pickable stands between the eye and the container the stock reach is used as it was;
 * with an item frame, a painting, an armour stand or a mob there, the turn to a point of the container's faces whose crosshair
 * (the turn as the aim processor will give it, a block outline ray from the eye) meets the container first and passes no
 * entity, within reach, the least turn first; none from here, and the click is out of reach (the walk goes on, a stand of the
 * base's walk is left out after two seconds, ContainerStand). The click itself waits while the game's own crosshair is on an
 * entity or on nothing, and after OFF_TICKS such ticks that point is left out.
 */
public final class ClearAim {
    // a point found is kept this many ticks while the eye stays within MOVED of where it was found, then searched again
    static final int KEEP_TICKS = 10;
    static final double MOVED = 0.05;
    // ticks the game's crosshair may sit off the container with Baritone's ray on it before the point is left out
    static final int OFF_TICKS = 3;
    // after a search that found no point, the next one waits this many ticks
    static final int NONE_TICKS = 4;
    // how near a left-out point may come to a new one (they are the same point)
    private static final double SAME = 0.004;

    private BlockPos _for;
    private Vec3 _point, _eyeAt;
    private long _foundAt, _noneAt = Long.MIN_VALUE;
    private boolean _stockBad, _stockWrong, _entitiesNear, _toldNone, _toldAim, _toldOff;
    private int _off;
    private final List<Vec3> _bad = new ArrayList<>();

    // (Tuning container_menu_match) the last aim given out, by the click task of any container (game thread), and the aims
    // that opened another container's menu, per container: a new search for the same container leaves them out (only with the
    // switch on). a point 0.03 above the face's bottom edge was read as opening the chest below it (a round in a copy of a base,
    // 15 Dec 2026; unproven)
    private static BlockPos _lastAimFor;
    private static Vec3 _lastAimPoint;
    private static final java.util.Map<BlockPos, List<Vec3>> WRONG = new java.util.HashMap<>();
    private static final java.util.Set<BlockPos> WRONG_STOCK = new java.util.HashSet<>();

    /** The menu that opened after a click on target belongs to another container: the aim that made it is not used again. */
    public static void openedAnother(BlockPos target) {
        if (target == null || !target.equals(_lastAimFor)) return;
        if (_lastAimPoint == null) WRONG_STOCK.add(target.immutable());
        else WRONG.computeIfAbsent(target.immutable(), k -> new ArrayList<>()).add(_lastAimPoint);
    }

    /** How many containers have an aim known wrong (RunMemory). */
    public static int wrongSize() {
        return WRONG.size() + WRONG_STOCK.size();
    }

    /** A new world or a new run: no aim is known wrong. */
    public static void forgetWrong() {
        WRONG.clear();
        WRONG_STOCK.clear();
        _lastAimFor = null;
        _lastAimPoint = null;
    }

    private static Optional<Rotation> aimed(BlockPos target, Vec3 point, Optional<Rotation> r) {
        if (r.isPresent()) {
            _lastAimFor = target;
            _lastAimPoint = point;
        }
        return r;
    }

    /** A right click with an empty hand on a block that opens a screen, on no side asked for: the open of a container. */
    public static boolean applies(Level level, BlockPos target, Direction side, Input input, ItemTarget toUse, boolean scoop) {
        if (!ClearClick.on() || side != null || scoop || input != Input.CLICK_RIGHT || !ItemTarget.nullOrEmpty(toUse)
                || level == null || target == null || !level.isLoaded(target)) {
            return false;
        }
        BlockState state = level.getBlockState(target);
        if (ContainerType.getFromBlock(state.getBlock()) != ContainerType.EMPTY) return true;
        try {
            return state.getMenuProvider(level, target) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The pickable entities' boxes (each grown by its pick radius) in the area, the viewer left out: what the game's pick meets. */
    public static List<AABB> entityBoxes(Level level, Entity viewer, AABB area) {
        List<AABB> out = new ArrayList<>();
        for (Entity e : level.getEntities(viewer, area, x -> !x.isSpectator() && x.isPickable())) {
            out.add(e.getBoundingBox().inflate(e.getPickRadius()));
        }
        return out;
    }

    /** The shape's box of the block at pos, in the world; a full cell for an empty shape. */
    public static AABB shapeBox(Level level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
        return (shape.isEmpty() ? Shapes.block() : shape).bounds().move(pos);
    }

    // (a fault fix of 31 Dec 2026) the stock aim as it is, no search: nothing in front of the container, and that aim neither opened
    // another one nor had its ray go past (rayOff). that last was left out: rayOff said "another point" and with no entity near the
    // same aim came back every tick. a brewing stand between two furnaces was given up after two minutes with the potions unbrewed,
    // and the buddy died in the nether without fire resistance (realfort-terugweg-anker-proef run 2)
    static boolean stockAlone(boolean entitiesNear, boolean stockWrong, boolean stockBad) {
        return !entitiesNear && !stockWrong && !stockBad;
    }

    /** The turn to click the target with, see the class; empty when there is none from here. */
    public Optional<Rotation> reach(AltoClef mod, BlockPos target) {
        if (!target.equals(_for)) {
            _for = target.immutable();
            _point = null;
            _noneAt = Long.MIN_VALUE;
            _stockBad = false;
            _toldNone = false;
            _toldAim = false;
            _toldOff = false;
            _off = 0;
            _bad.clear();
            // (container_menu_match) the aims that opened another container's menu before
            List<Vec3> wrong = WRONG.get(target);
            if (wrong != null) _bad.addAll(wrong);
            _stockWrong = WRONG_STOCK.contains(target);
            _stockBad = _stockWrong;
        }
        LocalPlayer p = mod.getPlayer();
        Level level = mod.getWorld();
        IPlayerContext ctx = mod.getClientBaritone().getPlayerContext();
        Vec3 eye = p.getEyePosition(1.0F);
        double reach = Math.min(ctx.playerController().getBlockReachDistance(), p.blockInteractionRange());
        AABB box = shapeBox(level, target);
        List<AABB> entities = entityBoxes(level, p, span(eye, box).inflate(1.0));
        _entitiesNear = !entities.isEmpty();
        Optional<Rotation> stock = LookHelper.getReach(target, null);
        if (stockAlone(_entitiesNear, _stockWrong, _stockBad)) {
            _point = null;
            return aimed(target, null, stock);
        }
        // (a fix of 29 Nov 2026) the stock aim only when it is steady at the narrowest bar, as a point of the search below has to
        // be first; one clear by a hair is kept for when the search finds no point at all
        boolean stockClear = false;
        if (stock.isPresent() && !_stockBad) {
            Vec3 at = crosshair(mod, target, stock.get(), reach);
            Rotation look = ctx.playerRotations();
            stockClear = at != null && !ClearClick.blocked(eye, at, entities, ClearClick.MARGIN);
            if (stockClear && ClearClick.steady(eye, at, ClearClick.STEADY[ClearClick.STEADY.length - 1],
                    pt -> crosshair(mod, target, RotationUtils.calcRotationFromVec3d(eye, pt, look), reach), entities, reach)) {
                _point = null;
                return aimed(target, null, stock);
            }
        }
        // out of reach of the whole box: no point of it is in reach either
        if (distance(eye, box) > reach) {
            _point = null;
            return Optional.empty();
        }
        long now = level.getGameTime();
        // the last search found nothing: the next one only a few ticks on (a search is up to a few hundred rays)
        if (_noneAt != Long.MIN_VALUE && now - _noneAt >= 0 && now - _noneAt < NONE_TICKS) {
            return Optional.empty();
        }
        if (_point != null && _eyeAt != null && _eyeAt.distanceToSqr(eye) < MOVED * MOVED && now - _foundAt >= 0 && now - _foundAt < KEEP_TICKS) {
            Rotation r = RotationUtils.calcRotationFromVec3d(eye, _point, ctx.playerRotations());
            Vec3 at = crosshair(mod, target, r, reach);
            if (at != null && !ClearClick.blocked(eye, at, entities, ClearClick.MARGIN)) return aimed(target, _point, Optional.of(r));
        }
        Rotation current = ctx.playerRotations();
        List<Vec3> points = ClearClick.points(box, eye);
        points.removeIf(this::left);
        Vec3 best = ClearClick.best(eye, points,
                pt -> crosshair(mod, target, RotationUtils.calcRotationFromVec3d(eye, pt, current), reach), entities, reach,
                pt -> turn(current, RotationUtils.calcRotationFromVec3d(eye, pt, current)));
        _point = best;
        _eyeAt = eye;
        _foundAt = now;
        _noneAt = best == null ? now : Long.MIN_VALUE;
        if (best == null && stockClear) {
            _noneAt = Long.MIN_VALUE;
            return aimed(target, null, stock);
        }
        if (best == null) {
            if (!_toldNone) {
                _toldNone = true;
                Debug.logInternal("click: no point of " + target.toShortString() + (_entitiesNear ? " clear of the entities in front of it from " : " in sight from ")
                        + p.blockPosition().toShortString() + " (container_click_clear)");
            }
            return Optional.empty();
        }
        if (!_toldAim) {
            _toldAim = true;
            Debug.logInternal("click: " + target.toShortString() + (_entitiesNear ? " has an entity in front of it, aiming at " : " is missed by the plain aim, aiming at ")
                    + String.format(java.util.Locale.ROOT, "%.2f, %.2f, %.2f", best.x, best.y, best.z) + " (container_click_clear)");
        }
        return aimed(target, best, Optional.of(RotationUtils.calcRotationFromVec3d(eye, best, current)));
    }

    /**
     * Called with Baritone's ray on the target, before the click: true while the click waits, the game's own crosshair on an
     * entity or on nothing with entities near; after OFF_TICKS such ticks the point aimed at is left out for the next search.
     */
    public boolean holdClick(BlockPos target) {
        if (!_entitiesNear || crosshairOn(target)) {
            _off = 0;
            return false;
        }
        if (++_off >= OFF_TICKS) {
            _off = 0;
            if (_point != null) _bad.add(_point);
            else _stockBad = true;
            _point = null;
            if (!_toldOff) {
                _toldOff = true;
                Debug.logInternal("click: the crosshair is not on " + target.toShortString() + " (an entity in front of it), another"
                        + " point (container_click_clear)");
            }
        }
        return true;
    }

    /** The game's own crosshair is on the target: not an entity in front of it, not a miss. */
    public static boolean crosshairOn(BlockPos target) {
        HitResult h = Minecraft.getInstance().hitResult;
        return h instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(target);
    }

    private boolean left(Vec3 pt) {
        for (Vec3 b : _bad) {
            if (b.distanceToSqr(pt) < SAME * SAME) return true;
        }
        return false;
    }

    // where the crosshair of this turn (as the aim processor will give it) meets the target first, null when it meets another
    // block first or nothing within reach
    private static Vec3 crosshair(AltoClef mod, BlockPos target, Rotation rotation, double reach) {
        Rotation actual = mod.getClientBaritone().getLookBehavior().getAimProcessor().peekRotation(rotation);
        HitResult hit = RayTraceUtils.rayTraceTowards(mod.getPlayer(), actual, reach);
        if (hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(target)) {
            // (Tuning clear_aim_settled) and the look as it settles once there: the pitch nudge too
            if (settledOn() && !settledHits(mod, target, actual, reach)) return null;
            return b.getLocation();
        }
        return null;
    }

    // (Tuning clear_aim_settled, a fault fix of 16 Dec 2026, on) a point counts only when the crosshair also meets the target as
    // the look settles there: LookHelper.lookAt sets the pitch to the aim exactly, the next tick's aim processor then sees the
    // wanted pitch equal to the last and nudges it a degree toward level (LookBehavior.nudgeToLevel, about 1.05 after the
    // mouse's steps), and Baritone's ray (the click's test) went 0.4 of a block deeper on a chest's lid and out of reach. three
    // chests in a player's storage room waited 6 s each and were given up in every pack (realfort-kist2-proef, all 8 runs;
    // the turn was predicted from the look before it, whose pitch differs, so no nudge was foreseen)
    static boolean settledOn() {
        return adris.altoclef.util.helpers.Tuning.get("clear_aim_settled", 0) > 0;
    }

    // the pitches the look may settle at from pitch: the nudge's degree and a mouse step's more (LookBehavior: above 10 a
    // degree up toward level, below -20 a degree down toward it, else none). pure
    static float[] settledPitches(float pitch) {
        if (pitch > 10) return new float[]{pitch - 1.0f, pitch - 1.15f};
        if (pitch < -20) return new float[]{pitch + 1.0f, pitch + 1.15f};
        return new float[0];
    }

    private static boolean settledHits(AltoClef mod, BlockPos target, Rotation actual, double reach) {
        for (float pitch : settledPitches(actual.getPitch())) {
            HitResult h = RayTraceUtils.rayTraceTowards(mod.getPlayer(), new Rotation(actual.getYaw(), pitch), reach);
            if (!(h instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(target))) return false;
        }
        return true;
    }

    // (Tuning clear_aim_settled) Baritone's ray stays off the target with a point kept and the look on it: after OFF_TICKS the
    // point is left out and another sought, the mirror of holdClick (whose drop runs only once that ray is on)
    // ticks a kept point's ray may stay off: the turn onto a new point takes a few
    static final int RAY_OFF_TICKS = 10;

    public void rayOff(BlockPos target) {
        if (_point != _rayOffFor) {
            _rayOffFor = _point;
            _rayOff = 0;
        }
        if (++_rayOff < RAY_OFF_TICKS) return;
        _rayOff = 0;
        if (_point != null) _bad.add(_point);
        else _stockBad = true;
        _point = null;
        if (!_toldRayOff) {
            _toldRayOff = true;
            Debug.logInternal("click: the look never settles on " + target.toShortString() + " (the ray goes past it), another point"
                    + " (clear_aim_settled)");
        }
    }

    public void rayOn() {
        _rayOff = 0;
    }

    private int _rayOff;
    private Vec3 _rayOffFor;
    private boolean _toldRayOff;

    // how far the look turns, in degrees of yaw and pitch
    private static double turn(Rotation from, Rotation to) {
        return Math.abs(Mth.wrapDegrees(to.getYaw() - from.getYaw())) + Math.abs(to.getPitch() - from.getPitch());
    }

    // from the eye to the nearest point of the box
    static double distance(Vec3 eye, AABB box) {
        double dx = Math.max(0, Math.max(box.minX - eye.x, eye.x - box.maxX));
        double dy = Math.max(0, Math.max(box.minY - eye.y, eye.y - box.maxY));
        double dz = Math.max(0, Math.max(box.minZ - eye.z, eye.z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The box round the eye and the container's box: every ray from the eye to a point of the container lies in it. */
    public static AABB span(Vec3 eye, AABB box) {
        return new AABB(Math.min(eye.x, box.minX), Math.min(eye.y, box.minY), Math.min(eye.z, box.minZ),
                Math.max(eye.x, box.maxX), Math.max(eye.y, box.maxY), Math.max(eye.z, box.maxZ));
    }
}
