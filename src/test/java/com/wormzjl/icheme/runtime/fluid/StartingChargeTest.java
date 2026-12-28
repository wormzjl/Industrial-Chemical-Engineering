package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.WEST;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A vessel placed holding a charge ({@link StartingCharge}; owner, 2026-12-28): the amounts and the temperature its placing names, the flash's pressure in its volume, booked as one
 * {@code MINT} record at the vessel. The charge is 1,000 mol of a hydrogen of 99.9 % at 313.15 K in 2 m3: 13.0 bar as an ideal gas, a little over as hydrogen.
 */
class StartingChargeTest {
    static final Map<String, Double> HYDROGEN = Map.of("Hydrogen", 999., "CarbonMonoxide", 1.);
    static final StartingCharge CHARGE = new StartingCharge(HYDROGEN, 313.15);
    private static final double VOLUME = 2, HEIGHT = 3;

    private static PhysicalFluidTopology.Position at(int x, int y) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, 0);
    }

    private static List<PhysicalFluidTopology.Port> east() {
        return List.of(new PhysicalFluidTopology.Port(at(0, 64), EAST, PassiveNetwork.PhasePort.BULK));
    }

    /** The amounts and the energy each node's {@code MINT} records booked, on the world list, and how many there were. */
    static final class Mints implements IslandCoordinator.Ports {
        private final IslandCoordinator.Ports inner;
        private final EventPathWorld world;
        final Map<Long, Integer> count = new HashMap<>();
        final Map<Long, double[]> moles = new HashMap<>();
        final Map<Long, Double> energy = new HashMap<>();

        Mints(EventPathWorld world) {
            this.world = world;
            inner = world.cut;
            world.coordinator.ports(this);
        }

        public boolean ready(long island, PassiveNetwork graph, long start) {
            return inner.ready(island, graph, start);
        }

        public Map<Long, com.wormzjl.icheme.science.fluid.network.PortPlan> plans(long island, PassiveNetwork graph, IslandClock.Slice slice) {
            return inner.plans(island, graph, slice);
        }

        public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
            for (var b : result.boundaries()) {
                if (b.kind() != BoundaryTransfer.Kind.MINT) continue;
                count.merge(b.nodeId(), 1, Integer::sum);
                var n = IslandSets.amounts(b.moles(), world.coordinator.model(island), world.model);
                moles.merge(b.nodeId(), n, (a, c) -> {
                    var sum = a.clone();
                    for (int i = 0; i < sum.length; i++) sum[i] += c[i];
                    return sum;
                });
                energy.merge(b.nodeId(), b.totalEnergyJoule(), Double::sum);
            }
            inner.booked(island, graph, start, end, result);
        }

        public void decide() {
            inner.decide();
        }
    }

    /** What vessel {@code id} holds, on the world list. */
    static PassiveNetwork.Reservoir vessel(EventPathWorld w, long id) {
        var island = w.registry.owner(id);
        for (var node : w.onWorld(w.coordinator.observe(island)).graph().reservoirs()) if (node.id() == id) return node;
        throw new AssertionError("vessel " + id + " is in no node of its island");
    }

    static double[] amounts(EventPathWorld w) {
        var n = new double[w.model.componentCount()];
        HYDROGEN.forEach((id, moles) -> n[w.model.components().indexOf(id)] = moles);
        return n;
    }

    private static double sum(double[] values) {
        return Arrays.stream(values).sum();
    }

    @Test void aClosedVesselHoldsTheChargeItIsPlacedWithAndBooksItOnce() {
        var w = new EventPathWorld();
        var mints = new Mints(w);
        var before = w.ledger.snapshot().constructed();
        long drum = w.placeCharged(at(0, 62), east(), VOLUME, HEIGHT, false, CHARGE);
        assertEquals(CHARGE, w.ledger.events().getFirst().edits().getFirst().replacement().charge(), "the queued placing names its charge");
        assertNull(w.registry.registrations().get(drum).charge(), "the registry's own reading of it does not");
        w.place(1, 64, 0, Kind.PIPE, EAST, .05);
        w.runTo(200);
        w.assertKeptUp("the charged drum");
        var held = vessel(w, drum);
        assertArrayEquals(amounts(w), held.inventory().moles(), 1e-9, "exactly the amounts its placing names");
        var alone = w.model.flashTP(313.15, held.state().pressure(), amounts(w), () -> { });
        assertEquals(313.15, held.state().temperature(), 1e-6);
        assertEquals(VOLUME, alone.volume(), 1e-7, "the flash's pressure in the vessel's volume");
        double ideal = 1000 * 8.314462618 * 313.15 / VOLUME;
        assertTrue(held.state().pressure() > ideal && held.state().pressure() < 1.02 * ideal, "a little over the ideal gas's 13.0 bar: " + held.state().pressure());
        assertEquals(alone.internalEnergy(), held.inventory().internalEnergy(), 1e-6 * Math.abs(alone.internalEnergy()));
        assertTrue(held.inventory().rigid(), "a wall that carries its contents");
        assertEquals(1, mints.count.get(drum), "one record at the vessel");
        assertArrayEquals(amounts(w), mints.moles.get(drum), 0);
        assertEquals(held.inventory().internalEnergy(), mints.energy.get(drum), 1e-6 * Math.abs(alone.internalEnergy()));
        var after = w.ledger.snapshot();
        assertArrayEquals(before.moles(), after.constructed().moles(), 0, "the charge is no constructed stock: it is booked once");
        assertEquals(before.totalEnergy(), after.constructed().totalEnergy());
        assertNull(after.active().get(drum).charge(), "applied, the registration names it no more");
        assertTrue(!w.ledger.pending(drum) && !w.ledger.hasPendingEvents());
    }

    /** The drum blows down into an empty one of its size: every mole and the energy its record booked stand in the two, less the work on the air the empty one held off. */
    @Test void itsLedgerClosesWhileItBlowsDownIntoAnEmptyVessel() {
        var w = new EventPathWorld();
        var mints = new Mints(w);
        long drum = w.placeCharged(at(0, 62), east(), VOLUME, HEIGHT, false, CHARGE);
        for (int x = 1; x <= 3; x++) w.place(x, 64, 0, Kind.PIPE, EAST, .05);
        long empty = w.placeVessel(at(4, 62), List.of(new PhysicalFluidTopology.Port(at(4, 64), WEST, PassiveNetwork.PhasePort.BULK)), VOLUME, HEIGHT);
        w.runTo(1200);
        w.assertKeptUp("the blow-down");
        var from = vessel(w, drum);
        var to = vessel(w, empty);
        var charged = amounts(w);
        assertArrayEquals(charged, mints.moles.get(drum), 0);
        double[] left = from.inventory().moles(), right = to.inventory().moles();
        for (int c = 0; c < charged.length; c++) assertEquals(charged[c], left[c] + right[c], 1e-6 * 1000, w.model.components().get(c));
        assertEquals(500, sum(right), 100, "about half of it went over");
        assertEquals(from.state().pressure(), to.state().pressure(), 1e3);
        double given = mints.energy.get(drum), stands = from.inventory().internalEnergy() + to.inventory().internalEnergy();
        // An empty vessel is a slack bag (decision D54): filling it to its wall pushes the ambient out of its 2 m3, and that work leaves with the air.
        assertEquals(given - com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE * VOLUME, stands, 1e-3 * 1000 * 8.314 * 313.15, "a Joule expansion between two walls that take no heat");
        assertEquals(1, mints.count.get(drum));
        assertNull(mints.count.get(empty), "a vessel placed empty books nothing");
    }

    @Test void aRebuildKeepsWhatItHoldsAndGivesNoSecondCharge() {
        var w = new EventPathWorld();
        var mints = new Mints(w);
        long drum = w.placeCharged(at(0, 62), east(), VOLUME, HEIGHT, false, CHARGE);
        w.place(1, 64, 0, Kind.PIPE, EAST, .05);
        // The layout refresh of a vessel whose placing still waits, and that of one that runs.
        for (int k = 1; k <= 2; k++) {
            var r = w.registry.registrations().get(drum);
            var s = r.spec();
            var bigger = new FluidDeviceSpec(VOLUME * (1 + k), s.temperature(), s.pressure(), s.composition(), s.solids(), HEIGHT, false);
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(drum, new WorldTopologyLedger.Registration(r.device(), bigger, r.revision() + 1))), w.ledger.nextIdentity(), null);
            assertTrue(w.ledger.pending(drum));
            w.runTo(200 * k);
        }
        w.assertKeptUp("the rebuilt drum");
        var held = vessel(w, drum);
        assertArrayEquals(amounts(w), held.inventory().moles(), 1e-9);
        assertEquals(3 * VOLUME, held.inventory().volume());
        assertEquals(1, mints.count.get(drum), "booked where it was placed, and never again");
        assertArrayEquals(amounts(w), mints.moles.get(drum), 0);
        var r = w.registry.registrations().get(drum);
        assertThrows(IllegalArgumentException.class, () -> w.registry.submit(List.of(new WorldTopologyLedger.Edit(drum,
                new WorldTopologyLedger.Registration(r.device(), r.spec(), r.revision() + 1, CHARGE))), w.ledger.nextIdentity(), null), "a vessel that stands takes none");
    }

    /** Placed and broken in one batch of the queue: no island books the charge, so the two totals do. */
    @Test void aChargedVesselBrokenBeforeItAppliesIsBuiltAndDestroyed() {
        var w = new EventPathWorld();
        var mints = new Mints(w);
        long drum = w.placeCharged(at(0, 62), east(), VOLUME, HEIGHT, false, CHARGE);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(drum, null)), w.ledger.nextIdentity(), null);
        w.runTo(100);
        assertNull(mints.count.get(drum));
        var books = w.ledger.snapshot();
        assertEquals(1000, sum(books.destroyed().moles()), 1e-9);
        assertArrayEquals(books.destroyed().moles(), books.constructed().moles(), 0);
        assertEquals(books.destroyed().totalEnergy(), books.constructed().totalEnergy());
    }

    @Test void aChargeTheVesselOrTheDataCannotHoldIsRefusedWhereItIsPlaced() {
        assertThrows(IllegalArgumentException.class, () -> new StartingCharge(Map.of("Hydrogen", -1.), 300));
        assertThrows(IllegalArgumentException.class, () -> new StartingCharge(Map.of("Hydrogen", Double.NaN), 300));
        assertThrows(IllegalArgumentException.class, () -> new StartingCharge(Map.of("Hydrogen", Double.POSITIVE_INFINITY), 300));
        assertThrows(IllegalArgumentException.class, () -> new StartingCharge(Map.of(), 300), "a charge of nothing");
        assertThrows(IllegalArgumentException.class, () -> new StartingCharge(Map.of("Hydrogen", 0.), 300));
        assertThrows(IllegalArgumentException.class, () -> new StartingCharge(Map.of("Hydrogen", 1.), Double.NaN));
        var w = new EventPathWorld();
        refused(w, true, CHARGE, "open");
        refused(w, false, new StartingCharge(Map.of("unobtainium", 1.), 300), "unobtainium");
        refused(w, false, new StartingCharge(HYDROGEN, 5), "lies outside");
        refused(w, false, new StartingCharge(Map.of("Hydrogen", 1e8), 300), "highest pressure");
        refused(w, false, new StartingCharge(Map.of("Hydrogen", 1e-9), 300), "least pressure");
        // 2 m3 of a pure compound, half of it liquid at its boiling pressure: a temperature and a pressure do not say how much of it is.
        refused(w, false, new StartingCharge(Map.of("Propane", 1e4), 300), "boils");
        var pipe = PhysicalFluidTopology.Device.builder(1, at(9, 64), Kind.PIPE, EAST, new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1, .05, 1e-5, 0),
                new com.wormzjl.icheme.science.fluid.network.FlowControl.Passive()).build();
        assertTrue(assertThrows(IllegalArgumentException.class, () -> CHARGE.in(null, new WorldTopologyLedger.Registration(pipe, EventPathWorld.nitrogen(), 0, CHARGE), w.model)).getMessage().contains("Only a vessel"));
        assertTrue(!w.ledger.hasPendingEvents() && w.registry.registrations().isEmpty(), "nothing was queued");
    }

    private static void refused(EventPathWorld w, boolean open, StartingCharge charge, String reason) {
        var thrown = assertThrows(IllegalArgumentException.class, () -> w.placeCharged(at(0, 62), east(), VOLUME, HEIGHT, open, charge), reason);
        assertTrue(thrown.getMessage().contains(reason), thrown.getMessage());
    }
}
