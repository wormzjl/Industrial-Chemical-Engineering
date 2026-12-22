package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The bed solve on the engine's thermo against the plan's anchors (K3 part 2; work plan section 4, "Numbers to expect"): the
 * diesel on the designed chelated catalyst at 6 MPa and space velocity 1.67 (the law check: about 17, 4 and 0 mg/kg of sulfur
 * at 335, 345 and 355 °C); the pilot gas oil on the reference catalyst at 370 °C and 10 MPa (3600 mg/kg at space velocity 4.58,
 * 450 at 0.85); Mohanty's plant cracked with recycle on silica-alumina (diesel 50.5, jet fuel 29.4, naphtha 15.8, butanes 4.5
 * wt%); the law check's two hydraulic beds (23.7 and 120.3 mbar/m, wetting 0.53 and 1.00); and the cost targets, three flashes
 * a zone and under 400 march steps a zone. The law check's numbers are isothermal: the sulfur and cracking anchors run on the
 * engine held at the inlet's temperature ({@link Isothermal}), and the diesel once more adiabatic for its rise.
 */
class BedSolveAnchorsTest {
    private static final EngineBedThermo THERMO = new EngineBedThermo(FluidTestSupport.model(CATALOG, PACKAGE).on(BedSolvePlugTest.AXIS.components(), false));
    /** The bed's axis on the engine's own components and order. */
    private static final BedTable.Axis AXIS = THERMO.axis(CATALOG.tags());
    private static final List<Reaction> CATALYTIC = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();

    /** The engine with its PH flash held at one temperature and no rise: the law check's isothermal plug on the engine's phases. */
    record Isothermal(EngineBedThermo engine, double kelvin) implements BedThermo {
        @Override public List<String> components() { return engine.components(); }
        @Override public Flash tp(double k, double pascal, double[] moles, Runnable checkpoint) { return engine.tp(k, pascal, moles, checkpoint); }
        @Override public Flash ph(double pascal, double joule, double[] moles, double guessKelvin, Runnable checkpoint) { return engine.tp(kelvin, pascal, moles, checkpoint); }
        @Override public double standardDensity(double[] moles) { return engine.standardDensity(moles); }
        @Override public double heatCapacity(Phases phases) { return Double.POSITIVE_INFINITY; }
    }

    record Run(BedSolve.Solved solved, long steps, long flashes) {
        BedTable.Zone zone() { return solved.table().zones().get(0); }
    }

    /** A one-zone bed of {@code kilograms} of {@code catalyst} in a vessel of {@code diameter} m, set {@code height} m. */
    private static ReactorDesign oneZone(CatalystDesign catalyst, double kilograms, double diameter, double height, double pascal) {
        return new ReactorDesign(diameter, List.of(new ReactorDesign.Zone(height, Optional.of(catalyst), kilograms)), List.of(), List.of(), new ReactorDesign.Sets(pascal, new double[0]));
    }

    /** Solves {@code design} on {@code thermo} with the oil {@code feed} and {@code hydrogen} mol/s of hydrogen entering at {@code kelvin}. */
    /** The probes the next {@link #solve} on this thread passes (null: none). */
    private static final ThreadLocal<BedSolve.Probes> PROBES = new ThreadLocal<>();

    private static Run solve(BedThermo thermo, ReactorDesign design, List<Reaction> records, BedStream feed, double hydrogen, double kelvin) {
        var gas = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        gas.moles()[AXIS.hydrogen()] = hydrogen;
        var flash = THERMO.tp(kelvin, design.sets().outletPascal(), feed.plus(gas).moles(), () -> { });
        if (flash instanceof BedThermo.Refused r) fail("the inlet at " + kelvin + " K: " + r.reason());
        var inlet = new BedStream(feed.moles(), feed.tags(), ((Phases) flash).enthalpy());
        var catalysts = BedSolve.Catalysts.of(design, CATALYSTS);
        var states = java.util.Collections.nCopies(design.zones().size(), CatalystState.fresh(1));
        var inputs = new BedSolve.Inputs(design, catalysts, records, AXIS, BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS), states, inlet,
                new BedStream(gas.moles(), gas.tags(), 0), List.of(), 20);
        boolean enabled = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        long steps0 = SolverDiagnostics.bedMarchSteps.sum(), flashes0 = SolverDiagnostics.bedFlashes.sum();
        var outcome = BedSolve.solve(inputs, thermo, () -> { }, PROBES.get());
        long steps = SolverDiagnostics.bedMarchSteps.sum() - steps0, flashes = SolverDiagnostics.bedFlashes.sum() - flashes0;
        SolverDiagnostics.ENABLED = enabled;
        if (outcome instanceof BedSolve.Refused r) fail("refused at " + kelvin + " K: " + r.reason());
        System.out.printf("BITS anchor solve at %s K on %d records: %08x%n", kelvin, records.size(), BedBits.of((BedSolve.Solved) outcome));
        return new Run((BedSolve.Solved) outcome, steps, flashes);
    }

    private static BedStream gasOf(double hydrogen) {
        var gas = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        gas.moles()[AXIS.hydrogen()] = hydrogen;
        return gas;
    }

    /** {@code kilograms} per second of {@code f} on the engine's axis, its sulfur in the law check's three classes. */
    private static BedStream oil(Feed f, double kilograms) {
        var plug = BedSolvePlugTest.streams(f, new Op(600, 1e6, 1e6, 1, 0, "three", 1), Properties.of(CASES.getAsJsonObject("sulfurPlug").getAsJsonObject("properties")), kilograms, null);
        return onEngine(plug[0]);
    }

    /** A stream on the plug test's axis moved onto the engine's, by component and tag name (moles kept; the tags by carrier). */
    private static BedStream onEngine(BedStream s) {
        var from = BedSolvePlugTest.AXIS;
        var out = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        for (int i = 0; i < from.components().size(); i++) {
            int j = AXIS.components().indexOf(from.components().get(i));
            out.moles()[j] = s.moles()[i];
            for (int t = 0; t < from.tags().size(); t++) out.tags()[AXIS.tag(from.tags().get(t))][j] = s.tags()[t][i];
        }
        return new BedStream(out.moles(), out.tags(), s.enthalpy());
    }

    /**
     * The law check's {@code distillate}: rows of (from K, to K, mass) laid on the cuts by boiling range, the medium crude's
     * per-cut contents (the fixture's residue feed carries them for every cut), the sulfur scaled to {@code sulfur}, no resins or
     * asphaltenes (a distillate: no bound class). {@code nitrogenAndMetals} false clears nitrogen and metals.
     */
    private static Feed distillate(double[][] rows, double sulfur, boolean nitrogenAndMetals) {
        var base = Feed.of(CASES.getAsJsonObject("bedCut").getAsJsonObject("feed"));
        var k = CASES.getAsJsonObject("kernel");
        double[] lo = array(k.getAsJsonArray("lo")), hi = array(k.getAsJsonArray("hi"));
        double[] w = new double[12];
        for (var r : rows) for (int i = 0; i < 12; i++) {
            double a = lo[i] + 273.15, b = i == 11 ? 1200 : hi[i] + 273.15;
            w[i] += r[2] * Math.max(0, Math.min(r[1], b) - Math.max(r[0], a)) / (r[1] - r[0]);
        }
        double total = Arrays.stream(w).sum();
        for (int i = 0; i < 12; i++) w[i] /= total;
        double s = 0;
        for (int i = 0; i < 12; i++) s += w[i] * base.sulfur()[i];
        double[] sulfurs = new double[12], zero = new double[12];
        for (int i = 0; i < 12; i++) sulfurs[i] = base.sulfur()[i] * sulfur / s;
        return new Feed(w, sulfurs, nitrogenAndMetals ? base.nitrogen() : zero, nitrogenAndMetals ? base.nickel() : zero, nitrogenAndMetals ? base.vanadium() : zero, zero, zero);
    }

    private static List<Reaction> sulfurRecords() {
        return BedSolvePlugTest.records("desulfurisation_easy", "desulfurisation_hindered", "desulfurisation_refractory", "desulfurisation_bound");
    }

    /** The diesel's bed: 2000 kg of the chelated catalyst in a vessel of 1 m, its oil at space velocity 1.67 and its gas the law check's. */
    private static Run diesel(BedThermo thermo, double kelvin, List<Reaction> records) {
        var c = CASES.getAsJsonObject("sulfurPlug");
        var feed = Feed.of(c.getAsJsonObject("feed"));
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        var p = pellet("chelated");
        double kilograms = op.lhsv() * 999 * properties.gravity() * (2000 / p.bulkDensity()) / 3600;
        double hydrogen = op.gasToOil() / NORMAL_CUBIC_METRE / (999 * properties.gravity()) * kilograms;
        return solve(thermo, oneZone(design("chelated"), 2000, 1, 7, op.pascal()), records, oil(feed, kilograms), hydrogen, kelvin);
    }

    /** The diesel's bed with thermowells at {@code fractions} of its filled height. */
    private static Run dieselWithWells(BedThermo thermo, double kelvin, List<Reaction> records, double... fractions) {
        var c = CASES.getAsJsonObject("sulfurPlug");
        var feed = Feed.of(c.getAsJsonObject("feed"));
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        var p = pellet("chelated");
        double kilograms = op.lhsv() * 999 * properties.gravity() * (2000 / p.bulkDensity()) / 3600;
        double hydrogen = op.gasToOil() / NORMAL_CUBIC_METRE / (999 * properties.gravity()) * kilograms;
        double filled = ReactorDesign.filledHeight(2000, 1, p.bulkDensity());
        var wells = new ArrayList<ReactorDesign.Thermowell>();
        for (double f : fractions) wells.add(new ReactorDesign.Thermowell(0, f * filled));
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), wells, new ReactorDesign.Sets(op.pascal(), new double[0]));
        return solve(thermo, design, records, oil(feed, kilograms), hydrogen, kelvin);
    }

    private static double dieselLiquidShare(double kelvin) {
        var c = CASES.getAsJsonObject("sulfurPlug");
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        double kilograms = op.lhsv() * 999 * properties.gravity() * (2000 / pellet("chelated").bulkDensity()) / 3600;
        double hydrogen = op.gasToOil() / NORMAL_CUBIC_METRE / (999 * properties.gravity()) * kilograms;
        var phases = (Phases) THERMO.tp(kelvin, op.pascal(), oil(Feed.of(c.getAsJsonObject("feed")), kilograms).plus(gasOf(hydrogen)).moles(), () -> { });
        double liquid = 0;
        for (int i : AXIS.cutIndices()) liquid += phases.liquidMoles()[i] * AXIS.molarMass()[i];
        return liquid / kilograms;
    }

    @Test void theDieselsSulfurAtThreeTemperatures() {
        var feed = Feed.of(CASES.getAsJsonObject("sulfurPlug").getAsJsonObject("feed"));
        double sulfurIn = feed.mix(feed.sulfur());
        // the law check's own extents ln(S in / S out) on check 2's case in three classes (its plug: 21, 4.6 and 0.6 mg/kg)
        double[] celsius = {335, 345, 355}, law = {6.084761158160708, 7.62042238339807, 9.62830724421346}, lefts = new double[3];
        // the plant read (check 2): 8 to 14 mg/kg over 335 to 355 C from 0.55 to 0.99 wt% (catalyst and pressure not printed)
        double readLow = Math.log(sulfurIn * 1e6 / 14), readHigh = Math.log(sulfurIn * 1e6 / 8);
        for (int k = 0; k < celsius.length; k++) {
            double kelvin = celsius[k] + 273.15;
            var held = diesel(new Isothermal(THERMO, kelvin), kelvin, sulfurRecords());
            var adiabatic = diesel(THERMO, kelvin, CATALYTIC);
            double left = sulfurIn * (1 - held.solved().readings().sulfur()) * 1e6, leftAdiabatic = sulfurIn * (1 - adiabatic.solved().readings().sulfur()) * 1e6;
            var zone = adiabatic.zone();
            System.out.printf("BAND diesel at %.0f C: oil in the liquid at the inlet %.3f%n", celsius[k], dieselLiquidShare(kelvin));
            System.out.printf("BAND diesel at %.0f C: isothermal %.2f mg/kg (law check %.2f), wetting %.3f, steps %d; adiabatic with every record %.3f mg/kg, rise %.2f K, wetting %.3f, steps %d, flashes %d, notices %s%n",
                    celsius[k], left, sulfurIn * DeterministicMath.exp(-law[k]) * 1e6, held.zone().wetting(), held.steps(), leftAdiabatic, zone.outletKelvin() - zone.inletKelvin(), zone.wetting(), adiabatic.steps(), adiabatic.flashes(),
                    adiabatic.solved().table().notices());
            lefts[k] = left;
            for (var run : List.of(held, adiabatic)) {
                assertEquals(3, run.flashes(), "three flashes a zone");
                assertTrue(run.steps() < 400, "under 400 march steps a zone, got " + run.steps());
            }
            assertTrue(zone.outletKelvin() - zone.inletKelvin() > 30, "the adiabatic bed's rise");
            assertTrue(leftAdiabatic <= left, "the adiabatic bed, hotter, leaves no more than the isothermal one");
        }
        // The zone's one state (the owner, 2026-12-12): a thermowell reads the march's own temperature at its depth, each half
        // scaled so its ends meet the flashes (the main thread's ruling). The reference: a flash at a quarter and three quarters
        // of the catalyst on the extents marched so far, as the half-way flash is made (the probe marches each half in two).
        for (double kelvin : new double[]{335 + 273.15, 355 + 273.15}) {
            var quarters = new ArrayList<double[]>();
            PROBES.set(new BedSolve.Probes(null, quarters));
            Run run;
            try {
                run = dieselWithWells(THERMO, kelvin, CATALYTIC, .25, .5, .75);
            } finally {
                PROBES.remove();
            }
            var zone = run.solved().table().zones().get(0);
            double[] flashAt = new double[3];
            for (var q : quarters) flashAt[(int) Math.round(q[1] * 4) - 1] = q[2];
            for (int k : new int[]{0, 2}) {
                double well = zone.wellKelvin()[k];
                System.out.printf("BAND diesel adiabatic at %.0f C, depth %.2f: the well %.2f K, a flash there %.2f K (%+.2f K)%n", kelvin - 273.15, (k + 1) / 4.0, well, flashAt[k], well - flashAt[k]);
                assertEquals(flashAt[k], well, 3, "the well within 3 K of a flash at its depth");
            }
            System.out.printf("BAND diesel adiabatic at %.0f C: inlet %.2f, half %.2f (the well there %.2f), outlet %.2f, mean over the catalyst %.2f%n",
                    kelvin - 273.15, zone.inletKelvin(), zone.halfKelvin(), zone.wellKelvin()[1], zone.outletKelvin(), zone.meanKelvin());
            assertEquals(zone.halfKelvin(), zone.wellKelvin()[1], 1e-9 * zone.halfKelvin(), "the well at half-way reads the half-way flash");
        }
        // Bands on the extent (the main thread, 2026-12-12), after the factor split (theDieselAndPilotMissesSplitIntoFactors):
        // against the law check -10, -12 and -15 % (its check 2 is fully wetted; the code's bed wets 0.79: a factor 0.84 on the
        // extent; the liquid share, the liquid's flow and density 1.03 together; the hydrogen sulfide term 1.03); against the
        // plant's read band, 345 C inside it, 335 and 355 C 16 % beyond its edges.
        for (int k = 0; k < celsius.length; k++) {
            double extent = Math.log(sulfurIn * 1e6 / lefts[k]), edge = extent < readLow ? readLow : extent > readHigh ? readHigh : extent;
            System.out.printf("BAND diesel at %.0f C: extent %.4f, the law check's %.4f (%+.1f %%), the read band %.3f to %.3f (%+.1f %% beyond it)%n", celsius[k], extent, law[k],
                    (extent / law[k] - 1) * 100, readLow, readHigh, (extent / edge - 1) * 100);
            assertEquals(law[k], extent, .2 * law[k], "the extent within 20 % of the law check's at " + celsius[k] + " C");
            assertEquals(edge, extent, .2 * edge, "the extent within 20 % of the plant's read band at " + celsius[k] + " C");
        }
    }

    /**
     * Korsten and Hoffmann's pilot (the law check's check 1): their gas oil (2.00 wt% sulfur, 245 to 617 °C) on the reference
     * catalyst at 370 °C and 10 MPa, at their tube's mass flux (0.0572 kg/(m² s) at space velocity 0.85): one item fills the
     * height that gives it (100 kg). The law check: 3600 mg/kg at space velocity 4.58 with 410 Nl/kg of hydrogen (measured 4000), 450 at
     * 0.85 with 1135 (measured 500).
     */
    @Test void thePilotGasOil() {
        double[][] rows = {{518.15, 626.15, .10}, {626.15, 738.15, .20}, {738.15, 797.15, .20}, {797.15, 824.15, .20}, {824.15, 856.15, .20}, {856.15, 890.15, .10}};
        var feed = distillate(rows, .02, true);
        double kelvin = 643.15, pascal = 10e6;
        var reference = design("reference");
        double bulk = pellet("reference").bulkDensity(), height = .0572 * 3600 / (.85 * bulk);
        double diameter = Math.sqrt(4 * 100 / (bulk * height * Math.PI)) * 1.0001;
        // space velocity, gas (Nl/kg), the law check's sulfur left (mg/kg, its pilot function today), the paper's measured point
        double[][] cases = {{4.58, 410, 3752.9923110695586, 4000}, {.85, 1135, 376.3433382165775, 500}};
        for (var c : cases) {
            double kilograms = c[0] * 100 / 3600, hydrogen = c[1] * 1e-3 / NORMAL_CUBIC_METRE * kilograms;
            var run = solve(new Isothermal(THERMO, kelvin), oneZone(reference, 100, diameter, 1, pascal), sulfurRecords(), oil(feed, kilograms), hydrogen, kelvin);
            double left = .02 * (1 - run.solved().readings().sulfur()) * 1e6;
            var phases = (Phases) THERMO.tp(kelvin, pascal, oil(feed, kilograms).plus(gasOf(hydrogen)).moles(), () -> { });
            double liquid = 0;
            for (int i : AXIS.cutIndices()) liquid += phases.liquidMoles()[i] * AXIS.molarMass()[i];
            System.out.printf("BAND pilot at space velocity %.2f, %.0f Nl/kg: %.0f mg/kg (law check %.0f); oil in the liquid %.3f; wetting %.3f; steps %d; flashes %d%n", c[0], c[1], left, c[2],
                    liquid / kilograms, run.zone().wetting(), run.steps(), run.flashes());
            // Bands on the extent ln(S in / S out), after the factor split: the code +5.3 and +6.8 % on the law check's (the
            // engine's liquid denser and its flow smaller: 1.05 and 1.08 at 0.85), +9.5 and +15 % on the paper's points.
            double extent = Math.log(20000 / left), lawExtent = Math.log(20000 / c[2]), read = Math.log(20000 / c[3]);
            System.out.printf("BAND pilot at %.2f: extent %.4f, the law check's %.4f (%+.1f %%), the paper's %.4f (%+.1f %%)%n", c[0], extent, lawExtent, (extent / lawExtent - 1) * 100, read,
                    (extent / read - 1) * 100);
            assertEquals(lawExtent, extent, .1 * lawExtent, "the extent within 10 % of the law check's");
            assertEquals(read, extent, .2 * read, "the extent within 20 % of the paper's");
            assertEquals(3, run.flashes(), "three flashes a zone");
            assertTrue(run.steps() < 400, "under 400 march steps a zone, got " + run.steps());
        }
    }

    /** A recycle run's products (wt% of the products), its per-pass conversion of the heavy cuts, the recycle over the fresh feed, the last cycle. */
    record Plant(double diesel, double jet, double naphtha, double butanes, double perPass, double recycle, int passes, long steps, long flashes, BedCycle.CycleResult last) {
    }

    /** Mohanty's gas oil (563 to 838 K) on the cuts, its sulfur 1.44 wt%, no nitrogen or metals (a second stage's feed). */
    private static Feed mohantyGasOil() {
        double[] vol = {1.5, 3.0, 4.0, 9.5, 14.5, 15.5, 18.5, 14.0, 11.0, 5.2, 3.3}, sgs = {.86, .86, .88, .88, .90, .91, .92, .93, .94, .95, .96};
        double[][] rows = new double[vol.length][];
        for (int n = 0; n < vol.length; n++) rows[n] = new double[]{563 + 25 * n, 588 + 25 * n, vol[n] * sgs[n]};
        return distillate(rows, .0144, false);
    }

    /**
     * The fresh oil {@code fresh} cracked to extinction above pc07 on {@code thermo}'s {@code axis}: the cuts above pc07 go back
     * to the inlet until the recycle settles; hydrogen a tenth of the oil's mass. Only the cracking record.
     */
    private static Plant recycle(BedThermo thermo, BedTable.Axis axis, BedStream fresh, ReactorDesign design, double kelvin) {
        int n = axis.components().size(), tags = axis.tags().size();
        int[] cuts = axis.cutIndices();
        double[] m = axis.molarMass();
        var records = BedSolvePlugTest.records("hydrocracking");
        var catalysts = BedSolve.Catalysts.of(design, CATALYSTS);
        var cutsOf = BedSolve.Cuts.of(CATALOG, PACKAGE, axis);
        double freshKg = fresh.mass(m), pascal = design.sets().outletPascal();
        var recycle = BedStream.empty(n, tags);
        BedCycle.CycleResult result = null;
        long steps = 0, flashes = 0;
        double change = 1, heavyIn = 0;
        int passes = 0;
        for (; passes < 200 && change > 1e-9; passes++) {
            var inlet = fresh.plus(recycle);
            var gas = BedStream.empty(n, tags);
            gas.moles()[axis.hydrogen()] = .1 * inlet.mass(m) / m[axis.hydrogen()];
            var flash = thermo.tp(kelvin, pascal, inlet.plus(gas).moles(), () -> { });
            if (flash instanceof BedThermo.Refused r) fail("the inlet: " + r.reason());
            var states = java.util.Collections.nCopies(design.zones().size(), CatalystState.fresh(1));
            var inputs = new BedSolve.Inputs(design, catalysts, records, axis, cutsOf, states, new BedStream(inlet.moles(), inlet.tags(), ((Phases) flash).enthalpy()),
                    gas, List.of(), 20);
            boolean enabled = SolverDiagnostics.ENABLED;
            SolverDiagnostics.ENABLED = true;
            long s0 = SolverDiagnostics.bedMarchSteps.sum(), f0 = SolverDiagnostics.bedFlashes.sum();
            var outcome = BedSolve.solve(inputs, thermo, () -> { });
            steps = SolverDiagnostics.bedMarchSteps.sum() - s0;
            flashes = SolverDiagnostics.bedFlashes.sum() - f0;
            SolverDiagnostics.ENABLED = enabled;
            if (outcome instanceof BedSolve.Refused r) fail("refused: " + r.reason());
            var table = ((BedSolve.Solved) outcome).table();
            var entries = table.zones().get(0).entries();
            int words = BedTable.words(axis.components().size()), crackBits = 0;
            for (int r = 0; r < records.size(); r++)
                if (records.get(r).law() instanceof Reaction.Catalytic law && law.family() == Reaction.Catalytic.Family.HYDROCRACKING)
                    for (int c = 0; c < axis.components().size(); c++) if (BedTable.bit(entries.mask(), r, words, c)) crackBits++;
            assertTrue(crackBits > 0, "the silica-alumina zone cracks");
            double seconds = 5;
            result = BedCycle.step(table, new BedCycle.Taken(inlet.times(seconds), gas.times(seconds), BedStream.empty(n, tags), seconds), 1e12, design);
            var next = BedStream.empty(n, tags);
            heavyIn = 0;
            for (int k = 7; k < cuts.length; k++) {
                heavyIn += inlet.moles()[cuts[k]] * m[cuts[k]];
                next.moles()[cuts[k]] = result.effluent().moles()[cuts[k]] / seconds;
                for (int t = 0; t < tags; t++) next.tags()[t][cuts[k]] = result.effluent().tags()[t][cuts[k]] / seconds;
            }
            change = Math.abs(next.mass(m) - recycle.mass(m)) / freshKg;
            recycle = next;
        }
        assertTrue(change <= 1e-9, "the recycle settles");
        System.out.printf("BITS recycle at %s K, %d passes: effluent %08x%n", kelvin, passes, BedBits.of(result.effluent()));
        BedCycleConservationTest.closes(axis, result, "a cracked table on the axis");
        double[] out = result.effluent().moles(), p = new double[7];
        for (int k = 0; k < 7; k++) p[k] = out[cuts[k]] * m[cuts[k]];
        double butanes = out[axis.butanes()] * m[axis.butanes()], pentanes = out[axis.pentanes()] * m[axis.pentanes()];
        double total = butanes + pentanes + Arrays.stream(p).sum();
        return new Plant((.63 * p[4] + p[5] + p[6]) / total * 100, (p[2] + p[3] + .37 * p[4]) / total * 100, (pentanes + p[0] + p[1]) / total * 100, butanes / total * 100,
                1 - recycle.mass(m) / heavyIn, recycle.mass(m) / freshKg, passes, steps, flashes, result);
    }

    private static void print(String what, Plant r) {
        System.out.printf("BAND %s: diesel %.2f, jet fuel %.2f, naphtha %.2f, butanes %.2f wt%%; %.1f %% per pass, recycle %.1f %% of the fresh feed, %d passes; steps %d, flashes %d%n",
                what, r.diesel(), r.jet(), r.naphtha(), r.butanes(), r.perPass() * 100, r.recycle() * 100, r.passes(), r.steps(), r.flashes());
    }

    /**
     * Mohanty's plant, like with like (the main thread's ruling of 2026-12-12). (a) The code's cracking on an all-liquid
     * isothermal thermo against the law check's own series cracking ({@code crack()}) on the same kernel set, silica-alumina's
     * (A 1.0, B 1.0, C 0.37, Stangeland's form: the code has no other), at the code's per-pass conversion: a tight band. (b) The
     * same kernel on the engine, held at 380 °C and 15 MPa (mine: the plant's are not used by the law check): no band to the
     * plant (diesel 50.5, jet fuel 29.4, naphtha 15.8, butanes 4.5 wt%), whose catalyst's kind is not printed; the
     * silica-alumina kernel is fitted to a distillate-selective catalyst. The code's numbers are pinned so a later move shows.
     */
    /**
     * A runaway (review K3R-09): Mohanty's gas oil once through the silica-alumina bed, adiabatic on the engine with every
     * catalytic record, at inlets up to 450 °C. No stop above the catalyst's limit any more; a zone past the limit (773 K) is
     * marked EXCURSION. Here the half-way flash finds no liquid (DRY_ZONE), so the second half has no rates: the bed has no law
     * for vapour-phase hydrotreating.
     */
    @Test void aRunawayRunsPastTheOldStop() {
        var silica = withSupport(design("reference"), "silica_alumina");
        double catalyst = 2000, fresh = .4 * catalyst / 3600;
        var design = oneZone(silica, catalyst, 1, 7, 15e6);
        var oil = oil(mohantyGasOil(), fresh);
        double hydrogen = .1 * oil.mass(AXIS.molarMass()) / AXIS.molarMass()[AXIS.hydrogen()];
        for (double celsius : new double[]{400, 425, 450}) {
            var run = solve(THERMO, design, CATALYTIC, oil, hydrogen, celsius + 273.15);
            var zone = run.zone();
            boolean excursion = run.solved().table().notices().contains(BedTable.Notice.EXCURSION);
            System.out.printf("RUNAWAY silica-alumina at %.0f C: outlet %.2f K (rise %.2f K), mean %.2f K, steps %d, flashes %d, notices %s%n",
                    celsius, zone.outletKelvin(), zone.outletKelvin() - zone.inletKelvin(), zone.meanKelvin(), run.steps(), run.flashes(), run.solved().table().notices());
            assertTrue(Double.isFinite(zone.outletKelvin()) && Double.isFinite(zone.meanKelvin()));
            if (zone.outletKelvin() > 773.15) assertTrue(excursion, "a zone past its catalyst's limit is marked");
        }
    }

    @Test void mohantysPlantLikeWithLike() {
        var feed = mohantyGasOil();
        var silica = withSupport(design("reference"), "silica_alumina");
        double catalyst = 2000, fresh = .4 * catalyst / 3600, kelvin = 653.15, pascal = 15e6;
        var design = oneZone(silica, catalyst, 1, 7, pascal);
        var liquidAxis = BedSolvePlugTest.AXIS;
        var allLiquid = new IsothermalBedThermo(liquidAxis, kelvin, 700, 3e-4, 30, 1.6e-5, BedSolvePlugTest.cutDensity());
        var a = recycle(allLiquid, liquidAxis, BedSolvePlugTest.streams(feed, new Op(600, 1e6, 1e6, 1, 0, "three", 1),
                Properties.of(CASES.getAsJsonObject("sulfurPlug").getAsJsonObject("properties")), fresh, null)[0], design, kelvin);
        print("Mohanty (a), all liquid", a);
        var b = recycle(new Isothermal(THERMO, kelvin), AXIS, oil(feed, fresh), design, kelvin);
        print("Mohanty (b), the engine", b);
        // (a): the law check's series cracking on the same set at 65.7 % per pass: diesel 56.31, jet fuel 34.67, naphtha 7.37,
        // butanes 1.64 wt% (tools/catalyst-law crack() with rateS(1.0) and products(j, 1.0, 0.37, stangeland), recycle to extinction)
        assertEquals(.657, a.perPass(), .001, "the per-pass conversion the law check's line is taken at");
        double[][] law = {{a.diesel(), 56.31}, {a.jet(), 34.67}, {a.naphtha(), 7.37}, {a.butanes(), 1.64}};
        for (var l : law) assertEquals(l[1], l[0], .1, "the code's cracking against the law check's own line");
        // (b): pinned, the code's own numbers on the engine (the carriers' liquid share slows the lighter cuts' cracking)
        double[][] pinned = {{b.diesel(), 60.37}, {b.jet(), 32.14}, {b.naphtha(), 6.15}, {b.butanes(), 1.34}};
        for (var l : pinned) assertEquals(l[1], l[0], .05, "the engine case as pinned");
        assertEquals(3, a.flashes(), "three flashes a zone");
        assertTrue(a.steps() < 400 && b.steps() < 400, "under 400 march steps a zone, got " + a.steps() + " and " + b.steps());
    }

    /**
     * The factor split of a sulfur anchor (the main thread's request of 2026-12-12): at the half-zone state of the engine case
     * beside the law check's at the same point (its plug at half the catalyst), the sulfur extent {@code ln(S in / S out)} of
     * the classes after each swap from the law check's value to the engine's: the sites, the dissolved hydrogen, the dissolved
     * hydrogen sulfide, the wetting, the viscosity (the effectiveness), the liquid share of each carrier, the liquid's mass flow
     * and its density (the residence). The last line is the code's half-zone estimate; the solve's own extent follows it.
     */
    private static double[] split(String name, Feed f, Op op, Properties props, Pellet pellet, BedSolve.HalfProbe probe, double oilKilograms, double catalystKilograms,
                                  double codeOut) {
        var law = sulfur(f, pellet, op, props, i -> sulfurClasses(f, i, "three"), fresh(pellet), false);
        var half = sulfur(f, pellet, op.withLhsv(2 * op.lhsv()), props, i -> sulfurClasses(f, i, "three"), fresh(pellet), false);
        double gas = op.gasToOil() / NORMAL_CUBIC_METRE / (999 * props.gravity()), made = (half.in() - half.out()) / com.wormzjl.icheme.science.catalyst.Wear.SULFUR;
        double sulfide = op.pascal() * made / (gas + made) / props.sulfideHenry(), hydrogen = op.hydrogenPascal() / props.hydrogenHenry();
        double tauLaw = residence(pellet, op, props), tauCode = catalystKilograms / probe.liquidVolumeFlow();
        var liquids = new BedKinetics.Liquid[]{
                new BedKinetics.Liquid(op.kelvin(), props.viscosity(), hydrogen, sulfide, op.wet()),
                null,
                new BedKinetics.Liquid(op.kelvin(), props.viscosity(), probe.hydrogen(), sulfide, op.wet()),
                new BedKinetics.Liquid(op.kelvin(), props.viscosity(), probe.hydrogen(), probe.hydrogenSulfide(), op.wet()),
                new BedKinetics.Liquid(op.kelvin(), props.viscosity(), probe.hydrogen(), probe.hydrogenSulfide(), probe.wetting()),
                new BedKinetics.Liquid(probe.kelvin(), probe.viscosity(), probe.hydrogen(), probe.hydrogenSulfide(), probe.wetting())};
        String[] stages = {"the law check at its half-zone state", "the code's sites", "dissolved hydrogen", "dissolved hydrogen sulfide and its term", "wetting",
                "viscosity (effectiveness)", "the carriers' liquid share", "the liquid's mass flow", "the liquid's density (= the code's half-zone state)"};
        double[] out = new double[stages.length];
        double in = 0;
        for (int i = 0; i < f.w().length; i++) {
            if (!(f.w()[i] > 0)) continue;
            var classes = sulfurClasses(f, i, "three");
            int carrier = AXIS.cutIndices()[i];
            for (int c = 0; c < classes.size(); c++) {
                var k = classes.get(c);
                if (!(k.share() > 0)) continue;
                double s0 = f.w()[i] * f.sulfur()[i] * k.share();
                in += s0;
                final int record = c;
                var pc = probe.classes().stream().filter(x -> x.record() == record && x.carrier() == carrier).findFirst().orElseThrow();
                double[] u = new double[stages.length];
                for (int j = 0; j <= 5; j++) {
                    var pores = j == 0 ? fresh(pellet) : probe.pores();
                    var liquid = j == 0 ? liquids[0] : j == 1 ? liquids[0] : liquids[j];
                    u[j] = BedKinetics.first(k.row(), pellet, REFERENCE, pores, liquid, k.diameter()).constant() * tauLaw;
                }
                u[6] = u[5] * pc.liquidShare();
                u[7] = u[6] * oilKilograms / probe.liquidMass();
                u[8] = u[6] * tauCode / tauLaw;
                for (int j = 0; j < stages.length; j++) out[j] += s0 * DeterministicMath.exp(-u[j]);
            }
        }
        System.out.printf("BAND %s, the sulfur extent ln(S in / S out): the law check %.4f (its plug), the code %.4f (its solve)%n", name, Math.log(law.in() / law.out()),
                Math.log(in / codeOut));
        double previous = Double.NaN;
        for (int j = 0; j < stages.length; j++) {
            double e = Math.log(in / out[j]);
            System.out.printf("BAND   %-50s extent %.4f%s%n", stages[j], e, j == 0 ? "" : String.format(", factor %.4f", e / previous));
            previous = e;
        }
        System.out.printf("BAND   the probe: %.2f K, %.3f MPa of hydrogen (the law check %.3f), hydrogen %.2f mol/m3 (%.2f), hydrogen sulfide %.3f mol/m3 (%.3f), wetting %.3f (%.3f), "
                        + "viscosity %.3g Pa s (%.3g), liquid %.1f kg/m3 (%.1f), liquid mass %.4f of the oil, residence %.1f kg s/m3 (%.1f)%n",
                probe.kelvin(), probe.hydrogenPascal() / 1e6, op.hydrogenPascal() / 1e6, probe.hydrogen(), hydrogen, probe.hydrogenSulfide(), sulfide, probe.wetting(), op.wet(),
                probe.viscosity(), props.viscosity(), probe.liquidDensity(), props.density(), probe.liquidMass() / oilKilograms, tauCode, tauLaw);
        return new double[]{Math.log(law.in() / law.out()), Math.log(in / out[0]), Math.log(in / out[stages.length - 1]), Math.log(in / codeOut)};
    }

    /** Runs {@code solve} with the probe on and returns its half-zone state. */
    private static BedSolve.HalfProbe probed(java.util.function.Supplier<Run> solve, Run[] run) {
        var seen = new BedSolve.HalfProbe[1];
        PROBES.set(new BedSolve.Probes(h -> { if (h.zone() == 0) seen[0] = h; }, null));
        try { run[0] = solve.get(); } finally { PROBES.remove(); }
        assertNotNull(seen[0], "the probe saw the half-zone state");
        return seen[0];
    }

    @Test void theDieselAndPilotMissesSplitIntoFactors() {
        // the diesel at 345 C: the fixture's case (mode three: the code's classes)
        var c = CASES.getAsJsonObject("sulfurPlug");
        var feed = Feed.of(c.getAsJsonObject("feed"));
        var op = Op.of(c.getAsJsonObject("op"));
        var props = Properties.of(c.getAsJsonObject("properties"));
        var p = pellet("chelated");
        double oilKg = op.lhsv() * 999 * props.gravity() * (2000 / p.bulkDensity()) / 3600;
        var run = new Run[1];
        var probe = probed(() -> diesel(new Isothermal(THERMO, op.kelvin()), op.kelvin(), sulfurRecords()), run);
        double sulfurIn = feed.mix(feed.sulfur());
        explained(split("diesel at 345 C", feed, op, props, p, probe, oilKg, 2000, sulfurIn * (1 - run[0].solved().readings().sulfur())));
        // the pilot at space velocity 0.85 (the law check's own inputs, printed by its pilot function)
        double[][] rows = {{518.15, 626.15, .10}, {626.15, 738.15, .20}, {738.15, 797.15, .20}, {797.15, 824.15, .20}, {824.15, 856.15, .20}, {856.15, 890.15, .10}};
        var gasOil = distillate(rows, .02, true);
        System.out.println("BAND pilot feed on the cuts " + Arrays.toString(gasOil.w()));
        var pilotOp = new Op(643.15, 10e6, 10e6, .6223416096180284, 1061.393837951751, "three", .24951981560424857);
        var pilotProps = new Properties(.9360848407453718, 719.6974961598698, .0004045473068750722, 18136.645780270053, 24668.079085249858);
        var reference = pellet("reference");
        double height = .0572 * 3600 / (.85 * reference.bulkDensity()), diameter = Math.sqrt(4 * 100 / (reference.bulkDensity() * height * Math.PI)) * 1.0001;
        double pilotOil = .85 * 100 / 3600, pilotHydrogen = 1135 * 1e-3 / NORMAL_CUBIC_METRE * pilotOil;
        var pilotRun = new Run[1];
        var pilotProbe = probed(() -> solve(new Isothermal(THERMO, 643.15), oneZone(design("reference"), 100, diameter, 1, 10e6), sulfurRecords(), oil(gasOil, pilotOil),
                pilotHydrogen, 643.15), pilotRun);
        explained(split("pilot at 0.85", gasOil, pilotOp, pilotProps, reference, pilotProbe, pilotOil, 100, .02 * (1 - pilotRun[0].solved().readings().sulfur())));
    }

    /**
     * The named factors explain the difference: the code's solve over its half-zone estimate against the law check's plug over
     * its own, within 2 % (measured 0.4 % and 0.1 %: the half-zone state stands for the bed in both).
     */
    private static void explained(double[] e) {
        double residual = (e[3] / e[2]) / (e[0] / e[1]);
        System.out.printf("BAND   unexplained: %.4f%n", residual);
        assertEquals(1, residual, .02, "the factors named explain the code's extent against the law check's");
    }

    /** {@code d} on the support {@code support}. */
    private static CatalystDesign withSupport(CatalystDesign d, String support) {
        return CatalystDesign.checked(new CatalystDesign(d.name() + "_on_" + support, d.form(), d.sizeMetres(), d.lengthRatio(), Optional.of(support), d.poreVolume(),
                d.poreDiameterMetres(), d.macroporeShare(), d.loadings(), d.additives(), d.preparation(), d.zeolite(), d.delivery(), d.texture()));
    }

    /** The engine's flash of the diesel's inlet for a bed of {@code catalyst} kg at 345 °C with {@code gas} kg/s of hydrogen. */
    private static Phases phasesAt(double catalyst, double gas) {
        var c = CASES.getAsJsonObject("sulfurPlug");
        var feed = Feed.of(c.getAsJsonObject("feed"));
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        var p = pellet("chelated");
        double kilograms = op.lhsv() * 999 * properties.gravity() * (catalyst / p.bulkDensity()) / 3600;
        var both = oil(feed, kilograms);
        both.moles()[AXIS.hydrogen()] = gas / AXIS.molarMass()[AXIS.hydrogen()];
        return (Phases) THERMO.tp(618.15, op.pascal(), both.moles(), () -> { });
    }

    @Test void theLawChecksTwoBedsHydraulics() {
        var beds = CASES.getAsJsonArray("hydraulics");
        double[] heights = {1, 12};
        var c = CASES.getAsJsonObject("sulfurPlug");
        var feed = Feed.of(c.getAsJsonObject("feed"));
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        for (int b = 0; b < beds.size(); b++) {
            var in = beds.get(b).getAsJsonObject().getAsJsonObject("in");
            var out = beds.get(b).getAsJsonObject().getAsJsonObject("out");
            var p = pellet("chelated");
            double catalyst = 100 * Math.round(p.bulkDensity() * Math.PI / 4 * heights[b] / 100); // kg: the whole 100 kg items it first held
            double filled = ReactorDesign.filledHeight(catalyst, 1, p.bulkDensity());
            double gas = d(in, "G") * Math.PI / 4;
            double kilograms = op.lhsv() * 999 * properties.gravity() * (catalyst / p.bulkDensity()) / 3600;
            var run = solve(THERMO, oneZone(design("chelated"), catalyst, 1, Math.max(7, filled), op.pascal()), CATALYTIC, oil(feed, kilograms),
                    gas / AXIS.molarMass()[AXIS.hydrogen()], 618.15);
            var zone = run.zone();
            double gradient = zone.pressureDrop() / filled;
            System.out.printf("BAND bed of %.2f m: %.1f mbar/m (law check %.1f), wetting %.3f (%.3f); the law check's L %.3f G %.4f kg/(m2 s), rhoL %.1f rhoG %.2f muL %.3g%n",
                    filled, gradient / 100, d(out, "dpdz") / 100, zone.wetting(), d(out, "wet"), d(in, "L"), d(in, "G"), d(in, "rhoL"), d(in, "rhoG"), d(in, "muL"));
            var inlet = phasesAt(catalyst, gas);
            double liquid = 0, vapour = 0, area = Math.PI / 4;
            for (int i = 0; i < AXIS.components().size(); i++) { liquid += inlet.liquidMoles()[i] * AXIS.molarMass()[i]; vapour += inlet.gasMoles()[i] * AXIS.molarMass()[i]; }
            System.out.printf("BAND   the engine's inlet: L %.3f G %.4f kg/(m2 s), rhoL %.1f rhoG %.2f muL %.3g%n", liquid / area, vapour / area, inlet.liquidDensity(),
                    inlet.gasDensity(), inlet.liquidViscosity());
            // No band (the main thread, 2026-12-12): the engine's fluxes are not the law check's (it vaporises a quarter to a
            // third of the diesel: the long bed carries 2.86 kg/(m2 s) of liquid and 2.25 of gas where the law check has 4.84
            // and 0.30), so a band here guards nothing; BedFixtureTest proves the law at the law check's own inputs. Printed for
            // the review; the solve's drop and wetting must be numbers.
            assertTrue(gradient > 0 && Double.isFinite(gradient) && zone.wetting() > 0 && zone.wetting() <= 1, "a pressure drop and a wetting");
        }
    }
}
