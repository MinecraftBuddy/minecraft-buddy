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

	/** The milliseconds to the next piece, r a random number from 0 to 1. */
	static long between(boolean danger, double r) {
		return danger ? 200 + (long) (r * 250) : 700 + (long) (r * 900);
	}
}
