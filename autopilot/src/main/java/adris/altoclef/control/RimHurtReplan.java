package adris.altoclef.control;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

// (Tuning rim_hurt_replan, a fix of 15 Dec 2026, on) a blow that leaves the feet off the movement under way, on a rim over a
// drop of 4 or lava, ends the path, so the next one starts from where the feet are. Baritone keeps a movement going while
// the feet are within 2 of the path (PathExecutor.possiblyOffPath), so the stale movement presses its own keys from where
// the body no longer is: a wither skeleton's blow put the buddy 2 blocks off a MovementAscend's source on fortress b3's
// rim, the ascend pressed forward and jump on the next tick, the jump lifted the feet out of the sneak that held the edge
// and the knock carried the body over, a fall of 11 into the lava (realfort-t2e r139, 15 Dec 2026); a blow during a
// wrong-Y jump off a sneak-held overhang at b4 the same way (realfort-t2e r96, 14 Dec 2026).
// - only on the ground, within the half second of a hurt (hurtTime), and only when the feet are on none of the path's
//   movements (PathExecutor tried the earlier and later ones first)
// - a rim: lava, or nothing to land on for 4 blocks, under a point within REACH of the body's centre on either axis
// - once a hurt: a path that starts on the rim starts from the block that bears the body (Baritone's pathStart), a block off
//   the feet, so its first movement has the feet off it as well; a cancel every tick of the hurt held the buddy still for the
//   hurt's half second, eleven cancels in a row (realfort-randklap-proef r5, t6, 15 Dec 2026). A new blow resets hurtTime
//   upward and counts as a fresh hurt
public final class RimHurtReplan {
    // the body's half width and half a block of slide beyond it
    static final double REACH = 0.8;
    // the game time of the last cancel and the hurtTime then
    private static long firedAt = Long.MIN_VALUE / 2;
    private static int firedHurt;

    private RimHurtReplan() {
    }

    public static boolean on() {
        return adris.altoclef.util.helpers.Tuning.get("rim_hurt_replan", 0) > 0;
    }

    // pure half: every gate has to hold
    static boolean decide(boolean on, boolean onGround, int hurtTime, boolean offEveryMovement, boolean rim) {
        return on && onGround && hurtTime > 0 && offEveryMovement && rim;
    }

    // a hurt not yet answered: hurtTime counts down a tick at a time, so the one of the last cancel would stand at
    // firedHurt - ticksSince now; above that, a new blow set it back up
    // (a game clock that went back, another world: nothing of the last cancel stands)
    static boolean fresh(int hurtTime, int firedHurt, long ticksSince) {
        return ticksSince < 0 || hurtTime > firedHurt - ticksSince;
    }

    // (RunMemory) the last answer
    public static long kept() {
        return firedAt == Long.MIN_VALUE / 2 ? 0 : 1;
    }

    public static void forget() {
        firedAt = Long.MIN_VALUE / 2;
        firedHurt = 0;
    }

    // a drop of KnockSteer.DROP or lava under one of the eight points round the centre at REACH, the feet's top at top
    static boolean rimBeside(double x, double z, int top, KnockSteer.Cells cells) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (KnockSteer.deepUnder(x + dx * REACH, z + dz * REACH, top, cells)) return true;
            }
        }
        return false;
    }

    // called by PathExecutor when the feet are on none of the path's movements; true: cancel the path
    public static boolean shouldReplan(Player p, Level level) {
        if (p == null || level == null || !on() || !p.onGround() || p.hurtTime <= 0) return false;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        KnockSteer.Cells cells = new KnockSteer.Cells() {
            public boolean solid(int x, int y, int z) {
                at.set(x, y, z);
                return !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
            }

            public boolean lava(int x, int y, int z) {
                at.set(x, y, z);
                return level.getFluidState(at).is(FluidTags.LAVA);
            }
        };
        long now = level.getGameTime();
        if (!fresh(p.hurtTime, firedHurt, now - firedAt)) return false;
        int top = (int) Math.floor(p.getY() + 1.0E-3);
        if (!decide(true, true, p.hurtTime, true, rimBeside(p.getX(), p.getZ(), top, cells))) return false;
        firedAt = now;
        firedHurt = p.hurtTime;
        return true;
    }
}
