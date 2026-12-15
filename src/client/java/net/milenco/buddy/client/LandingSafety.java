package net.milenco.buddy.client;

import java.util.List;

/**
 * The rules that keep a landing out of the monsters' reach ({@link Glide}): where to come down, how, whether to walk the
 * last blocks, and when to get away again. Pure: places, distances and flags, so that {@code LandingSafetyTest} holds them.
 * On 1 Dec 2026 three of 24 test flights died to a creeper right after the landing out, all three at night (3 of 8 night
 * flights, none of 16 by day): the landing hovered over its spot for some eight seconds while zombies (which target within
 * 35 with a line) and creepers (within 16) gathered under it, then came down onto them or walked into them, and the buddy
 * stood idle through the hits with 46 to 59 rockets in the bag. The game's own numbers (26.3, Creeper and SwellGoal): a
 * fuse starts within 3 blocks with a line of sight, blows at 30 ticks, and counts down once the target is past 7 or out of
 * sight.
 */
final class LandingSafety {
	private LandingSafety() {}

	/** A monster the client sees: where, and whether it is a creeper. */
	record Mob(double x, double y, double z, boolean creeper) {
		double dist(double px, double py, double pz) { return Math.sqrt(sq(x - px) + sq(y - py) + sq(z - pz)); }
	}

	/** A landing spot with a monster this near, or a creeper this near, is left out. */
	static final double HOSTILE_CLEAR = 8, CREEPER_CLEAR = 12;
	/** With no clear spot near, the landing takes the spot farthest from the monsters within this reach. */
	static final int FAR_REACH = 32;
	/** A monster this near the spot (or the buddy) makes the landing quick and leaves out the walk of the last blocks. */
	static final double NEAR = 16;
	/** A new spot is taken only while still this far above the old one: low and slow a break-off lands anywhere. */
	static final double REPICK_ABOVE = 10;

	/** No monster within HOSTILE_CLEAR of (x, y, z), and no creeper within CREEPER_CLEAR. */
	static boolean clear(List<Mob> mobs, double x, double y, double z) {
		for (Mob m : mobs) if (m.dist(x, y, z) < (m.creeper ? CREEPER_CLEAR : HOSTILE_CLEAR)) return false;
		return true;
	}

	/** How far the nearest monster is from (x, y, z), infinity with none. */
	static double nearest(List<Mob> mobs, double x, double y, double z) {
		double d = Double.POSITIVE_INFINITY;
		for (Mob m : mobs) d = Math.min(d, m.dist(x, y, z));
		return d;
	}

	/**
	 * A spot's worth when no spot near is clear: the farther from the nearest monster the better (no more than FAR_REACH
	 * counts), and of two alike the one nearer to where the landing aims ({@code fromAim} blocks across).
	 */
	static double fallback(double nearestMob, double fromAim) {
		return Math.min(nearestMob, FAR_REACH) - fromAim * 0.1;
	}

	/**
	 * The quick landing (down along the glide, no hover over the spot) at night or with a monster within NEAR of the spot as
	 * the landing begins; by day with none near, the landing over the spot that comes down onto it.
	 */
	static boolean quick(boolean dark, double nearestToSpot) {
		return dark || nearestToSpot <= NEAR;
	}

	/** Whether the landing may take a new spot now: once a landing, and only while REPICK_ABOVE or more above the old one. */
	static boolean mayRepick(boolean repicked, double above) {
		return !repicked && above > REPICK_ABOVE;
	}

	/** The walk of the last blocks after a landing short of its point: by day, with no monster within NEAR of the buddy or the point. */
	static boolean walkIn(boolean dark, double nearestToBuddy, double nearestToPoint) {
		return !dark && nearestToBuddy > NEAR && nearestToPoint > NEAR;
	}

	// ---------- the escape after a landing ----------

	/** A creeper this near with a line of sight, within ESCAPE_UP up or down, starts the escape; any swelling one within SWELL_NEAR. */
	static final double CREEPER_NEAR = 6, ESCAPE_UP = 3, SWELL_NEAR = 7;
	/** A hit counts only with a monster this near (fall damage of the landing is no reason to go). */
	static final double HIT_NEAR = 16;

	/** What the guard after a landing sees of one monster: how far, how far up (positive) or down, and its state. */
	record Seen(double dist, double dy, boolean creeper, boolean swelling, boolean sees) {}

	/** Why the buddy gets away after a landing. */
	enum Trigger { NONE, HIT, CREEPER, SWELL }

	/**
	 * The escape's reason: a hit with a monster near, a creeper within CREEPER_NEAR with a line of sight and within
	 * ESCAPE_UP up or down (where its fuse starts at 3), or any swelling creeper within SWELL_NEAR (where its fuse stops
	 * counting down); NONE otherwise.
	 */
	static Trigger trigger(boolean hurt, List<Seen> seen) {
		Trigger t = Trigger.NONE;
		for (Seen s : seen) {
			if (s.creeper && s.swelling && s.dist <= SWELL_NEAR) return Trigger.SWELL;
			if (s.creeper && s.sees && s.dist <= CREEPER_NEAR && Math.abs(s.dy) <= ESCAPE_UP) t = Trigger.CREEPER;
			else if (hurt && s.dist <= HIT_NEAR && t == Trigger.NONE) t = Trigger.HIT;
		}
		return t;
	}

	/** How the escape goes: up and away when the take-off has a clear climb ({@code climb} not NaN) and it can fly, else on foot. */
	static boolean flies(double climb, boolean canFly) {
		return canFly && !Double.isNaN(climb);
	}

	/**
	 * Where to get away to, {@code reach} blocks across from (x, z): away from the monsters' middle, weighed by how near each
	 * is; with none (or the middle right here) along {@code yaw}, the way the buddy looks. [x, z].
	 */
	static double[] away(List<Mob> mobs, double x, double z, double yaw, double reach) {
		double ax = 0, az = 0;
		for (Mob m : mobs) {
			double dx = x - m.x, dz = z - m.z, d = Math.hypot(dx, dz);
			if (d < 1e-6) continue;
			double w = 1 / Math.max(1, d);
			ax += dx / d * w; az += dz / d * w;
		}
		double len = Math.hypot(ax, az);
		if (len < 1e-6) {
			double[] l = Flight.look(yaw, 0);
			ax = l[0]; az = l[2]; len = Math.hypot(ax, az);
		}
		return new double[] { x + ax / len * reach, z + az / len * reach };
	}

	private static double sq(double v) { return v * v; }
}
