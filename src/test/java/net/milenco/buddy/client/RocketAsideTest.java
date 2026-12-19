package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// (RocketAside) a rocket on a course 60 to 85 degrees past a compass direction burst on the buddy after 4 ticks, two in three of
// them: a wheat line planned 3888 blocks out turned home at 1984 (realfort-dorp3-proef r3, 19 Dec 2026)
class RocketAsideTest {
	/**
	 * The game's own rule for a rocket on a glider: FireworkRocketEntity.tick with ProjectileUtil.computeMargin and AABB.clip
	 * (faces entered from outside alone). The movement turns halfway to the look each tick the rocket pulls. The tick of the
	 * burst, or -1. {@code course} the plan's, {@code aside} whether the look goes aside.
	 */
	private static int burst(double course, boolean right, boolean aside, double speed) {
		double look = course, mx = -Math.sin(Math.toRadians(course)) * speed, mz = Math.cos(Math.toRadians(course)) * speed;
		for (int tick = 1; tick <= 30; tick++) {
			if (aside) look = RocketAside.look(look, course, tick - 1, right);
			double lx = -Math.sin(Math.toRadians(look)), lz = Math.cos(Math.toRadians(look));
			mx += lx * 0.1 + (lx * 1.5 - mx) * 0.5;
			mz += lz * 0.1 + (lz * 1.5 - mz) * 0.5;
			double hand = Math.toRadians(look + (right ? 80 : -80)), fx = -Math.sin(hand) * 0.5, fz = Math.cos(hand) * 0.5;
			double half = 0.3 + Math.max(0, Math.min(0.3, (tick - 2) / 20.0));
			if (enters(fx, mx, fz, mz, half) || enters(fz, mz, fx, mx, half)) return tick;
		}
		return -1;
	}

	private static boolean enters(double from, double move, double otherFrom, double otherMove, double half) {
		if (Math.abs(move) < 1e-7) return false;
		double part = ((move > 0 ? -half : half) - from) / move;
		if (part <= 0 || part >= 1) return false;
		double other = otherFrom + part * otherMove;
		return other > -half && other < half;
	}

	@Test
	void withoutItTheRocketBurstsOnTheMeasuredCoursesAndOnNoOther() {
		for (int quarter = -180; quarter < 180; quarter += 90) {
			for (int past = 66; past <= 82; past += 2) {
				int t = burst(quarter + past, true, false, 1.65);
				assertTrue(t == 4 || t == 5, "course " + (quarter + past) + ": " + t);
			}
			for (int past = 12; past <= 58; past += 2) assertEquals(-1, burst(quarter + past, true, false, 1.65), "course " + (quarter + past));
		}
	}

	@Test
	void withTheLookAsideItHoldsOnEveryCourse() {
		for (boolean right : new boolean[] { true, false })
			for (double speed : new double[] { 0.9, 1.3, 1.65, 1.9 })
				for (double course = -179.75; course < 180; course += 0.5)
					assertEquals(-1, burst(course, right, true, speed), "course " + course + ", right " + right + ", speed " + speed);
	}

	@Test
	void theLookGoesNoFurtherAsideThanItNeedsAndComesBack() {
		for (double course = -180; course < 180; course += 0.5) {
			double s = RocketAside.shift(course, true);
			assertTrue(Math.abs(s) <= 20, course + ": " + s);
			assertEquals(-s, RocketAside.shift(-course, false), 1e-9, "the left arm mirrored at " + course);
		}
		assertEquals(0, RocketAside.shift(45, true));
		assertEquals(-15, RocketAside.shift(75, true), 1e-9);
		assertEquals(-15, RocketAside.shift(-105, true), 1e-9, "the way back along the same line");
		assertEquals(5, RocketAside.shift(84, true), 1e-9);
		assertEquals(67, RocketAside.look(75, 75, 0, true), 1e-9);
		assertEquals(60, RocketAside.look(60, 75, 5, true), 1e-9);
		assertEquals(68, RocketAside.look(60, 75, RocketAside.HOLD, true), 1e-9);
		assertEquals(75, RocketAside.look(60, 75, RocketAside.HOLD + RocketAside.BACK, true), 1e-9);
		assertEquals(45, RocketAside.look(45, 45, 2, true), 1e-9);
	}

	/**
	 * As burst with the look aside, the server having each look {@code lag} ticks late, and the look begun {@code lead} ticks
	 * before the shot.
	 */
	private static int lateBurst(double course, double speed, int lag, int lead) {
		double[] looks = new double[lead + 40];
		double look = course;
		for (int i = 0; i < looks.length; i++) looks[i] = look = RocketAside.look(look, course, i - lead, true);
		double mx = -Math.sin(Math.toRadians(course)) * speed, mz = Math.cos(Math.toRadians(course)) * speed;
		for (int tick = 1; tick <= 30; tick++) {
			int at = tick - lag + lead;   // the look of the tick the shot was made in counts (Glide: fly after startTick)
			double l = at < 0 ? course : looks[at];
			double lx = -Math.sin(Math.toRadians(l)), lz = Math.cos(Math.toRadians(l));
			mx += lx * 0.1 + (lx * 1.5 - mx) * 0.5;
			mz += lz * 0.1 + (lz * 1.5 - mz) * 0.5;
			double hand = Math.toRadians(l + 80), fx = -Math.sin(hand) * 0.5, fz = Math.cos(hand) * 0.5;
			double half = 0.3 + Math.max(0, Math.min(0.3, (tick - 2) / 20.0));
			if (enters(fx, mx, fz, mz, half) || enters(fz, mz, fx, mx, half)) return tick;
		}
		return -1;
	}

	@Test
	void theLookBegunBeforeTheShotHoldsWithAServerFourTicksBehind() {
		for (int lag = 1; lag <= 4; lag++)
			for (double speed : new double[] { 0.9, 1.3, 1.65, 1.9 })
				for (double course = -179.75; course < 180; course += 0.5)
					assertEquals(-1, lateBurst(course, speed, lag, RocketAside.LEAD), "course " + course + ", lag " + lag + ", speed " + speed);
		assertTrue(lateBurst(72, 1.65, 4, -1) > 0, "with the look turned only after the shot it burst");
	}
}
