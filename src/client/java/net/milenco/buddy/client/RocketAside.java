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
 * From inside the window it begins LEAD ticks before the shot, as the server has a look some ticks late.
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

	/**
	 * The yaw to look at this tick: from {@code now}, the plan wanting {@code want}, {@code sinceShot} ticks after a shot (under
	 * 0: before it). Till HOLD the look keeps out of the window: from inside it goes out by the nearest side, from outside it
	 * stays on the side it is on, whatever the plan wants. A plan is made again every two ticks and its course jumps by 15
	 * degrees or more; a look that followed it across the window in the rocket's first ticks burst one in seven (19 Dec 2026).
	 */
	static double look(double now, double want, int sinceShot, boolean right) {
		if (sinceShot < -LEAD || sinceShot >= HOLD + BACK) return want;
		if (!right) return -look(-now, -want, sinceShot, true);
		double turn = wrap(want - now);
		if (sinceShot >= HOLD) return shift(want, true) == 0 ? want : now + clamp(turn, -RATE, RATE);
		double out = shift(now, true);
		if (out != 0) return now + clamp(out, -RATE, RATE);
		double past = past(now);
		// the way round to the window above (its edge FROM), and back to the one below (ABOVE, over its upper edge)
		double up = past >= TO ? FROM + 90 - past : FROM - past, down = past >= TO ? ABOVE - past : ABOVE - 90 - past;
		double kept = clamp(turn, down, up);
		return kept == turn ? want : now + kept;
	}

	/** Where the look ends up by the end of HOLD for a plan that keeps wanting {@code want}: the course to try before a low shot. */
	static double settled(double now, double want, boolean right) {
		double yaw = now;
		for (int t = 0; t < HOLD; t++) yaw = look(yaw, want, t, right);
		return yaw;
	}

	private static double clamp(double v, double least, double most) {
		return Math.max(least, Math.min(most, v));
	}

	/** Degrees past a compass direction, 0 to 90. */
	private static double past(double yaw) {
		return ((yaw % 90) + 90) % 90;
	}

	/** The degrees to add to a course for a look outside the window, 0 for a course outside it. */
	static double shift(double yaw, boolean right) {
		// on the left arm the same, mirrored
		double past = past(right ? yaw : -yaw);
		if (past <= FROM || past >= TO) return 0;
		double shift = past >= NEAR_TO ? ABOVE - past : FROM - past;
		return right ? shift : -shift;
	}

	private static double wrap(double a) {
		a = ((a % 360) + 360) % 360;
		return a > 180 ? a - 360 : a;
	}
}
