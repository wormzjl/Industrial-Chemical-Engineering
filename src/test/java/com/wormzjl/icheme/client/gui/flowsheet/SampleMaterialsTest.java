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
 * The Materials tab reads a stream's contents (batch 2026-11-16-solute-reaction-system, WP8d), and a column as one wall at
 * its worst spot (WP7g): the sample crude unit with the medium crude's contents rated as the world's walls read a stock and
 * its running column's spots.
 */
final class SampleMaterialsTest {
    private static final FluidThermodynamics MODEL = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> FluidThermodynamics.forNetwork(SheetFixture.CATALOG, SheetFixture.NETWORK));
    private static final FlowThermo THERMO = new FlowThermo(MODEL, SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
    });
    private static final TagModel TAGS = MODEL.tagModel();
    private static final List<String> OVERHEAD = List.of("OFFGAS", "NAPHTHA", "WATER");
    private static final Flowsheet SHEET = SheetFixture.sample();

    /** The sample with a crude of {@code factors} and the hydrolysable chloride on its feed, {@code extra} mol/s typed on it, and a drum on its sour water (WP9 P6: the tutorial recorder's, one builder for both). */
    private static Flowsheet sample(Map<String, Double> factors, Map<String, Double> extra) {
        return CrudeContentsRecorder.sample(SHEET, factors, extra);
    }

    private record Rated(Flowsheet sheet, FlowsheetRun run, SheetMetallurgy.Rows rows, List<ColumnParts.Read> spots) {
        SheetMetallurgy.Row row(String unit) {
            return rows.rows().get(unit);
        }

        /** The column's spot of {@code kind} (the first). */
        ColumnParts.Read part(ColumnParts.Kind kind) {
            for (var p : spots) if (p.part().kind() == kind) return p;
            throw new AssertionError("no spot " + kind);
        }
    }

    /** {@code p}'s rate on {@code m}, mm/y, and what governs it. */
    private static CorrosionLaw.Inside rated(ColumnParts.Read p, Metallurgy m) {
        return CorrosionLaw.inside(m, p.digest());
    }

    private static Rated rated(Flowsheet sheet) {
        var run = FlowsheetRuns.run(sheet, SheetFixture.CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        var unit = sheet.units().stream().filter(u -> u.id().equals("T-101")).findFirst().orElseThrow();
        return MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> new Rated(sheet, run, SheetMetallurgy.rate(sheet, run, THERMO, null),
                SheetMetallurgy.spots(sheet, run, unit, THERMO, SheetMetallurgy.standard(THERMO))));
    }

    private static final class Sample {
        static final Rated BASE = rated(sample(Map.of(), Map.of()));
        static final Rated PLAIN = rated(SheetFixture.plainCrude(SHEET));
    }

    private static String table(Rated r) {
        var out = new StringBuilder(String.format(Locale.ROOT, "%-10s %-5s %-6s %9s %9s %9s %9s  %s%n", "spot", "wet", "pH", "CS", "Cr", "SS", "Ni", "mechanism (CS)"));
        for (var p : r.spots())
            out.append(String.format(Locale.ROOT, "%-10s %-5s %-6.3f %9.4f %9.4f %9.4f %9.4f  %s%n", p.part().kind() + (p.part().kind() == ColumnParts.Kind.DRAW ? " " + p.part().index() : ""), p.digest().wet(), p.digest().ph(),
                    rated(p, Metallurgy.CARBON_STEEL).rate(), rated(p, Metallurgy.CHROME_STEEL).rate(), rated(p, Metallurgy.STAINLESS_STEEL).rate(), rated(p, Metallurgy.NICKEL_ALLOY).rate(), rated(p, Metallurgy.CARBON_STEEL).mechanism()));
        var row = r.row("T-101");
        out.append(String.format(Locale.ROOT, "%-10s %-5s %-6.3f %9.4f %9.4f %9.4f %9.4f  %s; Auto %s%n", "row", row.rated(Metallurgy.CARBON_STEEL).wet(), row.rated(Metallurgy.CARBON_STEEL).ph(),
                row.rated(Metallurgy.CARBON_STEEL).rate(), row.rated(Metallurgy.CHROME_STEEL).rate(), row.rated(Metallurgy.STAINLESS_STEEL).rate(), row.rated(Metallurgy.NICKEL_ALLOY).rate(), row.rated(Metallurgy.CARBON_STEEL).mechanism(), row.auto()));
        return out.toString();
    }

    /** The row's rating of each material is its worst spot's, the first on a tie, with that spot's water. */
    private static void oneWall(Rated r) {
        var row = r.row("T-101");
        assertEquals(Metallurgy.values().length, row.ratings().size());
        for (var m : Metallurgy.values()) {
            var expected = ColumnParts.rating(r.spots(), m);
            var got = row.rated(m);
            assertEquals(Math.min(CorrosionLaw.MAX_RATE, expected.rate()), got.rate(), 0, m + ": the worst spot's rate");
            assertEquals(expected.mechanism(), got.mechanism(), m.toString());
            assertEquals(expected.wet(), got.wet(), m.toString());
            assertEquals(expected.ph(), got.ph(), 0, m.toString());
        }
    }

    private static void rates(SheetMetallurgy.Row row, double... expected) {
        for (int i = 0; i < expected.length; i++)
            assertEquals(expected[i], row.rated(Metallurgy.values()[i]).rate(), 1e-4, Metallurgy.values()[i].toString());
    }

    /** Test 1: a stream without tags is read on the standard's static contents, to the bit. */
    @Test void aStreamWithoutTagsKeepsTheStaticDigest() {
        var plain = FlowsheetRuns.run(SheetFixture.plainCrude(SHEET), SheetFixture.CATALOG, () -> {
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

    /** Test 2: the sample with the crude's contents, its column one wall at its worst spot as the world's (WP7g: the top governs). */
    @Test void theSampleColumnIsOneWallAtItsWorstSpot() {
        var r = Sample.BASE;
        var row = r.row("T-101");
        assertNotNull(row);
        System.out.printf(Locale.ROOT, "WP7g crude sample column spots:%n%s", table(r));
        assertEquals(ColumnParts.Kind.FEED, r.spots().getFirst().part().kind(), "the feed first");
        oneWall(r);
        assertEquals(ColumnParts.Kind.TOP, ColumnParts.rating(r.spots(), Metallurgy.CARBON_STEEL).part().kind(), "the top governs");
        // 14.3564, 14.3564, 4.3069, 0.2871 and a pH of 0.941 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter): the desalter's brine takes
        // part of the chloride before the heater makes it acid.
        // 8.6219, 8.6219, 2.5866, 0.1724 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit).
        // 8.6202 and 8.6202 before(water: V-101 0.040 K warmer keeps 0.0017 mol/s more water in the oil, which reaches the overhead; WP7 step 1 of batch 2026-11-27-port-lines-and-desalter-unit)
        rates(row, 8.6200, 8.6200, 2.5861, .1724);
        assertTrue(row.rated(Metallurgy.CARBON_STEEL).wet());
        assertEquals(1.574, row.rated(Metallurgy.CARBON_STEEL).ph(), 5e-4);
        assertEquals(Mechanism.ACID_CHLORIDE, row.rated(Metallurgy.CARBON_STEEL).mechanism());
        assertEquals(Metallurgy.NICKEL_ALLOY, row.auto());
        var top = r.part(ColumnParts.Kind.TOP);
        var condenser = r.part(ColumnParts.Kind.CONDENSER);
        var bottom = r.part(ColumnParts.Kind.BOTTOM);
        assertEquals(3, r.spots().stream().filter(p -> p.part().kind() == ColumnParts.Kind.DRAW).count(), "three draws");
        var inspection = r.run().reports().get("T-101").display().inspection().orElseThrow();
        var axis = THERMO.axis();
        var read = ColumnPartsInput.inspected(inspection, axis, MODEL.molecularWeights(), axis.get(SheetMetallurgy.standard(THERMO).water()));
        assertNotNull(read);
        System.out.printf(Locale.ROOT, "WP8d sample top: %.2f K at %.1f kPa, reflux %.4f kg/s; wet %s%n", read.topTemperature(), read.topPressure() / 1e3, read.refluxMass(), top.digest().wet());
        assertTrue(top.digest().wet(), "the top is wet");
        double cs = rated(top, Metallurgy.CARBON_STEEL).rate();
        System.out.printf(Locale.ROOT, "WP8d top carbon steel %.3f mm/y against the world's 8.62 (%.1f %%)%n", cs, 100 * (cs / 8.62 - 1));
        double ph = r.run().reports().get("T-101").readings().get(SheetTags.PH);
        // 0.01 before stage A2 of batch 2026-12-25-amine-absorption: the unit's pH is the water chemistry's, on activity (2.593), the walls' the closed form on molality (2.569).
        assertEquals(ph, condenser.digest().ph(), .03, "the condenser's pH is the unit's");
        assertTrue(rated(bottom, Metallurgy.CARBON_STEEL).rate() > 0, "the bottom sulfides");
    }

    /** Test 2b (WP7g): the plain sample, no crude's contents: the feed governs the column's wall. */
    @Test void thePlainSamplesFeedGovernsItsColumn() {
        var r = Sample.PLAIN;
        var row = r.row("T-101");
        System.out.printf(Locale.ROOT, "WP7g plain sample column spots:%n%s", table(r));
        oneWall(r);
        assertEquals(ColumnParts.Kind.FEED, ColumnParts.rating(r.spots(), Metallurgy.CARBON_STEEL).part().kind(), "the feed governs carbon steel");
        // The feed spot against the stream's own digest (the stream on the feed port as the Materials tab rates any unit's).
        var feed = r.sheet().streams().stream().filter(s -> s.to() != null && s.to().unit().equals("T-101") && s.to().port().equals(com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.FEED)).findFirst().orElseThrow();
        MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
            var stream = SheetMetallurgy.digest(SheetMetallurgy.standard(THERMO), r.run().streams().get(feed.id()), THERMO);
            System.out.printf(Locale.ROOT, "WP7g plain feed %s: spot %s%n   stream %s; carbon steel spot %.4f, stream %.4f mm/y%n", feed.id(), r.part(ColumnParts.Kind.FEED).digest(), stream,
                    rated(r.part(ColumnParts.Kind.FEED), Metallurgy.CARBON_STEEL).rate(), CorrosionLaw.inside(Metallurgy.CARBON_STEEL, stream).rate());
            return null;
        });
        // B (the orchestrator's decision of 2026-11-18): the feed's liquid oil, the stream's own flash: its digest is the stream's.
        MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
            assertEquals(SheetMetallurgy.digest(SheetMetallurgy.standard(THERMO), r.run().streams().get(feed.id()), THERMO), r.part(ColumnParts.Kind.FEED).digest(), "the feed spot is the stream's digest");
            return null;
        });
        // Moved with the cuts' sulfur and acid forms (tag spread B): 1.6747, 0.2798, 0.0167, 0.0167 on corrosion-fit-r1; 1.8500,
        // 0.1110, 0.0185, 0.0185 on corrosion-form-r2 (r3, the sulfur form fitted to assay sheets: 1.8034, 0.1082, 0.0180, 0.0180).
        // 1.8034, 0.1082, 0.0180, 0.0180 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter).
        // 1.9369, 0.1162, 0.0194, 0.0194 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit).
        // 1.9632, 0.1178, 0.0196, 0.0196 before batch 2026-12-11-crude-heater-outlet (H-101's coils leave at 2.9 bar).
        rates(row, 2.0851, .1251, .0209, .0209);
        assertEquals(Metallurgy.STAINLESS_STEEL, row.auto());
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
        assertEquals(r1, rated(now, Metallurgy.CARBON_STEEL).rate(), 1e-12, "sulfidation governs the bottom");
    }

    /**
     * Test 4: ammonia at 2:1 over the acid at the top stops the acid water's attack at the top and the condenser. Typed on the
     * crude, the desalter's brine takes all of it (batch 2026-11-24-test-world-desalter), and the column takes only water as its
     * stripping steam, so it is injected after the desalter, through a tee on the desalted crude: a first run measures what share
     * of it reaches the overhead and the second injects enough for 2:1 there.
     */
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
        int nh3 = THERMO.axis().indexOf("Ammonia");
        var trial = FlowsheetRuns.run(dosed(2 * acid), SheetFixture.CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, trial.status(), () -> "log " + trial.log());
        double reached = 0;
        for (var id : OVERHEAD) if (!trial.streams().get(id).empty()) reached += trial.streams().get(id).amountsView()[nh3];
        double share = reached / (2 * acid);
        System.out.printf(Locale.ROOT, "WP8d ammonia injected after the desalter: %.4f of it reaches the overhead%n", share);
        assertTrue(share > 0 && share <= 1, "it rises to the top");
        double dose = 2 * acid / share;
        var dosed = rated(dosed(dose));
        for (var kind : List.of(ColumnParts.Kind.TOP, ColumnParts.Kind.CONDENSER)) {
            var was = base.part(kind);
            var now = dosed.part(kind);
            System.out.printf(Locale.ROOT, "WP8d %s with ammonia %.6g mol/s typed (2:1 over %.6g at the top): pH %.3f -> %.3f, carbon steel %.4f (%s) -> %.4f (%s) mm/y%n", kind, dose, acid, was.digest().ph(), now.digest().ph(),
                    rated(was, Metallurgy.CARBON_STEEL).rate(), rated(was, Metallurgy.CARBON_STEEL).mechanism(), rated(now, Metallurgy.CARBON_STEEL).rate(), rated(now, Metallurgy.CARBON_STEEL).mechanism());
            assertEquals(Mechanism.ACID_CHLORIDE, rated(was, Metallurgy.CARBON_STEEL).mechanism(), kind + ": the acid water governs without ammonia");
            assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, now.digest()), 0, kind + ": no acid water attack");
            assertNotEquals(Mechanism.ACID_CHLORIDE, rated(now, Metallurgy.CARBON_STEEL).mechanism());
        }
        // WP7g: the top's acid gone, the feed or the bottom governs the column.
        var governs = ColumnParts.rating(dosed.spots(), Metallurgy.CARBON_STEEL);
        System.out.printf(Locale.ROOT, "WP7g dosed column: %s governs at %.4f mm/y (%s); Auto %s%n", governs.part().label(), governs.rate(), governs.mechanism(), dosed.row("T-101").auto());
        oneWall(dosed);
    }

    /** The base sample with {@code mol} mol/s of ammonia injected into its desalted crude through a tee, M-201. */
    private static Flowsheet dosed(double mol) {
        var sheet = sample(Map.of(), Map.of());
        var streams = new java.util.ArrayList<Flowsheet.Stream>();
        Flowsheet.Stream desalted = sheet.streams().stream().filter(s -> s.id().equals("desalted crude")).findFirst().orElseThrow();
        for (var s : sheet.streams()) {
            if (s == desalted) {
                streams.add(new Flowsheet.Stream(s.id(), s.name(), s.from(), new Flowsheet.End("M-201", "in/1"), null));
                streams.add(new Flowsheet.Stream("dosed crude", "dosed crude", new Flowsheet.End("M-201", "out"), s.to(), null));
            } else streams.add(s);
        }
        var amounts = new java.util.LinkedHashMap<String, Double>();
        amounts.put("Ammonia", mol);
        streams.add(new Flowsheet.Stream("AMMONIA", "AMMONIA", null, new Flowsheet.End("M-201", "in/2"), new Flowsheet.Feed(298.15, 16e5, amounts, List.of())));
        var units = new java.util.ArrayList<>(sheet.units());
        units.add(new Flowsheet.Unit("M-201", "mixer", "M-201", 0, 0, new com.wormzjl.icheme.science.flowsheet.Params(new com.google.gson.JsonObject())));
        return new Flowsheet(sheet.basis(), units, streams, sheet.settings(), sheet.sizing(), sheet.unknown());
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
            assertEquals(r.part(ColumnParts.Kind.CONDENSER).digest().ph(), in.ph(), .01, "the column's sour water");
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
        var now = CrudeContentsRecorder.record(CrudeContentsRecorder.column(Sample.BASE.row("T-101"), Sample.BASE.spots()));
        same("", recorded, com.google.gson.JsonParser.parseString(CrudeContentsRecorder.toJson(now)));
        var data = com.wormzjl.icheme.science.tutorial.cards.CrudeContentsData.load();
        assertEquals(Sample.BASE.part(ColumnParts.Kind.TOP).digest().ph(), data.column().topPh(), 1e-9, "the top's pH");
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
