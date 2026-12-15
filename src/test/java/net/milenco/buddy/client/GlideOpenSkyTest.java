package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;

// (Glide.openOverhead, land_open_sky) a spot to land on from the air has the sky open over the five by five round it: the
// two 'Elytra F' flags of 13 and 15 Dec 2026 came as a landing sank into a gap between jungle crowns, at a spot whose own
// column was open to the sky
class GlideOpenSkyTest {
	// the ground's first air at y 65 everywhere
	private static final IntBinaryOperator FLAT = (x, z) -> 65;

	@Test
	void openGroundIsOpen() {
		assertTrue(Glide.openOverhead(FLAT, 0, 65, 0));
	}

	@Test
	void aGapInTheCrownsIsNotOpen() {
		// the spot's own column open, the crowns two blocks off at first air 76
		IntBinaryOperator canopy = (x, z) -> x == 0 && z == 0 ? 65 : Math.abs(x) <= 1 && Math.abs(z) <= 1 ? 65 : 76;
		assertFalse(Glide.openOverhead(canopy, 0, 65, 0));
	}

	@Test
	void aStepOrALowWallBesideIsFine() {
		IntBinaryOperator step = (x, z) -> x == 2 ? 67 : 65;
		assertTrue(Glide.openOverhead(step, 0, 65, 0));
	}

	@Test
	void aTreeThreeBlocksOffDoesNotCount() {
		IntBinaryOperator tree = (x, z) -> x == 3 && z == 0 ? 72 : 65;
		assertTrue(Glide.openOverhead(tree, 0, 65, 0));
		assertFalse(Glide.openOverhead(tree, 1, 65, 0));
	}
}
