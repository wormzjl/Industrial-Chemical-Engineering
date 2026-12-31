package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.port.CheckLaw;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A check valve as a cut between two networks, in a test world (batch 2026-12-25-amine-absorption, {@code CHECK_VALVE_CUT_PLAN.md}). Every line lies
 * along x at one height; the valve points east unless a test turns it.
 */
class CheckCutTest {
    private static final int Y = 64, CYCLE = CheckCut.CYCLE_TICKS;
    private static final double BORE = .1, SECONDS = EventPathWorld.time.seconds(CYCLE);
    private static final PhysicalFluidTopology.Direction EAST = PhysicalFluidTopology.Direction.EAST, WEST = PhysicalFluidTopology.Direction.WEST;

    /** The valve's two ends as the booking recorder reads them. */
    private enum End implements UnitPorts.Nozzle {
        INLET, OUTLET;

        @Override public UnitPorts.Place place() {
            return new UnitPorts.Place(PassiveNetwork.PhasePort.BULK, 0, this == INLET);
        }
    }

    private static PhysicalFluidTopology.Position at(int x, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, Y, z);
    }

    /** A world, one valve under watch and what crossed its two ends. */
    private static final class Rig {
        final EventPathWorld w;
        long id;
        ReactorWorldClosureTest.Booked booked;

        Rig() {
            w = new EventPathWorld();
            w.runTo(100);
        }

        void pipes(int from, int to, int z) {
            for (int x = from; x <= to; x++) w.place(x, Y, z, Kind.PIPE, EAST, BORE);
        }

        /** A check valve that is no unit boundary, as one is fitted. */
        long plain(int x, int z) {
            long pipe = w.place(x, Y, z, Kind.PIPE, EAST, BORE);
            assertTrue(w.registry.installPipeValve(pipe, EAST, PhysicalFluidTopology.Cutoff.CHECK));
            return pipe;
        }

        long check(int x, int z) {
            long pipe = plain(x, z);
            assertTrue(w.unitBoundary(pipe, true));
            return pipe;
        }

        /** Sets or takes off valve {@code valve}'s mark and runs until the edit is in: its networks take it at the end of a slice, a cycle on at the latest. */
        void mark(long valve, boolean on) {
            assertTrue(w.unitBoundary(valve, on));
            long from = w.ledger.onlineTick();
            do w.runTo(w.ledger.onlineTick() + 1); while (w.ledger.pending(valve) && w.ledger.onlineTick() < from + 2L * CYCLE);
            assertFalse(w.ledger.pending(valve), "the edit is in");
        }

        PhysicalFluidTopology.UnitBoundary mark() {
            return w.ledger.active().get(id).device().unitBoundary();
        }

        /** Whether the pipes either side of the valve at {@code x} stand in one network. */
        boolean joined(int x) {
            return w.registry.owner(w.registry.at(at(x - 1, 0)).orElseThrow().device().id()).equals(w.registry.owner(w.registry.at(at(x + 1, 0)).orElseThrow().device().id()));
        }

        long meter(int x, int z, double kg) {
            return w.place(x, Y, z, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kg, new UUID(8, x), 1), null, BORE);
        }

        void source(int x, int z) {
            w.place(x, Y, z, Kind.GENERATOR, EAST, StorageRig.water(0), BORE);
        }

        void sink(int x, int z) {
            w.place(x, Y, z, Kind.VOID, EAST, StorageRig.sink(), BORE);
        }

        /** A closed vessel of {@code volume} m³ of nitrogen at {@code pascal} and 298.15 K, open to {@code face}. */
        long vessel(int x, PhysicalFluidTopology.Direction face, double volume, double pascal) {
            return w.placeCharged(at(x, 0), List.of(new PhysicalFluidTopology.Port(at(x, 0), face, PassiveNetwork.PhasePort.BULK)), volume, 1, false,
                    new StartingCharge(Map.of("Nitrogen", pascal * volume / (8.314462618 * 298.15)), 298.15));
        }

        /** Applies what is placed and watches valve {@code valve}. */
        Rig watch(long valve) {
            id = valve;
            w.runTo(w.ledger.onlineTick() + 1);
            booked = new ReactorWorldClosureTest.Booked(w, id) {
                @Override UnitPorts.Port<?> port(long node) {
                    int slot = UnitPorts.slot(node);
                    return slot == UnitPorts.CHECK_INLET || slot == UnitPorts.CHECK_OUTLET ? new UnitPorts.Port<>(UnitPorts.device(node), slot == UnitPorts.CHECK_INLET ? End.INLET : End.OUTLET, node) : null;
                }
            };
            w.coordinator.ports(IslandCoordinator.Ports.both(w.units(), booked));
            return this;
        }

        void cycles(int n) {
            for (int k = 0; k < n; k++) w.runTo(w.ledger.onlineTick() + CYCLE);
        }
        DesalterUnit.Held stock() {
            var u = w.ledger.check(id);
            return u == null ? DesalterUnit.Held.empty(w.model.componentCount()) : u.stock();
        }

        double kilograms() {
            return w.checks.shown(id).kilograms();
        }

        /** What the valve gave its downstream line in its last cycle, kg/s. */
        double flow() {
            var law = w.checks.law(id);
            return law == null ? 0 : law.swings().last();
        }

        Long side(boolean inlet) {
            return w.registry.portOwner(CheckCut.port(id, inlet));
        }

        PassiveNetwork.Reservoir vessel(long vessel) {
            return StartingChargeTest.vessel(w, vessel);
        }

        /** Over the valve's life what its lines brought less what they took is what stands in it: components, energy, tags. */
        void closes(String label) {
            var held = stock();
            var tm = w.model.tagModel();
            var n = held.account().moles();
            double worst = 0;
            for (int i = 0; i < n.length; i++) worst = Math.max(worst, Math.abs(n[i] - booked.moles[i]));
            assertTrue(worst <= 1e-11 * Math.max(1, booked.grossMoles), label + ": the components close: " + worst + " of " + booked.grossMoles);
            assertEquals(0, java.util.Arrays.stream(w.ledger.snapshot().constructed().moles()).sum(), 1e-9, label + ": nothing is minted, by this valve or in another unit's name");
            double energy = Math.abs(held.account().energy() - booked.energy);
            assertTrue(energy <= 1e-11 * Math.max(1, booked.gross), label + ": the energy closes: " + energy + " of " + booked.gross);
            TagSet set = held.tags() == null ? tm.defaults(n) : AccountTags.onAxis(held.tags(), tm);
            for (int t = 0; t < tm.tagCount(); t++) {
                double brought = 0;
                for (double x : booked.tags[t]) brought += x;
                assertEquals(brought, set.total(t), 1e-11 * Math.max(1, booked.grossMoles), label + ": tag " + tm.tags().get(t).id());
            }
            for (double x : n) assertTrue(x >= 0, label + ": nothing below none");
            assertTrue(w.held.isEmpty(), label + ": no held network: " + w.held);
            assertEquals(0, w.checks.crossed(), label + ": no line ran past a cycle");
        }

        WorldTopologyLedger.Edit metered(int x, int z, double kg) {
            var was = w.registry.at(at(x, z)).orElseThrow();
            return new WorldTopologyLedger.Edit(was.device().id(), new WorldTopologyLedger.Registration(
                    was.device().withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kg, new UUID(8, x), 1)), was.spec(), was.revision() + 1));
        }

        void edit(WorldTopologyLedger.Edit edit) {
            w.registry.submit(List.of(edit), w.ledger.nextIdentity(), null);
        }
    }

    /** Water from 1.5 bar through the valve at x = 2 and a flow valve set to {@code kg} kg/s at x = 4, to 0.95 bar. */
    private static Rig metered(double kg) {
        var rig = new Rig();
        rig.source(0, 0);
        rig.pipes(1, 1, 0);
        long valve = rig.check(2, 0);
        rig.pipes(3, 3, 0);
        rig.meter(4, 0, kg);
        rig.pipes(5, 5, 0);
        rig.sink(6, 0);
        return rig.watch(valve);
    }

    /** Two vessels of {@code volume} m³ with the valve between them, open from the west one to the east one. */
    private static long[] vessels(Rig rig, double volume, double west, double east) {
        long a = rig.vessel(0, EAST, volume, west);
        rig.pipes(1, 1, 0);
        long valve = rig.check(2, 0);
        rig.pipes(3, 3, 0);
        long b = rig.vessel(4, WEST, volume, east);
        rig.watch(valve);
        return new long[] {a, b};
    }

    /** Every mole, joule and tag that came in went out or stands in the valve, over a start, a stop, a start, a reversal and the valve's removal. */
    @Test void theBooksClose() {
        var rig = metered(2);
        rig.cycles(12);
        assertEquals(2, rig.flow(), .02, "it runs");
        rig.closes("a start");
        rig.edit(rig.metered(4, 0, 0));
        rig.cycles(8);
        rig.closes("a stop");
        assertEquals(0, rig.flow(), 1e-6, "it stands");
        rig.edit(rig.metered(4, 0, 2));
        rig.cycles(12);
        assertEquals(2, rig.flow(), .02, "it runs again");
        double before = rig.kilograms();
        assertTrue(before > 0);
        rig.w.registry.togglePipeCutoff(rig.id);
        rig.w.runTo(rig.w.ledger.onlineTick() + 1);
        assertEquals(before, rig.kilograms(), 2 * 2 * SECONDS, "a valve turned round keeps its stock");
        rig.cycles(10);
        rig.closes("a reversal");
        assertEquals(0, rig.flow(), 1e-6, "from 0.95 bar nothing goes to 1.5 bar");
        double[] stands = rig.stock().account().moles(), was = rig.w.ledger.snapshot().destroyed().moles();
        assertTrue(rig.w.registry.removePipeAccessory(rig.id));
        rig.cycles(3);
        assertFalse(rig.w.ledger.checks().containsKey(rig.id), "the valve is gone");
        var gone = rig.w.ledger.snapshot().destroyed().moles();
        // The edit may flush a junction of the lines too: no less than the stock is booked.
        for (int i = 0; i < stands.length; i++) assertTrue(gone[i] - was[i] >= stands[i] * (1 - 1e-9), "its stock is booked as destroyed");
        assertEquals(rig.w.registry.owner(rig.w.registry.at(at(1, 0)).orElseThrow().device().id()), rig.w.registry.owner(rig.w.registry.at(at(3, 0)).orElseThrow().device().id()), "one network again");
    }

    /**
     * Two gas volumes come to rest on either side of the pressure they would share, the lower one over the upper, at whatever size. What the valve let in last and could not give stays in it, at the pressure
     * it came in at, until the line behind stands under that.
     */
    @Test void twoGasVolumesMeet() {
        for (double volume : new double[] {1, 10, 100}) {
            var rig = new Rig();
            long[] v = vessels(rig, volume, 200_000, 100_000);
            rig.cycles(60);
            double west = rig.vessel(v[0]).state().pressure(), east = rig.vessel(v[1]).state().pressure();
            System.out.println("CHECK_VOLUMES " + volume + " m3: west " + west + " Pa, east " + east + " Pa, left " + rig.kilograms() + " kg");
            rig.closes(volume + " m³");
            double left = rig.kilograms();
            assertTrue(west <= east, volume + " m³: the lower one over the upper");
            assertEquals(150_000, west, 12_000, volume + " m³: the west one");
            assertEquals(150_000, east, 12_000, volume + " m³: the east one");
            assertTrue(left <= .02, volume + " m³: left in the valve " + left + " kg");
            rig.cycles(10);
            assertEquals(left, rig.kilograms(), 0, volume + " m³: at rest");
        }
    }

    /** While the downstream vessel stands higher, the upstream one keeps its contents. */
    @Test void nothingComesBack() {
        var rig = new Rig();
        long[] v = vessels(rig, 1, 100_000, 200_000);
        rig.cycles(3);
        double[] west = rig.vessel(v[0]).inventory().moles(), east = rig.vessel(v[1]).inventory().moles();
        rig.cycles(40);
        assertArrayEquals(west, rig.vessel(v[0]).inventory().moles(), 0, "the west vessel's contents, to the bit");
        assertArrayEquals(east, rig.vessel(v[1]).inventory().moles(), 0, "and the east one's");
        assertEquals(0, rig.kilograms(), 0, "nothing stands in the valve");
        assertFalse(rig.w.checks.shown(rig.id).passes());
        rig.closes("the higher vessel downstream");
    }

    /** A pump that pushes against the valve's outlet moves nothing through it. */
    @Test void aPumpAgainstItMovesNothing() {
        var rig = new Rig();
        rig.sink(0, 0);
        rig.pipes(1, 1, 0);
        long valve = rig.check(2, 0);
        rig.pipes(3, 3, 0);
        rig.w.place(4, Y, 0, Kind.PUMP, WEST, BORE);
        rig.pipes(5, 5, 0);
        rig.source(6, 0);
        rig.watch(valve);
        rig.cycles(20);
        rig.closes("a pump against it");
        assertEquals(0, rig.booked.grossMoles, 0, "nothing crossed either end");
    }

    /** The two sides are two networks, and an edit behind the valve leaves the one before it as it is. */
    @Test void twoSidesAreTwoNetworks() {
        var rig = metered(2);
        rig.cycles(10);
        long up = rig.side(true), down = rig.side(false);
        assertNotEquals(up, down);
        assertEquals(java.util.Set.of(up, down), rig.w.registry.islands(rig.id), "the valve's pipe is of both");
        assertEquals(up, rig.w.registry.owner(rig.id), "and reads the line before it");
        rig.edit(rig.metered(4, 0, 1));
        rig.cycles(10);
        assertEquals(up, rig.side(true), "the network before it stands");
        assertNotEquals(down, rig.side(false), "the one behind it is another");
        assertEquals(1, rig.flow(), .01);
        rig.closes("an edit behind it");
    }

    /** Valve {@code rig.id} offers {@code pascal} to the line before it from here to its next cycle, as a valve saved so would after a load. */
    private static void offers(Rig rig, double pascal) {
        var w = rig.w;
        var unit = w.ledger.check(rig.id);
        var s = unit.state();
        var law = s.law();
        var offer = new CheckLaw.Offer(pascal, law.offer().voidFlow(), law.offer().givePressure(), law.offer().giveFlow());
        w.ledger.check(unit.withState(new CheckUnit.State(s.nextCycle(), s.facing(), new CheckLaw.State(law.flowDown(), law.upR(), law.downR(), law.upHeld(), law.downHeld(),
                law.pressure(), law.flow(), law.reached(), law.inlet(), offer, law.swings()), s.taken(), s.given(), s.up(), s.down())));
        w.checks = new CheckCut(w.ledger, w.coordinator, w.registry::portOwner, w.model);
        w.coordinator.ports(IslandCoordinator.Ports.both(w.units(), rig.booked));
    }

    /**
     * An edit whose rebuild a fluid state refuses holds its own network and no more: the valve offers a pressure outside the numerical box, as the one that ended a
     * game on 2026-12-30 did. An edit of the same tick on another network goes in. The refused one is tried again after one interval, then after two, and goes in once
     * the valve's own cycle has stated its offer afresh; nothing is booked or lost.
     */
    @Test void anEditThatCannotBeRebuiltHoldsItsNetworkOnly() {
        var rig = metered(2);
        rig.source(0, 8);
        rig.pipes(1, 1, 8);
        long elsewhere = rig.meter(2, 8, 1);
        rig.pipes(3, 3, 8);
        rig.sink(4, 8);
        rig.cycles(12);
        var w = rig.w;
        // Between two of the valve's cycles.
        w.runTo(w.ledger.onlineTick() + 10);
        assertEquals(2, rig.flow(), .02, "it runs");
        assertTrue(w.held.isEmpty(), "no held network: " + w.held);
        long up = rig.side(true), down = rig.side(false), meter = w.registry.at(at(4, 0)).orElseThrow().device().id();
        java.util.function.LongSupplier tries = () -> w.held.stream().filter(h -> h.island() == down).count();
        offers(rig, 1.2e10);
        rig.edit(rig.metered(4, 0, 1));
        rig.edit(rig.metered(2, 8, .5));
        w.runTo(w.ledger.onlineTick() + 1);
        long refused = w.ledger.onlineTick();
        var status = w.coordinator.observe(down).status();
        assertTrue(status.startsWith("HELD: an edit waits") && status.contains("numerical box"), status);
        assertTrue(w.coordinator.held(down));
        assertFalse(w.coordinator.unsolvable(down), "it is tried again");
        assertFalse(w.coordinator.held(up), "the network before the valve is not held");
        assertTrue(w.ledger.pending(meter), "the edit stays queued");
        assertFalse(w.ledger.pending(elsewhere), "the other network's edit is in");
        w.runTo(refused + 99);
        assertEquals(1, tries.getAsLong(), "tried once: " + w.held);
        offers(rig, 1.2e10);
        w.runTo(refused + 100);
        assertEquals(2, tries.getAsLong(), "and again after one interval: " + w.held);
        // The line before the valve is solved against the offer: its own solver holds it, as it did in that game.
        assertTrue(w.held.stream().allMatch(h -> h.island() == down || h.island() == up), "no other network is held: " + w.held);
        w.runTo(refused + 299);
        assertTrue(w.ledger.pending(meter), "not before two more");
        w.runTo(refused + 300);
        assertFalse(w.ledger.pending(meter), "the edit is in");
        assertEquals(2, tries.getAsLong(), "and was refused no more: " + w.held);
        w.held.clear();
        rig.cycles(15);
        assertEquals(1, rig.flow(), .02, "at the edit's flow");
        rig.closes("a refused edit");
    }

    /** At a storage tank's nozzle, with a second valve right behind it: three networks in a row, and the set flow through all. */
    @Test void itStandsBesideANozzleAndBesideAnother() {
        var rig = new Rig();
        rig.w.storages();
        long tank = rig.w.placeStorage(at(0, 0), StorageRig.PORTS, StorageRig.TANK, new StartingCharge(Map.of("Water", 200_000.), 298.15));
        long first = rig.check(1, 0), second = rig.check(2, 0);
        rig.meter(3, 0, 1);
        rig.pipes(4, 4, 0);
        rig.sink(5, 0);
        rig.watch(second);
        rig.cycles(15);
        assertEquals(1, rig.flow(), .02, "the set flow passes both");
        assertEquals(1, rig.w.checks.law(first).swings().last(), .02);
        assertEquals(rig.w.registry.portOwner(CheckCut.port(first, false)), rig.side(true), "one line between the two");
        assertNotEquals(rig.side(true), rig.side(false));
        assertNotEquals(rig.w.registry.portOwner(CheckCut.port(first, true)), rig.side(true));
        for (var s : rig.w.coordinator.snapshots()) assertTrue(s.graph().reservoirs().stream().noneMatch(n -> n.id() == tank), "the tank is a node of none");
        // A control loop's one process: over any number of check valves in a row, not over a unit.
        long meter = rig.w.registry.at(at(3, 0)).orElseThrow().device().id();
        assertEquals(new PhysicalRegistry.Reach(true, List.of(List.of(first), List.of(second))), rig.w.registry.reach(first, meter));
        assertEquals(new PhysicalRegistry.Reach(false, List.of(List.of(second), List.of(first))), rig.w.registry.reach(meter, first));
        org.junit.jupiter.api.Assertions.assertNull(rig.w.registry.reach(tank, meter), "the tank ends it");
        assertTrue(rig.w.held.isEmpty(), "no held network: " + rig.w.held);
        assertEquals(0, rig.w.checks.crossed());
    }

    /** A pump into forty blocks of line comes to its flow and stays there, with one to two and a half cycles of it in the valve. */
    @Test void aPumpIntoALongLineSettles() {
        var rig = new Rig();
        rig.source(0, 0);
        rig.pipes(1, 1, 0);
        rig.w.place(2, Y, 0, Kind.PUMP, EAST, BORE);
        rig.pipes(3, 3, 0);
        long valve = rig.check(4, 0);
        rig.pipes(5, 44, 0);
        rig.sink(45, 0);
        rig.watch(valve);
        rig.cycles(20);
        double flow = rig.flow();
        System.out.println("CHECK_PUMP flow " + flow + " kg/s, stock " + rig.kilograms() + " kg");
        assertEquals(9.97, flow, .1, "the pump's set flow");
        for (int k = 0; k < 20; k++) {
            rig.cycles(1);
            assertEquals(flow, rig.flow(), .005 * flow, "cycle " + k);
        }
        assertTrue(rig.w.checks.shown(rig.id).settled() && rig.w.checks.shown(rig.id).passes());
        assertTrue(rig.kilograms() >= flow * SECONDS && rig.kilograms() <= 2.5 * flow * SECONDS, "the stock: " + rig.kilograms() / flow / SECONDS + " cycles");
        rig.closes("a pump");
    }

    /** A flow valve behind it holds its flow to a part in a thousand. */
    @Test void aFlowValveBehindItHoldsItsFlow() {
        var rig = metered(2);
        rig.cycles(12);
        for (int k = 0; k < 20; k++) {
            rig.cycles(1);
            assertEquals(2, rig.flow(), .002, "cycle " + k);
        }
        rig.closes("a flow valve");
    }

    /** Two pumps, each with its valve, into one line: both run, and neither swings. */
    @Test void twoPumpsSideBySideSettle() {
        var rig = new Rig();
        var valves = new long[2];
        for (int k = 0; k < 2; k++) {
            int z = 2 * k;
            rig.source(0, z);
            rig.pipes(1, 1, z);
            rig.w.place(2, Y, z, Kind.PUMP, EAST, new FlowControl.Pump(.005, 500_000), null, BORE);
            rig.pipes(3, 3, z);
            valves[k] = rig.check(4, z);
            rig.pipes(5, 5, z);
        }
        rig.w.place(5, Y, 1, Kind.PIPE, EAST, BORE);
        rig.pipes(6, 15, 0);
        rig.sink(16, 0);
        rig.watch(valves[0]);
        rig.cycles(30);
        org.junit.jupiter.api.Assertions.assertNull(rig.w.registry.reach(valves[0], valves[1]), "two pumps' lines are no one process: no way with the flow leads from the one to the other");
        for (long valve : valves) {
            assertEquals(4.985, rig.w.checks.law(valve).swings().last(), .06, "each pump's set flow");
            assertTrue(rig.w.checks.shown(valve).settled(), "settled");
        }
        rig.closes("two pumps");
    }

    /**
     * A vessel of nitrogen at 21.5 bar before a check valve, and a header behind it from which three more let gas to flow valves of .07, .3 and .67 kg/s: U-800's import in small. The short pipe before
     * the valve passes its greatest speed's flow at any pressure of the empty header, and no valve ever gives over what the vessel stands at. Then the flow valves shut until the lines stand full, and open: the flows are back.
     */
    @Test void aHeaderNeverStandsOverWhatFeedsIt() {
        var rig = new Rig();
        long source = rig.vessel(0, EAST, 2000, 2_150_000);
        rig.pipes(1, 1, 0);
        long feed = rig.check(2, 0);
        rig.pipes(3, 6, 0);
        double[] draws = {.07, .3, .67};
        var valves = new long[3];
        for (int k = 0; k < 3; k++) {
            int z = 2 * k;
            if (k > 0) {
                rig.w.place(6, Y, z - 1, Kind.PIPE, EAST, BORE);
                rig.pipes(6, 6, z);
            }
            valves[k] = rig.check(7, z);
            rig.pipes(8, 8, z);
            rig.meter(9, z, draws[k]);
            rig.pipes(10, 10, z);
            rig.sink(11, z);
        }
        rig.watch(feed);
        for (int phase = 0; phase < 3; phase++) {
            for (int n = 0; n < 40; n++) {
                rig.cycles(1);
                double stands = Math.max(rig.vessel(source).state().pressure(), 2_150_000);
                for (long valve : new long[] {feed, valves[0], valves[1], valves[2]}) {
                    var law = rig.w.checks.law(valve);
                    if (law != null && law.offer().giveFlow() > 0) assertTrue(law.offer().givePressure() <= 1.0001 * stands, "phase " + phase + ", cycle " + n + ": a valve gives at " + law.offer().givePressure() + " Pa");
                }
            }
            for (int k = 0; k < 3; k++) assertEquals(phase == 1 ? 0 : draws[k], rig.w.checks.law(valves[k]).swings().last(), .03 * draws[k], "phase " + phase + ", draw " + k);
            for (int k = 0; k < 3; k++) rig.edit(rig.metered(9, 2 * k, phase == 0 ? 0 : draws[k]));
        }
        rig.closes("a header");
    }

    /**
     * A source of 21.5 bar, and behind the check valve an empty pipe and a flow valve into a vessel at 17 bar: the lean solvent's way to an absorber. The pipe shows the pressure it was built with until something
     * passes, and the valve once offered half way between that and its source for good, under the vessel's: nothing ever passed.
     */
    @Test void anEmptyLineBeforeAVesselUnderPressureIsFilledAndPasses() {
        var rig = new Rig();
        rig.vessel(0, EAST, 2000, 2_150_000);
        rig.pipes(1, 1, 0);
        long valve = rig.check(2, 0);
        rig.pipes(3, 4, 0);
        rig.meter(5, 0, .3);
        rig.pipes(6, 6, 0);
        rig.vessel(7, WEST, 2000, 1_700_000);
        rig.watch(valve);
        rig.cycles(30);
        assertEquals(.3, rig.w.checks.law(valve).swings().last(), .01, "the flow valve's set");
        assertTrue(rig.w.checks.law(valve).offer().givePressure() <= 2_150_000 * 1.0001, "and no more pressure than the source has");
        rig.closes("an empty line");
    }

    /** The line behind the valve is held: the valve fills to its limit and shuts, the line before it is not held, and once the held one recovers the flow is back. */
    @Test void aHeldLineStopsWhatFeedsItAndNothingElse() {
        var rig = metered(2);
        rig.cycles(12);
        rig.w.beforeSolves = () -> rig.w.failing.add(rig.side(false));
        rig.edit(rig.metered(4, 0, 1.5));
        rig.cycles(20);
        assertTrue(rig.w.coordinator.held(rig.side(false)), "the line behind it is held: " + rig.w.coordinator.observe(rig.side(false)).status());
        assertFalse(rig.w.coordinator.held(rig.side(true)), "the one before it is not");
        double full = rig.kilograms();
        assertTrue(full <= 4.5 * 2 * SECONDS, "no more than its limit and a cycle stands in it: " + full + " kg");
        rig.cycles(5);
        assertEquals(full, rig.kilograms(), 1e-9, "and it takes nothing more");
        rig.w.beforeSolves = () -> { };
        rig.w.failing.clear();
        rig.w.held.clear();
        // A held network is asked again at most 64 cycles after its last failure.
        rig.cycles(90);
        assertFalse(rig.w.coordinator.held(rig.side(false)), "it recovers");
        assertEquals(1.5, rig.flow(), .02);
        rig.w.held.clear();
        rig.closes("a held line");
    }

    /**
     * Two valves feed one line, which was held while their cycles ran on. It recovers, stands full and catches up, though the line before one of the valves is late: that line may be waiting for this one
     * through the other valve, and the reaction test world stood still for good on such a ring (batch 2026-12-31-hold-17039).
     */
    @Test void aLineBehindTwoValvesCatchesUpThoughOneOfItsSourcesIsLate() {
        var rig = new Rig();
        var valves = new long[2];
        for (int k = 0; k < 2; k++) {
            int z = 2 * k;
            rig.source(0, z);
            rig.pipes(1, 1, z);
            rig.meter(2, z, 1);
            rig.pipes(3, 3, z);
            valves[k] = rig.check(4, z);
            rig.pipes(5, 5, z);
        }
        rig.w.place(5, Y, 1, Kind.PIPE, EAST, BORE);
        rig.pipes(6, 6, 0);
        rig.meter(7, 0, 1.5);
        rig.pipes(8, 8, 0);
        rig.sink(9, 0);
        rig.watch(valves[1]);
        rig.cycles(12);
        rig.w.beforeSolves = () -> rig.w.failing.add(rig.side(false));
        rig.edit(rig.metered(7, 0, 0));
        rig.cycles(20);
        assertTrue(rig.w.coordinator.held(rig.side(false)), "the line behind them is held");
        long line = rig.side(false), late = rig.side(true);
        // From here on the source's line stands at a fence.
        rig.w.coordinator.fence(UUID.randomUUID(), rig.w.ledger.onlineTick() + CYCLE / 2, List.of(late));
        rig.w.beforeSolves = () -> { };
        rig.w.failing.clear();
        rig.cycles(90);
        long stands = rig.w.coordinator.observe(late).clock().committedTick();
        assertTrue(stands < rig.w.ledger.onlineTick() - 80 * CYCLE, "one source is late, at " + stands);
        assertTrue(rig.w.coordinator.certified(line), rig.w.coordinator.observe(line).status());
        assertTrue(rig.w.coordinator.observe(line).clock().committedTick() >= stands, "the line has caught up with it: " + rig.w.describe(line));
    }

    /** A steady flow through the valve costs no solve: fifty cycles on certified lines. */
    @Test void aSteadyLineRests() {
        var rig = metered(2);
        rig.cycles(60);
        long solves = rig.w.requests;
        rig.cycles(50);
        assertEquals(solves, rig.w.requests, "no line solves");
        assertEquals(2, rig.flow(), .01);
        rig.closes("at rest");
    }

    /**
     * A pump warms what it passes a little, and by a little less or more each time its line is solved. The line behind the valve once planned its cycle on the stock with what had come in since the
     * cycle, whose answer was another than the cycle's own: it was woken for a new makeup at every cycle and kept its old one, 50 solves in 60 cycles at a flow that never moved.
     */
    @Test void aLineBehindAPumpRests() {
        var rig = new Rig();
        rig.source(0, 0);
        rig.pipes(1, 1, 0);
        rig.w.place(2, Y, 0, Kind.PUMP, EAST, new FlowControl.Pump(.01, 500_000), null, BORE);
        rig.pipes(3, 3, 0);
        long valve = rig.check(4, 0);
        rig.pipes(5, 5, 0);
        rig.meter(6, 0, 2);
        rig.pipes(7, 7, 0);
        rig.sink(8, 0);
        rig.watch(valve);
        rig.cycles(80);
        long solves = rig.w.requests;
        rig.cycles(60);
        assertTrue(rig.w.requests - solves <= 16, "the two lines solve now and then: " + (rig.w.requests - solves));
        assertEquals(2, rig.flow(), .01);
        rig.closes("behind a pump");
    }

    /**
     * The mark set and taken off while water runs. A plain valve holds nothing and stands in one network; marked, it parts it; its mark taken off, it lets nothing more in, passes
     * on what it holds and joins. Nothing is destroyed at either change, and the books close over the lot.
     */
    @Test void markingAndUnmarkingARunningLineDestroysNothing() {
        var rig = new Rig();
        rig.source(0, 0);
        rig.pipes(1, 1, 0);
        long valve = rig.plain(2, 0);
        rig.pipes(3, 3, 0);
        rig.meter(4, 0, 2);
        rig.pipes(5, 5, 0);
        rig.sink(6, 0);
        rig.watch(valve);
        rig.cycles(10);
        var destroyed = rig.w.ledger.snapshot().destroyed().moles().clone();
        assertTrue(rig.joined(2), "one network");
        assertEquals(PhysicalFluidTopology.UnitBoundary.NONE, rig.mark());
        assertNull(rig.w.ledger.check(valve), "it holds nothing");
        assertFalse(rig.w.unitBoundary(valve, false), "nothing to take off");
        for (int round = 0; round < 2; round++) {
            assertTrue(rig.w.unitBoundary(valve, true));
            assertFalse(rig.w.unitBoundary(valve, true), "queued once");
            assertEquals(PhysicalFluidTopology.UnitBoundary.NONE, rig.mark(), "a queued engine event");
            rig.w.runTo(rig.w.ledger.onlineTick() + 1);
            assertEquals(PhysicalFluidTopology.UnitBoundary.MARKED, rig.mark());
            assertFalse(rig.joined(2), "two networks");
            rig.cycles(12);
            assertEquals(2, rig.flow(), .02, "it runs, round " + round);
            rig.closes("marked, round " + round);
            double held = rig.kilograms(), came = rig.booked.grossMoles;
            assertTrue(held > 1);
            rig.mark(valve, false);
            assertEquals(PhysicalFluidTopology.UnitBoundary.JOINING, rig.mark());
            assertFalse(rig.joined(2), "it still parts its line");
            assertTrue(rig.kilograms() > .5 * held, "its stock stands");
            int cycles = 0;
            for (double last = rig.kilograms(); rig.mark() == PhysicalFluidTopology.UnitBoundary.JOINING; cycles++) {
                assertTrue(cycles < 30, "still joining with " + rig.kilograms() + " kg");
                rig.cycles(1);
                assertTrue(rig.kilograms() <= last, "it takes nothing more: " + last + " to " + rig.kilograms());
                last = rig.kilograms();
            }
            assertEquals(PhysicalFluidTopology.UnitBoundary.NONE, rig.mark());
            assertTrue(rig.joined(2), "one network again");
            assertTrue(rig.kilograms() <= CheckCut.TRACE_KG, "what stands in it: " + rig.kilograms());
            assertTrue(rig.booked.grossMoles > came);
            rig.closes("joined, round " + round);
            assertArrayEquals(destroyed, rig.w.ledger.snapshot().destroyed().moles(), "nothing is destroyed on a setting");
            rig.cycles(5);
            rig.closes("a line again, round " + round);
        }
    }

    /** A joining valve whose line takes nothing holds what it has until the line does; marked again meanwhile it is a boundary again with the same stock. One that never passed anything joins at once. */
    @Test void aJoiningValveKeepsWhatItsLineDoesNotTake() {
        var rig = metered(2);
        rig.cycles(12);
        rig.edit(rig.metered(4, 0, 0));
        rig.cycles(8);
        double held = rig.kilograms();
        assertTrue(held > 0);
        assertTrue(rig.w.unitBoundary(rig.id, false));
        rig.cycles(20);
        assertEquals(PhysicalFluidTopology.UnitBoundary.JOINING, rig.mark(), "a shut line takes nothing");
        assertEquals(held, rig.kilograms(), 1e-3 * held);
        rig.mark(rig.id, true);
        assertEquals(PhysicalFluidTopology.UnitBoundary.MARKED, rig.mark());
        assertTrue(rig.kilograms() >= held * (1 - 1e-3), "its stock stands");
        rig.mark(rig.id, false);
        rig.edit(rig.metered(4, 0, 2));
        rig.cycles(30);
        assertEquals(PhysicalFluidTopology.UnitBoundary.NONE, rig.mark(), "it joins once the line takes its stock, " + rig.kilograms() + " kg");
        assertTrue(rig.joined(2));
        rig.closes("joined late");

        var shut = new Rig();
        vessels(shut, 1, 1e5, 2e5);
        shut.cycles(3);
        shut.mark(shut.id, false);
        shut.cycles(2);
        assertEquals(PhysicalFluidTopology.UnitBoundary.NONE, shut.mark(), "nothing to pass on");
        assertTrue(shut.joined(2));
        shut.cycles(5);
        assertTrue(shut.w.held.isEmpty(), "no held network: " + shut.w.held);
        assertEquals(0, shut.booked.grossMoles, 0, "and nothing went back");
    }

    /**
     * Every pipe beside a marked valve reads the flow, toward the valve as positive, whichever end the line was built from. The half next to an inlet's port once read nothing at all, a unit's as a
     * marked valve's, and the whole line before it read backwards, which a flow loop refuses.
     */
    @Test void aMeterReadsOnEitherSideOfIt() {
        for (boolean back : new boolean[] {false, true}) for (boolean metered : new boolean[] {true, false}) {
            var rig = new Rig();
            long[] ids = new long[8];
            for (int k = 0; k < 8; k++) {
                int x = back ? 7 - k : k;
                if (x == 0) rig.source(0, 0);
                else if (x == 7) rig.sink(7, 0);
                else if (x == 2 && metered) rig.meter(2, 0, 2);
                else if (x == 4) ids[x] = rig.check(4, 0);
                else ids[x] = rig.w.place(x, Y, 0, Kind.PIPE, EAST, BORE);
            }
            rig.watch(ids[4]);
            rig.cycles(40);
            double flow = rig.w.registry.pipeReading(ids[6]).massFlow(), before = Double.MAX_VALUE;
            assertTrue(flow > 1.99, "it flows: " + flow);
            for (int x = 3; x < 7; x++) {
                var reading = rig.w.registry.pipeReading(ids[x]);
                org.junit.jupiter.api.Assertions.assertNotNull(reading, "pipe " + x + " reads");
                assertEquals(flow, reading.massFlow(), 5e-3 * flow, "pipe " + x + (back ? ", built from the sink" : ", built from the source"));
                assertTrue(reading.pressure() < before + 50, "the pressure falls along the line: " + before + " to " + reading.pressure());
                before = reading.pressure();
            }
            rig.closes("read");
        }
    }

    /** One line with a boundary, a joining valve and a plain one: a save keeps each as it is, by its state and by its facts, and the joining one goes on to join. */
    @Test void aSaveKeepsEachMark() {
        var rig = new Rig();
        rig.source(0, 0);
        rig.pipes(1, 1, 0);
        long marked = rig.check(2, 0);
        rig.pipes(3, 3, 0);
        long plain = rig.plain(4, 0);
        rig.pipes(5, 5, 0);
        long leaving = rig.check(6, 0);
        rig.pipes(7, 7, 0);
        rig.meter(8, 0, 1);
        rig.pipes(9, 9, 0);
        rig.sink(10, 0);
        rig.watch(marked);
        rig.cycles(40);
        rig.mark(leaving, false);
        var marks = Map.of(marked, PhysicalFluidTopology.UnitBoundary.MARKED, plain, PhysicalFluidTopology.UnitBoundary.NONE, leaving, PhysicalFluidTopology.UnitBoundary.JOINING);
        marks.forEach((id, mark) -> assertEquals(mark, rig.w.ledger.active().get(id).device().unitBoundary()));
        assertEquals(java.util.Set.of(marked, leaving), rig.w.ledger.checks().keySet(), "a plain valve holds nothing");
        var entries = rig.w.entries();
        byte[] bytes = FluidCheckpointCodec.encodeTopology(rig.w.ledger.snapshot());
        var saved = FluidCheckpointCodec.decodeTopology(bytes, rig.w.ledger.onlineTick(), key -> rig.w.model);
        assertArrayEquals(bytes, FluidCheckpointCodec.encodeTopology(saved), "what is read is what was written, to the bit");
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(entries), Optional.of(rig.w.ledger.snapshot()), rig.w.ledger.onlineTick(), key -> key.on(rig.w.model)));
        var core = store.image().core().copy();
        core.putInt("StateFormat", FluidCheckpointCodec.VERSION + 1);
        CheckpointImages.reseal(core);
        var facts = FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core, store.image().packs())).load(core, key -> key.on(rig.w.model), EventPathWorld.CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS, facts.route(), facts.reason());
        for (var next : List.of(new EventPathWorld(1, saved, entries), new EventPathWorld(1, facts.world().orElseThrow(), facts.checkpoint().islands()))) {
            marks.forEach((id, mark) -> assertEquals(mark, next.ledger.active().get(id).device().unitBoundary()));
            for (long id : List.of(marked, leaving)) assertArrayEquals(rig.w.ledger.check(id).stock().account().moles(), next.ledger.check(id).stock().account().moles(), 0, "the stock");
            next.runTo(next.ledger.onlineTick() + 60L * CYCLE);
            assertTrue(next.held.isEmpty(), "no held network: " + next.held);
            assertEquals(PhysicalFluidTopology.UnitBoundary.NONE, next.ledger.active().get(leaving).device().unitBoundary(), "it joined");
            assertEquals(1, next.checks.law(marked).swings().last(), .02, "the boundary runs on");
        }
    }

    /** A save keeps the stock to the bit, with its state and by its facts alone; loaded, the valve runs on. */
    @Test void aSaveKeepsItsStock() {
        for (int off : new int[] {0, 37}) {
            var rig = metered(2);
            rig.cycles(12);
            rig.w.runTo(rig.w.ledger.onlineTick() + off);
            var entries = rig.w.entries();
            var stock = rig.stock();
            assertTrue(rig.kilograms() > 0);
            byte[] bytes = FluidCheckpointCodec.encodeTopology(rig.w.ledger.snapshot());
            var saved = FluidCheckpointCodec.decodeTopology(bytes, rig.w.ledger.onlineTick(), key -> rig.w.model);
            assertArrayEquals(bytes, FluidCheckpointCodec.encodeTopology(saved), "what is read is what was written, to the bit");
            assertEquals(rig.w.ledger.check(rig.id).state(), saved.checks().get(rig.id).state(), "its cycle");
            var store = FluidCheckpointStore.memory();
            store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(entries), Optional.of(rig.w.ledger.snapshot()), rig.w.ledger.onlineTick(), key -> key.on(rig.w.model)));
            var core = store.image().core().copy();
            core.putInt("StateFormat", FluidCheckpointCodec.VERSION + 1);
            CheckpointImages.reseal(core);
            var facts = FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core, store.image().packs())).load(core, key -> key.on(rig.w.model), EventPathWorld.CATALOG);
            assertEquals(FluidCheckpointStore.Route.FACTS, facts.route(), facts.reason());
            for (var next : List.of(new EventPathWorld(1, saved, entries), new EventPathWorld(1, facts.world().orElseThrow(), facts.checkpoint().islands()))) {
                var kept = next.ledger.check(rig.id).stock();
                assertArrayEquals(stock.account().moles(), kept.account().moles(), 0, "the stock");
                assertEquals(stock.account().energy(), kept.account().energy(), 0, "and its energy");
                next.runTo(next.ledger.onlineTick() + 15L * CYCLE);
                assertTrue(next.held.isEmpty(), "no held network: " + next.held);
                assertEquals(2, next.checks.law(rig.id).swings().last(), .02, "it runs on");
            }
        }
    }
}
