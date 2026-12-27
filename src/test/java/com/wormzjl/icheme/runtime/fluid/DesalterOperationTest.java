package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ReliefValveGeometry;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.world.level.block.VesselPorts;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The desalter as a simulated boundary unit (batch 2026-11-26-desalter-unit, {@code DESALTER_UNIT_PLAN.md} section 10): a
 * 2 by 6 m desalter whose shape runs at 1000 kPa (a test value), fed pentane with water from a generator through its crude
 * inlet and water through its wash inlet, its oil and brine outlets drained to voids at the ambient, each on one 0.05 m pipe
 * block.
 */
class DesalterOperationTest {
    static final EquipmentShape SMALL = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 2, 6, EquipmentShape.Heading.NORTH, 0);
    static final double SET = 1e6;

    static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, z);
    }

    /**
     * The desalter, fed crude of water mole fraction {@code water} (the rest pentane) at {@code pressure} Pa through its crude
     * inlet, its crude valve set to {@code feed} kg/s; with {@code ratio} above 0 its wash inlet piped to water at
     * {@code washPressure} Pa and its wash valve at that ratio; its outlets to voids at 1 atm, each on one pipe block.
     */
    static long desalter(EventPathWorld w, double water, double pressure, double feed, double ratio, double washPressure) {
        return desalter(w, water, pressure, feed, ratio, washPressure, false);
    }

    /**
     * As the overload before; with {@code stopped} each outlet's line runs a pipe block into a pump set to no flow and its
     * void past it, so the junction between the port and the pump is one no source drives.
     */
    static long desalter(EventPathWorld w, double water, double pressure, double feed, double ratio, double washPressure, boolean stopped) {
        double[] crude = new double[w.model.components().size()];
        crude[w.model.components().indexOf("N-pentane")] = 1 - water;
        crude[w.model.components().indexOf("Water")] = water;
        return desalter(w, crude, Map.of(), pressure, feed, ratio, washPressure, stopped);
    }

    /** As the overload before, fed crude of mole fractions {@code crude} on the world list with the stated contents {@code contents} (kg per kg by tag and compound). */
    static long desalter(EventPathWorld w, double[] crude, Map<String, Map<String, Double>> contents, double pressure, double feed, double ratio, double washPressure, boolean stopped) {
        var ports = VesselPorts.of(SMALL, BlockPos.ZERO, p -> at(p.getX(), p.getY(), p.getZ()));
        var cell = ShapeRasterizer.fluidCell(SMALL);
        long id = w.placeDesalter(at(cell.x(), cell.y(), cell.z()), ports, SMALL.fluidGeometry(), SMALL.gridArea(), SET, feed, ratio);
        double[] wash = new double[w.model.components().size()];
        wash[w.model.components().indexOf("Water")] = 1;
        double[] nitrogen = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition();
        int inlets = 0;
        for (var port : ports) {
            var c = port.cell();
            var f = port.face();
            boolean inlet = port.port() == PassiveNetwork.PhasePort.BULK, washing = inlet && inlets++ == 1;
            if (washing && !(ratio > 0)) continue;
            var source = washing ? new FluidDeviceSpec(1, 298.15, washPressure, wash) : new FluidDeviceSpec(1, 298.15, pressure, crude).withContents(contents);
            w.place(c.x() + f.x, c.y() + f.y, c.z() + f.z, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
            int k = 2;
            if (!inlet && stopped) {
                w.place(c.x() + k * f.x, c.y() + k * f.y, c.z() + k * f.z, Kind.PUMP, f, new FlowControl.Pump(0, 5e5), null, .05);
                k++;
            }
            w.place(c.x() + k * f.x, c.y() + k * f.y, c.z() + k * f.z, inlet ? Kind.GENERATOR : Kind.VOID, PhysicalFluidTopology.Direction.NORTH,
                    inlet ? source : new FluidDeviceSpec(1, 298.15, 101325, nitrogen), .05);
        }
        return id;
    }

    /**
     * Step 5 (plan section 4.3): each port node stands at the ambient and is its island's first boundary, so every junction of a
     * port island is built as a placeholder and none is built on the port's nitrogen. An inlet's junctions are driven by the
     * feed and hold no nitrogen. The outlets' lines run into a stopped pump, so a junction no source drives stands before it:
     * it stays a placeholder (its buffer the mint's guess, which it discards for what first reaches it), never a fluid.
     */
    /**
     * D17 (batch 2026-12-10-test-world-utilities): each port island of a running unit replays to the unit's next cycle and not
     * past it, as a cooling tower's (ReplayThroughTest holds the coordinator to the bound); from a committed tick past a
     * cycle that has not run, to the cycle after it.
     */
    @Test
    void aPortIslandReplaysToTheUnitsNextCycle() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .05, 14e5, 20, .05, 14e5);
        w.runTo(4000);
        long next = w.cut.operation().nextCycle(id);
        assertTrue(next < Long.MAX_VALUE, "the unit runs");
        for (var n : DesalterCut.Nozzle.values()) {
            Long island = w.registry.portOwner(DesalterCut.identity(id, n, true));
            if (island == null) continue;
            var graph = w.coordinator.observe(island).graph();
            assertEquals(next, w.cut.replayThrough(island, graph, next - 1), n + ": to the next cycle");
            assertEquals(com.wormzjl.icheme.science.plant.port.PortAccounts.cycleAfter(next + 1), w.cut.replayThrough(island, graph, next + 1), n + ": from past it, to the cycle after");
        }
    }

    @Test
    void thePortIslandsAreBuiltOnTheAmbient() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .05, 14e5, 20, .05, 14e5, true);
        w.runTo(400);
        for (var n : DesalterCut.Nozzle.values()) {
            Long island = w.registry.portOwner(DesalterCut.identity(id, n, true));
            assertNotNull(island, n + ": its port node is in an island");
            // On the island's own compound list: one that does not list nitrogen holds none.
            int nitrogen = w.coordinator.model(island).components().indexOf("Nitrogen"), junctions = 0, placeholders = 0;
            for (var node : w.coordinator.observe(island).graph().reservoirs()) {
                if (node.kind() != PassiveNetwork.NodeKind.JUNCTION) continue;
                junctions++;
                if (node.inventory().placeholder()) placeholders++;
                else if (nitrogen >= 0) assertEquals(0, node.inventory().moles()[nitrogen], 0, n + ": junction " + node.id() + " holds no nitrogen");
            }
            System.out.println("PORT_ISLAND nozzle=" + n + " compounds=" + w.coordinator.model(island).components() + " junctions=" + junctions + " placeholders=" + placeholders);
            if (!n.inlet()) {
                assertTrue(junctions > 0, n + ": the outlet's line has a junction");
                assertEquals(junctions, placeholders, n + ": nothing has reached the outlet's line, its junctions placeholders");
            }
        }
    }

    /** The unit's holdings summed: its moles on the world list, then its energy, J. */
    static double[] held(EventPathWorld w, long id) {
        var u = w.ledger.desalter(id);
        double[] out = new double[w.model.components().size() + 1];
        if (u == null) return out;
        for (var h : u.holdings()) {
            var m = h.account().moles();
            for (int i = 0; i < m.length; i++) out[i] += m[i];
            out[m.length] += h.account().energy();
        }
        return out;
    }

    /**
     * What the port islands booked on a unit's accounts, each booking once (its logs, read each tick before they are pruned):
     * the moles and energy that entered the inlet accounts and left the outlet accounts. A cycle's take and credit are
     * one-tick moves inside the unit (an account to the contents and back) and cancel.
     */
    static final class Bookings {
        final Set<String> seen = new HashSet<>();
        final double[] in, out;
        /** The same by nozzle, in {@link DesalterCut.Nozzle}'s order. */
        final double[][] by;

        Bookings(int components) {
            in = new double[components + 1];
            out = new double[components + 1];
            by = new double[DesalterCut.Nozzle.values().length][components + 1];
        }

        void read(EventPathWorld w, long id) {
            for (var e : w.cut.logs(id)) {
                if (e.start() == e.end()) continue;
                if (!seen.add(e.nozzle() + ":" + e.start() + ":" + e.end() + ":" + e.arrival() + ":" + Double.doubleToLongBits(e.mass()))) continue;
                assertEquals(e.nozzle().inlet(), e.arrival(), "an island's booking enters an inlet account or leaves an outlet account");
                double[] into = e.arrival() ? in : out, nozzle = by[e.nozzle().ordinal()];
                var m = e.moles();
                for (int i = 0; i < m.length; i++) { into[i] += m[i]; nozzle[i] += m[i]; }
                into[m.length] += e.energy();
                nozzle[m.length] += e.energy();
            }
        }

        void reset() {
            java.util.Arrays.fill(in, 0);
            java.util.Arrays.fill(out, 0);
            for (var row : by) java.util.Arrays.fill(row, 0);
        }
    }

    /** The unit's contents' volume by its table in force, m³; NaN without one. */
    static double volume(EventPathWorld w, long id) {
        var r = w.cut.operation().reading(id);
        if (r == null || r.volumes() == null) return Double.NaN;
        return r.volumes()[0] + r.volumes()[1] + r.volumes()[2];
    }

    /** The mass flow, kg/s, of the port valve of {@code nozzle} over its island's last slice. */
    static double flow(EventPathWorld w, long id, DesalterCut.Nozzle nozzle) {
        long node = DesalterCut.identity(id, nozzle, true);
        Long island = w.registry.portOwner(node);
        return island == null || w.coordinator.lastResult(island).isEmpty() ? Double.NaN : DesalterCutTest.planned(w, island, node);
    }

    static double mass(EventPathWorld w, long id, DesalterCut.Nozzle nozzle) {
        var u = w.ledger.desalter(id);
        if (u == null) return 0;
        double kg = 0;
        var m = u.held(nozzle).account().moles();
        var weights = w.model.molecularWeights();
        for (int i = 0; i < m.length; i++) kg += m[i] * weights[i];
        return kg;
    }

    /**
     * Gate 2: steady state at 20 kg/s of crude with 5 % wash, over 200 cycles. The vessel stands full at its set (the volume
     * within 0.5 m³ of its capacity, the table at the set), the free water at its set volume, and the accounts and the
     * contents close on what the port islands booked, by component and energy (the field's heat counted in): the cycle
     * moves material and energy only between its holdings.
     */
    @Test
    void theUnitHoldsItsSetAndItsLayerAndClosesOnItsBookings() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .05, 14e5, 20, .05, 14e5);
        w.runTo(20000);
        var geometry = SMALL.fluidGeometry();
        var spec = w.registry.registrations().get(id).spec();
        double capacity = geometry.capacity(), layer = geometry.volumeAt(spec.interfaceSet());
        int n = w.model.components().size();
        var bookings = new Bookings(n);
        bookings.read(w, id);
        bookings.reset();
        double[] start = held(w, id);
        double heat = w.cut.operation().heated(id);
        long from = w.ledger.onlineTick();
        double lowest = Double.POSITIVE_INFINITY, highest = Double.NEGATIVE_INFINITY, water = 0;
        int samples = 0;
        while (w.ledger.onlineTick() < from + 200L * DesalterOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(w, id);
            double v = volume(w, id);
            lowest = Math.min(lowest, v);
            highest = Math.max(highest, v);
            var r = w.cut.operation().reading(id);
            if (r != null && r.volumes() != null) {
                water += r.volumes()[2];
                samples++;
            }
        }
        double[] end = held(w, id);
        double given = w.cut.operation().heated(id) - heat;
        var reading = w.cut.operation().reading(id);
        double through = 0, worst = 0;
        for (int i = 0; i < n; i++) through = Math.max(through, bookings.in[i]);
        for (int i = 0; i < n; i++) worst = Math.max(worst, Math.abs(end[i] - start[i] - bookings.in[i] + bookings.out[i]) / through);
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / Math.max(Math.abs(bookings.in[n]), Math.abs(given));
        System.out.println("UNIT_STEADY volume=[" + lowest + "," + highest + "] capacity=" + capacity + " water=" + water / samples + " layer=" + layer
                + " moles=" + worst + " energy=" + energy + " heat=" + given + " T=" + reading.temperature() + " oil=" + flow(w, id, DesalterCut.Nozzle.OIL)
                + " brine=" + flow(w, id, DesalterCut.Nozzle.BRINE) + " crude=" + flow(w, id, DesalterCut.Nozzle.CRUDE) + " wash=" + flow(w, id, DesalterCut.Nozzle.WASH)
                + " notices=" + reading.notices());
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(SET, reading.pressure(), 0, "the table at the set");
        assertEquals(capacity, lowest, .5, "the vessel full");
        assertEquals(capacity, highest, .5, "the vessel full");
        assertEquals(layer, water / samples, 1e-3 * layer, "the free water at its set volume");
        assertTrue(worst <= 1e-9, "the moles close: " + worst);
        assertTrue(energy <= 1e-9, "the energy closes: " + energy);
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        assertEquals(0, w.cut.clamped(), "no account's clamp made moles");
        w.assertKeptUp("a desalter unit at steady state");
    }

    /**
     * WP6 E, option (a) (2026-11-27): a safety valve fitted on a unit desalter's reserved flange stays an optional fitting
     * that never lifts. The unit vessel is no island node (only its four cut nozzles join an island), so no relief stub is
     * built for it, and the unit's cycle holds its set, which the edits keep below the valve's. The unit runs its cycle with
     * no hold, no relief connection is compiled, and a pipe on the valve's outlet to a void at the ambient carries nothing.
     */
    @Test
    void aSafetyValveOnTheUnitStaysFittedAndNeverLifts() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .05, 14e5, 20, .05, 14e5);
        var place = ReliefValveGeometry.of(SMALL);
        assertNotNull(place, "the desalter's flange takes a safety valve");
        int[] c = place.cell(), f = place.face();
        var face = Arrays.stream(PhysicalFluidTopology.Direction.values()).filter(d -> d.x == f[0] && d.y == f[1] && d.z == f[2]).findFirst().orElseThrow();
        // Fitted as Placement.reliefValve fits it: a relief port on the vapour space, at the set it starts at.
        var record = w.registry.registrations().get(id);
        var ports = new ArrayList<>(record.device().ports());
        ports.add(new PhysicalFluidTopology.Port(at(c[0], c[1], c[2]), face, PassiveNetwork.PhasePort.VAPOR, PhysicalFluidTopology.ConnectionRole.RELIEF));
        double set = Placement.fittedRelief(record.spec());
        assertTrue(set > SET, "the valve's set stands above the unit's: " + set);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(
                record.device().withPlacement(record.device().position(), ports), record.spec().withRelief(set, null), record.revision() + 1))), w.ledger.nextIdentity(), null);
        // Its outlet piped to a void at the ambient.
        long pipe = w.place(c[0] + f[0], c[1] + f[1], c[2] + f[2], Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(c[0] + 2 * f[0], c[1] + 2 * f[1], c[2] + 2 * f[2], Kind.VOID, PhysicalFluidTopology.Direction.NORTH,
                new FluidDeviceSpec(1, 298.15, 101325, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition()), .05);
        w.runTo(20000);
        var reading = w.cut.operation().reading(id);
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(set, w.registry.registrations().get(id).spec().relief(), 0, "the valve stays fitted");
        assertEquals(SET, reading.pressure(), 0, "the unit's table at its set, below the valve's");
        long stub = PhysicalFluidTopology.reliefIdentity(id);
        for (var s : w.coordinator.snapshots())
            assertTrue(s.graph().pipes().stream().noneMatch(p -> p.id() == stub), "no relief connection in island " + s.id());
        Long line = w.registry.owner(pipe);
        String status = "-";
        double carried = 0;
        if (line != null) {
            var s = w.coordinator.snapshots().stream().filter(x -> x.id() == line).findFirst().orElseThrow();
            status = s.status();
            assertTrue(s.lastResult().isPresent(), "the outlet line's island solves: " + status);
            for (double m : s.lastResult().get().averageMassFlows()) carried = Math.max(carried, Math.abs(m));
            assertEquals(0, carried, 1e-9, "nothing passes the valve's outlet line");
        }
        System.out.println("UNIT_PSV set=" + set + " P=" + reading.pressure() + " outletIsland=" + line + " status=" + status + " carried=" + carried
                + " oil=" + flow(w, id, DesalterCut.Nozzle.OIL) + " crude=" + flow(w, id, DesalterCut.Nozzle.CRUDE));
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        w.assertKeptUp("a desalter unit with a safety valve fitted");
    }

    /**
     * Gate 3: the fill from empty. Nothing reaches the oil outlet until the contents reach the vessel's capacity; then the
     * vessel stands full, and holds no gas on a gas-free feed. The fill's flow work (restated at the build): what enters is
     * booked at its enthalpy, so over the fill the holdings' energy is what the inlets booked less what the outlets booked
     * plus the field's heat, 1e-9 relative, and their moles likewise; that the table's enthalpy stands P_set × V above that
     * energy is the PH flash's own identity, {@code DesalterTableTest}'s.
     */
    @Test
    void theFillDrawsNoOilUntilTheVesselIsFull() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .05, 14e5, 20, .05, 14e5);
        double capacity = SMALL.fluidGeometry().capacity();
        int n = w.model.components().size();
        var bookings = new Bookings(n);
        double[] start = held(w, id);
        double heat = w.cut.operation().heated(id);
        long first = -1;
        double before = Double.NaN;
        while (w.ledger.onlineTick() < 20000) {
            double v = volume(w, id);
            w.tick();
            bookings.read(w, id);
            if (first < 0) for (var e : w.cut.logs(id))
                if (e.nozzle() == DesalterCut.Nozzle.OIL && e.arrival() && e.start() == e.end()) {
                    first = e.start();
                    before = v;
                    break;
                }
        }
        double[] end = held(w, id);
        double given = w.cut.operation().heated(id) - heat, through = 0, worst = 0;
        for (int i = 0; i < n; i++) through = Math.max(through, bookings.in[i]);
        for (int i = 0; i < n; i++) worst = Math.max(worst, Math.abs(end[i] - start[i] - bookings.in[i] + bookings.out[i]) / through);
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / Math.max(Math.abs(bookings.in[n]), Math.abs(given));
        var reading = w.cut.operation().reading(id);
        System.out.println("UNIT_FILL firstOilCredit=" + first + " volumeBefore=" + before + " capacity=" + capacity + " volume=" + volume(w, id) + " gas=" + reading.volumes()[0] + " T=" + reading.temperature()
                + " moles=" + worst + " energy=" + energy + " heat=" + given);
        assertTrue(first > 0, "the oil outlet is credited once the vessel is full");
        assertTrue(before >= capacity - .5, "no oil credit before the vessel is full: " + before + " of " + capacity);
        assertEquals(capacity, volume(w, id), .5, "the vessel full");
        assertEquals(0, reading.volumes()[0], "no gas on a gas-free feed");
        assertTrue(worst <= 1e-9, "the fill's moles close: " + worst);
        assertTrue(energy <= 1e-9, "the fill's energy closes: " + energy);
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        assertEquals(0, w.cut.clamped(), "no account's clamp made moles");
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
    }

    /**
     * Gate 4: both outlets' lines end at a stopped pump. The outlet accounts fill, their room closes the take, the crude
     * account fills and its room shuts the crude valve; every port island keeps up and the contents stay within the capacity.
     */
    @Test
    void aDeadEndPastTheOutletsShutsTheCrudeValve() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .05, 14e5, 20, .05, 14e5, true);
        for (long t = 4000; t <= 40000; t += 4000) {
            w.runTo(t);
            System.out.println("UNIT_DEAD_END t=" + t + " volume=" + volume(w, id) + " crude=" + flow(w, id, DesalterCut.Nozzle.CRUDE) + " oilAccount=" + mass(w, id, DesalterCut.Nozzle.OIL)
                    + " crudeAccount=" + mass(w, id, DesalterCut.Nozzle.CRUDE) + " held=" + w.held.size());
        }
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(0, flow(w, id, DesalterCut.Nozzle.CRUDE), 1e-6, "the crude valve shut by the room");
        assertTrue(volume(w, id) <= SMALL.fluidGeometry().capacity() + .5, "the contents within the capacity");
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        assertEquals(0, w.cut.clamped(), "no account's clamp made moles");
        DesalterCutTest.keptUp(w, "a desalter unit into a dead end");
    }

    /**
     * Gate 5 (restated at the build: a set step moves the flow by volume, so the vessel's M/ṁ is the lag of a composition
     * step, not of a flow step): a step of the crude set from 20 to 30 kg/s. The oil outlet's flow reaches 63 % of its
     * step within three cycles of the crude valve taking the new set, never stands more than 5 % above where it settles,
     * and never more than 5 % below where it stood. The bound, from the schedule: the first cycle after the step takes the
     * crude of a share f of a cycle at the new flow and credits it; the oil outlet gives each credit over the slice after
     * its cycle, read at that slice's end. So 63 % is read one slice after the first cycle where f is 0.63 or more, else one
     * after the second: 2.63 cycles at most. Both ticks are reads of the slice that carries the flow, at its end.
     */
    @Test
    void aStepInTheCrudeSetReachesTheOilOutletWithinCycles() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .05, 14e5, 20, .05, 14e5);
        w.runTo(20000);
        double before = flow(w, id, DesalterCut.Nozzle.OIL);
        var record = w.registry.registrations().get(id);
        var spec = record.spec();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(record.device(),
                spec.withDesalterFeed(spec.designFeed(), spec.designRatio(), 30, spec.washRatio()), record.revision() + 1))), w.ledger.nextIdentity(), null);
        var series = new ArrayList<double[]>();
        long stepped = -1;
        while (w.ledger.onlineTick() < 32000) {
            w.tick();
            if (stepped < 0 && flow(w, id, DesalterCut.Nozzle.CRUDE) > 25) stepped = w.ledger.onlineTick();
            series.add(new double[]{w.ledger.onlineTick(), flow(w, id, DesalterCut.Nozzle.OIL)});
        }
        assertTrue(stepped > 0, "the crude valve took the new set");
        double after = 0;
        int tail = 0;
        for (var p : series)
            if (p[0] > 29000) {
                after += p[1];
                tail++;
            }
        after /= tail;
        double target = before + .63 * (after - before), highest = Double.NEGATIVE_INFINITY, lowest = Double.POSITIVE_INFINITY;
        long reached = -1;
        for (var p : series) {
            if (p[0] < stepped) continue;
            if (reached < 0 && p[1] >= target) reached = (long) p[0];
            highest = Math.max(highest, p[1]);
            lowest = Math.min(lowest, p[1]);
        }
        // The oil outlet's slices from the step on, each where its read first moved: tick and kg/s (the review's evidence).
        var slices = new StringBuilder();
        double shown = Double.NaN;
        for (var p : series)
            if (p[0] >= stepped - 200 && p[0] <= stepped + 600 && p[1] != shown) {
                slices.append(' ').append((long) p[0]).append(':').append(String.format(java.util.Locale.ROOT, "%.3f", p[1]));
                shown = p[1];
            }
        System.out.println("UNIT_STEP before=" + before + " after=" + after + " stepped=" + stepped + " reached=" + reached + " lag=" + (reached - stepped) + " highest=" + highest + " lowest=" + lowest);
        System.out.println("UNIT_STEP_SLICES" + slices);
        assertTrue(after > before + 9, "the oil follows the crude's step: " + before + " to " + after);
        assertTrue(reached > 0 && reached - stepped <= 3L * DesalterOperation.CYCLE_TICKS, "63 % of the step within three cycles: " + (reached - stepped) + " ticks");
        assertTrue(highest <= 1.05 * after, "no pulse above 5 %: " + highest + " against " + after);
        assertTrue(lowest >= .95 * before, "no dip below 5 %: " + lowest + " against " + before);
        w.assertKeptUp("a desalter unit after a step in its crude");
    }

    /** Tag {@code salt} in all of unit {@code id}'s holdings, kg: on the oil carriers (every compound but water), then on the water carrier. */
    static double[] salt(EventPathWorld w, long id, int salt, int water) {
        double[] out = new double[2];
        for (var h : saltBy(w, id, salt, water)) {
            out[0] += h[0];
            out[1] += h[1];
        }
        return out;
    }

    /** {@link #salt} by holding: each account in {@link DesalterCut.Nozzle}'s order, then the contents. */
    static double[][] saltBy(EventPathWorld w, long id, int salt, int water) {
        var u = w.ledger.desalter(id);
        if (u == null) return new double[0][];
        var holdings = u.holdings();
        double[][] out = new double[holdings.size()][2];
        for (int k = 0; k < holdings.size(); k++) {
            var kg = w.cut.tagsOf(holdings.get(k)).kg()[salt];
            for (int i = 0; i < kg.length; i++) out[k][i == water ? 1 : 0] += kg[i];
        }
        return out;
    }

    /**
     * Gate 7: the salt at entry. The crude carries 1e-4 kg of salt per kg of pentane. Over 50 cycles at steady state the salt
     * moves kg for kg: the holdings' salt on the water carrier gains what each cycle's field took off the oil that entered,
     * plus what entered on water, less what left on water; on the oil carriers, what entered less what the field took and
     * what left. Each closes on what the port islands booked, 1e-12 relative to the salt that entered, and the field took
     * a share of it above 0 and below 1.
     */
    @Test
    void theSaltAtEntryMovesKgForKg() {
        var w = new EventPathWorld();
        w.runTo(100);
        var list = w.model.components();
        double[] crude = new double[list.size()];
        crude[list.indexOf("N-pentane")] = .95;
        crude[list.indexOf("Water")] = .05;
        long id = desalter(w, crude, Map.of("salt", Map.of("N-pentane", 1e-4)), 14e5, 20, .05, 14e5, false);
        w.runTo(20000);
        var tags = w.model.tagModel();
        int salt = tags.indexOf("salt"), water = list.indexOf("Water");
        assertTrue(salt >= 0, "the world carries salt");
        double[] start = salt(w, id, salt, water);
        double[][] startBy = saltBy(w, id, salt, water), booked = new double[DesalterCut.Nozzle.values().length][2];
        // The bookings already in the logs are before the window: seen, not counted.
        var seen = new HashSet<String>();
        for (var e : w.cut.logs(id)) seen.add(e.nozzle() + ":" + e.start() + ":" + e.end() + ":" + e.arrival() + ":" + Double.doubleToLongBits(e.mass()));
        double inOil = 0, inWater = 0, outOil = 0, outWater = 0, removed = 0, entered = 0;
        int untagged = 0;
        long cycle = w.cut.operation().nextCycle(id), from = w.ledger.onlineTick();
        int cycles = 0, readings = 0;
        while (w.ledger.onlineTick() < from + 50L * DesalterOperation.CYCLE_TICKS) {
            w.tick();
            for (var e : w.cut.logs(id)) {
                if (!seen.add(e.nozzle() + ":" + e.start() + ":" + e.end() + ":" + e.arrival() + ":" + Double.doubleToLongBits(e.mass()))) continue;
                if (e.tags() == null) {
                    if (e.mass() > 0) untagged++;
                    continue;
                }
                var kg = AccountTags.onAxis(e.tags(), tags).kg()[salt];
                double oil = 0;
                for (int i = 0; i < kg.length; i++) if (i != water) oil += kg[i];
                // Every booking by nozzle, the cycle's one-tick moves with it: arrivals in, gifts and takes out.
                var row = booked[e.nozzle().ordinal()];
                double sign = e.arrival() ? 1 : -1;
                row[0] += sign * oil;
                row[1] += sign * kg[water];
                if (e.start() == e.end()) continue;
                if (e.arrival()) {
                    inOil += oil;
                    inWater += kg[water];
                } else {
                    outOil += oil;
                    outWater += kg[water];
                }
            }
            long next = w.cut.operation().nextCycle(id);
            if (next != cycle) {
                cycles += (int) ((next - cycle) / DesalterOperation.CYCLE_TICKS);
                cycle = next;
                var r = w.cut.operation().reading(id).salt();
                if (r != null) {
                    removed += r.saltRemoved();
                    entered += r.saltIn();
                }
                readings++;
            }
        }
        double[] end = salt(w, id, salt, water);
        double[][] endBy = saltBy(w, id, salt, water);
        // Each account against its own bookings, the cycle's moves counted: oil carriers, then water.
        double accounts = 0;
        for (int k = 0; k < booked.length; k++)
            for (int j = 0; j < 2; j++) accounts = Math.max(accounts, Math.abs(endBy[k][j] - startBy[k][j] - booked[k][j]));
        double onWater =Math.abs(end[1] - start[1] - removed - inWater + outWater) / inOil, onOil = Math.abs(end[0] - start[0] - inOil + removed + outOil) / inOil;
        System.out.println("UNIT_SALT in=" + inOil + " entered=" + entered + " removed=" + removed + " share=" + removed / entered + " outOil=" + outOil + " outWater=" + outWater + " inWater=" + inWater
                + " heldOil=" + start[0] + "->" + end[0] + " heldWater=" + start[1] + "->" + end[1] + " water=" + onWater + " oil=" + onOil + " accounts=" + accounts / inOil
                + " untagged=" + untagged + " cycles=" + cycles + " readings=" + readings);
        assertEquals(cycles, readings, "each cycle's reading read once");
        assertEquals(0, untagged, "every booking carries its tags");
        assertTrue(accounts <= 1e-12 * inOil, "each account's salt follows its bookings: " + accounts / inOil);
        assertTrue(removed > 0 && removed < entered, "the field took a share of the salt that entered: " + removed + " of " + entered);
        assertTrue(onWater <= 1e-12, "the water's salt moves kg for kg: " + onWater);
        assertTrue(onOil <= 1e-12, "the oil's salt moves kg for kg: " + onOil);
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        assertEquals(0, w.cut.clamped(), "no account's clamp made moles");
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
    }

    /**
     * Package C (batch 2026-12-07-contents-readings, F3): the salt on the water leaves with the free water alone. The crude
     * carries 1e-4 kg of salt per kg of pentane, the field lands what it takes on the contents' water, and the table's oil phase
     * dissolves some of the water. Each outlet draws its fractions of the phases as they stood before the cycle's draws (F9),
     * and takes the salt on the water with the aqueous phase alone. Each draw's phase fractions are recovered from its
     * credit's water and pentane over the moles before the draws (what is left plus both credits) on the shares of the table
     * that cycle used ({@link DesalterOperation#shown}). Then the salt on the water per mole of aqueous water is one value in
     * the brine's credit, in the oil outlet's credit where it draws aqueous phase, and in the contents that remain, 1e-9
     * relative; where the oil outlet draws no aqueous phase it takes none of that salt, though it draws the water dissolved
     * in the oil. And each tag closes over its carriers, the holdings and what the port islands booked (crude in, oil out,
     * brine out), 1e-12 of the salt that entered.
     */
    @Test
    void theSaltOnTheWaterLeavesWithTheFreeWaterAlone() {
        var w = new EventPathWorld();
        w.runTo(100);
        var list = w.model.components();
        double[] crude = new double[list.size()];
        int pentane = list.indexOf("N-pentane"), water = list.indexOf("Water");
        crude[pentane] = .95;
        crude[water] = .05;
        long id = desalter(w, crude, Map.of("salt", Map.of("N-pentane", 1e-4)), 14e5, 20, .05, 14e5, false);
        w.runTo(20000);
        var tags = w.model.tagModel();
        int salt = tags.indexOf("salt");
        assertTrue(salt >= 0, "the world carries salt");
        double capacity = SMALL.fluidGeometry().capacity();
        var operation = w.cut.operation();
        int tagCount = tags.tagCount(), carriers = tags.carrierCount();
        // The closure over the window: every tag over all holdings, against the islands' bookings.
        double[][] start = holdingsTags(w, id), booked = new double[tagCount][carriers];
        var seen = new HashSet<String>();
        for (var e : w.cut.logs(id)) seen.add(e.nozzle() + ":" + e.start() + ":" + e.end() + ":" + e.arrival() + ":" + Double.doubleToLongBits(e.mass()));
        long cycle = operation.nextCycle(id), from = w.ledger.onlineTick();
        int checked = 0, dissolved = 0, oilWet = 0, oilAqueous = 0, oilDry = 0;
        double worst = 0, worstDry = 0, enteredSalt = 0;
        // The brine's aqueous and oil fractions; the share of the water and of the pentane the brine took, by which the oil
        // outlet's moles fell short when it drew on what the brine left (F9's draw basis); and the aqueous fraction that
        // shortfall reads as on the moles before the draws.
        double brineAqMin = 1, brineAqMax = 0, brineOilMax = 0, waterShortMax = 0, pentaneShortMax = 0, oldAqMax = 0;
        while (w.ledger.onlineTick() < from + 30L * DesalterOperation.CYCLE_TICKS) {
            w.tick();
            double[] brineMoles = null, oilMoles = null, brineSalt = null, oilSalt = null;
            for (var e : w.cut.logs(id)) {
                if (!seen.add(e.nozzle() + ":" + e.start() + ":" + e.end() + ":" + e.arrival() + ":" + Double.doubleToLongBits(e.mass()))) continue;
                var kg = e.tags() == null ? null : AccountTags.onAxis(e.tags(), tags).kg();
                if (e.start() != e.end()) {
                    if (kg != null) for (int t = 0; t < tagCount; t++) for (int c = 0; c < carriers; c++) booked[t][c] += (e.arrival() ? 1 : -1) * kg[t][c];
                    if (kg != null && e.arrival()) for (int c = 0; c < carriers; c++) enteredSalt += kg[salt][c];
                    continue;
                }
                if (!e.arrival() || e.start() != cycle || kg == null) continue;
                if (e.nozzle() == DesalterCut.Nozzle.BRINE) { brineMoles = e.moles(); brineSalt = kg[salt]; }
                else if (e.nozzle() == DesalterCut.Nozzle.OIL) { oilMoles = e.moles(); oilSalt = kg[salt]; }
            }
            long next = operation.nextCycle(id);
            if (next == cycle) continue;
            boolean one = next - cycle == DesalterOperation.CYCLE_TICKS;
            cycle = next;
            // One cycle in this tick: the table in force is the one it used, and the contents are what it left.
            if (!one || brineMoles == null) continue;
            var state = operation.shown(id, capacity).state();
            assertNotNull(state, "a table in force");
            var u = w.ledger.desalter(id);
            double[] left = u.contents().account().moles();
            double[] leftSalt = w.cut.tagsOf(u.contents()).kg()[salt];
            var rows = state.phaseMoles();
            // The table's shares of water and pentane in the oil and the aqueous phase (rows: oil, aqueous, gas).
            double[] sw = {rows[0][water] / left[water], rows[1][water] / left[water]}, sp = {rows[0][pentane] / left[pentane], rows[1][pentane] / left[pentane]};
            if (sw[0] > 0) dissolved++;
            // The moles before the draws, each draw's phase fractions of them, and the aqueous water before the draws.
            double[] standing = new double[left.length];
            for (int c = 0; c < left.length; c++) standing[c] = left[c] + brineMoles[c] + (oilMoles == null ? 0 : oilMoles[c]);
            double[] brineDraw = phaseFractions(brineMoles, standing, water, pentane, sw, sp);
            double[] oilDraw = oilMoles == null ? new double[2] : phaseFractions(oilMoles, standing, water, pentane, sw, sp);
            brineAqMin = Math.min(brineAqMin, brineDraw[1]);
            brineAqMax = Math.max(brineAqMax, brineDraw[1]);
            brineOilMax = Math.max(brineOilMax, brineDraw[0]);
            if (oilMoles != null) {
                double fw = brineMoles[water] / standing[water], fp = brineMoles[pentane] / standing[pentane];
                waterShortMax = Math.max(waterShortMax, fw);
                pentaneShortMax = Math.max(pentaneShortMax, fp);
                double[] old = oilMoles.clone();
                old[water] *= 1 - fw;
                old[pentane] *= 1 - fp;
                oldAqMax = Math.max(oldAqMax, Math.abs(phaseFractions(old, standing, water, pentane, sw, sp)[1]));
            }
            double aqueous = standing[water] * sw[1];
            double saltBefore = leftSalt[water] + brineSalt[water] + (oilSalt == null ? 0 : oilSalt[water]), perMole = saltBefore / aqueous;
            // The salt on the water per mole of aqueous water: the brine's credit and the contents that remain.
            worst = Math.max(worst, Math.abs(brineSalt[water] / (brineDraw[1] * aqueous) - perMole) / perMole);
            worst = Math.max(worst, Math.abs(leftSalt[water] / ((1 - brineDraw[1] - oilDraw[1]) * aqueous) - perMole) / perMole);
            if (oilMoles != null && oilMoles[water] > 0) oilWet++;
            if (oilMoles != null && oilDraw[1] > 1e-6) {
                worst = Math.max(worst, Math.abs(oilSalt[water] / (oilDraw[1] * aqueous) - perMole) / perMole);
                oilAqueous++;
            } else if (oilMoles != null) {
                // No aqueous phase drawn (its recovered fraction rounding only): none of the water's salt.
                worstDry = Math.max(worstDry, Math.max(Math.abs(oilDraw[1]), oilSalt[water] / saltBefore));
                oilDry++;
            }
            checked++;
        }
        double[][] end = holdingsTags(w, id);
        // Each tag over its carriers (the field moves salt from the oil carriers to the water inside the holdings).
        double closes = 0;
        for (int t = 0; t < tagCount; t++) {
            double change = 0;
            for (int c = 0; c < carriers; c++) change += end[t][c] - start[t][c] - booked[t][c];
            closes = Math.max(closes, Math.abs(change));
        }
        System.out.println("UNIT_FREE_SALT cycles=" + checked + " dissolved=" + dissolved + " oilWet=" + oilWet + " oilAqueous=" + oilAqueous + " oilDry=" + oilDry
                + " worst=" + worst + " worstDry=" + worstDry + " closes=" + closes / enteredSalt + " entered=" + enteredSalt
                + " brineAq=" + brineAqMin + ".." + brineAqMax + " brineOil=" + brineOilMax + " waterShort=" + waterShortMax + " pentaneShort=" + pentaneShortMax + " oldAq=" + oldAqMax);
        assertTrue(checked >= 10, "the cycles were read: " + checked);
        assertTrue(dissolved > 0, "the table's oil phase dissolves water");
        assertTrue(oilWet > 0, "the oil outlet drew water: " + oilWet + " cycles");
        assertTrue(worst <= 1e-9, "one salt per mole of aqueous water in the brine, the oil outlet and the contents: " + worst);
        assertTrue(worstDry <= 1e-9, "the oil outlet drawing no aqueous phase takes none of the water's salt: " + worstDry);
        assertTrue(enteredSalt > 0, "salt entered");
        assertTrue(closes <= 1e-12 * enteredSalt, "each tag closes over the holdings and the bookings: " + closes / enteredSalt);
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
    }

    /**
     * F9, the draw basis, on the hand case: no world in this rig has the oil outlet draw aqueous phase (the field's 2.2 mm
     * drops in a light oil carry no water at any flow the pipes pass, and the brine holds the interface below the oil), so
     * step 7's split ({@link DesalterOperation#draw}) is checked alone. 100 mol of water, 0.97 aqueous and 0.03 in the oil
     * phase; ions 1 (any unit). The brine draws 0.1 of the aqueous phase and 0.001 of the oil phase, then the oil outlet
     * 0.02 and 0.05, each of the phases before the draws. The brine takes 9.703 mol and 0.1 of the ions; the oil outlet
     * 2.090 mol (100 × 0.0209, not 90.297 × 0.0209 = 1.887 on what the brine left) and 0.020 of the ions (0.02 / 0.9 of the
     * 0.9 standing); 88.207 mol and 0.88 of the ions stay. Then the ions per mole of aqueous water are 1/97 in the brine's
     * aqueous draw (9.7 mol), the oil outlet's (1.94 mol) and the aqueous water that stays (97 × 0.88 = 85.36 mol), 1e-15
     * relative.
     */
    @Test
    void theSplitDrawsEachNozzlesFractionsOfThePhasesBeforeTheDraws() {
        double aqueousShare = .97, oilShare = .03;
        double[] before = {100}, standing = before.clone();
        double ions = 1, drawn = 0;
        // The brine: 0.001 of the oil phase, 0.1 of the aqueous phase.
        var brine = DesalterOperation.draw(before, standing, new double[]{.001 * oilShare + .1 * aqueousShare}, .1, drawn);
        double brineIons = ions * brine.ions();
        standing[0] -= brine.moles()[0];
        ions -= brineIons;
        drawn += .1;
        // The oil outlet: 0.05 of the oil phase, 0.02 of the aqueous phase.
        var oil = DesalterOperation.draw(before, standing, new double[]{.05 * oilShare + .02 * aqueousShare}, .02, drawn);
        double oilIons = ions * oil.ions();
        standing[0] -= oil.moles()[0];
        ions -= oilIons;
        System.out.println("UNIT_F9_SPLIT brine=" + brine.moles()[0] + "/" + brineIons + " oil=" + oil.moles()[0] + "/" + oilIons + " left=" + standing[0] + "/" + ions);
        assertEquals(9.703, brine.moles()[0], 1e-12, "the brine's water");
        assertEquals(.1, brineIons, 1e-15, "the brine's ions");
        assertEquals(2.090, oil.moles()[0], 1e-12, "the oil outlet's water: its fractions of the phases before the draws");
        assertEquals(.020, oilIons, 1e-15, "the oil outlet's ions: its share of the aqueous phase before the draws");
        assertEquals(88.207, standing[0], 1e-12, "the water that stays");
        assertEquals(.88, ions, 1e-15, "the ions that stay");
        double perMole = 1 / 97.0;
        assertEquals(perMole, brineIons / (100 * aqueousShare * .1), perMole * 1e-15, "the brine's ions per mole of aqueous water");
        assertEquals(perMole, oilIons / (100 * aqueousShare * .02), perMole * 1e-15, "the oil outlet's ions per mole of aqueous water");
        assertEquals(perMole, ions / (100 * aqueousShare * (1 - .1 - .02)), perMole * 1e-15, "the ions per mole of aqueous water that stays");
        // Never more than stands; no ions where the nozzles before left no aqueous phase.
        assertEquals(1, DesalterOperation.draw(new double[]{1}, new double[]{1}, new double[]{1 + 1e-12}, 1, 0).moles()[0], "a draw rounded past the moles takes them");
        assertEquals(0, DesalterOperation.draw(new double[]{1}, new double[]{0}, new double[]{.5}, .5, 1).ions(), "none left: no ions");
    }

    /** Every tag on every carrier over all of unit {@code id}'s holdings, kg, signed. */
    static double[][] holdingsTags(EventPathWorld w, long id) {
        var tags = w.model.tagModel();
        double[][] out = new double[tags.tagCount()][tags.carrierCount()];
        var u = w.ledger.desalter(id);
        if (u == null) return out;
        for (var h : u.holdings()) {
            var kg = w.cut.tagsOf(h).kg();
            for (int t = 0; t < out.length; t++) for (int c = 0; c < out[t].length; c++) out[t][c] += kg[t][c];
        }
        return out;
    }

    /**
     * The phase fractions a draw took, {oil, aqueous}: its {@code moles} of water and pentane over {@code standing} are each
     * the draw's oil and aqueous fractions times the table's shares ({@code sw}, {@code sp}: oil, aqueous), solved for both.
     */
    static double[] phaseFractions(double[] moles, double[] standing, int water, int pentane, double[] sw, double[] sp) {
        double bw = moles[water] / standing[water], bp = moles[pentane] / standing[pentane];
        double det = sw[1] * sp[0] - sw[0] * sp[1];
        return new double[]{(bp * sw[1] - bw * sp[1]) / det, (bw * sp[0] - bp * sw[0]) / det};
    }

    /**
     * Batch 2026-12-23-desalter-rest: a desalter at a steady load leaves its lines at rest. This one's oil turns over in 128
     * cycles, so 800 cycles in, the start is down to two thousandths of itself: over sixty cycles its inlets' lines stand
     * certified at every one, and its outlets' at nine tenths of them at least (measured: two wakes, a cycle apart, as the
     * account's drift passes the deadband). When an outlet took its account's makeup at every wake, that makeup swung about the
     * credit's by the deadband, and the line woke every two to five cycles for good.
     */
    @Test
    void aSteadyDesaltersLinesRest() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .06, 14e5, 20, .05, 14e5);
        w.runTo(80000);
        var awake = new java.util.EnumMap<DesalterCut.Nozzle, Integer>(DesalterCut.Nozzle.class);
        for (var n : DesalterCut.Nozzle.values()) awake.put(n, 0);
        for (int k = 0; k < 60; k++) {
            w.runTo(w.ledger.onlineTick() + DesalterOperation.CYCLE_TICKS);
            for (var n : DesalterCut.Nozzle.values())
                if (!w.coordinator.certified(w.registry.portOwner(DesalterCut.identity(id, n, true)))) awake.merge(n, 1, Integer::sum);
        }
        System.out.println("DESALTER_REST awake of 60 cycles " + awake);
        for (var n : DesalterCut.Nozzle.values()) assertTrue(awake.get(n) <= (n.inlet() ? 0 : 6), n + " line awake " + awake.get(n) + " of 60 cycles");
    }

    /**
     * Batch 2026-12-23-desalter-rest: an inlet whose line brings less than its valve allows rests through a change of what the
     * valve allows, since the valve stands wide open under both, and wakes where the new rate is below what the line brings. A
     * column's feed limit fell slowly from 283 to 242 kg/s over a line that brought 159, and woke it (measured).
     */
    @Test
    void anInletWithItsValveWideOpenRestsThroughAChangeOfItsSet() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .06, 1.02e6, 60, 0, 14e5);
        long port = DesalterCut.identity(id, DesalterCut.Nozzle.CRUDE, true);
        w.runTo(1000);
        while (w.ledger.onlineTick() < 40000 && !w.coordinator.certified(w.registry.portOwner(port))) w.runTo(w.ledger.onlineTick() + DesalterOperation.CYCLE_TICKS);
        long island = w.registry.portOwner(port), now = w.ledger.onlineTick();
        double brought = w.cut.rate(w.cut.portOf(id, DesalterCut.Nozzle.CRUDE), w.cut.operation().nextCycle(id) - DesalterOperation.CYCLE_TICKS, true);
        System.out.printf(java.util.Locale.ROOT, "DESALTER_WIDE_OPEN certified by %d; the line brings %.3f of 60 kg/s%n", now, brought);
        assertTrue(w.coordinator.certified(island), "the crude line rests");
        assertTrue(brought > 1 && brought < 45, "the line sets the flow: " + brought);
        for (double set : new double[]{50, 70, brought / 2}) {
            w.coordinator.portPlanned(island, port, false, now, n -> new PortPlan(n.id(), n.id(), set, 0, null));
            w.coordinator.flushPortWakes();
            assertEquals(set > brought, w.coordinator.certified(island), "at rest under a set of " + set + " kg/s");
        }
    }

    /**
     * Batch 2026-12-23-desalter-rest: an inlet all but shut opens again. A boiler's fuel plan fell to 3e-17 kg/s, its line
     * brought 0.2 % less than that, and the shut valve passed for a wide-open one: every later plan left it standing, and the
     * boiler stayed out (the column test world, two of six runs). The crude set goes from 20 kg/s to that and back.
     */
    @Test
    void anInletAllButShutOpensAgain() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = desalter(w, .1, 1.5e6, 20, 0, 14e5);
        double[] set = {20};
        w.cut.controlPlans(new DesalterCut.Plans() {
            public double pressure(long unit) { return Double.NaN; }
            public double interfaceHeight(long unit) { return Double.NaN; }
            public double feed(long unit) { return set[0]; }
            public double ratio(long unit) { return Double.NaN; }
        });
        w.runTo(3000);
        assertEquals(20, flow(w, id, DesalterCut.Nozzle.CRUDE), .1, "the crude at its set");
        set[0] = 3e-17;
        w.runTo(6000);
        assertEquals(0, flow(w, id, DesalterCut.Nozzle.CRUDE), 1e-9, "all but shut");
        set[0] = 20;
        w.runTo(6000 + 4 * DesalterOperation.CYCLE_TICKS);
        assertEquals(20, flow(w, id, DesalterCut.Nozzle.CRUDE), .1, "open again within four cycles");
    }

    /**
     * Gate 8: a feed with gas at the set. The crude carries 5 % nitrogen by mole, of which about 3.6 % stands as gas at the
     * set (computed: nitrogen dissolves in an alkane at about 1.4e-3 mole fraction per atm at 298 K, so 1 % dissolved whole
     * at 10 bar, measured at the build). The field runs (owner, 2026-12-23: the oil outlet is on the top, so the gas leaves
     * there and liquid stands between the grids). The gas leaves
     * with the oil: after each cycle's draw the contents hold less than a tenth of the gas the nitrogen of a cycle would make
     * as an ideal gas at the set, and each cycle's oil credit carries the same nitrogen to 1 %; at least 99 % of the nitrogen that leaves leaves by the oil outlet (computed from Henry's
     * law: about 0.3 % dissolves in the brine's water at 10 bar); and the nitrogen closes on the bookings, 1e-9 relative.
     */
    @Test
    void aFeedWithGasAtTheSetLeavesWithTheOil() {
        var w = new EventPathWorld();
        w.runTo(100);
        var list = w.model.components();
        double[] crude = new double[list.size()];
        crude[list.indexOf("N-pentane")] = .90;
        crude[list.indexOf("Water")] = .05;
        crude[list.indexOf("Nitrogen")] = .05;
        long id = desalter(w, crude, Map.of(), 14e5, 20, .05, 14e5, false);
        w.runTo(20000);
        int nitrogen = list.indexOf("Nitrogen");
        var bookings = new Bookings(list.size());
        bookings.read(w, id);
        bookings.reset();
        double start = held(w, id)[nitrogen], gas = 0, field = 0, temperature = 0;
        double least = Double.POSITIVE_INFINITY, most = 0;
        long cycle = w.cut.operation().nextCycle(id), from = w.ledger.onlineTick();
        int cycles = 0;
        while (w.ledger.onlineTick() < from + 20L * DesalterOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(w, id);
            long next = w.cut.operation().nextCycle(id);
            if (next != cycle) {
                cycle = next;
                cycles++;
                var r = w.cut.operation().reading(id);
                gas = Math.max(gas, r.volumes()[0]);
                field = field == 0 ? r.field() : Math.min(field, r.field());
                double credit = w.cut.lastCredit(w.cut.portOf(id, DesalterCut.Nozzle.OIL), next - DesalterOperation.CYCLE_TICKS).moles()[nitrogen];
                least = Math.min(least, credit);
                most = Math.max(most, credit);
                temperature = r.temperature();
            }
        }
        double in = bookings.in[nitrogen], oil = bookings.by[DesalterCut.Nozzle.OIL.ordinal()][nitrogen], brine = bookings.by[DesalterCut.Nozzle.BRINE.ordinal()][nitrogen];
        double closes = Math.abs(held(w, id)[nitrogen] - start - in + oil + brine) / in;
        double bound = .1 * in / cycles * 8.314462618 * temperature / SET;
        System.out.println("UNIT_GAS cycles=" + cycles + " gas=" + gas + " bound=" + bound + " credit=" + least + ".." + most + " field=" + field + " in=" + in + " oil=" + oil + " brine=" + brine
                + " oilShare=" + oil / (oil + brine) + " closes=" + closes + " T=" + temperature + " notices=" + w.cut.operation().reading(id).notices());
        assertTrue(cycles >= 19, "the cycles ran: " + cycles);
        assertEquals(com.wormzjl.icheme.science.fluid.network.DesalterField.power(SMALL.gridArea(), temperature), field, 1e-3 * field, "the field runs at every cycle");
        assertTrue(most - least < .01 * most, "the gas leaves evenly: " + least + ".." + most + " mol a cycle");
        assertTrue(gas < bound, "the gas leaves with the oil: " + gas + " m³ against " + bound);
        assertTrue(oil >= .99 * (oil + brine), "the nitrogen leaves by the oil outlet: " + oil + " of " + (oil + brine));
        assertTrue(closes <= 1e-9, "the nitrogen closes: " + closes);
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        assertEquals(0, w.cut.clamped(), "no account's clamp made moles");
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
    }

    /**
     * Step 8: what the view shows of the unit ({@link DesalterOperation#shown}), whose vessel is no island node. Its contents
     * stand in the view's rows (oil, aqueous, gas) as the table states them: each component's moles over the three rows are
     * the contents', each row's volume the reading's, the volume their sum and the capacity the vessel's. So the built-in
     * inputs (BuiltInInputs: DESALTER:PRESSURE reads the state's pressure, DESALTER:INTERFACE the height of row 1) read the
     * set and the layer's height. The tank's condensed head ({@link TankOutlets#head}) is the two layers' weight, the water
     * below, and the contents (the Contents table) state the salt the unit holds.
     */
    @Test
    void theViewStatesTheContentsByTheTable() {
        var w = new EventPathWorld();
        w.runTo(100);
        var list = w.model.components();
        double[] crude = new double[list.size()];
        crude[list.indexOf("N-pentane")] = .95;
        crude[list.indexOf("Water")] = .05;
        long id = desalter(w, crude, Map.of("salt", Map.of("N-pentane", 1e-4)), 14e5, 20, .05, 14e5, false);
        w.runTo(20000);
        var geometry = SMALL.fluidGeometry();
        var spec = w.registry.registrations().get(id).spec();
        var operation = w.cut.operation();
        var shown = operation.shown(id, geometry.capacity());
        var reading = operation.reading(id);
        var state = shown.state();
        assertNotNull(state, "a table in force");
        assertTrue(shown.tick() > 0 && shown.tick() <= w.ledger.onlineTick() && (shown.tick() - com.wormzjl.icheme.science.plant.port.PortAccounts.cycleAfter(0)) % DesalterOperation.CYCLE_TICKS == 0,
                "the tick of a cycle on the unit's grid: " + shown.tick());
        assertEquals(SET, state.pressure(), 0, "the state at the set");
        assertEquals(reading.temperature(), state.temperature(), 0, "at the table's temperature");
        double[] v = state.phaseVolumes(), r = reading.volumes();
        assertArrayEquals(new double[]{r[1], r[2], r[0]}, v, 0, "the rows oil, aqueous, gas: the reading's volumes");
        assertEquals(v[0] + v[1] + v[2], state.volume(), 0, "the volume the phases' sum");
        assertEquals(geometry.capacity(), state.capacity(), 0, "the vessel's capacity");
        assertEquals(geometry.capacity(), state.volume(), .5, "the vessel full");
        // Each component's moles over the three rows are the contents'.
        var rows = state.phaseMoles();
        double[] held = w.ledger.desalter(id).contents().account().moles();
        double most = 0, worst = 0;
        for (double x : held) most = Math.max(most, x);
        for (int i = 0; i < held.length; i++) worst = Math.max(worst, Math.abs(rows[0][i] + rows[1][i] + rows[2][i] - held[i]) / most);
        assertTrue(worst <= 1e-12, "the rows hold the contents: " + worst);
        // DESALTER:INTERFACE: the height of the free water, at its set within the layer's 0.1 % (gate 2).
        double layer = geometry.volumeAt(spec.interfaceSet()), height = geometry.heightAt(Math.min(v[1], geometry.capacity()));
        assertEquals(spec.interfaceSet(), height, geometry.heightAt(layer * 1.001) - spec.interfaceSet(), "the interface at its set height");
        // The head: the water below, the oil over it, each at its own density.
        double[] weights = w.model.molecularWeights(), mass = new double[2];
        for (int k = 0; k < 2; k++) for (int i = 0; i < weights.length; i++) mass[k] += rows[k][i] * weights[i];
        double hw = geometry.heightAt(v[1]), top = geometry.heightAt(v[0] + v[1]);
        double law = 9.80665 * (mass[1] / v[1] * hw + mass[0] / v[0] * (top - hw)), head = TankOutlets.head(state, geometry, spec.levelHeight(), weights);
        assertEquals(law, head, 1e-12 * law, "the two layers' weight");
        var contents = TankOutlets.contents(FluidWorldAuthority.contentsAxis(w.catalog, w.model), state, shown.tags(), shown.pH(), list);
        System.out.println("UNIT_VIEW tick=" + shown.tick() + " P=" + state.pressure() + " T=" + state.temperature() + " rows=" + java.util.Arrays.toString(v)
                + " moles=" + worst + " interface=" + height + " set=" + spec.interfaceSet() + " head=" + head + " carried=" + shown.carried()
                + " salt=" + (contents == null ? null : contents.salt()));
        assertNotNull(shown.carried(), "the outlets' carry-over by the table");
        assertNotNull(contents, "the contents read");
        assertTrue(contents.salt() != null && contents.salt() > 0, "the contents state the salt: " + contents.salt());
    }
}
