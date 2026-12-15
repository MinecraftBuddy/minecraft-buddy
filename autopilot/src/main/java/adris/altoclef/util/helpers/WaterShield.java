package adris.altoclef.util.helpers;

/**
 * (Tuning water_shield_no_pause, a fix of 10 Dec 2026, on) the shield in the water, for MobDefenseChain. Pure, so that
 * WaterShieldTest runs without the game's registries. A stand with the shield (sneak held, the path paused) sank the
 * buddy and held it afloat for 45 s under three drowned, until the shield broke at 12 hp (t1z run 65, 9 Dec 2026).
 */
public final class WaterShield {
    private WaterShield() {}

    /** The shield's stand (sneak, the path paused) only out of the water: {@code wetNoPause} the switch on and in the water. */
    public static boolean standsStill(boolean stand, boolean wetNoPause) {
        return stand && !wetNoPause;
    }

    /**
     * A drowned's raised trident is no reason to raise the shield while a path is under way in the water: the raised shield
     * swims at a fifth of the speed, and the trident stays raised for as long as the drowned has a target, so the shield
     * never came down (the same lock run_shield_no_pause took out of the runs).
     */
    public static boolean tridentSkipped(boolean on, boolean trident, boolean inWater, boolean pathing) {
        return on && trident && inWater && pathing;
    }
}
