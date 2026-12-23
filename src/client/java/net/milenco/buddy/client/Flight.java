package net.milenco.buddy.client;

/**
 * Flying with an elytra, worked out tick by tick with the game's own numbers (26.3: LivingEntity.updateFallFlyingMovement,
 * travelFallFlying, handleFallFlyingCollisions, Entity.checkFallDistanceAccumulation, FireworkRocketEntity.tick), and the way
 * to fly that goes with it, so that the buddy can follow a player who flies without dying of kinetic or fall damage.
 * Two rules keep the buddy alive, both from those sources:
 * <ul>
 * <li>a wall costs health only when it takes more than 0.3 blocks a tick of the horizontal speed ((loss * 10) - 3);</li>
 * <li>while gliding the fall distance goes back to 1 every tick of a descent slower than 0.5 a tick, so a landing that
 * comes in slower than that costs nothing (the safe fall distance is 3).</li>
 * </ul>
 * So the planner never lets a path touch a block on the way, and only lets it touch the ground coming down slowly.
 * Pure: the world is a question "is this block in the way", so the tests fly it without a game.
 */
final class Flight {
	private Flight() {}

	/** Is this block in the way: solid, lava, or not known yet (a chunk that is not loaded counts as solid). */
	@FunctionalInterface
	interface World {
		boolean solid(int x, int y, int z);

		/**
		 * The surface for the height kept: what is solid, and water too. Water is no wall (flying into it costs
		 * nothing), but counted as air the cruise height was measured to the sea floor, and over the sea the buddy dived in and
		 * the flight ended (18 Oct 2026).
		 */
		default boolean floor(int x, int y, int z) { return solid(x, y, z); }
	}

	static final double GRAVITY = 0.08;
	/** The glider's box: 0.6 wide and 0.6 high (Pose.FALL_FLYING). */
	static final double HALF = 0.3, HEIGHT = 0.6;
	/** Coming down slower than this, the landing costs nothing; the planner keeps a margin under the game's 0.5. */
	static final double SAFE_DESCENT = 0.4;
	/**
	 * Slower than this sideways, no collision can hurt: (0.3 * 10) - 3 is nothing, whatever stands in the way. A touchdown
	 * is only safe this slow (on 18 Oct 2026 a landing at 1.65 a tick ran into the ground's edge and cost 12 health).
	 */
	static final double SAFE_SIDEWAYS = 0.3;
	/** Nose up this far, the glide bleeds off its speed and comes down at about 0.37 a tick: the way to land slowly. */
	static final double FLARE = -30;
	/** A rocket pulls toward this speed along the look (FireworkRocketEntity: look * 0.1 + (look * 1.5 - motion) * 0.5). */
	static final double ROCKET_SPEED = 1.5;
	/** The turn the mouse makes in a tick at most, in the plan as in the game: a turn of a whole circle takes a second. */
	static final double YAW_RATE = 18, PITCH_RATE = 12;
	/** How far ahead a plan looks, and for how long the first move in it is held before it carries on to the goal. */
	static final int HORIZON = 44, HOLD = 10;

	/** Position and motion of the flyer; yaw and pitch are the game's (pitch positive is looking down). */
	static final class State {
		double x, y, z, vx, vy, vz, yaw, pitch;
		int rocket;   // ticks of a rocket's pull left

		State(double x, double y, double z, double vx, double vy, double vz, double yaw, double pitch, int rocket) {
			this.x = x; this.y = y; this.z = z; this.vx = vx; this.vy = vy; this.vz = vz; this.yaw = yaw; this.pitch = pitch; this.rocket = rocket;
		}

		State copy() { return new State(x, y, z, vx, vy, vz, yaw, pitch, rocket); }

		double speed() { return Math.sqrt(vx * vx + vy * vy + vz * vz); }

		double horizontal() { return Math.hypot(vx, vz); }
	}

	/** The game's view vector for a yaw and a pitch (Entity.calculateViewVector). */
	static double[] look(double yaw, double pitch) {
		double p = Math.toRadians(pitch), y = Math.toRadians(-yaw);
		return new double[] { Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p) };
	}

	/** The yaw that looks from (x, z) toward (tx, tz). */
	static double yawTo(double x, double z, double tx, double tz) {
		return Math.toDegrees(Math.atan2(-(tx - x), tz - z));
	}

	static double wrap(double deg) {
		deg %= 360;
		if (deg >= 180) deg -= 360;
		if (deg < -180) deg += 360;
		return deg;
	}

	/** How a tick ended: on, into a block, down on the ground, or into water (which ends the glide and costs nothing). */
	enum Event { NONE, HIT, LANDED, WATER }

	/** The ticks of one way of flying: what happened and when, and how it ended. */
	static final class Result {
		Event event = Event.NONE;
		int tick = -1;
		/** At a landing: how fast the flyer came down and how fast sideways. */
		double landVy, landHorizontal;
		/** The least room around the box on the way, in blocks (0.25, 0.75 or 1.5: rough on purpose). */
		double room = 1.5;
		State end;
	}

	/**
	 * One tick of flight: the turn toward the wanted look (as fast as the mouse turns), a rocket's pull, the glide, the move.
	 * Returns the event of this tick; on a landing the state stands where the flyer touched down.
	 */
	static Event step(World w, State s, double wantYaw, double wantPitch) {
		s.yaw += Math.max(-YAW_RATE, Math.min(YAW_RATE, wrap(wantYaw - s.yaw)));
		s.pitch += Math.max(-PITCH_RATE, Math.min(PITCH_RATE, Math.max(-90, Math.min(90, wantPitch)) - s.pitch));
		double[] l = look(s.yaw, s.pitch);
		if (s.rocket > 0) {
			s.vx += l[0] * 0.1 + (l[0] * ROCKET_SPEED - s.vx) * 0.5;
			s.vy += l[1] * 0.1 + (l[1] * ROCKET_SPEED - s.vy) * 0.5;
			s.vz += l[2] * 0.1 + (l[2] * ROCKET_SPEED - s.vz) * 0.5;
			s.rocket--;
		}
		glide(s, l);
		// the move: height first, then across (the game moves the larger horizontal axis first; for a box this size the
		// difference never decides between a hit and none)
		double ny = s.y + s.vy;
		if (blocked(w, s.x, ny, s.z)) {
			if (s.vy >= 0) return Event.HIT;   // the head against something
			// coming down onto something: a landing where the box stands on it; in the same tick the game still moves the
			// flyer across, so an edge or a step there is a collision while gliding, with its damage
			double top = Math.floor(ny) + 1;
			while (top <= s.y + 1e-9 && blocked(w, s.x, top, s.z)) top++;
			s.y = top;
			if (blocked(w, s.x + s.vx, s.y, s.z + s.vz)) return s.horizontal() > SAFE_SIDEWAYS ? Event.HIT : Event.LANDED;
			s.x += s.vx;
			s.z += s.vz;
			return Event.LANDED;
		}
		s.y = ny;
		if (blocked(w, s.x + s.vx, s.y, s.z + s.vz)) return Event.HIT;
		s.x += s.vx;
		s.z += s.vz;
		int fx = (int) Math.floor(s.x), fy = (int) Math.floor(s.y), fz = (int) Math.floor(s.z);
		if (w.floor(fx, fy, fz) && !w.solid(fx, fy, fz)) return Event.WATER;
		return Event.NONE;
	}

	/** LivingEntity.updateFallFlyingMovement, line for line. */
	static void glide(State s, double[] l) {
		double lean = Math.toRadians(s.pitch);
		double lookHor = Math.sqrt(l[0] * l[0] + l[2] * l[2]);
		double moveHor = Math.hypot(s.vx, s.vz);
		double lift = Math.cos(lean) * Math.cos(lean);
		s.vy += GRAVITY * (-1.0 + lift * 0.75);
		if (s.vy < 0 && lookHor > 0) {
			double convert = s.vy * -0.1 * lift;
			s.vx += l[0] * convert / lookHor;
			s.vy += convert;
			s.vz += l[2] * convert / lookHor;
		}
		if (lean < 0 && lookHor > 0) {
			double convert = moveHor * -Math.sin(lean) * 0.04;
			s.vx += -l[0] * convert / lookHor;
			s.vy += convert * 3.2;
			s.vz += -l[2] * convert / lookHor;
		}
		if (lookHor > 0) {
			s.vx += (l[0] / lookHor * moveHor - s.vx) * 0.1;
			s.vz += (l[2] / lookHor * moveHor - s.vz) * 0.1;
		}
		s.vx *= 0.99;
		s.vy *= 0.98;
		s.vz *= 0.99;
	}

	/** Does the glider's box at this place (feet at y) overlap a block that is in the way? */
	static boolean blocked(World w, double x, double y, double z) {
		return overlaps(w, x - HALF, y, z - HALF, x + HALF, y + HEIGHT, z + HALF);
	}

	private static boolean overlaps(World w, double x0, double y0, double z0, double x1, double y1, double z1) {
		int ax = (int) Math.floor(x0 + 1e-7), bx = (int) Math.floor(x1 - 1e-7);
		int ay = (int) Math.floor(y0 + 1e-7), by = (int) Math.floor(y1 - 1e-7);
		int az = (int) Math.floor(z0 + 1e-7), bz = (int) Math.floor(z1 - 1e-7);
		for (int x = ax; x <= bx; x++) for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) if (w.solid(x, y, z)) return true;
		return false;
	}

	/**
	 * The room around the box, roughly: 1.5 when nothing is within a block beside or above it, 0.75 when nothing within half a
	 * block, else 0.25. Not below: the ground under a landing is no wall, and counting it made every landing look tight.
	 */
	static double room(World w, State s) {
		if (!overlaps(w, s.x - HALF - 1, s.y + 0.1, s.z - HALF - 1, s.x + HALF + 1, s.y + HEIGHT + 1, s.z + HALF + 1)) return 1.5;
		if (!overlaps(w, s.x - HALF - 0.5, s.y + 0.1, s.z - HALF - 0.5, s.x + HALF + 0.5, s.y + HEIGHT + 0.5, s.z + HALF + 0.5)) return 0.75;
		return 0.25;
	}

	/** Blocks of air underneath down to the ground or the water, up to 64. */
	static int heightAbove(World w, double x, double y, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y);
		for (int d = 1; d <= 64; d++) if (w.floor(bx, by - d, bz)) return d - 1;
		return 64;
	}

	/**
	 * Fly the first move (look yaw1, pitch1, a rocket now or not) for HOLD ticks, and then on toward the goal with the
	 * continuation's simple rule, to the horizon; stop at the first hit or landing.
	 */
	static Result fly(World w, State start, double yaw1, double pitch1, boolean rocket, int rocketTicks, Goal goal) {
		State s = start.copy();
		if (rocket && s.rocket == 0) s.rocket = rocketTicks;
		Result r = new Result();
		for (int t = 0; t < HORIZON; t++) {
			double yaw, pitch;
			if (t < HOLD) { yaw = yaw1; pitch = pitch1; }
			else {
				double[] g = goal.at(t);
				yaw = yawTo(s.x, s.z, g[0], g[2]);
				// landing: glide toward the spot, and close to it nose up, so that the flyer comes down slowly both ways
				pitch = goal.landing ? (Math.hypot(g[0] - s.x, g[2] - s.z) < 16 || s.y - g[1] < 6 ? FLARE : 4)
					: s.y < g[1] - 2 && s.horizontal() > 0.7 ? -15 : 4;
			}
			Event e = step(w, s, yaw, pitch);
			if (e != Event.NONE) {
				r.event = e; r.tick = t;
				if (e == Event.LANDED) { r.landVy = s.vy; r.landHorizontal = s.horizontal(); }
				break;
			}
			if ((t & 1) == 0) r.room = Math.min(r.room, room(w, s));
		}
		r.end = s;
		return r;
	}

	/**
	 * Where to fly: a point, which may move (the followed player); whether the aim is to come down there; and the least
	 * height to cruise at on the way ({@link #cruiseFloor}, minus infinity for none).
	 */
	static final class Goal {
		final double x, y, z, vx, vy, vz, floor;
		final boolean landing;
		/** A landing the quick way: down along the glide near the spot, no hover over it (Flight.score). */
		final boolean quick;

		Goal(double x, double y, double z, double vx, double vy, double vz, boolean landing) {
			this(x, y, z, vx, vy, vz, landing, Double.NEGATIVE_INFINITY);
		}

		Goal(double x, double y, double z, double vx, double vy, double vz, boolean landing, double floor) {
			this(x, y, z, vx, vy, vz, landing, floor, false);
		}

		private Goal(double x, double y, double z, double vx, double vy, double vz, boolean landing, double floor, boolean quick) {
			this.x = x; this.y = y; this.z = z; this.vx = vx; this.vy = vy; this.vz = vz; this.landing = landing; this.floor = floor;
			this.quick = quick;
		}

		/** A landing on (x, y, z), the quick way or over the spot. */
		static Goal landing(double x, double y, double z, boolean quick) {
			return new Goal(x, y, z, 0, 0, 0, true, Double.NEGATIVE_INFINITY, quick);
		}

		double[] at(int t) { return new double[] { x + vx * t, y + vy * t, z + vz * t }; }
	}

	/** The way of flying chosen: the first move, and what the plan saw coming. */
	static final class Plan {
		final double yaw, pitch, score;
		final boolean rocket;
		final Result result;

		Plan(double yaw, double pitch, boolean rocket, double score, Result result) {
			this.yaw = yaw; this.pitch = pitch; this.rocket = rocket; this.score = score; this.result = result;
		}

		/** Nothing in the way, as far as the plan looked, and a touchdown slow both ways. */
		boolean safe() {
			return result.event == Event.NONE || result.event == Event.WATER
				|| result.event == Event.LANDED && result.landVy > -SAFE_DESCENT && result.landHorizontal < SAFE_SIDEWAYS;
		}
	}

	static final double[] YAWS = { 0, -15, 15, -35, 35, -60, 60, -95, 95, 135, -135 };
	static final double[] PITCHES = { -40, -30, -20, -10, -3, 6, 15, 30 };
	/** Low over the ground, keep at least this much air underneath while cruising. */
	static final int CRUISE_HEIGHT = 8;

	/**
	 * The best first move: every look of the fan around the way to the goal, with a rocket and without, flown to the
	 * horizon. A way that hits anything is never taken while a safe one exists; of the safe ways the one that ends nearest
	 * the goal with the most room, at a height above the ground while cruising and coming down slowly when landing.
	 * With no safe way at all: the one that hits latest, pulling up.
	 */
	static Plan best(World w, State s, Goal goal, boolean canRocket, int rocketTicks) {
		double[] g0 = goal.at(0);
		double toGoal = yawTo(s.x, s.z, g0[0], g0[2]);
		Plan best = null, latest = null;
		for (int r = 0; r < (canRocket && s.rocket == 0 ? 2 : 1); r++) {
			boolean rocket = r == 1;
			for (double dy : YAWS) for (double pitch : PITCHES) {
				double yaw = wrap(toGoal + dy);
				Result res = fly(w, s, yaw, pitch, rocket, rocketTicks, goal);
				double score = score(w, s, res, goal, rocket);
				Plan p = new Plan(yaw, pitch, rocket, score, res);
				if (p.safe()) { if (best == null || score > best.score) best = p; }
				else if (latest == null || res.tick > latest.result.tick || res.tick == latest.result.tick && pitch < latest.pitch) latest = p;
			}
		}
		return best != null ? best : latest;
	}

	/**
	 * Landing: what each block across between the end of a way and the spot costs. Four blocks off are worth more than the
	 * whole difference between a soft touchdown and a hard one, so a landing on a crown or a ledge beside the spot loses to
	 * flying on over the spot. On 1 Dec 2026, with the height left counted as much as the distance across, landings from
	 * high up came straight down where the flare had bled the speed: 9 to 35 blocks short, on crowns and slopes 6 to 28
	 * blocks above the spot.
	 */
	static final double LAND_AIM = 4;
	/** Landing, a way that ends in the air: its place counts where the speed it has left would carry it in this many ticks. */
	static final int LAND_LEAD = 6;
	/** Landing, a way that ends in the air: the cost of each block it is still above the spot (it only takes time). */
	static final double LAND_HEIGHT = 0.1;
	/**
	 * Landing, a way that ends in the air: half a landing's worth, for it comes down after the horizon where it ends up.
	 * Without it any landing within the horizon beat a stall down over the spot from higher up, such as one on a ledge
	 * five blocks short of a spot at the foot of a cliff.
	 */
	static final double LAND_LATER = 20;

	private static double score(World w, State start, Result r, Goal goal, boolean rocket) {
		State e = r.end;
		int t = r.tick < 0 ? HORIZON : r.tick;
		double[] g = goal.at(t);
		if (goal.landing && goal.quick) {
			// the quick way (obtain.119's): the nearest end to the spot, height half counted, and down soon and slowly. It lands
			// along the glide near the spot instead of hovering over it, about half the time (4.7 s against 8 s on 1 Dec 2026),
			// and at night that time is what gathers the monsters under the spot
			double dist = Math.sqrt(sq(e.x - g[0]) + sq(e.y - g[1]) * 0.5 + sq(e.z - g[2]));
			double score = -dist + r.room * 4 - (rocket ? 3 : 0);
			if (r.event == Event.WATER) score += 40;
			else if (r.event == Event.LANDED) score += 40 - r.landHorizontal * 20 + r.landVy * 20;
			else score -= Math.max(0, e.y - g[1]) * 0.3;
			return score;
		}
		if (goal.landing) {
			// over the spot first, then down: the height left is lost in a stall over it at no cost but time, the
			// distance across is what makes the landing miss
			boolean down = r.event == Event.LANDED || r.event == Event.WATER;
			double lead = down ? 0 : LAND_LEAD;
			double across = Math.hypot(e.x + e.vx * lead - g[0], e.z + e.vz * lead - g[2]);
			double score = -across * LAND_AIM + r.room * 4 - (rocket ? 3 : 0);
			if (r.event == Event.WATER) score += 40;   // down in water: slow or fast, it costs nothing
			else if (r.event == Event.LANDED) score += 40 - r.landHorizontal * 20 + r.landVy * 20;
			else score += LAND_LATER - Math.max(0, e.y - g[1]) * LAND_HEIGHT;
			return score;
		}
		double dist = Math.sqrt(sq(e.x - g[0]) + sq(e.y - g[1]) * 0.5 + sq(e.z - g[2]));
		double score = -dist + r.room * 4;
		if (rocket) score -= 3;   // rockets run out: one only where it makes a difference
		if (r.event == Event.LANDED || r.event == Event.WATER) score -= 60;   // not the aim: safe, but down and alone
		// under the height that clears the ground ahead: worth a rocket's climb of a few blocks
		if (e.y < goal.floor) score -= (goal.floor - e.y) * BELOW_FLOOR;
		int h = heightAbove(w, e.x, e.y, e.z);
		if (h < CRUISE_HEIGHT) score -= (CRUISE_HEIGHT - h) * 3;
		if (e.horizontal() < 0.35) score -= (0.35 - e.horizontal()) * 30;   // too slow: a stall
		return score;
	}

	// ---------- the take-off and the cruise height ----------

	/** The looks up a take-off tries, flattest first: toward the goal while that way is clear, else steeper, up to straight up. */
	static final double[] CLIMBS = { -50, -65, -80, -90 };

	/**
	 * The look for a take-off from a stand at (x, y, z) toward {@code yaw}: the flattest of {@link #CLIMBS} whose rocket
	 * climb from the top of the jump clears every block while the rocket pulls; NaN when none does (a canopy, an overhang,
	 * a cave's roof: the buddy walks out to open ground first). On 29 Nov 2026 a take-off at -50 toward the goal flew into a
	 * spruce four blocks ahead (6.6 hp lost).
	 */
	static double takeoffPitch(World w, double x, double y, double z, double yaw, int rocketTicks) {
		for (double pitch : CLIMBS) {
			State s = new State(x, y + 1.2, z, 0, 0, 0, yaw, pitch, rocketTicks);
			boolean clear = !blocked(w, s.x, s.y, s.z);
			for (int t = 0; clear && t < climbTicks(rocketTicks); t++) if (step(w, s, yaw, pitch) == Event.HIT) clear = false;
			if (clear) return pitch;
		}
		return Double.NaN;
	}

	/** How long after the glide's start the climb takeoffPitch worked out is held: as long as it looked ahead. */
	static int climbTicks(int rocketTicks) { return rocketTicks + 5; }

	/**
	 * The plan while the take-off's rocket pulls, {@code ticksUp} after the glide began: with no safe way in the fan, the climb
	 * the take-off was chosen for, as long as it hits nothing, or hits later than the plan does. The fan's steepest look is
	 * {@link #PITCHES}'s -40, so a climb of -65 to -90 past a rock ahead was dropped on its first tick for a look at -40 into
	 * that rock: of 851 take-offs in six days 4% hit a wall after a climb of -50, 22% after -65, 37% after -80, 55% after -90.
	 * A climb steeper than the first of {@link #CLIMBS} was chosen because something stands ahead: that one is held over a safe
	 * plan too, as long as it hits nothing. The fan's safe way past the rock turned the look flat within a few ticks and passed
	 * it by a quarter block, while the rocket's pull began a tick off the reckoning (0.8 blocks): 6 of 14 still hit.
	 * With the first rocket still in the backpack its shot is lost to the move into the hotbar. A steep climb then asks for one
	 * itself: reckoned without a pull it lands within 6 ticks, so it was let go (5 of 15 such take-offs fell back, 1 hit). Only
	 * while a rocket shot at the take-off would still pull, so no second one follows the first.
	 */
	static Plan holdClimb(World w, State s, Plan plan, double yaw, double climbPitch, int ticksUp, int rocketTicks) {
		boolean steep = climbPitch < CLIMBS[0];
		int left = climbTicks(rocketTicks) - ticksUp;
		if (left <= 0 || plan.safe() && !steep) return plan;
		boolean rocket = plan.rocket || steep && s.rocket == 0 && ticksUp < rocketTicks;
		Result own = climbOn(w, s, rocket, yaw, climbPitch, left, rocketTicks);
		if (own.event == Event.NONE) return new Plan(yaw, climbPitch, rocket, plan.score, own);
		// a little lower or nearer than reckoned, the climb picked may no longer clear the rock: a steeper one that does
		if (steep) for (double pitch : CLIMBS) {
			if (pitch >= climbPitch) continue;
			Result r = climbOn(w, s, rocket, yaw, pitch, left, rocketTicks);
			if (r.event == Event.NONE) return new Plan(yaw, pitch, rocket, plan.score, r);
		}
		return plan.safe() || own.tick <= plan.result.tick ? plan : new Plan(yaw, climbPitch, rocket, plan.score, own);
	}

	/** The rest of the take-off's climb, {@code left} ticks along one look: NONE when it meets nothing. */
	private static Result climbOn(World w, State s, boolean rocket, double yaw, double pitch, int left, int rocketTicks) {
		State c = s.copy();
		if (rocket && c.rocket == 0) c.rocket = rocketTicks;
		Result r = new Result();
		for (int t = 0; t < left; t++) {
			Event e = step(w, c, yaw, pitch);
			if (e == Event.NONE) continue;
			r.event = e; r.tick = t;
			if (e == Event.LANDED) { r.landVy = c.vy; r.landHorizontal = c.horizontal(); }
			break;
		}
		r.end = c;
		return r;
	}


	/** A take-off that hit a wall holds the next one: near the wall, and anywhere until the hp can take another hit (up to 7.2). */
	static final double WALL_NEAR = 24;
	static final long WALL_TICKS = 6000;
	static final float WALL_HP = 14;

	/**
	 * No take-off {@code dist} blocks across from the wall the last one hit {@code ticks} ago: the walk goes on past it first.
	 * The stop at the wall ends as a safe landing, so the flight home began again from the same ledge into the same rock,
	 * five times in a minute, the last one deadly.
	 */
	static boolean wallHolds(double dist, long ticks, float hp) {
		return ticks >= 0 && ticks < WALL_TICKS && (dist < WALL_NEAR || hp < WALL_HP);
	}

	/** The first air above the ground at a column, leaves and water counted as ground (the game's MOTION_BLOCKING heightmap); Integer.MIN_VALUE where unknown. */
	@FunctionalInterface
	interface Heights {
		int top(int x, int z);
	}

	/** How far ahead a flight to a point looks at the ground for its cruise height, and how far to either side of the way. */
	static final int AHEAD = 128, BESIDE = 4;
	/** While cruising to a point, at least this far above the highest ground ahead. */
	static final int CLEAR_AHEAD = 12;
	/**
	 * Near the point the clearance shrinks, to CLEAR_NEAR above the ground at the point itself: from FADE blocks before it
	 * the ground there is all within the plan's own sight, which never lets a way touch a block, and twelve above the
	 * point's own ground kept every landing high.
	 */
	static final int CLEAR_NEAR = 4, FADE = 64;
	/**
	 * A flight to a point comes down to land within ARRIVE blocks across of it (Glide), and aims to be ARRIVE_HEIGHT above
	 * the point there, on a glide path of GLIDE_RATIO across to one down before it: the glide's own ratio is about ten.
	 */
	static final int ARRIVE = 24, ARRIVE_HEIGHT = 6;
	static final double GLIDE_RATIO = 8;
	/**
	 * A plan's cost of each block it ends below that height: two blocks are worth a rocket (3). At 0.6 a block the planner
	 * still threaded a gap between crowns below their tops, which only its exact model of the flight makes safe.
	 */
	static final double BELOW_FLOOR = 1.5;

	/**
	 * The least height to cruise at from (x, z) toward (tx, tz): CLEAR_AHEAD above the highest ground on the way within
	 * AHEAD blocks (and BESIDE to either side), so that a cliff, a hill or a forest ahead is climbed over in time instead of
	 * being met at the destination's height. On 29 Nov 2026 a flight low over the sea flew into a cave mouth in a cliff and
	 * came down inside, and another grazed the crowns of a spruce forest three times and died of it.
	 * Ground beyond the point does not count, and within FADE blocks of the point the clearance shrinks to CLEAR_NEAR above
	 * the point's own ground, so the cruise comes down toward the landing instead of arriving twelve or more above it.
	 * Integer.MIN_VALUE when no ground ahead is known.
	 */
	static int cruiseFloor(Heights h, double x, double z, double tx, double tz) {
		double dx = tx - x, dz = tz - z, len = Math.hypot(dx, dz);
		if (len < 1) return Integer.MIN_VALUE;
		double ux = dx / len, uz = dz / len, reach = Math.min(AHEAD, len);
		double floor = Double.NEGATIVE_INFINITY;
		for (double d = 0; d <= reach; d += 2) {
			double clear = CLEAR_NEAR + (CLEAR_AHEAD - CLEAR_NEAR) * Math.min(1, (len - d) / FADE);
			for (int side = -BESIDE; side <= BESIDE; side += BESIDE) {
				int top = h.top((int) Math.floor(x + ux * d - uz * side), (int) Math.floor(z + uz * d + ux * side));
				if (top != Integer.MIN_VALUE) floor = Math.max(floor, top + clear);
			}
		}
		return floor == Double.NEGATIVE_INFINITY ? Integer.MIN_VALUE : (int) Math.ceil(floor);
	}

	/**
	 * The height to cruise at on a flight to a point, at height y and {@code across} blocks across from it: as low as the
	 * floor ahead allows and at least ARRIVE_HEIGHT above the point, coming down from higher up at most four blocks under
	 * the present height (a goal far below the flyer makes the plan dive), but never above the glide path into the point,
	 * so the way down starts at a distance that fits the height. On 1 Dec 2026 flights arrived 20 to 70 blocks above their
	 * point, as the goal followed the height down four blocks at a time, and came down from there short of it.
	 */
	static double cruiseHeight(double y, double across, double pointY, double floor) {
		double path = pointY + ARRIVE_HEIGHT + Math.max(0, across - ARRIVE) / GLIDE_RATIO;
		return Math.max(floor, Math.min(Math.max(pointY + ARRIVE_HEIGHT, y - 4), path));
	}

	// ---------- the take-off's jump ----------

	/** What the take-off does this tick: wait to stand, wait for the look, jump from the ground, or glide from the air. */
	enum Takeoff { LAND_FIRST, LOOK_FIRST, JUMP, GLIDE }

	/** Below this many blocks above the ground the buddy is hopping or stepping down, not falling: down first. */
	static final int HOP = 3;
	/** The look may be this many degrees short of the climb when the jump comes. */
	static final double LOOK_SLACK = 10;

	/**
	 * The take-off's first step, from the buddy's state: standing, the jump once the look is within LOOK_SLACK of the climb;
	 * in the air low (a hop, a step), down first; in the air high (off a ledge), the glide from there with the look up.
	 * On 1 Dec 2026 two take-offs began on a hop (a jump key held since the swim up for air after the last landing) and
	 * pressed for the glide at once, on the way down of the hop with the look not yet up: the glide began a hand above the
	 * platform and ended within a quarter of a second, once with the buddy carried over the edge into the sea.
	 */
	static Takeoff takeoffStep(boolean onGround, int heightAbove, double pitch, double climb) {
		if (!onGround && heightAbove < HOP) return Takeoff.LAND_FIRST;
		if (pitch > climb + LOOK_SLACK) return Takeoff.LOOK_FIRST;
		return onGround ? Takeoff.JUMP : Takeoff.GLIDE;
	}

	private static double sq(double v) { return v * v; }
}
