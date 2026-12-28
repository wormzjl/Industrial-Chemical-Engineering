package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRuns;
import com.wormzjl.icheme.science.flowsheet.SheetReactions;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy;
import com.wormzjl.icheme.science.integrity.Mechanism;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The simulator's pages show a crude, its contents and the column's attack (batch 2026-11-16-solute-reaction-system, WP8e,
 * the owner's picks A for all four): the feed's Crude group (1A), a stream's Contents key (2A), the Materials tab's pH in the
 * mechanism cell (3A) and a reacting unit's Reactions group (4A), on the sample crude unit with the medium crude's contents.
 */
final class CrudePagesTest {
    /** The sample with its crude feed stating the bundled medium crude's chloride: 91 mg/kg, 0.1667 of it hydrolysable (the `salt` and `hydrolysable_chloride` targets, as Cl). */
    static Flowsheet crudeSample() {
        var sheet = SheetFixture.sample();
        var streams = new ArrayList<Flowsheet.Stream>();
        for (var s : sheet.streams()) {
            if (s.id().equals("CRUDE")) {
                var f = s.feed();
                var crude = new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667));
                s = new Flowsheet.Stream(s.id(), s.name(), s.from(), s.to(), new Flowsheet.Feed(f.temperature(), f.pressure(), f.amounts(), f.solids(), f.unknown(), crude), s.route(), s.unknown());
            }
            streams.add(s);
        }
        return new Flowsheet(sheet.basis(), sheet.units(), streams, sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    private record Solved(Flowsheet sheet, FlowsheetRun run) {
        SheetContext context(SheetFixture.Texts texts) {
            var editor = SheetFixture.editor(sheet);
            return new SheetContext(editor, new SheetState(editor.sheet(), sheet, run, 1.2, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, List.of());
        }
    }

    private static final class Samples {
        static final Solved CRUDE = solve(crudeSample());
        static final Solved PLAIN = solve(SheetFixture.plainSample());

        private static Solved solve(Flowsheet sheet) {
            var run = FlowsheetRuns.run(sheet, SheetFixture.CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
            return new Solved(sheet, run);
        }
    }

    private static Column.Group group(Door door, String title) {
        for (var column : door.columns()) for (var row : column) if (row instanceof Column.Group g && g.title().equals(title)) return g;
        return null;
    }

    private static double[] moles(Flowsheet.Feed feed) {
        var axis = SheetFixture.FLUIDS.axis();
        var out = new double[axis.size()];
        for (var e : feed.amounts().entrySet()) out[axis.indexOf(e.getKey())] = e.getValue();
        return out;
    }

    /** 1A: the feed's Crude group, an LCD entry per whole-crude value, each the vessel page's reading of the feed's tags. */
    @Test void theFeedsCrudeGroupShowsTheWholeCrudesValues() {
        var texts = new SheetFixture.Texts();
        var x = Samples.CRUDE.context(texts);
        var door = StreamDoors.door(x, "CRUDE", new Door.View());
        var crude = group(door, "Crude");
        assertNotNull(crude, "the feed's door has its Crude group");
        var fields = crude.rows().stream().filter(r -> r instanceof Column.Field).map(r -> (Column.Field) r).toList();
        assertEquals(List.of("crude/sulfur", "crude/nickel", "crude/vanadium", "crude/asphaltenes", "crude/salt", "crude/hydrolysable_chloride", "crude/acid"),
                fields.stream().map(Column.Field::key).toList());
        var line = new StringBuilder("WP8E_CRUDE");
        for (var f : fields) {
            assertFalse(door.values().get(f.key()).isEmpty(), f.key() + " has a value");
            line.append(String.format(Locale.ROOT, " %s %s %s;", f.key(), door.values().get(f.key()), f.unit()));
        }
        System.out.println(line);
        // The hydrolysable chloride is the file's target, 91 mg/kg x 0.1667, as Cl.
        assertEquals("15.2", door.values().get("crude/hydrolysable_chloride"));
        // Salt is the Contents' salt of both chloride tags, as sodium chloride: 150.0 mg/kg for the bundled medium crude (125.0
        // of it the salt tag's; 45.7 and 38.1 PTB before the owner's metric units).
        assertEquals("150.0", door.values().get("crude/salt"));
        // Typing that 150.0 writes back the same two tags: the salt target to the shown digits, the hydrolysable target held.
        var axis = StreamContents.axis(SheetFixture.FLUIDS.model());
        var feed = Samples.CRUDE.sheet().streams().stream().filter(s -> s.id().equals("CRUDE")).findFirst().orElseThrow().feed();
        var salt = CrudeEntries.entries(axis).stream().filter(e -> e.name().equals("salt")).findFirst().orElseThrow();
        var typed = CrudeEntries.typed(axis, SheetFixture.FLUIDS.axis(), feed.crude(), moles(feed), salt, 150.0);
        assertEquals("mg/kg", salt.unit());
        assertEquals(91e-6 * (1 - .1667), typed.targets().get("salt"), .04e-6, "the salt target, to the 0.1 mg/kg of sodium chloride shown (0.03 mg of Cl per kg)");
        assertEquals(91e-6 * .1667, typed.targets().get("hydrolysable_chloride"), 0, "the hydrolysable target held");
        SimulatorColumnsTest.assertDoorFits(texts.measure, door, "the crude feed's door");
        // A feed that states no crude: a key that states one, and no entry.
        var plain = StreamDoors.door(Samples.PLAIN.context(texts), "CRUDE", new Door.View());
        var none = group(plain, "Crude");
        assertNotNull(none);
        assertTrue(none.rows().stream().noneMatch(r -> r instanceof Column.Field));
        assertTrue(none.rows().stream().anyMatch(r -> r instanceof Column.Buttons b && b.buttons().stream().anyMatch(k -> k.key().equals("crude/state"))));
        SimulatorColumnsTest.assertDoorFits(texts.measure, plain, "the plain feed's door");
        assertEquals(Set.of(), texts.missing);
    }

    /** 1A: a typed value comes back to the shown digits; the file keeps a factor or a target; a later change of the cuts keeps it and moves the value. */
    @Test void aTypedValueRoundTripsAndTheFactorStaysWhenTheCutsChange() {
        var axis = StreamContents.axis(SheetFixture.FLUIDS.model());
        assertNotNull(axis);
        var feed = Samples.CRUDE.sheet().streams().stream().filter(s -> s.id().equals("CRUDE")).findFirst().orElseThrow().feed();
        var moles = moles(feed);
        for (var e : CrudeEntries.entries(axis)) {
            double shown = CrudeEntries.value(CrudeEntries.reading(axis, SheetFixture.FLUIDS.axis(), feed.crude(), moles), e);
            for (double factor : new double[]{1.5, .4}) {
                double wanted = Double.parseDouble(SheetUnits.number(e.digits(), shown * factor));
                boolean even = axis.tags().tags().get(axis.tags().indexOf(e.tag())).distribution() == com.wormzjl.icheme.science.solute.TagKind.Distribution.HOLDUP;
                double floor = CrudeEntries.value(CrudeEntries.reading(axis, SheetFixture.FLUIDS.axis(), CrudeEntries.with(feed.crude(), e.tag(), even, 0), moles), e);
                var next = CrudeEntries.typed(axis, SheetFixture.FLUIDS.axis(), feed.crude(), moles, e, wanted);
                if (wanted < floor) {
                    // Salt counts the hydrolysable chloride's chlorine too: under what that gives, the salt's target is 0.
                    System.out.printf(Locale.ROOT, "WP8E_TYPED %s %s under its floor %.2f: set 0%n", e.tag(), SheetUnits.number(e.digits(), wanted), floor);
                    assertEquals(0, even ? next.targets().get(e.tag()) : next.factors().get(e.tag()), 0, e.tag());
                    continue;
                }
                String back = SheetUnits.number(e.digits(), CrudeEntries.value(CrudeEntries.reading(axis, SheetFixture.FLUIDS.axis(), next, moles), e));
                System.out.printf(Locale.ROOT, "WP8E_TYPED %s %s -> %s (factors %s, targets %s)%n", e.tag(), SheetUnits.number(e.digits(), wanted), back, next.factors(), next.targets());
                assertEquals(SheetUnits.number(e.digits(), wanted), back, e.tag() + " typed " + wanted);
                boolean target = axis.tags().tags().get(axis.tags().indexOf(e.tag())).distribution() == com.wormzjl.icheme.science.solute.TagKind.Distribution.HOLDUP;
                assertTrue(target ? next.targets().containsKey(e.tag()) : next.factors().containsKey(e.tag()), e.tag() + ": a factor for a profile tag, a target for an even tag");
            }
        }
        // The cuts change: twice the heaviest component's share. The sulfur factor stays; its whole-crude value moves.
        var sulfur = CrudeEntries.entries(axis).getFirst();
        var typed = CrudeEntries.typed(axis, SheetFixture.FLUIDS.axis(), feed.crude(), moles, sulfur, 2.5);
        var heavier = moles.clone();
        int heaviest = 0;
        for (int c = 0; c < heavier.length - 1; c++) if (heavier[c] > 0) heaviest = c;
        heavier[heaviest] *= 2;
        double before = CrudeEntries.value(CrudeEntries.reading(axis, SheetFixture.FLUIDS.axis(), typed, moles), sulfur), after = CrudeEntries.value(CrudeEntries.reading(axis, SheetFixture.FLUIDS.axis(), typed, heavier), sulfur);
        System.out.printf(Locale.ROOT, "WP8E_CUTS sulfur factor %.6f: %.4f wt%% on the feed's cuts, %.4f with twice its heaviest%n", typed.factors().get("sulfur"), before, after);
        assertEquals("2.50", SheetUnits.number(2, before));
        assertNotEquals(before, after, "the whole-crude value moves with the cuts; the factor is what the file keeps");
    }

    /**
     * The owner's 2026-11-22 pick: a stream that states its contents shows them under its composition, after its component
     * rows under a Contents heading, and a cut's row hovers its own tags; the phase keys stay four. A stream that states
     * none shows no Contents.
     */
    @Test void aStreamWithContentsShowsThemUnderItsComposition() {
        var texts = new SheetFixture.Texts();
        for (var id : List.of("RESIDUE", "WATER")) {
            var x = Samples.CRUDE.context(texts);
            var stream = x.editor().stream(id);
            var door = StreamDoors.door(x, id, new Door.View());
            var keys = door.glass().slots(new com.wormzjl.icheme.client.gui.common.kit.Rect(0, 0, 400, 200)).stream().map(Door.Slot::key).toList();
            assertEquals(List.of("phase/0", "phase/1", "phase/2", "phase/3"), keys, id + ": the phase keys alone");
            for (int phase = 0; phase < 4; phase++) {
                var rows = StreamDoors.rows(x, stream, phase);
                int heading = rows.cells().stream().map(r -> r[0]).toList().indexOf(texts.get("fluid.contents_heading"));
                assertTrue(heading > 0 && rows.headings().contains(heading), id + " phase " + phase + ": a Contents heading under the table");
                assertTrue(rows.cells().size() > heading + 1, id + ": its rows");
            }
            var contents = StreamContents.contents(SheetFixture.FLUIDS.model(), Samples.CRUDE.run().streams().get(id));
            // The residue's cuts carry its tags; the sour water's pH is its acid compound's, no tag on the water itself.
            if (id.equals("RESIDUE")) assertFalse(contents.carriers().isEmpty(), id + ": its carriers' own tags");
            System.out.println("CONTENTS_DISPLAY " + id + " " + com.wormzjl.icheme.client.gui.common.ContentsTable.rows(contents) + " carriers " + contents.carriers().size());
            var plain = Samples.PLAIN.context(texts);
            var none = StreamDoors.rows(plain, plain.editor().stream(id), 0);
            assertFalse(none.cells().stream().anyMatch(r -> r[0].equals(texts.get("fluid.contents_heading"))), id + " without tags: no Contents");
        }
        // The residue's heaviest cut hovers its own sulfur, as the whole residue's sulfur row names it.
        var x = Samples.CRUDE.context(texts);
        var rows = StreamDoors.rows(x, x.editor().stream("RESIDUE"), 0);
        var hints = rows.hints().stream().filter(h -> h.contains(texts.get("fluid.contents_sulfur"))).toList();
        assertFalse(hints.isEmpty(), "a cut's own sulfur");
        var placed = rows.place(400, SheetFixture.M);
        int y = placed.top(1);
        assertEquals(rows.hints().get(1).isEmpty() ? null : rows.hints().get(1), placed.hintAt(y), "the first component row's hover at its height");
        var water = StreamContents.contents(SheetFixture.FLUIDS.model(), Samples.CRUDE.run().streams().get("WATER"));
        assertTrue(com.wormzjl.icheme.client.gui.common.ContentsTable.rows(water).stream().anyMatch(r -> r.key().equals("ph")), "the sour water's pH");
        // A draw reads the number the run left with the stream; it solves no water.
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = true;
        try {
            for (int phase = 0; phase < 4; phase++) StreamDoors.rows(x, x.editor().stream("WATER"), phase);
            ResultsPage.contentsRows(x, List.of(Samples.CRUDE.run().streams().get("WATER"), Samples.CRUDE.run().streams().get("RESIDUE")));
            assertEquals(0, com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.waterReadings.sum() + com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.speciations.sum(), "a draw solves nothing");
        } finally {
            com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = false;
        }
        assertEquals(Set.of(), texts.missing);
    }

    /**
     * Paste A (the main thread, 2026-11-22): a copied stream's tags paste into a sheet feed exactly, each tag stated per carrier
     * on the crude ({@code Flowsheet.Crude#carriers}); the feed's run gives each carrier the copied kg per kg, and the whole
     * crude's values are the copied stream's. A typed value scales a stated tag's carriers by one ratio, the split kept; 0
     * clears them. A stated carrier the feed does not hold adds nothing and is named on the door; a tag stated and given a
     * factor too refuses the feed with its name.
     */
    @Test void aPastedStreamStatesItsTagsPerCarrierExactly() {
        var texts = new SheetFixture.Texts();
        var model = SheetFixture.FLUIDS.model();
        var names = SheetFixture.FLUIDS.axis();
        var residue = Samples.CRUDE.run().streams().get("RESIDUE");
        var contents = StreamContents.contents(model, residue);
        var amounts = new LinkedHashMap<String, Double>();
        var held = residue.amounts();
        for (int c = 0; c < held.length; c++) if (held[c] > 0) amounts.put(names.get(c), held[c]);
        var copy = new SheetClipboard.Held("RESIDUE", amounts, residue.temperature(), residue.pressure(), null).withTags(SheetClipboard.tags(contents));
        var x = Samples.CRUDE.context(texts);
        var feed = x.editor().stream("CRUDE").feed();
        var pasted = SheetClipboard.paste(copy, feed, names, false).feed();
        var crude = pasted.crude();
        assertNotNull(crude, "the paste states a crude");
        assertEquals("RESIDUE", crude.label(), "labelled by the copy's source");
        assertTrue(crude.factors().isEmpty() && crude.targets().isEmpty(), "no factor and no target beside the stated tags");
        var tagModel = StreamContents.axis(model).tags();
        var moles = moles(pasted);
        var tags = SheetTags.crude(tagModel, names, crude, moles);
        int checked = 0;
        for (var carrier : contents.carriers()) {
            int c = names.indexOf(carrier.component());
            for (var tag : carrier.tags()) {
                double kgPerKg = tags.get(tagModel.indexOf(tag.id()), c) / (moles[c] * tagModel.molarMassAt(c));
                assertEquals(tag.kgPerKg(), kgPerKg, 1e-12 * tag.kgPerKg(), carrier.component() + " " + tag.id());
                checked++;
            }
        }
        assertTrue(checked > 0, "the residue's carriers carry tags");
        // The re-spread: the residue's salt stands on every cut in the ratio of its holdup weight, a trace cut's too, none above the cap.
        double first = Double.NaN;
        var shown = new StringBuilder();
        for (var carrier : contents.carriers()) {
            double salt = carrier.kgPerKg("salt");
            if (!(salt > 0) || carrier.component().equals("Water")) continue;
            assertTrue(salt <= .05, carrier.component() + " salt " + salt + " kg/kg: at or below the cap");
            double perWeight = salt / tagModel.holdupAt(names.indexOf(carrier.component()));
            if (Double.isNaN(first)) first = perWeight;
            assertEquals(first, perWeight, 1e-9 * first, carrier.component() + ": the same salt per kg and weight as every cut");
            if (shown.length() < 400) shown.append(String.format(Locale.ROOT, " %s=%.6g", carrier.component(), salt));
        }
        assertFalse(Double.isNaN(first), "the residue's cuts carry salt");
        System.out.println("PASTE_EVEN RESIDUE salt kg/kg" + shown);
        var axis = StreamContents.axis(model);
        var reading = CrudeEntries.reading(axis, names, crude, moles);
        assertEquals(contents.sulfur(), reading.sulfur(), 1e-9 * contents.sulfur(), "the whole crude's sulfur is the copied stream's");
        assertEquals(contents.nickel(), reading.nickel(), 1e-9 * contents.nickel(), "and its nickel");
        System.out.printf(Locale.ROOT, "PASTE_A RESIDUE %d tags on %d carriers: sulfur %.4f wt%%, nickel %.2f mg/kg, salt %.3f mg NaCl/kg%n",
                crude.carriers().size(), contents.carriers().size(), reading.sulfur(), reading.nickel(), reading.salt());
        // A typed value scales the stated sulfur by one ratio: each carrier's sulfur moves by the same factor; 0 clears it.
        var sulfur = CrudeEntries.entries(axis).getFirst();
        double wanted = Double.parseDouble(SheetUnits.number(2, 1.5 * reading.sulfur()));
        var typed = CrudeEntries.typed(axis, names, crude, moles, sulfur, wanted);
        assertEquals(SheetUnits.number(2, wanted), SheetUnits.number(2, CrudeEntries.value(CrudeEntries.reading(axis, names, typed, moles), sulfur)));
        assertFalse(typed.factors().containsKey("sulfur"), "no factor beside the stated sulfur");
        double ratio = Double.NaN;
        for (var on : crude.carriers().get("sulfur").entrySet()) {
            double r = typed.carriers().get("sulfur").get(on.getKey()) / on.getValue();
            if (Double.isNaN(ratio)) ratio = r;
            assertEquals(ratio, r, 1e-12 * ratio, on.getKey() + ": one ratio on every carrier");
        }
        var cleared = CrudeEntries.typed(axis, names, crude, moles, sulfur, 0);
        assertEquals(Map.of(), cleared.carriers().get("sulfur"), "0 clears the stated sulfur");
        assertEquals(0, CrudeEntries.value(CrudeEntries.reading(axis, names, cleared, moles), sulfur), 0);
        // The door names the stated tags; a stated carrier the feed does not hold adds nothing and is named.
        var editor = x.editor();
        editor.setFeed("CRUDE", pasted, "paste");
        var door = StreamDoors.door(x, "CRUDE", new Door.View());
        var group = group(door, "Crude");
        assertTrue(group.rows().stream().anyMatch(r -> r instanceof Column.Paragraph p && p.text().equals(texts.get("flowsheet.door.crude.carriers", crude.carriers().size()))
                && texts.get("flowsheet.door.crude.carriers.hint").equals(p.hint())), "the stated tags counted, the sentence in the hover");
        SimulatorColumnsTest.assertDoorFits(texts.measure, door, "the pasted feed's door");
        // The residue holds a trace of every cut: a feed without its lightest cut has one stated cut it does not hold.
        var absent = names.stream().filter(n -> moles[names.indexOf(n)] > 0 && tagModel.carriesAt(tagModel.indexOf("sulfur"), names.indexOf(n))).findFirst().orElseThrow();
        var fewer = moles.clone();
        fewer[names.indexOf(absent)] = 0;
        var more = new LinkedHashMap<>(crude.carriers());
        var row = new LinkedHashMap<>(more.get("sulfur"));
        row.put(absent, .01);
        more.put("sulfur", row);
        var wider = new Flowsheet.Crude(crude.label(), Map.of(), new com.google.gson.JsonObject(), Map.of(), more);
        assertEquals(0, SheetTags.crude(tagModel, names, wider, fewer).get(tagModel.indexOf("sulfur"), names.indexOf(absent)), 0, "adds nothing");
        var lines = StreamDoors.statedLines(x, wider, fewer);
        assertEquals(List.of(texts.get("flowsheet.door.crude.carriers", more.size()), texts.get("flowsheet.door.crude.carriers_absent", 1)), lines.stream().map(Column.Paragraph::text).toList());
        assertEquals(texts.get("flowsheet.door.crude.carriers_absent.hint", SheetFixture.FLUIDS.names().apply(absent)), lines.get(1).hint(), "the hover names it");
        var twice = new Flowsheet.Crude(crude.label(), Map.of("sulfur", 2.0), new com.google.gson.JsonObject(), Map.of(), crude.carriers());
        var refused = assertThrows(com.wormzjl.icheme.science.flowsheet.FlowsheetFailure.class, () -> SheetTags.crude(tagModel, names, twice, moles));
        assertEquals("crude.twice", refused.key());
        assertEquals(List.of("sulfur"), refused.arguments());
        assertEquals(Set.of(), texts.missing);
    }

    /** 3A: the mechanism cell carries the pH where the governing stream or spot is wet. */
    @Test void theMechanismCellCarriesThePhWhereWet() {
        var texts = new SheetFixture.Texts();
        var x = Samples.PLAIN.context(texts);
        assertEquals("Acid chloride, pH 0.9", MaterialsPage.attack(x, new SheetMetallurgy.Rated(Metallurgy.CARBON_STEEL, Mechanism.ACID_CHLORIDE, 14.36, 100, Lamp.RED, true, .941)));
        assertEquals("Sulfidation", MaterialsPage.attack(x, new SheetMetallurgy.Rated(Metallurgy.CARBON_STEEL, Mechanism.SULFIDATION, 1.67, 100, Lamp.RED, false, Double.NaN)));
        assertEquals("Acid chloride", MaterialsPage.attack(x, new SheetMetallurgy.Rated(Metallurgy.CARBON_STEEL, Mechanism.ACID_CHLORIDE, 4.2, 100, Lamp.RED, true, Double.NaN)));
        assertEquals(MaterialsPage.mechanism(x, null), MaterialsPage.attack(x, new SheetMetallurgy.Rated(Metallurgy.CARBON_STEEL, null, 0, Double.POSITIVE_INFINITY, Lamp.GREEN, true, 7)));
        assertEquals(Set.of(), texts.missing);
    }

    /** 4A: the Reactions group's rows from a unit's readings, and on the crude sample's column and heater. */
    @Test void aReactingUnitShowsItsReactions() {
        var texts = new SheetFixture.Texts();
        var readings = new LinkedHashMap<String, Double>();
        readings.put(SheetTags.PH, 1.936);
        readings.put("tube/" + SheetReactions.RESIDENCE, 31.4);
        readings.put("tube/" + SheetReactions.CONVERSION + "chloride_hydrolysis", .0123);
        readings.put("tube/" + SheetReactions.CONVERSION + "surface_coking", 0.);
        readings.put("shell/" + SheetReactions.NO_RESIDENCE, 1.);
        var rows = ReactionRows.rows(readings, Set.of("surface_coking", "thermal_cracking", "ammonium_chloride"), false, texts);
        var shown = new ArrayList<String>();
        for (var r : rows) shown.add(r instanceof Column.Reading m ? m.label() + " " + m.value() + " " + m.unit() : ((Column.Paragraph) r).text());
        assertEquals(List.of("Water pH 1.94 ", "Tube: Residence 31 s", "Tube: Chloride hydrolysis 1.2 %", "Tube: Surface coking: not on a sheet", "Shell: Residence: no size"), shown);
        assertEquals(List.of(), ReactionRows.rows(Map.of("duty", 1.), Set.of(), false, texts), "a unit with no reaction reading: no rows");
        for (var id : List.of("T-101", "H-101", "E-101")) {
            var x = Samples.CRUDE.context(texts);
            var door = id.equals("T-101") ? ColumnDoors.door(x, id, new Door.View()) : UnitDoors.door(x, id, new Door.View());
            var group = group(door, "Reactions");
            assertNotNull(group, id + " has its Reactions group");
            System.out.println("WP8E_REACTIONS " + id + " " + group.rows().stream().map(r -> r instanceof Column.Reading m ? m.label() + " " + m.value() + " " + m.unit() : ((Column.Paragraph) r).text()).toList());
            SimulatorColumnsTest.assertDoorFits(texts.measure, door, id + "'s door");
        }
        assertEquals(Set.of(), texts.missing);
    }
}
