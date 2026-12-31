package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import net.milenco.buddy.version.Game;

/**
 * (the autopilot's fly_home, off; steering 215) The way home of an order from a stocked base by elytra. The stocking pass
 * of an order whose way stays in the overworld takes the base's elytra and a stack of rockets (Alto.pack); the elytra
 * stays in the bag meanwhile and the chestplate stays on (elytraCounts, Stash.armour). With the goods in the bag on the
 * walk home in the overworld, the bed at least fly_home_min blocks across, the buddy standing in the open with room to
 * climb, dry, and no monster or creeper within a landing spot's clearances (LandingSafety), the buddy stands still, opens
 * the inventory (E), swaps the chestplate for the elytra, closes it, and flies to the bed (Glide.flyHome); after the
 * landing the chestplate goes back on the same way, and the walk home takes up again for the last blocks. The autopilot
 * is held from the stand still to the swap back (holds, Jobs.autopilot), for its chains would fight the flight.
 * <p>
 * <p>
 * (fly_scout, off) The same swap and flight serve a scout: out from a wander of the autopilot for a block that grows in some
 * biomes only, to where the block shows, and down by it (scoutBegins, scoutLook).
 * <p>
 * (fly_line, off) Or, in place of the scout's spiral, the order's line once its rings have had their time (FlyLine): out
 * along the autopilot's heading, to the side, and back toward the base on a parallel line (lineBegins, lineLook); seated in
 * a boat beside dry land, off the boat first (ashore); after the landing the autopilot gets the keys back only once the
 * buddy stands (ground). A line that got going (FlyLine.gotGoing) and saw nothing gives the order up (FlyLine.giveUp,
 * lineGaveUp): Obtain says why and takes the buddy home to the bed, by air where the rockets keep the way home's reserve
 * (begins with givenUp), else on foot; a shorter one leaves the walk going and the line for another try.
 * <p>
 * (fly_second_line, off) Where the autopilot's switch is on, the first such line gives nothing up yet (secondDue): Obtain
 * takes the buddy home, restocks the rockets from the base's chests and waits by the bed until the next take-off window
 * (secondBegins), and the order's second line flies from there on the heading BiomeLine.Line.second gives (90 degrees
 * toward the side the first line's strip held more of the target's land). Only that line's give-up gives the order up,
 * with both lines' reasons.
 * <p>
 * Never with the inventory open while hurt or with a monster near: the swap stops, the inventory shuts, and a swap back
 * that cannot be made standing still is left to Stash.wearBest. A flight that cannot start or does not land is not tried
 * again for a minute; a spot not open enough is looked at again after ten seconds, the walk going on meanwhile.
 */
final class FlyHome {
	private FlyHome() {}

	/** Blocks across from the bed under which the buddy walks home (fly_home_min's fallback); the rockets the pass takes. */
	static final double MIN_DIST = 300;
	static final int ROCKETS = 64;
	/** A spot not open enough is looked at again after LOOK_MS; a flight home that failed is not tried for RETRY_MS (game ms). */
	static final long LOOK_MS = 10_000, RETRY_MS = 60_000;
	/** Ticks standing still before the inventory opens; ticks the stand still may take before it is given up. */
	private static final int STILL_TICKS = 5, STILL_MAX = 60;
	/** How far around the buddy monsters are looked for. */
	private static final int MOB_REACH = 24;
	/** The chest's slot in the inventory's menu (5 head, 6 chest, 7 legs, 8 feet). */
	private static final int CHEST_SLOT = 6;

	/**
	 * GROUND: (fly_line) after the line's flight, waiting to stand before the autopilot gets the keys back. ASHORE: (fly_line)
	 * off the boat onto the dry land beside it before the stand still for the swap (FlyLine.leavesBoat).
	 */
	private enum Phase { IDLE, ASHORE, STILL_ON, SWAP_ON, FLY, STILL_BACK, SWAP_BACK, GROUND }

	/** What the flight is for: home to the bed with the goods, or (fly_scout) out to look for a biome-bound block. */
	private enum Mission { HOME, SCOUT }

	// ---------- (fly_scout, off; steering 215's long legs, the critic's change of 2 Dec 2026) ----------
	// The autopilot's mine task wanders for a block that grows in some biomes only (the autopilot's BiomeWant) and none shows
	// in the loaded chunks: with the packed elytra the buddy swaps as for the flight home and flies square legs out from
	// where the walk went, looking over the newly loaded chunks every second for a column that shows the block in its biome;
	// seen, the flight goes there and lands by it, the chestplate goes back on, and the autopilot's search takes it from
	// there (the goods then fly home by fly_home). One scout an order, by day, with no thunder; rockets kept for the way home.

	/** Rockets the pass takes for an order that may scout (the generated base holds 192). */
	static final int SCOUT_ROCKETS = 128;
	/**
	 * (fly_line) Rockets the pass takes for an order that may fly its line: the generated base's whole stock, for the line's
	 * length is what the rockets cover (FlyLine.length: 128 give about 2020 blocks out from 500 off the bed, 192 about 3710; the
	 * temperature wave is about 4096 blocks, so a band of another climate can lie 2000 and more away).
	 */
	static final int LINE_ROCKETS = 192;
	/**
	 * (line_far) Rockets the pass takes, as far as the base holds them, for a block that grows in a few far biomes alone: the
	 * line then goes out up to FlyLine.MAX_OUT instead of about 3710, on the same heading. Of 535 lines in two weeks 273 saw
	 * nothing, and past 2400 out they still found theirs; on 55 made worlds 24% of the lines pass the block by 3712 out, 37%
	 * by 6000. The way home from there: 23 of 24 flights from 3500 to 4160 off came home on 99 to 137 rockets (the other never
	 * took off), and about 190 are left at 6000.
	 */
	static final int FAR_ROCKETS = 320;
	private static final String[] FAR_ITEMS = { "red_sand", "cactus", "acacia", "cherry", "jungle", "cocoa", "cookie", "mangrove",
		"dark_oak", "pale_oak", "poplar", "green_", "lime_", "cyan_" };
	/** Rockets over the reserve a scout needs to begin. */
	static final int SCOUT_MIN_ROCKETS = 16;
	/** The first two legs' length; each next pair one more of it (a square spiral), SCOUT_MAX in all. */
	static final double SCOUT_SIDE = 500, SCOUT_MAX = 6000;
	/** A leg's point this near across: on to the next leg. The legs' points' height (the cruise keeps above the ground ahead). */
	static final double SCOUT_TURN = 120, SCOUT_Y = 110;
	/** The day's time (ticks, 0 the morning) up to which a scout takes off (16:00), and from which a scout in the air lands (17:30). */
	static final long DAY_LAST = 10_000, DAY_LAND = 11_500;
	/**
	 * The items whose order may scout, by name (the rockets the pass takes): the biome-bound blocks, the dyes from cactus and
	 * the cookie, whose cocoa grows in the jungle alone (an order of 4 cookies walked its half hour with 64 rockets, one short
	 * of the line for the cocoa, 19 Dec 2026). What the autopilot's BiomeWant gets belongs here too: the wild plants and the snow
	 * stood in that table alone, and their orders turned back from every line with "too few rockets" (25 Dec 2026).
	 */
	private static final String[] SCOUT_ITEMS = { "red_sand", "cactus", "acacia", "cherry", "jungle", "cocoa", "cookie", "bamboo",
		"melon", "mangrove", "dark_oak", "pale_oak", "poplar", "spruce", "birch", "apple", "oak_leaves", "oak_sapling", "lily_pad", "green_", "lime_", "cyan_", "cod",
		"dry_grass", "snow", "sweet_berries", "wildflowers", "pink_petals", "red_shrub" };

	private static Mission mission = Mission.HOME;
	private static adris.altoclef.util.helpers.BiomeWant.Where scoutWhere;
	private static List<Vec3> legs = List.of();
	private static int leg;
	private static BlockPos found;
	/** The scout's landing is asked (Glide.stop): the look does nothing more, a second stop would end the landing mid-air. */
	private static boolean scoutStopping;
	private static boolean scouted;
	private static String scoutFor = "";
	private static long nextScoutLook = Long.MIN_VALUE;

	// ---------- (fly_line, off; the critic's change of 9 Dec 2026) ----------
	// The scout flies the order's line (FlyLine) instead of the spiral: the legs are the out leg's end, the side shift's end
	// and the back leg's end; the look checks the sea on the out leg and logs the loaded distance ahead.

	/** The scout under way flies the order's line. */
	private static boolean line;
	/** Once a second on the line, the loaded chunks within this many of the buddy go into the line's bands (Alto.lineSample). */
	private static final int LINE_SAMPLE_R = 6;
	/**
	 * Getting off a boat (ASHORE): the looks tried every ASHORE_STEP degrees within ASHORE_TURN of the boat's heading (the
	 * game keeps a rider's look within 105 of it), and at most ASHORE_MAX ticks to be off and standing.
	 */
	private static final float ASHORE_STEP = 22.5f, ASHORE_TURN = 90f;
	private static final int ASHORE_MAX = 40;
	/** The line's take-off and unit heading, and the bed's middle. */
	private static double lineSx, lineSz, lineHx, lineHz, lineBedX, lineBedZ;
	/** Along the heading, where the ocean under the out leg began (NaN over land). */
	private static double oceanSince = Double.NaN;
	/** The out leg's planned length (FlyLine.length), and whether the sea under it now is crossed (said once a sea). */
	private static double lineOut;
	/** (line_far) The out leg LINE_ROCKETS or fewer would give: half of it flown is a line that got going (FlyLine.gotGoing). */
	private static double linePlain;
	private static boolean seaCrossing;
	/** Where the buddy stood, about once a second while the line may take off (FlyLine.wentNowhere). */
	private static final List<FlyLine.Seen> lineSeen = new ArrayList<>();
	/** The line's take-offs this order, and where the last one that came down at once began (NaN for none). */
	private static int lineTries;
	private static double lineFailX = Double.NaN, lineFailZ = Double.NaN;
	/** Why the line was last not flown this order: each reason said once. */
	private static String lineSaid = "";
	/** When a take-off refused where the buddy stands was last said (order clock; FlyLine.WAITS_MS). */
	private static long lineWaitsAt = Long.MIN_VALUE;
	/**
	 * The flight under way: how far out along the heading it came, why its look ended it with nothing seen (null for not),
	 * and why the out leg ended before its planned end (FlyLine.CUT_ROCKETS, CUT_SEA, the look's "dusk" or "thunder"; null
	 * for not), for FlyLine.gotGoing.
	 */
	private static double lineFar;
	private static String lineStop, lineCut;
	/** Why the order is given up after its line (FlyLine.giveUp), for Obtain to take once; null for none. */
	private static String lineGaveUp;
	/**
	 * (fly_second_line) The first line's give-up once it turns the order to its second line: secondDue for Obtain to take once,
	 * firstLine kept for the order's reason ("" while the order is on its first line); secondHere: the second line may take
	 * off where the buddy stands still (by the base's bed, secondBegins).
	 */
	private static String secondDue, firstLine = "";
	private static boolean secondHere;
	/**
	 * (fly_second_line) The first line's want and block, kept for the second: the autopilot's want is fresh only while its
	 * wander runs (BiomeWant.FRESH_TICKS), and by the bed it does not.
	 */
	private static adris.altoclef.util.helpers.BiomeWant.Where firstWant;
	private static String firstFor = "";
	/** (fly_second_line) Where the first line took off (its strip is measured from there), and the second line got airborne. */
	private static double firstSx, firstSz;
	private static boolean secondFlew;
	/** Why the line was last not flown or not taken off (any reason, each time): the second line's wait says it at its end. */
	private static String lineLast = "";

	private static Phase phase = Phase.IDLE;
	private static BlockPos bed;
	/** On the orders' game clock: when the open sky is looked at next. */
	private static long nextLook = Long.MIN_VALUE;
	/** The wall clock of the last tick: a flight home no longer ticked holds the autopilot no more (holds). */
	private static long lastTickAt;
	private static int phaseTicks, stillTicks, wait, click, from = -1;
	private static boolean screenOpen, chatWasOpen;
	private static long flownAt;

	// ---------- the decision (pure) ----------

	/**
	 * Why the buddy does not fly home now, null when it does (pure, FlyHomeTest): the switch on, in the overworld with the
	 * order's goods in the bag, the bed at least {@code min} blocks across, an elytra above Glide's landing margin and rockets
	 * in the bag, out of the water, standing in the open with room to climb, no monster within LandingSafety.HOSTILE_CLEAR
	 * and no creeper within LandingSafety.CREEPER_CLEAR (a landing spot's clearances).
	 */
	static String no(boolean on, boolean overworld, boolean goods, double dist, double min, boolean open, boolean inWater,
			double nearestHostile, double nearestCreeper, int elytraLeft, int rockets) {
		if (!on) return "fly_home off";
		if (!overworld) return "not in the overworld";
		if (!goods) return "no goods in the bag";
		if (dist < min) return "the bed is near";
		if (elytraLeft <= Glide.LOW_ELYTRA) return "no elytra fit to fly";
		if (rockets <= 0) return "no rockets";
		if (inWater) return "in water";
		if (!open) return "no open sky";
		if (nearestHostile < LandingSafety.HOSTILE_CLEAR) return "a monster near";
		if (nearestCreeper < LandingSafety.CREEPER_CLEAR) return "a creeper near";
		return null;
	}

	/** The buddy flies home now (no gives no reason). */
	static boolean shouldFly(boolean on, boolean overworld, boolean goods, double dist, double min, boolean open, boolean inWater,
			double nearestHostile, double nearestCreeper, int elytraLeft, int rockets) {
		return no(on, overworld, goods, dist, min, open, inWater, nearestHostile, nearestCreeper, elytraLeft, rockets) == null;
	}

	/**
	 * (fly_scout, fly_line) The rockets kept for the flight home from this far across: 38 a thousand blocks and 8 more. The
	 * flight home cruises as low as the ground ahead allows (Flight.cruiseHeight), at any distance, and in the smoke of the
	 * night of 9 Dec 2026 one low over hills burnt 33 rockets for 861 blocks (0.038 a block) against the 30 then kept (25 a
	 * thousand and 8, the critic's). The line's own legs cruise at y 160 and count at FlyLine.RATE (FlyLine.need), so this
	 * rate holds only for a flight home.
	 */
	static int reserve(double bedAcross) {
		return (int) Math.ceil(Math.max(0, bedAcross) * 38 / 1000.0) + 8;
	}

	/**
	 * The rockets the pass takes: SCOUT_ROCKETS for an order that may scout or go out along a line (fly_scout, or the autopilot's
	 * biome_line or fly_line on, a biome-bound item), else ROCKETS.
	 */
	static int rocketsFor(String item, boolean scoutOn) {
		return rocketsFor(item, scoutOn, false);
	}

	/** As rocketsFor(item, scoutOn), and LINE_ROCKETS for a biome-bound item with fly_line on. */
	static int rocketsFor(String item, boolean scoutOn, boolean lineOn) {
		return rocketsFor(item, scoutOn, lineOn, false);
	}

	/**
	 * As rocketsFor(item, scoutOn, lineOn); bound: the autopilot knows a biome for the item beyond SCOUT_ITEMS (a tulip with its
	 * tulip_line on, Alto.tulipBound). 64 rockets never flew a tulip's line: three runs of orange tulips, the line "not flown: too
	 * few rockets" (18 Dec 2026).
	 */
	static int rocketsFor(String item, boolean scoutOn, boolean lineOn, boolean bound) {
		boolean scout = bound || scoutItem(item);
		if (lineOn && scout) return LINE_ROCKETS;
		return scoutOn && scout ? SCOUT_ROCKETS : ROCKETS;
	}

	/** As rocketsFor(item, scoutOn, lineOn, bound); far: the line_far switch, FAR_ROCKETS for one of FAR_ITEMS. */
	static int rocketsFor(String item, boolean scoutOn, boolean lineOn, boolean bound, boolean far) {
		return far && lineOn && named(item, FAR_ITEMS) ? FAR_ROCKETS : rocketsFor(item, scoutOn, lineOn, bound);
	}

	static boolean scoutItem(String item) { return named(item, SCOUT_ITEMS); }

	private static boolean named(String item, String[] names) {
		if (item == null) return false;
		// from the start of a word: "lime_" is in slime_ball too, and that hunt under the ground took the elytra and 192 rockets
		String words = "_" + item.replace("minecraft:", "");
		for (String k : names) if (words.contains("_" + k)) return true;
		return false;
	}

	/** A scout may take off at this time of day (the morning to 16:00), and may stay up (to 17:30). */
	static boolean dayToFly(long dayTime) { return Math.floorMod(dayTime, 24_000L) <= DAY_LAST; }
	static boolean dayToStay(long dayTime) { return Math.floorMod(dayTime, 24_000L) <= DAY_LAND; }

	/** Why the buddy does not scout now, null when it does (pure, FlyHomeTest). */
	static String scoutNo(boolean on, boolean overworld, boolean wander, boolean scoutedThisOrder, boolean day, boolean thunder,
			boolean open, boolean inWater, double nearestHostile, double nearestCreeper, int elytraLeft, int rockets, int reserve) {
		return scoutNo(on, overworld, wander, scoutedThisOrder, day, thunder, open ? null : "no open sky", inWater, nearestHostile,
			nearestCreeper, elytraLeft, rockets, reserve);
	}

	/** As scoutNo with open; {@code notOpen}: why the buddy is not in the open (FlyLine.notOpen), null where it is. */
	static String scoutNo(boolean on, boolean overworld, boolean wander, boolean scoutedThisOrder, boolean day, boolean thunder,
			String notOpen, boolean inWater, double nearestHostile, double nearestCreeper, int elytraLeft, int rockets, int reserve) {
		if (!on) return "fly_scout off";
		if (!overworld) return "not in the overworld";
		if (!wander) return "no wander for a biome-bound block";
		if (scoutedThisOrder) return "scouted already this order";
		if (!day) return "not by day";
		if (thunder) return "thunder";
		if (elytraLeft <= Glide.LOW_ELYTRA) return "no elytra fit to fly";
		if (rockets < reserve + SCOUT_MIN_ROCKETS) return "too few rockets over the way home's";
		if (inWater) return "in water";
		if (notOpen != null) return notOpen;
		if (nearestHostile < LandingSafety.HOSTILE_CLEAR) return "a monster near";
		if (nearestCreeper < LandingSafety.CREEPER_CLEAR) return "a creeper near";
		return null;
	}

	/**
	 * The scout's legs from (sx, sz): first on away from the bed (where the walk went; east from the bed itself), then a right
	 * turn after each, the lengths side, side, 2 side, 2 side, ... until max in all (a square spiral). Pure, FlyHomeTest.
	 */
	static List<double[]> legs(double sx, double sz, double bedX, double bedZ, double side, double max) {
		double hx = sx - bedX, hz = sz - bedZ, h = Math.hypot(hx, hz);
		if (h < 1) { hx = 1; hz = 0; } else { hx /= h; hz /= h; }
		List<double[]> out = new ArrayList<>();
		double x = sx, z = sz, flown = 0;
		for (int i = 0; flown < max - 1e-6; i++) {
			double len = Math.min(side * (i / 2 + 1), max - flown);
			x += hx * len;
			z += hz * len;
			flown += len;
			out.add(new double[] { x, z });
			// a right turn (east to south, the game's z growing south)
			double t = hx;
			hx = -hz;
			hz = t;
		}
		return out;
	}

	/** The pass takes the flight's elytra and rockets for this order: not for an order of either, which the pass would bring. */
	static boolean packs(String item) {
		String i = item == null ? "" : item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
		return !i.equals("elytra") && !i.equals("firework_rocket");
	}

	/** A place given with the order this far from the bed is far: the walk there and back is minutes. */
	static final double FAR_PLACE = 300;

	/**
	 * (the autopilot's pack_elytra_far) The order travels far: its item is found by its biome (SCOUT_ITEMS, or bound, as in
	 * rocketsFor), or the place given with it lies FAR_PLACE or more from the bed (0 for none given).
	 */
	static boolean far(String item, boolean bound, double placeOff) {
		return bound || scoutItem(item) || placeOff >= FAR_PLACE;
	}

	// ---------- what the rest of the buddy asks ----------

	/** The flight home under way: its tick in Follow's chain comes before the wait behind a menu. */
	static boolean busy() { return phase != Phase.IDLE; }

	/** The autopilot held (Jobs.autopilot): the flight home under way on an order, and ticked within the last two seconds. */
	static boolean holds() {
		return phase != Phase.IDLE && Obtain.item() != null && System.currentTimeMillis() - lastTickAt < 2000;
	}

	/**
	 * An elytra counts as the best chest piece (Stash.armour): always, except on an order with fly_home on, where only while
	 * a flight wants it (Glide flies, or the flight home puts it on or flies). Otherwise the chestplate stays worn and the
	 * packed elytra in the bag.
	 */
	/** (fly_scout) A new order: it may scout once. */
	static void orderBegins() {
		scouted = false;
		nextScoutLook = Long.MIN_VALUE;
		lineSaid = "";
		lineSeen.clear();
		lineTries = 0;
		lineFailX = Double.NaN;
		lineFailZ = Double.NaN;
		lineWaitsAt = Long.MIN_VALUE;
		lineGaveUp = null;
		secondDue = null;
		firstLine = "";
		secondHere = false;
		firstWant = null;
		firstFor = "";
		secondFlew = false;
		lineLast = "";
	}

	/**
	 * The want the order's line is for: the autopilot's wander's while fresh; (fly_second_line) the first line's by the bed,
	 * where no wander runs. Null for none.
	 */
	private static adris.altoclef.util.helpers.BiomeWant.Where lineWant(Level level, boolean byTheBed) {
		var w = Alto.biomeWant(level.getGameTime());
		return w == null && byTheBed && !firstLine.isEmpty() ? firstWant : w;
	}

	/**
	 * (fly_second_line) The first line's reason, once, when it saw nothing and the order's second line is to come: Obtain
	 * takes the buddy home, restocks the rockets and waits there for secondBegins. Null for none.
	 */
	static String secondDue() {
		String why = secondDue;
		secondDue = null;
		return why;
	}

	/**
	 * (fly_second_line) The buddy is home with the rockets: the order's line may begin again (scoutBegins), on the second
	 * heading, from where the buddy stands still by the bed.
	 */
	static void secondBegins() {
		scouted = false;
		secondHere = true;
		secondFlew = false;
		lineLast = "";
		nextScoutLook = Long.MIN_VALUE;
		lineSaid = "";
		lineSeen.clear();
		lineTries = 0;
		lineFailX = Double.NaN;
		lineFailZ = Double.NaN;
		lineWaitsAt = Long.MIN_VALUE;
	}

	/**
	 * (fly_second_line) Why the second line cannot fly from where the buddy stands, the rockets restocked: no second heading
	 * (an older autopilot, or the want gone), or too few rockets for FlyLine.MIN_OUT out and the way back; null when it can.
	 */
	static String secondNo(LocalPlayer p, BlockPos homeBed) {
		if (elytraLeft(p) <= Glide.LOW_ELYTRA) return "no elytra fit to fly";
		var w = lineWant(p.level(), true);
		var h = w == null ? null : Alto.flySecondHeading(w, firstSx, firstSz);
		if (h == null) return "no second heading";
		int rockets = Glide.rockets(p);
		double byRockets = FlyLine.length(rockets, p.getX(), p.getZ(), h.dx(), h.dz(), homeBed.getX() + 0.5, homeBed.getZ() + 0.5,
			Double.POSITIVE_INFINITY);
		return byRockets < FlyLine.MIN_OUT ? "too few rockets for a second line (" + rockets + ")" : null;
	}

	/** (fly_second_line) The order is on its second line (due, waiting or flown). */
	static boolean onSecond() { return !firstLine.isEmpty(); }

	/** (fly_second_line) Why the line was last not flown or not taken off ("" for none): the second line's wait says it at its end. */
	static String lineWhy() { return lineLast; }

	/** (fly_second_line) The order's second line got airborne (a take-off that failed before leaves it false: the wait goes on). */
	static boolean secondFlew() { return secondFlew; }

	/** (fly_second_line) How far around the base's bed an open spot for the second line's take-off is looked for, and how high above or below it. */
	static final int SPOT_R = 24, SPOT_DY = 3;

	/**
	 * (fly_second_line) The spot by the base the second line takes off from: a bed often stands under a roof, and a take-off
	 * needs open sky (FlyLine.notOpen). The top of a column (Heightmap.MOTION_BLOCKING: no leaves or roof above) within
	 * SPOT_R of the bed and SPOT_DY of its height, on firm ground that is no leaves and no liquid, at least 4 blocks from the
	 * bed: the nearest one ahead along the second heading (the climb goes that way, away from the house), else the nearest.
	 * Null for none.
	 */
	static BlockPos secondSpot(LocalPlayer p, BlockPos bed) {
		Level level = p.level();
		var w = lineWant(level, true);
		var h = w == null ? null : Alto.flySecondHeading(w, firstSx, firstSz);
		double hx = h == null ? 0 : h.dx(), hz = h == null ? 0 : h.dz();
		BlockPos ahead = null, any = null;
		double aheadD = Double.MAX_VALUE, anyD = Double.MAX_VALUE;
		for (int dx = -SPOT_R; dx <= SPOT_R; dx++) {
			for (int dz = -SPOT_R; dz <= SPOT_R; dz++) {
				double d = Math.hypot(dx, dz);
				if (d < 4 || d > SPOT_R) continue;
				int x = bed.getX() + dx, z = bed.getZ() + dz;
				if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
				if (Math.abs(top - bed.getY()) > SPOT_DY) continue;
				BlockPos below = new BlockPos(x, top - 1, z);
				BlockState ground = level.getBlockState(below);
				if (ground.getBlock() instanceof LeavesBlock || !ground.getFluidState().isEmpty() || !ground.isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) continue;
				BlockPos at = new BlockPos(x, top, z);
				if (!level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) continue;
				if (d < anyD) { anyD = d; any = at; }
				if (dx * hx + dz * hz >= 2 && d < aheadD) { aheadD = d; ahead = at; }
			}
		}
		return ahead != null ? ahead : any;
	}

	/** (fly_second_line) The buddy stands where the second line can take off: open sky over the head. */
	static boolean openHere(LocalPlayer p) {
		return p.level().canSeeSky(p.blockPosition().above());
	}

	/**
	 * (fly_line) Why the order is given up after its line's flight (FlyLine.giveUp), once: the next ask gets null. Obtain
	 * says it, takes the buddy home to the bed and ends the order there.
	 */
	static String lineGaveUp() {
		String why = lineGaveUp;
		lineGaveUp = null;
		return why;
	}

	/**
	 * (fly_scout, off) On an order from a base, while the autopilot does the order (Obtain's whole-order tick), at most once
	 * every LOOK_MS: true when a scouting flight begins here (the stand still for the swap first). False wherever it does not
	 * (the autopilot goes on): see scoutNo; and where the block already shows in the loaded chunks nearer than fly_home_min
	 * (the walk takes it), or a flight home or scout is under way. (fly_line) With fly_line on, the order's line instead of
	 * the spiral (lineBegins).
	 */
	static boolean scoutBegins(LocalPlayer p, BlockPos homeBed) {
		boolean lineOn = Alto.flyLineOn();
		if (phase != Phase.IDLE || homeBed == null || scouted || !(lineOn || Alto.flyScoutOn())) return false;
		long now = OrderClock.ms(p.level());
		if (lineOn) seen(p, now);
		if (now < nextScoutLook && nextScoutLook - now <= RETRY_MS) return false;
		nextScoutLook = now + LOOK_MS;
		if (lineOn) return lineBegins(p, homeBed);
		Level level = p.level();
		var w = Alto.biomeWant(level.getGameTime());
		boolean overworld = level.dimension().equals(Level.OVERWORLD);
		double bedAcross = Math.hypot(homeBed.getX() + 0.5 - p.getX(), homeBed.getZ() + 0.5 - p.getZ());
		int elytra = elytraLeft(p), rockets = Glide.rockets(p), res = reserve(bedAcross);
		boolean day = dayToFly(level.getOverworldClockTime()), thunder = level.isThundering(), wet = p.isInLiquid();
		double inf = Double.POSITIVE_INFINITY;
		if (scoutNo(true, overworld, w != null, false, day, thunder, true, wet, inf, inf, elytra, rockets, res) != null) return false;
		// the block in sight already: near, the autopilot walks to it; far, the flight goes straight there
		BlockPos sign = Alto.biomeSign(level, w, p.getX(), p.getZ(), 0);
		List<Vec3> pts = new ArrayList<>();
		if (sign != null) {
			if (Math.hypot(sign.getX() + 0.5 - p.getX(), sign.getZ() + 0.5 - p.getZ()) < Alto.flyHomeMin()) return false;
			pts.add(Vec3.atBottomCenterOf(sign.above()));
		} else {
			for (double[] q : legs(p.getX(), p.getZ(), homeBed.getX() + 0.5, homeBed.getZ() + 0.5, SCOUT_SIDE, SCOUT_MAX))
				pts.add(new Vec3(q[0], Math.max(SCOUT_Y, p.getY() + 20), q[1]));
		}
		boolean open = !p.isPassenger() && p.onGround() && level.canSeeSky(p.blockPosition().above()) && Glide.canClimbToward(p, pts.get(0));
		double[] near = nearest(p);
		String no = scoutNo(true, overworld, true, false, day, thunder, open, wet, near[0], near[1], elytra, rockets, res);
		if (no != null) return false;
		mission = Mission.SCOUT;
		scoutWhere = w;
		legs = pts;
		leg = 0;
		found = sign;
		scoutStopping = false;
		scoutFor = Alto.biomeWantFor();
		bed = homeBed.immutable();
		to(Phase.STILL_ON);
		lastTickAt = System.currentTimeMillis();
		Exchange.emit("flight", "action", "scout begins", "for", scoutFor, "seen", sign != null, "to", where(BlockPos.containing(pts.get(0))),
			"rockets", rockets, "reserve", res, "bed", Math.round(bedAcross));
		return true;
	}

	/** (fly_line) Where the buddy stands, kept about once a second for the last few seconds (FlyLine.wentNowhere). */
	private static void seen(LocalPlayer p, long now) {
		FlyLine.Seen last = lineSeen.isEmpty() ? null : lineSeen.get(lineSeen.size() - 1);
		if (last != null && now >= last.t() && now - last.t() < 1_000) return;
		lineSeen.add(new FlyLine.Seen(now, p.getX(), p.getY(), p.getZ()));
		// older than the check looks back, or from a clock that has since gone back (another order's)
		lineSeen.removeIf(q -> now - q.t() > FlyLine.STILL_MS + 2_000 || q.t() > now);
	}

	/**
	 * (fly_line) The line's flight begins here (the stand still for the swap first): the rings had their time (the autopilot's
	 * BiomeLine has the heading), scoutNo lets it, the autopilot is not stuck here (FlyLine.takeoffNo), and the line reaches
	 * FlyLine.MIN_OUT with the rockets and the day there are, and the day lets FlyLine.FULL_SHARE of the rockets' line
	 * (FlyLine.notFlown); the block in sight far off: straight there, as
	 * the scout. Seated in a boat with dry land beside it, off the boat first (ASHORE, FlyLine.leavesBoat). False wherever
	 * it does not.
	 */
	private static boolean lineBegins(LocalPlayer p, BlockPos homeBed) {
		Level level = p.level();
		var w = lineWant(level, secondHere);
		// (fly_second_line) the order's second line flies the second heading
		var h = w == null ? null : firstLine.isEmpty() ? Alto.flyLineHeading(w) : Alto.flySecondHeading(w, firstSx, firstSz);
		if (h == null) return false;
		// (steering 235) a place given with the order: the line flies for it from where the buddy takes off
		double[] place = firstLine.isEmpty() ? Alto.givenPlace() : null;
		if (place != null) h = Alto.toward(place, p.getX(), p.getZ());
		boolean overworld = level.dimension().equals(Level.OVERWORLD);
		double bedX = homeBed.getX() + 0.5, bedZ = homeBed.getZ() + 0.5, bedAcross = Math.hypot(bedX - p.getX(), bedZ - p.getZ());
		int elytra = elytraLeft(p), rockets = Glide.rockets(p), res = reserve(bedAcross);
		long dayTime = level.getOverworldClockTime();
		boolean day = dayToFly(dayTime), thunder = level.isThundering(), wet = p.isInLiquid();
		double inf = Double.POSITIVE_INFINITY;
		String no = scoutNo(true, overworld, true, false, day, thunder, true, wet, inf, inf, elytra, rockets, res);
		if (no != null) {
			// said once each time it changes; water comes and goes with every crossing and says nothing
			if (!wet && !no.equals(lineSaid)) {
				lineSaid = no;
				Exchange.emit("flight", "action", "line waits", "why", no, "rockets", rockets, "reserve", res, "clock", FlyLine.clock(dayTime));
			}
			return false;
		}
		// no take-off where the autopilot is stuck (a wall, a cave mouth) or by a take-off that came down at once; a boat that
		// lies still is no walk stuck (the boat is the reason below)
		double fromFailed = Double.isNaN(lineFailX) ? inf : Math.hypot(p.getX() - lineFailX, p.getZ() - lineFailZ);
		boolean boat = p.getVehicle() instanceof AbstractBoat;
		// (fly_second_line) the second line's wait stands still by the bed on purpose: no walk to have gone nowhere
		String held = FlyLine.takeoffNo(Alto.unsticking(),
			!boat && !secondHere && FlyLine.wentNowhere(lineSeen, OrderClock.ms(level), p.getX(), p.getY(), p.getZ()), fromFailed);
		if (held != null) {
			if (!held.equals(lineSaid)) {
				lineSaid = held;
				lineLast = held;
				Exchange.emit("flight", "action", "line waits", "why", held, "tries", lineTries);
			}
			return false;
		}
		BlockPos sign = Alto.biomeSign(level, w, p.getX(), p.getZ(), 0);
		double secs = FlyLine.secondsLeft(dayTime), out = 0, plain = 0;
		List<Vec3> pts = new ArrayList<>();
		if (sign != null) {
			if (Math.hypot(sign.getX() + 0.5 - p.getX(), sign.getZ() + 0.5 - p.getZ()) < Alto.flyHomeMin()) return false;
			pts.add(Vec3.atBottomCenterOf(sign.above()));
		} else {
			out = FlyLine.length(rockets, p.getX(), p.getZ(), h.dx(), h.dz(), bedX, bedZ, secs);
			// (line_far) the day is judged against the line LINE_ROCKETS give, not the longer one: it goes at the hours it went before
			double byRockets = FlyLine.length(Math.min(rockets, LINE_ROCKETS), p.getX(), p.getZ(), h.dx(), h.dz(), bedX, bedZ, inf), full = byRockets;
			// (steering 235) a line for a place ends PLACE_PAST beyond it; a place too near for MIN_OUT is walked
			if (place != null) {
				double d = Math.hypot(place[0] - p.getX(), place[1] - p.getZ());
				out = FlyLine.toPlace(out, d);
				byRockets = FlyLine.toPlace(byRockets, d);
			}
			String why = place != null && byRockets < FlyLine.MIN_OUT && full >= FlyLine.MIN_OUT ? "the place is near: walked"
				: FlyLine.notFlown(out, byRockets);
			if (why != null) {
				if (!why.equals(lineSaid)) {
					lineSaid = why;
					lineLast = why;
					Exchange.emit("flight", "action", "line not flown", "why", why, "out", Math.round(out), "by_rockets", Math.round(byRockets),
						"rockets", rockets, "reserve", res, "clock", FlyLine.clock(dayTime));
				}
				return false;
			}
			plain = Math.min(out, byRockets);
			double y = Math.max(FlyLine.Y, p.getY() + 20);
			for (double[] q : FlyLine.legs(p.getX(), p.getZ(), h.dx(), h.dz(), bedX, bedZ, out)) pts.add(new Vec3(q[0], y, q[1]));
		}
		boolean riding = p.isPassenger(), sky = level.canSeeSky(p.blockPosition().above()), ground = p.onGround();
		String notOpen = FlyLine.notOpen(riding, boat, sky, ground, !riding && sky && ground && Glide.canClimbToward(p, pts.get(0)));
		double[] near = nearest(p);
		String here = scoutNo(true, overworld, true, false, day, thunder, notOpen, wet, near[0], near[1], elytra, rockets, res);
		// seated in a boat with nothing else in the way: off it where dry land lies beside it; over open water the line waits
		// until the boat trip ends
		boolean ashore = here != null && FlyLine.leavesBoat(notOpen,
			scoutNo(true, overworld, true, false, day, thunder, (String) null, wet, near[0], near[1], elytra, rockets, res),
			p.getVehicle() instanceof AbstractBoat b && !Float.isNaN(ashoreYaw(p, b)));
		if (here != null && !ashore) {
			// no take-off here (in a tunnel, under leaves or a roof, seated, a monster near): said at most once every WAITS_MS,
			// for a walk under cover waits here without a line in the log
			long now = OrderClock.ms(level);
			lineLast = here;
			if (lineWaitsAt == Long.MIN_VALUE || now - lineWaitsAt >= FlyLine.WAITS_MS || now < lineWaitsAt) {
				lineWaitsAt = now;
				Exchange.emit("flight", "action", "line waits", "why", here, "tries", lineTries, "y", Math.round(p.getY()),
					"sky", sky, "ground", ground, "vehicle", riding ? EntityType.getKey(p.getVehicle().getType()).getPath() : "");
			}
			return false;
		}
		mission = Mission.SCOUT;
		line = true;
		scoutWhere = w;
		legs = pts;
		leg = 0;
		found = sign;
		scoutStopping = false;
		String wantFor = Alto.biomeWantFor();
		scoutFor = wantFor.isEmpty() && !firstLine.isEmpty() ? firstFor : wantFor;
		bed = homeBed.immutable();
		lineSx = p.getX();
		lineSz = p.getZ();
		lineHx = h.dx();
		lineHz = h.dz();
		// (fly_rings_floor) the order's line keeps this heading; a second line has its own, and a place its bearing
		if (firstLine.isEmpty() && place == null) Alto.lineFlew(w, h);
		lineBedX = bedX;
		lineBedZ = bedZ;
		lineOut = out;
		linePlain = plain;
		lineFar = 0;
		lineStop = null;
		lineCut = null;
		oceanSince = Double.NaN;
		seaCrossing = false;
		to(ashore ? Phase.ASHORE : Phase.STILL_ON);
		lastTickAt = System.currentTimeMillis();
		Vec3 end = pts.get(pts.size() - 1);
		Exchange.emit("flight", "action", "line begins", "for", scoutFor, "seen", sign != null, "heading", h.yaw(), "bent", h.bent(),
			"line", firstLine.isEmpty() ? 1 : 2, "rings", Alto.lineRings(),
			"out", Math.round(out), "back", sign != null ? 0 : Math.round(out - FlyLine.along(end.x, end.z, lineSx, lineSz, lineHx, lineHz)),
			"to", where(BlockPos.containing(pts.get(0))), "rockets", rockets, "reserve", res, "clock", FlyLine.clock(dayTime),
			"s_left", Math.round(secs), "bed", Math.round(bedAcross), "ashore", ashore);
		return true;
	}

	static boolean elytraCounts() {
		if (Obtain.item() == null || !Alto.flyHomeOn()) return true;
		return Glide.active() || phase == Phase.STILL_ON || phase == Phase.SWAP_ON || phase == Phase.FLY;
	}

	// ---------- the start ----------

	/**
	 * On the walk home in the overworld (Obtain.homeTick), at most once every LOOK_MS: true when the flight home begins here
	 * (the stand still for the swap first). False with the switch off, and wherever it does not fly (the walk goes on).
	 */
	static boolean begins(LocalPlayer p, BlockPos homeBed) { return begins(p, homeBed, false); }

	/**
	 * As begins(p, homeBed); {@code givenUp}: (fly_line) home after the order was given up on its line (FlyLine.giveUp), with
	 * no goods in the bag, and by air only where the rockets keep FlyHome.reserve for the bed's distance (FlyLine.homeByAir).
	 */
	static boolean begins(LocalPlayer p, BlockPos homeBed, boolean givenUp) {
		if (phase != Phase.IDLE || homeBed == null || !Alto.flyHomeOn()) return false;
		long now = OrderClock.ms(p.level());
		// (a wait longer than the retry is one from another order's clock: none)
		if (now < nextLook && nextLook - now <= RETRY_MS) return false;
		nextLook = now + LOOK_MS;
		Vec3 to = Vec3.atBottomCenterOf(homeBed);
		double dist = Math.hypot(to.x - p.getX(), to.z - p.getZ());
		String item = Obtain.item();
		boolean overworld = p.level().dimension().equals(Level.OVERWORLD);
		boolean goods = item != null && (givenUp || ObtainSteps.count(p, item) > 0);
		boolean wet = p.isInLiquid();
		int elytra = elytraLeft(p), rockets = Glide.rockets(p);
		if (givenUp && !FlyLine.homeByAir(rockets, dist)) return false;
		double min = Alto.flyHomeMin();
		// the cheap checks first; the sky and the monsters only where the rest would fly
		if (no(true, overworld, goods, dist, min, true, wet, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, elytra, rockets) != null) return false;
		boolean open = !p.isPassenger() && p.onGround() && p.level().canSeeSky(p.blockPosition().above()) && Glide.canClimbToward(p, to);
		double[] near = nearest(p);
		if (no(true, overworld, goods, dist, min, open, wet, near[0], near[1], elytra, rockets) != null) return false;
		bed = homeBed.immutable();
		to(Phase.STILL_ON);
		lastTickAt = System.currentTimeMillis();
		return true;
	}

	// ---------- the tick ----------

	/** Every tick while busy, from Follow's chain. True: the flight home has the keys. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		lastTickAt = System.currentTimeMillis();
		phaseTicks++;
		if (!p.isAlive()) {
			screenOpen = false;
			Exchange.emit("flight", "action", failed(), "why", "dead", "phase", phaseName());
			retryLater(p);
			to(Phase.IDLE);
			return false;
		}
		if (Obtain.item() == null || !AfkHelperClient.active() || AfkConfig.get().afk) {
			closeInventory(mc, p);
			Exchange.emit("flight", "action", failed(), "why", "the order is off", "phase", phaseName());
			to(Phase.IDLE);
			return false;
		}
		switch (phase) {
			case ASHORE -> ashore(mc, p);
			case STILL_ON -> stillOn(mc, p);
			case SWAP_ON -> swapOn(mc, p);
			case FLY -> fly(p);
			case STILL_BACK -> stillBack(mc, p);
			case SWAP_BACK -> swapBack(mc, p);
			case GROUND -> ground(mc, p);
			default -> { }
		}
		return true;
	}

	/**
	 * (fly_line) Off the boat for the line's take-off, as a player gets off: the look turned (MouseTurn) to where the game
	 * sets a rider down on dry land beside the boat, then on a later tick the sneak key held until the buddy is off. Once
	 * standing in the open with room to climb, the stand still for the swap. The boat is left where it floats. Not off and
	 * standing within ASHORE_MAX ticks, or no dry land beside the boat any more: the line is tried again later.
	 */
	private static void ashore(Minecraft mc, LocalPlayer p) {
		var o = mc.options;
		for (var k : new net.minecraft.client.KeyMapping[] { o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keySprint, o.keyAttack, o.keyUse })
			HeldKeys.set(k, false);
		if (!p.isPassenger()) {
			HeldKeys.set(o.keyShift, false);
			if (p.isInLiquid()) { fail(mc, p, "in the water off the boat"); return; }
			if (!p.onGround()) {
				if (phaseTicks > ASHORE_MAX) fail(mc, p, "could not get off the boat");
				return;
			}
			if (!p.level().canSeeSky(p.blockPosition().above()) || !Glide.canClimbToward(p, legs.get(0))) {
				fail(mc, p, "no open sky off the boat");
				return;
			}
			Exchange.emit("flight", "action", "line ashore", "s", Math.round(phaseTicks / 20.0 * 10) / 10.0, "at", where(p.blockPosition()));
			to(Phase.STILL_ON);
			return;
		}
		if (phaseTicks > ASHORE_MAX) { fail(mc, p, "could not get off the boat"); return; }
		float yaw = p.getVehicle() instanceof AbstractBoat b ? ashoreYaw(p, b) : Float.NaN;
		if (Float.isNaN(yaw)) { fail(mc, p, "no dry land beside the boat"); return; }
		// the look first, the key on a tick after: the server sets the rider down by the look it has
		if (MouseTurn.toward(p, yaw, p.getXRot())) { HeldKeys.set(o.keyShift, false); return; }
		HeldKeys.set(o.keyShift, true);
	}

	/**
	 * (fly_line) The look (yaw) for getting off this boat onto dry land: the buddy's own where it already does, else the
	 * nearest of the boat's heading and every ASHORE_STEP within ASHORE_TURN of it; NaN for none (open water all round).
	 */
	private static float ashoreYaw(LocalPlayer p, AbstractBoat boat) {
		if (ashoreAt(p, boat, p.getYRot())) return p.getYRot();
		float best = Float.NaN, turn = Float.MAX_VALUE;
		for (float d = -ASHORE_TURN; d <= ASHORE_TURN; d += ASHORE_STEP) {
			float yaw = boat.getYRot() + d, t = Math.abs(Mth.wrapDegrees(yaw - p.getYRot()));
			if (t < turn && ashoreAt(p, boat, yaw)) {
				best = yaw;
				turn = t;
			}
		}
		return best;
	}

	/** Getting off with this look lands on dry ground under open sky, from where the boat is now and from where it drifts next tick. */
	private static boolean ashoreAt(LocalPlayer p, AbstractBoat boat, float yaw) {
		Vec3 m = boat.getDeltaMovement();
		return dryBeside(p, boat, yaw, boat.getX(), boat.getZ()) && dryBeside(p, boat, yaw, boat.getX() + m.x, boat.getZ() + m.z);
	}

	/**
	 * Where the game sets a rider down off a boat at (bx, bz) (AbstractBoat.getDismountLocationForPassenger): beside the
	 * boat in the direction of the rider's look, on the block at the boat's top or the one below, where that one holds no
	 * water. True where that spot is dry, with room to stand and open sky; elsewhere the game sets the rider on the boat,
	 * over the water.
	 */
	private static boolean dryBeside(LocalPlayer p, AbstractBoat boat, float yaw, double bx, double bz) {
		Level level = p.level();
		double reach = (boat.getBbWidth() * Mth.SQRT_OF_TWO + p.getBbWidth() + 1.0E-5F) / 2.0;
		float dx = -Mth.sin(yaw * Mth.DEG_TO_RAD), dz = Mth.cos(yaw * Mth.DEG_TO_RAD), scale = Math.max(Math.abs(dx), Math.abs(dz));
		double x = bx + dx * reach / scale, z = bz + dz * reach / scale;
		BlockPos at = BlockPos.containing(x, boat.getBoundingBox().maxY, z), below = at.below();
		if (!level.getFluidState(at).isEmpty() || !level.getFluidState(below).isEmpty()) return false;
		for (BlockPos b : new BlockPos[] { at, below }) {
			double floor = level.getBlockFloorHeight(b);
			if (!DismountHelper.isBlockFloorValid(floor)) continue;
			Vec3 v = new Vec3(x, b.getY() + floor, z);
			if (DismountHelper.canDismountTo(level, v, p, Pose.STANDING)) return level.canSeeSky(BlockPos.containing(v).above());
		}
		return false;
	}

	/** Standing still for the swap: the inventory opens once the buddy stands, with no monster near and unhurt. */
	private static void stillOn(Minecraft mc, LocalPlayer p) {
		String d = danger(p);
		if (d != null) { fail(mc, p, d); return; }
		if (standStill(mc, p)) {
			openInventory(mc, p);
			to(Phase.SWAP_ON);
		} else if (phaseTicks > STILL_MAX) fail(mc, p, "could not stand still");
	}

	/**
	 * With E open, a click at a time at a player's pace: the elytra picked up, put on the chest (the chestplate comes up on
	 * the cursor), the chestplate put where the elytra lay, rockets onto an empty hotbar slot when none are there; then the
	 * inventory shuts and the flight to the bed begins.
	 */
	private static void swapOn(Minecraft mc, LocalPlayer p) {
		String d = danger(p);
		if (d != null) { fail(mc, p, d); return; }
		if (!(Game.openScreen(mc) instanceof InventoryScreen)) { screenOpen = false; fail(mc, p, "the inventory closed"); return; }
		if (wait-- > 0) return;
		wait = pause();
		int id = p.inventoryMenu.containerId;
		switch (click) {
			case 0 -> {
				if (fitElytraWorn(p)) { click = 3; wait = 0; return; }
				int e = bestElytra(p);
				if (e < 0) { fail(mc, p, "no elytra in the bag"); return; }
				from = menuSlot(e);
				Game.click(mc.gameMode, id, from, p);
				click = 1;
			}
			case 1 -> {
				if (!LivingEntity.canGlideUsing(p.inventoryMenu.getCarried(), EquipmentSlot.CHEST)) { fail(mc, p, "the elytra was not picked up"); return; }
				Game.click(mc.gameMode, id, CHEST_SLOT, p);
				click = 2;
			}
			case 2 -> {
				// the chestplate that came off onto the cursor goes where the elytra lay (none worn: nothing on the cursor)
				if (!p.inventoryMenu.getCarried().isEmpty() && p.inventoryMenu.getSlot(from).getItem().isEmpty()) Game.click(mc.gameMode, id, from, p);
				else wait = 0;
				click = 3;
			}
			case 3 -> {
				if (!rocketsToHotbar(mc, p)) wait = 0;
				click = 4;
			}
			default -> {
				closeInventory(mc, p);
				if (!fitElytraWorn(p)) { fail(mc, p, "the elytra did not go on"); return; }
				Vec3 to = mission == Mission.SCOUT ? legs.get(leg) : Vec3.atBottomCenterOf(bed);
				double dist = Math.hypot(to.x - p.getX(), to.z - p.getZ());
				// Glide says why it cannot ("cannot"), and the chestplate goes back on
				if (!Glide.flyHome(p, to)) { fail(mc, p, "cannot fly"); return; }
				// (fly_line) the line's cruise: unloaded ground counts as high, no rocket while too little ahead is loaded
				if (line) Glide.lineCruise(true);
				flownAt = OrderClock.ms(p.level());
				to(Phase.FLY);
				if (mission == Mission.SCOUT) {
					// one scout an order from the take-off on, whatever it finds
					scouted = true;
					// (fly_second_line) the second line is in the air: the wait by the bed is over
					if (line && !firstLine.isEmpty() && secondHere) {
						secondHere = false;
						secondFlew = true;
					}
					Exchange.emit("flight", "action", line ? "line" : "scout", "for", scoutFor, "dist", Math.round(dist), "legs", legs.size(),
						"rockets", Glide.rockets(p), "elytra", Glide.elytraLeft(p));
				} else Exchange.emit("flight", "action", "home", "dist", Math.round(dist), "bed", where(bed), "rockets", Glide.rockets(p),
					"elytra", Glide.elytraLeft(p));
			}
		}
	}

	/** The flight under way (Glide steers); once down, how it ended, and the chestplate back on. */
	private static void fly(LocalPlayer p) {
		if (Glide.active()) {
			if (mission == Mission.SCOUT && phaseTicks % 20 == 0) scoutLook(p);
			return;
		}
		String why = Glide.lastEnd();
		long s = (OrderClock.ms(p.level()) - flownAt) / 1000;
		if (mission == Mission.SCOUT) {
			if (line) {
				Exchange.emit("flight", "action", "line landed", "why", why == null ? "the flight ended" : why, "found", found != null,
					"dist", found == null ? -1 : Math.round(Math.hypot(found.getX() + 0.5 - p.getX(), found.getZ() + 0.5 - p.getZ())),
					"bed", Math.round(across(p)), "s", s, "rockets", Glide.rockets(p), "wet", p.isInLiquid(), "ground", p.onGround(),
					"leg", leg + 1);
				// a take-off that came down at once (a wall, a cave mouth), or a line whose look ended it before it got going (an
				// out leg turned or cut short of FlyLine.GOING), leaves the line for a try later from elsewhere, and the walk goes on
				double fromTakeoff = Math.hypot(p.getX() - lineSx, p.getZ() - lineSz);
				double far = Math.max(lineFar, FlyLine.along(p.getX(), p.getZ(), lineSx, lineSz, lineHx, lineHz));
				lineTries++;
				boolean atOnce = FlyLine.cameDownAtOnce(s, fromTakeoff, found != null);
				boolean going = !atOnce && FlyLine.gotGoing(far, linePlain, lineCut);
				boolean again = atOnce || (found == null && lineStop != null && !going);
				if (!FlyLine.usedUp(again, lineTries)) {
					scouted = false;
					lineFailX = lineSx;
					lineFailZ = lineSz;
					nextScoutLook = OrderClock.ms(p.level()) + RETRY_MS;
					Exchange.emit("flight", "action", "line again later", "s", s, "from_takeoff", Math.round(fromTakeoff), "far", Math.round(far),
						"out", Math.round(lineOut), "cut", lineCut == null ? "" : lineCut, "tries", lineTries, "of", FlyLine.TRIES);
				}
				// a line that got going and saw nothing gives the order up: home to the bed (Obtain takes the reason)
				String bands = Alto.lineBands();
				String gaveUp = FlyLine.giveUp(lineStop, going || FlyLine.spent(again, lineTries), found != null, scoutFor, lineHx, lineHz, far, bands, leg >= legs.size() - 1);
				// (village_line) a line for a village's hay gives nothing up: the walk goes on from here
				if (gaveUp != null && Alto.walksOn(scoutWhere)) {
					Exchange.emit("flight", "action", "line walks on", "why", gaveUp, "for", scoutFor, "far", Math.round(far),
						"heading", FlyLine.compass(lineHx, lineHz), "bands", bands, "bed", Math.round(across(p)), "rockets", Glide.rockets(p));
					gaveUp = null;
				}
				// (fly_second_line) the first such line turns the order home for its second line instead
				boolean second = gaveUp != null && firstLine.isEmpty() && Alto.flySecondLineOn();
				if (second) {
					firstLine = gaveUp;
					secondDue = gaveUp;
					firstWant = scoutWhere;
					firstFor = scoutFor;
					firstSx = lineSx;
					firstSz = lineSz;
					double bedAcross = across(p);
					Exchange.emit("flight", "action", "line turns home", "why", gaveUp, "for", scoutFor, "far", Math.round(far),
						"heading", FlyLine.compass(lineHx, lineHz), "bands", bands, "bed", Math.round(bedAcross), "rockets", Glide.rockets(p),
						"reserve", reserve(bedAcross), "home_by_air", FlyLine.homeByAir(Glide.rockets(p), bedAcross), "then", "the second line");
				} else if (gaveUp != null) {
					lineGaveUp = FlyLine.bothLines(firstLine, gaveUp);
					double bedAcross = across(p);
					Exchange.emit("flight", "action", "line gives up", "why", lineGaveUp, "line", firstLine.isEmpty() ? 1 : 2, "for", scoutFor, "far", Math.round(far),
						"heading", FlyLine.compass(lineHx, lineHz), "bands", bands, "bed", Math.round(bedAcross), "rockets", Glide.rockets(p),
						"reserve", reserve(bedAcross), "home_by_air", FlyLine.homeByAir(Glide.rockets(p), bedAcross));
				}
			} else Exchange.emit("flight", "action", "scout landed", "why", why == null ? "the flight ended" : why, "found", found != null,
				"dist", found == null ? -1 : Math.round(Math.hypot(found.getX() + 0.5 - p.getX(), found.getZ() + 0.5 - p.getZ())),
				"bed", Math.round(across(p)), "s", s, "rockets", Glide.rockets(p), "wet", p.isInLiquid());
			to(Phase.STILL_BACK);
			return;
		}
		double left = Math.round(across(p) * 10) / 10.0;
		if ("landed".equals(why) && !p.isInLiquid()) {
			Exchange.emit("flight", "action", "home landed", "dist", left, "s", s);
		} else {
			Exchange.emit("flight", "action", "home failed", "why", why == null ? "the flight ended" : why, "dist", left, "s", s);
			retryLater(p);
		}
		to(Phase.STILL_BACK);
	}

	/**
	 * (fly_scout) Once a second in the air: the loaded chunks looked over for the block in its biome (seen: the flight goes
	 * there and lands by it); else the next leg once near this one's point; down on the spot when the rockets reach the way
	 * home's, at dusk, in thunder, or with the legs flown.
	 */
	private static void scoutLook(LocalPlayer p) {
		if (found != null || scoutStopping) return;
		Level level = p.level();
		BlockPos sign = Alto.biomeSign(level, scoutWhere, p.getX(), p.getZ(), 0);
		if (sign != null) {
			found = sign;
			Glide.retarget(Vec3.atBottomCenterOf(sign.above()));
			Exchange.emit("flight", "action", line ? "line saw" : "scout saw", "for", scoutFor, "block", AfkHelperClient.itemId(new ItemStack(level.getBlockState(sign).getBlock().asItem())),
				"at", where(sign), "dist", Math.round(Math.hypot(sign.getX() + 0.5 - p.getX(), sign.getZ() + 0.5 - p.getZ())), "leg", leg + 1);
			return;
		}
		if (line) { lineLook(p); return; }
		String stop = null;
		if (Glide.rockets(p) <= reserve(across(p))) stop = "rockets kept for the way home";
		else if (!dayToStay(level.getOverworldClockTime())) stop = "dusk";
		else if (level.isThundering()) stop = "thunder";
		else {
			Vec3 pt = legs.get(leg);
			if (Math.hypot(pt.x - p.getX(), pt.z - p.getZ()) < SCOUT_TURN) {
				if (++leg >= legs.size()) stop = "the legs flown";
				else Glide.retarget(legs.get(leg));
			}
		}
		if (stop == null) return;
		Exchange.emit("flight", "action", "scout ends", "why", stop, "leg", leg + 1, "bed", Math.round(across(p)), "rockets", Glide.rockets(p));
		scoutStopping = true;
		Glide.stop("scout: " + stop);
	}

	/**
	 * (fly_line) Once a second in the air on the line, the block not seen: the loaded distance ahead logged; on the out leg,
	 * the rockets no longer covering the rest as planned end it here (FlyLine.rocketCheck; the side shift and the back leg
	 * from here), and so does SEA_RUN of ocean under and ahead where the rest of the line no longer fits (FlyLine.restFits),
	 * else the sea is crossed; the next leg once near this one's point; down on the spot when the rockets reach what the way
	 * home needs (rocketCheck), at dusk, in thunder, or with the legs flown.
	 */
	private static void lineLook(LocalPlayer p) {
		Level level = p.level();
		double u = FlyLine.along(p.getX(), p.getZ(), lineSx, lineSz, lineHx, lineHz), ahead = Glide.loadedAhead();
		lineFar = Math.max(lineFar, u);
		// the flight's ground into the line's bands, for the reason of a give-up
		Alto.lineSample(level, p.getX(), p.getZ(), LINE_SAMPLE_R);
		Exchange.emit("flight", "action", "line look", "leg", leg + 1, "u", Math.round(u), "ahead", Double.isNaN(ahead) ? -1 : Math.round(ahead),
			"y", Math.round(p.getY()), "held", Glide.rocketHeld());
		String stop = null;
		long dayTime = level.getOverworldClockTime();
		int rockets = Glide.rockets(p);
		Vec3 last = legs.get(legs.size() - 1);
		double needOut = FlyLine.need(u, lineOut, lineSx, lineSz, lineHx, lineHz, lineBedX, lineBedZ);
		FlyLine.Rockets r = FlyLine.rocketCheck(rockets, leg, needOut, FlyLine.need(u, Math.max(0, u), lineSx, lineSz, lineHx, lineHz, lineBedX, lineBedZ),
			reserve(Math.hypot(last.x - lineBedX, last.z - lineBedZ)));
		if (r == FlyLine.Rockets.DOWN) stop = "rockets kept for the way home";
		else if (!dayToStay(dayTime)) stop = FlyLine.CUT_DUSK;
		else if (level.isThundering()) stop = "thunder";
		else if (r == FlyLine.Rockets.TURN) {
			// burnt more than the plan's margin: the out leg ends here, and the rest still fits
			turnHere(u, FlyLine.CUT_ROCKETS);
			Exchange.emit("flight", "action", "line turns", "why", "rockets", "u", Math.round(u), "out", Math.round(lineOut),
				"to", where(BlockPos.containing(legs.get(1))), "bed", Math.round(across(p)), "rockets", rockets, "need", Math.round(needOut));
			return;
		} else if (leg == 0 && seaAhead(level, p, u)) {
			if (!FlyLine.restFits(rockets, u, lineOut, lineSx, lineSz, lineHx, lineHz, lineBedX, lineBedZ, FlyLine.secondsLeft(dayTime))) {
				turnHere(u, FlyLine.CUT_SEA);
				Exchange.emit("flight", "action", "line sea", "u", Math.round(u), "to", where(BlockPos.containing(legs.get(1))),
					"bed", Math.round(across(p)), "rockets", rockets);
				return;
			}
			// the rest of the line fits: across the sea, the out leg as planned
			if (!seaCrossing) Exchange.emit("flight", "action", "line sea crossing", "u", Math.round(u), "out", Math.round(lineOut),
				"bed", Math.round(across(p)), "rockets", Glide.rockets(p));
			seaCrossing = true;
		} else if (leg == 0) seaCrossing = false;
		if (stop == null) {
			Vec3 pt = legs.get(leg);
			if (Math.hypot(pt.x - p.getX(), pt.z - p.getZ()) < SCOUT_TURN) {
				if (++leg >= legs.size()) stop = FlyLine.LEGS_FLOWN;
				else {
					Glide.retarget(legs.get(leg));
					if (leg == legs.size() - 1) Exchange.emit("flight", "action", "line back", "u", Math.round(u), "to", where(BlockPos.containing(legs.get(leg))),
						"bed", Math.round(across(p)), "rockets", Glide.rockets(p));
				}
			}
		}
		if (stop == null) return;
		// down on the out leg: it ends here, short of its planned end
		if (leg == 0 && lineCut == null) lineCut = r == FlyLine.Rockets.DOWN ? FlyLine.CUT_ROCKETS : stop;
		Exchange.emit("flight", "action", "line nothing found", "why", stop, "leg", leg + 1, "u", Math.round(u), "bed", Math.round(across(p)),
			"rockets", Glide.rockets(p), "far", Math.round(lineFar), "cut", lineCut == null ? "" : lineCut);
		lineStop = stop;
		scoutStopping = true;
		Glide.stop("line: " + stop);
	}

	/**
	 * (fly_line) The out leg ends here, {@code u} along the heading, for {@code cut} (FlyLine.CUT_ROCKETS or CUT_SEA): the
	 * side shift from here, and the back leg on the parallel line.
	 */
	private static void turnHere(double u, String cut) {
		lineCut = cut;
		List<double[]> q = FlyLine.legs(lineSx, lineSz, lineHx, lineHz, lineBedX, lineBedZ, Math.max(0, u));
		double y = legs.get(0).y;
		legs = List.of(legs.get(0), new Vec3(q.get(1)[0], y, q.get(1)[1]), new Vec3(q.get(2)[0], y, q.get(2)[1]));
		leg = 1;
		Glide.retarget(legs.get(1));
	}

	/**
	 * (fly_line) On the out leg: the ocean under the buddy since oceanSince along the heading, and the loaded columns ahead
	 * along it every SEA_STEP while they are ocean (the surface biome); FlyLine.sea decides.
	 */
	private static boolean seaAhead(Level level, LocalPlayer p, double u) {
		boolean under = Alto.oceanAt(level, (int) Math.floor(p.getX()), (int) Math.floor(p.getZ()));
		if (!under) oceanSince = Double.NaN;
		else if (Double.isNaN(oceanSince)) oceanSince = u;
		double behind = under ? u - oceanSince : 0, ahead = 0;
		boolean land = false;
		for (int d = FlyLine.SEA_STEP; d <= FlyLine.SEA_AHEAD; d += FlyLine.SEA_STEP) {
			int x = (int) Math.floor(p.getX() + lineHx * d), z = (int) Math.floor(p.getZ() + lineHz * d);
			if (!Glide.loaded(level, x, z)) break;
			if (!Alto.oceanAt(level, x, z)) { land = true; break; }
			ahead = d;
		}
		return FlyLine.sea(behind, ahead, land);
	}

	/**
	 * (fly_line) After the line's flight, every key let go until the buddy stands or swims (FlyLine.grounded), at most
	 * FlyLine.GROUND_MAX ticks: only then does the autopilot get the keys back, so nothing is mined in the air.
	 */
	private static void ground(Minecraft mc, LocalPlayer p) {
		var o = mc.options;
		for (var k : new net.minecraft.client.KeyMapping[] { o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keySprint, o.keyShift, o.keyAttack, o.keyUse })
			HeldKeys.set(k, false);
		boolean grounded = FlyLine.grounded(p.onGround(), p.isInLiquid());
		if (!grounded && phaseTicks <= FlyLine.GROUND_MAX) return;
		Exchange.emit("flight", "action", "line ground", "ground", grounded, "s", Math.round(phaseTicks / 20.0 * 10) / 10.0);
		to(Phase.IDLE);
	}

	/** The flight is over: idle, but after the line's flight first standing on the ground (ground). */
	private static void idle(LocalPlayer p) {
		to(line && !FlyLine.grounded(p.onGround(), p.isInLiquid()) ? Phase.GROUND : Phase.IDLE);
	}

	/** Standing still for the swap back; hurt or with a monster near, the swap is left to Stash.wearBest and the walk goes on. */
	private static void stillBack(Minecraft mc, LocalPlayer p) {
		if (!LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST) || chestplate(p) < 0) {
			// no elytra worn, or no chestplate to put on: nothing to swap
			idle(p);
			return;
		}
		String d = danger(p);
		if (d != null) { backLeft(mc, p, d); return; }
		if (standStill(mc, p)) {
			openInventory(mc, p);
			to(Phase.SWAP_BACK);
		} else if (phaseTicks > STILL_MAX) backLeft(mc, p, "could not stand still");
	}

	/** With E open: the chestplate picked up, put on the chest (the elytra comes up on the cursor), the elytra where it lay. */
	private static void swapBack(Minecraft mc, LocalPlayer p) {
		String d = danger(p);
		if (d != null) { backLeft(mc, p, d); return; }
		if (!(Game.openScreen(mc) instanceof InventoryScreen)) { screenOpen = false; backLeft(mc, p, "the inventory closed"); return; }
		if (wait-- > 0) return;
		wait = pause();
		int id = p.inventoryMenu.containerId;
		switch (click) {
			case 0 -> {
				int c = chestplate(p);
				if (c < 0) { backLeft(mc, p, "no chestplate in the bag"); return; }
				from = menuSlot(c);
				Game.click(mc.gameMode, id, from, p);
				click = 1;
			}
			case 1 -> {
				if (p.inventoryMenu.getCarried().isEmpty()) { backLeft(mc, p, "the chestplate was not picked up"); return; }
				Game.click(mc.gameMode, id, CHEST_SLOT, p);
				click = 2;
			}
			case 2 -> {
				if (!p.inventoryMenu.getCarried().isEmpty() && p.inventoryMenu.getSlot(from).getItem().isEmpty()) Game.click(mc.gameMode, id, from, p);
				else wait = 0;
				click = 3;
			}
			default -> {
				closeInventory(mc, p);
				Exchange.emit("flight", "action", "home swap back", "on", AfkHelperClient.itemId(p.getItemBySlot(EquipmentSlot.CHEST)));
				idle(p);
			}
		}
	}

	// ---------- the pieces ----------

	private static void to(Phase next) {
		// the sneak key held to get off a boat goes up with the phase
		if (phase == Phase.ASHORE && next != Phase.ASHORE) HeldKeys.set(Minecraft.getInstance().options.keyShift, false);
		phase = next;
		phaseTicks = 0;
		stillTicks = 0;
		click = 0;
		wait = pause();
		if (next == Phase.IDLE) {
			from = -1; bed = null; mission = Mission.HOME; scoutWhere = null; legs = List.of(); found = null; scoutStopping = false;
			line = false; oceanSince = Double.NaN; seaCrossing = false;
		}
	}

	/** The flight home ends short of its flight or without the landing: the inventory shut, the elytra off again where it went on. */
	private static void fail(Minecraft mc, LocalPlayer p, String why) {
		closeInventory(mc, p);
		Exchange.emit("flight", "action", failed(), "why", why, "phase", phaseName(), "dist", Math.round(across(p)));
		retryLater(p);
		boolean on = LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST);
		to(on && phase != Phase.STILL_ON && phase != Phase.ASHORE ? Phase.STILL_BACK : Phase.IDLE);
	}

	/** The swap back left to Stash.wearBest (the elytra counts for nothing once idle): the inventory shut, the walk on. */
	private static void backLeft(Minecraft mc, LocalPlayer p, String why) {
		closeInventory(mc, p);
		Exchange.emit("flight", "action", "home swap back", "on", AfkHelperClient.itemId(p.getItemBySlot(EquipmentSlot.CHEST)), "why", why);
		idle(p);
	}

	private static void retryLater(LocalPlayer p) {
		nextLook = OrderClock.ms(p.level()) + RETRY_MS;
		nextScoutLook = nextLook;
	}

	/** Hurt, wet, burning, or a monster or creeper within a landing spot's clearances: no inventory open, no swap. */
	private static String danger(LocalPlayer p) {
		if (p.hurtTime > 0) return "hurt";
		if (p.isInLiquid()) return "in water";
		if (p.isOnFire()) return "on fire";
		double[] n = nearest(p);
		if (n[0] < LandingSafety.HOSTILE_CLEAR) return "a monster near";
		if (n[1] < LandingSafety.CREEPER_CLEAR) return "a creeper near";
		return null;
	}

	/** The nearest monster that is no creeper and the nearest creeper within MOB_REACH (neutral ones left out, as Glide's). */
	private static double[] nearest(LocalPlayer p) {
		double hostile = Double.POSITIVE_INFINITY, creeper = Double.POSITIVE_INFINITY;
		for (Monster m : p.level().getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(MOB_REACH), x -> x.isAlive() && !(x instanceof NeutralMob))) {
			double d = m.distanceTo(p);
			if (m instanceof Creeper) creeper = Math.min(creeper, d);
			else hostile = Math.min(hostile, d);
		}
		return new double[] { hostile, creeper };
	}

	/**
	 * Every movement key let go; true once the buddy has stood still on the ground for STILL_TICKS, with no other screen up,
	 * nothing on the cursor and not eating (an item moves only standing still, never while walking).
	 */
	private static boolean standStill(Minecraft mc, LocalPlayer p) {
		var o = mc.options;
		for (var k : new net.minecraft.client.KeyMapping[] { o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keySprint, o.keyShift, o.keyAttack, o.keyUse })
			HeldKeys.set(k, false);
		var screen = Game.openScreen(mc);
		boolean free = screen == null || screen instanceof ChatScreen || screen instanceof PauseScreen;
		boolean still = free && p.onGround() && p.getDeltaMovement().horizontalDistance() < 0.01 && !AfkHelperClient.isEating()
			&& p.containerMenu == p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty();
		stillTicks = still ? stillTicks + 1 : 0;
		return stillTicks >= STILL_TICKS;
	}

	/** E: the inventory screen, as the game opens it. The chat comes back after it, as after a chest (else the pause menu opens). */
	private static void openInventory(Minecraft mc, LocalPlayer p) {
		chatWasOpen = Game.openScreen(mc) instanceof ChatScreen;
		mc.setScreenAndShow(new InventoryScreen(p));
		screenOpen = true;
	}

	/** The inventory shut as the game shuts it (the close sent to the server), when it is still the one opened here. */
	private static void closeInventory(Minecraft mc, LocalPlayer p) {
		if (!screenOpen) return;
		screenOpen = false;
		if (!(Game.openScreen(mc) instanceof InventoryScreen)) return;
		p.closeContainer();
		if (chatWasOpen) mc.setScreenAndShow(new ChatScreen("", false));
	}

	/**
	 * A stack of rockets onto an empty hotbar slot with the inventory open, when the hotbar holds none: the first rocket of
	 * the take-off then needs no click mid-air (Glide's rocketSlot). False when there was nothing to do.
	 */
	private static boolean rocketsToHotbar(Minecraft mc, LocalPlayer p) {
		var inv = p.getInventory();
		int empty = -1;
		for (int i = 0; i < 9; i++) {
			if (Glide.plainRocket(inv.getItem(i))) return false;
			if (empty < 0 && inv.getItem(i).isEmpty()) empty = i;
		}
		if (empty < 0) return false;
		for (int i = 9; i < 36; i++)
			if (Glide.plainRocket(inv.getItem(i))) {
				Game.swapWithHotbar(mc.gameMode, p.inventoryMenu.containerId, i, empty, p);
				return true;
			}
		return false;
	}

	/** The bag's slot of the elytra with the most gliding left, above Glide's landing margin; -1 for none. */
	private static int bestElytra(LocalPlayer p) {
		int best = -1, most = Glide.LOW_ELYTRA;
		for (int i = 0; i < 36; i++) {
			ItemStack st = p.getInventory().getItem(i);
			if (!LivingEntity.canGlideUsing(st, EquipmentSlot.CHEST)) continue;
			int left = st.getMaxDamage() - st.getDamageValue();
			if (left > most) { most = left; best = i; }
		}
		return best;
	}

	/** The gliding left of the best elytra worn or in the bag. */
	private static int elytraLeft(LocalPlayer p) {
		int e = bestElytra(p);
		ItemStack st = e < 0 ? ItemStack.EMPTY : p.getInventory().getItem(e);
		return Math.max(Glide.elytraLeft(p), st.isEmpty() ? 0 : st.getMaxDamage() - st.getDamageValue());
	}

	private static boolean fitElytraWorn(LocalPlayer p) {
		return LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST) && Glide.elytraLeft(p) > Glide.LOW_ELYTRA;
	}

	/** The bag's slot of the best chestplate (no elytra), -1 for none. */
	private static int chestplate(LocalPlayer p) {
		int best = -1;
		double most = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack st = p.getInventory().getItem(i);
			Equippable e = st.get(DataComponents.EQUIPPABLE);
			if (e == null || e.slot() != EquipmentSlot.CHEST || st.has(DataComponents.GLIDER)) continue;
			double a = Stash.armour(st, EquipmentSlot.CHEST);
			if (a > most) { most = a; best = i; }
		}
		return best;
	}

	/** The inventory's menu slot of a bag slot: the hotbar is 36 to 44 there. */
	private static int menuSlot(int i) { return i < 9 ? 36 + i : i; }

	/** Blocks across from the bed, 0 without one. */
	private static double across(LocalPlayer p) {
		if (bed == null) return 0;
		return Math.hypot(bed.getX() + 0.5 - p.getX(), bed.getZ() + 0.5 - p.getZ());
	}

	/** A player's pause between two clicks, in ticks (150 to 350 ms). */
	private static int pause() { return ThreadLocalRandom.current().nextInt(3, 8); }

	/** The log's word for a flight that failed: a line's, a scout's or the way home's. */
	private static String failed() { return mission == Mission.SCOUT ? line ? "line failed" : "scout failed" : "home failed"; }

	private static String phaseName() { return phase.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '); }

	private static String where(BlockPos b) { return b == null ? "" : b.getX() + "," + b.getY() + "," + b.getZ(); }
}
