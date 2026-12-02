package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * An in-line mover's orders (batch 2026-12-01-control-system, brief 9 step 3). The order of a mover's plans at dispatch
 * (IslandCoordinator, the slice's graph): the controllers' plans first ({@code ControlPlans.apply}: the mover's registration
 * with its order over it), then the shaft plans ({@link ShaftPlan#apply}): the electric store's (an in-line mover runs only
 * where it is powered and switched on as it stands in force), then the health's (a failed pump closed; a repaired one switched
 * back on only where it is on as it stands in force). So a failed or an unpowered pump stays closed under a run order, and a
 * powered or repaired pump stays off under a stop order.
 */
class MoverOrderTest {
    static final double FLOW = .006;
    static final FlowControl.Pump OWN = new FlowControl.Pump(FLOW, 5e5);
    static final PipeResistance.Geometry FAT = new PipeResistance.Geometry(1, .1, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);

    @Test
    void aFlowOrderAndARunOrderReplaceTheRecordsFieldsAndNoOrderChangesNothing() {
        assertEquals(new FlowControl.Pump(.0048, 5e5, true), new MoverOrder(null, .0048).over(OWN), "the flow, the run its own");
        assertEquals(new FlowControl.Pump(FLOW, 5e5, false), new MoverOrder(false, Double.NaN).over(OWN), "the run, the flow its own");
        assertEquals(OWN, new MoverOrder(null, Double.NaN).over(OWN), "nothing ordered: the same record");
        var compressor = new FlowControl.Compressor(.5, 3, true);
        assertEquals(new FlowControl.Compressor(.25, 3, false, 0, 0), new MoverOrder(false, .25).over(compressor));
        assertEquals(new FlowControl.Passive(), new MoverOrder(true, 1).over(new FlowControl.Passive()), "no mover: as it is");
    }

    @Test
    void theFlowIsClampedToWhatTheMoversOwnPageAdmits() {
        assertEquals(FlowControl.Mover.MAXIMUM_VOLUME_FLOW, ((FlowControl.Pump) new MoverOrder(null, 40).over(OWN)).requestedVolumeFlow());
        assertEquals(0, ((FlowControl.Pump) new MoverOrder(null, -1).over(OWN)).requestedVolumeFlow());
        assertThrows(IllegalArgumentException.class, () -> new MoverOrder(true, Double.POSITIVE_INFINITY));
    }

    /** A failed pump under a run order: the controller's plan runs first, the health's close after it and wins. */
    @Test
    void aFailedPumpStaysClosedUnderARunOrder() {
        var ordered = new MoverOrder(true, .008).over(new FlowControl.Pump(FLOW, 5e5, false));
        assertTrue(((FlowControl.Pump) ordered).enabled(), "the order switches it on");
        var dispatched = ShaftPlan.apply(line(ordered), Map.of(1L, new ShaftPlan(ShaftPlan.Kind.FAILED, 0)));
        var pump = (FlowControl.Pump) dispatched.pipes().getFirst().control();
        assertFalse(pump.enabled(), "the health's FAILED 0 closes it after the order");
        assertEquals(.008, pump.requestedVolumeFlow(), "its ordered flow kept, closed");
    }

    /**
     * The electric store reads the mover as it stands in force: unpowered under a run order, FAILED 0; powered under a stop order,
     * FAILED 0 (before brief 9 it read the registration's own switch and gave FAILED 1, which switched the pump back on).
     */
    @Test
    void theElectricStoreClosesAnUnpoweredPumpUnderARunOrderAndKeepsAStoppedOneOff() {
        var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, Map.of(1L, inline(OWN)), List.of(),
                WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG).constructed(), WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG).destroyed(),
                WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG).basis()));
        var coordinator = coordinator();
        // Unpowered: an empty metered store in a world whose machines need power.
        ledger.stores(Map.of(1L, com.wormzjl.icheme.science.machine.ElectricStore.Facts.EMPTY));
        var unpowered = new ElectricStores(ledger, d -> d == 1 ? 1L : null, coordinator, () -> ElectricStores.Settings.DEFAULT);
        assertFalse(unpowered.powered(1));
        var run = new MoverOrder(true, Double.NaN);
        unpowered.designs(d -> d == 1 ? run.over(OWN) : null);
        var plans = new HashMap<Long, ShaftPlan>();
        unpowered.plans(line(run.over(OWN)), plans);
        assertEquals(new ShaftPlan(ShaftPlan.Kind.FAILED, 0), plans.get(1L), "unpowered: closed under a run order");
        // Powered (a world whose machines need no power): a stop order keeps it off.
        var powered = new ElectricStores(ledger, d -> d == 1 ? 1L : null, coordinator, () -> new ElectricStores.Settings(2.5, false));
        assertTrue(powered.powered(1));
        var stop = new MoverOrder(false, Double.NaN);
        plans.clear();
        powered.plans(line(stop.over(OWN)), plans);
        assertEquals(new ShaftPlan(ShaftPlan.Kind.FAILED, 1), plans.get(1L), "its registration alone: switched on");
        powered.designs(d -> d == 1 ? stop.over(OWN) : null);
        plans.clear();
        powered.plans(line(stop.over(OWN)), plans);
        assertEquals(new ShaftPlan(ShaftPlan.Kind.FAILED, 0), plans.get(1L), "in force, stopped: it stays off");
    }

    /** The health switches a repaired pump back on only where it is on as it stands in force (its registered function). */
    @Test
    void theHealthSwitchesNoPumpOnThatAStopOrderHolds() {
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        var stop = new MoverOrder(false, Double.NaN).over(OWN);
        var own = new MachineHealth(ledger, d -> d == 1 ? 1L : null, coordinator(), d -> d == 1, d -> d == 1 ? OWN : null, () -> com.wormzjl.icheme.science.machine.Wear.Settings.DEFAULT);
        var plans = new HashMap<Long, ShaftPlan>();
        own.plans(line(stop), plans);
        assertEquals(new ShaftPlan(ShaftPlan.Kind.FAILED, 1), plans.get(1L), "read on its registration: switched back on");
        var inForce = new MachineHealth(ledger, d -> d == 1 ? 1L : null, coordinator(), d -> d == 1, d -> d == 1 ? stop : null, () -> com.wormzjl.icheme.science.machine.Wear.Settings.DEFAULT);
        plans.clear();
        inForce.plans(line(stop), plans);
        assertNull(plans.get(1L), "read in force: the stop order stands");
    }

    /**
     * A repaired pump under a flow order is switched back on: the health compares the solved pump with the control in force
     * (the order's flow over the registration), not with the bare registration, whose flow differs (the parent's review).
     */
    @Test
    void theHealthSwitchesARepairedPumpBackOnUnderAFlowOrder() {
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        var ordered = new MoverOrder(null, .004).over(OWN);
        var stopped = new FlowControl.Pump(.004, 5e5, false);
        var own = new MachineHealth(ledger, d -> d == 1 ? 1L : null, coordinator(), d -> d == 1, d -> d == 1 ? OWN : null, () -> com.wormzjl.icheme.science.machine.Wear.Settings.DEFAULT);
        var plans = new HashMap<Long, ShaftPlan>();
        own.plans(line(stopped), plans);
        assertNull(plans.get(1L), "read on its registration (0.006 m3/s): it would stay stopped");
        var inForce = new MachineHealth(ledger, d -> d == 1 ? 1L : null, coordinator(), d -> d == 1, d -> d == 1 ? ordered : null, () -> com.wormzjl.icheme.science.machine.Wear.Settings.DEFAULT);
        plans.clear();
        inForce.plans(line(stopped), plans);
        assertEquals(new ShaftPlan(ShaftPlan.Kind.FAILED, 1), plans.get(1L), "read in force (0.004 m3/s): switched back on");
    }

    private static PassiveNetwork line(FlowControl control) {
        var model = FluidTestSupport.networkModel();
        var n = new double[model.componentCount()];
        n[n.length - 1] = 1;
        FluidThermodynamics.State water = model.flashTP(298.15, 101325, n, () -> {
        });
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, water, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, water, PassiveNetwork.NodeKind.VOID)), List.of(new PassiveNetwork.Pipe(10, 0, 1, FAT, control)));
    }

    private static WorldTopologyLedger.Registration inline(FlowControl control) {
        var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 0, 0),
                com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE, PhysicalFluidTopology.Direction.EAST, FAT, control).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG), 0);
    }

    private static IslandCoordinator coordinator() {
        return new IslandCoordinator(new IslandCoordinator.Dispatcher() {
            public int availableWorkers() {
                return 64;
            }

            public long nextRequestId() {
                return 1;
            }

            public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) {
                throw new AssertionError("no solve here");
            }

            public void cancel(long request) {
                throw new AssertionError("no solve here");
            }
        }, changed -> {
        }, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()), () -> 0L);
    }
}
