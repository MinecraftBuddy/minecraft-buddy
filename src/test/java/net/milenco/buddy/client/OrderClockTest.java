package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The orders' game clock (OrderClock): the world's game time, summed world by world, with no jump at a change of dimension. */
class OrderClockTest {
	/** Two worlds of one server whose game times differ, as Paper keeps them: the nether about 5,900 ticks ahead. */
	private final Object overworld = new Object(), nether = new Object();

	@Test
	void theFirstWorldReadsAsItsGameTime() {
		OrderClock c = new OrderClock();
		assertEquals(120_000, c.read(overworld, 120_000));
		assertEquals(120_001, c.read(overworld, 120_001));
		// a faster tick rate, or a gap between two readings: every tick the world ran counts
		assertEquals(120_101, c.read(overworld, 120_101));
	}

	@Test
	void aChangeOfWorldIsOneTickWhateverTheOtherWorldsTime() {
		OrderClock c = new OrderClock();
		c.read(overworld, 120_000);
		assertEquals(120_001, c.read(nether, 125_900));
		assertEquals(120_021, c.read(nether, 125_920));
		// and back: a world behind the one before is no step back
		assertEquals(120_022, c.read(overworld, 120_030));
		assertEquals(120_032, c.read(overworld, 120_040));
	}

	@Test
	void aWaitBegunInOneWorldRunsOnInTheOther() {
		OrderClock c = new OrderClock();
		// the 180 s wait after a turn home for gold, begun in the overworld, the buddy then 40 s in the nether
		long from = c.read(overworld, 120_000) * 50;
		c.read(nether, 125_900);
		long now = c.read(nether, 126_700) * 50;
		assertFalse(now - from > 180_000, "40 s in the nether is no 180 s wait over");
		assertEquals(40_050, now - from);
		// and over once the time has passed
		now = c.read(nether, 129_500) * 50;
		assertTrue(now - from > 180_000);
	}

	@Test
	void aGameTimeThatGoesBackNeitherSetsTheClockBackNorCountsTwice() {
		OrderClock c = new OrderClock();
		c.read(overworld, 500);
		c.read(overworld, 510);
		// the server's correction a few ticks back
		assertEquals(510, c.read(overworld, 507));
		assertEquals(510, c.read(overworld, 510));
		assertEquals(512, c.read(overworld, 512));
	}

	@Test
	void anotherLevelOfTheSameDimensionIsAnotherWorld() {
		OrderClock c = new OrderClock();
		c.read(overworld, 900_000);
		// a reconnect, or another server: a new level whose game time has nothing to do with the last
		assertEquals(900_001, c.read(new Object(), 42));
	}
}
