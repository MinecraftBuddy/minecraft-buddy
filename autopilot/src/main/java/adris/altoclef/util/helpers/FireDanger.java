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

    // the step out of the fire now: fire in a cell the body is in, or a fresh hit by fire with fire or lava beside the body; never
    // under fire resistance, and never in lava (the lava escape has that)
    public static boolean stepOut(boolean on, boolean fireRes, boolean inLava, boolean bodyInFire, boolean fireHit, boolean fireNear) {
        return on && !fireRes && !inLava && (bodyInFire || fireHit && fireNear);
    }
}
