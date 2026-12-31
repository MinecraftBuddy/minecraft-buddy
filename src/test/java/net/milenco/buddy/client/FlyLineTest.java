package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * (fly_line) The flight along an order's line (FlyLine): the two legs' geometry, the length by the rockets (with the climb's
 * allowance and a margin kept over) and by the clock, the sea that ends the out leg only where the rest no longer fits, the
 * cruise floor at the legs' height, the rocket held while too little ahead is loaded, the take-off held while the autopilot
 * is stuck, the try again after a take-off that came down at once or a line that did not get going, the give-up only after
 * one that did, and the ground before the autopilot.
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
	void theRocketsSetTheLengthWithTheLegsAtTheLinesBurnAndTheReserveForTheWayHome() {
		// 128 rockets, 500 out east of the bed, all day: 2016 out. The back leg ends abreast of the take-off, 200 to the side:
		// 10 for the climb and 8 of margin kept over, 2016 out, 200 across and 2016 back at 19 a thousand, and the way home's
		// 29 from 539 off the bed
		double out = FlyLine.length(128, 500, 0, 1, 0, 0, 0, INF);
		assertEquals(2016, out, EPS);
		assertEquals(FlyLine.RATE * (2 * out + FlyLine.SIDE) + 29, FlyLine.need(0, out, 500, 0, 1, 0, 0, 0), EPS);
		assertTrue(128 - FlyLine.CLIMB - FlyLine.MARGIN > FlyLine.need(0, out, 500, 0, 1, 0, 0, 0));
		assertTrue(128 - FlyLine.CLIMB - FlyLine.MARGIN <= FlyLine.need(0, out + FlyLine.STEP, 500, 0, 1, 0, 0, 0), "a step more does not fit");
		assertTrue(FlyLine.length(192, 500, 0, 1, 0, 0, 0, INF) > out, "more rockets, a longer line");
		// too few rockets: shorter than a useful line
		assertTrue(FlyLine.length(40, 500, 0, 1, 0, 0, 0, INF) < FlyLine.MIN_OUT);
	}

	@Test
	void aPlannedLineIsNeverCutByItsOwnRule() {
		// burnt as planned (the climb at its allowance, then RATE a block, and all but one of the margin on top), the length,
		// the sea's check and the look in the air agree: the sea is crossed all the way out, and the look flies on along the
		// out leg, the side shift and the back leg to its end
		for (int rockets : new int[] { 96, 128, FlyHome.LINE_ROCKETS }) {
			for (double bedX : new double[] { 0, 400, 900 }) {
				double out = FlyLine.length(rockets, 500, 0, 1, 0, bedX, 0, INF);
				assertTrue(out >= FlyLine.MIN_OUT, rockets + " rockets, bed at " + bedX);
				List<double[]> l = FlyLine.legs(500, 0, 1, 0, bedX, 0, out);
				int keep = FlyHome.reserve(Math.hypot(l.get(2)[0] - bedX, l.get(2)[1]));
				double left = rockets - FlyLine.CLIMB - (FlyLine.MARGIN - 1), x = 500, z = 0;
				for (int leg = 0; leg < l.size(); leg++) {
					double[] q = l.get(leg);
					double len = Math.hypot(q[0] - x, q[1] - z);
					for (double d = 0; d <= len; d += 8) {
						double px = x + (q[0] - x) * d / len, pz = z + (q[1] - z) * d / len, u = px - 500;
						int now = (int) Math.ceil(left - FlyLine.RATE * d);
						String at = rockets + " rockets, bed at " + bedX + ", leg " + (leg + 1) + " at " + Math.round(px) + "," + Math.round(pz);
						if (leg == 0) assertTrue(FlyLine.restFits(now, u, out, 500, 0, 1, 0, bedX, 0, INF), "the sea's check " + at);
						FlyLine.Rockets r = FlyLine.rocketCheck(now, leg, FlyLine.need(u, out, 500, 0, 1, 0, bedX, 0),
							FlyLine.need(u, Math.max(0, u), 500, 0, 1, 0, bedX, 0), keep);
						assertEquals(FlyLine.Rockets.ON, r, "the look " + at);
					}
					left -= FlyLine.RATE * len;
					x = q[0];
					z = q[1];
				}
				// down at the back leg's end with the way home's reserve still there
				assertTrue(left > keep, "the reserve at the end, " + rockets + " rockets, bed at " + bedX);
			}
		}
	}

	@Test
	void theLookEndsTheOutLegWhereThePlanNoLongerFitsAndComesDownOnlyWhereNothingDoes() {
		// on the out leg: on while the plan fits, the out leg ends here once it does not, down once not even that fits
		assertEquals(FlyLine.Rockets.ON, FlyLine.rocketCheck(120, 0, 110.5, 60.2, 21));
		assertEquals(FlyLine.Rockets.TURN, FlyLine.rocketCheck(110, 0, 110.5, 60.2, 21));
		assertEquals(FlyLine.Rockets.TURN, FlyLine.rocketCheck(61, 0, 110.5, 60.2, 21));
		assertEquals(FlyLine.Rockets.DOWN, FlyLine.rocketCheck(60, 0, 110.5, 60.2, 21));
		// on the side shift and the back leg (the way home): down only at the back leg end's reserve
		assertEquals(FlyLine.Rockets.ON, FlyLine.rocketCheck(22, 2, 110.5, 60.2, 21));
		assertEquals(FlyLine.Rockets.DOWN, FlyLine.rocketCheck(21, 1, 110.5, 60.2, 21));
		// a line out 1000 from 500 east of the bed, half of it flown: the rest out, the side shift and the back leg, and the
		// way home from the back leg's end
		double rest = FlyLine.RATE * (500 + FlyLine.SIDE + 1000) + FlyHome.reserve(Math.hypot(500, FlyLine.SIDE));
		assertEquals(rest, FlyLine.need(500, 1000, 500, 0, 1, 0, 0, 0), EPS);
		// ended here, the out leg is 500 and so is the back leg
		assertEquals(FlyLine.RATE * (FlyLine.SIDE + 500) + FlyHome.reserve(Math.hypot(500, FlyLine.SIDE)), FlyLine.need(500, 500, 500, 0, 1, 0, 0, 0), EPS);
	}

	@Test
	void aClimbAtItsAllowanceDoesNotTurnThePlannedLineAndARealShortfallDoes() {
		// the smoke of 10 Dec 2026: a line planned on its 192 rockets climbed on 6 and turned 84 blocks out. Now the plan keeps
		// CLIMB + MARGIN over its need, and the look turns at the need itself
		int rockets = FlyHome.LINE_ROCKETS;
		double out = FlyLine.length(rockets, 500, 0, 1, 0, 0, 0, INF);
		List<double[]> l = FlyLine.legs(500, 0, 1, 0, 0, 0, out);
		int keep = FlyHome.reserve(Math.hypot(l.get(2)[0], l.get(2)[1]));
		for (double u : new double[] { 0, 84, 2000 }) {
			double needOut = FlyLine.need(u, out, 500, 0, 1, 0, 0, 0), needTurn = FlyLine.need(u, u, 500, 0, 1, 0, 0, 0);
			// the climb at its allowance, then the legs at RATE: on
			int climbed = (int) Math.ceil(rockets - FlyLine.CLIMB - FlyLine.RATE * u);
			assertEquals(FlyLine.Rockets.ON, FlyLine.rocketCheck(climbed, 0, needOut, needTurn, keep), "the climb's allowance, " + u + " out");
			// the climb and the burn over RATE together within CLIMB + MARGIN: on
			int over = (int) Math.ceil(rockets - FlyLine.CLIMB - (FlyLine.MARGIN - 1) - FlyLine.RATE * u);
			assertEquals(FlyLine.Rockets.ON, FlyLine.rocketCheck(over, 0, needOut, needTurn, keep), "within the margin, " + u + " out");
			// past both: the plan no longer fits, the out leg ends here
			int shortOf = (int) Math.floor(rockets - FlyLine.CLIMB - FlyLine.MARGIN - 1 - FlyLine.RATE * u);
			assertEquals(FlyLine.Rockets.TURN, FlyLine.rocketCheck(shortOf, 0, needOut, needTurn, keep), "past the margin, " + u + " out");
		}
		// the smoke's own numbers: 186 rockets 84 blocks out
		assertEquals(FlyLine.Rockets.ON, FlyLine.rocketCheck(186, 0, FlyLine.need(84, out, 500, 0, 1, 0, 0, 0),
			FlyLine.need(84, 84, 500, 0, 1, 0, 0, 0), keep));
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
	void moreRocketsReachTheFarEnd() {
		// (line_far) 500 out east of the bed: the farthest line, and rockets left for a flight home from its end
		double out = FlyLine.length(FlyHome.FAR_ROCKETS, 500, 0, 1, 0, 0, 0, INF);
		assertEquals(FlyLine.MAX_OUT, out, FlyLine.STEP);
		assertTrue(FlyHome.FAR_ROCKETS - FlyLine.CLIMB - out * FlyLine.RATE > 190);
	}

	@Test
	void theSeaIsCrossedWhileTheRestOfTheLineFits() {
		// 192 rockets (the pass's for a line), 500 out east of the bed, all day: 3712 out
		double out = FlyLine.length(FlyHome.LINE_ROCKETS, 500, 0, 1, 0, 0, 0, INF);
		assertEquals(3712, out, EPS);
		// the smokes' cases: 710 and 1325 out with 175 rockets left, the rest fits: across the sea
		assertTrue(FlyLine.restFits(175, 710, out, 500, 0, 1, 0, 0, 0, INF));
		assertTrue(FlyLine.restFits(175, 1325, out, 500, 0, 1, 0, 0, 0, INF));
		// more burnt than planned: the rest out, across and back would not leave the way home's, so the sea ends the out leg
		assertFalse(FlyLine.restFits(148, 1325, out, 500, 0, 1, 0, 0, 0, INF));
		assertTrue(FlyLine.restFits(149, 1325, out, 500, 0, 1, 0, 0, 0, INF));
		// the clock: the rest out, across and back at 25 a second, 30 s for the rest
		assertFalse(FlyLine.restFits(175, 710, out, 500, 0, 1, 0, 0, 0, 306), "too late for the rest");
		assertTrue(FlyLine.restFits(175, 710, out, 500, 0, 1, 0, 0, 0, 307));
		// at the out leg's end the side shift and the back leg are left: 3.8 + 70.5 at the line's burn and the way home's 29
		assertTrue(FlyLine.restFits(104, out, out, 500, 0, 1, 0, 0, 0, INF));
		assertFalse(FlyLine.restFits(103, out, out, 500, 0, 1, 0, 0, 0, INF));
	}

	@Test
	void theLineCruisesAtTheLegsHeightAndComesDownTheGlidePathNearThePoint() {
		// far from the legs' point: Y over low ground, the ground's floor where it is higher, Y with no ground known
		assertEquals(FlyLine.Y, FlyLine.cruiseFloor(76, 3000, 160), EPS);
		assertEquals(200, FlyLine.cruiseFloor(200, 3000, 160), EPS);
		assertEquals(FlyLine.Y, FlyLine.cruiseFloor(Double.NEGATIVE_INFINITY, 3000, 160), EPS);
		// toward the block seen at y 70: Y far off, down the glide path near it, never under the ground's floor
		assertEquals(FlyLine.Y, FlyLine.cruiseFloor(76, 1000, 70), EPS);
		assertEquals(70 + Flight.ARRIVE_HEIGHT + (200 - Flight.ARRIVE) / Flight.GLIDE_RATIO, FlyLine.cruiseFloor(76, 200, 70), EPS);
		assertEquals(80, FlyLine.cruiseFloor(80, 10, 70), EPS);
		// and the goal's height (Flight.cruiseHeight) with it: the cruise aims at the legs' height from low down
		assertTrue(Flight.cruiseHeight(72, 3000, 160, FlyLine.cruiseFloor(76, 3000, 160)) >= FlyLine.Y);
	}

	@Test
	void noTakeOffWhileTheAutopilotIsStuck() {
		long now = 100_000;
		// walking: a place seen four seconds ago 15 blocks back
		List<FlyLine.Seen> walk = List.of(new FlyLine.Seen(now - 4_000, 0, 64, 0), new FlyLine.Seen(now - 2_000, 8, 64, 0),
			new FlyLine.Seen(now - 1_000, 12, 64, 0));
		assertFalse(FlyLine.wentNowhere(walk, now, 15, 64, 0));
		// shimmying by a wall: to and fro within a block and a half for five seconds
		List<FlyLine.Seen> shimmy = List.of(new FlyLine.Seen(now - 5_000, 0, 64, 0), new FlyLine.Seen(now - 4_000, 1, 64, 0.5),
			new FlyLine.Seen(now - 3_000, -0.5, 64.5, 1), new FlyLine.Seen(now - 2_000, 1.2, 64, -0.4), new FlyLine.Seen(now - 1_000, 0.3, 64, 0.2));
		assertTrue(FlyLine.wentNowhere(shimmy, now, 0.8, 64, 0.6));
		// a climb out of a hole on one column, or a drop of three blocks, is the walk getting somewhere
		List<FlyLine.Seen> pillar = List.of(new FlyLine.Seen(now - 4_000, 0.5, 60, 0.5), new FlyLine.Seen(now - 2_000, 0.5, 62, 0.5));
		assertFalse(FlyLine.wentNowhere(pillar, now, 0.5, 64, 0.5));
		assertFalse(FlyLine.wentNowhere(List.of(new FlyLine.Seen(now - 3_000, 1, 70, 1)), now, 1, 67, 1));
		assertTrue(FlyLine.wentNowhere(List.of(new FlyLine.Seen(now - 3_000, 1, 70, 1)), now, 1, 68, 1), "two blocks down");
		// a walk longer ago than STILL_MS does not count; nothing seen counts as nowhere
		List<FlyLine.Seen> old = List.of(new FlyLine.Seen(now - FlyLine.STILL_MS - 1_000, 30, 64, 0), new FlyLine.Seen(now - 2_000, 0.5, 64, 0));
		assertTrue(FlyLine.wentNowhere(old, now, 0, 64, 0));
		assertTrue(FlyLine.wentNowhere(List.of(), now, 0, 64, 0));
		// the reasons, in order; none while walking in the open away from a failed take-off
		assertEquals("the autopilot shimmies loose", FlyLine.takeoffNo(true, false, INF));
		assertEquals("the walk went nowhere", FlyLine.takeoffNo(false, true, INF));
		assertEquals("by a take-off that came down at once", FlyLine.takeoffNo(false, false, 10));
		assertNull(FlyLine.takeoffNo(false, false, FlyLine.AWAY));
		assertNull(FlyLine.takeoffNo(false, false, INF));
	}

	@Test
	void aTakeOffThatCameDownAtOnceLeavesTheLineForAnotherTry() {
		// the smoke's case: five hits on a cave mouth's wall, down 3 s after the take-off 5 blocks from it
		assertTrue(FlyLine.cameDownAtOnce(3, 5, false));
		assertFalse(FlyLine.usedUp(true, 1), "a second try");
		assertFalse(FlyLine.usedUp(true, 2), "a third try");
		assertTrue(FlyLine.usedUp(true, FlyLine.TRIES), "at most TRIES take-offs");
		// a flight that got going, or found the block, uses the line up
		assertFalse(FlyLine.cameDownAtOnce(3, 5, true), "the block seen");
		assertFalse(FlyLine.cameDownAtOnce(60, 5, false), "a flight of a minute");
		assertFalse(FlyLine.cameDownAtOnce(15, 300, false), "down far from the take-off");
		assertTrue(FlyLine.usedUp(false, 1));
	}

	@Test
	void aLineThatGotGoingAndSawNothingGivesTheOrderUp() {
		String bands = "warm 0, cold 11, mountain 0, ocean 4";
		// out and back, nothing seen: given up, with the block, the heading, how far out and what it flew over, in words
		assertEquals("no cactus found: flew 3258 blocks east over mostly cold land, and back",
			FlyLine.giveUp(FlyLine.LEGS_FLOWN, true, false, "cactus", 1, 0, 3258.4, bands, true));
		assertEquals("no cherry log found: flew 3307 blocks south-west over mostly cold land and sea, and back",
			FlyLine.giveUp(FlyLine.LEGS_FLOWN, true, false, "minecraft:cherry_log", -Math.sqrt(0.5), Math.sqrt(0.5), 3307,
				"warm 9000, cold 44713, mountain 21747, ocean 26030", true));
		// ended by the look on the way out or back: why, and where
		assertEquals("no red sand found: flew 1325 blocks north-west over mostly cold land, down on the way out: dusk",
			FlyLine.giveUp("dusk", true, false, "minecraft:red_sand", -Math.sqrt(0.5), -Math.sqrt(0.5), 1325, bands, false));
		assertEquals("no cactus found: flew 2100 blocks south, down on the way back: rockets kept for the way home",
			FlyLine.giveUp("rockets kept for the way home", true, false, "cactus", 0, 1, 2100, "", true));
		// the block seen: landed by as before; a line that did not get going (one that came down at once among them): another
		// try; a flight not ended by the look (Glide's own end): the walk goes on
		assertNull(FlyLine.giveUp(FlyLine.LEGS_FLOWN, true, true, "cactus", 1, 0, 3258, bands, true));
		assertNull(FlyLine.giveUp("rockets kept for the way home", false, false, "cactus", 1, 0, 20, bands, false));
		assertNull(FlyLine.giveUp(null, true, false, "cactus", 1, 0, 900, bands, false));
		// the compass: east +x, south +z
		assertEquals("east", FlyLine.compass(1, 0));
		assertEquals("south", FlyLine.compass(0, 1));
		assertEquals("west", FlyLine.compass(-1, 0));
		assertEquals("north", FlyLine.compass(0, -1));
		assertEquals("south-east", FlyLine.compass(0.7, 0.7));
		assertEquals("north-east", FlyLine.compass(0.9, -0.44));
		assertEquals("east", FlyLine.compass(0.93, -0.36));
		// home by air with the way home's reserve for the bed's distance (38 a thousand blocks and 8), else on foot
		assertTrue(FlyLine.homeByAir(FlyHome.reserve(750), 750));
		assertFalse(FlyLine.homeByAir(FlyHome.reserve(750) - 1, 750));
		assertFalse(FlyLine.homeByAir(0, 50));
	}

	@Test
	void aLineThatDidNotGetGoingLeavesTheWalkGoing() {
		// the smoke of 10 Dec 2026: the out leg turned 84 blocks out of 4848 by the rockets, and the legs counted flown 94 out
		assertFalse(FlyLine.gotGoing(94, 4848, FlyLine.CUT_ROCKETS));
		assertNull(FlyLine.giveUp(FlyLine.LEGS_FLOWN, FlyLine.gotGoing(94, 4848, FlyLine.CUT_ROCKETS), false, "cocoa_beans", -1, 0, 94, "", true));
		// such a line may be flown again, as a take-off that came down at once
		assertFalse(FlyLine.usedUp(true, 1));
		assertTrue(FlyLine.usedUp(true, FlyLine.TRIES));
		// GOING out and half the planned out: got going, cut or not
		assertTrue(FlyLine.gotGoing(3700, 3712, null));
		assertTrue(FlyLine.gotGoing(2000, 4000, null));
		assertFalse(FlyLine.gotGoing(1999, 4000, null), "under half the planned out");
		assertFalse(FlyLine.gotGoing(700, 700, null), "a short line flown whole");
		assertTrue(FlyLine.gotGoing(800, 800, null));
		// the out leg cut by a sea after GOING: got going
		assertTrue(FlyLine.gotGoing(1325, 4000, FlyLine.CUT_SEA));
		// the rockets before half the plan: the burn was wrong, not the land (the smoke of 10 Dec 2026: 809 of 4528)
		assertFalse(FlyLine.gotGoing(809, 4528, FlyLine.CUT_ROCKETS));
		assertTrue(FlyLine.gotGoing(2264, 4528, FlyLine.CUT_ROCKETS));
		assertFalse(FlyLine.gotGoing(799, 4000, FlyLine.CUT_SEA), "short of GOING");
		// dusk ended the look, not the land: the line waits for another day
		assertFalse(FlyLine.gotGoing(1000, 4000, FlyLine.CUT_DUSK));
		assertTrue(FlyLine.gotGoing(2000, 4000, FlyLine.CUT_DUSK), "half the planned out flown");
		assertFalse(FlyLine.gotGoing(1500, 4000, "thunder"), "thunder is no cut that counts");
	}

	@Test
	void aLineForAPlaceEndsBeyondIt() {
		// (steering 235) a place 1500 off: out to 1808 (1800 in steps of 16), whatever more the rockets would fly
		assertEquals(1808, FlyLine.toPlace(3710, 1500), 1e-9);
		// the day or the rockets cut it shorter: that stands
		assertEquals(1200, FlyLine.toPlace(1200, 1500), 1e-9);
		// a near place: below MIN_OUT, so the walk takes it
		assertTrue(FlyLine.toPlace(3710, 200) < FlyLine.MIN_OUT);
		// a whole line to a place the day allows is flown: the share is of the line to the place
		assertNull(FlyLine.notFlown(FlyLine.toPlace(2261, 1500), FlyLine.toPlace(3710, 1500)));
	}

	@Test
	void aLineTheDayCutsShortWaitsForALongerDay() {
		// the smoke of 10 Dec 2026: 2261, 1278 and 947 out by the clock against about 3700 by the rockets
		assertEquals("too late in the day", FlyLine.notFlown(2261, 3710));
		assertEquals("too late in the day", FlyLine.notFlown(1278, 3710));
		assertEquals("too late in the day", FlyLine.notFlown(947, 3710));
		assertEquals("too late in the day", FlyLine.notFlown(500, 3710));
		// a morning take-off: the rockets set it
		assertNull(FlyLine.notFlown(3710, 3710));
		assertNull(FlyLine.notFlown(2800, 3710));
		// few rockets: a short line by the rockets is flown whole when the day lets it
		assertNull(FlyLine.notFlown(700, 700));
		assertEquals("too few rockets", FlyLine.notFlown(500, 500));
		assertEquals("too few rockets", FlyLine.notFlown(0, 0));
	}

	@Test
	void theBandsInWordsForAPlayer() {
		// the biggest band; the next too where it has at least half as many columns; ocean as sea, mountain as mountains
		assertEquals(" over mostly cold and warm land", FlyLine.over("warm 29412, cold 44713, mountain 21747, ocean 16030"));
		assertEquals(" over mostly cold land and sea", FlyLine.over("warm 9000, cold 44713, mountain 21747, ocean 26030"));
		assertEquals(" over mostly sea and cold land", FlyLine.over("warm 0, cold 30000, mountain 0, ocean 50000"));
		assertEquals(" over mostly mountains", FlyLine.over("warm 10, cold 20, mountain 900, ocean 30"));
		assertEquals(" over mostly warm land and mountains", FlyLine.over("warm 900, cold 20, mountain 500, ocean 30"));
		assertEquals(" over mostly sea", FlyLine.over("warm 0, cold 0, mountain 0, ocean 4"));
		// no column in any band: plains, forests, swamps
		assertEquals(" over temperate land", FlyLine.over("warm 0, cold 0, mountain 0, ocean 0"));
		// no bands (an autopilot without them), or what is not a count: nothing said
		assertEquals("", FlyLine.over(""));
		assertEquals("", FlyLine.over(null));
		assertEquals("", FlyLine.over("warm x, cold 3"));
		assertEquals("no cactus found: flew 900 blocks east and back", FlyLine.giveUp(FlyLine.LEGS_FLOWN, true, false, "cactus", 1, 0, 900, "", true));
	}

	@Test
	void theWaitSaysWhyTheBuddyIsNotInTheOpen() {
		assertNull(FlyLine.notOpen(false, false, true, true, true));
		// seated in a boat under the open sky: the boat, not the sky
		assertEquals(FlyLine.RIDING_BOAT, FlyLine.notOpen(true, true, true, false, false));
		assertEquals("riding", FlyLine.notOpen(true, false, true, false, false));
		assertEquals("no open sky", FlyLine.notOpen(false, false, false, true, true));
		assertEquals("off the ground", FlyLine.notOpen(false, false, true, false, true));
		assertEquals("no climb path", FlyLine.notOpen(false, false, true, true, false));
		// the take-off's reason passes it on in place of "no open sky"
		assertEquals(FlyLine.RIDING_BOAT, FlyHome.scoutNo(true, true, true, false, true, false, FlyLine.RIDING_BOAT, false, 100, 100, 400, 128, 20));
		assertEquals("no open sky", FlyHome.scoutNo(true, true, true, false, true, false, false, false, 100, 100, 400, 128, 20));
		assertNull(FlyHome.scoutNo(true, true, true, false, true, false, (String) null, false, 100, 100, 400, 128, 20));
	}

	@Test
	void offTheBoatOnlyWhereTheBoatIsAllThatHoldsItAndDryLandLiesBeside() {
		assertTrue(FlyLine.leavesBoat(FlyLine.RIDING_BOAT, null, true));
		// over open water: the line waits until the boat trip ends
		assertFalse(FlyLine.leavesBoat(FlyLine.RIDING_BOAT, null, false));
		// something else holds it too (a monster near): it waits seated
		assertFalse(FlyLine.leavesBoat(FlyLine.RIDING_BOAT, "a monster near", true));
		// on a horse, or not seated at all
		assertFalse(FlyLine.leavesBoat("riding", null, true));
		assertFalse(FlyLine.leavesBoat("no open sky", null, true));
		assertFalse(FlyLine.leavesBoat(null, null, true));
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

	@Test
	void theLastTryOfALineThatNeverGotGoingGivesUp() {
		assertFalse(FlyLine.spent(true, 1));
		assertFalse(FlyLine.spent(true, FlyLine.TRIES - 1));
		assertTrue(FlyLine.spent(true, FlyLine.TRIES));
		assertFalse(FlyLine.spent(false, FlyLine.TRIES), "a line that got going gives up by itself");
	}

	// (fly_second_line) the order's reason after one line, and after two
	@Test
	void theGiveUpNamesBothLinesAfterTheSecond() {
		assertEquals("saw nothing", FlyLine.bothLines("", "saw nothing"));
		assertEquals("saw nothing", FlyLine.bothLines(null, "saw nothing"));
		assertEquals("the second line: cold land; the first line: sea", FlyLine.bothLines("sea", "cold land"));
	}
}
