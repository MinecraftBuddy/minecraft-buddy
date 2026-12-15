package adris.altoclef.util.helpers;

// (Tuning camp_sea_drop, a switched rule of 4 Dec 2026, off) the walk to a blaze camp drops its spawner at the first sea
// stuck. At a fortress whose spawners lie across the lava sea (the rig's a2: both about 100 to 200 blocks of open lava from
// the arrival portal) the camp walk bridges out from the shore, the bridge ends where the bag runs short (a nether block's
// price rises below 64 spare, BridgeBudget, and with under 32 spare no search from the tip finds a partial path), and the
// sea-stuck walk back (SeaStuck) takes the buddy to firm ground to try again: a second bridge, a pillar on another side,
// and camp_stall drops the spawner only after 90 s without coming closer. Two spawners so took about 7 minutes at a2 before
// the sweep for another fortress began, and the 20 minutes with no rod ended the run (a quarter of a2's blaze-rod runs
// stalled). Now the first sea stuck of a camp walk drops that walk's spawner the way camp_stall does, and the walk back to
// firm ground goes on as before. A long bridge over open lava is what a good player skips: the spawners hang off the
// fortress's bridges, which are reached where they meet the rock, or another fortress is taken. pure but for the switch
public final class CampSeaDrop {

    private CampSeaDrop() {
    }

    public static final String SWITCH = "camp_sea_drop";

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // whether a sea stuck drops the camp's spawner: the switch on and a camp walk under way (its last tick within
    // CampLevelFirst.WALK_RECENT), whatever the bag holds
    public static boolean drop(boolean on, boolean campWalking) {
        return on && campWalking;
    }
}
