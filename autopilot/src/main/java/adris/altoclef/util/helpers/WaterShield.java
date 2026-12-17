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

    /** Ticks in all the buddy stands with the shield up for raised tridents on dry land before its path goes on. */
    public static final int LAND_STAND_TICKS = 60;
    /** Ticks after the last of that stand in which a raised trident raises no shield on land while a path waits. */
    public static final int LAND_REST_TICKS = 200;

    /**
     * (Tuning land_trident_limit, a fix of 17 Dec 2026, on) the same lock on dry land with nothing committed: a drowned in the
     * water ten blocks off kept its trident up, and the buddy stood for it on a live path for two and a half minutes, until a
     * shield broke (heks6 run 9). A stand of three seconds, then the path goes on for ten before the next one.
     * {@code stood}: the ticks stood so far ({@link #stood}); {@code since}: ticks since the last of them.
     */
    public static boolean landTridentSkipped(boolean on, boolean trident, boolean committed, boolean hasPath, int stood, long since) {
        return on && trident && !committed && hasPath && stood >= LAND_STAND_TICKS && since <= LAND_REST_TICKS;
    }

    /** The count of ticks stood with this one added: from one again after a rest. */
    public static int stood(int before, long since) {
        return since < 0 || since > LAND_REST_TICKS ? 1 : before + 1;
    }
}
