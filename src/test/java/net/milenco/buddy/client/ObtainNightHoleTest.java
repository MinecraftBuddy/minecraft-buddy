package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** When the night's hole waits for the dark and for a bed (night_hole_late). */
class ObtainNightHoleTest {
	@Test
	void onlyThePhantomsAskForIt() {
		assertTrue(ObtainSafe.holeWaits(11_520, true, 20, false, false));
		assertTrue(ObtainSafe.holeWaits(12_679, true, 20, false, false));
		assertFalse(ObtainSafe.holeWaits(12_680, true, 20, false, false));
	}

	@Test
	void aBedGetsItsTurn() {
		assertTrue(ObtainSafe.holeWaits(12_900, true, 20, false, true));
		assertFalse(ObtainSafe.holeWaits(13_000, true, 20, false, true));
		// under way to it, or in it
		assertTrue(ObtainSafe.holeWaits(14_000, true, 20, true, false));
	}

	@Test
	void thinArmourOrHurtDigsInAtSunset() {
		assertFalse(ObtainSafe.holeWaits(11_520, false, 20, false, true));
		assertFalse(ObtainSafe.holeWaits(11_520, true, 15, false, true));
	}
}
