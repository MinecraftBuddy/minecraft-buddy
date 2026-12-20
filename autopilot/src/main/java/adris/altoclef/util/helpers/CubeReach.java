package adris.altoclef.util.helpers;

// what a magma cube's body can reach, in 26.3's own numbers, for two fixes of 29 Nov 2026 (both on). a blaze-rod run (fork
// a2bf038c) stood on a single cobblestone block three above the deltas' lava sea; a size-2 cube in the lava below was
// "ignored: it can't reach us (stalled)", jumped, and knocked the buddy into the lava. there, under fire resistance, the lava
// escape kept the wheel 32 s while size-2 cubes hit the swimming buddy from behind, and the fight never got it: its blow was
// for size-1 cubes in a committed fight only.
//
// the game's code (26.3, read from the merged jar):
// - MagmaCube.jumpFromGround: up at the jump strength (Attributes.JUMP_STRENGTH, 0.42) + 0.1 x size; gravity 0.08 a tick
//   (Attributes.GRAVITY), then 0.98 drag (LivingEntity.travelInAir). size 1 rises 1.84, size 2 2.52, size 4 4.15
// - its box is 0.52 x size on each side (EntityTypes.MAGMA_CUBE, AbstractCubeMob.getDefaultDimensions)
// - AbstractCubeMob.dealDamage hurts when its box, grown sideways by Mob.DEFAULT_ATTACK_REACH (sqrt(2.04) - 0.6) and not up
//   or down, meets the player's box (Mob.isWithinMeleeAttackRange), with a line; every size of magma cube hurts
//   (MagmaCube.canDealDamage), 2 + size (MagmaCube.getAttackDamage), and the hit pushes 0.4 (LivingEntity.dealDefaultKnockback)
// - it targets a player within 4 up or down only (MagmaCube.addTargetingGoals)
// - size 2 has 4 health and 6 armour (AbstractCubeMob.setSize, MagmaCube.setSize): one sword blow kills it
public final class CubeReach {
    public static final double BOX = 0.52;
    public static final double JUMP = 0.42;
    public static final double JUMP_PER_SIZE = 0.1;
    public static final double GRAVITY = 0.08;
    public static final double DRAG = 0.98;
    public static final double ATTACK_REACH = Math.sqrt(2.04) - 0.6;
    public static final double TARGET_BAND = 4;
    public static final double PLAYER_HALF = 0.3;
    public static final double PLAYER_HEIGHT = 1.8;
    // the small cubes the blow is for: one blow kills a size 1 and a size 2 with a sword, and knocks either off
    public static final int SMALL = 2;

    private CubeReach() {
    }

    // (Tuning cube_size_right, a fault fix of 20 Dec 2026, on) in 26.3 a magma cube is no Slime any more, both are an
    // AbstractCubeMob: a test for a Slime passed every magma cube by. the room for its hop on a bridge's next cell
    // (place_late_box) was never added for it, and the totem's and the stand's sums took a big one's blow for a small one's
    public static boolean isCube(net.minecraft.world.entity.Entity e) {
        return Tuning.get("cube_size_right", 1) > 0 ? e instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob
                : e instanceof net.minecraft.world.entity.monster.cubemob.Slime;
    }

    // its size, 1 for any other mob
    public static int sizeOf(net.minecraft.world.entity.Entity e) {
        return isCube(e) ? ((net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) e).getSize() : 1;
    }

    // (Tuning small_cube_blow) the blow at a small cube about to hit, in every combat mode
    public static boolean blowOn() {
        return Tuning.get("small_cube_blow", 0) > 0;
    }

    // (Tuning cube_stalled_rim) a stalled cube in its jump's reach of a rim stand is no stalled cube
    public static boolean stalledRimOn() {
        return Tuning.get("cube_stalled_rim", 0) > 0;
    }

    // (Tuning cube_blow_run_hazard, a fix of 13 Dec 2026, on) the blow pauses the path, and that pause is for a knock into lava or
    // off a rim: in a run or under the flee line on a plain floor it only lets the chasers catch up. a run from a wither pack
    // stopped in a fortress corridor for small cubes ahead (realfort-boven-proef-a5 r1), the pack came up, 'cornered, no room'
    public static boolean runHazardOn() {
        return Tuning.get("cube_blow_run_hazard", 1) > 0;
    }

    // (Tuning wither_before_cube, a fix of 13 Dec 2026, on) a wither skeleton in our reach goes before a small cube: hits taken
    // within ten ticks of each other count only above the last (LivingEntity.hurtServer), so one dead cube of several buys
    // nothing, while a skeleton blow brings Wither on top of its 8 (WitherSkeleton.doHurtTarget)
    public static boolean witherFirstOn() {
        return Tuning.get("wither_before_cube", 1) > 0;
    }

    // whether the blow may take the hands this tick: never with a wither skeleton in our reach (wither_before_cube), and in a
    // run or under the flee line only with lava or a rim near, or in the lava (cube_blow_run_hazard). in a fight as before
    public static boolean blowAllowed(boolean fight, boolean hazard, boolean witherInReach, boolean runHazardOn, boolean witherFirstOn) {
        if (witherFirstOn && witherInReach) return false;
        return fight || hazard || !runHazardOn;
    }

    // the biggest cube the blow is for: SMALL with small_cube_blow on, else size 1 as before
    public static int smallest(boolean blowOn) {
        return blowOn ? SMALL : 1;
    }

    // how high the cube's feet rise in a jump from the ground
    public static double jumpRise(int size) {
        double v = JUMP + JUMP_PER_SIZE * size;
        double y = 0;
        while (v > 0) {
            y += v;
            v = (v - GRAVITY) * DRAG;
        }
        return y;
    }

    // how far under the player's feet the cube's feet may be with its top still coming over them in a jump
    public static double reachUp(int size) {
        return jumpRise(size) + BOX * size;
    }

    // ---- the blow (small_cube_blow)

    // how much further than its attack reach a cube may be and still be about to hit: the last stretch of a jump at it
    public static final double LEAD = 1.5;

    // a small cube about to hit: its attack box within LEAD of the player's box on both flat axes (dx, dz centre to centre), and
    // a jump of its can bring its box over the player's feet without it being over the head (cubeFeet and playerFeet are y)
    public static boolean aboutToHit(int size, double dx, double dz, double cubeFeet, double playerFeet) {
        if (size < 1 || size > SMALL) return false;
        double half = BOX * size / 2;
        double room = ATTACK_REACH + LEAD;
        if (Math.abs(dx) - half - PLAYER_HALF > room || Math.abs(dz) - half - PLAYER_HALF > room) return false;
        if (cubeFeet >= playerFeet + PLAYER_HEIGHT) return false;
        return cubeFeet + reachUp(size) > playerFeet;
    }

    // the blow's hold of the hands: BLOW_TICKS at most, then REST_TICKS of the run or the escape before the next, so a blow that
    // swings at nothing cannot keep the buddy from getting away (lava_exit_clear's yield and rest, the same numbers). a cube
    // lost for GAP_TICKS ends the hold with no rest: a killed size 2 leaves size 1 cubes right there, each worth its blow
    public static final int BLOW_TICKS = 20;
    public static final int REST_TICKS = 40;
    public static final int GAP_TICKS = 10;

    public static final class Window {
        private long since = Long.MIN_VALUE;
        private long lastWanted = Long.MIN_VALUE;
        private long restUntil = Long.MIN_VALUE;

        // once a tick, with whether a cube is about to hit: true while the blow has the hands
        public boolean tick(long now, boolean wanted) {
            if ((since != Long.MIN_VALUE && now < since) || (restUntil != Long.MIN_VALUE && now < restUntil - REST_TICKS)) {
                since = Long.MIN_VALUE;
                restUntil = Long.MIN_VALUE;
            }
            if (restUntil != Long.MIN_VALUE && now < restUntil) return false;
            if (!wanted) {
                if (since != Long.MIN_VALUE && now - lastWanted > GAP_TICKS) since = Long.MIN_VALUE;
                return false;
            }
            lastWanted = now;
            if (since == Long.MIN_VALUE) since = now;
            if (now - since >= BLOW_TICKS) {
                restUntil = now + REST_TICKS;
                since = Long.MIN_VALUE;
                return false;
            }
            return true;
        }
    }

    // ---- the stalled cube by a rim (cube_stalled_rim)

    // "within about 3 blocks beside": centre to centre on the flat; its jump carries it the rest
    public static final double RIM_SIDE = 3;

    // a stalled cube that reaches a rim stand all the same: within RIM_SIDE on the flat, and under the feet by no more than its
    // jump brings its top over them (nor than its targeting band), or beside up to the head. side is the flat distance, below
    // the player's feet less the cube's (positive with the cube lower)
    public static boolean stalledReaches(int size, double side, double below) {
        if (size < 1 || side > RIM_SIDE) return false;
        if (below < -PLAYER_HEIGHT) return false;
        return below < Math.min(reachUp(size), TARGET_BAND);
    }
}
