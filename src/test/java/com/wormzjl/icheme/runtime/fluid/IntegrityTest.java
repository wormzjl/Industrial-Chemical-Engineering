package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.integrity.CorrosionLaw;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import com.wormzjl.icheme.science.integrity.Mechanism;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.machine.Wear;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The walls of constructed equipment (batch 2026-11-16-fouling-corrosion, WP2): rates booked over process time at the time
 * factor, the bound of {@link Integrity#EVALUATIONS} records per cadence taken round-robin, a wall through failing once by its
 * kind (a vessel stands breached, a heat side closes and lets its holdup out once, a machine fails), blast damage refusing the
 * repair, the idle-and-empty rule of the structure repair, the cleaning, the corrosive air adding, and the switches. One
 * island (1) holds every device; its last result is synthesized, so nothing solves.
 */
class IntegrityTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final PipeResistance.Geometry LINE = new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    /** The devices: a 3 m³ vessel, an exchanger's tube side, and a pump casing. */
    private static final long VESSEL = 1, SIDE = 2, PUMP = 3;
    /** The graph's other nodes: the heat side's supply and drain, and the pump's discharge. */
    private static final long SUPPLY = 100, DRAIN = 101, DELIVERY = 102;

    private static PhysicalFluidTopology.Position at(int x) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0);
    }

    private static PhysicalFluidTopology.Port port(int x, PhysicalFluidTopology.ConnectionRole role) {
        return new PhysicalFluidTopology.Port(at(x), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, role);
    }

    private static FluidThermodynamics.State water(double pressure) {
        var n = new double[MODEL.componentCount()];
        n[n.length - 1] = 1;
        return MODEL.flashTP(298.15, pressure, n, () -> {
        });
    }

    private static FluidThermodynamics.State nitrogen(double pressure) {
        var n = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition().clone();
        return MODEL.flashTP(298.15, pressure, n, () -> {
        });
    }

    /** A constructed closed vessel at x {@code 10 × id}: registered with its nozzle port. */
    private static WorldTopologyLedger.Registration vessel(long id, boolean breached) {
        int x = (int) (10 * id);
        var device = PhysicalFluidTopology.Device.builder(id, at(x), TopologyCompiler.Kind.RESERVOIR, PhysicalFluidTopology.Direction.NORTH, LINE, new FlowControl.Passive())
                .ports(List.of(port(x, PhysicalFluidTopology.ConnectionRole.VESSEL))).build();
        var spec = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG);
        return new WorldTopologyLedger.Registration(device, new FluidDeviceSpec(3, 298.15, 101325, spec.composition()).withBreached(breached), 0);
    }

    private static WorldTopologyLedger.Registration side() {
        var device = PhysicalFluidTopology.Device.builder(SIDE, at(-20), TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, HeatSides.tubePassage(1, 6), new FlowControl.Passive())
                .ports(List.of(port(-20, PhysicalFluidTopology.ConnectionRole.INLET), port(-18, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 450, 99)).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0);
    }

    private static WorldTopologyLedger.Registration pump() {
        var device = PhysicalFluidTopology.Device.builder(PUMP, at(-40), TopologyCompiler.Kind.PUMP, PhysicalFluidTopology.Direction.NORTH, LINE, new FlowControl.Pump(.01, 5e5))
                .ports(List.of(port(-40, PhysicalFluidTopology.ConnectionRole.SUCTION), port(-38, PhysicalFluidTopology.ConnectionRole.DISCHARGE))).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0);
    }

    /** A one-block vessel: no ports, so not constructed equipment. */
    private static WorldTopologyLedger.Registration tank(long id) {
        var device = PhysicalFluidTopology.Device.builder(id, at((int) (10 * id)), TopologyCompiler.Kind.RESERVOIR, PhysicalFluidTopology.Direction.NORTH, LINE, new FlowControl.Passive()).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG), 0);
    }

    /** What the walls did to the world. */
    private static final class Host implements Integrity.Host {
        final List<Long> closed = new ArrayList<>(), opened = new ArrayList<>(), released = new ArrayList<>();
        final List<String> weeps = new ArrayList<>();
        /** The restates queued (WP5), and what the ledger held for each side when its restate was queued. */
        final List<Long> restated = new ArrayList<>();
        final List<Double> ledgerAtRestate = new ArrayList<>();
        WorldTopologyLedger ledger;
        double air;
        /** The model whose compound list the standard is built on (WP5: a list with hydrogen chloride). */
        FluidThermodynamics model = MODEL;
        int airReads;

        @Override
        public boolean restate(long id) {
            restated.add(id);
            var facts = ledger == null ? null : ledger.integrity().get(id);
            ledgerAtRestate.add(facts == null ? 0 : facts.fouling());
            return true;
        }

        public boolean close(long id) {
            closed.add(id);
            return true;
        }

        public boolean open(long id) {
            opened.add(id);
            return true;
        }

        public void weeping(long id, boolean on) {
            weeps.add(id + (on ? " weeps" : " stops"));
        }

        public void release(long id) {
            released.add(id);
        }

        public double corrosiveAir(PhysicalFluidTopology.Position at) {
            airReads++;
            return air;
        }

        public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds) {
            return FluidWorldAuthority.corrosionStandards(EventPathWorld.CATALOG, model).apply(compounds);
        }
    }

    /** The world: the ledger with {@code registrations}, island 1 holding {@code graph}, and the walls. */
    private static final class Rig {
        final long[] epoch = {0};
        final IslandCoordinator coordinator;
        final WorldTopologyLedger ledger;
        final MachineHealth health;
        final Integrity integrity;
        final Host host = new Host();
        Integrity.Settings settings = Integrity.Settings.DEFAULT;

        Rig(int factor, Collection<WorldTopologyLedger.Registration> registrations, PassiveNetwork graph, double[] flows) {
            this(factor, registrations, graph, flows, MODEL);
        }

        Rig(int factor, Collection<WorldTopologyLedger.Registration> registrations, PassiveNetwork graph, double[] flows, FluidThermodynamics model) {
            host.model = model;
            var time = SimulationTime.of(factor);
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() {
                    return 0;
                }

                public long nextRequestId() {
                    return 1;
                }

                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) {
                    throw new AssertionError("nothing solves here");
                }

                public void cancel(long request) {
                    throw new AssertionError("nothing solves here");
                }
            }, changed -> {
            }, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()).withTime(time), () -> epoch[0]);
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>();
            for (var r : registrations) active.put(r.device().id(), r);
            ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            // A boiler unit's drum is no island's node (steam generation batch, WP3): it books its wall by its cycle.
            owner = id -> active.containsKey(id) && !BoilerCut.cut(active.get(id)) ? 1L : null;
            health = new MachineHealth(ledger, owner::apply, coordinator, id -> id == PUMP && active.containsKey(PUMP), id -> null, () -> new Wear.Settings(true, 1, 1));
            coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.of(result(graph, flows)), "READY"), model.withTime(time));
            host.ledger = ledger;
            integrity = new Integrity(ledger, owner::apply, coordinator, health, () -> settings, host);
        }

        final LongFunctionOwner owner;

        /** The walls as a load builds them again from the ledger's facts, with their own host. */
        Integrity reload(Host other) {
            other.ledger = ledger;
            return new Integrity(ledger, owner::apply, coordinator, health, () -> settings, other);
        }

        /** Advances the online clock by {@code ticks} and runs the walls' cadence. */
        void cadence(long ticks) {
            epoch[0] += ticks;
            integrity.cadence();
        }

        /** Island 1 commits a span ending now with its registered result. */
        void booked() {
            integrity.booked(1, epoch[0] - 1, epoch[0], coordinator.observe(1).lastResult().orElseThrow());
        }

        Integrity.Outcome repair(long... devices) {
            var list = Arrays.stream(devices).boxed().toList();
            Integrity.Outcome[] out = {null};
            integrity.queueRepair(list, o -> out[0] = o);
            assertTrue(integrity.hasEvents());
            integrity.apply();
            assertFalse(integrity.hasEvents());
            return out[0];
        }
    }

    private interface LongFunctionOwner {
        Long apply(long id);
    }

    private static PassiveIntervalSolver.Result result(PassiveNetwork graph, double[] flows) {
        int pipes = graph.pipes().size();
        return new PassiveIntervalSolver.Result(graph, 5, flows, 1, 0, 0, List.of(), Map.of(), Collections.nCopies(pipes, FlowControl.Mode.PASSIVE), new double[pipes], flows.clone(), List.of());
    }

    /** The plant: the vessel holding {@code contents}, the heat side between a water supply and drain, the pump into a delivery. */
    private static Rig plant(int factor, FluidThermodynamics.State contents, double sideFlow, double vesselFlow, boolean breached) {
        var nodes = List.of(new PassiveNetwork.Reservoir(VESSEL, 0, contents), new PassiveNetwork.Reservoir(SUPPLY, 0, water(2e5), PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(DRAIN, 0, water(101325), PassiveNetwork.NodeKind.VOID), new PassiveNetwork.Reservoir(PUMP, 0, water(101325)),
                new PassiveNetwork.Reservoir(DELIVERY, 0, water(101325), PassiveNetwork.NodeKind.VOID));
        var pipes = List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 1, 2, HeatSides.tubePassage(1, 6)),
                new PassiveNetwork.Pipe(20, 0, 2, LINE), new PassiveNetwork.Pipe(30, 3, 4, LINE, new FlowControl.Pump(.01, 5e5, false)));
        return new Rig(factor, List.of(vessel(VESSEL, breached), side(), pump()), new PassiveNetwork(nodes, pipes), new double[]{sideFlow, vesselFlow, 0});
    }

    private static Rig plant() {
        return plant(1, nitrogen(101325), 0, 0, false);
    }

    @Test
    void ratesBookOverProcessTimeAtTheTimeFactor() {
        for (int factor : new int[]{1, 4}) {
            var rig = plant(factor, nitrogen(101325), 0, 0, false);
            rig.integrity.rate(VESSEL, 2, Mechanism.AERATED_WATER);
            rig.cadence(100);
            // 100 online ticks are 5 s at factor 1, 20 s at factor 4; 2 mm per process year of 500 h, the default (WP-TIME, owner
            // 2026-11-17; 200 h in D12, 20 h before).
            double seconds = 100 / 20.0 * factor;
            assertEquals(seconds, rig.coordinator.time().seconds(100), 1e-12);
            assertEquals(2 * seconds / (500 * 3600), rig.integrity.wall(VESSEL).loss(), 1e-15, "factor " + factor);
            // A process year of 10 h books fifty times as fast.
            rig.settings = new Integrity.Settings(true, 10, true, true, true, 10);
            rig.cadence(100);
            assertEquals(2 * seconds / (500 * 3600) + 2 * seconds / (10 * 3600), rig.integrity.wall(VESSEL).loss(), 1e-15);
            var wall = rig.integrity.wall(VESSEL);
            assertEquals(Mechanism.AERATED_WATER, wall.mechanism());
            assertEquals(Metallurgy.CARBON_STEEL.allowance(), wall.allowance());
            // The loss is a fact for the ledger, the rate is not.
            assertEquals(wall.loss(), rig.ledger.integrity().get(VESSEL).wallLoss(), 1e-18);
        }
    }

    @Test
    void whichDevicesHaveWalls() {
        var rig = new Rig(1, List.of(vessel(VESSEL, false), side(), pump(), tank(7)), new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, nitrogen(101325))), List.of()), new double[0]);
        assertEquals(Integrity.Kind.VESSEL, rig.integrity.kindOf(VESSEL));
        assertEquals(Integrity.Kind.HEAT_SIDE, rig.integrity.kindOf(SIDE));
        assertEquals(Integrity.Kind.MACHINE, rig.integrity.kindOf(PUMP));
        assertNull(rig.integrity.kindOf(7), "a one-block tank is not constructed equipment");
        assertFalse(rig.integrity.set(7, 1, 0, false));
        rig.integrity.wreck(7);
        assertFalse(rig.integrity.wrecked(7), "a blast wrecks only constructed equipment");
    }

    /**
     * A fired boiler's heated wall (steam generation batch, WP3, S6): its cycle books the drum's saturated water and the
     * mid-wall metal temperature. Above the metallurgy's limit M8 sets the wall's inside rate, {@code 0.25 · 2^(ΔT/25)} mm per
     * process year; a wall at no metal temperature (0, a desalter's or a kettle's) reads the digest alone.
     */
    @Test
    void aBoilersMetalTemperatureReachesOverheating() {
        long id = 7;
        var r = vessel(id, false);
        var boiler = new WorldTopologyLedger.Registration(r.device(), r.spec().withBoiler(new FluidDeviceSpec.Boiler(20, 2e6, FluidDeviceSpec.Heater.FUEL, 10.2e5, 3000e-6, true)), 0);
        var rig = new Rig(1, List.of(boiler), new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, nitrogen(101325))), List.of()), new double[0]);
        assertEquals(Integrity.Kind.VESSEL, rig.integrity.kindOf(id), "the drum has a wall");
        var n = new double[MODEL.componentCount()];
        n[n.length - 1] = 1;
        var drum = new PassiveNetwork.Reservoir(id, 0, MODEL.flashTP(453, 10e5, n, () -> {
        }));
        double limit = Metallurgy.CARBON_STEEL.limit();
        rig.integrity.unitBooked(id, drum, MODEL, 50, 0);
        rig.cadence(100);
        var cool = rig.integrity.wall(id);
        assertNotEquals(Mechanism.OVERHEATING, cool.mechanism(), "no metal temperature: the digest alone");
        rig.integrity.unitBooked(id, drum, MODEL, 150, limit + 50);
        rig.cadence(100);
        var hot = rig.integrity.wall(id);
        System.out.println("BOILER_WALL limit=" + limit + " cool=" + cool.mechanism() + "@" + cool.rate() + " hot=" + hot.mechanism() + "@" + hot.rate());
        assertEquals(Mechanism.OVERHEATING, hot.mechanism(), "M8 at 50 K over the limit");
        assertEquals(Math.max(cool.rate(), CorrosionLaw.overheating(Metallurgy.CARBON_STEEL, limit + 50)), hot.rate(), 1e-12, "the inside rate is M8's: 1 mm per process year");
    }

    @Test
    void evaluationsAreBoundedAndTakenRoundRobin() {
        int count = 300;
        var registrations = new ArrayList<WorldTopologyLedger.Registration>();
        var nodes = new ArrayList<PassiveNetwork.Reservoir>();
        var air = nitrogen(101325);
        for (long id = 1; id <= count; id++) {
            registrations.add(vessel(id, false));
            nodes.add(new PassiveNetwork.Reservoir(id, 0, air));
        }
        var rig = new Rig(1, registrations, new PassiveNetwork(nodes, List.of()), new double[0]);
        rig.host.air = 2;
        rig.epoch[0] = 1;
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(Integrity.EVALUATIONS, rig.integrity.evaluations());
        assertEquals(Integrity.EVALUATIONS, rig.host.airReads);
        double first = CorrosionLaw.outside(Metallurgy.CARBON_STEEL, 2);
        assertTrue(first > 0);
        for (long id = 1; id <= count; id++)
            assertEquals(id <= Integrity.EVALUATIONS ? first : 0, rig.integrity.wall(id).rate(), 1e-12, "vessel " + id + " after the first cadence");
        // No new span: only the 44 not yet evaluated take their turn.
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(count, rig.integrity.evaluations());
        for (long id = 1; id <= count; id++) assertEquals(first, rig.integrity.wall(id).rate(), 1e-12);
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(count, rig.integrity.evaluations(), "nothing new to read");
        // A new span and new air: each scan moves up to 256 independently.
        rig.host.air = 4;
        rig.booked();
        int airReads = rig.host.airReads;
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(count + Integrity.EVALUATIONS, rig.integrity.evaluations());
        assertEquals(airReads + Integrity.EVALUATIONS, rig.host.airReads);
        double second = CorrosionLaw.outside(Metallurgy.CARBON_STEEL, 4);
        rig.cadence(MachineHealth.CADENCE);
        for (long id = 1; id <= count; id++) assertEquals(second, rig.integrity.wall(id).rate(), 1e-12);
    }

    @Test
    void corrosiveAirAddsToTheInsideRate() {
        var rig = plant();
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        double clean = rig.integrity.wall(VESSEL).rate();
        rig.host.air = 3;
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        var wall = rig.integrity.wall(VESSEL);
        assertEquals(clean + CorrosionLaw.outside(Metallurgy.CARBON_STEEL, 3), wall.rate(), 1e-12);
        assertEquals(Mechanism.CORROSIVE_AIR, wall.mechanism(), "dry nitrogen inside: the air governs");
        // corrosion.external false: the air adds nothing.
        rig.settings = new Integrity.Settings(true, 20, false, true, true, 10);
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(clean, rig.integrity.wall(VESSEL).rate(), 1e-12);
    }

    @Test
    void corrosiveAirFailsAnIdleWallWithoutASolveAndCanBeSwitchedOff() {
        var rig = plant(1, nitrogen(101325), 0, 0, false);
        var metal = Metallurgy.CARBON_STEEL;
        double initial = metal.allowance() - 0.001;
        assertTrue(rig.integrity.set(VESSEL, initial, 0, false));
        rig.host.air = 5;
        rig.cadence(MachineHealth.CADENCE);
        var wall = rig.integrity.wall(VESSEL);
        double rate = CorrosionLaw.outside(metal, 5);
        assertEquals(rate, wall.rate(), 1e-12);
        assertEquals(initial, wall.loss(), 1e-12, "the exposure starts at the sample");
        rig.settings = new Integrity.Settings(true, 200, false, true, true, 100);
        rig.cadence(20 * 3600);
        assertEquals(0, rig.integrity.wall(VESSEL).rate());
        assertEquals(initial, rig.integrity.wall(VESSEL).loss(), 1e-12);
        rig.settings = Integrity.Settings.DEFAULT;
        rig.cadence(MachineHealth.CADENCE);
        rig.cadence(20 * 3600);
        // An hour of the default corrosion year (500 process hours since WP-TIME of batch 2026-11-16-solute-reaction-system; 200 before).
        assertEquals(initial + rate / Integrity.Settings.DEFAULT.yearProcessHours(), rig.integrity.wall(VESSEL).loss(), 1e-12);
        assertEquals(List.of(VESSEL), rig.host.closed);
        assertEquals(0, rig.integrity.evaluations(), "no process result was booked or evaluated");
    }

    @Test
    void aFlowingHeatSideFoulsTowardItsAsymptote() {
        // Water of the intake's hardness (batch 2026-12-04-steam-generation): the row as before the hardness scaled it.
        var rig = waterSide(hard(water(298.15, 2e5, PassiveNetwork.NodeKind.GENERATOR), FoulingLaw.INTAKE_HARDNESS),
                hard(water(298.15, 101325, PassiveNetwork.NodeKind.VOID), FoulingLaw.INTAKE_HARDNESS), 1, null);
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(0, rig.integrity.fouling(SIDE), "the first cadence only reads the flow");
        rig.cadence(20 * 3600);
        double rf = rig.integrity.fouling(SIDE);
        // An hour of flowing water at 25 °C: 1 - e^(-1/500) of the asymptote at the default 500 h (WP-TIME; 100 h in D12): 3.50e-7
        // m²K/W towards the halved end value 0.000175 (D14), where 100 h gave 1 - e^(-1/100), 1.74e-6, and the old 10 h 3.33e-5.
        double end = FoulingLaw.PLACEHOLDER_SHARE * FoulingLaw.WATER;
        assertEquals(FoulingLaw.step(0, end, 3600, 500), rf, 1e-12);
        assertTrue(rf > 0 && rf < end);
        assertEquals(rf, rig.ledger.integrity().get(SIDE).fouling(), 1e-18);
        // A side no flow passes keeps its deposit.
        var still = plant(1, nitrogen(101325), 0, 0, false);
        still.booked();
        still.cadence(MachineHealth.CADENCE);
        still.cadence(20 * 3600);
        assertEquals(0, still.integrity.fouling(SIDE));
    }

    // Batch 2026-12-04-steam-generation, plan 3.7 (WP2): scale by hardness, read at the colder end; S3 a side that boils dry; S5 the row by the wall.

    /** {@code kelvin} water at {@code pascal}, one mole, as node {@code SUPPLY} (a generator) or {@code DRAIN} (any other kind). */
    private static PassiveNetwork.Reservoir water(double kelvin, double pascal, PassiveNetwork.NodeKind kind) {
        var n = new double[MODEL.componentCount()];
        n[n.length - 1] = 1;
        var state = MODEL.flashTP(kelvin, pascal, n, () -> {
        });
        return new PassiveNetwork.Reservoir(kind == PassiveNetwork.NodeKind.GENERATOR ? SUPPLY : DRAIN, 0, state, kind);
    }

    /** {@code node} with its defaults and {@code kgPerKg} kg of hardness per kg of its water. */
    private static PassiveNetwork.Reservoir hard(PassiveNetwork.Reservoir node, double kgPerKg) {
        var axis = MODEL.tagModel();
        int h = axis.indexOf("hardness"), w = axis.water();
        assertTrue(h >= 0, "the model's tag axis holds the hardness");
        var moles = node.inventory().moles();
        var kg = axis.defaults(moles).kg();
        kg[h][w] = kgPerKg * moles[w] * axis.molarMassAt(w);
        return new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(),
                node.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(kg, moles.length)));
    }

    /** A heat side alone from {@code first} to {@code second}, {@code flow} kg/s, its law {@code heat} (null: none). */
    private static Rig waterSide(PassiveNetwork.Reservoir first, PassiveNetwork.Reservoir second, double flow, HeatLaw heat) {
        var pipe = new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, HeatSides.tubePassage(1, 6));
        if (heat != null) pipe = pipe.withHeat(heat);
        return new Rig(1, List.of(side()), new PassiveNetwork(List.of(first, second), List.of(pipe)), new double[]{flow});
    }

    /** The deposit after one flowing hour on {@code rig}: the first cadence reads the flow, the second books the hour. */
    private static double anHour(Rig rig) {
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        rig.cadence(20 * 3600);
        return rig.integrity.fouling(SIDE);
    }

    private static double towards(double end) {
        return FoulingLaw.step(0, end, 3600, 500);
    }

    /**
     * The hardness is read at the side's colder end (the water arriving): twice the intake's there and none at the hotter end
     * lays twice the row, the warm one by the hotter end's 57 °C; a stock without tags holds no hardness and lays none
     * (0.000175 before the hardness scaled the row).
     */
    @Test
    void aWaterSideScalesByTheHardnessOfItsColderEnd() {
        double h = FoulingLaw.PLACEHOLDER_SHARE;
        var cold = hard(water(298.15, 2e5, PassiveNetwork.NodeKind.GENERATOR), 2 * FoulingLaw.INTAKE_HARDNESS);
        var hot = water(330.15, 101325, PassiveNetwork.NodeKind.VOID);
        assertEquals(towards(h * FoulingLaw.WARM_WATER * 2), anHour(waterSide(cold, hot, 1, null)), 1e-15, "the colder end's hardness, twice the warm row");
        assertEquals(towards(h * FoulingLaw.WARM_WATER * 2), anHour(waterSide(hot, cold, -1, null)), 1e-15, "whichever end of the pipe it is");
        var plain = water(298.15, 2e5, PassiveNetwork.NodeKind.GENERATOR);
        assertEquals(0, anHour(waterSide(plain, water(298.15, 101325, PassiveNetwork.NodeKind.VOID), 1, null)), "a stock without tags: no hardness, no scale");
        assertEquals(0, anHour(waterSide(hard(plain, 0), water(298.15, 101325, PassiveNetwork.NodeKind.VOID), 1, null)), "condensate: none");
    }

    /**
     * A junction's state is a relaxation state whose moles are not its inventory's (the plan's pitfall): the hardness is read on
     * the state's basis, the tag scaled by the state's moles over the inventory's. A junction whose inventory holds ten times
     * its state's water at twice the intake's hardness per kg lays twice the row; read unscaled, it would lay 20 times (the cap).
     */
    @Test
    void aJunctionsHardnessIsReadOnItsStatesBasis() {
        double h = FoulingLaw.PLACEHOLDER_SHARE;
        var state = water(298.15, 2e5, PassiveNetwork.NodeKind.GENERATOR).state();
        var moles = com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(state);
        for (int c = 0; c < moles.length; c++) moles[c] *= 10;
        var inventory = new PassiveNetwork.Inventory(10 * state.volume(), moles, 10 * state.internalEnergy(), state.solids());
        var junction = hard(new PassiveNetwork.Reservoir(SUPPLY, 0, state, PassiveNetwork.NodeKind.JUNCTION, inventory), 2 * FoulingLaw.INTAKE_HARDNESS);
        assertEquals(10, junction.inventory().moles()[MODEL.componentCount() - 1] / state.aqueousAmountsView()[MODEL.componentCount() - 1], 1e-9,
                "the inventory holds ten times the state's water");
        var hot = water(300.15, 101325, PassiveNetwork.NodeKind.VOID);
        assertEquals(towards(h * FoulingLaw.WATER * 2), anHour(waterSide(junction, hot, 1, null)), 1e-15, "twice the row, on the state's basis");
    }

    /**
     * S3: a side whose water arrives liquid at its colder end and leaves as steam at its hotter end ends at the cap times its
     * hardness over the intake's (0 before); the same ends with the flow the other way (steam condensing) lay none.
     */
    @Test
    void aSideThatBoilsDryEndsAtTheCapTimesItsHardnessShare() {
        var feed = hard(water(298.15, 2e5, PassiveNetwork.NodeKind.GENERATOR), FoulingLaw.INTAKE_HARDNESS);
        var steam = water(450, 101325, PassiveNetwork.NodeKind.VOID);
        assertEquals(0, steam.state().aqueousAmountsView()[MODEL.componentCount() - 1], "the hotter end holds no liquid water");
        assertEquals(towards(FoulingLaw.CAP), anHour(waterSide(feed, steam, 1, null)), 1e-15, "intake water boiled dry: the cap");
        var half = hard(water(298.15, 2e5, PassiveNetwork.NodeKind.GENERATOR), FoulingLaw.INTAKE_HARDNESS / 2);
        assertEquals(towards(FoulingLaw.CAP / 2), anHour(waterSide(half, steam, 1, null)), 1e-15, "half the hardness: half the cap");
        assertEquals(0, anHour(waterSide(feed, steam, -1, null)), "steam condensing towards the colder end boils nothing dry");
        assertEquals(0, anHour(waterSide(hard(feed, 0), steam, 1, null)), "condensate boiled dry: none");
    }

    /**
     * S5: on a side with a solved wall (a heat side with a partner) the hottest wall cell picks the row: 30 °C water on a 70 °C
     * wall lays the warm row (0.000175 before), 60 °C water on a 40 °C wall the cool one (0.00035 before); a side without a
     * partner keeps the stream's temperature.
     */
    @Test
    void theHottestSolvedWallPicksTheWaterRow() {
        double h = FoulingLaw.PLACEHOLDER_SHARE;
        var cool = hard(water(303.15, 2e5, PassiveNetwork.NodeKind.GENERATOR), FoulingLaw.INTAKE_HARDNESS);
        var coolOut = hard(water(303.15, 101325, PassiveNetwork.NodeKind.VOID), FoulingLaw.INTAKE_HARDNESS);
        var hotWall = new HeatSide(1, HeatCurve.Films.DEFAULT, new double[]{320, 343.15}, 0, 0, 7, 1);
        assertEquals(towards(h * FoulingLaw.WARM_WATER), anHour(waterSide(cool, coolOut, 1, hotWall)), 1e-15, "a 70 °C wall under 30 °C water: the warm row");
        var alone = new HeatSide(1, HeatCurve.Films.DEFAULT, new double[]{320, 343.15}, 0, 0);
        assertEquals(towards(h * FoulingLaw.WATER), anHour(waterSide(cool, coolOut, 1, alone)), 1e-15, "no partner, no solved wall: the stream's 30 °C");
        var warm = hard(water(333.15, 2e5, PassiveNetwork.NodeKind.GENERATOR), FoulingLaw.INTAKE_HARDNESS);
        var warmOut = hard(water(333.15, 101325, PassiveNetwork.NodeKind.VOID), FoulingLaw.INTAKE_HARDNESS);
        var coolWall = new HeatSide(1, HeatCurve.Films.DEFAULT, new double[]{313.15, 310}, 0, 0, 7, 1);
        assertEquals(towards(h * FoulingLaw.WATER), anHour(waterSide(warm, warmOut, 1, coolWall)), 1e-15, "a 40 °C wall under 60 °C water: the cool row");
    }

    @Test
    void aWallThroughFailsOnceByItsKind() {
        var rig = plant();
        double through = Metallurgy.CARBON_STEEL.allowance();
        for (long id : new long[]{VESSEL, SIDE, PUMP}) assertTrue(rig.integrity.set(id, through, 0, false));
        assertEquals("LEAKING", rig.integrity.status(VESSEL));
        assertEquals("LEAKING: tube leak", rig.integrity.status(SIDE));
        assertEquals("", rig.integrity.status(PUMP), "a machine through says FAILED by its health");
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(VESSEL, SIDE), rig.host.closed, "the vessel stands breached, the heat side closes");
        assertEquals(List.of(SIDE), rig.host.released, "the heat side's holdup is let out once");
        assertTrue(rig.health.hasEvents());
        rig.health.apply();
        assertTrue(rig.health.failed(PUMP), "the machine fails");
        for (int k = 0; k < 3; k++) rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(VESSEL, SIDE), rig.host.closed, "once");
        assertEquals(List.of(SIDE), rig.host.released, "once");
        assertFalse(rig.health.hasEvents());
        // Below through and through again: a new failure.
        rig.integrity.set(VESSEL, 0, 0, false);
        rig.cadence(MachineHealth.CADENCE);
        rig.integrity.set(VESSEL, through, 0, false);
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(VESSEL, SIDE, VESSEL), rig.host.closed);
        // The words follow the allowance used.
        rig.integrity.set(VESSEL, .5 * through, 0, false);
        assertEquals("THIN WALL", rig.integrity.status(VESSEL));
        rig.integrity.set(VESSEL, .9 * through, 0, false);
        assertEquals("WEEPING", rig.integrity.status(VESSEL));
        rig.integrity.set(VESSEL, .4 * through, 0, false);
        assertEquals("", rig.integrity.status(VESSEL));
    }

    @Test
    void aWeepingWallIsToldAtEachCadenceAndOnceWhenItStops() {
        var rig = plant(1, nitrogen(101325), 0, 0, false);
        double through = Metallurgy.CARBON_STEEL.allowance();
        rig.integrity.set(VESSEL, .5 * through, 0, false);
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(), rig.host.weeps, "a thin wall does not weep");
        rig.integrity.set(VESSEL, .95 * through, 0, false);
        rig.cadence(MachineHealth.CADENCE);
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(VESSEL + " weeps", VESSEL + " weeps"), rig.host.weeps, "told at every cadence: the host sends only a change");
        assertTrue(rig.integrity.weeping(VESSEL));
        assertEquals(Integrity.Outcome.REPAIRED, rig.repair(VESSEL));
        assertEquals(List.of(VESSEL + " weeps", VESSEL + " weeps", VESSEL + " stops"), rig.host.weeps, "a repaired wall stops at once");
        assertFalse(rig.integrity.weeping(VESSEL));
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(3, rig.host.weeps.size(), "and is not told again");
    }

    @Test
    void wreckedRefusesTheRepair() {
        var rig = plant(1, nitrogen(101325), 0, 0, true);
        rig.integrity.wreck(VESSEL);
        assertTrue(rig.integrity.wrecked(VESSEL));
        assertTrue(rig.ledger.integrity().get(VESSEL).wrecked(), "a fact at once");
        assertEquals("WRECKED: deconstruct and rebuild", rig.integrity.status(VESSEL));
        assertEquals(Integrity.Outcome.WRECKED, rig.repair(VESSEL, SIDE));
        assertEquals(List.of(), rig.host.opened);
        // Clearing the facts (the command) makes it repairable again.
        rig.integrity.set(VESSEL, 0, 0, false);
        assertEquals(Integrity.Outcome.REPAIRED, rig.repair(VESSEL));
        assertEquals(List.of(VESSEL), rig.host.opened);
    }

    @Test
    void theRepairNeedsEveryDeviceIdleAndEveryVesselEmpty() {
        double loss = 1;
        // Nothing worn, nothing breached: nothing to repair.
        assertEquals(Integrity.Outcome.NOTHING_TO_REPAIR, plant().repair(VESSEL, SIDE, PUMP));
        // Flow through the vessel's nozzle.
        var flowing = plant(1, nitrogen(101325), 0, .5, false);
        flowing.integrity.set(VESSEL, loss, 0, false);
        assertEquals(Integrity.Outcome.NOT_IDLE, flowing.repair(VESSEL));
        // Flow through the heat side, the vessel worn.
        var side = plant(1, nitrogen(101325), .5, 0, false);
        side.integrity.set(VESSEL, loss, 0, false);
        assertEquals(Integrity.Outcome.NOT_IDLE, side.repair(VESSEL, SIDE));
        assertEquals(Integrity.Outcome.REPAIRED, side.repair(VESSEL), "the vessel alone stands idle");
        // Idle, but under pressure.
        var pressed = plant(1, nitrogen(3e5), 0, 0, false);
        pressed.integrity.set(VESSEL, loss, 0, false);
        assertEquals(Integrity.Outcome.NOT_EMPTY, pressed.repair(VESSEL));
        // Idle at the ambient, but holding liquid.
        var wet = plant(1, water(101325), 0, 0, false);
        wet.integrity.set(VESSEL, loss, 0, false);
        assertEquals(Integrity.Outcome.NOT_EMPTY, wet.repair(VESSEL));
        // Idle and empty: every wall new, the breach closed, the machine new.
        var ready = plant(1, nitrogen(101325), 0, 0, true);
        ready.integrity.set(VESSEL, loss, 0, false);
        ready.integrity.set(SIDE, loss, 0, false);
        assertEquals(Integrity.Outcome.REPAIRED, ready.repair(VESSEL, SIDE, PUMP));
        assertEquals(0, ready.integrity.wall(VESSEL).loss());
        assertEquals(0, ready.integrity.wall(SIDE).loss());
        assertEquals(List.of(VESSEL), ready.host.opened, "only the breached vessel opens again");
        assertNull(ready.ledger.integrity().get(VESSEL), "a new wall is no fact");
        // The test host leaves the vessel's spec breached (the authority's edit opens it): the rest has nothing to repair.
        assertEquals(Integrity.Outcome.NOTHING_TO_REPAIR, ready.repair(SIDE, PUMP));
    }

    /**
     * WP5 (plan section 12): the graph sees a deposit only in whole steps of 0.00005 m²K/W (D14; 0.0001 before). Flowing water at
     * 25 °C grows towards 0.000175 (D14; 0.00035 before) with a 10 h time constant: under the first step for three process hours
     * (4.54e-5), over it in the fourth (5.77e-5; 1.15e-4 against the old step before D14), so one
     * restate is queued then, after the facts reached the ledger; none in the hour after, still at that step. The rig runs the old
     * 10 h time constant explicitly: at the default 500 h (WP-TIME) the first step comes only after 168 process hours.
     */
    @Test
    void aDepositStepQueuesOneRestateAfterItsFactsReachTheLedger() {
        // Water of the intake's hardness (batch 2026-12-04-steam-generation): the step's hours as before the hardness scaled the row.
        var rig = waterSide(hard(water(298.15, 2e5, PassiveNetwork.NodeKind.GENERATOR), FoulingLaw.INTAKE_HARDNESS),
                hard(water(298.15, 101325, PassiveNetwork.NodeKind.VOID), FoulingLaw.INTAKE_HARDNESS), 1, null);
        rig.settings = new Integrity.Settings(true, 20, true, true, true, 10);
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        for (int hour = 1; hour <= 3; hour++) {
            rig.cadence(20 * 3600);
            assertEquals(0, rig.integrity.foulingLevel(SIDE), "hour " + hour);
        }
        assertEquals(List.of(), rig.host.restated, "under a step the graph stays as it is: no event");
        rig.cadence(20 * 3600);
        assertEquals(1, rig.integrity.foulingLevel(SIDE));
        assertEquals(List.of(SIDE), rig.host.restated);
        assertEquals(rig.integrity.fouling(SIDE), rig.host.ledgerAtRestate.getFirst(), 1e-18, "the facts are in the ledger before the restate");
        rig.cadence(20 * 3600);
        assertEquals(1, rig.integrity.foulingLevel(SIDE));
        assertEquals(1, rig.integrity.restates(), "the same step queues nothing more");
        // A set deposit (the command, the tests) moves the step once.
        rig.integrity.set(SIDE, 0, .0005, false);
        assertEquals(List.of(SIDE, SIDE), rig.host.restated);
        rig.integrity.set(SIDE, 0, .00052, false);
        assertEquals(2, rig.integrity.restates(), "a deposit inside the same step (level 10) changes nothing the solver reads");
        var idle = plant();
        idle.integrity.set(SIDE, 0, .0005, false);
        idle.integrity.set(SIDE, 0, 0, false);
        assertEquals(List.of(SIDE, SIDE), idle.host.restated, "set to 10 (5 before D14), then to 0");
        assertEquals(0, idle.host.ledgerAtRestate.getLast());
    }

    @Test
    void aRestoredWorldQueuesNoRestateAndFoulingOffRestatesToClean() {
        var rig = plant();
        rig.integrity.set(SIDE, 0, .0005, false);
        // A load builds the walls from the ledger's facts; the restored graph was compiled from the same facts.
        var host = new Host();
        var restored = rig.reload(host);
        assertEquals(10, restored.foulingLevel(SIDE), "5 before D14");
        rig.epoch[0] += MachineHealth.CADENCE;
        restored.cadence();
        assertEquals(List.of(), host.restated);
        // fouling.enabled false: the deposit stays a fact, the graph reads level 0, once.
        rig.settings = new Integrity.Settings(true, 20, true, true, false, 10);
        rig.epoch[0] += MachineHealth.CADENCE;
        restored.cadence();
        assertEquals(List.of(SIDE), host.restated);
        assertEquals(.0005, restored.fouling(SIDE));
        assertFalse(restored.fouled(SIDE));
        rig.epoch[0] += MachineHealth.CADENCE;
        restored.cadence();
        assertEquals(1, restored.restates());
        // On again, and at FOULED's threshold the status word stands.
        rig.settings = Integrity.Settings.DEFAULT;
        restored.set(SIDE, 0, FoulingLaw.FOULED, false);
        assertTrue(restored.fouled(SIDE));
        assertEquals(List.of(SIDE, SIDE), host.restated);
    }

    @Test
    void switchesOffBookNothingAndFailNothing() {
        var rig = plant(1, nitrogen(101325), 1, 0, false);
        rig.settings = new Integrity.Settings(false, 20, true, false, false, 10);
        rig.host.air = 5;
        rig.booked();
        rig.cadence(MachineHealth.CADENCE);
        rig.integrity.rate(VESSEL, 5, Mechanism.AERATED_WATER);
        rig.integrity.rate(SIDE, 5, Mechanism.EROSION);
        rig.cadence(20 * 3600);
        assertEquals(0, rig.integrity.wall(VESSEL).loss());
        assertEquals(0, rig.integrity.wall(VESSEL).rate());
        assertNull(rig.integrity.wall(VESSEL).mechanism());
        assertEquals(0, rig.integrity.wall(SIDE).loss());
        assertEquals(0, rig.integrity.fouling(SIDE), "fouling.enabled false");
        // A wall through fails nothing while both switches are off.
        rig.integrity.set(VESSEL, Metallurgy.CARBON_STEEL.allowance(), 0, false);
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(), rig.host.closed);
        // Erosion on alone: only the erosion part books.
        rig.integrity.set(VESSEL, 0, 0, false);
        rig.settings = new Integrity.Settings(false, 20, true, true, false, 10);
        rig.cadence(20 * 3600);
        assertEquals(0, rig.integrity.wall(VESSEL).loss());
        assertEquals(5 * 3600 / (20 * 3600.0), rig.integrity.wall(SIDE).loss(), 1e-12);
        assertEquals(Mechanism.EROSION, rig.integrity.wall(SIDE).mechanism());
    }

    // ---------------- the digest on a stock's contents (batch 2026-11-16-solute-reaction-system, WP3a) ----------------

    /** The digest the walls' pass reads of {@code node}, built here the way the pass builds it. */
    private static com.wormzjl.icheme.science.integrity.CorrosionDigest digest(PassiveNetwork.Reservoir node, double[] sulfur, double[] acid) {
        var state = node.state();
        var standard = new Host().standard(MODEL.components());
        var v = state.vaporAmountsView();
        var l = state.liquidAmountsView();
        var a = state.aqueousAmountsView();
        var total = new double[v.length];
        for (int c = 0; c < total.length; c++) total[c] = v[c] + l[c] + a[c];
        return standard.digest(total, state.temperature(), state.pressure(), l, a, sulfur, acid, com.wormzjl.icheme.science.aqueous.WaterReader.Ions.NONE);
    }

    /** The kg per kg of tag {@code id} on each carrier of {@code node}'s stock: what Integrity derives from its tags. */
    private static double[] perKg(PassiveNetwork.Reservoir node, String id) {
        var axis = MODEL.tagModel();
        int t = -1;
        for (int i = 0; i < axis.tagCount(); i++) if (axis.tags().get(i).id().equals(id)) t = i;
        var held = node.inventory().tags();
        var moles = node.inventory().moles();
        var out = new double[moles.length];
        for (int c = 0; c < out.length; c++) out[c] = moles[c] > 0 ? held.get(t, c) / (moles[c] * axis.molarMassAt(c)) : 0;
        return out;
    }

    /**
     * A vessel of wet crude at 600 K whose stock holds twice its default sulfur tag reads a digest of twice the cuts'
     * sulfur, and the wall's sulfidation rate of that digest; the same vessel without tags reads today's digest.
     */
    @Test
    void aTaggedStocksSulfurSetsTheWallsSulfidation() {
        var crude = FluidTestSupport.oneCubicMetreState(MODEL, FluidTestSupport.Mixture.WET_CRUDE, 600, 20e5);
        var plain = new PassiveNetwork.Reservoir(VESSEL, 0, crude);
        var axis = MODEL.tagModel();
        var kg = axis.defaults(plain.inventory().moles()).kg();
        int sulfur = -1;
        for (int i = 0; i < axis.tagCount(); i++) if (axis.tags().get(i).id().equals("sulfur")) sulfur = i;
        for (int c = 0; c < kg[sulfur].length; c++) kg[sulfur][c] *= 2;
        var tagged = new PassiveNetwork.Reservoir(VESSEL, 0, crude, PassiveNetwork.NodeKind.RESERVOIR,
                plain.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(kg, plain.inventory().moles().length)));

        // The digests: today's, and the tagged stock's from its contents.
        var today = digest(plain, null, null);
        assertTrue(today.oil() && today.sulfur() > 0, "an oil liquid with sulfur: " + today);
        var defaults = new PassiveNetwork.Reservoir(VESSEL, 0, crude, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(axis.defaults(plain.inventory().moles())));
        assertEquals(today.sulfur(), digest(defaults, perKg(defaults, "sulfur"), perKg(defaults, "acid")).sulfur(), 1e-12 * today.sulfur(),
                "the default contents are the cuts' sulfur");
        var twice = digest(tagged, perKg(tagged, "sulfur"), perKg(tagged, "acid"));
        // The formula sulfur (hydrogen sulfide, a mercaptan) is what a content of 0 leaves.
        double formula = digest(plain, new double[MODEL.componentCount()], null).sulfur();
        assertEquals(formula + 2 * (today.sulfur() - formula), twice.sulfur(), 1e-12 * twice.sulfur(), "twice the cuts' sulfur");
        assertEquals(today.acid(), twice.acid(), 1e-12 * Math.max(today.acid(), 1e-300), "the acid tag at its default");

        double before = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, today).rate(), after = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, twice).rate();
        String rates = "sulfidation " + before + " mm/y at the cuts' sulfur " + today.sulfur() + " wt%, " + after + " mm/y at " + twice.sulfur() + " wt%";
        System.out.println("WP3A_RATES " + rates);
        assertEquals(Mechanism.SULFIDATION, CorrosionLaw.inside(Metallurgy.CARBON_STEEL, twice).mechanism(), rates);
        assertTrue(after > before, rates);

        for (var node : List.of(plain, tagged)) {
            var nodes = List.of(node, new PassiveNetwork.Reservoir(SUPPLY, 0, water(2e5), PassiveNetwork.NodeKind.GENERATOR),
                    new PassiveNetwork.Reservoir(DRAIN, 0, water(101325), PassiveNetwork.NodeKind.VOID), new PassiveNetwork.Reservoir(PUMP, 0, water(101325)),
                    new PassiveNetwork.Reservoir(DELIVERY, 0, water(101325), PassiveNetwork.NodeKind.VOID));
            var pipes = List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 1, 2, HeatSides.tubePassage(1, 6)),
                    new PassiveNetwork.Pipe(20, 0, 2, LINE), new PassiveNetwork.Pipe(30, 3, 4, LINE, new FlowControl.Pump(.01, 5e5, false)));
            var rig = new Rig(1, List.of(vessel(VESSEL, false), side(), pump()), new PassiveNetwork(nodes, pipes), new double[]{0, 0, 0});
            rig.booked();
            rig.cadence(MachineHealth.CADENCE);
            var wall = rig.integrity.wall(VESSEL);
            double expected = node == plain ? before : after;
            assertEquals(expected, wall.rate(), 1e-12 * expected, (node == plain ? "without tags: today's digest; " : "with tags: ") + rates);
            assertEquals(Mechanism.SULFIDATION, wall.mechanism(), rates);
        }
    }

    // ---------------- the salt on a heat side's wall (WP4d-3) ----------------

    private static final List<com.wormzjl.icheme.science.reaction.Reaction> RECORDS = EventPathWorld.CATALOG.reactions();
    private static final double SALT_MOLAR = .05349, SALT_DENSITY = 1530;

    /** The plant whose walls know the salt record. */
    private static Rig salted() {
        var rig = plant();
        rig.integrity.salts(RECORDS);
        return rig;
    }
    /** {@code result}'s graph with one tag booking: {@code kg} of ammonium on the water, a DEPOSIT at the side's pipe, {@code direction}. */
    private static PassiveIntervalSolver.Result deposit(Rig rig, double kg, int direction) {
        return deposit(rig, rig.coordinator.observe(1).graph(), kg, direction);
    }
    /** As {@link #deposit(Rig, double, int)}, on {@code graph}: the island's graph as compiled at that time. */
    private static PassiveIntervalSolver.Result deposit(Rig rig, PassiveNetwork graph, double kg, int direction) {
        var base = rig.coordinator.observe(1).lastResult().orElseThrow();
        var axis = MODEL.tagModel(); int t = -1;
        for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals("ammonium")) t = k;
        assertTrue(t >= 0, "the network model's axis holds the base's account");
        var amounts = new double[axis.tagCount()][MODEL.componentCount()]; amounts[t][MODEL.componentCount() - 1] = kg;
        var booking = new TagTransport.Boundary(PhysicalFluidTopology.sideIdentity(SIDE), ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT, com.wormzjl.icheme.science.solute.TagSet.of(amounts, MODEL.componentCount()), direction);
        return new PassiveIntervalSolver.Result(graph, base.advancedSeconds(), base.averageMassFlows(), base.acceptedSubsteps(), base.rejectedSubsteps(), base.pumpWorkJoule(), base.boundaries(),
                base.rejectionReasons(), base.endpointModes(), base.endpointHeads(), base.endpointFlows(), base.pipeTransfers(), base.observations(), base.towers(), List.of(booking));
    }
    private static double area(Rig rig) {
        for (var p : rig.coordinator.observe(1).graph().pipes()) if (p.id() == PhysicalFluidTopology.sideIdentity(SIDE)) return SurfaceCoking.wall(p);
        throw new AssertionError("no side");
    }

    @Test
    void aDepositAtASidesPipeLoadsItsWallAndAnEntryTakesItBack() {
        var rig = salted();
        double kg = 4.2876e-4, xi = kg / .014007, area = area(rig);
        rig.epoch[0] += 100;
        rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], deposit(rig, kg, -1));
        double load = xi * SALT_MOLAR / area;
        System.out.printf(Locale.ROOT, "WP4D3_LOAD %.6e mol of salt on %.4f m2: %.9e kg/m2%n", xi, area, load);
        assertEquals(load, rig.integrity.saltLoad(SIDE), 1e-12 * load, "xi x 0.05349 / area");
        rig.integrity.flush();
        assertEquals(load, rig.ledger.integrity().get(SIDE).saltLoad(), "the facts carry the load");
        assertEquals(load, rig.reload(new Host()).saltLoad(SIDE), "a load reads it back");
        rig.epoch[0] += 100;
        rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], deposit(rig, kg, 1));
        assertEquals(0, rig.integrity.saltLoad(SIDE), "the same amount entered takes it back to exactly 0");
        rig.integrity.flush();
        assertNull(rig.ledger.integrity().get(SIDE), "a clean wall carries no entry");
    }

    @Test
    void theSaltJoinsTheLevel() {
        var rig = salted();
        assertEquals(5e-5, FoulingLaw.saltResistance(7.65e-3, SALT_DENSITY), 1e-18, "7.65e-3 kg/m2 is one step");
        rig.integrity.set(SIDE, 0, 0, false, 7.65e-3);
        assertEquals(1, rig.integrity.foulingLevel(SIDE));
        assertEquals(List.of(SIDE), rig.host.restated, "one restate per whole step");
        rig.integrity.set(SIDE, 0, 0, false, 7.65e-2);
        assertTrue(rig.integrity.fouled(SIDE), "7.65e-2 kg/m2 is FOULED");
        assertEquals(10, rig.integrity.foulingLevel(SIDE));
        assertEquals(2, rig.integrity.restates());
        rig.integrity.set(SIDE, 0, 2.5e-5, false, 3.825e-3);
        assertEquals(1, rig.integrity.foulingLevel(SIDE), "half a step of deposit and half of salt");
        assertEquals(.0765 * 0 + 2.5e-5, rig.ledger.integrity().get(SIDE).fouling(), "the deposit's fact stays the deposit alone");
        // Fouling off: the level the graph compiles is 0; the salt stays a fact.
        var off = salted();
        off.settings = new Integrity.Settings(true, 20, true, true, false, 10);
        off.integrity.set(SIDE, 0, 0, false, 7.65e-2);
        assertEquals(0, off.integrity.restates(), "fouling off: no step reaches the graph");
        assertFalse(off.integrity.fouled(SIDE));
        assertEquals(7.65e-2, off.integrity.saltLoad(SIDE));
    }

    /**
     * WP4d-3b: the load is per square metre of the clean wall. A side salted past one step is restated and its passage
     * compiles narrowed ({@code PhysicalFluidTopology} narrows the registration's geometry by the deposit's thickness, as
     * here), so its compiled wall is smaller; the wash booked on that graph takes off the kilograms the deposit put on, half
     * then the rest, to 1e-12, and the load ends at exactly 0, never overdrawn.
     */
    @Test
    void theLoadIsPerSquareMetreOfTheCleanWallThroughALevelStep() {
        var rig = salted();
        FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true;
        try {
            var clean = rig.coordinator.observe(1).graph();
            double area = area(rig);
            assertEquals(area, Integrity.cleanWall(rig.ledger.active().get(SIDE)), 1e-12 * area, "the registration's passage is the compiled clean one");
            // 1.5 steps of salt: 1.5 x 7.65e-3 kg/m2 on the clean wall, as kg of ammonium.
            double kg = 1.5 * 7.65e-3 * area / SALT_MOLAR * .014007;
            rig.epoch[0] += 100;
            rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], deposit(rig, clean, kg, -1));
            double load = rig.integrity.saltLoad(SIDE);
            assertEquals(1.5 * 7.65e-3, load, 1e-12 * load);
            assertEquals(1, rig.integrity.foulingLevel(SIDE));
            rig.cadence(1);
            assertEquals(List.of(SIDE), rig.host.restated, "the cadence restates the side at the step");
            // The restate: the side compiles narrowed by its level's deposit, as PhysicalFluidTopology.compile does.
            double rf = rig.integrity.foulingLevel(SIDE) * FoulingLaw.STEP;
            var pipes = new ArrayList<>(clean.pipes()); int e = -1;
            for (int k = 0; k < pipes.size(); k++) if (pipes.get(k).id() == PhysicalFluidTopology.sideIdentity(SIDE)) e = k;
            var p = pipes.get(e);
            pipes.set(e, new PassiveNetwork.Pipe(p.id(), p.first(), p.second(), HeatSides.tubePassage(1, 6).narrowed(FoulingLaw.thickness(rf))));
            var narrowed = new PassiveNetwork(clean.reservoirs(), pipes);
            double compiled = SurfaceCoking.wall(narrowed.pipes().get(e));
            System.out.printf(Locale.ROOT, "WP4D3B_WALL clean %.6f m2, compiled at level 1 %.6f m2 (%.4f %%)%n", area, compiled, 100 * (1 - compiled / area));
            assertTrue(compiled < area * (1 - 1e-6), "the compiled wall changed with the step: " + compiled + " of " + area);
            rig.epoch[0] += 100;
            rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], deposit(rig, narrowed, kg / 2, 1));
            assertEquals(load / 2, rig.integrity.saltLoad(SIDE), 1e-12 * load, "half the kilograms washed off: half the load");
            rig.epoch[0] += 100;
            rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], deposit(rig, narrowed, kg / 2, 1));
            assertEquals(0, rig.integrity.saltLoad(SIDE), "the rest washed off: exactly 0");
            assertEquals(0, FluidRuntimeDiagnostics.saltOverdrawn.sum(), "never overdrawn");
        } finally { FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset(); }
    }

    @Test
    void anOverdrawnWallEndsAtZeroAndIsCounted() {
        var rig = salted();
        FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true;
        try {
            rig.epoch[0] += 100;
            assertDoesNotThrow(() -> rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], deposit(rig, 1e-4, 1)));
            assertEquals(0, rig.integrity.saltLoad(SIDE));
            assertEquals(1, FluidRuntimeDiagnostics.saltOverdrawn.sum());
        } finally { FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset(); }
    }

    // ---------------- the coke on a heat side's wall (WPK-1) ----------------

    /** {@code graph} with one tag booking: {@code kg} of asphaltenes on the first compound, a DEPOSIT left the stream at the side's pipe. */
    private static PassiveIntervalSolver.Result coke(Rig rig, PassiveNetwork graph, double kg) {
        var base = rig.coordinator.observe(1).lastResult().orElseThrow();
        var axis = MODEL.tagModel(); int t = -1;
        for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals("asphaltenes")) t = k;
        assertTrue(t >= 0, "the network model's axis holds the asphaltenes");
        var amounts = new double[axis.tagCount()][MODEL.componentCount()]; amounts[t][0] = kg;
        var booking = new TagTransport.Boundary(PhysicalFluidTopology.sideIdentity(SIDE), ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT, com.wormzjl.icheme.science.solute.TagSet.of(amounts, MODEL.componentCount()), -1);
        return new PassiveIntervalSolver.Result(graph, base.advancedSeconds(), base.averageMassFlows(), base.acceptedSubsteps(), base.rejectedSubsteps(), base.pumpWorkJoule(), base.boundaries(),
                base.rejectionReasons(), base.endpointModes(), base.endpointHeads(), base.endpointFlows(), base.pipeTransfers(), base.observations(), base.towers(), List.of(booking));
    }

    @Test
    void aWallsCokeIsAFactThatRoundTripsAndAnOlderEntryReadsNone() {
        var rig = salted();
        assertEquals(.06, FoulingLaw.cokeLoad(FoulingLaw.STEP), 1e-15, "0.06 kg/m2 per step");
        assertEquals(2.4, WorldTopologyLedger.IntegrityFacts.MAX_COKE, 1e-12, "2.4 kg/m2 at the cap");
        assertFalse(new WorldTopologyLedger.IntegrityFacts(0, 0, false, 0, .03).isNew(), "coke alone is not new");
        assertThrows(IllegalArgumentException.class, () -> new WorldTopologyLedger.IntegrityFacts(0, 0, false, 0, 2.5));
        assertThrows(IllegalArgumentException.class, () -> new WorldTopologyLedger.IntegrityFacts(0, 0, false, 0, -1e-9));
        assertTrue(rig.integrity.set(SIDE, .1, 2.5e-5, false, 1e-3, .03));
        var facts = rig.ledger.integrity().get(SIDE);
        assertEquals(.03, facts.cokeLoad()); assertEquals(2.5e-5, facts.fouling()); assertEquals(1e-3, facts.saltLoad());
        assertEquals(.03, rig.reload(new Host()).cokeLoad(SIDE), "a load reads it back");
        // The section: written and read; an entry that ends before the coke (WP4d-3's form, on the batch's branch only) is below the baseline and refuses.
        var bytes = FluidFacts.section(f -> new IntegritySection().write(f, rig.ledger.snapshot()));
        var builder = FluidFacts.World.builder();
        FluidFacts.read(bytes, 0, bytes.length, "walls", r -> { new IntegritySection().read(r, builder); return null; });
        assertEquals(facts, builder.build().integrity().get(SIDE), "the entry round trips");
        var older = FluidFacts.section(f -> f.list(List.of(SIDE), (q, id) -> q.count(id).f64(.1).f64(2.5e-5).bool(false).f64(1e-3)));
        var read = FluidFacts.World.builder();
        assertThrows(IllegalArgumentException.class, () -> FluidFacts.read(older, 0, older.length, "older walls", r -> { new IntegritySection().read(r, read); return null; }), "an entry without its coke");
        var only = FluidFacts.section(f -> f.list(List.of(SIDE), (q, id) -> q.count(id).f64(0).f64(0).bool(false).f64(0).f64(.03)));
        var coke = FluidFacts.World.builder();
        FluidFacts.read(only, 0, only.length, "coke walls", r -> { new IntegritySection().read(r, coke); return null; });
        assertEquals(.03, coke.build().integrity().get(SIDE).cokeLoad(), "an entry of coke alone");
    }

    @Test
    void theCokeJoinsTheLevel() {
        var rig = salted();
        assertEquals(2.5e-5, FoulingLaw.cokeResistance(.03), 1e-18);
        rig.integrity.set(SIDE, 0, 2.5e-5, false, 0, .03);
        assertEquals(5e-5, rig.integrity.fouling(SIDE), 1e-18, "scale + coke / (k_d rho_d)");
        assertEquals(1, rig.integrity.foulingLevel(SIDE), "half a step of scale and half of coke");
        assertEquals(List.of(SIDE), rig.host.restated, "one restate at the step");
        rig.integrity.set(SIDE, 0, 2.5e-5, false, 3.825e-3, .03);
        assertEquals(7.5e-5, rig.integrity.fouling(SIDE), 1e-15, "with half a step of salt");
        rig.integrity.set(SIDE, 0, 0, false, 0, 0);
        assertEquals(0, rig.integrity.fouling(SIDE)); assertEquals(0, rig.integrity.saltLoad(SIDE)); assertEquals(0, rig.integrity.cokeLoad(SIDE));
        rig.integrity.flush();
        assertNull(rig.ledger.integrity().get(SIDE), "a clean wall carries no entry");
    }

    /** WPK-1: the tag path's coke is the kilograms the slices booked over the clean wall, through a level step, to 1e-12. */
    @Test
    void theBookedCokeIsPerSquareMetreOfTheCleanWallThroughALevelStep() {
        var rig = salted();
        rig.integrity.booksCoke(id -> true);
        var clean = rig.coordinator.observe(1).graph();
        double area = Integrity.cleanWall(rig.ledger.active().get(SIDE)), slice = .015 * area, sum = 0;
        var pipes = new ArrayList<>(clean.pipes()); int e = -1;
        for (int k = 0; k < pipes.size(); k++) if (pipes.get(k).id() == PhysicalFluidTopology.sideIdentity(SIDE)) e = k;
        var p = pipes.get(e);
        pipes.set(e, new PassiveNetwork.Pipe(p.id(), p.first(), p.second(), HeatSides.tubePassage(1, 6).narrowed(FoulingLaw.thickness(FoulingLaw.STEP))));
        var narrowed = new PassiveNetwork(clean.reservoirs(), pipes);
        double compiled = SurfaceCoking.wall(narrowed.pipes().get(e));
        for (int k = 0; k < 6; k++) {
            rig.epoch[0] += 100;
            rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], coke(rig, rig.integrity.foulingLevel(SIDE) == 0 ? clean : narrowed, slice));
            sum += slice;
            rig.cadence(1);
        }
        double wall = rig.integrity.cokeLoad(SIDE) * area;
        System.out.printf(Locale.ROOT, "WPK1_SLICES 6 slices of %.9e kg: wall %.9e kg on %.6f m2 clean (%.6f m2 compiled at level 1); load %.9e kg/m2, level %d%n",
                slice, wall, area, compiled, rig.integrity.cokeLoad(SIDE), rig.integrity.foulingLevel(SIDE));
        assertTrue(compiled < area * (1 - 1e-6), "the compiled wall changed with the step");
        assertEquals(1, rig.integrity.foulingLevel(SIDE), "0.09 kg/m2 is one step");
        assertEquals(sum, wall, 1e-12 * sum, "the wall holds the booked kilograms");
        assertEquals(List.of(SIDE), rig.host.restated, "the cadence restated the side at the step");
    }

    @Test
    void aWallAtItsCapTakesNoMoreCokeAndTheRestIsCounted() {
        var rig = salted();
        rig.integrity.booksCoke(id -> true);
        FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true;
        try {
            double area = Integrity.cleanWall(rig.ledger.active().get(SIDE));
            assertTrue(rig.integrity.set(SIDE, 0, 1e-3, false, 0, 0));
            rig.epoch[0] += 100;
            rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], coke(rig, rig.coordinator.observe(1).graph(), 2 * area));
            double cap = FoulingLaw.cokeLoad(FoulingLaw.CAP - 1e-3);
            assertEquals(1.2, cap, 1e-12);
            assertEquals(cap, rig.integrity.cokeLoad(SIDE), 1e-12, "2.4 kg/m2 less the scale's share");
            assertEquals(FoulingLaw.CAP, rig.integrity.fouling(SIDE), 1e-15);
            assertEquals(.8 * area, rig.integrity.cokeOverCapKg(), 1e-9 * area, "the excess counted");
            rig.epoch[0] += 100;
            rig.integrity.booked(1, rig.epoch[0] - 100, rig.epoch[0], coke(rig, rig.coordinator.observe(1).graph(), .1 * area));
            assertEquals(cap, rig.integrity.cokeLoad(SIDE), 1e-12, "no more at the cap");
            System.out.printf(Locale.ROOT, "WPK1_CAP wall %.6f m2: coke %.9e kg/m2 (cap %.9e), over the cap %.9e kg in %d events%n", area, rig.integrity.cokeLoad(SIDE), cap, rig.integrity.cokeOverCapKg(), FluidRuntimeDiagnostics.cokeOverCap.sum());
            assertEquals(.9 * area, rig.integrity.cokeOverCapKg(), 1e-9 * area);
            assertEquals(2, FluidRuntimeDiagnostics.cokeOverCap.sum());
            rig.integrity.flush();
            assertEquals(cap, rig.ledger.integrity().get(SIDE).cokeLoad(), 1e-12, "the fact holds the capped load");
        } finally { FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset(); }
    }

    // ---------------- the colder end, acid chloride and corrosion under the salt (WP5) ----------------

    private static final FluidThermodynamics ACID = FluidTestSupport.model(EventPathWorld.CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenChloride", "Ammonia"));

    /** {@code ACID}'s state at {@code kelvin} and 2 bar of nitrogen, water, hydrogen chloride and ammonia, mol. */
    private static FluidThermodynamics.State acid(double kelvin, double n2, double water, double hcl, double nh3) {
        var names = ACID.components();
        var n = new double[ACID.componentCount()];
        n[names.indexOf("Nitrogen")] = n2; n[n.length - 1] = water; n[names.indexOf("HydrogenChloride")] = hcl; n[names.indexOf("Ammonia")] = nh3;
        return ACID.flashTP(kelvin, 2e5, n, () -> {
        });
    }

    /** A condenser's tube side between {@code hot} (its inlet) and {@code cold} (its outlet), of {@code metal}, flowing; evaluated once. */
    private static Rig condenser(FluidThermodynamics.State hot, FluidThermodynamics.State cold, Metallurgy metal, double saltLoad) {
        return condenser(hot, cold, metal, saltLoad, ACID);
    }

    private static Rig condenser(FluidThermodynamics.State hot, FluidThermodynamics.State cold, Metallurgy metal, double saltLoad, FluidThermodynamics model) {
        var side = side();
        side = new WorldTopologyLedger.Registration(side.device(), side.spec().withMetallurgy(metal), side.revision());
        // The waters as the engine reads them with an interval; the walls read those numbers.
        java.util.function.UnaryOperator<PassiveNetwork.Reservoir> read = n -> n.withPH(com.wormzjl.icheme.science.fluid.network.WaterReadings.of(n, model));
        var nodes = List.of(new PassiveNetwork.Reservoir(VESSEL, 0, nitrogen(101325)), read.apply(new PassiveNetwork.Reservoir(SUPPLY, 0, hot)), read.apply(new PassiveNetwork.Reservoir(DRAIN, 0, cold)));
        var pipes = List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 1, 2, HeatSides.tubePassage(1, 6)));
        var rig = new Rig(1, List.of(side), new PassiveNetwork(nodes, pipes), new double[]{1}, model);
        rig.integrity.salts(RECORDS);
        if (saltLoad > 0) rig.integrity.set(SIDE, 0, 0, false, saltLoad);
        rig.epoch[0] = 1;
        rig.booked();
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = true;
        rig.cadence(MachineHealth.CADENCE);
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = false;
        assertEquals(0, com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.waterReadings.sum(), "a wall reads its nodes' numbers");
        return rig;
    }

    /** M12 at {@code state}: the brief's law on its total acid and base and its aqueous water, read here by hand; the pH on the hydrogen ion's activity (extended Debye-Hückel at 38 °C, 9 angstrom). */
    private static double acidChloride(FluidThermodynamics.State s) {
        var names = ACID.components();
        int hcl = names.indexOf("HydrogenChloride"), nh3 = names.indexOf("Ammonia"), w = ACID.componentCount() - 1;
        double a = s.vaporAmountsView()[hcl] + s.liquidAmountsView()[hcl] + s.aqueousAmountsView()[hcl];
        double b = s.vaporAmountsView()[nh3] + s.liquidAmountsView()[nh3] + s.aqueousAmountsView()[nh3];
        double kg = s.aqueousAmountsView()[w] * ACID.molecularWeights()[w];
        double base = Math.min(b, Math.max(0, a)), c = (a - base) / kg, ph = -Math.log10((c + Math.sqrt(c * c + 4e-14 * Math.exp(6710 * (1 / 298.15 - 1 / s.temperature())))) / 2);
        double root = Math.sqrt(a / kg);
        ph += .522 * root / (1 + .331 * 9 * root);
        System.out.printf(Locale.ROOT, "WP5_COLD %.2f K: %.4e mol acid, %.4e mol base, %.4f kg water, pH %.3f%n", s.temperature(), a, b, kg, ph);
        if (!(ph <= 5.5)) return 0;
        return Math.min(25, 2.5 * Math.pow(10, -.35 * (ph - 2.25))) * Math.pow(2, (Math.min(s.temperature(), 366) - 311) / 55);
    }

    @Test
    void aCondensersWetColdEndGivesTheAcidChlorideItsDryHotEndDoesNot() {
        // Hot inlet: nitrogen with a little water and acid, dry at 120 C; cold outlet: 2 mol of nitrogen over 55.5 mol of water
        // (1 kg) holding 0.0128 mol of hydrogen chloride, about pH 1.9, at 38 C.
        var hot = acid(393.15, 10, .5, .01, 0);
        var cold = acid(311.15, 2, 55.51, .0128, 0);
        assertFalse(FluidThermodynamics.holdsPhase(hot, FluidThermodynamics.AQUEOUS), "the inlet is dry");
        assertTrue(FluidThermodynamics.holdsPhase(cold, FluidThermodynamics.AQUEOUS), "the outlet is wet");
        double expected = acidChloride(cold);
        assertTrue(expected > 3 && expected < 4, "about 3.3 mm/y at pH 1.9 and 38 C: " + expected);
        var rig = condenser(hot, cold, Metallurgy.CARBON_STEEL, 0);
        var wall = rig.integrity.wall(SIDE);
        System.out.printf(Locale.ROOT, "WP5_CONDENSER carbon steel %s %.6f mm/y (by hand %.6f)%n", wall.mechanism(), wall.rate(), expected);
        assertEquals(Mechanism.ACID_CHLORIDE, wall.mechanism());
        assertEquals(3.228458, wall.rate(), 1e-6 * expected, "M12 on the colder end");
        assertEquals(expected, wall.rate(), 2e-3 * expected, "by hand, without the activity of the ions beyond Debye and Hückel's");
        // Before WP5 the side read its hotter end only: dry, nothing wet acts there.
        assertEquals(0, CorrosionLaw.inside(Metallurgy.CARBON_STEEL, digestOf(rig, hot)).rate(), "the hot end alone gives nothing");
        // A nickel alloy wall: 0.02 of it.
        var nickel = condenser(hot, cold, Metallurgy.NICKEL_ALLOY, 0).integrity.wall(SIDE);
        assertEquals(Mechanism.ACID_CHLORIDE, nickel.mechanism());
        assertEquals(.02 * 3.228458, nickel.rate(), 1e-6 * .02 * expected);
        // Ammonia above the acid: the water is not acid, no M12.
        var neutral = acid(311.15, 2, 55.51, .0128, .02);
        assertEquals(0, acidChloride(neutral));
        var none = condenser(hot, neutral, Metallurgy.CARBON_STEEL, 0).integrity.wall(SIDE);
        assertNotEquals(Mechanism.ACID_CHLORIDE, none.mechanism(), "ammonia above the acid: no M12");
    }

    @Test
    void aSaltedWallCorrodesUnderItsSaltInSteamOnly() {
        // Steam at the cold end: water over nitrogen, no acid; the salt load 1e-3 kg/m2.
        var hot = acid(393.15, 10, .5, 0, 0);
        var cold = acid(311.15, 2, 55.51, 0, 0);
        assertTrue(cold.vaporAmountsView()[ACID.componentCount() - 1] > 0, "water in the colder end's vapour");
        var salted = condenser(hot, cold, Metallurgy.CARBON_STEEL, 1e-3).integrity.wall(SIDE);
        System.out.printf(Locale.ROOT, "WP5_UNDER_SALT %s %.6f mm/y%n", salted.mechanism(), salted.rate());
        assertEquals(Mechanism.SALT_DEPOSIT, salted.mechanism());
        assertEquals(2.5, salted.rate(), 1e-12);
        assertEquals(.05, condenser(hot, cold, Metallurgy.NICKEL_ALLOY, 1e-3).integrity.wall(SIDE).rate(), 1e-12, "0.02 on nickel alloy");
        assertEquals(0, condenser(hot, cold, Metallurgy.CARBON_STEEL, 0).integrity.wall(SIDE).rate(), "no salt: nothing");
        // The same salt with no water anywhere: no steam, none.
        var dryHot = acid(393.15, 10, 0, 0, 0);
        var dryCold = acid(311.15, 2, 0, 0, 0);
        var dry = condenser(dryHot, dryCold, Metallurgy.CARBON_STEEL, 1e-3).integrity.wall(SIDE);
        assertEquals(0, dry.rate(), "dry of steam: no M13");
        assertNull(dry.mechanism());
    }

    /** {@code state}'s digest as the walls build it on {@code rig}'s list (no ions). */
    private static com.wormzjl.icheme.science.integrity.CorrosionDigest digestOf(Rig rig, FluidThermodynamics.State s) {
        var standard = rig.host.standard(ACID.components());
        var total = new double[s.componentCount()];
        for (int c = 0; c < total.length; c++) total[c] = s.vaporAmountsView()[c] + s.liquidAmountsView()[c] + s.aqueousAmountsView()[c];
        return standard.digest(total, s.temperature(), s.pressure(), s.liquidAmountsView(), s.aqueousAmountsView());
    }

    // ---------------- coke fines in a side's solid share (WP5) ----------------

    private static final FluidThermodynamics RESIDUE = FluidTestSupport.model(EventPathWorld.CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc11"));

    @Test
    void cokeFinesInTheOilCountInASidesSolidShare() {
        // A residue at 480 K (below sulfidation's and naphthenic acid's onsets) with 1 g of fines per kg of oil, at 2 m/s.
        int pc11 = RESIDUE.components().indexOf("crude_pc11"), n = RESIDUE.componentCount();
        var moles = new double[n]; moles[pc11] = 10;
        var state = RESIDUE.flashTP(480, 10e5, moles, () -> {
        });
        var plain = new PassiveNetwork.Reservoir(SUPPLY, 0, state);
        var axis = RESIDUE.tagModel(); int fines = -1;
        for (int t = 0; t < axis.tagCount(); t++) if (axis.tags().get(t).id().equals("coke_fines")) fines = t;
        assertTrue(fines >= 0, "the refinery axis holds coke_fines");
        var held = plain.inventory().moles();
        var kg = axis.defaults(held).kg();
        kg[fines][pc11] = 1e-3 * held[pc11] * RESIDUE.molecularWeights()[pc11];
        var hot = new PassiveNetwork.Reservoir(SUPPLY, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(kg, n)));
        var cold = new PassiveNetwork.Reservoir(DRAIN, 0, RESIDUE.flashTP(470, 10e5, moles, () -> {
        }));
        var passage = HeatSides.tubePassage(1, 6);
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, cold.state()), hot, cold),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 1, 2, passage)));
        double density = RESIDUE.liquidDensity(state), flow = density * passage.area() * 2;
        double carried = 5 * flow, oilMoles = carried / RESIDUE.molecularWeights()[pc11];
        var phases = new double[3][n]; phases[0][pc11] = oilMoles;
        var moved = new PipeTransfer(PhysicalFluidTopology.sideIdentity(SIDE), new PipeTransfer.Stream(carried, phases, new double[3]), new PipeTransfer.Stream(0, new double[3][n], new double[3]));
        var row = new PassiveStepSolver.PipeObservation(PhysicalFluidTopology.sideIdentity(SIDE), 10e5, 10e5, 0, 0, density, 480, true, List.of(1.0), List.of(0.0), flow, density, List.of(),
                Double.NaN, false, Double.NaN, Double.NaN, Double.NaN, 0, PassiveStepSolver.PipeObservation.Cavitation.NONE, Double.NaN);
        var result = new PassiveIntervalSolver.Result(graph, 5, new double[]{flow}, 1, 0, 0, List.of(), Map.of(), List.of(FlowControl.Mode.PASSIVE), new double[1], new double[]{flow},
                List.of(moved), List.of(row), Map.of());
        var rig = new Rig(1, List.of(side()), graph, new double[]{flow}, RESIDUE);
        rig.epoch[0] = 1;
        rig.integrity.booked(1, 0, 1, result);
        rig.cadence(MachineHealth.CADENCE);
        double share = 1e-3, erosion = com.wormzjl.icheme.science.integrity.ErosionLaw.wall(Metallurgy.CARBON_STEEL, share, 2);
        var wall = rig.integrity.wall(SIDE);
        System.out.printf(Locale.ROOT, "WP5_FINES share %.4e, erosion %.6e mm/y at 2 m/s (wall %s %.6e), particulate asymptote %.4e m2K/W%n",
                share, erosion, wall.mechanism(), wall.rate(), FoulingLaw.asymptote(new com.wormzjl.icheme.science.integrity.CorrosionDigest(480, false, true, 0, 0, 0, 0, 0, 0, 0, 0), share, 0, false, 480));
        assertEquals(Mechanism.EROSION, wall.mechanism(), "the fines erode the wall");
        assertEquals(erosion, wall.rate(), 1e-9 * erosion, "1 g/kg at 2 m/s");
        // Without the fines the share is today's: none.
        kg[fines][pc11] = 0;
        var clean = new PassiveNetwork.Reservoir(SUPPLY, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(kg, n)));
        var cleanGraph = new PassiveNetwork(List.of(graph.reservoirs().get(0), clean, cold), graph.pipes());
        var none = new Rig(1, List.of(side()), cleanGraph, new double[]{flow}, RESIDUE);
        none.epoch[0] = 1;
        none.integrity.booked(1, 0, 1, new PassiveIntervalSolver.Result(cleanGraph, 5, new double[]{flow}, 1, 0, 0, List.of(), Map.of(), List.of(FlowControl.Mode.PASSIVE), new double[1], new double[]{flow},
                List.of(moved), List.of(row), Map.of()));
        none.cadence(MachineHealth.CADENCE);
        assertEquals(0, none.integrity.wall(SIDE).rate(), "no fines: no erosion");
    }

    private static final long RADIANT = 5, CONVECTION = 6;

    /** A fired heater's coil {@code id} of side {@code side}, partnered with {@code partner} as placeUnit pairs them. */
    private static WorldTopologyLedger.Registration coil(long id, HeatSides.Side side, long partner) {
        int x = -60 - 10 * (int) (id - RADIANT);
        var device = PhysicalFluidTopology.Device.builder(id, at(x), TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, HeatSides.tubePassage(1, 6), new FlowControl.Passive())
                .ports(List.of(port(x, PhysicalFluidTopology.ConnectionRole.INLET), port(x + 2, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                .heat(new HeatUnit(HeatSides.Unit.FIRED_HEATER, side, 100, partner)).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0);
    }

    /** A fired heater's two coils and nothing that solves. */
    private static Rig heater() {
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(SUPPLY, 0, water(2e5), PassiveNetwork.NodeKind.GENERATOR)), List.of());
        return new Rig(1, List.of(coil(RADIANT, HeatSides.Side.RADIANT, CONVECTION), coil(CONVECTION, HeatSides.Side.CONVECTION, RADIANT)), graph, new double[0]);
    }

    /**
     * A fired heater has one wall (owner, 2026-11-29: "Single corrosion entity for furnace"): its radiant coil's record holds
     * it and wears at the faster coil's rate, with that coil's mechanism; both coils read it, say its words, fail together
     * when it is through and are renewed by a repair that names either; the convection coil keeps its own deposit and saves
     * no loss, and a world saved with a convection coil's own loss loads with the larger of the two as the heater's.
     */
    @Test
    void aFiredHeatersTwoCoilsShareOneWall() {
        var rig = heater();
        rig.integrity.rate(RADIANT, 1, Mechanism.SALT_DEPOSIT);
        rig.integrity.rate(CONVECTION, 3, Mechanism.AERATED_WATER);
        rig.cadence(100);
        double loss = 3 * 5.0 / (500 * 3600);
        for (long id : new long[]{RADIANT, CONVECTION}) {
            var wall = rig.integrity.wall(id);
            assertEquals(loss, wall.loss(), 1e-15, "the faster coil's rate, read from " + id);
            assertEquals(3, wall.rate(), 1e-12);
            assertEquals(Mechanism.AERATED_WATER, wall.mechanism());
        }
        assertEquals(loss, rig.ledger.integrity().get(RADIANT).wallLoss(), 1e-18, "the radiant coil's record holds the wall");
        assertNull(rig.ledger.integrity().get(CONVECTION), "the convection coil saves no loss of its own");

        double through = Metallurgy.CARBON_STEEL.allowance();
        rig.integrity.set(CONVECTION, through, 2e-4, false);
        assertEquals(through, rig.integrity.wall(RADIANT).loss(), 1e-12, "a loss set on either coil is the heater's");
        assertEquals(2e-4, rig.ledger.integrity().get(CONVECTION).fouling(), 1e-12, "the convection coil keeps its own deposit");
        assertEquals(0, rig.ledger.integrity().get(CONVECTION).wallLoss());
        assertEquals("LEAKING: tube leak", rig.integrity.status(RADIANT));
        assertEquals("LEAKING: tube leak", rig.integrity.status(CONVECTION));
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(RADIANT, CONVECTION), rig.host.closed, "both coils close with the one wall");
        assertEquals(List.of(RADIANT, CONVECTION), rig.host.released);
        rig.cadence(MachineHealth.CADENCE);
        assertEquals(List.of(RADIANT, CONVECTION), rig.host.closed, "once");

        assertEquals(Integrity.Outcome.REPAIRED, rig.repair(CONVECTION));
        assertEquals(0, rig.integrity.wall(RADIANT).loss(), "a repair naming the convection coil renews the heater's wall");

        rig.ledger.integrity(Map.of(RADIANT, new WorldTopologyLedger.IntegrityFacts(.2, 0, false, 0, 0),
                CONVECTION, new WorldTopologyLedger.IntegrityFacts(.5, 1e-4, false, 0, 0)));
        var again = rig.reload(new Host());
        assertEquals(.5, again.wall(RADIANT).loss(), 1e-12, "the larger loss is the heater's");
        assertEquals(.5, again.wall(CONVECTION).loss(), 1e-12);
        assertEquals(0, again.facts().get(CONVECTION).wallLoss());
        assertEquals(1e-4, again.facts().get(CONVECTION).fouling(), 1e-12);
    }

    // ---------------- the loaded amine (batch 2026-12-25-amine-absorption, L1) ----------------

    /** A rich solvent of 30 wt% monoethanolamine at a loading of 0.45 in an exchanger and in a vessel at 110 C: carbon steel thins at the law's rate, stainless steel at 0.005. */
    @Test
    void aRichSolventThinsCarbonSteelAtTheLawsRateAndStainlessBarely() {
        var solvent = FluidTestSupport.networkModel().on(List.of("Monoethanolamine", "CarbonDioxide", "HydrogenSulfide", "MonoethanolamineCarbonDioxide", "MonoethanolamineHydrogenSulfide", "Nitrogen"));
        var axis = solvent.components();
        var service = com.wormzjl.icheme.science.plant.column.WaterTrays.on(axis);
        var n = new double[solvent.componentCount()];
        n[axis.indexOf("Monoethanolamine")] = 30 / .061083; n[axis.indexOf("CarbonDioxide")] = .45 * 30 / .061083; n[n.length - 1] = 70 / .0180153;
        java.util.function.DoubleFunction<FluidThermodynamics.State> at = kelvin -> solvent.flashTP(kelvin, 8e5, service.network(n, kelvin, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER), () -> {
        });
        var hot = at.apply(383.15);
        double expected = .225 * .45 / .4 * Math.exp(-3190 * (1 / 383.15 - 1 / 333.15));
        for (var metal : List.of(Metallurgy.CARBON_STEEL, Metallurgy.STAINLESS_STEEL)) {
            var rig = condenser(hot, at.apply(333.15), metal, 0, solvent);
            var wall = rig.integrity.wall(SIDE);
            double rate = metal == Metallurgy.CARBON_STEEL ? expected : .005;
            System.out.printf(Locale.ROOT, "L1_WALL %s %s %.5f mm/y (law %.5f)%n", metal, wall.mechanism(), wall.rate(), rate);
            assertEquals(Mechanism.LOADED_AMINE, wall.mechanism());
            assertEquals(rate, wall.rate(), .01 * rate);
            // The loss over a span is the rate's share of a corrosion year.
            double before = rig.integrity.wall(SIDE).loss();
            rig.cadence(MachineHealth.CADENCE);
            assertEquals(wall.rate() * MachineHealth.CADENCE / 20. / (500 * 3600), rig.integrity.wall(SIDE).loss() - before, 1e-12);
        }
    }
}
