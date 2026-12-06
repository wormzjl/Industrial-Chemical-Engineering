package com.wormzjl.icheme.client;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.runtime.control.AlarmSound;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/**
 * The alarm beacon's horn (owner jobs, 2026-12-04): a beacon plays the loop its settings name ({@link AlarmBeaconSounds#emitter}),
 * one sound event each; every sound has its Ogg file and its sounds.json entry, and the old hi-lo {@code alarm_horn} is gone.
 */
class AlarmBeaconSoundsTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/icheme");

    @Test
    void aBeaconPlaysTheEventOfItsChosenSound() {
        var kinds = new HashSet<String>();
        for (var s : AlarmSound.values()) {
            var e = AlarmBeaconSounds.emitter(s, 42, 1.5, 2.5, 3.5);
            assertEquals(s.asset(), e.kind(), "the loop budget plays the event named by the kind");
            assertEquals(AlarmBeaconSounds.HORN, e.level());
            assertEquals(42, e.id());
            assertEquals("icheme:" + s.asset(), AlarmBeaconSounds.event(s).toString());
            assertTrue(kinds.add(e.kind()), "one event a sound: " + e.kind());
        }
        assertEquals("alarm_bell", AlarmBeaconSounds.emitter(AlarmSound.BELL, 0, 0, 0, 0).kind());
        assertEquals("alarm_motor_siren", AlarmBeaconSounds.kind(AlarmSound.DEFAULT));
    }

    @Test
    void everySoundHasItsOggAndASoundsJsonEntry() throws Exception {
        var sounds = JsonParser.parseString(Files.readString(ASSETS.resolve("sounds.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        for (var s : AlarmSound.values()) {
            var entry = sounds.getAsJsonObject(s.asset());
            assertNotNull(entry, "sounds.json entry " + s.asset());
            assertEquals("subtitles.icheme." + s.asset(), entry.get("subtitle").getAsString());
            var sound = entry.getAsJsonArray("sounds").get(0).getAsJsonObject();
            assertEquals("icheme:" + s.asset(), sound.get("name").getAsString());
            assertFalse(sound.get("stream").getAsBoolean());
            var ogg = ASSETS.resolve("sounds/" + s.asset() + ".ogg");
            assertTrue(Files.isRegularFile(ogg), "the loop's ogg file " + ogg);
            var head = new byte[4];
            try (var in = Files.newInputStream(ogg)) {
                assertEquals(4, in.read(head));
            }
            assertEquals("OggS", new String(head, StandardCharsets.US_ASCII), "an Ogg stream: " + ogg);
        }
        assertFalse(sounds.has("alarm_horn"), "the hi-lo horn left the game");
        assertFalse(Files.exists(ASSETS.resolve("sounds/alarm_horn.ogg")));
    }
}
