package net.milenco.buddy.client;

/**
 * The time between two pieces of armour put on (Stash.wearBest). At leisure a person takes a moment for each; with a monster
 * near, the pieces go on as fast as shift-clicks do. On the rig three zombies took 22 hp off a buddy that came from its base's
 * chests at night with the whole diamond set still in the bag: four pieces at a second each.
 */
final class WearPace {
	private WearPace() {}

	/** A monster this near, in blocks, is a danger. */
	static final double NEAR = 12;

	/** A hit this long ago, in milliseconds, still is one. */
	static final long HURT_MS = 3000;

	/** The time between two looks for something to wear. */
	static final long LOOK_MS = 300;

	/**
	 * Whether the bag's armour stays in the bag. While an order's goods go into the base's chests, always: a piece of them put
	 * on would stay out. While the order packs (or puts back what the chests get), too, but the pass that takes the kit
	 * (stocking) lets it on in danger: it counts what is worn as well as what is carried. A buddy fought two zombies, a spider
	 * and a skeleton between two of its base's chests with the whole diamond set in the bag: 30 hp in eleven hits, dead.
	 */
	static boolean inBag(boolean storing, boolean packing, boolean stocking, boolean danger) {
		return storing || packing && !(stocking && danger);
	}

	/** The milliseconds to the next piece, r a random number from 0 to 1. */
	static long between(boolean danger, double r) {
		return danger ? 200 + (long) (r * 250) : 700 + (long) (r * 900);
	}
}
