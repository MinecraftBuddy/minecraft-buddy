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
	 * As burst with the look aside, the plan's course {@code first} till {@code flip} ticks after the shot and {@code then} from
	 * there on, the buddy moving on {@code course}, the server having each look {@code lag} ticks late.
	 */
	private static int planBurst(double course, double first, double then, int flip, double speed, int lag) {
		double[] looks = new double[RocketAside.LEAD + 40];
		double look = first;
		for (int i = 0; i < looks.length; i++) {
			int since = i - RocketAside.LEAD;
			double to = RocketAside.look(look, since < flip ? first : then, since, true);
			looks[i] = look += Math.max(-Flight.YAW_RATE, Math.min(Flight.YAW_RATE, ((to - look) % 360 + 540) % 360 - 180));
		}
		double mx = -Math.sin(Math.toRadians(course)) * speed, mz = Math.cos(Math.toRadians(course)) * speed;
		for (int tick = 1; tick <= 30; tick++) {
			int at = tick - lag + RocketAside.LEAD;
			double l = at < 0 ? first : looks[at];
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
	void itHoldsWithAServerFourTicksBehindAndAPlanThatChangesItsCourse() {
		for (int lag = 1; lag <= 4; lag++)
			for (double speed : new double[] { 0.5, 1.3, 1.7 })
				for (double course = -180; course < 180; course += 2)
					for (double off : new double[] { 0, -15, 15, -35, 35, -60, 60 })
						for (int flip = -1; flip <= 7; flip++) {
							String at = "course " + course + " and " + off + " off it, changed at " + flip + ", lag " + lag + ", speed " + speed;
							assertEquals(-1, planBurst(course, course + off, course, flip, speed, lag), "back to " + at);
							assertEquals(-1, planBurst(course, course, course + off, flip, speed, lag), "from " + at);
						}
	}

	@Test
	void outsideTheWindowThePlanIsFollowed() {
		assertEquals(30, RocketAside.look(10, 30, 3, true), 1e-9);
		assertEquals(60, RocketAside.look(50, 100, 3, true), 1e-9, "up to the window's edge, not across");
		assertEquals(89, RocketAside.look(95, 60, 3, true), 1e-9, "nor back across it");
		assertEquals(-60, RocketAside.look(-50, -100, 3, false), 1e-9, "the left arm mirrored");
	}

	@Test
	void theCourseTriedBeforeALowShotIsOutsideTheWindow() {
		for (boolean right : new boolean[] { true, false })
			for (double now = -180; now < 180; now += 1)
				for (double off : new double[] { 0, -15, 15, -60, 60 })
					assertEquals(0, RocketAside.shift(RocketAside.settled(now, now + off, right), right), 1e-9, now + " and " + off + " off it");
		assertEquals(60, RocketAside.settled(74, 74, true), 1e-9);
		assertEquals(30, RocketAside.settled(10, 30, true), 1e-9, "outside it the plan's own");
	}
}
