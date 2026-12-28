package net.milenco.buddy.client;

import java.util.ArrayList;
import java.util.List;

/**
 * What the buddy carries before a step of a kind, the gear gates of AltoClef's speedrun stages (iron before the
 * diamonds, food before the nether), stricter because a hardcore world forgives nothing: underground a table, wood and a
 * sword; deep down armour, a shield, food, torches and a water bucket; in the nether full armour, one golden piece, blocks
 * and a way to light the portal again; in the End a bow with arrows on top. A gate holds for its own kind and every
 * kind below it, and a need is fetched only by steps of a lower kind, so a gate never waits on itself.
 */
final class ObtainKit {
	private ObtainKit() {}

	enum Danger { SURFACE, UNDERGROUND, DEEP, NETHER, END }

	/** One thing of a kit: any of these items, this many in all (carried or worn). */
	record Need(String name, List<String> any, int count) {}

	/**
	 * The fire resistance brew for the nether: the kit's water bottles and redstone, which Soprano's blaze hunt brews of in
	 * the fortress (it brews only with water bottles in the bag). Off from 0.5.12 (more food was the nether's way then, and
	 * the bottles' sand, the redstone and the wart hunt took time of every order); on again since fire and lava stayed the
	 * nether's first killers with the food in the bag: in 189 to 218 blazes, fire and the lava sea took nine of the
	 * fortress deaths.
	 */
	static final boolean BREW = true;

	static final List<String> FOOD = List.of("cooked_beef", "cooked_porkchop", "cooked_mutton", "cooked_chicken", "cooked_salmon", "cooked_cod",
		"bread", "baked_potato", "golden_carrot", "cooked_rabbit");

	private static List<String> tiers(String piece, String... tiers) {
		List<String> out = new ArrayList<>();
		for (String t : tiers) out.add(t + "_" + piece);
		return out;
	}

	private static final String[] IRON_UP = { "iron", "diamond", "netherite" };
	private static final String[] STONE_UP = { "stone", "copper", "iron", "diamond", "netherite" };

	/**
	 * Wood for tools underground: logs, planks, and the sticks they become (with the table carried, sticks are all the
	 * wood a new pickaxe takes; it climbed 55 blocks to the surface for logs with three sticks in the bag).
	 */
	private static List<String> wood() {
		List<String> l = new ArrayList<>(VanillaData.tag("item", "logs"));
		l.addAll(VanillaData.tag("item", "planks"));
		l.add("stick");
		return l;
	}

	static List<Need> kit(Danger d) {
		List<Need> k = new ArrayList<>();
		// a stone sword as soon as there is stone in the bag, on the surface too: on hard a zombie hits 4.5 and a wooden
		// sword counts as outmatched against one, so it ran from a burning zombie in the morning and was hit to one heart.
		// Asked only with the stone in the bag (skip), so a bare start is not sent for stone first
		k.add(new Need("stone sword", tiers("sword", "stone", "copper", "iron", "diamond", "netherite"), 1));
		// armour as the iron comes, before the deep: a shield from the first ingot, then a piece as soon as there is iron for
		// it, best protection per ingot first. Nearly every death without this was in no armour at all, most of them to
		// skeletons, while it gathered thirty raw iron for the whole deep kit in one go; a player makes the shield first
		if (d.ordinal() < Danger.DEEP.ordinal())
			for (Object[] a : AS_IT_COMES) k.add(new Need(ASIS + a[0], a[0].equals("shield") ? List.of("shield") : tiers((String) a[0], IRON_UP), 1));
		if (d.ordinal() >= Danger.UNDERGROUND.ordinal()) {
			k.add(new Need("crafting table", List.of("crafting_table"), 1));
			// a wooden one does: the first descent comes before the first stone (a fist is a quarter of it). Before the wood:
			// crafted at the table that stands, not after a walk to the trees with the table picked up
			k.add(new Need("sword", tiers("sword", "wooden", "stone", "copper", "iron", "diamond", "netherite"), 1));
			k.add(new Need("wood", wood(), 6));
			// a spare: a stone pickaxe is through in 131 blocks, a staircase down takes three a step (it wore through twice on
			// the way to the iron, with a crafting table to be placed underground each time)
			k.add(new Need("spare pickaxe", tiers("pickaxe", STONE_UP), 2));
		}
		if (d.ordinal() >= Danger.DEEP.ordinal()) {
			k.add(new Need("food", FOOD, 8));
			k.add(new Need("good sword", tiers("sword", IRON_UP), 1));
			// a golden one is a helmet too, as much armour as iron: in the nether the kit's danger is the deep's
			// (Alto.kitDanger), and there it took the golden one off for the iron one in its bag, which turns every piglin on it
			// (it stood still in a blaze fight trying to make an iron helmet, burning to death). Since steering 217 the golden
			// helmet is the piglins' piece wherever the boots are iron or better (goldPiece)
			List<String> helmets = tiers("helmet", IRON_UP);
			helmets.add("golden_helmet");
			k.add(new Need("helmet", helmets, 1));
			k.add(new Need("chestplate", tiers("chestplate", IRON_UP), 1));
			k.add(new Need("leggings", tiers("leggings", IRON_UP), 1));
			// (golden boots, the piglins' piece without boots of iron or better (goldPiece), count as the boots, or the kit would
			// put the iron boots back on and turn every piglin on the buddy, as it once did with the golden helmet)
			List<String> boots = tiers("boots", IRON_UP);
			boots.add("golden_boots");
			k.add(new Need("boots", boots, 1));
			k.add(new Need("shield", List.of("shield"), 1));
			k.add(new Need("torches", List.of("torch"), 16));
			k.add(new Need("water bucket", List.of("water_bucket"), 1));
			k.add(new Need("blocks", List.of("cobblestone", "cobbled_deepslate"), 16));
		}
		if (d.ordinal() >= Danger.NETHER.ordinal()) {
			k.add(new Need("more food", FOOD, 16));
			// one golden piece for the piglins, no spare (steering 217 of 1 Dec 2026: where it costs least, goldPiece; steering
			// 202 had the golden boots always). Either one meets the need; the helmet first, so the pass from a base takes a
			// golden helmet when its chests hold one (the boots line before it takes the good boots)
			k.add(new Need("gold piece", List.of("golden_helmet", "golden_boots"), 1));
			k.add(new Need("more blocks", List.of("cobblestone", "cobbled_deepslate"), 48));
			k.add(new Need("flint and steel", List.of("flint_and_steel"), 1));
			// a wither skeleton hits for eight through iron: a diamond sword ends it in fewer blows
			k.add(new Need("nether sword", tiers("sword", "diamond", "netherite"), 1));
			// a blaze hangs over a fortress' floor out of a sword's reach and sets the buddy on fire meanwhile
			k.add(new Need("bow", List.of("bow"), 1));
			k.add(new Need("arrows", List.of("arrow"), 32));
			// three water bottles and a redstone dust: Soprano brews fire resistance of them in the fortress (a stand of a rod and
			// three stone, a rod's powder for its fuel, a nether wart and a magma cream found there), and the nether has no water
			// to fill a bottle at. fire was over half the damage taken in the nether, the blazes' fireballs and lava included,
			// and fire resistance takes all of it (the dust makes three minutes eight). BREW turns it off
			if (BREW) {
				k.add(new Need("water bottles", List.of("potion"), 3));
				k.add(new Need("redstone", List.of("redstone"), 1));
			}
		}
		if (d.ordinal() >= Danger.END.ordinal()) {
			k.add(new Need("more arrows", List.of("arrow"), 64));
			k.add(new Need("even more food", FOOD, 24));
		}
		return k;
	}

	/**
	 * (the autopilot's pack_nether_blocks) The same pack with at least this many blocks on a nether order's "more blocks" line,
	 * for the bridges over a lava sea; a pack without that line, or a lower count, stays as it was.
	 */
	static List<Need> withBlocks(List<Need> pack, int count) {
		List<Need> out = new ArrayList<>();
		for (Need n : pack) out.add(n.name().equals("more blocks") && n.count() < count ? new Need(n.name(), n.any(), count) : n);
		return out;
	}

	/**
	 * What an order from a stocked base takes from its chests before it sets out (the stocking pass, Alto.pack): the kit of
	 * the order's deepest leg, at least the deep's (armour and a sword on every leg), with the stocks for a whole trip (32
	 * food, 64 blocks); for the nether also what the overworld route still asks before the portal (a diamond pickaxe, the
	 * frame's obsidian, a bed, the nether's sticks, a slime ball for the cream) and the fire resistance potions, which skip
	 * the trade and the brew (the autopilot's route_base_fire). Only potions of fire resistance count (FIRE_RES): the line
	 * of any potion took the base's water bottles.
	 */
	static List<Need> loadout(Danger d, int sticks) {
		return loadout(d, sticks, false);
	}

	/**
	 * As loadout, and for an order that hunts creepers (creepers) a bow and 64 arrows at any danger: the autopilot's creeper
	 * hunt shoots them from range (creeper_bow_hunt), and with the bow packed only from the nether up a gunpowder order went
	 * out at the deep's kit and never began it (118 sword chases, 6 blasts, no creeper killed). Packed with the hunt on or off,
	 * so both arms of a test start from the same bag.
	 */
	static List<Need> loadout(Danger d, int sticks, boolean creepers) {
		Danger at = d.ordinal() < Danger.DEEP.ordinal() ? Danger.DEEP : d;
		List<Need> out = new ArrayList<>();
		for (Need n : kit(at)) {
			int c = switch (n.name()) {
				case "food" -> 32;
				case "more blocks" -> 64;
				default -> n.count();
			};
			out.add(c == n.count() ? n : new Need(n.name(), n.any(), c));
		}
		if (at.ordinal() >= Danger.NETHER.ordinal()) {
			out.add(new Need("diamond pickaxe", tiers("pickaxe", "diamond", "netherite"), 1));
			out.add(new Need("obsidian", List.of("obsidian"), 10));
			out.add(new Need("bed", VanillaData.tag("item", "beds"), 1));
			if (sticks > 0) out.add(new Need("sticks", List.of("stick"), sticks));
			out.add(new Need("slime ball", List.of("slime_ball"), 1));
			out.add(new Need("fire resistance", FIRE_RES, 4));
		}
		if (creepers) {
			if (out.stream().noneMatch(n -> n.name().equals("bow"))) out.add(new Need("bow", List.of("bow"), 1));
			int i = -1;
			for (int j = 0; j < out.size(); j++) if (out.get(j).name().equals("arrows")) i = j;
			if (i < 0) out.add(new Need("arrows", List.of("arrow"), CREEPER_ARROWS));
			else if (out.get(i).count() < CREEPER_ARROWS) out.set(i, new Need("arrows", out.get(i).any(), CREEPER_ARROWS));
		}
		return out;
	}

	/**
	 * The order's own tool, from the base when it holds one (steering 212: what the base holds is taken): an axe for an order
	 * of logs, wood or stems, a shovel for sand, gravel (and its flint), soul sand, clay, dirt, snow and mud. The kit has a
	 * pickaxe and a sword but no axe or shovel, so a base with both sent 8 oak logs out to be chopped by hand (a real client in
	 * a copy of a player's base, 15 Dec 2026) and 16 soul sand dug with the bare hand. Null for any other item. The best tier
	 * first; the dig itself takes the best tool in the bag.
	 */
	static Need orderTool(String item) {
		if (item == null) return null;
		String id = item.replace("minecraft:", "");
		if (id.endsWith("_log") || id.endsWith("_wood") || id.endsWith("_stem") || id.endsWith("_hyphae") || id.equals("bamboo_block")
				|| id.equals("mangrove_roots"))
			return new Need("axe", tiers("axe", "netherite", "diamond", "iron", "copper", "stone", "golden", "wooden"), 1);
		if (SHOVEL_ITEMS.contains(id))
			return new Need("shovel", tiers("shovel", "netherite", "diamond", "iron", "copper", "stone", "golden", "wooden"), 1);
		return null;
	}

	/**
	 * (the autopilot's pack_leaf_hoe) A hoe for an order whose plan breaks leaves for apples or saplings: an iron one breaks a leaf at
	 * a touch, the bare hand in most of a second, and an apple falls out of one leaf in two hundred. A hoe of the base's when it or
	 * the bag has one ({@code held}, the two together), iron first; else the iron and sticks for one, made by the leaves
	 * (MineAndCollectTask). Empty for any other order, and where the base cannot make one.
	 */
	static List<Need> leafHoe(ObtainPlan.Plan plan, java.util.function.ToIntFunction<String> held) {
		if (plan == null || !plan.ok() || plan.steps() == null || plan.steps().stream().noneMatch(ObtainKit::leafLoot)) return List.of();
		List<String> hoes = tiers("hoe", "iron", "diamond", "copper", "stone");
		if (hoes.stream().anyMatch(h -> held.applyAsInt(h) > 0)) return List.of(new Need("hoe", hoes, 1));
		if (held.applyAsInt("iron_ingot") < 2 || held.applyAsInt("stick") < 2) return List.of();
		return List.of(new Need("iron for a hoe", List.of("iron_ingot"), 2), new Need("sticks for a hoe", List.of("stick"), 2));
	}

	private static boolean leafLoot(ObtainPlan.Step s) {
		String item = s.item().replace("minecraft:", "");
		return s.act() == ObtainPlan.Act.MINE && (item.equals("apple") || item.endsWith("sapling"))
			&& s.sources().stream().anyMatch(b -> b.endsWith("_leaves"));
	}

	/**
	 * (the autopilot's wool_shears) An order whose wool comes off sheep: wool, a carpet, a bed or a banner. Shears go along: one to
	 * three wool a sheep and the sheep grows it back, a kill gives one.
	 */
	static boolean shearsOrder(String item) {
		if (item == null) return false;
		String id = item.replace("minecraft:", "");
		return id.endsWith("_wool") || id.endsWith("_bed") || id.endsWith("_banner") || id.endsWith("_carpet") && !id.endsWith("moss_carpet");
	}

	/**
	 * (the autopilot's pack_order_makings) What the order's own plan takes out of the base's chests, item to count, in the
	 * plan's order: the stocking pass packs it (BasePack.forOrder), so the buddy never walks home for it mid-order. The planner
	 * uses the bag first and the base before any way of making, so each take is what the recipe tree lacks, at the highest
	 * step the base holds (the chains themselves before their iron). Empty for no plan, or one with no way to the item.
	 */
	static java.util.Map<String, Integer> orderTakes(ObtainPlan.Plan plan) {
		java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
		if (plan == null || !plan.ok() || plan.steps() == null) return out;
		for (ObtainPlan.Step s : plan.steps())
			if (s.act() == ObtainPlan.Act.TAKE && s.count() > 0 && !s.item().startsWith("@")) out.merge(s.item(), s.count(), Integer::sum);
		return out;
	}

	private static final java.util.Set<String> SHOVEL_ITEMS = java.util.Set.of("sand", "red_sand", "gravel", "flint", "soul_sand",
		"soul_soil", "clay_ball", "clay", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "mycelium", "snowball", "snow_block", "snow", "mud");

	/**
	 * The fire resistance line's potions, the long ones first: each the item and its potion in braces, as the autopilot's
	 * stocking pass names a potion of a kind (BasePack.kind). The item alone is a water bottle as well.
	 */
	static final List<String> FIRE_RES = List.of("potion{long_fire_resistance}", "potion{fire_resistance}",
		"splash_potion{long_fire_resistance}", "splash_potion{fire_resistance}",
		"lingering_potion{long_fire_resistance}", "lingering_potion{fire_resistance}");

	/**
	 * The arrows packed for a creeper hunt: two stacks. With one, the bow hunt ran dry after eight creepers (69 arrows, about
	 * nine a kill at 9 to 16 blocks) with 3 of the 8 gunpowder, and the sword's chase after it never landed a blow.
	 */
	static final int CREEPER_ARROWS = 128;

	/**
	 * The order's danger for its kit and its pack: its plan's deepest step, and the nether at least when the autopilot plays
	 * the order whole and its catalogue fetches the item there (TaskCatalogue.needsNether: glowstone dust and glowstone, quartz,
	 * soul sand and soil, nether wart, magma cream, blaze rods and powder, netherrack, nether bricks, basalt, blackstone, the
	 * nether woods, shroomlight, ancient debris and netherite scrap, and what is made of them). The buddy's own plan may find
	 * another way: it got glowstone dust off a witch, so an order of 16 was classed DEEP and packed no golden boots, and the
	 * autopilot went through the base's portal all the same and was sent home for gold at once, 47 times in 40 minutes.
	 */
	static Danger orderDanger(Danger plan, boolean autopilotNether) {
		return autopilotNether && plan.ordinal() < Danger.NETHER.ordinal() ? Danger.NETHER : plan;
	}

	/** The golden armour, the helmet first (goldPiece): any one of them worn keeps the piglins off. */
	static final List<String> GOLDEN = List.of("golden_helmet", "golden_boots", "golden_leggings", "golden_chestplate");

	/** The golden armour without boots of iron or better: the golden boots first (goldPiece). */
	private static final List<String> GOLDEN_BOOTS_FIRST = List.of("golden_boots", "golden_helmet", "golden_leggings", "golden_chestplate");

	/**
	 * (steering 217 of 1 Dec 2026, his word) The piglins' piece: the best armour the means allow, with the one golden piece
	 * where it costs least. The helmet is the cheapest slot for gold (a golden helmet is 2 against iron's 2 and diamond's 3,
	 * golden boots 1 against 2 and 3), so the golden helmet when one is to be had and boots of iron or better too: a diamond
	 * set with a golden helmet is 2+8+6+3 = 19, with golden boots 3+8+6+1 = 18. Without such boots the golden boots, as
	 * steering 202 had them always (made or taken if none is had): golden boots with a diamond helmet are 1+3 = 4, a golden
	 * helmet over no boots 2+0. have: by item id, what is carried and worn (on a take from a base, its chests too). Null with
	 * no golden helmet or boots to be had.
	 */
	static String goldPiece(java.util.function.ToIntFunction<String> have) {
		boolean helmet = have.applyAsInt("golden_helmet") > 0;
		if (helmet && goodBoots(have)) return "golden_helmet";
		return helmet || have.applyAsInt("golden_boots") > 0 ? "golden_boots" : null;
	}

	/** Boots of iron or better carried or worn. */
	private static boolean goodBoots(java.util.function.ToIntFunction<String> have) {
		for (String b : tiers("boots", IRON_UP)) if (have.applyAsInt(b) > 0) return true;
		return false;
	}

	/** The golden armour in the order a take from a base's chests wants it: the helmet first where the boots are good (goldPiece). */
	static List<String> golden(java.util.function.ToIntFunction<String> have) {
		return goodBoots(have) ? GOLDEN : GOLDEN_BOOTS_FIRST;
	}

	/**
	 * The golden piece in the bag to put on while nothing golden is worn: the piglins' piece (goldPiece) when the bag holds
	 * it, else any golden piece the bag holds (in the nether one on beats none); null for none.
	 */
	static String goldInBag(java.util.function.ToIntFunction<String> bag, String piece) {
		if (piece != null && bag.applyAsInt(piece) > 0) return piece;
		for (String g : GOLDEN) if (bag.applyAsInt(g) > 0) return g;
		return null;
	}

	/**
	 * Turns home for gold in one order before it is given up. A turn home takes the buddy out of the nether, and on an order
	 * from a base to its chests for a golden piece; a third turn would be the round of the glowstone run, where each turn
	 * came back without gold (in through the portal, home for gold, food, in again).
	 */
	static final int GOLD_TURNS = 2;

	/** What a turn home for gold comes to, with this many made already in the order. */
	enum GoldTurn { HOME, HOME_TO_THE_CHESTS, GIVE_UP }

	static GoldTurn goldTurn(int made, boolean fromBase) {
		if (made >= GOLD_TURNS) return GoldTurn.GIVE_UP;
		return fromBase ? GoldTurn.HOME_TO_THE_CHESTS : GoldTurn.HOME;
	}

	/** After a turn home (and the base's chests, on an order from a base): the order given up with no gold worn or carried. */
	static boolean goldGivesUp(int made, boolean goldNow) {
		return made >= GOLD_TURNS && !goldNow;
	}

	/**
	 * The order's way hunts creepers: a step of its plan kills them, or gets gunpowder (tnt and whatever else is made of it,
	 * by the plan's own recipe tree). False without a plan.
	 */
	static boolean creepers(ObtainPlan.Plan plan) {
		if (plan == null || plan.steps() == null) return false;
		for (ObtainPlan.Step s : plan.steps()) {
			if ("gunpowder".equals(s.item())) return true;
			if (s.act() == ObtainPlan.Act.KILL && s.sources() != null && s.sources().contains("creeper")) return true;
		}
		return false;
	}

	/** The gold ingots a blaze order packs for the piglins, at most: the dig's own target for a small order (gold_small_order). */
	static final int TRADE_GOLD = 48;
	/** And for an order of more than SMALL_RODS blaze rods: the dig's full target, so nothing is dug where the base has it. */
	static final int TRADE_GOLD_FULL = 96;
	static final int SMALL_RODS = 2;

	/**
	 * (the autopilot's pack_trade_gold) The base's gold ingots for an order that hunts blazes and gets no fire resistance at
	 * home: the autopilot trades gold with the piglins for that potion, and what the bag lacks of it is dug out of the
	 * netherrack first, 22 to 31 of the 40 minutes for 48 ingots (steering 212: what the base holds is taken). Null when the
	 * plan gets no blaze rods, a potion of fire resistance is at hand, one can be brewed at home (canBrew: a stand at the base
	 * and brewing at home on; then a wart, a powder for the stand, and a magma cream or a slime ball with a second powder), or
	 * no gold is there. have: the bag and the base's chests together.
	 */
	static Need tradeGold(ObtainPlan.Plan plan, java.util.function.ToIntFunction<String> have, boolean canBrew) {
		if (plan == null || plan.steps() == null || have.applyAsInt("gold_ingot") <= 0) return null;
		if (plan.steps().stream().noneMatch(s -> "blaze_rod".equals(s.item()) && s.act() != ObtainPlan.Act.TAKE)) return null;
		for (String potion : FIRE_RES) if (have.applyAsInt(potion) > 0) return null;
		int powder = have.applyAsInt("blaze_powder");
		boolean cream = have.applyAsInt("magma_cream") > 0 || have.applyAsInt("slime_ball") > 0 && powder > 1;
		if (canBrew && have.applyAsInt("nether_wart") > 0 && powder > 0 && cream) return null;
		int rods = plan.steps().stream().filter(s -> "blaze_rod".equals(s.item()) && s.act() != ObtainPlan.Act.TAKE).mapToInt(ObtainPlan.Step::count).sum();
		return new Need("gold for the piglins", List.of("gold_ingot"), rods > SMALL_RODS ? TRADE_GOLD_FULL : TRADE_GOLD);
	}

	/** How dangerous a step is: where it takes the buddy. */
	static Danger of(ObtainPlan.Step s, Nature.Dim here) {
		Nature.Dim dim = here;
		switch (s.act()) {
			case MINE -> {
				Nature.Place p = Nature.block(s.sources().get(0));
				if (p == null) return Danger.SURFACE;
				if (!p.in(here)) dim = p.dim();
				// one in view decides by its own height: obsidian beside it on the surface asked the whole deep kit, logs and cows
				// and all
				Integer y = here == Nature.Dim.OVERWORLD && dim == here ? seenY(s.sources()) : null;
				if (y != null) return y < 0 ? Danger.DEEP : y < 40 ? Danger.UNDERGROUND : Danger.SURFACE;
				if (dim == Nature.Dim.NETHER) return Danger.NETHER;
				if (dim == Nature.Dim.END) return Danger.END;
				if (p.where() == Nature.Where.DEEP || (p.bestY() != Integer.MIN_VALUE && p.bestY() < 0)) return Danger.DEEP;
				if (p.where() == Nature.Where.UNDERGROUND) return Danger.UNDERGROUND;
				return Danger.SURFACE;
			}
			case KILL -> {
				String m = s.sources().get(0);
				Nature.Place p = Nature.mob(m);
				if (p != null && !p.in(here)) dim = p.dim();
				if (dim == Nature.Dim.NETHER) return Danger.NETHER;
				if (dim == Nature.Dim.END) return Danger.END;
				if (List.of("cow", "pig", "sheep", "chicken", "rabbit", "salmon", "cod", "squid").contains(m)) return Danger.SURFACE;
				// the strong ones in iron and with a good sword: an enderman has 40 health and hits for seven on hard (the plan to
				// an elytra sent it after fourteen pearls with a wooden sword as its tenth step)
				return STRONG.contains(m) ? Danger.DEEP : Danger.UNDERGROUND;
			}
			case BARTER -> { return Danger.NETHER; }
			case SPECIAL -> {
				return switch (s.special()) {
					case "nether portal", "through the portal" -> Danger.NETHER;
					case "end portal", "find stronghold", "end ship", "end city" -> Danger.END;
					default -> here == Nature.Dim.NETHER ? Danger.NETHER : here == Nature.Dim.END ? Danger.END : Danger.SURFACE;
				};
			}
			default -> {
				return here == Nature.Dim.NETHER ? Danger.NETHER : here == Nature.Dim.END ? Danger.END : Danger.SURFACE;
			}
		}
	}

	/** The height of the nearest of these blocks the scan trusts, within 24 blocks of the buddy; null when none (or no game). */
	static Integer seenY(List<String> blocks) {
		var mc = AfkHelperClient.mc();
		if (mc == null || mc.player == null) return null;
		net.minecraft.core.BlockPos f = mc.player.blockPosition(), best = null;
		double bd = 24 * 24;
		for (String b : blocks) for (net.minecraft.core.BlockPos q : BlockScan.places(b)) {
			double d = q.distSqr(f);
			if (d < bd) { bd = d; best = q; }
		}
		return best == null ? null : best.getY();
	}

	/** Monsters a wooden sword and no armour do not see through. */
	static final List<String> STRONG = List.of("enderman", "witch", "cave_spider", "phantom", "pillager", "vindicator", "evoker", "ravager",
		"guardian", "elder_guardian", "breeze", "creaking");

	/** Everything that feeds the buddy, raw meat too (no rotten flesh, no spider eyes, no raw chicken). */
	static final List<String> ANY_FOOD = List.of("cooked_beef", "cooked_porkchop", "cooked_mutton", "cooked_chicken", "cooked_salmon", "cooked_cod",
		"bread", "baked_potato", "golden_carrot", "cooked_rabbit", "beef", "porkchop", "mutton", "rabbit", "apple", "carrot", "potato", "melon_slice",
		"sweet_berries", "cod", "salmon");

	/**
	 * Hunger on hard kills: below thirteen with nothing to eat, food comes before the order's next step, of any kind
	 * (AltoClef keeps a buffer of food points before every risky phase; this is the floor under that).
	 */
	static Need hungry(net.minecraft.client.player.LocalPlayer p, ObtainPlan.Have h) {
		// hurt it heals only from a food bar of 18: food then already, before the bar is low
		int bar = p.getFoodData().getFoodLevel();
		// and hurt at all with a bar that does not heal: it sat at 13 health with a bar of 10 and no food for ten minutes,
		// and a skeleton took the rest
		if (bar > 12 && !(bar < 18 && p.getHealth() < p.getMaxHealth() - 4)) return null;
		int have = 0;
		for (String i : ANY_FOOD) have += h.inv(i);
		return have > 0 ? null : new Need("something to eat", ANY_FOOD, 4);
	}

	/** Everything the kit of this danger lacks. */
	/**
	 * Wood from deep under the ground is a stair to the sky and back: not while a usable pickaxe of stone or better is in
	 * the bag (it climbed from y 7 for six logs, found none of the kinds it tried and lost the day).
	 */
	/** The first piece of the armour made as the iron comes that it lacks and has the iron for now, or null. */
	static Need affordableArmour(ObtainPlan.Have h) {
		int iron = h.inv("iron_ingot") + h.inv("raw_iron");
		for (Object[] a : AS_IT_COMES) {
			List<String> any = a[0].equals("shield") ? List.of("shield") : tiers((String) a[0], IRON_UP);
			int have = 0;
			for (String i : any) have += h.inv(i) + h.worn(i);
			if (have == 0) return iron >= (int) a[1] ? new Need(ASIS + a[0], any, 1) : null;
		}
		return null;
	}

	/** A piece of the armour made as the iron comes, and the iron it takes, best protection per ingot first. */
	static final String ASIS = "as the iron comes: ";
	static final Object[][] AS_IT_COMES = { { "shield", 1 }, { "chestplate", 8 }, { "leggings", 7 }, { "helmet", 5 }, { "boots", 4 } };

	/** Soprano carries the order (Alto.on, written there): only it brews. Here, so the kit's rules load without Soprano. */
	static volatile boolean sopranoBrews;

	static boolean skip(Need n, ObtainPlan.Have h) {
		// asked only with the iron for it in the bag (raw or smelted): it is no reason to go and mine
		if (n.name().startsWith(ASIS)) {
			String piece = n.name().substring(ASIS.length());
			for (Object[] a : AS_IT_COMES) if (a[0].equals(piece)) return h.inv("iron_ingot") + h.inv("raw_iron") < (int) a[1];
			return true;
		}
		if (n.name().equals("stone sword"))
			return h.inv("cobblestone") + h.inv("cobbled_deepslate") + h.inv("blackstone") < 2;
		// torches and a water bucket are the overworld's: in the nether no coal, no stem makes charcoal and water boils. out
		// of the overworld they wait for the way back, in the kit and in the order's own check of the kit: an order in the
		// nether without torches gave up as having no safe way
		if ((n.name().equals("torches") || n.name().equals("water bucket")) && h.dim() != Nature.Dim.OVERWORLD) return true;
		// (23 Nov 2026) the stone blocks are the overworld's too: the nether has no stone, and its building blocks are the
		// netherrack the fork digs on the way. with 11 cobblestone left by the portal (12 is enough) the kit sent the buddy to
		// wander for cobblestone at the route's first nether step for 20 minutes, until the stall (cascade heel-233 r4, box 1
		// heel-209 r4, a third on 20 Nov). in the End they are still asked
		if ((n.name().equals("blocks") || n.name().equals("more blocks")) && h.dim() == Nature.Dim.NETHER) return true;
		// the brew's: filled in the overworld only, and only Soprano brews (the buddy's own steps have no way to a water bottle)
		if ((n.name().equals("water bottles") || n.name().equals("redstone")) && (h.dim() != Nature.Dim.OVERWORLD || !sopranoBrews)) return true;
		if (!n.name().equals("wood")) return false;
		var mc = AfkHelperClient.mc();
		if (mc == null || mc.player == null) return false;
		var p = mc.player;
		net.minecraft.core.BlockPos f = p.blockPosition();
		if (p.level().canSeeSky(f.above())) return false;
		int sky = p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, f.getX(), f.getZ());
		if (sky - f.getY() < 20) return false;
		// and wood for one more pickaxe in the bag: with the wood not asked the last pickaxes wore through at y 8, and none
		// could be made down there
		int wood = h.inv("stick");
		for (String w : VanillaData.tag("item", "planks")) wood += 2 * h.inv(w);
		for (String w : VanillaData.tag("item", "logs")) wood += 8 * h.inv(w);
		if (wood < 2) return false;
		for (String t : STONE_UP) if (h.inv(t + "_pickaxe") > 0) return true;
		return false;
	}

	static List<Need> missingAll(Danger d, ObtainPlan.Have h) {
		List<Need> out = new ArrayList<>();
		for (Need n : kit(d)) {
			if (skip(n, h)) continue;
			int have = 0;
			for (String i : n.any()) have += h.inv(i) + h.worn(i);
			if (have < enough(n)) out.add(new Need(n.name(), n.any(), n.count() - have));
		}
		return out;
	}

	/**
	 * A stock of eight or more (food, torches, blocks) is enough at three quarters: with seven meals of eight it hunted
	 * four minutes for one beef. Once it is short, the whole count is fetched.
	 */
	static int enough(Need n) { return n.count() >= 8 ? (n.count() * 3 + 3) / 4 : n.count(); }

	/** The first need of the kit for this kind that is not met, or null. */
	static Need missing(Danger d, ObtainPlan.Have h) {
		for (Need n : kit(d)) {
			if (skip(n, h)) continue;
			int have = 0;
			for (String i : n.any()) have += h.inv(i) + h.worn(i);
			// the whole count: the planner takes what the buddy has off it itself
			if (have < enough(n)) return n;
		}
		return null;
	}
}
