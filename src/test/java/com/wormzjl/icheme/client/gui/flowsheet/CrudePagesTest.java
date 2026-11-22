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
        static final Solved PLAIN = solve(SheetFixture.sample());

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
        // Salt is the Contents' PTB of both chloride tags: 45.7 for the bundled medium crude (38.1 of it the salt tag's).
        assertEquals("45.7", door.values().get("crude/salt"));
        // Typing that 45.7 writes back the same two tags: the salt target to the shown digits, the hydrolysable target held.
        var axis = StreamContents.axis(SheetFixture.FLUIDS.model());
        var feed = Samples.CRUDE.sheet().streams().stream().filter(s -> s.id().equals("CRUDE")).findFirst().orElseThrow().feed();
        var salt = CrudeEntries.entries(axis).stream().filter(e -> e.name().equals("salt")).findFirst().orElseThrow();
        var typed = CrudeEntries.typed(axis, feed.crude(), moles(feed), salt, 45.7);
        assertEquals(91e-6 * (1 - .1667), typed.targets().get("salt"), .2e-6, "the salt target, to the 0.1 PTB shown (0.2 mg/kg)");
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
            double shown = CrudeEntries.value(CrudeEntries.reading(axis, feed.crude(), moles), e);
            for (double factor : new double[]{1.5, .4}) {
                double wanted = Double.parseDouble(SheetUnits.number(e.digits(), shown * factor));
                boolean heaviestCut = axis.tags().tags().get(axis.tags().indexOf(e.tag())).distribution() == com.wormzjl.icheme.science.solute.TagKind.Distribution.HEAVIEST_CUT;
                double floor = CrudeEntries.value(CrudeEntries.reading(axis, CrudeEntries.with(feed.crude(), e.tag(), heaviestCut, 0), moles), e);
                var next = CrudeEntries.typed(axis, feed.crude(), moles, e, wanted);
                if (wanted < floor) {
                    // Salt counts the hydrolysable chloride's chlorine too: under what that gives, the salt's target is 0.
                    System.out.printf(Locale.ROOT, "WP8E_TYPED %s %s under its floor %.2f: set 0%n", e.tag(), SheetUnits.number(e.digits(), wanted), floor);
                    assertEquals(0, heaviestCut ? next.targets().get(e.tag()) : next.factors().get(e.tag()), 0, e.tag());
                    continue;
                }
                String back = SheetUnits.number(e.digits(), CrudeEntries.value(CrudeEntries.reading(axis, next, moles), e));
                System.out.printf(Locale.ROOT, "WP8E_TYPED %s %s -> %s (factors %s, targets %s)%n", e.tag(), SheetUnits.number(e.digits(), wanted), back, next.factors(), next.targets());
                assertEquals(SheetUnits.number(e.digits(), wanted), back, e.tag() + " typed " + wanted);
                boolean target = axis.tags().tags().get(axis.tags().indexOf(e.tag())).distribution() == com.wormzjl.icheme.science.solute.TagKind.Distribution.HEAVIEST_CUT;
                assertTrue(target ? next.targets().containsKey(e.tag()) : next.factors().containsKey(e.tag()), e.tag() + ": a factor for a profile tag, a target for a heaviest-cut tag");
            }
        }
        // The cuts change: twice the heaviest component's share. The sulfur factor stays; its whole-crude value moves.
        var sulfur = CrudeEntries.entries(axis).getFirst();
        var typed = CrudeEntries.typed(axis, feed.crude(), moles, sulfur, 2.5);
        var heavier = moles.clone();
        int heaviest = 0;
        for (int c = 0; c < heavier.length - 1; c++) if (heavier[c] > 0) heaviest = c;
        heavier[heaviest] *= 2;
        double before = CrudeEntries.value(CrudeEntries.reading(axis, typed, moles), sulfur), after = CrudeEntries.value(CrudeEntries.reading(axis, typed, heavier), sulfur);
        System.out.printf(Locale.ROOT, "WP8E_CUTS sulfur factor %.6f: %.4f wt%% on the feed's cuts, %.4f with twice its heaviest%n", typed.factors().get("sulfur"), before, after);
        assertEquals("2.50", SheetUnits.number(2, before));
        assertNotEquals(before, after, "the whole-crude value moves with the cuts; the factor is what the file keeps");
    }

    /** 2A: a stream that states its contents has a Contents key last; one that states none has no key. */
    @Test void aStreamWithContentsHasAContentsKey() {
        var texts = new SheetFixture.Texts();
        for (var id : List.of("RESIDUE", "WATER")) {
            var view = new Door.View();
            var door = StreamDoors.door(Samples.CRUDE.context(texts), id, view);
            var keys = door.glass().slots(new com.wormzjl.icheme.client.gui.common.kit.Rect(0, 0, 400, 200)).stream().map(Door.Slot::key).toList();
            assertEquals("phase/4", keys.getLast(), id + ": the Contents key last");
            var meters = StreamContents.meters(SheetFixture.FLUIDS.model(), Samples.CRUDE.run().streams().get(id), texts);
            assertFalse(meters.isEmpty());
            System.out.println("WP8E_CONTENTS " + id + " " + meters.stream().map(m -> m.key() + " " + m.value() + " " + m.unit()).toList());
            var plain = StreamDoors.door(Samples.PLAIN.context(texts), id, new Door.View());
            assertTrue(plain.glass().slots(new com.wormzjl.icheme.client.gui.common.kit.Rect(0, 0, 400, 200)).stream().noneMatch(s -> s.key().equals("phase/4")), id + " without tags: no key");
        }
        var water = StreamContents.meters(SheetFixture.FLUIDS.model(), Samples.CRUDE.run().streams().get("WATER"), texts);
        assertTrue(water.stream().anyMatch(m -> m.key().equals("contents_ph")), "the sour water's pH");
        assertEquals(Set.of(), texts.missing);
    }

    /** 2A: at every glass width the keys keep their 62 px (names never shortened), stand inside the glass and never overlap; the glass's table starts under the last row. */
    @Test void theGlassKeysWrapAndKeepTheirWidth() {
        var texts = new SheetFixture.Texts();
        for (var id : List.of("RESIDUE", "OFFGAS")) {
            var door = StreamDoors.door(Samples.CRUDE.context(texts), id, new Door.View());
            for (int w = 130; w <= 600; w += 7) {
                var box = new com.wormzjl.icheme.client.gui.common.kit.Rect(0, 0, w, 200);
                var slots = door.glass().slots(box);
                int bottom = 0;
                for (var a : slots) {
                    assertTrue(a.rect().w() >= StreamDoors.PHASE_KEY, id + " at " + w + ": " + a.key() + " " + a.rect().w() + " px");
                    assertTrue(a.rect().x() >= 0 && a.rect().right() <= w, id + " at " + w + ": " + a.key() + " inside the glass");
                    for (var b : slots)
                        if (a != b) assertFalse(a.rect().x() < b.rect().right() && b.rect().x() < a.rect().right() && a.rect().y() < b.rect().bottom() && b.rect().y() < a.rect().bottom(), id + " at " + w + ": " + a.key() + " over " + b.key());
                    bottom = Math.max(bottom, a.rect().bottom());
                }
                assertTrue(bottom <= 20 * StreamDoors.rows(w, slots.size()), id + " at " + w + ": the table starts under the keys");
            }
        }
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
