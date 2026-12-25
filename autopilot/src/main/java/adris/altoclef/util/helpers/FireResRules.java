package adris.altoclef.util.helpers;

// when to drink a potion of fire resistance, as answers. no world in here: the food chain reads the bag, the effect and the
// blazes and asks. the effect takes every fire damage there is (LivingEntity.hurtServer refuses IS_FIRE with it on): the
// burning, a blaze's or a ghast's fireball, lava. fire was a third of all the damage taken in the nether in thirty attempts,
// a blaze's fireballs another sixth
public final class FireResRules {

    // a blaze this close counts as a fight coming: the drink takes 32 ticks, and the first fireball sets us burning for five
    // seconds, so it goes down before the fight rather than in it
    public static final double BLAZE_RANGE = 16;
    // a running effect with this little left is drunk again while the fire is still about
    public static final int REDRINK_TICKS = 200;
    // (Tuning fire_drink_exposed) a blaze sees and shoots this far (Blaze's attack goal follows a target to 48)
    public static final double EXPOSED_RANGE = 48;
    public static final String EXPOSED_SWITCH = "fire_drink_exposed";
    // (Tuning drink_hold_contact) a melee foe with a line this close holds the drink, and during a committed run one this close
    // with or without a line (a chaser round a corner is still on our heels)
    public static final double CONTACT_HOLD = 6;
    public static final double RUN_HOLD = 12;
    public static final String CONTACT_SWITCH = "drink_hold_contact";
    public static final String SHIELD_RISING_SWITCH = "drink_shield_rising";

    // (Tuning drink_hold_effect) the drink's 32 ticks and the swap to it: with more than this left of a running effect, a burn is
    // no hurry yet
    public static final int EFFECT_COVERS = 40;
    public static final String EFFECT_SWITCH = "drink_hold_effect";

    private FireResRules() {
    }

    // (Tuning drink_hold_contact, a fix of 3 Dec 2026) the drink is 1.6 s at a fifth of the speed with no shield: not with a
    // melee foe on us. in lava or burning (fire, the burn after it) and at an edge in a blaze's sight (exposed, steering 217)
    // the drink goes down whatever is close. melee: the nearest melee foe's distance (infinite for none); sees: it has a line
    // to us; running: a committed run is on
    public static boolean contactHolds(boolean on, boolean inLava, boolean onFire, boolean exposed, boolean running, double melee,
                                       boolean sees) {
        if (!on || inLava || onFire || exposed) return false;
        return melee <= RUN_HOLD && running || melee <= CONTACT_HOLD && sees;
    }

    // (Tuning drink_hold_effect, a fix of 25 Dec 2026) whether a burn is a reason to drink with a melee foe on us: only once the
    // effect is about to end. while it runs the fire takes nothing, and the drink costs 1.6 s with the pack at our heels
    public static boolean burnPresses(boolean on, boolean onFire, int effectTicks) {
        return onFire && !(on && effectTicks > EFFECT_COVERS);
    }

    // (Tuning fire_drink_exposed, steering 217) a fireball's push is what throws us off a bridge or a rim into lava or a deep
    // drop, and with the effect on there is no push. so a blaze in range with a line to us while we stand at such an edge is
    // as good a reason to drink as a burn. blazeSees: the blaze within range has a clear line to our eyes. onEdge: lava or a
    // lethal drop within a knock of our feet (LavaShore.edgeNear)
    public static boolean exposed(boolean on, double blazeDistance, boolean blazeSees, boolean onEdge) {
        return on && blazeDistance <= EXPOSED_RANGE && blazeSees && onEdge;
    }

    // effectTicks: what is left of a fire resistance effect on us, 0 for none. blazeDistance: the nearest blaze, infinite for none
    public static boolean wantsToDrink(boolean hasPotion, int effectTicks, boolean onFire, double blazeDistance) {
        if (!hasPotion || effectTicks > REDRINK_TICKS) return false;
        return onFire || blazeDistance <= BLAZE_RANGE;
    }

    // (Tuning drink_shield_rising) a drink or a meal waits while the shield is in use, rising or blocking: a press in the rising
    // ticks takes the right click the shield holds, and the meal's stop then lets the shield go (FoodChain.shieldUp)
    public static boolean shieldHoldsMeal(boolean blocking, boolean shieldInUse) {
        return blocking || shieldInUse;
    }

    // a stop asked of the food chain (the lava escape asks one for as long as it runs) holds every bite, but not a wanted fire
    // resistance drink in lava: that drink is a way out too. the MLG and falling checks are not this rule's and still hold it
    public static boolean stopHolds(boolean stopAsked, boolean inLava, boolean wantsDrink) {
        return stopAsked && !(inLava && wantsDrink);
    }
}
