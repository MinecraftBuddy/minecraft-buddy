package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

/**
 * An order in a player's words (ObtainWords): the count first or last, the name in words with its plural tried, who gets
 * it with the name's capitals kept, and the answers yes, no, stop and nothing.
 */
class ObtainWordsTest {
	private static final Predicate<String> KNOWN = Set.of("diamond_block", "iron_block", "diamond_pickaxe", "torch", "bone",
		"glass_pane", "sweet_berries", "cobblestone", "blaze_rod", "potato", "diamond", "log", "iron_ingot", "bed")::contains;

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
		assertEquals(new ObtainWords.Verb("get", "4 diamond blocks", true), ObtainWords.verb("get 4 diamond blocks"));
		assertEquals(new ObtainWords.Verb("obtain", "4 diamond blocks", true), ObtainWords.verb("Obtain 4 diamond blocks"));
		assertEquals(new ObtainWords.Verb("fetch", "", true), ObtainWords.verb("fetch"));
		assertEquals(new ObtainWords.Verb("get", "4 diamond blocks", false), ObtainWords.verb("can you get 4 diamond blocks"));
		assertNull(ObtainWords.verb("getting there"));
		assertNull(ObtainWords.verb("!obtain 4 diamond blocks"));
		assertNull(ObtainWords.verb("don't obtain 4 diamond blocks"));
		assertNull(ObtainWords.verb("please do not get me anything"));
		assertNull(ObtainWords.verb("you never get it right"));
		// a negation in the part of the sentence before does not count
		assertEquals(new ObtainWords.Verb("get", "4 diamonds", false), ObtainWords.verb("never mind, get 4 diamonds"));
	}

	private static ObtainWords.Said heard(String text) {
		ObtainWords.Heard h = ObtainWords.heard(text, "Steve", KNOWN);
		return h == null ? null : h.said();
	}

	private static void heardOrder(String text, String item, int count, String to) {
		ObtainWords.Heard h = ObtainWords.heard(text, "Steve", KNOWN);
		assertNotNull(h, text);
		assertFalse(h.bare(), text);
		assertEquals(ObtainWords.Kind.ORDER, h.said().kind(), text);
		assertEquals(item, h.said().item(), text);
		assertEquals(count, h.said().count(), text);
		assertEquals(to, h.said().to(), text);
	}

	@Test
	void anOrderInsideASentence() {
		heardOrder("can you help me obtain 4 diamond blocks please?", "diamond_block", 4, "Steve");
		heardOrder("could you fetch me a stack of iron ingots?", "iron_ingot", 64, "Steve");
		heardOrder("please get 2 beds for Alex", "bed", 2, "Alex");
		heardOrder("get us 4 diamond blocks, thank you!", "diamond_block", 4, "Steve");
		heardOrder("obtain 4 diamond blocks", "diamond_block", 4, "Steve");
		assertNull(heard("did you get home?"));
		assertNull(heard("don't obtain 4 diamond blocks"));
		assertNull(heard("I will obtain it myself"));
		assertNull(heard("thanks"));
		// obtain or fetch first is this grammar's whatever follows; get first only with an item
		assertEquals(ObtainWords.Kind.UNKNOWN, heard("obtain 4 diamnd blocks").kind());
		assertEquals(ObtainWords.Kind.STATUS, heard("obtain please").kind());
		assertEquals(ObtainWords.Kind.YES, heard("obtain yes").kind());
		assertEquals(ObtainWords.Kind.EXCLUDE, heard("obtain exclude elytra").kind());
		assertEquals(ObtainWords.Kind.COUNT, heard("get 5000 diamond blocks").kind());
		for (String talk : new String[]{"get home", "get off", "get lost", "get", "get going please", "get 0 problems", "get yes"})
			assertNull(heard(talk), talk);
	}

	@Test
	void aBareAnswerStartsWithItsWord() {
		for (String y : new String[]{"yes please", "yeah go ahead", "ok do it", "sure", "Yes!"}) {
			ObtainWords.Heard h = ObtainWords.heard(y, "Steve", KNOWN);
			assertEquals(ObtainWords.Kind.YES, h.said().kind(), y);
			assertTrue(h.bare(), y);
		}
		for (String n : new String[]{"no thanks", "nope", "never mind", "cancel that"})
			assertEquals(ObtainWords.Kind.NO, heard(n).kind(), n);
		assertEquals(ObtainWords.Kind.STOP, heard("stop").kind());
		assertNull(ObtainWords.answer("I am not sure"));
		// in Telegram the same after !obtain
		assertEquals(ObtainWords.Kind.YES, p("yes please").kind());
		assertEquals(ObtainWords.Kind.NO, p("no thanks").kind());
	}

	@Test
	void fillersAtTheEndAreDropped() {
		assertEquals("4 diamond blocks", ObtainWords.trim("4 diamond blocks, please!"));
		assertEquals("4 diamond blocks for Alex", ObtainWords.trim("4 diamond blocks for Alex pls thanks"));
		assertEquals("", ObtainWords.trim("thank you."));
		order("4 diamond blocks please", "diamond_block", 4, null);
		order("4 diamond blocks for me please", "diamond_block", 4, "Steve");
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

	// the plural on real item ids: stuff (a mass noun) and names plural already stay as they are, one of them is "1 ..."
	@Test
	void stuffHasNoPlural() {
		String[][] cases = {
			{"raw_iron", "8 raw iron"}, {"raw_gold", "8 raw gold"}, {"raw_copper", "8 raw copper"}, {"iron_ingot", "8 iron ingots"},
			{"gold_nugget", "8 gold nuggets"}, {"netherite_scrap", "8 netherite scrap"}, {"dirt", "8 dirt"}, {"coarse_dirt", "8 coarse dirt"},
			{"sand", "8 sand"}, {"red_sand", "8 red sand"}, {"gravel", "8 gravel"}, {"white_wool", "8 white wool"},
			{"white_carpet", "8 white carpets"}, {"glass", "8 glass"}, {"glass_pane", "8 glass panes"}, {"leather", "8 leather"},
			{"string", "8 string"}, {"gunpowder", "8 gunpowder"}, {"wheat", "8 wheat"}, {"wheat_seeds", "8 wheat seeds"},
			{"bread", "8 bread"}, {"oak_log", "8 oak logs"}, {"oak_planks", "8 oak planks"}, {"oak_wood", "8 oak wood"},
			{"sandstone", "8 sandstone"}, {"white_concrete_powder", "8 white concrete powder"}, {"terracotta", "8 terracotta"},
			{"bone_meal", "8 bone meal"}, {"blaze_powder", "8 blaze powder"}, {"glowstone_dust", "8 glowstone dust"},
			{"rotten_flesh", "8 rotten flesh"}, {"magma_cream", "8 magma cream"}, {"paper", "8 paper"}, {"tnt", "8 tnt"},
			{"tropical_fish", "8 tropical fish"}, {"cooked_beef", "8 cooked beef"}, {"baked_potato", "8 baked potatoes"},
			{"potato", "8 potatoes"}, {"bookshelf", "8 bookshelves"}, {"rabbit_foot", "8 rabbit feet"},
			{"heart_of_the_sea", "8 hearts of the sea"}, {"lily_of_the_valley", "8 lilies of the valley"},
			{"carrot_on_a_stick", "8 carrots on a stick"}, {"flint_and_steel", "8 flint and steel"}, {"snow_block", "8 snow blocks"},
			{"slime_ball", "8 slime balls"}, {"ender_pearl", "8 ender pearls"}, {"ancient_debris", "8 ancient debris"},
			{"lapis_lazuli", "8 lapis lazuli"}, {"sugar_cane", "8 sugar cane"}, {"redstone_torch", "8 redstone torches"},
			{"emerald", "8 emeralds"}, {"chorus_fruit", "8 chorus fruit"}, {"amethyst_shard", "8 amethyst shards"},
		};
		for (String[] c : cases) assertEquals(c[1], ObtainWords.said(c[0], 8), c[0]);
		assertEquals("1 bread", ObtainWords.said("bread", 1));
		assertEquals("1 raw iron", ObtainWords.said("raw_iron", 1));
		assertEquals("1 oak planks", ObtainWords.said("oak_planks", 1));
		assertEquals("a heart of the sea", ObtainWords.said("heart_of_the_sea", 1));
		assertEquals("an emerald", ObtainWords.said("emerald", 1));
		// and back from a player's words
		assertTrue(ObtainWords.singulars("hearts of the sea").contains("heart of the sea"));
		assertTrue(ObtainWords.singulars("rabbit feet").contains("rabbit foot"));
		assertTrue(ObtainWords.singulars("bookshelves").contains("bookshelf"));
		assertTrue(ObtainWords.singulars("potatoes").contains("potato"));
	}
}
