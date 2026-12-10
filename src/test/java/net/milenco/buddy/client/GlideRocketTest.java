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
}
