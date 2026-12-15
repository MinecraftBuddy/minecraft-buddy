package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;

/**
 * What the base's chests already hold, for the note at an asked order (ObtainAsk.heldInBase): only the looks of the server the
 * buddy is on, in the base's dimension and within its 16 blocks; a double chest once; a look the buddy cannot trust left out.
 */
class ObtainAskHeldTest {
	private static final String HERE = "play.example.net", OTHER = "test.example.net";
	private static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether";
	private static final BlockPos BED = new BlockPos(0, 64, 0);
	private static final Set<String> COBBLE = Set.of("cobblestone"), LOGS = Set.of("oak_log");

	private static Containers.Look look(String server, String dim, int x, int y, int z, long seen, int size, Map<String, Integer> items) {
		return new Containers.Look(server, dim, new BlockPos(x, y, z), seen, size, items);
	}

	private static Containers.Look chest(int x, int z, long seen, int cobble) {
		return look(HERE, OVERWORLD, x, 64, z, seen, 27, Map.of("cobblestone", cobble));
	}

	private static int held(Set<String> ids, List<Containers.Look> opened, List<Containers.Look> kept) {
		return ObtainAsk.heldInBase(ids, HERE, OVERWORLD, BED, Obtain.PACK_NEAR, opened, kept, pos -> false);
	}

	@Test
	void onlyThisServersChestsInTheBaseCount() {
		List<Containers.Look> opened = new ArrayList<>(List.of(
			chest(3, 2, 1_000, 20),
			// the same base on another server (a copy of the world): its logs and stone are not here
			look(OTHER, OVERWORLD, 3, 64, 3, 1_500, 27, Map.of("oak_log", 85, "cobblestone", 100)),
			look(OTHER, OVERWORLD, 3, 64, 2, 9_000, 27, Map.of("cobblestone", 300)),
			// this server's nether, at the same numbers
			look(HERE, NETHER, 1, 64, 1, 1_600, 27, Map.of("cobblestone", 50)),
			// this server, out of the base
			chest(40, 0, 1_700, 70),
			look(HERE, OVERWORLD, 0, 90, 0, 1_800, 27, Map.of("cobblestone", 7))));
		assertEquals(20, held(COBBLE, opened, List.of()));
		assertEquals(0, held(LOGS, opened, List.of()));
		// a chest record of the buddy's own (Stash) with no look on this server counts nothing, whatever it holds: a record kept
		// under this server's name for a chest of another
		List<Containers.Look> kept = List.of(look(HERE, OVERWORLD, 3, 64, 3, 2_000, 27, Map.of("oak_log", 85)),
			look(HERE, OVERWORLD, 3, 64, 2, 1_000, 27, Map.of("cobblestone", 20)));
		assertEquals(20, held(COBBLE, opened, kept));
		assertEquals(0, held(LOGS, opened, kept));
		// another server's record never says this one's look missed an open
		assertEquals(20, held(COBBLE, opened, List.of(look(OTHER, OVERWORLD, 3, 64, 2, 900_000, 27, Map.of()))));
	}

	@Test
	void aDoubleChestCountsOnceAndHalfOfOneNotAtAll() {
		// both halves, written by one look with one time: the whole chest's 54 slots under each
		Map<String, Integer> both = Map.of("cobblestone", 448);
		List<Containers.Look> opened = List.of(
			look(HERE, OVERWORLD, 5, 64, 0, 2_000, 54, both),
			look(HERE, OVERWORLD, 6, 64, 0, 2_000, 54, both));
		assertEquals(448, held(COBBLE, opened, List.of()));
		// the buddy's chest records of it, for two players and for each half: no second count
		List<Containers.Look> kept = List.of(look(HERE, OVERWORLD, 5, 64, 0, 2_100, 54, both), look(HERE, OVERWORLD, 6, 64, 0, 2_100, 54, both));
		assertEquals(448, held(COBBLE, opened, kept));
		// a double chest across the base's edge counts once, by the half inside
		assertEquals(64, held(COBBLE, List.of(
			look(HERE, OVERWORLD, 16, 64, 3, 3_000, 54, Map.of("cobblestone", 64)),
			look(HERE, OVERWORLD, 17, 64, 3, 3_000, 54, Map.of("cobblestone", 64))), List.of()));
		// a half whose other half was looked at again later (the chest split, a single chest now): the old half is left out
		assertEquals(10, held(COBBLE, List.of(
			look(HERE, OVERWORLD, 5, 64, 0, 4_000, 27, Map.of("cobblestone", 10)),
			look(HERE, OVERWORLD, 6, 64, 0, 2_000, 54, both)), List.of()));
		// two chests side by side, looked into at two times: two chests
		assertEquals(30, held(COBBLE, List.of(chest(-4, 0, 5_000, 10), chest(-4, 1, 5_050, 20)), List.of()));
	}

	@Test
	void aLookTheBuddyCannotTrustIsLeftOut() {
		Containers.Look a = chest(-2, -2, 10_000, 30), b = chest(-3, 2, 20_000, 12);
		// the buddy's own visit closes the chest seconds after the last change the look has: trusted
		assertEquals(42, held(COBBLE, List.of(a, b), List.of(look(HERE, OVERWORLD, -3, 64, 2, 25_000, 27, Map.of("cobblestone", 12)))));
		// a visit minutes after the look that the look missed: what lies there now is not known
		assertEquals(12, held(COBBLE, List.of(a, b), List.of(look(HERE, OVERWORLD, -2, 64, -2, 10_000 + 5 * 60_000, 27, Map.of("cobblestone", 30)))));
		// a chest the world in view shows gone
		BlockPos broken = new BlockPos(-3, 64, 2);
		assertEquals(30, ObtainAsk.heldInBase(COBBLE, HERE, OVERWORLD, BED, Obtain.PACK_NEAR, List.of(a, b), List.of(), broken::equals));
	}
}
