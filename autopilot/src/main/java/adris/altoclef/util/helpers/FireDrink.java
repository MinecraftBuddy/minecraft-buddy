package adris.altoclef.util.helpers;

import java.util.Locale;

// (Tuning fire_drink_hold, a fix of 1 Dec 2026, on) the potion of fire resistance drunk while the buddy burns: in lava or on
// fire, with no fire resistance (none, or FireResRules.REDRINK_TICKS or less left) and the potion in the hand or the bag, the
// drink goes first and is held to its end (32 ticks). Knocked into a shallow lava pool by a magma cube with four potions in
// the bag, the buddy's drink began four or five times in 5 s and never ended, and the buddy burned to death (row E1111-1055.5,
// two of the three anchor runs read on 1 Dec). What cut it, each a tick at a time:
// - the lava escape's stop on the food chain (FireResRules.stopHolds) let a drink by only while the feet were in the lava:
//   each tick of the surface bob, the hop out and the shore while burning dropped the use key (one drink went down at 2.7 hp,
//   out of the lava, once the escape had ended);
// - the mob defense stood down for the drink only in the lava (FoodChain.drinkInLava, now drinkFirst), and a drink was no
//   meal to needsToEat(), which the aura, the kill tasks and the slot handler ask: out of it the weapon was swapped in, the
//   shield raised (no drink starts while blocking) and the swings went on;
// - the route's hold on the way kept the potion for the blazes for the first 2 s in lava ("the potion kept for the blazes, on
//   fire, 18.7 hp"), and a hold that said keep again mid-drink dropped it;
// - the cut watch (meal_hand_hold) took five cuts in 10 s for a hand taken by something else and backed the drink off 3 s.
// With the rule the escape still moves and jumps (moving cuts no drink in vanilla: only a slot change, a release of the use key
// or another use does), the fights and the hand's swaps wait for the drink, the holds are not asked once it is pressed, the
// way's hold lets go at once in lava, and the cut watch never backs a fire drink off. Off: as before. Pure; the food chain,
// the mob defense, FireRes's way hold and the slot handler play it
public final class FireDrink {
    public static final String SWITCH = "fire_drink_hold";

    // the press stays fresh this many ticks: the chains that ask before the food chain's turn in a tick (the mob defense, the
    // aura) see the last tick's press
    public static final long PRESS_FRESH = 1;

    private FireDrink() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // the burn a drink is for: in lava or on fire. (FireResRules.wantsToDrink has already said the effect is gone or ending and
    // a potion is at hand)
    public static boolean burning(boolean inLava, boolean onFire) {
        return inLava || onFire;
    }

    // (Tuning fire_drink_gap, a fault fix of 16 Dec 2026, on) a drink for a burn holds through a gap in the burn of up to
    // BURN_GAP ticks. standing in a fire block the client's on-fire flag drops between the block's hits (121 of 662 hits read
    // "not burning"), each drop let go of the use key 4 ticks into the drink, and 585 drinks began and none went down while the
    // buddy burned for 18 minutes and died with four potions in the bag (realfort-wrat1 r24, 16 Dec 2026, look 272)
    public static final String GAP_SWITCH = "fire_drink_gap";
    public static final long BURN_GAP = 20;

    public static boolean gapOn() {
        return on() && Tuning.get(GAP_SWITCH, 0) > 0;
    }

    // the burn now, or one at burnAt (game tick) no more than BURN_GAP ticks back with the rule on. a stamp from the future is a
    // new world's clock
    public static boolean burnLately(boolean on, boolean burningNow, long now, long burnAt) {
        if (burningNow) return true;
        return on && burnAt != Long.MIN_VALUE && now >= burnAt && now - burnAt <= BURN_GAP;
    }

    // (Tuning fire_drink_edge, a fault fix of 20 Dec 2026, on) a drink begun at an edge in a blaze's sight (fire_drink_exposed) and
    // at the mouth goes on though the blaze is out of sight or the edge behind the buddy: the sight was asked again every tick, a
    // step down ended it, and with the potion in the hand the climb back up placed no block: 18 drinks begun in 134 s, none
    // drunk (realfort-bos r43.B). of 39 such stretches in five days 8 never got the potion down. a drink lasts 32 ticks
    public static final String EDGE_SWITCH = "fire_drink_edge";
    public static final long EDGE_GAP = 40;

    public static boolean edgeOn() {
        return Tuning.get(EDGE_SWITCH, 0) > 0;
    }

    // the edge and the sight at exposedAt (game tick) still count at now for a drink whose potion is in use. a stamp from the
    // future is a new world's clock
    public static boolean edgeHolds(boolean on, boolean usingPotion, long now, long exposedAt) {
        return on && usingPotion && exposedAt != Long.MIN_VALUE && now >= exposedAt && now - exposedAt <= EDGE_GAP;
    }

    // a press of the drink at pressedAt (game tick) still counts at now. a stamp from the future is a new world's clock
    public static boolean pressedLately(boolean on, long now, long pressedAt) {
        return on && pressedAt != Long.MIN_VALUE && now >= pressedAt && now - pressedAt <= PRESS_FRESH;
    }

    // the drink is under way: pressed lately (or the use on with the potion) while burning, and the press not backing off (the
    // use did not start after its presses: then nothing is held, and the fights get the hand back)
    public static boolean holds(boolean on, boolean pressedLately, boolean usingPotion, boolean burning, boolean backingOff) {
        return on && burning && (pressedLately || usingPotion) && !backingOff;
    }

    // a hold that keeps the potion for the blazes (the way's, the trade's, the box's) is not asked while the drink is under way:
    // a keep said mid-drink dropped it
    public static boolean skipsHolds(boolean on, boolean underWay) {
        return on && underWay;
    }

    // the lava escape asks the food chain to stop for as long as it runs. a wanted drink goes by it in the lava
    // (FireResRules.stopHolds) and, with the rule, while burning out of it too: the bob at the surface, the hop out, the shore
    public static boolean stopHolds(boolean on, boolean stopAsked, boolean inLava, boolean onFire, boolean wantsDrink) {
        if (!on) return FireResRules.stopHolds(stopAsked, inLava, wantsDrink);
        return stopAsked && !(wantsDrink && burning(inLava, onFire));
    }

    // the mob defense stands down for a wanted drink (its shields, swings and weapon swaps cut it): in the lava as before, and
    // with the rule on fire out of it too, while the press is not backing off and no lit creeper has the buddy boxed in (the
    // food chain waits for the shield or the cap then, and a stand down would leave neither)
    public static boolean standDown(boolean on, boolean inLava, boolean onFire, boolean wantsDrink, boolean backingOff, boolean boxedIn) {
        if (!wantsDrink) return false;
        if (inLava) return true;
        return on && onFire && !backingOff && !boxedIn;
    }

    // the way's hold (RouteRules.wayLetGo) waited 2 s or 12 hp in lava: burning in it the potion goes down at once. the reason
    // for the hold's line, null when the way's own rule decides
    public static String lavaLetGo(boolean on, boolean inLava, boolean onFire, double health) {
        if (!on || !inLava || !onFire) return null;
        return String.format(Locale.ROOT, "burning in lava at %d hp", Math.round(health));
    }

    // the cut watch (meal_hand_hold) backs a meal off after CUT_LIMIT cuts; never a fire drink, which starts again at once
    // and does not count for a later meal
    public static boolean cutWatchApplies(boolean mealHandHold, boolean on, boolean fireDrink) {
        return mealHandHold && !(on && fireDrink);
    }

    // a swap of the hand to another item while the drink is under way is refused (the potion itself is the drink's own)
    public static boolean refusesSwap(boolean underWay, boolean toPotion) {
        return underWay && !toPotion;
    }

    // the tick a fire drink's use ends short of its swallow, for a line that says what had the hand (the cut was silent):
    // a use on at the last step and off now, with more than BiteRules.CUT_LEFT ticks to go then. a step more than GAP ticks
    // after the last starts afresh
    public static final long GAP = 20;

    public static final class Cuts {
        private boolean wasUsing;
        private int left;
        private long lastTick = Long.MIN_VALUE;

        public boolean step(boolean using, int remaining, long tick) {
            if (lastTick == Long.MIN_VALUE || tick < lastTick || tick - lastTick > GAP) wasUsing = false;
            lastTick = tick;
            boolean cut = wasUsing && !using && left > BiteRules.CUT_LEFT;
            wasUsing = using;
            if (using) left = remaining;
            return cut;
        }

        // the ticks the cut use still had to go
        public int left() {
            return left;
        }

        public void clear() {
            wasUsing = false;
            left = 0;
            lastTick = Long.MIN_VALUE;
        }
    }
}
