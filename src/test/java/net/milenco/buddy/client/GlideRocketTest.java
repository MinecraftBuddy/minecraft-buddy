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

	// (Glide.shotPending) at cruise height the next shot waits for the last rocket's shortest life, and up to two seconds for
	// one not seen yet: rockets went from sight within half a second and the buddy fired every half second at full speed,
	// twice the line's rate, so fly lines turned home at 500 to 1000 blocks (12 Dec 2026)
	@Test
	void atCruiseHeightTheNextShotWaitsForTheLastRocketsShortestLife() {
		assertTrue(Glide.shotPending(10, true, 20, 60), "seen and gone after half a second: it cannot have burnt out yet");
		assertTrue(Glide.shotPending(19, true, 20, 60));
		assertFalse(Glide.shotPending(20, true, 20, 60), "its shortest life is over");
		assertTrue(Glide.shotPending(39, false, 20, 60), "not seen: up to two seconds");
		assertFalse(Glide.shotPending(40, false, 20, 60));
		assertTrue(Glide.shotPending(39, true, 40, 60), "a rocket of flight 3 lives at least 40 ticks");
	}

	@Test
	void lowOrWithNoHeightKnownOnlyTheCooldown() {
		assertTrue(Glide.shotPending(9, true, 20, 10));
		assertFalse(Glide.shotPending(10, true, 20, 10), "low: the next shot after half a second, as a climb needs it");
		assertFalse(Glide.shotPending(10, false, 20, 10));
		assertFalse(Glide.shotPending(10, true, 20, Double.NaN));
	}
}
