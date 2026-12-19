package net.milenco.buddy.client;

/**
 * Why a rocket bursts on the buddy that fired it, and the look that keeps it whole (pure, RocketAsideTest).
 *
 * The game hangs a glider's rocket half a block beside the player, at the look's yaw + 80 degrees (right hand), and from its
 * third tick tests whether its path hits something, with a margin round every body that grows by 0.05 a tick up to 0.3
 * (ProjectileUtil.computeMargin). Once the player has outrun the rocket between two ticks its owner counts too. On most
 * courses the growing margin takes the rocket in whole, and a path that begins inside a body hits nothing; 60 to 85 degrees
 * past a compass direction its path enters the margin from outside first, on the rocket's fourth or fifth tick, and it bursts
 * on the buddy after 4 ticks of pull in place of 25. Measured over 60,000 rockets of fly lines (12-19 Dec 2026): two in three
 * burst on those courses and none on any other, so a line there burned 27 rockets per 1000 blocks in place of 21 and turned
 * home halfway.
 *
 * So for the ticks the margin needs, the look goes to the window's nearest safe side, as a player's mouse would, and back.
 * It begins LEAD ticks before the shot: the server has a look three or four ticks after the rocket's matching tick at times,
 * and with the look turned only at the shot one rocket in ten still burst on course 72 (19 Dec 2026).
 */
final class RocketAside {
	private RocketAside() {}

	/** The window, in degrees past a compass direction (the look's yaw mod 90, the rocket on the right). */
	static final double FROM = 60, TO = 87;
	/**
	 * From NEAR_TO on the look goes over the upper edge (ABOVE), else back to FROM. The path follows the buddy's movement, which
	 * turns with the look only as the rocket pulls: under FROM the rocket holds whatever the movement still is, over the window
	 * only with the movement past it too, so that side is for the last few degrees.
	 */
	static final double NEAR_TO = 80, ABOVE = 89;
	/** The look goes aside this many ticks before the shot, which waits for it (a plan's step, two ticks). */
	static final int LEAD = 2;
	/** The look stays aside this many ticks from the shot: by the rocket's sixth tick the margin holds it on every course. */
	static final int HOLD = 9;
	/** The look goes aside and back at most this many degrees a tick. */
	static final double RATE = 8;
	/** Ticks after HOLD in which the look comes back at RATE. */
	static final int BACK = 3;

	/** The yaw to look at this tick: from {@code now}, the plan wanting {@code want}, {@code sinceShot} ticks after a shot (under 0: before it). */
	static double look(double now, double want, int sinceShot, boolean right) {
		if (sinceShot < -LEAD || sinceShot >= HOLD + BACK) return want;
		double shift = shift(want, right);
		if (shift == 0) return want;
		double to = sinceShot < HOLD ? want + shift : want;
		double turn = wrap(to - now);
		return now + Math.max(-RATE, Math.min(RATE, turn));
	}

	/** The degrees to add to a course for a look outside the window, 0 for a course outside it. */
	static double shift(double yaw, boolean right) {
		// on the left arm the same, mirrored
		double past = (((right ? yaw : -yaw) % 90) + 90) % 90;
		if (past <= FROM || past >= TO) return 0;
		double shift = past >= NEAR_TO ? ABOVE - past : FROM - past;
		return right ? shift : -shift;
	}

	private static double wrap(double a) {
		a = ((a % 360) + 360) % 360;
		return a > 180 ? a - 360 : a;
	}
}
