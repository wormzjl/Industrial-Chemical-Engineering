package com.wormzjl.icheme.testworld;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import net.minecraft.core.BlockPos;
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

/** The reaction test world's preset, its row of units, its texts and its flag (batch 2026-12-23-test-world-hydroprocessing, P7). */
final class ReactionTestWorldTest {
    private static final Path DATA = Path.of("src/main/resources/data");
    private static final Path ENGLISH = Path.of("src/main/resources/assets/icheme/lang/en_us.json");
    private static final BlockPos SPAWN = new BlockPos(13, -59, -7);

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

    private static List<ControlYard.Box> boxes() {
        var bases = ReactionTestWorld.bases(ReactionTestWorld.UNITS, SPAWN);
        var out = new ArrayList<ControlYard.Box>();
        for (int i = 0; i < bases.size(); i++) out.add(ControlYard.Box.of(bases.get(i).offset(ReactionTestWorld.UNITS.get(i).below()), bases.get(i).offset(ReactionTestWorld.UNITS.get(i).above())));
        return out;
    }

    /** U-700, U-800 and U-600 serve the three: they stand south of them, their stations between, and the row stands as it stood without them. */
    @Test
    void theServingUnitsStandBehindTheRow() {
        var units = ReactionTestWorld.UNITS;
        assertEquals(List.of("U-300", "U-400", "U-500", "U-700", "U-800", "U-600"), units.stream().map(ReactionTestWorld.Unit::name).toList());
        assertEquals(List.of("U-700", "U-800", "U-600"), units.stream().filter(ReactionTestWorld.Unit::behind).map(ReactionTestWorld.Unit::name).toList());
        var boxes = boxes();
        var last = boxes.getLast();
        assertEquals(SPAWN.getY(), last.y0(), "on the ground");
        assertEquals(boxes.get(2).x1(), last.x1(), "its east edge in line with the row's");
        assertEquals(ReactionTestWorld.SPAWN_GAP, last.z0() - boxes.subList(0, 3).stream().mapToInt(ControlYard.Box::z1).max().orElseThrow() - 1, "south of the row");
        assertEquals(ReactionTestWorld.bases(units.subList(0, 3), SPAWN), ReactionTestWorld.bases(units, SPAWN).subList(0, 3), "the row does not move");
    }

    @Test
    void theUnitsStandInARowSouthOfTheSpawn() {
        var boxes = boxes().subList(0, 3);
        for (int i = 0; i < boxes.size(); i++) {
            assertEquals(SPAWN.getY(), boxes.get(i).y0(), "on the ground");
            assertEquals(SPAWN.getZ() + ReactionTestWorld.SPAWN_GAP, boxes.get(i).z0(), "north edges in line");
            if (i > 0) assertEquals(8, boxes.get(i).x0() - boxes.get(i - 1).x1() - 1, "blocks between two boxes");
            for (int k = 0; k < i; k++) assertFalse(boxes.get(i).intersects(boxes.get(k)));
        }
        assertTrue(Math.abs(boxes.getFirst().x0() + boxes.getLast().x1() - 2 * SPAWN.getX()) <= 1, "centred on the spawn");
    }

    @Test
    void theStationsAndTheSimulatorsStandBetweenTheSpawnAndTheUnits() {
        var boxes = boxes();
        var ground = ReactionTestWorld.ground(ReactionTestWorld.UNITS, SPAWN);
        var taken = new HashSet<BlockPos>();
        taken.add(SPAWN);
        for (int i = 0; i < boxes.size(); i++) {
            var station = UnitStation.at(boxes.get(i).low(), boxes.get(i).high());
            var simulator = ReactionTestWorld.simulator(SPAWN, i);
            assertEquals(3, boxes.get(i).z0() - station.getZ());
            assertTrue(taken.add(station) && taken.add(simulator), "two things on one cell");
            assertTrue(station.getZ() - simulator.getZ() > 1, "an operator stands north of the station");
            for (var box : boxes) assertFalse(box.contains(station) || box.contains(simulator));
            assertTrue(ground.contains(station) && ground.contains(simulator) && ground.contains(boxes.get(i).low()) && ground.contains(boxes.get(i).high()));
        }
        assertTrue(ground.contains(SPAWN));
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
