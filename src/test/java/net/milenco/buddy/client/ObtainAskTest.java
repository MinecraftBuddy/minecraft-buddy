package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;

/**
 * An order asked first (ObtainAsk), the parts that need no game: which commands are its, how long an order waits, whose
 * base comes with it, the base's note, and the whisper's line.
 */
class ObtainAskTest {
	private static boolean takes(String json) { return ObtainAsk.takes(JsonParser.parseString(json).getAsJsonObject()); }

	@Test
	void aCommandWithoutTheNewFieldsIsNotAsked() {
		// the practice rig's orders: started at once, as before
		assertFalse(takes("{\"cmd\":\"obtain\",\"item\":\"blaze_rod\",\"count\":9,\"base\":[0,64,0]}"));
		assertFalse(takes("{\"cmd\":\"obtain\",\"item\":\"blaze_rod\",\"count\":9,\"base\":[0,64,0],\"place\":[100,200]}"));
		assertFalse(takes("{\"cmd\":\"obtain\",\"stop\":true}"));
		assertFalse(takes("{\"cmd\":\"obtain\"}"));
		assertFalse(takes("{\"cmd\":\"obtain\",\"item\":\"bone\",\"ask\":false}"));
		assertFalse(takes("{\"cmd\":\"obtain\",\"item\":\"bone\",\"from\":\"Steve\"}"));
		assertTrue(takes("{\"cmd\":\"obtain\",\"item\":\"bone\",\"ask\":true}"));
		assertTrue(takes("{\"cmd\":\"obtain\",\"confirm\":true}"));
		assertTrue(takes("{\"cmd\":\"obtain\",\"confirm\":false}"));
		assertTrue(takes("{\"cmd\":\"obtain\",\"say\":\"4 bones\"}"));
	}

	@Test
	void anOrderWaitsFiveMinutes() {
		long at = 1_000_000L;
		assertFalse(ObtainAsk.lapsed(at, at));
		assertFalse(ObtainAsk.lapsed(at, at + 299_999));
		assertTrue(ObtainAsk.lapsed(at, at + 300_000));
	}

	@Test
	void theBaseIsTheAskersThenTheReceiversThenTheKeepers() {
		Map<String, String> bases = Map.of("alex", "Alex's bed", "steve", "Steve's bed");
		java.util.function.Function<String, String> look = n -> bases.get(n.toLowerCase());
		assertEquals("Steve's bed", ObtainAsk.firstBase(List.of("Steve", "Alex", "Alex"), look));
		assertEquals("Alex's bed", ObtainAsk.firstBase(Arrays.asList("Notch", "Alex", null), look));
		assertEquals("Alex's bed", ObtainAsk.firstBase(Arrays.asList(null, "", "Alex"), look));
		assertNull(ObtainAsk.firstBase(Arrays.asList(null, "Notch", null), look));
	}

	@Test
	void theBasesNoteSaysWhatHappensAndWhatItMeans() {
		assertEquals("No base is set: nothing comes from chests, only what is in the bag now is used. The estimate counts on a stocked "
			+ "base, so expect less. A base is set by tapping a bed with an empty hand close by.", ObtainAsk.baseNote(false, true, -1, -1, 0, true));
		assertEquals("No base is set: nothing comes from chests, only what is in the bag now is used. A base is set by tapping a bed "
			+ "with an empty hand close by.", ObtainAsk.baseNote(false, true, -1, -1, 0, false));
		// by the bed: as on the rig, nothing to say
		assertNull(ObtainAsk.baseNote(true, true, 10, 10, 0, true));
		assertNull(ObtainAsk.baseNote(true, true, 12, 11.6, -3, true));
		// in the base's cellar by the chests, or on its roof: the order begins there, nothing to say
		assertNull(ObtainAsk.baseNote(true, true, 7, 5, -5, true));
		assertNull(ObtainAsk.baseNote(true, true, 7, 5, 5, true));
		// close by but far under the base (or above it): home first, and said
		assertEquals("First goes home to the base, 14 blocks up, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, 15, 5.4, -14, true));
		assertEquals("First goes home to the base, 10 blocks down, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, 11, 4.6, 10, true));
		assertEquals("First goes home to the base, 1200 blocks away, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, 1200.4, 1200.4, 0, true));
		// far and mostly under it: the height first, not the slant (a base 57 up and 56 along the ground, 80 in a line)
		assertEquals("First goes home to the base, 57 blocks up and 56 away, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, 80, 56.3, -57, true));
		assertEquals("First goes home to the base, 63 blocks up, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, 63.2, 5, -63, true));
		assertEquals("First goes home to the base, 30 blocks down and 100 away, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, 104.4, 100, 30, true));
		// a climb that is little of a long way: the distance
		assertEquals("First goes home to the base, 1200 blocks away, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, 1200.2, 1200, -20, true));
		// the note and home first's give-up say the base's place alike
		for (double[] c : new double[][]{{80, 56.3, -57}, {63.2, 5, -63}, {104.4, 100, 30}, {1200.2, 1200, -20}, {86.2, 86, 0}}) {
			String note = ObtainAsk.baseNote(true, true, c[0], c[1], (int) c[2], true);
			String why = Obtain.noWayHome(c[0], c[1], -(int) c[2]);
			String where = why.substring(why.indexOf(", ") + 2);
			assertEquals("First goes home to the base, " + where + ", to take armour, tools and food from its chests.", note);
		}
		assertEquals("First goes home to the base in the overworld, to take armour, tools and food from its chests.",
			ObtainAsk.baseNote(true, true, -1, -1, 0, true));
		assertEquals("An order for this item does not use the base yet: nothing comes from its chests, only what is in the bag now "
			+ "is used. Expect less than the estimate.", ObtainAsk.baseNote(true, false, 1200, 1200, 0, true));
		assertEquals("A yes stops the order under way (4 diamond blocks) and starts this one.", ObtainAsk.replaceNote("4 diamond blocks"));
		// what the base's chests already hold, as last seen: said, and nothing else changes
		assertEquals("The base's chests already hold 64 cobblestone.", ObtainAsk.heldNote("cobblestone", 64));
		assertEquals("The base's chests already hold a diamond pickaxe.", ObtainAsk.heldNote("diamond_pickaxe", 1));
		assertNull(ObtainAsk.heldNote("cobblestone", 0));
	}

	@Test
	void theWhisperedQuestionIsOneLineWhenTheNotesFit() {
		assertEquals(List.of("4 diamond blocks: about 9 in 10 such orders come home. Shall I go? Say yes or no."),
			ObtainAsk.askLines("4 diamond blocks", "about 9 in 10 such orders come home", List.of()));
		assertEquals(List.of("A diamond pickaxe. First goes home to the base, 300 blocks away, to take armour, tools and food from its chests. "
				+ "Shall I go? Say yes or no."),
			ObtainAsk.askLines("a diamond pickaxe", null, List.of("First goes home to the base, 300 blocks away, to take armour, tools and food from its chests.")));
	}

	@Test
	void notesThatDoNotFitComeFirstInLinesOfTheirOwn() {
		String a = "First goes home to the base, 1200 blocks away, to take armour, tools and food from its chests.";
		String b = "The elytra is switched off: walks to the jungle instead of flying, which takes longer and comes home less often.";
		String guess = "about 7 in 10 such orders come home (a guess: this item was not practised enough)";
		List<String> lines = ObtainAsk.askLines("64 jungle logs", guess, List.of(a, b));
		assertEquals(List.of(a, b, "64 jungle logs: " + guess + ". Shall I go? Say yes or no."), lines);
		for (String l : lines) assertTrue(l.length() <= ObtainAsk.LINE, l);
		// short notes share a line; every note arrives whole and in order, however many lines it takes
		List<String> many = ObtainAsk.askLines("a bed", null, List.of("x".repeat(150) + ".", "Short note.", "y".repeat(150) + ".", "z".repeat(150) + "."));
		assertEquals(List.of("x".repeat(150) + ". Short note.", "y".repeat(150) + ".", "z".repeat(150) + ".", "A bed. Shall I go? Say yes or no."), many);
	}

	/** The longest notes an asked order can have together, as the mod words them. */
	private static List<String> longestNotes() {
		List<String> n = new java.util.ArrayList<>();
		n.add(ObtainAsk.baseNote(true, true, 1234, 1234, 0, true));
		n.add(ObtainAsk.heldNote("cobblestone", 1066));
		n.add("Heads straight for a known dark forest, 180 blocks from the base.");
		n.addAll(ObtainCostly.notes(java.util.EnumSet.allOf(ObtainCostly.Thing.class),
			List.of("the diamond chestplate", "the elytra", "64 firework rockets", "2 totems of undying"), true, true, "dark forest", true, true, false));
		n.add(ObtainAsk.AFK_NOTE);
		n.add(ObtainAsk.replaceNote("8 raw iron"));
		n.add("Knows a nether fortress 350 blocks from the portal.");
		return n;
	}

	@Test
	void everyNoteOfTheLongestAskArrivesWithinTheChatLimitTheQuestionLast() {
		List<String> notes = longestNotes();
		String chance = ObtainAsk.chanceWords(new ObtainChance.Est(72, 7, 70, 80, 325, 17, "all", "elytra"));
		// the game's own /msg to a name of sixteen characters: the whole command within the chat's 256
		String name = "Abcdefghijklmnop";
		int room = ObtainAsk.roomBy("/msg " + name + " x", "/msg " + name + " xy");
		assertEquals(256 - "/msg Abcdefghijklmnop ".length(), room);
		List<String> lines = ObtainAsk.askLines("64 dark oak logs", chance, notes, room);
		assertTrue(lines.size() >= 4, lines.toString());
		for (String l : lines) {
			assertTrue(("/msg " + name + " " + l).length() <= ChatText.MAX, l);
			assertFalse(l.endsWith("..."), l);
		}
		// nothing left out, nothing added, in order, the question last
		assertEquals(String.join(" ", notes) + " 64 dark oak logs: " + chance + "." + ObtainAsk.QUESTION, String.join(" ", lines));
		assertEquals("64 dark oak logs: " + chance + "." + ObtainAsk.QUESTION, lines.get(lines.size() - 1));
		// each line but the last that ends a sentence ends at a sentence end: no note is split while it fits a line
		for (String l : lines) assertTrue(l.endsWith(".") || l.endsWith("?"), l);
	}

	@Test
	void aSentenceLongerThanALineIsSplitAtAWord() {
		String s = "word ".repeat(30).trim() + ".";
		List<String> lines = ObtainAsk.fit("Short one. " + s + " After it.", 60);
		assertEquals("Short one.", lines.get(0));
		for (String l : lines) assertTrue(l.length() <= 60, l);
		assertEquals("Short one. " + s + " After it.", String.join(" ", lines));
		// a word longer than a line is split where the line ends
		assertEquals(List.of("a".repeat(10), "a".repeat(5)), ObtainAsk.fit("a".repeat(15), 10));
		assertEquals(List.of(), ObtainAsk.fit("  ", 10));
	}

	@Test
	void noWayHomeFirstIsSaidInAPlayersTerms() {
		String why = ObtainAsk.gaveUpWhy(Obtain.noWayHome(66, 7, 65), "them");
		assertEquals("the buddy can't find a way up to the base, 65 blocks up", why);
		java.util.Map<String, Object> f = ObtainAsk.endSaid(Obtain.noWayHome(66, 7, 65), true, 4);
		assertEquals("gave up", f.get("end"));
		assertEquals("I can't find a way up to the base, 65 blocks up, so I'm not fetching 4 oak buttons.",
			ObtainAsk.stopLine("4 oak buttons", 4, f));
		// the other give-ups as before
		assertEquals("the buddy found no way to get them", ObtainAsk.gaveUpWhy("no way to it", "them"));
	}

	@Test
	void aWhisperWaitsWhileTheBuddyIsDeadAndGoesAfterTheRespawn() {
		// the death's whisper is made at the death: held, never sent to a server that drops it
		assertEquals(ObtainAsk.Pump.HOLD, ObtainAsk.pumpStep(true, true, -1, true));
		assertEquals(ObtainAsk.Pump.HOLD, ObtainAsk.pumpStep(true, true, 7_000, true));
		// out of the world (the death screen of a reconnect, a kick) the same
		assertEquals(ObtainAsk.Pump.HOLD, ObtainAsk.pumpStep(false, false, 7_000, false));
		// alive again: a moment as a player takes, then sent; to a player who left meanwhile, not
		assertEquals(ObtainAsk.Pump.AFTER_RESPAWN, ObtainAsk.pumpStep(true, false, 7_000, true));
		assertEquals(ObtainAsk.Pump.SEND, ObtainAsk.pumpStep(true, false, -1, true));
		assertEquals(ObtainAsk.Pump.NOT_ONLINE, ObtainAsk.pumpStep(true, false, -1, false));
		// dead for longer than any respawn: given up, not sent much later
		assertEquals(ObtainAsk.Pump.GIVE_UP, ObtainAsk.pumpStep(true, true, ObtainAsk.HOLD_MS, true));
	}

	@Test
	void theRoomOfAWhisperIsTheChatLimitLessTheCommand() {
		assertEquals(256 - "/msg Steve ".length(), ObtainAsk.roomBy("/msg Steve x", "/msg Steve xy"));
		assertEquals(256 - "/tell Alex ".length(), ObtainAsk.roomBy("/tell Alex x", "/tell Alex xy"));
		// no msg command, or one without the text: the default line
		assertEquals(ObtainAsk.LINE, ObtainAsk.roomBy(null, null));
		assertEquals(ObtainAsk.LINE, ObtainAsk.roomBy("/r Alex", "/r Alex"));
	}

	@Test
	void theWhisperLinesKeepTheirOrderWhileAJobTypes() {
		for (int i = 0; i < 20; i++) {
			double g = ObtainAsk.gap(200, false);
			assertTrue(g >= 3 && g < 4.5, "gap " + g);
			// typing 200 characters takes up to 28.3 s: the next line waits for it
			assertTrue(ObtainAsk.gap(200, true) > 28.3);
		}
	}

	@Test
	void theEstimateInWords() {
		assertEquals("about 9 in 10 such orders come home; 1 in 18 ended in a death",
			ObtainAsk.chanceWords(new ObtainChance.Est(88, 9, 80, 90, 292, 16, "order", "elytra")));
		// a guess says what it is: the item has too few practice runs for a figure of its own
		assertEquals("about 8 in 10 such orders come home (a guess: this item was not practised enough)",
			ObtainAsk.chanceWords(new ObtainChance.Est(83, 8, 80, 90, 146, 6, "group:mobs", "elytra")));
		assertEquals("about 7 in 10 such orders come home (a guess: this item was not practised enough); 1 in 19 ended in a death",
			ObtainAsk.chanceWords(new ObtainChance.Est(72, 7, 70, 80, 325, 17, "all", "elytra")));
		assertNull(ObtainAsk.chanceWords(null));
	}

	@Test
	void theAskerHearsWhyAnOrderThatWaitedIsOff() {
		assertEquals("No answer in 5 minutes, so I'm not fetching 4 diamond blocks. Ask again if you still want it.",
			ObtainAsk.droppedLine("4 diamond blocks", "no answer in 5 minutes"));
		assertEquals("Another order came in, so I'm not fetching a bed. Ask again if you still want it.",
			ObtainAsk.droppedLine("a bed", "another order asked"));
		assertEquals("Your order for 4 diamond blocks was called off, so I'm not going.", ObtainAsk.droppedLine("4 diamond blocks", "cancelled"));
	}

	@Test
	void anOrdersEndInThePlayersTermsNeverTheInternals() {
		// the stop's reason as the mod gives it, and whether the buddy gave the order up itself
		assertEquals(Map.of("end", "stopped"), ObtainAsk.endSaid("stopped", false, 4));
		assertEquals(Map.of("end", "replaced"), ObtainAsk.endSaid("a new order", false, 4));
		assertEquals(Map.of("end", "died"), ObtainAsk.endSaid("died: an order from a base ends at a death (no second go)", false, 4));
		assertEquals(Map.of("end", "gave up", "why_said", "every way to them was too risky"),
			ObtainAsk.endSaid("no safe way: the kit for the nether lacks SHIELD", true, 9));
		assertEquals(Map.of("end", "gave up", "why_said", "the buddy didn't find where it is"),
			ObtainAsk.endSaid("the line: no jungle seen", true, 1));
		assertEquals(Map.of("end", "gave up", "why_said", "the buddy didn't find where they are"),
			ObtainAsk.endSaid("the line: no jungle seen; no second line: no rockets", true, 4));
		assertEquals(Map.of("end", "gave up", "why_said", "the buddy found no slimes"), ObtainAsk.endSaid("the slime hunt: 20 minutes", true, 8));
		assertEquals(Map.of("end", "gave up", "why_said", "the buddy had no gold to wear against the piglins"),
			ObtainAsk.endSaid("nothing golden worn after 2 turns home for gold", true, 9));
		assertEquals(Map.of("end", "gave up", "why_said", "the buddy found no way to get them"), ObtainAsk.endSaid("no way: obsidian", true, 2));
		// a reason that is only the buddy's internals is not said
		assertEquals(Map.of("end", "gave up"), ObtainAsk.endSaid("Soprano did not get blaze_rod: x", true, 9));
		// another job switched on, the mod switched off, an emergency
		assertEquals(Map.of("end", "interrupted"), ObtainAsk.endSaid("build on", false, 9));
		assertEquals(Map.of("end", "interrupted"), ObtainAsk.endSaid("mod off", false, 9));
	}

	@Test
	void aDeathEndsAnAskedOrderAsADeathInThePanelToo() {
		// state.json's last order says the end its stop event says
		assertEquals(ObtainAsk.endSaid(Obtain.DIED_WHY, false, 4).get("end"), Obtain.diedEnd(true));
		assertEquals("died", Obtain.diedEnd(true));
		// a plain command's, the practice rig's: as it always was
		assertEquals("gave up", Obtain.diedEnd(false));
	}

	@Test
	void theWhisperAtTheEndSaysTheSameInTheFirstPerson() {
		assertEquals("Stopped: 4 diamond blocks.", ObtainAsk.stopLine("4 diamond blocks", 4, ObtainAsk.endSaid("stopped", false, 4)));
		assertEquals("Another order came first, so I stopped fetching 4 diamond blocks.",
			ObtainAsk.stopLine("4 diamond blocks", 4, ObtainAsk.endSaid("a new order", false, 4)));
		assertEquals("I gave up on 9 blaze rods: every way to them was too risky, so they aren't coming.",
			ObtainAsk.stopLine("9 blaze rods", 9, ObtainAsk.endSaid("no safe way: the kit for the nether lacks SHIELD", true, 9)));
		assertEquals("I gave up on a jungle log: I didn't find where it is, so it isn't coming.",
			ObtainAsk.stopLine("a jungle log", 1, ObtainAsk.endSaid("the line: no jungle seen", true, 1)));
		assertEquals("I gave up on 8 slime balls: I found no slimes, so they aren't coming.",
			ObtainAsk.stopLine("8 slime balls", 8, ObtainAsk.endSaid("the slime hunt: 20 minutes", true, 8)));
		assertEquals("I gave up on 9 blaze rods, so they aren't coming.",
			ObtainAsk.stopLine("9 blaze rods", 9, ObtainAsk.endSaid("Soprano did not get blaze_rod: x", true, 9)));
		assertEquals("I stopped fetching 9 blaze rods: something else came first.",
			ObtainAsk.stopLine("9 blaze rods", 9, ObtainAsk.endSaid("build on", false, 9)));
		// every reason that names the buddy starts with it, so that a whisper says I
		for (String why : List.of("no way: x", "the line: x", "the slime hunt: x", "the wheat field: x", "nothing golden worn"))
			assertTrue(ObtainAsk.firstPerson(ObtainAsk.gaveUpWhy(why, "them")).startsWith("I "), why);
	}

	@Test
	void aPlainOrdersStopHasNoNewFields() {
		// the practice rig's orders are never asked: their stop event keeps its fields as they were
		assertNull(ObtainAsk.ended("blaze_rod", "no safe way: x", true));
		assertNull(ObtainAsk.ended(null, "stopped", false));
	}

	@Test
	void whatCouldNotBeLeftAtTheBaseIsSaid() {
		assertEquals("The base's chests are full, so the elytra comes along: a death on the way would lose it.",
			ObtainAsk.alongLine(Map.of("elytra", 1), "no room for 1 more in the base's 3 chests", null));
		assertEquals("I'm not at the base, so 2 totems of undying come along: a death on the way would lose them.",
			ObtainAsk.alongLine(Map.of("totem_of_undying", 2), null, "the order began away from the base"));
	}

	@Test
	void theNoteOnBuildsSaysWhatIsTakenAndWhatIsLeftWhole() {
		assertTrue(ObtainAsk.BUILDS_NOTE.contains("out of a build") && ObtainAsk.BUILDS_NOTE.contains("16 blocks round the base's bed"));
		assertTrue(ObtainAsk.BUILDS_NOTE_NO_BASE.contains("out of a build"));
		// one whisper line each, with the command and a name in front
		assertTrue(ObtainAsk.BUILDS_NOTE.length() <= 200 && ObtainAsk.BUILDS_NOTE_NO_BASE.length() <= 200);
	}
}
