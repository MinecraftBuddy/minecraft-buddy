package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.DangerMeter;
import adris.altoclef.util.helpers.MobThreat;
import baritone.api.utils.input.Input;
import baritone.behavior.CombatAim;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// the buddy's fork: the forced fight's bow (the danger meter's count ladder, (b2) review point 4: the forced fight was melee
// only, so a blaze hovering out of reach or a ghast was never reached while the meter's K counted a walk up to it). for a
// flyer out of the sword's reach with a clear line, DangerForceChain shoots it with the kit's bow: the head turned by the
// combat aim (a few degrees a tick, like a hand on a mouse, never written straight), the bow drawn by holding the use key
// and let go once fully drawn with the arrow's way (the look, less its drop) through the mob's box and no block on the
// line, one arrow at a time. the fork ticks at the top of the client tick, so the draw and the let go reach the server at
// its start, as every swing does. never a shot through a block: no line, no draw, and a draw under way is held (a key let
// up mid draw looses the arrow) until the line is back or the chain takes the hand for the sword, whose swap ends the draw.
// a new target keeps the draw (retarget): the aim swings over as a player's would. (9 Nov 2026: in the ladder's first block
// no arrow left in 14 fights. the buddy's own bow, Bow.startTick in the mod, let go of every bow draw it had not begun at
// the start of each tick, one tick into the draw; and the target flipping between two blazes every few seconds threw the
// draw away with the task)
public class ForcedBowTask extends Task {
    // a bow at full draw (vanilla: 20 ticks of use)
    static final int FULL_DRAW = 20;
    // after an arrow, the hand rests this long before the next draw
    static final int REST_TICKS = 4;
    // an arrow leaves at about this many blocks a tick at full draw, and falls by this much a tick squared (with the air's drag
    // the fall is a little more; DROP_FUDGE)
    static final double ARROW_SPEED = 2.9;
    static final double GRAVITY = 0.05;
    static final double DROP_FUDGE = 1.1;

    private Entity _target;
    private long _restUntil = Long.MIN_VALUE;
    private int _shots;
    // draws begun, for the shot's line: many draws to a shot is a draw that keeps being cut short
    private int _draws;
    private boolean _wasDrawing;
    // (Tuning bow_draw_stall) the tick the use key went down for a draw that has not begun since, MIN_VALUE when none waits;
    // and whether this draw was told as stalled
    private long _pressSince = Long.MIN_VALUE;
    // the bow's last tick (bow_stall_fresh)
    private long _tickAt = Long.MIN_VALUE;
    private boolean _toldStall;
    private boolean _toldOther;
    // (creeper_bow_hunt) no arrow through another body: a player, an animal or another mob on the way to the target is a
    // missing line (CreeperBowHuntTask; the forced fight's and the blaze fight's bows go as before)
    private boolean _spareOthers;
    // (ghast_stay_bow) the aim ahead of a target that drifts, and no draw begun with a ghast's ball on its way
    private adris.altoclef.util.helpers.StayBow.Lead _lead;

    public ForcedBowTask(Entity target) {
        _target = target;
    }

    public ForcedBowTask spareOthers() {
        _spareOthers = true;
        return this;
    }

    // the aim ahead of the target by its drift (StayBow.Lead)
    public ForcedBowTask lead() {
        _lead = new adris.altoclef.util.helpers.StayBow.Lead();
        return this;
    }

    // another mob for the same bow: the draw under way is kept, the aim goes over to it
    public void retarget(Entity target) {
        _target = target;
    }

    public Entity target() {
        return _target;
    }

    // arrows let go so far
    public int shots() {
        return _shots;
    }

    // a bow and an arrow in the bag (and the bow not switched off: tuning key danger_bow=0, melee only and the meter's K
    // without it, should the bow misbehave in a drill)
    public static boolean canShoot(AltoClef mod) {
        return adris.altoclef.util.helpers.Tuning.get("danger_bow", 1) > 0 && mod.getItemStorage().hasItem(Items.BOW)
                && mod.getItemStorage().hasItem(Items.ARROW, Items.SPECTRAL_ARROW, Items.TIPPED_ARROW);
    }

    // a flyer by the meter's own table (blaze, ghast, phantom, ...)
    public static boolean flyer(Entity e) {
        MobThreat row = MobThreat.forMeter(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1);
        return row != null && row.flies();
    }

    // the bow's case: a flyer, a bow and arrows, out of the sword's reach and a clear line from the eye to it
    public static boolean wants(AltoClef mod, Entity target) {
        LocalPlayer player = mod.getPlayer();
        if (player == null || target == null || !target.isAlive() || !flyer(target) || !canShoot(mod)) return false;
        Vec3 eye = player.getEyePosition();
        if (boxDistance(eye, target.getBoundingBox()) <= mod.getControllerExtras().swingReach()) return false;
        return clear(mod, eye, target.getBoundingBox().getCenter());
    }

    public static double boxDistance(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static boolean clear(AltoClef mod, Vec3 from, Vec3 to) {
        return mod.getWorld().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mod.getPlayer()))
                .getType() == HitResult.Type.MISS;
    }

    // the bow's own line to a mob from the eye: its middle and the aim point (raised by the arrow's drop) both clear of blocks,
    // and with spareOthers no other body on the way to the aim point. onTick draws only with this line; the creeper hunt reads its
    // line by the same test (CreeperBowHunt.bowLineOn), so a hunt that sees the middle never holds a bow that sees no shot
    public static boolean shotLine(AltoClef mod, Vec3 eye, Entity target, boolean spareOthers) {
        return shotLine(mod, eye, target, target.getBoundingBox(), spareOthers);
    }

    // the same to where the target will be (its box moved by the lead)
    private static boolean shotLine(AltoClef mod, Vec3 eye, Entity target, AABB box, boolean spareOthers) {
        Vec3 c = box.getCenter();
        double[] point = aimPoint(new double[]{eye.x, eye.y, eye.z}, new double[]{c.x, c.y, c.z}, box.maxY);
        Vec3 aim = new Vec3(point[0], point[1], point[2]);
        return clear(mod, eye, c) && clear(mod, eye, aim) && !(spareOthers && bodyInTheWay(mod, eye, aim, target));
    }

    // a body other than the target and the buddy on the arrow's way from `from` to `to`: anything an arrow can hit (a player, an
    // animal, another mob), its box widened by the arrow's own half width and a little more
    public static boolean bodyInTheWay(AltoClef mod, Vec3 from, Vec3 to, Entity target) {
        LocalPlayer player = mod.getPlayer();
        for (Entity e : mod.getWorld().getEntities(player, new AABB(from, to).inflate(1),
                x -> x != target && x.isAlive() && x.canBeHitByProjectile() && !x.isSpectator())) {
            if (e.getBoundingBox().inflate(0.3).clip(from, to).isPresent()) return true;
        }
        return false;
    }

    // where to aim: the middle of the mob raised by how far the arrow falls on its way there (no higher than a little over
    // its top), pure for the test
    static double[] aimPoint(double[] eye, double[] centre, double top) {
        double dx = centre[0] - eye[0];
        double dz = centre[2] - eye[2];
        double flat = Math.sqrt(dx * dx + dz * dz);
        double ticks = flat / ARROW_SPEED;
        double drop = 0.5 * GRAVITY * ticks * ticks * DROP_FUDGE;
        return new double[]{centre[0], Math.min(centre[1] + drop, top + drop * 0.5), centre[2]};
    }

    // {yaw, pitch} from eye to point
    static float[] rotationTo(double[] eye, double[] point) {
        double dx = point[0] - eye[0];
        double dy = point[1] - eye[1];
        double dz = point[2] - eye[2];
        double flat = Math.sqrt(dx * dx + dz * dz);
        return new float[]{(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, flat))};
    }

    // the look as a unit vector, as Entity.calculateViewVector
    static double[] direction(float yaw, float pitch) {
        double p = Math.toRadians(pitch);
        double y = Math.toRadians(-yaw);
        double flat = Math.cos(p);
        return new double[]{Math.sin(y) * flat, -Math.sin(p), Math.cos(y) * flat};
    }

    // whether an arrow loosed now along the look meets the mob: the look carried out to the mob's middle across the ground,
    // lowered by the arrow's drop over that way (aimPoint's), lands inside its box (minX, minY, minZ, maxX, maxY, maxZ).
    // pure for the test
    static boolean onTarget(double[] eye, float yaw, float pitch, double[] box) {
        double[] d = direction(yaw, pitch);
        double cx = (box[0] + box[3]) / 2 - eye[0];
        double cz = (box[2] + box[5]) / 2 - eye[2];
        double flat = Math.sqrt(cx * cx + cz * cz);
        double dFlat = Math.sqrt(d[0] * d[0] + d[2] * d[2]);
        if (dFlat < 1e-6) return false;
        double t = flat / dFlat;
        double ticks = flat / ARROW_SPEED;
        double drop = 0.5 * GRAVITY * ticks * ticks * DROP_FUDGE;
        double x = eye[0] + d[0] * t;
        double y = eye[1] + d[1] * t - drop;
        double z = eye[2] + d[2] * t;
        return x >= box[0] && x <= box[3] && y >= box[1] && y <= box[4] && z >= box[2] && z <= box[5];
    }

    @Override
    protected void onStart(AltoClef mod) {
        _restUntil = Long.MIN_VALUE;
        if (stallFresh()) _pressSince = Long.MIN_VALUE;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        // (the target gone: nothing loosed; the chain picks the next one)
        if (player == null || !_target.isAlive()) return null;
        if (_lead != null) _lead.note(mod.getWorld().getGameTime(), _target.getX(), _target.getY(), _target.getZ());
        // (Tuning ghast_ball_plan) a ghast's ball the shield takes: the bow out of the hand and no draw till it is past, else
        // the held key draws the bow and the shield never comes up (MobDefenseChain.clearHandForBall)
        if (mod.getMobDefenseChain().ballShieldNow(mod)) {
            _wasDrawing = false;
            setDebugState("the shield for a ghast's ball");
            return null;
        }
        long now = mod.getWorld().getGameTime();
        if (stallFresh() && leftOff(_tickAt, now)) _pressSince = Long.MIN_VALUE;
        _tickAt = now;
        if (!mod.getSlotHandler().forceEquipItem(Items.BOW)) {
            setDebugState("bow to hand");
            return null;
        }
        Vec3 eyeV = player.getEyePosition();
        double[] eye = {eyeV.x, eyeV.y, eyeV.z};
        AABB box = _target.getBoundingBox();
        double[] ahead = new double[3];
        if (_lead != null) {
            Vec3 at = box.getCenter();
            ahead = _lead.ahead(Math.hypot(at.x - eye[0], at.z - eye[2]) / ARROW_SPEED);
            box = box.move(ahead[0], ahead[1], ahead[2]);
        }
        Vec3 c = box.getCenter();
        double[] point = aimPoint(eye, new double[]{c.x, c.y, c.z}, box.maxY);
        Vec3 aim = new Vec3(point[0], point[1], point[2]);
        // (ahead of a drifting mob the very point counts: the plain ask leaves a look alone that is on the mob's box already)
        if (_lead != null) mod.getControllerExtras().aimAtOverPath(_target, aim);
        else mod.getControllerExtras().aimAt(_target, CombatAim.Priority.KILL_TASK, aim);
        // (Tuning bow_draw_other_use) another item in use, the shield a fight raised before this: the key up for this tick, so
        // the game lets that item go (it lets one go only with the key up) and the next press draws the bow
        if (otherInUse(player.isUsingItem(), player.getUseItem().is(Items.BOW))) {
            mod.getInputControls().release(Input.CLICK_RIGHT);
            _pressSince = Long.MIN_VALUE;
            _wasDrawing = false;
            if (!_toldOther) {
                _toldOther = true;
                Debug.logInternal("bow: " + BuiltInRegistries.ITEM.getKey(player.getUseItem().getItem()).getPath() + " still in use ("
                        + player.getUsedItemHand() + "), the key up for a tick before the draw (bow_draw_other_use)");
            }
            setDebugState("another item down first");
            return null;
        }
        boolean drawing = player.isUsingItem() && player.getUseItem().is(Items.BOW);
        if (drawing && !_wasDrawing) _draws++;
        _wasDrawing = drawing;
        if (!shotLine(mod, eyeV, _target, box, _spareOthers)) {
            // no line: no draw begun and none loosed (a draw under way stays held); the chain closes in after a while
            setDebugState("no line");
            // (bow_draw_stall) a wait for the line is no stalled draw: the count starts again with the next press
            _pressSince = Long.MIN_VALUE;
            return null;
        }
        if (!drawing) {
            if (now < _restUntil || _lead != null && adris.altoclef.chains.MobDefenseChain.ghastBallComing(mod)) {
                // (a key already down would begin the draw all the same)
                if (_lead != null) mod.getInputControls().releaseOwnedBy(this);
                _pressSince = Long.MIN_VALUE;
                return null;
            }
            if (_pressSince == Long.MIN_VALUE || now < _pressSince) _pressSince = now;
            if (drawStalled(now) && !_toldStall) {
                _toldStall = true;
                Debug.logInternal("bow: the draw has not begun in " + DRAW_STALL_TICKS / 20 + " s with the use key down: " + why(mod, player)
                        + " (bow_draw_stall)");
            }
            setDebugState("drawing");
            mod.getInputControls().hold(Input.CLICK_RIGHT, this);
            return null;
        }
        _pressSince = Long.MIN_VALUE;
        _toldStall = false;
        // keep the key down while the draw runs (another owner's release may have lifted it)
        mod.getInputControls().hold(Input.CLICK_RIGHT, this);
        if (player.getTicksUsingItem() < FULL_DRAW) return null;
        // (the rotation the server last heard, which the arrow leaves by: the let go goes out before this tick's turn)
        baritone.api.utils.Rotation sent = mod.getClientBaritone().getLookBehavior().serverRotation()
                .orElseGet(() -> new baritone.api.utils.Rotation(player.getYRot(), player.getXRot()));
        if (!onTarget(eye, sent.getYaw(), sent.getPitch(), new double[]{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ})) {
            setDebugState("aiming");
            return null;
        }
        // a plain release: every claim on the key goes, so a shield's hold on it (the mob defense raises one against a
        // fireball, and with the bow in the main hand that holds the draw) cannot keep the arrow on the string
        mod.getInputControls().release(Input.CLICK_RIGHT);
        _restUntil = now + REST_TICKS;
        _shots++;
        Debug.logInternal("danger: bow shot " + _shots + " at " + BuiltInRegistries.ENTITY_TYPE.getKey(_target.getType()).getPath()
                + " " + DangerMeter.num(eyeV.distanceTo(c)) + " off, " + _draws + " draws" + (_lead == null ? "" : ", "
                + DangerMeter.num(Math.sqrt(ahead[0] * ahead[0] + ahead[1] * ahead[1] + ahead[2] * ahead[2])) + " ahead of it"));
        setDebugState("loosed");
        return null;
    }

    // (Tuning bow_draw_stall, a fault fix of 16 Dec 2026, on) the use key has been down this long and the bow has not begun to
    // draw: something takes the click (a block at the crosshair, a hand that is busy, a break under way). a creeper hunt stood
    // 11.5 minutes with the bow in hand, 84 arrows and the key down, and never loosed (realfort-kist3-proef r7); the hunt sets
    // the creeper aside, the line says what was in the way
    static final int DRAW_STALL_TICKS = 40;

    public boolean drawStalled(long now) {
        return stallOn() && stalled(_pressSince, now) && !(stallFresh() && leftOff(_tickAt, now));
    }

    // (Tuning bow_stall_fresh, a fault fix of 24 Dec 2026, on) the stall counts only while the bow ticks: a press cut off by the
    // hunt's walk or by a fight kept its time, and the creeper engaged next was set aside in the same second as "did not draw
    // in 2 s" (372 set-asides in four days' logs)
    static boolean stallFresh() {
        return adris.altoclef.util.helpers.Tuning.get("bow_stall_fresh", 0) > 0;
    }

    // the bow's last tick was longer ago than the tick before this one (or two, for a tick the server's clock skips). pure
    static boolean leftOff(long tickAt, long now) {
        return tickAt == Long.MIN_VALUE || now < tickAt || now - tickAt > 3;
    }

    // (Tuning bow_draw_other_use, a fault fix of 16 Dec 2026, on) the stall's cause in that hunt: the fight with a zombie raised
    // the off hand's shield and ended in the tick the hunt went back to the bow, whose press held the key down from then on;
    // the game ends a shield's use only with the key up, and a click with an item in use is swallowed. pure
    static boolean otherInUse(boolean using, boolean bow) {
        return adris.altoclef.util.helpers.Tuning.get("bow_draw_other_use", 0) > 0 && using && !bow;
    }

    static boolean stallOn() {
        return adris.altoclef.util.helpers.Tuning.get("bow_draw_stall", 0) > 0;
    }

    // pure: pressed at since (MIN_VALUE: not pressed), stalled at now
    static boolean stalled(long since, long now) {
        return since != Long.MIN_VALUE && now >= since && now - since >= DRAW_STALL_TICKS;
    }

    // what may take the click: the crosshair, a break under way, a busy hand, a riding, a screen, the bow's cooldown, an arrow
    private static String why(AltoClef mod, LocalPlayer player) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.world.phys.HitResult h = mc.hitResult;
        String at = h == null ? "nothing" : h instanceof net.minecraft.world.phys.BlockHitResult b && h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                ? "block " + BuiltInRegistries.BLOCK.getKey(player.level().getBlockState(b.getBlockPos()).getBlock()).getPath() + " at "
                + b.getBlockPos().toShortString() + String.format(" %.1f off", player.getEyePosition().distanceTo(h.getLocation()))
                : h instanceof net.minecraft.world.phys.EntityHitResult e
                ? "entity " + BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()).getPath() : "a miss";
        net.minecraft.world.item.ItemStack bow = player.getMainHandItem();
        return "crosshair on " + at
                + ", breaking " + (mc.gameMode != null && mc.gameMode.isDestroying())
                + ", left key " + mod.getInputControls().isHeldDown(Input.CLICK_LEFT)
                + ", hands busy " + player.isHandsBusy()
                + ", riding " + (player.getVehicle() == null ? "no" : BuiltInRegistries.ENTITY_TYPE.getKey(player.getVehicle().getType()).getPath())
                + ", screen " + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName())
                + ", main hand " + BuiltInRegistries.ITEM.getKey(bow.getItem()).getPath()
                + ", off hand " + BuiltInRegistries.ITEM.getKey(player.getOffhandItem().getItem()).getPath()
                + ", cooldown " + player.getCooldowns().isOnCooldown(bow)
                + ", arrow " + !player.getProjectile(bow).isEmpty()
                + ", using " + (player.isUsingItem() ? BuiltInRegistries.ITEM.getKey(player.getUseItem().getItem()).getPath() + " in "
                + player.getUsedItemHand() : "nothing")
                + ", use key " + mod.getInputControls().isHeldDown(Input.CLICK_RIGHT);
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getInputControls().releaseOwnedBy(this);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof ForcedBowTask t && t._target == _target;
    }

    @Override
    protected String toDebugString() {
        return "Shooting " + _target.getType().getDescriptionId();
    }

    @Override
    protected String toHudString() {
        return "Shooting a " + BuiltInRegistries.ENTITY_TYPE.getKey(_target.getType()).getPath();
    }
}
