package adris.altoclef.util.helpers;

// (Tuning fire_is_danger, a fix of 29 Nov 2026, on) fire is danger for the survival chain: with fire in a cell the body is in,
// or a hit by fire with fire or lava beside the body, the chain steps out of it at once, to the nearest cell out of the fire
// (FireStep), and a water bucket goes down after if the buddy keeps burning (the dunk, as before). before, a burn with no
// bucket in the bag had no answer but punching the fire out, and that only while not walking: on a chest with its head in a
// hole in the ceiling, fire beside it, the buddy was hit 23 times in 14 s, from 20 to 2.3 health. the game's sources (26.3):
// BaseFireBlock.entityInside hurts with damageSources().inFire() what its box is in (Entity.checkInsideBlocks, the whole
// bounding box, deflated by 1.0E-5, not the feet alone); Entity.baseTick hurts with onFire() once a second of the fire
// ticks (remainingFireTicks % 20 == 0, out of lava); Entity.lavaHurt with lava(). pure: the game hands in what it sees
public final class FireDanger {
    private FireDanger() {
    }

    public static boolean on() {
        return Tuning.get("fire_is_danger", 0) > 0;
    }

    // a hit by fire, by the damage type's id (DamageTypes.IN_FIRE, ON_FIRE, LAVA, and CAMPFIRE, a fire too)
    public static boolean fireHit(String damageType) {
        if (damageType == null) return false;
        return switch (BasePack.plain(damageType)) {
            case "in_fire", "on_fire", "lava", "campfire" -> true;
            default -> false;
        };
    }

    // (Tuning fire_step_no_burn, a fault fix of 14 Dec 2026, on) the hit that sends the buddy a step out of the fire leaves out
    // "on_fire", the burning's own tick: a blaze's fireball sets the body alight with no fire cell to leave, and in a blaze fight
    // the fireballs light the ground all round, so every burn tick with fire near stepped the buddy one block, back and forth
    // nine times in 24 s, and each step cut the hiding and the run from 27 blazes short till the buddy burned
    // (realfort-vloerzicht-proef r2). fire in the body's cell still steps out, and so does a hit by fire, lava or a campfire
    public static boolean stepHit(String damageType, boolean noBurn) {
        if (!fireHit(damageType)) return false;
        return !noBurn || !"on_fire".equals(BasePack.plain(damageType));
    }

    public static boolean stepNoBurnOn() {
        return Tuning.get("fire_step_no_burn", 0) > 0;
    }

    // the step out of the fire now: fire in a cell the body is in, or a fresh hit by fire with fire or lava beside the body; never
    // under fire resistance, and never in lava (the lava escape has that)
    public static boolean stepOut(boolean on, boolean fireRes, boolean inLava, boolean bodyInFire, boolean fireHit, boolean fireNear) {
        return on && !fireRes && !inLava && (bodyInFire || fireHit && fireNear);
    }

    // (Tuning fire_loop_punch, a fix of 13 Dec 2026, on) the path that steps back into the fire it just stepped out of: on a lava
    // sea's rim with all nine rods the way home spliced its path back through one burning cell 279 times in ten minutes, and the
    // fire was punched out once, by chance, when no path ran (cascade t2c r152; look 246 saw 16 in 90 s). a step out from a cell
    // within one block of LOOP_STEPS earlier ones in the last LOOP_TICKS is a loop: the survival chain stands still for
    // PUNCH_TICKS at most and the fire under the buddy is punched out (breakFireWeTouch turns to it only while no path runs),
    // a player's answer; the next hold no sooner than PUNCH_AGAIN after. (23 Dec 2026) the window was 20 s: a way home whose longer
    // path came back to its burning cell every 15 s stepped out 14 times in four minutes without a third step in the window, the
    // portal 50 blocks on was passed over and a second one built (realfort-vuurpad.A r20)
    public static final long LOOP_TICKS = 1200;
    public static final long PUNCH_AGAIN = 400;
    public static final int LOOP_STEPS = 2;
    public static final long PUNCH_TICKS = 30;

    public static boolean loopPunchOn() {
        return Tuning.get("fire_loop_punch", 0) > 0;
    }

    // (Tuning fire_loop_near, a fault fix of 1 Jan 2027, on) the path that cuts the corner of a fire cell: the server burns the body
    // as it brushes past, and by the time the client hears of it no cell of the body holds fire, so the hold never began: 65 step
    // outs in 2.8 minutes from one fire diagonally beside the way home (realfort-netherbos-uit r3), each cutting the drink begun in
    // it. the hold counts and punches the fires in the cells beside the body too
    public static boolean loopNearOn() {
        return Tuning.get("fire_loop_near", 0) > 0;
    }

    // pure: the box whose cells are looked through for the loop's fire: the body's, or a block wider to the sides, no higher or lower
    public static net.minecraft.world.phys.AABB loopBox(net.minecraft.world.phys.AABB body, boolean beside) {
        return beside ? body.inflate(1, 0, 1) : body;
    }

    // (Tuning fire_step_reset, a fault fix of 16 Dec 2026, on) a step out or a punch hold belongs to the level and the body it
    // began with: in another level, after a death (a new player), or with the game clock behind its start, it is dropped. its
    // clock is the old level's game time, so a run that began in a new world with an earlier clock walked toward the dead
    // body's cell for 9.6 minutes, 1280 to 2200 blocks through the overworld (realfort-wrat1 r8 and r29, 15-16 Dec 2026)
    public static boolean stepResetOn() {
        return Tuning.get("fire_step_reset", 0) > 0;
    }

    // pure: whether what fireStep saw last (level, player, the game tick seenAt) is stale now: another level, a new body, or
    // a clock behind seenAt
    public static boolean stepStale(Object level, Object player, long seenAt, Object levelNow, Object playerNow, long now) {
        return level != levelNow || player != playerNow || now < seenAt;
    }

    // the step outs of the last LOOP_TICKS, by the block the body stood in; game time that went back (a new world) drops them all
    public static final class Loop {
        private final java.util.ArrayDeque<long[]> steps = new java.util.ArrayDeque<>();

        public void note(long now, int x, int y, int z) {
            trim(now);
            steps.addLast(new long[]{now, x, y, z});
        }

        // earlier step outs from a block within one of this one, in the last LOOP_TICKS
        public int near(long now, int x, int y, int z) {
            trim(now);
            int n = 0;
            for (long[] s : steps) {
                if (Math.abs(s[1] - x) <= 1 && Math.abs(s[2] - y) <= 1 && Math.abs(s[3] - z) <= 1) n++;
            }
            return n;
        }

        public boolean repeat(long now, int x, int y, int z) {
            return near(now, x, y, z) >= LOOP_STEPS;
        }

        public void clear() {
            steps.clear();
        }

        private void trim(long now) {
            if (!steps.isEmpty() && steps.peekLast()[0] > now) steps.clear();
            while (!steps.isEmpty() && now - steps.peekFirst()[0] > LOOP_TICKS) steps.pollFirst();
        }
    }
}
