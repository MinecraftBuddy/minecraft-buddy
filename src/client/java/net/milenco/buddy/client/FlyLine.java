package net.milenco.buddy.client;

import java.util.List;
import java.util.Locale;

/**
 * (the autopilot's fly_line, off; the critic's change of 9 Dec 2026) The pure parts of the flight along an order's line
 * (FlyHome's line, FlyLineTest). An order from a base for a block that grows in some biomes only walks the rings first, as
 * biome_line's (the autopilot's BiomeLine); then, once an order, the buddy flies instead of walking the line: out along the
 * line's heading as far as the rockets and the day allow, SIDE blocks to the right, and back toward the base on that
 * parallel line, so the rockets kept for the way home look over a second strip. The scout's square spiral flew 1000-1150
 * out and never left the base's temperature band (26.3's temperature noise has a wave of about 4096 blocks); the walked
 * line stalled 2483 blocks out after 60 game minutes.
 * <p>
 * The cruise keeps to y 160 or more, an unloaded column ahead counting as ground UNLOADED_TOP high, and fires no rocket
 * while less than LOADED_MIN ahead is loaded (Glide): a flight faster than the chunks arrive glides until they catch up.
 */
final class FlyLine {
	private FlyLine() {}

	/** The back leg runs this far to the right of the out leg: a second strip, beside what the out leg loaded. */
	static final double SIDE = 200;
	/** A line shorter than MIN_OUT out is not flown (the walk goes on); none longer than MAX_OUT. */
	static final double MIN_OUT = 600, MAX_OUT = 6000;
	/** The line's length is worked out in steps of this many blocks. */
	static final double STEP = 16;
	/**
	 * Rockets a block of flight, as the scout burned them (92 rockets for about 4800 blocks in 165 s), and the rockets the
	 * climb to the cruise takes on top.
	 */
	static final double RATE = 19 / 1000.0;
	static final int CLIMB = 4;
	/**
	 * For the clock: blocks a second in the air (the scout made about 29; less here, with the glides while the chunks catch
	 * up) and seconds for the take-off, the turns and the landing.
	 */
	static final double SPEED = 25, OVERHEAD = 30;
	/** The legs' points this high at least: far from a point the cruise keeps above it (Flight.cruiseHeight). */
	static final double Y = 160;
	/** An unloaded column ahead counts as ground this high: the cruise keeps Flight.CLEAR_AHEAD over it, at 160. */
	static final int UNLOADED_TOP = 148;
	/** No rocket while less than LOADED_MIN blocks ahead are loaded, with HOLD_ABOVE blocks of air below or more. */
	static final double LOADED_MIN = 64, HOLD_ABOVE = 24;
	/** How far ahead the loaded ground is measured, in steps of LOADED_STEP blocks. */
	static final int AHEAD_MAX = 256, LOADED_STEP = 8;
	/** This much ocean under and ahead along the heading ends the out leg. */
	static final double SEA_RUN = 300;
	/** The sea ahead is looked at this far, every SEA_STEP blocks. */
	static final int SEA_AHEAD = 512, SEA_STEP = 16;
	/** After the line's flight the autopilot waits at most this many ticks for the buddy to stand (FlyHome's ground). */
	static final int GROUND_MAX = 100;

	/** Seconds of game time from dayTime to FlyHome.DAY_LAND (17:30), 0 past it. */
	static double secondsLeft(long dayTime) {
		long t = FlyHome.DAY_LAND - Math.floorMod(dayTime, 24_000L);
		return t <= 0 ? 0 : t / 20.0;
	}

	/** Along the heading (hx, hz) from the take-off (sx, sz): how far (x, z) lies ahead of it. */
	static double along(double x, double z, double sx, double sz, double hx, double hz) {
		return (x - sx) * hx + (z - sz) * hz;
	}

	/**
	 * Where the back leg ends along the heading, for a line {@code out} long: abreast of the bed (uBed along it), or abreast
	 * of the take-off where the bed lies behind it (the rings walked that ground already); never beyond the out leg's end.
	 */
	static double backTo(double uBed, double out) {
		return Math.max(0, Math.min(uBed, out));
	}

	/**
	 * The line's length out from the take-off (sx, sz) along the unit heading (hx, hz): the longest, in STEP blocks, with
	 * the way home's rockets (FlyHome.reserve) kept at every point of the out leg and after the side shift, as the look in
	 * the air checks them all the way (the back leg flies toward the bed, so what holds at its start holds on it), and with
	 * out, across and back flown by {@code seconds}. 0 where not even STEP fits.
	 */
	static double length(int rockets, double sx, double sz, double hx, double hz, double bedX, double bedZ, double seconds) {
		double nx = -hz, nz = hx, uBed = along(bedX, bedZ, sx, sz, hx, hz), best = 0;
		for (double u = STEP; u <= MAX_OUT + 1e-9; u += STEP) {
			double ex = sx + hx * u, ez = sz + hz * u, fx = ex + nx * SIDE, fz = ez + nz * SIDE;
			if (rockets - CLIMB - RATE * u <= FlyHome.reserve(Math.hypot(ex - bedX, ez - bedZ))) break;
			if (rockets - CLIMB - RATE * (u + SIDE) <= FlyHome.reserve(Math.hypot(fx - bedX, fz - bedZ))) break;
			double flown = u + SIDE + (u - backTo(uBed, u));
			if (flown / SPEED + OVERHEAD > seconds) break;
			best = u;
		}
		return best;
	}

	/**
	 * The line's three points (x, z) from the take-off (sx, sz): the out leg's end {@code out} along the unit heading
	 * (hx, hz); SIDE to its right (east to south, the game's z growing south); and the back leg's end on that parallel line
	 * at backTo. Pure, FlyLineTest.
	 */
	static List<double[]> legs(double sx, double sz, double hx, double hz, double bedX, double bedZ, double out) {
		double nx = -hz, nz = hx, back = backTo(along(bedX, bedZ, sx, sz, hx, hz), out);
		return List.of(
			new double[] { sx + hx * out, sz + hz * out },
			new double[] { sx + hx * out + nx * SIDE, sz + hz * out + nz * SIDE },
			new double[] { sx + hx * back + nx * SIDE, sz + hz * back + nz * SIDE });
	}

	/**
	 * The sea ends the out leg: {@code behind} blocks of ocean flown over up to here along the heading (0 over land) and
	 * {@code ahead} more loaded ahead with no land met within the loaded chunks, SEA_RUN in all.
	 */
	static boolean sea(double behind, double ahead, boolean landAhead) {
		return !landAhead && behind + ahead >= SEA_RUN;
	}

	/**
	 * No rocket now: less than LOADED_MIN ahead is loaded, with HOLD_ABOVE blocks of air below or more (lower, the rocket as
	 * ever). NaN (not measured yet) holds none.
	 */
	static boolean holdRocket(double loadedAhead, double heightAbove) {
		return loadedAhead < LOADED_MIN && heightAbove >= HOLD_ABOVE;
	}

	/** The buddy stands or swims: the autopilot may have the keys again, and mines nothing in the air (5x slower there). */
	static boolean grounded(boolean onGround, boolean inLiquid) {
		return onGround || inLiquid;
	}

	/** A column is loaded (the client has its chunk). */
	@FunctionalInterface
	interface Loaded {
		boolean at(int x, int z);
	}

	/**
	 * How far ahead from (x, z) toward (tx, tz), and on past it, the columns are loaded, in LOADED_STEP blocks up to
	 * AHEAD_MAX: the last loaded step before the first unloaded one.
	 */
	static int loadedAhead(Loaded l, double x, double z, double tx, double tz) {
		double dx = tx - x, dz = tz - z, len = Math.hypot(dx, dz);
		if (len < 1) return AHEAD_MAX;
		double ux = dx / len, uz = dz / len;
		int d = 0;
		for (int s = LOADED_STEP; s <= AHEAD_MAX; s += LOADED_STEP) {
			if (!l.at((int) Math.floor(x + ux * s), (int) Math.floor(z + uz * s))) return d;
			d = s;
		}
		return AHEAD_MAX;
	}

	/** The game's time of day as on a clock (0 is 06:00), for the log. */
	static String clock(long dayTime) {
		long t = Math.floorMod(dayTime + 6_000L, 24_000L);
		return String.format(Locale.ROOT, "%02d:%02d", t / 1000, t % 1000 * 60 / 1000);
	}
}
