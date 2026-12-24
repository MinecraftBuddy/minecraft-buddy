package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WearPaceTest {
	@Test
	void atLeisureAsBefore() {
		assertEquals(700, WearPace.between(false, 0));
		assertTrue(WearPace.between(false, 0.999) < 1600);
	}

	@Test
	void inDangerFourPiecesWithinTwoSeconds() {
		assertEquals(200, WearPace.between(true, 0));
		assertTrue(4 * WearPace.between(true, 0.999) < 2000);
	}
}
