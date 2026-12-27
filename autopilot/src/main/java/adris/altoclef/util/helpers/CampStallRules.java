package adris.altoclef.util.helpers;

/**
 * (Tuning camp_stall, a fix of 23 Nov 2026, on) A stall clock for every walk to the blaze camp. The walk had two give-ups
 * and neither held for the fire-proof camp at a pillbox's open side: the corner give-up asks for no fire-proof camp, the
 * near walk for no camp spot of its own. With the spawner across a lava-sea gap, 114 path searches got no further than
 * 0-1 blocks from a ridge's tip and the walk went on for 20 minutes, until the stall ended the run (box 2 heel-226-mc2 r1,
 * look 235). Now a walk that comes no closer to its camp for STALL_S of its own time, still farther than NEAR, drops the
 * spawner for the run: the pick and the walk back to the spawner the rods came from both pass it over, and the search for
 * another spawner takes over. The camp itself is not picked again: where the buddy stands is not changed here.
 */
public final class CampStallRules {

    // the walk's own seconds with no gain of RouteRules.CAMP_PROGRESS on its best distance to the camp
    public static final double STALL_S = 90;
    // within this many blocks of the camp the walk goes on: the blazes come that far, the near walk and the fight take over
    public static final double NEAR = 8;

    private CampStallRules() {
    }

    public static boolean on() {
        return Tuning.get("camp_stall", 0) > 0;
    }

    // within this many blocks a stalled walk bans the spawner for the run (the camp cut off from this side of the fortress);
    // farther, it is a long walk that found no way from where it stands: the spawner is dropped for the ban book's 5 minutes
    // and stays kept (spawner_keep walks back to it later), and only a second such drop of the same spawner bans it for the
    // run. a walk back from 183 blocks after the trade dropped the only spawner known for good, with wart, cream and the
    // potion in the bag (cascade heel-234 r4, 23 Nov)
    public static final double RUN_RANGE = 128;

    // whether the walk to the camp gives its spawner up: stalled for STALL_S, its best distance still beyond NEAR
    public static boolean giveUp(boolean on, long stallTicks, Double best) {
        return on && best != null && best > NEAR && stallTicks >= Math.round(STALL_S * 20);
    }

    // (Tuning camp_stall_gaps, a fix of 29 Nov 2026, on) the stall clock of the give-up counts the time between two of the
    // walk's own ticks too, up to GAP_MAX a gap: the chases of blazes 7-12 blocks above with no path to them took the wheel
    // from the walk again and again, the walk's own ticks added up to 90 s only after 15 minutes at the spawner, and the run
    // stalled out there (cascade realfort-t1a r35, 29 Nov). A rod gained in between starts the clock again: the fight got
    // somewhere without the camp
    public static final long GAP_MAX = 1200;

    public static boolean gapsOn() {
        return Tuning.get("camp_stall_gaps", 0) > 0;
    }

    // the ticks a step of the walk adds to the give-up's clock: the step's own (RouteRules.exitTicks), or with the gaps on the
    // whole time since the walk's last tick, at most GAP_MAX
    public static long clockTicks(boolean gaps, long lastTick, long now) {
        if (lastTick < 0 || now < lastTick) return 0;
        long gap = now - lastTick;
        if (gap <= 20) return gap;
        return gaps ? Math.min(gap, GAP_MAX) : 0;
    }

    // (Tuning camp_stall_shelter, a fault fix of 27 Dec 2026, on) the ghast shelter's waits are no failing walk: 85 of the 90 s that
    // dropped a spawner 525 blocks off were spent in cover (realfort-blazepoeder-proef r2), and 89 of the last 92 s of one that ended
    // a run with 8 rods in hand (omwegkamp r5). They come off the give-up's clock, SHELTER_MAX at most until the walk comes nearer
    // again, so a camp the ghast keeps the buddy from for good is still given up
    public static final long SHELTER_MAX = 2400;

    public static boolean shelterOn() {
        return Tuning.get("camp_stall_shelter", 0) > 0;
    }

    // the ticks to leave out of a step of that many: those held by the shelter in it, as far as the walk's allowance goes
    public static long shelterOff(boolean on, long step, long held, long used) {
        return on ? Math.max(0, Math.min(Math.min(step, held), SHELTER_MAX - used)) : 0;
    }

    // whether that give-up bans the spawner for the run: near enough, or dropped so once before
    public static boolean forRun(double best, boolean droppedBefore) {
        return best <= RUN_RANGE || droppedBefore;
    }

    // (Tuning camp_left, a fix of 30 Nov 2026, on) a camp reached and then left behind. Once reached, the walk's best distance
    // stays at about one block and giveUp asks for a best beyond NEAR, so a camp the buddy was driven away from was never given
    // up: the ghast shelter took the buddy 25 blocks down onto brick ledges, chases of blazes 7-15 blocks above with no way to
    // any of them held the wheel (62 two-minute bans over 22 blazes) and the run stood 15 minutes at rod 5 (cascade
    // realfort-t1 r50, look 244). Now, more than LEFT from a camp whose best was within NEAR, the best starts again from where
    // the buddy stands: the way back must gain within STALL_S or the spawner is given up. A chase that far from the camp runs
    // the same clock and check, as the walk's own ticks were three in four minutes there
    public static final double LEFT = 16;

    public static boolean leftOn() {
        return Tuning.get("camp_left", 0) > 0;
    }

    // whether the walk's best starts again from the distance d: the camp was reached (best within NEAR) and is LEFT behind
    public static boolean leftAgain(boolean on, Double best, double d) {
        return on && best != null && best <= NEAR && d > LEFT;
    }

    // whether a chase's tick runs the walk's clock and give-up: the switch on, a walk under way, the camp LEFT behind
    public static boolean chaseCounts(boolean on, boolean walking, double d) {
        return on && walking && d > LEFT;
    }

    // (Tuning camp_stall_rods, a fix of 10 Dec 2026, on) a chase that yields rods is progress. A rod already started the
    // give-up's clock again (camp_stall_gaps), but the clock then ran out STALL_S after the last rod while the chases away from
    // the camp went on with the spawner's blazes: rods 2-6 at one spawner in about 90 s, the spawner dropped for the run 90 s
    // after the sixth, and the fortress sweep led into caves for 20 minutes, a stall at 6 rods; at another fortress the spawner
    // dropped mid-chase gave three more rods to the buddy that went back to its blazes anyway (10 Dec, two runs). Now the clock
    // stays at nought for STALL_S after a rod picked up or a blaze killed within PROGRESS_REACH of the spawner, and runs from
    // there: the spawner goes only after STALL_S more with neither, and still no step nearer
    public static final double PROGRESS_REACH = 24;

    public static boolean rodsOn() {
        return Tuning.get("camp_stall_rods", 0) > 0;
    }

    // the give-up's clock after a step of step ticks ending at now, the last rod or kill near the spawner at progressAt (game
    // ticks, below 0 none): nought up to STALL_S after progressAt, then only the step's ticks past that point
    public static long rodsClock(long clock, long step, long progressAt, long now) {
        if (progressAt < 0 || now < progressAt) return clock + step;
        long quietFrom = progressAt + Math.round(STALL_S * 20);
        if (now <= quietFrom) return 0;
        return clock + Math.min(step, now - quietFrom);
    }

    // (Tuning camp_takeback, a fix of 11 Dec 2026, on) a spawner dropped for the run ("no way to its blaze camp") is taken back
    // when a rod is picked up or a blaze killed within PROGRESS_REACH of it: the drop's premise, no way there, is shown wrong.
    // Twice in a day the ban stood while the buddy took rods 1-7 standing on the dropped spawner, or rods 1-2 just under it,
    // and the fortress sweep then walked away to fortresses it never reached: two stalls (cascade realfort-t2b r18 and r21,
    // 11 Dec). TAKEBACK_MAX take-backs of one spawner a run, so a camp that is dropped again and again stays dropped
    public static final int TAKEBACK_MAX = 2;

    public static boolean takeBackOn() {
        return Tuning.get("camp_takeback", 0) > 0;
    }

    // whether a spawner dropped for the run is taken back: the switch on, a rod picked up or a blaze killed d blocks from it
    // (within PROGRESS_REACH), and fewer than TAKEBACK_MAX take-backs of it before
    public static boolean takeBack(boolean on, double d, int takenBefore) {
        return on && d <= PROGRESS_REACH && takenBefore < TAKEBACK_MAX;
    }

    // (Tuning camp_takeback_bag, a fix of 17 Dec 2026, on) a spawner dropped for the run with fewer than SHORT_BAG blocks in the bag
    // is taken back once the bag holds REFILLED_BAG, within BAG_REACH: the drop's reason was the bag, not the place, and the
    // bridge to it stands. at a2 both runs of one pair dropped both spawners that way (realfort-voorraad r5: 0 blocks left two
    // cells short of the deck, and 33 and 22 after a bridge of 68), the sweep walked away from the fortress, and minutes later
    // the bags held 150 and 336 blocks; 10 of 37 anchor runs that ran dry over the lava sea stalled
    public static final int SHORT_BAG = 48;
    public static final int REFILLED_BAG = 96;
    public static final double BAG_REACH = 256;

    public static boolean takeBackBagOn() {
        return takeBackOn() && Tuning.get("camp_takeback_bag", 0) > 0;
    }

    public static boolean shortDrop(int bag) {
        return bag < SHORT_BAG;
    }

    public static boolean takeBackBag(int bag, double d, int takenBefore) {
        return bag >= REFILLED_BAG && d <= BAG_REACH && takenBefore < TAKEBACK_MAX;
    }

    // (Tuning last_camp_back, a fault fix of 23 Dec 2026, on; minecraft-critic's narrow form) every spawner found was dropped for the run
    // with rods in hand, and no rule above takes one back: 8 rods, both camps reached minutes before, the clock run out under the
    // ghast shelter, then 14 minutes of sweep and a stall (omwegkamp r5; 3 of the 6 stalls with rods of 20 to 23 Dec). The one whose
    // camp the run reached is taken back, once a spawner, LAST_AGAIN between two; the walk must begin within LAST_WALK
    public static final long LAST_QUIET = 100;
    public static final int LAST_GAP = 20;
    public static final double LAST_REACH = 128;
    public static final float LAST_HP = 16;
    public static final long LAST_AGAIN = 6000;
    public static final long LAST_WALK = 2400;

    public static boolean lastBackOn() {
        return takeBackOn() && Tuning.get("last_camp_back", 0) > 0;
    }

    // left: no spawner picked or kept. quiet: ticks of the rods task in a row since the last drop. sinceLast: ticks since the rule's
    // last use, negative for never. fire: the effect or a potion for it
    public static boolean lastBackNow(boolean left, int rods, int wanted, long quiet, long sinceLast, int bag, boolean fire, float hp, boolean shield) {
        return left && rods >= 1 && rods < wanted && quiet >= LAST_QUIET && (sinceLast < 0 || sinceLast >= LAST_AGAIN)
                && bag >= SHORT_BAG && (fire || hp >= LAST_HP && shield);
    }

    // one dropped spawner: how far, its take-backs, whether its camp was reached, this rule had it, or its way was judged itself
    public static boolean lastBackOf(double d, int takenBefore, boolean reached, boolean hadIt, boolean wayJudged) {
        return reached && !hadIt && !wayJudged && d <= LAST_REACH && takenBefore < TAKEBACK_MAX;
    }

    // the most rods first, then the nearest
    public static boolean lastBackBetter(int rods, double d, int bestRods, double bestD) {
        return rods != bestRods ? rods > bestRods : d < bestD;
    }

    // the walk back never began: the spawner goes again. walked: a tick of the camp walk since, or a rod
    public static boolean lastBackOver(long since, boolean walked) {
        return !walked && since >= LAST_WALK;
    }
}
