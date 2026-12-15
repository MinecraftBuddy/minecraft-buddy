package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

/**
 * An order in a player's words (ObtainWords): the count first or last, the name in words with its plural tried, who gets
 * it with the name's capitals kept, and the answers yes, no, stop and nothing.
 */
class ObtainWordsTest {
	private static final Predicate<String> KNOWN = Set.of("diamond_block", "iron_block", "diamond_pickaxe", "torch", "bone",
		"glass_pane", "sweet_berries", "cobblestone", "blaze_rod", "potato", "diamond", "log")::contains;

	private static ObtainWords.Said p(String text) { return ObtainWords.parse(text, "Steve", KNOWN); }

	private static void order(String text, String item, int count, String to) {
		ObtainWords.Said s = p(text);
		assertEquals(ObtainWords.Kind.ORDER, s.kind(), text);
		assertEquals(item, s.item(), text);
		assertEquals(count, s.count(), text);
		assertEquals(to, s.to(), text);
	}

	@Test
	void theCountComesFirstOrLast() {
		order("4 diamond_block", "diamond_block", 4, null);
		order("diamond_block 4", "diamond_block", 4, null);
		order("iron block 9", "iron_block", 9, null);
		order("diamond_block", "diamond_block", 1, null);
		order("minecraft:diamond_block 2", "diamond_block", 2, null);
		order("4x diamond block", "diamond_block", 4, null);
		order("diamond block x4", "diamond_block", 4, null);
	}

	@Test
	void aCountInWords() {
		order("a diamond pickaxe", "diamond_pickaxe", 1, null);
		order("four diamond blocks", "diamond_block", 4, null);
		order("sixty-four cobblestone", "cobblestone", 64, null);
		order("a stack of cobblestone", "cobblestone", 64, null);
		order("two stacks of cobblestone", "cobblestone", 128, null);
		order("9 of the blaze rods", "blaze_rod", 9, null);
	}

	@Test
	void aPluralIsTriedWithoutItsEnding() {
		order("4 diamond blocks", "diamond_block", 4, null);
		order("16 torches", "torch", 16, null);
		order("bones 12", "bone", 12, null);
		order("8 glass panes", "glass_pane", 8, null);
		order("3 potatoes", "potato", 3, null);
		order("5 diamonds", "diamond", 5, null);
		order("10 logs", "log", 10, null);
		// a name that is plural in the game is taken as it is
		order("32 sweet berries", "sweet_berries", 32, null);
	}

	@Test
	void whoGetsItKeepsTheCapitals() {
		order("4 diamond blocks for Alex", "diamond_block", 4, "Alex");
		order("diamond_block 4 to Alex", "diamond_block", 4, "Alex");
		order("iron block 9 voor Alex", "iron_block", 9, "Alex");
		order("me a diamond pickaxe", "diamond_pickaxe", 1, "Steve");
		order("4 diamond blocks for me", "diamond_block", 4, "Steve");
	}

	@Test
	void answersAndTheQuestion() {
		for (String y : new String[]{"yes", "Y", "ok", "go", "Yes!"}) assertEquals(ObtainWords.Kind.YES, p(y).kind(), y);
		for (String n : new String[]{"no", "cancel", "nope"}) assertEquals(ObtainWords.Kind.NO, p(n).kind(), n);
		assertEquals(ObtainWords.Kind.STOP, p("stop").kind());
		assertEquals(ObtainWords.Kind.STATUS, p("").kind());
		assertEquals(ObtainWords.Kind.STATUS, p("  ").kind());
	}

	@Test
	void whatIsNoItemIsUnknownWithTheNameTried() {
		ObtainWords.Said s = p("4 diamnd blocks");
		assertEquals(ObtainWords.Kind.UNKNOWN, s.kind());
		assertEquals("diamnd_blocks", s.rest());
		assertEquals(ObtainWords.Kind.UNKNOWN, p("4").kind());
		assertEquals(ObtainWords.Kind.UNKNOWN, p("me home").kind());
		assertEquals(ObtainWords.Kind.COUNT, p("0 diamond blocks").kind());
		assertEquals(ObtainWords.Kind.COUNT, p("5000 cobblestone").kind());
	}

	@Test
	void theVerbOfAWhisper() {
		assertEquals("4 diamond blocks", ObtainWords.afterVerb("get 4 diamond blocks"));
		assertEquals("4 diamond blocks", ObtainWords.afterVerb("Obtain 4 diamond blocks"));
		assertEquals("", ObtainWords.afterVerb("fetch"));
		assertNull(ObtainWords.afterVerb("getting there"));
		assertNull(ObtainWords.afterVerb("!obtain 4 diamond blocks"));
		assertNull(ObtainWords.afterVerb("can you get 4 diamond blocks"));
	}

	@Test
	void anItemInWords() {
		assertEquals("4 diamond blocks", ObtainWords.said("diamond_block", 4));
		assertEquals("a diamond pickaxe", ObtainWords.said("diamond_pickaxe", 1));
		assertEquals("an iron ingot", ObtainWords.said("minecraft:iron_ingot", 1));
		assertEquals("16 torches", ObtainWords.said("torch", 16));
		assertEquals("64 cobblestone", ObtainWords.said("cobblestone", 64));
		assertEquals("32 sweet berries", ObtainWords.said("sweet_berries", 32));
		assertEquals("9 blaze rods", ObtainWords.said("blaze_rod", 9));
		assertEquals("3 lily pads", ObtainWords.said("lily_pad", 3));
	}
}
