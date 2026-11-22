package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.SaltEntry;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.Desalting;
import com.wormzjl.icheme.science.solute.StockContents;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The salt law at entry in the engine at its design point (batch 2026-11-16-solute-reaction-system, WP6 P3b): the built
 * desalter (3.5 by 16 m) at 393 K, holding the medium crude over its wash water, fed the medium crude with its preset's
 * contents and 5 % wash water, its oil drawn from the top at the flow that gives the law's design N and its brine from the
 * bottom at the wash water's, each by a pump. Each interval's plan is {@link SaltEntry#plan} on the last
 * one, as {@code Reactions} plans it. Beside it a drum of the same size (no grids, its 0.1 mm brine drop) on the same feed.
 */
class SaltEntryEngineTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final StockContents.Axis AXIS = FluidWorldAuthority.contentsAxis(CATALOG, MODEL);
    private static final EquipmentShape DESALTER = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);
    private static final EquipmentShape DRUM = EquipmentShape.drum(3.5, 16, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 1);
    private static final long VESSEL = 1, FEED = 2, OIL_OUT = 3, BRINE_OUT = 4, DRUM_VESSEL = 5, DRUM_OIL = 6, DRUM_BRINE = 7;
    private static final int OIL = 10, BRINE = 11, IN = 12, DRUM_OIL_PIPE = 13, DRUM_BRINE_PIPE = 14, DRUM_IN = 15;
    private static final double T = 393.15, SECONDS = 60, LONG = 600;
    /**
     * The oil outlet's pump draws {@code OIL_FLOW} m³/s, the oil flow that gave N near the law's 9.98 with the 1.3 mm drop of before 2026-11-22 and gives 16.68 with the field's 2.2 mm on this vessel's oil
     * layer (60.7 m² at its mid-height at the settled level, v_s 0.056 m/s); the brine pump the 5 % wash water at the oil's and the water's densities
     * (818.5 and 943.6 kg/m³). The vessel's gas cap settles its pressure where the feed line brings what the pumps draw.
     */
    private static final double OIL_FLOW = .2042, WATER_FLOW = .05 * OIL_FLOW * 818.5 / 943.6;
    private static final int SALT = MODEL.tagModel().indexOf("salt"), HYDROLYSABLE = MODEL.tagModel().indexOf("hydrolysable_chloride"), WATER = MODEL.molecularWeights().length - 1;

    private static FluidPresetCatalog.Preset preset() { return FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow(); }
    private static double mass(double[] n) { var mw = MODEL.molecularWeights(); double m = 0; for (int c = 0; c < n.length; c++) m += n[c] * mw[c]; return m; }
    /** The crude with {@code wash} kg of free water per kg of oil, scaled to {@code volume} m³ of liquid at T and {@code p}. */
    private static FluidThermodynamics.State charge(double wash, double volume, double p) {
        var n = preset().moleFractions().clone(); var mw = MODEL.molecularWeights();
        n[WATER] = 0; n[WATER] = wash * mass(n) / mw[WATER];
        var state = MODEL.flashTP(T, p, n, NOOP);
        for (int k = 0; k < 4; k++) {
            double liquid = FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL) + (FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS) ? FluidThermodynamics.phaseVolume(state, FluidThermodynamics.AQUEOUS) : 0);
            for (int c = 0; c < n.length; c++) n[c] *= volume / liquid;
            state = MODEL.flashTP(T, p, n, NOOP);
        }
        return state;
    }
    /** The default contents, with the medium crude preset's stated contents per kg of each compound. */
    private static PassiveNetwork.Inventory tagged(PassiveNetwork.Inventory plain) {
        var axis = MODEL.tagModel(); var moles = plain.moles(); var mw = MODEL.molecularWeights();
        var kg = axis.defaults(moles).kg();
        for (var e : preset().contents().entrySet()) {
            int t = axis.indexOf(e.getKey()); if (t < 0) continue;
            Arrays.fill(kg[t], 0);
            for (var per : e.getValue().entrySet()) { int c = MODEL.components().indexOf(per.getKey()); if (c >= 0) kg[t][c] = per.getValue() * moles[c] * mw[c]; }
        }
        var accounts = new boolean[axis.tagCount()];
        for (int t = 0; t < accounts.length; t++) accounts[t] = axis.accountAt(t);
        return plain.withTags(TagSet.of(kg, mw.length, accounts));
    }
    private static PassiveNetwork.Reservoir vessel(long id, EquipmentShape shape) {
        var g = shape.fluidGeometry();
        var held = charge(.12, .8 * g.capacity(), 15e5);
        return new PassiveNetwork.Reservoir(id, 0, held, PassiveNetwork.NodeKind.RESERVOIR,
                tagged(new PassiveNetwork.Inventory(g.capacity(), PhaseLayout.totalAmounts(held), held.internalEnergy(), held.solids(), g.height(), false, g)));
    }
    /** The desalter, and with {@code drum} the drum beside it on the same feed; their outlets pumped into drains at 17 bar. */
    private static PassiveNetwork graph(boolean drum) {
        var fed = charge(.05, 1, 16e5);
        var feed = new PassiveNetwork.Reservoir(FEED, 0, fed, PassiveNetwork.NodeKind.GENERATOR);
        feed = new PassiveNetwork.Reservoir(FEED, 0, fed, PassiveNetwork.NodeKind.GENERATOR, tagged(feed.inventory()));
        var sink = charge(.01, 1, 17e5);
        var nodes = new ArrayList<>(List.of(vessel(VESSEL, DESALTER), feed, new PassiveNetwork.Reservoir(OIL_OUT, 0, sink, PassiveNetwork.NodeKind.VOID),
                new PassiveNetwork.Reservoir(BRINE_OUT, 0, sink, PassiveNetwork.NodeKind.VOID)));
        PipeResistance.Geometry oil = new PipeResistance.Geometry(10, .15, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), brine = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var in = new PipeResistance.Geometry(10, .15, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var pipes = new ArrayList<>(List.of(new PassiveNetwork.Pipe(OIL, 0, 2, oil).withControl(new FlowControl.Pump(OIL_FLOW, 10e5)).withPorts(PassiveNetwork.PhasePort.BOOT_HC, PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(BRINE, 0, 3, brine).withControl(new FlowControl.Pump(WATER_FLOW, 10e5)).withPorts(PassiveNetwork.PhasePort.BOOT_WATER, PassiveNetwork.PhasePort.BULK), new PassiveNetwork.Pipe(IN, 1, 0, in)));
        if (drum) {
            nodes.add(vessel(DRUM_VESSEL, DRUM));
            nodes.add(new PassiveNetwork.Reservoir(DRUM_OIL, 0, sink, PassiveNetwork.NodeKind.VOID));
            nodes.add(new PassiveNetwork.Reservoir(DRUM_BRINE, 0, sink, PassiveNetwork.NodeKind.VOID));
            pipes.add(new PassiveNetwork.Pipe(DRUM_OIL_PIPE, 4, 5, oil).withControl(new FlowControl.Pump(OIL_FLOW, 10e5)).withPorts(PassiveNetwork.PhasePort.BOOT_HC, PassiveNetwork.PhasePort.BULK));
            pipes.add(new PassiveNetwork.Pipe(DRUM_BRINE_PIPE, 4, 6, brine).withControl(new FlowControl.Pump(WATER_FLOW, 10e5)).withPorts(PassiveNetwork.PhasePort.BOOT_WATER, PassiveNetwork.PhasePort.BULK));
            pipes.add(new PassiveNetwork.Pipe(DRUM_IN, 1, 4, in));
        }
        return new PassiveNetwork(nodes, pipes);
    }
    private static PassiveIntervalSolver.Result solve(PassiveNetwork graph, TagPlan plan) { return solve(graph, SECONDS, plan); }
    private static PassiveIntervalSolver.Result solve(PassiveNetwork graph, double seconds, TagPlan plan) {
        var settings = PassiveIntervalSolver.Settings.defaults();
        return new PassiveIntervalSolver(MODEL).solve(graph, seconds, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), plan);
    }
    private static int index(PassiveNetwork graph, long id) {
        for (int i = 0; i < graph.reservoirs().size(); i++) if (graph.reservoirs().get(i).id() == id) return i;
        throw new AssertionError(id);
    }
    /** The plan of the next interval from {@code last}: the desalter with the field on, the drum with its own drops. */
    private static TagPlan plan(PassiveIntervalSolver.Result last) {
        var entries = new TreeMap<Long, TagPlan.Entry>();
        for (var site : List.of(Map.entry(VESSEL, Separation.FIELD), Map.entry(DRUM_VESSEL, Separation.DROPS))) {
            if (!last.graph().reservoirs().stream().anyMatch(n -> n.id() == site.getKey())) continue;
            var drops = site.getValue(); var removal = SaltEntry.plan(MODEL, last, index(last.graph(), site.getKey()), mu -> drops);
            if (removal != null && (removal.salt() > 0 || removal.hydrolysable() > 0)) entries.put(site.getKey(), new TagPlan.Entry(removal.salt(), removal.hydrolysable(), removal.number(), removal.wash()));
        }
        return TagPlan.EMPTY.withEntries(entries);
    }
    /** A stream's contents: the tags booked at {@code id} in {@code direction} over the stream {@code pipe} moved, as the page reads them. */
    private static StockContents.Reading contents(PassiveIntervalSolver.Result r, long id, int direction, int pipe) {
        TagSet kg = null;
        for (var b : r.tagBoundaries()) if (b.nodeId() == id && b.kind() == BoundaryTransfer.Kind.EXCHANGE && b.direction() == direction) kg = kg == null ? b.kg() : kg.plus(b.kg());
        PipeTransfer.Stream stream = null;
        for (var t : r.pipeTransfers()) if (t.pipeId() == pipe) stream = t.forward();
        var rows = stream.phaseMoles(); var mw = MODEL.molecularWeights();
        double oil = 0, aqueous = 0; for (int c = 0; c < mw.length; c++) { oil += rows[0][c]; aqueous += rows[1][c]; }
        return StockContents.of(AXIS, new StockContents.Stock(kg, stream.componentMoles(), oil, aqueous, rows[1][WATER] * mw[WATER], 1e-14));
    }
    /** The feed's contents, as the page reads a stock: its tags over its moles, its oil liquid and its free water. */
    private static StockContents.Reading feed(PassiveNetwork graph) {
        var node = graph.reservoirs().get(index(graph, FEED)); var state = node.state(); var mw = MODEL.molecularWeights();
        int oil = state.slot(FluidThermodynamics.OIL), aq = state.slot(FluidThermodynamics.AQUEOUS);
        double oilMoles = 0, aqMoles = 0;
        for (int c = 0; c < mw.length; c++) { if (oil >= 0) oilMoles += state.amountsView(oil)[c]; if (aq >= 0) aqMoles += state.amountsView(aq)[c]; }
        return StockContents.of(AXIS, new StockContents.Stock(node.inventory().tags(), node.inventory().moles(), oilMoles, aqMoles,
                aq < 0 ? 0 : state.amountsView(aq)[WATER] * mw[WATER], 1e-14));
    }
    /** A tag's kg on the oil carriers booked at {@code id} in {@code direction}. */
    private static double oilTag(PassiveIntervalSolver.Result r, long id, int direction, int t) {
        double kg = 0;
        for (var b : r.tagBoundaries()) if (b.nodeId() == id && b.kind() == BoundaryTransfer.Kind.EXCHANGE && b.direction() == direction) for (int c = 0; c < WATER; c++) kg += b.kg().get(t, c);
        return kg;
    }
    private static double oilKg(PassiveIntervalSolver.Result r, int pipe) {
        var mw = MODEL.molecularWeights(); double kg = 0;
        for (var t : r.pipeTransfers()) if (t.pipeId() == pipe) for (int c = 0; c < WATER; c++) kg += t.forward().phaseMoles()[0][c] * mw[c];
        return kg;
    }
    private static double oilFlow(PassiveIntervalSolver.Result r, int pipe) {
        for (var t : r.pipeTransfers()) if (t.pipeId() == pipe) return t.forward().phaseVolumes()[0] / r.advancedSeconds();
        return 0;
    }

    /** A tag's kg on the oil carriers per kg of oil a stream carried: the feed's at its supply, an outlet's at its drain. */
    private static double perKg(PassiveIntervalSolver.Result r, long id, int direction, int t, int... pipes) {
        double kg = 0; for (int pipe : pipes) kg += oilKg(r, pipe);
        return oilTag(r, id, direction, t) / kg;
    }
    private static double vesselOil(PassiveIntervalSolver.Result r, int t) {
        var tags = r.graph().reservoirs().get(index(r.graph(), VESSEL)).inventory().tags(); double kg = 0;
        for (int c = 0; c < WATER; c++) kg += tags.get(t, c);
        return kg;
    }
    private static String entry(TagPlan.Entry e) {
        return String.format(Locale.ROOT, "N %.4f, W %.4f, X_salt %.4f %%, X_hyd %.4f %%", e.number(), e.wash(), 100 * e.salt(), 100 * e.hydrolysable());
    }

    /**
     * The design point: 0.204 m³/s of oil through the built desalter with its field on and 5 % wash water. Fourteen intervals of
     * 600 s settle the oil it holds (its 745 s residence: each interval leaves 0.553 of the excess, 0.3 % of the salt out at
     * the last); over the last, the salt and the hydrolysable chloride on the oil it draws are 1 - X of what the feed brings,
     * X the law's at the planned N and W, within 2 %, and what the vessel's oil lost is the rest, exactly. The oil out's salt
     * counts both tags: the plan's 24.9 mg/kg (7.6 PTB) took X_salt for all of it, the hydrolysable chloride leaves at X_hyd.
     */
    @Test void atTheDesignPointTheOilLeavesWithTheLawsShareRemoved() {
        var committed = solve(graph(false), TagPlan.EMPTY);
        TagPlan plan = null; PassiveIntervalSolver.Result last = null;
        PassiveIntervalSolver.Result before = null;
        for (int k = 0; k < 14; k++) { plan = plan(committed); before = committed; last = solve(committed.graph(), LONG, plan); committed = last; }
        var e = plan.entry(VESSEL);
        assertNotNull(e, "the desalter has an entry");
        double meeting = Desalting.meeting(e.wash()), n = e.number(), h = Desalting.HYDROLYSABLE * n;
        double xs = meeting * n / (1 + n), xh = meeting * h / (1 + h);
        // What the oil carries out of what it brought in, kg for kg of each tag (the vessel's oil settled: it holds what it held).
        double salt = oilTag(last, OIL_OUT, -1, SALT) / oilTag(last, FEED, 1, SALT), hydrolysable = oilTag(last, OIL_OUT, -1, HYDROLYSABLE) / oilTag(last, FEED, 1, HYDROLYSABLE);
        double perKgSalt = perKg(last, OIL_OUT, -1, SALT, OIL) / perKg(last, FEED, 1, SALT, IN), oilOutOverIn = oilKg(last, OIL) / oilKg(last, IN);
        var in = feed(last.graph()); var out = contents(last, OIL_OUT, -1, OIL);
        double saltShare = perKg(last, FEED, 1, SALT, IN) / (perKg(last, FEED, 1, SALT, IN) + perKg(last, FEED, 1, HYDROLYSABLE, IN));
        double expected = in.salt() * (saltShare * (1 - xs) + (1 - saltShare) * (1 - xh));
        System.out.printf(Locale.ROOT, "P3B_DESIGN oil %.4f m3/s, %s; salt out/in %.5f (law %.5f; per kg of oil %.5f, the oil out over in %.5f), hydrolysable out/in %.5f (law %.5f); salt in %.3f, out %.3f mg NaCl/kg (law %.3f; X_salt on all of it %.3f)%n",
                oilFlow(last, OIL), entry(e), salt, 1 - xs, perKgSalt, oilOutOverIn, hydrolysable, 1 - xh, in.salt(), out.salt(), expected, in.salt() * (1 - xs));
        assertEquals(OIL_FLOW, oilFlow(last, OIL), .01 * OIL_FLOW, "the pump draws the design flow");
        assertEquals(16.68, n, .02 * 16.68, "the design N");
        assertEquals(.05, e.wash(), .002, "W");
        assertEquals(e.salt(), xs, 1e-12, "the plan's X_salt is the law's"); assertEquals(e.hydrolysable(), xh, 1e-12, "the plan's X_hyd is the law's");
        // The oil the vessel holds is still settling: what it lost over the last interval is the rest, exactly.
        for (int t : new int[]{SALT, HYDROLYSABLE}) {
            double x = t == SALT ? xs : xh, fed = oilTag(last, FEED, 1, t), lost = vesselOil(before, t) - vesselOil(last, t);
            // What stays on the oil carriers leaves on them: with the oil, and on the cuts the brine dissolved (a dissolved tag
            // goes with its carrier's liquid, each liquid by its moles), which counts with the brine and is under 1e-5 of it.
            double cuts = oilTag(last, BRINE_OUT, -1, t);
            assertEquals(fed * (1 - x), oilTag(last, OIL_OUT, -1, t) + cuts - lost, 1e-9 * fed, "the oil's " + t + ": what stays on it at entry leaves, less what the vessel lost");
            assertTrue(cuts < 1e-5 * fed, "the share on the brine's cuts: " + cuts / fed);
            System.out.printf(Locale.ROOT, "P3B_DESIGN tag %d: fed %.6e kg, out %.6e kg, on the brine's cuts %.3e kg (%.3g of the fed), the vessel's oil lost %.6e kg (%.3f %% of the fed)%n", t, fed, oilTag(last, OIL_OUT, -1, t), cuts, cuts / fed, lost, 100 * lost / fed);
        }
        assertEquals(1 - xs, salt, .02 * (1 - xs), "the salt on the oil out");
        assertEquals(1 - xh, hydrolysable, .02 * (1 - xh), "the hydrolysable chloride on the oil out");
        assertEquals(91 * 58.443 / 35.453, in.salt(), .01, "the feed's salt: 91 mg of Cl per kg as sodium chloride, 150.0 mg/kg");
        assertEquals(expected, out.salt(), .02 * expected, "the oil out's salt");
    }

    /** Interval {@code result} saved through the checkpoint with {@code plan} on its certificate, and loaded again. */
    private static IslandCoordinator.Snapshot saveAndLoad(PassiveNetwork before, PassiveIntervalSolver.Result result, TagPlan plan) {
        long base = 1200, horizon = 2400;
        var saved = new IslandCertificate.Saved(base, horizon, new IslandCertificate.Interval(0, base, before, result), IslandCertificate.Signature.of(MODEL, CertificatePolicy.defaults()), plan);
        var certified = new IslandCoordinator.Certified(0, base, base, horizon, 1, Optional.of(saved));
        var snapshot = new IslandCoordinator.Snapshot(7, 1, result.graph(), new IslandClock.Snapshot(base, base, 0, 100), Optional.of(result), "STEADY", Map.of(), Optional.of(certified), 1);
        var checkpoint = new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld", FluidMaterialCatalog.networkPackage(CATALOG), snapshot)));
        return FluidCheckpointCodec.decode(FluidCheckpointCodec.encode(checkpoint, base, key -> MODEL), key -> MODEL).islands().getFirst().snapshot();
    }

    /**
     * A reload in the middle of the run: the interval after the load, planned from the loaded interval and run on the loaded
     * graph, draws the same salt bit for bit as the run without the reload, with the plan's entry (kind 7) read back with its
     * finite N, and with an infinite one (no oil flow: X = E).
     */
    @Test void aReloadInTheMiddleGivesTheSameSaltBitForBit() {
        var first = solve(graph(false), TagPlan.EMPTY); var second = solve(first.graph(), plan(first));
        var next = plan(second); var e = next.entry(VESSEL);
        assertNotNull(e); assertTrue(Double.isFinite(e.number()));
        var still = TagPlan.EMPTY.withEntries(Map.of(VESSEL, new TagPlan.Entry(Desalting.meeting(e.wash()), Desalting.meeting(e.wash()), Double.POSITIVE_INFINITY, e.wash())));
        for (var plan : List.of(next, still)) {
            var loaded = saveAndLoad(first.graph(), second, plan);
            var read = loaded.certificate().orElseThrow().saved().orElseThrow().plan();
            assertEquals(plan.entryIds(), read.entryIds(), "the plan's entries read back");
            assertEquals(plan.entry(VESSEL), read.entry(VESSEL), "the entry reads back");
            assertEquals(plan.entry(VESSEL).number(), read.entry(VESSEL).number(), 0, "N, " + plan.entry(VESSEL).number());
            if (plan == next) assertEquals(next.entry(VESSEL), plan(loaded.lastResult().orElseThrow()).entry(VESSEL), "the loaded interval plans the same entry");
            var straight = solve(second.graph(), plan); var reloaded = solve(loaded.graph(), read);
            for (int t : new int[]{SALT, HYDROLYSABLE}) {
                assertEquals(oilTag(straight, OIL_OUT, -1, t), oilTag(reloaded, OIL_OUT, -1, t), 0, "the oil out, bit for bit, " + entry(plan.entry(VESSEL)));
                var a = straight.graph().reservoirs().get(index(straight.graph(), VESSEL)).inventory().tags(); var b = reloaded.graph().reservoirs().get(index(reloaded.graph(), VESSEL)).inventory().tags();
                for (int c = 0; c < a.carriers(); c++) assertEquals(a.get(t, c), b.get(t, c), 0, "the vessel's tag " + t + " on carrier " + c);
            }
            System.out.printf(Locale.ROOT, "P3B_RELOAD %s: salt out %.9e kg, same after the reload%n", entry(plan.entry(VESSEL)), oilTag(reloaded, OIL_OUT, -1, SALT));
        }
    }

    /**
     * A drum of the same size beside the desalter on the same feed: no grids, its 0.1 mm brine drop gives an N and a removal
     * near the desalter's without its field (the same drop in the same oil); the desalter with its field removes far more.
     */
    @Test void aDrumBesideItRemovesWhatTheDesalterWithoutItsFieldWould() {
        var committed = solve(graph(true), TagPlan.EMPTY);
        TagPlan plan = null; PassiveIntervalSolver.Result last = null;
        for (int k = 0; k < 2; k++) { plan = plan(committed); last = solve(committed.graph(), plan); committed = last; }
        var drum = plan.entry(DRUM_VESSEL); var field = plan.entry(VESSEL);
        var off = SaltEntry.plan(MODEL, last, index(last.graph(), VESSEL), mu -> Separation.NO_FIELD);
        var reading = SaltEntry.reading(MODEL, last, plan, DRUM_VESSEL);
        System.out.printf(Locale.ROOT, "P3B_DRUM drum %s; desalter without its field N %.4f, X_salt %.4f %%; with it %s; drum salt in %.6e kg, off the oil %.6e kg%n",
                entry(drum), off.number(), 100 * off.salt(), entry(field), reading.saltIn(), reading.saltRemoved());
        assertNotNull(drum, "the drum has an entry");
        assertEquals(off.number(), drum.number(), .1 * off.number(), "the drum's N near the desalter's without its field");
        assertEquals(off.salt(), drum.salt(), .1 * off.salt(), "the drum's X_salt near the desalter's without its field");
        assertTrue(drum.salt() < .2 && field.salt() > 4 * drum.salt(), "the field removes far more");
        assertTrue(reading.saltIn() > 0);
        assertEquals(drum.salt() * reading.saltIn(), reading.saltRemoved(), 1e-12 * reading.saltIn());
    }
}
