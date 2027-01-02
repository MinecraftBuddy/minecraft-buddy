package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.milenco.buddy.version.Game;

/**
 * Staying alive where an order takes the buddy, on top of what Follow's chain does (a fight, a creeper, fire, air): the
 * night, which AltoClef leaves to its fights and which kills an unarmoured buddy (idle at the spawn, or on the ground
 * without armour, fighting zombies with dirt in its hand). Without iron armour the buddy spends a night in the ground:
 * three down under the open sky and the top shut against the wall, or the open sides of where it stands shut
 * underground, and out again in the morning.
 */
final class ObtainSafe {
	private ObtainSafe() {}

	/** From a little before the dark, when monsters start on the surface, until the light. */
	static boolean night(Level level) {
		if (level.isThundering()) return true;
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		// from before sunset, so that the hole is dug before the first monster stands up (about 13000) and before the drowned
		// come up in the dusk (two trident throws killed it at a furnace on the shore at 12300); until full day, so that the
		// night's skeletons and zombies have burnt: out at dawn it stepped among skeletons, spiders and creepers on a
		// mountain and was shot dead
		return t >= 11500 || t < 1000;
	}

	/**
	 * Armour of iron all over is 15: below it a night outside is not taken. Nor in iron with phantoms coming: past three
	 * days without a bed they come down at night on whoever stands under the open sky, and a night out in iron among them and
	 * the ground's monsters went from full health to dead. A roof keeps them off.
	 */
	static boolean needsShelter(LocalPlayer p) {
		String dim = p.level().dimension().identifier().getPath();
		// deep under the ground the night changes nothing: monsters stand up in the dark there at any hour, and a player
		// mines on through the night (at y 33 it walled itself in for a night for nothing). A step that wants the surface
		// waits down there for the morning (Obtain)
		// (night_route_m34, on since 27 Nov 2026) on the route's last stretch to the nether the night is not taken in any armour: the kit with
		// golden boots counts 15, and the surface work of M3.4 met the night in it (Obtain.routeNightStretch)
		return dim.equals("overworld") && night(p.level()) && (kitArmour(p) < 15 || phantomsDue() || Obtain.routeNightStretch(p)) && !deepUnder(p);
	}

	/** Whether the buddy would dig in for the night that is on now, were it at the surface: under 15 armour, or phantoms due. */
	static boolean nightHoldsOutside(LocalPlayer p) {
		return night(p.level()) && (kitArmour(p) < 15 || phantomsDue());
	}

	/**
	 * The armour as the rules on 15 (iron all over) count it: golden boots, the kit's piece for the piglins worn in place of the
	 * iron ones (steering 202: an iron helmet, chestplate and leggings and golden boots, 14), count as the iron boots they
	 * stand in for. Read as 14, the full kit dug in for every night in the overworld: after a trip home for food from the
	 * nether the buddy spent the night in a hole till morning and the order stood still (heel, 19-20 Nov 2026). A golden
	 * helmet, the piece over good boots since steering 217, is as much armour as an iron one and needs nothing added.
	 */
	static int kitArmour(LocalPlayer p) {
		return kitArmour(p.getArmorValue(), p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET).is(net.minecraft.world.item.Items.GOLDEN_BOOTS));
	}

	/** kitArmour's sum: the armour, and one more for golden boots worn (iron boots are 2, golden 1). */
	static int kitArmour(int armour, boolean goldenBoots) {
		return goldenBoots ? armour + 1 : armour;
	}

	/** From here on the night's first phantoms can come (sky darkness 5, clock 12687 when clear); a bed takes a sleeper from 12523. */
	static final long HOLE_PHANTOMS = 12_680;
	/** And so long the hole still waits for the autopilot to set out to a bed it has found. */
	static final long HOLE_BED = 13_000;

	/**
	 * (The autopilot's night_hole_late, 2 Jan 2027, on) Whether the night's hole still waits: in armour of 15 and more only the
	 * phantoms ask for it, and it began 1100 ticks before they fly, so before any bed takes a sleeper. 94 of 94 holes of three
	 * days were such ones, 20 of them with a usable bed within 48 blocks that the autopilot's night would have slept in; a hole
	 * is 8 minutes, a night in bed seconds, and lying down sets the phantoms' count back even where the night does not pass.
	 */
	static boolean holeWaits(long t, boolean phantomsOnly, float hp, boolean bedTrip, boolean bedFound) {
		if (!phantomsOnly || hp < 16 || t < 11_500) return false;
		return t < HOLE_PHANTOMS || bedTrip || bedFound && t < HOLE_BED;
	}

	/** The server's phantoms come for a player whose time since rest is past three game days (PhantomSpawner). */
	static final int PHANTOM_TICKS = 72_000;

	static boolean phantomsDue() { return Rest.estimate() >= PHANTOM_TICKS; }

	/**
	 * Whether Soprano's night round an order (SleepThroughNightsTask: the evening's bed, the trip to it, the sleep) is slept:
	 * only outside in the overworld. Deep under the ground the night changes nothing and phantoms come only to a player under
	 * the open sky, so a pillar up to a bed there every night was time for nothing. Back outside at night, the bed goes down
	 * at once, which also sets the phantoms' count back.
	 */
	static boolean sopranoSleeps() {
		LocalPlayer p = AfkHelperClient.mc().player;
		// (and not while a nether portal is built: it is the way out of the night, and the night's trip broke the climb to the
		// surface and the search for a spot, attempt 224)
		return p == null || !deepUnder(p) && !Alto.buildingPortal();
	}

	/** In the overworld with no sky overhead and eight blocks or more of ground above. */
	static boolean deepUnder(LocalPlayer p) {
		Level level = p.level();
		if (!level.dimension().equals(Level.OVERWORLD)) return false;
		BlockPos f = p.blockPosition();
		if (level.canSeeSky(f.above())) return false;
		// leaves left out: under a tall tree it counted as deep under the ground, flipped between that and the surface as it
		// moved, and its night's hole started and ended forty times a second
		return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, f.getX(), f.getZ()) - f.getY() >= 8;
	}

	// ---------- fight or flight ----------

	/** What a monster takes off an unarmoured player a second on hard, about (their blows, an arrow a second). */
	static double hits(net.minecraft.world.entity.Entity e) {
		String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
		return switch (id) {
			case "zombie", "husk", "drowned", "zombie_villager" -> 4.5;
			case "skeleton", "stray", "bogged" -> 4;
			case "spider", "cave_spider" -> 3;
			case "enderman" -> 10.5;
			case "zombified_piglin" -> 13;
			case "wither_skeleton" -> 12;
			case "vindicator" -> 19.5;
			case "piglin_brute" -> 19.5;
			case "blaze", "ghast" -> 6;
			case "slime", "magma_cube" -> 4;
			case "witch" -> 6;
			case "pillager" -> 5;
			case "creeper" -> 0;   // its blast is the creeper step's (Follow), not a fight
			default -> 4;
		};
	}

	/**
	 * The monsters that matter now: alive, and coming at the buddy or close. A client is not told what a monster targets
	 * ({@code getTarget} is the server's), but it is told that it is aggressive, which is a melee monster's raised arms
	 * and a shooter's drawn bow: within ten such, a shooter within sixteen (a pillager shot the buddy dead from ten blocks
	 * while this list saw nobody).
	 */
	static List<net.minecraft.world.entity.monster.Monster> foes(LocalPlayer p) {
		List<net.minecraft.world.entity.monster.Monster> out = new ArrayList<>();
		for (var m : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(16, 6, 16))) {
			if (!m.isAlive()) continue;
			double d = m.distanceTo(p);
			boolean shooter = shoots(m);
			boolean at = m.getTarget() == p || d < 4 || m.isAggressive() && d < (shooter ? 16 : 10);
			if (m instanceof net.minecraft.world.entity.monster.Enderman em && !em.isCreepy()) continue;
			if (at && p.hasLineOfSight(m)) out.add(m);
		}
		return out;
	}

	/**
	 * A live blaze within 24 blocks: a blaze fight is on. Blazes are the rods task's own and not in {@link #foes} (a client is
	 * not told that a blaze is aggressive), so with six of them shooting the order saw nobody and made a spare shield in
	 * the middle of them: it stood in the corridor looking for a table and burned to death (the blazeroom drill, 4 Nov 2026).
	 */
	static boolean blazesAbout(LocalPlayer p) {
		return !p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Blaze.class, p.getBoundingBox().inflate(24),
				net.minecraft.world.entity.monster.Blaze::isAlive).isEmpty();
	}

	/**
	 * The hardcore rule against a fight that is lost (AltoClef fights a zombie barehanded: on easy that is fine, on hard
	 * one zombie takes 4.5 a blow): how long its best weapon takes to kill them against how long they take to bring it to
	 * two hearts, its armour counted and their blows halved for the knockback. Outmatched is under twice as quick.
	 */
	static boolean outmatched(LocalPlayer p, List<net.minecraft.world.entity.monster.Monster> foes) {
		if (foes.isEmpty()) return false;
		// three wither skeletons together are a pack: away from them, whatever the sums say (Soprano backs off sixteen blocks
		// from a pack within twelve; one alone in contact is fought)
		int withers = 0;
		for (var m : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.skeleton.WitherSkeleton.class, p.getBoundingBox().inflate(12, 4, 12)))
			if (m.isAlive()) withers++;
		if (withers >= 3) return true;
		double best = Guard.dps(net.minecraft.world.item.ItemStack.EMPTY);
		var in = p.getInventory();
		for (int i = 0; i < 9; i++) best = Math.max(best, Guard.dps(in.getItem(i)));
		double life = 0, dps = 0;
		for (var m : foes) { life += m.getHealth(); dps += hits(m); }
		double armour = Math.min(0.8, p.getArmorValue() * 0.04);
		dps *= (1 - armour) * 0.6;
		double kill = life / Math.max(0.1, best), die = (p.getHealth() - 4) / Math.max(0.1, dps);
		return kill > die / 2;
	}

	static String type(net.minecraft.world.entity.Entity e) {
		return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
	}

	/** What shoots from afar: no fight with them without armour and a shield, and their place is kept away from. */
	static final Set<String> SHOOTERS = Set.of("skeleton", "stray", "bogged", "pillager", "witch", "blaze", "ghast", "breeze");

	/**
	 * A shooter, and a drowned with a trident: it throws for twelve on hard, and two throws from the water killed the
	 * buddy at a furnace on the shore at dusk.
	 */
	static boolean shoots(net.minecraft.world.entity.Entity m) {
		String t = type(m);
		return SHOOTERS.contains(t) || t.equals("drowned") && m instanceof net.minecraft.world.entity.LivingEntity l
			&& l.getMainHandItem().is(net.minecraft.world.item.Items.TRIDENT);
	}

	/** A patrol or an outpost: more than one, and a crossbow each. Seen at all, its place is left alone a long while. */
	static final Set<String> ILLAGERS = Set.of("pillager", "vindicator", "evoker", "ravager", "illusioner");

	// ---------- places to keep away from ----------

	/** A place and until when it is avoided; a search leg, a target to mine or kill and a flight keep 48 blocks off. */
	record Mark(String dim, BlockPos at, long until) {}
	private static final List<Mark> DANGER = new ArrayList<>();
	static final int DANGER_RADIUS = 48;
	private static long nextWatch;

	/**
	 * Twice a second: an illager in sight (a patrol or an outpost) marks its place for twenty minutes unless the buddy has
	 * iron armour and a shield; a shooter that hit it, for ten. AltoClef has no such memory: it went back to the same
	 * skeletons. Without this the buddy fled a pillager patrol and walked back into it on its search for cows.
	 */
	static void watch(LocalPlayer p, long now) {
		if (now < nextWatch) return;
		nextWatch = now + 500;
		boolean armed = kitArmour(p) >= 15 && (p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD));
		String dim = p.level().dimension().identifier().getPath();
		for (var m : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(40, 20, 40))) {
			if (!m.isAlive()) continue;
			String id = type(m);
			if (ILLAGERS.contains(id) && !armed && p.hasLineOfSight(m)) mark(dim, m.blockPosition(), now + 20 * 60_000, id);
			else if (shoots(m) && m.isAggressive() && p.hurtTime > 0 && m.distanceTo(p) < 24) mark(dim, m.blockPosition(), now + 10 * 60_000, id);
		}
	}

	static synchronized void mark(String dim, BlockPos at, long until, String why) {
		long now = System.currentTimeMillis();
		DANGER.removeIf(m -> m.until() < now);
		// one mark for a group: a mark within sixteen is moved here and lasts the longer
		for (int i = 0; i < DANGER.size(); i++) {
			Mark m = DANGER.get(i);
			if (m.dim().equals(dim) && Math.hypot(m.at().getX() - at.getX(), m.at().getZ() - at.getZ()) < 16) {
				DANGER.set(i, new Mark(dim, at.immutable(), Math.max(until, m.until())));
				return;
			}
		}
		DANGER.add(new Mark(dim, at.immutable(), until));
		Exchange.emit("obtain", "action", "danger", "what", why, "x", at.getX(), "y", at.getY(), "z", at.getZ(), "min", (until - now) / 60_000);
	}

	/** Within the radius of a place to keep away from (horizontally: a patrol walks over a cave too). */
	static boolean dangerous(BlockPos q) {
		return danger(q) != null;
	}

	static synchronized BlockPos danger(BlockPos q) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return null;
		String dim = mc.level.dimension().identifier().getPath();
		long now = System.currentTimeMillis();
		for (Mark m : DANGER) {
			if (m.until() < now || !m.dim().equals(dim)) continue;
			if (Math.hypot(m.at().getX() - q.getX(), m.at().getZ() - q.getZ()) < DANGER_RADIUS) return m.at();
		}
		return null;
	}

	static synchronized void forget() { DANGER.clear(); Dry.GAVE_UP.clear(); }

	// ---------- hurt ----------

	/**
	 * Hurt and no fight on: under half health without iron armour, or under a third with it. Then into the ground as at
	 * night, until it has healed (when the food bar lets it), and only then on with the step.
	 */
	static boolean hurt(LocalPlayer p) {
		if (p.isInWater() || p.isInLava() || !p.onGround()) return false;
		float hp = p.getHealth();
		return hp <= (kitArmour(p) >= 15 ? 7 : 10);
	}

	/**
	 * Shot at and better off in the ground than on the run: every foe a shooter, no iron armour and shield, and ground
	 * underfoot to dig into (or no sky overhead). A skeleton shot the buddy dead in four arrows while it fled through
	 * jungle vines: three blocks down is out of its sight in a second or two, a flight over rough ground is not.
	 */
	static boolean duck(LocalPlayer p, List<net.minecraft.world.entity.monster.Monster> foes) {
		// in the air too: the shelter lands first; asked on the ground only, a jump made it run, and two arrows killed it
		if (foes.isEmpty() || p.isInWater()) return false;
		for (var m : foes) if (!shoots(m)) return false;
		// in iron with a shield it fights them, down to seven hearts (Soprano runs from a blaze in sight at 14 health; a
		// blaze fight took it to five)
		if (kitArmour(p) >= 15 && p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD) && p.getHealth() > 14) return false;
		Level level = p.level();
		BlockPos f = p.blockPosition();
		// into the ground, or walled in with blocks it carries: a run in their sight is never the way (on a floor of planks
		// it ran, over an edge, and three arrows and a fall killed it)
		return !level.canSeeSky(f) || Shelter.safeToDig(level, f.below()) || throwaways(p) >= 8;
	}

	/**
	 * Under the ground with blocks to spare and the monsters not at arm's length yet: walled in where it stands, which no
	 * zombie gets through, rather than a flight down a tunnel it would be caught in.
	 */
	static boolean seal(LocalPlayer p, List<net.minecraft.world.entity.monster.Monster> foes) {
		if (foes.isEmpty() || p.isInWater() || underSky(p) || throwaways(p) < 8) return false;
		if (kitArmour(p) >= 15 && p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD)) return false;
		for (var m : foes) if (m.distanceToSqr(p) < 2.5 * 2.5) return false;
		return true;
	}

	/** A shooter at arm's length: a blow is quicker than a wall, and a wall cell it stands in cannot be filled. */
	static boolean shooterClose(LocalPlayer p) {
		for (var m : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(2.5, 1.5, 2.5)))
			if (m.isAlive() && shoots(m) && !(m instanceof net.minecraft.world.entity.monster.Witch)) return true;
		return false;
	}

	/** The sky overhead: no ground above the buddy. */
	static boolean underSky(LocalPlayer p) { return p.level().canSeeSky(p.blockPosition().above()); }

	/**
	 * Room to run: the sky overhead, or an open place round the buddy (a fortress' hall, the nether's open ground), not a
	 * tunnel. Counted as free cells two high within two blocks, of the 25 columns round it.
	 */
	static boolean roomToRun(LocalPlayer p) {
		if (underSky(p)) return true;
		Level level = p.level();
		BlockPos f = p.blockPosition();
		int free = 0;
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
			BlockPos c = f.offset(dx, 0, dz);
			if (level.getBlockState(c).canBeReplaced() && level.getBlockState(c.above()).canBeReplaced() && level.getFluidState(c).isEmpty()) free++;
		}
		return free >= 15;
	}

	/** A monster that is no shooter at arm's length: that is a fight or a flight, no hole. */
	static boolean meleeNear(LocalPlayer p) {
		for (var m : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(3, 2, 3)))
			if (m.isAlive() && !shoots(m) && !(m instanceof net.minecraft.world.entity.monster.Creeper)) return true;
		return false;
	}

	/**
	 * A shooter within 24 blocks, seeing the buddy or not: in the hole none sees it, and out of it they shoot at once (out
	 * after eight seconds, three arrows, 20 to 4.5).
	 */
	static boolean shooterNear(LocalPlayer p) {
		for (var m : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(24, 12, 24)))
			if (m.isAlive() && shoots(m)) return true;
		return false;
	}

	/** The food bar heals the buddy (18 or more) or food in the bag can make it so. */
	static boolean canHeal(LocalPlayer p) {
		if (p.getFoodData().getFoodLevel() >= 18) return true;
		var in = p.getInventory();
		for (int i = 0; i < 36; i++) if (in.getItem(i).has(net.minecraft.core.component.DataComponents.FOOD)) return true;
		return false;
	}

	/** Running from what it cannot fight: away from them over the ground, sprinting, until none is within ten. */
	static final class Flee {
		BlockPos goal;
		long since, until;

		/** Given up on the spot: the fight is now, not after the flight's four seconds of running on. */
		void reset() { goal = null; until = 0; }

		boolean tick(Minecraft mc, LocalPlayer p, List<net.minecraft.world.entity.monster.Monster> foes, long now) {
			if (foes.isEmpty() && now > until) { goal = null; return false; }
			if (goal == null || now - since > 6000 || p.blockPosition().distSqr(goal) < 4) {
				double x = 0, z = 0;
				for (var m : foes) { x += m.getX() - p.getX(); z += m.getZ() - p.getZ(); }
				BlockPos dz0 = danger(p.blockPosition());
				if (foes.isEmpty() && dz0 != null) { x = dz0.getX() - p.getX(); z = dz0.getZ() - p.getZ(); }
				double a = foes.isEmpty() && dz0 == null ? Math.toRadians(p.getYRot() + 90) : Math.atan2(-z, -x);
				goal = null;
				for (int t = 0; t < 8 && goal == null; t++) {
					double b = a + (t % 2 == 0 ? 1 : -1) * ((t + 1) / 2) * Math.PI / 6;
					goal = ObtainSteps.ground(p.level(), (int) Math.floor(p.getX() + Math.cos(b) * 14), (int) Math.floor(p.getZ() + Math.sin(b) * 14), p.getBlockY());
				}
				since = now;
				until = now + 4000;
				if (goal == null) return false;
				Exchange.emit("obtain", "action", "flees", "foes", foes.size(), "hp", p.getHealth(), "x", goal.getX(), "z", goal.getZ());
			}
			HeldKeys.set(mc.options.keySprint, true);
			// no way away: a flight that goes nowhere is a beating without a blow back (in a stair under the ground it ran at a
			// cell 43 blocks up while a zombie hit it six times): the fight takes over
			if (!Work.approach(mc, p, "flee-" + goal.toShortString(), Vec3.atBottomCenterOf(goal), now)) { goal = null; until = 0; return false; }
			return true;
		}
	}

	// ---------- out of the water ----------

	/**
	 * Water in its feet or head cell, where no station goes down and every step refuses wet cells: under the ground (a
	 * flooded stair) and in the open too (it floated in a lake after the night and could put no crafting table down).
	 */
	/**
	 * The sky over the buddy seen through the water it is in: the first cell overhead that holds no water, and the sky
	 * over that. canSeeSky in the water's top cell is false (the water takes a level of the light), so deep in the sea it
	 * counted as under the ground, and its dry cell was the water's top overhead, where it bobbed.
	 */
	static boolean skyThroughWater(Level level, BlockPos f) {
		BlockPos c = f.above();
		for (int i = 0; i < 64 && level.getFluidState(c).is(net.minecraft.tags.FluidTags.WATER); i++) c = c.above();
		return level.canSeeSky(c);
	}

	static boolean wetUnder(LocalPlayer p) {
		Level level = p.level();
		BlockPos f = p.blockPosition();
		return !level.getFluidState(f).isEmpty() || !level.getFluidState(f.above()).isEmpty();
	}

	/**
	 * Out of water under the ground to the nearest dry cell, two high, on a floor, that the walker reaches (it swims and
	 * digs through earth): nothing of an order goes on standing in water.
	 */
	static final class Dry extends ObtainSteps.Exec {
		BlockPos goal;
		final long since = System.currentTimeMillis();
		final java.util.Set<BlockPos> tried = new java.util.HashSet<>();
		final Placer placer = new Placer();
		final java.util.Set<BlockPos> placedHere = new java.util.HashSet<>();
		int plugged;
		long pluggedAt;
		// the walk to the goal: the nearest it came, and when. no half block nearer in GOAL_STUCK_MS gives the goal up, and a
		// given-up goal stays out of the next Dry's look for GAVE_UP_MS: the walker counts a busy path search as progress, so
		// at sea after dusk it searched the same two blocks onto an iceberg's ledge 463 times in six minutes, the step's two
		// minutes ran out, the shelter began a new Dry with nothing tried, it took the same cell, and a drowned came (look 153)
		double best = Double.MAX_VALUE;
		long bestAt;
		static final long GOAL_STUCK_MS = 10_000;
		static final long GAVE_UP_MS = 300_000;
		static final java.util.Map<BlockPos, Long> GAVE_UP = new java.util.concurrent.ConcurrentHashMap<>();

		static boolean gaveUp(BlockPos c, long now) {
			Long t = GAVE_UP.get(c);
			return t != null && now - t < GAVE_UP_MS;
		}

		ObtainSteps.Result tick(Minecraft mc, LocalPlayer p, long now) {
			// dry on the ground, not a moment out of it while bobbing at the top (at night the hole and the walk out of the
			// water took turns every tick)
			if (!wetUnder(p) && p.onGround() && !p.isInWater()) return ObtainSteps.Result.DONE;
			if (now - since > 120_000) return fail("two minutes in the water");
			Level level = p.level();
			if (goal == null) {
				BlockPos f = p.blockPosition();
				double bd = 1e9;
				boolean sky = skyThroughWater(level, f);
				int rad = sky ? 16 : 6;
				for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++) for (int dy = -3; dy <= 8; dy++) {
					BlockPos c = f.offset(dx, dy, dz);
					if (tried.contains(c) || placedHere.contains(c.below()) || gaveUp(c, now)) continue;
					if (!level.getBlockState(c).canBeReplaced() || !level.getBlockState(c.above()).canBeReplaced()) continue;
					if (!level.getFluidState(c).isEmpty() || !level.getFluidState(c.above()).isEmpty()) continue;
					// on a floor, or on the water's top under the sky, where it swims up to (a flooded stair can come up under a
					// lake): the sky over it ends the step
					boolean floor = level.getBlockState(c.below()).isFaceSturdy(level, c.below(), Direction.UP);
					boolean top = level.getFluidState(c.below()).is(net.minecraft.tags.FluidTags.WATER) && level.canSeeSky(c) && !sky;
					if (!floor && !top) continue;
					double d = c.distSqr(f) + (top && !floor ? 16 : 0);
					if (d < bd) { bd = d; goal = c; }
				}
				// in open water: the nearest land, by the columns' tops, as far as 64 out (an ocean has no dry cell within 16)
				if (goal == null && sky) {
					for (int ring = 4; ring <= 64 && goal == null; ring += 4) {
						for (int k = 0; k < ring * 4 && goal == null; k++) {
							double a = Math.PI * 2 * k / (ring * 4);
							int x = (int) Math.floor(p.getX() + Math.cos(a) * ring), z = (int) Math.floor(p.getZ() + Math.sin(a) * ring);
							if (!level.hasChunk(x >> 4, z >> 4)) continue;
							BlockPos land = ObtainSteps.surface(level, x, z);
							if (land == null || tried.contains(land) || gaveUp(land, now) || !level.getFluidState(land.below()).isEmpty() || !level.getFluidState(land).isEmpty()) continue;
							if (!level.getBlockState(land.below()).isFaceSturdy(level, land.below(), Direction.UP)) continue;
							goal = land;
						}
					}
				}
				if (goal == null) {
					// none near: the leaks shut, as a player stops water running into a stair, and then look again (it came up under a
					// lake and stood in its flooded stair)
					BlockPos me = p.blockPosition();
					List<BlockPos> leaks = new ArrayList<>();
					leaks.add(me.below());
					// in open water with no land near: one block underfoot to stand on, no more (the leaks' blocks made a floor that
					// the next look took for a dry cell, and it built a bridge out to sea a block at a time)
					if (!skyThroughWater(level, me)) {
						leaks.add(me.above(2));
						for (Direction d : Direction.Plane.HORIZONTAL) { leaks.add(me.relative(d)); leaks.add(me.above().relative(d)); }
					} else if (plugged > 0) {
						if (p.onGround()) return ObtainSteps.Result.DONE;
						return now - pluggedAt < 4000 ? ObtainSteps.Result.RUN : fail("no land near and no block to stand on");
					}
					for (BlockPos c : leaks) {
						if (level.getFluidState(c).isEmpty() || !level.getBlockState(c).canBeReplaced()) continue;
						ObtainSteps.Result r = placer.tick(mc, p, c);
						if (r == ObtainSteps.Result.RUN) return r;
						if (r == ObtainSteps.Result.DONE) { plugged++; placedHere.add(c.immutable()); if (pluggedAt == 0) pluggedAt = now; return ObtainSteps.Result.RUN; }
					}
					if (plugged > 0 && now - pluggedAt < 4000) return ObtainSteps.Result.RUN;
					if (plugged > 0 && pluggedAt == 0) { pluggedAt = now; return ObtainSteps.Result.RUN; }
					return fail("no dry cell near");
				}
				Exchange.emit("obtain", "action", "out of the water", "x", goal.getX(), "y", goal.getY(), "z", goal.getZ());
				best = Double.MAX_VALUE;
				bestAt = now;
			}
			double d = p.position().distanceTo(Vec3.atBottomCenterOf(goal));
			if (d < best - 0.5) {
				best = d;
				bestAt = now;
			} else if (now - bestAt > GOAL_STUCK_MS) {
				Exchange.emit("obtain", "action", "out of the water", "gave_up", goal.toShortString(), "why", "no nearer in 10 s");
				if (GAVE_UP.size() > 1000) GAVE_UP.clear();
				GAVE_UP.put(goal.immutable(), now);
				tried.add(goal);
				goal = null;
				return ObtainSteps.Result.RUN;
			}
			if (!Work.approach(mc, p, "dry-" + goal.toShortString(), Vec3.atBottomCenterOf(goal), now)) { tried.add(goal); goal = null; }
			return ObtainSteps.Result.RUN;
		}

		String detail() { return goal == null ? "a dry cell" : "to " + goal.toShortString(); }

		/** The leaks' blocks are placed by the click at the start of the tick: without it the placer only aimed. */
		void startTick(Minecraft mc) { placer.startTick(mc); }

		/** A crouch the placer held for a leak against a block with a use of its own is let go. */
		@Override
		void stop() { placer.uncrouch(AfkHelperClient.mc()); }
	}

	// ---------- a night in a bed ----------

	/** Any bed it carries. */
	static boolean hasBed(LocalPlayer p) {
		var in = p.getInventory();
		for (int i = 0; i < 36; i++) if (AfkHelperClient.itemId(in.getItem(i)).endsWith("_bed")) return true;
		return false;
	}

	/** A bed standing within r blocks (one Soprano has just put down to sleep in). */
	static boolean bedNear(LocalPlayer p, int r) {
		BlockPos f = p.blockPosition();
		for (BlockPos q : BlockPos.betweenClosed(f.offset(-r, -3, -r), f.offset(r, 3, r)))
			if (p.level().getBlockState(q).getBlock() instanceof net.minecraft.world.level.block.BedBlock) return true;
		return false;
	}

	/**
	 * A slime within r blocks every way (not a magma cube), or a slime ball lying on the ground within r: one met
	 * on the way, taken along for the brew's cream (12 Nov 2026: the gold and the slime ball fetched in one stretch).
	 */
	/**
	 * How far a slime counts as met in M3.3 (13 Nov 2026: 24 before; the goudslijm smoke 2 saw twelve slimes in its gold mine,
	 * the nearest 41 blocks off, and took none). A server tracks monsters to about 48 blocks, so one further is not seen.
	 */
	static final int SLIME_SIGHT = 40;

	static boolean slimeNear(LocalPlayer p, int r) {
		// (as far up and down as across, and no line of sight: the slimes of the goudslijm smoke were 10 to 37 blocks under the
		// buddy in the rock, never in sight; the kill task digs its way to one it knows of)
		var box = p.getBoundingBox().inflate(r, r, r);
		// (a magma cube is no Slime in 26.3: the class asked holds the slimes alone)
		for (var e : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.cubemob.Slime.class, box))
			if (e.isAlive()) return true;
		for (var e : p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box))
			if ("slime_ball".equals(AfkHelperClient.itemId(e.getItem()))) return true;
		return false;
	}

	/**
	 * A bed lying on the ground within r blocks: one Soprano has just broken to take back. In that moment the bag held none
	 * and no bed stood, and the night's hole stopped the whole order (a gold order of the overworld route, after a night
	 * that did not pass: ten game minutes with no order and no hole on an iceberg, 10 Nov 2026).
	 */
	static boolean bedDropNear(LocalPlayer p, int r) {
		var box = p.getBoundingBox().inflate(r, 3, r);
		for (var e : p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box))
			if (AfkHelperClient.itemId(e.getItem()).endsWith("_bed")) return true;
		return false;
	}

	/** A night it may try a bed: one in the bag, the overworld, nothing hostile about, and the server lets a night pass. */
	static boolean bedNight(LocalPlayer p) {
		return System.currentTimeMillis() > bedRefusedUntil && hasBed(p) && p.level().dimension().equals(Level.OVERWORLD)
			&& !p.level().isThundering() && foes(p).isEmpty() && Sleepers.allows(p);
	}

	/** A bed that did not take it, or a night that did not pass: the hole until the morning. */
	static long bedRefusedUntil;

	/**
	 * The night in a bed it carries, as a player skips it (a night in the hole is seven minutes of waiting with one player
	 * on the server, nearly half of every day): put down on two free cells in front of it at dusk, lain in once the server
	 * lets it, and picked up again in the morning. Monsters about, or a night that does not pass in twenty seconds (others
	 * awake): up again, and the hole for the rest of the night.
	 */
	static final class Bed extends ObtainSteps.Exec {
		BlockPos foot;
		Direction dir;
		final long since = System.currentTimeMillis();
		long sleptAt;
		BlockPos clickOn;

		ObtainSteps.Result tick(Minecraft mc, LocalPlayer p, long now) {
			Level level = p.level();
			if (p.isSleeping()) {
				if (sleptAt == 0) { sleptAt = now; Exchange.emit("obtain", "action", "sleeps", "x", p.getBlockX(), "y", p.getBlockY(), "z", p.getBlockZ()); }
				if (now - sleptAt > 20_000) {
					p.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p,
						net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.STOP_SLEEPING));
					return refused("the night does not pass");
				}
				return ObtainSteps.Result.RUN;
			}
			if (sleptAt > 0) {
				// (woken by the morning is at 0, which the hole's night still counts; the bed's night ends at 23300)
				long tod = Math.floorMod(level.getOverworldClockTime(), 24000L);
				if (tod >= 12500 && tod < 23300) return refused("woken in the night");
				Exchange.emit("obtain", "action", "slept", "s", (now - sleptAt) / 1000);
				return ObtainSteps.Result.DONE;
			}
			if (!foes(p).isEmpty()) return refused("monsters about");
			if (now - since > 90_000) return refused("no bed for the night");
			// down first: two free cells in front, a sturdy floor under both
			if (foot == null || !isBed(level, foot)) {
				if (foot == null || (!level.getBlockState(foot).canBeReplaced() && !isBed(level, foot))) { foot = null; spot(level, p); }
				if (foot == null) return refused("no room for a bed");
				if (!ObtainSteps.hold(mc, p, st -> AfkHelperClient.itemId(st).endsWith("_bed"), "bed")) return ObtainSteps.Result.RUN;
				Follow.stand();
				Follow.aimExact(p, Vec3.atCenterOf(foot.below()).add(0, 0.5, 0));
				clickOn = foot.below();
				return ObtainSteps.Result.RUN;
			}
			clickOn = null;
			// in it once the server takes one; till then by it
			if (!Follow.bedtime(level)) { Follow.stand(); return ObtainSteps.Result.RUN; }
			if (!Follow.sleepAt(mc, p, foot) && now - since > 30_000) return refused("the bed does not take it");
			return ObtainSteps.Result.RUN;
		}

		ObtainSteps.Result refused(String w) {
			bedRefusedUntil = System.currentTimeMillis() + 10 * 60_000;
			Exchange.emit("obtain", "action", "no bed tonight", "why", w);
			return fail(w);
		}

		static boolean isBed(Level level, BlockPos q) { return level.getBlockState(q).getBlock() instanceof net.minecraft.world.level.block.BedBlock; }

		/** The cell in front of it and the one beyond, both free, on sturdy ground, the second for the head. */
		void spot(Level level, LocalPlayer p) {
			BlockPos f = p.blockPosition();
			Direction looks = p.getDirection();
			List<Direction> ds = new ArrayList<>(List.of(looks, looks.getClockWise(), looks.getCounterClockWise(), looks.getOpposite()));
			for (Direction d : ds) {
				BlockPos a = f.relative(d), b = a.relative(d);
				if (!free(level, a) || !free(level, b)) continue;
				if (!level.getBlockState(a.below()).isFaceSturdy(level, a.below(), Direction.UP) || !level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)) continue;
				foot = a; dir = d; return;
			}
		}

		static boolean free(Level level, BlockPos c) {
			BlockState st = level.getBlockState(c);
			return st.canBeReplaced() && st.getFluidState().isEmpty() && level.getBlockState(c.above()).getFluidState().isEmpty();
		}

		/** The click that puts it down: facing its way, on the top of the floor under the foot. */
		void startTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			BlockPos c = clickOn;
			if (c == null || p == null || mc.gameMode == null) return;
			if (!(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bh) || bh.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
					|| !bh.getBlockPos().equals(c) || bh.getDirection() != Direction.UP || p.getDirection() != dir) return;
			long now = System.currentTimeMillis();
			if (now - clickAt < 600) return;
			clickAt = now;
			var r = AfkHelperClient.useOn(p, net.minecraft.world.InteractionHand.MAIN_HAND, bh);
			if (r.consumesAction()) Game.swingUse(p, net.minecraft.world.InteractionHand.MAIN_HAND);
		}

		long clickAt;

		BlockPos placedAt() { return foot != null && AfkHelperClient.mc().player != null && isBed(AfkHelperClient.mc().player.level(), foot) ? foot : null; }

		String placedBlock() {
			LocalPlayer p = AfkHelperClient.mc().player;
			return foot == null || p == null ? null : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(foot).getBlock()).getPath();
		}

		String detail() { return sleptAt > 0 ? "in bed" : foot == null ? "a place for the bed" : "by the bed"; }
	}

	/** A block to spend: what the mod spends on a path (dirt, cobblestone and the like). */
	static boolean throwaway(net.minecraft.world.item.ItemStack s) {
		if (s.isEmpty()) return false;
		String id = AfkHelperClient.itemId(s);
		return PathShape.THROWAWAY.contains(id) || id.endsWith("terracotta") && !id.contains("glazed");
	}

	/** The autopilot's shelter_dig_clock switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean digClockOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_dig_clock", 0) > 0;
	}

	/** The autopilot's shelter_refused_walls switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean refusedWallsOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_refused_walls", 0) > 0;
	}

	/** The autopilot's shelter_jump_top switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean jumpTopOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_jump_top", 0) > 0;
	}

	/** The autopilot's place_into_replaceable switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean intoReplaceableOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("place_into_replaceable", 0) > 0;
	}

	/** The autopilot's place_click_clock switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean clickClockOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("place_click_clock", 0) > 0;
	}

	/** The autopilot's shelter_place_face switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean placeFaceOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_place_face", 0) > 0;
	}

	/** The autopilot's shelter_blocks_first switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean blocksFirstOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_blocks_first", 0) > 0;
	}

	/** The autopilot's shelter_tool_dig switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean toolDigOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_tool_dig", 0) > 0;
	}

	/** The autopilot's shelter_hand_dig switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean handDigOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_hand_dig", 0) > 0;
	}

	/** The autopilot's shelter_stuck_way_out switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean stuckWayOutOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_stuck_way_out", 0) > 0;
	}

	/** The autopilot's shelter_down_from_tree switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean downFromTreeOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_down_from_tree", 0) > 0;
	}

	/** The autopilot's shelter_logs_first switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean logsFirstOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_logs_first", 0) > 0;
	}

	/** The autopilot's shelter_skip_tries switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean skipTriesOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_skip_tries", 0) > 0;
	}

	/** The autopilot's shelter_logs_keep_tries switch (a fix of 21 Nov 2026, on by default); off without the autopilot. */
	static boolean logsKeepTriesOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_logs_keep_tries", 0) > 0;
	}

	/** The autopilot's shelter_flat_walk switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean flatWalkOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_flat_walk", 0) > 0;
	}

	/** (shelter_flat_after_hand) the walks to flat ground once the hand digs are spent, at most. */
	static final int FLAT_AFTER_HAND = 2;

	static boolean flatAfterHandOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_flat_after_hand", 0) > 0;
	}

	/** The autopilot's shelter_none_go_on switch (a fix of 14 Nov 2026, on by default); off without the autopilot. */
	static boolean noneGoOnOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_none_go_on", 0) > 0;
	}

	/** (the autopilot's shelter_sea_give_up, on: 1 when the autopilot's own table has no such key yet) */
	static boolean seaGiveUpOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_sea_give_up", 1) > 0;
	}

	/**
	 * (shelter_none_go_on) the blocks and logs the bag holds for a shelter: the shelter's blocks, and the logs where they are not
	 * among them (shelter_dig_here off).
	 */
	static int blocksOrLogs(LocalPlayer p) {
		return shelterBlocks(p) + (digHereOn() ? 0 : Shelter.logsIn(p));
	}

	/** The block the night shelter puts in first: the first in the bag that passes shelterBlock; null with none. */
	static String firstShelterBlock(LocalPlayer p) {
		var in = p.getInventory();
		for (int i = 0; i < 36; i++) if (shelterBlock(in.getItem(i))) return AfkHelperClient.itemId(in.getItem(i));
		return null;
	}

	/** The autopilot's shelter_dig_here switch (a fix of 13 Nov 2026, on by default); off without the autopilot. */
	static boolean digHereOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("shelter_dig_here", 0) > 0;
	}

	/**
	 * Any other full block the bag can spare for a wall or a top (DigIn.wallBlock: logs, planks, any stone; no sand, gravel,
	 * leaves, station or what the order is for). Counted with shelter_dig_here only: without it logs and planks did not count,
	 * and a night on a stone slope with ten of them in the bag was three and a half minutes in the open on "blocks 0".
	 */
	static boolean spareBlock(net.minecraft.world.item.ItemStack s) {
		if (s.isEmpty() || !(s.getItem() instanceof net.minecraft.world.item.BlockItem bi)) return false;
		String id = AfkHelperClient.itemId(s);
		if (id.equals(Obtain.item())) return false;
		var b = bi.getBlock();
		return DigIn.wallBlock(id, b instanceof net.minecraft.world.level.block.Fallable, b instanceof net.minecraft.world.level.block.EntityBlock,
			b instanceof net.minecraft.world.level.block.LeavesBlock,
			b.defaultBlockState().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
	}

	/**
	 * A block the night shelter puts into its walls and top: the junk blocks while the bag holds any, then (shelter_dig_here)
	 * the spare full blocks.
	 */
	static boolean shelterBlock(net.minecraft.world.item.ItemStack s) {
		if (throwaway(s)) return true;
		if (!digHereOn() || !spareBlock(s)) return false;
		LocalPlayer p = AfkHelperClient.mc().player;
		return p == null || throwaways(p) == 0;
	}

	/** How many blocks the night shelter has to build with: the junk ones and (shelter_dig_here) the spare ones. */
	static int shelterBlocks(LocalPlayer p) {
		boolean spare = digHereOn();
		int n = 0;
		var in = p.getInventory();
		for (int i = 0; i < 36; i++) {
			var st = in.getItem(i);
			if (throwaway(st) || spare && spareBlock(st)) n += st.getCount();
		}
		return n;
	}

	/** One of these that still has more than its last uses. */
	static boolean fresh(net.minecraft.world.entity.player.Inventory in, String id) {
		for (int i = 0; i < 36; i++) {
			var st = in.getItem(i);
			if (!st.isEmpty() && AfkHelperClient.itemId(st).equals(id) && !Work.nearlyBroken(st)) return true;
		}
		return false;
	}

	/**
	 * What fills the inventory as it digs and is worth nothing to an order: blocks beyond the stack and a half it keeps
	 * to build with, leaf litter, seeds, saplings beyond a few. Thrown out when the inventory is nearly full, one stack a
	 * tick at most (AltoClef throws its junk the same way when it needs room).
	 */
	static int junkSlot(LocalPlayer p) { return junkSlot(p, id -> false); }

	/** The same, with kinds that are to stay in the bag for now ({@code held}) left where they are. */
	static int junkSlot(LocalPlayer p, java.util.function.Predicate<String> held) {
		var in = p.getInventory();
		int blocks = 0;
		boolean deepJunk = deepJunkOn(p);
		// (nether_keep_rack) in the nether the stacks of netherrack, blackstone and basalt within the keep never go
		boolean netherKeep = netherKeepOn(p);
		boolean[] kept = null;
		if (netherKeep) {
			String[] ids = new String[36];
			int[] counts = new int[36];
			for (int i = 0; i < 36; i++) {
				var st = in.getItem(i);
				ids[i] = st.isEmpty() ? "" : AfkHelperClient.itemId(st);
				counts[i] = st.getCount();
			}
			kept = netherKept(ids, counts);
		}
		for (int i = 0; i < 36; i++) {
			var st = in.getItem(i);
			if (st.isEmpty()) continue;
			String id = AfkHelperClient.itemId(st);
			// (junk_spares_protected) what the autopilot's task protects stays as one held: still counted among the blocks,
			// so the stone and the like above 96 go instead
			if (held.test(id) || !STAND_STONE.contains(id) && Alto.protects(st)) {
				if (throwaway(st) && !id.equals(Obtain.item())) blocks += st.getCount();
				continue;
			}
			if (id.equals("leaf_litter") || id.equals("wheat_seeds") || id.equals("poisonous_potato") || id.equals("rotten_flesh")
					|| id.equals("short_grass") || id.equals("dead_bush") || id.equals("pointed_dripstone")) return i;
			if (deepJunk && DEEP_JUNK.contains(id) && !id.equals(Obtain.item())) return i;
			// (nether_keep_rack) the barter's junk first in the nether
			if (netherKeep && BARTER_JUNK.contains(id) && !id.equals(Obtain.item())) return i;
			if (id.endsWith("_sapling") && st.getCount() > 4 && Obtain.item() != null && !Obtain.item().equals(id)) return i;
			// a tool worn to its last uses: the plan counts it as gone already (four of them filled a bag); thrown only when one
			// that still works is there, for the last uses are its way out of a hole
			if (st.isDamageableItem() && Work.nearlyBroken(st) && !id.equals(Obtain.item()) && fresh(in, id)) return i;
			if (throwaway(st) && !id.equals(Obtain.item())) blocks += st.getCount();
		}
		// over 96 blocks: the first stack that is no cobblestone, then cobblestone above a stack. cobblestone is what
		// Soprano's kit asks for (blocks, its stone tools), so a stack of it thrown was picked up again by its own pickup the
		// next second, and round it went, thrown and picked up
		if (blocks > 96) {
			String[] ids = new String[36];
			int[] counts = new int[36];
			boolean[] eligible = new boolean[36];
			for (int i = 0; i < 36; i++) {
				var st = in.getItem(i);
				ids[i] = st.isEmpty() ? "" : AfkHelperClient.itemId(st);
				counts[i] = st.getCount();
				// (junk_spares_protected) a protected stack stays, but for the kit's stone: overflowSlot keeps a stack of that
				// already, and the gold mine protects all of it (a bag full of cobblestone)
				boolean spared = !STAND_STONE.contains(ids[i]) && Alto.protects(st);
				eligible[i] = throwaway(st) && !ids[i].equals(Obtain.item()) && !held.test(ids[i]) && !spared && !(kept != null && kept[i]);
			}
			return overflowSlot(ids, counts, eligible, standStoneKeepOn());
		}
		return -1;
	}

	/** The brewing stand's stone in all its kinds (the recipe's stone crafting materials). */
	static final java.util.Set<String> STAND_STONE = java.util.Set.of("cobblestone", "cobbled_deepslate", "blackstone");

	/**
	 * The stack the full-bag throw takes once the blocks pass 96 ({@link #junkSlot}), of the slots {@code eligible} marks: the
	 * first that is no stone the kit asks for, then that stone above a stack. (Tuning stand_stone_junk_keep, a fix of 24 Nov
	 * 2026, on: {@code standKeep}) the brewing stand's stone counts as that stone in all its kinds, and above a stack its
	 * smallest stack goes, so the rest keeps the stand's three. Only "cobblestone" did: a stack of cobbled deepslate, all the
	 * stand's stone the bag took into the nether, went first, and the brew found 0 of 3 (4 of 5 such heel runs read; of 12
	 * such runs in 48 h, 8 died to blazes fighting on without the brew).
	 */
	static int overflowSlot(String[] ids, int[] counts, boolean[] eligible, boolean standKeep) {
		int stone = 0, stoneSlot = -1;
		for (int i = 0; i < ids.length; i++) {
			if (!eligible[i]) continue;
			boolean kitStone = ids[i].equals("cobblestone") || standKeep && STAND_STONE.contains(ids[i]);
			if (!kitStone) return i;
			stone += counts[i];
			// (without standKeep the last such stack, as before)
			if (stoneSlot < 0 || !standKeep || counts[i] < counts[stoneSlot]) stoneSlot = i;
		}
		return stone > 64 ? stoneSlot : -1;
	}

	/** The autopilot's stand_stone_junk_keep switch (a fix of 24 Nov 2026, on by default); off without the autopilot. */
	static boolean standStoneKeepOn() {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("stand_stone_junk_keep", 0) > 0;
	}

	/**
	 * What the deep mine fills the bag with and nothing on the route's deep stretch wants (the copper armour is made before it,
	 * M2.1): thrown like the leaf litter above with the autopilot's bag_junk_first (a fix of 13 Nov 2026, on). With a nearly
	 * full bag of these the autopilot's own full-bag throw went for the bed and the furnace first (M3.3's smoke 5).
	 */
	static final java.util.Set<String> DEEP_JUNK = java.util.Set.of("cinnabar", "sulfur", "clay_ball", "bone", "raw_copper");

	/**
	 * The nether's building blocks the bag keeps there with the autopilot's nether_keep_rack (a fix of 16 Nov 2026, on), as its
	 * GarbageRules.netherKept: an M4 run threw 113 netherrack away in the piglin trade by the rule above (96 blocks of stone and
	 * the like, the first stack that is no cobblestone), and the brew's pillbox by the spawner starved with 9 blocks for 15. The
	 * standing rule: netherrack is topped up in the nether, never all of it thrown there; at most one stack in all (a bag that never
	 * throws netherrack fills up fast): above NETHER_KEEP it is junk as before.
	 */
	static final int NETHER_KEEP = 64;

	/** What a piglin's barter fills the bag with and nothing on the route asks for: thrown first in the nether (nether_keep_rack). */
	static final java.util.Set<String> BARTER_JUNK = java.util.Set.of("nether_brick", "soul_sand", "gravel");

	static boolean netherKeepOn(LocalPlayer p) {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("nether_keep_rack", 0) > 0 && p.level().dimension().equals(Level.NETHER);
	}

	/** The nether's building blocks in the order they are kept: netherrack, blackstone, basalt; -1 for anything else. */
	static int netherKeepOrder(String id) {
		return switch (id) {
			case "netherrack" -> 0;
			case "blackstone" -> 1;
			case "basalt" -> 2;
			default -> -1;
		};
	}

	/**
	 * The nether's food reserve under fireproof_food_reserve as a rule (Alto.netherFoodReserve): the switch, an order of blaze
	 * rods, fire resistance on, fire resistance potions in the bag. Fire-proof in the rods, Alto.FIREPROOF_FOOD_RESERVE; else
	 * Alto.NETHER_FOOD_RESERVE.
	 */
	static int netherFoodReserve(boolean on, boolean rods, boolean fireRes, int potions) {
		return on && rods && (fireRes || potions > 0) ? Alto.FIREPROOF_FOOD_RESERVE : Alto.NETHER_FOOD_RESERVE;
	}

	/**
	 * The deep stretch's daytime floor for a food trip to the surface under deep_food_late as a rule (Alto.deepFoodFloor): the
	 * switch and the route's phase. In M3.2 with the switch, Alto.DEEP_FOOD_LATE; else Alto.DEEP_FOOD_FLOOR.
	 */
	static int deepFoodFloor(boolean on, int phase) {
		return on && phase == ObtainRoute.M3_2 ? Alto.DEEP_FOOD_LATE : Alto.DEEP_FOOD_FLOOR;
	}

	/**
	 * Whether the spare shield is made only from the makings in the bag (Alto.spareShield): outside the overworld always, on
	 * the route's deep stretch with spare_shield_deep.
	 */
	static boolean spareShieldBagOnly(boolean on, boolean overworld, boolean deep) {
		return !overworld || on && deep;
	}

	/**
	 * Which slots the nether keeps: netherrack's stacks first, the biggest first, then blackstone's and basalt's, each while the
	 * total with it stays within NETHER_KEEP (the first stack always: one stack at most).
	 */
	static boolean[] netherKept(String[] ids, int[] counts) {
		boolean[] kept = new boolean[ids.length];
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < ids.length; i++) if (ids[i] != null && counts[i] > 0 && netherKeepOrder(ids[i]) >= 0) order.add(i);
		order.sort((a, b) -> {
			int byKind = Integer.compare(netherKeepOrder(ids[a]), netherKeepOrder(ids[b]));
			if (byKind != 0) return byKind;
			int byCount = Integer.compare(counts[b], counts[a]);
			return byCount != 0 ? byCount : Integer.compare(a, b);
		});
		int total = 0;
		for (int i : order) {
			if (total > 0 && total + counts[i] > NETHER_KEEP) continue;
			kept[i] = true;
			total += counts[i];
		}
		return kept;
	}

	static boolean deepJunkOn(LocalPlayer p) {
		return Alto.present() && adris.altoclef.util.helpers.Tuning.get("bag_junk_first", 0) > 0 && Alto.routeDeep(p);
	}

	private record Thrown(String id, net.minecraft.world.phys.Vec3 at, long when) {}
	private static final java.util.List<Thrown> THROWN = new java.util.ArrayList<>();

	/** The bed refused and the junk thrown away, kept past an order (RunMemories). */
	static synchronized int remembered() {
		return THROWN.size() + (bedRefusedUntil > System.currentTimeMillis() ? 1 : 0);
	}

	static synchronized void forgetRun() {
		THROWN.clear();
		bedRefusedUntil = 0;
	}

	/** Junk the buddy threw away here: no step picks it up again. */
	static void threw(String id, net.minecraft.world.phys.Vec3 at) {
		long now = System.currentTimeMillis();
		THROWN.removeIf(t -> now - t.when() > 120_000);
		THROWN.add(new Thrown(id, at, now));
	}

	/** An item on the ground of a kind the buddy threw away within six blocks of it in the last two minutes. */
	static boolean thrown(net.minecraft.world.entity.item.ItemEntity it) {
		long now = System.currentTimeMillis();
		String id = AfkHelperClient.itemId(it.getItem());
		for (Thrown t : THROWN) if (now - t.when() <= 120_000 && t.id().equals(id) && it.position().distanceToSqr(t.at()) < 36) return true;
		return false;
	}

	static int throwaways(LocalPlayer p) {
		int n = 0;
		var in = p.getInventory();
		for (int i = 0; i < 36; i++) if (throwaway(in.getItem(i))) n += in.getItem(i).getCount();
		return n;
	}

	/**
	 * What the ground is made of where the buddy digs: Work.ground's, and the terracotta of the badlands (a spawn there).
	 */
	static boolean earth(BlockState st) {
		return Work.ground(st) || st.is(net.minecraft.tags.BlockTags.TERRACOTTA) || st.is(net.minecraft.world.level.block.Blocks.TERRACOTTA)
			|| st.is(net.minecraft.world.level.block.Blocks.RED_SAND);
	}

	/** How many cells of nothing to stand on lie under this one, itself counted, up to sixteen. */
	static int drop(Level level, BlockPos c) {
		int n = 0;
		for (BlockPos q = c; n < 16; q = q.below(), n++) {
			BlockState st = level.getBlockState(q);
			if (!st.getCollisionShape(level, q).isEmpty() || !st.getFluidState().isEmpty()) return n;
		}
		return n;
	}

	/**
	 * Hanging over a deep drop: on the ground, held up by the edge of a block while its middle is over more than three
	 * cells of nothing. Whatever else wants the keys (getting loose, a step that gave up), it stays crouched and steps
	 * back onto the block it stands on first: letting go of the crouch there is a fall (once of 41 blocks).
	 */
	static boolean edge(Minecraft mc, LocalPlayer p) {
		if (!p.onGround() || p.isInWater() || p.getAbilities().flying) return false;
		Level level = p.level();
		BlockPos under = ground(p);
		if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty() || drop(level, under) <= 3) {
			if (edging) { HeldKeys.set(mc.options.keyShift, false); HeldKeys.set(mc.options.keyDown, false); HeldKeys.set(mc.options.keyUp, false); edging = false; }
			return false;
		}
		BlockPos on = p.getOnPos();
		Vec3 back = Vec3.atBottomCenterOf(on.above());
		edging = true;
		HeldKeys.set(mc.options.keyShift, true);
		HeldKeys.set(mc.options.keySprint, false);
		Follow.aim(p, new Vec3(back.x, p.getEyeY() - 1.2, back.z));
		HeldKeys.set(mc.options.keyUp, true);
		return true;
	}

	private static boolean edging;

	/**
	 * The cell that holds the ground under the middle of the feet. Not the cell below the feet's own: on a block lower than
	 * a full one (soul sand, mud, farmland, a path, a slab) the feet stand inside that block's cell, so the cell below it was
	 * read as the ground, and air there held the buddy crouched on the soul sand's middle for 40 minutes with the order's 16
	 * in the bag (the edge rule comes before the order's tick).
	 */
	static BlockPos ground(LocalPlayer p) {
		return BlockPos.containing(p.getX(), p.getY() - 0.01, p.getZ());
	}

	/**
	 * Crouched at a brink, as a player crosses one: on the ground, walking, and the ground half a block ahead in the way
	 * it moves (or faces, with the key down) drops more than three with no water at the bottom, the crouch held over
	 * whatever else pressed the keys; vanilla then does not let it walk off. A bridge that would not start walked off a
	 * cliff of 15 blocks, 19 to 6. The crouch it holds it lets go of itself, the tick the brink is behind.
	 */
	static void brink(Minecraft mc, LocalPlayer p) {
		boolean want = false;
		if (p.onGround() && !p.isInWater() && !p.getAbilities().flying && p.getVehicle() == null) {
			Vec3 v = p.getDeltaMovement();
			double h = Math.hypot(v.x, v.z);
			double dx, dz;
			if (h > 0.02) { dx = v.x / h; dz = v.z / h; }
			else if (mc.options.keyUp.isDown()) { double a = Math.toRadians(p.getYRot()); dx = -Math.sin(a); dz = Math.cos(a); }
			else { dx = 0; dz = 0; }
			if (dx != 0 || dz != 0) {
				Level level = p.level();
				BlockPos ahead = BlockPos.containing(p.getX() + dx * 0.6, p.getY() - 0.5, p.getZ() + dz * 0.6);
				if (!ahead.equals(p.getOnPos()) && level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty()) {
					int d = drop(level, ahead);
					BlockPos bottom = ahead.below(d);
					want = d > 3 && level.getFluidState(bottom).isEmpty() && level.getFluidState(bottom.above()).isEmpty();
				}
			}
		}
		// and no jump out over it: a crouch keeps it from walking off, not from jumping off
		if (want) { HeldKeys.set(mc.options.keyShift, true); HeldKeys.set(mc.options.keySprint, false); HeldKeys.set(mc.options.keyJump, false); braced = true; }
		else if (braced) { braced = false; if (!edging) HeldKeys.set(mc.options.keyShift, false); }
	}

	private static boolean braced;

	/**
	 * A cell beside its feet, on its own level, with more than three cells of nothing under it and no water at the bottom.
	 */
	static boolean brinkNear(LocalPlayer p) {
		if (!p.onGround() || p.isInWater()) return false;
		Level level = p.level();
		BlockPos f = ground(p);
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			if (dx == 0 && dz == 0) continue;
			BlockPos c = f.offset(dx, 0, dz);
			if (!level.getBlockState(c).getCollisionShape(level, c).isEmpty()) continue;
			int d = drop(level, c);
			BlockPos bottom = c.below(d);
			if (d > 3 && level.getFluidState(bottom).isEmpty() && level.getFluidState(bottom.above()).isEmpty()) return true;
		}
		return false;
	}

	static boolean solid(Level level, BlockPos c) {
		BlockState st = level.getBlockState(c);
		return st.isCollisionShapeFullBlock(level, c) && st.getFluidState().isEmpty();
	}

	/**
	 * A face to put a block against: a whole block with no block entity (a click on a furnace, a chest or a barrel opens it).
	 * The Placer's own test, and (the autopilot's shelter_place_face, a fix of 13 Nov 2026, on) the night shelter's open() asks
	 * the same: a furnace beside the cell over the head was something to shut the top against for open() and none for the
	 * Placer, and the shelter went round between the two for five minutes with no block placed.
	 */
	static boolean placeFace(Level level, BlockPos c) {
		return solid(level, c) && level.getBlockEntity(c) == null;
	}

	/**
	 * A click on this block does something of its own (SafeLook.interactable): a crafting table, a loom or a smithing table
	 * opens its menu, a note block plays. A block is put against it only crouched, as a player does, and the Placer takes such
	 * a face only when no plain one is in reach.
	 */
	static boolean useNeedsCrouch(Level level, BlockPos c) {
		return SafeLook.interactable(level.getBlockState(c));
	}

	/**
	 * A block placed into a cell from a solid face beside it: the crosshair on that face within reach and in sight, the
	 * click at the start of the tick. One placement at a time.
	 */
	static final class Placer {
		BlockPos cell, on;
		Direction face;
		long clickAt;
		int centred;
		/** What it places: a block to spend, or what the caller says (obsidian for a portal). */
		java.util.function.Predicate<net.minecraft.world.item.ItemStack> item = ObtainSafe::throwaway;
		String itemName = "blocks";
		/** (place_click_clock) how long each cell has been aimed at with no block in it, and the cells given up. */
		final PlaceClock clock = new PlaceClock();

		Placer() {}

		Placer(java.util.function.Predicate<net.minecraft.world.item.ItemStack> item, String name) { this.item = item; this.itemName = name; }

		/** RUN while it aims or clicks, DONE once the cell is solid, FAIL when it cannot. */
		ObtainSteps.Result tick(Minecraft mc, LocalPlayer p, BlockPos target) {
			crouchWanted = false;
			ObtainSteps.Result r = aimTick(mc, p, target);
			crouchFor(mc, r == ObtainSteps.Result.RUN && crouchWanted);
			return r;
		}

		private ObtainSteps.Result aimTick(Minecraft mc, LocalPlayer p, BlockPos target) {
			Level level = p.level();
			long now = System.currentTimeMillis();
			settleJump(mc, p, now);
			jumping = false;
			if (solid(level, target)) { cell = null; clock.done(target.asLong()); return ObtainSteps.Result.DONE; }
			if (!level.getBlockState(target).canBeReplaced()) return ObtainSteps.Result.FAIL;
			// (the autopilot's place_click_clock, a fix of 13 Nov 2026, on) a cell given up a moment ago fails at once, and the
			// Placer stays on the cell it was on, so the caller's other cells go on in the meantime
			boolean timed = clickClockOn();
			if (timed && clock.resting(target.asLong(), now)) return ObtainSteps.Result.FAIL;
			if (!target.equals(cell)) { cell = target.immutable(); on = null; }
			if (!has(p)) return ObtainSteps.Result.FAIL;
			// its own body in the cell (a step off the middle of its own, in a one-wide tunnel): the game refuses the block
			// there (the useOn failed for a minute in a tunnel at night), so to the middle first, crouched
			if (p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(target))) {
				Vec3 mid = Vec3.atBottomCenterOf(p.blockPosition());
				if (Math.hypot(mid.x - p.getX(), mid.z - p.getZ()) > 0.04 && centred++ < 60) {
					Follow.aim(p, new Vec3(mid.x, p.getEyeY() - 1.2, mid.z));
					HeldKeys.set(mc.options.keyShift, true);
					HeldKeys.set(mc.options.keyUp, true);
					// (and tick's crouchFor does not let go of this crouch)
					crouchWanted = true;
					return ObtainSteps.Result.RUN;
				}
			}
			if (centred > 0) { HeldKeys.set(mc.options.keyUp, false); HeldKeys.set(mc.options.keyShift, false); centred = 0; }
			// (a face already chosen keeps its crouch while the block comes into the hand)
			crouchWanted = on != null && useNeedsCrouch(level, on);
			if (!ObtainSteps.hold(mc, p, item, itemName)) return ObtainSteps.Result.RUN;
			Vec3 eye = p.getEyePosition();
			if (on == null) {
				double best = 1e9;
				for (Direction d : Direction.values()) {
					BlockPos n = target.relative(d);
					if (!placeFace(level, n)) continue;
					Vec3 pt = Vec3.atCenterOf(n).add(Vec3.atLowerCornerOf(d.getOpposite().getUnitVec3i()).scale(0.5));
					double dist = eye.distanceTo(pt);
					if (dist > 4.3) continue;
					BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(eye, pt.add(Vec3.atLowerCornerOf(d.getUnitVec3i()).scale(0.02)),
						net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
					if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(n) || hit.getDirection() != d.getOpposite()) continue;
					// a block a click uses (a crafting table, a loom, a note block: whole blocks with no block entity, which
					// placeFace lets through) only when no plain face is in reach, and then crouched (useNeedsCrouch)
					double cost = dist + (useNeedsCrouch(level, n) ? 100 : 0);
					if (cost < best) { best = cost; on = n; face = d.getOpposite(); }
				}
				if (on == null) return ObtainSteps.Result.FAIL;
			}
			crouchWanted = useNeedsCrouch(level, on);
			Vec3 pt = Vec3.atCenterOf(on).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
			Follow.stand();
			Follow.aimExact(p, pt);
			// (place_click_clock) aimed at this cell for PlaceClock.AIM_MS with no block in it: the cell fails, and the caller's
			// own ways for a cell that will not take a block go on. test heel's night shelter: a one-layer snow in a wall cell took
			// the crosshair before the face aimed at, no click went, and five minutes the step stood with no clock of its own
			if (timed && clock.aimed(cell.asLong(), now)) {
				Exchange.emit("obtain", "action", "place gave up", "x", cell.getX(), "y", cell.getY(), "z", cell.getZ(), "on", on.toShortString(),
					"face", face.getName(), "sight", Work.sight(mc), "clicks", clicks, "s", PlaceClock.AIM_MS / 1000);
				return ObtainSteps.Result.FAIL;
			}
			return ObtainSteps.Result.RUN;
		}

		void startTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			// (shelter_jump_top) in a jump the face is the top of the block under the jump's cell
			BlockPos cell = jumping ? jumpCell : this.cell, on = jumping ? jumpCell.below() : this.on;
			Direction face = jumping ? Direction.UP : this.face;
			if (cell == null || on == null || p == null || mc.gameMode == null) return;
			if (!(mc.hitResult instanceof BlockHitResult bh) || bh.getType() != HitResult.Type.BLOCK) return;
			// on the face aimed at; or (the autopilot's place_into_replaceable, a fix of 13 Nov 2026, on) on what fills the cell itself
			// when the game puts the block in its place: a one-layer snow or short grass in the cell takes the crosshair before the
			// face under it (the aim found that face with a clip through what has no collision), and a click on it is a placement
			// into the cell, as for a player
			boolean aimed = bh.getBlockPos().equals(on) && bh.getDirection() == face;
			boolean into = !aimed && bh.getBlockPos().equals(cell) && intoReplaceableOn() && placesInto(p, bh, cell);
			if (!aimed && !into) return;
			if (!item.test(p.getMainHandItem())) return;
			// a click on a block with a use of its own goes only crouched, as a player places against a crafting table: unsneaked
			// it opens the block's menu, and the night shelter's clicks opened a crafting table over 150 times with no block
			// placed. The crouch is held from the tick before (tick, crouchFor), so the server has it before the click
			if (useNeedsCrouch(p.level(), bh.getBlockPos()) && !p.isShiftKeyDown()) return;
			long now = System.currentTimeMillis();
			if (now - clickAt < 300) return;
			clickAt = now;
			InteractionResult r = AfkHelperClient.useOn(p, InteractionHand.MAIN_HAND, bh);
			if (r.consumesAction()) Game.swingUse(p, InteractionHand.MAIN_HAND);
			if (++clicks % 8 == 1) Exchange.emit("obtain", "action", "place click", "x", cell.getX(), "y", cell.getY(), "z", cell.getZ(),
				"on", into ? bh.getBlockPos().toShortString() : on.toShortString(), "face", (into ? bh.getDirection() : face).getName(), "result", r.toString(),
				"clicks", clicks, "into", into);
		}

		int clicks;

		/** The game puts the block in hand into {@code cell} for a click on this hit (a replaceable block there), and it may go there. */
		static boolean placesInto(LocalPlayer p, BlockHitResult bh, BlockPos cell) {
			var held = p.getMainHandItem();
			if (held.isEmpty() || !(held.getItem() instanceof net.minecraft.world.item.BlockItem)) return false;
			var ctx = new net.minecraft.world.item.context.BlockPlaceContext(
				new net.minecraft.world.item.context.UseOnContext(p.level(), p, InteractionHand.MAIN_HAND, held, bh) {});
			return ctx.getClickedPos().equals(cell) && ctx.canPlace();
		}

		boolean has(LocalPlayer p) {
			var in = p.getInventory();
			for (int i = 0; i < 36; i++) if (item.test(in.getItem(i))) return true;
			return false;
		}

		/**
		 * (shelter_jump_top) the jump in hand: the cell it is for, the look held through it (yaw, pitch), the jumps made for the
		 * cell, the last one's time, whether the key is down, and the cells given up after five jumps with no block. jumping: the
		 * last call was a jump's, so the click goes on the jump's face (a plain tick in between sets it back).
		 */
		boolean jumping;
		BlockPos jumpCell;
		float[] jumpLook;
		int jumps;
		long jumpAt;
		boolean jumpHeld;
		final java.util.Set<BlockPos> jumpsGaveUp = new java.util.HashSet<>();

		/**
		 * (the autopilot's shelter_jump_top, a fix of 13 Nov 2026, on) a block into {@code target} on the top face of the block
		 * under it, clicked from the top of a jump, as a player puts a block on a wall over the head: from the ground the eye is
		 * under that face. The look is set on the ground, toward the face as the eye will see it near the jump's top, and held
		 * through the jump; the click is startTick's, once the crosshair is on that face. RUN while it goes on, DONE once the cell
		 * is solid, FAIL when it cannot (no such face in sight from the jump's top, or five jumps with no block in the cell).
		 */
		ObtainSteps.Result jumpTick(Minecraft mc, LocalPlayer p, BlockPos target, long now) {
			ObtainSteps.Result r = jumpAim(mc, p, target, now);
			// (and the jump's face crouched where a click uses that block, held through the jump)
			crouchFor(mc, r == ObtainSteps.Result.RUN && jumping && jumpCell != null && useNeedsCrouch(p.level(), jumpCell.below()));
			return r;
		}

		private ObtainSteps.Result jumpAim(Minecraft mc, LocalPlayer p, BlockPos target, long now) {
			Level level = p.level();
			settleJump(mc, p, now);
			if (solid(level, target)) { letGo(mc); jumping = false; return ObtainSteps.Result.DONE; }
			if (jumpsGaveUp.contains(target)) { jumping = false; return ObtainSteps.Result.FAIL; }
			if (!target.equals(jumpCell)) {
				// the look is worked out on the ground; a cell with no face to be had fails without taking the Placer from its own
				if (!p.onGround()) return ObtainSteps.Result.RUN;
				float[] look = jumpLook(level, p, target);
				if (look == null) { jumping = false; return ObtainSteps.Result.FAIL; }
				jumpCell = target.immutable();
				jumpLook = look;
				jumps = 0;
			}
			if (!has(p)) { jumping = false; return ObtainSteps.Result.FAIL; }
			jumping = true;
			if (!ObtainSteps.hold(mc, p, item, itemName)) return ObtainSteps.Result.RUN;
			float dy = Mth.wrapDegrees(jumpLook[0] - p.getYRot()), dp = jumpLook[1] - p.getXRot();
			MouseTurn.toward(p, p.getYRot() + Mth.clamp(dy, -14f, 14f), p.getXRot() + Mth.clamp(dp, -10f, 10f), 0.1f);
			// in the air, or the key down a moment ago: the look held, the click is startTick's
			if (jumpHeld || !p.onGround()) return ObtainSteps.Result.RUN;
			if (jumps >= 5) {
				jumpsGaveUp.add(jumpCell);
				jumping = false;
				Exchange.emit("obtain", "action", "place jump gave up", "x", target.getX(), "y", target.getY(), "z", target.getZ(), "jumps", jumps);
				return ObtainSteps.Result.FAIL;
			}
			if (Math.abs(dy) > 1.5f || Math.abs(dp) > 1.5f || now - jumpAt < 700) return ObtainSteps.Result.RUN;
			Follow.stand();
			HeldKeys.set(mc.options.keyJump, true);
			jumpHeld = true;
			jumpAt = now;
			if (++jumps == 1) Exchange.emit("obtain", "action", "place jump", "x", target.getX(), "y", target.getY(), "z", target.getZ(),
				"on", jumpCell.below().toShortString());
			return ObtainSteps.Result.RUN;
		}

		/** The aim of this tick is on a block a click uses (useNeedsCrouch), and whether the Placer holds the crouch for it. */
		private boolean crouchWanted, crouchHeld;

		/**
		 * The crouch for a click on a block with a use of its own: held while such a face is aimed at, let go once it is not
		 * (another face, the cell done or given up). Only a crouch the Placer pressed is let go, never the shelter's own in its
		 * wait.
		 */
		void crouchFor(Minecraft mc, boolean want) {
			if (want) {
				HeldKeys.set(mc.options.keyShift, true);
				crouchHeld = true;
			} else uncrouch(mc);
		}

		/** The Placer's crouch let go, if it holds one; for its callers' stop too. */
		void uncrouch(Minecraft mc) {
			if (!crouchHeld) return;
			HeldKeys.set(mc.options.keyShift, false);
			crouchHeld = false;
		}

		/** The jump key back up once the buddy is off the ground, or a moment after the press (held on, it jumps again on landing). */
		void settleJump(Minecraft mc, LocalPlayer p, long now) {
			if (jumpHeld && (!p.onGround() || now - jumpAt > 250)) letGo(mc);
		}

		void letGo(Minecraft mc) {
			if (!jumpHeld) return;
			HeldKeys.set(mc.options.keyJump, false);
			jumpHeld = false;
		}

		/**
		 * The look for a click on the top face of the block under {@code target} from near the top of a jump where the buddy
		 * stands (yaw, pitch); null when there is none: the cell taken or wet, no whole block under it, the face out of reach or
		 * out of sight from there, no room over the head for the jump, or the cell in the way of the buddy's own body.
		 */
		static float[] jumpLook(Level level, LocalPlayer p, BlockPos target) {
			if (!level.getBlockState(target).canBeReplaced() || !level.getFluidState(target).isEmpty()) return null;
			BlockPos under = target.below();
			if (!placeFace(level, under)) return null;
			// a jump lifts the eye about 1.25; a little less for the look, so the face is in sight over most of the jump
			Vec3 top = p.getEyePosition().add(0, 1.2, 0);
			Vec3 pt = Vec3.atCenterOf(under).add(0, 0.5, 0);
			if (top.y < pt.y + 0.3 || top.distanceTo(pt) > 4.3) return null;
			if (!level.noCollision(p, p.getBoundingBox().move(0, 1.0, 0))) return null;
			if (p.getBoundingBox().move(0, 1.25, 0).intersects(new net.minecraft.world.phys.AABB(target))) return null;
			BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(top, pt.add(0, -0.02, 0),
				net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
			if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(under) || hit.getDirection() != Direction.UP) return null;
			double dx = pt.x - top.x, dy = pt.y - top.y, dz = pt.z - top.z;
			return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))};
		}
	}

	/**
	 * The night in the ground. Under the open sky: the three blocks under the buddy broken one by one (each only when what
	 * lies under it holds it and no lava or water is near), so that it stands at the bottom of a hole one wide and three
	 * deep; then every open side of its two cells and the cell over its head shut with blocks, the top against the walls.
	 * Underground the same without the digging. Then still until the morning, and out again by a pillar (the walker's).
	 */
	static final class Shelter extends ObtainSteps.Exec {
		final ObtainSteps.Breaker breaker = new ObtainSteps.Breaker();
		final Placer placer = new Placer(ObtainSafe::shelterBlock, "blocks");
		BlockPos bottom;
		int dug, extra, elsewhere;
		/**
		 * (shelter_dig_here) the standing cell dug in under: two down and a block over the head; null till one is chosen.
		 * prop: the block beside the hole's mouth that the top goes against when nothing else is there (propSince: when the
		 * first cell was dug, the dug block still on its way into the bag). nearSite: the site is a cell within two steps to dig
		 * in at, not one of three blocks of ground; nearTried: those walked to already; refusedAt: the last cell whose refusal
		 * was said.
		 */
		BlockPos here, prop, refusedAt, nearLook;
		boolean propDone, nearSite;
		long propSince;
		final java.util.Set<BlockPos> nearTried = new java.util.HashSet<>();
		/**
		 * (the autopilot's shelter_dig_clock, a fix of 13 Nov 2026, on) the dig's progress clock: digAt the standing cell the dig
		 * began at (a step to a neighbouring cell keeps it), digSince when, dugAt the last block dug, mealAt the last time a meal
		 * held the hand. noDig once it ran out: no more digging down, the buddy shuts in on the spot from the bag, walls first.
		 */
		BlockPos digAt;
		long digSince, dugAt, mealAt;
		boolean noDig;
		/**
		 * (the autopilot's shelter_stuck_way_out, a fix of 14 Nov 2026, on) the standing cell a try elsewhere kept the shut-in on
		 * the spot at (DigIn.keepNoDig); null when none is kept.
		 */
		BlockPos noDigKeptAt;
		/**
		 * (the autopilot's shelter_refused_walls, a fix of 13 Nov 2026, on) the dig stopped short of its depth at this spot: the
		 * ground under the feet no ground to dig, or a block that would not break.
		 */
		boolean stoppedShort;
		/**
		 * (the autopilot's shelter_blocks_first, a fix of 13 Nov 2026, on) blocks from the ground round the spot before the
		 * shelter is built: gatherHome the standing cell it began at, gatherCell the cell being broken, gathered the cells broken
		 * (offsets from gatherHome), gatherTried those not to try again, gatherSince when it began, lastBreakAt the last break
		 * (its drop a moment from showing), gatherDecided once asked, gatherDone once over.
		 */
		BlockPos gatherHome, gatherCell;
		final List<int[]> gathered = new ArrayList<>();
		final java.util.Set<BlockPos> gatherTried = new java.util.HashSet<>();
		final ObtainSteps.Pickup gatherPickup = new ObtainSteps.Pickup();
		long gatherSince, lastBreakAt;
		boolean gatherDecided, gatherDone;
		/**
		 * (the autopilot's shelter_hand_dig, a fix of 13 Nov 2026, on) handWalk: the site is a cell to dig in at by hand, walked
		 * to from wherever the buddy stands; handDigs: such walks so far.
		 */
		boolean handWalk;
		int handDigs;
		/** (shelter_flat_after_hand) walks to flat ground after the hand digs were spent. */
		int flatWalks;
		long handLookAt;
		/**
		 * (the autopilot's shelter_down_from_tree, a fix of 14 Nov 2026, on) treeGround: the ground cell walked down to from a
		 * tree, since treeSince; treeGiven once the walk down failed or found no ground, for the rest of this shelter; treeWalks:
		 * the walks down begun.
		 */
		BlockPos treeGround;
		long treeSince;
		boolean treeGiven;
		int treeWalks;
		/**
		 * (the autopilot's shelter_logs_first, a fix of 14 Nov 2026, on) logs for blocks: logsRun while the step goes on, since
		 * logsSince; logTarget the log being broken, logTried those given up, logBrokeAt the last one broken (its drop a moment
		 * from showing), logRuns the steps begun; planks the craft of the planks once the logs are in, since planksSince.
		 */
		boolean logsRun;
		long logsSince, logBrokeAt, planksSince;
		BlockPos logTarget;
		final java.util.Set<BlockPos> logTried = new java.util.HashSet<>();
		final ObtainSteps.Breaker logBreaker = new ObtainSteps.Breaker();
		final ObtainSteps.Pickup logPickup = new ObtainSteps.Pickup();
		int logRuns;
		/** (shelter_logs_keep_tries) the logs and blocks the bag held when the logs step began. */
		int logsAtStart, blocksAtStart;
		ObtainSteps.Craft planks;
		/** (shelter_flat_walk) the last look for a walk by hand found neither a cell to dig in nor flat ground. */
		boolean handNone;
		/**
		 * (the autopilot's shelter_none_go_on, a fix of 14 Nov 2026, on) mayGiveUp: the caller takes a give-up (the night's hole of
		 * the whole order by Soprano), off for every other shelter; noWay once given up: no way to shelter here.
		 */
		boolean mayGiveUp, noWay;
		/** The last wait said ("waiting open", "waiting shut") and when: the live watch tells a wait in the open from one shut in. */
		String waitSaid;
		long waitSaidAt;
		/** Cells where it could not shut itself in: no site within two blocks of them. */
		final java.util.Set<BlockPos> bad = new java.util.HashSet<>();
		boolean sealed, open;
		long since = System.currentTimeMillis(), noted, stuckSince;
		/** The cells it shut with a block of its own: the morning breaks the roof only when it is one of them. */
		final java.util.Set<BlockPos> placed = new java.util.HashSet<>();

		/** For a wound and not the night: done once healed, or after a while when the food bar does not heal. */
		final boolean wound;
		/** Dug in from shooters: done once none has seen the buddy for a few seconds. */
		boolean duck;
		/** From monsters on their way under the ground: the walls at once, no digging down first. */
		boolean walls;
		long lastShooter = System.currentTimeMillis();

		Shelter() { this(false); }

		Shelter(boolean wound) { this.wound = wound; }

		/** Where it is: for the status (five minutes of a night shelter that never shut said nothing). */
		String phase = "";

		String detail() { return phase + ", dug " + dug + (sealed ? ", shut" : "") + (bottom != null ? ", bottom " + bottom.toShortString() : ""); }

		/** Down under the ground at night, with a step that wants the surface: until the morning. */
		boolean tillMorning;

		boolean needed(LocalPlayer p, long now) {
			if (needsShelter(p)) return true;
			if (tillMorning && night(p.level())) return true;
			// shut in for the night and monsters still by the hole in the morning: stay in until they are gone, till the middle
			// of the morning at most. out at 1000 it met two skeletons and a creeper at the hole's mouth, in the shade where
			// they do not burn, and was blown up
			if (!wound && sealed && (shooterNear(p) || !foes(p).isEmpty())) {
				long t = Math.floorMod(p.level().getOverworldClockTime(), 24000L);
				if (t < 4000) return true;
			}
			if (!wound) return false;
			// a shooter still about that sees it: not out of the hole yet, for three minutes at most. Ducked from shooters it
			// stays down a few seconds after the last one is out of sight (a skeleton's aggression only shows while it draws)
			if (shooterNear(p) && (now - since < 180_000 || duck)) { lastShooter = now; return true; }
			// walled in from monsters under the ground: while one is about (a zombie stands by the wall a while)
			if (duck && !foes(p).isEmpty()) { lastShooter = now; return true; }
			if (duck && now - lastShooter < 6000) return true;
			// and healed nearly full before it goes back out to them, when it can heal (Soprano: until 18)
			if (duck && p.getHealth() < 18 && canHeal(p) && now - since < 240_000) return true;
			if (duck) return false;
			if (p.getHealth() >= p.getMaxHealth() - 2) return false;
			return now - since < (canHeal(p) ? 240_000 : 45_000);
		}

		/** Out of the water before the hole, when the night finds the buddy swimming. */
		Dry dry;

		/** Out under the ground, away from shooters that stayed by the hole: 24 blocks, then the next step takes over. */
		ObtainSteps.Tunnel away;
		final ObtainSteps.Pickup awayPickup = new ObtainSteps.Pickup();

		ObtainSteps.Result tick(Minecraft mc, LocalPlayer p, long now) {
			Level level = p.level();
			// (shelter_jump_top) the jump key back up once off the ground: the step returns in the air before the placer is asked
			placer.settleJump(mc, p, now);
			// three minutes down and the shooters still by the hole: no climb out among them, a tunnel away under the ground
			// or twenty seconds that a side would not shut, under the ground: away rather than wait in the open cell
			boolean stuck = stuckSince != 0 && now - stuckSince > 20_000 && !level.canSeeSky(p.blockPosition());
			if (duck && (now - since >= 180_000 || stuck) && (shooterNear(p) || !foes(p).isEmpty()) && !needsShelter(p)) {
				uncrouch(mc);
				if (away == null) {
					double x = 0, z = 0;
					for (var m : level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(24, 12, 24)))
						if (m.isAlive()) { x += m.getX() - p.getX(); z += m.getZ() - p.getZ(); }
					double len = Math.max(1e-6, Math.hypot(x, z));
					BlockPos goal = BlockPos.containing(p.getX() - x / len * 24, p.getY(), p.getZ() - z / len * 24);
					away = new ObtainSteps.Tunnel(p, p.getBlockY(), awayPickup, goal);
					Exchange.emit("obtain", "action", "shelter", "what", "tunnels away from shooters", "x", goal.getX(), "z", goal.getZ());
				}
				if (away.steps >= 24) return ObtainSteps.Result.DONE;
				ObtainSteps.Result r = away.tick(mc, p, now);
				return r == ObtainSteps.Result.FAIL ? ObtainSteps.Result.DONE : ObtainSteps.Result.RUN;
			}
			if (!needed(p, now)) {
				uncrouch(mc);
				// morning: the roof off, and the walk out is the next step's (the walker pillars up out of the hole)
				BlockPos roof = p.blockPosition().above(2);
				// never a roof with water or lava over or beside it: it once opened its roof into an aquifer in the morning and
				// stood in the water, where no station goes down and no tunnel starts; the walls lead out instead
				if (sealed && !open && (ObtainSteps.wet(level, roof) || !level.getFluidState(roof).isEmpty())) open = true;
				// and only a roof it placed itself: the rock over a shelter under the ground stays, as does whatever stands over
				// a cell it was not shut in (moved, or respawned under someone's build)
				if (sealed && !open && placed.contains(roof) && solid(level, roof) && level.getBlockEntity(roof) == null) {
					ObtainSteps.Result r = breaker.tick(mc, p, roof, now);
					if (r == ObtainSteps.Result.RUN) return r;
					open = true;
				}
				Exchange.emit("obtain", "action", "shelter", "what", wound ? "healed" : "morning", "s", (now - since) / 1000, "hp", p.getHealth());
				return ObtainSteps.Result.DONE;
			}
			// in the water: to land first, the hole is dug on a floor. at sea after dusk it waited for a floor under it that
			// never came, a minute without a word, until a drowned killed it in four blows (an order of Soprano's, whose route
			// never looks at the water the way the buddy's own steps do)
			if (!sealed && (p.isInWater() || wetUnder(p))) {
				if (dry == null) {
					dry = new Dry();
					Exchange.emit("obtain", "action", "shelter", "what", "to land first");
				}
				phase = "to land";
				ObtainSteps.Result r = dry.tick(mc, p, now);
				if (r == ObtainSteps.Result.RUN) return r;
				// (the autopilot's shelter_sea_give_up, a fix of 20 Nov 2026, on) at sea with no dry cell in the land search's reach (64)
				// and nothing under the feet to plug: no way to shelter here, and the order's step goes on (Soprano's own walk out of
				// open water looks further and had found land 96 blocks off). The failed Dry was dropped and a fresh one failed the next
				// tick, 13,523 ticks of "to land first" afloat in one spot, 17.5 minutes of a night and a storm (heel-111-mc2 r1, look 184)
				if (r == ObtainSteps.Result.FAIL && mayGiveUp && seaGiveUpOn() && "no dry cell near".equals(dry.why)
						&& (p.isInWater() || wetUnder(p))) {
					noWay = true;
					Exchange.emit("obtain", "action", "shelter", "what", "no way to shelter here: at sea, no land in reach: on with the order",
						"x", p.getBlockX(), "y", p.getBlockY(), "z", p.getBlockZ());
					dry = null;
					return ObtainSteps.Result.FAIL;
				}
				dry = null;
			}
			if (!p.onGround()) return ObtainSteps.Result.RUN;
			BlockPos f = p.blockPosition();
			// from shooters: three down where it stands when the ground is good, or else walled in where it stands, never a walk
			// to a site (on the slope of a cave the walk and the arrows' knock-back took it down four blocks and three arrows)
			if (duck && bottom == null && dug == 0 && (walls || !diggable(level, p, f))) bottom = f;
			// (the autopilot's shelter_down_from_tree, a fix of 14 Nov 2026, on) on leaves or a log, or more than four over the ground
			// under the column: down to the nearest ground first, where a hole can be dug and the sites lie. A live look at the test
			// heel: a bare start at night on oak leaves in a forest's canopy, the floor 5 to 9 below, "no hole here, shut in on the
			// spot" with no block in the bag and nothing under the feet to dig, then "shut but for 8 cells" until a phantom and
			// spiders drove the buddy down
			// (the autopilot's shelter_logs_first, a fix of 14 Nov 2026, on) logs for blocks, then the shelter again where the buddy
			// stands
			if (logsRun) {
				ObtainSteps.Result l = logsTick(mc, p, level, f, now);
				if (l == ObtainSteps.Result.RUN) return l;
			}
			if (downFromTreeOn() && !treeGiven) {
				ObtainSteps.Result t = downFromTree(mc, p, level, f, now);
				if (t == ObtainSteps.Result.RUN) return t;
			}
			// (the autopilot's shelter_blocks_first, a fix of 13 Nov 2026, on) with few blocks to build with and no hole to dig here
			// or near: cells of grass or dirt round the spot broken by hand first, and their dirt picked up
			if (!gatherDone && !duck && !walls && !wound && !sealed && here == null && bottom == null && dug == 0 && !nearSite && !handWalk) {
				ObtainSteps.Result g = blocksFirst(mc, p, level, f, now);
				if (g == ObtainSteps.Result.RUN) return g;
			}
			// (the autopilot's shelter_dig_here, a fix of 13 Nov 2026, on) with no three blocks of ground under the feet: two down
			// where the buddy stands, as a player digs in, and a block over the head, with no walk to a site. test heel's first
			// night deaths: 10 s stuck in a pit on the walk to a site and killed there, three sites tried in a minute and none shut.
			// A cell refused (water or lava by the hole, a cave under it, stone and no pickaxe) gives the next one within two
			// steps, and with none of those the site walk as before
			if (here == null && !duck && !walls && bottom == null && dug == 0 && open(level, f) && !diggable(level, p, f) && digHereOn()
					&& bad.stream().noneMatch(b -> Math.abs(b.getX() - f.getX()) <= 2 && Math.abs(b.getZ() - f.getZ()) <= 2)) {
				String why = digInRefusal(level, p, f);
				if (why == null) {
					here = f.immutable();
					site = null;
					nearSite = false;
					handWalk = false;
					Exchange.emit("obtain", "action", "shelter", "what", "digs in here", "x", f.getX(), "y", f.getY(), "z", f.getZ(), "blocks", shelterBlocks(p));
				} else {
					if (!f.equals(refusedAt)) {
						refusedAt = f.immutable();
						Exchange.emit("obtain", "action", "shelter", "what", "no hole here", "why", why, "x", f.getX(), "y", f.getY(), "z", f.getZ());
					}
					// (looked for once a cell: the same cell again finds what it found, and the site walk takes over)
					if (!nearSite || site == null) {
						BlockPos near = f.equals(nearLook) ? null : digInNear(level, p, f, nearTried);
						nearLook = f.immutable();
						nearSite = near != null;
						if (near != null) {
							site = near;
							siteSince = now;
							nearTried.add(near);
							Exchange.emit("obtain", "action", "shelter", "what", "digs in a step off", "x", near.getX(), "y", near.getY(), "z", near.getZ());
						}
					}
				}
			}
			// under the open sky: to a spot within a few steps with three blocks of ground under it, and dig there
			// (shelter_hand_dig: the walk to a cell to dig in at by hand goes from wherever the buddy stands, a half-shut cell too)
			if (here == null && bottom == null && dug == 0 && (handWalk && site != null || open(level, f) && !diggable(level, p, f))) {
				// (shelter_hand_dig) there: the dig below takes it from here
				if (handWalk && f.equals(site)) handWalk = false;
				if (!nearSite && (site == null || now - siteSince > 15_000)) { site = site(level, p, bad); siteSince = now; }
				// a block off counts as there: the walker calls a cell beside it arrived and stops, and it stood two minutes a
				// block from its site on the sand at dusk; and a site not reached in twenty seconds is given up for walls where it
				// stands
				if (site != null && !f.equals(site) && f.distManhattan(site) > 1 && now - since < 20_000) {
					phase = "to a site " + site.toShortString();
					if (!Work.approach(mc, p, "shelter-" + site.toShortString(), Vec3.atBottomCenterOf(site), now)) site = null;
					return ObtainSteps.Result.RUN;
				}
				// a block off on the same level: a step onto it by hand, for the walker plans no walk of one cell
				if (site != null && !f.equals(site) && f.distManhattan(site) <= 1 && now - since < 25_000) {
					phase = "steps onto the site " + site.toShortString();
					Vec3 mid = Vec3.atBottomCenterOf(site);
					Follow.aim(p, new Vec3(mid.x, p.getEyeY() - 1.0, mid.z));
					HeldKeys.set(mc.options.keyShift, false);
					HeldKeys.set(mc.options.keyUp, true);
					stepping = true;
					return ObtainSteps.Result.RUN;
				}
				if (site == null && now - noted > 30_000) { noted = now; Exchange.emit("obtain", "action", "shelter", "what", "no ground to dig in near"); }
			}
			// on the edge of a hole under its own cell (its block went, a toe on the next block holds it): into it, not
			// crouched, for crouched it stays on the edge, and the roof over the edge touches nothing (five minutes of "cannot
			// shut" on open grass, and a skeleton's arrows)
			if (bottom == null && !walls && hole(level, f)) {
				phase = "steps into the hole";
				Vec3 mid = Vec3.atBottomCenterOf(f);
				Follow.aim(p, new Vec3(mid.x, p.getEyeY() - 1.2, mid.z));
				HeldKeys.set(mc.options.keyShift, false);
				HeldKeys.set(mc.options.keyUp, true);
				stepping = true;
				return ObtainSteps.Result.RUN;
			}
			if (stepping) { HeldKeys.set(mc.options.keyUp, false); stepping = false; }
			// (the autopilot's meal_hand_hold) a meal under way: the dig and the blocks wait for the swallow, and the dig's clock
			// with them (each block put in hand cut the bite off, and the bite took the hand back from the block)
			if (!sealed && ObtainSteps.mealHold(p)) {
				phase = "waits for the meal";
				mealAt = now;
				Follow.stand();
				return ObtainSteps.Result.RUN;
			}
			// (shelter_dig_here) knocked out of the column before the hole was done: chosen afresh where the buddy stands now
			if (here != null && bottom == null && !sealed && (f.getX() != here.getX() || f.getZ() != here.getZ())) {
				here = null; prop = null; propDone = false; dug = 0;
				return ObtainSteps.Result.RUN;
			}
			// (shelter_dig_here) half way down: the block the top goes against, beside the hole's mouth
			if (here != null && bottom == null && dug == 1) {
				ObtainSteps.Result r = prop(mc, p, level, now);
				if (r == ObtainSteps.Result.RUN) return r;
			}
			// (shelter_stuck_way_out) the shut-in on the spot a try elsewhere kept holds only while the feet stay where it was kept
			if (noDigKeptAt != null && !DigIn.feetStayed(f.getX(), f.getZ(), noDigKeptAt.getX(), noDigKeptAt.getZ())) {
				noDig = false; stoppedShort = false; noDigKeptAt = null;
			}
			// down: three under the open sky; two where the buddy digs in (shelter_dig_here), open sky or a tree's crown over the hole
			if (!noDig && bottom == null && dug < (here != null ? 2 : 3) && (open(level, f) || here != null)) {
				BlockPos under = f.below();
				boolean clock = digClockOn();
				if (clock && (digAt == null || !DigIn.sameSpot(f.getX(), f.getZ(), digAt.getX(), digAt.getZ()))) {
					digAt = f.immutable();
					digSince = now;
					dugAt = 0;
				}
				if (!safeToDig(level, p, under)) {
					if (dug == 0) bottom = f;   // here it does not dig: shut where it stands
					else bottom = f;
					stoppedShort = true;
				} else if (clock && DigIn.digStalled(digSince, dugAt, mealAt, now)) {
					// (shelter_dig_clock) no block dug in 15 s: shut in here from the bag, walls first and the top last. test heel:
					// two shelters dug "dug 0" for five minutes at full hp with 13 and 36 blocks in the bag (a meal that took the hand
					// back each tick; a step back and forth between two cells that started the breaker's clock again each time)
					noDig = true;
					bottom = f;
					String block = firstShelterBlock(p);
					// (no block in the bag: the walls' own way below, one more from underfoot and then "cannot shut")
					if (block != null) Exchange.emit("obtain", "action", "shelter", "what", "no dig progress in 15 s, shut in here", "with", block,
						"x", f.getX(), "y", f.getY(), "z", f.getZ(), "dug", dug, "blocks", shelterBlocks(p));
				} else {
					phase = "digs " + under.toShortString();
					// (shelter_dig_clock) the breaker's own give-up clock kept for the spot, not started again by a step aside
					breaker.siteClock = clock;
					ObtainSteps.Result r = breaker.tick(mc, p, under, now);
					breaker.siteClock = false;
					if (r == ObtainSteps.Result.DONE) { dug++; dugAt = now; }
					else if (r == ObtainSteps.Result.FAIL) { bottom = f; stoppedShort = true; }
					return ObtainSteps.Result.RUN;
				}
			}
			if (bottom == null) bottom = f;
			if (!f.equals(bottom) && f.distSqr(bottom) > 2) bottom = f;
			// (the autopilot's shelter_refused_walls, a fix of 13 Nov 2026, on) the dig stopped short (no ground to dig with the tools
			// at hand, or a block that would not break) and the top has nothing to go against: shut in on the spot, walls first and
			// the top last, by the roof's own ways (one down where the floor breaks, else a block on a wall from a jump). test heel's
			// night on a snowy slope: the top tried first and refused, three tries elsewhere, then a wait in an open hole
			boolean refusedWalls = refusedWallsOn();
			// (the autopilot's shelter_down_from_tree, a fix of 14 Nov 2026, on) not with no block in the bag and nothing under the feet
			// to dig: the tries elsewhere take over (on the leaves it was declared with 0 blocks and waited half open)
			if (!noDig && DigIn.shutOnSpot(refusedWalls, stoppedShort, duck, open(level, f))
					&& !DigIn.shutOnSpotPointless(downFromTreeOn(), shelterBlocks(p), safeToDig(level, p, f.below()))) {
				noDig = true;
				Exchange.emit("obtain", "action", "shelter", "what", "no hole here, shut in on the spot", "x", f.getX(), "y", f.getY(), "z", f.getZ(),
					"dug", dug, "blocks", shelterBlocks(p), "with", String.valueOf(firstShelterBlock(p)));
			}
			// (shelter_refused_walls) the cells of a shut-in on the spot that would not shut, passed over for the rest
			int left = 0;
			// every open side shut; from shooters the side they shoot from first
			// (shelter_dig_clock) shut in on the spot: the walls first, for the top goes against them
			for (BlockPos c : duck ? facing(level, p, f) : noDig ? wallsFirst(f) : around(f)) {
				if (solid(level, c)) continue;
				// no block to shut it with: one more from underfoot, where the walls stay whole
				if (shelterBlocks(p) == 0 && safeToDig(level, p, f.below()) && extra < 3) {
					ObtainSteps.Result d = breaker.tick(mc, p, f.below(), now);
					if (d == ObtainSteps.Result.DONE) { extra++; bottom = null; }
					else if (d == ObtainSteps.Result.FAIL) extra = 3;
					return ObtainSteps.Result.RUN;
				}
				// something in the cell that is no whole block and takes no block in its place (its own bed, put down for a night
				// the monsters about refused it: seven minutes it tried to shut the bed's cell): broken first, the bed back in the
				// bag, then the block
				BlockState in = level.getBlockState(c);
				if (!in.isAir() && !in.canBeReplaced() && in.getDestroySpeed(level, c) >= 0) {
					phase = "clears " + c.toShortString();
					ObtainSteps.Result b = breaker.tick(mc, p, c, now);
					if (b == ObtainSteps.Result.RUN) return b;
				}
				phase = "shuts " + c.toShortString();
				placed.add(c.immutable());
				ObtainSteps.Result r = placer.tick(mc, p, c);
				if (r == ObtainSteps.Result.RUN) return r;
				// no face of a neighbour in sight (the cell behind it over the step of a staircase, with a hole under it): the hole
				// first, as a player does, and its top is the face for this one
				if (r == ObtainSteps.Result.FAIL) {
					BlockPos under = c.below();
					if (!solid(level, under) && level.getBlockState(under).canBeReplaced() && !under.equals(f) && !under.equals(f.above())
							&& level.getFluidState(under).isEmpty()) {
						ObtainSteps.Result u = placer.tick(mc, p, under);
						if (u != ObtainSteps.Result.FAIL) return ObtainSteps.Result.RUN;
					}
					// the roof of a box on open ground touches nothing: a block on top of one of the walls first, and the roof against
					// its side (else eight walls and no roof)
					if (c.equals(f.above(2))) {
						for (Direction d : Direction.Plane.HORIZONTAL) {
							BlockPos n = c.relative(d);
							if (!solid(level, n.below()) || !level.getBlockState(n).canBeReplaced() || !level.getFluidState(n).isEmpty()) continue;
							ObtainSteps.Result u = placer.tick(mc, p, n);
							if (u != ObtainSteps.Result.FAIL) return ObtainSteps.Result.RUN;
						}
					}
				}
				// walled in on open ground from shooters: the roof is there only when something touches it (from inside, the top of
				// a wall is out of sight). So once the walls stand, one down: the old head cell is the roof's cell then, the walls
				// round it are what the roof goes against, and the ground round the new feet is wall. Walls alone let a skeleton on
				// the slope beside it shoot in from above, at one block
				// (shelter_dig_clock: shut in on the spot after a dig with no progress, the same)
				if (r == ObtainSteps.Result.FAIL && (duck || noDig) && c.equals(f.above(2)) && wallsUp(level, f) && safeToDig(level, p, f.below()) && extra < 3) {
					phase = "one down, for a roof";
					ObtainSteps.Result d = breaker.tick(mc, p, f.below(), now);
					if (d == ObtainSteps.Result.DONE) { extra++; bottom = null; }
					else if (d == ObtainSteps.Result.FAIL) extra = 3;
					return ObtainSteps.Result.RUN;
				}
				// (the autopilot's shelter_jump_top, a fix of 13 Nov 2026, on) shut in on the spot, the walls up, the top with nothing to
				// go against and no going down (snow and no shovel): a block on top of a wall from the top of a jump, as a player puts
				// it there, and the top against its side. test heel's night on a snowy slope: no top, and a skeleton shot in
				// Only with a block in the bag, and past a cell beside the top that is solid already: there the jump is done before it
				// begins, and that DONE was read as progress, so with only gravel in the bag the buddy stood eight minutes in a pit
				// with walls and no top, every tick "jumping", and the walled wait, the stuck clock and "cannot shut" never ran
				// (18 Nov 2026, test heel).
				if (r == ObtainSteps.Result.FAIL && noDig && c.equals(f.above(2)) && wallsUp(level, f) && jumpTopOn() && placer.has(p)) {
					for (Direction d : Direction.Plane.HORIZONTAL) {
						BlockPos n = c.relative(d);
						if (solid(level, n)) { placer.letGo(mc); placer.jumping = false; continue; }
						ObtainSteps.Result u = placer.jumpTick(mc, p, n, now);
						if (u == ObtainSteps.Result.FAIL) continue;
						if (u == ObtainSteps.Result.RUN) phase = "jumps to put a block on " + n.below().toShortString();
						return ObtainSteps.Result.RUN;
					}
				}
				// (shelter_dig_clock) the walls up and no top to be had: the walls hold off what walks, better than a walk elsewhere
				if (r == ObtainSteps.Result.FAIL && (duck || noDig && wallsUp(level, f)) && c.equals(f.above(2))) {
					if (now - noted > 30_000) {
						noted = now;
						Exchange.emit("obtain", "action", "shelter", "what", "walled, no top: waits", "x", c.getX(), "y", c.getY(), "z", c.getZ(), "blocks", shelterBlocks(p));
					}
					continue;
				}
				// the roof of a night shelter on open ground touches nothing: down after all, where the ground will be dug (not after
				// the dig's clock ran out: that was the loop between digging and shutting)
				// (the autopilot's shelter_place_face, a fix of 13 Nov 2026, on: only where the dig below runs, open ground or dug in
				// here; else this cell will not shut, and 20 s later the buddy tries elsewhere)
				if (r == ObtainSteps.Result.FAIL && DigIn.downAfterAll(placeFaceOn(), duck, noDig, c.equals(f.above(2)), dug, diggable(level, p, f), open(level, f) || here != null)) {
					bottom = null; dug = 0;
					return ObtainSteps.Result.RUN;
				}
				// (shelter_dig_here) dug in and the top with nothing to go against (no prop beside the mouth): one more down, and the
				// top goes in the ground between the hole's walls
				if (r == ObtainSteps.Result.FAIL && here != null && c.equals(f.above(2)) && extra < 1 && safeToDig(level, p, f.below())) {
					phase = "one down, for the top";
					ObtainSteps.Result d = breaker.tick(mc, p, f.below(), now);
					if (d == ObtainSteps.Result.DONE) { extra++; bottom = null; }
					else if (d == ObtainSteps.Result.FAIL) extra = 1;
					return ObtainSteps.Result.RUN;
				}
				if (r == ObtainSteps.Result.FAIL) {
					// a side with nothing to put a block against (an open cave round it): one down, and the floor round it is the wall
					// (three minutes it waited in a cave with a skeleton about)
					if (safeToDig(level, p, f.below()) && extra < 3 && !c.equals(f.above(2))) {
						phase = "one down, for a wall " + c.toShortString();
						ObtainSteps.Result d = breaker.tick(mc, p, f.below(), now);
						if (d == ObtainSteps.Result.DONE) { extra++; bottom = null; }
						else if (d == ObtainSteps.Result.FAIL) extra = 3;
						return ObtainSteps.Result.RUN;
					}
					if (stuckSince == 0) stuckSince = now;
					if (now - noted > 30_000) { noted = now; Exchange.emit("obtain", "action", "shelter", "what", "cannot shut", "x", c.getX(), "y", c.getY(), "z", c.getZ(), "blocks", shelterBlocks(p)); }
					// twenty seconds and still not shut: another site, not this one again (on a mountain's slope it waited seven
					// minutes for a roof that would not go on, and a skeleton shot it from 13 to 1)
					// (the autopilot's shelter_hand_dig, a fix of 13 Nov 2026, on) with an empty bag: a cell within 16 where two of ground
					// come out by hand, rather than another spot of the same kind or a wait half shut. test heel: three tries elsewhere
					// on grass over stone with no block in the bag, "shut but for 2 cells" under a skeleton's arrows, 20 to 5 hp, until
					// the autopilot's own cover dug two down in dirt by hand and held till the morning
					// (looked for once in 10 s: a look is some thousand columns)
					// (the autopilot's shelter_stuck_way_out, a fix of 14 Nov 2026, on) once the three tries elsewhere are spent, the
					// dig-in by hand is the way out with blocks in the bag too: a live look at the test heel, 12 logs and an axe, a
					// wait half shut for good till a stray shot in through the open side
					boolean stuckWayOut = stuckWayOutOn();
					boolean late = !duck && now - stuckSince > 20_000;
					// (the autopilot's shelter_skip_tries, a fix of 14 Nov 2026, on) too few blocks and no site to dig within 16: no
					// tries elsewhere, which kept the same feet three times 20 s. A live look at the test heel: a night start with an
					// empty bag on bare stone, a stony shore rim
					int blocksNow = shelterBlocks(p);
					if (late && elsewhere < DigIn.ELSEWHERE_TRIES && skipTriesOn() && DigIn.fewBlocks(blocksNow)
							&& DigIn.skipTries(true, blocksNow, noSite(level, p, f, bad))) {
						elsewhere = DigIn.ELSEWHERE_TRIES;
						Exchange.emit("obtain", "action", "shelter", "what", "no tries elsewhere", "why", "no site to dig and too few blocks",
							"x", f.getX(), "y", f.getY(), "z", f.getZ(), "blocks", blocksNow);
					}
					boolean spent = elsewhere >= DigIn.ELSEWHERE_TRIES;
					boolean handAsk = DigIn.handDig(handDigOn(), digHereOn(), duck, blocksNow, handDigs, DigIn.triesSpent(stuckWayOut, elsewhere));
					// (the autopilot's shelter_flat_after_hand, a fix of 22 Nov 2026, on) the walk to flat ground also once the three
					// hand digs are spent, FLAT_AFTER_HAND times: it was looked for only while a hand dig was still allowed, so with 9
					// blocks in the bag beside a water pocket the buddy waited 11 minutes in the open (box 3 heel-201-mc3 r1, look 220)
					boolean flatAsk = !handAsk && flatAfterHandOn() && flatWalks < FLAT_AFTER_HAND
						&& DigIn.flatWalk(flatWalkOn(), blocksNow, DigIn.triesSpent(stuckWayOut, elsewhere));
					BlockPos hand = null;
					boolean flat = false;
					if (late && now - handLookAt > 10_000 && (handAsk || flatAsk)) {
						handLookAt = now;
						hand = handAsk ? handSite(level, p, f, bad) : null;
						// (the autopilot's shelter_flat_walk, a fix of 14 Nov 2026, on) no cell to dig in by hand: flat ground within 24
						// where the four walls stand, with blocks enough for them and the top. The test heel's second night on a snowy
						// slope: a wall cell over a drop would not shut with 13 blocks in the bag, and the wait went on 2 min 20 s
						// after the third try, till a creeper drove the buddy off to flat ground where the shut-in took 5 s
						if (hand == null && DigIn.flatWalk(flatWalkOn(), blocksNow, DigIn.triesSpent(stuckWayOut, elsewhere))) {
							hand = flatSite(level, p, f, bad);
							flat = hand != null;
						}
						handNone = hand == null;
					}
					if (late && (hand != null || elsewhere < DigIn.ELSEWHERE_TRIES)) {
						if (hand != null && flat && !handAsk) flatWalks++;
						else if (hand != null) handDigs++;
						else elsewhere++;
						bad.add(f.immutable());
						bottom = null; site = null; siteSince = 0; dug = 0; extra = 0; stuckSince = 0; since = now;
						here = null; prop = null; propDone = false; nearSite = false; handWalk = false;
						// (shelter_dig_clock) a new spot gets its own dig and its own clock
						// (shelter_stuck_way_out: a try elsewhere keeps the shut-in on the spot while the feet stay where they are,
						// so the pass over the cell that will not shut still lets the other walls and the top go up)
						boolean keep = DigIn.keepNoDig(stuckWayOut, noDig, hand != null);
						noDigKeptAt = keep ? f.immutable() : null;
						noDig = keep; digAt = null; dugAt = 0; stoppedShort = keep && stoppedShort;
						if (hand != null) {
							site = hand; siteSince = now; nearSite = true; handWalk = true;
							Exchange.emit("obtain", "action", "shelter", "what", flat ? "walks to flat ground" : "digs in by hand elsewhere",
								"x", hand.getX(), "y", hand.getY(), "z", hand.getZ(), "from", f.toShortString(), "try", handDigs, "blocks", blocksNow);
						} else Exchange.emit("obtain", "action", "shelter", "what", "tries elsewhere", "x", f.getX(), "y", f.getY(), "z", f.getZ(), "try", elsewhere);
						return ObtainSteps.Result.RUN;
					}
					// (the autopilot's shelter_logs_first, a fix of 14 Nov 2026, on) too few blocks, the tries spent and no walk by hand
					// left: logs within 24 for blocks, in place of the wait in the open. A live look at the test heel: a night start
					// with an empty bag on bare stone waited in the open till morning, the logs 10 to 13 below
					if (late && DigIn.logsInsteadOfWait(logsFirstOn(), blocksNow, duck, spent, !handAsk || handNone,
							!foes(p).isEmpty() || shooterWithin(p, 12), logRuns)) {
						logsStart(mc, p, f, now, "no way to shut here");
						return ObtainSteps.Result.RUN;
					}
					// (the autopilot's shelter_none_go_on, a fix of 14 Nov 2026, on) no way to shelter left: too few blocks, the tries
					// spent, no walk by hand or to flat ground, logs first used up or nothing in reach. No wait in the open: given up
					// for now, the order's own step runs (the kit's wood walks to a log, which brings blocks too), and the caller lets
					// a new shelter look again once the bag holds blocks or logs enough or the buddy is well off from here. A live
					// look at the test heel: a night start with an empty bag on frozen-ocean ice, "cannot shut, blocks 0" every 30 s
					// for 6 minutes in the open, a creeper came and the shelter never looked again
					if (mayGiveUp && DigIn.noWayLeft(noneGoOnOn(), late, duck, blocksNow, spent, !handAsk || handNone,
							!logsFirstOn() || logRuns >= DigIn.LOG_RUNS)) {
						noWay = true;
						Exchange.emit("obtain", "action", "shelter", "what", "no way to shelter here: on with the order", "x", f.getX(), "y", f.getY(),
							"z", f.getZ(), "blocks", blocksNow, "logs", logsIn(p), "tries", elsewhere, "logruns", logRuns, "handdigs", handDigs);
						return ObtainSteps.Result.FAIL;
					}
					// (shelter_refused_walls) shut in on the spot: the other walls and the top still go up round a cell that will not
					// shut, rather than a wait with all of them open
					if (noDig && refusedWalls) { left++; continue; }
					return waits("waiting open", p, f, now);
				}
			}
			if (left > 0) {
				phase = "shut but for " + left + (left == 1 ? " cell" : " cells");
				Follow.stand();
				return waits("waiting open", p, f, now);
			}
			stuckSince = 0;
			if (!sealed) {
				sealed = true;
				Exchange.emit("obtain", "action", "shelter", "what", "shut in", "x", f.getX(), "y", f.getY(), "z", f.getZ(), "dug", dug);
				// (shelter_dig_here) where the buddy dug in, how deep, and what shut the top
				if (here != null) Exchange.emit("obtain", "action", "shelter", "what", "dug in here", "x", here.getX(), "y", here.getY(), "z", here.getZ(),
					"deep", here.getY() - f.getY(), "top", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(f.above(2)).getBlock()).getPath());
			}
			Follow.stand();
			// crouched while it waits: a crouching player's name shows through no block and not past 32 blocks, so another player
			// who comes by in the dark does not see where it hides. (only once shut in: crouched it stays on the edge of the hole)
			HeldKeys.set(mc.options.keyShift, true);
			crouched = true;
			return waits("waiting shut", p, f, now);
		}

		/**
		 * A wait, said apart: "waiting open" (a cell will not shut, or shut but for some) when it starts and every 30 s while it
		 * lasts, "waiting shut" once when it starts. The live watch read a wait in the open on ice for 6 minutes as a shelter.
		 */
		ObtainSteps.Result waits(String how, LocalPlayer p, BlockPos f, long now) {
			boolean again = how.equals("waiting open") && now - waitSaidAt > 30_000;
			if (!how.equals(waitSaid) || again) {
				waitSaid = how;
				waitSaidAt = now;
				Exchange.emit("obtain", "action", "shelter", "what", how, "phase", phase, "x", f.getX(), "y", f.getY(), "z", f.getZ(),
					"blocks", shelterBlocks(p), "hp", p.getHealth());
			}
			return ObtainSteps.Result.WAIT;
		}

		/** Holding the crouch of the wait in the hole. */
		boolean crouched;

		void uncrouch(Minecraft mc) {
			if (crouched) HeldKeys.set(mc.options.keyShift, false);
			crouched = false;
		}

		@Override
		void stop() { uncrouch(AfkHelperClient.mc()); placer.letGo(AfkHelperClient.mc()); placer.uncrouch(AfkHelperClient.mc()); }

		BlockPos site;
		long siteSince;

		/**
		 * Standing in the open: nothing overhead and nothing beside the cell over its head to shut it against (under the sky,
		 * and under a tree's leaves too, where the sky is not to be seen and the roof still has no wall).
		 */
		static boolean open(Level level, BlockPos f) {
			BlockPos roof = f.above(2);
			if (solid(level, roof)) return false;
			// (the autopilot's shelter_place_face, a fix of 13 Nov 2026, on) something to shut the top against is what the Placer
			// puts a block against: a furnace or a chest beside the cell over the head is none
			boolean faces = placeFaceOn();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = roof.relative(d);
				if (faces ? placeFace(level, n) : solid(level, n)) return false;
			}
			return true;
		}

		/**
		 * Three blocks of ground to dig under this standing cell, and solid under them; with shelter_tool_dig each one the bag's
		 * tools take out (stone only with a pickaxe).
		 */
		static boolean diggable(Level level, LocalPlayer p, BlockPos f) {
			return safeToDig(level, p, f.below()) && safeToDig(level, p, f.below(2)) && safeToDig(level, p, f.below(3));
		}

		/**
		 * The nearest standing cell under the open sky within sixteen blocks where the buddy can dig in: two deep leaves the
		 * top without a wall to shut it against (as on a buried ruin of terracotta).
		 */
		static BlockPos site(Level level, LocalPlayer p) { return site(level, p, java.util.Set.of()); }

		static BlockPos site(Level level, LocalPlayer p, java.util.Set<BlockPos> bad) {
			BlockPos f = p.blockPosition(), best = null;
			double bd = 1e9;
			// (shelter_down_from_tree) measured from the ground under the feet: from a canopy every site lay more than four below
			int base = siteBase(level, f);
			for (int dx = -16; dx <= 16; dx++) for (int dz = -16; dz <= 16; dz++) {
				BlockPos c = ObtainSteps.surface(level, f.getX() + dx, f.getZ() + dz);
				if (c == null || Math.abs(c.getY() - base) > 4 || !diggable(level, p, c) || powder(level, c)) continue;
				if (bad.stream().anyMatch(b -> Math.abs(b.getX() - c.getX()) <= 2 && Math.abs(b.getZ() - c.getZ()) <= 2)) continue;
				double d = dx * dx + dz * dz + Math.abs(c.getY() - base);
				if (d < bd) { bd = d; best = c; }
			}
			return best;
		}

		/**
		 * Powder snow in or beside the hole a site would become: no wall goes up in it, the look ends on it, and the buddy
		 * sinks in and freezes (a night of eight minutes there, the order never taken up again).
		 */
		static boolean powder(Level level, BlockPos c) {
			for (BlockPos q : BlockPos.betweenClosed(c.offset(-1, -3, -1), c.offset(1, 2, 1))) {
				if (level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)) return true;
			}
			return false;
		}

		/** (shelter_down_from_tree) the height the sites are measured from (DigIn.siteBase): the ground under the feet, or the feet. */
		static int siteBase(Level level, BlockPos f) {
			BlockPos ground = ObtainSteps.surface(level, f.getX(), f.getZ());
			return DigIn.siteBase(downFromTreeOn(), f.getY(), ground == null ? null : ground.getY());
		}

		boolean stepping;

		/** Nothing under its cell, and a floor one to three below it: a hole the buddy is on the edge of. */
		static boolean hole(Level level, BlockPos f) {
			BlockPos u = f.below();
			if (!level.getBlockState(u).canBeReplaced() || !level.getFluidState(u).isEmpty()) return false;
			for (int d = 2; d <= 4; d++) {
				BlockPos q = f.below(d);
				if (!level.getFluidState(q).isEmpty()) return false;
				if (!level.getBlockState(q).canBeReplaced()) return true;
			}
			return false;
		}

		/**
		 * The cells round the buddy, those towards the nearest shooter first (head before feet), the roof first only from
		 * above.
		 */
		static List<BlockPos> facing(Level level, LocalPlayer p, BlockPos f) {
			net.minecraft.world.entity.Entity near = null;
			double nd = 1e9;
			for (var m : level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(24, 12, 24))) {
				if (!m.isAlive() || !shoots(m)) continue;
				double d = m.distanceToSqr(p);
				if (d < nd) { nd = d; near = m; }
			}
			List<BlockPos> cells = around(f);
			if (near == null) return cells;
			double sx = near.getX() - p.getX(), sz = near.getZ() - p.getZ(), len = Math.max(1e-6, Math.hypot(sx, sz));
			double sy = near.getEyeY() - p.getEyeY();
			final double ux = sx / len, uz = sz / len, up = sy;
			cells.sort(java.util.Comparator.comparingDouble((BlockPos c) -> {
				int dx = c.getX() - f.getX(), dz = c.getZ() - f.getZ();
				if (dx == 0 && dz == 0) return up > 3 ? -0.9 : 2.0;   // the roof
				return -(dx * ux + dz * uz) - (c.getY() > f.getY() ? 0.01 : 0);
			}));
			return cells;
		}

		/** The cells to be solid round the buddy: the four sides of its feet and its head, and over its head. */
		/** The eight sides of its two cells are blocks. */
		static boolean wallsUp(Level level, BlockPos f) {
			for (Direction d : Direction.Plane.HORIZONTAL) if (!solid(level, f.relative(d)) || !solid(level, f.above().relative(d))) return false;
			return true;
		}

		/** (shelter_dig_clock) the cells of a shut-in on the spot: the walls at the feet, then at the head, the top last. */
		static List<BlockPos> wallsFirst(BlockPos f) {
			List<BlockPos> out = new ArrayList<>();
			for (Direction d : Direction.Plane.HORIZONTAL) out.add(f.relative(d));
			for (Direction d : Direction.Plane.HORIZONTAL) out.add(f.above().relative(d));
			out.add(f.above(2));
			return out;
		}

		static List<BlockPos> around(BlockPos f) {
			List<BlockPos> out = new ArrayList<>();
			out.add(f.above(2));
			for (Direction d : Direction.Plane.HORIZONTAL) { out.add(f.above().relative(d)); out.add(f.relative(d)); }
			return out;
		}

		/**
		 * (shelter_dig_here) the block beside the hole's mouth for the top to go against, placed half way down, where the
		 * ground's top face beside the mouth is in plain view (from the bottom it is not, and on flat ground the top of a hole
		 * two deep touches nothing else). RUN while it goes on; DONE once there, not needed or not to be had (the top then
		 * goes one further down, between the hole's walls).
		 */
		ObtainSteps.Result prop(Minecraft mc, LocalPlayer p, Level level, long now) {
			if (propDone) return ObtainSteps.Result.DONE;
			BlockPos mouth = here;
			boolean against = solid(level, mouth.above());
			for (Direction d : Direction.Plane.HORIZONTAL) against |= solid(level, mouth.relative(d));
			if (against) { propDone = true; return ObtainSteps.Result.DONE; }
			if (propSince == 0) propSince = now;
			if (prop == null) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos c = mouth.relative(d);
					if (!level.getBlockState(c).canBeReplaced() || !level.getFluidState(c).isEmpty() || !solid(level, c.below())) continue;
					if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(c), e -> e != p).isEmpty()) continue;
					prop = c.immutable();
					break;
				}
				if (prop == null) { propDone = true; return ObtainSteps.Result.DONE; }
			}
			// the block just dug is still on its way into the bag (an empty bag digs its own)
			if (shelterBlocks(p) == 0 && now - propSince < 2000) { phase = "waits for the dug block"; return ObtainSteps.Result.RUN; }
			phase = "props the top " + prop.toShortString();
			ObtainSteps.Result r = placer.tick(mc, p, prop);
			if (r == ObtainSteps.Result.RUN) return r;
			propDone = true;
			if (r == ObtainSteps.Result.FAIL) Exchange.emit("obtain", "action", "shelter", "what", "no prop for the top", "x", prop.getX(), "y", prop.getY(), "z", prop.getZ(), "blocks", shelterBlocks(p));
			return r;
		}

		/** Why this standing cell is no place to dig in two deep (DigIn.refusal); null when it is one. */
		static String digInRefusal(Level level, LocalPlayer p, BlockPos f) {
			BlockPos a = f.below(), b = f.below(2), floor = f.below(3);
			boolean fluid = false, sides = true;
			for (BlockPos c : new BlockPos[] {a, b, floor}) {
				fluid |= !level.getFluidState(c).isEmpty();
				for (Direction d : Direction.values()) fluid |= !level.getFluidState(c.relative(d)).isEmpty();
			}
			for (BlockPos c : new BlockPos[] {a, b}) for (Direction d : Direction.Plane.HORIZONTAL) sides &= solid(level, c.relative(d));
			return DigIn.refusal(digInCell(level, p, a), digInCell(level, p, b), fluid, solid(level, floor), sides);
		}

		/**
		 * Ground the bag's tools take out (the hand or a shovel, stone only with a pickaxe: Work.toolFor) and that stays put: no
		 * sand or gravel, nothing with contents.
		 */
		static boolean digInCell(Level level, LocalPlayer p, BlockPos c) {
			BlockState st = level.getBlockState(c);
			if (!earth(st) || !solid(level, c) || st.getBlock() instanceof net.minecraft.world.level.block.Fallable) return false;
			if (st.getDestroySpeed(level, c) < 0 || level.getBlockEntity(c) != null) return false;
			return Work.toolFor(p, st) != Work.NONE;
		}

		/** The nearest standing cell within two steps on this level to dig in at, not walked to before; null when none. */
		static BlockPos digInNear(Level level, LocalPlayer p, BlockPos f, java.util.Set<BlockPos> tried) {
			BlockPos best = null;
			int bd = Integer.MAX_VALUE;
			for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
				if (dx == 0 && dz == 0) continue;
				BlockPos c = f.offset(dx, 0, dz);
				if (tried.contains(c) || !Bed.free(level, c) || !Bed.free(level, c.above()) || !solid(level, c.below()) || !open(level, c)) continue;
				if (digInRefusal(level, p, c) != null) continue;
				int d = dx * dx + dz * dz;
				if (d < bd) { bd = d; best = c; }
			}
			return best;
		}

		/**
		 * (shelter_down_from_tree) the walk down from a tree: RUN while it goes on, DONE once the feet are on the ground or the walk
		 * is given up (no ground within four columns, the walker found no way, or DigIn.TREE_MS passed). On the ground the shelter
		 * starts afresh there, its spot and its clock new.
		 */
		ObtainSteps.Result downFromTree(Minecraft mc, LocalPlayer p, Level level, BlockPos f, long now) {
			BlockState under = level.getBlockState(f.below());
			boolean onTree = under.is(net.minecraft.tags.BlockTags.LEAVES) || under.is(net.minecraft.tags.BlockTags.LOGS);
			BlockPos ground = ObtainSteps.surface(level, f.getX(), f.getZ());
			if (!DigIn.downFromTree(true, sealed, duck, dug, here != null, onTree, f.getY(), ground == null ? null : ground.getY())) {
				if (treeGround != null) {
					// on the ground, or the walk cut short (a shooter to duck from)
					Exchange.emit("obtain", "action", "shelter", "what", onTree ? "the walk down from the tree stopped" : "down from the tree",
						"x", f.getX(), "y", f.getY(), "z", f.getZ(), "s", (now - treeSince) / 1000);
					treeGround = null;
					bottom = null; site = null; siteSince = 0; nearSite = false; handWalk = false; since = now;
				}
				return ObtainSteps.Result.DONE;
			}
			if (treeGround == null) {
				// (a walk down that got there and a tree climbed again: no third walk down)
				if (treeWalks >= DigIn.TREE_WALKS) return ObtainSteps.Result.DONE;
				treeGround = ObtainSteps.Mine.groundNear(level, p);
				treeSince = now;
				treeWalks++;
				if (treeGround == null) {
					treeGiven = true;
					Exchange.emit("obtain", "action", "shelter", "what", "no ground near to go down to", "x", f.getX(), "y", f.getY(), "z", f.getZ(),
						"on", onTree ? "tree" : "high ground");
					return ObtainSteps.Result.DONE;
				}
				Exchange.emit("obtain", "action", "shelter", "what", "goes down from the tree", "x", f.getX(), "y", f.getY(), "z", f.getZ(),
					"to", treeGround.toShortString(), "on", onTree ? "tree" : "high ground", "blocks", shelterBlocks(p));
			}
			if (now - treeSince > DigIn.TREE_MS
					|| !Work.approach(mc, p, "ground-" + treeGround.toShortString(), Vec3.atBottomCenterOf(treeGround), now)) {
				treeGiven = true;
				Exchange.emit("obtain", "action", "shelter", "what", "could not get down from the tree", "x", f.getX(), "y", f.getY(), "z", f.getZ(),
					"to", treeGround.toShortString(), "s", (now - treeSince) / 1000);
				treeGround = null;
				return ObtainSteps.Result.DONE;
			}
			phase = "down from the tree to " + treeGround.toShortString();
			// nothing of the spot in the tree is kept for the ground
			bottom = null; noDig = false; stoppedShort = false; noDigKeptAt = null; site = null; nearSite = false; handWalk = false;
			return ObtainSteps.Result.RUN;
		}

		/**
		 * (shelter_blocks_first) blocks first: decided once, on the first tick on the ground (DigIn.blocksFirst); then up to six
		 * cells of grass or dirt within three blocks of the standing cell broken by hand, the nearest first, and each one's dirt
		 * picked up before the next. Over once DigIn.gatherDone says so, no cell is left, or a monster comes. RUN while it goes on,
		 * DONE once over or not wanted.
		 */
		ObtainSteps.Result blocksFirst(Minecraft mc, LocalPlayer p, Level level, BlockPos f, long now) {
			if (gatherDone) return ObtainSteps.Result.DONE;
			boolean foes = !foes(p).isEmpty() || shooterWithin(p, 12);
			if (!gatherDecided) {
				gatherDecided = true;
				boolean open = open(level, f);
				boolean digs = diggable(level, p, f)
					|| digHereOn() && open && (digInRefusal(level, p, f) == null || digInNear(level, p, f, java.util.Set.of()) != null)
					|| open && site(level, p, bad) != null;
				if (!DigIn.blocksFirst(blocksFirstOn(), shelterBlocks(p), foes, digs)) {
					gatherDone = true;
					return ObtainSteps.Result.DONE;
				}
				gatherHome = f.immutable();
				gatherSince = now;
				Exchange.emit("obtain", "action", "shelter", "what", "blocks first", "x", f.getX(), "y", f.getY(), "z", f.getZ(), "blocks", shelterBlocks(p));
			}
			if (foes) return gatherEnd(p, now, "a monster about");
			// the dirt of a broken cell, on the floor of its hole: fetched before the next
			if (gatherPickup.tick(mc, p, now, ObtainSafe::shelterBlock)) { phase = "picks up dirt"; return ObtainSteps.Result.RUN; }
			boolean over = DigIn.gatherDone(gathered.size(), shelterBlocks(p), gatherSince, now);
			// the last drop shows a moment after its block went
			if (over && now - lastBreakAt < 1500 && now - gatherSince <= DigIn.GATHER_MS) { Follow.stand(); return ObtainSteps.Result.RUN; }
			if (over) return gatherEnd(p, now, "done");
			if (gatherCell == null) {
				gatherCell = nextGatherCell(level, p);
				if (gatherCell == null) return gatherEnd(p, now, "no more ground to break by hand");
			}
			phase = "breaks " + gatherCell.toShortString() + " for blocks";
			ObtainSteps.Result r = breaker.tick(mc, p, gatherCell, now);
			if (r == ObtainSteps.Result.RUN) return r;
			if (r == ObtainSteps.Result.DONE) {
				gathered.add(new int[] {gatherCell.getX() - gatherHome.getX(), gatherCell.getZ() - gatherHome.getZ()});
				gatherPickup.at(Vec3.atCenterOf(gatherCell));
				lastBreakAt = now;
			}
			gatherTried.add(gatherCell);
			gatherCell = null;
			return ObtainSteps.Result.RUN;
		}

		ObtainSteps.Result gatherEnd(LocalPlayer p, long now, String why) {
			gatherDone = true;
			gatherCell = null;
			Exchange.emit("obtain", "action", "shelter", "what", "blocks first over", "why", why, "cells", gathered.size(), "blocks", shelterBlocks(p),
				"s", (now - gatherSince) / 1000);
			// (the autopilot's shelter_logs_first, a fix of 14 Nov 2026, on) still too few blocks: logs within 24, not only ground
			// the hand digs
			if (DigIn.logsAfterGather(logsFirstOn(), shelterBlocks(p), why.equals("a monster about"), logRuns)) {
				logsStart(AfkHelperClient.mc(), p, p.blockPosition(), now, "blocks first gave too few");
				return ObtainSteps.Result.RUN;
			}
			return ObtainSteps.Result.DONE;
		}

		/** (shelter_logs_first) the logs step begins: up to DigIn.LOG_WANT logs within DigIn.LOG_RANGE, then planks. */
		void logsStart(Minecraft mc, LocalPlayer p, BlockPos f, long now, String why) {
			logsRun = true;
			logsSince = now;
			logsAtStart = logsIn(p);
			blocksAtStart = shelterBlocks(p);
			logTarget = null;
			planks = null;
			logRuns++;
			if (stepping) { HeldKeys.set(mc.options.keyUp, false); stepping = false; }
			Follow.stand();
			Exchange.emit("obtain", "action", "shelter", "what", "logs first", "why", why, "x", f.getX(), "y", f.getY(), "z", f.getZ(),
				"blocks", shelterBlocks(p), "logs", logsIn(p), "try", logRuns);
		}

		/**
		 * (shelter_logs_first) the logs step: each log's drop picked up before the next, the nearest log low in its trunk first
		 * (nextLog), broken by the Breaker (the hand or an axe, the walk to a cell beside it); once DigIn.logsDone or no log is
		 * left, planks from up to DigIn.LOG_WANT logs of one kind in the 2x2 grid, never with a monster about (then the logs are
		 * the blocks). RUN while it goes on, DONE once over, the shelter again where the buddy stands.
		 */
		ObtainSteps.Result logsTick(Minecraft mc, LocalPlayer p, Level level, BlockPos f, long now) {
			boolean foes = !foes(p).isEmpty() || shooterWithin(p, 12);
			if (planks != null) {
				if (foes) return logsEnd(p, now, "a monster about, the logs are the blocks");
				ObtainSteps.Result r = planks.tick(mc, p, now);
				if (r == ObtainSteps.Result.RUN && now - planksSince < 10_000) { phase = "makes planks"; Follow.stand(); return r; }
				return logsEnd(p, now, r == ObtainSteps.Result.DONE ? "planks made" : "no planks");
			}
			if (foes) return logsEnd(p, now, "a monster about");
			if (logPickup.tick(mc, p, now, s -> s.is(net.minecraft.tags.ItemTags.LOGS))) { phase = "picks up a log"; return ObtainSteps.Result.RUN; }
			String why = DigIn.logsDone(logsIn(p), shelterBlocks(p), logsSince, now) ? "done" : null;
			if (why == null && logTarget == null) {
				logTarget = nextLog(level, p, f);
				if (logTarget == null) why = "no log in reach";
			}
			if (why != null) {
				// the last drop shows a moment after its log went
				if (now - logBrokeAt < 1500) { Follow.stand(); return ObtainSteps.Result.RUN; }
				String log = mostLogs(p);
				Recipes.Recipe r = log == null ? null : planksRecipe(log);
				if (r == null) return logsEnd(p, now, log == null ? why : "no planks for " + log);
				int times = DigIn.plankCrafts(ObtainSteps.count(p, log));
				planks = new ObtainSteps.Craft(new ObtainPlan.Step(ObtainPlan.Act.CRAFT, r.result(), times * r.count(), r, times, List.of(), null), p);
				planksSince = now;
				phase = "makes planks";
				Follow.stand();
				return ObtainSteps.Result.RUN;
			}
			phase = "breaks a log " + logTarget.toShortString() + " for blocks";
			ObtainSteps.Result r = logBreaker.tick(mc, p, logTarget, now);
			if (r == ObtainSteps.Result.RUN) return r;
			if (r == ObtainSteps.Result.DONE) { logPickup.at(Vec3.atCenterOf(logTarget)); logBrokeAt = now; }
			logTried.add(logTarget);
			logTarget = null;
			return ObtainSteps.Result.RUN;
		}

		/** (shelter_logs_first) the logs step over: the shelter again where the buddy stands, its spot, clock and tries new. */
		ObtainSteps.Result logsEnd(LocalPlayer p, long now, String why) {
			logsRun = false;
			logTarget = null;
			planks = null;
			gatherDone = true;
			Exchange.emit("obtain", "action", "shelter", "what", "logs first over", "why", why, "logs", logsIn(p), "blocks", shelterBlocks(p),
				"s", (now - logsSince) / 1000);
			bottom = null; site = null; siteSince = 0; here = null; prop = null; propDone = false; nearSite = false; handWalk = false;
			dug = 0; extra = 0; stuckSince = 0; since = now; noDig = false; stoppedShort = false; noDigKeptAt = null; digAt = null; dugAt = 0;
			refusedAt = null; nearLook = null;
			// (the autopilot's shelter_logs_keep_tries, a fix of 21 Nov 2026, on) a logs step that brought nothing leaves the
			// tries where they were: "no log in reach" after 0 s set them back every time, and each of the two log runs bought
			// three more tries of 20 s at the same feet, an empty bag waiting open at nightfall for ten minutes (look 195)
			if (!(logsKeepTriesOn() && logsIn(p) <= logsAtStart && shelterBlocks(p) <= blocksAtStart)) { elsewhere = 0; handNone = false; }
			return ObtainSteps.Result.DONE;
		}

		/**
		 * (shelter_logs_first) the next log: within DigIn.LOG_RANGE sideways, from DigIn.LOG_DOWN below to DigIn.LOG_UP above the
		 * ground the sites are measured from, one the buddy may break (no water by it) with a side in the open, not tried yet;
		 * DigIn.logScore's order.
		 */
		BlockPos nextLog(Level level, LocalPlayer p, BlockPos f) {
			int base = siteBase(level, f);
			BlockPos best = null;
			double bd = Double.MAX_VALUE;
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int dx = -DigIn.LOG_RANGE; dx <= DigIn.LOG_RANGE; dx++) for (int dz = -DigIn.LOG_RANGE; dz <= DigIn.LOG_RANGE; dz++)
				for (int y = base - DigIn.LOG_DOWN; y <= base + DigIn.LOG_UP; y++) {
					m.set(f.getX() + dx, y, f.getZ() + dz);
					if (!level.getBlockState(m).is(net.minecraft.tags.BlockTags.LOGS)) continue;
					int under = 0;
					while (under < 8 && level.getBlockState(m.below(under + 1)).is(net.minecraft.tags.BlockTags.LOGS)) under++;
					double d = DigIn.logScore(dx, y - base, dz, under);
					if (d >= bd || logTried.contains(m) || !ObtainSteps.Breaker.breakable(level, m) || !exposed(level, m)) continue;
					bd = d;
					best = m.immutable();
				}
			return best;
		}

		/** (shelter_logs_first) a side of the block open to air, leaves or a plant: a tree's log, not one buried in the ground. */
		static boolean exposed(Level level, BlockPos c) {
			for (Direction d : Direction.values()) {
				BlockState n = level.getBlockState(c.relative(d));
				if (n.getFluidState().isEmpty() && (n.isAir() || n.canBeReplaced() || n.is(net.minecraft.tags.BlockTags.LEAVES))) return true;
			}
			return false;
		}

		/** (shelter_logs_first) the logs in the bag, of any kind. */
		static int logsIn(LocalPlayer p) {
			int n = 0;
			var in = p.getInventory();
			for (int i = 0; i < 36; i++) if (in.getItem(i).is(net.minecraft.tags.ItemTags.LOGS)) n += in.getItem(i).getCount();
			return n;
		}

		/** (shelter_logs_first) the kind of log the bag holds most of; null with none. */
		static String mostLogs(LocalPlayer p) {
			java.util.Map<String, Integer> n = new java.util.HashMap<>();
			var in = p.getInventory();
			for (int i = 0; i < 36; i++) if (in.getItem(i).is(net.minecraft.tags.ItemTags.LOGS)) n.merge(AfkHelperClient.itemId(in.getItem(i)), in.getItem(i).getCount(), Integer::sum);
			return n.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(null);
		}

		/** (shelter_logs_first) the 2x2 recipe of planks from this log; null when there is none. */
		static Recipes.Recipe planksRecipe(String log) {
			String pl = DigIn.planksOf(log);
			if (pl == null) return null;
			for (Recipes.Recipe r : Recipes.making(pl))
				if (r.kind() == Recipes.Kind.CRAFT && r.small() && r.parts().size() == 1 && r.parts().get(0).test(log)) return r;
			return null;
		}

		/** (shelter_skip_tries) no site to dig within 16 of the feet, the feet's own spot given up too. */
		static boolean noSite(Level level, LocalPlayer p, BlockPos f, java.util.Set<BlockPos> bad) {
			java.util.Set<BlockPos> b = new java.util.HashSet<>(bad);
			b.add(f.immutable());
			return site(level, p, b) == null;
		}

		/**
		 * (shelter_flat_walk) the nearest standing cell within 24 sideways and six up or down of the ground the sites are measured
		 * from, not within two of the feet or of a cell given up, where a shut-in on the spot goes up (flatCell); null when none.
		 */
		static BlockPos flatSite(Level level, LocalPlayer p, BlockPos f, java.util.Set<BlockPos> bad) {
			BlockPos best = null;
			double bd = Double.MAX_VALUE;
			int base = siteBase(level, f);
			for (int dx = -24; dx <= 24; dx++) for (int dz = -24; dz <= 24; dz++) {
				if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) continue;
				BlockPos c = ObtainSteps.surface(level, f.getX() + dx, f.getZ() + dz);
				if (c == null || Math.abs(c.getY() - base) > 6) continue;
				double d = dx * dx + dz * dz + 2.0 * Math.abs(c.getY() - base);
				if (d >= bd || bad.stream().anyMatch(b -> Math.abs(b.getX() - c.getX()) <= 2 && Math.abs(b.getZ() - c.getZ()) <= 2)) continue;
				if (!flatCell(level, c)) continue;
				bd = d;
				best = c;
			}
			return best;
		}

		/**
		 * (shelter_flat_walk) a cell where a shut-in on the spot goes up: room to stand, ground under it, room or a block for the
		 * top, each of the four walls standing (DigIn.wallStands: at the feet solid or over ground, at the head solid or free),
		 * and no water or lava by it.
		 */
		static boolean flatCell(Level level, BlockPos c) {
			if (!Bed.free(level, c) || !Bed.free(level, c.above()) || !solid(level, c.below())) return false;
			BlockPos top = c.above(2);
			BlockState ts = level.getBlockState(top);
			if (!solid(level, top) && !(ts.canBeReplaced() && ts.getFluidState().isEmpty())) return false;
			for (Direction d : Direction.values()) if (!level.getFluidState(c.relative(d)).isEmpty()) return false;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos w = c.relative(d), h = w.above();
				BlockState ws = level.getBlockState(w), hs = level.getBlockState(h);
				boolean wFree = ws.canBeReplaced() && ws.getFluidState().isEmpty(), hFree = hs.canBeReplaced() && hs.getFluidState().isEmpty();
				if (!DigIn.wallStands(solid(level, w), wFree, solid(level, w.below()), solid(level, h), hFree)) return false;
			}
			return true;
		}

		/**
		 * The next cell for blocks first: grass or dirt (DigIn.handGround) the hand takes out, a surface cell (nothing in the cell
		 * over it, ground under it, no water or lava by it) from one below to one above the ground the buddy began on, at an
		 * offset DigIn.gatherCell allows, not tried yet and not the block the buddy stands on; the nearest to the eye first.
		 */
		BlockPos nextGatherCell(Level level, LocalPlayer p) {
			BlockPos best = null, under = p.blockPosition().below();
			double bd = Double.MAX_VALUE;
			Vec3 eye = p.getEyePosition();
			for (int dx = -DigIn.GATHER_RANGE; dx <= DigIn.GATHER_RANGE; dx++) for (int dz = -DigIn.GATHER_RANGE; dz <= DigIn.GATHER_RANGE; dz++) {
				if (!DigIn.gatherCell(dx, dz, gathered)) continue;
				for (int dy = 0; dy >= -2; dy--) {
					BlockPos c = gatherHome.offset(dx, dy, dz);
					BlockState st = level.getBlockState(c);
					if (!DigIn.handGround(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath())) continue;
					BlockState over = level.getBlockState(c.above());
					if (!over.canBeReplaced() || !over.getFluidState().isEmpty()) continue;
					if (c.equals(under) || gatherTried.contains(c) || !solid(level, c.below()) || !ObtainSteps.Breaker.breakable(level, c)) break;
					boolean wet = false;
					for (Direction d : Direction.values()) wet |= !level.getFluidState(c.relative(d)).isEmpty();
					if (wet || Work.toolFor(p, st) == Work.NONE) break;
					double d = eye.distanceToSqr(Vec3.atCenterOf(c));
					if (d < bd) { bd = d; best = c; }
					break;
				}
			}
			return best;
		}

		/** A live shooter within {@code r} blocks. */
		static boolean shooterWithin(LocalPlayer p, double r) {
			for (var m : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, p.getBoundingBox().inflate(r, 6, r)))
				if (m.isAlive() && shoots(m) && m.distanceTo(p) <= r) return true;
			return false;
		}

		/**
		 * (shelter_hand_dig) the nearest standing cell under the open sky within sixteen blocks, on the ground and no more than four
		 * up or down, where the buddy can dig in two down with the tools at hand (digInRefusal), not within two blocks of a cell
		 * given up or of {@code f}; null when there is none.
		 */
		static BlockPos handSite(Level level, LocalPlayer p, BlockPos f, java.util.Set<BlockPos> bad) {
			BlockPos best = null;
			double bd = Double.MAX_VALUE;
			// (shelter_down_from_tree) measured from the ground under the feet, as the sites are
			int base = siteBase(level, f);
			for (int dx = -16; dx <= 16; dx++) for (int dz = -16; dz <= 16; dz++) {
				if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) continue;
				BlockPos c = ObtainSteps.surface(level, f.getX() + dx, f.getZ() + dz);
				if (c == null || Math.abs(c.getY() - base) > 4) continue;
				if (bad.stream().anyMatch(b -> Math.abs(b.getX() - c.getX()) <= 2 && Math.abs(b.getZ() - c.getZ()) <= 2)) continue;
				if (!Bed.free(level, c) || !Bed.free(level, c.above()) || !open(level, c) || digInRefusal(level, p, c) != null) continue;
				double d = dx * dx + dz * dz + Math.abs(c.getY() - base);
				if (d < bd) { bd = d; best = c; }
			}
			return best;
		}

		/** Breaking this block under the buddy: it is ground, and under it is ground too, with no lava or water about. */
		static boolean safeToDig(Level level, BlockPos b) {
			BlockState st = level.getBlockState(b);
			if (st.getDestroySpeed(level, b) < 0 || level.getBlockEntity(b) != null || !earth(st)) return false;
			if (!solid(level, b.below())) return false;
			for (Direction d : Direction.values()) if (!level.getFluidState(b.relative(d)).isEmpty() || !level.getFluidState(b.below().relative(d)).isEmpty()) return false;
			return true;
		}

		/**
		 * The same for the night shelter's own dig, and (the autopilot's shelter_tool_dig, a fix of 13 Nov 2026, on) only with a
		 * tool in the bag, or the hand, that takes the block out (Work.toolFor; the walker's break refuses one with no tool, and
		 * stone broken by hand drops nothing). test heel's night start with an empty bag on grass over stone: the walk to a site
		 * went to stone the hand could not dig, and the block from underfoot was stone.
		 */
		static boolean safeToDig(Level level, LocalPlayer p, BlockPos b) {
			if (!safeToDig(level, b)) return false;
			return p == null || !toolDigOn() || Work.toolFor(p, level.getBlockState(b)) != Work.NONE;
		}

		/** The walls' click, and the way to land's (its leaks): each clicks only on the face it aims at. */
		void startTick(Minecraft mc) { placer.startTick(mc); if (dry != null) dry.startTick(mc); }
	}
}
