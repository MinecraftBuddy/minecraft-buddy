package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

/** Where an asked order's goods go at done, and what the whisper says of them: never a delivery that does not begin. */
class ObtainHandTest {
	private static String hand(boolean base, int stored, int bag, boolean gives, String to, boolean online, boolean seen, String stays,
			boolean afk) {
		Obtain.Hand h = Obtain.hand(base, stored, bag, gives, to, online, seen, stays, afk);
		return h.goods() + (h.kept() == null ? "" : " / " + h.kept());
	}

	@Test
	void withABaseTheGoodsGoIntoItsChestsAndAreNeverHandedOver() {
		assertEquals("chests", hand(true, 8, 0, false, "Alex", true, true, null, false));
		assertEquals("chests and bag", hand(true, 5, 3, true, "Alex", true, true, null, false));
		// the store did not run (the walk home given up, the switch off): in the bag, the receiver online and near all the same
		assertEquals("bag", hand(true, 0, 8, true, "Alex", true, true, null, false));
		assertEquals("unknown", hand(true, 0, 0, false, "Alex", true, true, null, false));
	}

	@Test
	void withoutABaseOnlyAHandoverThatCanBeginIsClaimed() {
		assertEquals("bringing", hand(false, 0, 8, true, "Alex", true, true, null, false));
		assertEquals("bag / not online", hand(false, 0, 8, true, "Alex", false, false, null, false));
		assertEquals("bag / told to stay", hand(false, 0, 8, true, "Alex", true, true, "told to stay", false));
		assertEquals("bag / keeps the base", hand(false, 0, 8, true, "Alex", true, true, "keeps the base", false));
		assertEquals("bag / afk", hand(false, 0, 8, true, "Alex", true, true, null, true));
		assertEquals("bag / far", hand(false, 0, 8, true, "Alex", true, false, null, false));
		// nobody to bring them to, or no stack of the item itself to throw
		assertEquals("bag", hand(false, 0, 8, true, null, false, false, null, false));
		assertEquals("bag", hand(false, 0, 8, false, "Alex", true, true, null, false));
		assertEquals("unknown", hand(false, 0, 0, false, "Alex", true, true, null, false));
	}

	@Test
	void theDoneWhisperSaysWhereTheGoodsAre() {
		Map<String, Object> at = Map.of("x", 120, "y", 64, "z", -30, "world", "overworld");
		assertEquals("Done: 8 oak logs are in the chests at the base.",
			ObtainAsk.doneLine("8 oak logs", 8, Map.of("goods", "chests", "stored", 8), "Steve", "Steve"));
		assertEquals("Done: a diamond pickaxe is in the chests at the base.",
			ObtainAsk.doneLine("a diamond pickaxe", 1, Map.of("goods", "chests", "stored", 1), "Steve", "Steve"));
		assertEquals("Done: 8 oak logs. 5 are in the chests at the base, the rest in my bag at 120 64 -30.",
			ObtainAsk.doneLine("8 oak logs", 8, with(at, "goods", "chests and bag", "stored", 5), "Steve", "Steve"));
		assertEquals("Done: 8 oak logs. Bringing them to you now.",
			ObtainAsk.doneLine("8 oak logs", 8, Map.of("goods", "bringing"), "Steve", "Steve"));
		assertEquals("Done: 8 oak logs. Bringing them to Alex now.",
			ObtainAsk.doneLine("8 oak logs", 8, Map.of("goods", "bringing"), "Alex", "Steve"));
		assertEquals("Done: 8 oak logs are in my bag at 120 64 -30.",
			ObtainAsk.doneLine("8 oak logs", 8, with(at, "goods", "bag"), "Steve", "Steve"));
		assertEquals("Done: 8 oak logs. Alex isn't online, so they're in my bag at 120 64 -30.",
			ObtainAsk.doneLine("8 oak logs", 8, with(at, "goods", "bag", "kept", "not online"), "Alex", "Steve"));
		assertEquals("Done: 8 oak logs. I was told to stay, so they're in my bag at 120 64 -30.",
			ObtainAsk.doneLine("8 oak logs", 8, with(at, "goods", "bag", "kept", "told to stay"), "Steve", "Steve"));
		assertEquals("Done: a saddle. You're too far away, so it's in my bag at 120 64 -30.",
			ObtainAsk.doneLine("a saddle", 1, with(at, "goods", "bag", "kept", "far"), "Steve", "Steve"));
		assertEquals("Done: 8 oak logs. AFK mode is back on, so they're in my bag at 8 70 3 in the nether.",
			ObtainAsk.doneLine("8 oak logs", 8, Map.of("goods", "bag", "kept", "afk", "x", 8, "y", 70, "z", 3, "world", "the_nether"),
				"Steve", "Steve"));
		assertEquals("Done: 32 cobblestone.", ObtainAsk.doneLine("32 cobblestone", 32, Map.of("goods", "unknown"), "Steve", "Steve"));
	}

	private static Map<String, Object> with(Map<String, Object> base, Object... kv) {
		Map<String, Object> m = new java.util.HashMap<>(base);
		for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
		return m;
	}
}
