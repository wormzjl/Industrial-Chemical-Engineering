package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRuns;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.integrity.ColumnParts;
import com.wormzjl.icheme.science.integrity.CorrosionLaw;
import com.wormzjl.icheme.science.integrity.Mechanism;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.ColumnPartsInput;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Materials tab reads a stream's contents, and a column per part (batch 2026-11-16-solute-reaction-system, WP8d): the
 * sample crude unit with the medium crude's contents rated as the world's walls read a stock and its running column's parts.
 */
final class SampleMaterialsTest {
    private static final FluidThermodynamics MODEL = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> FluidThermodynamics.forNetwork(SheetFixture.CATALOG, SheetFixture.NETWORK));
    private static final FlowThermo THERMO = new FlowThermo(MODEL, SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
    });
    private static final TagModel TAGS = MODEL.tagModel();
    private static final List<String> OVERHEAD = List.of("OFFGAS", "NAPHTHA", "WATER");

    /** The sample with a crude of {@code factors} and the hydrolysable chloride on its feed, {@code extra} mol/s typed on it, and a drum on its sour water (WP9 P6: the tutorial recorder's, one builder for both). */
    private static Flowsheet sample(Map<String, Double> factors, Map<String, Double> extra) {
        return CrudeContentsRecorder.sample(factors, extra);
    }

    private record Rated(Flowsheet sheet, FlowsheetRun run, SheetMetallurgy.Rows rows) {
        SheetMetallurgy.Row row(String unit) {
            return rows.rows().get(unit);
        }

        SheetMetallurgy.PartRow part(ColumnParts.Kind kind) {
            for (var p : row("T-101").parts()) if (p.part().kind() == kind) return p;
            throw new AssertionError("no part " + kind);
        }
    }

    private static Rated rated(Flowsheet sheet) {
        var run = FlowsheetRuns.run(sheet, SheetFixture.CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return new Rated(sheet, run, MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> SheetMetallurgy.rate(sheet, run, THERMO, null)));
    }

    private static final class Sample {
        static final Rated BASE = rated(sample(Map.of(), Map.of()));
    }

    private static String table(SheetMetallurgy.Row row) {
        var out = new StringBuilder(String.format(Locale.ROOT, "%-10s %-5s %-6s %9s %9s %9s %9s  %s%n", "part", "wet", "pH", "CS", "Cr", "SS", "Ni", "mechanism (CS)"));
        for (var p : row.parts())
            out.append(String.format(Locale.ROOT, "%-10s %-5s %-6.3f %9.4f %9.4f %9.4f %9.4f  %s%n", p.part().kind() + (p.part().kind() == ColumnParts.Kind.DRAW ? " " + p.part().index() : ""), p.wet(), p.ph(),
                    p.rated(Metallurgy.CARBON_STEEL).rate(), p.rated(Metallurgy.CHROME_STEEL).rate(), p.rated(Metallurgy.STAINLESS_STEEL).rate(), p.rated(Metallurgy.NICKEL_ALLOY).rate(), p.rated(Metallurgy.CARBON_STEEL).mechanism()));
        return out.toString();
    }

    /** Test 1: a stream without tags is read on the standard's static contents, to the bit. */
    @Test void aStreamWithoutTagsKeepsTheStaticDigest() {
        var plain = FlowsheetRuns.run(SheetFixture.sample(), SheetFixture.CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, plain.status());
        MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
            var standard = SheetMetallurgy.standard(THERMO);
            int read = 0;
            for (var s : plain.streams().values()) {
                if (s.empty() || s.state() == null || s.tags() != null) continue;
                assertEquals(SheetMetallurgy.digest(standard, s.state()), SheetMetallurgy.digest(standard, s, THERMO));
                read++;
            }
            assertTrue(read > 0, "the plain sample's streams carry no tags");
            return null;
        });
    }

    /** Test 2: the sample with the crude's contents, its column per part as the world's. */
    @Test void theSampleColumnIsRatedPerPart() {
        var r = Sample.BASE;
        var row = r.row("T-101");
        assertNotNull(row);
        System.out.printf(Locale.ROOT, "WP8d sample column parts:%n%s", table(row));
        var top = r.part(ColumnParts.Kind.TOP);
        var condenser = r.part(ColumnParts.Kind.CONDENSER);
        var bottom = r.part(ColumnParts.Kind.BOTTOM);
        assertEquals(3, row.parts().stream().filter(p -> p.part().kind() == ColumnParts.Kind.DRAW).count(), "three draws");
        var inspection = r.run().reports().get("T-101").display().inspection().orElseThrow();
        var axis = THERMO.axis();
        var read = ColumnPartsInput.inspected(inspection, axis, MODEL.molecularWeights(), axis.get(SheetMetallurgy.standard(THERMO).water()));
        assertNotNull(read);
        System.out.printf(Locale.ROOT, "WP8d sample top: %.2f K at %.1f kPa, reflux %.4f kg/s; wet %s%n", read.topTemperature(), read.topPressure() / 1e3, read.refluxMass(), top.wet());
        assertTrue(top.wet(), "the top is wet");
        double cs = top.rated(Metallurgy.CARBON_STEEL).rate();
        System.out.printf(Locale.ROOT, "WP8d top carbon steel %.3f mm/y against the world's 14.36 (%.1f %%)%n", cs, 100 * (cs / 14.36 - 1));
        double ph = r.run().reports().get("T-101").readings().get(SheetTags.PH);
        assertEquals(ph, condenser.ph(), .01, "the condenser's pH is the unit's");
        assertTrue(bottom.rated(Metallurgy.CARBON_STEEL).rate() > 0, "the bottom sulfides");
        var auto = row.auto();
        var governing = row.governing(auto);
        System.out.printf(Locale.ROOT, "WP8d Auto %s, governed by %s at %.4f mm/y (%s)%n", auto, governing.part().label(), governing.rated(auto).rate(), governing.rated(auto).mechanism());
        for (var m : Metallurgy.values()) {
            double worst = 0;
            for (var p : row.parts()) worst = Math.max(worst, p.rated(m).rate());
            assertEquals(worst, row.rated(m).rate(), 0, m + ": the row's rating is its worst part's");
        }
    }

    /** Test 3: the crude's sulfur at factor 2 raises the bottom's sulfidation as the law's 0.4 power, and moves no stream. */
    @Test void twiceTheSulfurRaisesTheBottomsSulfidation() {
        var base = Sample.BASE;
        var twice = rated(sample(Map.of("sulfur", 2.0), Map.of()));
        for (var id : base.run().streams().keySet()) {
            var a = base.run().streams().get(id);
            var b = twice.run().streams().get(id);
            assertEquals(a.temperature(), b.temperature(), 0, id);
            for (int c = 0; c < a.amountsView().length; c++) assertEquals(a.amountsView()[c], b.amountsView()[c], 0, id + " " + c);
        }
        assertEquals(base.run().reports().get("T-101").readings().get("reboiler"), twice.run().reports().get("T-101").readings().get("reboiler"), 0, "no duty moves");
        var old = base.part(ColumnParts.Kind.BOTTOM);
        var now = twice.part(ColumnParts.Kind.BOTTOM);
        double r0 = CorrosionLaw.rate(Mechanism.SULFIDATION, old.digest()), r1 = CorrosionLaw.rate(Mechanism.SULFIDATION, now.digest());
        System.out.printf(Locale.ROOT, "WP8d bottom sulfidation: sulfur %.5f -> %.5f, carbon steel %.4f -> %.4f mm/y (x%.4f)%n", old.digest().sulfur(), now.digest().sulfur(), r0, r1, r1 / r0);
        assertTrue(now.digest().sulfur() > old.digest().sulfur());
        assertEquals(Math.pow(now.digest().sulfur() / old.digest().sulfur(), .4), r1 / r0, 1e-9, "the law's 0.4 power");
        assertEquals(r1, now.rated(Metallurgy.CARBON_STEEL).rate(), 1e-12, "sulfidation governs the bottom");
    }

    /** Test 4: ammonia typed at 2:1 over the acid stops the acid water's attack at the top and the condenser. */
    @Test void ammoniaOverTheAcidStopsTheAcidWater() {
        var base = Sample.BASE;
        int hcl = THERMO.axis().indexOf("HydrogenChloride");
        var at = ColumnPartsInput.Tags.of(TAGS);
        double acid = 0;
        for (var id : OVERHEAD) {
            var s = base.run().streams().get(id);
            if (s.empty()) continue;
            if (hcl >= 0) acid += s.amountsView()[hcl];
            if (s.tags() != null) acid += TAGS.mol(s.tags().kg(), at.acidIon());
        }
        assertTrue(acid > 0, "the crude's acid reaches the top");
        var dosed = rated(sample(Map.of(), Map.of("Ammonia", 2 * acid)));
        for (var kind : List.of(ColumnParts.Kind.TOP, ColumnParts.Kind.CONDENSER)) {
            var was = base.part(kind);
            var now = dosed.part(kind);
            System.out.printf(Locale.ROOT, "WP8d %s with ammonia %.6g mol/s (2:1 over %.6g): pH %.3f -> %.3f, carbon steel %.4f (%s) -> %.4f (%s) mm/y%n", kind, 2 * acid, acid, was.ph(), now.ph(),
                    was.rated(Metallurgy.CARBON_STEEL).rate(), was.rated(Metallurgy.CARBON_STEEL).mechanism(), now.rated(Metallurgy.CARBON_STEEL).rate(), now.rated(Metallurgy.CARBON_STEEL).mechanism());
            assertEquals(Mechanism.ACID_CHLORIDE, was.rated(Metallurgy.CARBON_STEEL).mechanism(), kind + ": the acid water governs without ammonia");
            assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, now.digest()), 0, kind + ": no acid water attack");
            assertNotEquals(Mechanism.ACID_CHLORIDE, now.rated(Metallurgy.CARBON_STEEL).mechanism());
            assertEquals(CorrosionLaw.inside(Metallurgy.CARBON_STEEL, now.digest()).rate(), now.rated(Metallurgy.CARBON_STEEL).rate(), 1e-12, kind + ": the neutral rate");
        }
    }

    /** Test 5: a drum fed the sour water reads its pH from the stream's tags. */
    @Test void aDrumOnTheSourWaterReadsItsPh() {
        var r = Sample.BASE;
        MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
            var standard = SheetMetallurgy.standard(THERMO);
            FlowStream water = r.run().streams().get("WATER");
            FlowStream drained = r.run().streams().get("D-201:water");
            var in = SheetMetallurgy.digest(standard, water, THERMO);
            var out = SheetMetallurgy.digest(standard, drained, THERMO);
            double cs = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, out).rate();
            System.out.printf(Locale.ROOT, "WP8d drum on the sour water: pH %.3f in, %.3f drained at %.2f K; carbon steel %.4f mm/y (%s); the row %.4f%n", in.ph(), out.ph(), out.temperature(), cs,
                    CorrosionLaw.inside(Metallurgy.CARBON_STEEL, out).mechanism(), r.row("D-201").rated(Metallurgy.CARBON_STEEL).rate());
            assertEquals(in.ph(), out.ph(), 1e-6, "the drum's water has the stream's pH");
            assertEquals(r.part(ColumnParts.Kind.CONDENSER).ph(), in.ph(), .01, "the column's sour water");
            assertEquals(Mechanism.ACID_CHLORIDE, CorrosionLaw.inside(Metallurgy.CARBON_STEEL, out).mechanism());
            assertTrue(r.row("D-201").rated(Metallurgy.CARBON_STEEL).rate() >= cs, "the drum's row is its worst stream's");
            return null;
        });
    }

    /** WP9 P6: the tutorial card {@code contents}'s recording is this sample's column and the medium crude's preset, to 1e-9 (the recorder on the same run). */
    @Test void theTutorialRecordingIsTheSample() throws Exception {
        com.google.gson.JsonElement recorded;
        try (var in = SampleMaterialsTest.class.getResourceAsStream(com.wormzjl.icheme.science.tutorial.cards.CrudeContentsData.PATH)) {
            recorded = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(java.util.Objects.requireNonNull(in), java.nio.charset.StandardCharsets.UTF_8));
        }
        var now = CrudeContentsRecorder.record(CrudeContentsRecorder.column(Sample.BASE.row("T-101")));
        same("", recorded, com.google.gson.JsonParser.parseString(CrudeContentsRecorder.toJson(now)));
        var data = com.wormzjl.icheme.science.tutorial.cards.CrudeContentsData.load();
        assertEquals(Sample.BASE.part(ColumnParts.Kind.TOP).ph(), data.column().topPh(), 1e-9, "the top's pH");
        assertTrue(data.column().topPh() < 2 && data.column().topRate() > 1, "the top is acid water");
        assertTrue(data.column().bottomRate() > 0, "the bottom sulfides");
    }

    private static void same(String at, com.google.gson.JsonElement a, com.google.gson.JsonElement b) {
        if (a.isJsonObject()) {
            assertTrue(b.isJsonObject(), at);
            assertEquals(a.getAsJsonObject().keySet(), b.getAsJsonObject().keySet(), at);
            for (var key : a.getAsJsonObject().keySet()) same(at + "." + key, a.getAsJsonObject().get(key), b.getAsJsonObject().get(key));
        } else if (a.getAsJsonPrimitive().isNumber()) {
            double x = a.getAsDouble(), y = b.getAsDouble();
            assertEquals(x, y, 1e-9 * Math.max(1, Math.abs(x)), at);
        } else assertEquals(a, b, at);
    }
}
