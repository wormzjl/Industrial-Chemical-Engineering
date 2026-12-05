package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRuns;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetReactions;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizedPassages;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.FiredHeaterUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.BottomSite;
import com.wormzjl.icheme.science.plant.column.SplitTable;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A sheet's heat sides and its column's bottom react (batch 2026-11-16-solute-reaction-system, WP8c; plan 7.2, 8.2, 8.5): the
 * sample crude unit with the medium crude's hydrolysable chloride as a target turns it into hydrogen chloride in its fired
 * heater at the Auto size's residence time, and the column's top holds it on the sour water; the sump is the world's.
 */
final class SampleReactionsTest {
    private static final FluidThermodynamics MODEL = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> FluidThermodynamics.forNetwork(SheetFixture.CATALOG, SheetFixture.NETWORK));
    private static final FlowThermo THERMO = new FlowThermo(MODEL, SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
    });
    private static final TagModel TAGS = MODEL.tagModel();
    /** The medium crude's assay: 91 mg/kg of chloride, 0.1667 of it hydrolysable (15.17 mg/kg). */
    private static final double HYDROLYSABLE = 91e-6 * .1667;
    private static final double CLOSE = 1e-12;

    /** The sample with its crude feed stating a crude with {@code targets} (the assay's hydrolysable chloride, or none). */
    private static Flowsheet sample(Flowsheet sheet, Map<String, Double> targets) {
        var streams = new ArrayList<Flowsheet.Stream>();
        for (var s : sheet.streams()) {
            if (s.id().equals("CRUDE")) {
                var f = s.feed();
                var crude = new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), targets);
                s = new Flowsheet.Stream(s.id(), s.name(), s.from(), s.to(), new Flowsheet.Feed(f.temperature(), f.pressure(), f.amounts(), f.solids(), f.unknown(), crude), s.route(), s.unknown());
            }
            streams.add(s);
        }
        return new Flowsheet(sheet.basis(), sheet.units(), streams, sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    private static final class Sample {
        static final Flowsheet SINGLE_PASS = SheetFixture.singlePassExample("crude_unit");
        static final Flowsheet SHEET = sample(SINGLE_PASS, Map.of("hydrolysable_chloride", HYDROLYSABLE));
        static final FlowsheetRun RUN = FlowsheetRuns.run(SHEET, SheetFixture.CATALOG, () -> {
        });
    }

    private static int tag(String id) {
        for (int t = 0; t < TAGS.tagCount(); t++) if (TAGS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError("no tag " + id);
    }

    private static double tagTotal(FlowStream s, int t) {
        return s.empty() || s.tags() == null ? 0 : s.tags().total(t);
    }

    private static FlowsheetRun steady(FlowsheetRun run) {
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    private static Reaction record(String id) {
        return SheetFixture.CATALOG.reactions().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    /**
     * The heater converts the crude's hydrolysable chloride to 1 - 1e-6 or better at its Auto size; the column's top holds it
     * on the sour water; the chlorine closes from the feed's tag to the products; the tear's passes with and without.
     */
    @Test void theSampleHeaterTurnsTheCrudesChlorideIntoTheSourWatersAcid() {
        var run = steady(Sample.RUN);
        var heater = run.reports().get("H-101").readings();
        double x = heater.get(SheetReactions.CONVERSION + "chloride_hydrolysis");
        var water = run.streams().get("WATER");
        int acid = tag("acid_chloride"), hydrolysable = tag("hydrolysable_chloride"), w = TAGS.water();
        double ph = run.reports().get("T-101").readings().get(SheetTags.PH);
        System.out.printf(Locale.ROOT, "WP8c sample: H-101 residence %.1f s, chloride hydrolysis %.12f; sour water pH %.3f, chloride on it %.6g kg/s; passes %d%n",
                heater.get(SheetReactions.RESIDENCE), x, ph, water.tags().get(acid, w), passes(run));
        for (var held : List.of("surface_coking", "ammonium_chloride", "thermal_cracking"))
            assertEquals(0.0, heater.get(SheetReactions.CONVERSION + held), held + " is held back on a sheet, read 0");
        assertEquals(0.0, run.reports().get("T-101").readings().get(SheetReactions.CONVERSION + "thermal_cracking"), "cracking held back in the sump");
        System.out.println("WP8c sample readings: H-101 " + heater + "; E-101 " + readings(run, "E-101") + "; T-101 residence " + run.reports().get("T-101").readings().get(SheetReactions.RESIDENCE));
        assertTrue(x >= 1 - 1e-6, "complete in the heater");
        assertTrue(water.tags().get(acid, w) > 0, "the chloride on the sour water");
        assertTrue(ph < 7, "an acid sour water");
        // Chlorine (kg of Cl): the feed's hydrolysable chloride against what the products and the desalter's brine hold, as tags
        // and as the compound.
        double fed = tagTotal(run.streams().get("CRUDE"), hydrolysable) + tagTotal(run.streams().get("CRUDE"), acid);
        int hcl = THERMO.axis().indexOf("HydrogenChloride");
        double left = 0;
        for (var id : List.of("OFFGAS", "NAPHTHA", "WATER", "KERO", "DIESEL", "AGO", "RESIDUE", "BRINE")) {
            var s = run.streams().get(id);
            left += tagTotal(s, hydrolysable) + tagTotal(s, acid) + (hcl >= 0 && !s.empty() ? s.amountsView()[hcl] * TAGS.tags().get(acid).molarMass() : 0);
        }
        System.out.printf(Locale.ROOT, "WP8c sample chlorine: %.12g kg/s fed, %.12g leaves (%.3g relative)%n", fed, left, (left - fed) / fed);
        assertEquals(fed, left, 1e-9 * fed, "the chlorine closes");
    }

    private static int passes(FlowsheetRun run) {
        int sum = 0;
        for (var loop : run.loops()) sum += loop.passes();
        return sum;
    }

    private static Map<String, Double> readings(FlowsheetRun run, String prefix) {
        var out = new java.util.TreeMap<String, Double>();
        for (var e : run.reports().entrySet()) if (e.getKey().startsWith(prefix)) for (var r : e.getValue().readings().entrySet()) out.put(e.getKey() + ":" + r.getKey(), r.getValue());
        return out;
    }

    /**
     * Sized against unsized: H-101's stored Auto size (a cabin 12 by 48 m, one heater; 11 by 45 m before the test world's crude
     * unit became the sample, batch 2026-11-24-test-world-desalter) in the facts gives the volume the Auto
     * rule gives at solve time, and so the same conversion; a coil a quarter of it leaves its share unconverted, which the sump
     * finishes (both printed).
     */
    @Test void theStoredSizeIsTheAutoSizeAndAQuarterCoilLeavesTheSumpItsShare() {
        var run = steady(Sample.RUN);
        var in = run.streams().get("crude 5");
        var reacted = run.streams().get("charge");
        var out = reacted.withTags(in.tags());
        double duty = out.enthalpy() - in.enthalpy();
        var stored = new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 12.0, 48);
        var facts = SizingFacts.NONE.with("H-101", new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, UnitType.CABIN_HEATER, stored, null, new com.google.gson.JsonObject(), new com.google.gson.JsonObject()));
        var unit = Sample.SHEET.units().stream().filter(u -> u.id().equals("H-101")).findFirst().orElseThrow();
        double sized = SizedPassages.of(facts, unit, THERMO).volume(FiredHeaterUnit.COILS);
        double auto = SheetReactions.autoCoils(duty, DesignBasis.DEFAULT.designFlow(), FiredHeaterUnit.COILS);
        System.out.printf(Locale.ROOT, "WP8c H-101: duty %.4g MW, Auto coils %.4f m3, stored size's %.4f m3%n", duty / 1e6, auto, sized);
        assertEquals(sized, auto, 0, "the stored Auto size's coils are the Auto rule's");
        var full = new Report();
        var a = SheetReactions.side(THERMO, in, out, () -> sized, full, "");
        assertEquals(run.reports().get("H-101").readings().get(SheetReactions.CONVERSION + "chloride_hydrolysis"), full.readings().get(SheetReactions.CONVERSION + "chloride_hydrolysis"), 1e-9, "the same conversion sized");
        assertEquals(a.tags().total(tag("hydrolysable_chloride")), reacted.tags().total(tag("hydrolysable_chloride")), CLOSE * in.tags().total(tag("hydrolysable_chloride")) + Double.MIN_NORMAL);
        var quarter = new Report();
        var q = SheetReactions.side(THERMO, in, out, () -> sized / 4, quarter, "");
        int h = tag("hydrolysable_chloride");
        double left = q.tags().total(h) / in.tags().total(h);
        // The sump finishes the rest at the bottoms' temperature for its residence time.
        var bottoms = run.streams().get("bottoms");
        double tau = run.reports().get("T-101").readings().get(SheetReactions.RESIDENCE);
        var first = (Reaction.FirstOrder) record("chloride_hydrolysis").law();
        double sump = Reaction.passage(first.k(bottoms.temperature()), tau);
        System.out.printf(Locale.ROOT, "WP8c quarter coil: residence %.1f s, %.4g of the chloride left; the sump at %.1f K for %.1f s converts %.10f of it, leaving %.3g%n",
                quarter.readings().get(SheetReactions.RESIDENCE), left, bottoms.temperature(), tau, sump, left * (1 - sump));
        assertTrue(left > 1e-3 && left < .05, "a quarter coil leaves about 1 %");
        assertTrue(sump > .999 && left * (1 - sump) < 1e-5, "the sump finishes it");
    }

    /**
     * A heater's hydrolysis is the record's law on Simpson's mean over the Auto coils' residence time, to the bit; the
     * asphaltenes and resins, which no record turns into cores at a heat side, pass unchanged; the chlorine closes on the
     * heater.
     */
    @Test void aHeatersConversionIsTheRecordsLawOnSimpsonsMean() {
        var run = steady(Sample.RUN);
        var in = run.streams().get("crude 5");
        var out = run.streams().get("charge");
        var r = run.reports().get("H-101").readings();
        double duty = out.enthalpy() - in.enthalpy();
        double volume = SheetReactions.autoCoils(duty, DesignBasis.DEFAULT.designFlow(), FiredHeaterUnit.COILS);
        double tau = SheetReactions.residence(volume, in, out);
        assertEquals(tau, r.get(SheetReactions.RESIDENCE), 0, "the residence time");
        var first = (Reaction.FirstOrder) record("chloride_hydrolysis").law();
        double t0 = in.temperature(), t1 = out.temperature();
        double x = Reaction.passage(first.k(t0, (t0 + t1) / 2, t1), tau);
        assertEquals(x, r.get(SheetReactions.CONVERSION + "chloride_hydrolysis"), 0, "X on Simpson's mean");
        System.out.printf(Locale.ROOT, "WP8c H-101 law: %.1f K to %.1f K, k %.5g 1/s, tau %.1f s, X %.12f; oil liquid %.4f and %.4f m3/s%n", t0, t1, first.k(t0, (t0 + t1) / 2, t1), tau, x,
                SheetReactions.oilFlow(in), SheetReactions.oilFlow(out));
        int h = tag("hydrolysable_chloride"), acid = tag("acid_chloride");
        assertEquals(tagTotal(in, h) + tagTotal(in, acid), tagTotal(out, h) + tagTotal(out, acid), CLOSE * tagTotal(in, h), "the chlorine closes over the heater");
        assertEquals(x * tagTotal(in, h), tagTotal(out, acid) - tagTotal(in, acid), 1e-12 * tagTotal(in, h), "the acid made");
        // Above the resins' and asphaltenes' window (613 K), no record of theirs is a heat side's: every other tag passes the
        // heater to the bit; the same stream in a sump at its temperature makes its cores there (BottomSite).
        assertTrue(t1 > 613, "the outlet above the cores' window");
        for (int t = 0; t < TAGS.tagCount(); t++) {
            if (t == h || t == acid) continue;
            for (int c = 0; c < TAGS.carrierCount(); c++) assertEquals(in.tags().get(t, c), out.tags().get(t, c), 0, TAGS.tags().get(t).id() + " passes a heat side unchanged");
        }
        var sump = BottomSite.apply(TAGS, SheetReactions.records(THERMO, Reaction.Site.COLUMN_BOTTOM), out.tags().kg(), out.amounts(), out.amounts(), t1, 446);
        int cores = tag("asphaltene_cores");
        System.out.printf(Locale.ROOT, "WP8c the heater's outlet in a sump at %.1f K for 446 s: cores %.6g kg/s made (%.6g in)%n", t1, java.util.Arrays.stream(sump.pooled()[cores]).sum(), tagTotal(out, cores));
        assertTrue(java.util.Arrays.stream(sump.pooled()[cores]).sum() > tagTotal(out, cores), "the sump makes the cores the heater does not");
    }

    /**
     * The longer compound list (WP8c): a crude that states no hydrolysable chloride runs on the speciation volatiles too and
     * gives the streams of the sheet with no crude, to 1e-12; the passes and the flash calls of both are printed.
     */
    @Test void aCrudeWithoutChlorideGivesTheSameStreamsOnTheLongerList() {
        // The cost by the run's checkpoint: once per flash and once per equation-of-state evaluation.
        var short_ = new java.util.concurrent.atomic.AtomicLong();
        var long_ = new java.util.concurrent.atomic.AtomicLong();
        var plainSheet = SheetFixture.plainCrude(SheetFixture.singlePassExample("crude_unit"));
        var plain = steady(FlowsheetRuns.run(plainSheet, SheetFixture.CATALOG, short_::incrementAndGet));
        var longer = steady(FlowsheetRuns.run(sample(plainSheet, Map.of()), SheetFixture.CATALOG, long_::incrementAndGet));
        System.out.printf(Locale.ROOT, "WP8c longer list: passes %d without a crude, %d with; checkpoint calls %d and %d (%.3f)%n", passes(plain), passes(longer), short_.get(), long_.get(), (double) long_.get() / short_.get());
        double worst = 0;
        for (var id : plain.streams().keySet()) {
            var a = plain.streams().get(id);
            var b = longer.streams().get(id);
            double scale = Math.max(a.total(), Double.MIN_NORMAL);
            for (int c = 0; c < a.amountsView().length; c++) {
                double d = Math.abs(a.amountsView()[c] - b.amountsView()[c]) / scale;
                worst = Math.max(worst, d);
                assertEquals(a.amountsView()[c], b.amountsView()[c], 1e-12 * scale, id + " " + c);
            }
            assertEquals(a.temperature(), b.temperature(), 1e-12 * a.temperature(), id);
        }
        System.out.printf(Locale.ROOT, "WP8c longer list: largest moved amount %.3g of a stream's flow%n", worst);
    }

    /**
     * The column's bottom: its residence time is the world's {@code Sump.residence} on the sump of the door's diameter and the
     * bottoms' liquid volume per mole; its records are {@code BottomSite.apply} on the same arrays; a prescribed drop has no site.
     */
    @Test void theColumnsBottomIsTheWorldsSump() {
        var run = steady(Sample.RUN);
        var bottoms = run.streams().get("bottoms");
        double diameter = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(Sample.SHEET.units().stream().filter(u -> u.id().equals("T-101")).findFirst().orElseThrow().params()).diameter();
        double held = bottoms.total(), liquid = FluidThermodynamics.liquidStreamVolume(bottoms.state());
        double tau = new SplitTable.Sump(ColumnTrays.sumpVolume(diameter), liquid / held).residence(held, 1);
        var readings = run.reports().get("T-101").readings();
        System.out.printf(Locale.ROOT, "WP8c T-101 sump: %.2f m, %.3f m3, %.5f m3/s of liquid, %.1f s (%.2f min at steady flow, %.2f min at design flow); readings %s%n", diameter,
                ColumnTrays.sumpVolume(diameter), liquid, tau, tau / 60, tau / 60 / DesignBasis.DEFAULT.designFlow(), readings);
        assertEquals(tau, readings.get(SheetReactions.RESIDENCE), 0, "the world's residence");
        // BottomSite on the same arrays: the pooled inlets (feed and steam) and the products in the column's order.
        var products = new ArrayList<FlowStream>();
        for (var id : List.of("OFFGAS", "NAPHTHA", "WATER", "bottoms", "KERO", "DIESEL", "AGO")) products.add(run.streams().get(id));
        var pooled = SheetTags.mix(THERMO, List.of(run.streams().get("charge"), run.streams().get("STEAM")));
        var pooledMoles = new double[TAGS.carrierCount()];
        for (var p : products) for (int c = 0; c < pooledMoles.length; c++) pooledMoles[c] += p.amountsView()[c];
        var records = SheetReactions.records(THERMO, Reaction.Site.COLUMN_BOTTOM);
        var site = BottomSite.apply(TAGS, records, pooled.kg(), pooledMoles, bottoms.amounts(), bottoms.temperature(), tau);
        for (int r = 0; r < records.size(); r++)
            if (site.share()[r] != 0) assertEquals(site.share()[r], readings.get(SheetReactions.CONVERSION + records.get(r).id()), 0, records.get(r).id());
        System.out.println("WP8c T-101 bottom shares: " + java.util.stream.IntStream.range(0, records.size()).mapToObj(r -> records.get(r).id() + " " + site.share()[r]).toList() + "; deposit " + site.depositKg() + " kg/s");
        // A prescribed drop: no diameter, no site.
        var none = new Report();
        var b = SheetReactions.bottom(THERMO, pooled, products, 3, 0, none);
        assertTrue(b.pooled() == pooled && b.bottoms() == products.get(3) && none.readings().isEmpty(), "no site without a diameter");
    }

    /** An exchanger whose other side is solved in its own step: the side has no residence time, applies no record and says so. */
    @Test void anExchangerSideWithNoSizeAndNoPartnerAppliesNoRecord() {
        var sheet = Sample.SHEET;
        var run = steady(Sample.RUN);
        var e = readings(run, "E-101");
        System.out.println("WP8c E-101 readings: " + e);
        boolean said = e.entrySet().stream().anyMatch(x -> x.getKey().endsWith("tube/" + SheetReactions.NO_RESIDENCE) && x.getValue() == 1);
        var in = run.streams().get("crude 4");
        var out = run.streams().get("crude 5");
        int h = tag("hydrolysable_chloride");
        if (said) assertEquals(tagTotal(in, h), tagTotal(out, h), 0, "no record applied on the tube side");
        else assertTrue(sheet.units().stream().noneMatch(u -> u.id().equals("E-101") && !u.params().text("target", "outlet").equals("area")), "E-101 steps its sides apart unless it is on area");
        assertTrue(said || in.temperature() < 393 && out.temperature() < 393, "the reading says so where the window holds");
    }
}
