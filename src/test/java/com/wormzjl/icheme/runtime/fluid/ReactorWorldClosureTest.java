package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagSet;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The trickle-bed reactor as a cut unit in the fluid engine (batch 2026-12-11-catalyst-trickle-bed, W2; the
 * {@link BoilerOperationTest} pattern). A pilot reactor of 0.6 m, two zones of 1 m, one quench distributor between them, its
 * outlet set at 50 bar. Its feed nozzle is piped to a generator of one heavy cut at 623 K with 1 % sulfur and 0.2 % nitrogen
 * by mass, through a mass-flow valve; its hydrogen nozzle to a generator of hydrogen at 623 K, through a valve; its quench
 * nozzle to a generator of hydrogen at 323 K; its effluent to a void at 49 bar. The tables are solved at once
 * ({@link ReactorOperation#INLINE}).
 */
class ReactorWorldClosureTest {
    static final int Y = 64;
    static final double SET = 50e5, FEED_KG = .2, HYDROGEN_KG = .004, QUENCH_SET = .002, SULFUR = .01, NITROGEN = .002;
    static final UUID FEED_SENSOR = new UUID(5, 1), HYDROGEN_SENSOR = new UUID(5, 2);
    static final VesselGeometry SHELL = VesselGeometry.prism(.6, 2.4);

    static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, z);
    }

    /** The bundled cobalt-molybdenum design of Ma, Sakanishi and Mochida (K1). */
    static CatalystDesign design() {
        return CatalystDesigns.intern(EventPathWorld.CATALOG.catalysts().designs().get("cobalt_molybdenum_1994").design());
    }

    /** The reactor's facts: two zones of 1 m holding {@code kg} each (0: none), one quench valve of 0.02 kg/s at {@link #QUENCH_SET}. */
    static FluidDeviceSpec.Reactor facts(boolean designed, double kg) {
        return new FluidDeviceSpec.Reactor(.6, new double[]{1, 1}, new double[]{kg, kg}, 1, new double[]{.02}, new int[]{0, 1}, new double[]{.5, .5},
                designed, SET, new double[]{QUENCH_SET}, 0, 0);
    }

    /** The heaviest petroleum cut of the world's list below 600 g/mol: the feed's carrier. */
    static String cut(EventPathWorld w) {
        String best = null;
        double weight = 0;
        var ids = w.model.components();
        var mw = w.model.molecularWeights();
        for (int i = 0; i < ids.size(); i++)
            if ("petroleum_fraction".equals(EventPathWorld.CATALOG.name(ids.get(i)).kind()) && mw[i] < .6 && mw[i] > weight) {
                weight = mw[i];
                best = ids.get(i);
            }
        return Objects.requireNonNull(best, "no petroleum cut on the world's list");
    }

    /** What the port islands booked at the reactor's nodes: the moles, energy and tags into its accounts (signed). */
    static final class Booked implements IslandCoordinator.Ports {
        final EventPathWorld w;
        final long reactor;
        final double[] moles;
        double energy, gross, grossMoles;
        double[][] tags;

        Booked(EventPathWorld w, long reactor) {
            this.w = w;
            this.reactor = reactor;
            moles = new double[w.model.components().size()];
            tags = new double[w.model.tagModel().tagCount()][moles.length];
        }

        @Override public boolean ready(long island, PassiveNetwork graph, long start) {
            return true;
        }

        @Override public Map<Long, PortPlan> plans(long island, PassiveNetwork graph, IslandClock.Slice slice) {
            return Map.of();
        }

        @Override public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
            if (end <= start) return;
            var own = w.coordinator.model(island).components();
            var axis = w.model.components();
            var tm = w.model.tagModel();
            var sums = new TreeMap<Long, double[]>();
            for (var b : result.boundaries()) {
                if (b.kind() != ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE) continue;
                var p = ReactorCut.port(b.nodeId());
                if (p == null || p.reactor() != reactor) continue;
                var n = PortAccounts.onWorld(island, own, axis, b.moles());
                var sum = sums.computeIfAbsent(b.nodeId(), k -> new double[axis.size()]);
                for (int i = 0; i < n.length; i++) {
                    sum[i] += n[i];
                    moles[i] -= n[i];
                    grossMoles += Math.abs(n[i]);
                }
                energy -= b.totalEnergyJoule();
                gross += Math.abs(b.totalEnergyJoule());
            }
            if (sums.isEmpty() || tm.tagCount() == 0) return;
            var moved = PortAccounts.tagsMoved(island, own, axis, tm, result, sums);
            for (var e : moved.entrySet()) {
                var p = ReactorCut.port(e.getKey());
                var t = e.getValue();
                if (!p.generator()) add(PortAccounts.arrived(tm, t, axis.size()), 1);
                else {
                    add(t[0], -1);
                    add(t[1], 1);
                }
            }
        }

        private void add(TagSet set, double sign) {
            if (set == null) return;
            var kg = set.kg();
            for (int g = 0; g < kg.length; g++) for (int c = 0; c < kg[g].length; c++) tags[g][c] += sign * kg[g][c];
        }
    }

    /** A rig: its world, its reactor, the feed carrier and the booking recorder. */
    record Rig(EventPathWorld w, long id, String cut, Booked booked, long feedSource, long feedValve) {
        ReactorCut cuts() {
            return w.reactors;
        }
    }

    /** What every cycle of a world's reactors booked (the operation's observer): made moles on the world list, J, tag kg consumed, moles minted at the effluent's clamp. */
    static final class Totals implements ReactorOperation.Observer {
        private final double[] made, coke;
        private double heat, negative;

        Totals(int components) {
            made = new double[components];
            coke = new double[components];
        }
        private final java.util.TreeMap<String, Double> consumed = new java.util.TreeMap<>();

        @Override public void booked(long unit, double[] m, double h, Map<String, Double> c, double[] clamped, double[] minted) {
            for (int i = 0; i < m.length; i++) {
                made[i] += m[i];
                coke[i] += minted[i];
            }
            heat += h;
            c.forEach((tag, kg) -> consumed.merge(tag, kg, Double::sum));
            for (double v : clamped) negative += v;
        }

        double[] made() { return made.clone(); }
        /** The burnt coke's products minted (W3.5), by component. */
        double[] coke() { return coke.clone(); }
        double heat() { return heat; }
        Map<String, Double> consumed() { return Map.copyOf(consumed); }
        double negative() { return negative; }
    }

    private static final Map<ReactorOperation, Totals> TOTALS = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());

    static Totals totals(ReactorOperation op) {
        var t = TOTALS.get(op);
        if (t == null) throw new IllegalStateException("no totals: the rig installs them");
        return t;
    }

    static Rig rig(boolean designed, double kg) {
        return rig(facts(designed, kg), kg);
    }

    /** The rig on reactor facts {@code x}, each zone holding {@code kg} of the bundled design (0: none). */
    static Rig rig(FluidDeviceSpec.Reactor x, double kg) {
        return rig(x, kg, 0, 0);
    }

    /** {@link #rig(FluidDeviceSpec.Reactor, double)} with the feed carrying {@code nickel} and {@code vanadium}, kg per kg of oil. */
    static Rig rig(FluidDeviceSpec.Reactor x, double kg, double nickel, double vanadium) {
        var w = new EventPathWorld();
        w.reactors();
        w.runTo(100);
        var node = at(0, Y, 0);
        var faces = Map.of(ReactorCut.Nozzle.FEED, PhysicalFluidTopology.Direction.WEST, ReactorCut.Nozzle.HYDROGEN, PhysicalFluidTopology.Direction.EAST,
                ReactorCut.Nozzle.QUENCH, PhysicalFluidTopology.Direction.SOUTH, ReactorCut.Nozzle.EFFLUENT, PhysicalFluidTopology.Direction.NORTH);
        var ports = new ArrayList<PhysicalFluidTopology.Port>();
        for (var n : ReactorCut.Nozzle.values()) ports.add(new PhysicalFluidTopology.Port(node, faces.get(n), n.port));
        long id = w.placeReactor(node, ports, SHELL, x);
        w.runTo(w.ledger.onlineTick() + 20);
        if (kg > 0) {
            var u = w.ledger.reactor(id);
            if (u == null) u = ReactorUnit.empty(id, w.model.components().size(), x.zones());
            var zone = new ReactorUnit.Zone(kg, design(), CatalystState.fresh(1));
            w.ledger.reactor(u.withZones(Collections.nCopies(x.zones(), zone)));
        }
        var totals = new Totals(w.model.components().size());
        w.reactors.operation().observe(totals);
        TOTALS.put(w.reactors.operation(), totals);
        var booked = new Booked(w, id);
        w.coordinator.ports(IslandCoordinator.Ports.both(IslandCoordinator.Ports.both(w.cut, w.reactors), booked));
        String cut = cut(w);
        int n = w.model.components().size();
        double[] oil = new double[n], hydrogen = new double[n];
        oil[w.model.components().indexOf(cut)] = 1;
        hydrogen[w.model.components().indexOf("Hydrogen")] = 1;
        // The feed: the cut at 623 K and 60 bar through a valve at FEED_KG.
        w.place(-1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
        long valve = w.place(-2, Y, 0, Kind.VALVE, PhysicalFluidTopology.Direction.EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, FEED_KG, FEED_SENSOR, 1), null, .05);
        w.place(-3, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
        long source = w.place(-4, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 623.15, 60e5, oil)
                .withContents(nickel + vanadium > 0
                        ? Map.of("sulfur", Map.of(cut, SULFUR), "nitrogen", Map.of(cut, NITROGEN), "nickel", Map.of(cut, nickel), "vanadium", Map.of(cut, vanadium))
                        : Map.of("sulfur", Map.of(cut, SULFUR), "nitrogen", Map.of(cut, NITROGEN))), .05);
        // The hydrogen: at 623 K and 60 bar through a valve at HYDROGEN_KG.
        w.place(1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.WEST, .05);
        w.place(2, Y, 0, Kind.VALVE, PhysicalFluidTopology.Direction.WEST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, HYDROGEN_KG, HYDROGEN_SENSOR, 1), null, .05);
        w.place(3, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.WEST, .05);
        w.place(4, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.WEST, new FluidDeviceSpec(1, 623.15, 60e5, hydrogen), .05);
        // The quench: hydrogen at 323 K and 52 bar, its take the distributor's set.
        w.place(0, Y, 1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(0, Y, 2, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 323.15, 52e5, hydrogen), .05);
        // The effluent: to a void at 49 bar.
        w.place(0, Y, -1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(0, Y, -2, Kind.VOID, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 623.15, 49e5, hydrogen), .05);
        return new Rig(w, id, cut, booked, source, valve);
    }

    /** Shuts the flow-controlled valve at {@code x} on the reactor's axis (the feed's at -2, the hydrogen's at 2). */
    static void shut(Rig rig, int x) {
        flow(rig, x, 0);
    }

    /** Sets the flow-controlled valve at {@code x} on the reactor's axis to {@code kilograms} a second. */
    static void flow(Rig rig, int x, double kilograms) {
        var w = rig.w();
        for (var e : java.util.List.copyOf(w.registry.registrations().entrySet())) {
            var r = e.getValue();
            if (!(r.device().control() instanceof FlowControl.ControlValve v) || r.device().position().x() != x) continue;
            var moved = new FlowControl.ControlValve(v.source(), v.targetPressure(), kilograms, v.volumeTarget(), v.sensor(), v.revision() + 1);
            w.registry.submit(java.util.List.of(new WorldTopologyLedger.Edit(e.getKey(), new WorldTopologyLedger.Registration(r.device().withControl(moved), r.spec(), r.revision() + 1))),
                    w.ledger.nextIdentity(), null);
        }
    }

    /** Recharges the supply at ({@code x}, {@code z}) with {@code shares} (mole shares by compound, the rest nitrogen) at {@code kelvin}, no tags. */
    static void supply(Rig rig, int x, int z, double kelvin, Map<String, Double> shares) {
        var w = rig.w();
        for (var e : java.util.List.copyOf(w.registry.registrations().entrySet())) {
            var r = e.getValue();
            if (r.device().kind() != Kind.GENERATOR || r.device().position().x() != x || r.device().position().z() != z) continue;
            var gas = new double[w.model.components().size()];
            double rest = 1;
            for (var s : shares.entrySet()) {
                gas[w.model.components().indexOf(s.getKey())] = s.getValue();
                rest -= s.getValue();
            }
            gas[w.model.components().indexOf("Nitrogen")] += Math.max(0, rest);
            w.registry.submit(java.util.List.of(new WorldTopologyLedger.Edit(e.getKey(), new WorldTopologyLedger.Registration(r.device(),
                    r.spec().withCharge(kelvin, r.spec().pressure(), gas).withContents(Map.of()), r.revision() + 1))), w.ledger.nextIdentity(), null);
        }
    }

    /** The unit's holdings summed: moles on the world list, energy (J), tags (kg by tag and carrier). */
    static double[] held(Rig rig) {
        var w = rig.w();
        var tm = w.model.tagModel();
        int n = w.model.components().size(), q = tm.tagCount();
        double[] out = new double[n + 1 + q * n];
        var u = w.ledger.reactor(rig.id());
        if (u == null) return out;
        for (var h : u.holdings()) {
            var m = h.account().moles();
            for (int i = 0; i < n; i++) out[i] += m[i];
            out[n] += h.account().energy();
            var kg = (h.tags() == null ? tm.defaults(m) : AccountTags.onAxis(h.tags(), tm)).kg();
            for (int g = 0; g < q; g++) for (int c = 0; c < n; c++) out[n + 1 + g * n + c] += kg[g][c];
        }
        return out;
    }

    static void sound(Rig rig, String label) {
        var w = rig.w();
        assertTrue(w.held.isEmpty(), label + ": no hold: " + w.held);
        assertEquals(0, rig.cuts().overdrawn(), label + ": no account overdrawn");
        assertEquals(0, rig.cuts().clamped(), label + ": no account's clamp made moles");
        assertEquals(0, rig.cuts().ahead(), label + ": no composition read found a booking after its tick");
        assertEquals(0, totals(rig.cuts().operation()).negative(), label + ": no effluent component clamped at 0");
    }

    /**
     * The closure of the unit over {@code cycles} cycles: its holdings change by what the port islands booked at its nodes plus
     * what its cycles booked as made (moles, the heat, the tags less those consumed), to rounding. Returns the moles that
     * entered by the feed nozzle's island and the largest relative residue.
     */
    /** The last {@link #close}'s largest relative residue with the burnt coke's MINT records left out. */
    static volatile double LAST_UNMINTED;

    static boolean close(Rig rig, int cycles, String label) {
        var w = rig.w();
        var op = rig.cuts().operation();
        var tm = w.model.tagModel();
        int n = w.model.components().size(), q = tm.tagCount();
        double[] start = held(rig), made0 = totals(op).made(), coke0 = totals(op).coke();
        double heat0 = totals(op).heat();
        var consumed0 = totals(op).consumed();
        var b = rig.booked();
        Arrays.fill(b.moles, 0);
        b.energy = b.gross = b.grossMoles = 0;
        var ledger0 = w.ledger.snapshot();
        boolean certified = false;
        for (var row : b.tags) Arrays.fill(row, 0);
        long from = w.ledger.onlineTick();
        while (w.ledger.onlineTick() < from + (long) cycles * ReactorOperation.CYCLE_TICKS) {
            w.tick();
            for (var nozzle : ReactorCut.Nozzle.values()) {
                Long island = w.registry.portOwner(ReactorCut.identity(rig.id(), nozzle, true));
                certified |= island != null && w.coordinator.certified(island);
            }
        }
        var ledger1 = w.ledger.snapshot();
        double[] end = held(rig), made = totals(op).made(), coke = totals(op).coke();
        double heat = totals(op).heat() - heat0;
        var consumed = totals(op).consumed();
        double scale = b.grossMoles, worst = 0, booked = 0, unminted = 0;
        for (int i = 0; i < n; i++) {
            // the burnt coke's products are minted (one MINT record a burn cycle): they close the holdings with what was made
            double minted = coke[i] - coke0[i];
            double residue = end[i] - start[i] - b.moles[i] - (made[i] - made0[i]) - minted;
            worst = Math.max(worst, Math.abs(residue) / scale);
            unminted = Math.max(unminted, Math.abs(residue + minted) / scale);
            // The world's books: what the ledger constructed less what it destroyed moved by what the cycles made and minted.
            double ledger = ledger1.constructed().moles()[i] - ledger0.constructed().moles()[i] - ledger1.destroyed().moles()[i] + ledger0.destroyed().moles()[i];
            booked = Math.max(booked, Math.abs(ledger - (made[i] - made0[i]) - minted) / scale);
        }
        LAST_UNMINTED = unminted;
        double energyScale = Math.max(b.gross, Math.abs(heat));
        double energy = Math.abs(end[n] - start[n] - b.energy - heat) / energyScale;
        double ledgerEnergy = ledger1.constructed().totalEnergy() - ledger0.constructed().totalEnergy() - ledger1.destroyed().totalEnergy() + ledger0.destroyed().totalEnergy();
        booked = Math.max(booked, Math.abs(ledgerEnergy - heat) / energyScale);
        double tagWorst = 0, tagScale = 0;
        for (var row : b.tags) for (double v : row) tagScale = Math.max(tagScale, Math.abs(v));
        for (int g = 0; g < q; g++) {
            double rowEnd = 0, rowStart = 0, rowIn = 0;
            for (int c = 0; c < n; c++) {
                rowEnd += end[n + 1 + g * n + c];
                rowStart += start[n + 1 + g * n + c];
                rowIn += b.tags[g][c];
            }
            String id = tm.tags().get(g).id();
            double spent = consumed.getOrDefault(id, 0d) - consumed0.getOrDefault(id, 0d);
            tagWorst = Math.max(tagWorst, Math.abs(rowEnd - rowStart - rowIn + spent) / Math.max(tagScale, 1e-30));
        }
        System.out.println("REACTOR_CLOSURE " + label + " moles=" + worst + " energy=" + energy + " tags=" + tagWorst + " ledger=" + booked + " certified=" + certified + " heat=" + heat + " shown=" + op.shown(rig.id()));
        assertTrue(booked <= 1e-10, label + ": the world's books moved by what the cycles made: " + booked);
        assertTrue(worst <= 1e-10, label + ": the components close: " + worst);
        assertTrue(energy <= 1e-10, label + ": the energy closes: " + energy);
        assertTrue(tagWorst <= 1e-10, label + ": the tags close: " + tagWorst);
        return certified;
    }

    /**
     * Gate: conservation over 30 cycles once the first table is in force (closures in units of the gross flows through the
     * nozzles; the world's books moved by exactly what the cycles booked as made). The bed converts (hydrogen sulfide made, sulfur
     * consumed, heat released); the unit's components, energy and tags close on its port islands' bookings and its cycles'
     * conversions, to rounding; no hold, no overdraft, no composition read ahead of a booking.
     */
    @Test
    void theUnitConservesComponentsEnergyAndTags() {
        var rig = rig(true, 150);
        rig.w().runTo(3000);
        var op = rig.cuts().operation();
        assertNotNull(op.table(rig.id()), "the first table is in force: " + op.shown(rig.id()));
        assertTrue(close(rig, 30, "steady"), "a port island stood certified in the run (its replay is bounded by the cycles)");
        var shown = op.shown(rig.id());
        assertTrue(shown.converting(), "the bed converts: " + shown);
        int h2s = rig.w().model.components().indexOf("HydrogenSulfide");
        assertTrue(totals(op).made()[h2s] > 0, "hydrogen sulfide made");
        assertTrue(totals(op).heat() > 0, "the hydrotreating releases heat");
        assertTrue(shown.feedKilogramsPerSecond() > .5 * FEED_KG && shown.feedKilogramsPerSecond() < 1.5 * FEED_KG, "the feed passes at its valve's flow: " + shown.feedKilogramsPerSecond());
        sound(rig, "steady");
    }

    /**
     * A compound the table in force does not carry passes the bed as it came (W2.5): toluene, which is no cut and no product,
     * joins the feed once the first table is in force. Until a table solved with it applies (the band "a new component" asks
     * one at once, applied 200 ticks later), it rides from the feed account to the effluent unconverted; then the effluent
     * line grows to carry it. The unit closes across the whole stretch.
     */
    @Test
    void aLateCompoundPassesTheBedAsItCame() {
        var rig = rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        assertNotNull(op.table(rig.id()), "the first table is in force");
        assertFalse(op.table(rig.id()).axis().components().contains("Toluene"), "the first table does not carry toluene");
        var r = w.registry.registrations().get(rig.feedSource());
        int n = w.model.components().size();
        double[] oil = new double[n];
        oil[w.model.components().indexOf(rig.cut())] = .98;
        oil[w.model.components().indexOf("Toluene")] = .02;
        var spec = new FluidDeviceSpec(1, 623.15, 60e5, oil).withContents(Map.of("sulfur", Map.of(rig.cut(), SULFUR), "nitrogen", Map.of(rig.cut(), NITROGEN)));
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.feedSource(), new WorldTopologyLedger.Registration(r.device(), spec, r.revision() + 1))), w.ledger.nextIdentity(), null);
        close(rig, 12, "late compound");
        int toluene = w.model.components().indexOf("Toluene");
        var effluent = w.ledger.reactor(rig.id()).accounts().get(ReactorCut.Nozzle.EFFLUENT.ordinal()).account().moles();
        Long island = w.registry.portOwner(ReactorCut.identity(rig.id(), ReactorCut.Nozzle.EFFLUENT, true));
        assertTrue(effluent[toluene] > 0 || island != null && w.coordinator.model(island).components().contains("Toluene"), "toluene reached the effluent");
        assertTrue(op.table(rig.id()).axis().components().contains("Toluene"), "a table solved with toluene is in force");
        assertEquals(0, totals(op).made()[toluene], "the bed made or took no toluene while no table carried it, nor after (no record acts on it)");
        sound(rig, "late compound");
    }

    /**
     * A reactor with no catalyst passes its intake unconverted, saying so by name and in words: nothing made, no heat, no table asked; its components, energy and tags close on its port islands' bookings alone.
     */
    @Test
    void aReactorWithNoCatalystPassesItsIntake() {
        var rig = rig(false, 0);
        rig.w().runTo(2000);
        close(rig, 20, "no catalyst");
        var op = rig.cuts().operation();
        var shown = op.shown(rig.id());
        assertFalse(shown.converting(), "nothing converts");
        assertTrue(shown.notices().stream().anyMatch(s -> s.startsWith(ReactorOperation.NO_CATALYST)), "it says no catalyst is in it: " + shown.notices());
        assertTrue(shown.conditions().contains(com.wormzjl.icheme.science.reactor.BedCycle.Condition.NO_CATALYST), "and by name: " + shown.conditions());
        assertEquals(0, totals(op).heat(), "no heat");
        assertNull(op.table(rig.id()), "no table");
        assertEquals(0, op.pending(rig.id()), "no table asked");
        sound(rig, "no catalyst");
    }
}
