package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;

/**
 * The base's containers that an order packs from and stores into (Base.pick): a double chest once from its two halves, a
 * chest the game keeps shut left out, a barrel kept, nearest to the bed first and none beyond the radius.
 */
class BaseContainersTest {
	private static final BlockPos BED = new BlockPos(0, 64, 0);

	private static Base.Found single(int x, int z) { return new Base.Found(new BlockPos(x, 64, z), Base.Kind.CHEST, null, false, false); }

	private static Base.Found half(int x, int z, int ox, int oz) {
		return new Base.Found(new BlockPos(x, 64, z), Base.Kind.CHEST, new BlockPos(ox, 64, oz), false, false);
	}

	private static Base.Found barrel(int x, int z, boolean underABlock) {
		return new Base.Found(new BlockPos(x, 64, z), Base.Kind.BARREL, null, underABlock, false);
	}

	@Test
	void aDoubleChestCountsOnceFromItsTwoHalves() {
		// both halves found: one position, the half nearer to the bed
		List<BlockPos> got = Base.pick(List.of(half(5, 0, 6, 0), half(6, 0, 5, 0)), BED, 16);
		assertEquals(List.of(new BlockPos(5, 64, 0)), got);
		// the same from the other order of the scan
		assertEquals(got, Base.pick(List.of(half(6, 0, 5, 0), half(5, 0, 6, 0)), BED, 16));
		// only the far half found (the other in a chunk not scanned): still that one double chest, at its near half
		assertEquals(got, Base.pick(List.of(half(6, 0, 5, 0)), BED, 16));
	}

	@Test
	void twoDoubleChestsSideBySideAreTwo() {
		List<BlockPos> got = Base.pick(List.of(half(3, 0, 4, 0), half(4, 0, 3, 0), half(3, 1, 4, 1), half(4, 1, 3, 1)), BED, 16);
		assertEquals(List.of(new BlockPos(3, 64, 0), new BlockPos(3, 64, 1)), got);
	}

	@Test
	void aChestWithItsLidShutIsLeftOut() {
		// a single chest under a block
		Base.Found shut = new Base.Found(new BlockPos(2, 64, 0), Base.Kind.CHEST, null, true, false);
		assertEquals(List.of(new BlockPos(4, 64, 0)), Base.pick(List.of(shut, single(4, 0)), BED, 16));
		// a double chest with a block on one half's lid: the game opens neither half, so both are left out
		Base.Found near = new Base.Found(new BlockPos(5, 64, 0), Base.Kind.CHEST, new BlockPos(6, 64, 0), false, true);
		Base.Found far = new Base.Found(new BlockPos(6, 64, 0), Base.Kind.CHEST, new BlockPos(5, 64, 0), true, false);
		assertTrue(Base.pick(List.of(near, far), BED, 16).isEmpty());
		// found from the open half alone
		assertTrue(Base.pick(List.of(near), BED, 16).isEmpty());
	}

	@Test
	void aBarrelIsKeptWhateverIsOnIt() {
		assertEquals(List.of(new BlockPos(3, 64, 0)), Base.pick(List.of(barrel(3, 0, true)), BED, 16));
		assertEquals(List.of(new BlockPos(3, 64, 0)), Base.pick(List.of(barrel(3, 0, false)), BED, 16));
	}

	@Test
	void nearestToTheBedFirstAndNoneBeyondTheRadius() {
		List<BlockPos> got = Base.pick(List.of(single(9, 0), barrel(0, 2, false), half(4, 0, 4, 1), half(4, 1, 4, 0), single(17, 0)), BED, 16);
		assertEquals(List.of(new BlockPos(0, 64, 2), new BlockPos(4, 64, 0), new BlockPos(9, 64, 0)), got);
	}
}
