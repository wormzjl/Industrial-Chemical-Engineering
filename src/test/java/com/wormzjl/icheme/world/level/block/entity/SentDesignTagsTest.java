package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.client.gui.flowsheet.SizingCoverageTest;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Value;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.SentDesign;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The designs Send to block stores on a process simulator (batch 2026-11-02-process-simulator, S5) are equipment facts: every size the stage
 * proposes writes and reads back whole, a field missing reads its default, an entry this build cannot read is kept and written back, and every
 * corpus image reads as it was saved.
 */
class SentDesignTagsTest {
    private static final Path CORPUS = Path.of("src/test/resources/compat/simulator");
    /**
     * The designs' fields revision: the corpus file this build's tags are kept in. Raise it with a field change (2: a column's water trim count
     * and its air-then-water condenser, COOLER_MODEL_PLAN.md section 6).
     */
    private static final int FIELDS = 2;

    /** Member counts as an image written before the water trim's count shows them. */
    private static final java.util.regex.Pattern UNITS_BEFORE_TRIM = java.util.regex.Pattern.compile("(Units\\[condenser=\\d+, kettle=\\d+, coolers=\\[[0-9, ]*\\])\\]");
    /** A machine's duty (batch 2026-11-03-rotating-machinery W4): an image written before the shape's duty field reads back with
     * the default duty of its size, which its expected text does not show. */
    private static final java.util.regex.Pattern DUTY = java.util.regex.Pattern.compile(", duty=MachineDuty\\[[^\\]]*\\]");

    /** Every size the stage proposes, as Send to block stores it, members and counts among them; and an air-then-water column. */
    static List<SentDesign> designs() {
        var out = new ArrayList<SentDesign>();
        for (var size : SizingCoverageTest.samples()) {
            var shape = size.shape();
            if (shape == null) continue;
            out.add(size instanceof ColumnSizing.Size c ? SentDesign.column("T-101", new ColumnDesign(c.layout(), c.diameter()))
                    : new SentDesign("U-" + out.size(), out.size() % 2 == 0 ? "" : "pa " + out.size() + " cooler", size.count(), shape, null));
        }
        var trimmed = new ColumnComponents(ColumnComponents.Condenser.AIR_THEN_WATER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true,
                new ColumnComponents.Units(2, 1, List.of(1), 3));
        out.add(SentDesign.column("T-102", new ColumnDesign(new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), trimmed), 3)));
        return out;
    }

    @Test
    void everyDesignWritesAndReadsBackWhole() {
        var designs = designs();
        var read = SentDesignTags.read(SentDesignTags.write(designs, List.of()));
        assertTrue(read.whole(), read.repairs().toString());
        assertEquals(designs, read.designs());
    }

    @Test
    void designerSizingSurvivesTheTransferConstructorAndPlacedShape() {
        var old = designs().stream().filter(d -> d.column() != null).findFirst().orElseThrow();
        var values = Map.of(Value.DESIGN_FLOW, 152.4, Value.HEAD, 42.1, Value.SHAFT_POWER, 21_800., Value.MOTOR_RATING, 30_000.);
        var pump = new ColumnDesignSpecs.Part(EquipmentShape.Kind.PUMP, null, Metallurgy.STAINLESS_STEEL, values);
        var specs = new ColumnDesignSpecs(Map.of(ColumnBlueprint.REFLUX_PUMP, pump));
        var sent = SentDesign.column(old.tag(), new ColumnDesign(old.column().trays().withDesignSpecs(specs), old.column().diameter()));

        var carried = SentDesignTags.read(SentDesignTags.unwrap(SentDesignTags.wrap(List.of(sent))));
        assertTrue(carried.whole(), carried.repairs().toString());
        assertEquals(List.of(sent), carried.designs());
        var draft = EquipmentConstructorBlockEntity.Design.DEFAULT.landed(carried.designs().getFirst());
        var placed = draft.shape(Direction.NORTH);
        var saved = new CompoundTag();
        EquipmentShellBlockEntity.writeShape(saved, placed);
        var read = EquipmentShellBlockEntity.readShape(saved);
        assertEquals(List.of(), read.repairs());
        assertEquals(placed, read.shape());
        assertEquals(specs, read.shape().trays().designSpecs());

        saved.remove("DesignerSpecs");
        assertThrows(IllegalArgumentException.class, () -> EquipmentShellBlockEntity.readShape(saved));
    }

    /** A design written with no count and no member is one unit, the block's own; a calculator's untagged design reads with no tag. */
    @Test
    void aMissingFieldReadsItsDefault() {
        var design = designs().getFirst();
        var tag = SentDesignTags.write(design);
        tag.remove("Count");
        tag.remove("Member");
        tag.remove("Tag");
        var list = new ListTag();
        list.add(tag);
        var read = SentDesignTags.read(list);
        assertTrue(read.whole(), read.repairs().toString());
        assertEquals(new SentDesign("", "", 1, design.shape(), design.column()), read.designs().getFirst());
    }

    /** A kind this build no longer has, or a column whose design does not read, stays as saved and is written back; each is named. */
    @Test
    void anEntryThatDoesNotReadIsKeptAndWrittenBack() {
        var designs = designs();
        var list = SentDesignTags.write(designs, List.of());
        var retired = list.getCompound(0).copy();
        retired.getCompound("Shape").putString("Kind", "retired_kind");
        var broken = SentDesignTags.write(designs.stream().filter(d -> d.column() != null).findFirst().orElseThrow());
        broken.getCompound("Column").remove("Trays");
        list.add(retired);
        list.add(broken);
        var read = SentDesignTags.read(list);
        assertFalse(read.whole());
        assertEquals(designs, read.designs());
        assertEquals(List.of(retired, broken), read.unread());
        assertEquals(2, read.repairs().size(), read.repairs().toString());
        var again = SentDesignTags.write(read.designs(), read.unread());
        assertEquals(list, again, "written back as saved");
    }

    /**
     * An exchanger type this build does not have (finding E10, batch 2026-11-13-codebase-review), in an exchanger's shape and in a column's
     * design, reads as standard and is named; the list still loads every one of its designs.
     */
    @Test
    void anUnknownExchangerTypeIsRepairedAndEveryDesignLoads() {
        var designs = new ArrayList<>(designs());
        designs.add(new SentDesign("E-9", "", 1, com.wormzjl.icheme.science.equipment.EquipmentShape.unit(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.EXCHANGER,
                2.25, 7, com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH, 2), null));
        var list = SentDesignTags.write(designs, List.of());
        int exchanger = designs.size() - 1, column = -1;
        for (int i = 0; i < designs.size() && column < 0; i++) if (designs.get(i).column() != null) column = i;
        assertTrue(column >= 0, "a column design");
        var shape = list.getCompound(exchanger).getCompound("Shape");
        assertEquals("STANDARD", shape.getString("ExchangerType"), "saved by name");
        shape.putString("ExchangerType", "NO_SUCH_TYPE");
        var exchangers = list.getCompound(column).getCompound("Column").getCompound("Exchangers");
        assertEquals("STANDARD", exchangers.getString("Condenser"), "saved by name");
        exchangers.putString("Condenser", "NO_SUCH_TYPE");
        var read = SentDesignTags.read(list);
        assertTrue(read.unread().isEmpty(), read.repairs().toString());
        assertEquals(designs, read.designs());
        assertEquals(List.of("design " + column + ": condenser exchanger type NO_SUCH_TYPE -> STANDARD", "design " + exchanger + ": exchanger type NO_SUCH_TYPE -> STANDARD"),
                read.repairs());
    }

    /**
     * Every corpus image's saved designs read with no repair, to the designs recorded beside them. The image of this build's fields must exist
     * (AGENTS.md: a facts-schema change adds one); when it is missing the test writes it under {@code build/compat/simulator/} to be copied in.
     */
    @Test
    void everyCorpusImageReadsAsItWasSaved() throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        var current = CORPUS.resolve("designs-" + FIELDS + ".snbt");
        if (!Files.exists(current)) {
            var written = Path.of("build/compat/simulator/designs-" + FIELDS + ".snbt");
            Files.createDirectories(written.getParent());
            var lines = new ArrayList<String>();
            for (var design : designs()) {
                var entry = new CompoundTag();
                entry.put("Saved", SentDesignTags.write(design));
                entry.putString("Expected", design.toString());
                lines.add(entry.toString());
            }
            Files.write(written, lines, StandardCharsets.UTF_8);
            fail("No corpus image of designs fields " + FIELDS + ": copy " + written.toAbsolutePath() + " to " + current);
        }
        try (var files = Files.list(CORPUS)) {
            for (var file : files.sorted().toList())
                for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    var entry = TagParser.parseTag(line);
                    var saved = entry.getCompound("Saved");
                    var list = new ListTag();
                    list.add(saved);
                    var read = SentDesignTags.read(list);
                    var shape = saved.getCompound("Shape");
                    String kind = shape.getString("Kind").toLowerCase(java.util.Locale.ROOT);
                    boolean obsoleteLength = switch (kind) {
                        case "air_cooler", "vertical_heater", "cabin_heater" -> shape.getDouble("TangentLength")
                                != UnitDesign.of(EquipmentShape.Kind.valueOf(kind.toUpperCase(java.util.Locale.ROOT)))
                                        .defaultLength(shape.getDouble("Diameter"));
                        default -> false;
                    };
                    if (kind.equals("exchanger") && !shape.contains("ExchangerBypass")
                            || kind.equals("column") && !shape.contains("DesignerSpecs") || obsoleteLength) {
                        assertFalse(read.whole(), file + ": obsolete design was accepted");
                        continue;
                    }
                    assertTrue(read.whole(), file + ": " + read.repairs());
                    // Counts written before the water trim's read one trim shell.
                    var expected = UNITS_BEFORE_TRIM.matcher(entry.getString("Expected")).replaceAll("$1, trim=1]");
                    // Appended defaults leave the historical saved payload untouched.
                    if (!expected.contains("baseSpeed=")) expected = expected.replaceAll("(exhaust=[0-9.Ee+-]+)\\]", "$1, baseSpeed=0.0]");
                    if (!expected.contains("exchangerType=")) expected = expected.replace("], column=", ", exchangerType=STANDARD], column=");
                    if (!expected.contains("still=")) expected = expected.replaceAll("(exchangerType=[A-Z_]+)\\], column=",
                            "$1, " + java.util.regex.Matcher.quoteReplacement("still=" + com.wormzjl.icheme.science.equipment.BatchStillOptions.DEFAULT) + "], column=");
                    // Shape fields 13: a design stored before the material is carbon steel.
                    if (!expected.contains("material=")) expected = expected.replaceAll("(still=BatchStillOptions\\[[^\\]]*\\])\\], column=", "$1, material=CARBON_STEEL], column=");
                    // Shape fields 14: a design stored before the demister has none.
                    if (!expected.contains("demister=")) expected = expected.replaceAll("(material=[A-Z_]+)\\], column=", "$1, demister=false], column=");
                    if (!expected.contains("exchangerBypass=")) expected = expected.replaceAll("(demister=(?:true|false))\\], column=", "$1, exchangerBypass=NONE], column=");
                    var design = read.designs().getFirst();
                    if (!expected.contains("exchangers=Exchangers[") && design.shape().trays() != null && design.shape().trays().components() != null) {
                        var pattern = java.util.regex.Pattern.compile("(units=Units\\[condenser=\\d+, kettle=\\d+, coolers=\\[[0-9, ]*\\], trim=\\d+\\])\\]");
                        var match = pattern.matcher(expected);
                        var upgraded = new StringBuilder();
                        while (match.find()) match.appendReplacement(upgraded, java.util.regex.Matcher.quoteReplacement(match.group(1) + ", exchangers=" + design.shape().trays().components().exchangers() + "]"));
                        match.appendTail(upgraded);
                        expected = upgraded.toString();
                    }
                    var actual = design.toString();
                    if (!expected.contains("duty=")) actual = DUTY.matcher(actual).replaceAll("");
                    assertEquals(expected, actual, file.toString());
                }
        }
    }
}
