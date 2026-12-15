package net.milenco.buddy.client;

/**
 * Armour and a bed (Stash.wearBest). The server drops the inventory clicks of a sleeping player, while the client shows the
 * piece worn at once: the server keeps it in the bag, the armour value stays 0, and wearBest, comparing against the slot the
 * client shows, never tries again. A chest screen later refreshes only the bag slots, so the set then shows twice. In 10 of
 * 23 packs at night the armour went on in bed; one run went 40 minutes at armour 0. So nothing goes on while in bed or just
 * after, and armour shown worn that the server's armour value does not count asks the server for the whole inventory again.
 * Pure: the caller gives the game's state and the clock.
 */
final class ArmourSync {
	/** After the bed, this long before a piece goes on: the wake-up reaches the server first. */
	static final long WAKE_MS = 1500;
	/** Armour points shown worn above the server's armour value for this long, awake, are a desync. */
	static final long DESYNC_MS = 3000;
	/** At most one resync in this long. */
	static final long RESYNC_GAP_MS = 30_000;

	private long lastSleep = Long.MIN_VALUE / 2, shortSince = -1, lastResync = Long.MIN_VALUE / 2;

	/** Armour may go on now: awake, and not just woken. Asked every tick, so that the bed is seen. */
	boolean mayWear(boolean sleeping, long now) {
		if (sleeping) lastSleep = now;
		return !sleeping && now - lastSleep >= WAKE_MS;
	}

	/**
	 * The inventory wants a resync from the server now: the armour points of the pieces shown worn above the armour value
	 * the server reports, for DESYNC_MS while awake, and no resync in the last RESYNC_GAP_MS. Asked every tick.
	 */
	boolean resyncDue(int shown, int armourValue, boolean awake, long now) {
		if (!awake || shown <= armourValue) {
			shortSince = -1;
			return false;
		}
		if (shortSince < 0) shortSince = now;
		return now - shortSince >= DESYNC_MS && now - lastResync >= RESYNC_GAP_MS;
	}

	/** The resync was asked: the next only after RESYNC_GAP_MS, and the shortfall watched anew. */
	void resynced(long now) {
		lastResync = now;
		shortSince = -1;
	}
}
