package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// (Glide.pullOver) a rocket the client sees late is no failed shot: on a busy server every shot read as failed and the buddy
// fired a rocket every half second (three fly lines turned home by the rockets at 700 to 800 blocks, 10 Dec 2026)
class GlideRocketTest {
	@Test
	void aRocketNotYetSeenIsWaitedForThroughTheCooldown() {
		for (int cooldown = 9; cooldown >= 1; cooldown--) assertFalse(Glide.pullOver(false, false, 12, cooldown), "cooldown " + cooldown);
		assertTrue(Glide.pullOver(false, false, 5, 0), "half a second and no rocket: the shot failed");
	}

	@Test
	void aRocketSeenAndGoneHasBurst() {
		assertTrue(Glide.pullOver(false, true, 8, 0));
		assertTrue(Glide.pullOver(false, true, 8, 6));
	}

	@Test
	void aPullingRocketOrNoGuessLeftChangesNothing() {
		assertFalse(Glide.pullOver(true, true, 8, 0));
		assertFalse(Glide.pullOver(true, false, 8, 0));
		assertFalse(Glide.pullOver(false, true, 0, 0));
	}

	// (Glide.shotPending) a rocket that shows a second or more after the shot is waited for at cruise height: a shot every
	// half second burnt two and a half times the line's rate, and two fly lines turned home at about 750 blocks (12 Dec 2026)
	@Test
	void anUnseenRocketIsWaitedForLongerAtCruiseHeight() {
		assertTrue(Glide.shotPending(100, 100 + 39, 60), "1.95 s at height 60: still on its way");
		assertFalse(Glide.shotPending(100, 100 + 40, 60), "two seconds and no rocket: the next shot may go");
		assertTrue(Glide.shotPending(100, 100 + 9, 10), "low: the cooldown only");
		assertFalse(Glide.shotPending(100, 100 + 10, 10), "low: the next shot after half a second, as a climb needs it");
		assertFalse(Glide.shotPending(-1, 500, 60), "no shot on its way");
		assertFalse(Glide.shotPending(100, 120, Double.NaN), "no height known: the cooldown only");
	}
}
