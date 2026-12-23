package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;

/**
 * The glide against the numbers of the 26.3 source, and the planner flown in a closed loop (a plan every tick, one tick
 * flown) through made-up worlds: it must never hit a block, and must land slower than the game's 0.5 a tick.
 */
class FlightTest {
	/** Ground: everything at y 63 and below is solid. */
	private static final Flight.World FLAT = (x, y, z) -> y <= 63;

	/** The yaw that flies toward +x. */
	private static final double EAST = -90;

	@Test
	void levelGlideComesDownSlowly() {
		Flight.State s = new Flight.State(0, 200, 0, 0.8, 0, 0, EAST, 0, 0);
		for (int t = 0; t < 400; t++) Flight.step(FLAT, s, EAST, 0);
		// the steady state of updateFallFlyingMovement at pitch 0: gravity first (-0.02), then the lift takes a tenth of
		// that back, then the drag: vy = 0.98 * 0.9 * (vy - 0.02), so -0.1495
		assertEquals(-0.1495, s.vy, 0.001);
		assertTrue(s.vy > -Flight.SAFE_DESCENT);
	}

	@Test
	void aRocketPullsToItsSpeed() {
		Flight.State s = new Flight.State(0, 200, 0, 0.2, 0, 0, EAST, 0, 40);
		for (int t = 0; t < 40; t++) Flight.step(FLAT, s, EAST, 0);
		assertTrue(s.horizontal() > 1.4 && s.horizontal() < 1.9, "speed " + s.horizontal());
	}

	@Test
	void theLookIsTheGames() {
		double[] l = Flight.look(EAST, 0);
		assertEquals(1, l[0], 1e-9);
		assertEquals(0, l[1], 1e-9);
		assertEquals(0, l[2], 1e-9);
		assertEquals(-1, Flight.look(0, 90)[1], 1e-9);   // pitch 90 is straight down
		assertEquals(EAST, Flight.yawTo(0, 0, 10, 0), 1e-9);
	}

	/** A plan every tick, one tick flown; fails at a hit or a hard landing, returns the state at the end. */
	private static Flight.State loop(Flight.World w, Flight.State s, Flight.Goal goal, int ticks, int rockets) {
		int left = rockets;
		for (int t = 0; t < ticks; t++) {
			Flight.Plan p = Flight.best(w, s, goal, left > 0, 15);
			if (p.rocket && s.rocket == 0) { s.rocket = 15; left--; }
			Flight.Event e = Flight.step(w, s, p.yaw, p.pitch);
			if (e == Flight.Event.HIT) fail("hit at tick " + t + " at " + Math.round(s.x) + "," + Math.round(s.y) + "," + Math.round(s.z) + " speed " + s.horizontal());
			if (e == Flight.Event.WATER) return s;
			if (e == Flight.Event.LANDED) {
				if (s.vy <= -0.5) fail("hard landing at tick " + t + ": " + s.vy);
				if (s.horizontal() >= Flight.SAFE_SIDEWAYS) fail("fast landing at tick " + t + ": " + s.horizontal() + " sideways");
				return s;
			}
		}
		return s;
	}

	@Test
	void neverIntoAWallItCannotPass() {
		// a wall from the ground to the sky across the whole way: turn away, not fly into it
		Flight.World w = (x, y, z) -> y <= 63 || x == 60 || x == 61;
		Flight.State s = new Flight.State(0, 90, 0, 1.2, 0, 0, EAST, 0, 0);
		Flight.State end = loop(w, s, new Flight.Goal(120, 90, 0, 0, 0, 0, false), 500, 5);
		assertTrue(end.x < 60, "through the wall to " + end.x);
	}

	@Test
	void overAWallWithRockets() {
		Flight.World w = (x, y, z) -> y <= 63 || (x >= 60 && x <= 62 && y <= 105);
		Flight.State s = new Flight.State(0, 90, 0, 1.0, 0, 0, EAST, 0, 0);
		Flight.State end = loop(w, s, new Flight.Goal(160, 95, 0, 0, 0, 0, false), 600, 6);
		assertTrue(end.x > 70, "not past the wall: " + Math.round(end.x));
	}

	@Test
	void landsSlowlyNearTheSpot() {
		Flight.State s = new Flight.State(0, 95, 0, 1.0, 0, 0, EAST, 0, 0);
		Flight.State end = loop(FLAT, s, new Flight.Goal(70, 64, 0, 0, 0, 0, true), 800, 0);
		assertNotEquals(95, end.y);
		assertEquals(64, end.y, 1e-6, "did not come down");
		assertTrue(Math.hypot(end.x - 70, end.z) <= 3, "landed at " + at(end));
	}

	/** A landing as Glide flies it from the arrival: the spot as the goal, no rockets; the state where it came down. */
	private static Flight.State land(Flight.World w, Flight.State s, double sx, double sy, double sz, int ticks) {
		Flight.State end = loop(w, s, new Flight.Goal(sx, sy, sz, 0, 0, 0, true), ticks, 0);
		assertEquals(0, Flight.heightAbove(w, end.x, end.y, end.z), "still in the air at " + at(end));
		return end;
	}

	private static String at(Flight.State s) { return Math.round(s.x * 10) / 10.0 + "," + Math.round(s.y * 10) / 10.0 + "," + Math.round(s.z * 10) / 10.0; }

	@Test
	void landsOnTheSpotFromHighAbove() {
		// arrived 24 blocks short of the spot and 40 above it, at cruising speed: over the spot first, then down onto it, not
		// straight down where the flare has bled the speed (1 Dec 2026: 9 to 35 blocks short)
		Flight.State end = land(FLAT, new Flight.State(46, 104, 0, 1.3, 0, 0, EAST, 0, 0), 70.5, 64, 0.5, 1500);
		assertEquals(64, end.y, 1e-6, "not down on the ground: " + at(end));
		assertTrue(Math.hypot(end.x - 70.5, end.z - 0.5) <= 3, "landed at " + at(end));
	}

	/** A landing flown as Glide flies it, to the touchdown: [ticks, x, y, z]; fails at a hit, a hard landing or none. */
	private static double[] touchdown(Flight.World w, Flight.State s, Flight.Goal goal, int ticks) {
		for (int t = 0; t < ticks; t++) {
			Flight.Plan p = Flight.best(w, s, goal, false, 15);
			Flight.Event e = Flight.step(w, s, p.yaw, p.pitch);
			if (e == Flight.Event.HIT) fail("hit at tick " + t + " at " + at(s));
			if (e == Flight.Event.LANDED) {
				if (s.vy <= -0.5) fail("hard landing at tick " + t + ": " + s.vy);
				if (s.horizontal() >= Flight.SAFE_SIDEWAYS) fail("fast landing at tick " + t + ": " + s.horizontal() + " sideways");
			}
			if (e != Flight.Event.NONE) return new double[] { t, s.x, s.y, s.z };
		}
		fail("not down in " + ticks + " ticks: " + at(s));
		return null;
	}

	@Test
	void theQuickLandingComesDownSoonerAndSafely() {
		// arrived on the glide path (Flight.cruiseHeight): ARRIVE across and ARRIVE_HEIGHT above the spot, at cruising speed;
		// and arrived higher, 20 above. At night (or with monsters near the spot) the landing comes down the quick way, as
		// obtain.119 did, not over the spot: the hover over it gathered the monsters under it (1 Dec 2026)
		for (double above : new double[] { Flight.ARRIVE_HEIGHT, 20 }) {
			Flight.State a = new Flight.State(70.5 - Flight.ARRIVE, 64 + above, 0.5, 1.3, -0.2, 0, EAST, 0, 0);
			double[] day = touchdown(FLAT, a.copy(), Flight.Goal.landing(70.5, 64, 0.5, false), 1500);
			double[] quick = touchdown(FLAT, a.copy(), Flight.Goal.landing(70.5, 64, 0.5, true), 1500);
			double dayOff = Math.hypot(day[1] - 70.5, day[3] - 0.5), quickOff = Math.hypot(quick[1] - 70.5, quick[3] - 0.5);
			System.out.println("landing from " + above + " above: over the spot " + (int) day[0] + " ticks, " + Math.round(dayOff * 10) / 10.0
				+ " off; quick " + (int) quick[0] + " ticks, " + Math.round(quickOff * 10) / 10.0 + " off");
			assertTrue(quick[0] < day[0], "the quick landing took " + quick[0] + " ticks, over the spot " + day[0]);
			assertEquals(64, quick[2], 1e-6, "quick, not down on the ground: " + quick[2]);
			assertTrue(quickOff <= 16, "quick, landed " + quickOff + " off");
		}
	}

	@Test
	void landsOnTheSpotNotOnTheCrownBesideIt() {
		// a crown of 3 by 5 from 66 to 72 high eight blocks before the spot, under where the flare bleeds the speed: not on it
		Flight.World w = (x, y, z) -> y <= 63 || (x >= 60 && x <= 62 && Math.abs(z) <= 2 && y >= 66 && y <= 72);
		Flight.State end = land(w, new Flight.State(46, 100, 0, 1.3, 0, 0, EAST, 0, 0), 70.5, 64, 0.5, 1500);
		assertEquals(64, end.y, 1e-6, "on the crown: " + at(end));
		assertTrue(Math.hypot(end.x - 70.5, end.z - 0.5) <= 3, "landed at " + at(end));
	}

	@Test
	void landsOnTheSpotBelowACliffNotOnItsEdge() {
		// the spot five blocks past the edge of a cliff 12 high: on 1 Dec 2026 landings came down on such ledges and slopes
		// beside their spot, as any landing within sight beat a stall down over the spot (here 4.6 blocks off, on the edge)
		Flight.World cliff = (x, y, z) -> y <= (x < 66 ? 75 : 63);
		Flight.State end = land(cliff, new Flight.State(46, 100, 0, 1.3, 0, 0, EAST, 0, 0), 70.5, 64, 0.5, 1500);
		assertEquals(64, end.y, 1e-6, "on the cliff: " + at(end));
		assertTrue(Math.hypot(end.x - 70.5, end.z - 0.5) <= 3, "landed at " + at(end));
		// arrived slow, as a flight that braked before its point arrives
		end = land(cliff, new Flight.State(52, 100, 0, 0.45, -0.1, 0, EAST, -20, 0), 70.5, 64, 0.5, 1500);
		assertTrue(Math.hypot(end.x - 70.5, end.z - 0.5) <= 3, "slow, landed at " + at(end));
	}

	@Test
	void landsOnTheSpotPastTheCrowns() {
		// crowns from 66 to 71 high all along the last 25 blocks before a clearing with the spot, arrived slow above them
		Flight.World trees = (x, y, z) -> y <= 63 || (x >= 44 && x <= 67 && Math.floorMod(x, 5) < 3 && Math.floorMod(z + 1, 5) < 3 && y >= 66 && y <= 71);
		Flight.State end = land(trees, new Flight.State(50, 92, 0, 0.45, -0.1, 0, EAST, -20, 0), 70.5, 64, 0.5, 1500);
		assertEquals(64, end.y, 1e-6, "on a crown: " + at(end));
		assertTrue(Math.hypot(end.x - 70.5, end.z - 0.5) <= 3, "landed at " + at(end));
	}

	@Test
	void landsOnTheSpotBelowAHillside() {
		// the spot at the foot of a slope that rises a block every two blocks before it, up to 30 above it: the landing
		// came down on such a slope 17 blocks short and 22 above the spot (1 Dec 2026), here it must reach the foot
		Flight.World w = (x, y, z) -> y <= 63 + Math.max(0, Math.min(30, (66 - x) / 2));
		Flight.State end = land(w, new Flight.State(46, 110, 0, 1.2, 0, 0, EAST, 0, 0), 70.5, 64, 0.5, 1500);
		assertTrue(Math.hypot(end.x - 70.5, end.z - 0.5) <= 3, "landed at " + at(end));
	}

	@Test
	void landsBesideAHillWithoutHittingIt() {
		// a hill of 20 high just before the spot: down past it, never into its side
		Flight.World w = (x, y, z) -> y <= 63 || (x >= 40 && x <= 55 && Math.abs(z) <= 30 && y <= 83);
		Flight.State s = new Flight.State(0, 92, 0, 1.0, 0, 0, EAST, 0, 0);
		Flight.State end = loop(w, s, new Flight.Goal(75, 64, 0, 0, 0, 0, true), 900, 0);
		assertTrue(end.y < 90, "did not land");
	}

	@Test
	void landsSlowlyOnSteps() {
		// terraces of one block every four blocks: coming down fast, the edge of the next one is a hit
		Flight.World w = (x, y, z) -> y <= 63 + Math.max(0, Math.min(8, Math.floorDiv(x - 40, 4)));
		Flight.State s = new Flight.State(0, 95, 0, 1.2, 0, 0, EAST, 0, 0);
		Flight.State end = loop(w, s, new Flight.Goal(60, 68, 0, 0, 0, 0, true), 900, 0);
		assertTrue(end.y < 80, "did not land");
	}

	@Test
	void aFastTouchdownIsNoSafeOne() {
		// level ground, coming in at 1.2 a tick just above it: the step lands the flyer, but too fast to count as safe
		Flight.State s = new Flight.State(0, 64.1, 0, 1.2, -0.2, 0, EAST, 0, 0);
		assertEquals(Flight.Event.LANDED, Flight.step(FLAT, s, EAST, 0));
		assertTrue(s.horizontal() > Flight.SAFE_SIDEWAYS);
		// and into a step at that speed is a hit
		Flight.World step = (x, y, z) -> y <= 63 || (x >= 2 && y <= 64);
		Flight.State t = new Flight.State(0.9, 64.1, 0, 1.2, -0.2, 0, EAST, 0, 0);
		assertEquals(Flight.Event.HIT, Flight.step(step, t, EAST, 0));
	}

	@Test
	void keepsAboveTheSea() {
		// sea floor at 40, water up to 62: water is no wall, but it is the surface the height is kept above
		Flight.World sea = new Flight.World() {
			@Override public boolean solid(int x, int y, int z) { return y <= 40; }
			@Override public boolean floor(int x, int y, int z) { return y <= 62; }
		};
		// with rockets enough: without them a glide over the sea must end in it some time (safe, and Glide lands then)
		Flight.State s = new Flight.State(0, 72, 0, 1.2, 0, 0, EAST, 0, 0);
		int left = 200;
		double lowest = s.y;
		for (int t = 0; t < 500; t++) {
			Flight.Plan p = Flight.best(sea, s, new Flight.Goal(2000, 70, 0, 0, 0, 0, false), left > 0, 15);
			if (p.rocket && s.rocket == 0) { s.rocket = 15; left--; }
			Flight.step(sea, s, p.yaw, p.pitch);
			lowest = Math.min(lowest, s.y);
		}
		assertTrue(lowest > 64, "down to " + lowest + " over the sea");
	}

	@Test
	void theLineCruiseClimbsToTheLegsHeight() {
		// (fly_line) a line's leg 3000 east at y 160 over flat ground, from y 72: with the ground's floor alone (76) the climb
		// toward a point that far off is worth under a point and the cruise stays low; the line's floor takes it up
		double[] low = cruise(76), line = cruise(FlyLine.cruiseFloor(76, 3000, 160));
		String seen = "the line's cruise " + java.util.Arrays.toString(line) + ", the ground's floor alone " + java.util.Arrays.toString(low);
		assertTrue(line[line.length - 1] >= FlyLine.Y - 8, seen);
		assertTrue(low[low.length - 1] < line[line.length - 1] - 30, seen);
	}

	/** A minute toward a point 3000 east at y 160 with the cruise floor given, as Glide's goal: the height every 10 s. */
	private static double[] cruise(double floor) {
		Flight.State s = new Flight.State(0, 72, 0, 1.2, 0, 0, EAST, 0, 0);
		int left = 64;
		double[] ys = new double[6];
		for (int t = 0; t < 1200; t++) {
			Flight.Goal g = new Flight.Goal(3000, Flight.cruiseHeight(s.y, 3000 - s.x, 160, floor), 0, 0, 0, 0, false, floor);
			Flight.Plan p = Flight.best(FLAT, s, g, left > 0, 15);
			if (p.rocket && s.rocket == 0) { s.rocket = 15; left--; }
			if (Flight.step(FLAT, s, p.yaw, p.pitch) == Flight.Event.HIT) fail("hit at tick " + t + " at y " + Math.round(s.y));
			if (t % 200 == 199) ys[t / 200] = Math.round(s.y);
		}
		return ys;
	}

	@Test
	void notIntoWhatIsNotLoaded() {
		// beyond x 100 nothing is known yet: it counts as solid, so turn or wait in front of it
		Flight.World w = (x, y, z) -> y <= 63 || x >= 100;
		Flight.State s = new Flight.State(0, 90, 0, 1.4, 0, 0, EAST, 0, 0);
		Flight.State end = loop(w, s, new Flight.Goal(300, 90, 0, 0, 0, 0, false), 400, 4);
		assertTrue(end.x < 100);
	}

	@Test
	void followsAFlyingTarget() {
		// a target that flies off east at 1.2 a tick: kept up with within reach using rockets, and nothing hit
		Flight.State s = new Flight.State(0, 90, 0, 0.9, 0, 0, EAST, 0, 0);
		int left = 20;
		double tx = 20;
		for (int t = 0; t < 400; t++) {
			tx += 1.2;
			Flight.Goal goal = new Flight.Goal(tx - 6, 93, 0, 1.2, 0, 0, false);
			Flight.Plan p = Flight.best(FLAT, s, goal, left > 0, 15);
			if (p.rocket && s.rocket == 0) { s.rocket = 15; left--; }
			assertEquals(Flight.Event.NONE, Flight.step(FLAT, s, p.yaw, p.pitch), "tick " + t);
		}
		assertTrue(Math.abs(tx - s.x) < 60, "fell behind: " + Math.round(tx - s.x));
	}

	// ---------- the take-off ----------

	@Test
	void takesOffFromTheGroundNotFromAHop() {
		// in the air a block or two up (a hop, as a jump key held from before made it): down first, whatever the look
		assertEquals(Flight.Takeoff.LAND_FIRST, Flight.takeoffStep(false, 0, -50, -50));
		assertEquals(Flight.Takeoff.LAND_FIRST, Flight.takeoffStep(false, Flight.HOP - 1, -50, -50));
		// standing: the look up first, then the jump
		assertEquals(Flight.Takeoff.LOOK_FIRST, Flight.takeoffStep(true, 0, 0, -50));
		assertEquals(Flight.Takeoff.JUMP, Flight.takeoffStep(true, 0, -42, -50));
		// off a ledge, high in the air: the glide from there, once the look is up too
		assertEquals(Flight.Takeoff.LOOK_FIRST, Flight.takeoffStep(false, 12, 10, -50));
		assertEquals(Flight.Takeoff.GLIDE, Flight.takeoffStep(false, 12, -45, -50));
	}

	@Test
	void takesOffTowardTheGoalInTheOpen() {
		assertEquals(Flight.CLIMBS[0], Flight.takeoffPitch(FLAT, 0.5, 64, 0.5, EAST, 15), 1e-9);
	}

	@Test
	void takesOffSteeperPastATreeAhead() {
		// a crown three blocks ahead, from two to eight blocks up: the climb toward it at -50 runs into it
		Flight.World tree = (x, y, z) -> y <= 63 || (x >= 3 && x <= 5 && Math.abs(z) <= 2 && y >= 66 && y <= 72);
		double pitch = Flight.takeoffPitch(tree, 0.5, 64, 0.5, EAST, 15);
		assertTrue(pitch < Flight.CLIMBS[0], "pitch " + pitch);
	}

	/** A take-off flown on from the glide's start: the climb picked, then a plan every other tick; true when it hits a wall. */
	private static boolean takeOffHits(Flight.World w, Flight.Goal goal, boolean held) {
		double pitch = Flight.takeoffPitch(w, 0.5, 64, 0.5, EAST, 15);
		assertFalse(Double.isNaN(pitch));
		Flight.State s = new Flight.State(0.5, 65.2, 0.5, 0, 0, 0, EAST, pitch, 15);
		Flight.Plan p = null;
		for (int t = 0; t < 60; t++) {
			if ((t & 1) == 0) {
				p = Flight.best(w, s, goal, false, 15);
				if (held) p = Flight.holdClimb(w, s, p, EAST, pitch, t, 15);
			}
			Flight.Event e = Flight.step(w, s, p.yaw, p.pitch);
			if (e == Flight.Event.HIT) return true;
			if (e != Flight.Event.NONE) return false;
		}
		return false;
	}

	@Test
	void theSteepClimbPastARockIsHeld() {
		// a stand in a niche: rock three blocks ahead and to both sides, 14 high, open behind and above
		Flight.World niche = (x, y, z) -> y <= 63 || (x >= 3 || Math.abs(z) >= 4 || x <= -5) && y <= 78;
		Flight.Goal goal = new Flight.Goal(1000, 70, 0, 0, 0, 0, false);
		assertTrue(Flight.takeoffPitch(niche, 0.5, 64, 0.5, EAST, 15) < Flight.CLIMBS[0]);
		assertTrue(takeOffHits(niche, goal, false), "the fan alone climbs clear: this rock shows nothing");
		assertFalse(takeOffHits(niche, goal, true));
	}

	@Test
	void theClimbIsHeldOnlyWhileItsRocketPullsAndNothingBetterIsThere() {
		Flight.World niche = (x, y, z) -> y <= 63 || x >= 3 && y <= 78;
		Flight.State s = new Flight.State(0.5, 65.2, 0.5, 0, 0, 0, EAST, -80, 15);
		Flight.Result hit = new Flight.Result();
		hit.event = Flight.Event.HIT;
		hit.tick = 6;
		Flight.Plan bad = new Flight.Plan(EAST, -40, false, 0, hit);
		assertEquals(-90, Flight.holdClimb(niche, s, bad, EAST, -80, 0, 15).pitch, 1e-9);
		assertEquals(bad, Flight.holdClimb(niche, s, bad, EAST, -80, Flight.climbTicks(15), 15));
		Flight.Plan safe = new Flight.Plan(EAST, -40, false, 0, new Flight.Result());
		// a safe way takes over from the plain climb, not from a steep one picked for the rock ahead, while that one is clear
		assertEquals(safe, Flight.holdClimb(niche, s, safe, EAST, Flight.CLIMBS[0], 0, 15));
		Flight.World rock = (x, y, z) -> y <= 63 || x >= 6 && y <= 78;
		assertEquals(-80, Flight.holdClimb(rock, s, safe, EAST, -80, 0, 15).pitch, 1e-9);
		// nearer the rock than reckoned that climb meets it, straight up does not
		assertEquals(-90, Flight.holdClimb(niche, s, safe, EAST, -80, 0, 15).pitch, 1e-9);
		assertEquals(safe, Flight.holdClimb(rock, s, safe, EAST, -80, Flight.climbTicks(15), 15));
		// the climb blocked before the plan's own hit: the plan stays
		Flight.World lid = (x, y, z) -> y <= 63 || y == 67;
		assertEquals(bad, Flight.holdClimb(lid, s, bad, EAST, -80, 0, 15));
		assertEquals(safe, Flight.holdClimb(lid, s, safe, EAST, -80, 0, 15));
	}

	@Test
	void theSteepClimbAsksForTheRocketThatWasLost() {
		// the first shot went into the move out of the backpack: no pull yet, and the fan asks for none
		Flight.World rock = (x, y, z) -> y <= 63 || x >= 6 && y <= 78;
		Flight.State s = new Flight.State(0.5, 65.2, 0.5, 0, 0, 0, EAST, -80, 0);
		Flight.Plan safe = new Flight.Plan(EAST, -40, false, 0, new Flight.Result());
		Flight.Plan p = Flight.holdClimb(rock, s, safe, EAST, -80, 1, 15);
		assertEquals(-80, p.pitch, 1e-9);
		assertTrue(p.rocket);
		// one under way, or one that has burnt out: no second
		assertFalse(Flight.holdClimb(rock, new Flight.State(0.5, 65.2, 0.5, 0, 0, 0, EAST, -80, 15), safe, EAST, -80, 1, 15).rocket);
		assertFalse(Flight.holdClimb(rock, s, safe, EAST, -80, 16, 15).rocket);
		// the plain climb is left to the fan
		assertEquals(safe, Flight.holdClimb(rock, s, safe, EAST, Flight.CLIMBS[0], 1, 15));
	}

	@Test
	void noTakeOffUnderARoof() {
		// leaves eight blocks up over the whole stand: no climb clears them, so the buddy walks out first
		Flight.World roof = (x, y, z) -> y <= 63 || (y == 72 && Math.abs(x) <= 12 && Math.abs(z) <= 12);
		assertTrue(Double.isNaN(Flight.takeoffPitch(roof, 0.5, 64, 0.5, EAST, 15)));
	}

	// ---------- the cruise height ----------

	@Test
	void cruisesAboveTheGroundAhead() {
		assertEquals(64 + Flight.CLEAR_AHEAD, Flight.cruiseFloor((x, z) -> 64, 0, 0, 500, 0));
		// a cliff up to 100 a hundred blocks ahead: seen, and cleared
		Flight.Heights cliff = (x, z) -> x >= 100 ? 101 : 63;
		assertEquals(101 + Flight.CLEAR_AHEAD, Flight.cruiseFloor(cliff, 0, 0, 500, 0));
		// beside the way, within BESIDE, counts too
		Flight.Heights hillBeside = (x, z) -> x >= 50 && x < 60 && z == Flight.BESIDE ? 90 : 63;
		assertEquals(90 + Flight.CLEAR_AHEAD, Flight.cruiseFloor(hillBeside, 0, 0.5, 500, 0.5));
		// beyond AHEAD, or beyond the point, it is not looked at
		Flight.Heights far = (x, z) -> x >= Flight.AHEAD + 20 ? 150 : 63;
		assertEquals(63 + Flight.CLEAR_AHEAD, Flight.cruiseFloor(far, 0, 0, 500, 0));
		assertEquals(63 + Flight.CLEAR_AHEAD, Flight.cruiseFloor(cliff, 0, 0, 60, 0));
		// nothing loaded ahead
		assertEquals(Integer.MIN_VALUE, Flight.cruiseFloor((x, z) -> Integer.MIN_VALUE, 0, 0, 500, 0));
	}

	@Test
	void theFloorComesDownNearThePoint() {
		Flight.Heights flat = (x, z) -> 64;
		// FADE and more before the point, the whole clearance; 24 before it, a part; at the point, CLEAR_NEAR
		assertEquals(64 + Flight.CLEAR_AHEAD, Flight.cruiseFloor(flat, 0, 0, Flight.FADE + 40, 0));
		int at24 = Flight.cruiseFloor(flat, 0, 0, 24, 0);
		assertTrue(at24 < 64 + Flight.CLEAR_AHEAD && at24 > 64 + Flight.CLEAR_NEAR, "floor " + at24);
		assertEquals(64 + Flight.CLEAR_NEAR + 1, Flight.cruiseFloor(flat, 0, 0, 2, 0));
		// a crown just before the point still counts, with the clearance of where it stands
		Flight.Heights crown = (x, z) -> x >= 18 && x < 22 ? 72 : 64;
		assertTrue(Flight.cruiseFloor(crown, 0, 0, 24, 0) >= 72 + Flight.CLEAR_NEAR, "over the crown");
	}

	@Test
	void theCruiseHeightComesDownTheGlidePath() {
		// far off: as before, four under the height at most, the point's height and the floor
		assertEquals(146, Flight.cruiseHeight(150, 1000, 70, 76), 1e-9);
		assertEquals(80, Flight.cruiseHeight(70, 1000, 70, 80), 1e-9);
		assertEquals(76, Flight.cruiseHeight(60, 1000, 70, Double.NEGATIVE_INFINITY), 1e-9);
		// near: on the glide path into the point, ARRIVE_HEIGHT above it at ARRIVE across
		assertEquals(70 + Flight.ARRIVE_HEIGHT + (100 - Flight.ARRIVE) / Flight.GLIDE_RATIO, Flight.cruiseHeight(150, 100, 70, 76), 1e-9);
		assertEquals(70 + Flight.ARRIVE_HEIGHT, Flight.cruiseHeight(150, Flight.ARRIVE, 70, Double.NEGATIVE_INFINITY), 1e-9);
		// never under the floor
		assertEquals(100, Flight.cruiseHeight(150, 30, 70, 100), 1e-9);
	}

	/**
	 * A flight to a point as Glide flies it: the cruise floor from the heights ahead, a plan every tick, one tick flown;
	 * fails at a hit or in a place it must never be. Returns the farthest x reached.
	 */
	private static double toPoint(Flight.World w, Flight.Heights h, Flight.State s, double px, double py, int ticks, int rockets,
			java.util.function.Predicate<Flight.State> never) {
		int left = rockets;
		double far = s.x;
		for (int t = 0; t < ticks; t++) {
			int f = Flight.cruiseFloor(h, s.x, s.z, px, 0);
			double floor = f == Integer.MIN_VALUE ? Double.NEGATIVE_INFINITY : f;
			Flight.Goal goal = new Flight.Goal(px, Math.max(Math.max(py, s.y - 10) + 6, floor), 0, 0, 0, 0, false, floor);
			Flight.Plan p = Flight.best(w, s, goal, left > 0, 15);
			if (p.rocket && s.rocket == 0) { s.rocket = 15; left--; }
			Flight.Event e = Flight.step(w, s, p.yaw, p.pitch);
			String at = " at tick " + t + " at " + Math.round(s.x) + "," + Math.round(s.y) + "," + Math.round(s.z);
			if (e == Flight.Event.HIT) fail("hit" + at);
			if (never.test(s)) fail("where it must not be" + at);
			far = Math.max(far, s.x);
			if (e != Flight.Event.NONE) break;
		}
		return far;
	}

	/**
	 * A flight to a point the whole way as Glide flies it: the cruise to the point on Flight.cruiseHeight, and from ARRIVE
	 * across the landing on it; fails at a hit or a hard landing. Returns where it came down.
	 */
	private static Flight.State flyAndLand(Flight.World w, Flight.Heights h, Flight.State s, double px, double py, int ticks, int rockets) {
		int left = rockets;
		for (int t = 0; t < ticks; t++) {
			double across = Math.hypot(px - s.x, s.z);
			if (across < Flight.ARRIVE) return land(w, s, px, py, 0.5, ticks - t);
			int f = Flight.cruiseFloor(h, s.x, s.z, px, 0.5);
			double floor = f == Integer.MIN_VALUE ? Double.NEGATIVE_INFINITY : f;
			Flight.Goal goal = new Flight.Goal(px, Flight.cruiseHeight(s.y, across, py, floor), 0.5, 0, 0, 0, false, floor);
			Flight.Plan p = Flight.best(w, s, goal, left > 0, 15);
			if (p.rocket && s.rocket == 0) { s.rocket = 15; left--; }
			Flight.Event e = Flight.step(w, s, p.yaw, p.pitch);
			if (e == Flight.Event.HIT) fail("hit at tick " + t + " at " + at(s));
			if (e != Flight.Event.NONE) return s;
		}
		return s;
	}

	@Test
	void fliesToAPointAndLandsOnIt() {
		// level ground, 300 blocks: down onto the point, not beside it
		Flight.State end = flyAndLand(FLAT, (x, z) -> 64, new Flight.State(0, 66, 0.5, 0.3, 0.3, 0, EAST, -50, 0), 300.5, 64, 3000, 20);
		assertEquals(64, end.y, 1e-6, "not down: " + at(end));
		assertTrue(Math.hypot(end.x - 300.5, end.z - 0.5) <= 3, "landed at " + at(end));
	}

	@Test
	void overARidgeAndDownOntoThePointBeyond() {
		// a ridge up to 100 from x 200 to 250, the point 50 blocks past it at the ground's 64: over the ridge, then down
		// onto the point from high above
		Flight.World w = (x, y, z) -> y <= 63 || x >= 200 && x <= 250 && y <= 100;
		Flight.Heights h = (x, z) -> x >= 200 && x <= 250 ? 101 : 64;
		Flight.State end = flyAndLand(w, h, new Flight.State(0, 66, 0.5, 0.3, 0.3, 0, EAST, -50, 0), 300.5, 64, 3000, 30);
		assertEquals(64, end.y, 1e-6, "not down at the point's height: " + at(end));
		assertTrue(Math.hypot(end.x - 300.5, end.z - 0.5) <= 3, "landed at " + at(end));
	}

	@Test
	void overACliffNotIntoItsCave() {
		// low over the sea (water to 62) toward a cliff of 100 from x 150, with a cave mouth from 63 to 87 high and 40
		// deep in it: a point beyond it at the sea's height is flown to over the cliff, never into the mouth
		Flight.World w = new Flight.World() {
			@Override public boolean solid(int x, int y, int z) {
				if (y <= 40) return true;
				if (x < 150) return false;
				if (x < 190 && Math.abs(z) <= 20 && y >= 63 && y <= 87) return false;
				return y <= 100;
			}

			@Override public boolean floor(int x, int y, int z) { return solid(x, y, z) || x < 150 && y <= 62; }
		};
		Flight.Heights h = (x, z) -> x < 150 ? 63 : 101;
		Flight.State s = new Flight.State(0, 68, 0, 1.2, 0, 0, EAST, 0, 0);
		double far = toPoint(w, h, s, 600, 71, 500, 30, st -> st.x >= 150 && st.x < 190 && st.y < 88);
		assertTrue(far > 250, "not past the cliff: " + Math.round(far));
	}

	@Test
	void cruisesAboveAForest() {
		// ground at 70 and from x 80 a forest of crowns three wide every six blocks up to 85: above them, not through them
		Flight.World w = (x, y, z) -> y <= 69 || x >= 80 && Math.floorMod(x, 6) < 3 && Math.floorMod(z, 6) < 3 && y <= 85;
		Flight.Heights h = (x, z) -> x >= 80 && Math.floorMod(x, 6) < 3 && Math.floorMod(z, 6) < 3 ? 86 : 70;
		Flight.State s = new Flight.State(0, 80, 0, 1.2, 0, 0, EAST, 0, 0);
		double far = toPoint(w, h, s, 700, 70, 400, 30, st -> st.x >= 80 && st.y < 86);
		assertTrue(far > 300, "not over the forest: " + Math.round(far));
	}

	@Test
	void aWallHitHoldsTheNextTakeOff() {
		assertTrue(Flight.wallHolds(4, 30, 20));
		assertFalse(Flight.wallHolds(Flight.WALL_NEAR, 30, 20));
		// hurt by it, nowhere until healed; and only for a while
		assertTrue(Flight.wallHolds(200, 30, 7.2f));
		assertFalse(Flight.wallHolds(4, Flight.WALL_TICKS, 7.2f));
		// another world's clock, or no hit yet
		assertFalse(Flight.wallHolds(4, -1, 7.2f));
		assertFalse(Flight.wallHolds(0, Long.MAX_VALUE / 2, 20));
	}
}
