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

    // (the critic, 17 Dec 2026) a melee mob whose next blow kills goes before a dig: in at OVER_DIG_IN blocks, out at OVER_DIG_OUT, the
    // path paused for at most OVER_DIG_TICKS until none was near for OVER_DIG_REST ticks. No line asked: a dig stands in its own
    // corner, which hid the skeleton of run 4 until two ticks before its blow
    public static final double OVER_DIG_IN = 4.5;
    public static final double OVER_DIG_OUT = 6;
    public static final double OVER_DIG_RISE = 2.4;
    public static final float OVER_DIG_HP = 5.5F;
    public static final int OVER_DIG_TICKS = 40;
    public static final int OVER_DIG_REST = 100;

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

    // the totem before the path's dig: a run that ended at a wall took the pickaxe at 1 hp with a wither skeleton 9 blocks off, and
    // its blow came 45 ticks later on the pickaxe (totem-proef run 4, 17 Dec 2026). only once the next blow kills (hp with the
    // absorption): from 10 hp two blows would use the ticks up and the third would find the pickaxe again. escapes: a dig out of
    // lava, a wall or in the air, which goes on. a block put down or food keeps the hand. foe: the nearest, in blocks
    public static boolean overDig(boolean run, boolean digs, boolean otherUse, boolean escapes, float hp, double foe, boolean holding, int held) {
        return run && digs && !otherUse && !escapes && hp <= OVER_DIG_HP && foe <= (holding ? OVER_DIG_OUT : OVER_DIG_IN)
                && held < OVER_DIG_TICKS;
    }

    // a totem went off: one fewer than a tick ago, from the hand, and the hp of one that went off (1, and what came since)
    public static boolean popped(int before, int now, boolean held, float hp) {
        return held && now < before && hp <= 4;
    }
}
