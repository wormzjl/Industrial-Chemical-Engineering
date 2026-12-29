package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * T3 of {@code ABSORBER_EQUIPMENT_REVIEW.md} (batch 2026-12-25-amine-absorption): a liquid too viscous to move stays where it lies, and the gas
 * beside it goes on. A trace of the heaviest cut in a gas at 45 °C stopped the gas's whole line.
 */
class HeavyOilInAGasLineTest {
    private static final double SET = .6;

    /** The flow of the line after half a minute, kg/s; {@code share} kg of {@code cut} per kg of hydrogen. */
    private static double flow(String cut, double share) {
        var world = new EventPathWorld();
        var axis = world.model.components();
        double[] gas = new double[axis.size()];
        int hydrogen = axis.indexOf("Hydrogen"), oil = axis.indexOf(cut);
        gas[hydrogen] = 1;
        gas[oil] = share * world.model.molecularWeight(hydrogen) / world.model.molecularWeight(oil);
        var spec = new FluidDeviceSpec(1, 318.15, 52e5, gas);
        var state = world.model.flashTP(318.15, 52e5, gas.clone(), () -> {});
        long source = world.place(0, 64, 0, Kind.GENERATOR, Direction.EAST, spec, .2);
        world.place(1, 64, 0, Kind.PIPE, Direction.EAST, spec, .2);
        world.place(2, 64, 0, Kind.VALVE, Direction.EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, SET, new UUID(5, 1), 1), spec, .2);
        world.place(3, 64, 0, Kind.PIPE, Direction.EAST, spec, .2); // a valve joins no void without a pipe between
        world.place(4, 64, 0, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 318.15, 47e5, gas), .2);
        world.runTo(600);
        long line = world.registry.owner(source);
        var snapshot = world.entries().stream().map(e -> e.snapshot()).filter(s -> s.id() == line).findFirst().orElseThrow();
        double kilograms = snapshot.lastResult().orElseThrow().averageMassFlows()[0];
        System.out.printf(Locale.ROOT, "HEAVY_OIL %s, %.0f mg/kg: %.4f kg/s, liquid %.1e of the volume; %s%n", cut, 1e6 * share, kilograms, state.condensedVolume() / state.volume(), snapshot.status());
        return kilograms;
    }

    /** A source, a pipe, a valve set to 0.6 kg/s and a void 5 bar lower: hydrogen alone, then with 10 mg/kg and more of a cut. */
    @Test
    void aTraceOfHeavyOilLetsTheGasPass() {
        var stopped = new ArrayList<String>();
        for (String cut : List.of("crude_pc10", "crude_pc11", "crude_pc12")) for (double share : new double[] {0, 10e-6, 2e-3, .02}) {
            double kilograms = flow(cut, share);
            if (Math.abs(kilograms - SET) > .01 * SET) stopped.add(String.format(Locale.ROOT, "%s, %.0f mg/kg: %.4f kg/s", cut, 1e6 * share, kilograms));
        }
        assertEquals(List.of(), stopped, "the gas passes its set flow");
    }

    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();

    private static int compound(String name) {
        return MODEL.components().indexOf(name);
    }

    /** A tank of 1 m3 at 45 °C and 10 bar holding hydrogen, water and the heavy cut, mol each, the hydrogen (or, with none, the cut) filling what is left, through a line and a fitting to a void at 5 bar. */
    private static PassiveNetwork vented(double water, double cut) {
        double[] n = new double[MODEL.componentCount()];
        n[compound("Hydrogen")] = 1;
        double gas = MODEL.flashTP(318.15, 10e5, n, () -> {}).volume();
        n[compound("Water")] = water;
        n[compound("crude_pc11")] = cut;
        n[compound("Hydrogen")] = 0;
        double liquids = MODEL.flashTP(318.15, 10e5, n, () -> {}).volume();
        if (liquids < .5) n[compound("Hydrogen")] = (1 - liquids) / gas;
        else for (int c = 0; c < n.length; c++) n[c] /= liquids;
        double[] hydrogen = new double[n.length];
        hydrogen[compound("Hydrogen")] = 1;
        var out = MODEL.flashTP(318.15, 5e5, hydrogen, () -> {});
        var run = new PipeResistance.Geometry(5, .05, .000045, 0);
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, MODEL.flashTP(318.15, 10e5, n, () -> {})),
                new PassiveNetwork.Reservoir(2, 0, out, NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, out, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(4, 0, 1, run), new PassiveNetwork.Pipe(5, 1, 2, run))), MODEL);
    }

    private static double tank(PassiveNetwork graph, String compound) {
        return graph.reservoirs().getFirst().inventory().moles()[compound(compound)];
    }

    /** A minute of {@code graph}, whose books close on every compound and on the energy. */
    private static PassiveNetwork minute(PassiveNetwork graph) {
        var solver = new PassiveIntervalSolver(MODEL);
        var built = graph;
        double[] booked = new double[MODEL.componentCount()];
        double energy = 0;
        for (int k = 0; k < 12; k++) {
            var result = solver.solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), () -> {});
            assertEquals(5, result.advancedSeconds(), 1e-9, "slice " + k);
            for (var b : result.boundaries()) {
                for (int c = 0; c < booked.length; c++) booked[c] += b.moles()[c];
                energy += b.totalEnergyJoule();
            }
            graph = result.graph();
        }
        double held = 0, moved = 0;
        for (int i = 0; i < 2; i++) {
            held += Math.abs(built.reservoirs().get(i).inventory().internalEnergy());
            moved += graph.reservoirs().get(i).inventory().internalEnergy() - built.reservoirs().get(i).inventory().internalEnergy();
        }
        assertEquals(energy, moved, 1e-9 * held, "energy, J");
        for (int c = 0; c < booked.length; c++) {
            double had = 0, has = 0;
            for (int i = 0; i < 2; i++) {
                had += built.reservoirs().get(i).inventory().moles()[c];
                has += graph.reservoirs().get(i).inventory().moles()[c];
            }
            assertEquals(booked[c], has - had, 1e-9 * Math.max(had, 1e-9), MODEL.components().get(c));
        }
        return graph;
    }

    @Test
    void theGasLeavesATankAndTheHeavyOilStays() {
        var built = vented(0, 10);
        var graph = minute(built);
        assertEquals(5e5, graph.reservoirs().getFirst().state().pressure(), 1e3, "vented to the void");
        assertTrue(tank(graph, "Hydrogen") < .6 * tank(built, "Hydrogen"), "the gas leaves");
        assertEquals(tank(built, "crude_pc11"), tank(graph, "crude_pc11"), 1e-12 * tank(built, "crude_pc11"), "the oil stays");
    }

    /** With no gas beside it the oil fills the tank, and its line is shut. */
    @Test
    void aTankFullOfTheHeavyOilKeepsItsLineShut() {
        var built = vented(0, 1e4);
        assertEquals(0, built.reservoirs().getFirst().state().vaporVolume());
        var result = new PassiveIntervalSolver(MODEL).solve(built, 5, PassiveIntervalSolver.Settings.defaults(), () -> {});
        assertEquals(0, result.averageMassFlows()[0]);
        assertEquals(3, result.graph().pipes().getFirst().blockedDirections());
        assertTrue(result.rejectionReasons().keySet().stream().anyMatch(r -> r.contains("IMMOBILE_LIQUID")), "" + result.rejectionReasons());
        assertEquals(tank(built, "crude_pc11"), tank(result.graph(), "crude_pc11"));
    }

    /** 1 m3 with 300 mol of hydrogen and of the cut each, at {@code kelvin} and 10 bar. */
    private static FluidThermodynamics.State thick(double kelvin) {
        double[] n = new double[MODEL.componentCount()];
        n[compound("Hydrogen")] = 300;
        n[compound("crude_pc11")] = 300;
        return MODEL.flashTP(kelvin, 10e5, n, () -> {});
    }

    /**
     * Oil within a few pascal seconds of the limit, {@code warmer} than it in kelvin, with hot gas led in or not. Thin enough to leave its tank it thickens in the fitting, which has no room for it: the
     * line shuts, and no interval is held. Too thick at the start, it stays and the gas leaves.
     */
    @ParameterizedTest
    @CsvSource({"1e-3, false", "1e-3, true", ".05, false", ".05, true", ".5, true", "-.5, false"})
    void oilAboutTheLimitHoldsNoInterval(double warmer, boolean fed) {
        double low = 318.15, high = 360;
        for (int i = 0; i < 50; i++) {
            double t = (low + high) / 2;
            var s = thick(t);
            if (MODEL.slotViscosity(s, s.slot(FluidThermodynamics.OIL), null, null, MODEL.defaultParticles()) > MODEL.solidSettings.immobileViscosity()) low = t;
            else high = t;
        }
        double[] hydrogen = new double[MODEL.componentCount()];
        hydrogen[compound("Hydrogen")] = 1;
        var out = MODEL.flashTP(low, 5e5, hydrogen, () -> {});
        var run = new PipeResistance.Geometry(5, .05, .000045, 0);
        var nodes = new ArrayList<>(List.of(new PassiveNetwork.Reservoir(1, 0, thick(low + warmer)), new PassiveNetwork.Reservoir(2, 0, out, NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, out, NodeKind.VOID)));
        var pipes = new ArrayList<>(List.of(new PassiveNetwork.Pipe(4, 0, 1, run), new PassiveNetwork.Pipe(5, 1, 2, run)));
        if (fed) {
            nodes.add(new PassiveNetwork.Reservoir(6, 0, MODEL.flashTP(low + 60, 12e5, hydrogen, () -> {}), NodeKind.GENERATOR));
            pipes.add(new PassiveNetwork.Pipe(7, 3, 0, run));
        }
        var built = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes, pipes), MODEL);
        var graph = minute(built);
        if (warmer < 0) {
            assertEquals(5e5, graph.reservoirs().getFirst().state().pressure(), 1e3, "the gas leaves");
            assertEquals(tank(built, "crude_pc11"), tank(graph, "crude_pc11"), 1e-12 * tank(built, "crude_pc11"), "the oil stays");
        }
    }

    /** The gas leaves with the water it holds as vapour, about 1 % of it at 10 bar; the liquid water stays, though it could move. */
    @Test
    void overWaterAndHeavyOilTheGasGoesAlone() {
        var built = vented(500, 10);
        var graph = minute(built);
        var end = graph.reservoirs().getFirst().state();
        double gas = tank(built, "Hydrogen") - tank(graph, "Hydrogen"), water = tank(built, "Water") - tank(graph, "Water");
        assertEquals(5e5, end.pressure(), 1e3, "vented to the void");
        assertTrue(water > 0 && water < .03 * gas, water + " mol of water with " + gas + " mol of gas");
        assertEquals(tank(built, "crude_pc11"), tank(graph, "crude_pc11"), 1e-12 * tank(built, "crude_pc11"), "the oil stays");
        assertTrue(FluidThermodynamics.holdsPhase(end, FluidThermodynamics.OIL) && FluidThermodynamics.holdsPhase(end, FluidThermodynamics.AQUEOUS), "both liquids are there");
    }
}
