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
 * heater's two coils, set apart on the sheet, each at its Auto coil's residence time, and the column's top holds it on the sour water; the sump is the world's.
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
        static final Flowsheet SHEET = sample(SheetFixture.sample(), Map.of("hydrolysable_chloride", HYDROLYSABLE));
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

    /** The readings of one of H-101's coils, {@code convection} or {@code radiant}. */
    private static Map<String, Double> coil(FlowsheetRun run, String coil) {
        return run.reports().get("H-101/" + coil).readings();
    }

    /**
     * The duty an unsized H-101's convection coil sizes the Auto heater on, as {@code FiredHeaterUnit} books it: its inlet fired
     * to the radiant coil's set outlet at the radiant coil's outlet (the crossover's pressure less the unsized radiant coil's
     * typed drop), the heat both coils take through the direct crossover.
     */
    private static double wholeDuty(FlowStream in, FlowStream crossover) {
        var unit = Sample.SHEET.units().stream().filter(u -> u.id().equals("H-101")).findFirst().orElseThrow();
        var whole = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> THERMO.atTemperature(in, unit.params().number("temperature"), crossover.pressure() - unit.params().number(FiredHeaterUnit.RADIANT_DROP)));
        return Math.max(whole.enthalpy(), crossover.enthalpy()) - in.enthalpy();
    }

    /**
     * The convection coil's inlet: {@code in} past H-101's pass valves (batch 2026-12-11-crude-heater-outlet, D3), as
     * {@code FiredHeaterUnit.down} lets it down: heated by 0 W to its pressure less the valves' drop on the coil's report, with the
     * inlet's enthalpy exactly.
     */
    private static FlowStream pastTheValves(FlowsheetRun run, FlowStream in) {
        double pressure = in.pressure() - coil(run, "convection").get("valves");
        if (pressure >= in.pressure()) return in;
        var down = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> THERMO.heated(in, 0, pressure));
        return new FlowStream(down.temperature(), down.pressure(), down.amountsView(), in.enthalpy(), down.mass(), down.state(), down.tags());
    }

    /** The share of the hydrolysable chloride the two coils convert, one after the other. */
    private static double both(double convection, double radiant) {
        return 1 - (1 - convection) * (1 - radiant);
    }

    /**
     * The heater converts the crude's hydrolysable chloride to 1 - 1e-6 or better at its Auto size; the column's top holds it
     * on the sour water; the chlorine closes from the feed's tag to the products; the tear's passes with and without.
     */
    @Test void theSampleHeaterTurnsTheCrudesChlorideIntoTheSourWatersAcid() {
        var run = steady(Sample.RUN);
        var convection = coil(run, "convection");
        var radiant = coil(run, "radiant");
        double x = both(convection.get(SheetReactions.CONVERSION + "chloride_hydrolysis"), radiant.get(SheetReactions.CONVERSION + "chloride_hydrolysis"));
        var water = run.streams().get("WATER");
        int acid = tag("acid_chloride"), hydrolysable = tag("hydrolysable_chloride"), w = TAGS.water();
        double ph = run.reports().get("T-101").readings().get(SheetTags.PH);
        System.out.printf(Locale.ROOT, "WP8c sample: H-101 residence %.1f s convection, %.1f s radiant, chloride hydrolysis %.12f; sour water pH %.3f, chloride on it %.6g kg/s; passes %d%n",
                convection.get(SheetReactions.RESIDENCE), radiant.get(SheetReactions.RESIDENCE), x, ph, water.tags().get(acid, w), passes(run));
        for (var held : List.of("surface_coking", "ammonium_chloride", "thermal_cracking"))
            for (var readings : List.of(convection, radiant)) assertEquals(0.0, readings.get(SheetReactions.CONVERSION + held), held + " is held back on a sheet, read 0");
        assertEquals(0.0, run.reports().get("T-101").readings().get(SheetReactions.CONVERSION + "thermal_cracking"), "cracking held back in the sump");
        System.out.println("WP8c sample readings: H-101 " + readings(run, "H-101") + "; E-101 " + readings(run, "E-101") + "; T-101 residence " + run.reports().get("T-101").readings().get(SheetReactions.RESIDENCE));
        assertTrue(x >= 1 - 1e-6, "complete in the heater's two coils");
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
     * unit became the sample, batch 2026-11-24-test-world-desalter) in the facts gives each coil the volume the Auto rule gives
     * it at solve time, and so the same conversions; coils a quarter of theirs leave a share unconverted, which the sump
     * finishes (both printed). Each coil reacts as {@code FiredHeaterUnit} has it: the convection coil on its outlet before
     * its records, sizing the Auto heater on the whole heater's heat; the radiant coil on the reacted crossover.
     */
    @Test void theStoredSizeIsTheAutoSizeAndAQuarterCoilLeavesTheSumpItsShare() {
        var run = steady(Sample.RUN);
        var in = run.streams().get("crude 5");
        var crossover = run.streams().get("H-101 preheat");
        var reacted = run.streams().get("charge");
        var fired = crossover.withTags(in.tags());
        var out = reacted.withTags(crossover.tags());
        double convectionDuty = wholeDuty(in, fired);
        double radiantDuty = crossover.enthalpy() - in.enthalpy() + out.enthalpy() - crossover.enthalpy();
        var stored = new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 12.0, 48);
        var facts = SizingFacts.NONE.with("H-101", new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, UnitType.CABIN_HEATER, stored, null, new com.google.gson.JsonObject(), new com.google.gson.JsonObject()));
        var unit = Sample.SHEET.units().stream().filter(u -> u.id().equals("H-101")).findFirst().orElseThrow();
        var passages = SizedPassages.of(facts, unit, THERMO);
        double sizedConvection = passages.volume(FiredHeaterUnit.CONVECTION_DROP), sizedRadiant = passages.volume(FiredHeaterUnit.RADIANT_DROP);
        double autoConvection = SheetReactions.autoCoils(convectionDuty, DesignBasis.DEFAULT.designFlow(), FiredHeaterUnit.CONVECTION_DROP);
        double autoRadiant = SheetReactions.autoCoils(radiantDuty, DesignBasis.DEFAULT.designFlow(), FiredHeaterUnit.RADIANT_DROP);
        System.out.printf(Locale.ROOT, "WP8c H-101: duty %.4g MW (convection's Auto basis %.4g MW), Auto coils %.4f and %.4f m3, stored size's %.4f and %.4f m3%n", radiantDuty / 1e6, convectionDuty / 1e6,
                autoConvection, autoRadiant, sizedConvection, sizedRadiant);
        assertEquals(sizedConvection, autoConvection, 0, "the stored Auto size's convection coil is the Auto rule's");
        assertEquals(sizedRadiant, autoRadiant, 0, "the stored Auto size's radiant coil is the Auto rule's");
        // The coil's inlet is past the pass valves (batch 2026-12-11-crude-heater-outlet, D3): from crude 5 the conversion read
        // 0.924795, the run's 0.924298.
        var coilIn = pastTheValves(run, in);
        var convection = new Report();
        SheetReactions.side(THERMO, coilIn, fired, () -> sizedConvection, convection, "");
        assertEquals(coil(run, "convection").get(SheetReactions.CONVERSION + "chloride_hydrolysis"), convection.readings().get(SheetReactions.CONVERSION + "chloride_hydrolysis"), 1e-9, "the same convection conversion sized");
        var radiant = new Report();
        var a = SheetReactions.side(THERMO, crossover, out, () -> sizedRadiant, radiant, "");
        assertEquals(coil(run, "radiant").get(SheetReactions.CONVERSION + "chloride_hydrolysis"), radiant.readings().get(SheetReactions.CONVERSION + "chloride_hydrolysis"), 1e-9, "the same radiant conversion sized");
        assertEquals(a.tags().total(tag("hydrolysable_chloride")), reacted.tags().total(tag("hydrolysable_chloride")), CLOSE * in.tags().total(tag("hydrolysable_chloride")) + Double.MIN_NORMAL);
        var quarter = new Report();
        var q1 = SheetReactions.side(THERMO, coilIn, fired, () -> sizedConvection / 4, quarter, "");
        var q = SheetReactions.side(THERMO, q1, reacted.withTags(q1.tags()), () -> sizedRadiant / 4, new Report(), "");
        int h = tag("hydrolysable_chloride");
        double left = q.tags().total(h) / in.tags().total(h);
        // The sump finishes the rest at the bottoms' temperature for its residence time.
        var bottoms = run.streams().get("bottoms");
        double tau = run.reports().get("T-101").readings().get(SheetReactions.RESIDENCE);
        var first = (Reaction.FirstOrder) record("chloride_hydrolysis").law();
        double sump = Reaction.passage(first.k(bottoms.temperature()), tau);
        System.out.printf(Locale.ROOT, "WP8c quarter coils: convection residence %.1f s, %.4g of the chloride left; the sump at %.1f K for %.1f s converts %.10f of it, leaving %.3g%n",
                quarter.readings().get(SheetReactions.RESIDENCE), left, bottoms.temperature(), tau, sump, left * (1 - sump));
        assertTrue(left > 1e-3 && left < .05, "quarter coils leave about 1 %");
        assertTrue(sump > .999 && left * (1 - sump) < 1e-5, "the sump finishes it");
    }

    /**
     * An unsized heater's convection coil reacts in the coils of the heater it will be once sized (review D1 of batch
     * 2026-12-04-test-world-pump-control, owner's choice A): the run's convection residence is the stored Auto size's
     * convection coil, 71.5 m³, not the 47.9 m³ that the convection coil's own heat over a 30 % share gave.
     */
    @Test void anUnsizedConvectionCoilReactsInTheSizedHeatersCoil() {
        var run = steady(Sample.RUN);
        var in = run.streams().get("crude 5");
        var crossover = run.streams().get("H-101 preheat");
        var stored = new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 12.0, 48);
        var facts = SizingFacts.NONE.with("H-101", new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, UnitType.CABIN_HEATER, stored, null, new com.google.gson.JsonObject(), new com.google.gson.JsonObject()));
        var unit = Sample.SHEET.units().stream().filter(u -> u.id().equals("H-101")).findFirst().orElseThrow();
        double volume = SizedPassages.of(facts, unit, THERMO).volume(FiredHeaterUnit.CONVECTION_DROP);
        assertEquals(71.5, volume, .05, "the cabin's convection coil");
        // The coil's inlet is past the pass valves (batch 2026-12-11-crude-heater-outlet, D3): 345.6146 s from crude 5, 347.7740 s in the run.
        double tau = SheetReactions.residence(volume, pastTheValves(run, in), crossover);
        assertEquals(tau, coil(run, "convection").get(SheetReactions.RESIDENCE), 1e-9 * tau, "the run's convection residence is the sized coil's");
    }

    /**
     * A heater's hydrolysis is the record's law on Simpson's mean over each Auto coil's residence time, to the bit; the
     * asphaltenes and resins, which no record turns into cores at a heat side, pass unchanged; the chlorine closes on the
     * heater.
     */
    @Test void aHeatersConversionIsTheRecordsLawOnSimpsonsMean() {
        var run = steady(Sample.RUN);
        var in = run.streams().get("crude 5");
        var crossover = run.streams().get("H-101 preheat");
        var out = run.streams().get("charge");
        var first = (Reaction.FirstOrder) record("chloride_hydrolysis").law();
        // The convection coil's inlet is past the pass valves (batch 2026-12-11-crude-heater-outlet, D3): its residence was 345.6146 s
        // from crude 5, against the run's 347.7740 s.
        var coilIn = pastTheValves(run, in);
        double t0 = coilIn.temperature(), tm = crossover.temperature(), t1 = out.temperature();
        // The convection coil sizes the Auto heater on the heat to the radiant coil's set outlet; the radiant coil on both coils' heat.
        double convectionDuty = wholeDuty(in, crossover);
        double radiantDuty = crossover.enthalpy() - in.enthalpy() + out.enthalpy() - crossover.enthalpy();
        double tauConvection = SheetReactions.residence(SheetReactions.autoCoils(convectionDuty, DesignBasis.DEFAULT.designFlow(), FiredHeaterUnit.CONVECTION_DROP), coilIn, crossover);
        double tauRadiant = SheetReactions.residence(SheetReactions.autoCoils(radiantDuty, DesignBasis.DEFAULT.designFlow(), FiredHeaterUnit.RADIANT_DROP), crossover, out);
        var convection = coil(run, "convection");
        var radiant = coil(run, "radiant");
        assertEquals(tauConvection, convection.get(SheetReactions.RESIDENCE), 0, "the convection coil's residence time");
        assertEquals(tauRadiant, radiant.get(SheetReactions.RESIDENCE), 0, "the radiant coil's residence time");
        double xc = Reaction.passage(first.k(t0, (t0 + tm) / 2, tm), tauConvection);
        double xr = Reaction.passage(first.k(tm, (tm + t1) / 2, t1), tauRadiant);
        assertEquals(xc, convection.get(SheetReactions.CONVERSION + "chloride_hydrolysis"), 0, "X on Simpson's mean, convection");
        assertEquals(xr, radiant.get(SheetReactions.CONVERSION + "chloride_hydrolysis"), 0, "X on Simpson's mean, radiant");
        double x = both(xc, xr);
        System.out.printf(Locale.ROOT, "WP8c H-101 law: %.1f K to %.1f K to %.1f K, tau %.1f and %.1f s, X %.12f and %.12f, both %.12f; oil liquid %.4f and %.4f m3/s%n", t0, tm, t1, tauConvection, tauRadiant,
                xc, xr, x, SheetReactions.oilFlow(in), SheetReactions.oilFlow(out));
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
        var plainSheet = SheetFixture.plainSample();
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
