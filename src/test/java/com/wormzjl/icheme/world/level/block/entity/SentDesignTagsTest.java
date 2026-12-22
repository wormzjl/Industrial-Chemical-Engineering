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
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import java.util.Optional;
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
    /** The corpus image of the trickle beds' designs (batch 2026-12-11-catalyst-trickle-bed, S1.6): a reactor's design beside its shape. */
    private static final String REACTOR_IMAGE = "designs-reactor.snbt";

    private static final CatalystDesign CATALYST = new CatalystDesign("trilobe", CatalystDesign.Form.TRILOBE, 1.3e-3, 3, Optional.of("gamma_alumina"), .52e-3,
            7.6e-9, 0, List.of(new CatalystDesign.Loading("molybdenum", .149), new CatalystDesign.Loading("nickel", .031)), CatalystDesign.Additives.NONE,
            CatalystDesign.Preparation.STANDARD, Optional.empty(), CatalystDesign.Delivery.OXIDE);

    /**
     * Trickle beds as Send to block stores them, each zone's expected catalyst at 0 kg: a 2 m reactor of three zones whose second
     * distributor does not inject, with four thermowells; and a 0.4 m pilot of four 7 m zones on the 3 m skirt they allow, where
     * its computed beds need 5 m.
     */
    static List<SentDesign> reactorDesigns() {
        var three = new ReactorDesign(2, List.of(new ReactorDesign.Zone(4, Optional.of(CATALYST), 0), new ReactorDesign.Zone(5, Optional.of(CATALYST), 0),
                new ReactorDesign.Zone(1, Optional.empty(), 0)), List.of(new ReactorDesign.Distributor(true, 3), new ReactorDesign.Distributor(false, 0)),
                List.of(new ReactorDesign.Thermowell(0, 0), new ReactorDesign.Thermowell(0, 2), new ReactorDesign.Thermowell(1, 5), new ReactorDesign.Thermowell(2, 1)),
                new ReactorDesign.Sets(6e6, new double[]{1.5, 0}));
        var zone = new ReactorDesign.Zone(7, Optional.of(CATALYST), 0);
        var pilot = new ReactorDesign(.4, List.of(zone, zone, zone, zone), List.of(new ReactorDesign.Distributor(true, .05), new ReactorDesign.Distributor(true, .05),
                new ReactorDesign.Distributor(true, .05)), List.of(new ReactorDesign.Thermowell(3, 6.5)), new ReactorDesign.Sets(4e6, new double[]{.01, .02, 0}));
        var out = new ArrayList<SentDesign>();
        for (var reactor : List.of(three, pilot))
            out.add(new SentDesign("R-10" + out.size(), "", 1, ReactorLayout.shape(reactor, EquipmentShape.Heading.NORTH, ReactorLayout.leastSupport(reactor), 0), null, reactor));
        return out;
    }

    /** Every size the stage proposes, as Send to block stores it, members and counts among them; and an air-then-water column. */
    static List<SentDesign> designs() {
        var out = new ArrayList<SentDesign>();
        for (var size : SizingCoverageTest.samples()) {
            var shape = size.shape();
            if (shape == null) continue;
            out.add(size instanceof ColumnSizing.Size c ? SentDesign.column("T-101", new ColumnDesign(c.layout(), c.diameter()))
                    : new SentDesign("U-" + out.size(), out.size() % 2 == 0 ? "" : "pa " + out.size() + " cooler", size.count(), shape, null, SizingCoverageTest.payload(size)));
        }
        var trimmed = new ColumnComponents(ColumnComponents.Condenser.AIR_THEN_WATER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true,
                new ColumnComponents.Units(2, 1, List.of(1), 3));
        out.add(SentDesign.column("T-102", new ColumnDesign(new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), trimmed), 3)));
        out.addAll(reactorDesigns());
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
        assertEquals("column saved below shape fields 18 (no DesignerSpecs)", EquipmentShellBlockEntity.readShape(saved).retired());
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
        var missing = new ArrayList<String>();
        for (var image : Map.of("designs-" + FIELDS + ".snbt", designs(), REACTOR_IMAGE, reactorDesigns()).entrySet()) {
            var current = CORPUS.resolve(image.getKey());
            if (Files.exists(current)) continue;
            var written = Path.of("build/compat/simulator/" + image.getKey());
            Files.createDirectories(written.getParent());
            var lines = new ArrayList<String>();
            for (var design : image.getValue()) {
                var entry = new CompoundTag();
                entry.put("Saved", SentDesignTags.write(design));
                entry.putString("Expected", expected(design));
                lines.add(entry.toString());
            }
            Files.write(written, lines, StandardCharsets.UTF_8);
            missing.add("copy " + written.toAbsolutePath() + " to " + current);
        }
        if (!missing.isEmpty()) fail("No corpus image: " + missing);
        try (var files = Files.list(CORPUS)) {
            for (var file : files.sorted().toList())
                for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    var entry = TagParser.parseTag(line);
                    var saved = entry.getCompound("Saved");
                    var list = new ListTag();
                    list.add(saved);
                    var read = SentDesignTags.read(list);
                    assertTrue(read.whole(), file + ": " + read.repairs());
                    // A desalter's operating pressure (shape fields 19) reads none here: the images name the shape before it.
                    // A shape without a steam service (shape fields 20) prints as it did before the field.
                    assertEquals(entry.getString("Expected"), expected(read.designs().getFirst()), file.toString());
                }
        }
    }

    /**
     * A design as an image records it: the text of its fields, those a later field revision added at their defaults left out
     * (a desalter's operating pressure, shape fields 19; a kettle's service, 20; a trickle bed's stated fields, 21; a design with
     * no reactor's design, S1.6).
     */
    private static String expected(SentDesign design) {
        return design.toString().replace(", reactor=null]", "]").replace(", quenchMask=7]", "]").replace(", thermowells=[]]", "]").replace(", zoneHeights=[]]", "]")
                .replace(", boilerHeater=SOLID]", "]").replace(", service=REBOILER]", "]").replace(", feedRate=0.0, washRatio=0.0]", "]").replace(", operatingPressure=0.0]", "]");
    }

    /**
     * A trickle bed's design travels with its shape (S1.6): a shape without one, a design that does not build its shape and a
     * damaged field each leave the entry unread, kept as saved and named; a reactor's design goes with a trickle bed only.
     */
    @Test
    void aReactorsDesignTravelsWithItsShapeOrTheEntryIsKept() {
        var designs = reactorDesigns();
        var sent = designs.getFirst();
        assertThrows(IllegalArgumentException.class, () -> new SentDesign("R-1", "", 1, sent.shape(), null, null));
        var drum = designs().getFirst();
        assertThrows(IllegalArgumentException.class, () -> new SentDesign("V-1", "", 1, drum.shape(), drum.column(), sent.reactor()));
        assertThrows(IllegalArgumentException.class, () -> new SentDesign("R-1", "", 1, designs.getLast().shape(), null, sent.reactor()));

        var none = SentDesignTags.write(sent);
        none.remove("Reactor");
        var other = SentDesignTags.write(sent);
        other.put("Reactor", ReactorDesignTags.write(designs.getLast().reactor()));
        var damaged = SentDesignTags.write(sent);
        damaged.getCompound("Reactor").remove("OutletPressure");
        var list = SentDesignTags.write(designs, List.of());
        list.add(none);
        list.add(other);
        list.add(damaged);
        var read = SentDesignTags.read(list);
        assertEquals(designs, read.designs());
        assertEquals(List.of(none, other, damaged), read.unread());
        assertEquals(List.of("design 2: A reactor's design goes with a trickle bed's shape, and only with one", "design 3: The reactor's design does not build its shape",
                "design 4: OutletPressure: missing"), read.repairs());
        assertEquals(list, SentDesignTags.write(read.designs(), read.unread()), "written back as saved");
    }

    /**
     * An imported trickle bed builds the shape it was sent with, to the bit, its skirt the one its zones allow; the draft keeps its
     * design across a save and a load with no repair, and a skirt under the zones' least rises to it, named.
     */
    @Test
    void anImportedReactorBuildsItsShapeAndTheDraftKeepsItsDesign() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        for (var sent : reactorDesigns()) {
            var draft = fresh.landed(sent);
            assertEquals(sent.reactor(), draft.reactor());
            // A constructor facing south builds a structure heading north, as a sent design's shape heads.
            assertEquals(sent.shape(), draft.shape(Direction.SOUTH));
            var tag = new CompoundTag();
            EquipmentConstructorBlockEntity.writeDesign(tag, draft);
            var repairs = new ArrayList<String>();
            assertEquals(draft, EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add));
            assertEquals(List.of(), repairs);
        }
        var pilot = fresh.landed(reactorDesigns().getLast());
        assertEquals(3, pilot.support(), "four 7 m zones keep the 0.4 m pilot on 3 m");
        var tag = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(tag, pilot);
        tag.putInt("Support", 2);
        var repairs = new ArrayList<String>();
        assertEquals(pilot, EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add));
        assertEquals(List.of("support 2 -> 3 (its zones' least)"), repairs);
        // A design that does not read is dropped, named; the computed beds then take their own skirt.
        tag.getCompound("Reactor").remove("Zones");
        repairs.clear();
        var dropped = EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add);
        assertNull(dropped.reactor());
        assertEquals(5, dropped.support());
        assertEquals(List.of("reactor design (Zones: missing) -> none", "support 2 -> 5"), repairs);
    }
}
