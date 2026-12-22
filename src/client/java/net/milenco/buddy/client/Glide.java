package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

import com.google.gson.JsonObject;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.milenco.buddy.version.Game;

/**
 * Flying with an elytra in the game: taking off, steering by {@link Flight}'s plan, rockets, landing. It follows the
 * player the buddy follows when that player takes off, without dying of kinetic or fall damage, and flies to a point
 * on {@code {"cmd":"fly","to":[x,y,z]}}. The buddy wears the elytra all the time, so Stash keeps it on (on an order with
 * the autopilot's fly_home only for the flight home: FlyHome).
 * While it flies, following and everything else that steers keeps off the keys (Jobs: GLIDE). Once in the air it never lets
 * go of the keys until the buddy stands on the ground: a stop or a lost target only makes it land.
 */
final class Glide {
	private Glide() {}

	private enum Mode { OFF, WADE, WALK, TAKEOFF, FLY, LAND, ARRIVE }

	private static Mode mode = Mode.OFF;
	/** Fly to this point and land there, or (null) follow Follow's player. */
	private static Vec3 point;
	private static Vec3 landAt;
	private static int ticks, jumpPhase, jumpTries, rocketLeft, rocketCooldown, restoreSlot = -1, fireAt, rocketFull;
	/** The last shot's rocket was seen at the buddy (rocketSeen): its pull began then. */
	private static boolean rocketShotSeen;
	/** The tick of the last shot (-1: none this flight), its rocket's shortest life in ticks (the game draws 10 a flight
	 * duration plus 10, and up to 11 more), the ticks the rocket took to show at the buddy (-1: not yet) and the ticks it was
	 * seen pulling; the next shot's event carries the last two. */
	private static int shotAt = -1, shotMinLife, shotLate = -1, shotPull;
	/** The shot came with room for the look aside (RocketAside): at cruise height (SHOT_HIGH), or lower with a clear way there. */
	private static boolean shotAside;
	/** The height above the ground at the last shot; with shotAside in the shot's own event. */
	private static int shotAbove = -1;
	/** The tick the look went aside for a shot still to come (RocketAside.LEAD), -1 for none. */
	private static int leadAt = -1;
	/** Ticks of the last shot's hold with the look where a rocket bursts (RocketAside); with the next shot's event. */
	private static int shotInside;
	/**
	 * A glide into a wall (the server's fly-into-wall, armour no help): no rocket for WALL_HOLD ticks, and one within
	 * WALL_TAKEOFF ticks of the take-off ends the flight (stop: down where it is). On 15 Dec 2026 a take-off from a snowy slope
	 * among spruce flew into the slope, 7.3, 2.5 and 2.9, and a second rocket two seconds on drove it in again, 6.9 and 1.5:
	 * dead in 3 s from 20 (realfort-tweedelijn.B r77).
	 */
	static final int WALL_HOLD = 40, WALL_TAKEOFF = 60;
	private static int noRocketUntil;
	private static boolean fireRocket;
	private static Flight.Plan plan;
	private static Vec3 targetLast, targetVel = Vec3.ZERO;
	private static int targetGroundTicks, targetUnseen;
	private static float hpAtStart;
	private static double predictedX = Double.NaN, predictedZ, predictedY, maxErr;
	/** The take-off's look up (Flight.takeoffPitch), and the least height to cruise at toward the point (NaN: not yet worked out). */
	private static double climbPitch = Flight.CLIMBS[0], cruiseFloor = Double.NaN;
	/** This flight walked out to open ground once already. */
	private static boolean walked;
	/** The tick the take-off began and the one the glide began; where the buddy stood to jump. */
	private static int takeoffAt, airborneAt;
	private static double standX, standZ;
	/** The take-off was tried again once already (a glide that ended at once by its stand). */
	private static boolean retried;
	/** A flight to a point by command: after a landing short of it, the last blocks on foot. */
	private static boolean walkIn;
	/** This landing comes down the quick way (LandingSafety.quick), and took a new spot already (LandingSafety.mayRepick). */
	private static boolean quickLanding, repicked;
	/** A flight to a point (by command, or an escape): after its landing the guard watches for a reason to get away. */
	private static boolean guardAfter;
	/**
	 * (fly_line) The flight flies an order's line (FlyHome, FlyLine): an unloaded column ahead counts as high ground for the
	 * cruise, and no rocket goes off while too little ahead is loaded (rocketHeld: the last plan's).
	 */
	private static boolean lineCruise, rocketHeld;
	/** (fly_line) How far ahead along the way the chunks are loaded (FlyLine.loadedAhead), NaN while not worked out. */
	private static double loadedAhead = Double.NaN;

	static boolean active() { return mode != Mode.OFF; }

	/**
	 * In the air or on the way up: no one else touches the keys, and nothing stops it but a landing. After a landing also
	 * while the guard runs from a threat or holds the look up for a take-off at night.
	 */
	static boolean airborne() { return mode != Mode.OFF || guardSteers; }

	// ---------- switching ----------

	/** {@code {"cmd":"fly","to":[x,y,z]}} flies there and lands, {@code "stop":true} lands here, without either it answers. */
	static void command(JsonObject o) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (o.has("stop") && o.get("stop").getAsBoolean()) { stop("asked"); return; }
		if (o.has("to") && p != null) {
			var a = o.getAsJsonArray("to");
			point = new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
			walkIn = true;
			guardAfter = true;
			start(p, "to a point");
			return;
		}
		status("status", p);
	}

	/**
	 * Off. In the air that is a landing on the spot (never letting go of the keys mid-air: the glide would carry the buddy into
	 * whatever stands ahead); on the ground at once.
	 */
	static void stop(String why) {
		if (mode == Mode.OFF) { disarm(); return; }
		LocalPlayer p = Minecraft.getInstance().player;
		walkIn = false;
		if (mode == Mode.FLY && p != null && p.isAlive() && p.isFallFlying()) {
			if (landAt == null) beginLanding(p, p.position(), 12, why);
			point = landAt == null ? null : landAt;
			mode = Mode.LAND;
			return;
		}
		end(why);
	}

	/** Why the last flight ended (end's reason), null since a flight home began: FlyHome reads how its flight came down. */
	private static String lastEnd;

	static String lastEnd() { return lastEnd; }

	/**
	 * (fly_home) A flight home to the base's bed for an order (FlyHome): a flight to a point, without the swim ashore or the
	 * walk out to open ground (the order took off only from a dry, open spot, and walks on where there is none), without the
	 * walk of the last blocks (the order's walk home to the bed does them after the landing) and without the guard after the
	 * landing (the order's own defences take over). False, with "cannot" said, when the buddy cannot take off.
	 */
	static boolean flyHome(LocalPlayer p, Vec3 to) {
		if (mode != Mode.OFF || p.isInWater()) return false;
		lastEnd = null;
		point = to;
		walkIn = false;
		guardAfter = false;
		if (!start(p, "home")) { point = null; return false; }
		// the walk out counts as made: a take-off with no room to climb ends "no room above"
		walked = true;
		return true;
	}

	/**
	 * (fly_scout) The flight to a point under way goes on to another point: the next leg of a scouting flight, or where it saw
	 * what it looks for. False when no flight to a point is in the air (a landing already begun keeps its spot).
	 */
	static boolean retarget(Vec3 to) {
		if (mode != Mode.FLY || point == null || to == null) return false;
		point = to;
		cruiseFloor = Double.NaN;
		return true;
	}

	/** (fly_line) The flight under way flies an order's line: set after the take-off began (flyHome), off at the flight's end. */
	static void lineCruise(boolean on) {
		lineCruise = on;
		loadedAhead = Double.NaN;
		rocketHeld = false;
	}

	/** (fly_line) The loaded distance ahead last measured (NaN for none), and whether the last plan held its rocket. */
	static double loadedAhead() { return loadedAhead; }

	static boolean rocketHeld() { return rocketHeld; }

	/** (fly_home) The take-off here toward {@code to} has room to climb (climb, with roomAbove): the spot is open enough to fly from. */
	static boolean canClimbToward(LocalPlayer p, Vec3 to) {
		if (Flight.wallHolds(Math.hypot(p.getX() - wallX, p.getZ() - wallZ), p.level().getGameTime() - wallAt, p.getHealth())) return false;
		return !Double.isNaN(climb(p, (float) Flight.yawTo(p.getX(), p.getZ(), to.x, to.z)));
	}

	private static void end(String why) {
		lastEnd = why;
		LocalPlayer p = Minecraft.getInstance().player;
		Exchange.emit("flight", "action", "done", "reason", why, "sec", ticks / 20, "hp", p == null ? 0 : Math.round(p.getHealth()),
			"hp_lost", p == null ? 0 : Math.round(hpAtStart - p.getHealth()));
		mode = Mode.OFF;
		point = null; landAt = null; plan = null; fireRocket = false; rocketLeft = 0; rocketShotSeen = false; shotAt = -1; leadAt = -1; shotLate = -1; shotPull = 0;
		targetLast = null; targetVel = Vec3.ZERO; targetGroundTicks = 0; targetUnseen = 0; predictedX = Double.NaN; maxErr = 0;
		cruiseFloor = Double.NaN; walked = false; retried = false; walkIn = false; quickLanding = false; repicked = false; guardAfter = false;
		noRocketUntil = 0;
		lineCruise = false; rocketHeld = false; loadedAhead = Double.NaN;
		Minecraft mc = Minecraft.getInstance();
		HeldKeys.set(mc.options.keyJump, false);
	}

	private static boolean start(LocalPlayer p, String why) {
		disarm();
		if (wadeFirst(p, why)) return true;
		String no = cannotFly(p);
		if (no != null) { Exchange.emit("flight", "action", "cannot", "reason", no); return false; }
		mode = p.isFallFlying() ? Mode.FLY : Mode.TAKEOFF;
		ticks = 0; jumpPhase = 0; jumpTries = 0; landAt = null; hpAtStart = p.getHealth();
		climbPitch = Flight.CLIMBS[0]; flightWhy = why;
		takeoffAt = 0; airborneAt = 0; standX = p.getX(); standZ = p.getZ();
		// the jump is the take-off's own: a key held from before (the swim up for air) made the buddy hop, and the glide began
		// on the way down of a hop with the look still flat (1 Dec 2026)
		HeldKeys.set(Minecraft.getInstance().options.keyJump, false);
		Exchange.emit("flight", "action", "start", "reason", why, "rockets", rockets(p), "elytra", elytraLeft(p), "goal", point == null ? Follow.target() : where(point));
		return true;
	}

	// ---------- out of the water first ----------

	/** How far a flight asked in water looks for dry ground to take off from, and how long the swim there may take. */
	// (1 Dec 2026: 64, from 32: a landing over the sea picks a dry shore up to DRY_FAR off, and a miss of it into the water must
	// still reach that shore; the swim may take 90 s)
	private static final int WADE_REACH = 64, WADE_TICKS = 1800;
	/** Where the swim ashore or the walk out goes. */
	private static Vec3 shore;
	/** Why the flight was asked, for its take-off after the swim or the walk. */
	private static String flightWhy;

	/**
	 * A flight asked while the buddy is in water (the last landing came down in a lake): as a player does, out onto the
	 * nearest dry ground first and up from there, since there is no take-off from water (cannotFly). Only with the elytra on,
	 * whole enough, and rockets in the bag; false when that or a dry spot within WADE_REACH is missing (the flight then says
	 * why it cannot). Two of four test flights landed in a lake and could not fly back (29 Nov 2026).
	 */
	private static boolean wadeFirst(LocalPlayer p, String why) {
		// (1 Dec 2026) the glide may still be on: in deep water the server keeps it until the buddy stands on the bottom, and
		// swimming works through it (LivingEntity.travel takes the fluid first). With the glide as a bar, four flight drills
		// that came down in deep water by a shore sank and gave up "cannot fly" (vlieg5, look 251)
		if (!p.isInWater() || p.isPassenger() || !Bari.present()) return false;
		if (!LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST) || elytraLeft(p) < LOW_ELYTRA
			|| rockets(p) == 0) return false;
		Vec3 dry = spots(p.level(), p.position(), WADE_REACH, false, null)[0];
		if (dry == null) return false;
		shore = dry;
		flightWhy = why;
		mode = Mode.WADE;
		ticks = 0;
		hpAtStart = p.getHealth();
		Exchange.emit("flight", "action", "wade", "reason", why, "shore", where(dry));
		return true;
	}

	/** The swim to the shore; once standing dry, the take-off as asked. */
	private static void wade(LocalPlayer p) {
		if (!p.isInWater() && p.onGround()) {
			Bari.stop();
			mode = Mode.OFF;
			if (!start(p, flightWhy)) end("cannot fly ashore");
			return;
		}
		if (ticks > WADE_TICKS) { Bari.stop(); end("no way out of the water"); return; }
		Bari.goTo(shore, 1);
	}

	// ---------- out from under a roof first ----------

	/** How far a take-off with no room to climb looks for open ground; the walk there may take as long as a swim ashore. */
	private static final int OPEN_REACH = 24;

	/**
	 * No room to climb here (leaves overhead, an overhang, a cave's roof): as a player does, a short walk out to the nearest
	 * open ground with the sky above it, and the take-off from there, the way the swim ashore does it for water. Once a
	 * flight; false when that walk was made already or no such ground is in reach. On 29 Nov 2026 a flight back from a
	 * landing in a jungle failed twice for leaves four blocks up, with a clearing two blocks away.
	 */
	private static boolean walkOut(LocalPlayer p) {
		if (walked || !Bari.present() || p.isInWater()) return false;
		Vec3 open = spots(p.level(), p.position(), OPEN_REACH, true, null)[0];
		if (open == null) return false;
		walked = true;
		shore = open;
		mode = Mode.WALK;
		ticks = 0;
		HeldKeys.set(Minecraft.getInstance().options.keyJump, false);
		Exchange.emit("flight", "action", "walk out", "reason", "no room above", "spot", where(open));
		return true;
	}

	/** The walk out; standing with room to climb (on the way or on the spot), the take-off as asked. */
	private static void walk(LocalPlayer p) {
		boolean there = Math.hypot(shore.x - p.getX(), shore.z - p.getZ()) < 0.8 && Math.abs(shore.y - p.getY()) < 1.5;
		if (p.onGround() && !p.isInWater() && (there || !Double.isNaN(climb(p, takeoffYaw(p))))) {
			Bari.stop();
			mode = Mode.OFF;
			if (!start(p, flightWhy)) end("cannot fly from open ground");
			return;
		}
		if (ticks > WADE_TICKS) { Bari.stop(); end("no room above"); return; }
		Bari.goTo(shore, 0);
	}

	/** Why the buddy cannot take off now, or null. */
	private static String cannotFly(LocalPlayer p) {
		if (!LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST)) return "no elytra on";
		if (elytraLeft(p) < LOW_ELYTRA) return "elytra nearly broken";
		if (p.isInLiquid() || p.isPassenger()) return "in water or riding";
		if (!p.isFallFlying() && p.onGround() && rockets(p) == 0) return "no rockets";
		return null;
	}

	// ---------- the tick ----------

	/** Start of the tick, where vanilla uses an item: a rocket, and the slot back after it. */
	static void startTick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null) return;
		if (restoreSlot >= 0) { p.getInventory().setSelectedSlot(restoreSlot); restoreSlot = -1; }
		if (!fireRocket) return;
		fireRocket = false;
		leadAt = -1;
		if (!p.isFallFlying()) return;
		int slot = rocketSlot(p);
		if (slot < 0) return;
		int was = p.getInventory().getSelectedSlot();
		p.getInventory().setSelectedSlot(slot);
		InteractionResult r = mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		if (r.consumesAction()) {
			Game.swingUse(p, InteractionHand.MAIN_HAND);
			Fireworks f = p.getInventory().getItem(slot).get(DataComponents.FIREWORKS);
			int duration = Math.max(1, f == null ? 1 : f.flightDuration());
			rocketLeft = rocketFull = 10 * duration + 5;
			rocketShotSeen = false;
			rocketCooldown = 10;
			Exchange.emit("flight", "action", "rocket", "left", rockets(p) - 1, "late", shotAt < 0 ? -1 : shotLate, "pull", shotAt < 0 ? -1 : shotPull,
				"inside", shotInside, "above", shotAbove, "aside", shotAside, "yaw", Math.round(Mth.wrapDegrees(p.getYRot())), "plan", plan == null ? -999 : Math.round(plan.yaw),
				"x", Math.round(p.getX()), "y", Math.round(p.getY()), "z", Math.round(p.getZ()));
			shotAt = ticks;
			shotMinLife = 10 * (1 + duration);
			shotLate = -1;
			shotPull = 0;
			shotInside = 0;
		}
		if (slot != was) restoreSlot = was;
	}

	/** The tick, after the game moved the buddy: the next look, a rocket, the keys. True while it steers. */
	static boolean tick(Minecraft mc, LocalPlayer p, AfkConfig c) {
		if (p == null) return false;
		if (mode == Mode.OFF) {
			if (guard(p)) return true;
			maybeFollowUp(p);
			return false;
		}
		ticks++;
		if (!p.isAlive()) { end("dead"); return false; }
		if (rocketLeft > 0) rocketLeft--;
		if (rocketCooldown > 0) rocketCooldown--;
		rocketSeen(p);
		trackTarget(p);
		if ((mode == Mode.FLY || mode == Mode.LAND) && p.isFallFlying() && p.horizontalCollision) wallHit(p);
		if (mode == Mode.OFF) return false;
		switch (mode) {
			case WADE -> wade(p);
			case WALK -> walk(p);
			case TAKEOFF -> takeoff(mc, p);
			case FLY, LAND -> fly(mc, p);
			case ARRIVE -> arrive(p);
			default -> { }
		}
		return true;
	}

	/** Following someone who takes off: up after that player. */
	private static void maybeFollowUp(LocalPlayer p) {
		// AFK mode keeps the following still (the respawn after a death used it), so it keeps the flying still too
		if (!Follow.isOn() || Follow.target() == null || !AfkHelperClient.active() || AfkConfig.get().afk) return;
		// not from the pen being farmed, and not while told to stay: a buddy told to stay took off after a gliding owner (0.4.80)
		if (Pen.busy() || Follow.staying()) return;
		Player t = target(p);
		if (t == null || !t.isFallFlying()) return;
		if (p.isPassenger()) return;   // on a seat or a ghast: a take-off there is no take-off (on the ghast it is a fall)
		if (cannotFly(p) != null) return;   // no elytra or no rockets: following on foot, with a /tpa when the player is lost
		point = null;
		start(p, "follows " + t.getGameProfile().name());
	}

	private static void takeoff(Minecraft mc, LocalPlayer p) {
		if (p.isFallFlying()) {
			HeldKeys.set(mc.options.keyJump, false);
			mode = Mode.FLY;
			airborneAt = ticks;
			// up: the plan's first look is steep while it is low; a rocket only along a look that climbs, as one along a flat
			// look drives the buddy into its stand (the plan fires one once the look allows)
			fireRocket = rockets(p) > 0 && p.getXRot() <= climbPitch + Flight.LOOK_SLACK;
			Exchange.emit("flight", "action", "airborne", "y", Math.round(p.getY()), "look", Math.round(p.getXRot()));
			return;
		}
		if (ticks - takeoffAt > 80 || jumpTries > 4) { Exchange.emit("flight", "action", "take-off fails", "attempts", jumpTries); end("take-off fails"); return; }
		if (p.isInLiquid()) { end("in water"); return; }   // a take-off again that slid into the water: no take-off from there
		float yaw = takeoffYaw(p);
		if (jumpPhase == 0 && p.onGround()) {
			// standing: the look that climbs clear of what stands around, toward the goal if it can; none, out to open ground
			climbPitch = climb(p, yaw);
			if (Double.isNaN(climbPitch)) { if (!walkOut(p)) end("no room above"); return; }
		}
		// look up toward where the flight goes, then: jump, let go, and jump again in the air (LocalPlayer starts the glide on a
		// jump pressed while not on the ground)
		turn(p, yaw, (float) climbPitch);
		switch (jumpPhase) {
			case 0 -> {
				// the look up first: the rocket at the glide's start pulls along it, and a take-off with the look still down
				// drove the buddy into the ground at once (29 Nov 2026: "came down" after 0 s, then off the edge into the sea);
				// and from the ground, not from a hop (Flight.takeoffStep)
				switch (Flight.takeoffStep(p.onGround(), Flight.heightAbove(world(p.level()), p.getX(), p.getY(), p.getZ()), p.getXRot(), climbPitch)) {
					case JUMP -> {
						HeldKeys.set(mc.options.keyJump, true); jumpPhase = 1; jumpTries++;
						standX = p.getX(); standZ = p.getZ();
					}
					case GLIDE -> jumpPhase = 2;
					default -> HeldKeys.set(mc.options.keyJump, false);
				}
			}
			case 1 -> { HeldKeys.set(mc.options.keyJump, false); jumpPhase = 2; }
			case 2 -> {
				// a glide that did not start goes back here and presses again: at a hand's pace too (glide_jump_pace)
				if (!p.onGround() && p.getDeltaMovement().y < 0.3) {
					if (!jumpPaceOn() || airJump()) { HeldKeys.set(mc.options.keyJump, true); jumpPhase = 3; }
				} else if (p.onGround()) jumpPhase = 0;
			}
			case 3 -> { HeldKeys.set(mc.options.keyJump, false); jumpPhase = p.onGround() ? 0 : 2; }
			default -> jumpPhase = 0;
		}
	}

	/** The wall time between two jumps pressed in the air (each starts a glide), above the anti-cheat's 110 ms with room for a
	 * slow frame's catch-up ticks, which come bunched and would put two presses a few ticks apart within a few ms. */
	static final long AIR_JUMP_GAP_MS = 250;
	private static long airJumpAt;

	/** (glide_jump_pace, on; a fault fix of 16 Dec 2026) whether a jump in the air presses now: at most one in AIR_JUMP_GAP_MS of
	 * the wall clock, released between. On without the autopilot too: the follow flight uses this. */
	private static boolean airJump() {
		long now = System.currentTimeMillis();
		if (now - airJumpAt < AIR_JUMP_GAP_MS) return false;
		airJumpAt = now;
		return true;
	}

	/** (glide_rocket_aside, on; a fault fix of 19 Dec 2026) the look a little aside just after a shot where the rocket would burst
	 * on the buddy (RocketAside). On without the autopilot too. */
	private static boolean rocketAsideOn() {
		if (!Alto.present()) return true;
		try {
			return adris.altoclef.util.helpers.Tuning.get("glide_rocket_aside", 1) > 0;
		} catch (LinkageError e) {
			return true;
		}
	}

	/** The side the game hangs the buddy's rocket on (Entity.getHandHoldingItemAngle): the main arm's, the other with rockets in
	 * the off hand alone. */
	private static boolean rocketOnTheRight(LocalPlayer p) {
		boolean off = p.getOffhandItem().is(Items.FIREWORK_ROCKET) && !p.getMainHandItem().is(Items.FIREWORK_ROCKET);
		return (p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) != off;
	}

	static boolean jumpPaceOn() {
		if (!Alto.present()) return true;
		try {
			return adris.altoclef.util.helpers.Tuning.get("glide_jump_pace", 1) > 0;
		} catch (LinkageError e) {
			return true;
		}
	}

	/** Toward where the flight goes, or on as the buddy looks. */
	private static float takeoffYaw(LocalPlayer p) {
		Vec3 g = goalPoint(p);
		return g == null ? p.getYRot() : (float) Flight.yawTo(p.getX(), p.getZ(), g.x, g.z);
	}

	/** The take-off's look up from here toward yaw (Flight.takeoffPitch), NaN when the jump or every climb meets a block. */
	private static double climb(LocalPlayer p, float yaw) {
		if (!roomAbove(p)) return Double.NaN;
		return Flight.takeoffPitch(world(p.level()), p.getX(), p.getY(), p.getZ(), yaw, rocketTicks(p));
	}

	private static void fly(Minecraft mc, LocalPlayer p) {
		// in water the server keeps the glide on until the buddy stands on the bottom: water counts as down, and it cost nothing
		if (p.isInLiquid()) { landed(p, mode == Mode.LAND ? "landed in water" : "in water"); return; }
		if (!p.isFallFlying()) {
			// The glide ends on the way down: on a slope or a block's edge a tick before standing. Low over the ground
			// that is the landing; pressing jump there started a new glide at no speed, over and over (18 Oct 2026: 45 s on
			// a mountain). Only high in the air is it the server stopping the glide, and worth starting again.
			if (p.onGround() || Flight.heightAbove(world(p.level()), p.getX(), p.getY(), p.getZ()) < 4) {
				HeldKeys.set(mc.options.keyJump, false);
				if (takeOffAgain(p)) return;
				landed(p, mode == Mode.LAND ? "landed" : "came down");
				return;
			}
			// (glide_jump_pace) a press every other tick sent a glide start every 100 ms, two within the anti-cheat's 110 ms
			// (Vulcan's Elytra F: 8 flags in the last seconds of landings, 13-15 Dec 2026, the glide ended over tree crowns)
			HeldKeys.set(mc.options.keyJump, jumpPaceOn() ? airJump() : (ticks & 1) == 0);
			return;
		}
		HeldKeys.set(mc.options.keyJump, false);
		Level level = p.level();
		if (mode == Mode.FLY) {
			String why = landingReason(p);
			if (why != null) {
				Vec3 near = point != null && why.equals("arrived") ? point : why.equals("landed") && targetLast != null ? targetLast : p.position();
				beginLanding(p, near, why.equals("out of rockets") || why.equals("elytra nearly broken") ? 16 : 8, why);
			}
		} else if (landAt != null && ticks % 10 == 0 && LandingSafety.mayRepick(repicked, p.getY() - landAt.y)) repick(p);
		Flight.Goal goal = goal(p);
		if (goal == null) { goal = new Flight.Goal(p.getX(), p.getY(), p.getZ(), 0, 0, 0, true); }
		// how well the plan's tick matched the game's: the largest difference of the last second shows in the status
		if (!Double.isNaN(predictedX)) maxErr = Math.max(maxErr, Math.sqrt(sq(p.getX() - predictedX) + sq(p.getY() - predictedY) + sq(p.getZ() - predictedZ)));
		Flight.State s = state(p);
		if ((ticks & 1) == 0 || plan == null) {
			// no rocket while landing: it only adds the speed the landing has to lose
			boolean canRocket = rockets(p) > 0 && rocketCooldown == 0 && mode != Mode.LAND;
			double height = canRocket ? Flight.heightAbove(world(level), p.getX(), p.getY(), p.getZ()) : Double.NaN;
			// nor, at cruise height, before the last shot's rocket can have burnt out or while it may still be on its way
			// (shotPending): a glide
			boolean pending = canRocket && shotAt >= 0 && shotPending(ticks - shotAt, rocketShotSeen, shotMinLife, height);
			// (fly_line) no rocket while too little ahead is loaded and the air below is deep enough: a glide while the chunks
			// catch up; a plan that is not safe without the rocket takes it after all, in both cases
			boolean hold = canRocket && !pending && lineCruise && FlyLine.holdRocket(loadedAhead, height);
			plan = Flight.best(world(level), s, goal, canRocket && !hold && !pending, rocketTicks(p));
			if ((hold || pending) && !plan.safe()) {
				plan = Flight.best(world(level), s, goal, true, rocketTicks(p));
				hold = false;
			}
			// the take-off's climb past what stands ahead, held while its rocket pulls: the fan has no look that steep
			if (mode == Mode.FLY && airborneAt > 0)
				plan = Flight.holdClimb(world(level), s, plan, takeoffYaw(p), climbPitch, ticks - airborneAt, rocketTicks(p));
			rocketHeld = hold;
			if (plan.rocket && rocketLeft == 0 && rocketCooldown == 0 && ticks >= noRocketUntil) {
				boolean high = mode == Mode.FLY && height >= SHOT_HIGH;
				// (RocketAside) looking where the rocket would burst on the buddy, the look goes aside first and the shot comes
				// after it; looking elsewhere it is shot at once, the look kept out of there
				boolean room = mode == Mode.FLY && plan.safe() && rocketAsideOn(), aside = high && room;
				if (aside && leadAt < 0) leadAt = RocketAside.shift(p.getYRot(), rocketOnTheRight(p)) != 0 ? ticks : ticks - RocketAside.LEAD;
				if (!aside || ticks - leadAt >= RocketAside.LEAD) {
					fireRocket = true;
					// low over the ground the push is wanted now, so no look ahead of the shot; after it the look goes aside too
					// where the way with it is as clear. it did not, and 40 of the 54 low shots on those courses burst (19 Dec 2026)
					shotAside = aside || room && new Flight.Plan(0, plan.pitch, true, 0, Flight.fly(world(level), s,
						RocketAside.settled(p.getYRot(), plan.yaw, rocketOnTheRight(p)), plan.pitch, true, rocketTicks(p), goal)).safe();
					shotAbove = Double.isNaN(height) ? -1 : (int) height;
				}
			} else leadAt = -1;
			if (!plan.safe() && ticks % 10 == 0) Exchange.emit("flight", "action", "danger", "left_ticks", plan.result.tick, "what", plan.result.event.name().toLowerCase(java.util.Locale.ROOT),
				"x", Math.round(p.getX()), "y", Math.round(p.getY()), "z", Math.round(p.getZ()));
		}
		double yaw = plan.yaw;
		if ((leadAt >= 0 || shotAside && shotAt >= 0) && mode == Mode.FLY && plan.safe() && rocketAsideOn())
			yaw = RocketAside.look(p.getYRot(), plan.yaw, leadAt >= 0 ? ticks - leadAt - RocketAside.LEAD : ticks - shotAt, rocketOnTheRight(p));
		if (shotAt >= 0 && ticks - shotAt < RocketAside.HOLD && RocketAside.shift(yaw, rocketOnTheRight(p)) != 0) shotInside++;
		turn(p, (float) yaw, (float) plan.pitch);
		// where the plan expects the buddy after the next tick, with the look as the turn leaves it
		Flight.State next = s.copy();
		Flight.step(world(level), next, yaw, plan.pitch);
		predictedX = next.x; predictedY = next.y; predictedZ = next.z;
		if (ticks % 20 == 0) {
			Vec3 v = p.getDeltaMovement();
			Exchange.emit("flight", "action", "status", "mode", mode.name().toLowerCase(java.util.Locale.ROOT), "x", Math.round(p.getX()), "y", Math.round(p.getY()), "z", Math.round(p.getZ()),
				"speed", round2(v.horizontalDistance()), "descends", round2(v.y), "look", Math.round(plan.pitch), "room", plan.result.room, "safe", plan.safe(),
				"wrong", round2(maxErr), "rockets", rockets(p), "elytra", elytraLeft(p), "hp", Math.round(p.getHealth()));
			maxErr = 0;
		}
	}

	/** The glide ran into a wall: WALL_HOLD ticks without a rocket; in the take-off's first WALL_TAKEOFF ticks, the flight ends. */
	private static void wallHit(LocalPlayer p) {
		boolean fresh = ticks >= noRocketUntil;
		noRocketUntil = ticks + WALL_HOLD;
		boolean early = mode == Mode.FLY && airborneAt > 0 && ticks - airborneAt <= WALL_TAKEOFF;
		if (fresh || early) Exchange.emit("flight", "action", "wall hit", "after_ticks", airborneAt > 0 ? ticks - airborneAt : -1,
			"hp", Math.round(p.getHealth()), "speed", round2(p.getDeltaMovement().horizontalDistance()), "stops", early,
			"x", Math.round(p.getX()), "y", Math.round(p.getY()), "z", Math.round(p.getZ()));
		if (early) {
			wallX = p.getX();
			wallZ = p.getZ();
			wallAt = p.level().getGameTime();
			stop("hit a wall at the take-off");
		}
	}

	/** Where and when (game time) a take-off last hit a wall: no new one from there (Flight.wallHolds). */
	private static double wallX, wallZ;
	private static long wallAt = Long.MIN_VALUE / 2;

	/** A glide that ended within this many ticks of its start, this near its stand, is a take-off to try again. */
	private static final int RETRY_TICKS = 30, RETRY_REACH = 8;

	/**
	 * The glide ended at once, by the stand it began from: as a player does, once more from the ground. True while that is
	 * under way (still coming down for a tick or two, or the take-off begun again). On 1 Dec 2026 two of 24 flights out ended
	 * "came down" a quarter of a second after the take-off, one of them carried off its platform into the sea.
	 */
	private static boolean takeOffAgain(LocalPlayer p) {
		if (mode != Mode.FLY || retried || ticks - airborneAt > RETRY_TICKS || p.isInLiquid()
				|| Math.hypot(p.getX() - standX, p.getZ() - standZ) > RETRY_REACH || rockets(p) == 0) return false;
		if (!p.onGround()) return true;   // down first (or the glide is back next tick)
		retried = true;
		mode = Mode.TAKEOFF;
		takeoffAt = ticks; jumpPhase = 0; plan = null;
		Exchange.emit("flight", "action", "take-off again", "after_ticks", ticks - airborneAt, "y", Math.round(p.getY()));
		return true;
	}

	// ---------- the last blocks on foot ----------

	/** A landing this near the point is there; one farther, within WALK_REACH, walks the rest, for at most WALK_TICKS. */
	private static final int THERE = 3, WALK_REACH = 64, WALK_TICKS = 900;
	private static Vec3 walkTo;
	private static int walkFrom;
	private static String landedWhy;

	/**
	 * Down after a flight to a point: within THERE blocks across of it that is the end; farther, as a player does, the rest on
	 * foot (or swimming) to the ground at the point, when that is dry ground the buddy has loaded, and then the end. On 1 Dec
	 * 2026 landings from a higher cruise ended 9 to 35 blocks from their point, a third of the flights back off the bed.
	 */
	private static void landed(LocalPlayer p, String why) {
		Vec3 to = walkIn && point != null && Bari.present() ? groundAt(p.level(), point) : null;
		double left = to == null ? 0 : Math.hypot(to.x - p.getX(), to.z - p.getZ());
		if (to == null || left <= THERE || left > WALK_REACH) { down(p, why); return; }
		// no walk at night or with a monster near the buddy or the point (LandingSafety.walkIn): on 1 Dec 2026 a walk from a
		// landing on a crown took the buddy down into five creepers
		boolean dark = Obtain.dark(p);
		List<LandingSafety.Mob> mobs = mobs(p.level(), p.position(), WALK_REACH + (int) LandingSafety.NEAR);
		if (!LandingSafety.walkIn(dark, LandingSafety.nearest(mobs, p.getX(), p.getY(), p.getZ()), LandingSafety.nearest(mobs, to.x, to.y, to.z))) {
			Exchange.emit("flight", "action", "no walk in", "reason", dark ? "dark" : "monsters near", "left", round2(left));
			down(p, why);
			return;
		}
		walkTo = to;
		walkFrom = ticks;
		landedWhy = why;
		mode = Mode.ARRIVE;
		plan = null;
		HeldKeys.set(Minecraft.getInstance().options.keyJump, false);
		Exchange.emit("flight", "action", "walk in", "reason", why, "left", round2(left), "spot", where(to));
	}

	/** The walk to the point after the landing, until near it, out of time, or with no way there. */
	private static void arrive(LocalPlayer p) {
		double left = Math.hypot(walkTo.x - p.getX(), walkTo.z - p.getZ());
		int took = ticks - walkFrom;
		// hit on the way, or a monster close: the flight is over, and the guard after the landing takes the keys
		boolean close = took % 10 == 0 && !LandingSafety.clear(mobs(p.level(), p.position(), (int) LandingSafety.CREEPER_CLEAR), p.getX(), p.getY(), p.getZ());
		if (left <= THERE || took > WALK_TICKS || took > 40 && !Bari.busy() || p.hurtTime > 0 || close) {
			Bari.stop();
			Exchange.emit("flight", "action", "walked in", "left", round2(left), "sec", took / 20);
			down(p, landedWhy);
			return;
		}
		Bari.goTo(walkTo, 2);
	}

	/**
	 * Column (x, z) is in a chunk the client holds. Not Level.hasChunkAt: in 26.3 ClientLevel.hasChunk is a flat true, and an
	 * unloaded column reads as the empty chunk (its top at the world's floor, all air).
	 */
	static boolean loaded(Level level, int x, int z) {
		return level.getChunkSource().hasChunk(x >> 4, z >> 4);
	}

	/** Where to stand at the point: on top of its column (leaves left out), or null where that is water or not loaded. */
	private static Vec3 groundAt(Level level, Vec3 at) {
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		if (!loaded(level, x, z)) return null;
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		if (!level.getBlockState(new BlockPos(x, y - 1, z)).getFluidState().isEmpty()) return null;
		return new Vec3(x + 0.5, y, z + 0.5);
	}

	/** Why to come down now, or null to fly on. */
	private static String landingReason(LocalPlayer p) {
		if (elytraLeft(p) < LOW_ELYTRA) return "elytra nearly broken";
		if (point != null) return Math.hypot(point.x - p.getX(), point.z - p.getZ()) < Flight.ARRIVE ? "arrived" : null;
		if (!Follow.isOn() || Follow.target() == null) return "following off";
		if (targetGroundTicks > 10) return "landed";
		if (targetUnseen > 200) return "lost";
		// out of rockets there is no more climbing or catching up: down while there is still the height to choose where
		if (rockets(p) == 0 && rocketLeft == 0 && (Flight.heightAbove(world(p.level()), p.getX(), p.getY(), p.getZ()) < 25
				|| targetLast != null && targetLast.distanceTo(p.position()) > 80)) return "out of rockets";
		return null;
	}

	// ---------- where to ----------

	private static Player target(LocalPlayer p) {
		String name = Follow.target();
		if (name == null) return null;
		for (Player o : p.level().players()) if (o != p && o.getGameProfile().name().equalsIgnoreCase(name)) return o;
		return null;
	}

	/** The followed player's place and speed, measured here from tick to tick (a remote player's motion is not sent). */
	private static void trackTarget(LocalPlayer p) {
		if (point != null) return;
		Player t = target(p);
		if (t == null) { targetUnseen++; return; }
		targetUnseen = 0;
		Vec3 now = t.position();
		if (targetLast != null) targetVel = targetVel.scale(0.6).add(now.subtract(targetLast).scale(0.4));
		targetLast = now;
		targetGroundTicks = t.isFallFlying() ? 0 : targetGroundTicks + 1;
	}

	private static Vec3 goalPoint(LocalPlayer p) {
		if (point != null) return point;
		return targetLast;
	}

	/** Where the plan flies to: the point, the landing spot, or a place behind and above the followed player. */
	private static Flight.Goal goal(LocalPlayer p) {
		if (mode == Mode.LAND) {
			Vec3 l = landAt != null ? landAt : p.position();
			return Flight.Goal.landing(l.x, l.y, l.z, quickLanding);
		}
		if (point != null) {
			// above the ground ahead, worked out again every half second, and down the glide path into the point
			if (Double.isNaN(cruiseFloor) || ticks % 10 == 0) cruiseFloor = cruiseFloor(p);
			double across = Math.hypot(point.x - p.getX(), point.z - p.getZ());
			return new Flight.Goal(point.x, Flight.cruiseHeight(p.getY(), across, point.y, cruiseFloor), point.z, 0, 0, 0, false, cruiseFloor);
		}
		if (targetLast == null) return null;
		Vec3 v = targetUnseen > 0 ? targetVel.scale(Math.max(0, 1 - targetUnseen / 100.0)) : targetVel;
		double hv = v.horizontalDistance();
		double bx = hv > 0.1 ? -v.x / hv * 7 : 0, bz = hv > 0.1 ? -v.z / hv * 7 : 0;
		Vec3 t = targetLast.add(v.scale(targetUnseen));
		return new Flight.Goal(t.x + bx, t.y + 3, t.z + bz, v.x, v.y * 0.5, v.z, false);
	}

	/**
	 * Flight.cruiseFloor from the heightmaps of the chunks the buddy has; minus infinity when none ahead is loaded. (fly_line)
	 * On an order's line an unloaded column counts as ground FlyLine.UNLOADED_TOP high instead, the loaded distance ahead is
	 * measured with it, and the floor is the line's own (FlyLine.cruiseFloor: the legs' height, down the glide path near the
	 * point).
	 */
	private static double cruiseFloor(LocalPlayer p) {
		Level level = p.level();
		int unloaded = lineCruise ? FlyLine.UNLOADED_TOP : Integer.MIN_VALUE;
		if (lineCruise) loadedAhead = FlyLine.loadedAhead((x, z) -> loaded(level, x, z), p.getX(), p.getZ(), point.x, point.z);
		int f = Flight.cruiseFloor((x, z) -> loaded(level, x, z) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) : unloaded,
			p.getX(), p.getZ(), point.x, point.z);
		double ground = f == Integer.MIN_VALUE ? Double.NEGATIVE_INFINITY : f;
		return lineCruise ? FlyLine.cruiseFloor(ground, Math.hypot(point.x - p.getX(), point.z - p.getZ()), point.y) : ground;
	}

	/**
	 * A place to land near this one: open ground, the nearest in a ring of up to {@code radius}. A block to stand on
	 * that is no leaves, no lava or the like, with the three by three around it free for two blocks up, so that the slow
	 * last metres come down in the open and not into a tree (18 Oct 2026: a landing beside trees hung in a crown for 13 s).
	 * Water counts only when there is no dry spot in the ring: coming down in it costs nothing, but the buddy cannot take
	 * off from water (cannotFly), and a flight drill that landed in a lake twice in four could not fly back (29 Nov 2026).
	 * Null when there is none: then the plan lands where it can.
	 */
	private static Vec3 spotNear(Level level, Vec3 around, int radius, List<LandingSafety.Mob> mobs) {
		// (land_open_sky) only a landing from the air asks for the open sky over the spot's five by five
		boolean openSky = Alto.landOpenSkyOn();
		Vec3[] near = spots(level, around, radius, false, mobs, openSky);
		if (near[0] != null) return near[0];
		if (radius < DRY_REACH) {
			// a lake under the goal: dry ground a little further off before the water
			Vec3 dry = spots(level, around, DRY_REACH, false, mobs, openSky)[0];
			if (dry != null) return dry;
		}
		if (radius < DRY_FAR) {
			// (1 Dec 2026) a sea under the goal: the nearest dry shore further off still beats the water, which nothing takes
			// off from. The five misses of the vlieg4 smoke were points at sea with no dry ground within 32; one scan of the
			// wider square, only when the nearer ones found no dry ground
			Vec3 dry = spots(level, around, DRY_FAR, false, mobs, openSky)[0];
			if (dry != null) return dry;
		}
		if (near[1] != null || mobs.isEmpty()) return near[1];
		// a monster by every spot near (LandingSafety.clear): the one farthest from them
		return farthest(level, around, mobs);
	}

	/** How far round a goal over water the landing looks for dry ground before it comes down in the water. */
	private static final int DRY_REACH = 24;
	/** How far a goal over the sea looks for a dry shore at last, within the drill's 64 for a flight out with a margin. */
	private static final int DRY_FAR = 56;

	/**
	 * The nearest dry spot and the nearest one on water in the ring, either null. Each is the top of its column, so the sky
	 * is open above it; a spot to walk to for a take-off has the sky open over its three by three too. Walking there, a
	 * block up or down counts as two across; flying, height counts little. With {@code mobs}, a spot with a monster or a
	 * creeper near it (LandingSafety.clear) is left out.
	 */
	private static Vec3[] spots(Level level, Vec3 around, int radius, boolean walking, List<LandingSafety.Mob> mobs) {
		return spots(level, around, radius, walking, mobs, false);
	}

	/** spots, and with {@code openSky} (a landing from the air, land_open_sky) only spots with the sky open round them (openOverhead). */
	private static Vec3[] spots(Level level, Vec3 around, int radius, boolean walking, List<LandingSafety.Mob> mobs, boolean openSky) {
		int cx = Mth.floor(around.x), cz = Mth.floor(around.z);
		Vec3 best = null, wet = null;
		double bestD = Double.MAX_VALUE, wetD = Double.MAX_VALUE;
		IntBinaryOperator top = (tx, tz) -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, tx, tz);
		for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
			int x = cx + dx, z = cz + dz;
			int y = standY(level, x, z);
			if (y == Integer.MIN_VALUE) continue;
			if (walking && !skyOver(level, x, y, z)) continue;
			if (openSky && !openOverhead(top, x, y, z)) continue;
			if (mobs != null && !LandingSafety.clear(mobs, x + 0.5, y, z + 0.5)) continue;
			double d = dx * dx + dz * dz + (walking ? sq(y - around.y) * 4 : Math.abs(y - around.y) * 0.5);
			if (level.getBlockState(new BlockPos(x, y - 1, z)).getFluidState().is(FluidTags.WATER)) {
				if (d < wetD) { wetD = d; wet = new Vec3(x + 0.5, y, z + 0.5); }
			} else if (d < bestD) { bestD = d; best = new Vec3(x + 0.5, y, z + 0.5); }
		}
		return new Vec3[] { best, wet };
	}

	/**
	 * (land_open_sky) How far round a spot to land on from the air the sky must be open (a five by five), and how high
	 * the ground in that square may stand above the spot. The slow last metres of a landing circle about a block and a half
	 * wide (0.38 a tick, a whole turn a second); the spot's own three by three is free only two blocks up (open), so a gap
	 * in a jungle's crowns read as open ground, and the circle sank through the leaves at 0.1 to 0.26 a tick with the elytra
	 * open: the anti-cheat's 'Elytra F' twice, in both runs that had it (13 and 15 Dec 2026, cocoa orders).
	 */
	static final int OPEN_SKY_REACH = 2, OPEN_SKY_RISE = 2;

	/**
	 * (land_open_sky) Nothing stands over the square round (x, z) more than OPEN_SKY_RISE above y: a step, a block or a bush
	 * is fine, a crown or an overhang is not. {@code top} gives a column's first air above its highest blocking block (the
	 * MOTION_BLOCKING heightmap, leaves included).
	 */
	static boolean openOverhead(IntBinaryOperator top, int x, int y, int z) {
		for (int dx = -OPEN_SKY_REACH; dx <= OPEN_SKY_REACH; dx++) for (int dz = -OPEN_SKY_REACH; dz <= OPEN_SKY_REACH; dz++)
			if (top.applyAsInt(x + dx, z + dz) > y + OPEN_SKY_RISE) return false;
		return true;
	}

	/**
	 * The height a landing stands at on column (x, z): the top of the column, on a block that is no leaves, no lava or the
	 * like, with the three by three around it free for two blocks up. Integer.MIN_VALUE where that is not so or not loaded.
	 */
	private static int standY(Level level, int x, int z) {
		if (!loaded(level, x, z)) return Integer.MIN_VALUE;
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);   // the first air above the highest blocking block
		BlockState st = level.getBlockState(new BlockPos(x, y - 1, z));
		if (st.getFluidState().is(FluidTags.LAVA) || st.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || st.is(net.minecraft.world.level.block.Blocks.CACTUS)
				|| st.is(net.minecraft.world.level.block.Blocks.CAMPFIRE) || st.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)) return Integer.MIN_VALUE;
		if (st.is(net.minecraft.tags.BlockTags.LEAVES)) return Integer.MIN_VALUE;
		return open(level, x, y, z) ? y : Integer.MIN_VALUE;
	}

	/**
	 * With a monster by every spot near: the spot within LandingSafety.FAR_REACH of {@code around} farthest from the
	 * monsters (LandingSafety.fallback), or null with none at all.
	 */
	private static Vec3 farthest(Level level, Vec3 around, List<LandingSafety.Mob> mobs) {
		int cx = Mth.floor(around.x), cz = Mth.floor(around.z), r = LandingSafety.FAR_REACH;
		Vec3 best = null;
		double bestS = Double.NEGATIVE_INFINITY;
		for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
			if (dx * dx + dz * dz > r * r) continue;
			int x = cx + dx, z = cz + dz, y = standY(level, x, z);
			if (y == Integer.MIN_VALUE) continue;
			double s = LandingSafety.fallback(LandingSafety.nearest(mobs, x + 0.5, y, z + 0.5), Math.sqrt(dx * dx + dz * dz));
			if (s > bestS) { bestS = s; best = new Vec3(x + 0.5, y, z + 0.5); }
		}
		return best;
	}

	// ---------- the monsters around a landing ----------

	/** The monsters the client sees within {@code r} across of {@code around} (and well below it): no neutral ones. */
	private static List<Monster> monsters(Level level, Vec3 around, int r) {
		AABB box = new AABB(around.x - r, around.y - 64, around.z - r, around.x + r, around.y + 32, around.z + r);
		return level.getEntitiesOfClass(Monster.class, box, m -> m.isAlive() && !(m instanceof NeutralMob));
	}

	private static List<LandingSafety.Mob> mobs(Level level, Vec3 around, int r) {
		List<LandingSafety.Mob> out = new ArrayList<>();
		for (Monster m : monsters(level, around, r)) out.add(new LandingSafety.Mob(m.getX(), m.getY(), m.getZ(), m instanceof Creeper));
		return out;
	}

	/**
	 * The landing begins: a spot near {@code near} with no monster by it (spotNear), and the quick way down at night or with
	 * a monster near that spot (LandingSafety.quick).
	 */
	private static void beginLanding(LocalPlayer p, Vec3 near, int radius, String why) {
		Level level = p.level();
		List<LandingSafety.Mob> mobs = mobs(level, near, radius + LandingSafety.FAR_REACH);
		landAt = spotNear(level, near, radius, mobs);
		Vec3 at = landAt != null ? landAt : near;
		double nearest = LandingSafety.nearest(mobs, at.x, at.y, at.z);
		quickLanding = LandingSafety.quick(Obtain.dark(p), nearest);
		repicked = false;
		mode = Mode.LAND;
		Exchange.emit("flight", "action", "landing", "reason", why, "spot", where(landAt), "quick", quickLanding, "monsters", mobs.size(),
			"nearest", Double.isInfinite(nearest) ? -1 : Math.round(nearest));
	}

	/**
	 * The spot no longer clear of monsters (they came as the landing came down): once a landing, while still high enough
	 * (LandingSafety.mayRepick), another spot.
	 */
	private static void repick(LocalPlayer p) {
		Level level = p.level();
		List<LandingSafety.Mob> mobs = mobs(level, landAt, 8 + LandingSafety.FAR_REACH);
		if (LandingSafety.clear(mobs, landAt.x, landAt.y, landAt.z)) return;
		repicked = true;
		Vec3 was = landAt, now = spotNear(level, was, 8, mobs);
		if (now == null || now.equals(was)) return;
		landAt = now;
		if (point == was) point = now;   // a landing on the spot of a stop
		plan = null;
		quickLanding |= LandingSafety.quick(Obtain.dark(p), LandingSafety.nearest(mobs, now.x, now.y, now.z));
		Exchange.emit("flight", "action", "landing moved", "from", where(was), "spot", where(now), "quick", quickLanding);
	}

	// ---------- the guard after a landing ----------

	/**
	 * How long the guard watches after a landing (the next leg or order step comes within seconds), how long a run on foot
	 * lasts and how far it goes, and how far away an escape by air lands when no flight is asked meanwhile.
	 */
	private static final int GUARD_TICKS = 400, RUN_TICKS = 80, RUN_REACH = 16, ESCAPE_REACH = 48;
	private static int guardLeft, runLeft;
	private static boolean guardSteers;
	private static Vec3 runTo;
	private static float holdYaw;
	private static double holdPitch = Double.NaN;

	/** Down after a flight: the end, and the guard after a flight to a point that ended standing dry. */
	private static void down(LocalPlayer p, String why) {
		boolean guard = guardAfter && p.isAlive() && !p.isInLiquid();
		end(why);
		if (guard) { guardLeft = GUARD_TICKS; runLeft = 0; holdPitch = Double.NaN; guardSteers = false; }
	}

	/** The guard off, and its run with it. */
	private static void disarm() {
		if (runLeft > 0) Bari.stop();
		guardLeft = 0; runLeft = 0; guardSteers = false; holdPitch = Double.NaN;
	}

	/**
	 * The idle time after a landing, until the next flight, an order or another job: on a hit, a creeper close with a line
	 * of sight or one swelling near (LandingSafety.trigger), away at once, by air when the take-off has a clear climb, else
	 * on foot; once a landing. At night the look stays up at the take-off's climb meanwhile, so an escape needs no long turn
	 * (the look turns some 12 degrees a tick). True while it has its hands on the keys. On 1 Dec 2026 one buddy stood idle
	 * through zombie hits after a night landing while a creeper closed in, with 59 rockets in the bag.
	 */
	private static boolean guard(LocalPlayer p) {
		guardSteers = false;
		if (guardLeft <= 0) return false;
		if (!p.isAlive() || Obtain.on() || Jobs.anySteering(Jobs.Job.GLIDE)) { disarm(); return false; }
		guardLeft--;
		if (runLeft > 0) {
			if (--runLeft == 0 || Math.hypot(runTo.x - p.getX(), runTo.z - p.getZ()) < 2) {
				Exchange.emit("flight", "action", "ran", "hp", Math.round(p.getHealth()));
				disarm();
				return false;
			}
			Bari.goTo(runTo, 1);
			guardSteers = true;
			return true;
		}
		if (p.isInLiquid() || p.isPassenger()) return false;
		List<LandingSafety.Mob> mobs = new ArrayList<>();
		List<LandingSafety.Seen> seen = new ArrayList<>();
		for (Monster m : monsters(p.level(), p.position(), 24)) {
			boolean creeper = m instanceof Creeper;
			mobs.add(new LandingSafety.Mob(m.getX(), m.getY(), m.getZ(), creeper));
			double d = m.distanceTo(p);
			if (d > LandingSafety.HIT_NEAR) continue;
			boolean swelling = m instanceof Creeper c && (c.getSwellDir() > 0 || c.getSwelling(1f) > 0.05f);
			seen.add(new LandingSafety.Seen(d, m.getY() - p.getY(), creeper, swelling, creeper && d <= LandingSafety.SWELL_NEAR + 1 && p.hasLineOfSight(m)));
		}
		LandingSafety.Trigger why = LandingSafety.trigger(p.hurtTime > 0, seen);
		if (why != LandingSafety.Trigger.NONE) return escape(p, why, mobs);
		if (!Obtain.dark(p) || !p.onGround()) return false;
		if (Double.isNaN(holdPitch) || guardLeft % 10 == 0) {
			double[] a = LandingSafety.away(mobs, p.getX(), p.getZ(), p.getYRot(), ESCAPE_REACH);
			holdYaw = mobs.isEmpty() ? p.getYRot() : (float) Flight.yawTo(p.getX(), p.getZ(), a[0], a[1]);
			holdPitch = climb(p, holdYaw);
		}
		if (Double.isNaN(holdPitch)) return false;
		turn(p, holdYaw, (float) holdPitch);
		guardSteers = true;
		return true;
	}

	/**
	 * Away from the monsters: up through the normal take-off toward a point ESCAPE_REACH away from them when the climb is
	 * clear (a flight asked meanwhile takes over its goal), else a run of RUN_REACH on foot for RUN_TICKS at most.
	 */
	private static boolean escape(LocalPlayer p, LandingSafety.Trigger why, List<LandingSafety.Mob> mobs) {
		guardLeft = 0;   // once a landing
		double[] a = LandingSafety.away(mobs, p.getX(), p.getZ(), p.getYRot(), ESCAPE_REACH);
		Vec3 to = new Vec3(a[0], p.getY(), a[1]);
		boolean canFly = cannotFly(p) == null && rockets(p) > 0;
		double climb = canFly ? climb(p, (float) Flight.yawTo(p.getX(), p.getZ(), to.x, to.z)) : Double.NaN;
		String reason = why.name().toLowerCase(java.util.Locale.ROOT);
		if (LandingSafety.flies(climb, canFly)) {
			Exchange.emit("flight", "action", "escape", "reason", reason, "how", "fly", "to", where(to), "hp", Math.round(p.getHealth()));
			point = to;
			walkIn = false;
			if (start(p, "escape")) { guardAfter = true; return true; }
			point = null;
		}
		if (!Bari.present()) { Exchange.emit("flight", "action", "escape", "reason", reason, "how", "none"); return false; }
		double[] r = LandingSafety.away(mobs, p.getX(), p.getZ(), p.getYRot(), RUN_REACH);
		runTo = new Vec3(r[0], p.getY(), r[1]);
		Exchange.emit("flight", "action", "escape", "reason", reason, "how", "run", "to", where(runTo), "hp", Math.round(p.getHealth()));
		runLeft = RUN_TICKS;
		guardLeft = RUN_TICKS + 1;
		Bari.goTo(runTo, 1);
		guardSteers = true;
		return true;
	}

	/** Nothing above the three by three around (x, z) from y up: a take-off there climbs straight up clear, off the middle too. */
	private static boolean skyOver(Level level, int x, int y, int z) {
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
			if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz) > y) return false;
		return true;
	}

	/** The three by three around (x, z) free of anything solid from y up two blocks. */
	private static boolean open(Level level, int x, int y, int z) {
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 2; dy++) {
			q.set(x + dx, y + dy, z + dz);
			if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return false;
		}
		return true;
	}

	// ---------- the plan's view of the world ----------

	private static final Long2BooleanOpenHashMap cache = new Long2BooleanOpenHashMap();
	private static long cacheTick = -1;

	/** Solid, lava, or not loaded (unknown counts as in the way); water is not: coming down in it costs nothing. */
	private static Flight.World world(Level level) {
		long now = level.getGameTime();
		if (now != cacheTick) { cache.clear(); cacheTick = now; }
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		return new Flight.World() {
			@Override
			public boolean solid(int x, int y, int z) {
				long key = BlockPos.asLong(x, y, z);
				if (cache.containsKey(key)) return cache.get(key);
				boolean solid;
				if (y < level.getMinY()) solid = false;   // the void under the world: falling there is another matter, not a wall
				// never holds (ClientLevel.hasChunk is a flat true), so an unloaded column reads as air, and is left so: as a wall every way
				// past the loaded edge within the horizon would hit, and a line flight's held rocket would be fired after all (not safe)
				else if (!level.hasChunk(x >> 4, z >> 4)) solid = true;
				else {
					pos.set(x, y, z);
					BlockState st = level.getBlockState(pos);
					solid = st.getFluidState().is(FluidTags.LAVA) || !st.getCollisionShape(level, pos).isEmpty();
				}
				cache.put(key, solid);
				return solid;
			}

			@Override
			public boolean floor(int x, int y, int z) {
				if (solid(x, y, z)) return true;
				pos.set(x, y, z);
				return !level.getBlockState(pos).getFluidState().isEmpty();
			}
		};
	}

	private static Flight.State state(LocalPlayer p) {
		Vec3 v = p.getDeltaMovement();
		return new Flight.State(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.getYRot(), p.getXRot(), rocketLeft);
	}

	/** Turn toward the plan's look, as fast as the plan says the mouse turns. */
	private static void turn(LocalPlayer p, float yaw, float pitch) {
		float y = p.getYRot() + (float) Math.max(-Flight.YAW_RATE, Math.min(Flight.YAW_RATE, Mth.wrapDegrees(yaw - p.getYRot())));
		float pt = p.getXRot() + (float) Math.max(-Flight.PITCH_RATE, Math.min(Flight.PITCH_RATE, pitch - p.getXRot()));
		MouseTurn.toward(p, y, pt);
	}

	private static boolean roomAbove(LocalPlayer p) {
		Level l = p.level();
		BlockPos b = p.blockPosition();
		for (int i = 2; i <= 4; i++) if (!l.getBlockState(b.above(i)).getCollisionShape(l, b.above(i)).isEmpty()) return false;
		return true;
	}

	/**
	 * Is the buddy's rocket still pulling? A rocket's time is drawn on the server (10 to 21 ticks for one of flight 1) and the
	 * client never hears it; it hears the end, because the server takes the rocket away when it bursts. So: a rocket at
	 * the buddy means a pull, none means none, and the guess only fills in how long.
	 */
	private static void rocketSeen(LocalPlayer p) {
		boolean pulling = !p.level().getEntitiesOfClass(net.minecraft.world.entity.projectile.FireworkRocketEntity.class, p.getBoundingBox().inflate(3.0)).isEmpty();
		// the pull begins when the client has the rocket (its tick on the client gives the boost), so the guess counts from then,
		// also for a rocket that shows after the guess ran out
		if (pulling && !rocketShotSeen && (rocketLeft > 0 || shotAt >= 0)) {
			rocketShotSeen = true;
			rocketLeft = rocketFull;
			if (shotAt >= 0) shotLate = ticks - shotAt;
		} else if (pulling && rocketLeft == 0) rocketLeft = 3;
		else if (pullOver(pulling, rocketShotSeen, rocketLeft, rocketCooldown)) rocketLeft = 0;
		if (pulling && rocketShotSeen) shotPull++;
	}

	/**
	 * The guessed pull is over (pure, FlightTest): the rocket was seen and is gone (it burst), or none came in the cooldown's
	 * half second after the shot (the shot failed). Before, a rocket not seen three ticks after the shot ended the guess: on a
	 * busy server the rocket came later than that, every shot read as failed, and the buddy fired at the cooldown's pace, a
	 * rocket every half second, 0.046 a block against the plan's 0.019 (three fly lines turned home by the rockets at 700 to
	 * 800 blocks, 10 Dec 2026).
	 */
	static boolean pullOver(boolean pulling, boolean seenSinceShot, int left, int cooldown) {
		return !pulling && left > 0 && (seenSinceShot || cooldown == 0);
	}

	/** Height above the ground from which the next shot waits for the last one (shotPending); below it only the cooldown, as a
	 * climb or a low glide needs its push now. */
	static final int SHOT_HIGH = 24, SHOT_WAIT_LOW = 10, SHOT_WAIT_HIGH = 40;

	/**
	 * Is it too soon for the next shot (pure, GlideRocketTest)? At cruise height the next rocket waits for the last one's
	 * shortest life ({@code minLife}, 20 ticks for a rocket of flight 1), and for one not seen yet up to two seconds: the
	 * guessed pull ends once the rocket is gone from the buddy (pullOver), and on 12 Dec 2026 rockets went from sight within
	 * half a second while the speed stayed at the most a rocket gives, so the buddy fired every half second, burnt rockets
	 * at twice the line's rate and turned home at 500 to 1000 blocks. A glide plan that is not safe takes the rocket after all
	 * (Glide's fly). Below SHOT_HIGH the cooldown alone.
	 */
	static boolean shotPending(int sinceShot, boolean seen, int minLife, double heightAbove) {
		if (!(heightAbove >= SHOT_HIGH)) return sinceShot < SHOT_WAIT_LOW;
		return sinceShot < (seen ? minLife : Math.max(minLife, SHOT_WAIT_HIGH));
	}

	// ---------- what the buddy carries ----------

	/** Below this the elytra has a minute or less of gliding left: down before it breaks. */
	static final int LOW_ELYTRA = 40;

	static int elytraLeft(LocalPlayer p) {
		ItemStack st = p.getItemBySlot(EquipmentSlot.CHEST);
		return st.has(DataComponents.GLIDER) ? st.getMaxDamage() - st.getDamageValue() : 0;
	}

	/** A rocket that only pushes: one with stars explodes on the one who flies it. */
	static boolean plainRocket(ItemStack st) {
		if (!st.is(Items.FIREWORK_ROCKET)) return false;
		Fireworks f = st.get(DataComponents.FIREWORKS);
		return f == null || f.explosions().isEmpty();
	}

	static int rockets(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) { ItemStack st = p.getInventory().getItem(i); if (plainRocket(st)) n += st.getCount(); }
		return n;
	}

	private static int rocketSlot(LocalPlayer p) {
		for (int i = 0; i < 9; i++) if (plainRocket(p.getInventory().getItem(i))) return i;
		// in the backpack: to the hotbar now, fired at the next chance
		AfkHelperClient.toHotbar(p, Minecraft.getInstance(), Glide::plainRocket, java.util.Comparator.comparingInt(ItemStack::getCount), "rocket");
		return -1;
	}

	private static int rocketTicks(LocalPlayer p) {
		for (int i = 0; i < 36; i++) {
			ItemStack st = p.getInventory().getItem(i);
			if (!plainRocket(st)) continue;
			Fireworks f = st.get(DataComponents.FIREWORKS);
			return 10 * Math.max(1, f == null ? 1 : f.flightDuration()) + 5;
		}
		return 15;
	}

	// ---------- the status ----------

	private static void status(String action, LocalPlayer p) {
		Exchange.emit("flight", "action", action, "mode", mode.name().toLowerCase(java.util.Locale.ROOT), "rockets", p == null ? 0 : rockets(p),
			"elytra", p == null ? 0 : elytraLeft(p), "goal", point != null ? where(point) : Follow.target() == null ? "" : Follow.target());
	}

	private static String where(Vec3 v) { return v == null ? "" : Math.round(v.x) + "," + Math.round(v.y) + "," + Math.round(v.z); }

	private static double round2(double v) { return Math.round(v * 100) / 100.0; }

	private static double sq(double v) { return v * v; }
}
