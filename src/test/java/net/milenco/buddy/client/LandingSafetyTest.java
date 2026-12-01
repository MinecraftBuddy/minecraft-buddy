package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.milenco.buddy.client.LandingSafety.Mob;
import net.milenco.buddy.client.LandingSafety.Seen;
import net.milenco.buddy.client.LandingSafety.Trigger;

/** The rules that keep a landing out of the monsters' reach (LandingSafety): the spot, the way down, the walk, the escape. */
class LandingSafetyTest {
	private static Mob zombie(double x, double z) { return new Mob(x, 64, z, false); }

	private static Mob creeper(double x, double z) { return new Mob(x, 64, z, true); }

	@Test
	void aSpotWithAMonsterOrACreeperNearIsLeftOut() {
		assertTrue(LandingSafety.clear(List.of(), 0, 64, 0));
		assertFalse(LandingSafety.clear(List.of(zombie(7, 0)), 0, 64, 0), "a zombie within 8");
		assertTrue(LandingSafety.clear(List.of(zombie(9, 0)), 0, 64, 0));
		assertFalse(LandingSafety.clear(List.of(creeper(11, 0)), 0, 64, 0), "a creeper within 12");
		assertTrue(LandingSafety.clear(List.of(creeper(13, 0)), 0, 64, 0));
		// a monster in a cave under the spot counts by its distance
		assertTrue(LandingSafety.clear(List.of(new Mob(0, 50, 0, false)), 0, 64, 0));
	}

	@Test
	void withNoClearSpotTheOneFarthestFromTheMonsters() {
		List<Mob> mobs = List.of(zombie(0, 0), creeper(4, 0));
		double near = LandingSafety.fallback(LandingSafety.nearest(mobs, 6, 64, 0), 6);
		double far = LandingSafety.fallback(LandingSafety.nearest(mobs, -20, 64, 0), 20);
		assertTrue(far > near, "the spot 20 off the zombie beats the one 2 off the creeper");
		// beyond the reach it counts no more: then the nearer to the aim
		assertTrue(LandingSafety.fallback(40, 5) > LandingSafety.fallback(60, 25));
		assertEquals(Double.POSITIVE_INFINITY, LandingSafety.nearest(List.of(), 0, 0, 0));
	}

	@Test
	void theQuickLandingAtNightOrWithAMonsterNearTheSpot() {
		assertTrue(LandingSafety.quick(true, Double.POSITIVE_INFINITY), "at night");
		assertTrue(LandingSafety.quick(false, 15), "a monster within 16 of the spot");
		assertFalse(LandingSafety.quick(false, 20), "by day, none near");
		assertFalse(LandingSafety.quick(false, Double.POSITIVE_INFINITY));
	}

	@Test
	void aNewSpotOnceAndOnlyHighUp() {
		assertTrue(LandingSafety.mayRepick(false, 30));
		assertFalse(LandingSafety.mayRepick(false, 8), "low and slow: a break-off lands anywhere");
		assertFalse(LandingSafety.mayRepick(true, 30), "once a landing");
	}

	@Test
	void noWalkOfTheLastBlocksAtNightOrWithAMonsterNear() {
		assertTrue(LandingSafety.walkIn(false, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
		assertFalse(LandingSafety.walkIn(true, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY), "at night");
		assertFalse(LandingSafety.walkIn(false, 10, Double.POSITIVE_INFINITY), "a monster near the buddy");
		assertFalse(LandingSafety.walkIn(false, 30, 12), "a monster near the point");
	}

	@Test
	void theEscapeAfterALanding() {
		assertEquals(Trigger.NONE, LandingSafety.trigger(false, List.of()));
		// a hit with a zombie by: away; a hurt with no monster near (the landing's own fall): stay
		assertEquals(Trigger.HIT, LandingSafety.trigger(true, List.of(new Seen(2, 0, false, false, false))));
		assertEquals(Trigger.NONE, LandingSafety.trigger(true, List.of()));
		assertEquals(Trigger.NONE, LandingSafety.trigger(false, List.of(new Seen(2, 0, false, false, false))), "a zombie, no hit yet");
		// a creeper within 6 with a line, within 3 up or down
		assertEquals(Trigger.CREEPER, LandingSafety.trigger(false, List.of(new Seen(5, 0, true, false, true))));
		assertEquals(Trigger.NONE, LandingSafety.trigger(false, List.of(new Seen(5, 0, true, false, false))), "no line of sight");
		assertEquals(Trigger.NONE, LandingSafety.trigger(false, List.of(new Seen(5, 4, true, false, true))), "four below");
		assertEquals(Trigger.NONE, LandingSafety.trigger(false, List.of(new Seen(6.5, 0, true, false, true))), "past 6");
		// any swelling creeper within 7, line or none: its fuse runs down only past 7
		assertEquals(Trigger.SWELL, LandingSafety.trigger(false, List.of(new Seen(6.5, 0, true, true, false))));
		assertEquals(Trigger.NONE, LandingSafety.trigger(false, List.of(new Seen(8, 0, true, true, true))));
		assertEquals(Trigger.SWELL, LandingSafety.trigger(true, List.of(new Seen(2, 0, false, false, false), new Seen(6, 0, true, true, true))));
	}

	@Test
	void theEscapeFliesWithAClearClimbElseRuns() {
		assertTrue(LandingSafety.flies(-50, true));
		assertFalse(LandingSafety.flies(Double.NaN, true), "no clear climb: on foot");
		assertFalse(LandingSafety.flies(-50, false), "no rockets or no elytra: on foot");
	}

	@Test
	void awayFromTheMonsters() {
		// a creeper east and a zombie south-east: away west and north
		double[] a = LandingSafety.away(List.of(creeper(5, 0), zombie(5, 5)), 0, 0, 0, 48);
		assertEquals(48, Math.hypot(a[0], a[1]), 1e-6);
		assertTrue(a[0] < -30 && a[1] < 0, "to " + a[0] + "," + a[1]);
		// none: along the look (yaw -90 looks toward +x)
		double[] b = LandingSafety.away(List.of(), 10, 10, -90, 16);
		assertEquals(26, b[0], 1e-6);
		assertEquals(10, b[1], 1e-6);
	}
}
