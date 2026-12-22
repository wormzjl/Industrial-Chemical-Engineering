package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The cycle's inlet shift on the engine's thermo: the table's own feed with its hydrogen moved by ±5 % (the bands' edge) and
 * ±20 %, or with little oil in the whole hydrogen, reads no temperature change, as in a real plant. Measured on the diesel's
 * bed at 345 °C and 6 MPa; printed as {@code SHIFT} lines.
 */
class BedShiftTest {
    private static final EngineBedThermo THERMO = new EngineBedThermo(FluidTestSupport.model(CATALOG, PACKAGE).on(BedSolvePlugTest.AXIS.components(), false));
    private static final BedTable.Axis AXIS = THERMO.axis(CATALOG.tags());

    /** A stream on the plug test's axis moved onto the engine's, by component and tag name. */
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

    /** {@code s} with the engine's enthalpy at {@code kelvin} and {@code pascal}. */
    private static BedStream at(BedStream s, double kelvin, double pascal) {
        var flash = THERMO.tp(kelvin, pascal, s.moles(), () -> { });
        if (flash instanceof BedThermo.Refused r) fail("the stream at " + kelvin + " K: " + r.reason());
        return new BedStream(s.moles(), s.tags(), ((Phases) flash).enthalpy());
    }

    /** The diesel's oil and hydrogen at {@code kelvin}, each with its own enthalpy, and its solved one-zone table. */
    record Diesel(BedStream feed, BedStream hydrogen, BedTable table, double[] removed) {
    }

    static Diesel diesel(double kelvin) {
        return diesel(kelvin, Feed.of(CASES.getAsJsonObject("sulfurPlug").getAsJsonObject("feed")));
    }

    /** {@link #diesel(double)} with the oil {@code oil} at the diesel's rate. */
    static Diesel diesel(double kelvin, Feed oil) {
        var c = CASES.getAsJsonObject("sulfurPlug");
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        var p = pellet("chelated");
        double kilograms = op.lhsv() * 999 * properties.gravity() * (2000 / p.bulkDensity()) / 3600;
        double hydrogenMoles = op.gasToOil() / NORMAL_CUBIC_METRE / (999 * properties.gravity()) * kilograms;
        var plug = BedSolvePlugTest.streams(oil, new Op(600, 1e6, 1e6, 1, 0, "three", 1), properties, kilograms, null);
        var feed = at(onEngine(plug[0]), kelvin, op.pascal());
        var gas = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        gas.moles()[AXIS.hydrogen()] = hydrogenMoles;
        var hydrogen = at(gas, kelvin, op.pascal());
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(),
                new ReactorDesign.Sets(op.pascal(), new double[0]));
        List<Reaction> records = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        var inputs = new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, CATALYSTS), records, AXIS, BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS),
                List.of(CatalystState.fresh(1)), feed, hydrogen, List.of(), 20);
        var outcome = BedSolve.solve(inputs, THERMO, () -> { });
        if (outcome instanceof BedSolve.Refused r) fail("refused: " + r.reason());
        var solved = (BedSolve.Solved) outcome;
        return new Diesel(feed, hydrogen, solved.table(), solved.passes().get(0).removed());
    }

    /** The first zone's inlet temperature a cycle reads less its table's, K. */
    private static double shift(BedTable table, BedCycle.CycleResult r) {
        return r.readings().zoneInletKelvin()[0] - table.zones().get(0).inletKelvin();
    }

    /**
     * The diesel in two zones of 1000 kg, a hydrogen quench at 50 °C set to {@code quench} kg/s above the second, a thermowell at
     * the second zone's middle; the quench stream at its set (each with its own enthalpy) and the solved table.
     */
    record Quenched(BedStream feed, BedStream hydrogen, BedStream quench, BedTable table, ReactorDesign design) {
    }

    static Quenched quenched(double kelvin, double quench) {
        var one = diesel(kelvin);
        var c = CASES.getAsJsonObject("sulfurPlug");
        var op = Op.of(c.getAsJsonObject("op"));
        double[] mass = AXIS.molarMass();
        var gas = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        gas.moles()[AXIS.hydrogen()] = quench / mass[AXIS.hydrogen()];
        var cold = at(gas, 323.15, op.pascal());
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(3.5, Optional.of(design("chelated")), 1000), new ReactorDesign.Zone(3.5, Optional.of(design("chelated")), 1000)),
                List.of(new ReactorDesign.Distributor(true, 2 * quench)), List.of(new ReactorDesign.Thermowell(1, 1)), new ReactorDesign.Sets(op.pascal(), new double[]{quench}));
        List<Reaction> records = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        var inputs = new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, CATALYSTS), records, AXIS, BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS),
                List.of(CatalystState.fresh(1), CatalystState.fresh(1)), one.feed(), one.hydrogen(), List.of(cold), 20);
        var outcome = BedSolve.solve(inputs, THERMO, () -> { });
        if (outcome instanceof BedSolve.Refused r) fail("refused: " + r.reason());
        return new Quenched(one.feed(), one.hydrogen(), cold, ((BedSolve.Solved) outcome).table(), design);
    }

    private static ReactorDesign withQuench(ReactorDesign d, double set) {
        return new ReactorDesign(d.diameterMetres(), d.zones(), d.distributors(), d.thermowells(), new ReactorDesign.Sets(d.sets().outletPascal(), new double[]{set}));
    }

    @Test void halfTheQuenchWarmsTheLowerZone() {
        double q = .05, seconds = 5;
        var p = quenched(618.15, q);
        double[] mass = AXIS.molarMass();
        // the account holds what the full set takes
        var taken = new BedCycle.Taken(p.feed().times(seconds), p.hydrogen().times(seconds), p.quench().times(seconds), seconds);
        var full = BedCycle.step(p.table(), taken, Double.POSITIVE_INFINITY, p.design());
        var half = BedCycle.step(p.table(), taken, Double.POSITIVE_INFINITY, withQuench(p.design(), q / 2));
        double moved = half.readings().wellKelvin()[0] - full.readings().wellKelvin()[0];
        // the cold quench missing, by its own heat: half the quench from 50 °C to the second zone's inlet over the stream's capacity there
        var zone = p.table().zones().get(1);
        double t2 = zone.inletKelvin();
        double gained = (at(p.quench(), t2, p.design().sets().outletPascal()).enthalpy() - p.quench().enthalpy()) / 2;
        double streamMass = full.intake().mass(mass) / seconds + full.quench().mass(mass) / seconds / 2;
        // over the heat capacity of what is in the zone: the table's less the half of the quench that did not come
        double expected = gained / (p.feed().mass(mass) * zone.inletCapacityPerFeed() - p.quench().moles()[AXIS.hydrogen()] / 2 * BedCycle.HYDROGEN_CAPACITY);
        System.out.printf("SHIFT quench %.3f kg/s at 323.15 K into zone 2 at %.2f K: the zone-2 well %.3f K at the set, %.3f K at half (moved %.3f K; the quench's own heat gives %.3f K); cp %.1f J/(kg K)%n",
                q, t2, full.readings().wellKelvin()[0], half.readings().wellKelvin()[0], moved, expected, zone.inletCapacityPerFeed() * p.feed().mass(mass) / streamMass);
        assertEquals(zone.wellKelvin()[0], full.readings().wellKelvin()[0], .05, "at the table's own quench the well reads the table's");
        assertTrue(moved > 0, "half the cold quench warms the lower zone");
        assertEquals(expected, moved, .25 * expected, "by about the heat the quench no longer takes");
        double[] quenchShare = {half.quench().mass(mass) / p.quench().times(seconds).mass(mass)};
        assertEquals(p.quench().times(seconds).enthalpy() * quenchShare[0], half.quench().enthalpy(), 1e-9 * Math.abs(p.quench().times(seconds).enthalpy()),
                "the bed takes the quench at the energy its account gives");
    }

    @Test void aQuenchAccountWarmerThanTheTablesClosesOnTheAccount() {
        double q = .05, seconds = 5;
        var p = quenched(618.15, q);
        double[] mass = AXIS.molarMass();
        // the table priced the quench at 50 °C; the account holds it at 150 °C
        var warm = at(p.quench(), 423.15, p.design().sets().outletPascal()).times(seconds);
        var r = BedCycle.step(p.table(), new BedCycle.Taken(p.feed().times(seconds), p.hydrogen().times(seconds), warm, seconds), Double.POSITIVE_INFINITY, p.design());
        BedCycleConservationTest.closes(AXIS, r, "a warm quench account");
        double share = r.quench().mass(mass) / warm.mass(mass);
        assertEquals(warm.enthalpy() * share, r.quench().enthalpy(), 1e-12 * Math.abs(warm.enthalpy()), "the quench enters at its account's energy");
        var cold = BedCycle.step(p.table(), new BedCycle.Taken(p.feed().times(seconds), p.hydrogen().times(seconds), p.quench().times(seconds), seconds), Double.POSITIVE_INFINITY, p.design());
        assertTrue(r.readings().wellKelvin()[0] > cold.readings().wellKelvin()[0], "a warmer quench cools the lower zone less");
    }

    /**
     * One basis for the metals (review K3R-03): on the table's own feed the cycle lays what the march took, each class's share
     * taken of the zone inlet's liquid cuts (the solve's pass) times those cuts.
     */
    @Test void theCycleLaysTheMarchsMetals() {
        double kelvin = 618.15, seconds = 5;
        var d = diesel(kelvin, Feed.of(CASES.getAsJsonObject("bedCut").getAsJsonObject("feed")));
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(), new ReactorDesign.Sets(6e6, new double[0]));
        var r = BedCycle.step(d.table(), new BedCycle.Taken(d.feed().times(seconds), d.hydrogen().times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds),
                Double.POSITIVE_INFINITY, design);
        var phases = (Phases) THERMO.tp(kelvin, 6e6, d.feed().plus(d.hydrogen()).moles(), () -> { });
        double vapourCuts = 0;
        for (int i : AXIS.cutIndices()) vapourCuts += phases.gasMoles()[i] * AXIS.molarMass()[i];
        double liquidCuts = 0;
        for (int i : AXIS.cutIndices()) liquidCuts += phases.liquidMoles()[i] * AXIS.molarMass()[i];
        double[] removed = d.removed();
        double total = 0;
        for (int q = 0; q < BedTable.METAL_CLASSES; q++) {
            double march = removed[q] * liquidCuts * seconds;
            System.out.printf("SHIFT metal class %d: the march %.6e kg, the cycle %.6e kg%n", q, march, r.deposits()[0][q]);
            // the liquid cuts here from a TP flash at the inlet's temperature, the solve's from its PH flash: 1e-5 covers that
            assertEquals(march, r.deposits()[0][q], 1e-5 * Math.max(march, 1e-12), "class " + q);
            total += march;
        }
        assertTrue(total > 0, "the residue's metals deposit");
        System.out.printf("SHIFT metal: the cuts' share in the vapour at the inlet %.5f%n", vapourCuts / (vapourCuts + liquidCuts));
    }

    /** Past the bound the rates and the readings take the bound, and no value is lost. */
    @Test void aShiftPastTheBoundTakesTheBound() {
        var d = diesel(618.15);
        double seconds = 5;
        var zone = d.table().zones().get(0);
        double feedKg = d.feed().mass(AXIS.molarMass()) * seconds;
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(), new ReactorDesign.Sets(6e6, new double[0]));
        for (double kelvin : new double[]{-2000, 2000}) {
            var feed = d.feed().times(seconds);
            var cold = new BedStream(feed.moles(), feed.tags(), feed.enthalpy() + kelvin * feedKg * zone.inletCapacityPerFeed());
            var r = BedCycle.step(d.table(), new BedCycle.Taken(cold, d.hydrogen().times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds),
                    Double.POSITIVE_INFINITY, design);
            assertEquals(Math.signum(kelvin) * BedCycle.SHIFT_BOUND, shift(d.table(), r), 1e-9, "the reading takes the bound");
            assertTrue(r.conditions().contains(BedCycle.Condition.SHIFT_BOUNDED));
            for (double n : r.effluent().moles()) assertTrue(Double.isFinite(n), "no NaN at a shift of " + kelvin + " K");
            assertTrue(Double.isFinite(r.effluent().enthalpy()) && Double.isFinite(r.heat()));
        }
    }

    /**
     * The one-composition form's limit: a feed whose cut mix moves at one temperature (1 % of the moles from the lightest cut
     * holding oil to the heaviest, the composition band's edge) reads a shift, the cuts' enthalpy difference over the heat
     * capacity. Measured, not bounded: the composition band asks a new table at that edge.
     */
    @Test void aCutMixAtTheBandEdgeReadsASmallShift() {
        double kelvin = 618.15, seconds = 5;
        var d = diesel(kelvin);
        int[] cuts = AXIS.cutIndices();
        double[] moles = d.feed().moles().clone();
        int light = -1, heavy = -1;
        for (int c : cuts) if (moles[c] > 0) { if (light < 0) light = c; heavy = c; }
        double total = 0;
        for (double m : moles) total += m;
        double move = Math.min(.01 * total, moles[light]);
        moles[light] -= move;
        moles[heavy] += move;
        var moved = at(new BedStream(moles, d.feed().tags(), 0), kelvin, 6e6);
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(), new ReactorDesign.Sets(6e6, new double[0]));
        var r = BedCycle.step(d.table(), new BedCycle.Taken(moved.times(seconds), d.hydrogen().times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds),
                Double.POSITIVE_INFINITY, design);
        System.out.printf("SHIFT the cut mix: 1 %% of the moles from %s to %s at %.2f K reads %.4f K%n", AXIS.components().get(light), AXIS.components().get(heavy), kelvin, shift(d.table(), r));
        assertTrue(Double.isFinite(shift(d.table(), r)));
    }

    /** The cycle's allocation (review K3R-06), counted by the thread's allocated bytes, not timed: the diesel's table, warmed. */
    @Test void aCycleAllocatesLittle() {
        double seconds = 5;
        var d = diesel(618.15);
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(), new ReactorDesign.Sets(6e6, new double[0]));
        var taken = new BedCycle.Taken(d.feed().times(seconds), d.hydrogen().times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds);
        var mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        for (int k = 0; k < 200; k++) BedCycle.step(d.table(), taken, Double.POSITIVE_INFINITY, design);
        long before = mx.getCurrentThreadAllocatedBytes();
        for (int k = 0; k < 100; k++) BedCycle.step(d.table(), taken, Double.POSITIVE_INFINITY, design);
        long perCycle = (mx.getCurrentThreadAllocatedBytes() - before) / 100;
        System.out.printf("SHIFT allocation: %d bytes a cycle on %d components and %d tags, one zone%n", perCycle, AXIS.components().size(), AXIS.tags().size());
        assertTrue(perCycle > 0);
    }

    /** The bed's mean temperature weights the zones by their catalyst (review K3R-15): 1500 kg over 500 kg. */
    @Test void theBedsMeanWeightsTheZonesByCatalyst() {
        double seconds = 5;
        var one = diesel(618.15);
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(5.25, Optional.of(design("chelated")), 1500), new ReactorDesign.Zone(1.75, Optional.of(design("chelated")), 500)),
                List.of(new ReactorDesign.Distributor(false, 0)), List.of(), new ReactorDesign.Sets(6e6, new double[]{0}));
        List<Reaction> records = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        var inputs = new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, CATALYSTS), records, AXIS, BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS),
                List.of(CatalystState.fresh(1), CatalystState.fresh(1)), one.feed(), one.hydrogen(), List.of(), 20);
        var table = ((BedSolve.Solved) BedSolve.solve(inputs, THERMO, () -> { })).table();
        var r = BedCycle.step(table, new BedCycle.Taken(one.feed().times(seconds), one.hydrogen().times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds),
                Double.POSITIVE_INFINITY, design);
        double m1 = table.zones().get(0).meanKelvin(), m2 = table.zones().get(1).meanKelvin();
        double weighted = (1500 * m1 + 500 * m2) / 2000, plain = (m1 + m2) / 2;
        System.out.printf("SHIFT the bed's mean: zones %.3f and %.3f K; weighted %.3f, plain %.3f, read %.3f K%n", m1, m2, weighted, plain, r.readings().averageKelvin());
        assertEquals(weighted, r.readings().averageKelvin(), .05, "weighted by catalyst");
        assertTrue(Math.abs(weighted - plain) > .5, "the case tells the two apart: " + weighted + " " + plain);
    }

    /**
     * The solve's step budget (review W2R-07): counted checkpoints, no wall clock. The diesel and the quenched two-zone bed
     * pass well under {@link BedSolve#BUDGET}; a budget of 50 refuses the solve with its reason.
     */
    @Test void theSolveIsBoundedByItsOwnSteps() {
        var c = CASES.getAsJsonObject("sulfurPlug");
        var one = diesel(618.15);
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(), new ReactorDesign.Sets(6e6, new double[0]));
        List<Reaction> records = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        var inputs = new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, CATALYSTS), records, AXIS, BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS),
                List.of(CatalystState.fresh(1)), one.feed(), one.hydrogen(), List.of(), 20);
        long[] count = {0};
        assertInstanceOf(BedSolve.Solved.class, BedSolve.solve(inputs, THERMO, () -> count[0]++, BedSolve.BUDGET));
        System.out.printf("SHIFT budget: the diesel's solve passed %d checkpoints of %d%n", count[0], BedSolve.BUDGET);
        assertTrue(20 * count[0] < BedSolve.BUDGET, "a twentieth of the budget: " + count[0]);
        var refused = assertInstanceOf(BedSolve.Refused.class, BedSolve.solve(inputs, THERMO, () -> { }, 50));
        assertTrue(refused.reason().contains("budget"), refused.reason());
    }

    /**
     * Water on the bed's axis (review W2R-10): the diesel's bed with water vapour in its hydrogen at 350 °C and 60 bar (1 % of
     * the gas's moles, below water's dew point there) solves, the water carried as vapour; only a free aqueous phase in the
     * bed is refused, with its reason.
     */
    @Test void aBedCarriesWaterVapour() {
        var wet = new EngineBedThermo(FluidTestSupport.model(CATALOG, PACKAGE).on(BedSolvePlugTest.AXIS.components(), true));
        var axis = wet.axis(CATALOG.tags());
        int water = axis.components().indexOf("Water");
        assertTrue(water >= 0, "water is on the wet axis: " + axis.components());
        var c = CASES.getAsJsonObject("sulfurPlug");
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        double kilograms = op.lhsv() * 999 * properties.gravity() * (2000 / pellet("chelated").bulkDensity()) / 3600;
        double hydrogenMoles = op.gasToOil() / NORMAL_CUBIC_METRE / (999 * properties.gravity()) * kilograms;
        var plug = BedSolvePlugTest.streams(Feed.of(c.getAsJsonObject("feed")), new Op(600, 1e6, 1e6, 1, 0, "three", 1), properties, kilograms, null)[0];
        var oil = BedStream.empty(axis.components().size(), axis.tags().size());
        for (int i = 0; i < BedSolvePlugTest.AXIS.components().size(); i++) {
            int j = axis.components().indexOf(BedSolvePlugTest.AXIS.components().get(i));
            oil.moles()[j] = plug.moles()[i];
            for (int t = 0; t < BedSolvePlugTest.AXIS.tags().size(); t++) oil.tags()[axis.tag(BedSolvePlugTest.AXIS.tags().get(t))][j] = plug.tags()[t][i];
        }
        var gas = BedStream.empty(axis.components().size(), axis.tags().size());
        gas.moles()[axis.hydrogen()] = hydrogenMoles;
        gas.moles()[water] = .01 * hydrogenMoles;
        double kelvin = 623.15, pascal = 6e6;
        var inletFlash = wet.tp(kelvin, pascal, oil.plus(gas).moles(), () -> { });
        assertInstanceOf(Phases.class, inletFlash, () -> "the wet inlet flashes: " + inletFlash);
        var feed = new BedStream(oil.moles(), oil.tags(), ((Phases) wet.tp(kelvin, pascal, oil.moles(), () -> { })).enthalpy());
        var hydrogen = new BedStream(gas.moles(), gas.tags(), ((Phases) wet.tp(kelvin, pascal, gas.moles(), () -> { })).enthalpy());
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(), new ReactorDesign.Sets(pascal, new double[0]));
        List<Reaction> records = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        var inputs = new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, CATALYSTS), records, axis, BedSolve.Cuts.of(CATALOG, PACKAGE, axis),
                List.of(CatalystState.fresh(1)), feed, hydrogen, List.of(), 20);
        var outcome = BedSolve.solve(inputs, wet, () -> { });
        assertInstanceOf(BedSolve.Solved.class, outcome, () -> "the wet bed solves: " + outcome);
        var r = BedCycle.step(((BedSolve.Solved) outcome).table(), new BedCycle.Taken(feed.times(5), hydrogen.times(5), BedStream.empty(axis.components().size(), axis.tags().size()), 5),
                Double.POSITIVE_INFINITY, design);
        assertEquals(gas.moles()[water] * 5, r.effluent().moles()[water], 1e-12 * gas.moles()[water] * 5, "the water passes the bed as it came");
        // a free aqueous phase: water at 10 times the gas's moles at 350 K is refused, with its reason
        var flooded = oil.plus(gas).moles().clone();
        flooded[water] = 10 * hydrogenMoles;
        var free = wet.tp(350, pascal, flooded, () -> { });
        assertInstanceOf(BedThermo.Refused.class, free, () -> "liquid water is refused: " + free);
        assertTrue(((BedThermo.Refused) free).reason().startsWith("free water at the inlet: heat the feed"), ((BedThermo.Refused) free).reason());
    }

    /**
     * Little oil in the whole hydrogen, all of it at one temperature: the zone's heat capacity is the hydrogen's, so the inlet
     * reads between the table's (the mixed streams', cooler by the oil that evaporates) and that temperature, and not the
     * hydrogen's heat over the little oil's capacity. Down to no oil at all.
     */
    @Test void littleOilInMuchHydrogenReadsTheInletsTemperature() {
        double kelvin = 618.15, seconds = 5;
        var d = diesel(kelvin);
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(), new ReactorDesign.Sets(6e6, new double[0]));
        for (double oil : new double[]{.1, .02, .001, 0}) {
            var r = BedCycle.step(d.table(), new BedCycle.Taken(d.feed().times(oil * seconds), d.hydrogen().times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds),
                    Double.POSITIVE_INFINITY, design);
            System.out.printf("SHIFT oil x %.3f in the whole hydrogen: the inlet reads %.3f K of %.2f K, the zone's rise %.3f K%n", oil, r.readings().zoneInletKelvin()[0], kelvin, r.readings().zoneRise()[0]);
            double read = r.readings().zoneInletKelvin()[0], mixed = d.table().zones().getFirst().inletKelvin();
            assertTrue(read >= mixed - 3 && read <= kelvin + 3, "the inlet at " + oil + " of the oil: " + read + " K, the table's " + mixed + " K");
            assertFalse(r.conditions().contains(BedCycle.Condition.SHIFT_BOUNDED), "no bound at one temperature");
        }
    }

    @Test void theHydrogenRateMovesNoTemperature() {
        var d = diesel(618.15);
        double seconds = 5;
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design("chelated")), 2000)), List.of(), List.of(),
                new ReactorDesign.Sets(6e6, new double[0]));
        var own = BedCycle.step(d.table(), new BedCycle.Taken(d.feed().times(seconds), d.hydrogen().times(seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds),
                Double.POSITIVE_INFINITY, design);
        assertEquals(0, shift(d.table(), own), 1e-6, "the table's own inlet: no shift");
        for (double f : new double[]{.8, .95, 1.05, 1.2}) {
            var r = BedCycle.step(d.table(), new BedCycle.Taken(d.feed().times(seconds), d.hydrogen().times(f * seconds), BedStream.empty(AXIS.components().size(), AXIS.tags().size()), seconds),
                    Double.POSITIVE_INFINITY, design);
            double shift = shift(d.table(), r);
            System.out.printf("SHIFT hydrogen x %.2f: the cycle's shift %.4f K%n", f, shift);
            assertTrue(Math.abs(shift) < .5, "more or less hydrogen at one temperature is no temperature change: " + shift + " K");
        }
    }
}
