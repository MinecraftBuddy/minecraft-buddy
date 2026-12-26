package adris.altoclef.util.helpers;

/**
 * (the buddy's fork, Tuning totem_hand, on since 21 Dec 2026; built 17 Dec) when a totem of undying is held in the main hand, in numbers; TotemHand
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
    // what a mob's jump adds to its height
    public static final double JUMP = 1.25;
    public static final float OVER_DIG_HP = 5.5F;
    public static final int OVER_DIG_TICKS = 40;
    public static final int OVER_DIG_REST = 100;
    // (the critic, 17 Dec 2026 23:55) the ticks a bite or a drink takes (32) and a margin: what wither, fire and lava do in them
    public static final int LETHAL_TICKS = 36;
    // (the critic, 18 Dec 2026 00:50) a melee mob about level whose next blow kills, in a fight too: in at MELEE_IN blocks, out at
    // MELEE_OUT (each swap back resets the sword's charge)
    public static final double MELEE_IN = 3.5;
    public static final double MELEE_OUT = 5;

    private TotemRules() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // a fight keeps its sword whatever the health: it is cornered, and the blows end it
    public static boolean wants(boolean run, boolean fight, float hp, boolean burns) {
        return wants(run, fight, hp, burns, false);
    }

    // lethal: the next tick of wither, fire or lava kills (lethal below), in a fight too: a sword stops no wither tick
    public static boolean wants(boolean run, boolean fight, float hp, boolean burns, boolean lethal) {
        if (hp <= 0) return false;
        if (lethal) return true;
        if (fight) return false;
        return run ? hp <= RUN_HP : burns && hp <= BURN_HP;
    }

    // the hand is somebody else's now: an item in use, a block being broken or placed, a fall with the bucket, or taken a moment ago
    public static boolean yields(boolean using, boolean working, boolean falling, long sinceTaken) {
        return yields(using, working, falling, sinceTaken, false);
    }

    // what keeps the hand from the totem: a held click. lethal: a dig does not (totem8-proef run 2, 18 Dec 2026: the path held the left
    // click on a block, the totem gave way to the pickaxe all along and the blow at 1.5 hp landed with the pickaxe in hand); a
    // block put down keeps it for its click
    public static boolean working(boolean leftClick, boolean rightClick, boolean lethal) {
        return rightClick || leftClick && !lethal;
    }

    // a bite or drink of the main hand under way when the next tick or blow kills: ended, the totem takes the hand (totem9-proef
    // run 5, 18 Dec 2026: a bite began the tick before the blow became lethal and kept the hand; the blow landed with beef in hand).
    // A pop gives more than any meal finishing (regeneration II 45 s, absorption II, fire resistance); not mid fall with the bucket
    public static boolean endsUse(boolean lethal, boolean mainHandUse, boolean falling) {
        return lethal && mainHandUse && !falling;
    }

    // lethal: a block put down keeps the hand for the tick of its click only (food and the sword do not take it then)
    public static boolean yields(boolean using, boolean working, boolean falling, long sinceTaken, boolean lethal) {
        return using || working || falling || sinceTaken >= 0 && sinceTaken < (lethal ? 2 : YIELD_TICKS);
    }

    // what wither, fire and lava do in the next LETHAL_TICKS, in hp (26.3: wither 1 every 40 >> amplifier ticks, fire 1 when the
    // fire ticks are a multiple of 20, lava 4 with 10 ticks between hits). witherAmp -1: none. burning and inLava only without
    // fire resistance. poison stops at 1 hp and is left out
    public static float tickDamage(int witherAmp, boolean burning, boolean inLava) {
        float damage = 0;
        if (witherAmp >= 0) {
            int every = Math.max(1, 40 >> Math.min(witherAmp, 5));
            damage += (LETHAL_TICKS + every - 1) / every;
        }
        if (inLava) damage += 4 * ((LETHAL_TICKS + 9) / 10);
        else if (burning) damage += (LETHAL_TICKS + 19) / 20;
        return damage;
    }

    // (the critic, 17 Dec 2026 23:55) the effects kill before a bite ends: the totem holds the hand through the tick, in a fight too,
    // and no bite or drink starts (TotemHand.holdsThrough). totem5-proef run 2: a run withered to 1 hp, the bite gate opened at 14
    // blocks, the beef took the hand, and the next wither tick killed with the totem in the hotbar. The pop is the cure: it clears
    // the wither, then regeneration II, absorption and fire resistance. hp with the absorption
    public static boolean lethal(float hp, int witherAmp, boolean burning, boolean inLava) {
        float damage = tickDamage(witherAmp, burning, inLava);
        return damage > 0 && hp > 0 && hp <= damage;
    }

    // in lava with no fire resistance and this little left, hp with the absorption, the hand is the totem's alone (Tuning totem_lava_hold):
    // the pillar out of the lava picked its block again each tick and the trainee died with the totem in the hotbar and cobblestone in the
    // hand (realfort-dag14anker-proef run 6). not lethal's line, which counts lava without armour and is true at 16 hp, where the climb
    // out is still the way. The pop gives fire resistance for 40 s, and the climb goes on
    public static final float LAVA_LAST_HP = 6;

    public static boolean lavaHold(boolean inLava, boolean fireRes, float life) {
        return inLava && !fireRes && life > 0 && life <= LAVA_LAST_HP;
    }

    // the totem before the path's dig: a run that ended at a wall took the pickaxe at 1 hp with a wither skeleton 9 blocks off, and
    // its blow came 45 ticks later on the pickaxe (totem-proef run 4, 17 Dec 2026). only once the next blow kills (hp with the
    // absorption): from 10 hp two blows would use the ticks up and the third would find the pickaxe again. escapes: a dig out of
    // lava, a wall or in the air, which goes on. a block put down or food keeps the hand. foe: the nearest, in blocks
    public static boolean overDig(boolean run, boolean digs, boolean otherUse, boolean escapes, float hp, double foe, boolean holding, int held) {
        return overDig(run, digs, otherUse, escapes, hp, foe, holding, held, false);
    }

    // lethal: a tick of wither or fire would come on the pickaxe; the pause is OVER_DIG_TICKS, a wither tick's period
    public static boolean overDig(boolean run, boolean digs, boolean otherUse, boolean escapes, float hp, double foe, boolean holding, int held,
                                  boolean lethal) {
        return digs && !otherUse && !escapes && held < OVER_DIG_TICKS
                && (lethal || run && hp <= OVER_DIG_HP && foe <= (holding ? OVER_DIG_OUT : OVER_DIG_IN));
    }

    // a foe too far over or under the feet for its blow, rise its height over them. (Tuning totem_jump_reach, a fix of 26 Dec 2026, on)
    // one below is not while its head comes up to the feet in a jump: on a pillar of three a bite put the totem away at 2 hp, and the
    // piglin at its foot jumped and killed (realfort-afschudden.B r80). pure
    public static boolean outOfLevel(double rise, double height, boolean jumps) {
        double under = jumps ? Math.max(OVER_DIG_RISE, height + JUMP) : OVER_DIG_RISE;
        return rise >= OVER_DIG_RISE || -rise >= under;
    }

    // one blow of a kind's melee as MobThreat has it (through iron 15 on Normal); a hostile kind with no row: a plain melee mob
    public static double hitOf(String kind, int size) {
        return MobThreat.known(kind) ? MobThreat.of(kind, size).hit() : MobThreat.ANY.hit();
    }

    // the raw damage of a hit that does `iron` through armour 15 and no toughness (MobThreat's rows): afterArmour turned round
    public static double rawFromIron(double iron) {
        double lo = 0, hi = 100;
        for (int i = 0; i < 60; i++) {
            double mid = (lo + hi) / 2;
            if (DangerMeter.afterArmour(mid, 15, 0) < iron) lo = mid;
            else hi = mid;
        }
        return (lo + hi) / 2;
    }

    // a mob's raw damage on the difficulty (26.3 Player.hurt: Easy min(d / 2 + 1, d), Hard d x 1.5, Peaceful none); id as Difficulty
    public static double onDifficulty(double raw, int difficulty) {
        return switch (difficulty) {
            case 0 -> 0;
            case 1 -> Math.min(raw / 2 + 1, raw);
            case 3 -> raw * 1.5;
            default -> raw;
        };
    }

    // (the critic, 18 Dec 2026 00:50) the next blow of that kind through the buddy's own armour on the world's difficulty: a wither
    // skeleton's through diamond on Normal is 2.24, through iron on Hard 7.68; a fixed line would take the sword from fights it wins.
    // Enchanted protection is left out, so the blow is counted a little high
    public static double blow(double iron, int difficulty, double armour, double toughness) {
        return DangerMeter.afterArmour(onDifficulty(rawFromIron(iron), difficulty), armour, toughness);
    }

    // the same from the raw damage itself (a mob's own and its weapon's)
    public static double blowRaw(double raw, int difficulty, double armour, double toughness) {
        return DangerMeter.afterArmour(onDifficulty(raw, difficulty), armour, toughness);
    }

    // (Tuning totem_blaze_bite, a fix of 26 Dec 2026, on) a blaze within BITE_IN bites: 6 raw once a second, 3.12 through iron 15
    // (26.3 BlazeAttackGoal, within 2 feet to feet; the margin is its hover). it was left out of the blows as a shooter from far off:
    // realfort-t3f run 42 was bitten from 19.8 to 1.6 hp in a corner and died with the totem in the hotbar and the sword in hand
    public static final double BITE_IN = 2.5;
    public static final double BITE_OUT = 3.5;
    public static final double BITE = 3.12;

    // the bite of the nearest blaze through the buddy's armour, 0 with none in its reach. held: the bite killed a tick ago
    public static double bite(double at, boolean held, int difficulty, double armour, double toughness) {
        return at <= (held ? BITE_OUT : BITE_IN) ? blow(BITE, difficulty, armour, toughness) : 0;
    }

    // totem7-proef run 1: cornered at 2 hp by three wither skeletons, the totem gave the hand to the sword and the next blow killed.
    // The totem and the shield hold till the pop, and no swing opens the shield (TotemHand.holdsThrough). hp with the absorption
    public static boolean meleeKills(float hp, double blow) {
        return hp > 0 && blow > 0 && hp <= blow;
    }

    // (totem9-proef run 1, totem10-proef run 8, 18 Dec 2026) lethal dropped for a tick at 1 to 2 hp with the wither skeleton still at
    // 2.3 (the foe a moment out of the tracker's list or a step too high), the sword took the hand for a second and the totem came
    // back. Lethal holds LETHAL_HOLD_TICKS after it was last true; sinceLethal: the ticks since then
    public static final int LETHAL_HOLD_TICKS = 10;

    // (a fault fix of 21 Dec 2026) a fall whose landing kills is a lethal tick too: realfort-totemkit-proef run 3 was knocked off a rim
    // in the nether by a ghast's ball at 18 hp, fell 32 blocks with the totem in the hotbar and died of the landing, no totem gone off.
    // landed: the fall's landing is known (MLGBucketTask.forecast; none over the void, where no totem helps); damage: what the landing
    // costs after armour and effects (none into water); life: hp with the absorption
    public static boolean fallKills(boolean falling, boolean landed, double damage, float life) {
        return falling && landed && life > 0 && damage >= life;
    }

    // a fall gives the hand to the bucket only while there is something to clutch with: in the nether the water bucket is no clutch
    // item, the fall chain says "no clutch item", and the hand held cobblestone through the whole fall of run 3
    public static boolean fallYields(boolean falling, boolean clutch) {
        return falling && clutch;
    }

    public static boolean lethalHeld(boolean lethal, long sinceLethal) {
        return lethal || sinceLethal >= 0 && sinceLethal < LETHAL_HOLD_TICKS;
    }

    // a totem went off: one fewer than a tick ago, from the hand, and the hp of one that went off (1, and what came since)
    // (hp 0: the death emptied the bag, no totem went off; totem8-proef run 2 logged one)
    public static boolean popped(int before, int now, boolean held, float hp) {
        return held && now < before && hp > 0 && hp <= 4;
    }
}
