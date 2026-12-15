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
	void theBasesNote() {
		assertEquals("No base set: the order starts here, with what is in the bag. The figure is for orders from a stocked base.",
			ObtainAsk.baseNote(false, true, -1, true));
		assertEquals("No base set: the order starts here, with what is in the bag.", ObtainAsk.baseNote(false, true, -1, false));
		// by the bed: as on the rig, nothing to say
		assertNull(ObtainAsk.baseNote(true, true, 10, true));
		assertEquals("First home to the base, 1200 blocks away, then the kit from its chests.", ObtainAsk.baseNote(true, true, 1200.4, true));
		assertEquals("First home to the base in the overworld, then the kit from its chests.", ObtainAsk.baseNote(true, true, -1, true));
		assertEquals("The order starts here, with what is in the bag.", ObtainAsk.baseNote(true, false, 1200, true));
	}

	@Test
	void theWhisperedQuestionIsOneLine() {
		assertEquals("4 diamond blocks: about 9 in 10 such orders come home. Shall I go? Say yes or no.",
			ObtainAsk.askLine("4 diamond blocks", "about 9 in 10 such orders come home", List.of()));
		assertEquals("A diamond pickaxe. First home to the base, 300 blocks away, then the kit from its chests. Shall I go? Say yes or no.",
			ObtainAsk.askLine("a diamond pickaxe", null, List.of("First home to the base, 300 blocks away, then the kit from its chests.")));
		// a note that does not fit is left out, the question stays
		String line = ObtainAsk.askLine("4 diamond blocks", "about 9 in 10 such orders come home", List.of("x".repeat(150), "Short note."));
		assertEquals("4 diamond blocks: about 9 in 10 such orders come home. Short note. Shall I go? Say yes or no.", line);
		assertTrue(line.length() <= ObtainAsk.LINE);
	}

	@Test
	void theEstimateInWords() {
		assertEquals("about 9 in 10 such orders come home; 1 in 18 ended in a death",
			ObtainAsk.chanceWords(new ObtainChance.Est(88, 9, 80, 90, 292, 16, "order", "elytra")));
		assertEquals("about 8 in 10 such orders come home (a guess)",
			ObtainAsk.chanceWords(new ObtainChance.Est(83, 8, 80, 90, 146, 6, "group:mobs", "elytra")));
		assertNull(ObtainAsk.chanceWords(null));
	}
}
