package baritone.pathing.movement.movements;

// (Tuning portal_lean, a fault fix of 24 Dec 2026, on) a step up out of a nether portal whose block has to be placed first. a portal
// block has an outline, a plate a quarter thick through its middle, and the ray to any face starts inside it: no block goes down from
// there, and the step was tried 240 times in 14 game minutes with lava on both sides (realfort-t2n run 67). a little toward the step
// the eye is out of the plate and the body still in its own cell. pure: MovementAscend holds the keys
public final class PortalLean {
    // half the plate, and as far as the body may go before it is over the edge of the cell
    static final double PLATE = 0.125, EDGE = 0.2;
    // one push of a sneak carries it 0.065 in all, so it ends between this and EDGE
    static final double AIM = 0.13;
    // a push let go of slides on this many times its speed on the ground
    static final double SLIDE = 2.2;

    private PortalLean() {
    }

    public static boolean on() {
        return adris.altoclef.util.helpers.Tuning.get("portal_lean", 0) > 0;
    }

    // forward still, sneaking: off the way from the cell's middle toward the step, speed along it (a tick)
    public static boolean push(double off, double speed) {
        return off + Math.max(0, speed) * SLIDE < AIM;
    }
}
