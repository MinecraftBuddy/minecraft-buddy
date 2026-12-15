package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/** A profile that names no whisper has the game's own; one set blank has none. */
class ProfilesGameWhisperTest {
	@Test
	void aKeyLeftOutIsTheGamesOwnAndABlankOneIsNone() {
		Profiles.Profile p = new Profiles.Profile("example", "play.example.net");
		assertEquals("/msg {player} {text}", Profiles.entry(p, p.commands, Profiles.GAME_COMMANDS, "msg"));
		assertEquals("^{player} whispers to you: (.*)$", Profiles.entry(p, p.texts, Profiles.GAME_TEXTS, "pm"));
		assertNull(Profiles.entry(p, p.commands, Profiles.GAME_COMMANDS, "tpa"));
		p.commands.put("msg", "");
		assertEquals("", Profiles.entry(p, p.commands, Profiles.GAME_COMMANDS, "msg"));
		Map<String, String> own = new LinkedHashMap<>();
		own.put("pm", "^\\[{player} -> me\\] (.*)$");
		assertEquals("^\\[{player} -> me\\] (.*)$", Profiles.entry(p, own, Profiles.GAME_TEXTS, "pm"));
		assertEquals("^You whisper to {player}: (.*)$", Profiles.entry(p, own, Profiles.GAME_TEXTS, "pmOut"));
	}

	// the game's lines as the client shows them (commands.message.display.incoming and outgoing), read as match reads them
	@Test
	void theGamesLinesGiveTheNameAndTheText() {
		Matcher in = read("pm", "Steve whispers to you: get 4 diamond blocks");
		assertTrue(in.lookingAt());
		assertEquals("Steve", in.group(1));
		assertEquals("get 4 diamond blocks", in.group(2));
		Matcher out = read("pmOut", "You whisper to Alex: On my way: 4 diamond blocks.");
		assertTrue(out.lookingAt());
		assertEquals("Alex", out.group(1));
		// public chat is no whisper
		assertFalse(read("pm", "<Steve> Alex whispers to you: hi").lookingAt());
	}

	private static Matcher read(String which, String line) {
		String t = Profiles.GAME_TEXTS.get(which).replace("{player}", "(\\.?[A-Za-z0-9_]{2,16})");
		return Pattern.compile(t).matcher(line);
	}
}
