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
 * The cruise keeps to y 160 or more (cruiseFloor), an unloaded column ahead counting as ground UNLOADED_TOP high, and fires
 * no rocket while less than LOADED_MIN ahead is loaded (Glide): a flight faster than the chunks arrive glides until they
 * catch up. The rockets are planned one way throughout (need): the legs at the line's own burn, the way home from the back
 * leg's end at FlyHome.reserve. A sea under the out leg ends it only where the rest of the line no longer fits (restFits).
 * No take-off while the autopilot is stuck (takeoffNo); seated in a boat, the buddy gets off where dry land lies beside it
 * (leavesBoat), and a take-off that came down at once leaves the line for another try (usedUp). A line that got going
 * (gotGoing: GOING out at least) and saw nothing gives the order up, and the buddy goes home to the bed (giveUp).
 */
final class FlyLine {
	private FlyLine() {}

	/** The back leg runs this far to the right of the out leg: a second strip, beside what the out leg loaded. */
	static final double SIDE = 200;
	/** A line shorter than MIN_OUT out is not flown (the walk goes on); none longer than MAX_OUT. */
	static final double MIN_OUT = 600, MAX_OUT = 6000;
	/**
	 * A line the day cuts below this share of what its rockets would fly is not flown either: it waits for a longer day (the
	 * walk goes on meanwhile). The rings take 12 minutes, so most lines began in the afternoon: in the smoke of 10 Dec 2026
	 * three lines took off at 13:45, 14:50 and 15:46, flew 2261, 1278 and 947 out of the rockets' 3700, and each gave the
	 * order up for a block it had no time to look for.
	 */
	static final double FULL_SHARE = 0.75;
	/** The line's length is worked out in steps of this many blocks. */
	static final double STEP = 16;
	/** Rockets a block of flight, as the scout burned them (92 rockets for about 4800 blocks in 165 s). */
	static final double RATE = 19 / 1000.0;
	/**
	 * The rockets the plan keeps over the line's need (length): CLIMB for the climb from the take-off to the cruise at Y,
	 * which the legs' RATE does not count, and MARGIN for a cruise that burns more than RATE. The climb is a fixed allowance:
	 * nothing measures what a climb costs from a given height (the smoke of 10 Dec 2026 climbed on 6 rockets, against the 4
	 * then allowed, with no margin besides). The look in the air turns the out leg only once the rest no longer fits
	 * (rocketCheck), so the climb and the extra burn together may take CLIMB + MARGIN before a planned line ends early.
	 */
	static final int CLIMB = 10, MARGIN = 8;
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
	/** This much ocean under and ahead along the heading ends the out leg, where the rest of the line does not fit (restFits). */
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
	 * The rockets the rest of a line {@code out} long takes from {@code u} along the heading (pure, FlyLineTest): the rest of
	 * the out leg, the side shift and the back leg at the line's own burn (RATE, the cruise at the legs' height), and
	 * FlyHome.reserve for the way home from the back leg's end. The length (length) keeps CLIMB + MARGIN over this, and the
	 * sea's check (restFits) and the look in the air (rocketCheck) count with it as it is, so a planned line is never cut
	 * short by its own rule. Before, the way home was counted at the reserve's rate from the out leg's end: the smoke of the
	 * night of 9 Dec 2026 turned 489 blocks short at a sea and landed with 55 rockets against a reserve of 21.
	 */
	static double need(double u, double out, double sx, double sz, double hx, double hz, double bedX, double bedZ) {
		double nx = -hz, nz = hx, back = backTo(along(bedX, bedZ, sx, sz, hx, hz), out);
		double gx = sx + hx * back + nx * SIDE, gz = sz + hz * back + nz * SIDE;
		return RATE * (Math.max(0, out - u) + SIDE + (out - back)) + FlyHome.reserve(Math.hypot(gx - bedX, gz - bedZ));
	}

	/**
	 * The line's length out from the take-off (sx, sz) along the unit heading (hx, hz): the longest, in STEP blocks, whose
	 * legs and way home (need) the rockets cover with CLIMB and MARGIN still over, and with out, across and back flown by
	 * {@code seconds}. 0 where not even STEP fits. Before MARGIN, a line planned on all its rockets turned at once where the
	 * climb cost more than CLIMB: in the smoke of 10 Dec 2026, 84 blocks out of 4848.
	 */
	/**
	 * Why a line is not flown, or null where it is (pure, FlyLineTest): {@code byClock} the out the day lets (length with
	 * the seconds left), {@code byRockets} the out the rockets alone let. Too few rockets where they do not reach MIN_OUT;
	 * too late in the day where the clock leaves under MIN_OUT or under FULL_SHARE of the rockets' line.
	 */
	/** (steering 235) A line to a place given with the order ends this far beyond it: the place's patch loads on the way. */
	static final double PLACE_PAST = 300;

	/** (steering 235) The out leg with a place d blocks off: no longer than d + PLACE_PAST, in STEPs. Pure, FlyLineTest. */
	static double toPlace(double out, double d) {
		return Math.min(out, Math.ceil((d + PLACE_PAST) / STEP) * STEP);
	}

	static String notFlown(double byClock, double byRockets) {
		if (byRockets < MIN_OUT) return "too few rockets";
		if (byClock < MIN_OUT || byClock < FULL_SHARE * byRockets) return "too late in the day";
		return null;
	}

	static double length(int rockets, double sx, double sz, double hx, double hz, double bedX, double bedZ, double seconds) {
		double uBed = along(bedX, bedZ, sx, sz, hx, hz), best = 0;
		for (double u = STEP; u <= MAX_OUT + 1e-9; u += STEP) {
			if (rockets - CLIMB - MARGIN <= need(0, u, sx, sz, hx, hz, bedX, bedZ)) break;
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
	 * A sea under the out leg: {@code behind} blocks of ocean flown over up to here along the heading (0 over land) and
	 * {@code ahead} more loaded ahead with no land met within the loaded chunks, SEA_RUN in all. It ends the out leg only
	 * where restFits says the rest of the line no longer fits.
	 */
	static boolean sea(double behind, double ahead, boolean landAhead) {
		return !landAhead && behind + ahead >= SEA_RUN;
	}

	/**
	 * The rest of the line fits from {@code u} along the heading of a line {@code out} long (as length, from where the buddy
	 * is): the rockets there are now cover its need, and the rest of the out leg, the side shift and the back leg are flown
	 * by {@code seconds}. While it fits, a sea under the out leg is crossed: a sea can be 1000 blocks across or more, and
	 * with about 140 blocks loaded ahead SEA_RUN of ocean came within seconds, so the two smokes of 9 Dec 2026 turned 1325
	 * and 710 out with rockets to spare. Where it does not fit (more rockets burnt than RATE, or the clock), the sea ends the
	 * out leg as before. A line burnt as length planned it fits all the way out.
	 */
	static boolean restFits(int rockets, double u, double out, double sx, double sz, double hx, double hz, double bedX, double bedZ,
			double seconds) {
		if (rockets <= need(u, out, sx, sz, hx, hz, bedX, bedZ)) return false;
		double flown = Math.max(0, out - u) + SIDE + (out - backTo(along(bedX, bedZ, sx, sz, hx, hz), out));
		return flown / SPEED + OVERHEAD <= seconds;
	}

	/** What the look in the air does about the rockets on the line: fly on, end the out leg here, or come down. */
	enum Rockets { ON, TURN, DOWN }

	/**
	 * The look's rocket check on the line (pure, FlyLineTest). On the out leg ({@code leg} 0), with {@code needOut} rockets
	 * for the rest as planned and {@code needTurn} for the line with its out leg ending here (need of both): the out leg
	 * ends here once the plan no longer fits, and the flight comes down once not even that does. On the side shift and the
	 * back leg, which are the way home, it comes down at the reserve for the way home from the back leg's end ({@code keep}).
	 * One rule with length: the plan keeps CLIMB + MARGIN over need, and this check turns at need itself, so the out leg ends
	 * early only once the climb and any burn over RATE have used up both; no tolerance on top, which would count the margin
	 * twice. Before, the look kept the straight way home's reserve from wherever the buddy was, which the plan's back leg at
	 * RATE does not, so a planned line was cut by it.
	 */
	static Rockets rocketCheck(int rockets, int leg, double needOut, double needTurn, int keep) {
		if (leg == 0) return rockets > needOut ? Rockets.ON : rockets > needTurn ? Rockets.TURN : Rockets.DOWN;
		return rockets <= keep ? Rockets.DOWN : Rockets.ON;
	}

	/**
	 * The line's cruise floor: at least Y, so the cruise climbs to the legs' height and keeps there. The ground's floor
	 * ({@code ground}, Flight.cruiseFloor) looks Flight.AHEAD blocks on, which are always loaded, so UNLOADED_TOP never
	 * counted, and a climb toward a point far off was worth under a point of Flight's score: the two smokes of 9 Dec 2026
	 * cruised the out leg at a median y of 72 and 104. Never above the glide path into the point (as Flight.cruiseHeight),
	 * so a flight to the block seen comes down toward it as any flight to a point.
	 */
	static double cruiseFloor(double ground, double across, double pointY) {
		double path = pointY + Flight.ARRIVE_HEIGHT + Math.max(0, across - Flight.ARRIVE) / Flight.GLIDE_RATIO;
		return Math.max(ground, Math.min(Y, path));
	}

	// ---------- the take-off ----------

	/** The walk went nowhere: less than STILL_RUN blocks from every place the buddy stood within STILL_MS (order clock). */
	static final double STILL_RUN = 3;
	static final long STILL_MS = 5_000;
	/** A take-off refused where the buddy is (not in the open, a monster or a creeper near) is said at most once this often (order clock). */
	static final long WAITS_MS = 10_000;
	/**
	 * A take-off that came down at once: within AT_ONCE_S seconds of the take-off and AT_ONCE_NEAR blocks across of where
	 * it began, the block not seen. Such a take-off uses the line up only as the TRIES-th; the next try takes off AWAY or
	 * more from where it began.
	 */
	static final double AT_ONCE_S = 20, AT_ONCE_NEAR = 64, AWAY = 24;
	static final int TRIES = 3;

	/** Where the buddy stood at time t (order clock, ms). */
	record Seen(long t, double x, double y, double z) {}

	/**
	 * The walk went nowhere: none of the places seen (about one a second) within STILL_MS before {@code now} lies STILL_RUN
	 * or more from (x, y, z); none seen counts as nowhere (the take-off waits until the walk shows). The distance is in three
	 * dimensions: a climb out of a hole or a drop down a slope of STILL_RUN is the walk getting somewhere, though it stays
	 * on one column. Pure, FlyLineTest.
	 */
	static boolean wentNowhere(List<Seen> seen, long now, double x, double y, double z) {
		for (Seen s : seen) {
			long age = now - s.t();
			double dx = s.x() - x, dy = s.y() - y, dz = s.z() - z;
			if (age >= 0 && age <= STILL_MS && Math.sqrt(dx * dx + dy * dy + dz * dz) >= STILL_RUN) return false;
		}
		return true;
	}

	/**
	 * Why the line does not take off here now, null when it may (pure, FlyLineTest): the autopilot shimmies loose (its
	 * SafeRandomShimmyTask), the walk went nowhere (wentNowhere), or the buddy stands within AWAY of a take-off that came
	 * down at once ({@code fromFailed}, infinite for none). On 9 Dec 2026 a take-off began beside a cave mouth while the
	 * autopilot shimmied there: five hits on the wall, 20 to 8.9 hp in 2 s, and the line was used up.
	 */
	static String takeoffNo(boolean shimmying, boolean wentNowhere, double fromFailed) {
		if (shimmying) return "the autopilot shimmies loose";
		if (wentNowhere) return "the walk went nowhere";
		if (fromFailed < AWAY) return "by a take-off that came down at once";
		return null;
	}

	/** Why the line does not take off where the buddy is: seated in a boat. */
	static final String RIDING_BOAT = "riding a boat";

	/**
	 * Why the buddy is not in the open for a take-off, null where it is (pure, FlyLineTest): seated ({@code riding}, in a
	 * boat or on anything else), no open sky above, off the ground, or no path to climb toward the line's first point. The
	 * wait's line in the log says which: in the smoke of the night of 9 Dec 2026 a line waited 110 s as "no open sky" under the open sky, seated in
	 * the boat the autopilot had made to cross water, and lost about 1400 blocks of its out leg to the clock.
	 */
	static String notOpen(boolean riding, boolean boat, boolean sky, boolean ground, boolean climb) {
		if (riding) return boat ? RIDING_BOAT : "riding";
		if (!sky) return "no open sky";
		if (!ground) return "off the ground";
		if (!climb) return "no climb path";
		return null;
	}

	/**
	 * The buddy gets off the boat for the line's take-off (pure, FlyLineTest): the boat is all that holds it ({@code
	 * notOpen} is RIDING_BOAT and {@code rest}, the take-off's reason with the buddy taken as in the open, is null), and dry
	 * ground with open sky lies beside the boat where the game sets a rider down ({@code shore}). Never over open water: there
	 * the line waits until the boat trip ends (the autopilot breaks the boat up at the far shore).
	 */
	static boolean leavesBoat(String notOpen, String rest, boolean shore) {
		return RIDING_BOAT.equals(notOpen) && rest == null && shore;
	}

	/** The line's flight came down at once: within AT_ONCE_S seconds and AT_ONCE_NEAR blocks across of its take-off, the block not seen. */
	static boolean cameDownAtOnce(double seconds, double fromTakeoff, boolean found) {
		return !found && seconds <= AT_ONCE_S && fromTakeoff < AT_ONCE_NEAR;
	}

	/**
	 * The line is used up after this flight, the {@code tries}-th: one that got going, or the TRIES-th of those that may be
	 * flown again ({@code again}: a take-off that came down at once, or a line whose look ended it before it got going,
	 * gotGoing).
	 */
	static boolean usedUp(boolean again, int tries) {
		return !again || tries >= TRIES;
	}

	/**
	 * The last try of a line that never got going is spent (pure, FlyLineTest): the order is given up as after a line that
	 * saw nothing. Before, the walk went on with no direction: 36 game minutes to the stall after three lines (the smoke of
	 * 10 Dec 2026), and the walks after a flight found the block 0 times of 4.
	 */
	static boolean spent(boolean again, int tries) {
		return again && tries >= TRIES;
	}

	// ---------- after the flight: the order given up ----------

	/** The look's reason for a line whose legs were all flown (FlyHome.lineLook). */
	static final String LEGS_FLOWN = "the legs flown";

	/**
	 * Why the out leg ended before its planned end (FlyHome's lineCut): the rockets no longer covering the plan (the look's
	 * turn, or down on the out leg at the way home's), a sea where the rest no longer fits, or dusk. Thunder ends it as
	 * "thunder", which is not one of these.
	 */
	static final String CUT_ROCKETS = "rockets", CUT_SEA = "sea", CUT_DUSK = "dusk";

	/** A line got going only once it flew this far out along its heading (gotGoing). */
	static final double GOING = 800;

	/**
	 * The line got going (pure, FlyLineTest): {@code far} out along the heading is GOING or more and at least half the
	 * planned {@code out}, or the out leg was cut ({@code cut}) by a sea after GOING or more. Only such a line gives the
	 * order up when it saw nothing (giveUp); a shorter one leaves the walk going and the line for another try, as a take-off
	 * that came down at once. In the smoke of 10 Dec 2026 a line whose out leg turned 84 blocks out gave the order up after
	 * 94 blocks of flight. Dusk is no such cut: the day ended the look, not the land (the line waits for another day, as one
	 * the day cuts short before the take-off, notFlown). Nor are the rockets before half the plan: the plan's burn was
	 * wrong, not the land (a line turned by them at 794 of 4528 gave the order up; the next try plans on the rockets left).
	 */
	static boolean gotGoing(double far, double out, String cut) {
		if (far >= Math.max(GOING, out / 2)) return true;
		return CUT_SEA.equals(cut) && far >= GOING;
	}

	/**
	 * After the line's flight, why the order is given up; null where it goes on (pure, FlyLineTest). A line that got going
	 * ({@code going}, gotGoing: never one that came down at once) and ended by its own look with the block not seen
	 * ({@code nothingWhy}, the look's "line nothing found": the way home's rockets, dusk, thunder or the legs flown) gives
	 * the order up, and the buddy goes home to the bed. The rings and the line had their go; on the rig a walk that went on
	 * from where the line came down had no direction (52 minutes to the stall, and the walks after a flight found the block
	 * 0 times of 4). A block seen is landed by as before, and a flight that ended otherwise (Glide's own end) leaves the
	 * walk going on. The reason names the block, the heading, how far out was flown and what it flew over (over), e.g. "no
	 * cherry log found: flew 3307 blocks south-west over mostly cold land and sea, and back". A player reads it: the bands'
	 * column counts go into the events line only.
	 */
	static String giveUp(String nothingWhy, boolean going, boolean found, String block, double hx, double hz, double far,
			String bands, boolean backLeg) {
		if (nothingWhy == null || !going || found) return null;
		String what = block == null || block.isBlank() ? "block" : block.replace("minecraft:", "").replace('_', ' ');
		String seen = over(bands);
		String end = LEGS_FLOWN.equals(nothingWhy) ? (seen.isEmpty() ? " and back" : ", and back")
			: (backLeg ? ", down on the way back: " : ", down on the way out: ") + nothingWhy;
		return String.format(Locale.ROOT, "no %s found: flew %d blocks %s%s%s", what, Math.round(Math.max(0, far)), compass(hx, hz), seen, end);
	}

	/**
	 * The line's bands (Alto.lineBands: "warm 29412, cold 44713, mountain 21747, ocean 16030", columns seen) in words, for
	 * a player: " over mostly" the biggest band, and the next one too where it has at least half as many columns; warm and
	 * cold as land, mountain as mountains, ocean as sea ("over mostly cold land and sea", "over mostly cold and warm land").
	 * No column in any band is temperate land (plains, forests, swamps: the bands cover the rest). "" without bands.
	 */
	static String over(String bands) {
		if (bands == null || bands.isBlank()) return "";
		String[] names = { "warm", "cold", "mountain", "ocean" };
		long[] n = new long[names.length];
		for (String part : bands.split(",")) {
			String[] w = part.trim().split("\\s+");
			if (w.length != 2) continue;
			for (int i = 0; i < names.length; i++) {
				if (!names[i].equals(w[0])) continue;
				try {
					n[i] = Long.parseLong(w[1]);
				} catch (NumberFormatException e) {
					return "";
				}
			}
		}
		int a = -1, b = -1;
		for (int i = 0; i < n.length; i++) {
			if (n[i] <= 0) continue;
			if (a < 0 || n[i] > n[a]) { b = a; a = i; }
			else if (b < 0 || n[i] > n[b]) b = i;
		}
		if (a < 0) return " over temperate land";
		if (b >= 0 && n[b] * 2 < n[a]) b = -1;
		if (b < 0) return " over mostly " + bandWords(names[a]);
		// two of the land's temperatures share the word "land"
		boolean landA = a <= 1, landB = b <= 1;
		if (landA && landB) return " over mostly " + names[a] + " and " + names[b] + " land";
		return " over mostly " + bandWords(names[a]) + " and " + bandWords(names[b]);
	}

	private static String bandWords(String band) {
		return switch (band) {
			case "mountain" -> "mountains";
			case "ocean" -> "sea";
			default -> band + " land";
		};
	}

	/** The heading (hx, hz) as a point of the compass, of eight: east +x, south +z. */
	static String compass(double hx, double hz) {
		String[] names = { "east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east" };
		return names[Math.floorMod(Math.round(Math.toDegrees(Math.atan2(hz, hx)) / 45), 8)];
	}

	/**
	 * Home after an order given up on its line: by air where the rockets there are keep FlyHome.reserve for the bed's
	 * distance, else on foot (the walk home as with the goods).
	 */
	static boolean homeByAir(int rockets, double bedAcross) {
		return rockets >= FlyHome.reserve(bedAcross);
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
	/**
	 * (fly_second_line) The order's give-up after its lines (pure, FlyLineTest): the line's own reason after a first line,
	 * both after a second.
	 */
	static String bothLines(String first, String second) {
		return first == null || first.isEmpty() ? second : "the second line: " + second + "; the first line: " + first;
	}

	static String clock(long dayTime) {
		long t = Math.floorMod(dayTime + 6_000L, 24_000L);
		return String.format(Locale.ROOT, "%02d:%02d", t / 1000, t % 1000 * 60 / 1000);
	}
}
