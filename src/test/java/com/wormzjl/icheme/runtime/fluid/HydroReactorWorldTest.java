package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.reactor.BedCycle;
import com.wormzjl.icheme.science.reactor.BedLife;
import com.wormzjl.icheme.science.reactor.BedSolve;
import com.wormzjl.icheme.science.reactor.BedStream;
import com.wormzjl.icheme.science.reactor.BedTable;
import com.wormzjl.icheme.science.reactor.EngineBedThermo;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.testworld.HydroCatalysts;
import com.wormzjl.icheme.testworld.HydroCrackerUnit;
import com.wormzjl.icheme.testworld.HydroResidueUnit;
import com.wormzjl.icheme.testworld.HydroUnit;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reaction test world's reactors in the fluid engine at full size and rate, each alone (batch
 * 2026-12-23-test-world-hydroprocessing, P3): its nozzles piped at the bores the unit is built with, its feed and hydrogen from
 * generators of the settled sheet's own streams, each through a mass-flow valve; its quench from a generator; its effluent to a
 * void. What the engine reads is compared with the bed solved on the same streams as the sheet solves it. Tables are solved at once.
 */
final class HydroReactorWorldTest {
    /** The rounds a column's bottoms take to their rest: the resins, of which a bed turns the least, go round some 70 % at a time. */
    private static final int ROUNDS = 25;
    private static final int Y = 64;
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();

    /** A supply at a nozzle: the sheet's stream there, the bore of its line. */
    record Supply(FlowStream stream, double bore) {
    }

    /**
     * A reactor and what is piped to it.
     *
     * @param design       its design, 0 kg of catalyst a zone: each is filled
     * @param voidPressure the effluent's void, Pa
     * @param sulfurLimit  the most sulfur its oil may leave with, kg/kg
     */
    record Bench(String name, ReactorDesign design, Supply feed, Supply hydrogen, Supply quench, double effluentBore, double voidPressure, double sulfurLimit) {
        ReactorDesign filled() {
            return TrickleBedUnit.filled(design, EventPathWorld.CATALOG.catalysts());
        }

        /** This bench with its oil and its hydrogen heated to {@code oil} and {@code gas}, K. */
        Bench heated(double oil, double gas) {
            return new Bench(name, design, new Supply(at(feed.stream(), oil), feed.bore()), new Supply(at(hydrogen.stream(), gas), hydrogen.bore()), quench, effluentBore, voidPressure, sulfurLimit);
        }

        /**
         * This bench on the bottoms of a column that takes its own oil and {@code before}'s, on {@code states} and on {@code beforeStates}: its own flow and compounds,
         * each with what it holds on the two beds' oils together.
         */
        Bench recycled(Bench before, List<CatalystState> beforeStates, List<CatalystState> states) {
            var oil = feed.stream();
            var fed = cycle(before, beforeStates).effluent();
            var bench = this;
            var both = fed;
            for (int round = 0; round < ROUNDS; round++) {
                if (round > 0) both = fed.plus(cycle(bench, states).effluent());
                bench = new Bench(name, design, new Supply(oil.withTags(carried(oil, both)), feed.bore()), hydrogen, quench, effluentBore, voidPressure, sulfurLimit);
            }
            return bench;
        }
    }

    /** What the sheet's own solve reads of a bench: the bed table's cycle, the sulfur in the oil that leaves (kg/kg). */
    record Sheet(BedCycle.Readings readings, double sulfurOut, double hydrogenTaken) {
    }

    /** R-301 on the streams of the settled U-300 sheet the simulator at spawn opens. */
    private static Bench diesel() throws Exception {
        return bench(HydroUnit.REACTOR, HydroUnit.reactor(), HydroUnit.simulatorCase(), HydroUnit.SIZED, List.of(HydroUnit.CHARGE, HydroUnit.HYDROGEN, HydroUnit.QUENCH, HydroUnit.EFFLUENT), 10e-6, null);
    }

    /** R-401 on the settled U-400 sheet: it takes the metals and, fresh, half the sulfur; R-402 takes the rest. */
    private static Bench residue() throws Exception {
        return bench(HydroResidueUnit.REACTOR, HydroResidueUnit.reactor(), HydroResidueUnit.simulatorCase(), HydroResidueUnit.SIZED,
                List.of(HydroResidueUnit.CHARGE, HydroResidueUnit.HYDROGEN, HydroResidueUnit.QUENCH, HydroResidueUnit.BETWEEN), 19000e-6, null);
    }

    /** R-501 on the settled U-500 sheet. */
    private static Bench treater() throws Exception {
        return bench(HydroCrackerUnit.TREATER, HydroCrackerUnit.treater(), HydroCrackerUnit.simulatorCase(), HydroCrackerUnit.SIZED,
                List.of(HydroCrackerUnit.CHARGE, HydroCrackerUnit.TREATER_HYDROGEN, HydroCrackerUnit.TREATER_QUENCH, HydroCrackerUnit.TREATED), 50e-6, null);
    }

    /** R-502 on the settled U-500 sheet, on T-501's bottoms with what {@code treater}'s bed leaves in it. */
    private static Bench cracker(Bench treater) throws Exception {
        return bench(HydroCrackerUnit.CRACKER, HydroCrackerUnit.cracker(), HydroCrackerUnit.simulatorCase(), HydroCrackerUnit.SIZED,
                List.of(HydroCrackerUnit.RECYCLE_CHARGE, HydroCrackerUnit.CRACKER_HYDROGEN, HydroCrackerUnit.CRACKER_QUENCH, HydroCrackerUnit.CRACKED), 50e-6, treater);
    }

    /**
     * Reactor {@code name} on the stored run of its unit's sheet.
     *
     * @param lines  the sheet's feed, hydrogen, quench and effluent
     * @param before the reactor whose oil joins this one's in the column it is fed from, null where it takes the unit's own feed: a stored sheet keeps no contents, so each cut
     *               carries what that reactor's bed leaves on it, not its own default
     */
    private static Bench bench(String name, ReactorDesign design, byte[] simulatorCase, HydroUnit.Sized sized, List<String> lines, double sulfurLimit, Bench before) throws Exception {
        var body = SheetBody.unpack(simulatorCase);
        var run = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), MODEL).run();
        var feed = run.streams().get(lines.get(0));
        var bench = new Bench(name, design, new Supply(feed, sized.bore(lines.get(0))), gas(run.streams().get(lines.get(1)), sized.bore(lines.get(1))),
                gas(run.streams().get(lines.get(2)), sized.bore(lines.get(2))), sized.bore(lines.get(3)), design.sets().outletPascal() - 1e5, sulfurLimit);
        if (before != null) bench = bench.recycled(before, fresh(before), fresh(bench));
        // The bed below, solved apart, is the sheet's: it reads what the stored run reads.
        var fresh = sheet(bench, fresh(bench));
        var stored = run.reports().get(name).readings();
        for (int z = 0; z < bench.design().zones().size(); z++)
            assertEquals(stored.get(TrickleBedUnit.zone(z, TrickleBedUnit.RISE)), fresh.readings().zoneRise()[z], .02, name + ": zone " + (z + 1) + "'s rise on the sheet");
        assertEquals(stored.get(TrickleBedUnit.SULFUR_OUT), fresh.sulfurOut(), .01 * fresh.sulfurOut(), name + ": the sheet's sulfur");
        return bench;
    }

    /** A gas supply: the trace of cuts a recycle carries came through the reactors, so it carries nothing; a cut's own default would be a raw oil's sulfur. */
    private static Supply gas(FlowStream stream, double bore) {
        return new Supply(stream.withTags(TagSet.of(new double[MODEL.tagModel().tagCount()][stream.amounts().length], stream.amounts().length, null)), bore);
    }

    /** {@code stream} at {@code kelvin}, its pressure and contents kept. */
    private static FlowStream at(FlowStream stream, double kelvin) {
        var state = MODEL.equilibriumTP(kelvin, stream.pressure(), stream.amounts(), () -> {
        }, null);
        return new FlowStream(kelvin, stream.pressure(), stream.amounts(), state.fluidEnthalpy(), stream.mass(), state).withTags(stream.tags());
    }

    /** What {@code stream}'s compounds carry where each holds what it holds in {@code left}, kg of a tag a mole of its carrier. */
    private static TagSet carried(FlowStream stream, BedStream left) {
        var moles = stream.amounts();
        var kg = new double[left.tags().length][moles.length];
        for (int g = 0; g < kg.length; g++) for (int c = 0; c < moles.length; c++) if (left.moles()[c] > 0) kg[g][c] = left.tags()[g][c] / left.moles()[c] * moles[c];
        return TagSet.of(kg, moles.length, null);
    }

    private static List<CatalystState> fresh(Bench bench) {
        return Collections.nCopies(bench.design().zones().size(), HydroCatalysts.LOADED);
    }

    // ---- The bed as the sheet solves it ----

    private static BedStream bed(FlowStream s) {
        var tags = s.tags() == null ? MODEL.tagModel().defaults(s.amounts()) : s.tags();
        return new BedStream(s.amounts(), tags.kg(), s.state() == null ? s.enthalpy() : s.state().fluidEnthalpy());
    }

    private static BedSolve.Solved solve(Bench bench, List<CatalystState> states, double hours) {
        return solve(bench, states, hours, 1);
    }

    /** The bed's table on {@code flow} times every stream it takes. */
    private static BedSolve.Solved solve(Bench bench, List<CatalystState> states, double hours, double flow) {
        var catalog = EventPathWorld.CATALOG;
        var thermo = new EngineBedThermo(MODEL);
        var axis = thermo.axis(MODEL.tagModel().tags());
        var design = bench.filled();
        var quench = bed(bench.quench().stream());
        double held = quench.mass(axis.molarMass());
        var takes = new ArrayList<BedStream>();
        for (double set : design.sets().quenchKilogramsPerSecond()) takes.add(quench.times(flow * set / held));
        return assertInstanceOf(BedSolve.Solved.class, BedSolve.solve(new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, catalog.catalysts()), catalog.bedReactions(), axis,
                BedSolve.Cuts.of(catalog, catalog.presets().network().packageId(), axis), states, bed(bench.feed().stream()).times(flow), bed(bench.hydrogen().stream()).times(flow), takes, hours), thermo, () -> {
        }));
    }

    private static Sheet sheet(Bench bench, List<CatalystState> states) {
        var axis = new EngineBedThermo(MODEL).axis(MODEL.tagModel().tags());
        var cycle = cycle(bench, states);
        double oil = 0;
        for (int i : axis.cutIndices()) oil += cycle.effluent().moles()[i] * axis.molarMass(i);
        return new Sheet(cycle.readings(), cycle.effluent().tag(axis.tag("sulfur")) / oil, cycle.hydrogen().consumed());
    }

    /** A second of {@code bench}'s bed on {@code states}, as the sheet makes it. */
    private static BedCycle.CycleResult cycle(Bench bench, List<CatalystState> states) {
        var table = solve(bench, states, BedLife.AGE_STEP_HOURS).table();
        var axis = table.axis();
        var design = bench.filled();
        var quench = bed(bench.quench().stream());
        double set = 0;
        for (double q : design.sets().quenchKilogramsPerSecond()) set += q;
        return BedCycle.step(table, new BedCycle.Taken(bed(bench.feed().stream()), bed(bench.hydrogen().stream()), quench.times(set / quench.mass(axis.molarMass())), 1), Double.POSITIVE_INFINITY, design);
    }

    /** The catalyst after {@code hours} at these inlets, laid as the sheet's {@code age_hours} lays it ({@link BedLife#aged}). */
    private static List<CatalystState> aged(Bench bench, double hours) {
        var catalog = EventPathWorld.CATALOG;
        var pellets = bench.design().zones().stream().map(zone -> Pellet.of(zone.catalyst().orElseThrow(), catalog.catalysts())).toList();
        return BedLife.aged(pellets, fresh(bench), hours, (span, worn) -> {
            var solved = solve(bench, worn, span);
            return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), solved.readings());
        });
    }

    /** What the bed takes on {@code oil} times its feed and {@code gas} times its hydrogen and quench, kg/s. */
    private static BedTable.Intake intake(Bench bench, double oil, double gas) {
        double[] quench = bench.filled().sets().quenchKilogramsPerSecond().clone();
        for (int k = 0; k < quench.length; k++) quench[k] *= gas;
        return new BedTable.Intake(oil * bench.feed().stream().mass(), gas * bench.hydrogen().stream().mass(), quench);
    }

    /**
     * Its run proves that a table gives its bed's pressure drop at other flows by the bed's own law ({@link BedTable#dropBelow(int, BedTable.Intake, BedTable.Intake)}):
     * its own number at its own flows, a fresh table's within {@link #DROP_BAND} at half and at double them, under it on gas alone, and none with nothing taken.
     */
    @Test
    void aBedsDropFollowsItsFlowsAsAFreshTableSays() throws Exception {
        for (var bench : List.of(residue(), treater())) {
            var states = fresh(bench);
            var table = solve(bench, states, BedLife.AGE_STEP_HOURS).table();
            var solved = intake(bench, 1, 1);
            double own = table.dropBelow(-1);
            assertEquals(own, table.dropBelow(-1, solved, solved), 1e-9 * own, bench.name() + ": its own flows");
            for (double flow : new double[] {.5, 2}) {
                double law = table.dropBelow(-1, solved, intake(bench, flow, flow)), fresh = solve(bench, states, BedLife.AGE_STEP_HOURS, flow).table().dropBelow(-1);
                System.out.println("BED_DROP " + bench.name() + " flow=" + flow + " law=" + law + " fresh=" + fresh + " own=" + own);
                assertEquals(fresh, law, DROP_BAND * fresh, bench.name() + " at " + flow + " times its flows");
            }
            double gas = table.dropBelow(-1, solved, intake(bench, 0, 1));
            System.out.println("BED_DROP " + bench.name() + " gas alone=" + gas);
            assertTrue(gas > 0 && gas < own, bench.name() + " on gas alone: " + gas);
            assertEquals(0, table.dropBelow(-1, solved, intake(bench, 0, 0)), bench.name() + ": nothing taken");
        }
    }

    /** What a fresh table differs by: at another flow the bed converts another share, so its lower zones are not as warm. */
    private static final double DROP_BAND = .05;

    // ---- The rig ----

    /** A bench in the engine: its world, its reactor, the bookings at its nozzles and what its cycles made. */
    private record Rig(Bench bench, EventPathWorld w, long id, ReactorWorldClosureTest.Booked booked, ReactorWorldClosureTest.Totals totals) {
        ReactorOperation operation() {
            return w.reactors.operation();
        }

        String line(ReactorCut.Nozzle nozzle) {
            Long island = w.registry.portOwner(ReactorCut.identity(id, nozzle, true));
            return nozzle + " " + (island == null ? "no island" : w.describe(island));
        }
    }

    private static Rig rig(Bench bench, List<CatalystState> states) {
        return rig(bench, states, 1);
    }

    /** As {@link #rig(Bench, List)}, its effluent's line {@code pipes} long. */
    private static Rig rig(Bench bench, List<CatalystState> states, int pipes) {
        var w = new EventPathWorld();
        w.reactors();
        w.runTo(100);
        var design = bench.filled();
        var shape = ReactorLayout.shape(bench.design(), EquipmentShape.Heading.NORTH, ReactorLayout.leastSupport(bench.design()), 0);
        var facts = ShellReactors.reactor(shape, bench.design());
        var node = ReactorWorldClosureTest.at(0, Y, 0);
        var faces = Map.of(ReactorCut.Nozzle.FEED, PhysicalFluidTopology.Direction.WEST, ReactorCut.Nozzle.HYDROGEN, PhysicalFluidTopology.Direction.EAST,
                ReactorCut.Nozzle.QUENCH, PhysicalFluidTopology.Direction.SOUTH, ReactorCut.Nozzle.EFFLUENT, PhysicalFluidTopology.Direction.NORTH);
        var ports = new ArrayList<PhysicalFluidTopology.Port>();
        for (var n : ReactorCut.Nozzle.values()) ports.add(new PhysicalFluidTopology.Port(node, faces.get(n), n.port()));
        double height = design.zones().stream().mapToDouble(ReactorDesign.Zone::heightMetres).sum();
        long id = w.placeReactor(node, ports, VesselGeometry.prism(design.diameterMetres(), height), facts);
        w.runTo(w.ledger.onlineTick() + 20);
        var unit = w.ledger.reactor(id);
        if (unit == null) unit = ReactorUnit.empty(id, w.model.components().size(), facts.zones());
        var zones = new ArrayList<ReactorUnit.Zone>();
        for (int z = 0; z < facts.zones(); z++)
            zones.add(new ReactorUnit.Zone(design.zones().get(z).catalystKilograms(), CatalystDesigns.intern(design.zones().get(z).catalyst().orElseThrow()), states.get(z)));
        w.ledger.reactor(unit.withZones(zones));
        var totals = new ReactorWorldClosureTest.Totals(w.model.components().size());
        w.reactors.operation().observe(totals);
        var booked = new ReactorWorldClosureTest.Booked(w, id);
        w.coordinator.ports(IslandCoordinator.Ports.both(IslandCoordinator.Ports.both(w.cut, w.reactors), booked));

        metered(w, bench.feed(), -1, PhysicalFluidTopology.Direction.EAST, new UUID(7, 1));
        metered(w, bench.hydrogen(), 1, PhysicalFluidTopology.Direction.WEST, new UUID(7, 2));
        // The quench's port takes the distributors' sets by itself.
        var north = PhysicalFluidTopology.Direction.NORTH;
        w.place(0, Y, 1, Kind.PIPE, north, bench.quench().bore());
        w.place(0, Y, 2, Kind.GENERATOR, north, source(w, bench.quench().stream()), bench.quench().bore());
        for (int z = 1; z <= pipes; z++) w.place(0, Y, -z, Kind.PIPE, north, bench.effluentBore());
        w.place(0, Y, -pipes - 1, Kind.VOID, north, new FluidDeviceSpec(1, 623.15, bench.voidPressure(), bench.hydrogen().stream().amounts()), bench.effluentBore());
        return new Rig(bench, w, id, booked, totals);
    }

    /** A generator of {@code supply}'s stream on the reactor's axis at side {@code x}, through a valve set to its mass flow. */
    private static void metered(EventPathWorld w, Supply supply, int x, PhysicalFluidTopology.Direction in, UUID sensor) {
        double bore = supply.bore();
        w.place(x, Y, 0, Kind.PIPE, in, bore);
        w.place(2 * x, Y, 0, Kind.VALVE, in, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, supply.stream().mass(), sensor, 1), null, bore);
        w.place(3 * x, Y, 0, Kind.PIPE, in, bore);
        w.place(4 * x, Y, 0, Kind.GENERATOR, in, source(w, supply.stream()), bore);
    }

    /** {@code stream} as a generator's charge: its temperature, pressure and composition, each tag stated by carrier. */
    static FluidDeviceSpec source(EventPathWorld w, FlowStream stream) {
        var ids = w.model.components();
        var mass = w.model.molecularWeights();
        var moles = stream.amounts();
        double total = stream.total();
        var shares = Arrays.stream(moles).map(n -> n / total).toArray();
        var contents = new LinkedHashMap<String, Map<String, Double>>();
        var tags = stream.tags();
        if (tags != null) {
            // A compound that holds less than its default says so: a tag left out would stand at the default.
            var defaults = w.model.tagModel().defaults(moles).kg();
            for (int g = 0; g < tags.kg().length; g++) {
                var by = new LinkedHashMap<String, Double>();
                for (int c = 0; c < moles.length; c++) if ((tags.kg()[g][c] > 0 || defaults[g][c] > 0) && moles[c] > 0) by.put(ids.get(c), tags.kg()[g][c] / (moles[c] * mass[c]));
                if (!by.isEmpty()) contents.put(w.model.tagModel().tags().get(g).id(), by);
            }
        }
        return new FluidDeviceSpec(1, stream.temperature(), stream.pressure(), shares).withContents(contents);
    }

    // ---- The checks ----

    /**
     * What a watched run read: the last cycle, the conditions and notices of every cycle, the cycles, the tables asked in it, the port islands seen at rest,
     * the least and the most of the feed (kg/s) and of the gas's share of the effluent's volume at its nozzle, by cycle.
     */
    private record Watched(ReactorOperation.Shown last, TreeSet<String> conditions, int cycles, int asked, TreeSet<String> resting, double[] feed, double[] gas) {
    }

    /** Runs {@code cycles} cycles and closes the unit's moles, energy and tags over them, each to 1e-12 of what passed its nozzles. */
    private static Watched closed(Rig rig, int cycles, String label) {
        var w = rig.w();
        int n = w.model.components().size(), q = w.model.tagModel().tagCount();
        var as = new ReactorWorldClosureTest.Rig(w, rig.id(), "", rig.booked(), 0, 0);
        var b = rig.booked();
        double[] start = ReactorWorldClosureTest.held(as), made0 = rig.totals().made();
        double heat0 = rig.totals().heat();
        var consumed0 = rig.totals().consumed();
        Arrays.fill(b.moles, 0);
        b.energy = b.gross = b.grossMoles = 0;
        for (var row : b.tags) Arrays.fill(row, 0);
        Arrays.fill(b.grossTags, 0);
        var conditions = new TreeSet<String>();
        var resting = new TreeSet<String>();
        double[] feed = {Double.POSITIVE_INFINITY, 0}, gas = {Double.POSITIVE_INFINITY, 0};
        int seen = 0, asked = 0;
        long lastCycle = -1, lastAsked = w.ledger.reactor(rig.id()).state().lastAsked(), from = w.ledger.onlineTick();
        while (w.ledger.onlineTick() < from + (long) cycles * ReactorOperation.CYCLE_TICKS) {
            w.tick();
            var shown = rig.operation().shown(rig.id());
            if (shown.tick() != lastCycle) {
                lastCycle = shown.tick();
                seen++;
                shown.conditions().forEach(c -> conditions.add(c.name()));
                shown.table().forEach(c -> conditions.add(c.name()));
                spread(feed, shown.feedKilogramsPerSecond());
                spread(gas, gasShare(rig));
            }
            long now = w.ledger.reactor(rig.id()).state().lastAsked();
            if (now != lastAsked) {
                lastAsked = now;
                asked++;
            }
            for (var nozzle : ReactorCut.Nozzle.values()) {
                Long island = w.registry.portOwner(ReactorCut.identity(rig.id(), nozzle, true));
                if (island != null && w.coordinator.certified(island)) resting.add(nozzle.name());
            }
        }
        double[] end = ReactorWorldClosureTest.held(as), made = rig.totals().made();
        double heat = rig.totals().heat() - heat0, moles = 0, tags = 0, through = 0;
        for (int i = 0; i < n; i++) moles = Math.max(moles, Math.abs(end[i] - start[i] - b.moles[i] - (made[i] - made0[i])) / b.grossMoles);
        double energy = Math.abs(end[n] - start[n] - b.energy - heat) / Math.max(b.gross, Math.abs(heat));
        for (double v : b.grossTags) through = Math.max(through, v);
        for (int g = 0; g < q; g++) {
            String id = w.model.tagModel().tags().get(g).id();
            double left = rig.totals().consumed().getOrDefault(id, 0d) - consumed0.getOrDefault(id, 0d);
            for (int c = 0; c < n; c++) left += end[n + 1 + g * n + c] - start[n + 1 + g * n + c] - b.tags[g][c];
            tags = Math.max(tags, Math.abs(left) / through);
        }
        System.out.println("HYDRO_REACTOR_CLOSURE " + label + " moles=" + moles + " energy=" + energy + " tags=" + tags);
        assertTrue(moles <= 1e-12, label + ": the components close: " + moles);
        assertTrue(energy <= 1e-12, label + ": the energy closes: " + energy);
        assertTrue(tags <= 1e-12, label + ": the tags close: " + tags);
        return new Watched(rig.operation().shown(rig.id()), conditions, seen, asked, resting, feed, gas);
    }

    private static void spread(double[] range, double value) {
        range[0] = Math.min(range[0], value);
        range[1] = Math.max(range[1], value);
    }

    /** The gas's share of the volume at the effluent's port node. */
    private static double gasShare(Rig rig) {
        long port = ReactorCut.identity(rig.id(), ReactorCut.Nozzle.EFFLUENT, true);
        for (var node : rig.w().coordinator.observe(rig.w().registry.portOwner(port)).graph().reservoirs())
            if (node.id() == port) return node.state().vaporVolume() / (node.state().vaporVolume() + TestPhases.liquidVolume(node.state()) + TestPhases.waterVolume(node.state()));
        throw new AssertionError("no effluent node");
    }

    /** The bench on {@code states} in the engine makes what the bed makes on the sheet, and nothing on it holds or falls short. */
    private static Rig proven(Bench bench, List<CatalystState> states, String label) {
        var sheet = sheet(bench, states);
        var rig = rig(bench, states);
        rig.w().runTo(4000);
        assertNotNull(rig.operation().table(rig.id()), label + ": the table is in force: " + rig.operation().shown(rig.id()));
        var watched = closed(rig, 20, label);
        var shown = watched.last();
        var out = rig.w().ledger.reactor(rig.id()).held(ReactorCut.Nozzle.EFFLUENT);
        double sulfur = 0, oil = 0;
        var kg = AccountTags.onAxis(out.tags(), rig.w().model.tagModel()).kg()[rig.w().model.tagModel().indexOf("sulfur")];
        for (double v : kg) sulfur += v;
        var moles = out.account().moles();
        for (int i = 0; i < moles.length; i++)
            if ("petroleum_fraction".equals(EventPathWorld.CATALOG.name(rig.w().model.components().get(i)).kind())) oil += moles[i] * rig.w().model.molecularWeights()[i];
        System.out.println("HYDRO_REACTOR " + label + " sheet: rise=" + Arrays.toString(sheet.readings().zoneRise()) + " removed=" + sheet.readings().sulfurRemoved() + " sulfur=" + sheet.sulfurOut() + " mean=" + sheet.readings().averageKelvin()
                + " drop=" + sheet.readings().pressureDrop() + " hydrogen=" + sheet.hydrogenTaken());
        System.out.println("HYDRO_REACTOR " + label + " engine: rise=" + Arrays.toString(shown.readings().zoneRise()) + " removed=" + shown.readings().sulfurRemoved() + " sulfur=" + sulfur / oil + " mean=" + shown.readings().averageKelvin()
                + " drop=" + shown.readings().pressureDrop() + " feed=" + shown.feedKilogramsPerSecond() + " hydrogen=" + shown.hydrogenKilogramsPerSecond() + " quench=" + Arrays.toString(shown.quenchKilogramsPerSecond())
                + " cycles=" + watched.cycles() + " tables=" + watched.asked() + " conditions=" + watched.conditions() + " notices=" + shown.notices() + " resting=" + watched.resting()
                + " feed_range=" + Arrays.toString(watched.feed()) + " effluent_gas_volume=" + Arrays.toString(watched.gas()));
        var job = rig.w().ledger.reactor(rig.id()).state().inForce();
        System.out.println("HYDRO_REACTOR_TABLE " + label + " asked at " + job.tick() + " on feed " + mass(rig, job, job.feed()) + " hydrogen " + mass(rig, job, job.hydrogen()) + " quench "
                + job.quench().stream().map(q -> mass(rig, job, q)).toList() + " kg/s; now " + rig.w().ledger.onlineTick());
        for (var nozzle : ReactorCut.Nozzle.values()) System.out.println("HYDRO_REACTOR_LINE " + label + " " + rig.line(nozzle));

        assertTrue(rig.w().held.isEmpty(), label + ": no held island: " + rig.w().held);
        assertEquals(0, rig.w().reactors.overdrawn(), label + ": no account overdrawn");
        assertEquals(0, rig.w().reactors.clamped(), label + ": no account clamped");
        assertEquals(0, rig.w().reactors.ahead(), label + ": no composition read ahead of its booking");
        assertEquals(0, rig.totals().negative(), label + ": no effluent component clamped at 0");
        assertTrue(shown.converting(), label + ": the bed converts: " + shown);
        for (var bad : List.of(BedTable.Notice.DRY_ZONE.name(), BedCycle.Condition.TABLE_REFUSED.name(), BedCycle.Condition.EFFLUENT_FULL.name()))
            assertFalse(watched.conditions().contains(bad), label + ": " + bad + " in " + watched.conditions());
        assertEquals(bench.feed().stream().mass(), shown.feedKilogramsPerSecond(), .01 * bench.feed().stream().mass(), label + ": the feed");
        assertEquals(bench.hydrogen().stream().mass(), shown.hydrogenKilogramsPerSecond(), .01 * bench.hydrogen().stream().mass(), label + ": the hydrogen");
        assertEquals(sheet.readings().sulfurRemoved(), shown.readings().sulfurRemoved(), .03, label + ": the sulfur removed");
        assertTrue(sulfur / oil <= bench.sulfurLimit(), label + ": the oil leaves with " + sulfur / oil * 1e6 + " ppm sulfur");
        for (int z = 0; z < states.size(); z++) assertEquals(sheet.readings().zoneRise()[z], shown.readings().zoneRise()[z], 2, label + ": zone " + (z + 1) + "'s rise");
        return rig;
    }

    private static double mass(Rig rig, ReactorUnit.Job job, ReactorUnit.Flow flow) {
        double kg = 0;
        var moles = flow.moles();
        for (int i = 0; i < moles.length; i++) kg += moles[i] * MODEL.molecularWeights()[MODEL.components().indexOf(job.compounds().get(i))];
        return kg;
    }

    /** R-301 on fresh catalyst; what it keeps between two cycles is printed as {@link ReactorMemoryTest} counts it. */
    @Test
    void theDieselReactorMakesItsProduct() throws Exception {
        var bench = diesel();
        var rig = proven(bench, fresh(bench), "R-301 fresh");
        // Printed, not gated: a line at rest lets the logs of the inlets grow (LoggedUnitCut#prune; its fix is on another batch).
        for (long tick : new long[]{6_000, 18_000}) {
            rig.w().runTo(tick);
            kept(rig, "R-301");
        }
    }

    /** R-301 on catalyst a year old: slower, and still in specification. */
    @Test
    void theDieselReactorHoldsItsProductOnCokedCatalyst() throws Exception {
        var bench = diesel();
        var states = aged(bench, HydroUnit.COKED_HOURS);
        for (var state : states) assertTrue(state.coke() > 0 && state.hardened() > .1 && Math.abs(state.processHours() - HydroUnit.COKED_HOURS) < 1, "worn a year: " + state);
        proven(bench, states, "R-301 at a year");
    }

    /**
     * R-401 on fresh catalyst. Its second bed stands 1.9 K off the sheet's, of the 2 K allowed: its table is asked on 34.7 kg/s while the line
     * starts, and the feed settles at 32.0, inside the 20 % flow band.
     */
    @Test
    void theResidueReactorMakesItsProduct() throws Exception {
        var bench = residue();
        kept(proven(bench, fresh(bench), "R-401 fresh"), "R-401");
    }

    /** R-501, then R-502 on the oil it leaves, on fresh catalyst. */
    @Test
    void theCrackersReactorsMakeTheirProducts() throws Exception {
        var treater = treater();
        kept(proven(treater, fresh(treater), "R-501 fresh"), "R-501");
        var cracker = cracker(treater);
        kept(proven(cracker, fresh(cracker), "R-502 fresh"), "R-502");
    }

    /** R-401 on 1,000 h old catalyst, its oil as hot as the sheet then sets it. */
    @Test
    void theResidueReactorHoldsItsProductOnCokedCatalyst() throws Exception {
        var bench = residue();
        var states = aged(bench, HydroResidueUnit.COKED_HOURS);
        proven(bench.heated(HydroResidueUnit.COKED_INLET, bench.hydrogen().stream().temperature()), states, "R-401 at 1,000 h");
    }

    /** R-501, then R-502 on the oil it leaves, on 1,000 h old catalyst and as hot as the sheet then sets them. */
    @Test
    void theCrackersReactorsHoldTheirProductsOnCokedCatalyst() throws Exception {
        var fresh = treater();
        var old = aged(fresh, HydroCrackerUnit.COKED_HOURS);
        var treater = fresh.heated(HydroCrackerUnit.COKED_INLET, fresh.hydrogen().stream().temperature());
        proven(treater, old, "R-501 at 1,000 h");
        var clean = cracker(fresh);
        var coked = aged(clean, HydroCrackerUnit.COKED_HOURS);
        var cracker = clean.heated(HydroCrackerUnit.COKED_CRACKER_INLET, HydroCrackerUnit.COKED_CRACKER_GAS_INLET).recycled(treater, old, coked);
        proven(cracker, coked, "R-502 at 1,000 h");
    }

    /** Prints what the reactor keeps between two cycles, by part; the parts share objects, {@code all} counts each once. */
    private static void kept(Rig rig, String label) {
        var unit = rig.w().ledger.reactor(rig.id());
        var run = rig.operation().kept(rig.id());
        var logs = rig.w().reactors.kept(rig.id());
        var line = new StringBuilder("HYDRO_REACTOR_MEMORY " + label + " tick=" + rig.w().ledger.onlineTick() + " all=" + ReactorMemoryTest.bytes(List.of(unit, run, logs))
                + " without_logs=" + ReactorMemoryTest.bytes(List.of(unit.withLogs(List.of()), run)));
        for (var nozzle : ReactorCut.Nozzle.values()) line.append(' ').append(nozzle).append('=').append(ReactorMemoryTest.bytes(unit.held(nozzle)));
        var job = unit.state().inForce();
        line.append(" job=").append(ReactorMemoryTest.bytes(job)).append(" (feed ").append(ReactorMemoryTest.bytes(job.feed())).append(", hydrogen ").append(ReactorMemoryTest.bytes(job.hydrogen()))
                .append(", quench ").append(ReactorMemoryTest.bytes(job.quench())).append(", ").append(job.compounds().size()).append(" compounds) pending=").append(unit.state().pending().size())
                .append(" table=").append(ReactorMemoryTest.bytes(rig.operation().table(rig.id()))).append(" run=").append(ReactorMemoryTest.bytes(run)).append(" logs=").append(ReactorMemoryTest.bytes(logs));
        System.out.println(line);
    }

    /** A steady reactor keeps as much between two cycles at tick 18,000 as at tick 6,000: no log grows while its lines plan nothing. */
    @Test
    void aSteadyReactorKeepsAConstantAmount() throws Exception {
        var bench = diesel();
        var rig = rig(bench, fresh(bench));
        rig.w().runTo(6_000);
        long early = allKept(rig);
        rig.w().runTo(18_000);
        assertEquals(early, allKept(rig), "bytes kept at tick 18,000 against tick 6,000");
        assertTrue(early <= 32 * 1024, "R-301 keeps " + early + " bytes");
    }

    /**
     * Fault 16: a water supply tees into R-301's effluent, is switched off and on again. Its return finds the reactor giving, so
     * the line's junctions hold what they held and the void gets the water's own flow; filled on the water alone they held
     * 156 kg of it, which the void then got.
     */
    @Test
    void aSideSupplySwitchedOnAgainTakesItsShareOfTheLine() throws Exception {
        var bench = diesel();
        var rig = rig(bench, fresh(bench), 8);
        var w = rig.w();
        double set = HydroUnit.WASH_FLOW * w.model.molecularWeights()[w.model.components().indexOf("Water")];
        var west = PhysicalFluidTopology.Direction.WEST;
        w.place(1, Y, -5, Kind.PIPE, west, .05);
        w.place(2, Y, -5, Kind.VALVE, west, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, set, new UUID(7, 9), 1), null, .05);
        w.place(3, Y, -5, Kind.PIPE, west, .05);
        double[] water = new double[w.model.components().size()];
        water[w.model.components().indexOf("Water")] = 1;
        long supply = w.place(4, Y, -5, Kind.GENERATOR, west, new FluidDeviceSpec(1, 313.15, 52e5, water), .05);
        w.runTo(w.ledger.onlineTick() + 2_000);
        double held = line(rig)[1];
        // The effluent has a little water of its own: the loop's gas comes from the absorber's solvent.
        int wet = w.model.components().indexOf("Water");
        double passes = set + (bench.hydrogen().stream().amounts()[wet] + bench.quench().stream().amounts()[wet]) * w.model.molecularWeights()[wet];
        assertEquals(passes, line(rig)[0], .02 * set, "the water passes");
        supplied(w, supply, false);
        w.runTo(w.ledger.onlineTick() + 600);
        supplied(w, supply, true);
        double extra = 0, junctions = 0;
        long read = -1;
        for (long end = w.ledger.onlineTick() + 600; w.ledger.onlineTick() < end; ) {
            w.tick();
            var now = line(rig);
            if (now[2] == read) continue;
            read = (long) now[2];
            extra += (now[0] - passes) * now[3];
            junctions = Math.max(junctions, now[1]);
        }
        assertTrue(w.held.isEmpty(), "no held island: " + w.held);
        System.out.printf(java.util.Locale.ROOT, "HYDRO_REACTOR side supply back: %.2f kg of water over its own flow, junctions at most %.1f kg for %.1f%n", extra, junctions, held);
        assertTrue(extra <= 5, "the void gets " + extra + " kg of water over the supply's flow");
        assertTrue(junctions <= 1.25 * held, "the junctions hold at most " + junctions + " kg, " + held + " before");
        assertEquals(passes, line(rig)[0], .02 * set, "the water passes again");
    }

    private static void supplied(EventPathWorld w, long supply, boolean on) {
        var r = w.registry.registrations().get(supply);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(supply, new WorldTopologyLedger.Registration(r.device().withGeneratorEnabled(on), r.spec(), r.revision() + 1))), w.ledger.nextIdentity(), null);
    }

    /** The effluent's line over its last interval: the water it gives its void, kg/s, what its junctions hold, kg, the tick it ended at and its length, s. */
    private static double[] line(Rig rig) {
        long island = rig.w().registry.portOwner(ReactorCut.identity(rig.id(), ReactorCut.Nozzle.EFFLUENT, true));
        var snapshot = rig.w().coordinator.observe(island);
        var model = rig.w().coordinator.model(island);
        var mass = model.molecularWeights();
        int water = model.components().indexOf("Water");
        double out = 0, held = 0;
        var last = snapshot.lastResult().orElse(null);
        if (last != null && water >= 0) for (var b : last.boundaries()) if (b.moles()[water] < 0) out -= b.moles()[water] * mass[water] / last.advancedSeconds();
        for (var node : snapshot.graph().reservoirs()) if (node.junction()) for (int c = 0; c < mass.length; c++) held += node.inventory().moles()[c] * mass[c];
        return new double[]{out, held, snapshot.clock().committedTick(), last == null ? 0 : last.advancedSeconds()};
    }

    private static long allKept(Rig rig) {
        return ReactorMemoryTest.bytes(List.of(rig.w().ledger.reactor(rig.id()), rig.operation().kept(rig.id()), rig.w().reactors.kept(rig.id())));
    }
}
