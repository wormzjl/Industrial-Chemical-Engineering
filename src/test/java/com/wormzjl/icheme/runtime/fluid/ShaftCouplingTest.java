package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.machine.SpeedControl;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The shaft trains' coupling to the islands (batch 2026-11-03-rotating-machinery W3, build plan section 2): a machine's
 * speed is a slice input read at dispatch, so a change reaches the island's next slice, one slice after the step that
 * made it; a certified island stays certified while its speed holds, and a change of speed ends its certificate
 * ({@link IslandCoordinator#shaftsMoved}, a coupling wake). The governor valve walk finds the turbine's valve.
 */
class ShaftCouplingTest {
    /**
     * A driver's state with no slice before it (NaN: none yet) saves and reads back (W5 found this: Writer.f64 refuses
     * non-finite numbers, so a world with a started driver failed to save).
     */
    @Test void aDriverStateWithNoSliceBeforeItSavesAndReadsBack() {
        var cell = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 0, 66, 0);
        var states = List.of(new ShaftUnit.State(2950, Double.NaN, Double.NaN), new ShaftUnit.State(2950, 2940, Double.NaN),
                new ShaftUnit.State(1500, 1490, .8));
        var units = new HashMap<Long, ShaftUnit>();
        for (int i = 0; i < states.size(); i++) units.put(i + 1L, ShaftUnit.shaft(i + 1L, cell, 0).withState(states.get(i)));
        byte[] data = FluidFacts.topologyState(List.of(), Map.of(), units);
        var read = FluidFacts.topologyState(data, 0, data.length).shafts();
        for (int i = 0; i < states.size(); i++) assertEquals(states.get(i), read.get(i + 1L), "state " + i);
    }
    private final FluidThermodynamics model = FluidTestSupport.networkModel();
    private static final PipeResistance.Geometry FAT = new PipeResistance.Geometry(1, .1, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final CentrifugalPump PUMP = new CentrifugalPump(.01, 50, .7);

    private FluidThermodynamics.State water(double pressure) {
        var n = new double[model.componentCount()];
        n[n.length - 1] = 1;
        return model.flashTP(298.15, pressure, n, () -> {
        });
    }

    /** A test train: the share it sends the pump at node 1, and the speeds it saw each machine solve at. */
    private static final class Train implements IslandCoordinator.Shafts {
        double share;
        final List<Double> booked = new ArrayList<>();
        int decisions;

        public Map<Long, ShaftPlan> plans(long island, PassiveNetwork graph) {
            return Map.of(1L, new ShaftPlan(ShaftPlan.Kind.SPEED, share));
        }

        public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
            if (result.graph().pipes().getFirst().control() instanceof FlowControl.Machine m) booked.add(m.speed());
        }

        public void decide() {
            decisions++;
        }
    }

    private final class Rig {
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

        void drain() {
            while (!attempts.isEmpty()) {
                for (long request : List.copyOf(attempts.keySet())) {
                    var attempt = attempts.remove(request);
                    var command = commands.remove(request);
                    coordinator.completed(attempt, Optional.of((ProcessSolveJobs.FluidIslandSolveResult) command.solve(FluidTestSupport.NEVER)));
                }
                coordinator.pump();
            }
        }

        void run(double seconds) {
            long ticks = Math.round(seconds * 20);
            for (long i = 0; i < ticks; i++) {
                epoch[0]++;
                coordinator.tick();
                drain();
            }
        }
    }

    /** The pump between a supply and a void that asks its 0.8 speed line's rise at 80 % of its rated flow. */
    private PassiveNetwork line() {
        var supply = water(101325);
        double rho = supply.mass() / supply.volume(), rise = PUMP.rise(.008, .8, rho, supply.pressure(), 1.4);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, supply, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, water(101325 + rise), PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, FAT, new FlowControl.Machine(PUMP, 0, true))));
    }

    @Test
    void aSpeedReachesTheNextSliceAndAChangeWakesACertifiedIsland() {
        var rig = new Rig();
        var train = new Train();
        train.share = .8;
        rig.coordinator.shafts(train);
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line(), new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        for (int i = 0; i < 240 && rig.coordinator.observe(1).certificate().isEmpty(); i++) rig.run(5);
        assertTrue(rig.coordinator.observe(1).certificate().isPresent(), "a steady pump line certifies: " + rig.coordinator.certificationRefusal(1));
        assertTrue(train.booked.stream().allMatch(s -> s == .8), "every slice solved at the share sent at its dispatch");
        assertTrue(train.decisions > 0, "the trains decide at the coordinator's decision points");
        double flow = rig.coordinator.observe(1).lastResult().orElseThrow().endpointFlows()[0];
        // While the share holds, the certificate stands.
        int before = train.booked.size();
        rig.run(60);
        assertTrue(rig.coordinator.observe(1).certificate().isPresent(), "the share held: still certified");
        // A step to share 1: one wake, then the next slice solves at 1 (one slice after the step).
        boolean enabled = FluidRuntimeDiagnostics.ENABLED;
        FluidRuntimeDiagnostics.ENABLED = true;
        long wakes = FluidRuntimeDiagnostics.couplingWakes.sum();
        train.share = 1;
        int seen = train.booked.size();
        rig.coordinator.shaftsMoved(Set.of(1L));
        rig.run(10);
        long woken = FluidRuntimeDiagnostics.couplingWakes.sum() - wakes;
        FluidRuntimeDiagnostics.ENABLED = enabled;
        assertEquals(1, woken, "the speed change woke the certified island once");
        assertTrue(train.booked.size() > seen, "it solved again");
        assertEquals(1.0, train.booked.getLast(), 0, "at the new share");
        double faster = rig.coordinator.observe(1).lastResult().orElseThrow().endpointFlows()[0];
        assertTrue(faster > 1.1 * flow, "full speed against the same static rise moves more: " + flow + " -> " + faster);
        assertTrue(before > 0);
    }

    private static PhysicalFluidTopology.Position cell(int x) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0);
    }

    @Test
    void newlyRegisteredMotorAndAutoGearboxWaitForPowerIncludingStartAndReset() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        var trains = new ShaftTrains(ledger, device -> null, rig.coordinator);
        var stores = new ElectricStores(ledger, device -> null, rig.coordinator, () -> ElectricStores.Settings.DEFAULT);
        trains.electric(stores);
        var kind = com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR;
        var gearbox = com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GEARBOX;
        var fixed = com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED;
        var none = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        trains.queue(new ShaftTrains.Put(cell(0), kind, id -> new ShaftUnit(id, kind, cell(0), 0,
                List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0, 11e3, 2950, 2, fixed, ShaftUnit.Settings.DEFAULT, none, null)));
        trains.queue(new ShaftTrains.Put(cell(1), com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.SHAFT, id -> ShaftUnit.shaft(id, cell(1), 0)));
        trains.queue(new ShaftTrains.Put(cell(2), gearbox, id -> new ShaftUnit(id, gearbox, cell(2), 0,
                List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false), new ShaftUnit.End(cell(2), 1, 0, 0, true)),
                0, 0, 0, 0, fixed, ShaftUnit.Settings.DEFAULT, none, null)));
        trains.apply();
        long motor = trains.unitAt(cell(0)).id(), gear = trains.unitAt(cell(2)).id();
        assertFalse(stores.powered(motor), "a newly registered consumer has no legacy free-power exemption");
        assertEquals(0, trains.view(motor).speed());
        assertEquals(0, trains.view(gear).speed());
        trains.decide();
        assertEquals(0, trains.view(motor).speed());
        assertEquals(0, trains.view(gear).speed());
        trains.queue(new ShaftTrains.Configure(motor, new ShaftUnit.Settings(false, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, 0, 0, 0)));
        trains.apply();
        trains.queue(new ShaftTrains.Configure(motor, ShaftUnit.Settings.DEFAULT));
        trains.apply();
        assertEquals(0, trains.view(motor).speed(), "Run arms the driver without inventing power");
        ledger.shaft(ledger.shaft(motor).withTrip(com.wormzjl.icheme.science.machine.ShaftTrain.Trip.OVERLOAD));
        trains.queue(new ShaftTrains.Reset(motor));
        trains.apply();
        assertEquals(none, trains.unit(motor).trip());
        assertEquals(0, trains.view(motor).speed(), "Reset also waits for a power-backed step");

        var spinning = new ShaftUnit.State(1700, 1710, .8);
        ledger.shaft(ledger.shaft(motor).withState(spinning));
        var outcomes = new ArrayList<String>();
        trains.queue(new ShaftTrains.Configure(motor, new ShaftUnit.Settings(false,
                com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, 0, 0, 0)), outcomes::add);
        trains.queue(new ShaftTrains.Configure(motor, ShaftUnit.Settings.DEFAULT), outcomes::add);
        trains.apply();
        assertEquals(spinning, trains.unit(motor).state(), "a superseded Stop does not rearm a running motor");
        assertEquals(Arrays.asList(null, null), outcomes);
    }

    @Test void anUnloadedFullMotorNeedsALiveFeedAndKeepsItsOlderLargerSavedBuffer(){
        var rig=new Rig();var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long id=ledger.reserve(1);
        var kind=com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR;
        var trip=com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        ledger.shaft(new ShaftUnit(id,kind,cell(0),0,List.of(new ShaftUnit.End(cell(0),1,0,0,true)),0,11e3,3000,2,
                com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE,ShaftUnit.Settings.DEFAULT,trip,null));
        double saved=com.wormzjl.icheme.science.machine.ElectricStore.capacity(com.wormzjl.icheme.science.machine.ElectricStore.motorDraw(11e3,2,true),com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE.seconds(com.wormzjl.icheme.science.machine.ElectricStore.SLICE_TICKS));
        ledger.stores(Map.of(id,new com.wormzjl.icheme.science.machine.ElectricStore.Facts(saved,true)));
        var stores=new ElectricStores(ledger,device->null,rig.coordinator,()->ElectricStores.Settings.DEFAULT);
        boolean[] live={false};stores.supply(motor->live[0]);
        var trains=new ShaftTrains(ledger,device->null,rig.coordinator);trains.electric(stores);
        trains.host(ShaftTrains.Host.NONE);trains.decide();
        assertEquals(0,trains.view(id).speed(),"Reloading a charged buffer does not invent a supply");
        assertEquals(saved,stores.view(id).joules(),0,"A reduced buffer limit never deletes saved energy");
        stores.receive(id,Integer.MAX_VALUE,true);
        assertFalse(stores.restart(id),"An FE simulation cannot invent a supply");
        live[0]=true;
        for(int tick=1;tick<=300;tick++){
            rig.epoch[0]=tick;rig.coordinator.tick();
            assertEquals(0,stores.receive(id,Integer.MAX_VALUE,true),"A full buffer needs no transfer; its connected source still supplies it");
            if(tick%100==0){stores.cadence();trains.cadence();}trains.decide();
        }
        assertTrue(trains.view(id).speed()>0,"An unloaded, full motor stays powered by the connected source");
        assertEquals(0,trains.view(id).electricPower());
        assertEquals(saved,stores.view(id).joules(),0,"Supply observation cannot change stored energy");
        live[0]=false;
        for(int tick=301;tick<=401;tick++){
            rig.epoch[0]=tick;rig.coordinator.tick();
            if(tick%100==0){stores.cadence();trains.cadence();}trains.decide();
        }
        assertEquals(0,trains.view(id).speed(),"Removing the live feed stops even a zero-load motor");
        assertEquals("TRIPPED: NO POWER",trains.view(id).status());
        assertEquals(saved,stores.view(id).joules(),0);
        assertEquals(trip,ledger.shaft(id).trip(),"A feed interruption never latches a protection trip");
    }

    @Test
    void turbineHasInternalAdmissionControlWithoutAnAccessoryAndStopClosesIt() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        var trains = new ShaftTrains(ledger, device -> null, rig.coordinator);
        var kind = com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE;
        var none = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        trains.queue(new ShaftTrains.Put(cell(0), kind, id -> new ShaftUnit(id, kind, cell(0), 0,
                List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 1, 1e6, 6000, 0,
                com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, none, null)));
        trains.apply();
        var base = line();
        var graph = new PassiveNetwork(base.reservoirs(), List.of(base.pipes().getFirst().withControl(
                new FlowControl.Turbine(com.wormzjl.icheme.science.machine.SteamTurbine.rated(1e6)))));
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph,
                new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        var plan = trains.plans(1, graph).get(1L);
        assertNotNull(plan, "no external speed sensor or valve is required");
        assertEquals(ShaftPlan.Kind.GOVERNOR, plan.kind());
        assertTrue(plan.value() > 0);
        long turbine = trains.unitAt(cell(0)).id();
        trains.decide();
        assertEquals(0, trains.view(turbine).speed(), "open admission without booked steam work does not start the shaft");
        assertEquals(none, trains.view(turbine).trip());
        trains.queue(new ShaftTrains.Configure(turbine, new ShaftUnit.Settings(false, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, 0, 0, 0)));
        trains.apply();
        assertEquals(0, trains.plans(1, graph).get(1L).value(), "Stop closes internal admission");
        trains.queue(new ShaftTrains.Configure(turbine, ShaftUnit.Settings.DEFAULT));
        trains.apply();
        assertTrue(trains.plans(1, graph).get(1L).value() > 0, "Run rearms admission");
        assertEquals(0, trains.view(turbine).speed(), "rearming still waits for fluid work");
    }

    /**
     * W5 (build plan section 7.4): an 11 kW motor drives the pump at node 1 through a shaft. Built from W5 on, its store
     * starts empty, so it stands (NO POWER) until its port is filled to one slice of its rated draw; it then runs, books
     * its draw at its train's steps and on the cadence, stops on feed loss (NO POWER, never saved as its trip) and restarts
     * by itself on a refill.
     */
    @Test
    void aMotorStopsOnLostFeedWithEnergyLeftAndRestartsWhenTheFeedReturns() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(3);
        var fixed = com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED;
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        ledger.shaft(new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                11e3, 2950, 2, fixed, ShaftUnit.Settings.DEFAULT, trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        ledger.shaft(new ShaftUnit(first + 2, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 1,
                0, 2950, 0, fixed, ShaftUnit.Settings.DEFAULT, trip, null));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? 1L : null, rig.coordinator);
        var stores = new ElectricStores(ledger, device -> device == 1 ? 1L : null, rig.coordinator, () -> ElectricStores.Settings.DEFAULT);
        trains.electric(stores);
        rig.coordinator.shafts(trains);
        trains.host(ShaftTrains.Host.NONE);
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line(), new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        long motor = first;
        double rated = com.wormzjl.icheme.science.machine.ElectricStore.motorDraw(11e3, 2, true);
        int[] feed = {0};
        Runnable tick = () -> {
            rig.epoch[0]++;
            rig.coordinator.tick();
            rig.drain();
            if (feed[0] > 0) stores.receive(motor, feed[0], false);
            if (rig.epoch[0] % ElectricStores.CADENCE == 0) {
                stores.cadence();
                trains.cadence();
            }
        };
        // Empty: the motor stands.
        for (int i = 0; i < 300; i++) tick.run();
        assertEquals("TRIPPED: NO POWER", trains.view(motor).status(), "a new store is empty");
        assertEquals(com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NO_POWER, trains.view(motor).trip());
        assertEquals(trip, ledger.shaft(motor).trip(), "NO POWER is never the unit's saved trip");
        assertEquals(0, trains.share(1), "the pump stands");
        // A port filled at its full rate: the store passes one slice of rated draw and the motor restarts on the cadence.
        feed[0] = Integer.MAX_VALUE;
        assertEquals(stores.receive(motor, Integer.MAX_VALUE, true), (int) Math.floor(2 * rated * .05 / 2.5 + 1e-9), "the port takes twice the rated draw per tick");
        for (int i = 0; i < 1000 && !trains.view(motor).status().equals("RUNNING"); i++) tick.run();
        assertEquals("RUNNING", trains.view(motor).status());
        assertEquals(10*rated,stores.view(motor).capacity(),1e-9,"Only two presentation periods of motor buffer");
        for (int i = 0; i < 600; i++) tick.run();
        assertEquals(1, trains.share(1), 1e-9, "the pump turns at its design speed");
        double draw = trains.view(motor).electricPower();
        assertTrue(draw > 1e3 && draw < rated, "it draws the pump's shaft power over its efficiency: " + draw);
        double full = stores.view(motor).capacity();
        assertTrue(stores.view(motor).joules() >= full - draw * 5, "the port kept it full within a cadence's booking");
        // The feed stops: the next cadence stops the drive without draining the remaining buffer.
        feed[0] = 0;
        double before = stores.view(motor).joules();
        long start = rig.epoch[0];
        for (int i = 0; i < 102 && !trains.view(motor).status().equals("TRIPPED: NO POWER"); i++) tick.run();
        assertEquals("TRIPPED: NO POWER", trains.view(motor).status());
        assertTrue(stores.view(motor).joules()>0,"Unplugging retains the remaining joules");
        assertTrue(stores.view(motor).joules()<=before,"No energy is created at disconnection");
        assertTrue(rig.epoch[0]-start<=102,"The drive stops by the next scheduled decision");
        double retained=stores.view(motor).joules();
        for (int i = 0; i < 300; i++) tick.run();
        assertEquals(0, trains.share(1), "the pump stands without power");
        assertEquals(retained,stores.view(motor).joules(),1e-9,"Stored energy cannot restart an unplugged motor");
        assertEquals(trip, ledger.shaft(motor).trip());
        // A refill restarts it by itself (D6), no reset.
        feed[0] = Integer.MAX_VALUE;
        for (int i = 0; i < 1000 && !trains.view(motor).status().equals("RUNNING"); i++) tick.run();
        assertEquals("RUNNING", trains.view(motor).status());
        for (int i = 0; i < 300; i++) tick.run();
        assertEquals(1, trains.share(1), 1e-9);
    }

    /**
     * W6b (form A, D40): a Create coupling drives the pump at node 1 through a shaft, the casing rated at 256 rpm. Create's
     * inputs are queued events applied at the tick drain; the impact goes back through the host at the train's step.
     * Without an input it stands (NO ROTATION); at 256 rpm with stress to spare it runs at share 1 and draws the stress of
     * the train's power at 1.465 W per su; with little spare it slows (POWER LIMITED) and never draws more than the spare;
     * Create at rest stands it again and its draw goes to 0.
     */
    @Test
    void aCreateCouplingTurnsAtCreatesSpeedWithinItsSpareStress() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(3);
        var variable = com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE;
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        ledger.shaft(new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATE_COUPLING, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                0, com.wormzjl.icheme.science.machine.CreateCoupling.DESIGN_SPEED, 0, variable, ShaftUnit.Settings.DEFAULT, trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        ledger.shaft(new ShaftUnit(first + 2, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 1,
                0, 256, 0, variable, ShaftUnit.Settings.DEFAULT, trip, null));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? 1L : null, rig.coordinator);
        var sent = new ArrayList<Double>();
        rig.coordinator.shafts(trains);
        trains.host(new ShaftTrains.Host() {
            public void edit(long device, FlowControl.ControlValve control) {
            }

            public UUID speedSensor(long turbine) {
                return null;
            }

            public void resize(PhysicalFluidTopology.Position shaft, int pixels) {
            }

            @Override
            public void stress(PhysicalFluidTopology.Position coupling, double impact) {
                assertEquals(cell(0), coupling);
                sent.add(impact);
            }
        });
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line(), new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        long coupling = first;
        double wps = trains.wattsPerStress();
        assertEquals(1.46499, wps, 1e-5, "20 x 2.5 J per FE / 34.13 su per FE");
        Runnable tick = () -> {
            rig.epoch[0]++;
            if (trains.hasEvents()) trains.apply();
            rig.coordinator.tick();
            rig.drain();
        };
        for (int i = 0; i < 200; i++) tick.run();
        assertEquals("NO ROTATION", trains.view(coupling).status(), "no Create input yet");
        assertEquals(0, trains.share(1));
        // Create at 256 rpm with stress to spare: the train runs at Create's speed and draws its power's stress.
        trains.queue(new ShaftTrains.CreateInput(cell(0), 256, 1e6));
        for (int i = 0; i < 1200; i++) tick.run();
        assertEquals("RUNNING", trains.view(coupling).status());
        assertEquals(1, trains.share(1), 1e-9, "the pump at 256 rpm, its design speed");
        double demand = trains.view(coupling).demand();
        assertTrue(demand > 100, "the pump takes power: " + demand);
        assertEquals(demand / (wps * 256), sent.getLast(), 2e-3 * sent.getLast(), "impact = demand / (W per su x rpm)");
        assertEquals(sent.getLast(), trains.coupling(coupling).impact(), 0);
        // Little to spare: a fifth of the train's stress. It slows (POWER LIMITED) and draws no more than the spare.
        double spare = .2 * demand / wps;
        int from = sent.size();
        trains.queue(new ShaftTrains.CreateInput(cell(0), 256, spare));
        for (int i = 0; i < 2400; i++) tick.run();
        assertTrue(trains.view(coupling).status().startsWith("POWER LIMITED"), trains.view(coupling).status());
        assertTrue(trains.share(1) < .9 && trains.share(1) > 0, "the train slows: " + trains.share(1));
        assertTrue(sent.size() > from, "the limit sent a new impact");
        for (double impact : sent.subList(from, sent.size())) assertTrue(impact * 256 <= spare, "never more than the spare: " + impact * 256 + " of " + spare);
        assertTrue(sent.getLast() * 256 > .9 * spare, "the slowed train takes about all of it: " + sent.getLast() * 256 + " of " + spare);
        // Create at rest: the train stands and draws nothing.
        trains.queue(new ShaftTrains.CreateInput(cell(0), 0, spare));
        for (int i = 0; i < 400; i++) tick.run();
        assertEquals("NO ROTATION", trains.view(coupling).status());
        assertEquals(0, trains.share(1));
        assertEquals(0, sent.getLast(), 0);
    }

    /**
     * M-16: a casing whose pump failed shows FAILED on its own row, not its train's word; its motor's row keeps the train's.
     * Repaired, the casing's row returns to the train's word.
     */
    @Test
    void aFailedPumpsCasingShowsFailed() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(3);
        var fixed = com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED;
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        ledger.shaft(new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                11e3, 2950, 2, fixed, ShaftUnit.Settings.DEFAULT, trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        ledger.shaft(new ShaftUnit(first + 2, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 1,
                0, 2950, 0, fixed, ShaftUnit.Settings.DEFAULT, trip, null));
        ledger.health(Map.of(1L, 0.0));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? 1L : null, rig.coordinator);
        var health = new MachineHealth(ledger, device -> device == 1 ? 1L : null, rig.coordinator, device -> device == 1, device -> null,
                () -> com.wormzjl.icheme.science.machine.Wear.Settings.DEFAULT);
        trains.health(health);
        rig.coordinator.shafts(trains);
        trains.host(ShaftTrains.Host.NONE);
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line(), new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        Runnable tick = () -> {
            rig.epoch[0]++;
            rig.coordinator.tick();
            rig.drain();
            if (rig.epoch[0] % ElectricStores.CADENCE == 0) trains.cadence();
            if (health.hasEvents()) health.apply();
        };
        for (int i = 0; i < 300; i++) tick.run();
        long casing = first + 2, motor = first;
        assertTrue(health.failed(1), "saved at 0, the pump stands failed");
        assertEquals("FAILED", trains.view(casing).status(), "the casing's row says its pump failed");
        assertNotEquals("FAILED", trains.view(motor).status(), "the motor's row keeps its train's word");
        // M-08: one plan map in a fixed order; the health's close overwrites the casing's speed share.
        var closed = trains.plans(1, line()).get(1L);
        assertEquals(ShaftPlan.Kind.FAILED, closed.kind(), "the health close wins over the share");
        assertEquals(0, closed.value());
        var outcome = new ArrayList<MachineHealth.Outcome>();
        health.queue(new MachineHealth.Repair(1, () -> true, outcome::add));
        tick.run();
        assertEquals(List.of(MachineHealth.Outcome.REPAIRED), outcome);
        assertNotEquals("FAILED", trains.view(casing).status(), "repaired, the casing's row returns to its train's word");
        var running = trains.plans(1, line()).get(1L);
        assertTrue(running == null || running.kind() == ShaftPlan.Kind.SPEED, "repaired, no close: the share's plan, if any: " + running);
    }

    /**
     * M-11: a variable-speed motor in flow regulation, linked to its pump's casing, reads the casing's duty (the speed share
     * that meets the set flow, solved when the step first reads it) and runs the pump at its set flow.
     */
    @Test
    void aRegulatingMotorRunsItsPumpAtTheSetFlow() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(3);
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        ledger.shaft(new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                11e3, 2950, 2, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE,
                new ShaftUnit.Settings(true, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, 0, 0, 0), trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        ledger.shaft(new ShaftUnit(first + 2, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 1,
                0, 2950, 0, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, trip, null));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? 1L : null, rig.coordinator);
        rig.coordinator.shafts(trains);
        trains.host(new ShaftTrains.Host() {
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
        });
        double setFlow = .006;
        var base = line();
        var line = new PassiveNetwork(base.reservoirs(), List.of(base.pipes().getFirst().withControl(new FlowControl.Machine(PUMP, 0, true, setFlow, 0))));
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        rig.run(120);
        var status = trains.view(first).status();
        for (var word : List.of("NO DATA LINK", "MULTIPLE DUTIES", "NO DUTY TARGET", "LAST SPEED")) assertFalse(status.contains(word), status);
        var supply = water(101325);
        double target = setFlow * supply.mass() / supply.volume(), flow = rig.coordinator.observe(1).lastResult().orElseThrow().endpointFlows()[0];
        assertEquals(target, flow, .05 * target, "the motor holds the set flow: " + status);
    }

    /**
     * A steam turbine in flow regulation regulates as a motor does, over its data cable (owner 2026-12-21, audit row 4 of the
     * turbine duty batch): a 55 kW turbine built at 2950 rpm, on 40 bar 400 °C steam exhausting at 4 bar, drives the pump of
     * {@link #aRegulatingMotorRunsItsPumpAtTheSetFlow} on one shaft; linked to the pump's casing, it turns the pump to its set
     * flow, 0.006 m³/s at suction (about 3 kW of shaft power, well within the turbine's steam). With its cable cut it says
     * {@code NO DATA LINK / LAST SPEED} and holds the speed it had, its governor still asking the steam that speed needs.
     */
    @Test
    void aRegulatingSteamTurbineRunsItsPumpAtTheSetFlowOverItsDataLink() {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(3);
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        // The turbine's fluid device is node 3, the steam island's inlet; the pump's is node 1, as in the motor's case.
        ledger.shaft(new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 3,
                55e3, 2950, 0, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED,
                new ShaftUnit.Settings(true, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, 0, 0, 0), trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        ledger.shaft(new ShaftUnit(first + 2, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 1,
                0, 2950, 0, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, trip, null));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? Long.valueOf(1) : device == 3 ? Long.valueOf(2) : null, rig.coordinator);
        rig.coordinator.shafts(trains);
        boolean[] link = {true};
        trains.host(new ShaftTrains.Host() {
            public void edit(long device, FlowControl.ControlValve control) {
            }

            public UUID speedSensor(long turbine) {
                return null;
            }

            public void resize(PhysicalFluidTopology.Position shaft, int pixels) {
            }

            // The turbine's data socket stands on its structure, whose host is its fluid device (node 3), not its shaft unit.
            public Set<Long> linked(long host) {
                return link[0] && host == 3 ? Set.of(1L) : Set.of();
            }
        });
        double setFlow = .006;
        var base = line();
        var line = new PassiveNetwork(base.reservoirs(), List.of(base.pipes().getFirst().withControl(new FlowControl.Machine(PUMP, 0, true, setFlow, 0))));
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        var steam = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(3, 0, water(673.15, 4e6), PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(4, 0, water(473.15, 4e5), PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(20, 0, 1, FAT, new FlowControl.Turbine(com.wormzjl.icheme.science.machine.SteamTurbine.rated(55e3)))));
        rig.coordinator.register(new IslandCoordinator.Snapshot(2, 0, steam, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        rig.run(180);
        var status = trains.view(first).status();
        for (var word : List.of("NO DATA LINK", "MULTIPLE DUTIES", "NO DUTY TARGET", "LAST SPEED")) assertFalse(status.contains(word), status);
        var supply = water(101325);
        double target = setFlow * supply.mass() / supply.volume(), flow = rig.coordinator.observe(1).lastResult().orElseThrow().endpointFlows()[0];
        assertEquals(target, flow, .05 * target, "the turbine holds the set flow: " + status);
        double held = trains.view(first).speed();
        assertTrue(held > 0 && held <= 2950, "it turns, at most at its design speed: " + held);
        // The cable cut: no casing to read, so it holds its last speed on its steam.
        link[0] = false;
        trains.fresh(first);
        rig.run(60);
        status = trains.view(first).status();
        assertTrue(status.startsWith("NO DATA LINK / LAST SPEED"), status);
        assertEquals(held, trains.view(first).speed(), .01 * held, "it holds its last speed: " + status);
    }

    /** {@link #water(double)} at {@code temperature} K: steam above its saturation temperature. */
    private FluidThermodynamics.State water(double temperature, double pressure) {
        var n = new double[model.componentCount()];
        n[n.length - 1] = 1;
        return model.flashTP(temperature, pressure, n, () -> {
        });
    }

    /**
     * A creative motor draws the shaft of the machine it drives (batch 2026-11-28-engine-equipment-tweaks): its power limit (1 MW
     * by default, 4 px at 2950 rpm) is a test setting, so its shaft block and its own stub take the pump's drawn 3 px; through a
     * 3:1 gearbox the pump's side keeps 3 px and the motor's slow side three times the torque, 4 px. With no pump on its train
     * the motor draws the default size.
     */
    @Test
    void aCreativeMotorDrawsTheShaftOfTheMachineItDrives() {
        var direct = creativeSizes(false, true);
        assertEquals(3, direct.get(cell(1)), "the shaft block: " + direct);
        assertEquals(3, direct.get(cell(0)), "the motor's stub: " + direct);
        var geared = creativeSizes(true, true);
        assertEquals(3, geared.get(cell(3)), "the pump's side of the gearbox: " + geared);
        assertEquals(com.wormzjl.icheme.science.equipment.ProcessUnit.shaftPixels(3 * com.wormzjl.icheme.science.equipment.ProcessUnit.drawnTorque(3)), geared.get(cell(1)), "the motor's side: " + geared);
        assertEquals(geared.get(cell(1)), geared.get(cell(0)), "the stub as its shaft: " + geared);
        var alone = creativeSizes(false, false);
        assertEquals(com.wormzjl.icheme.science.equipment.ProcessUnit.SHAFT_DEFAULT_SIZE, alone.get(cell(0)), "no machine, the default: " + alone);
    }

    /** The drawn sizes a creative motor's train sets, by position: the motor, a shaft, a 3:1 gearbox and a shaft where {@code geared}, and a pump drawn 3 px where {@code pump}. */
    private Map<PhysicalFluidTopology.Position, Integer> creativeSizes(boolean geared, boolean pump) {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(5);
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        var fixed = com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED;
        ledger.shaft(new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                0, com.wormzjl.icheme.science.machine.ShaftTrain.CREATIVE_SPEED, 0, fixed, ShaftUnit.Settings.DEFAULT, trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        int casing = 2;
        if (geared) {
            var gearbox = com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GEARBOX;
            ledger.shaft(new ShaftUnit(first + 2, gearbox, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false), new ShaftUnit.End(cell(2), 1, 0, 0, true)),
                    0, 0, 0, 0, fixed, new ShaftUnit.Settings(true, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, 0, 0, 3), trip, null));
            ledger.shaft(ShaftUnit.shaft(first + 3, cell(3), 0));
            casing = 4;
        }
        long pumpId = first + casing;
        if (pump)
            ledger.shaft(new ShaftUnit(pumpId, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(casing), 0, List.of(new ShaftUnit.End(cell(casing), -1, 0, 0, false)), 1,
                    0, 2950, 0, fixed, ShaftUnit.Settings.DEFAULT, trip, null));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? 1L : null, rig.coordinator);
        var drawn = new HashMap<PhysicalFluidTopology.Position, Integer>();
        trains.host(new ShaftTrains.Host() {
            public void edit(long device, FlowControl.ControlValve control) {
            }

            public UUID speedSensor(long turbine) {
                return null;
            }

            public void resize(PhysicalFluidTopology.Position shaft, int pixels) {
                drawn.put(shaft, pixels);
            }

            @Override
            public int drawnPixels(ShaftUnit unit) {
                return unit.id() == pumpId ? 3 : 0;
            }
        });
        return drawn;
    }

    /**
     * A creative motor with no set speed turns at its train's design speed (reading A19 after PUMP_SPEED_SHUT_VALVE_REVIEW.md): a
     * pump built at 1000 rpm runs at share 1.0 in SPEED, and in REGULATE_FLOW, asked twice its rated flow, at most 1.0.
     */
    @Test
    void aDefaultCreativeMotorTurnsItsPumpAtItsDesignSpeed() {
        assertEquals(1, slowPumpShares(com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, 0, false).getLast(), 1e-9, "SPEED: share 1.0, no link needed");
        var regulated = slowPumpShares(com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, .02, true);
        for (double s : regulated) assertTrue(s <= 1 + 1e-9, "REGULATE_FLOW: at most 1.0, " + regulated);
        assertEquals(1, regulated.getLast(), 1e-9, "at its top, short of the set flow: " + regulated);
    }

    /**
     * A creative motor regulates only a machine its data cables reach, as a motor does (part C of PUMP_SPEED_SHUT_VALVE_REVIEW.md):
     * with no link it says NO DATA LINK and holds at most its last speed, so from rest it stands; linked, it reaches the set flow.
     */
    @Test
    void aCreativeMotorRegulatesOnlyOverItsDataLink() {
        var status = new String[1];
        var unlinked = slowPumpShares(com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, .006, false, status);
        assertTrue(status[0].startsWith("NO DATA LINK"), status[0]);
        for (double s : unlinked) assertEquals(0, s, 0, "no link: it holds its last speed, at rest " + unlinked);
        var linked = slowPumpShares(com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, .006, true, status);
        assertFalse(status[0].contains("NO DATA LINK"), status[0]);
        assertTrue(linked.getLast() > .1, "linked: it regulates " + linked);
    }

    /**
     * A real motor in REGULATE_FLOW turns its pump at most at the pump's design speed ({@link SpeedControl#REGULATED_TOP}, owner
     * item 1): an 11 kW, 1000 rpm motor on the 1000 rpm pump, asked twice its rated flow, stands at share 1.0 and says RUNNING, with
     * no hold (D3). Before, the bound was 1.5 and the motor went CURRENT LIMITED near 1.26.
     */
    @Test
    void aRegulatingMotorStandsAtItsPumpsDesignSpeed() {
        var r = slowPump(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, false, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, .02, true);
        for (double s : r.shares()) assertTrue(s <= SpeedControl.REGULATED_TOP + 1e-9, "at most 1.0: " + r);
        assertEquals(SpeedControl.REGULATED_TOP, r.shares().getLast(), 1e-9, "at its top, short of the set flow: " + r);
        assertEquals("RUNNING", r.status(), r.toString());
    }

    /**
     * A default creative motor through a gearbox turns its pump at the pump's design speed (owner item 5): the motor at 1000 rpm over
     * the gearbox's ratio, the pump at share 1.0 in SPEED.
     */
    @Test
    void aDefaultCreativeMotorThroughAGearboxTurnsItsPumpAtItsDesignSpeed() {
        var r = slowPump(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR, true, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, 0, false);
        assertTrue(r.ratio() > 0 && Math.abs(r.ratio() - 1) > .1, "geared: " + r);
        assertEquals(1, r.shares().getLast(), 1e-9, "the pump at its design speed: " + r);
        assertEquals(1000 / r.ratio(), r.driverSpeed(), 1e-6, "the motor at 1000 rpm over the ratio: " + r);
    }

    private List<Double> slowPumpShares(com.wormzjl.icheme.science.machine.ShaftTrain.Mode mode, double setFlow, boolean link) {
        return slowPumpShares(mode, setFlow, link, new String[1]);
    }

    private List<Double> slowPumpShares(com.wormzjl.icheme.science.machine.ShaftTrain.Mode mode, double setFlow, boolean link, String[] status) {
        var r = slowPump(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR, false, mode, setFlow, link);
        status[0] = r.status();
        return r.shares();
    }

    /** What {@link #slowPump} books: the pump's speed share each 5 s, the drive's last status and speed (rpm), and the gearbox's
     * compiled ratio (0 for none). */
    private record SlowPump(List<Double> shares, String status, double driverSpeed, double ratio) {}

    /** The speed share of a pump rated 0.01 m³/s, 50 m at 1000 rpm in {@code mode}, each 5 s, data-linked to the pump where
     * {@code link}. Its drive is a creative motor with no set speed, or a variable-speed motor of 11 kW built at 1000 rpm (6
     * poles); through a gearbox where {@code geared}. */
    private SlowPump slowPump(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind driver, boolean geared, com.wormzjl.icheme.science.machine.ShaftTrain.Mode mode, double setFlow, boolean link) {
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(5);
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        var drive = com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE;
        var regulate = new ShaftUnit.Settings(true, mode, 0, 0, 0);
        var end = List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true));
        ledger.shaft(driver == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR
                ? new ShaftUnit(first, driver, cell(0), 0, end, 0, 0, com.wormzjl.icheme.science.machine.ShaftTrain.CREATIVE_SPEED, 0, drive, regulate, trip, null)
                : new ShaftUnit(first, driver, cell(0), 0, end, 0, 11e3, 1000, 6, drive, regulate, trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        int casing = 2;
        if (geared) {
            var gearbox = com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GEARBOX;
            ledger.shaft(new ShaftUnit(first + 2, gearbox, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false), new ShaftUnit.End(cell(2), 1, 0, 0, true)),
                    0, 0, 0, 0, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED, ShaftUnit.Settings.placed(gearbox), trip, null));
            ledger.shaft(ShaftUnit.shaft(first + 3, cell(3), 0));
            casing = 4;
        }
        ledger.shaft(new ShaftUnit(first + casing, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(casing), 0, List.of(new ShaftUnit.End(cell(casing), -1, 0, 0, false)), 1,
                0, 1000, 0, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, trip, null));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? 1L : null, rig.coordinator);
        rig.coordinator.shafts(trains);
        trains.host(new ShaftTrains.Host() {
            public void edit(long device, FlowControl.ControlValve control) {
            }

            public UUID speedSensor(long turbine) {
                return null;
            }

            public void resize(PhysicalFluidTopology.Position shaft, int pixels) {
            }

            public Set<Long> linked(long motor) {
                return link ? Set.of(1L) : Set.of();
            }
        });
        var slow = new CentrifugalPump(.01, 50, .7, 1000);
        var base = line();
        var line = new PassiveNetwork(base.reservoirs(), List.of(base.pipes().getFirst().withControl(new FlowControl.Machine(slow, 0, true, setFlow, 0))));
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        var out = new ArrayList<Double>();
        for (int c = 0; c < 20; c++) {
            rig.run(5);
            out.add(((FlowControl.Machine) rig.coordinator.observe(1).lastResult().orElseThrow().graph().pipes().get(0).control()).speed());
        }
        var view = trains.view(first);
        return new SlowPump(out, view.status(), view.speed(), geared ? trains.ratio(first + 2) : 0);
    }

    /** The governor walk: from a turbine's inlet upstream through unbranched pipes to the nearest control valve. */
    @Test
    void theGovernorWalkFindsTheTurbinesValve() {
        var steam = water(4e6);
        var v = new FlowControl.ControlValve(FlowControl.ValveSource.NONE, 200000, .1, .01, null, 1);
        var turbine = new FlowControl.Turbine(com.wormzjl.icheme.science.machine.SteamTurbine.rated(55e3));
        // header 1 -> pipe node 2 -> valve 3 -> pipe node 4 -> turbine 5 -> exhaust 6
        var nodes = new ArrayList<PassiveNetwork.Reservoir>();
        for (long id = 1; id <= 6; id++) nodes.add(new PassiveNetwork.Reservoir(id, 0, steam, id == 1 ? PassiveNetwork.NodeKind.GENERATOR : id == 6 ? PassiveNetwork.NodeKind.VOID : PassiveNetwork.NodeKind.RESERVOIR));
        var pipes = List.of(new PassiveNetwork.Pipe(101, 0, 1, FAT, new FlowControl.Passive()), new PassiveNetwork.Pipe(102, 2, 1, FAT, v),
                new PassiveNetwork.Pipe(103, 2, 3, FAT, new FlowControl.Passive()), new PassiveNetwork.Pipe(104, 4, 3, FAT, new FlowControl.Passive()),
                new PassiveNetwork.Pipe(105, 4, 5, FAT, turbine));
        var graph = new PassiveNetwork(nodes, pipes);
        assertEquals(3, ShaftTrains.upstreamValve(graph, 5), "the valve's node");
        // A branch between them stops the walk: no governor valve.
        var branched = new ArrayList<>(pipes);
        branched.add(new PassiveNetwork.Pipe(106, 3, 5, FAT, new FlowControl.Passive()));
        assertEquals(0, ShaftTrains.upstreamValve(new PassiveNetwork(nodes, branched), 5));
    }

    // ---- The drive trims the valve (owner decision D4 of the pump-valve work; LOAD_HOLD_REVIEW.md, "Built") ----

    /** One booked slice of the trim rig: the pump's speed share, its rise and the valve's drop (Pa), the flow (kg/s), the valve's
     * mode, the island's status and the drive's. */
    private record Booked(double speed, double rise, double drop, double flow, FlowControl.Mode valve, String status, String drive) {}

    /** Where the trim rig's mass flow valve stands: in the pump's series, nowhere (the pump on the void), or on a branch beside a
     * plain line from the junction to the void (not in the pump's series). */
    private enum Branch { SERIES, NONE, PARALLEL }

    /** {@link #trimRig(double, int, Branch, double...)} in series, at {@code litres} L/s, raised to {@code raisedLitres} halfway where above 0. */
    private List<Booked> trimRig(double setFlow, double litres, double raisedLitres, int cadences) {
        return raisedLitres > 0 ? trimRig(setFlow, cadences, Branch.SERIES, litres, raisedLitres) : trimRig(setFlow, cadences, Branch.SERIES, litres);
    }

    /** The flow-regulating motor and its pump of {@link #aRegulatingMotorRunsItsPumpAtTheSetFlow}, a junction, a mass flow valve
     * on {@code branch} at each of {@code phases} L/s of water in turn (equal shares of the cadences; 0 shuts it), and a void
     * 31.92 m above the supply (friction about nothing): each cadence's slice. */
    private List<Booked> trimRig(double setFlow, int cadences, Branch branch, double... phases) {
        return trimRig(false, setFlow, cadences, branch, phases);
    }

    /** {@link #trimRig(double, int, Branch, double...)} on a creative motor with no set speed where {@code creative}, linked to the
     * pump by data as a motor is. */
    private List<Booked> trimRig(boolean creative, double setFlow, int cadences, Branch branch, double... phases) {
        double litres = phases[0];
        var rig = new Rig();
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long first = ledger.reserve(3);
        var trip = com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;
        var regulate = new ShaftUnit.Settings(true, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, 0, 0, 0);
        ledger.shaft(creative ? new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                0, com.wormzjl.icheme.science.machine.ShaftTrain.CREATIVE_SPEED, 0, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE, regulate, trip, null)
                : new ShaftUnit(first, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, cell(0), 0, List.of(new ShaftUnit.End(cell(0), 1, 0, 0, true)), 0,
                11e3, 2950, 2, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE, regulate, trip, null));
        ledger.shaft(ShaftUnit.shaft(first + 1, cell(1), 0));
        ledger.shaft(new ShaftUnit(first + 2, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING, cell(2), 0, List.of(new ShaftUnit.End(cell(2), -1, 0, 0, false)), 1,
                0, 2950, 0, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED, ShaftUnit.Settings.DEFAULT, trip, null));
        var trains = new ShaftTrains(ledger, device -> device == 1 ? 1L : null, rig.coordinator);
        rig.coordinator.shafts(trains);
        trains.host(new ShaftTrains.Host() {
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
        });
        var supply = water(101325);
        double rho = supply.mass() / supply.volume();
        var sink = water(101325 + rho * 9.80665 * 31.92);
        var valve = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 200000, litres * 1e-3 * rho, .01, new UUID(7, 7), 0);
        var pump = new FlowControl.Machine(PUMP, 0, true, setFlow, 0);
        var nodes = new ArrayList<>(List.of(new PassiveNetwork.Reservoir(1, 0, supply, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, sink, PassiveNetwork.NodeKind.VOID), new PassiveNetwork.Reservoir(3, 0, water(101325 + rho * 9.80665 * 40), PassiveNetwork.NodeKind.JUNCTION)));
        var connections = switch (branch) {
            case SERIES -> List.of(new PassiveNetwork.Pipe(10, 0, 2, FAT, pump), new PassiveNetwork.Pipe(11, 2, 1, FAT, valve));
            case NONE -> List.of(new PassiveNetwork.Pipe(10, 0, 2, FAT, pump), new PassiveNetwork.Pipe(11, 2, 1, FAT, new FlowControl.Passive()));
            case PARALLEL -> {
                nodes.add(new PassiveNetwork.Reservoir(4, 0, water(101325 + rho * 9.80665 * 31.92), PassiveNetwork.NodeKind.VOID));
                yield List.of(new PassiveNetwork.Pipe(10, 0, 2, FAT, pump), new PassiveNetwork.Pipe(11, 2, 1, FAT, new FlowControl.Passive()),
                        new PassiveNetwork.Pipe(12, 2, 3, FAT, valve));
            }
        };
        var line = new PassiveNetwork(nodes, connections);
        int valvePipe = branch == Branch.PARALLEL ? 2 : 1;
        rig.coordinator.register(new IslandCoordinator.Snapshot(1, 0, line, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
        var out = new ArrayList<Booked>();
        int phase = 0;
        for (int c = 0; c < cadences; c++) {
            int next = c * phases.length / cadences;
            if (next != phase) {
                phase = next;
                double raised = phases[phase] * 1e-3 * rho;
                rig.coordinator.controls(g -> {
                    var pipes = new ArrayList<PassiveNetwork.Pipe>();
                    for (var p : g.pipes()) pipes.add(p.control() instanceof FlowControl.ControlValve v ? p.withControl(v.withMassTarget(raised)) : p);
                    return new PassiveNetwork(g.reservoirs(), pipes, g.scheduledTransfers());
                });
                rig.coordinator.controlsMoved(List.of(1L));
            }
            rig.run(5);
            var s = rig.coordinator.observe(1);
            var r = s.lastResult().orElseThrow();
            double drop = Double.NaN;
            long valveId = r.graph().pipes().get(valvePipe).id();
            for (var o : r.observations()) if (o.pipe() == valveId) drop = o.valveDrop();
            var drive = trains.view(first);
            out.add(new Booked(((FlowControl.Machine) r.graph().pipes().get(0).control()).speed(), r.endpointHeads()[0], drop, r.endpointFlows()[0], r.endpointModes().get(valvePipe), s.status(),
                    drive == null ? "-" : drive.status()));
        }
        return out;
    }

    private static String trace(List<Booked> booked) {
        var t = new StringBuilder();
        for (var b : booked) t.append(String.format(Locale.ROOT, "%n  s %.4f rise %.0f Pa drop %.0f Pa (%.4f) flow %.4f kg/s %s drive %s", b.speed, b.rise, b.drop, b.drop / b.rise, b.flow, b.valve, b.drive));
        return t.toString();
    }

    /**
     * A flow valve holds 8.81 L/s below the drive's set flow (15 L/s): the drive lowers its speed until the valve keeps 5 % of
     * the pump's rise. Throttled at full speed the rise is 52.04 m and the valve's drop 20.12 m (6.47 kW of shaft); trimmed,
     * 0.830 of rated in one step, a rise of 33.60 m, a drop of 1.68 m (4.17 kW). Then the valve's target is raised to 12 L/s,
     * above what the trimmed speed passes: the valve opens, the flow secant raises the speed, and the drive settles at the
     * margin again.
     */
    @Test
    void aRegulatingDriveTrimsItsSpeedToTheValveInItsSeries() {
        var booked = trimRig(.015, 8.81, 12, 60);
        String text = trace(booked);
        System.out.println("trim:" + text);
        int trimStart = -1;
        for (int i = 0; i < 30; i++) if (booked.get(i).valve == FlowControl.Mode.VALVE_REGULATING) { trimStart = i; break; }
        assertTrue(trimStart >= 0, "the valve regulates once the drive has started:" + text);
        assertTrue(booked.get(trimStart).drop / booked.get(trimStart).rise > .1, "throttled before the trim:" + text);
        assertEquals(.830, booked.get(trimStart + 1).speed, .005, "trimmed in one decision:" + text);
        for (int i = trimStart + 1; i < 30; i++) assertTrue(booked.get(i).speed <= booked.get(i - 1).speed + 1e-12, "the speed never rises while the valve holds the flow:" + text);
        var settled = booked.get(29);
        assertTrue(trimStart + 20 > 29 || Math.abs(booked.get(trimStart + 20).speed - settled.speed) <= 1e-3, "settled within 20 decisions:" + text);
        assertEquals(.05, settled.drop / settled.rise, 1e-3, "the valve keeps 5 % of the rise:" + text);
        assertEquals(.830, settled.speed, .005, "the trimmed speed:" + text);
        var raised = booked.getLast();
        assertTrue(raised.speed > settled.speed, "the raised target lifts the speed:" + text);
        assertEquals(FlowControl.Mode.VALVE_REGULATING, raised.valve, text);
        assertEquals(.05, raised.drop / raised.rise, 1e-3, "settled again at the margin:" + text);
        for (var b : booked) assertFalse(b.status.startsWith("HELD"), b.status);
    }

    /** The drive's set flow (6 L/s) below the valve's target (15 L/s): the drive holds its set flow, the valve stands open. */
    @Test
    void aDriveSetBelowTheValvesTargetHoldsItsSetFlow() {
        var booked = trimRig(.006, 15, 0, 30);
        String text = trace(booked);
        var last = booked.getLast();
        var supply = water(101325);
        assertEquals(.006 * supply.mass() / supply.volume(), last.flow, .05 * .006 * supply.mass() / supply.volume(), "the set flow:" + text);
        assertNotEquals(FlowControl.Mode.VALVE_REGULATING, last.valve, "the valve stands open:" + text);
    }

    // ---- A shut flow valve in the pump's series idles the drive (PUMP_SPEED_SHUT_VALVE_REVIEW.md) ----

    /**
     * The trim rig at set flow 15 L/s through four phases of 30 decisions: the valve regulates 8.81 L/s (the trim, 0.830); it
     * shuts (target 0): no flow at any speed, so the drive steps down 0.2 a decision to the lowest speed, 0.1, and stays there,
     * never rising; it regulates 8.81 L/s again: the flow secant brings the speed back and the trim settles it at 0.830 with the
     * valve's 5 %; it opens fully (1000 L/s): the secant reaches the set flow.
     */
    @Test
    void aShutValveInThePumpsSeriesIdlesTheDrive() {
        shutValveIdles(false);
    }

    /** {@link #aShutValveInThePumpsSeriesIdlesTheDrive} on a creative motor with no set speed, linked by data: the same law. */
    @Test
    void aShutValveInThePumpsSeriesIdlesACreativeDrive() {
        shutValveIdles(true);
    }

    private void shutValveIdles(boolean creative) {
        var booked = trimRig(creative, .015, 120, Branch.SERIES, 8.81, 0, 8.81, 1000);
        String text = (creative ? "creative" : "motor") + trace(booked);
        System.out.println("shut:" + text);
        double trimmed = booked.get(29).speed;
        assertEquals(.830, trimmed, .005, "trimmed before the valve shuts:" + text);
        // The valve shuts at decision 30: each decision after the slice that saw it shut steps 0.2 down, to 0.1.
        int shutSeen = -1;
        for (int i = 30; i < 60; i++) if (booked.get(i).valve == FlowControl.Mode.CLOSED) { shutSeen = i; break; }
        assertTrue(shutSeen >= 0, "the valve stands shut:" + text);
        double expected = booked.get(shutSeen).speed;
        for (int i = shutSeen + 1; i < 60; i++) {
            expected = Math.max(Motor.LOWEST_SPEED, expected - SpeedControl.LARGEST_STEP);
            assertEquals(expected, booked.get(i).speed, 1e-9, "decision " + i + ": 0.2 down to 0.1:" + text);
            assertTrue(booked.get(i).speed <= booked.get(i - 1).speed + 1e-12, "never up against the shut valve:" + text);
            assertEquals(0, booked.get(i).flow, 1e-6, "no flow at any speed:" + text);
            assertTrue(booked.get(i).drive.endsWith(ShaftTrains.VALVE_SHUT), "says why it idles:" + text);
        }
        assertEquals(Motor.LOWEST_SPEED, booked.get(59).speed, 1e-9, "idles at the lowest speed:" + text);
        var regulating = booked.get(89);
        assertEquals(FlowControl.Mode.VALVE_REGULATING, regulating.valve, "regulates again:" + text);
        assertEquals(.830, regulating.speed, .005, "the trim holds as before:" + text);
        assertEquals(.05, regulating.drop / regulating.rise, 1e-3, "the valve keeps 5 % of the rise:" + text);
        assertFalse(regulating.drive.contains(ShaftTrains.VALVE_SHUT), "not shut any more:" + text);
        var open = booked.getLast();
        var supply = water(101325);
        double set = .015 * supply.mass() / supply.volume();
        assertEquals(set, open.flow, .02 * set, "open: the secant reaches the set flow:" + text);
        for (var b : booked) assertFalse(b.status.startsWith("HELD"), b.status);
    }

    /** No valve in the pump's series, the void 31.92 m above the supply: the pump reads no flow until its speed gives that head,
     * and zero flow alone still raises the speed, from rest to the set flow (6 L/s). */
    @Test
    void aDriveWithNoValveStillSpinsUpAgainstAStaticHead() {
        spinsUp(false);
        spinsUp(true);
    }

    private void spinsUp(boolean creative) {
        var booked = trimRig(creative, .006, 30, Branch.NONE, 15);
        String text = (creative ? "creative" : "motor") + trace(booked);
        var supply = water(101325);
        double set = .006 * supply.mass() / supply.volume();
        assertTrue(booked.stream().anyMatch(b -> b.speed > .5), "spun up past the static head:" + text);
        assertEquals(set, booked.getLast().flow, .02 * set, "the set flow:" + text);
    }

    /** A shut valve on a branch beside the pump's line to the void (not in its series): the drive regulates as with no valve. */
    @Test
    void aShutValveOutsideThePumpsSeriesChangesNothing() {
        outsideChangesNothing(false);
        outsideChangesNothing(true);
    }

    private void outsideChangesNothing(boolean creative) {
        var none = trimRig(creative, .006, 30, Branch.NONE, 15);
        var parallel = trimRig(creative, .006, 30, Branch.PARALLEL, 0);
        String text = (creative ? "creative" : "motor") + trace(parallel);
        assertEquals(FlowControl.Mode.CLOSED, parallel.getLast().valve, "the branch's valve stands shut:" + text);
        assertEquals(none.getLast().speed, parallel.getLast().speed, 1e-3, "the same speed as with no valve:" + text + trace(none));
        assertEquals(none.getLast().flow, parallel.getLast().flow, 1e-3 * none.getLast().flow, "the same flow:" + text);
    }
}
