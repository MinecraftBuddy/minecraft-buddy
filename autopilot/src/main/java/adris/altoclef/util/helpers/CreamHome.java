package adris.altoclef.util.helpers;

// (Tuning cream_order_home, a fix of 30 Nov 2026, on; the maintainer's rule: an order at a stocked base takes what the base
// holds, or makes it there from its stock, before it goes out into the world) an order of magma cream in the overworld crafts
// its cream from a slime ball and a blaze powder each (shapeless, the bag's own grid): first the known containers' slime balls
// and blaze powder are taken (the base's chests the stocking pass opened), as many as the creams still wanted that the bag and
// the containers make together, then the creams are crafted from the bag (CollectMagmaCreamTask). never a fetch of either:
// what the bag and the containers lack leaves the nether's hunt for magma cubes as before. why: the cream went straight to the
// nether, and 13 of 27 cream orders died there, though a player's base often holds the makings by the stack. pure: what to take
// of each and how many to craft
public final class CreamHome {
    private CreamHome() {}

    // thirty seconds of the step's own ticks with a hostile near hold the takes and the craft (the defence chain fights
    // meanwhile); after that they go on: a mob that does not come (behind the base's wall, in a cave below) holds them no longer
    public static final int DANGER_WAIT_TICKS = 30 * 20;
    // two minutes of the step's own ticks of one take with the bag's count of its item not rising end the takes for the order
    // (a chest that cannot be reached): the creams are crafted from what the bag holds then
    public static final int TAKE_STALL_TICKS = 2 * 60 * 20;

    public static boolean on() {
        return Tuning.get("cream_order_home", 0) > 0;
    }

    // what the step does now: slime balls and blaze powder to take from the containers (the balls first), else creams to craft
    public record Plan(int balls, int powder, int craft) {
        public boolean takes() {
            return balls > 0 || powder > 0;
        }

        public boolean none() {
            return !takes() && craft <= 0;
        }
    }

    // need: the creams the order still lacks; ball, powder: the bag's; ballStored, powderStored: the known containers' (0 once
    // the takes are over). the creams the bag and the containers make together, at most need; of each what the bag lacks for
    // them is taken, and with nothing to take they are crafted. a container's balls with no powder anywhere are left (no cream
    // comes of them), and the same for its powder
    public static Plan plan(int need, int ball, int powder, int ballStored, int powderStored) {
        ball = Math.max(0, ball);
        powder = Math.max(0, powder);
        int makes = Math.min(Math.max(0, need), Math.min(ball + Math.max(0, ballStored), powder + Math.max(0, powderStored)));
        int balls = Math.max(0, makes - ball), powders = Math.max(0, makes - powder);
        return new Plan(balls, powders, balls > 0 || powders > 0 ? 0 : makes);
    }

    // ticks: the step's own ticks with a hostile near so far
    public static boolean dangerWaits(int ticks) {
        return ticks <= DANGER_WAIT_TICKS;
    }

    // ticks: the step's own ticks of one take since the bag's count of its item last rose
    public static boolean takeStalled(int ticks) {
        return ticks > TAKE_STALL_TICKS;
    }
}
