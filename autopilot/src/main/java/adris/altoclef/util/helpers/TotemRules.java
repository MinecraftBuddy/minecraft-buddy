package adris.altoclef.util.helpers;

/**
 * (the buddy's fork, Tuning totem_hand, off: 17 Dec 2026) when a totem of undying is held in the main hand, in numbers; TotemHand
 * does the holding. Of 53 deaths in 72 hours 38 stood at 8 hp or less for two seconds or more, 31 of them in a run, the sword idle in
 * the hand in 13. The game takes a totem from either hand, so the shield stays where it is and nothing is clicked.
 */
public final class TotemRules {
    public static final String SWITCH = "totem_hand";
    // in a run, and for fire, lava, poison or the wither outside a fight
    public static final float RUN_HP = 10;
    public static final float BURN_HP = 8;
    // something else took the hand (a block for the path, food, a tool, the bucket): it keeps it this long
    public static final int YIELD_TICKS = 20;
    // from the bag into the hotbar: standing still with nothing about, one try in this many ticks
    public static final int BRING_TICKS = 200;

    private TotemRules() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // a fight keeps its sword whatever the health: it is cornered, and the blows end it
    public static boolean wants(boolean run, boolean fight, float hp, boolean burns) {
        if (fight || hp <= 0) return false;
        return run ? hp <= RUN_HP : burns && hp <= BURN_HP;
    }

    // the hand is somebody else's now: an item in use, a block being broken or placed, a fall with the bucket, or taken a moment ago
    public static boolean yields(boolean using, boolean working, boolean falling, long sinceTaken) {
        return using || working || falling || sinceTaken >= 0 && sinceTaken < YIELD_TICKS;
    }

    // a totem went off: one fewer than a tick ago, from the hand, and the hp of one that went off (1, and what came since)
    public static boolean popped(int before, int now, boolean held, float hp) {
        return held && now < before && hp <= 4;
    }
}
