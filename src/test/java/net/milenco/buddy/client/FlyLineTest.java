package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * (fly_line) The flight along an order's line (FlyLine): the two legs' geometry, the length by the rockets and by the
 * clock, the sea that ends the out leg, the rocket held while too little ahead is loaded, and the ground before the
 * autopilot.
 */
class FlyLineTest {
	private static final double EPS = 1e-9, INF = Double.POSITIVE_INFINITY;

	@Test
	void outAlongTheHeadingThenToTheRightAndBackAbreastOfTheTakeOff() {
		// the take-off 100 east of the bed, the heading east: out to 1100, 200 south (right of east), back to abreast of the
		// take-off (the bed lies behind it: the rings walked that ground)
		List<double[]> l = FlyLine.legs(100, 0, 1, 0, 0, 0, 1000);
		assertEquals(3, l.size());
		assertEquals(1100, l.get(0)[0], EPS);
		assertEquals(0, l.get(0)[1], EPS);
		assertEquals(1100, l.get(1)[0], EPS);
		assertEquals(FlyLine.SIDE, l.get(1)[1], EPS);
		assertEquals(100, l.get(2)[0], EPS);
		assertEquals(FlyLine.SIDE, l.get(2)[1], EPS);
	}

	@Test
	void theBackLegEndsAbreastOfTheBedWhenTheBedLiesAhead() {
		// the take-off 300 west of the bed, the heading east: the back leg ends beside the bed
		List<double[]> l = FlyLine.legs(-300, 0, 1, 0, 0, 0, 1000);
		assertEquals(0, l.get(2)[0], EPS);
		assertEquals(FlyLine.SIDE, l.get(2)[1], EPS);
		// heading north: the side shift goes east, the legs parallel
		List<double[]> n = FlyLine.legs(0, 0, 0, -1, 0, 50, 800);
		assertEquals(0, n.get(0)[0], EPS);
		assertEquals(-800, n.get(0)[1], EPS);
		assertEquals(FlyLine.SIDE, n.get(1)[0], EPS);
		assertEquals(-800, n.get(1)[1], EPS);
		assertEquals(FlyLine.SIDE, n.get(2)[0], EPS);
		assertEquals(0, n.get(2)[1], EPS);
		// never beyond the out leg's end
		assertEquals(400, FlyLine.backTo(900, 400), EPS);
		assertEquals(0, FlyLine.backTo(-250, 400), EPS);
	}

	@Test
	void theRocketsSetTheLengthWithTheWayHomesKeptAllAlong() {
		// 128 rockets (the pass's), 500 out east of the bed, all day: 2240 out
		double out = FlyLine.length(128, 500, 0, 1, 0, 0, 0, INF);
		assertEquals(2240, out, EPS);
		assertTrue(FlyLine.length(192, 500, 0, 1, 0, 0, 0, INF) > out, "more rockets, a longer line");
		// burnt at the rate planned, the look's check (rockets over the way home's) holds on the out leg, the side shift and
		// the back leg to its end
		List<double[]> l = FlyLine.legs(500, 0, 1, 0, 0, 0, out);
		double left = 128 - FlyLine.CLIMB, x = 500, z = 0;
		for (double[] q : l) {
			double len = Math.hypot(q[0] - x, q[1] - z);
			for (double d = 0; d <= len; d += 8) {
				double px = x + (q[0] - x) * d / len, pz = z + (q[1] - z) * d / len;
				assertTrue(left - FlyLine.RATE * d > FlyHome.reserve(Math.hypot(px, pz)), "short of the way home's at " + Math.round(px) + "," + Math.round(pz));
			}
			left -= FlyLine.RATE * len;
			x = q[0];
			z = q[1];
		}
		// too few rockets: shorter than a useful line
		assertTrue(FlyLine.length(40, 500, 0, 1, 0, 0, 0, INF) < FlyLine.MIN_OUT);
	}

	@Test
	void theClockSetsTheLengthDownBy1730() {
		assertEquals(575, FlyLine.secondsLeft(0), EPS);
		assertEquals(75, FlyLine.secondsLeft(10_000), EPS);
		assertEquals(0, FlyLine.secondsLeft(FlyHome.DAY_LAND), EPS);
		assertEquals(0, FlyLine.secondsLeft(12_000), EPS);
		assertEquals(575, FlyLine.secondsLeft(24_000 * 2), EPS);
		// rockets plenty, 100 s left: out, across and back at 25 a second with 30 s for the rest: 768 out
		assertEquals(768, FlyLine.length(10_000, 500, 0, 1, 0, 0, 0, 100), EPS);
		// a take-off at 16:00 cannot reach a useful length
		assertTrue(FlyLine.length(10_000, 500, 0, 1, 0, 0, 0, FlyLine.secondsLeft(10_000)) < FlyLine.MIN_OUT);
		// in the morning the rockets set it, not the clock
		assertEquals(FlyLine.length(128, 500, 0, 1, 0, 0, 0, INF), FlyLine.length(128, 500, 0, 1, 0, 0, 0, FlyLine.secondsLeft(0)), EPS);
		assertEquals("06:00", FlyLine.clock(0));
		assertEquals("17:30", FlyLine.clock(FlyHome.DAY_LAND));
		assertEquals("00:00", FlyLine.clock(18_000));
	}

	@Test
	void threeHundredBlocksOfSeaEndTheOutLeg() {
		assertFalse(FlyLine.sea(0, 160, false), "160 of sea ahead, over land");
		assertTrue(FlyLine.sea(150, 160, false), "150 flown over it and 160 ahead");
		assertTrue(FlyLine.sea(0, 320, false));
		assertFalse(FlyLine.sea(400, 64, true), "land ahead within the loaded chunks: on");
	}

	@Test
	void noRocketWhileTooLittleAheadIsLoaded() {
		assertTrue(FlyLine.holdRocket(32, 60));
		assertTrue(FlyLine.holdRocket(0, FlyLine.HOLD_ABOVE));
		assertFalse(FlyLine.holdRocket(FlyLine.LOADED_MIN, 60), "64 loaded: the rocket");
		assertFalse(FlyLine.holdRocket(32, 10), "low over the ground: the rocket");
		assertFalse(FlyLine.holdRocket(Double.NaN, 60), "not measured: the rocket");
	}

	@Test
	void theLoadedDistanceAheadAlongTheWay() {
		assertEquals(96, FlyLine.loadedAhead((x, z) -> x < 100, 0, 0, 1000, 0));
		assertEquals(FlyLine.AHEAD_MAX, FlyLine.loadedAhead((x, z) -> true, 0, 0, 1000, 0));
		assertEquals(0, FlyLine.loadedAhead((x, z) -> false, 0, 0, 1000, 0));
		// on past the point itself
		assertEquals(FlyLine.AHEAD_MAX, FlyLine.loadedAhead((x, z) -> true, 0, 0, 0, -20));
		// north: z falling
		assertEquals(48, FlyLine.loadedAhead((x, z) -> z > -50, 0, 0, 0, -500));
	}

	@Test
	void theAutopilotOnlyOnTheGround() {
		assertTrue(FlyLine.grounded(true, false));
		assertTrue(FlyLine.grounded(false, true));
		assertFalse(FlyLine.grounded(false, false));
	}
}
