package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A fired heater's burners (batch 2026-11-09-furnace-fuel-power, FURNACE_FUEL_POWER_PLAN.md W2-W4): its radiant coil heats
 * water in one island and its fuel valve feeds methane into the firebox in another. Unpowered, the burners stand: no fuel,
 * no heat, NO POWER. Powered, the valve asks the fuel the coil's demand needs, and the coil fires what the fuel gives: all of
 * it on a stiff supply, a reduced duty with LOW FUEL on a weak one, none with NO FUEL when no fuel line ever booked, and
 * nitrogen gives FUEL NOT COMBUSTIBLE.
 */
class FiredHeaterFuelTest {
    private final MaterialCatalog catalog = MaterialCatalog.bundled();
    private final FluidThermodynamics model = FluidTestSupport.networkModel();
    private static final PipeResistance.Geometry STUB = new PipeResistance.Geometry(1, .05, .000045, 0);
    private static final long RADIANT = 30, CONVECTION = 31, BURNERS = 40, FUEL = 5;

    private static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position("minecraft:overworld", x, y, z);
    }

    private static PhysicalFluidTopology.Device plain(long id, int x, int z, Kind kind) {
        return PhysicalFluidTopology.Device.builder(id, at(x, 0, z), kind, EAST, STUB, new FlowControl.Passive()).build();
    }

    private static PhysicalFluidTopology.Port port(PhysicalFluidTopology.Position cell, PhysicalFluidTopology.Direction face, PhysicalFluidTopology.ConnectionRole role) {
        return new PhysicalFluidTopology.Port(cell, face, PassiveNetwork.PhasePort.BULK, role);
    }

    private static HeatUnit coil(HeatSides.Side side, long partner) {
        return new HeatUnit(HeatSides.Unit.FIRED_HEATER, side, 100, partner).withControl(new HeatUnit.Control(HeatUnit.Mode.FIRING, 443.15, 0, 1));
    }

    private static PhysicalFluidTopology.Device side(long id, int z, HeatUnit heat) {
        var ports = List.of(port(at(2, 0, z), WEST, PhysicalFluidTopology.ConnectionRole.INLET), port(at(4, 0, z), EAST, PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id, at(2, 0, z), Kind.HEAT_SIDE, NORTH, HeatSides.heaterPassage(100, 3), new FlowControl.Passive()).ports(ports).heat(heat).build();
    }

    /** The burners at the firebox cell (3, 0, 20), fed from the west, as {@code FluidWorldAuthority.burnerRecord} places them. */
    private static PhysicalFluidTopology.Device burners() {
        return PhysicalFluidTopology.Device.builder(BURNERS, at(3, 0, 20), Kind.VOID, NORTH, STUB, FlowControl.ControlValve.burner())
                .ports(List.of(port(at(3, 0, 20), WEST, PhysicalFluidTopology.ConnectionRole.VESSEL))).heat(new HeatUnit(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.BURNER, 100, RADIANT)).build();
    }

    private List<PhysicalFluidTopology.Device> devices() {
        return List.of(plain(1, 0, 0, Kind.GENERATOR), plain(130, 1, 0, Kind.PIPE), side(RADIANT, 0, coil(HeatSides.Side.RADIANT, CONVECTION)), plain(230, 5, 0, Kind.PIPE), plain(2, 6, 0, Kind.VOID),
                plain(3, 0, 10, Kind.GENERATOR), plain(131, 1, 10, Kind.PIPE), side(CONVECTION, 10, coil(HeatSides.Side.CONVECTION, RADIANT)), plain(231, 5, 10, Kind.PIPE), plain(4, 6, 10, Kind.VOID),
                plain(FUEL, 0, 20, Kind.GENERATOR), plain(140, 1, 20, Kind.PIPE), plain(141, 2, 20, Kind.PIPE), burners());
    }

    private FluidThermodynamics.State pure(String component, double temperature, double pressure) {
        int c = model.components().indexOf(component);
        assertTrue(c >= 0, component);
        double[] n = new double[model.componentCount()];
        n[c] = 1;
        n[c] /= model.flashTP(temperature, pressure, n, () -> {
        }).volume();
        return model.flashTP(temperature, pressure, n, () -> {
        });
    }

    private PassiveNetwork.Reservoir reservoir(long id, FluidThermodynamics.State state, PassiveNetwork.NodeKind kind) {
        return new PassiveNetwork.Reservoir(id, 0, state, kind);
    }

    /** The heater's two islands with its fuel generator at {@code fuel}. */
    private record Islands(PassiveNetwork radiant, PassiveNetwork fuel) {
    }

    private Islands compile(FluidThermodynamics.State fuel) {
        return compile(fuel, 323.15, 900_000);
    }

    /** The heater's islands with the radiant coil's water at {@code water} K, drawn off to a void at {@code drain} Pa (1 MPa: still). */
    private Islands compile(FluidThermodynamics.State fuel, double water, double drain) {
        var compiled = PhysicalFluidTopology.compile(devices(), Map.of(1L, reservoir(1, pure("Water", water, 1_000_000), PassiveNetwork.NodeKind.GENERATOR),
                2L, reservoir(2, pure("Water", Math.min(water, 300), drain), PassiveNetwork.NodeKind.VOID), 3L, reservoir(3, pure("Water", 323.15, 1_000_000), PassiveNetwork.NodeKind.GENERATOR),
                4L, reservoir(4, pure("Water", 300, 900_000), PassiveNetwork.NodeKind.VOID), FUEL, reservoir(FUEL, fuel, PassiveNetwork.NodeKind.GENERATOR),
                BURNERS, reservoir(BURNERS, pure("Nitrogen", Burners.AIR, Burners.PRESSURE), PassiveNetwork.NodeKind.VOID)));
        PassiveNetwork radiant = null, burner = null;
        for (var island : compiled.islands())
            for (var pipe : island.graph().pipes()) {
                if (pipe.heat() instanceof FiredCoil) radiant = island.graph();
                if (pipe.control() instanceof FlowControl.ControlValve v && v.source() == FlowControl.ValveSource.BURNER) {
                    burner = island.graph();
                    assertEquals(BURNERS, island.graph().reservoirs().get(pipe.second()).id(), "the fuel valve is stated toward the firebox");
                }
            }
        assertNotNull(radiant, "the radiant coil's island");
        assertNotNull(burner, "the burners' island");
        assertNotSame(radiant, burner, "fuel and coil never share a fluid");
        return new Islands(radiant, burner);
    }

    /** The coordinator only takes the heaters' wakes here: no island is registered, nothing is dispatched. */
    private static IslandCoordinator coordinator(long[] epoch) {
        return new IslandCoordinator(new IslandCoordinator.Dispatcher() {
            public int availableWorkers() {
                return 1;
            }

            public long nextRequestId() {
                return 1;
            }

            public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) {
                throw new AssertionError("nothing is dispatched");
            }

            public void cancel(long request) {
                throw new AssertionError("no deadlines here");
            }
        }, changed -> {
        }, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()), () -> epoch[0]);
    }

    /** The heater's runtime: its ledger (the coils and burners), electric stores and burners, and the islands' last graphs. */
    private final class Rig {
        final long[] epoch = {0};
        final IslandCoordinator coordinator = coordinator(epoch);
        final WorldTopologyLedger ledger;
        final ElectricStores stores;
        final FiredHeaters heaters;
        PassiveNetwork radiant, fuel;
        PassiveIntervalSolver.Result radiantResult, fuelResult;
        /** One solver per island, as the engine keeps: a step plans the coil from the flows the last one carried. */
        final PassiveIntervalSolver radiantSolver = new PassiveIntervalSolver(model), fuelSolver = new PassiveIntervalSolver(model);
        /** A fresh solver for every slice: each slice's first step starts with no flows known. */
        boolean fresh;

        Rig(Islands islands) {
            var n2 = FluidDeviceSpec.nitrogen(catalog).composition();
            var active = new TreeMap<Long, WorldTopologyLedger.Registration>();
            for (var d : devices())
                if (d.id() == RADIANT || d.id() == CONVECTION || d.id() == BURNERS)
                    active.put(d.id(), new WorldTopologyLedger.Registration(d, new FluidDeviceSpec(1, 300, 101325, n2), 0));
            var empty = WorldTopologyLedger.Snapshot.empty(catalog);
            ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            stores = new ElectricStores(ledger, device -> null, coordinator, () -> ElectricStores.Settings.DEFAULT);
            heaters = new FiredHeaters(ledger, coordinator, stores, FluidWorldAuthority.heatingValues(catalog, model), model.molecularWeights(), FluidWorldAuthority.formulas(catalog, model));
            radiant = islands.radiant();
            fuel = islands.fuel();
        }

        /** Fills the burners' store and lets the cadence restart them. */
        void power() {
            for (int i = 0; i < 400 && !stores.powered(BURNERS); i++) {
                epoch[0]++;
                stores.receive(BURNERS, Integer.MAX_VALUE, false);
                if (epoch[0] % ElectricStores.CADENCE == 0) stores.cadence();
            }
            assertTrue(stores.powered(BURNERS), "a filled store restarts the burners");
        }

        /** Both islands dispatched from the same state, as the engine dispatches them: both slices planned and solved before either books. */
        boolean together;

        private PassiveIntervalSolver.Result solve(PassiveIntervalSolver solver, PassiveNetwork graph) {
            var plans = new HashMap<Long, ShaftPlan>();
            heaters.plans(graph, plans);
            return (fresh ? new PassiveIntervalSolver(model) : solver).solve(ShaftPlan.apply(graph, plans), 20, PassiveIntervalSolver.Settings.defaults(), () -> {
            });
        }

        private PassiveIntervalSolver.Result slice(PassiveIntervalSolver solver, PassiveNetwork graph, long island, long start) {
            var result = solve(solver, graph);
            heaters.booked(island, start, start + 400, result);
            return result;
        }

        /** {@code rounds} 20 s slices of the radiant island, each followed by one of the fuel island unless {@code withFuel} is false. */
        void run(int rounds, boolean withFuel) {
            for (int i = 0; i < rounds; i++) {
                long start = epoch[0];
                if (together && withFuel) {
                    radiantResult = solve(radiantSolver, radiant);
                    fuelResult = solve(fuelSolver, fuel);
                    heaters.booked(1, start, start + 400, radiantResult);
                    heaters.booked(2, start, start + 400, fuelResult);
                    radiant = radiantResult.graph();
                    fuel = fuelResult.graph();
                } else {
                    radiantResult = slice(radiantSolver, radiant, 1, start);
                    radiant = radiantResult.graph();
                    if (withFuel) {
                        fuelResult = slice(fuelSolver, fuel, 2, start);
                        fuel = fuelResult.graph();
                    }
                }
                epoch[0] += 400;
            }
        }

        /** The radiant coil's heat over the last slice, W. */
        double heat() {
            double joule = 0;
            for (var b : radiantResult.boundaries())
                if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.HEAT && b.nodeId() == PhysicalFluidTopology.sideIdentity(RADIANT)) joule += b.totalEnergyJoule();
            return joule / radiantResult.advancedSeconds();
        }
    }

    /** The radiant coil as its last slice solved it. */
    private static FiredCoil solvedCoil(Rig rig) {
        for (var pipe : rig.radiantResult.graph().pipes()) if (pipe.heat() instanceof FiredCoil coil) return coil;
        throw new AssertionError("the radiant coil");
    }

    /** The radiant coil's mass flow over the last slice, kg/s. */
    private static double coilFlow(Rig rig) {
        var pipes = rig.radiantResult.graph().pipes();
        for (int e = 0; e < pipes.size(); e++) if (pipes.get(e).heat() instanceof FiredCoil) return Math.abs(rig.radiantResult.averageMassFlows()[e]);
        throw new AssertionError("the radiant coil");
    }

    /**
     * The fuel follows the firing (batch 2026-11-23-drum-island-hold, P1; owner: the furnace holds its set point whenever it
     * has the design duty). Burners that delivered their last fuel fire the coil's whole duty, so a stream that rises takes
     * its full heat in the first slice after the rise, not one slice later. The receiver lends that slice's fuel; the debt
     * (the fuel of the heat the coil took less what burnt) is paid back over the receiver's minute, so over the slices
     * after the step the fuel burnt equals the fuel of the heat taken.
     */
    @Test
    void aRisingStreamIsFiredAtOnceAndItsFuelFollows() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000), 323.15, 999_000));
        rig.together = true;
        rig.power();
        var alarms = new ArrayList<List<EquipmentAlarm>>();
        for (int i = 0; i < 12; i++) {
            rig.run(1, true);
            alarms.add(rig.heaters.alarms(BURNERS));
        }
        double small = rig.heat(), smallFlow = coilFlow(rig), duty = solvedCoil(rig).duty();
        // The drain falls from 999 to 995 kPa: the water's flow about doubles, inside the coil's duty.
        var reservoirs = new ArrayList<>(rig.radiant.reservoirs());
        int drain = -1;
        for (int n = 0; n < reservoirs.size(); n++) if (reservoirs.get(n).id() == 2) drain = n;
        assertTrue(drain >= 0, "the drain void");
        reservoirs.set(drain, reservoir(2, pure("Water", 300, 995_000), PassiveNetwork.NodeKind.VOID));
        rig.radiant = new PassiveNetwork(reservoirs, rig.radiant.pipes(), rig.radiant.scheduledTransfers());
        double[] heat = new double[13], fired = new double[13], firing = new double[13], limit = new double[13], flow = new double[13];
        for (int i = 0; i < 13; i++) {
            rig.run(1, true);
            alarms.add(rig.heaters.alarms(BURNERS));
            var coil = solvedCoil(rig);
            heat[i] = rig.heat();
            fired[i] = rig.heaters.view(BURNERS).fired();
            firing[i] = coil.firing();
            limit[i] = coil.limit();
            flow[i] = coilFlow(rig);
            System.out.printf(Locale.ROOT, "rising stream %2d: flow %.4f kg/s, coil %.1f kW, firing %.4f, limit %.4f, fired %.1f kW, fuel of the heat %.1f kW%n",
                    i, flow[i], heat[i] / 1e3, firing[i], limit[i], fired[i] / 1e3, Burners.fired(heat[i]) / 1e3);
        }
        double steady = heat[12], burnt = 0, needed = 0;
        for (int i = 0; i < 13; i++) {
            burnt += fired[i] * 20;
            needed += Burners.fired(heat[i]) * 20;
        }
        System.out.printf(Locale.ROOT, "rising stream: duty %.0f kW, before %.1f kW at %.4f kg/s, after %.1f kW; fuel burnt %.3f MJ, needed %.3f MJ, one slice %.3f MJ%n",
                duty / 1e3, small / 1e3, smallFlow, steady / 1e3, burnt / 1e6, needed / 1e6, Burners.fired(steady) * 20 / 1e6);
        assertTrue(steady > 1.5 * small && steady < duty, "the stream rises within the duty: " + small + " to " + steady + " of " + duty);
        assertEquals(1, firing[0], 0, "the first slice after the rise fires its whole need");
        assertEquals(1, limit[0], 0, "burners that deliver give the coil its duty");
        assertEquals(steady, heat[0], .02 * steady, "the first slice takes the heat of the new flow");
        assertTrue(fired[0] < .5 * Burners.fired(heat[0]), "that slice burnt the fuel asked before the rise: the receiver lent the rest: " + fired[0]);
        for (var a : alarms) assertFalse(a.contains(EquipmentAlarm.LOW_FUEL), "a stiff supply is never short: " + alarms);
        assertEquals(needed, burnt, .02 * Burners.fired(steady) * 20, "the fuel follows the firing: the debt is paid back");
    }

    @Test
    void unpoweredBurnersTakeNoFuelAndFireNothing() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000)));
        assertFalse(rig.stores.powered(BURNERS), "a new heater waits for power");
        rig.run(3, true);
        assertEquals(List.of(EquipmentAlarm.NO_POWER), rig.heaters.alarms(BURNERS));
        assertEquals(0, rig.heat(), 1, "no fans, no flame: the coil takes no heat");
        assertEquals(0, rig.heaters.view(BURNERS).fuelFlow(), 1e-9, "the fuel valve stays shut");
        assertEquals(Map.of(BURNERS, List.of(EquipmentAlarm.NO_POWER)), rig.heaters.alarms());
    }

    @Test
    void poweredBurnersFireTheCoilsDemandOnAStiffSupply() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000)));
        rig.power();
        rig.run(12, true);
        var view = rig.heaters.view(BURNERS);
        System.out.printf(Locale.ROOT, "stiff supply: demand %.0f kW, asked %.0f kW, fired %.0f kW, fuel %.4f kg/s at %.2f MJ/kg, fans %.1f kW, coil %.0f kW%n",
                view.demand() / 1e3, view.asked() / 1e3, view.fired() / 1e3, view.fuelFlow(), view.heatingValue() / 1e6, view.fanDraw() / 1e3, rig.heat() / 1e3);
        assertEquals(List.of(), view.alarms(), "no alarm");
        assertEquals(5.0e7, view.heatingValue(), 2e5, "methane's lower heating value, from its material record");
        assertTrue(view.demand() > 0, "the cold water asks for heat");
        assertEquals(view.asked(), view.fired(), .02 * view.asked(), "the valve delivers what was asked");
        assertEquals(view.demand(), rig.heat(), .02 * view.demand() + 1e3, "the coil fires its demand");
        assertEquals(ElectricStores.burnerDraw(rig.ledger.active().get(BURNERS), view.fired()), view.fanDraw(), 1e-9);
        assertTrue(view.fanDraw() > 5e-4 * view.fired() && view.fanDraw() < 1.5e-3 * view.fired(), "about 1 kW electric per MW fired: " + view.fanDraw());
    }

    /**
     * W6 G5 (batch 2026-11-11-aqueous-solvents): ethanol vapour fires the coil on its own record, with no code of its own. The
     * burners take its lower heating value over its molar mass (1277.5 kJ/mol, 27.7 MJ/kg); what they fire is the fuel flow times
     * that, and the coil takes its radiant share of it (the heater's efficiency, {@link Burners#radiant}).
     */
    @Test
    void ethanolVapourFiresTheCoilAtItsHeatingValue() {
        var rig = new Rig(compile(pure("Ethanol", 450, 500_000)));
        rig.power();
        rig.run(12, true);
        var view = rig.heaters.view(BURNERS);
        int e = model.components().indexOf("Ethanol");
        double perKilogram = FluidWorldAuthority.heatingValues(catalog, model)[e] / model.molecularWeights()[e];
        System.out.printf(Locale.ROOT, "ethanol: fired %.0f kW, fuel %.5f kg/s at %.3f MJ/kg, coil %.0f kW%n", view.fired() / 1e3, view.fuelFlow(), view.heatingValue() / 1e6, rig.heat() / 1e3);
        assertEquals(List.of(), view.alarms(), "no alarm");
        assertEquals(1_277_500 / .046069, perKilogram, .005 * perKilogram, "ethanol's lower heating value per kilogram");
        assertEquals(perKilogram, view.heatingValue(), 1e-9 * perKilogram, "the burners read ethanol's record");
        assertEquals(view.fuelFlow() * view.heatingValue(), view.fired(), 1e-9 * view.fired(), "fired = fuel flow times the heating value");
        assertEquals(view.demand(), rig.heat(), .02 * view.demand() + 1e3, "the coil fires its demand");
        assertEquals(Burners.radiant(view.fired()), rig.heat(), .05 * rig.heat() + 1e3, "the coil takes the radiant share of what was fired");
    }

    /** The flue for the stack's plume (batch 2026-11-10-custom-shader-system, W5): methane gas, its water, its fuel and air. */
    @Test
    void theFlueCarriesTheFuelsWaterAndItsCombustionAir() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000)));
        var before = rig.heaters.flue(BURNERS);
        assertEquals(Burners.Fuel.GAS, before.fuel(), "before any fuel: gas");
        assertEquals(Burners.METHANE_WATER, before.waterShare(), "before any fuel: methane's water");
        assertEquals(0, before.flueFlow(), 1e-12, "unfired: no flue gas");
        rig.power();
        rig.run(12, true);
        var flue = rig.heaters.flue(BURNERS);
        var view = rig.heaters.view(BURNERS);
        assertEquals(Burners.Fuel.GAS, flue.fuel());
        assertEquals(.122, flue.waterShare(), .002, "methane's flue: 12 % water on the dry gas");
        assertEquals(view.fired(), flue.fired(), 1e-9);
        assertEquals(view.fuelFlow() + Burners.AIR_PER_FIRED * view.fired(), flue.flueFlow(), 1e-12, "the fuel and its air");
        assertTrue(flue.flueFlow() > 20 * flue.fuelFlow(), "about 20 kg of flue gas per kg of methane: " + flue.flueFlow() / flue.fuelFlow());
        assertNull(rig.heaters.flue(RADIANT), "the flue is the burners'");
    }

    /**
     * After a load a heater knows no fuel island, and a fuel island saved at rest books nothing until it is woken (the
     * owner's test world, 2026-11-18: NO FUEL for five minutes after a reload). The radiant coil's first demand wakes every
     * island that holds the burners; once the fuel island has booked, that island is the one woken. The coil's water flows
     * (WP4: a still coil asks for nothing, so the demand that wakes is a stream's).
     */
    @Test
    void aHeaterThatKnowsNoFuelIslandWakesTheIslandsHoldingItsBurners() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000)));
        rig.power();
        var asked = new ArrayList<Long>();
        rig.heaters.islands(id -> {
            asked.add(id);
            return List.of(7L);
        });
        rig.run(1, false);
        assertTrue(rig.heaters.view(BURNERS).demand() > 0, "the cold stream asks for its duty");
        assertEquals(List.of(BURNERS), asked, "its burners' islands are looked up: no fuel booking named one");
        assertEquals(0, rig.heaters.view(BURNERS).fired(), 0, "nothing fired yet");
        asked.clear();
        rig.run(2, true);
        assertTrue(rig.heaters.view(BURNERS).fired() > 0, "the woken fuel island fires");
        assertEquals(List.of(), asked, "a heater whose fuel island booked wakes that one, with no lookup");
    }

    /** The radiant coil's set point, K ({@link #coil}). */
    private static final double SET = 443.15;
    /** Rounds from a coil's first flowing slice to the first whose outlet stands within 0.5 K of its set point (measured once),
     * with the fuel island dispatched after the radiant island's booking; one more where both are dispatched together. */
    private static final int LAG = 1;

    /** The radiant island's drain void at {@code pressure} Pa: 1 MPa, the generator's, stands the water still. */
    private void drain(Rig rig, double pressure) {
        var reservoirs = new ArrayList<>(rig.radiant.reservoirs());
        int drain = -1;
        for (int n = 0; n < reservoirs.size(); n++) if (reservoirs.get(n).id() == 2) drain = n;
        assertTrue(drain >= 0, "the drain void");
        reservoirs.set(drain, reservoir(2, pure("Water", 300, pressure), PassiveNetwork.NodeKind.VOID));
        rig.radiant = new PassiveNetwork(reservoirs, rig.radiant.pipes(), rig.radiant.scheduledTransfers());
    }

    /** The radiant coil's outlet node as the last slice left it: the end its stream leaves by. */
    private static PassiveNetwork.Reservoir outlet(Rig rig) {
        var graph = rig.radiantResult.graph();
        var pipes = graph.pipes();
        for (int e = 0; e < pipes.size(); e++)
            if (pipes.get(e).heat() instanceof FiredCoil)
                return graph.reservoirs().get(rig.radiantResult.averageMassFlows()[e] >= 0 ? pipes.get(e).second() : pipes.get(e).first());
        throw new AssertionError("the radiant coil");
    }

    /** A node's buffer, kg: its inventory's mass, not its state's. */
    private double buffer(PassiveNetwork.Reservoir node) {
        double mass = 0;
        var moles = node.inventory().moles();
        for (int c = 0; c < moles.length; c++) mass += moles[c] * model.molecularWeight(c);
        return mass + node.inventory().solids().massKg();
    }

    /**
     * The drain opened to {@code drain} Pa onto a coil whose burners are out, {@code rounds} rounds: the first flowing slice
     * takes no heat (limit 0) and its booking asks the duty's fuel, which the round's fuel slice delivers; with both islands
     * dispatched together that fuel slice was planned before the booking, so the fuel comes one round later and the coil
     * stands unfired for two slices. No slice takes more than the duty (slice averages, printed with their accepted steps).
     * Returns the rounds to the set point (0.5 K), or -1 for none.
     */
    private int relit(Rig rig, double drain, String name, int rounds) {
        drain(rig, drain);
        int lag = -1, unfired = rig.together ? 2 : 1;
        for (int i = 0; i < rounds; i++) {
            rig.run(1, true);
            var coil = solvedCoil(rig);
            var view = rig.heaters.view(BURNERS);
            var out = outlet(rig);
            double flow = coilFlow(rig), heat = rig.heat(), mass = buffer(out);
            System.out.printf(Locale.ROOT, "%s %2d: %d steps, flow %.4f kg/s, limit %.4f, firing %.4f, coil %.1f kW of %.1f kW, asked %.1f kW, fired %.1f kW, outlet %.3f K, buffer %.4f kg, tau %.4f s, tau ln 2 %.4f s%n",
                    name, i, rig.radiantResult.acceptedSubsteps(), flow, coil.limit(), coil.firing(), heat / 1e3, coil.duty() / 1e3, view.asked() / 1e3, view.fired() / 1e3, out.state().temperature(), mass, mass / flow, Math.log(2) * mass / flow);
            assertTrue(flow > 1e-3, name + ": the stream flows in slice " + i);
            // The fuel first asked is on its way until the fuel slice that asks for it is booked: no fuel alarm on a relight.
            assertFalse(view.alarms().contains(EquipmentAlarm.NO_FUEL), name + ": slice " + i + " raises no NO FUEL: " + view.alarms());
            assertTrue(heat <= coil.duty() * (1 + 1e-3), name + ": slice " + i + " takes at most the duty: " + heat + " of " + coil.duty());
            if (i < unfired) {
                assertEquals(0, coil.limit(), 0, name + ": flowing slice " + i + " finds the burners out");
                assertEquals(0, heat, 1, name + ": and takes no heat");
                assertTrue(view.asked() > 0, name + ": its booking asks for fuel");
            }
            if (i == unfired - 1) assertTrue(view.fired() > 0, name + ": the fuel slice planned after that booking delivers");
            if (lag < 0 && Math.abs(out.state().temperature() - SET) <= .5) lag = i;
        }
        return lag;
    }

    /**
     * Fire follows flow (owner's decisions O6 and P5, batch 2026-11-27-port-lines-and-desalter-unit, WP4): a lit coil whose
     * water stands still below its 443 K set point asks no fuel and burns none: the burners are out on no flow. The first
     * stream finds them out, so its first slice takes no heat; the fuel it asks is delivered in the same round, and from the
     * next slice the coil fires its stream's rise. The outlet then stands on its set point {@link #LAG} rounds after the first
     * flow. The lag after relighting is the outlet node's mixing (a stream inside the duty: the drain at 999 kPa,
     * 2.01 kg/s): its buffer over the stream, τ (9.70 kg, 4.8 s), printed with τ ln 2 (3.3 s, the time
     * that halves the outlet's offset when the coil drives at twice the stream's rise); here both are a small part of a 20 s
     * slice, so the set point comes in the first fired slice. The duty bound is read on slice averages: the rig reads no step.
     */
    @Test
    void aStillCoilBurnsNoFuelAndItsFirstStreamRelightsTheBurners() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000), 323.15, 1_000_000));
        rig.power();
        for (int i = 0; i < 6; i++) {
            rig.run(1, true);
            var view = rig.heaters.view(BURNERS);
            assertEquals(0, view.demand(), 0, "still water asks for nothing: slice " + i);
            assertEquals(0, view.fuelFlow(), 1e-12, "no fuel flows: slice " + i);
            assertEquals(0, view.fired(), 0, "none burns: slice " + i);
            assertEquals(0, rig.heat(), 1, "nothing flows: the coil takes no heat");
            assertEquals(List.of(), view.alarms(), "burners out on no flow raise no alarm");
        }
        assertEquals(LAG, relit(rig, 999_000, "first stream", 8), "rounds from the first flow to the set point");
    }

    /** The first stream with both islands dispatched together, as the engine may: two unfired slices, one round more. */
    @Test
    void aFirstStreamDispatchedBesideItsFuelIslandRelightsOneRoundLater() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000), 323.15, 1_000_000));
        rig.together = true;
        rig.power();
        rig.run(4, true);
        assertEquals(0, rig.heaters.view(BURNERS).fuelFlow(), 1e-12, "still: no fuel");
        assertEquals(LAG + 1, relit(rig, 999_000, "together", 8), "rounds from the first flow to the set point");
    }

    /**
     * A heater that has fired: its stream stops (the drain at the generator's pressure), the burners go out and ask no fuel,
     * not even for the debt it carries into the stop (one rise fired while its fuel slice burnt the fuel planned before it:
     * both islands dispatched together); it starts again and relights as a first stream does, limit 0 in its first slice and
     * the same lag back to the set point, and the debt is repaid after it. The first still round can still carry the
     * stopping stream, so the still asserts start at the second.
     */
    @Test
    void aStreamThatStopsAndStartsAgainRelightsWithTheSameLag() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000), 323.15, 1_000_000));
        rig.power();
        rig.run(2, true);
        assertEquals(LAG, relit(rig, 999_000, "fired", 12), "the first stream's lag");
        rig.together = true;
        drain(rig, 995_000);
        rig.run(1, true);
        rig.together = false;
        System.out.printf(Locale.ROOT, "rise before the stop: coil %.1f kW, fired %.1f kW, debt %.1f kJ%n", rig.heat() / 1e3, rig.heaters.view(BURNERS).fired() / 1e3, rig.heaters.debt(BURNERS) / 1e3);
        assertTrue(rig.heaters.debt(BURNERS) > 0, "the rise leaves a debt");
        drain(rig, 1_000_000);
        for (int i = 0; i < 6; i++) {
            rig.run(1, true);
            var view = rig.heaters.view(BURNERS);
            System.out.printf(Locale.ROOT, "stopped %d: flow %.3g kg/s, demand %.1f kW, fuel %.3g kg/s, fired %.1f kW, coil %.1f kW, debt %.1f kJ%n",
                    i, coilFlow(rig), view.demand() / 1e3, view.fuelFlow(), view.fired() / 1e3, rig.heat() / 1e3, rig.heaters.debt(BURNERS) / 1e3);
            if (i == 0) continue;
            assertTrue(rig.heaters.debt(BURNERS) > 0, "the debt stands while the stream does: round " + i);
            assertEquals(0, view.demand(), 0, "a stopped stream asks for nothing: round " + i);
            assertEquals(0, view.fuelFlow(), 1e-12, "no fuel flows while it stands: round " + i);
            assertEquals(0, view.fired(), 0, "none burns: round " + i);
            assertEquals(0, rig.heat(), 1, "the coil takes no heat: round " + i);
        }
        assertEquals(LAG, relit(rig, 999_000, "restarted", 8), "the restart's lag equals the first stream's");
        assertEquals(0, rig.heaters.debt(BURNERS), 1, "and the debt is repaid after it");
    }

    /**
     * The stop and the restart with both islands dispatched together: the fuel slice beside the first still slice was planned
     * while the stream flowed and delivers, which must not relight burners that are out on no flow; the restart stands
     * unfired for two slices and takes the together lag.
     */
    @Test
    void aStopBesideADeliveringFuelSliceLeavesTheBurnersOut() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000), 323.15, 1_000_000));
        rig.together = true;
        rig.power();
        rig.run(2, true);
        assertEquals(LAG + 1, relit(rig, 999_000, "together fired", 12), "the first stream's lag");
        drain(rig, 1_000_000);
        for (int i = 0; i < 6; i++) {
            rig.run(1, true);
            var view = rig.heaters.view(BURNERS);
            System.out.printf(Locale.ROOT, "together stopped %d: flow %.3g kg/s, demand %.1f kW, fuel %.3g kg/s, fired %.1f kW, coil %.1f kW%n",
                    i, coilFlow(rig), view.demand() / 1e3, view.fuelFlow(), view.fired() / 1e3, rig.heat() / 1e3);
            if (i < 2) continue;
            assertEquals(0, view.fuelFlow(), 1e-12, "no fuel flows while it stands: round " + i);
            assertEquals(0, rig.heat(), 1, "the coil takes no heat: round " + i);
        }
        assertEquals(LAG + 1, relit(rig, 999_000, "together restarted", 8), "the restart's lag equals the first stream's");
    }

    @Test
    void aWeakFuelSupplyReducesTheDutyAndRaisesLowFuel() {
        var stiff = new Rig(compile(pure("Methane", 300, 500_000)));
        stiff.power();
        stiff.run(12, true);
        double full = stiff.heat();
        // 2.016 bar against the burner tips' 2.013 bar: a trickle.
        var rig = new Rig(compile(pure("Methane", 300, 201_600)));
        rig.power();
        rig.run(12, true);
        var view = rig.heaters.view(BURNERS);
        System.out.printf(Locale.ROOT, "weak supply: asked %.0f kW, fired %.0f kW, coil %.0f kW (stiff %.0f kW)%n", view.asked() / 1e3, view.fired() / 1e3, rig.heat() / 1e3, full / 1e3);
        assertTrue(view.fired() > 0 && view.fired() < Burners.SHORT * view.asked(), "short of what was asked");
        assertEquals(List.of(EquipmentAlarm.LOW_FUEL), view.alarms());
        assertTrue(rig.heat() < .9 * full, "the coil works at a reduced duty: " + rig.heat());
        assertEquals(Burners.radiant(view.fired()), rig.heat(), .05 * rig.heat() + 1e3, "the radiant share of what was fired");
    }

    /**
     * The world reads alarms at any tick, between the two islands' commits: after the still rounds, the first stream's
     * radiant slice booked alone (its fuel island not yet booked) asks for fuel that is on its way, and raises no alarm; the
     * fuel slice that asks for it then delivers.
     */
    @Test
    void aFirstStreamsRadiantSliceBookedBeforeItsFuelRaisesNoFuelAlarm() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000), 323.15, 1_000_000));
        rig.power();
        rig.run(4, true);
        drain(rig, 999_000);
        rig.run(1, false);
        var view = rig.heaters.view(BURNERS);
        assertTrue(view.demand() > 0 && view.fired() == 0, "the stream asks and nothing has burnt yet: " + view);
        assertEquals(List.of(), view.alarms(), "the fuel is on its way");
        rig.run(1, true);
        assertTrue(rig.heaters.view(BURNERS).fired() > 0, "the fuel slice that asked delivers");
        assertEquals(List.of(), rig.heaters.alarms(BURNERS));
    }

    /**
     * A fuel line that gives nothing (its supply under the burner tips' back pressure) still raises NO FUEL: on the fuel slice
     * that asked and got nothing, the first round when that slice is planned after the demand, one round later when both
     * islands are dispatched together (its first fuel slice was planned before the demand and asked nothing).
     */
    @Test
    void aFuelLineThatGivesNothingRaisesNoFuelOnTheSliceThatAskedForIt() {
        for (boolean together : new boolean[]{false, true}) {
            var rig = new Rig(compile(pure("Methane", 300, 150_000)));
            rig.together = together;
            rig.power();
            rig.run(1, true);
            var first = rig.heaters.view(BURNERS);
            rig.run(1, true);
            var second = rig.heaters.view(BURNERS);
            System.out.printf(Locale.ROOT, "dead fuel line together=%s: first asked %.0f kW fired %.0f kW %s, second asked %.0f kW fired %.0f kW %s%n", together,
                    first.asked() / 1e3, first.fired() / 1e3, first.alarms(), second.asked() / 1e3, second.fired() / 1e3, second.alarms());
            assertEquals(together ? List.of() : List.of(EquipmentAlarm.NO_FUEL), first.alarms(), "together=" + together + ": the first round");
            assertEquals(List.of(EquipmentAlarm.NO_FUEL), second.alarms(), "together=" + together + ": by the second round");
            assertEquals(0, rig.heat(), 1, "nothing burns");
        }
    }

    @Test
    void noFuelLineRaisesNoFuelAndNitrogenIsNotCombustible() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000)));
        rig.power();
        rig.run(3, false);
        assertEquals(List.of(EquipmentAlarm.NO_FUEL), rig.heaters.alarms(BURNERS));
        assertEquals(0, rig.heat(), 1, "nothing burns");
        var inert = new Rig(compile(pure("Nitrogen", 300, 500_000)));
        inert.power();
        inert.run(4, true);
        assertTrue(inert.heaters.view(BURNERS).fuelFlow() > 0, "nitrogen flows in");
        assertEquals(List.of(EquipmentAlarm.NOT_COMBUSTIBLE), inert.heaters.alarms(BURNERS));
        assertEquals(0, inert.heat(), 1, "and does not burn");
    }

    @Test
    void theIsolatedReceiverDeliversOneRatedMinuteFromItsMethaneCharge() {
        var burner = burners();
        var receiver = FluidWorldAuthority.bufferedBurner(BURNERS, burner.position(), burner.ports(), burner.heat(),
                FluidDeviceSpec.nitrogen(catalog).composition(), com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, 0);
        var empty = receiver.spec().initialize(receiver.device(), model, () -> {});
        assertTrue(empty.empty(), "construction adds an empty receiver");
        double volume = empty.inventory().volume();
        double[] charge = pure("Methane", Burners.RESERVE_FILL_TEMPERATURE, Burners.RESERVE_FILL_PRESSURE).totals();
        for (int i = 0; i < charge.length; i++) charge[i] *= volume;
        var fill = model.flashTP(Burners.RESERVE_FILL_TEMPERATURE, Burners.RESERVE_FILL_PRESSURE, charge, () -> {});
        var inventory = new PassiveNetwork.Inventory(volume, charge, fill.internalEnergy(), fill.solids(), 1, false).withRigid(true);
        var stock = new HashMap<Long, PassiveNetwork.Reservoir>();
        stock.put(BURNERS, new PassiveNetwork.Reservoir(BURNERS, 0, fill, PassiveNetwork.NodeKind.RESERVOIR, inventory));
        PhysicalRegistry.addBurnerSinks(List.of(receiver), stock, model);
        var compiled = PhysicalFluidTopology.compile(List.of(receiver.device()), stock);
        var graph = compiled.islands().getFirst().graph();
        long sink = PhysicalFluidTopology.burnerSinkIdentity(BURNERS);
        assertEquals(1, graph.pipes().size(), "the internal valve survives the fuel line's removal");
        var rig = new Rig(new Islands(compile(fill).radiant(), graph));
        rig.power();
        var solver = new PassiveIntervalSolver(model);
        var closed = solver.solve(graph, 20, PassiveIntervalSolver.Settings.defaults(), () -> {});
        assertEquals(stock.get(BURNERS).inventory(), buffer(closed.graph()).inventory(), "Off holds the charge");
        double rated = FiredHeaters.designFired(receiver);
        int methane = model.components().indexOf("Methane");
        double[] heating = FluidWorldAuthority.heatingValues(catalog, model);
        double target = rated / (heating[methane] / model.molecularWeights()[methane]);
        var plans = Map.of(BURNERS, new ShaftPlan(ShaftPlan.Kind.FUEL, target * Burners.MARGIN));
        double consumed = 0, exported = 0, leastFired = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 3; i++) {
            var result = solver.solve(ShaftPlan.apply(graph, plans), 20, PassiveIntervalSolver.Settings.defaults(), () -> {});
            assertEquals(20, result.advancedSeconds(), 1e-7, "the receiver advances to the scheduled horizon");
            double burnt = result.boundaries().stream()
                    .filter(b -> b.nodeId() == sink && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE)
                    .mapToDouble(b -> -b.moles()[methane]).sum();
            assertTrue(burnt * heating[methane] / 20 >= rated * .995, "the receiver sustains rated heat each slice");
            rig.heaters.booked(2, i * 400L, (i + 1) * 400L, result);
            double fired = rig.heaters.view(BURNERS).fired();
            assertEquals(burnt * heating[methane] / 20, fired, 1e-6, "burner heat comes from accepted fuel transfer");
            leastFired = Math.min(leastFired, fired);
            consumed += burnt;
            exported -= result.boundaries().stream().filter(b -> b.nodeId() == sink).mapToDouble(ConservativeTransport.BoundaryTransfer::totalEnergyJoule).sum();
            graph = result.graph();
        }
        var left = buffer(graph);
        assertEquals(charge[methane], left.inventory().moles()[methane] + consumed, 1e-6, "methane delivered equals inventory loss");
        assertEquals(fill.internalEnergy(), left.inventory().internalEnergy() + exported,
                1e-6 * Math.max(1, Math.abs(fill.internalEnergy())), "sensible energy is conserved across the fuel boundary");
        assertTrue(left.state().pressure() > Burners.PRESSURE, "the valve still has head after a rated minute");
        System.out.printf(Locale.ROOT, "fuel reserve: %.3f m³, %.3f kg methane used, rated %.3f MW, delivered at least %.3f MW, final %.2f kPa%n",
                volume, consumed * model.molecularWeights()[methane], rated / 1e6, leastFired / 1e6, left.state().pressure() / 1000);
    }

    /**
     * A fuel line removed under firing (batch 2026-11-27-port-lines-and-desalter-unit, WP6 D). The world's burners are a
     * buffered receiver ({@link FluidWorldAuthority#bufferedBurner}) whose internal valve the compile keeps with no line: the
     * topology change leaves the receiver an island of its own, and that island's slices are the burners' evidence. The
     * receiver fires what its buffer holds, each slice booked from the fuel that crossed its valve; once the buffer is spent,
     * NO_FUEL, and from then on the coil takes no heat. Over the rounds after the cut the coil takes no more than the radiant
     * share of the fuel burnt, plus the one slice the receiver lends.
     */
    @Test
    void aFuelLineRemovedUnderFiringRaisesNoFuelAndTheCoilTakesNoHeat() {
        var burner = burners();
        var receiver = FluidWorldAuthority.bufferedBurner(BURNERS, burner.position(), burner.ports(), burner.heat(),
                FluidDeviceSpec.nitrogen(catalog).composition(), com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, 0);
        var stock = new HashMap<Long, PassiveNetwork.Reservoir>();
        stock.put(FUEL, reservoir(FUEL, pure("Methane", 300, 500_000), PassiveNetwork.NodeKind.GENERATOR));
        stock.put(BURNERS, receiver.spec().initialize(receiver.device(), model, () -> {}));
        PhysicalRegistry.addBurnerSinks(List.of(receiver), stock, model);
        var lined = PhysicalFluidTopology.compile(List.of(plain(FUEL, 0, 20, Kind.GENERATOR), plain(140, 1, 20, Kind.PIPE), plain(141, 2, 20, Kind.PIPE), receiver.device()), stock);
        assertEquals(1, lined.islands().size(), "the line and the receiver are one island");
        var rig = new Rig(new Islands(compile(pure("Methane", 300, 500_000)).radiant(), lined.islands().getFirst().graph()));
        rig.power();
        rig.run(12, true);
        var firing = rig.heaters.view(BURNERS);
        assertTrue(firing.fired() > 0 && rig.heat() > 0, "the heater fires on its line");
        assertEquals(List.of(), rig.heaters.alarms(BURNERS), "no alarm while it fires");
        // The cut: the receiver alone, its buffer as the line left it.
        var cutStock = new HashMap<Long, PassiveNetwork.Reservoir>();
        cutStock.put(BURNERS, buffer(rig.fuel));
        PhysicalRegistry.addBurnerSinks(List.of(receiver), cutStock, model);
        var cut = PhysicalFluidTopology.compile(List.of(receiver.device()), cutStock);
        assertEquals(1, cut.islands().getFirst().graph().pipes().size(), "the internal valve survives the fuel line's removal");
        rig.fuel = cut.islands().getFirst().graph();
        int firstNoFuel = -1;
        double heat = 0, fuelHeat = 0, lend = Burners.radiant(firing.fired()) * 20;
        for (int round = 1; round <= 40; round++) {
            rig.run(1, true);
            var view = rig.heaters.view(BURNERS);
            var alarms = rig.heaters.alarms(BURNERS);
            heat += rig.heat() * 20;
            fuelHeat += Burners.radiant(view.fired()) * 20;
            System.out.printf(Locale.ROOT, "cut %d: buffer %.1f kPa, fired %.1f kW, coil %.1f kW, alarms %s%n",
                    round, buffer(rig.fuel).state().pressure() / 1e3, view.fired() / 1e3, rig.heat() / 1e3, alarms);
            if (firstNoFuel < 0 && alarms.contains(EquipmentAlarm.NO_FUEL)) firstNoFuel = round;
            if (firstNoFuel > 0 && round > firstNoFuel) {
                assertEquals(List.of(EquipmentAlarm.NO_FUEL), alarms, "NO_FUEL stays: round " + round);
                assertEquals(0, view.fired(), 1e-9, "nothing fires: round " + round);
                assertEquals(0, rig.heat(), 1, "the coil takes no heat: round " + round);
            }
        }
        System.out.printf(Locale.ROOT, "cut: NO_FUEL from round %d; coil %.3f MJ against the buffer's radiant %.3f MJ and one lent slice %.3f MJ%n",
                firstNoFuel, heat / 1e6, fuelHeat / 1e6, lend / 1e6);
        assertTrue(firstNoFuel > 0, "NO_FUEL once the buffer is spent");
        assertTrue(heat <= fuelHeat + lend * 1.01 + 1e3, "no heat beyond the buffer's fuel and the one lent slice: " + heat + " J against " + (fuelHeat + lend));
    }

    private static PassiveNetwork.Reservoir buffer(PassiveNetwork graph) {
        return graph.reservoirs().stream().filter(node -> node.id() == BURNERS).findFirst().orElseThrow();
    }

    /**
     * A slice whose first step knows no flows (a fresh solver, a rebuilt island) plans the coil from one rate solve's flows
     * (open item O2): planned at no flow, the coil fired fully for that step and took about 10 % more than its duty and its fuel.
     */
    @Test
    void aFreshSolverDoesNotOverfireTheCoil() {
        var rig = new Rig(compile(pure("Methane", 300, 500_000)));
        rig.fresh = true;
        rig.power();
        rig.run(12, true);
        var view = rig.heaters.view(BURNERS);
        System.out.printf(Locale.ROOT, "fresh solvers: coil %.0f kW, fired %.0f kW%n", rig.heat() / 1e3, view.fired() / 1e3);
        assertEquals(view.demand(), rig.heat(), .02 * view.demand() + 1e3, "the coil fires its duty, not more");
        assertTrue(rig.heat() <= Burners.radiant(view.fired()) * 1.01, "nor more than its fuel gives");
    }
}
