package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;

/**
 * The costly things of an order (ObtainCostly), the parts that need no game: the words that name the switches, the
 * whisper's answer, the notes of an asked order, and that every switch is on by default.
 */
class ObtainCostlyTest {
	private static Set<ObtainCostly.Thing> named(String words) { return ObtainCostly.named(words).things(); }

	@Test
	void everySwitchIsOnByDefault() {
		AfkConfig fresh = new AfkConfig();
		assertTrue(fresh.obtainUseElytra && fresh.obtainUseDiamondArmour && fresh.obtainUseNetheriteArmour && fresh.obtainUseDiamondTools
			&& fresh.obtainUseNetheriteTools && fresh.obtainUseEnchanted && fresh.obtainUseTotem && fresh.obtainUsePotions && fresh.obtainUseShulkers);
		// a settings file of before keeps them all on
		AfkConfig old = new com.google.gson.Gson().fromJson(JsonParser.parseString("{\"obtainTakeAlong\":true}"), AfkConfig.class);
		assertTrue(old.obtainUseElytra && old.obtainUseShulkers && old.obtainUsePotions);
	}

	@Test
	void aSwitchSetInTheSettingsFileIsAChange() {
		// Telegram's !set writes the file and the mod reads it again: each switch's key there is that switch, and only a
		// change of a costly switch calls for the refresh the panel's switch makes
		AfkConfig fresh = new AfkConfig();
		for (ObtainCostly.Thing t : ObtainCostly.Thing.values()) {
			AfkConfig read = new com.google.gson.Gson().fromJson(JsonParser.parseString("{\"" + t.setting + "\":false}"), AfkConfig.class);
			assertEquals(EnumSet.of(t), ObtainCostly.off(read), t.setting);
			assertTrue(ObtainCostly.differ(fresh, read), t.setting);
			assertTrue(ObtainCostly.differ(read, fresh), t.setting);
		}
		assertTrue(ObtainCostly.off(fresh).isEmpty());
		AfkConfig other = new AfkConfig();
		other.obtainTakeAlong = !other.obtainTakeAlong;
		other.afk = !other.afk;
		assertFalse(ObtainCostly.differ(fresh, other));
	}

	@Test
	void theSettingsAreTheAutopilotsKinds() {
		for (ObtainCostly.Thing t : ObtainCostly.Thing.values()) {
			assertEquals(t, ObtainCostly.Thing.of(t.setting));
			assertTrue(t.setting.startsWith("obtainUse"), t.setting);
		}
		assertEquals(9, ObtainCostly.Thing.values().length);
	}

	@Test
	void theWordsForTheSwitches() {
		assertEquals(EnumSet.of(ObtainCostly.Thing.ELYTRA), named("elytra"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.ELYTRA), named("the elytra"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.TOTEM), named("totems"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.POTIONS), named("potions"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.SHULKERS), named("shulkers"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.ENCHANTED), named("enchanted"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.ENCHANTED), named("Mending"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.ENCHANTED), named("unbreaking"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.DIAMOND_ARMOUR), named("diamond armour"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.DIAMOND_ARMOUR), named("diamond armor"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.NETHERITE_ARMOUR), named("netherite armour"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.DIAMOND_TOOLS), named("diamond tools"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.NETHERITE_TOOLS), named("netherite tools"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.DIAMOND_ARMOUR, ObtainCostly.Thing.DIAMOND_TOOLS), named("diamond"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.NETHERITE_ARMOUR, ObtainCostly.Thing.NETHERITE_TOOLS), named("netherite"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.ELYTRA, ObtainCostly.Thing.TOTEM), named("elytra and totems"));
		assertEquals(EnumSet.of(ObtainCostly.Thing.ELYTRA, ObtainCostly.Thing.TOTEM, ObtainCostly.Thing.POTIONS), named("elytra, totems & potions"));
		assertEquals(EnumSet.allOf(ObtainCostly.Thing.class), named("everything"));
		// no mace and no trident: the buddy takes neither anyway
		ObtainCostly.Named n = ObtainCostly.named("elytra and mace");
		assertEquals(EnumSet.of(ObtainCostly.Thing.ELYTRA), n.things());
		assertEquals(List.of("mace"), n.unknown());
		assertEquals(Set.of(), named(""));
	}

	@Test
	void theWordsComeThroughTheGrammar() {
		ObtainWords.Said s = ObtainWords.parse("exclude elytra please", "Steve", x -> false);
		assertEquals(ObtainWords.Kind.EXCLUDE, s.kind());
		assertEquals("elytra", s.rest());
		assertEquals(ObtainWords.Kind.INCLUDE, ObtainWords.parse("include diamond armour", "Steve", x -> false).kind());
		ObtainWords.Said list = ObtainWords.parse("exclude", "Steve", x -> false);
		assertEquals(ObtainWords.Kind.EXCLUDE, list.kind());
		assertEquals("", list.rest());
		// by whisper: "obtain exclude elytra" is this grammar's
		ObtainWords.Heard h = ObtainWords.heard("obtain exclude elytra", "Steve", x -> false);
		assertEquals(ObtainWords.Kind.EXCLUDE, h.said().kind());
		assertEquals("elytra", h.said().rest());
	}

	@Test
	void theWhisperedAnswer() {
		var elytra = List.of(ObtainCostly.Thing.ELYTRA);
		assertEquals("OK, I'll leave the elytra at the base on orders.",
			ObtainCostly.whisperLine(new ObtainCostly.Said("exclude", elytra, elytra, List.of(), null)));
		assertEquals("OK, I'll take the elytra along again.",
			ObtainCostly.whisperLine(new ObtainCostly.Said("include", elytra, List.of(), List.of(), null)));
		assertEquals("OK, I'll take the elytra along again. On orders I leave these at the base: totems.",
			ObtainCostly.whisperLine(new ObtainCostly.Said("include", elytra, List.of(ObtainCostly.Thing.TOTEM), List.of(), null)));
		assertEquals("On orders I leave these at the base: the elytra and totems.",
			ObtainCostly.whisperLine(new ObtainCostly.Said("list", List.of(), List.of(ObtainCostly.Thing.ELYTRA, ObtainCostly.Thing.TOTEM), List.of(), null)));
		assertEquals("Nothing is switched off: I take what an order needs.",
			ObtainCostly.whisperLine(new ObtainCostly.Said("list", List.of(), List.of(), List.of(), null)));
		assertEquals("I don't know \"mace\": say " + ObtainCostly.KNOWN + ". Nothing is switched off: I take what an order needs.",
			ObtainCostly.whisperLine(new ObtainCostly.Said("exclude", List.of(), List.of(), List.of("mace"), null)));
		// a change while an order waits for its yes: that order goes by it
		assertEquals("OK, I'll leave the elytra at the base on orders. That goes for 4 diamond blocks too, if you say yes.",
			ObtainCostly.whisperLine(new ObtainCostly.Said("exclude", elytra, elytra, List.of(), "4 diamond blocks")));
	}

	@Test
	void aPieceInWords() {
		assertEquals("the elytra", ObtainCostly.piece("elytra", 1));
		assertEquals("the netherite chestplate", ObtainCostly.piece("minecraft:netherite_chestplate", 1));
		assertEquals("2 totems of undying", ObtainCostly.piece("totem_of_undying", 2));
		assertEquals("64 firework rockets", ObtainCostly.piece("firework_rocket", 64));
		assertEquals("2 shulker boxes", ObtainCostly.piece("shulker_box", 2));
	}

	@Test
	void withEverySwitchOnThereIsNoNote() {
		assertEquals(List.of(), ObtainCostly.notes(Set.of(), List.of("the elytra"), true, true, "jungle", false, true, false));
	}

	@Test
	void theNotesSayWhatHappensAndWhatItMeans() {
		Set<ObtainCostly.Thing> elytra = EnumSet.of(ObtainCostly.Thing.ELYTRA);
		assertEquals(List.of(
				"First puts the elytra and 64 firework rockets in the base's chests, so they stay at home; the next best is used instead.",
				"The elytra is switched off: walks to the jungle instead of flying, which takes longer and comes home less often.",
				"The estimate is for orders with the full kit, so expect less."),
			ObtainCostly.notes(elytra, List.of("the elytra", "64 firework rockets"), true, false, "jungle", false, true, false));
		// the figure without the elytra, when the table has it: no note on the figure for the elytra alone
		assertEquals(List.of("The elytra is switched off: walks to the jungle instead of flying, which takes longer and comes home less often."),
			ObtainCostly.notes(elytra, List.of(), true, false, "jungle", false, true, true));
		// an order with no far biome and no elytra carried: the elytra does not matter
		assertEquals(List.of(), ObtainCostly.notes(elytra, List.of(), true, false, null, false, true, false));
		// no base: nothing can be left, it comes along
		assertEquals(List.of("No base is set, so the elytra comes along: a death on the way would lose it."),
			ObtainCostly.notes(elytra, List.of("the elytra"), false, false, "jungle", false, false, false));
		assertEquals(List.of("No base is set, so the elytra and 64 firework rockets come along: a death on the way would lose them."),
			ObtainCostly.notes(elytra, List.of("the elytra", "64 firework rockets"), false, false, "jungle", false, false, false));
	}

	@Test
	void theBasesChestsKeepWhatIsSwitchedOff() {
		Set<ObtainCostly.Thing> off = EnumSet.of(ObtainCostly.Thing.NETHERITE_ARMOUR, ObtainCostly.Thing.DIAMOND_TOOLS, ObtainCostly.Thing.POTIONS);
		assertEquals(List.of(
				"First puts the netherite chestplate in the base's chests, so it stays at home; the next best is used instead.",
				"Netherite armour and diamond tools are switched off: what the base holds of them stays in its chests, and the next best is taken instead.",
				"Potions are switched off: no fire resistance is taken or brewed at home, so fire and lava in the nether are a greater risk.",
				"The estimate is for orders with the full kit, so expect less."),
			ObtainCostly.notes(off, List.of("the netherite chestplate"), true, true, null, false, true, false));
		// an order that needs a diamond pickaxe (obsidian) with diamond tools off: one is made on the way, and the note says so
		assertTrue(ObtainCostly.notes(EnumSet.of(ObtainCostly.Thing.DIAMOND_TOOLS), List.of(), true, false, null, true, true, false)
			.contains("This order needs a diamond pickaxe: the base's stay in its chests, so a new one is made on the way, which takes longer."));
		assertEquals(List.of("Enchanted gear is switched off: what the base holds of it stays in its chests, and the next best is taken instead."),
			ObtainCostly.notes(EnumSet.of(ObtainCostly.Thing.ENCHANTED), List.of(), true, false, null, false, false, false));
		// potions matter on a nether order only; totems and shulker boxes only when carried
		assertEquals(List.of(), ObtainCostly.notes(EnumSet.of(ObtainCostly.Thing.POTIONS, ObtainCostly.Thing.TOTEM, ObtainCostly.Thing.SHULKERS),
			List.of(), true, false, null, false, true, false));
	}

	@Test
	void everyNoteFitsAWhisperLine() {
		Set<ObtainCostly.Thing> all = EnumSet.allOf(ObtainCostly.Thing.class);
		for (String n : ObtainCostly.notes(all, List.of("the elytra"), true, true, "badlands or desert", true, true, false))
			assertTrue(n.length() <= ObtainAsk.LINE, n);
	}
}
