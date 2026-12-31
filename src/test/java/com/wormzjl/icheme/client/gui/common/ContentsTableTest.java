package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * The whole stream's Contents under its composition and a carrier's own tags on its row's hover (batch
 * 2026-11-16-solute-reaction-system, the owner's 2026-11-22 pick, CONTENTS_DISPLAY_REVIEW.md).
 */
class ContentsTableTest {
    private static final Measure M = Measure.fixed(6);
    private static final List<String> IDS = List.of("Water", "N-decane");
    private static final List<Double> WEIGHTS = List.of(.018, .142);

    /**
     * The medium crude with free water, its heavy cut carrying sulfur, nickel, salt and the cracked shares; the free water 120 mg
     * of salt and 99.9 mg of hydrogen chloride per kg (pH 2.56), no ammonia; the water carrier its ammonium and salt.
     */
    private static FluidView.Contents crude() {
        return new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 0.0, null, null, null, null, 150.8, 2.56, 120.0, 99.9, 0.0, null, true).withCarriers(List.of(
                new FluidView.Contents.Carrier("N-decane", List.of(new FluidView.Contents.Tag("sulfur", .021), new FluidView.Contents.Tag("nickel", 1.2e-5),
                        new FluidView.Contents.Tag("salt", 4e-6), new FluidView.Contents.Tag("cracked", .001), new FluidView.Contents.Tag("cracked_paid", .0005))),
                new FluidView.Contents.Carrier("Water", List.of(new FluidView.Contents.Tag("ammonium", 3e-5), new FluidView.Contents.Tag("salt", 7.3e-5)), true)));
    }

    private static BiFunction<String, Object[], String> tr(HeatControlColumnTest.Recording texts) {
        return (key, args) -> texts.get("fluid." + key, args);
    }

    /**
     * The rows in two groups (batch 2026-12-07-contents-readings, the owner's "Contents table in two groups"), each under its
     * heading row where it has a row: the oil's, the hydrolysable chloride under the salt; the free water's, its salt and pH
     * whenever they are numbers (0.0 too), its hydrogen chloride, ammonia and caustic only above 0, the pH last. Fixed order and
     * units, the optional rows only above 0, the acid number as mg/g.
     */
    @Test
    void theWholeStreamsRowsReadInTwoGroupsInFixedUnitsTheOptionalRowsOnlyAbove0() {
        assertEquals(List.of(ContentsTable.Row.heading("group.oil"), new ContentsTable.Row("sulfur", "1.50", "wt%"), new ContentsTable.Row("nickel", "15.0", "mg/kg"),
                new ContentsTable.Row("vanadium", "40.0", "mg/kg"), new ContentsTable.Row("asphaltenes", "4.00", "wt%"), new ContentsTable.Row("salt", "150.8", "mg/kg"),
                ContentsTable.Row.heading("group.water"), new ContentsTable.Row("water_salt", "120.0", "mg/kg"), new ContentsTable.Row("water_acid", "99.9", "mg/kg"),
                new ContentsTable.Row("ph", "2.56", "")), ContentsTable.rows(crude()));
        var all = ContentsTable.rows(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, 0.4, 15.2, 0.8, 0.45, 150.8, 1.57, 2700.0, 973.0, 12.0, 5.0, true));
        assertEquals(List.of("group.oil", "sulfur", "nickel", "vanadium", "asphaltenes", "salt", "hydrolysable", "resins", "acid", "fines", "cracked",
                        "group.water", "water_salt", "water_acid", "water_base", "water_caustic", "ph"),
                all.stream().map(ContentsTable.Row::key).toList());
        assertEquals(new ContentsTable.Row("acid", "0.45", "mg/g"), all.get(8), "mg KOH per g, shown as mg/g");
        assertEquals(List.of(new ContentsTable.Row("water_salt", "2700.0", "mg/kg"), new ContentsTable.Row("water_acid", "973.0", "mg/kg"),
                new ContentsTable.Row("water_base", "12.0", "mg/kg"), new ContentsTable.Row("water_caustic", "5.0", "mg/kg"), new ContentsTable.Row("ph", "1.57", "")), all.subList(12, 17));
        assertEquals(2, all.stream().filter(ContentsTable.Row::heading).count(), "two headings");
        // Water alone: its group alone, the salt at 0.0 and the pH shown, the rest hidden at 0.
        assertEquals(List.of(ContentsTable.Row.heading("group.water"), new ContentsTable.Row("water_salt", "0.0", "mg/kg"), new ContentsTable.Row("ph", "7.00", "")),
                ContentsTable.rows(new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, 7.0, 0.0, 0.0, 0.0, 0.0, true)));
        // Oil alone: its group alone.
        var oil = ContentsTable.rows(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, null, null, null, null, null, 150.0, null, null, null, null, null, true));
        assertEquals(ContentsTable.Row.heading("group.oil"), oil.getFirst());
        assertEquals(List.of("group.oil", "sulfur", "nickel", "vanadium", "asphaltenes", "salt"), oil.stream().map(ContentsTable.Row::key).toList());
        assertEquals(List.of(), ContentsTable.rows(null));
        // WP1 (batch 2026-12-04-steam-generation): the hardness, the dissolved salts, the total dissolved solids and the
        // conductivity join the free water's group after its salt, each only above 0; the pH stays last.
        var hard = ContentsTable.rows(new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, 8.32, 0.0, 0.0, 0.0, 0.0, true, List.of(),
                110.0, 110.0, 220.0, 314.3, null, null));
        assertEquals(List.of(ContentsTable.Row.heading("group.water"), new ContentsTable.Row("water_salt", "0.0", "mg/kg"), new ContentsTable.Row("water_hardness", "110.0", "mg/kg"),
                new ContentsTable.Row("water_dissolved_salts", "110.0", "mg/kg"), new ContentsTable.Row("water_tds", "220.0", "mg/kg"),
                new ContentsTable.Row("water_conductivity", "314", "µS/cm"), new ContentsTable.Row("ph", "8.32", "")), hard);
        var none = ContentsTable.rows(new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, 7.0, 0.0, 0.0, 0.0, 0.0, true, List.of(),
                0.0, 0.0, 0.0, 0.0, null, null));
        assertEquals(List.of("group.water", "water_salt", "ph"), none.stream().map(ContentsTable.Row::key).toList(), "pure water: the four hidden at 0");
    }

    /** The oil's bound nitrogen reads under its sulfur, in wt%, 0.00 too (owner, 2026-12-25: "Add the row"); a stock that states none has no such row. */
    @Test
    void theOilsNitrogenReadsUnderItsSulfur() {
        for (double nitrogen : new double[]{.15, 0}) {
            var rows = ContentsTable.rows(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, null, null, null, null, null, 150.0, null, null, null, null, null, true, List.of(),
                    null, null, null, null, nitrogen, 1.804));
            assertEquals(List.of(new ContentsTable.Row("sulfur", "1.50", "wt%"), new ContentsTable.Row("tag.nitrogen", nitrogen > 0 ? "0.15" : "0.00", "wt%"), new ContentsTable.Row("nickel", "15.0", "mg/kg")),
                    rows.subList(1, 4));
            assertEquals(new ContentsTable.Row("hydrogen_carbon", "1.80", ""), rows.getLast(), "the H/C ratio closes the oil's group, a plain number");
        }
        var texts = new HeatControlColumnTest.Recording();
        for (String key : List.of("contents_tag.nitrogen", "contents_tag.nitrogen.hint", "contents_hydrogen_carbon", "contents_hydrogen_carbon.hint")) assertFalse(texts.get(key).isBlank(), key);
        assertFalse(ContentsTable.rows(crude()).stream().anyMatch(r -> r.key().equals("tag.nitrogen")));
    }

    /**
     * A carrier's own rows read each tag on that carrier alone in its row's unit (2.1 % sulfur of the cut, 12 mg/kg nickel),
     * the cracked share with what was paid for; a cut's salt in mg of sodium chloride per kg of the cut, nitrogen in wt%, a tag
     * with no row in mg/kg of the carrier.
     */
    @Test
    void aCarriersRowsReadItsOwnTagsInTheirRowsUnits() {
        var cut = crude().carrier("N-decane");
        // The water: the free water's rows of the whole stream in the table's order, then its other dissolved tags in mg/kg of
        // water; its salt no line of its own.
        assertEquals(List.of(new ContentsTable.Row("water_salt", "120.0", "mg/kg"), new ContentsTable.Row("water_acid", "99.9", "mg/kg"), new ContentsTable.Row("ph", "2.56", ""),
                new ContentsTable.Row("tag.ammonium", "30.0", "mg/kg")), ContentsTable.carrierRows(crude().carrier("Water"), crude()));
        // 4 mg of Cl per kg of the cut is 4 x 58.443 / 35.453 = 6.59 mg of sodium chloride per kg.
        assertEquals(List.of(new ContentsTable.Row("sulfur", "2.10", "wt%"), new ContentsTable.Row("nickel", "12.0", "mg/kg"), new ContentsTable.Row("salt", "6.6", "mg/kg"),
                new ContentsTable.Row("cracked", "0.15", "wt%")), ContentsTable.carrierRows(cut, null));
        // The salt row counts the hydrolysable chloride too: 4 + 1 mg of Cl per kg, 8.24 mg of sodium chloride per kg; the
        // hydrolysable chloride beside it as Cl; nitrogen in wt% first, its row's place under the sulfur.
        var dense = new FluidView.Contents.Carrier("N-decane", List.of(new FluidView.Contents.Tag("salt", 4e-6), new FluidView.Contents.Tag("hydrolysable_chloride", 1e-6),
                new FluidView.Contents.Tag("nitrogen", .0012)), false);
        assertEquals(List.of(new ContentsTable.Row("tag.nitrogen", "0.12", "wt%"), new ContentsTable.Row("salt", "8.2", "mg/kg"), new ContentsTable.Row("hydrolysable", "1.0", "mg/kg")),
                ContentsTable.carrierRows(dense, null));
        // Without the whole stream's contents the water reads its other tags alone; its salt, hydrolysable chloride and caustic
        // are the free water's rows, never lines of their own.
        var water = new FluidView.Contents.Carrier("Water", List.of(new FluidView.Contents.Tag("ammonium", 3e-5), new FluidView.Contents.Tag("salt", 1e-4),
                new FluidView.Contents.Tag("hydrolysable_chloride", 1e-5), new FluidView.Contents.Tag("caustic", 2e-6)), true);
        assertEquals(List.of(new ContentsTable.Row("tag.ammonium", "30.0", "mg/kg")), ContentsTable.carrierRows(water, null));
        assertNull(crude().carrier("Methane"));
        assertEquals("<0.01", ContentsTable.format(.004, 2), "a trace reads below the resolution, not as 0");
        var texts = new HeatControlColumnTest.Recording();
        String hint = ContentsTable.carrierHint(crude(), "N-decane", "Decane", (key, args) -> texts.get(key, args));
        assertEquals(5, hint.split("\n").length, hint);
        assertTrue(hint.split("\n")[1].contains("2.10") && hint.split("\n")[1].contains("wt%"), hint);
        assertNull(ContentsTable.carrierHint(crude(), "Methane", "Methane", (key, args) -> texts.get(key, args)), "a carrier with no tag hovers nothing");
        String waterHint = ContentsTable.carrierHint(crude(), "Water", "Water", (key, args) -> texts.get(key, args));
        assertEquals(5, waterHint.split("\n").length, waterHint);
        assertEquals(Set.of(), texts.missing);
    }

    /**
     * The card: the Contents under the composition at every card width in 7 px steps (no cell cut, the rows below the
     * component table), a component row hovers its carrier's own tags and a Contents row its meaning; a card without
     * contents is the card it was.
     */
    @Test
    void theContentsStandUnderTheCompositionAndEachRowHoversAtEveryWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var stock = new FluidView.State(200_000, 330, 2, .028, new double[]{0, 1, 1}, new double[][]{{0, 4}, {1, 0}, {0, 0}}, SolidInventory.EMPTY, 3);
        var inventory = VesselComposition.inventory(stock, IDS, WEIGHTS);
        var units = new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_HOUR);
        Comparator<String> order = Comparator.comparing(IDS::indexOf);
        var contents = crude();
        var table = ContentsTable.table(contents, tr(texts));
        assertNotNull(table);
        for (int width = 120; width <= 520; width += 7) {
            boolean compact = CompositionCard.compactFor(width);
            var plain = OperationReadouts.vesselCard("inventory", "Inventory", true, inventory, null, units, texts, Function.identity(), order, compact);
            var card = plain.withContents(table, id -> ContentsTable.carrierHint(contents, id, id, tr(texts)), true);
            var bare = CompositionCard.layout(List.of(plain), width, M, compact);
            var layout = CompositionCard.layout(List.of(card), width, M, compact);
            assertTrue(layout.height() > bare.height(), width + ": the Contents add their rows under the card");
            // Folded by default (owner, 2026-12-01: "tags display should be collapsed as default"): the heading alone, which opens them.
            var folded = CompositionCard.layout(List.of(plain.withContents(table, id -> null)), width, M, compact);
            assertTrue(folded.height() > bare.height() && folded.height() < layout.height(), width + ": folded, the heading alone");
            var headingAt = new Rect(0, 0, width, folded.height());
            CompositionCard.Action<String, CompositionPhase> fold = null;
            for (int y = 0; y < folded.height() && fold == null; y++) {
                var action = folded.actionAt(headingAt, 0, width / 2.0, y);
                if (action != null && action.fold()) fold = action;
            }
            assertNotNull(fold, width + ": the folded heading opens the Contents");
            assertEquals("inventory", fold.key());
            for (int y = 0; y < folded.height(); y++)
                assertFalse(texts.get("fluid.contents_sulfur.hint").equals(folded.rowHint(headingAt, 0, width / 2.0, y)), width + ": no row shows folded");
            for (var placed : layout.tables()) assertFalse(placed.cut(M), width + ": a cell cut");
            var viewport = new Rect(0, 0, width, layout.height());
            // Each row's text line answers with its hover: the decane's own tags, the water's, then the Contents rows'.
            var hovers = new java.util.LinkedHashSet<String>();
            for (int y = 0; y < layout.height(); y++) {
                var hint = layout.rowHint(viewport, 0, width / 2.0, y);
                if (hint != null) hovers.add(hint);
            }
            assertTrue(hovers.contains(ContentsTable.carrierHint(contents, "N-decane", "N-decane", tr(texts))), width + ": the decane row hovers its tags");
            assertTrue(hovers.contains(ContentsTable.carrierHint(contents, "Water", "Water", tr(texts))), width + ": the water row hovers its tags");
            assertTrue(hovers.contains(texts.get("fluid.contents_sulfur.hint")), width + ": a Contents row hovers its meaning");
            assertTrue(hovers.contains(texts.get("fluid.contents.hint") + "\n" + texts.get("fluid.contents.fold.hint")), width + ": the Contents heading hovers the table's");
            assertTrue(hovers.contains(texts.get("fluid.contents_group.oil.hint")), width + ": the oil's heading hovers its group's");
            assertTrue(hovers.contains(texts.get("fluid.contents_group.water.hint")), width + ": the free water's heading hovers its group's");
            assertTrue(hovers.contains(texts.get("fluid.contents_water_acid.hint")), width + ": a free water row hovers its meaning");
            assertNull(layout.rowHint(viewport, 0, width / 2.0, 2), width + ": the card's heading has no row hover");
            assertEquals(bare.height(), CompositionCard.layout(List.of(plain.withContents(null, id -> null)), width, M, compact).height(), width + ": none, no change");
        }
        assertEquals(Set.of(), texts.missing);
    }

    /**
     * A sample's frame closes round its Contents, folded or open, and none of its readings lies under the Copy key (owner,
     * 2026-12-31: "this contents part needs to be encircled in stream's case").
     */
    @Test
    void theFrameClosesRoundTheContentsAndNoReadingLiesUnderTheCopyKey() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var stock = new FluidView.State(200_000, 330, 2, .028, new double[]{0, 1, 1}, new double[][]{{0, 4}, {1, 0}, {0, 0}}, SolidInventory.EMPTY, 3);
        var units = new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_HOUR);
        var table = ContentsTable.table(crude(), tr(texts));
        for (int width = 180; width <= 520; width += 7)
            for (boolean open : new boolean[]{false, true}) {
                boolean compact = CompositionCard.compactFor(width);
                var card = OperationReadouts.vesselCard("inventory", "Inventory", false, VesselComposition.inventory(stock, IDS, WEIGHTS), null, units, texts,
                        Function.identity(), Comparator.comparingInt(IDS::indexOf), compact).withContents(table, id -> null, open);
                var layout = CompositionCard.layout(List.of(card), width, M, compact);
                var box = new Rect(0, 0, width, layout.height());
                var drawn = new Framed();
                layout.draw(drawn, box, 0, M, com.wormzjl.icheme.client.gui.common.kit.Skin.PLAIN, null);
                var key = layout.actionAt(box, 0, width - 12, 6);
                assertTrue(key != null && key.copy(), width + ": the Copy key");
                var frame = drawn.outlines.getFirst();
                String at = width + (open ? ", open" : ", folded");
                assertEquals(width, frame.w(), at);
                assertEquals(1, drawn.words.stream().filter(w -> w.text().equals(texts.get("fluid.contents_heading"))).count(), at);
                for (var word : drawn.words) assertTrue(word.at().inside(frame), at + ": " + word.text() + " leaves the frame");
                for (var word : drawn.words) assertTrue(word.at().inside(key.slot()) || !word.at().overlaps(key.slot()), at + ": " + word.text() + " under the Copy key");
            }
    }

    /** The outlines and the texts a card draws. */
    private static final class Framed implements com.wormzjl.icheme.client.gui.common.kit.Canvas {
        private record Word(String text, Rect at) {}

        private final List<Rect> outlines = new java.util.ArrayList<>();
        private final List<Word> words = new java.util.ArrayList<>();

        @Override public Measure measure() { return M; }
        @Override public void text(String text, int x, int y, int argb) { words.add(new Word(text, new Rect(x, y, M.width(text), M.height()))); }
        @Override public void text(String text, float x, float y, float scale, int argb) { throw new AssertionError("the player's font size"); }
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { }
        @Override public void outline(int x, int y, int w, int h, int argb) { outlines.add(new Rect(x, y, w, h)); }
        @Override public void clip(Rect area) { }
        @Override public void unclip() { }
    }

    /**
     * A group's heading row is the table's group row: its name in the heading's colour on no band, the bands counted again
     * after it (the first row of each group bare, the second on a band), its value and unit cells empty and taking no line,
     * also where the table stacks; no cell cut at any card width.
     */
    @Test
    void aGroupsHeadingIsAGroupRowOnNoBand() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var table = ContentsTable.table(crude(), tr(texts));
        assertNotNull(table);
        int stacked = 0;
        for (int width = 120; width <= 520; width += 7) {
            var placed = table.place(width, M);
            assertFalse(placed.cut(M), width + ": a cell cut");
            // Rows: 0 the heading, 1 Oil, 2-6 the oil's five, 7 Free water, 8-10 the water's three.
            for (int row : new int[]{1, 7}) {
                assertTrue(placed.group(row), width + ": row " + row + " a group row");
                assertFalse(placed.banded(row), width + ": row " + row + " on no band");
            }
            assertFalse(placed.group(0) || placed.group(2) || placed.group(8), width + ": the heading and the entries no group rows");
            assertFalse(placed.banded(0), width + ": the heading on no band");
            assertFalse(placed.banded(2) || placed.banded(8), width + ": a group's first row bare");
            assertTrue(placed.banded(3) && placed.banded(9), width + ": a group's second row on a band");
            // A group row takes its name's line alone, also where the table stacks its rows (name, then value and unit).
            assertEquals(CompositionTable.PITCH, placed.rowHeight(1), width + ": Oil one line");
            assertEquals(CompositionTable.PITCH, placed.rowHeight(7), width + ": Free water one line");
            if (placed.rowHeight(2) > CompositionTable.PITCH) stacked++;
        }
        assertTrue(stacked > 0, "the narrowest widths stack the rows, the group rows checked there too");
        assertEquals(Set.of(), texts.missing);
    }

    /** The carriers and the free water's rows cross the wire in the view's JSON; a view written before them reads none. */
    @Test
    void theCarriersRoundTripTheViewsJsonAndAnOlderViewReadsNone() {
        var gson = new Gson();
        var view = crude();
        assertEquals(view, gson.fromJson(gson.toJson(view), FluidView.Contents.class));
        var older = gson.toJson(new FluidView.Contents(1.5, null, null, null, null, null, null, null, null, null, null, null, null, null, null, true)).replace(",\"carriers\":[]", "");
        assertFalse(older.contains("carriers"), older);
        assertFalse(older.contains("water"), older);
        var read = gson.fromJson(older, FluidView.Contents.class);
        assertEquals(List.of(), read.carriers());
        assertNull(read.waterSalt());
        assertNull(read.waterAcid());
    }

    /** The copy carries the carriers' tags: per component id, kg of each tag per kg of it; the JSON names the tag, its compound and the ratio. */
    @Test
    void theCopyCarriesTheTagsPerCarrier() {
        var stock = new FluidView.State(200_000, 330, 2, .028, new double[]{0, 1, 1}, new double[][]{{0, 4}, {1, 0}, {0, 0}}, SolidInventory.EMPTY, 3);
        var sample = VesselComposition.inventory(stock, IDS, WEIGHTS);
        var held = SheetClipboard.vesselComposition("V-101 · Inventory", sample, crude());
        assertEquals(Map.of("sulfur", .021, "nickel", 1.2e-5, "salt", 4e-6, "cracked", .001, "cracked_paid", .0005), held.tags().get("N-decane"));
        assertEquals(Map.of("ammonium", 3e-5, "salt", 7.3e-5), held.tags().get("Water"));
        assertEquals(Map.of(), SheetClipboard.vesselComposition("V-101", sample, null).tags());
        var json = com.google.gson.JsonParser.parseString(SheetClipboard.vesselCompositionJson("V-101", sample, Comparator.comparing(IDS::indexOf), crude())).getAsJsonObject();
        var tags = json.getAsJsonArray("tags");
        assertEquals(7, tags.size());
        var first = tags.get(0).getAsJsonObject();
        assertEquals("Water", first.get("compound").getAsString(), "in the component order");
        assertEquals("ammonium", first.get("tag").getAsString());
        assertEquals(3e-5, first.get("kg_per_kg").getAsDouble(), 0);
        assertFalse(com.google.gson.JsonParser.parseString(SheetClipboard.vesselCompositionJson("V-101", sample, Comparator.comparing(IDS::indexOf), null)).getAsJsonObject().has("tags"));
    }

    /**
     * A card's JSON reads back as the card's own copy (owner 2026-11-28, option A: a feed's Paste reads it): in proportion, with
     * its conditions and tags, for a tank's inventory, a stream and a stream with nothing in it (no mole fractions written).
     */
    @Test
    void aCardsJsonReadsBackAsTheCardsCopy() {
        var stock = new FluidView.State(200_000, 330, 2, .028, new double[]{0, 1, 1}, new double[][]{{0, 4}, {1, 0}, {0, 0}}, SolidInventory.EMPTY, 3);
        var samples = List.of(VesselComposition.inventory(stock, IDS, WEIGHTS), VesselComposition.stream(new double[][]{{0, 4}, {1, 0}, {0, 0}}, 330.0, 2e5, IDS, WEIGHTS),
                VesselComposition.stream(new double[][]{{0, 0}, {0, 0}, {0, 0}}, 330.0, 2e5, IDS, WEIGHTS));
        for (var sample : samples) {
            var held = SheetClipboard.vesselComposition("V-101", sample, crude());
            var read = SheetClipboard.read(SheetClipboard.vesselCompositionJson("V-101", sample, Comparator.comparing(IDS::indexOf), crude()), "x");
            String what = sample.kind() + " of " + sample.whole().moles() + " mol";
            assertFalse(read.refused(), what);
            assertEquals("V-101", read.held().source(), what);
            double total = held == null ? 0 : held.amounts().values().stream().mapToDouble(Double::doubleValue).sum();
            double readTotal = read.held().amounts().values().stream().mapToDouble(Double::doubleValue).sum();
            for (var id : IDS) {
                double expected = total == 0 ? 0 : held.amounts().getOrDefault(id, 0.0) / total;
                double got = readTotal == 0 ? 0 : read.held().amounts().getOrDefault(id, 0.0) / readTotal;
                assertEquals(expected, got, 1e-12, what + ": " + id);
            }
            assertEquals(sample.temperature(), read.held().temperature(), what);
            assertEquals(sample.pressure(), read.held().pressure(), what);
            assertEquals(SheetClipboard.tags(crude()), read.held().tags(), what);
        }
    }

    @Test
    void theTableNamesNoMinecraftClass() throws Exception {
        var source = Files.readString(Path.of("src/main/java/com/wormzjl/icheme/client/gui/common/ContentsTable.java"));
        for (var word : List.of("net.minecraft", "com.mojang", "gui.screens", "FluidNetwork")) assertFalse(source.contains(word), word);
    }
}
