package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The watch after an order: when it gives way to the buddy's ordinary life. */
class ObtainWatchTest {
	@Test
	void afterAPlainCommandTheWatchGoesOnAsItAlwaysDid() {
		// the practice rig's orders are plain commands: between two of them the same step as before, in a base or not
		assertTrue(Obtain.watchGoesOn(false, false));
		assertTrue(Obtain.watchGoesOn(false, true));
	}

	@Test
	void afterAnAskedOrderTheWatchEndsInTheBase() {
		// the goods in the base's chests, or a respawn at its bed: the base's chores, bed and fights go on
		assertFalse(Obtain.watchGoesOn(true, true));
	}

	@Test
	void afterAnAskedOrderOutInTheWildTheWatchGoesOn() {
		// given up far from home with nobody to follow: nothing else keeps the buddy fighting there
		assertTrue(Obtain.watchGoesOn(true, false));
	}
}
