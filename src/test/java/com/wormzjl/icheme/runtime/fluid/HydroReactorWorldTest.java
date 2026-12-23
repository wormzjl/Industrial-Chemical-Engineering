package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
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
import com.wormzjl.icheme.testworld.HydroCatalysts;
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
    }

    /** What the sheet's own solve reads of a bench: the bed table's cycle, the sulfur in the oil that leaves (kg/kg). */
    record Sheet(BedCycle.Readings readings, double sulfurOut, double hydrogenTaken) {
    }

    /** R-301 on the streams of the settled U-300 sheet the simulator at spawn opens. */
    private static Bench diesel() throws Exception {
        var body = SheetBody.unpack(HydroUnit.simulatorCase());
        var run = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), MODEL).run();
        var bench = new Bench(HydroUnit.REACTOR, HydroUnit.reactor(), supply(run.streams().get(HydroUnit.CHARGE), HydroUnit.CHARGE), supply(run.streams().get(HydroUnit.HYDROGEN), HydroUnit.HYDROGEN),
                supply(run.streams().get(HydroUnit.QUENCH), HydroUnit.QUENCH), HydroUnit.SIZED.bore(HydroUnit.EFFLUENT), 49e5, 10e-6);
        // The bed below, solved apart, is the sheet's: it reads what the stored run reads.
        var fresh = sheet(bench, fresh(bench));
        var stored = run.reports().get(HydroUnit.REACTOR).readings();
        for (int z = 0; z < bench.design().zones().size(); z++)
            assertEquals(stored.get(TrickleBedUnit.zone(z, TrickleBedUnit.RISE)), fresh.readings().zoneRise()[z], .02, "zone " + (z + 1) + "'s rise on the sheet");
        assertEquals(stored.get(TrickleBedUnit.SULFUR_OUT), fresh.sulfurOut(), .01 * fresh.sulfurOut(), "the sheet's sulfur");
        return bench;
    }

    private static Supply supply(FlowStream stream, String line) {
        return new Supply(stream, HydroUnit.SIZED.bore(line));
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
        var catalog = EventPathWorld.CATALOG;
        var thermo = new EngineBedThermo(MODEL);
        var axis = thermo.axis(MODEL.tagModel().tags());
        var design = bench.filled();
        var quench = bed(bench.quench().stream());
        double held = quench.mass(axis.molarMass());
        var takes = new ArrayList<BedStream>();
        for (double set : design.sets().quenchKilogramsPerSecond()) takes.add(quench.times(set / held));
        return assertInstanceOf(BedSolve.Solved.class, BedSolve.solve(new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, catalog.catalysts()), catalog.catalyticReactions(), axis,
                BedSolve.Cuts.of(catalog, catalog.presets().network().packageId(), axis), states, bed(bench.feed().stream()), bed(bench.hydrogen().stream()), takes, hours), thermo, () -> {
        }));
    }

    private static Sheet sheet(Bench bench, List<CatalystState> states) {
        var table = solve(bench, states, TrickleBedUnit.AGE_STEP_HOURS).table();
        var axis = table.axis();
        var design = bench.filled();
        var quench = bed(bench.quench().stream());
        double set = 0;
        for (double q : design.sets().quenchKilogramsPerSecond()) set += q;
        var cycle = BedCycle.step(table, new BedCycle.Taken(bed(bench.feed().stream()), bed(bench.hydrogen().stream()), quench.times(set / quench.mass(axis.molarMass())), 1), Double.POSITIVE_INFINITY, design);
        double oil = 0;
        for (int i : axis.cutIndices()) oil += cycle.effluent().moles()[i] * axis.molarMass(i);
        return new Sheet(cycle.readings(), cycle.effluent().tag(axis.tag("sulfur")) / oil, cycle.hydrogen().consumed());
    }

    /** The catalyst after {@code hours} at these inlets, laid as the sheet's {@code age_hours} lays it: a bed solve every 100 h. */
    private static List<CatalystState> aged(Bench bench, double hours) {
        var catalog = EventPathWorld.CATALOG;
        var pellets = bench.design().zones().stream().map(zone -> Pellet.of(zone.catalyst().orElseThrow(), catalog.catalysts())).toList();
        double step = TrickleBedUnit.AGE_STEP_HOURS;
        return BedLife.run(pellets, fresh(bench), (at, worn, mark) -> {
            var solved = solve(bench, worn, step);
            return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), solved.readings());
        }, hours - step, step, new double[0], Regeneration.freeCarrier(catalog.catalyticReactions())).states();
    }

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
        w.place(0, Y, -1, Kind.PIPE, north, bench.effluentBore());
        w.place(0, Y, -2, Kind.VOID, north, new FluidDeviceSpec(1, 623.15, bench.voidPressure(), bench.hydrogen().stream().amounts()), bench.effluentBore());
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
    private static FluidDeviceSpec source(EventPathWorld w, FlowStream stream) {
        var ids = w.model.components();
        var mass = w.model.molecularWeights();
        var moles = stream.amounts();
        double total = stream.total();
        var shares = Arrays.stream(moles).map(n -> n / total).toArray();
        var contents = new LinkedHashMap<String, Map<String, Double>>();
        var tags = stream.tags();
        if (tags != null)
            for (int g = 0; g < tags.kg().length; g++) {
                var by = new LinkedHashMap<String, Double>();
                for (int c = 0; c < moles.length; c++) if (tags.kg()[g][c] > 0 && moles[c] > 0) by.put(ids.get(c), tags.kg()[g][c] / (moles[c] * mass[c]));
                if (!by.isEmpty()) contents.put(w.model.tagModel().tags().get(g).id(), by);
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
        for (var row : b.tags) for (double v : row) through = Math.max(through, Math.abs(v));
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

    /** R-301 on 1,000 h old catalyst: slower, and still in specification. */
    @Test
    void theDieselReactorHoldsItsProductOnCokedCatalyst() throws Exception {
        var bench = diesel();
        var states = aged(bench, 1000);
        for (var state : states) assertTrue(state.coke() > 0 && Math.abs(state.processHours() - 1000) < 1, "worn 1,000 h: " + state);
        proven(bench, states, "R-301 at 1,000 h");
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
}
