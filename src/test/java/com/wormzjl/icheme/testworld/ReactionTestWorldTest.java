package com.wormzjl.icheme.testworld;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The reaction test world's preset, its units, its texts and its flag (batch 2026-12-23-test-world-hydroprocessing, P7). */
final class ReactionTestWorldTest {
    private static final Path DATA = Path.of("src/main/resources/data");
    private static final Path ENGLISH = Path.of("src/main/resources/assets/icheme/lang/en_us.json");

    private static JsonElement read(Path file) throws IOException {
        try (var in = Files.newBufferedReader(file)) {
            return JsonParser.parseReader(in);
        }
    }

    /** Our world presets by name, each with its overworld's flat settings. */
    private static Map<String, JsonElement> presets() throws IOException {
        var out = new HashMap<String, JsonElement>();
        try (var files = Files.list(DATA.resolve("icheme/worldgen/world_preset"))) {
            for (var file : files.toList())
                out.put("icheme:" + file.getFileName().toString().replace(".json", ""),
                        read(file).getAsJsonObject().getAsJsonObject("dimensions").getAsJsonObject("minecraft:overworld").getAsJsonObject("generator").get("settings"));
        }
        return out;
    }

    /** A world is recognised by these settings alone: two alike, and both plants would be built. */
    @Test
    void noTwoPresetsHaveTheSameGround() throws IOException {
        var presets = presets();
        assertTrue(presets.containsKey(ColumnTestWorld.PRESET.location().toString()));
        assertTrue(presets.containsKey(ReactionTestWorld.PRESET.location().toString()));
        assertEquals(presets.size(), new HashSet<>(presets.values()).size(), "two presets with the same settings: " + presets);
    }

    @Test
    void everyPresetIsOfferedAtCreateWorld() throws IOException {
        var offered = new HashSet<String>();
        for (var id : read(DATA.resolve("minecraft/tags/worldgen/world_preset/normal.json")).getAsJsonObject().getAsJsonArray("values")) offered.add(id.getAsString());
        assertEquals(presets().keySet(), offered);
    }

    @Test
    void theUnitsAreNamedApartAndPlotWhatAStationHolds() {
        var names = new HashSet<String>();
        var titles = new HashSet<String>();
        for (var unit : ReactionTestWorld.UNITS) {
            assertTrue(names.add(unit.name()), unit.name());
            assertTrue(titles.add(unit.title()), unit.title());
            assertFalse(unit.trends().isEmpty());
            assertTrue(unit.trends().size() <= ControlFacts.Panel.TRENDS, unit.name());
            assertEquals(unit.trends().size(), new HashSet<>(unit.trends()).size(), unit.name());
        }
    }

    @Test
    void everyTextIsInEnglish() throws IOException {
        var english = read(ENGLISH).getAsJsonObject();
        var keys = new ArrayList<>(List.of("generator.icheme.reaction_test", ReactionTestWorld.MESSAGES + "started", ReactionTestWorld.MESSAGES + "stopped", ReactionTestWorld.MESSAGES + "closed"));
        for (var unit : ReactionTestWorld.UNITS) keys.add(unit.title());
        for (var key : keys) assertTrue(english.has(key), key);
    }

    @Test
    void theFlagSurvivesASaveAndALoad() {
        var flag = new ReactionTestWorld.Flag();
        flag.built = true;
        flag.chunks = new long[] {3, -7, 1L << 40};
        var read = ReactionTestWorld.Flag.load(flag.save(new CompoundTag(), null), null);
        assertTrue(read.built);
        assertArrayEquals(flag.chunks, read.chunks);
        var empty = ReactionTestWorld.Flag.load(new ReactionTestWorld.Flag().save(new CompoundTag(), null), null);
        assertFalse(empty.built);
        assertEquals(0, empty.chunks.length);
    }

    @Test
    void aNewerFlagReadsAsBuiltAndNothingElse() {
        var flag = new ReactionTestWorld.Flag();
        flag.chunks = new long[] {5};
        var tag = flag.save(new CompoundTag(), null);
        tag.putInt("format", ReactionTestWorld.FORMAT + 1);
        var read = ReactionTestWorld.Flag.load(tag, null);
        assertTrue(read.built);
        assertEquals(0, read.chunks.length);
    }
}
