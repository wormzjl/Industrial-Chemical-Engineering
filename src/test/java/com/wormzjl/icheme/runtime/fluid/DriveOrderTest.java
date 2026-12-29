package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import com.wormzjl.icheme.science.machine.ElectricStore;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import com.wormzjl.icheme.science.machine.SteamTurbine;
import java.util.*;
import java.util.function.LongFunction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A controller's order to a shaft unit (control system brief 8, step 2): a slice input over the unit's own settings, read
 * through {@code ShaftTrains.settings} at the step, the driver, the generators, the dispatch plans and the view. With no
 * order every train steps as today (the existing shaft tests are the proof). An order is never saved: the unit's own
 * settings stay, and act again when the order goes.
 */
class DriveOrderTest {
    private static final PipeResistance.Geometry FAT = new PipeResistance.Geometry(1, .1, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final CentrifugalPump PUMP = new CentrifugalPump(.01, 50, .7);
    private static final ShaftTrain.Trip NONE = ShaftTrain.Trip.NONE;
    private final FluidThermodynamics model = FluidTestSupport.networkModel();

    private FluidThermodynamics.State water(double pressure) {
        var n = new double[model.componentCount()];
        n[n.length - 1] = 1;
        return model.flashTP(298.15, pressure, n, () -> {
        });
    }

    private static PhysicalFluidTopology.Position cell(int x) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0);
    }

    /** The islands' coordinator with an inline solver (as ShaftCouplingTest's). */
    private static final class Rig {
        final long[] epoch = {0};
        final Map<Long, IslandCoordinator.Attempt> attempts = new LinkedHashMap<>();
        final Map<Long, ProcessSolveJobs.FluidIslandCommand> commands = new HashMap<>();
        final IslandCoordinator coordinator;
        long requests;

        Rig() {
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() {
                    return 64 - attempts.size();
                }

                public long nextRequestId() {
                    return ++requests;
                }

                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) {
                    attempts.put(attempt.slice().requestId(), attempt);
                    commands.put(attempt.slice().requestId(), command);
                    return true;
                }

                public void cancel(long request) {
                    throw new AssertionError("no deadlines here");
                }
            }, changed -> {
            }, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()), () -> epoch[0]);
        }

        void run(double seconds) {
            long ticks = Math.round(seconds * 20);
            for (long i = 0; i < ticks; i++) {
                epoch[0]++;
                coordinator.tick();
                while (!attempts.isEmpty()) {
                    for (long request : List.copyOf(attempts.keySet())) {
                        var attempt = attempts.remove(request);
                        var command = commands.remove(request);
                        coordinator.completed(attempt, Optional.of((ProcessSolveJobs.FluidIslandSolveResult) command.solve(FluidTestSupport.NEVER)));
                    }
                    coordinator.pump();
                }
            }
        }
    }

    /** A host whose order is {@code order[0]} for unit {@code unit}, linking the motor to the casing's fluid device 1. */
    private static ShaftTrains.Host host(long unit, DriveOrder[] order) {
        return new ShaftTrains.Host() {
            public void edit(long device, FlowControl.ControlValve control) {
            }

            public UUID speedSensor(long turbine) {
                return null;
            }

            public void resize(PhysicalFluidTopology.Position shaft, int pixels) {
            }

            public Set<Long> linked(long motor) {
                return Set.of(1L);
            }

            public DriveOrder order(long id) {
                return id == unit ? order[0] : null;
            }
        };
    }

    /** An 11 kW variable motor at 2950 rpm with {@code own} settings, a shaft and a pump casing on fluid device 1. */
    private record Pump(Rig rig, ShaftTrains trains, WorldTopologyLedger ledger, long motor, DriveOrder[] order) {}

    private Pump pump(ShaftUnit.Settings own, double setFlow) {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        var pump = pumpTrain(rig, ledger, own, device -> device == 1 ? 1L : null);
        var supply = water(101325);
        double rho = supply.mass() / supply.volume(), rise = PUMP.rise(.008, .8, rho, supply.pressure(), 1.4);
        var line = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, supply, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, water(101325 + rise), PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, FAT, new FlowControl.Machine(PUMP, 0, true, setFlow, 0))));
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        return pump;
    }

    private Pump pumpTrain(Rig rig, WorldTopologyLedger ledger, ShaftUnit.Settings own, LongFunction<Long> islandOf) {
        long first = ledger.reserve(3);
        ledger.shaft(new ShaftUnit(first, ShaftNetwork.Kind.MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                11e3, 2950, 2, MachineDuty.Drive.VARIABLE, own, NONE, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        ledger.shaft(new ShaftUnit(first + 2, ShaftNetwork.Kind.CASING, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 1,
                0, 2950, 0, MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, NONE, null));
        var trains = new ShaftTrains(ledger, islandOf, rig.coordinator);
        rig.coordinator.shafts(trains);
        var order = new DriveOrder[1];
        trains.host(host(first, order));
        return new Pump(rig, trains, ledger, first, order);
    }

    @Test
    void aHeldPumpStartsAndItsMotorHoldsRatedHeadAsFlowChanges() {
        var rig = new Rig();
        var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
        var casing = PhysicalFluidTopology.Device.builder(1, cell(2), TopologyCompiler.Kind.PIPE, PhysicalFluidTopology.Direction.EAST,
                FAT, new FlowControl.Machine(PUMP, 0, true, 0, 0)).build();
        var registered = new WorldTopologyLedger.Registration(casing, EventPathWorld.nitrogen(), 0);
        var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 2, Map.of(1L, registered), List.of(),
                empty.constructed(), empty.destroyed(), empty.basis()));
        var head = new ShaftUnit.Settings(true, ShaftTrain.Mode.REGULATE_HEAD, 0, 0, 0);
        var pump = pumpTrain(rig, ledger, head, device -> null);
        var motor = pump.motor();
        pump.trains().decide();
        var start = pump.trains().view(motor);
        assertEquals(PUMP.ratedHead(), PUMP.head(0, start.speed() / 2950), 1e-8, "starts from the shutoff curve");

        rig.epoch[0]++;
        assertTrue(pump.trains().held(1, 1000, PUMP.ratedFlow()));
        var loaded = pump.trains().view(motor);
        assertEquals(2950, loaded.speed(), 1e-8, "rated flow needs rated speed");
        assertEquals(1000, loaded.demand(), 1e-8, "the column still books its shaft load");

        rig.epoch[0]++;
        double halfFlow = PUMP.ratedFlow() / 2;
        assertTrue(pump.trains().held(1, 500, halfFlow));
        var reduced = pump.trains().view(motor);
        assertTrue(reduced.speed() < loaded.speed());
        assertEquals(PUMP.ratedHead(), PUMP.head(halfFlow, reduced.speed() / 2950), 1e-8);
        assertTrue(rig.attempts.isEmpty(), "held pump control needs no fluid solve");
    }

    /** Sets the order and marks the train fresh, as {@code FluidWorldAuthority.controlInputsChanged} does. */
    private static void order(Pump p, DriveOrder order) {
        p.order[0] = order;
        p.trains.fresh(p.motor);
    }

    @Test
    void aSpeedOrderWinsOverTheSetPointAndTheSetPointActsAgainWhenItGoes() {
        var own = ShaftUnit.Settings.DEFAULT;
        var p = pump(own, 0);
        p.rig.run(30);
        assertEquals(2950, p.trains.view(p.motor).speed(), 1e-9, "its own set speed: the design speed");
        order(p, new DriveOrder(null, ShaftTrain.Mode.SPEED, 2000));
        p.rig.run(30);
        assertEquals(2000, p.trains.view(p.motor).speed(), 1e-9, "the order's speed, rpm");
        assertEquals(own, p.ledger.shaft(p.motor).settings(), "an order is never saved");
        assertEquals(own, p.trains.view(p.motor).settings(), "the page shows the unit's own settings");
        order(p, new DriveOrder(null, ShaftTrain.Mode.SPEED, 100));
        p.rig.run(30);
        assertEquals(2950 * com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED, p.trains.view(p.motor).speed(), 1e-9, "clamped as a regulated speed: its lowest");
        order(p, new DriveOrder(null, ShaftTrain.Mode.SPEED, 9000));
        p.rig.run(30);
        double top = p.trains.view(p.motor).speed();
        assertTrue(top > 2950 && top <= com.wormzjl.icheme.science.machine.Motor.MAXIMUM_RPM, "at most a motor's top, its power permitting: " + top);
        order(p, null);
        p.rig.run(30);
        assertEquals(2950, p.trains.view(p.motor).speed(), 1e-9, "the order gone, its own set speed acts again");
    }

    /**
     * Its run proves that a loop on a sensor between a pump and its check valve settles while the header behind stands over what the pump gives: its order is the machine's discharge pressure and what its
     * sensor lacks of the set ({@code HoldLaws.drivePressure}), and the two read one side of the valve. With the header's pressure for the machine's the order would swing about the set and never settle.
     */
    @Test
    void aPressureLoopOnAPumpBeforeItsShutCheckValveSettles() {
        var rig = new Rig();
        var p = pumpTrain(rig, new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG)), ShaftUnit.Settings.DEFAULT, device -> device == 1 ? 1L : null);
        double set = 101325 + 3e5, header = 101325 + 1.2e6;
        // The check valve's node: neither line beside it may flow back.
        var bulk = PassiveNetwork.PhasePort.BULK;
        var line = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, water(101325), PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, water(101325), PassiveNetwork.NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, water(header), PassiveNetwork.NodeKind.GENERATOR)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(FAT), new FlowControl.Machine(PUMP, 0, true, 0, 0), 0, null, bulk, bulk, 2),
                        new PassiveNetwork.Pipe(11, 1, 2, List.of(FAT), new FlowControl.Passive(), 0, null, bulk, bulk, 2)));
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        rig.run(30);
        double read = Double.NaN;
        for (int i = 0; i < 12; i++) {
            read = between(p);
            order(p, new DriveOrder(null, ShaftTrain.Mode.REGULATE_PRESSURE, Math.max(1, p.trains.machine(p.motor).pressure() + set - read)));
            rig.run(15);
            if (i > 8) assertEquals(set, between(p), .01 * set, "the pump at the set, cadence " + i);
        }
        assertEquals(p.trains.machine(p.motor).pressure(), between(p), 1, "the machine and the sensor on one side of the valve");
    }

    /** What a sensor halfway along the pump's line reads, Pa. */
    private static double between(Pump p) {
        return p.rig.coordinator.lastResult(1).orElseThrow().observations().stream().filter(row -> row.pipe() == 10).findFirst().orElseThrow().pressure(.5, 0);
    }

    @Test
    void runZeroStopsAMotorAndTheSetRunActsAgainWhenItGoes() {
        var p = pump(ShaftUnit.Settings.DEFAULT, 0);
        p.rig.run(30);
        assertTrue(p.trains.view(p.motor).speed() > 0);
        order(p, new DriveOrder(false, null, Double.NaN));
        p.rig.run(30);
        assertEquals(0, p.trains.view(p.motor).speed(), "run 0 stops it");
        assertTrue(p.ledger.shaft(p.motor).settings().running(), "its own run stays");
        order(p, null);
        p.rig.run(30);
        assertEquals(2950, p.trains.view(p.motor).speed(), 1e-9, "the order gone, it runs again");
    }

    @Test
    void runZeroShutsATurbinesGovernorAtDispatch() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        var trains = new ShaftTrains(ledger, device -> null, rig.coordinator);
        var kind = ShaftNetwork.Kind.STEAM_TURBINE;
        trains.queue(new ShaftTrains.Put(cell(0), kind, id -> new ShaftUnit(id, kind, cell(0), 0,
                List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 1, 1e6, 6000, 0, MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, NONE, null)));
        trains.apply();
        long turbine = trains.unitAt(cell(0)).id();
        var order = new DriveOrder[1];
        trains.host(host(turbine, order));
        var supply = water(101325);
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, supply, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, water(101325), PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, FAT, new FlowControl.Turbine(SteamTurbine.rated(1e6)))));
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        double open = trains.plans(1, graph).get(1L).value();
        assertTrue(open > 0, "armed: admission open");
        // A changed order marks the train fresh; its step at the next decision point publishes the governor's target.
        order[0] = new DriveOrder(false, null, Double.NaN);
        rig.epoch[0]++;
        trains.fresh(turbine);
        trains.decide();
        assertEquals(0, trains.plans(1, graph).get(1L).value(), "run 0 shuts the governor at dispatch");
        assertTrue(ledger.shaft(turbine).settings().running(), "its own run stays");
        order[0] = null;
        rig.epoch[0]++;
        trains.fresh(turbine);
        trains.decide();
        assertTrue(trains.plans(1, graph).get(1L).value() > 0, "the order gone, admission opens again");
    }

    @Test
    void aFlowOrderGivesTheSpeedTheSameSetFlowGave() {
        // A: the casing's own set flow, the motor regulating flow. B: another set flow, the motor in speed mode, and an order of
        // A's set flow: the same speeds, double for double (one inversion of the curve: Duty.flowShare).
        var a = pump(new ShaftUnit.Settings(true, ShaftTrain.Mode.REGULATE_FLOW, 0, 0, 0), .006);
        var b = pump(ShaftUnit.Settings.DEFAULT, .004);
        order(b, new DriveOrder(null, ShaftTrain.Mode.REGULATE_FLOW, .006));
        for (int i = 0; i < 8; i++) {
            a.rig.run(15);
            b.rig.run(15);
            assertEquals(a.trains.view(a.motor).speed(), b.trains.view(b.motor).speed(), 0, "at " + 15 * (i + 1) + " s");
        }
        var status = b.trains.view(b.motor).status();
        for (var word : List.of("NO DATA LINK", "MULTIPLE DUTIES", "NO DUTY TARGET", "LAST SPEED")) assertFalse(status.contains(word), status);
        assertTrue(b.trains.view(b.motor).speed() < 2950, "it regulates below its design speed");
    }

    @Test
    void aFlowOrderOfNoneSlowsThePumpToItsLowestSpeedAndAnUnsetOwnFlowStillSaysNoDutyTarget() {
        // A level pump whose vessel stands below its target writes 0 (DriveLawTest): a drive asked for no flow goes to its
        // lowest speed, stepped down as the shut valve's trim steps it, with no NO DUTY TARGET word.
        var p = pump(ShaftUnit.Settings.DEFAULT, .004);
        p.rig.run(30);
        assertEquals(2950, p.trains.view(p.motor).speed(), 1e-9);
        order(p, new DriveOrder(null, ShaftTrain.Mode.REGULATE_FLOW, 0));
        double last = 2950;
        for (int i = 0; i < 16; i++) {
            p.rig.run(15);
            var view = p.trains.view(p.motor);
            assertFalse(view.status().contains("NO DUTY TARGET"), view.status());
            assertTrue(view.speed() <= last, "it only slows: " + view.speed() + " after " + last);
            last = view.speed();
        }
        assertEquals(2950 * com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED, last, 1e-9, "its lowest speed");
        // An order for a flow again: the curve decides as before.
        order(p, new DriveOrder(null, ShaftTrain.Mode.REGULATE_FLOW, .006));
        p.rig.run(60);
        assertTrue(p.trains.view(p.motor).speed() > last, "a flow asked again raises it");
        // The unit's own REGULATE_FLOW with no set flow: NO DUTY TARGET, as before.
        var own = pump(new ShaftUnit.Settings(true, ShaftTrain.Mode.REGULATE_FLOW, 0, 0, 0), 0);
        own.rig.run(30);
        assertTrue(own.trains.view(own.motor).status().contains("NO DUTY TARGET"), own.trains.view(own.motor).status());
    }

    /** A gas turbine with a recovery coil (device 77): its stop tick, the coils whose island it woke, and its coil's gas then. */
    private record Stopped(Long stoppedAt, List<Long> woken, Object gas) {}

    private Stopped gasTurbineStopped(boolean byOrder) {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        var gt = com.wormzjl.icheme.science.machine.PrimeMover.models(com.wormzjl.icheme.science.machine.PrimeMover.Family.GAS_TURBINE).getFirst();
        long unit = ledger.reserve(2);
        ledger.shaft(new ShaftUnit(unit, ShaftNetwork.Kind.GAS_TURBINE, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), unit + 1,
                new com.wormzjl.icheme.science.machine.PrimeMover(gt).ratedNet(), 3000, 0, MachineDuty.Drive.FIXED,
                new ShaftUnit.Settings(true, ShaftTrain.Mode.SPEED, 1, 0, 0), NONE, null));
        var woken = new ArrayList<Long>();
        var trains = new ShaftTrains(ledger, device -> {
            if (device == 77) woken.add(device);
            return null;
        }, rig.coordinator);
        var order = new DriveOrder[1];
        trains.host(host(unit, order));
        var movers = new PrimeMovers(new double[model.componentCount()], new double[model.componentCount()]);
        trains.primeMovers(movers, u -> new PrimeMovers.Route(true, 77));
        rig.epoch[0]++;
        trains.decide();
        woken.clear();
        if (byOrder) {
            order[0] = new DriveOrder(false, null, Double.NaN);
            trains.ordered(unit);
        } else {
            trains.queue(new ShaftTrains.Configure(unit, new ShaftUnit.Settings(false, ShaftTrain.Mode.SPEED, 1, 0, 0)));
            trains.apply();
        }
        var stopped = new Stopped(movers.stoppedAt(unit), List.copyOf(woken), movers.recoveryGas(77, rig.coordinator.now()));
        // The same order again is no new stop: the stop tick stays.
        rig.epoch[0]++;
        if (byOrder) trains.ordered(unit);
        assertEquals(stopped.stoppedAt(), movers.stoppedAt(unit), "a repeated order is no second stop");
        return stopped;
    }

    @Test
    void anOrdersStopOfAGasTurbineIsAPlayersStop() {
        // A player's stop (Configure) and an order's run 0 are one event: the recovery ledger cut at that tick (stoppedAt, which
        // also cuts a later publication: PrimeMovers' publish), the coil's island asked to wake, and the coil's gas then.
        var player = gasTurbineStopped(false);
        var ordered = gasTurbineStopped(true);
        assertNotNull(player.stoppedAt(), "a player's stop marks the tick");
        assertEquals(player, ordered);
        assertEquals(List.of(77L), ordered.woken(), "the coil's island is asked for");
    }

    /** A creative motor turning a 500 kW generator at its design speed, the generator's store holding {@code content} J. */
    private record Generator(Rig rig, ShaftTrains trains, ElectricStores stores, long id, DriveOrder[] order) {}

    private Generator generator(double room) {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(3);
        ledger.shaft(new ShaftUnit(first, ShaftNetwork.Kind.CREATIVE_MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                0, 3000, 0, MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, NONE, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        long id = first + 2;
        ledger.shaft(new ShaftUnit(id, ShaftNetwork.Kind.GENERATOR, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 0,
                500e3, 3000, 2, MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, NONE, null));
        var probe = new ElectricStores(ledger, device -> null, rig.coordinator, () -> ElectricStores.Settings.DEFAULT);
        double seconds = ElectricStores.CADENCE * rig.coordinator.time().tickSeconds(), capacity = probe.view(id).capacity();
        assertTrue(capacity > room * seconds, "the store can hold the room: " + capacity);
        ledger.stores(Map.of(id, new ElectricStore.Facts(capacity - room * seconds, true)));
        var stores = new ElectricStores(ledger, device -> null, rig.coordinator, () -> ElectricStores.Settings.DEFAULT);
        var trains = new ShaftTrains(ledger, device -> null, rig.coordinator);
        trains.electric(stores);
        var order = new DriveOrder[1];
        trains.host(host(id, order));
        return new Generator(rig, trains, stores, id, order);
    }

    /** The load generator {@code g} takes at its first step on speed, W. */
    private static double firstLoad(Generator g) {
        for (int tick = 1; tick <= 20; tick++) {
            g.rig.epoch[0] = tick;
            g.rig.coordinator.tick();
            g.trains.fresh(g.id);
            g.trains.decide();
            var view = g.trains.view(g.id);
            if (!view.status().contains("OFF SPEED") && view.electricPower() > 0) return view.electricPower();
        }
        throw new AssertionError("never on speed: " + g.trains.view(g.id).status());
    }

    @Test
    void aPowerOrderCapsTheLoadTheStoreHasRoomFor() {
        assertEquals(450e3, firstLoad(generator(450e3)), 1e-6, "no order: the room, under the 500 kW rating");
        var ordered = generator(450e3);
        ordered.order[0] = new DriveOrder(null, null, 300e3);
        assertEquals(300e3, firstLoad(ordered), 0, "a 300 kW order loads 300 kW");
        var stopped = generator(450e3);
        stopped.order[0] = new DriveOrder(false, null, Double.NaN);
        for (int tick = 1; tick <= 20; tick++) {
            stopped.rig.epoch[0] = tick;
            stopped.rig.coordinator.tick();
            stopped.trains.fresh(stopped.id);
            stopped.trains.decide();
        }
        assertEquals(0, stopped.trains.view(stopped.id).electricPower(), "run 0 takes no load");
        assertEquals("STOPPED", stopped.trains.view(stopped.id).status(), "the view's word reads the order");
        assertTrue(stopped.trains.view(stopped.id).settings().running(), "its own run stays");
    }
}
