package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.fluid.network.FlowControl;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * A DCS console's view (batch 2026-12-01-control-system, brief 10 step 1): a loop's and a program's faceplate data, a face's
 * size, and the Tags page's filter, pages and Read by.
 */
class DcsViewTest {
    private static final String DIM = "minecraft:overworld";

    private static CompoundTag input(double value, String unit, String quality) {
        var in = new CompoundTag();
        in.putUUID("id", new UUID(1, 1));
        in.putString("label", "LT-0007 / LEVEL");
        in.putDouble("value", value);
        in.putDouble("secondary", 49.6);
        in.putDouble("span", 2);
        in.putString("unit", unit);
        in.putString("secondUnit", "HEIGHT_PERCENT");
        in.putString("quality", quality);
        in.putLong("position", 99);
        return in;
    }

    @Test
    void aLoopsFaceCarriesItsReadingAndTheOutputInForce() {
        var valve = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 3.42, new UUID(5, 1), 1);
        var put = new ProgramRun.Put(ControlOutput.of(20, ControlOutput.Kind.VALVE_MASS_FLOW), new HandleWrite.Valve(valve));
        var face = DcsView.loopFace(input(.99, "METRE", "AVAILABLE"), put);
        var reads = face.getCompound("reads");
        assertEquals(.99, reads.getDouble("value"));
        assertEquals(49.6, reads.getDouble("secondary"));
        assertEquals("METRE", reads.getString("unit"));
        assertEquals("HEIGHT_PERCENT", reads.getString("secondUnit"));
        assertEquals("AVAILABLE", reads.getString("quality"));
        assertEquals("LT-0007 / LEVEL", reads.getString("label"), "the reading's name, the faceplate's first line");
        assertFalse(reads.contains("position") || reads.contains("span"), "only what the faceplate shows");
        var output = face.getCompound("output");
        assertEquals(3.42, output.getDouble("value"));
        assertEquals("MASS_FLOW", output.getString("dimension"));
        assertEquals("VALVE_MASS_FLOW", output.getString("kind"));
        var heat = new ProgramRun.Put(ControlOutput.of(5, ControlOutput.Kind.HEAT_OUTLET), new HandleWrite.Value(318.15));
        assertEquals(318.15, DcsView.loopFace(null, heat).getCompound("output").getDouble("value"));
        assertEquals("TEMPERATURE", DcsView.loopFace(null, heat).getCompound("output").getString("dimension"));
    }

    @Test
    void aLoopWithNoReadingOrNoWriteInForceHasNoneOnItsFace() {
        var face = DcsView.loopFace(null, null);
        assertFalse(face.contains("reads"), "no reading");
        assertFalse(face.contains("output"), "no write in force: the output is absent, never zero");
        var unsampled = new CompoundTag();
        unsampled.putUUID("id", new UUID(1, 1));
        unsampled.putString("unit", "METRE");
        assertFalse(DcsView.loopFace(unsampled, null).contains("reads"), "an input with no reading yet");
    }

    @Test
    void aPlainPipeShowsFlowMagnitudeAndDirectionalChannelsKeepTheirSign() {
        var first = new UUID(1, 1);
        var second = new UUID(1, 2);
        var valve = new UUID(1, 3);
        var outlet = ControlInput.builtIn(15, 15, "flow_rate", Sensor.Kind.FLOW, "MOVER:OUTLET");
        var inputs = Map.of(
                first, ControlInput.installed(new Sensor.Installed(new Instrument.Key(743, "pipe_west"), first, 1, Sensor.Kind.FLOW)),
                second, ControlInput.installed(new Sensor.Installed(new Instrument.Key(744, "pipe_east"), second, 1, Sensor.Kind.FLOW)),
                valve, ControlInput.installed(new Sensor.Installed(new Instrument.Key(745, "valve_sensor"), valve, 1, Sensor.Kind.FLOW)),
                outlet.instance(), outlet);
        var negativeSample = new Sensor.Reading(first, Sensor.Kind.FLOW, "pipe_west", -159.42, -.18435, 0, 20, Instrument.Availability.AVAILABLE);
        var positiveSample = new Sensor.Reading(second, Sensor.Kind.FLOW, "pipe_east", 4, .004, 0, 20, Instrument.Availability.AVAILABLE);
        var valveSample = new Sensor.Reading(valve, Sensor.Kind.FLOW, "valve_sensor", -5, -.005, 0, 20, Instrument.Availability.AVAILABLE);
        var outletSample = new Sensor.Reading(outlet.instance(), Sensor.Kind.FLOW, "flow_rate", -2, -.002, 0, 20, Instrument.Availability.AVAILABLE);
        var controllerReadings = Map.of(first, negativeSample, second, positiveSample, valve, valveSample, outlet.instance(), outletSample);

        var display = DcsView.displayReadings(inputs, controllerReadings);
        assertEquals(159.42, display.get(first).value());
        assertEquals(.18435, display.get(first).secondary());
        assertSame(negativeSample, controllerReadings.get(first));
        assertSame(positiveSample, display.get(second));
        assertSame(valveSample, display.get(valve));
        assertSame(outletSample, display.get(outlet.instance()));
    }

    @Test
    void aProgramsFaceIsItsFirstEntryAndItsFirstPushOnly() {
        var program = new Program(List.of(new Block.Constant("k", Dimension.NUMBER, 2), new Block.Entry("limit", Dimension.PRESSURE, 5e4),
                new Block.Entry("second", Dimension.NUMBER, 1), new Block.Push("reset"), new Block.Push("later")), List.of());
        var face = DcsView.programFace(program);
        assertEquals("limit", face.getCompound("entry").getString("name"));
        assertEquals(5e4, face.getCompound("entry").getDouble("value"));
        assertEquals("PRESSURE", face.getCompound("entry").getString("dimension"));
        assertEquals("reset", face.getCompound("push").getString("id"));
        assertEquals(Set.of("entry", "push"), face.getAllKeys(), "no program, no reading list, no value list");
        var none = DcsView.programFace(new Program(List.of(new Block.Constant("k", Dimension.NUMBER, 2)), List.of()));
        assertTrue(none.isEmpty());
        assertTrue(DcsView.programFace(null).isEmpty());
    }

    /** 32 full rows of boxes that each hold a big program: the rows carry no program, so a page stays under 64 kB with faces. */
    @Test
    void aFaceAddsNoProgramToARow() throws IOException {
        var blocks = new ArrayList<Block>();
        for (int i = 0; i < Program.LIMIT - 1; i++) blocks.add(new Block.Constant("c" + i, Dimension.NUMBER, i));
        blocks.add(new Block.Entry("setpoint", Dimension.TEMPERATURE, 300));
        var program = new Program(blocks, List.of());
        var bigProgram = new CompoundTag();
        for (int i = 0; i < 400; i++) bigProgram.putString("block" + i, "x".repeat(60));
        var rows = new ListTag();
        for (int i = 0; i < 32; i++) {
            var record = new CompoundTag();
            record.putUUID("id", new UUID(0, i));
            record.put("settings", ControlSettings.EMPTY.save());
            record.put("program", bigProgram);
            record.putString("status", "CONTROLLING");
            var row = ControlPublication.row(record, null);
            row.put("face", DcsView.programFace(program));
            rows.add(row);
        }
        var root = new CompoundTag();
        root.put("controllers", rows);
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(root, new DataOutputStream(bytes));
        assertTrue(bytes.size() < 64 * 1024, "32 rows with faces: " + bytes.size() + " bytes");
        assertFalse(rows.getCompound(0).contains("program"));
    }

    /**
     * One replay on the Tags tab for a full console, by the method above (a count of bytes, no timing): 32 rows with a
     * program's face and a loop's, and a page of 64 tags with long names, host labels and two readers each.
     */
    @Test
    void aFullConsolesTagsReplayStaysSmall() throws IOException {
        var rows = new ListTag();
        var input = new CompoundTag();
        input.putDouble("value", 101325);
        input.putDouble("secondary", 1);
        input.putString("label", "PT-0021 / PRESSURE");
        input.putString("unit", "ABSOLUTE_PASCAL");
        input.putString("quality", "AVAILABLE");
        for (int i = 0; i < 32; i++) {
            var record = new CompoundTag();
            record.putUUID("id", new UUID(0, i));
            record.put("settings", ControlSettings.EMPTY.save());
            record.putString("status", "CONTROLLING");
            var row = ControlPublication.row(record, null);
            row.put("face", i % 2 == 0 ? DcsView.loopFace(input, null) : DcsView.programFace(new Program(List.of(
                    new Block.Entry("feed_rate", Dimension.MASS_FLOW, 2.5), new Block.Push("start")), List.of())));
            rows.add(row);
        }
        var all = new ListTag();
        for (int i = 0; i < 200; i++) {
            var t = tag(i % 9 == 8 ? "HX-0104 / SHELL" : String.format(java.util.Locale.ROOT, "PT-%04d", i + 1),
                    "Pressure, overhead receiver vapour space", Sensor.Kind.PRESSURE, "HX-0104", true);
            t.putUUID("instance", new UUID(1, i));
            t.putString("unit", "ABSOLUTE_PASCAL");
            t.put("readBy", DcsView.names(List.of("PIC-0102 Overhead drum pressure", "Startup sequence")));
            all.add(t);
        }
        var root = new CompoundTag();
        root.put("controllers", rows);
        DcsView.page(root, all, DcsView.TagKind.ALL, "", 0);
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(root, new DataOutputStream(bytes));
        assertEquals(DcsView.TAG_PAGE, root.getList("tags", Tag.TAG_COMPOUND).size());
        System.out.println("A full console's Tags replay: " + bytes.size() + " bytes");
        assertTrue(bytes.size() < 64 * 1024, "32 rows and 64 tags: " + bytes.size() + " bytes");
    }

    private static CompoundTag tag(String id, String name, Sensor.Kind kind, String on, boolean signal) {
        var t = new CompoundTag();
        t.putString("id", id);
        t.putString("name", name);
        t.putString("kind", kind.name());
        if (on != null) t.putString("on", on);
        if (signal) {
            t.putDouble("value", 1);
            t.putString("quality", "AVAILABLE");
        }
        return t;
    }

    @Test
    void theTagsFilterByKindAndByTextWithoutCase() {
        var level = tag("LT-0007", "level", Sensor.Kind.LEVEL, "TK-0101", true);
        var pressure = tag("PT-0021", "pressure", Sensor.Kind.PRESSURE, null, true);
        var duty = tag("EQ-0012", "tube duty", Sensor.Kind.POWER, "HX-0012 / TUBE", true);
        var analyser = tag("AT-0003", "toluene oil vol", Sensor.Kind.COMPOSITION, null, true);
        var alarm = tag("EQ-0012", "high temperature", Sensor.Kind.ALARM, "HX-0012 / TUBE", true);
        assertTrue(DcsView.shows(level, DcsView.TagKind.ALL, ""));
        assertTrue(DcsView.shows(level, DcsView.TagKind.LEVEL, ""));
        assertFalse(DcsView.shows(level, DcsView.TagKind.PRESSURE, ""));
        assertTrue(DcsView.shows(duty, DcsView.TagKind.POWER, ""), "the duty channels under Power");
        assertTrue(DcsView.shows(analyser, DcsView.TagKind.ANALYSIS, ""));
        assertTrue(DcsView.shows(alarm, DcsView.TagKind.STATE, ""));
        assertTrue(DcsView.shows(level, DcsView.TagKind.ALL, "lt-00"), "the ID, without case");
        assertTrue(DcsView.shows(duty, DcsView.TagKind.ALL, "Tube Duty"), "the name");
        assertTrue(DcsView.shows(level, DcsView.TagKind.ALL, "tk-0101"), "the host's label");
        assertFalse(DcsView.shows(pressure, DcsView.TagKind.ALL, "tank"));
        assertTrue(DcsView.shows(pressure, DcsView.TagKind.PRESSURE, "  pt-0021  "), "trimmed");
    }

    @Test
    void theTagsArePagedAt64AndCountTheTagsWithoutASignal() {
        var all = new ListTag();
        for (int i = 0; i < 150; i++) all.add(tag(String.format(Locale.ROOT, "PT-%04d", i), "pressure", Sensor.Kind.PRESSURE, null, i != 7));
        all.add(tag("LT-0001", "level", Sensor.Kind.LEVEL, null, true));
        var view = new CompoundTag();
        DcsView.page(view, all, DcsView.TagKind.PRESSURE, "", 1);
        assertEquals(150, view.getInt("tagCount"));
        assertEquals(151, view.getInt("tagTotal"));
        assertEquals(1, view.getInt("tagSilent"));
        assertEquals(3, view.getInt("tagPages"));
        assertEquals(1, view.getInt("tagPage"));
        assertEquals(64, view.getList("tags", Tag.TAG_COMPOUND).size());
        assertEquals("PT-0064", view.getList("tags", Tag.TAG_COMPOUND).getCompound(0).getString("id"));
        DcsView.page(view, all, DcsView.TagKind.PRESSURE, "", 9);
        assertEquals(2, view.getInt("tagPage"), "a page past the end shows the last");
        assertEquals(22, view.getList("tags", Tag.TAG_COMPOUND).size());
        DcsView.page(view, all, DcsView.TagKind.ALL, "nothing like this", 0);
        assertEquals(0, view.getInt("tagCount"));
        assertEquals(1, view.getInt("tagPages"));
        assertTrue(view.getList("tags", Tag.TAG_COMPOUND).isEmpty(), "no match");
        assertEquals("nothing like this", view.getString("tagFind"));
        assertEquals(DcsView.TagKind.ALL.ordinal(), view.getInt("tagKind"));
    }

    @Test
    void readByNamesEveryControllerWhoseFormOrProgramReadsTheTag() {
        var sensor = new UUID(5, 1);
        var other = new UUID(5, 2);
        var form = new ControlFacts.Panel(new UUID(0, 1), DIM, new BlockPos(1, 64, 0), false, 1,
                new ControlSettings("LIC-0002", true, sensor, 20, Sensor.Unit.METRE, 1, ControlSettings.Action.OUTLET));
        var blocks = List.<Block>of(new Block.Tag("pv", sensor, Dimension.LEVEL), new Block.Tag("pv2", other, Dimension.PRESSURE));
        var places = new HashMap<String, ProgramFacts.Place>();
        places.put("pv", new ProgramFacts.Place(0, 0));
        places.put("pv2", new ProgramFacts.Place(60, 0));
        var program = new ControlFacts.Panel(new UUID(0, 2), DIM, new BlockPos(2, 64, 0), false, 1, ControlSettings.EMPTY,
                new ProgramFacts(true, new Program(blocks, List.of()), places, Map.of()));
        var console = new ControlFacts.Panel(new UUID(0, 3), DIM, new BlockPos(3, 64, 0), true, 1,
                new ControlSettings("", false, sensor, 0, Sensor.Unit.METRE, 1, ControlSettings.Action.OUTLET));
        var names = Map.of(form.id(), "LIC-0002", program.id(), "TIC-0003", console.id(), "DCS");
        var readBy = DcsView.readBy(List.of(program, form, console), p -> names.get(p.id()));
        assertEquals(List.of("LIC-0002", "TIC-0003"), readBy.get(sensor), "in name order; a console reads nothing");
        assertEquals(List.of("TIC-0003"), readBy.get(other));
        assertNull(readBy.get(new UUID(5, 3)));
        assertEquals(StringTag.valueOf("LIC-0002"), DcsView.names(readBy.get(sensor)).get(0));
    }

    @Test
    void theTabsAndKindsReadAnUnknownOrdinalAsTheirFirst() {
        assertEquals(DcsView.Tab.FLOWSHEET, DcsView.Tab.of(-1));
        assertEquals(DcsView.Tab.TAGS, DcsView.Tab.of(1));
        assertEquals(DcsView.Tab.FLOWSHEET, DcsView.Tab.of(9));
        assertEquals(DcsView.TagKind.ALL, DcsView.TagKind.of(40));
        assertEquals("", DcsView.find(null));
        assertEquals(DcsView.FIND_LIMIT, DcsView.find("y".repeat(50)).length());
    }
}
