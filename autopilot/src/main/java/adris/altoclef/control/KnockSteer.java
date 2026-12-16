package adris.altoclef.control;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import baritone.api.utils.input.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

// (Tuning knock_air_steer, 14 Dec 2026, off: for an A/B block; the critic's "change, then go" of 14 Dec 06:05) a blow that
// throws the body off a narrow stand over a deep drop or lava: the move keys that bring it back down on the stand, held while
// it is in the air. a ghast's ball threw the buddy off a 1x1 pillar over the lava sea with no key held for 17 airborne ticks,
// 0.64 short of the column (realfort-brug-proef r1); a wither skeleton's blow threw it off a fortress bridge (realfort-
// ghastvloer-proef r4); a cube's blow off its own bridge (realfort-t2d r81). air control is vanilla input: 0.02 a tick in the
// air, 0.1 on the knock's own tick while the feet are still down, drag 0.91 (LivingEntity.travel, Player.getFlyingSpeed).
// - only on a fresh hurt or an explosion's push (never on a jump: a parkour jump lands off its stand by design, a pillar-up
//   lands on it). the push counts apart (Tuning knock_blast_arm): a ghast ball the shield blocks hurts nothing, but the
//   server still sends its blast's push with the explode packet (ServerExplosion.hurtEntities puts it in hitPlayers whatever
//   the damage did), and that push threw the buddy off a rim with no hurt (realfort-t2f r48 and r63 at a2, t2e r156 at b4)
// - no turn: the WASD mix from the current yaw whose landing is nearest the stand, "none" included, chosen again every tick
// - only when holding nothing lands off the stand over a drop of DROP or more or lava; sneak never (it cuts air input to 0.3)
// - over on landing, in water or lava, with the feet below the stand's top, or after CAP ticks
// - the shield down while it steers, and no raise till it is over: a used item scales the input to a fifth
//   (LocalPlayer.modifyInput, UseEffects.DEFAULT 0.2), and a fight raises the shield on the knock's own tick. a cube's blow
//   threw the buddy 0.59 past a one-wide ledge's edge with the shield up (realfort-duw.A r2, 14 Dec 2026); the steer from
//   the first air tick lands 0.04 inside it with the shield down, off it with the shield up
public final class KnockSteer {
    public static final Object OWNER = new Object();

    static final int CAP = 30;
    static final int DROP = 4;
    static final int HORIZON = 60;
    static final double HALF = 0.3;
    static final double EDGE_EPS = 1.0E-7;
    static final double AIR = 0.02;
    static final double GROUND = 0.1;
    static final double AIR_DRAG = 0.91;
    static final double GROUND_DRAG = 0.546;
    static final double GRAVITY = 0.08;
    static final double VDRAG = 0.98;
    // LocalPlayer.modifyInput scales every input by 0.98 before the speed
    static final double INPUT_SCALE = 0.98;
    // the input with an item in use (a raised shield): UseEffects.DEFAULT
    static final double USE_SCALE = 0.2;
    // the ticks after a fresh hurt the knock is looked for in (the motion packet can come a tick after the damage event)
    static final int ARMED_TICKS = 2;
    // (Tuning knock_arm_late, a fault fix of 16 Dec 2026, on) the motion came two ticks after the hurt: an arrow's knock on a
    // sneak-held bridge end over the nether's lava sea reached the body on the third tick, past the window, and nothing
    // steered (realfort-splits-proef r4, a fall of 39 blocks with 9 rods). the window is this long with the switch on; in its
    // ticks past ARMED_TICKS the buddy's own jump key down is no knock
    static final int ARMED_TICKS_LATE = 4;
    // the feet no more than this below the stand's top when the knock is looked for
    static final double STAND_SLACK = 0.5;

    private static final double R = Math.sqrt(0.5);
    // (strafe, forward), left and forward positive as the game's input vector has them
    static final double[][] INPUTS = {{0, 0}, {0, 1}, {0, -1}, {1, 0}, {-1, 0}, {R, R}, {-R, R}, {R, -R}, {-R, -R}};
    static final Input[][] KEYS = {{}, {Input.MOVE_FORWARD}, {Input.MOVE_BACK}, {Input.MOVE_LEFT}, {Input.MOVE_RIGHT},
            {Input.MOVE_FORWARD, Input.MOVE_LEFT}, {Input.MOVE_FORWARD, Input.MOVE_RIGHT}, {Input.MOVE_BACK, Input.MOVE_LEFT},
            {Input.MOVE_BACK, Input.MOVE_RIGHT}};
    private static final Input[] MOVES = {Input.MOVE_FORWARD, Input.MOVE_BACK, Input.MOVE_LEFT, Input.MOVE_RIGHT};

    public interface Cells {
        boolean solid(int x, int y, int z);

        boolean lava(int x, int y, int z);
    }

    private int _standX, _standZ, _top = Integer.MIN_VALUE;
    private int _lastHurt;
    // explosion pushes counted by the packet handler (blastPush), and the count the last tick saw
    private static volatile int _blasts;
    private static volatile double _blastSize;
    private int _lastBlasts;
    private int _armed;
    private int _ticks = -1;
    private int _held = -1;
    private int _lowered;
    // a steer under way: the shield raises (MobDefenseChain, KillAura, BlazeLureTask, ShieldRaise) wait for it to end
    private static volatile boolean _steering;

    public static boolean steering() {
        return _steering;
    }

    public static boolean on() {
        return adris.altoclef.util.helpers.Tuning.get("knock_air_steer", 0) > 0;
    }

    // the smallest explosion push (blocks a tick) that arms the steer; whether it throws the body off is offTheStand's call
    static final double BLAST_MIN = 0.05;

    // the client's explode packet carried a push for the player (ClientPacketListener.handleExplosion, the packet thread)
    public static void blastPush(Vec3 impulse) {
        if (impulse == null) return;
        double size = impulse.length();
        if (size < BLAST_MIN) return;
        _blastSize = size;
        _blasts++;
    }

    static boolean blastArms() {
        return adris.altoclef.util.helpers.Tuning.get("knock_blast_arm", 0) > 0;
    }

    // where the feet come down to the stand's top holding one input from now ({x, z}), or null when they do not within HORIZON
    static double[] landing(double x, double y, double z, double vx, double vy, double vz, boolean onGround,
                            double strafe, double forward, float yawDeg, double top) {
        return landing(x, y, z, vx, vy, vz, onGround, strafe, forward, yawDeg, top, INPUT_SCALE);
    }

    // the same with the input scaled by `scale` (INPUT_SCALE, times USE_SCALE with an item in use)
    static double[] landing(double x, double y, double z, double vx, double vy, double vz, boolean onGround,
                            double strafe, double forward, float yawDeg, double top, double scale) {
        double rad = yawDeg * Math.PI / 180;
        double sin = Math.sin(rad), cos = Math.cos(rad);
        // LivingEntity.getInputVector: x' = x cos - z sin, z' = z cos + x sin
        double wx = (strafe * cos - forward * sin) * scale, wz = (forward * cos + strafe * sin) * scale;
        boolean ground = onGround;
        for (int t = 0; t < HORIZON; t++) {
            double a = ground ? GROUND : AIR;
            vx += wx * a;
            vz += wz * a;
            x += vx;
            z += vz;
            double ny = y + vy;
            if (vy < 0 && ny <= top) return new double[]{x, z};
            y = ny;
            vy = (vy - GRAVITY) * VDRAG;
            double drag = ground ? GROUND_DRAG : AIR_DRAG;
            vx *= drag;
            vz *= drag;
            ground = false;
        }
        return null;
    }

    // a corner column of the box at x z has a block to stand on at the top's height
    static boolean supported(double x, double z, int top, Cells cells) {
        int x0 = (int) Math.floor(x - HALF), x1 = (int) Math.floor(x + HALF - EDGE_EPS);
        int z0 = (int) Math.floor(z - HALF), z1 = (int) Math.floor(z + HALF - EDGE_EPS);
        for (int cx : new int[]{x0, x1}) {
            for (int cz : new int[]{z0, z1}) {
                if (cells.solid(cx, top - 1, cz)) return true;
            }
        }
        return false;
    }

    // under x z: lava, or nothing to land on for DROP blocks below the top
    static boolean deepUnder(double x, double z, int top, Cells cells) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int dy = 1; dy <= DROP; dy++) {
            if (cells.lava(bx, top - dy, bz)) return true;
            if (cells.solid(bx, top - dy, bz)) return false;
        }
        return true;
    }

    // the input to hold: a supported landing nearest the stand's centre, else the landing nearest it; -1 when none comes down
    static int best(double x, double y, double z, double vx, double vy, double vz, boolean onGround, float yaw, int top,
                    double cx, double cz, Cells cells) {
        int bestI = -1;
        boolean bestSup = false;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < INPUTS.length; i++) {
            double[] land = landing(x, y, z, vx, vy, vz, onGround, INPUTS[i][0], INPUTS[i][1], yaw, top);
            if (land == null) continue;
            boolean sup = supported(land[0], land[1], top, cells);
            double d = Math.hypot(land[0] - cx, land[1] - cz);
            if (bestI < 0 || (sup && !bestSup) || (sup == bestSup && d < bestD)) {
                bestI = i;
                bestSup = sup;
                bestD = d;
            }
        }
        return bestI;
    }

    // whether the knock calls for a steer: holding nothing comes down off the stand, over a deep drop or lava (or never comes down)
    static int armTicks() {
        return adris.altoclef.util.helpers.Tuning.get("knock_arm_late", 0) > 0 ? ARMED_TICKS_LATE : ARMED_TICKS;
    }

    // pure: the tick-th tick of the window (1 the hurt's) is past the old window with the jump key down: the buddy's own jump
    static boolean lateJump(int tick, boolean jumpDown) {
        return tick > ARMED_TICKS && jumpDown;
    }

    static boolean liftedOn() {
        return adris.altoclef.util.helpers.Tuning.get("knock_steer_lifted", 0) > 0;
    }

    // pure: on the ground, not moving up (at rest the velocity's y is gravity's -0.08) and crouched: the sneak's edge clip
    // keeps the body on what it stands on
    static boolean sneakHolds(boolean onGround, double vy, boolean crouched) {
        return onGround && vy <= 0 && crouched;
    }

    static boolean offTheStand(double x, double y, double z, double vx, double vy, double vz, boolean onGround, float yaw, int top,
                               Cells cells) {
        double[] land = landing(x, y, z, vx, vy, vz, onGround, 0, 0, yaw, top);
        if (land == null) return true;
        return !supported(land[0], land[1], top, cells) && deepUnder(land[0], land[1], top, cells);
    }

    // every tick, after the chains and before the edge brake (which lets go of its sneak while a move key is down)
    public void tick(AltoClef mod) {
        LocalPlayer p = mod.getPlayer();
        Level level = mod.getWorld();
        if (p == null || level == null || !on()) {
            letGo(mod.getInputControls());
            return;
        }
        boolean fresh = p.hurtTime > _lastHurt && p.hurtTime > 0;
        _lastHurt = p.hurtTime;
        int blasts = _blasts;
        boolean blast = blasts != _lastBlasts && blastArms();
        _lastBlasts = blasts;
        if (p.onGround() && _ticks < 0) {
            _standX = p.getBlockX();
            _standZ = p.getBlockZ();
            _top = (int) Math.floor(p.getY() + 1.0E-3);
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Cells cells = new Cells() {
            public boolean solid(int x, int y, int z) {
                at.set(x, y, z);
                return !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
            }

            public boolean lava(int x, int y, int z) {
                at.set(x, y, z);
                return level.getFluidState(at).is(FluidTags.LAVA);
            }
        };
        Vec3 v = p.getDeltaMovement();
        if (_ticks < 0) {
            // the knock's tick and the next: the motion packet can land a tick after the hurt. an explosion's push comes with its
            // own packet and is in the velocity already; with no hurt beside it (a blocked ball) it is said once, for the records
            if (fresh || blast) _armed = armTicks();
            if (blast && !fresh && p.hurtTime == 0) {
                Debug.logInternal(String.format(java.util.Locale.ROOT,
                        "knock steer: an explosion's push of %.2f with no hurt (velocity %.2f %.2f %.2f, %s) (knock_blast_arm)",
                        _blastSize, v.x, v.y, v.z, p.isUsingItem() && p.getUseItem().is(Items.SHIELD) ? "the shield up" : "no shield up"));
            }
            // only while the buddy has an order under way (OrderGate): a blow with no order arms nothing, and a steer begun on
            // the order runs to its end
            if (!OrderGate.underWay()) _armed = 0;
            if (_armed <= 0) return;
            _armed--;
            if (lateJump(armTicks() - _armed, mod.getInputControls().isHeldDown(Input.JUMP))) return;
            if (_top == Integer.MIN_VALUE || p.isInWater() || p.isInLava() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying()) {
                return;
            }
            // a hurt in a fall from the stand is no knock off it (a hit 2 s into a fall set it off again with the feet far below)
            if (p.getY() < _top - STAND_SLACK) return;
            // (Tuning knock_steer_lifted, a fault fix of 16 Dec 2026, on) crouched on the ground and not lifted, the sneak holds
            // the body on the edge (Player.maybeBackOffFromEdge, for a move that does not go up) and the steer would let go of
            // it: a fire tick armed the steer with the body crouched 0.01 onto its 1x1 top after a blocked ball's push, the steer
            // let go of the sneak for one tick and the body slid off into the lava (realfort-wrat2 r18). a knock lifts the body
            // (LivingEntity.knockback), and the sneak no longer holds then: that is steered. the window goes on
            if (liftedOn() && sneakHolds(p.onGround(), v.y, p.isShiftKeyDown())) return;
            if (!offTheStand(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.onGround(), p.getYRot(), _top, cells)) return;
            _ticks = 0;
            _steering = true;
            _lowered = 0;
            mod.getClientBaritone().getPathingBehavior().forceCancel();
            mod.getClientBaritone().getInputOverrideHandler().clearAllKeys();
            int first = best(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.onGround(), p.getYRot(), _top, _standX + 0.5, _standZ + 0.5, cells);
            double[] none = landing(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.onGround(), 0, 0, p.getYRot(), _top);
            double[] aim = first < 0 ? null : landing(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.onGround(), INPUTS[first][0], INPUTS[first][1], p.getYRot(), _top);
            Debug.logInternal(String.format(java.util.Locale.ROOT,
                    "knock steer: thrown off the stand at %d %d %d (velocity %.2f %.2f %.2f, hp %.1f, %s%s), steering back: %s, %s (knock_air_steer)",
                    _standX, _top - 1, _standZ, v.x, v.y, v.z, p.getHealth(), p.onGround() ? "on the ground" : "in the air",
                    p.isUsingItem() && p.getUseItem().is(Items.SHIELD) ? ", the shield up: lowered" : "",
                    none == null ? "none never comes down" : String.format(java.util.Locale.ROOT, "none lands %.2f off the centre", Math.hypot(none[0] - _standX - 0.5, none[1] - _standZ - 0.5)),
                    aim == null ? "no key lands" : String.format(java.util.Locale.ROOT, "%s lands %.2f off the centre%s", keyName(first),
                            Math.hypot(aim[0] - _standX - 0.5, aim[1] - _standZ - 0.5), supported(aim[0], aim[1], _top, cells) ? ", on it" : ", still off")));
        }
        String over = null;
        if (_ticks > 0 && p.onGround()) over = "landed " + (supported(p.getX(), p.getZ(), _top, cells) && p.getY() >= _top - 0.01 ? "on the stand" : "off the stand");
        else if (p.isInWater() || p.isInLava()) over = p.isInLava() ? "in lava" : "in water";
        else if (p.getY() < _top - 0.01 && v.y < 0) over = "below the stand's top";
        else if (_ticks >= CAP) over = "the cap";
        if (over != null) {
            Debug.logInternal("knock steer: over after " + _ticks + " ticks, " + over + (_lowered > 0 ? ", the shield lowered " + _lowered + "x" : "") + " (knock_air_steer)");
            letGo(mod.getInputControls());
            return;
        }
        // the shield down first: a raised one leaves a fifth of the steer (the raises wait on steering() meanwhile). the key up,
        // and the use let go as a player lets go of right click
        if (p.isUsingItem() && p.getUseItem().is(Items.SHIELD)) {
            mod.getInputControls().release(Input.CLICK_RIGHT);
            mod.getController().releaseUsingItem(p);
            _lowered++;
        }
        int pick = best(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.onGround(), p.getYRot(), _top, _standX + 0.5, _standZ + 0.5, cells);
        hold(mod.getInputControls(), pick < 0 ? 0 : pick);
        // sneak cuts air input to 0.3, jump would throw the body up again on landing, sprint is no help sideways
        InputControls keys = mod.getInputControls();
        keys.release(Input.JUMP);
        keys.release(Input.SPRINT);
        if (!keys.isPinnedBy(Input.SNEAK, EdgeBrake.OWNER)) keys.release(Input.SNEAK);
        mod.getClientBaritone().getInputOverrideHandler().clearAllKeys();
        _ticks++;
    }

    static String keyName(int pick) {
        return switch (pick) {
            case 0 -> "no key";
            case 1 -> "forward";
            case 2 -> "back";
            case 3 -> "left";
            case 4 -> "right";
            case 5 -> "forward-left";
            case 6 -> "forward-right";
            case 7 -> "back-left";
            case 8 -> "back-right";
            default -> "?";
        };
    }

    private void hold(InputControls keys, int pick) {
        if (pick == _held) {
            for (Input k : KEYS[pick]) keys.hold(k, OWNER);
            for (Input k : MOVES) if (!java.util.Arrays.asList(KEYS[pick]).contains(k)) keys.release(k);
            return;
        }
        _held = pick;
        for (Input k : MOVES) keys.release(k);
        for (Input k : KEYS[pick]) keys.hold(k, OWNER);
    }

    public void letGo(InputControls keys) {
        if (_ticks >= 0 && keys != null) {
            keys.releaseOwnedBy(OWNER);
        }
        _ticks = -1;
        _held = -1;
        _armed = 0;
        _steering = false;
    }
}
