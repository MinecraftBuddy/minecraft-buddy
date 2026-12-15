package net.milenco.buddy.client;

import java.lang.ref.WeakReference;

/**
 * The obtain order's game clock, in ticks: the game time of the world the buddy is in, summed world by world, so that it
 * does not jump at a change of dimension. Paper keeps a game time per world: within one run the nether's ran about 5,900
 * ticks (5 minutes) ahead of the overworld's, and a wait begun in one world read as over at once in the other (or as five
 * minutes longer on the way back): the 180 s wait after a turn home for gold read over at once, and the turns came every
 * 40 s.
 * <p>
 * The first reading takes the world's own game time, so within the first world the clock reads as the game time did; from
 * there it runs on by each world's own ticks: within one world by the change of its game time (a faster tick rate
 * included), at a change of world (another level object: a dimension, a reconnect) by one tick. A game time that goes back
 * in one world (a correction from the server) neither sets the clock back nor counts its ticks twice. One clock for the
 * session, never set back, so that the waits an order keeps from the order before still compare. Read every tick
 * (AfkHelperClient's start of the tick), so that a change of world loses no more than the moments between two ticks.
 */
final class OrderClock {
	/** The clock the orders read (Obtain, Alto, ObtainRoute). */
	static final OrderClock ORDER = new OrderClock();

	/** The clock in ticks, -1 before the first reading. */
	private long ticks = -1;
	/** The world of the last reading (held weakly: a level left behind is not kept from the collector), and its game time. */
	private WeakReference<Object> world = new WeakReference<>(null);
	private long seen;

	/** The clock in ticks after a reading of {@code world}'s game time; {@code world} is whatever stands for one world (a level). */
	long read(Object world, long gameTime) {
		if (ticks < 0) ticks = gameTime;
		else if (this.world.get() != world) ticks++;
		else if (gameTime > seen) ticks += gameTime - seen;
		else return ticks;
		if (this.world.get() != world) this.world = new WeakReference<>(world);
		seen = gameTime;
		return ticks;
	}

	/** The orders' clock read in the level the buddy is in, in ticks. */
	static long ticks(net.minecraft.world.level.Level level) {
		return ORDER.read(level, level.getGameTime());
	}

	/** The same in milliseconds of game time (50 a tick), what the order's waits are kept in. */
	static long ms(net.minecraft.world.level.Level level) {
		return ticks(level) * 50;
	}
}
