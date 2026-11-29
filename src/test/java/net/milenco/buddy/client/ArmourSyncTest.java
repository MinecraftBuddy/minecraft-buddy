package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Armour and a bed: nothing goes on in bed or just after, and armour shown worn that the server does not count asks a resync. */
class ArmourSyncTest {
	@Test
	void noArmourInBedNorJustAfter() {
		ArmourSync s = new ArmourSync();
		assertTrue(s.mayWear(false, 10_000), "awake from the start");
		assertFalse(s.mayWear(true, 20_000), "in bed");
		assertFalse(s.mayWear(false, 20_050), "just woken");
		assertFalse(s.mayWear(false, 20_000 + ArmourSync.WAKE_MS - 1));
		assertTrue(s.mayWear(false, 20_000 + ArmourSync.WAKE_MS));
	}

	// a diamond set shown (20 points) at an armour value of 0, awake: asked after DESYNC_MS, once in RESYNC_GAP_MS
	@Test
	void armourTheServerDoesNotCountAsksAResync() {
		ArmourSync s = new ArmourSync();
		assertFalse(s.resyncDue(20, 0, true, 1_000));
		assertFalse(s.resyncDue(20, 0, true, 1_000 + ArmourSync.DESYNC_MS - 1));
		assertTrue(s.resyncDue(20, 0, true, 1_000 + ArmourSync.DESYNC_MS));
		// not sent yet (a screen open, a bite): still due
		assertTrue(s.resyncDue(20, 0, true, 1_000 + ArmourSync.DESYNC_MS + 500));
		s.resynced(5_000);
		assertFalse(s.resyncDue(20, 0, true, 5_000 + ArmourSync.DESYNC_MS));
		assertFalse(s.resyncDue(20, 0, true, 5_000 + ArmourSync.RESYNC_GAP_MS - 1));
		assertTrue(s.resyncDue(20, 0, true, 5_000 + ArmourSync.RESYNC_GAP_MS));
	}

	// a piece just put on counts at the server a moment later; asleep the shortfall is no desync yet; part of the set counted
	// is still short
	@Test
	void aShortLagOrSleepIsNoDesync() {
		ArmourSync s = new ArmourSync();
		assertFalse(s.resyncDue(8, 0, true, 1_000));
		assertFalse(s.resyncDue(8, 8, true, 2_000), "counted: the watch starts over");
		assertFalse(s.resyncDue(8, 0, true, 2_500));
		assertFalse(s.resyncDue(8, 0, true, 2_500 + ArmourSync.DESYNC_MS - 1));
		assertFalse(s.resyncDue(8, 0, false, 9_000), "asleep");
		assertFalse(s.resyncDue(20, 12, true, 10_000));
		assertTrue(s.resyncDue(20, 12, true, 10_000 + ArmourSync.DESYNC_MS));
	}
}
