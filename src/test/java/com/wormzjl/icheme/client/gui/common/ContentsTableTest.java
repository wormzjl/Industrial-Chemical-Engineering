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

    /** The medium crude with free water, its heavy cut carrying sulfur, nickel, salt and the cracked shares, the water its ammonium. */
    private static FluidView.Contents crude() {
        return new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 0.0, null, null, null, null, 150.8, 2.56, true).withCarriers(List.of(
                new FluidView.Contents.Carrier("N-decane", List.of(new FluidView.Contents.Tag("sulfur", .021), new FluidView.Contents.Tag("nickel", 1.2e-5),
                        new FluidView.Contents.Tag("salt", 4e-6), new FluidView.Contents.Tag("cracked", .001), new FluidView.Contents.Tag("cracked_paid", .0005))),
                new FluidView.Contents.Carrier("Water", List.of(new FluidView.Contents.Tag("ammonium", 3e-5)), true)));
    }

    private static BiFunction<String, Object[], String> tr(HeatControlColumnTest.Recording texts) {
        return (key, args) -> texts.get("fluid." + key, args);
    }

    /** The rows as the vessel's Contents table had them, the hydrolysable chloride under the salt and the pH last: fixed order and units, the optional rows only above 0, the acid number as mg/g. */
    @Test
    void theWholeStreamsRowsReadInFixedUnitsTheOptionalRowsOnlyAbove0() {
        assertEquals(List.of(new ContentsTable.Row("sulfur", "1.50", "wt%"), new ContentsTable.Row("nickel", "15.0", "mg/kg"), new ContentsTable.Row("vanadium", "40.0", "mg/kg"),
                new ContentsTable.Row("asphaltenes", "4.00", "wt%"), new ContentsTable.Row("salt", "150.8", "mg/kg"), new ContentsTable.Row("ph", "2.56", "")), ContentsTable.rows(crude()));
        var all = ContentsTable.rows(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, 0.4, 15.2, 0.8, 0.45, 150.8, 2.56, true));
        assertEquals(List.of("sulfur", "nickel", "vanadium", "asphaltenes", "salt", "hydrolysable", "resins", "acid", "fines", "cracked", "ph"),
                all.stream().map(ContentsTable.Row::key).toList());
        assertEquals(new ContentsTable.Row("acid", "0.45", "mg/g"), all.get(7), "mg KOH per g, shown as mg/g");
        assertEquals(List.of(new ContentsTable.Row("ph", "7.00", "")), ContentsTable.rows(new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, 7.0, true)));
        assertEquals(List.of(), ContentsTable.rows(null));
    }

    /**
     * A carrier's own rows read each tag on that carrier alone in its row's unit (2.1 % sulfur of the cut, 12 mg/kg nickel),
     * the cracked share with what was paid for; a cut's salt in mg of sodium chloride per kg of the cut, nitrogen in wt%, a tag
     * with no row in mg/kg of the carrier.
     */
    @Test
    void aCarriersRowsReadItsOwnTagsInTheirRowsUnits() {
        var cut = crude().carrier("N-decane");
        assertEquals(List.of(new ContentsTable.Row("ph", "2.56", ""), new ContentsTable.Row("tag.ammonium", "30.0", "mg/kg")), ContentsTable.carrierRows(crude().carrier("Water"), crude().ph()));
        // 4 mg of Cl per kg of the cut is 4 x 58.443 / 35.453 = 6.59 mg of sodium chloride per kg.
        assertEquals(List.of(new ContentsTable.Row("sulfur", "2.10", "wt%"), new ContentsTable.Row("nickel", "12.0", "mg/kg"), new ContentsTable.Row("salt", "6.6", "mg/kg"),
                new ContentsTable.Row("cracked", "0.15", "wt%")), ContentsTable.carrierRows(cut, null));
        // The salt row counts the hydrolysable chloride too: 4 + 1 mg of Cl per kg, 8.24 mg of sodium chloride per kg; the
        // hydrolysable chloride beside it as Cl; nitrogen in wt% after the rows.
        var dense = new FluidView.Contents.Carrier("N-decane", List.of(new FluidView.Contents.Tag("salt", 4e-6), new FluidView.Contents.Tag("hydrolysable_chloride", 1e-6),
                new FluidView.Contents.Tag("nitrogen", .0012)), false);
        assertEquals(List.of(new ContentsTable.Row("salt", "8.2", "mg/kg"), new ContentsTable.Row("hydrolysable", "1.0", "mg/kg"), new ContentsTable.Row("tag.nitrogen", "0.12", "wt%")),
                ContentsTable.carrierRows(dense, null));
        // The water: the free water's pH first, its dissolved tags in mg/kg of water.
        var water = new FluidView.Contents.Carrier("Water", List.of(new FluidView.Contents.Tag("ammonium", 3e-5), new FluidView.Contents.Tag("salt", 1e-4)), true);
        assertEquals(List.of(new ContentsTable.Row("ph", "2.56", ""), new ContentsTable.Row("tag.salt", "100.0", "mg/kg"), new ContentsTable.Row("tag.ammonium", "30.0", "mg/kg")),
                ContentsTable.carrierRows(water, 2.56));
        assertNull(crude().carrier("Methane"));
        assertEquals("<0.01", ContentsTable.format(.004, 2), "a trace reads below the resolution, not as 0");
        var texts = new HeatControlColumnTest.Recording();
        String hint = ContentsTable.carrierHint(crude(), "N-decane", "Decane", (key, args) -> texts.get(key, args));
        assertEquals(5, hint.split("\n").length, hint);
        assertTrue(hint.split("\n")[1].contains("2.10") && hint.split("\n")[1].contains("wt%"), hint);
        assertNull(ContentsTable.carrierHint(crude(), "Methane", "Methane", (key, args) -> texts.get(key, args)), "a carrier with no tag hovers nothing");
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
            assertNull(layout.rowHint(viewport, 0, width / 2.0, 2), width + ": the card's heading has no row hover");
            assertEquals(bare.height(), CompositionCard.layout(List.of(plain.withContents(null, id -> null)), width, M, compact).height(), width + ": none, no change");
        }
        assertEquals(Set.of(), texts.missing);
    }

    /** The carriers cross the wire in the view's JSON; a view written before them reads none. */
    @Test
    void theCarriersRoundTripTheViewsJsonAndAnOlderViewReadsNone() {
        var gson = new Gson();
        var view = crude();
        assertEquals(view, gson.fromJson(gson.toJson(view), FluidView.Contents.class));
        var older = gson.toJson(new FluidView.Contents(1.5, null, null, null, null, null, null, null, null, null, null, true)).replace(",\"carriers\":[]", "");
        assertFalse(older.contains("carriers"), older);
        assertEquals(List.of(), gson.fromJson(older, FluidView.Contents.class).carriers());
    }

    /** The copy carries the carriers' tags: per component id, kg of each tag per kg of it; the JSON names the tag, its compound and the ratio. */
    @Test
    void theCopyCarriesTheTagsPerCarrier() {
        var stock = new FluidView.State(200_000, 330, 2, .028, new double[]{0, 1, 1}, new double[][]{{0, 4}, {1, 0}, {0, 0}}, SolidInventory.EMPTY, 3);
        var sample = VesselComposition.inventory(stock, IDS, WEIGHTS);
        var held = SheetClipboard.vesselComposition("V-101 · Inventory", sample, crude());
        assertEquals(Map.of("sulfur", .021, "nickel", 1.2e-5, "salt", 4e-6, "cracked", .001, "cracked_paid", .0005), held.tags().get("N-decane"));
        assertEquals(Map.of("ammonium", 3e-5), held.tags().get("Water"));
        assertEquals(Map.of(), SheetClipboard.vesselComposition("V-101", sample, null).tags());
        var json = com.google.gson.JsonParser.parseString(SheetClipboard.vesselCompositionJson("V-101", sample, Comparator.comparing(IDS::indexOf), crude())).getAsJsonObject();
        var tags = json.getAsJsonArray("tags");
        assertEquals(6, tags.size());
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
