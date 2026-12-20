package adris.altoclef.util.helpers;

/**
 * (Tuning ghast_punch_aim, off: 20 Dec 2026) Where to look to send a ghast's ball back into its ghast. The game sends a punched ball
 * along the puncher's look (ProjectileDeflection.AIM_DEFLECT), so the look has to run the way from the ball to the ghast and touch the
 * ball as well. The look used to be held on the ball's feet by the rule that turns to a close projectile, and the ask for the ghast
 * lost to it: balls flew 4 to 17 degrees wide, and the guard on zombified piglins tested a line no ball flew. Of some 1700 balls
 * punched in five days at most 149 killed a ghast; three burst by a pack of piglins, each time the end of the buddy.
 */
public final class PunchAim {
    // how far from the ball's centre the look may pass it: the game grows a ball that can be hit by 1.0 for the crosshair
    // (Projectile.getPickRadius), so it reaches 1.5 out, less what our copy of it is off. at 0.35, the first try, a ball that came in
    // half a block under the eye still kept the look some degrees wide of its ghast
    public static final double KEEP = 1.2;
    // a remembered place this near a ball is that ball's: one comes in at some 1.4 blocks a tick, and the place may be a tick or two old
    public static final double SAME = 4;

    private PunchAim() {
    }

    public static boolean on() {
        return Tuning.get("ghast_punch_aim", 0) > 0;
    }

    /**
     * The point to look at from the eye: on the line through the eye that runs as the ball should fly, where it passes the ball; pulled in
     * to KEEP of the ball's centre where that line misses the ball. The ball's centre itself with the ghast on this side of it. pure
     */
    public static double[] point(double ex, double ey, double ez, double bx, double by, double bz, double gx, double gy, double gz) {
        double dx = gx - bx, dy = gy - by, dz = gz - bz;
        double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double along = n < 1e-6 ? 0 : ((bx - ex) * dx + (by - ey) * dy + (bz - ez) * dz) / n;
        if (along <= 0) return new double[]{bx, by, bz};
        double ox = ex + along * dx / n - bx, oy = ey + along * dy / n - by, oz = ez + along * dz / n - bz;
        double off = Math.sqrt(ox * ox + oy * oy + oz * oz);
        double in = off <= KEEP ? 1 : KEEP / off;
        return new double[]{bx + ox * in, by + oy * in, bz + oz * in};
    }

    /** Which of these balls (their feet) stood at this remembered place: the nearest one within SAME, -1 for none. pure */
    public static int ballAt(double[][] balls, double x, double y, double z) {
        int best = -1;
        double bestSq = SAME * SAME;
        for (int i = 0; i < balls.length; i++) {
            double dx = balls[i][0] - x, dy = balls[i][1] - y, dz = balls[i][2] - z, sq = dx * dx + dy * dy + dz * dz;
            if (sq <= bestSq) {
                bestSq = sq;
                best = i;
            }
        }
        return best;
    }

    /** The degrees between two directions. pure */
    public static double degrees(double ax, double ay, double az, double bx, double by, double bz) {
        double n = Math.sqrt((ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz));
        return n < 1e-9 ? 0 : Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (ax * bx + ay * by + az * bz) / n))));
    }
}
