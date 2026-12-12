package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The bed solve against the law check's plug (K3 part 2, the main thread's decision 3): one zone of fresh catalyst on a case's
 * feed, a thermo that holds the case's temperature and stated properties ({@link IsothermalBedThermo}), the case's records only,
 * the feed's flow set so the oil's residence is the case's. The plug runs at the solve's wetting with production's classes. The
 * differences that remain are the solve's own physics against the plug's: the gas's hydrogen falls as it is consumed (the plug
 * holds its pressure), and the hydrogen sulfide's share of the gas counts the gas's other components.
 */
class BedSolvePlugTest {
    static final BedTable.Axis AXIS = BedCycleConservationTest.axis();

    record Run(BedSolve.Solved solved, Op op, double wetting, long steps, long flashes) {
    }

    /** The case's feed as the bed's streams: the oil at {@code oil} kg/s with its tags, and the hydrogen with an inert butane to the case's hydrogen pressure. */
    static BedStream[] streams(Feed f, Op o, Properties p, double oil, List<com.wormzjl.icheme.science.catalyst.Wear.MetalClass> metals) {
        int n = AXIS.components().size(), tags = AXIS.tags().size();
        var feed = BedStream.empty(n, tags);
        double inAsphaltenes = 0, vanadiumShare = 0;
        if (metals != null) {
            double vFree = metals.get(0).share(), vAsph = metals.get(2).share();
            vanadiumShare = vFree + vAsph;
            inAsphaltenes = vanadiumShare > 0 ? vAsph / vanadiumShare : 0;
        }
        for (int i = 0; i < 12; i++) {
            double kg = f.w()[i] * oil;
            if (!(kg > 0)) continue;
            feed.moles()[i] = kg / AXIS.molarMass()[i];
            double s = kg * f.sulfur()[i];
            var classes = sulfurClasses(f, i, "three");
            set(feed, "sulfur", i, s);
            set(feed, "hindered_sulfur", i, s * classes.get(1).share());
            set(feed, "refractory_sulfur", i, s * classes.get(2).share());
            set(feed, "nitrogen", i, kg * f.nitrogen()[i]);
            set(feed, "nickel", i, kg * f.nickel()[i]);
            set(feed, "vanadium", i, kg * f.vanadium()[i]);
            set(feed, "asphaltene_nickel", i, kg * f.nickel()[i] * inAsphaltenes);
            set(feed, "asphaltene_vanadium", i, kg * f.vanadium()[i] * inAsphaltenes);
            set(feed, "asphaltenes", i, kg * f.asphaltenes()[i]);
            set(feed, "resins", i, kg * f.resins()[i]);
        }
        var gas = BedStream.empty(n, tags);
        double hydrogen = o.gasToOil() / NORMAL_CUBIC_METRE / (999 * p.gravity()) * oil;
        gas.moles()[AXIS.hydrogen()] = hydrogen;
        gas.moles()[AXIS.butanes()] = hydrogen * (o.pascal() - o.hydrogenPascal()) / o.hydrogenPascal();
        return new BedStream[]{feed, gas};
    }

    private static void set(BedStream s, String tag, int carrier, double kg) {
        int t = AXIS.tag(tag);
        assertTrue(t >= 0, "no tag " + tag);
        s.tags()[t][carrier] = kg;
    }

    static List<Reaction> records(String... ids) {
        var out = new ArrayList<Reaction>();
        for (String id : ids) out.add(CATALOG.reaction(id).orElseThrow());
        return out;
    }

    static double[] cutDensity() {
        var pack = CATALOG.requirePackage(PACKAGE);
        double[] d = new double[AXIS.components().size()];
        for (int i = 0; i < 12; i++) d[i] = pack.properties().get(pack.components().indexOf(AXIS.components().get(i))).density();
        return d;
    }

    /** One zone of {@code items} fresh items of {@code pellet}, four slices, on the case. */
    static Run solve(JsonCase c, List<Reaction> records, int items, int slices, List<CatalystState> states, double stepHours) {
        var o = c.op;
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design(c.pellet)), items)), List.of(), List.of(),
                new ReactorDesign.Sets(o.pascal(), List.of()));
        var catalysts = BedSolve.Catalysts.of(design, CATALYSTS);
        var pellet = catalysts.pellets().get(0).orElseThrow();
        double catalyst = items * ReactorDesign.ITEM_KILOGRAMS;
        double oil = o.lhsv() * 999 * c.properties.gravity() * (catalyst / pellet.bulkDensity()) / 3600;
        var streams = streams(c.feed, o, c.properties, oil, c.metals);
        var thermo = new IsothermalBedThermo(AXIS, o.kelvin(), c.properties.density(), c.properties.viscosity(), 30, 1.6e-5, cutDensity());
        var cuts = BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS);
        var inputs = new BedSolve.Inputs(design, catalysts, records, AXIS, cuts, List.of(states == null ? freshSlices(slices) : states), streams[0], streams[1], List.of(), stepHours);
        boolean enabled = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        long steps0 = SolverDiagnostics.bedMarchSteps.sum(), flashes0 = SolverDiagnostics.bedFlashes.sum();
        var outcome = BedSolve.solve(inputs, thermo, () -> { });
        long steps = SolverDiagnostics.bedMarchSteps.sum() - steps0, flashes = SolverDiagnostics.bedFlashes.sum() - flashes0;
        SolverDiagnostics.ENABLED = enabled;
        if (outcome instanceof BedSolve.Refused r) fail("refused: " + r.reason());
        var solved = (BedSolve.Solved) outcome;
        return new Run(solved, o, solved.table().zones().get(0).wetting(), steps, flashes);
    }

    static List<CatalystState> freshSlices(int slices) {
        var out = new ArrayList<CatalystState>();
        for (int s = 0; s < slices; s++) out.add(CatalystState.fresh(1));
        return out;
    }

    /** A plug case as the solve reads it. */
    record JsonCase(Feed feed, Op op, Properties properties, String pellet, List<com.wormzjl.icheme.science.catalyst.Wear.MetalClass> metals) {
        static JsonCase of(com.google.gson.JsonObject c) {
            return new JsonCase(Feed.of(c.getAsJsonObject("feed")), Op.of(c.getAsJsonObject("op")), Properties.of(c.getAsJsonObject("properties")),
                    c.get("pellet").getAsString(), null);
        }
    }

    private static final List<String> SULFUR = List.of("desulfurisation_easy", "desulfurisation_hindered", "desulfurisation_refractory", "desulfurisation_bound");
    private static final List<String> NITROGEN = List.of("denitrogenation", "denitrogenation_bound");

    @Test void theSolvesSulfurIsThePlugsWithinItsBand() {
        var runs = new ArrayList<Run>();
        for (String name : List.of("sulfurPlug", "bedCut")) {
            var c = JsonCase.of(CASES.getAsJsonObject(name));
            var run = solve(c, records(SULFUR.toArray(String[]::new)), 20, 4, null, 20);
            var pellet = pellet(c.pellet());
            var o = c.op().with("three", run.wetting());
            var plug = sulfur(c.feed(), pellet, o, c.properties(), i -> sulfurClasses(c.feed(), i, "three"), fresh(pellet), false);
            double xs = run.solved().readings().sulfur(), xp = plug.removed();
            System.out.printf("BAND %s sulfur: solve x %.6f plug x %.6f; out ratio %.4f; -ln(1-x) ratio %.4f; wetting %.3f; steps %d; flashes %d%n", name, xs, xp,
                    (1 - xs) / (1 - xp), Math.log(1 - xs) / Math.log(1 - xp), run.wetting(), run.steps(), run.flashes());
            // the band: 1.8 % (diesel) and 2.1 % (residue) measured in -ln(1 - x), from the gas alone (the test below)
            assertEquals(1, Math.log(1 - xs) / Math.log(1 - xp), .03, name + ": -ln(1 - x) against the plug's");
            runs.add(run);
        }
        for (var run : runs) {
            assertEquals(3, run.flashes(), "three flashes a zone");
            assertTrue(run.steps() < 400, "under 400 march steps a zone, got " + run.steps());
        }
    }

    /**
     * With a hundred times the gas, the hydrogen's fall and the hydrogen sulfide vanish from both: the solve's march, rates and
     * residence against the plug's alone.
     */
    @Test void withAHundredTimesTheGasTheSolveIsThePlug() {
        for (String name : List.of("sulfurPlug", "bedCut")) {
            var c0 = JsonCase.of(CASES.getAsJsonObject(name));
            var o0 = c0.op();
            var c = new JsonCase(c0.feed(), new Op(o0.kelvin(), o0.pascal(), o0.hydrogenPascal(), o0.lhsv(), o0.gasToOil() * 100, o0.mode(), 1), c0.properties(), c0.pellet(), null);
            var run = solve(c, records(SULFUR.toArray(String[]::new)), 20, 4, null, 20);
            var pellet = pellet(c.pellet());
            var plug = sulfur(c.feed(), pellet, c.op().with("three", run.wetting()), c.properties(), i -> sulfurClasses(c.feed(), i, "three"), fresh(pellet), false);
            double xs = run.solved().readings().sulfur(), xp = plug.removed();
            double ratio = Math.log(1 - xs) / Math.log(1 - xp);
            System.out.printf("BAND %s at 100 x the gas: solve x %.7f plug x %.7f; -ln(1-x) ratio %.6f; steps %d%n", name, xs, xp, ratio, run.steps());
            assertEquals(1, ratio, 1e-3, name + ": at 100 times the gas, -ln(1 - x) is the plug's (3.6e-4 and 8.7e-5 measured)");
        }
    }

    /** A table the solve made, every catalytic record on the residue, applied by the cycle: mass, components, tags and energy close (work plan section 4). */
    @Test void aSolvedTableClosesInTheCycle() {
        var c = JsonCase.of(CASES.getAsJsonObject("bedCut"));
        var all = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        var run = solve(c, all, 20, 4, null, 20);
        var o = c.op();
        var pellet = pellet(c.pellet());
        double oil = o.lhsv() * 999 * c.properties().gravity() * (20 * ReactorDesign.ITEM_KILOGRAMS / pellet.bulkDensity()) / 3600;
        var streams = streams(c.feed(), o, c.properties(), oil, null);
        double seconds = 5;
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design(c.pellet())), 20)), List.of(), List.of(), new ReactorDesign.Sets(o.pascal(), List.of()));
        var taken = new BedCycle.Taken(streams[0].times(seconds), streams[1].times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds);
        var result = BedCycle.step(run.solved().table(), taken, 1e12, design);
        BedCycleConservationTest.closes(AXIS, result, "a solved table");
        assertTrue(result.readings().sulfurRemoved() > 0, "the cycle removes sulfur on the solved table");
        assertEquals(run.solved().readings().sulfur(), result.readings().sulfurRemoved(), 1e-9, "the cycle at the table's own inlet removes the solve's sulfur");
    }

    @Test void theSolvesNitrogenIsThePlugsWithinItsBand() {
        for (String k : List.of("diesel", "residue")) {
            var c = JsonCase.of(CASES.getAsJsonObject("nitrogenPlug").getAsJsonObject(k));
            var run = solve(c, records(NITROGEN.toArray(String[]::new)), 20, 4, null, 20);
            var pellet = pellet(c.pellet());
            var o = c.op().with("three", run.wetting());
            var plug = nitrogen(c.feed(), pellet, o, c.properties(), fresh(pellet));
            double xs = run.solved().readings().nitrogen(), xp = plug.removed();
            System.out.printf("BAND nitrogen %s: solve x %.6f plug x %.6f; out ratio %.4f; -ln(1-x) ratio %.4f; wetting %.3f; steps %d%n", k, xs, xp,
                    (1 - xs) / (1 - xp), Math.log(1 - xs) / Math.log(1 - xp), run.wetting(), run.steps());
            // 0.2 % and 0.3 % measured: the gas's hydrogen falls as it is consumed (the plug holds its pressure)
            assertEquals(1, Math.log(1 - xs) / Math.log(1 - xp), .005, k + ": -ln(1 - x) against the plug's");
            assertEquals(3, run.flashes(), k + ": three flashes a zone");
            assertTrue(run.steps() < 400, k + ": under 400 march steps a zone, got " + run.steps());
        }
    }
}
